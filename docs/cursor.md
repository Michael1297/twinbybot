# Cursor как ИИ для бота

Сервер может оценивать анкеты и писать черновики через модели Cursor: Composer, Claude, GPT и другие модели вашего
аккаунта. У Cursor нет обычного чат-API, как у OpenAI. Его модели доступны только через агентов, поэтому TwinbyBot
работает с ними через **Cursor SDK Bridge** ([github.com/cursor/sdk-bridge](https://github.com/cursor/sdk-bridge),
[описание](https://cursor.com/docs/sdk/bridge)).

## Как это устроено

- **SDK Bridge** — отдельная программа `cursor-sdk-bridge` от Cursor: внутри неё официальный TypeScript SDK
  (`@cursor/sdk`). Наружу она даёт тот же набор вызовов по протоколу Connect на локальном порту `127.0.0.1`.
  Java-клиента у Cursor нет; клиент протокола написан в TwinbyBot (`ai/cursor/CursorBridge.java`).
- **Запуск.** Сервер запускает мост сам, при первом запросе к ИИ, и останавливает вместе с собой. Если мост упал,
  следующий запрос запускает его заново. Мост печатает в stderr строку готовности с портом и путём к файлу с токеном
  доступа; токен в лог не пишется.
- **Запрос** (оценка анкеты, черновик, проверка рекламы) — это **один локальный агент**:
  1. `CreateAgent`: модель, ключ, рабочая папка;
  2. `Send`: промпт и, если включено, скриншот;
  3. сервер читает поток событий до итогового текста;
  4. `DeleteAgent`.

  Агенту **не дают ни одного встроенного инструмента** (`tools: []`): он не читает файлы, не запускает команды и не
  ходит в интернет, а просто отвечает текстом, как чат.
- **Почему не Cloud Agents API** ([api.cursor.com](https://cursor.com/docs/cloud-agent/api/endpoints)). Он не
  требует ничего ставить, но каждый агент там поднимает облачную виртуальную машину: на каждую анкету — лишние
  секунды или десятки секунд. Локальный агент через мост отвечает без этого.

## Что нужно

1. **Ключ API Cursor.** Cursor Dashboard → Integrations → API Keys: пользовательский ключ или ключ сервисного
   аккаунта. Ключи Team Admin мост пока не принимает.
2. **Сам мост** на той машине, где работает сервер (ВМ с Tomcat или ПК с `java -jar`).
3. **Права пользователя, под которым работает Tomcat или java:** запускать мост и писать в свой домашний каталог —
   мост хранит состояние агентов в `~/.cursor/sdk-agent-store/`.

### Установка моста на Linux (ВМ с Tomcat)

Архивы — в [релизах](https://github.com/cursor/sdk-bridge/releases) (`cursor-sdk-bridge-standalone-<os>-<arch>.tar.gz`,
os: `linux` / `darwin` / `win32`, arch: `x64` / `arm64`), рядом `SHA256SUMS.txt`. Пример для v1.2.0 и x64:

```bash
cd /tmp
curl -LO https://github.com/cursor/sdk-bridge/releases/download/v1.2.0/cursor-sdk-bridge-standalone-linux-x64.tar.gz
curl -LO https://github.com/cursor/sdk-bridge/releases/download/v1.2.0/SHA256SUMS.txt
sha256sum --ignore-missing -c SHA256SUMS.txt
sudo mkdir -p /opt/cursor-sdk-bridge
sudo tar -xzf cursor-sdk-bridge-standalone-linux-x64.tar.gz -C /opt/cursor-sdk-bridge --strip-components=1
/opt/cursor-sdk-bridge/bin/cursor-sdk-bridge --help
```

Если в архиве нет общего корневого каталога (после распаковки нет `/opt/cursor-sdk-bridge/bin/`), распакуйте без
`--strip-components=1` и найдите `bin/cursor-sdk-bridge` внутри.

Другой способ: `pip install cursor-sdk` — Python-пакет Cursor кладёт `cursor-sdk-bridge` в `PATH`.

### Windows

Архив `cursor-sdk-bridge-standalone-win32-x64.tar.gz` распаковывается встроенным `tar`:

```bat
mkdir C:\cursor-sdk-bridge
tar -xzf cursor-sdk-bridge-standalone-win32-x64.tar.gz -C C:\cursor-sdk-bridge
```

Исполняемый файл — `bin\cursor-sdk-bridge.exe`.

## Настройка

| Переменная | Что | По умолчанию |
|---|---|---|
| `AI_PROVIDER` | `cursor` | — |
| `CURSOR_API_KEY` | ключ из Cursor Dashboard | — |
| `CURSOR_MODEL` | модель для оценки анкет, проверки рекламы и чтения чата: её id из списка моделей аккаунта | `composer-2` |
| `AI_CHAT_MODEL` | отдельная модель для черновиков сообщений (тот же ключ), как у других провайдеров | та же, что `CURSOR_MODEL` |
| `CURSOR_SDK_BRIDGE_BIN` | путь к `cursor-sdk-bridge` (или имя в `PATH`) | `cursor-sdk-bridge` |
| `CURSOR_WORKSPACE` | рабочая папка агентов; остаётся пустой, нужна мосту для запуска | `$TWINBY_HOME/cursor-workspace` |
| `CURSOR_TIMEOUT` | сколько ждать один ответ, потом запуск отменяется | `120s` |
| `AI_SEND_IMAGES` | прикладывать скриншот анкеты (нужна модель со зрением) | `false` |

**Какие модели есть.** При первом запросе мост запускается, и сервер пишет в лог строку
`Cursor models for this key (CURSOR_MODEL): composer-2, …` — оттуда и берётся id для `CURSOR_MODEL` и
`AI_CHAT_MODEL`. Неизвестный id мост отклоняет с ошибкой `INVALID_MODEL`.

### setenv.sh (Tomcat на Linux)

```bash
export AI_PROVIDER=cursor
export CURSOR_API_KEY=key_...
export CURSOR_MODEL=composer-2
export AI_CHAT_MODEL=claude-4.6-sonnet-thinking   # по желанию: другая модель для черновиков
export CURSOR_SDK_BRIDGE_BIN=/opt/cursor-sdk-bridge/bin/cursor-sdk-bridge
```

### start.bat (Windows, `java -jar`)

```bat
set AI_PROVIDER=cursor
set CURSOR_API_KEY=key_...
set CURSOR_MODEL=composer-2
set CURSOR_SDK_BRIDGE_BIN=C:\cursor-sdk-bridge\bin\cursor-sdk-bridge.exe
java -jar twinby-bot.jar
```

### Или в `$TWINBY_HOME/application.yml`

```yaml
spring:
  ai:
    model:
      chat: cursor
    cursor:
      api-key: key_...
      chat:
        options:
          model: composer-2
      bridge:
        bin: /opt/cursor-sdk-bridge/bin/cursor-sdk-bridge
```

## Проверка

1. Запустите сервер и откройте `/api/v1/status`: `aiProvider` должен быть `cursor`, `aiConfigured` — `true`.
2. Откройте ленту на телефоне. В логе сервера при первом запросе появятся строки:
   - `Cursor SDK Bridge 1.2.0 (protocol v1) is up at http://127.0.0.1:…` — мост запущен;
   - `Cursor models for this key (CURSOR_MODEL): …` — ключ принят, это ваши модели;
   - `Cursor (composer-2) answered in … ms` — ответ на каждый запрос.

## Ошибки и паузы

| В логе | Что значит | Что сделать |
|---|---|---|
| `Cannot start the Cursor SDK Bridge '…'` | нет файла или нет прав на запуск | проверить `CURSOR_SDK_BRIDGE_BIN` и `chmod +x`; права пользователя Tomcat |
| `The Cursor SDK Bridge exited before it was ready: …` | мост упал при старте; после двоеточия — его последние строки | обычно права на домашний каталог (`~/.cursor`) или неверные флаги |
| `… printed no ready line within 30 s` | мост не успел стартовать | первый запуск на медленной ВМ; повторится со следующим запросом |
| `UNAUTHORIZED` / `API_KEY_NOT_FOUND` | ключ не принят | новый ключ в Dashboard; не Team Admin |
| `INVALID_MODEL` | такой модели нет у аккаунта | id из строки `Cursor models for this key` |
| `HTTP 429 … (sdk error 18)` / `(sdk error 15)` | лимит частоты / агент занят | сервер сам ставит ИИ на паузу на `Retry-After` (или на минуту) |
| `HTTP 402 … (sdk error 14)` / `(sdk error 3)` | закончился лимит использования / тариф не позволяет | пополнить или сменить план; сервер ставит ИИ на паузу на 10 минут |
| `Cursor run ended ERROR: …` | модель не ответила; после двоеточия — причина | разовое — пропустится; постоянное — сменить модель |
| `… no answer within 120 s` | ответ дольше `CURSOR_TIMEOUT` | запуск отменяется; увеличить `CURSOR_TIMEOUT` или взять модель быстрее |

Пока ИИ на паузе, телефон показывает «ИИ на паузе до HH:mm: …», анкеты не оцениваются.

## Тонкости

- **Стоимость.** Запросы списываются с аккаунта Cursor по правилам вашего плана, как запросы агентов в самом
  Cursor. Сколько стоит оценка анкеты, зависит от модели; Composer обычно дешевле сторонних моделей.
- **Системного промпта нет.** У Cursor нет отдельной роли system: инструкции и анкета уходят одним сообщением,
  инструкции первыми. На качество это не влияет.
- **Хранилище агентов.** Каждый агент удаляется сразу после ответа (`DeleteAgent`), так что
  `~/.cursor/sdk-agent-store/` не растёт.
- **Остановка.** При остановке сервера мост получает `Shutdown` и завершается. Если сервер убить жёстко
  (`kill -9`), мост может остаться — `pkill -f cursor-sdk-bridge`.
- **Что проверено.** Клиент протокола проверен на заменителе моста, который повторяет
  [протокол](https://github.com/cursor/sdk-bridge/blob/main/docs/protocol.md) и
  [потоки](https://github.com/cursor/sdk-bridge/blob/main/docs/streaming.md) из документации: запуск и строка
  готовности, токен, JSON-вызовы, кадры `Send`, ошибки с `SdkErrorDetails`, скриншоты, отдельная модель для чата.
  С настоящим мостом и настоящим ключом не проверялся — если что-то не сходится, пришлите строки лога с `Cursor`.
