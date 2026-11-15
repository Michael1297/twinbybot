# Модели OpenRouter для TwinbyBot

[OpenRouter](https://openrouter.ai) — один ключ и один счёт на сотни моделей разных компаний (DeepSeek, Google,
OpenAI, Anthropic, Qwen, Mistral…). TwinbyBot подключается к нему как к OpenAI-совместимому сервису, так что
можно держать дешёвую модель для оценки анкет и более сильную — для переписки.

> Цены и список — из `https://openrouter.ai/api/v1/models` на **4 ноября 2026**. Они меняются, а модели
> появляются и уходят: перед выбором проверьте на [openrouter.ai/models](https://openrouter.ai/models).
> Цены — в долларах за 1 млн токенов: вход / выход.

## Подключение

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openrouter.ai/api
OPENAI_API_KEY=sk-or-...            # openrouter.ai → Keys
OPENAI_MODEL=deepseek/deepseek-v4-flash      # оценка анкет, разбор экранов
AI_CHAT_MODEL=anthropic/claude-sonnet-5.5    # черновики сообщений; пусто — та же, что OPENAI_MODEL
```

Ключ: openrouter.ai → Keys. Один ключ на сотни моделей, в том числе DeepSeek, Claude, GPT, Llama и бесплатные.

**start.bat (Windows):**

```bat
@echo off
rem start.bat - TwinbyBot with OpenRouter
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=openai"
set "OPENAI_BASE_URL=https://openrouter.ai/api"
set /p OPENAI_API_KEY=<"%TWINBY_HOME%\openrouter-key.txt"
set "OPENAI_MODEL=deepseek/deepseek-v4-flash"
rem set "AI_CHAT_MODEL=anthropic/claude-sonnet-5.5"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

**start.sh (Linux)** — в `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md#linux)):

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openrouter.ai/api
OPENAI_API_KEY=sk-or-...
OPENAI_MODEL=deepseek/deepseek-v4-flash
```

Общее про провайдеры, картинки и `AI_MAX_TOKENS` — в [ai-providers.md](ai-providers.md). Проверка:
`GET /api/v1/status` покажет `"model"` и `"chatModel"`, на странице статистики — в шапке.

## Сколько это стоит у бота

Оценка анкеты — примерно 1000 токенов на вход и 100 на выход, черновик сообщения — около 1500 и 120.
Отсюда столбцы «1000 анкет» и «100 черновиков» ниже. У моделей с «мышлением» (reasoning) к выходу добавляются
токены размышлений, поэтому реальный счёт у них бывает в разы выше расчётного.

OpenRouter перед запросом проверяет, хватит ли баланса на **максимальный** ответ (`max_tokens`). Сервер
отправляет потолок `AI_MAX_TOKENS` (по умолчанию 4096), поэтому запросы проходят и при небольшом остатке.
Ошибка `HTTP 402 … requires more credits, or fewer max_tokens` значит, что баланса не хватает даже на этот
потолок: пополните счёт (или временно уменьшите `AI_MAX_TOKENS`, например до 2048).

Вторая ошибка 402 — `in_flight_budget_exhausted` («would exceed your available credits given your current in-flight
requests»): OpenRouter резервирует цену каждого незавершённого запроса, и при маленьком балансе параллельные
запросы не помещаются. Поэтому сервер отправляет запросы к ИИ строго по одному.

После любого отказа 402 или 429 сервер ставит запросы к ИИ на паузу: на время из `Retry-After`, если OpenRouter его
прислал, иначе на 10 минут при нехватке кредитов и на минуту при 429. Пока пауза, анкеты не оценивают и не свайпают.
На телефоне в строке состояния и в `/api/v1/status` (`aiPause`) видно «ИИ на паузе до 22:18: …». В лог уходит одна
ошибка на паузу, а не по одной на каждую анкету. Лечится это пополнением баланса: после паузы бот продолжит сам.

## Дешёвые — для оценки анкет (меньше $0.2 за 1000 анкет)

| Модель (`OPENAI_MODEL`) | Цена, вход / выход | 1000 анкет | 100 черновиков | Картинки | temperature |
|---|---|---|---|---|---|
| `z-ai/glm-5.3-flash` | $0.027 / $0.10 | $0.04 | $0.005 | да | да |
| `qwen/qwen3.7-flash` | $0.03 / $0.13 | $0.04 | $0.006 | да | да |
| `openai/gpt-5-nano` | $0.05 / $0.40 | $0.09 | $0.012 | да | нет |
| `deepseek/deepseek-v4.1-flash` | $0.045 / $0.50 | $0.10 | $0.013 | да | да |
| `mistralai/mistral-small-3.2-24b-instruct` | $0.075 / $0.20 | $0.10 | $0.014 | да | да |
| `deepseek/deepseek-v4-flash` | $0.091 / $0.18 | $0.11 | $0.016 | нет | да |
| `google/gemini-2.5-flash-lite` | $0.10 / $0.40 | $0.14 | $0.020 | да | да |
| `anthropic/claude-haiku-5.5` | $0.10 / $0.50 | $0.15 | $0.021 | да | нет |
| `openai/gpt-6-luna` | $0.10 / $0.50 | $0.15 | $0.021 | да | нет |

Для оценки анкеты (короткий JSON с вердиктом) этого класса обычно хватает. Начните с одной из них и посмотрите
на странице статистики, устраивают ли причины лайков и пропусков.

## Средние — баланс цены и качества текста

| Модель | Цена, вход / выход | 1000 анкет | 100 черновиков | Картинки | temperature |
|---|---|---|---|---|---|
| `openai/gpt-4o-mini` (как сейчас по умолчанию) | $0.15 / $0.60 | $0.21 | $0.030 | да | да |
| `deepseek/deepseek-v3.2` | $0.26 / $0.38 | $0.30 | $0.044 | нет | да |
| `google/gemini-3.1-flash-lite` | $0.25 / $1.50 | $0.40 | $0.056 | да | да |
| `qwen/qwen3.7-plus` | $0.32 / $1.28 | $0.45 | $0.063 | да | да |
| `openai/gpt-5-mini` | $0.25 / $2.00 | $0.45 | $0.062 | да | нет |
| `google/gemini-3-flash-preview` | $0.50 / $3.00 | $0.80 | $0.11 | да | да |
| `openai/gpt-5.4-mini` | $0.75 / $4.50 | $1.20 | $0.17 | да | нет |
| `google/gemini-3.8-flash` | $0.83 / $4.13 | $1.24 | $0.17 | да | да |
| `x-ai/grok-4.3` | $1.25 / $2.50 | $1.50 | $0.22 | да | да |
| `deepseek/deepseek-v4-pro` | $1.60 / $3.20 | $1.92 | $0.28 | нет | да |

## Дорогие — для черновиков (`AI_CHAT_MODEL`)

Черновиков намного меньше, чем анкет, поэтому сильная модель для переписки обходится недорого даже по таким ценам.

| Модель (`AI_CHAT_MODEL`) | Цена, вход / выход | 100 черновиков | Картинки | temperature |
|---|---|---|---|---|
| `anthropic/claude-sonnet-5.5` | $2 / $10 | $0.42 | да | нет |
| `google/gemini-4-argon` | $2 / $10 | $0.42 | да | да |
| `openai/gpt-6-sol` | $2 / $10 | $0.42 | да | нет |
| `anthropic/claude-opus-5.5` | $4 / $20 | $0.84 | да | нет |

Модели `*-pro` по $15–30 за 1 млн входных токенов и выше (`openai/gpt-5.5-pro` и подобные) для бота избыточны.

## Готовые сочетания

| Задача | `OPENAI_MODEL` | `AI_CHAT_MODEL` |
|---|---|---|
| Минимум денег | `deepseek/deepseek-v4-flash` | — (та же) |
| Дёшево, со зрением на будущее | `google/gemini-2.5-flash-lite` | `google/gemini-3-flash-preview` |
| Дёшевая оценка, сильная переписка | `deepseek/deepseek-v4-flash` | `anthropic/claude-sonnet-5.5` |
| Всё в одном семействе | `anthropic/claude-haiku-5.5` | `anthropic/claude-sonnet-5.5` |

## Что значат столбцы

- **Картинки** — модель принимает изображения. Нужно, если включить оценку анкет по фото: сервис «TwinbyBot:
  скриншоты анкет» на телефоне и `AI_SEND_IMAGES=true` на сервере (см. [ai-providers.md](ai-providers.md)).
  Снимок добавляет к запросу порядка 1–2 тыс. входных токенов, так что «1000 анкет» в таблицах вырастает
  примерно в 2–3 раза. С моделью без зрения держите `AI_SEND_IMAGES=false`.
- **temperature** — принимает ли модель этот параметр. Spring AI по умолчанию отправляет `temperature: 0.7`;
  OpenRouter отбрасывает параметры, которые модель не поддерживает, так что работают и модели с «нет». Ошибка
  возможна только при прямом подключении к OpenAI (`OPENAI_BASE_URL` по умолчанию) с моделями GPT-5 и новее —
  тогда добавьте `spring.ai.openai.chat.options.temperature: 1` в `$TWINBY_HOME/application.yml`.
- **Бесплатные** модели с суффиксом `:free` (например, `google/gemma-4-31b-it:free`) тоже есть, но у них жёсткие
  лимиты запросов в минуту и день — для постоянной работы бота не годятся, разве что попробовать.
- Ответ бот разбирает из текста (JSON по описанию схемы в запросе), поэтому особая поддержка structured output
  от модели не нужна — но совсем маленькие модели иногда ломают JSON; тогда в логе будет
  `returned JSON that does not match`, а на телефоне — «ИИ недоступен».
