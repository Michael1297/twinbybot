# Токен устройства (`TWINBY_DEVICE_TOKEN`)

## Что это

Токен устройства — это пароль между телефоном и сервером. Его **не нужно нигде получать**:
вы придумываете (генерируете) его сами и вписываете **одну и ту же строку** в два места:

1. на сервере — в переменную окружения `TWINBY_DEVICE_TOKEN` (или в настройку `twinby.device-token`);
2. в приложении TwinbyBot на телефоне — в поле «Токен устройства».

Телефон отправляет токен в заголовке `X-Device-Token` с каждым запросом, сервер сверяет его и без совпадения
отвечает `401`. Сервер торчит в интернет, поэтому токен должен быть длинным и случайным:
**минимум 24 символа**. Если его нет или он короче, сервер не запускается:

```
java.lang.IllegalStateException: twinby.device-token (TWINBY_DEVICE_TOKEN) must be set to at least 24 characters
```

Дальше — по шагам для Windows и для Linux: сгенерировать → сохранить на сервере → запустить → ввести на телефоне
→ проверить.

---

## Windows

### 1. Сгенерировать токен

Любой из способов; результат — строка из 48 символов `0-9a-f`.

**PowerShell** (есть в любой Windows, «Пуск» → `powershell`):

```powershell
$b = New-Object byte[] 24
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
-join ($b | ForEach-Object { $_.ToString('x2') })
```

**Git Bash** (ставится вместе с Git for Windows):

```bash
openssl rand -hex 24
```

**Python**, если установлен:

```bat
python -c "import secrets; print(secrets.token_hex(24))"
```

> Не придумывайте токен «из головы» и не используйте онлайн-генераторы паролей — только локальная команда.

### 2. Сохранить на сервере

Выберите **один** способ.

#### Вариант A — файл с токеном + `start.bat` (рекомендуется для `java -jar`)

Токен хранится в отдельном файле, а `start.bat` его читает. Так секрет не попадает в скрипт, который легко
случайно закоммитить или переслать.

1. Создайте папку `%USERPROFILE%\twinby-bot` (например `C:\Users\Иван\twinby-bot`) — там же сервер держит
   базу `twinby-bot.db`.
2. Сохраните токен в `%USERPROFILE%\twinby-bot\token.txt` **одной строкой, без пробелов и пустых строк**.
   Из PowerShell это можно сделать сразу при генерации:

   ```powershell
   $dir = "$env:USERPROFILE\twinby-bot"; New-Item -ItemType Directory -Force $dir | Out-Null
   $b = New-Object byte[] 24; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
   -join ($b | ForEach-Object { $_.ToString('x2') }) | Set-Content -NoNewline -Encoding ascii "$dir\token.txt"
   Get-Content "$dir\token.txt"     # покажет токен, чтобы ввести его на телефоне
   ```

3. Так же сохраните ключ OpenAI в `%USERPROFILE%\twinby-bot\openai-key.txt` (для DeepSeek, Anthropic и
   других провайдеров — см. [ai-providers.md](ai-providers.md)).
4. Ограничьте доступ к файлам только своей учётной записью:

   ```bat
   icacls "%USERPROFILE%\twinby-bot\token.txt" /inheritance:r /grant:r "%USERNAME%:R"
   icacls "%USERPROFILE%\twinby-bot\openai-key.txt" /inheritance:r /grant:r "%USERNAME%:R"
   ```

5. Положите рядом с `twinby-bot.jar` файл **`start.bat`**:

```bat
@echo off
rem start.bat - runs TwinbyBot on Windows. Put it next to twinby-bot.jar.
rem Secrets are read from files in %USERPROFILE%\twinby-bot, see docs/device-token.md.
setlocal

set "TWINBY_HOME=%USERPROFILE%\twinby-bot"
set /p TWINBY_DEVICE_TOKEN=<"%TWINBY_HOME%\token.txt"
set /p OPENAI_API_KEY=<"%TWINBY_HOME%\openai-key.txt"
rem set "OPENAI_MODEL=gpt-4o-mini"
set "PORT=8080"

if not defined TWINBY_DEVICE_TOKEN (
    echo TWINBY_DEVICE_TOKEN is empty: put the token into %TWINBY_HOME%\token.txt
    pause
    exit /b 1
)

cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

Запуск — двойным щелчком по `start.bat` или из `cmd`. Окно не закрывайте: в нём работает сервер.

> Комментарии в `.bat` — по-английски не случайно: `cmd` читает файл в кодировке консоли (cp866), и
> русский текст превращается в кракозябры. Если нужен русский — сохраните файл в UTF-8 и добавьте
> `chcp 65001 >nul` второй строкой.

#### Вариант B — токен прямо в `start.bat`

Проще, но секреты лежат в скрипте. Подходит, если `start.bat` никуда не копируется и не коммитится.

```bat
@echo off
rem start.bat - runs TwinbyBot on Windows. Contains secrets: do not commit or share this file.
setlocal

