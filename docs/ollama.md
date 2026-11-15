# Локальная модель (Ollama)

[Ollama](https://ollama.com/) запускает открытые модели на своей машине: бесплатно и без отправки анкет наружу, но
нужна машина, которая потянет модель (для 7B — порядка 8 ГБ памяти, лучше с видеокартой). У Ollama есть
OpenAI-совместимый API, поэтому подключается через `AI_PROVIDER=openai`. Общее про провайдеры — в
[ai-providers.md](ai-providers.md).

## Переменные

```bash
AI_PROVIDER=openai
OPENAI_BASE_URL=http://localhost:11434        # адрес машины с Ollama, без /v1
OPENAI_API_KEY=ollama                         # Ollama ключ не проверяет, но пустым он быть не должен
OPENAI_MODEL=qwen2.5:7b                       # модель, скачанная командой ollama pull
```

Модель скачивается заранее:

```bash
ollama pull qwen2.5:7b
```

Если Ollama на другой машине, она должна слушать не только localhost: `OLLAMA_HOST=0.0.0.0` на той машине.

### start.bat (Windows)

```bat
@echo off
rem start.bat - TwinbyBot with a local Ollama
setlocal
set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set "AI_PROVIDER=openai"
set "OPENAI_BASE_URL=http://localhost:11434"
set "OPENAI_API_KEY=ollama"
set "OPENAI_MODEL=qwen2.5:7b"
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

## Тонкости

- Маленькие модели хуже держат формат: бот ждёт ответ в JSON, и модель 7B иногда отвечает текстом. Такой ответ
  сервер считает отказом модели и пропускает анкету (`SKIP`, источник `REFUSED`, в логе
  `answered without JSON`). Если это часто, возьмите модель крупнее.
- Ответ на слабой машине может идти дольше 90 секунд — тогда запрос обрывается по таймауту
  (`spring.http.client.read-timeout`).
- Картинки (`AI_SEND_IMAGES=true`) — только для моделей со зрением (например `qwen2.5vl`).
