# Architecture

Paths below are relative to `src/main/java/io/github/michael1297/twinbybot/` for the server and to
`android/app/src/main/java/io/github/michael1297/twinbybot/client/` for the client, unless written in full.

## System context

```
 Phone                                         Server (Spring Boot, one process)                    Outside
 ┌──────────────────────────┐   POST /api/v1/observe   ┌───────────────────────────────────┐
 │ Twinby (com.twinby)      │   X-Device-Token         │ DeviceTokenInterceptor (/api/**)  │
 │   ▲ gestures   │ a11y tree│ ───────────────────────► │ ObserveController                 │   HTTPS
 │   │            ▼          │                          │  └ ObserveService ── advisors ────┼──► LLM provider
 │ AutoSwipeService  ObserverService ◄──────────────────│      (rules, policy, ai.*)        │   (OpenAI-compatible,
 │ (optional)     (read-only)│   ObserveResponse:       │ ReviewController, WebController   │    Anthropic, DeepSeek,
 │ ScreenshotService         │   screen, status,        │ SQLite (Hikari, WAL)              │    GigaChat, or Cursor
 │ (optional)                │   actions[]              │ templates/*.html (Thymeleaf)      │    via a local bridge)
 └──────────────────────────┘                          └───────────────────────────────────┘
                                                         ▲ GET /, /profiles/{id}, /login (Spring Security form login)
                                                         │ Browser (stats pages, session + remember-me cookie)
```

The phone pushes; the server never calls the phone. Every observation is answered synchronously with the actions for
that screen. One deployment serves one person: pause state, swipe limits and history are global, not per device
(`ObserveRequest.deviceId` is only logged in `ObserveService.observe`).

## Technology stack

| Layer | Technology (version from [pom.xml](../../pom.xml)) |
|---|---|
| Runtime | Java 17 |
| Framework | Spring Boot 3.5.13: Web MVC, Data JPA (Hibernate), Validation, `JdbcClient` |
| AI | Spring AI 1.1.8 starters: OpenAI, Anthropic, DeepSeek; GigaChat starter `chat.giga` 1.1.8; own Cursor `ChatModel` |
| Database | SQLite (`org.xerial:sqlite-jdbc` 3.46.1.0), `SQLiteDialect` extending Hibernate’s `SQLiteDialect`, HikariCP |
| Caches | Caffeine (in-memory, per bean) |
| Text | Lucene 9.12.3 `RussianAnalyzer` (Snowball stems) |
| Utilities | Lombok, Apache Commons Lang3, Commons Codec (SHA-256), Jackson |
| Packaging | `spring-boot-maven-plugin` jar + `maven-war-plugin` war, both named `twinby-bot` |
| Client | Android SDK 35 (min 26), Java 17, Gradle (AGP 8.7.3), no third-party libraries; JUnit 4 + org.json for its test |

## Lifecycle of one observation

1. Client: `ObserverService.onAccessibilityEvent` debounces Twinby's events (700 ms), `captureAndSend` reads the tree
   with `ScreenReader.read`, skips an unchanged screen for 30 s, keeps one request in flight, optionally waits for
   `ScreenshotService.capture`, then `BotApi.observe` posts the JSON.
2. Server: `DeviceTokenInterceptor.preHandle` compares the header in constant time (401 otherwise); `@Valid` checks
   `deviceId` and `nodes`.
3. `ObserveService.observe`:
   1. `PolicyEngine.updateLimits` stores the phone's limits if they changed.
   2. `ScreenClassifier.classify(new Screen(request))` gives a `ScreenType`.
   3. `UNKNOWN` screens with a top-right close button may become `AD` after `AdDetector.isAd` (LLM).
   4. `PopupAdvisor.find` may turn the type into `POPUP`.
   5. `ScreenDumper.dump` (only with `twinby.debug.dump-screens`).
   6. Limit/block screens → `PolicyEngine.pause` + `STOP` action. An active pause → no actions.
   7. Otherwise the `switch` hands over to `FeedAdvisor`, `ChatAdvisor`, `AdAdvisor`, `PopupAdvisor` or answers `BACK`
      on a paywall.
