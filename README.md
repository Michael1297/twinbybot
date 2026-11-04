# TwinbyBot

Копилот для Twinby: сервис на Spring Boot получает от телефона то, что сейчас на экране, и с помощью OpenAI
оценивает анкеты и пишет черновики сообщений. **По умолчанию сам ничего не нажимает и не отправляет**:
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
| `OPENAI_API_KEY` | ключ OpenAI | — |
| `OPENAI_MODEL` | модель | `gpt-4o-mini` |
| `TWINBY_HOME` | каталог данных: `twinby-bot.db` и необязательный `application.yml` | `~/twinby-bot` пользователя, под которым запущен java/Tomcat |
| `TWINBY_DB` | путь к файлу БД, если не в `TWINBY_HOME` | `$TWINBY_HOME/twinby-bot.db` |

Критерии отбора, стиль переписки и лимиты — блок `twinby` в
[application.yml](src/main/resources/application.yml). Переопределять их удобно в `$TWINBY_HOME/application.yml`
(он подхватывается сам, перекрывает встроенный и не требует пересборки).

### Токен устройства (`TWINBY_DEVICE_TOKEN`)

Его не нужно нигде получать: это пароль, который вы придумываете сами. Одна и та же строка задаётся
на сервере и в приложении на телефоне. Без него, или если он короче 24 символов, сервер не стартует с ошибкой
`twinby.device-token (TWINBY_DEVICE_TOKEN) must be set to at least 24 characters`.

**1. Сгенерировать** случайную строку (любой способ, получится 48 символов):

```bash
openssl rand -hex 24                                         # Linux, macOS, Git Bash
```

```powershell
$b = New-Object byte[] 24; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); -join ($b | % { $_.ToString('x2') })   # Windows PowerShell
```

```bash
python -c "import secrets; print(secrets.token_hex(24))"     # где есть Python
```

**2. Задать на сервере** — одним из способов:

- переменная окружения `TWINBY_DEVICE_TOKEN`:
  - Tomcat: `export TWINBY_DEVICE_TOKEN=...` в `$CATALINA_BASE/bin/setenv.sh` (см. «Деплой в Tomcat»);
  - `java -jar`: `export TWINBY_DEVICE_TOKEN=...` перед запуском;
  - IntelliJ IDEA: Run → Edit Configurations… → `TwinbyBotApplication` → Environment variables →
    `TWINBY_DEVICE_TOKEN=...`;
- или в файле `~/twinby-bot/application.yml` (`$TWINBY_HOME/application.yml`) пользователя, под которым
  запущен сервер:

  ```yaml
  twinby:
    device-token: 3f1c...ваша-строка...9a7e
  ```

**3. Ввести на телефоне** ту же строку в поле «Токен устройства» в приложении TwinbyBot и нажать «Сохранить».

Сменить токен — заменить строку на сервере, перезапустить его и ввести новую в приложении.
Не публикуйте токен и не коммитьте его: по нему доступны ваши решения и черновики через API.

### Локальный запуск

```bash
export TWINBY_DEVICE_TOKEN=$(openssl rand -hex 24) OPENAI_API_KEY=sk-...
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

   (на systemd-установках вместо этого — `Environment=` в unit-файле Tomcat).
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
| `GET /api/v1/status` | Режим, пауза, сколько автолайков сегодня, настроен ли OpenAI |
| `POST /api/v1/resume` | Снять паузу после блокировки/капчи/верификации |
| `GET /api/v1/decisions?limit=50` | Последние решения по анкетам с причинами |
| `GET /api/v1/drafts?limit=50` | Последние черновики сообщений |

Действия в ответе `/observe`: `NOTIFY`, `COPY_TEXT`, `STOP`, а при `twinby.policy.auto-like=true` ещё
`SWIPE_RIGHT` / `SWIPE_LEFT` / `BACK` с задержкой `delayMs`. У каждого действия есть `ref` — один и тот же
экран присылается много раз, клиент показывает уведомление один раз на `ref`.

## Как устроено

```
observe ─► ScreenClassifier ─► лимит/блок/капча? ─► PolicyEngine.pause + STOP
                │
                ├─ FEED  ─► ProfileExtractor ─► правила (возраст, стоп-слова) ─► ProfileScorer (OpenAI) ─► подсказка / свайп
                ├─ MATCH ─► последний лайкнутый профиль ─► ConversationAgent: первое сообщение
                └─ CHAT  ─► ChatScreenParser ─► история в SQLite ─► ConversationAgent: ответ или «ответьте сами»
```

- Анкета оценивается один раз (по отпечатку имя+возраст+текст), повторные показы не тратят токены.
- Черновик ответа создаётся один раз на входящее сообщение.
- «Ответьте сами» — когда речь о встрече, телефоне, другом мессенджере или «ты бот?»: такой черновик не копируется.
- Паузы: «Слишком много лайков» — 24 ч, «Лайки закончились» — 12 ч, «Слишком часто пишете» — 1 ч;
  блокировка, ограничение, верификация, капча — до ручного `POST /resume`.

## Ограничения (проверить на устройстве)

- Тексты-маркеры экранов взяты из строк приложения 2.5.0, а разбор анкеты и чата — эвристика по Semantics;
  нужны реальные дампы экрана, чтобы подогнать.
- Диалог идентифицируется по имени в шапке чата: две пары с одинаковым именем сольются.
- Порядок сообщений — порядок, в котором бот их увидел; старые сообщения при прокрутке вверх встанут в конец.

## Android-клиент

В [android/](android/README.md): accessibility-сервис только для чтения экрана + отдельный выключенный по
умолчанию сервис автосвайпа. Клиент передаёт в `/observe` флаг `autoSwipe`; без него сервер присылает
подсказки, даже если `auto-like` включён.

## Разведка

`tools/recon/` — скрипты, которыми разбирался APK: строки из `libapp.so` (`strs.py`) и поиск вызовов в DEX
(`dexcallers.py`, `dexrefs.py`, `dexpkg.py`). Запускать с `python -I`, APK держать вне репозитория.
