# BotHub

[BotHub](https://bothub.ru/) — российский агрегатор моделей (GPT, Claude, DeepSeek, Gemini и другие) с оплатой в
рублях. У него есть OpenAI-совместимый API (`https://openai.bothub.ru/v1/chat/completions`), поэтому отдельной
интеграции не нужно: он подключается так же, как [OpenRouter](openrouter-models.md), через `AI_PROVIDER=openai`.
Общее про провайдеры — в [ai-providers.md](ai-providers.md).

## Ключ

bothub.chat → профиль → «Для разработчиков» (`bothub.chat/profile/for-developers`) → «Добавить ключ». Списания идут
из того же баланса Caps, что и в чате BotHub (пакеты BotHub; токены не сгорают).

## Переменные

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openai.bothub.ru     # без /v1: Spring AI сам добавит /v1/chat/completions
OPENAI_API_KEY=...                            # bothub.chat → профиль → «Для разработчиков» → «Добавить ключ»
OPENAI_MODEL=gpt-4o-mini                      # имена моделей — на bothub.ru/models
# AI_CHAT_MODEL=...                           # отдельная модель для черновиков сообщений
```

Цена модели в Caps и рублях — на [bothub.ru/models](https://bothub.ru/models); какие модели доступны через API,
зависит от тарифа.

### start.bat (Windows)

```bat
@echo off
rem start.bat - TwinbyBot with BotHub
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=openai"
set "OPENAI_BASE_URL=https://openai.bothub.ru"
set /p OPENAI_API_KEY=<"%TWINBY_HOME%\bothub-key.txt"
set "OPENAI_MODEL=gpt-4o-mini"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

### start.sh (Linux)

В `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md#linux)):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openai.bothub.ru
OPENAI_API_KEY=...                   # ключ из bothub.chat/profile/for-developers
OPENAI_MODEL=gpt-4o-mini             # точное имя — на bothub.ru/models
```

## Картинки

`AI_SEND_IMAGES=true` — только для моделей со зрением.

## Что проверено

Только то, что адрес API отвечает (без ключа — `401 UNAUTHORIZED`); запрос с настоящим ключом не проверялся. Если
BotHub ответит ошибкой на `max_tokens`, задайте `AI_MAX_TOKENS=` пустым.