4. The response carries `screen`, a `status` line for the phone's persistent notification, and `actions`.
5. Client: `ActionExecutor.execute` runs each action once per `ref` (`RefTracker`, 500 entries); gestures are run
   only if the phone's own auto-swipe switch is on and `AutoSwipeService` is running, after `delayMs`.

Details of each branch: [BUSINESS_LOGIC.md](BUSINESS_LOGIC.md).

## Design decisions confirmed by the code

- **Copilot by default.** The server sends gestures only when the request says `autoSwipe=true`
  (`ObserveRequest.autoSwipe`), and the client ignores gestures when its switch is off
  (`ActionExecutor.gesture`). Reading the screen and performing gestures are separate accessibility services
  ([AndroidManifest.xml](../../android/app/src/main/AndroidManifest.xml)); `ObserverService` has
  `canPerformGestures="false"`. The reason (Twinby's anti-bot module) is in [docs/recon-phase0.md](../recon-phase0.md).
- **Rules first, the LLM second.** Screen type, profile header, chat layout, ad and pop-up detection are rules; the
  model is asked only when rules fail or for judgement (scoring, drafting). Every LLM-backed helper caches its answer
  per screen text (`ChatReader`, `AdDetector`, `AdCloseFinder`) and decisions/drafts are stored, so a screen seen
  again costs no tokens.
- **Idempotent actions by `ref`.** The same screen is posted many times; each `DeviceAction` carries a stable `ref`
  (`decision:12`, `draft:7`, `ad-swipe:<window>`), the client acts once per ref. Retries are made by changing the ref
  (time windows, `:retryN`).
- **Server-side retries driven by re-posts.** The client re-sends an unchanged screen every 30 s
  (`ObserverService.RESEND_SAME_SCREEN_MS`), and after every answer schedules a capture 30 s later even without
  accessibility events, since a still screen fires none; the advisors use in-memory timestamps (Caffeine) to decide
  that a swipe, ad or pop-up did not go away and try again.
- **One LLM request at a time.** `AiClient` holds a fair `Semaphore(1)` (90 s wait) and pauses a provider's requests
  after HTTP 402/429 (Retry-After, else 10 min / 1 min), per provider. Provider is chosen by `spring.ai.model.chat`
  (`AI_PROVIDER`); only the chat model type is enabled. Chat drafts may go to a second provider
  (`twinby.ai.chat-provider` / `AI_CHAT_PROVIDER`): `ChatProviders` builds its `ChatModel` in a child
  `AnnotationConfigApplicationContext` that registers only that provider's Spring AI auto-configuration (plus
  `AnthropicOptionsFix` / `CursorConfig`) with `spring.ai.model.chat` overridden; RetryTemplate, RestClient.Builder,
  ToolCallingManager come from the main context.
- **Structured LLM answers.** `AiClient.complete` appends `BeanOutputConverter` format instructions to the system
  message, extracts the JSON object (`util.JsonUtils.jsonObject` repairs fences and lost braces; `JsonUtils.strictJson` turns a
  Python dict into JSON with Serpent) and maps it onto a record;
  prose instead of JSON is an `AiRefusal`.
- **Prompt caching.** The fixed part of a request (instructions, criteria, answer format) is the system message and
  comes first; only the profile or screen is in the user message. Anthropic marks the system message `cache_control`
  (`spring.ai.anthropic.chat.options.cache-options.strategy`, `ANTHROPIC_CACHE`, default `SYSTEM_ONLY`); GigaChat gets
  a fixed `X-Session-ID` header from `spring.ai.gigachat.chat.options.http-headers` (`GIGACHAT_SESSION_ID`; the
  starter drops per-request headers); OpenAI and DeepSeek cache the prefix by themselves.
