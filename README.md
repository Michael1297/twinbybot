# TwinbyBot

Копилот для Twinby: сервис на Spring Boot получает от телефона то, что сейчас на экране, и с помощью LLM
(DeepSeek, OpenAI, Anthropic Claude или любой OpenAI-совместимый — через Spring AI) оценивает анкеты и пишет
черновики сообщений. **По умолчанию сам ничего не нажимает и не отправляет**:
подсказка приходит уведомлением, черновик копируется в буфер, лайк и отправку делает человек.

Почему так — см. [docs/recon-phase0.md](docs/recon-phase0.md): в Twinby 2.5.0 есть антибот-модуль
`com.twinby.guard`, который отличает синтетические касания, accessibility-сервисы с правом жестов и
неподвижный телефон.

## Сборка

| Команда | Результат |
|---|---|
| `mvn clean package` | `target/twinby-bot.jar` — запускается `java -jar`, Tomcat встроен |
| `mvn clean package -Pwar` | `target/twinby-bot.war` — для внешнего Tomcat 10.1+ (Java 17+) |

War тоже запускается через `java -jar` (встроенный Tomcat лежит в `WEB-INF/lib-provided`).

## Настройка

| Переменная | Что | По умолчанию |
|---|---|---|
| `TWINBY_DEVICE_TOKEN` | **обязательно**, ≥ 24 символов (`openssl rand -hex 24`); без него сервер не стартует | — |
| `AI_PROVIDER` | кто отвечает: `deepseek`, `openai`, `anthropic` | `openai` |
| `DEEPSEEK_API_KEY` / `DEEPSEEK_MODEL` | для `deepseek` | — / `deepseek-chat` |
| `OPENAI_API_KEY` / `OPENAI_MODEL` / `OPENAI_BASE_URL` | для `openai` и любых OpenAI-совместимых (OpenRouter, Ollama…) | — / `gpt-4o-mini` / `https://api.openai.com` |
| `ANTHROPIC_API_KEY` / `ANTHROPIC_MODEL` | для `anthropic` | — / `claude-opus-5-5` (дешевле — `claude-haiku-5-5`) |
| `TWINBY_HOME` | каталог данных: `twinby-bot.db` и необязательный `application.yml` | `~/twinby-bot` пользователя, под которым запущен java/Tomcat |
| `TWINBY_DB` | путь к файлу БД, если не в `TWINBY_HOME` | `$TWINBY_HOME/twinby-bot.db` |

Провайдеры, где взять ключи, цены, примеры `start.bat` / `start.sh` для каждого —
[docs/ai-providers.md](docs/ai-providers.md).

Критерии отбора, стиль переписки и лимиты — блок `twinby` в
[application.yml](src/main/resources/application.yml). Переопределять их удобно в `$TWINBY_HOME/application.yml`
(он подхватывается сам, перекрывает встроенный и не требует пересборки).

### Токен устройства (`TWINBY_DEVICE_TOKEN`)

Его не нужно нигде получать: это пароль, который вы генерируете сами (`openssl rand -hex 24`) и вписываете
одну и ту же строку на сервере и в приложении на телефоне. Без него, или если он короче 24 символов, сервер
не стартует.

**Подробно, отдельно для Windows и Linux** — генерация, где хранить, готовые `start.bat` / `start.sh`,
служба systemd, Tomcat (`setenv.bat` / `setenv.sh`, служба Windows), проверка и частые ошибки:
[docs/device-token.md](docs/device-token.md).

### Локальный запуск

