# GigaChat (Сбер)

[GigaChat](https://developers.sber.ru/docs/ru/gigachat/overview) подключён стартером Сбера
`chat.giga:spring-ai-starter-model-gigachat` версии 1.1.x: именно эта ветка собрана на Spring AI 1.1 и Spring Boot
3.5, как и сервер; ветка 2.x требует Spring Boot 4. Выбирается `AI_PROVIDER=gigachat`. Пока выбран другой провайдер,
стартер ничего не создаёт и на работу других провайдеров не влияет. Общее про провайдеры — в
[ai-providers.md](ai-providers.md).

## Ключ

developers.sber.ru → GigaChat API → проект → «Ключ авторизации». Это Base64 от `client_id:client_secret`, а не
готовый токен: токен сервер получает и обновляет сам. Оплата в рублях; для физлиц есть бесплатный лимит токенов.

## Переменные

| Переменная | Что | По умолчанию |
|---|---|---|
| `GIGACHAT_API_KEY` | «Ключ авторизации» из личного кабинета developers.sber.ru | — |
| `GIGACHAT_SCOPE` | `GIGACHAT_API_PERS` — физлица, `GIGACHAT_API_B2B` / `GIGACHAT_API_CORP` — юрлица (предоплата / постоплата) | `GIGACHAT_API_PERS` |
| `GIGACHAT_MODEL` | `GigaChat-2` (Lite), `GigaChat-2-Pro`, `GigaChat-2-Max` | `GigaChat-2` |
| `GIGACHAT_CA_CERTS` | свой файл корневого сертификата вместо встроенного, например `file:/etc/ssl/russian_trusted_root_ca.crt` | встроенный |
| `GIGACHAT_UNSAFE_SSL` | `true` — не проверять сертификат сервера; только чтобы быстро попробовать | `false` |
| `AI_CHAT_MODEL` | отдельная модель для черновиков сообщений | пусто — та же |
| `AI_MAX_TOKENS` | потолок ответа | `4096` |

Лёгкая модель для оценки анкет и сильная для переписки:

```bash
GIGACHAT_MODEL=GigaChat-2              # анкеты, экраны
AI_CHAT_MODEL=GigaChat-2-Max           # тексты сообщений
```

### start.bat (Windows)

```bat
@echo off
rem start.bat - TwinbyBot with GigaChat
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=gigachat"
set /p GIGACHAT_API_KEY=<"%TWINBY_HOME%\gigachat-key.txt"
rem set "GIGACHAT_MODEL=GigaChat-2-Pro"
rem set "GIGACHAT_SCOPE=GIGACHAT_API_PERS"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

### start.sh (Linux)

В `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md#linux)):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=gigachat
GIGACHAT_API_KEY=MDE5Yz...           # «Ключ авторизации» из личного кабинета
GIGACHAT_MODEL=GigaChat-2            # GigaChat-2-Pro, GigaChat-2-Max — сильнее и дороже
# AI_CHAT_MODEL=GigaChat-2-Max       # черновики — на модели посильнее
```

`start.sh` из device-token.md проверяет `OPENAI_API_KEY` — замените эту строку на `GIGACHAT_API_KEY`.

### application.yml

```yaml
spring:
  ai:
    model:
      chat: gigachat
    gigachat:
      auth:
        bearer:
          api-key: MDE5Yz...
      chat:
        options:
          model: GigaChat-2
```

## Кэширование контекста

Сервер отправляет заголовок `X-Session-ID` (по умолчанию `twinby-bot`, своё значение — `GIGACHAT_SESSION_ID`).
GigaChat запоминает уже виденную в этой сессии часть запроса — инструкции, критерии и формат ответа одинаковы для
всех анкет — и не считает её заново. Такие токены приходят в ответе в поле `precached_prompt_tokens` и, по
[документации Сбера](https://developers.sber.ru/docs/ru/gigachat/guides/keeping-context), в стоимость не входят.
Заголовок задаётся в настройках, а не на каждый запрос: стартер Сбера отбрасывает заголовки, переданные вместе с
запросом.

## Сертификат

Серверы GigaChat (`api.giga.chat`, `ngw.devices.sberbank.ru`) подписаны корневым сертификатом Минцифры — Russian
Trusted Root CA. Java ему не доверяет, и без него запросы падают с
`PKIX path building failed … unable to find valid certification path`. Сертификат
[со страницы Сбера](https://developers.sber.ru/docs/ru/gigachat/certificates) лежит в самом приложении
(`src/main/resources/certs/russian_trusted_root_ca.crt`, SHA-256
`D2:6D:2D:02:31:B7:C3:9F:92:CC:73:85:12:BA:54:10:35:19:E4:40:5D:68:B5:BD:70:3E:97:88:CA:8E:CF:31`, действует до
2032 года) и подключается к клиенту GigaChat по умолчанию — как `ca_bundle_file` в примерах Сбера на Python.
Ставить его в систему или в `cacerts` JVM не нужно, и другие соединения сервера он не затрагивает. Промежуточный
сертификат (Russian Trusted Sub CA) серверы присылают сами.

## Картинки

Как GigaChat принимает снимки экрана через стартер, не проверено — с ним оставьте `AI_SEND_IMAGES=false`.

## Ответ не в JSON

Особенности GigaChat, которые сервер обходит сам:

- Вместо JSON модель иногда пишет словарь Python: строки в одинарных кавычках и `None` вместо `null` —
  `{'score': 85, 'heightCm': None}`. Spring AI такое не читает (в логе `Could not parse the given text to the desired
  target type: "{'facts': ...`), анкета оставалась без оценки и уходила в ИИ снова. Теперь сервер сам переводит такой
  ответ в JSON (`util.JsonUtils.strictJson`: словарь читает библиотека Serpent так же, как `ast.literal_eval` в Python), а в
  конце каждого запроса напоминает: ответ — только JSON по схеме из системного сообщения.

- GigaChat иногда ставит фигурную скобку на одну строку с ограждением кода: `` ```{ ``. Встроенная очистка
  Spring AI выбрасывает эту строку целиком, вместе со скобкой, и в логе было
  `Could not parse the given text … ""facts": {`. Теперь сервер сам вырезает ограждение и, если скобки нет,
  возвращает её.
- На темы, которые блокирует фильтр Сбера, GigaChat вместо JSON отвечает заготовкой: «Генеративные языковые модели
  не обладают собственным мнением…». Повторный запрос даёт то же самое. Раньше бот спрашивал заново на каждом
  экране и стоял на анкете. Теперь такая анкета пропускается (`SKIP`, источник `REFUSED`, причина «ИИ отказался
  оценивать анкету: …»), а в логе — одна строка `WARN … answered without JSON (a refusal?)`. В статистике такие
  анкеты не входят в средний балл модели.
