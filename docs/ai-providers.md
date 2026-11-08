# Провайдеры ИИ

Сервер работает с моделью через [Spring AI](https://docs.spring.io/spring-ai/reference/) — это стандартный
для Spring фреймворк над разными LLM. В сборку уже входят три провайдера; **отвечает один**, его выбирает
переменная `AI_PROVIDER`. Переключение — смена переменных и перезапуск, пересборка не нужна.

| `AI_PROVIDER` | Ключ | Модель (переменная, по умолчанию) | Картинки | Цена* |
|---|---|---|---|---|
| `deepseek` | `DEEPSEEK_API_KEY` | `DEEPSEEK_MODEL`, `deepseek-chat` | нет | самый дешёвый |
| `openai` (по умолчанию) | `OPENAI_API_KEY` | `OPENAI_MODEL`, `gpt-4o-mini` | да | дёшево |
| `anthropic` | `ANTHROPIC_API_KEY` | `ANTHROPIC_MODEL`, `claude-opus-5-5` | да | `claude-haiku-5-5`: $0.10 / $0.50, `claude-sonnet-5-5`: $2 / $10, `claude-opus-5-5`: $4 / $20 за 1M токенов (вход / выход) |
| `openai` + `OPENAI_BASE_URL` | ключ того сервиса | его имя модели | зависит | любой OpenAI-совместимый: OpenRouter, Groq, Together, локальная Ollama … |

\* Актуальные цены — на сайтах провайдеров. Для оценки анкеты и короткого черновика хватает самых дешёвых
моделей; на одну анкету уходит порядка 1–2 тыс. токенов. Список моделей OpenRouter с ценами и расчётом на 1000
анкет — [openrouter-models.md](openrouter-models.md).

## Отдельная модель для переписки

`AI_CHAT_MODEL` — модель только для черновиков сообщений (первое сообщение и ответы). Оценка анкет, разбор экранов
и проверка рекламы идут на основную модель (`OPENAI_MODEL` / `ANTHROPIC_MODEL` / `DEEPSEEK_MODEL`). Провайдер и
ключ общие, меняется только имя модели. Пусто — черновики пишет та же модель, что и остальное.

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openrouter.ai/api
OPENAI_MODEL=deepseek/deepseek-v4-flash        # дёшево: анкеты, экраны
AI_CHAT_MODEL=anthropic/claude-sonnet-5.5      # дороже: тексты сообщений
```

Черновиков на порядки меньше, чем оценённых анкет, поэтому сильная модель для переписки почти не влияет на счёт.
Какая модель сейчас пишет черновики — `"chatModel"` в `GET /api/v1/status` и в шапке страницы статистики.

Проверить, что выбрано и задан ли ключ:

```bash
curl -H "X-Device-Token: $TWINBY_DEVICE_TOKEN" http://localhost:8080/api/v1/status
# {"aiProvider":"deepseek","aiConfigured":true,"model":"deepseek-chat", ...}
```

`aiConfigured: false` — ключ для выбранного провайдера не задан. Ошибки провайдера (нет денег, неверный ключ,
лимит) телефон получает уведомлением «ИИ недоступен» с текстом ошибки, а в логе сервера —
`Scoring failed for …` / `Drafting failed for …`.

## Где взять ключ

| Провайдер | Где | Заметки |
|---|---|---|
| DeepSeek | platform.deepseek.com → API keys | Пополнение баланса картой; ключ вида `sk-...` |
| OpenAI | platform.openai.com → API keys | Нужен положительный баланс: ошибка `429 insufficient_quota` / `credit_balance_exhausted` — закончились кредиты, а не сломан бот |
| Anthropic | platform.claude.com → API keys | Ключ вида `sk-ant-...` |
| OpenRouter | openrouter.ai → Keys | Один ключ на сотни моделей, в том числе DeepSeek, Claude, GPT, Llama и бесплатные |

**Cursor** отдельного API для своих моделей не даёт: подписка Cursor работает только внутри редактора, и
подключить её к серверу нельзя. Те же модели (Claude, GPT) доступны напрямую через ключи Anthropic/OpenAI
или через OpenRouter.

## Примеры: start.bat (Windows)

Ключи — так же, как токен устройства, лучше хранить в отдельных файлах
(см. [device-token.md](device-token.md)). Ниже — только то, что отличается для провайдеров.

**DeepSeek:**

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

**Anthropic (дешёвая модель Haiku):**

```bat
set "AI_PROVIDER=anthropic"
set /p ANTHROPIC_API_KEY=<"%TWINBY_HOME%\anthropic-key.txt"
set "ANTHROPIC_MODEL=claude-haiku-5-5"
```

**OpenRouter (через OpenAI-совместимый режим):**

```bat
set "AI_PROVIDER=openai"
set "OPENAI_BASE_URL=https://openrouter.ai/api"
set /p OPENAI_API_KEY=<"%TWINBY_HOME%\openrouter-key.txt"
set "OPENAI_MODEL=deepseek/deepseek-chat"
```

## Примеры: start.sh (Linux)

Переменные — в файле `~/.config/twinby-bot/env`, который читает `start.sh` из
[device-token.md](device-token.md#linux):

**DeepSeek:**

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=deepseek
DEEPSEEK_API_KEY=sk-...
```

**Anthropic:**

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=anthropic
ANTHROPIC_API_KEY=sk-ant-...
ANTHROPIC_MODEL=claude-haiku-5-5
```

**OpenRouter:**

```bash
TWINBY_DEVICE_TOKEN=...
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openrouter.ai/api
OPENAI_API_KEY=sk-or-...
OPENAI_MODEL=deepseek/deepseek-chat
```

**Локальная Ollama** (бесплатно, но нужна машина, которая потянет модель):

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=http://localhost:11434
OPENAI_API_KEY=ollama
OPENAI_MODEL=qwen2.5:7b
```

`start.sh` из [device-token.md](device-token.md) проверяет `OPENAI_API_KEY`; для других провайдеров уберите
эту строку или замените на нужный ключ.

## То же через application.yml

В `$TWINBY_HOME/application.yml` (подхватывается сам, см. README):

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

## Тонкости

- **Картинки (оценка анкет по фото).** Нужны две вещи: на телефоне включён сервис «TwinbyBot: скриншоты
  анкет» (Android 11+), на сервере — `AI_SEND_IMAGES=true`. Тогда к оценке анкеты прикладывается снимок экрана
  (JPEG до 720 px, обычно 50–100 КБ). Модель должна понимать изображения: OpenAI, Anthropic и большинство
  моделей OpenRouter — да, собственный API DeepSeek — нет (с ним оставьте `false`). Картинка добавляет к запросу
  порядка 1–2 тыс. входных токенов. Без снимка анкета оценивается по тексту, как раньше.
- **Claude.** Текущие модели Claude отвечают 400 на `temperature` / `top_p` / `top_k`, поэтому сервер их не
  отправляет (`AnthropicOptionsFix`). Под «размышления» модели заложено `max-tokens: 4096` (`AI_MAX_TOKENS`).
- **Потолок ответа — `AI_MAX_TOKENS`** (по умолчанию 4096, для всех провайдеров). Ответы бота — короткий JSON
  на сотни токенов, но без потолка OpenRouter резервирует под ответ максимум модели (16 000 и больше) и при
  небольшом балансе отказывает: `HTTP 402 … You requested up to 16000 tokens, but can only afford 14005`.
  Reasoning-моделям, которые долго «думают» и обрывают JSON, поднимите до 8192. Для o-серии и gpt-5 OpenAI
  напрямую (не через OpenRouter) задайте `AI_MAX_TOKENS=` пустым: они не принимают параметр `max_tokens`.
- **Reasoning-модели OpenAI** (o-серия и подобные) принимают только `temperature: 1`, а Spring AI по умолчанию
  шлёт 0.7. Для них добавьте `spring.ai.openai.chat.options.temperature: 1` в `application.yml`.
- **Повторы.** Временные ошибки (5xx, таймаут) повторяются один раз; ответ ждём до 90 секунд
  (`spring.http.client.read-timeout`).
- **Только один провайдер за раз.** Автоматического переключения на запасной провайдер, если у основного
  кончились деньги, пока нет.
