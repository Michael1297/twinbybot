# Провайдеры ИИ

Сервер работает с моделью через [Spring AI](https://docs.spring.io/spring-ai/reference/) — это стандартный
для Spring фреймворк над разными LLM. В сборку входят провайдеры OpenAI, Anthropic, DeepSeek, GigaChat (стартер
Сбера [spring-ai-gigachat](https://github.com/ai-forever/spring-ai-gigachat)) и Cursor (через его SDK Bridge);
любой OpenAI-совместимый сервис подключается через `openai`. **Отвечает один**, его выбирает переменная
`AI_PROVIDER`. Переключение — смена переменных и перезапуск, пересборка не нужна.

Настройка каждого — ключ, переменные, примеры `start.bat` / `start.sh`, особенности — в отдельном файле:

| Провайдер | `AI_PROVIDER` | Модель по умолчанию | Картинки | Цена* | Настройка |
|---|---|---|---|---|---|
| DeepSeek | `deepseek` | `deepseek-chat` | нет | самый дешёвый | [deepseek.md](deepseek.md) |
| OpenAI | `openai` (по умолчанию) | `gpt-4o-mini` | да | дёшево | [openai.md](openai.md) |
| Anthropic (Claude) | `anthropic` | `claude-opus-5-5` | да | Haiku $0.10 / $0.50, Opus $4 / $20 за 1M токенов | [anthropic.md](anthropic.md) |
| GigaChat (Сбер) | `gigachat` | `GigaChat-2` | не проверено | в рублях, у физлиц бесплатный лимит | [gigachat.md](gigachat.md) |
| Cursor | `cursor` | `composer-2` | не проверено | по плану Cursor; нужен SDK Bridge рядом с сервером | [cursor.md](cursor.md) |
| OpenRouter | `openai` + `OPENAI_BASE_URL` | своя модель | зависит от модели | сотни моделей, один счёт | [openrouter-models.md](openrouter-models.md) |
| BotHub | `openai` + `OPENAI_BASE_URL` | своя модель | зависит от модели | в рублях | [bothub.md](bothub.md) |
| Yandex AI Studio | `openai` + `OPENAI_BASE_URL`, `OPENAI_PROJECT` | `gpt://<каталог>/…` | только Qwen3.6 | в рублях | [yandex.md](yandex.md) |
| Ollama (локально) | `openai` + `OPENAI_BASE_URL` | своя модель | только модели со зрением | бесплатно, своё железо | [ollama.md](ollama.md) |

Так же через `openai` + `OPENAI_BASE_URL` подключаются Groq, Together и другие OpenAI-совместимые сервисы.

\* Актуальные цены — на сайтах провайдеров. Для оценки анкеты и короткого черновика хватает самых дешёвых
моделей; на одну анкету уходит порядка 1–2 тыс. токенов. Список моделей OpenRouter с ценами и расчётом на 1000
анкет — [openrouter-models.md](openrouter-models.md).

## Как задавать переменные

Ключи — так же, как токен устройства, лучше хранить в отдельных файлах: `start.bat` на Windows читает их через
`set /p`, `start.sh` на Linux — из `~/.config/twinby-bot/env` (см. [device-token.md](device-token.md)). Готовые
примеры — в файле провайдера. `start.sh` из device-token.md проверяет `OPENAI_API_KEY`: для других провайдеров
замените эту строку на нужный ключ.

Вместо переменных можно задать всё в `$TWINBY_HOME/application.yml` (подхватывается сам, см. README) — пример тоже в
файле провайдера.

## Отдельная модель для переписки

`AI_CHAT_MODEL` — модель только для черновиков сообщений (первое сообщение и ответы). Оценка анкет, разбор экранов
и проверка рекламы идут на основную модель (`OPENAI_MODEL` / `ANTHROPIC_MODEL` / `DEEPSEEK_MODEL` /
`GIGACHAT_MODEL`). Провайдер и ключ общие, меняется только имя модели. Пусто — черновики пишет та же модель, что и
остальное.

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=https://openrouter.ai/api
OPENAI_MODEL=deepseek/deepseek-v4-flash        # дёшево: анкеты, экраны
AI_CHAT_MODEL=anthropic/claude-sonnet-5.5      # дороже: тексты сообщений
```

Черновиков на порядки меньше, чем оценённых анкет, поэтому сильная модель для переписки почти не влияет на счёт.
Какая модель сейчас пишет черновики — `"chatModel"` в `GET /api/v1/status` и в шапке страницы статистики.

## Проверка

```bash
curl -H "X-Device-Token: $TWINBY_DEVICE_TOKEN" http://localhost:8080/api/v1/status
# {"aiProvider":"deepseek","aiConfigured":true,"model":"deepseek-chat", ...}
```

`aiConfigured: false` — ключ для выбранного провайдера не задан. Ошибки провайдера (нет денег, неверный ключ,
лимит) телефон получает уведомлением «ИИ недоступен» с текстом ошибки, а в логе сервера —
`Scoring failed for …` / `Drafting failed for …`.

## Тонкости

- **Картинки (оценка анкет по фото).** Нужны две вещи: на телефоне включён сервис «TwinbyBot: скриншоты
  анкет» (Android 11+), на сервере — `AI_SEND_IMAGES=true`. Тогда к оценке анкеты прикладывается снимок экрана
  (JPEG до 720 px, обычно 50–100 КБ). Модель должна понимать изображения — какие понимают, сказано в таблице выше.
  Картинка добавляет к запросу порядка 1–2 тыс. входных токенов. Без снимка анкета оценивается по тексту, и модель
  знает, что фото она не видит.
- **Потолок ответа — `AI_MAX_TOKENS`** (по умолчанию 4096, для всех провайдеров). Ответы бота — короткий JSON
  на сотни токенов, но без потолка OpenRouter резервирует под ответ максимум модели (16 000 и больше) и при
  небольшом балансе отказывает: `HTTP 402 … You requested up to 16000 tokens, but can only afford 14005`.
  Reasoning-моделям, которые долго «думают» и обрывают JSON, поднимите до 8192. Особенности OpenAI o-серии и
  Claude — в [openai.md](openai.md) и [anthropic.md](anthropic.md).
- **Повторы.** Временные ошибки (5xx, таймаут) повторяются один раз; ответ ждём до 90 секунд
  (`spring.http.client.read-timeout`).
- **Пауза после отказа.** После HTTP 402/429 запросы к ИИ на время ставятся на паузу, см.
  [openrouter-models.md](openrouter-models.md).
- **Только один провайдер за раз.** Автоматического переключения на запасной провайдер, если у основного
  кончились деньги, пока нет.
