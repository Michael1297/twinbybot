# DeepSeek

Собственный API [DeepSeek](https://platform.deepseek.com/) — самый дешёвый из встроенных провайдеров. Подключён
стартером Spring AI `spring-ai-starter-model-deepseek`, выбирается `AI_PROVIDER=deepseek`. Общее про провайдеры —
в [ai-providers.md](ai-providers.md).

## Ключ

platform.deepseek.com → API keys. Баланс пополняется картой; ключ вида `sk-...`.

## Переменные

| Переменная | Что | По умолчанию |
|---|---|---|
| `DEEPSEEK_API_KEY` | ключ | — |
| `DEEPSEEK_MODEL` | модель | `deepseek-chat` |
| `AI_CHAT_MODEL` | отдельная модель для черновиков сообщений | пусто — та же |
| `AI_MAX_TOKENS` | потолок ответа | `4096` |

### start.bat (Windows)

Ключ, как и токен устройства, лучше держать в отдельном файле (см. [device-token.md](device-token.md)):

```bat
@echo off
rem start.bat - TwinbyBot with DeepSeek
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=deepseek"
set /p DEEPSEEK_API_KEY=<"%TWINBY_HOME%\deepseek-key.txt"
rem set "DEEPSEEK_MODEL=deepseek-chat"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

### start.sh (Linux)

В `~/.config/twinby-bot/env`, который читает `start.sh` из [device-token.md](device-token.md#linux):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=deepseek
DEEPSEEK_API_KEY=sk-...
```

`start.sh` из device-token.md проверяет `OPENAI_API_KEY` — замените эту строку на `DEEPSEEK_API_KEY`.

### application.yml

В `$TWINBY_HOME/application.yml`:

```yaml
spring:
  ai:
    model:
      chat: deepseek
    deepseek:
      api-key: sk-...
      chat:
        options:
          model: deepseek-chat
```

## Картинки

Собственный API DeepSeek изображения не принимает: держите `AI_SEND_IMAGES=false`, анкеты оцениваются по тексту.
Если нужны и фото, и модели DeepSeek — берите их через [OpenRouter](openrouter-models.md) с моделью со зрением или
другого провайдера.

## Кэширование запросов

DeepSeek кэширует одинаковое начало запросов сам (на диске), без настроек; токены входа из кэша стоят заметно
дешевле. Сервер ставит неизменную часть запроса (инструкции, критерии, формат ответа) в начало, так что при оценке
анкет подряд она попадает в кэш. Подробнее — в [ai-providers.md](ai-providers.md#кэширование-запросов-prompt-caching).

## Проверка

```bash
curl -H "X-Device-Token: $TWINBY_DEVICE_TOKEN" http://localhost:8080/api/v1/status
# {"aiProvider":"deepseek","aiConfigured":true,"model":"deepseek-chat", ...}
```

Кончились деньги на балансе — телефон получает уведомление «ИИ недоступен» с текстом ошибки, а запросы к ИИ
встают на паузу (см. [ai-providers.md](ai-providers.md#тонкости)).