set "TWINBY_DEVICE_TOKEN=paste-the-48-character-token-here"
set "OPENAI_API_KEY=sk-paste-your-key-here"
set "PORT=8080"

cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

Пишите именно `set "ИМЯ=значение"` — с кавычками вокруг всего выражения: так в значение не попадут
лишние пробелы в конце строки (частая причина ошибки «меньше 24 символов» или `401`).

#### Вариант C — переменная окружения пользователя Windows

Токен задаётся один раз и виден всем программам, запущенным от вашего пользователя:

```bat
setx TWINBY_DEVICE_TOKEN "paste-the-48-character-token-here"
setx OPENAI_API_KEY "sk-paste-your-key-here"
```

`setx` действует только на **новые** окна `cmd`/PowerShell и на перезапущенную IntelliJ — в текущем окне
переменной ещё нет. То же самое через интерфейс: «Пуск» → «Изменение переменных среды для вашей учётной
записи» → «Создать…».

После этого `start.bat` может быть совсем коротким:

```bat
@echo off
cd /d "%~dp0"
java -jar twinby-bot.jar
pause
```

#### Вариант D — `application.yml` в `%USERPROFILE%\twinby-bot`

Сервер сам читает `%USERPROFILE%\twinby-bot\application.yml` (точнее `%TWINBY_HOME%\application.yml`), если
файл есть:

```yaml
twinby:
  device-token: paste-the-48-character-token-here
  openai:
    api-key: sk-paste-your-key-here
```

#### Запуск из IntelliJ IDEA

Run → Edit Configurations… → `TwinbyBotApplication` → поле **Environment variables** →
`TWINBY_DEVICE_TOKEN=...;OPENAI_API_KEY=...`. Либо используйте вариант C или D — IntelliJ их тоже увидит
(после перезапуска IDE для варианта C).

#### Tomcat на Windows

- **Tomcat, запущенный через `bin\startup.bat`**: создайте `%CATALINA_BASE%\bin\setenv.bat`:

  ```bat
  @echo off
  rem setenv.bat - read by catalina.bat on every start.
  set "TWINBY_HOME=C:\twinby-bot"
  set /p TWINBY_DEVICE_TOKEN=<"C:\twinby-bot\token.txt"
  set /p OPENAI_API_KEY=<"C:\twinby-bot\openai-key.txt"
  ```

- **Tomcat как служба Windows** (`Tomcat10` в `services.msc`): служба **не читает** `setenv.bat`.
  Откройте `bin\tomcat10w.exe` (или `Tomcat10w.exe //ES//Tomcat10`) → вкладка **Java** → в конец **Java Options**
  добавьте по одной строке:

  ```
  -DTWINBY_HOME=C:\twinby-bot
  -Dtwinby.device-token=paste-the-48-character-token-here
  -Dtwinby.openai.api-key=sk-paste-your-key-here
  ```

  Служба обычно работает от `LocalSystem`, у которого «домашняя папка» —
  `C:\Windows\System32\config\systemprofile`, поэтому `TWINBY_HOME` задайте явно, как выше.
  Перезапустите службу.

---

## Linux

### 1. Сгенерировать токен

```bash
openssl rand -hex 24
```

Если `openssl` нет:

```bash
head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n'; echo
# или
python3 -c "import secrets; print(secrets.token_hex(24))"
```

### 2. Сохранить на сервере

Выберите **один** способ.

#### Вариант A — файл `env` + `start.sh` (рекомендуется для `java -jar`)