- **SQLite as the only store.** WAL, `BEGIN IMMEDIATE`, 10 s busy timeout, pool of 4 (see [DATABASE.md](DATABASE.md)).
- **Configuration layering.** Built-in `application.yml` → optional `$TWINBY_HOME/application.yml`
  (`spring.config.import`) → env variables. Criteria, persona and stop words are files (`Resource`) so they can be
  replaced without a rebuild.
- **Same artifact for jar and war.** `TwinbyBotApplication` extends `SpringBootServletInitializer`; Tomcat starter is
  `provided`.

## Cross-cutting concerns

| Concern | How it is done |
|---|---|
| Reverse proxy | In both WAR and JAR, ProxyHeadersConfig processes forwarded headers before Spring Security only for loopback peers. The local HTTPS proxy must strip client forwarding headers and set the public host, port and scheme. Leave container-level forwarded header processing disabled. |
| Authentication | One shared secret (`DeviceToken`; start fails if `twinby.device-token` is shorter than 24 chars). Phone: `DeviceTokenInterceptor` on `/api/**`, header `X-Device-Token`, `MessageDigest.isEqual`. Web pages: Spring Security (`SecurityConfig`) form login at `/login` whose password is the same token (one in-memory user `owner`, SHA-256 compared in constant time), CSRF on forms, a 30-day remember-me cookie signed with a key derived from the token. `/api/**` and `/actuator/**` form a separate stateless chain without CSRF; only `/actuator/health` is exposed, without details. |
| Validation | Bean Validation on `ObserveRequest` (`@NotBlank deviceId`, `@NotNull nodes`); the stats period clamped in `WebController` (1-90 days); `SwipeLimits.normalized`. |
| Error handling | No `@ControllerAdvice`: unexpected exceptions get Spring Boot's default error response. LLM failures are `AiClient.AiException` / `AiRefusal`, caught in the advisors and turned into a `NOTIFY` action ("ИИ недоступен"), a `SKIP` decision with source `REFUSED`, or a fallback to rules. `AdDetector`/`AdCloseFinder` swallow failures and answer "no". |
| Logging | SLF4J via Lombok `@Slf4j`, Spring Boot's default Logback. Decisions of ad/pop-up/feed logic are logged at INFO for tuning. `TomcatLogLevels` passes `logging.level.org.apache.coyote.http11.Http11Processor` to a standalone Tomcat's JULI. `LineEndingCleaner` logs names, never values, of cleaned env variables. |
| Notifications | `Notifier` interface, only `LoggingNotifier` (WARN log); used for pauses, new matches, hand-offs. Phone notifications are `NOTIFY` actions. |
| Transactions | No `@Transactional` anywhere: every repository call is its own transaction; `open-in-view: false`. `Conversation.profile` is EAGER because drafting reads it outside a session. |
| Time | A `Clock` bean (`ClockConfig`, system zone) is injected everywhere; day boundaries use the server's zone. |
| Concurrency | Tomcat threads; shared mutable state is in Caffeine caches, `volatile` fields (`PolicyEngine.limits`, `AiClient.pausedUntil`, `AdAdvisor.menuClosedAt`) and SQLite. The client sends one observation at a time. |
| Environment fixes | `LineEndingCleaner` strips trailing CR/LF from env vars and system properties; `AnthropicOptionsFix` clears temperature/top-p/top-k from Anthropic options. |
| Privacy | `ScreenDumper` is off by default and keeps the last 100 dumps under `$TWINBY_HOME/dumps`. |

## Deployment shapes

- `java -jar target/twinby-bot.jar`, port `${PORT:8080}`.
- `target/twinby-bot.war` in Tomcat 10.1+, context `/twinby-bot`; the client's server URL includes the context path
  (`BotSettings.serverUrl`). Redeploy caveat (native sqlite library) is in the README.
- Cursor provider additionally needs the `cursor-sdk-bridge` executable started by `CursorBridge` on first use
  ([docs/cursor.md](../cursor.md)).

## Not verified

- No run was made for this document; the request flow is read from the code.
- Behaviour of the provider starters themselves (retries `spring.ai.retry`, HTTP client timeouts) is taken from
  `application.yml` comments, not checked against Spring AI's source.
