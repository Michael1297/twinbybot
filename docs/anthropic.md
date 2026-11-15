# Anthropic (Claude)

API [Anthropic](https://platform.claude.com/) напрямую: `AI_PROVIDER=anthropic`, стартер Spring AI
`spring-ai-starter-model-anthropic`. Те же модели доступны и через [OpenRouter](openrouter-models.md). Общее про
провайдеры — в [ai-providers.md](ai-providers.md).

## Ключ

platform.claude.com → API keys. Ключ вида `sk-ant-...`.

## Переменные

| Переменная | Что | По умолчанию |
|---|---|---|
| `ANTHROPIC_API_KEY` | ключ | — |
| `ANTHROPIC_MODEL` | модель | `claude-opus-5-5` |
| `AI_CHAT_MODEL` | отдельная модель для черновиков сообщений | пусто — та же |
| `AI_MAX_TOKENS` | потолок ответа, с запасом под «размышления» модели | `4096` |

## Модели

| Модель | Цена, за 1M токенов (вход / выход)* |
|---|---|
| `claude-haiku-5-5` | $0.10 / $0.50 |
| `claude-sonnet-5-5` | $2 / $10 |
| `claude-opus-5-5` | $4 / $20 |

\* Актуальные цены — на сайте Anthropic. Для оценки анкет хватает Haiku; сильную модель разумно держать только для
черновиков:

```bash
ANTHROPIC_MODEL=claude-haiku-5-5        # анкеты, экраны
AI_CHAT_MODEL=claude-sonnet-5-5         # тексты сообщений
```

### start.bat (Windows)

```bat
@echo off
rem start.bat - TwinbyBot with Anthropic
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=anthropic"
set /p ANTHROPIC_API_KEY=<"%TWINBY_HOME%\anthropic-key.txt"
set "ANTHROPIC_MODEL=claude-haiku-5-5"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

### start.sh (Linux)

В `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md#linux)):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=anthropic
ANTHROPIC_API_KEY=sk-ant-...
ANTHROPIC_MODEL=claude-haiku-5-5
```

`start.sh` из device-token.md проверяет `OPENAI_API_KEY` — замените эту строку на `ANTHROPIC_API_KEY`.

### application.yml

```yaml
spring:
  ai:
    model:
      chat: anthropic
    anthropic:
      api-key: sk-ant-...
      chat:
        options:
          model: claude-haiku-5-5
```

## Картинки

Claude понимает изображения: с `AI_SEND_IMAGES=true` к оценке анкеты прикладывается скриншот.

## Кэширование запросов

Включено по умолчанию (`ANTHROPIC_CACHE=SYSTEM_ONLY`): системное сообщение — инструкции, критерии и формат ответа —
помечается `cache_control`, и в следующих запросах в течение 5 минут читается из кэша за 10 % цены входа. Запись в
кэш стоит 125 % цены входа, поэтому выгода появляется со второго запроса подряд, а при автосвайпе запросы идут
каждые несколько секунд. Минимальный кэшируемый размер на моделях 5.x — 512 токенов, системное сообщение оценки
анкеты больше. Выключить — `ANTHROPIC_CACHE=NONE`.

## Тонкости

- Текущие модели Claude отвечают 400 на `temperature` / `top_p` / `top_k`, поэтому сервер их не отправляет
  (`AnthropicOptionsFix`).
- Под «размышления» модели перед JSON-ответом заложено `max-tokens: 4096` (`AI_MAX_TOKENS`); если ответ обрывается,
  поднимите до 8192.
