# Twinby — разведка, этап 0 (статический анализ, без устройства)

Дата: 2026-11-04. Объект: бандл, предоставленный пользователем (`base.apk` + `split_config.arm64_v8a.apk`
+ `ru` + `xxhdpi`). Ничего не запускалось — только разбор файлов (REA `identify_flutter_build`,
`inspect_dart_aot`, извлечение строк из `libapp.so`, собственный парсер DEX для поиска вызовов).

## 1. Сборка

| Параметр | Значение |
|---|---|
| package / версия | `com.twinby` **2.5.0** (versionCode 640), minSdk 24 |
| UI | Flutter, Dart AOT (`libapp.so` 13.7 МБ, snapshot hash `78da37fed6bf1489361a312568249f3f`), Impeller выключен |
| Защита целостности | **PairIP** (`libpairipcore.so`), Play Integrity, проверка подписи (`signingSha256`), текст «This copy of the app has been modified…» |
| Root/эмулятор | RootBeer (`libtoolChecker.so`) + собственные проверки (Magisk, KernelSU, APatch, su, Nox, Genymotion, BlueStacks, goldfish/ranchu) |
| Хуки | детект Frida/gadget/gum-js, Xposed/LSPosed/EdXposed, Substrate (`/proc/self/maps`, стектрейсы) |
| Капча | `/auth/v1/captcha/config`, reCAPTCHA (`recaptchaSiteKey`) |
| Realtime | WebSocket `/connection/websocket?format=protobuf` (протокол в стиле Centrifugo) |
| Аналитика | AppMetrica, AppsFlyer, Firebase, Sentry (+ Session Replay со скриншотами), BIGO Ads |

## 2. Карта API (из строк Dart-кода; хост собирается динамически и не найден литералом)

| Область | Endpoints |
|---|---|
| Авторизация | `/auth/v3/auth/init`, `/auth/v2/auth/confirm`, `/auth/v2/auth/refresh`, `/auth/v2/auth/one-time`, `/auth/v3/oauth/by-token`, `/auth/v3/auth/providers` |
| Лента | `/users/search/?size=`, `/users/search/recomendations/v1/?size=`, `/users/search/rewind/`, `/show/v1/` |
| Действия | `/action/v1/like`, `/action/v1/dislike`, `/action/v1/like?page=` (кто лайкнул), `/action/v1/superlike?page=` |
| Чаты | `/chats/list/?size=`, `/chats/chat/`, `/chats/chat/by_user_id/`, `/chats/message/`, `/chats/attach/`, `/chats/counter/v2/`, `/chats/chat/empty/v2/?page=` (метчи без переписки), `/chats/lobby-v2/` |
| Профиль | `/users/me/`, `/users/me/filter/`, `/photo/`, `/photo/reorder/`, `/photo/liveness/v2`, `/profile/features/v1/` |
| Платежи/реклама | `/payment/products/v4/`, `/sync-ad/v2/ad/next`, `/marketing/popup/v1/` |

API простой REST + WebSocket, но вызывать его вне приложения = обойти PairIP, Integrity и антибот (см. ниже).
**Этот путь не рассматриваем.** Карта полезна только как словарь сущностей для своей БД.

## 3. ⚠️ Антибот-модуль `com.twinby.guard` (ключевая находка)

Собственный Flutter-плагин (каналы `com.twinby.guard/methods`, `com.twinby.guard/events`), на стороне Dart —
`AntibotTelemetry`, remote-config флаги `abot_telemetry_enabled`, `abot_telemetry_sample`,
`antibot_telemetry_daily_v1`; данные уходят на сервер (`registerAccount`, `collect`, «packet didn't delivered to server»).

Что собирает (классы `fk.*` в `classes4.dex`):

| Коллектор | Сигналы | Что ловит |
|---|---|---|
| **touch** — перехват `Window.Callback.dispatchTouchEvent` | `virtualDevice`, `unknownTool`, `flatPressure`, `noContactArea`, `integerCoords`, `sizeMean/Std/Distinct`, `pressMeanMs/StdMs`, `pressCount`, `obscured` | Синтетические касания: `AccessibilityService.dispatchGesture`, `adb input`, uiautomator/Appium — у них виртуальное устройство, одинаковое давление, нулевая площадь контакта, целые координаты. `obscured` — касание через оверлей поверх приложения |
| **accessibility** | список включённых сервисов + `getCapabilities`, белый список TalkBack/Voice Access/Samsung/MIUI | Сторонний accessibility-сервис, особенно с правом на жесты (`accessibilityGesture`) |
| **motion** | акселерометр, `stillBuckets` | Телефон лежит неподвижно, пока «пользователь» свайпает |
| **environment** | `adbEnabled`, `devMode`, `animationsOff` (типично для UI-тестов), `testHarness`, `debuggable`, `http.proxyHost`, `instrumentation`, root, эмулятор, хуки | Стенд автоматизации |
| **window** | `setSecure` (FLAG_SECURE по команде), `registerScreenCaptureCallback`, `onScreenshotRecorded`, `screenRecording` | Скриншоты/запись экрана; при FLAG_SECURE скриншоты чёрные |
| **native block** | `setNativeBlock`, `HARD_BLOCK_SHA256`, `hardBlocked` | Жёсткая блокировка устройства/аккаунта |

Плюс серверные ответы: «Too many likes, slow down!», `anomalyActivity`, `Account is blocked`, `RestrictMainPage`.

## 4. Вывод для архитектуры

1. **Полный автопилот на телефоне детектируется** по трём независимым каналам одновременно
   (синтетические касания, сервис с правом жестов, неподвижный телефон). Это касается и AccessibilityService,
   и ADB/uiautomator, и Appium. Насколько строго сервер банит по телеметрии — статикой не узнать
   (есть сэмплирование), но сбор явно предназначен для этого.
2. Обход этих проверок (подделка параметров касаний, скрытие сервиса, отключение guard-модуля) — это обход
   антифрода; в проекте этого не делаем.
3. **Наименее рискованная схема — «копилот»**: ИИ читает анкеты и чаты, решает и пишет черновики, а нажимает
   человек (реальные касания, телефон в руке). Чтение экрана — accessibility-сервис **без** права на жесты
   (`canPerformGestures=false`) — он всё равно попадает в список включённых сервисов, поэтому риск ниже, но не ноль.
   Подсказки показываем не оверлеем (`obscured`), а уведомлением / в Telegram / на часах.
4. При FLAG_SECURE скриншоты недоступны → основной источник данных — дерево Flutter Semantics (имя, возраст,
   bio, тексты сообщений). Фото — только когда FLAG_SECURE не включён.

## 5. Словарь экранов для классификатора

`FEED`, `PROFILE_EXPANDED`, `MATCH`, `CHATS_LIST`, `CHAT`, `LIKES_LIMIT` («Too many likes, slow down!»,
`anomaly_likes_limit`), `RESTRICTED`/`BLOCKED`, `VERIFICATION` (селфи с жестом, liveness), `CAPTCHA`,
`PAYWALL`, `ONBOARDING`, `REVIEW_SHEET`, `TECH_WORK`, `NO_CONNECTION`.
Лимит/ограничение/капча/верификация → **стоп + уведомление**, пейволл → назад, никаких покупок.

## 6. Чего статикой не узнать

- Как сервер реагирует на телеметрию (порог, бан/теневой бан/капча).
- Включён ли FLAG_SECURE на экранах ленты и чата по умолчанию.
- Какие Semantics-метки реально видны accessibility-сервису.

Это проверяется только на устройстве.