Готовые скрипты — [start.bat для Windows](docs/device-token.md#windows) и
[start.sh для Linux](docs/device-token.md#linux). Коротко, в Linux / Git Bash:

```bash
export TWINBY_DEVICE_TOKEN=$(openssl rand -hex 24) OPENAI_API_KEY=sk-...
echo "$TWINBY_DEVICE_TOKEN"              # этот же токен — в приложение на телефоне
java -jar target/twinby-bot.jar          # http://localhost:8080
```

## Деплой в Tomcat на виртуалке

1. Tomcat **10.1 или 11** (Spring Boot 3 — это Jakarta EE; Tomcat 9 не подойдёт), Java 17+.
2. Переменные окружения — в `$CATALINA_BASE/bin/setenv.sh`:

   ```bash
   export TWINBY_DEVICE_TOKEN=...   # тот же, что в приложении на телефоне
   export OPENAI_API_KEY=sk-...
   export TWINBY_HOME=/var/lib/twinby-bot   # каталог должен быть доступен на запись пользователю tomcat
   ```

   (Tomcat из пакета под systemd, Tomcat-служба Windows — см.
   [docs/device-token.md](docs/device-token.md#tomcat-на-linux)).
3. `cp target/twinby-bot.war $CATALINA_BASE/webapps/` → приложение по адресу `http://<хост>:8080/twinby-bot/`.
   Чтобы было в корне — назовите файл `ROOT.war`.
4. HTTP или HTTPS — на ваш выбор, клиент умеет оба. По `http` токен и текст экрана идут через интернет
   открытым текстом, поэтому для постоянной работы лучше HTTPS: Nginx/Caddy перед Tomcat с сертификатом
   Let's Encrypt (нужен домен, подойдёт бесплатный вроде DuckDNS) или HTTPS-коннектор в `server.xml` Tomcat;
   тогда снаружи открыт только 443, а 8080 закрыт файрволом.
5. Проверка: `curl -H "X-Device-Token: $TWINBY_DEVICE_TOKEN" http://<хост>:8080/twinby-bot/api/v1/status`
   (или `https://<хост>/twinby-bot/...`).

**Передеплой**: sqlite-jdbc загружает нативную библиотеку, и горячий redeploy war в работающем Tomcat может
упасть с `UnsatisfiedLinkError ... already loaded in another classloader`. Обновляйте с перезапуском Tomcat
(или положите `sqlite-jdbc-*.jar` в `$CATALINA_BASE/lib`).

## API

Все запросы — с заголовком `X-Device-Token`.

| Метод | Что делает |
|---|---|
| `POST /api/v1/observe` | Телефон присылает дерево Semantics (+ скриншот, если есть), получает действия |
| `GET /api/v1/status` | Режим, пауза, сколько автолайков сегодня, провайдер ИИ, модель и задан ли ключ |
| `POST /api/v1/resume` | Снять паузу после блокировки/капчи/верификации |
| `GET /api/v1/decisions?limit=50` | Последние решения по анкетам с причинами |
| `GET /api/v1/drafts?limit=50` | Последние черновики сообщений |

Действия в ответе `/observe`: `NOTIFY`, `COPY_TEXT`, `STOP`, а телефону с включённым автосвайпом (`"autoSwipe":true` в запросе) ещё
`SWIPE_RIGHT` / `SWIPE_LEFT` / `BACK` с задержкой `delayMs`. У каждого действия есть `ref` — один и тот же
экран присылается много раз, клиент показывает уведомление один раз на `ref`.

## Как устроено

```
observe ─► ScreenClassifier ─► лимит/блок/капча? ─► PolicyEngine.pause + STOP
                │
                ├─ FEED  ─► ProfileExtractor ─► правила (возраст, стоп-слова) ─► ProfileScorer (LLM) ─► подсказка / свайп
                ├─ MATCH ─► последний лайкнутый профиль ─► ConversationAgent: первое сообщение
                └─ CHAT  ─► ChatScreenParser ─► история в SQLite ─► ConversationAgent: ответ или «ответьте сами»
```

- Анкета оценивается один раз (по отпечатку имя+возраст+текст), повторные показы не тратят токены.
- Черновик ответа создаётся один раз на входящее сообщение.
- «Ответьте сами» — когда речь о встрече, телефоне, другом мессенджере или «ты бот?»: такой черновик не копируется.
- Паузы: «Слишком много лайков» — 24 ч, «Лайки закончились» — 12 ч, «Слишком часто пишете» — 1 ч;
  блокировка, ограничение, верификация, капча — до ручного `POST /resume`.
- Реклама (экран `AD`: окно рекламного SDK или карточка «Реклама»): телефону с автосвайпом и «Закрывать рекламу»
  сервер отвечает нажатием на крестик в правом верхнем углу (`TAP` с координатами) или свайпом карточки. Непонятный
  экран с крестиком проверяет ИИ (`twinby.ads.ai-check`, по умолчанию включено, ответ кэшируется).

## Ограничения (проверить на устройстве)

- Тексты-маркеры экранов взяты из строк приложения 2.5.0, а разбор анкеты и чата — эвристика по Semantics;
  нужны реальные дампы экрана, чтобы подогнать.
- Диалог идентифицируется по имени в шапке чата: две пары с одинаковым именем сольются.
- Порядок сообщений — порядок, в котором бот их увидел; старые сообщения при прокрутке вверх встанут в конец.

## Android-клиент

В [android/](android/README.md): accessibility-сервис только для чтения экрана + отдельный выключенный по
умолчанию сервис автосвайпа. Автосвайп включается только в приложении: клиент передаёт в `/observe` флаг
`autoSwipe`, и сервер отвечает свайпами (в пределах `twinby.policy.max-auto-likes-per-day` и пауз), а без него —
подсказками. На сервере отдельного переключателя нет.

## Разведка

`tools/recon/` — скрипты, которыми разбирался APK: строки из `libapp.so` (`strs.py`) и поиск вызовов в DEX
(`dexcallers.py`, `dexrefs.py`, `dexpkg.py`). Запускать с `python -I`, APK держать вне репозитория.
