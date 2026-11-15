# Yandex AI Studio (YandexGPT, Alice AI)

[Yandex AI Studio](https://aistudio.yandex.ru/) (бывшие Foundation Models в Yandex Cloud) отдаёт свои модели через
OpenAI-совместимый Chat Completions API. Поэтому отдельный провайдер не нужен: сервер ходит туда через уже
встроенный `AI_PROVIDER=openai`, меняются только переменные окружения. Пересборка не нужна.

## Что подготовить в Yandex Cloud

1. **Каталог (folder).** Его ID вида `b1g…` — на странице каталога в консоли Yandex Cloud. Он нужен дважды: в имени
   модели и в заголовке `OpenAI-Project`.
2. **Сервисный аккаунт** в этом каталоге с ролью `ai.languageModels.user`.
3. **API-ключ** этого сервисного аккаунта с областью действия `yc.ai.foundationModels.execute` (в AI Studio:
   «Создать API-ключ»). Ключ показывается один раз — сохраните.
4. Платёжный аккаунт, привязанный к облаку: запросы тарифицируются в рублях.

## Переменные

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=https://ai.api.cloud.yandex.net        # без /v1: сервер сам добавит /v1/chat/completions
OPENAI_API_KEY=AQVN...                                  # API-ключ сервисного аккаунта
OPENAI_PROJECT=b1g...                                   # ID каталога → заголовок OpenAI-Project
OPENAI_MODEL=gpt://b1g.../yandexgpt-5.1                 # gpt://<ID каталога>/<модель>
AI_SEND_IMAGES=false                                    # см. «Картинки» ниже
```

То же в `$TWINBY_HOME/application.yml`, если переменные неудобны:

```yaml
spring:
  ai:
    model:
      chat: openai
    openai:
      api-key: AQVN...
      base-url: https://ai.api.cloud.yandex.net
      project-id: b1g...
      chat:
        options:
          model: gpt://b1g.../yandexgpt-5.1
```

`OPENAI_PROJECT` нужен только для Yandex: если он пуст, заголовок не отправляется, и OpenAI, OpenRouter и другие
работают как раньше.

### start.bat (Windows)

```bat
@echo off
rem start.bat - TwinbyBot with Yandex AI Studio
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=openai"
set "OPENAI_BASE_URL=https://ai.api.cloud.yandex.net"
set /p OPENAI_API_KEY=<"%TWINBY_HOME%\yandex-key.txt"
set "OPENAI_PROJECT=b1g..."
set "OPENAI_MODEL=gpt://b1g.../yandexgpt-5.1"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

### start.sh (Linux)

В `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md#linux)):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=openai
OPENAI_BASE_URL=https://ai.api.cloud.yandex.net
OPENAI_API_KEY=AQVN...
OPENAI_PROJECT=b1g...
OPENAI_MODEL=gpt://b1g.../yandexgpt-5.1
```

## Модели

Имя модели — всегда полный URI с ID каталога. Список и сроки жизни моделей меняются, актуальный — в
[документации AI Studio](https://aistudio.yandex.ru/docs/ru/ai-studio/concepts/generation/models). На ноябрь 2026:

| Модель | `OPENAI_MODEL` | Контекст |
|---|---|---|
| Alice AI LLM | `gpt://<каталог>/aliceai-llm` | 128K |
| Alice AI LLM Flash | `gpt://<каталог>/aliceai-llm-flash` | 64K |
| YandexGPT Pro 5.1 | `gpt://<каталог>/yandexgpt-5.1` | 32K |
| YandexGPT Pro 5 | `gpt://<каталог>/yandexgpt-5-pro` | 32K |
| DeepSeek V4.1 Flash | `gpt://<каталог>/deepseek-v4.1-flash` | 1M |
| Qwen3.6 35B (видит картинки) | `gpt://<каталог>/qwen3.6-35b-a3b` | 256K |

YandexGPT Lite 5 (`yandexgpt-5-lite`) и DeepSeek V4 Flash выводятся из эксплуатации 15 ноября 2026 — не берите их.

Отдельная модель для черновиков сообщений — тоже полным URI:

```bash
OPENAI_MODEL=gpt://b1g.../aliceai-llm-flash     # анкеты, экраны — дешевле
AI_CHAT_MODEL=gpt://b1g.../aliceai-llm          # тексты сообщений
```

## Картинки

Скриншот анкеты (`AI_SEND_IMAGES=true`) понимает только модель со зрением — из списка выше это Qwen3.6 35B. С
YandexGPT и Alice AI держите `AI_SEND_IMAGES=false`: анкеты оцениваются по тексту, и модель знает, что фото она не
видит.

## Проверка

```bash
curl -s -H "X-Device-Token: $TWINBY_DEVICE_TOKEN" http://localhost:8080/api/v1/status
```

Должно быть `"aiProvider":"openai"`, `"aiConfigured":true` и ваша модель в `"model"`. Ключ и каталог можно проверить
и без сервера:

```bash
curl https://ai.api.cloud.yandex.net/v1/chat/completions \
  -H "Authorization: Bearer $OPENAI_API_KEY" -H "OpenAI-Project: $OPENAI_PROJECT" -H "Content-Type: application/json" \
  -d "{\"model\":\"$OPENAI_MODEL\",\"messages\":[{\"role\":\"user\",\"content\":\"Привет\"}]}"
```

Документация Yandex показывает в cURL заголовок `Authorization: Api-Key <ключ>`, а их же пример на Python с
библиотекой OpenAI отправляет `Bearer <ключ>`; сервер, как и эта библиотека, шлёт `Bearer`.

## Ошибки

| Что видно | Причина |
|---|---|
| `HTTP 401` / `UNAUTHENTICATED` | Неверный ключ или у ключа не та область действия |
| `HTTP 403` / `PERMISSION_DENIED` | У сервисного аккаунта нет роли `ai.languageModels.user` в этом каталоге, или каталог в `OPENAI_PROJECT` и в `OPENAI_MODEL` разный |
| `HTTP 404`, модель не найдена | Опечатка в URI модели или модель снята — сверьтесь со списком в документации |
| `HTTP 429` | Квота на запросы в секунду; сервер сам делает паузу (см. статус) |

## Почему не сторонние стартеры

Смотрели два неофициальных Spring AI стартера для YandexGPT; оба не подходят:

- [Konkurent/spring-ai-starter-model-yandex-gpt](https://github.com/Konkurent/spring-ai-starter-model-yandex-gpt) —
  под Spring AI 1.1, но только версия `1.0.1-SNAPSHOT`, в Maven Central нет (собирать и ставить самим), 5 коммитов, 3
  звезды, ходит в старый собственный API `foundationModels/v1/completions`.
- [abudanov/spring-ai-yandex](https://github.com/abudanov/spring-ai-yandex) — в Maven Central есть (0.1.2), но собран
  под Spring AI `1.0.0-M3` и Spring Boot 3.3, последний коммит — ноябрь 2024; с Spring AI 1.1.8 этого проекта
  несовместим.

Официального Java/Spring SDK у Yandex нет: [yandex-ai-studio-sdk](https://github.com/yandex-cloud/yandex-ai-studio-sdk)
— библиотека для Python. OpenAI-совместимый API и встроенный стартер Spring AI закрывают всё, что нужно серверу.