1. Создайте файл с секретами, доступный только вам:

   ```bash
   mkdir -p ~/.config/twinby-bot
   umask 077
   cat > ~/.config/twinby-bot/env <<EOF
   TWINBY_DEVICE_TOKEN=$(openssl rand -hex 24)
   OPENAI_API_KEY=sk-paste-your-key-here
   EOF
   chmod 600 ~/.config/twinby-bot/env
   grep TWINBY_DEVICE_TOKEN ~/.config/twinby-bot/env   # покажет токен, чтобы ввести его на телефоне
   ```

   Файл `env` — это строки `ИМЯ=значение`, без `export`, без кавычек и без пробелов вокруг `=`.

2. Положите рядом с `twinby-bot.jar` файл **`start.sh`**:

```bash
#!/usr/bin/env bash
# start.sh - runs TwinbyBot on Linux. Put it next to twinby-bot.jar.
# Secrets are read from ~/.config/twinby-bot/env (chmod 600), see docs/device-token.md.
set -euo pipefail
cd "$(dirname "$0")"

ENV_FILE="${TWINBY_ENV_FILE:-$HOME/.config/twinby-bot/env}"
if [ -f "$ENV_FILE" ]; then
    set -a            # export every variable defined in the file
    . "$ENV_FILE"
    set +a
fi

export TWINBY_HOME="${TWINBY_HOME:-$HOME/twinby-bot}"
export PORT="${PORT:-8080}"
: "${TWINBY_DEVICE_TOKEN:?is not set: put it into $ENV_FILE (see docs/device-token.md)}"
: "${OPENAI_API_KEY:?is not set: put it into $ENV_FILE}"

exec java -jar twinby-bot.jar "$@"
```

3. Сделайте его исполняемым и запустите:

   ```bash
   chmod +x start.sh
   ./start.sh
   ```

   Чтобы сервер продолжал работать после выхода из SSH — запускайте как службу (ниже) или хотя бы через
   `nohup ./start.sh > twinby-bot.log 2>&1 &`.

#### Вариант B — токен прямо в `start.sh`

Проще, но секреты лежат в скрипте: `chmod 700 start.sh`, не коммитьте и не пересылайте его.

```bash
#!/usr/bin/env bash
# start.sh - runs TwinbyBot on Linux. Contains secrets: chmod 700, do not commit or share.
set -euo pipefail
cd "$(dirname "$0")"

export TWINBY_DEVICE_TOKEN='paste-the-48-character-token-here'
export OPENAI_API_KEY='sk-paste-your-key-here'
export PORT=8080

exec java -jar twinby-bot.jar "$@"
```

#### Вариант C — `application.yml` в `~/twinby-bot`

```bash
mkdir -p ~/twinby-bot
cat > ~/twinby-bot/application.yml <<EOF
twinby:
  device-token: $(openssl rand -hex 24)
  openai:
    api-key: sk-paste-your-key-here
EOF
chmod 600 ~/twinby-bot/application.yml
```

#### Служба systemd для jar (чтобы сервер жил после перезагрузки)

Пользователь `twinby`, jar в `/opt/twinby-bot`, данные в `/var/lib/twinby-bot`, секреты в
`/etc/twinby-bot/env` (формат как в варианте A):

```bash
sudo useradd --system --home-dir /var/lib/twinby-bot --create-home twinby
sudo mkdir -p /opt/twinby-bot /etc/twinby-bot
sudo cp twinby-bot.jar /opt/twinby-bot/
sudo install -m 600 -o root -g root /dev/null /etc/twinby-bot/env
echo "TWINBY_DEVICE_TOKEN=$(openssl rand -hex 24)" | sudo tee -a /etc/twinby-bot/env >/dev/null
echo "OPENAI_API_KEY=sk-paste-your-key-here" | sudo tee -a /etc/twinby-bot/env >/dev/null
```

`/etc/systemd/system/twinby-bot.service`:

```ini
[Unit]
Description=TwinbyBot
After=network-online.target
Wants=network-online.target

[Service]
User=twinby
EnvironmentFile=/etc/twinby-bot/env
Environment=TWINBY_HOME=/var/lib/twinby-bot
Environment=PORT=8080
ExecStart=/usr/bin/java -jar /opt/twinby-bot/twinby-bot.jar
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now twinby-bot
journalctl -u twinby-bot -f        # логи
```

