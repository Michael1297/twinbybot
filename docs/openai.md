# OpenAI

API [OpenAI](https://platform.openai.com/) напрямую. Провайдер по умолчанию: `AI_PROVIDER=openai`, стартер Spring AI
`spring-ai-starter-model-openai`. Через него же подключаются все OpenAI-совместимые сервисы — меняется только
`OPENAI_BASE_URL`: [OpenRouter](openrouter-models.md), [BotHub](bothub.md), [Yandex AI Studio](yandex.md),
[Ollama](ollama.md), Groq, Together и другие. Общее про провайдеры — в [ai-providers.md](ai-providers.md).

## Ключ

platform.openai.com → API keys. Нужен положительный баланс: ошибка `429 insufficient_quota` /
`credit_balance_exhausted` значит, что закончились кредиты, а не что сломан бот.

## Переменные

| Переменная | Что | По умолчанию |
|---|---|---|
| `OPENAI_API_KEY` | ключ | — |
| `OPENAI_MODEL` | модель | `gpt-4o-mini` |
| `OPENAI_BASE_URL` | адрес API, без `/v1` | `https://api.openai.com` |
| `OPENAI_PROJECT` | заголовок `OpenAI-Project`: проект OpenAI или ID каталога у [Yandex](yandex.md) | пусто — не отправляется |
| `AI_CHAT_MODEL` | отдельная модель для черновиков сообщений | пусто — та же |
| `AI_MAX_TOKENS` | потолок ответа | `4096` |

### start.bat (Windows)

```bat
@echo off
rem start.bat - TwinbyBot with OpenAI
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=openai"
set /p OPENAI_API_KEY=<"%TWINBY_HOME%\openai-key.txt"
rem set "OPENAI_MODEL=gpt-4o-mini"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

### start.sh (Linux)

В `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md#linux)):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=openai
OPENAI_API_KEY=sk-...
OPENAI_MODEL=gpt-4o-mini
```

### application.yml

```yaml
spring:
  ai:
    model:
      chat: openai
    openai:
      api-key: sk-...
      chat:
        options:
          model: gpt-4o-mini
```

## Картинки

Модели OpenAI понимают изображения: с `AI_SEND_IMAGES=true` к оценке анкеты прикладывается скриншот (см.
[ai-providers.md](ai-providers.md#тонкости)).

## Кэширование запросов

OpenAI кэширует начало запроса сам, без настроек: для запросов от 1024 токенов с одинаковым началом закэшированные
токены входа стоят дешевле. Сервер ставит неизменную часть (инструкции, критерии, формат ответа) в начало, так что
при оценке анкет подряд она попадает в кэш. Подробнее — в
[ai-providers.md](ai-providers.md#кэширование-запросов-prompt-caching).

## Reasoning-модели (o-серия, gpt-5)

- Принимают только `temperature: 1`, а Spring AI по умолчанию шлёт 0.7. Добавьте в `application.yml`
  `spring.ai.openai.chat.options.temperature: 1`.
- Не принимают параметр `max_tokens`: при работе с OpenAI напрямую задайте `AI_MAX_TOKENS=` пустым. Через OpenRouter
  это не нужно.