`EnvironmentFile` читает systemd от root, поэтому файл может принадлежать root с правами `600`.

#### Tomcat на Linux

- **Tomcat, распакованный из архива** (`bin/startup.sh`): создайте `$CATALINA_BASE/bin/setenv.sh`:

  ```bash
  #!/bin/sh
  # setenv.sh - read by catalina.sh on every start.
  export TWINBY_HOME=/var/lib/twinby-bot
  export TWINBY_DEVICE_TOKEN='paste-the-48-character-token-here'
  export OPENAI_API_KEY='sk-paste-your-key-here'
  ```

  ```bash
  chmod 750 $CATALINA_BASE/bin/setenv.sh
  chown root:tomcat $CATALINA_BASE/bin/setenv.sh     # группа пользователя, от которого работает Tomcat
  ```

- **Tomcat из пакета** (`apt install tomcat10` и т. п., служба `tomcat10`): надёжнее задать переменные
  в override-файле systemd — он работает независимо от того, как дистрибутив запускает Tomcat:

  ```bash
  sudo mkdir -p /var/lib/twinby-bot && sudo chown tomcat:tomcat /var/lib/twinby-bot
  sudo systemctl edit tomcat10
  ```

  ```ini
  [Service]
  EnvironmentFile=/etc/twinby-bot/env
  Environment=TWINBY_HOME=/var/lib/twinby-bot
  # Debian/Ubuntu run Tomcat with ProtectSystem=strict: allow writing the database directory
  ReadWritePaths=/var/lib/twinby-bot
  ```

  ```bash
  sudo systemctl restart tomcat10
  ```

  Без `ReadWritePaths` сервер стартует, но упадёт на создании базы (`attempt to write a readonly database`
  или `Cannot create database directory`).

---

## 3. Ввести токен на телефоне

1. Откройте приложение TwinbyBot.
2. «Адрес сервера» — например `https://bot.example.com/twinby-bot` или `http://203.0.113.10:8080`.
3. «Токен устройства» — та же строка из 48 символов. Удобнее не перепечатывать, а передать её себе
   через менеджер паролей и вставить.
4. «Сохранить» — под кнопками появится JSON с `"aiConfigured":true`. Если `Неверный токен устройства` —
   строки на сервере и в телефоне не совпадают.

## 4. Проверить с компьютера

Linux / macOS / Git Bash:

```bash
curl -H "X-Device-Token: $TWINBY_DEVICE_TOKEN" http://localhost:8080/api/v1/status
```

Windows PowerShell:

```powershell
$token = Get-Content "$env:USERPROFILE\twinby-bot\token.txt"
Invoke-RestMethod -Uri http://localhost:8080/api/v1/status -Headers @{ 'X-Device-Token' = $token }
```

Ожидаемый ответ — `{"pauseReason":null, ... "aiProvider":"openai","aiConfigured":true ...}`. В Tomcat добавьте путь
приложения: `http://localhost:8080/twinby-bot/api/v1/status`.

## Сменить токен

Сгенерируйте новый, замените его в том месте, где он хранится (файл, `start.*`, переменная, `setenv.*`,
`application.yml`), перезапустите сервер и введите новый токен на телефоне. Старый перестанет работать сразу
после перезапуска.

## Частые ошибки

| Симптом | Причина |
|---|---|
| Сервер не стартует: `must be set to at least 24 characters` | Переменная не дошла до процесса: `setx` без нового окна, служба Tomcat не читает `setenv.*`, опечатка в имени переменной |
| Телефон: `Неверный токен устройства` (HTTP 401) | Строки различаются: пробел или перевод строки в конце, кавычки попали в значение (`set TOKEN="..."` вместо `set "TOKEN=..."`), токен сменили, а телефон не обновили |
| `Сервер ответил 404` | В адресе на телефоне не хватает пути приложения Tomcat (`/twinby-bot`) |
| `Cannot create database directory` / `readonly database` | Нет прав на запись в `TWINBY_HOME` у пользователя, от которого запущен сервер |

## Безопасность

- Не коммитьте токен, `start.*` с секретами, `token.txt`, `env`, `application.yml` с ключами.
- По `http://` токен идёт через интернет открытым текстом; для постоянной работы — `https://`.
- Утёк токен — смените его (см. выше): по нему доступны ваши решения по анкетам и черновики сообщений.
