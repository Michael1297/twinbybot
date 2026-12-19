# Dependencies

## External libraries (server, [pom.xml](../../pom.xml))

| Dependency | Version | Used in |
|---|---|---|
| `spring-boot-starter-parent` | 3.5.13 | Manages most versions below |
| `spring-boot-starter-web` (+ `-tomcat` as `provided`) | Boot | Controllers, interceptor, static files; war deploy |
| `spring-boot-starter-thymeleaf` | Boot | Web pages in `templates/` (`review.WebController`) |
| `spring-boot-starter-security` | Boot | `config.SecurityConfig`: form login with the device token, CSRF, remember-me for the web pages |
| `spring-boot-starter-actuator` | Boot | `/actuator/health` (database and disk) for monitoring; the other endpoints are not exposed |
| `spring-boot-starter-data-jpa` | Boot | Entities and repositories in `profile`, `chat`; `JdbcClient` in `policy.AppStateStore`, `review.StatsService`; Hikari in `config.DataSourceConfig` |
| `spring-boot-starter-validation` | Boot | `@Valid ObserveRequest` |
| `org.xerial:sqlite-jdbc` | 3.46.1.0 | `util.SqliteDatabase`, `util.SqlitePoolDataSource` |
| `org.hibernate.orm:hibernate-community-dialects` | Boot | Base class for `config/TwinbySQLiteDialect` |
| `spring-ai-bom` | 1.1.8 | Spring AI versions |
| `spring-ai-starter-model-openai`, `-anthropic`, `-deepseek` | 1.1.8 | Provider `ChatModel` beans; only `AiClient` touches `ChatModel`. `config.AnthropicOptionsFix` binds to `AnthropicChatProperties` |
| `chat.giga:spring-ai-starter-model-gigachat` | 1.1.8 | GigaChat `ChatModel` (config only, no code references) |
| `com.github.ben-manes.caffeine:caffeine` | Boot | In-memory caches: `FeedAdvisor`, `AdAdvisor`, `PopupAdvisor`, `ChatReader`, `AdDetector`, `AdCloseFinder` |
| `org.apache.commons:commons-lang3` | Boot | `DataSourceConfig`, `ProfileExtractor`, `ProfileScorer`, `ProfileFilters` |
| `commons-codec` | Boot | `DigestUtils.sha256Hex` in `ProfileExtractor.fingerprint` |
| `net.razorvine:serpent` | 1.43 | Python literal parser (`util.JsonUtils.strictJson`): a model's Python-dict answer to JSON |
| `net.grey-panther:natural-comparator` | 1.1 | Natural string order (`item2` before `item10`): `util.FileNaturalComparator` (dump file pruning in `ScreenDumper` / `AiExchangeDumper`), names in `LineEndingCleaner` |
| `org.apache.lucene:lucene-analysis-common` | 9.12.3 | `util.Stems` (`CustomAnalyzer`: Snowball Russian, Porter English) |
| `org.projectlombok:lombok` | Boot, `provided` | Getters, constructors, `@Slf4j`, `@Delegate`, `@UtilityClass` |
| `spring-boot-starter-test` | Boot, `test` | Declared; no server tests use it |

Jackson comes with Spring Web (`ScreenDumper`, AI answer records, `ai.cursor`). `java.awt`/`ImageIO` from the JDK are
used by `observe.IconShape`. `ai.cursor` uses `java.net.http.HttpClient` and an external executable,
`cursor-sdk-bridge`, not a Maven artifact.

## External libraries (client, [android/app/build.gradle](../../android/app/build.gradle))

Runtime: none beyond the Android SDK (compileSdk 35, minSdk 26). Test only: `junit:junit:4.13.2`,
`org.json:json:20240303`. Plugin: `com.android.application` 8.7.3 ([android/build.gradle](../../android/build.gradle)).

## External services

| Service | Reached from | Configured by |
|---|---|---|
| LLM provider (one active) | `ai.AiClient` → Spring AI `ChatModel` | `AI_PROVIDER` = `spring.ai.model.chat`; keys/models in `application.yml` `spring.ai.*` |
| Cursor SDK Bridge (local child process) | `ai.cursor.CursorBridge` | `spring.ai.cursor.*` |
| GigaChat CA | classpath `certs/russian_trusted_root_ca.crt` | `GIGACHAT_CA_CERTS` |
| TwinbyBot server | Android `BotApi` | Server URL and token in the app's settings |

## Package dependencies (server, from imports)

Each row lists the project packages that package imports.

| Package | Imports |
|---|---|
| `device` | `observe` (controller → service), `screen` (`ScreenType` in the response) |
| `observe` | `ai`, `chat`, `config`, `device`, `notify`, `policy`, `profile`, `screen`, `util` |
| `screen` | `device`, `profile`, `util` |
| `profile` | `device`, `screen` |
| `chat` | `device`, `profile`, `screen` |
| `ai` | `chat`, `config`, `device`, `profile`, `screen`, `util` |
| `policy` | `device`, `profile`, `screen` |
| `review` | `ai`, `chat`, `policy`, `profile` |
| `config` | `util` |
| `ai.cursor`, `notify`, `util` | none |

Cycles to keep in mind:
- `screen` ↔ `profile`: `ScreenClassifier` uses `ProfileExtractor`; `ProfileExtractor` uses `Screen`, `AdCard`,
  `ScreenClassifier` static helpers. A change to ad detection in `ScreenClassifier`/`AdCard` changes what text goes
  into a profile's bio, and therefore its fingerprint.
- `device` ↔ `observe`: only through `ObserveController`.

Shared modules (many dependants, change carefully): `screen.Screen`, `device.UiNode`, `screen.ScreenClassifier`
static ad helpers, `profile.ProfileExtractor`, `policy.PolicyEngine`, `ai.AiClient`.

## Bean wiring (who injects whom)

```
ObserveController ─► ObserveService
ObserveService ─► ScreenClassifier ─► ProfileExtractor
               ─► PolicyEngine ─► AppStateStore ─► JdbcClient
                               ─► DecisionRepository, Clock
               ─► FeedAdvisor ─► ProfileExtractor, ProfileRepository, DecisionRepository,
                                 ProfileScorer ─► AiClient, ProfileFilters, BotProperties
                                 PolicyEngine, Clock
               ─► ChatAdvisor ─► ChatScreenParser, ChatReader ─► AiClient
                                 ConversationAgent ─► AiClient, BotProperties
                                 Conversation/ChatMessage/Draft/Profile/Decision repositories, Notifier, BotProperties, Clock
               ─► AdAdvisor ─► PolicyEngine, AdCloseFinder ─► AiClient, BotProperties
                               ProfileExtractor, Clock
               ─► AdDetector ─► AiClient
               ─► PopupAdvisor ─► PolicyEngine, Clock, twinby.popups.titles
               ─► ScreenDumper ─► ObjectMapper
               ─► Notifier (LoggingNotifier), AiClient
AiClient ─► ChatModel (from the active starter or CursorConfig), ChatProviders, Environment, Clock
ChatProviders ─► ConfigurableApplicationContext (parent of the chat provider's child context)
ReviewController ─► ReviewService ─► DecisionRepository, DraftRepository, ProfileRepository,
                                       ConversationRepository, PolicyEngine, AiClient
WebController ─► ReviewService, StatsService ─► JdbcClient, PolicyEngine, Clock
WebFormat ("fmt", used by the templates) ─► Clock
DeviceTokenInterceptor ─► DeviceToken ─► BotProperties
SecurityConfig ─► DeviceToken
DataSourceConfig ─► Environment (TWINBY_HOME, TWINBY_DB, spring.datasource.hikari)
```

`AiClient` needs exactly one `ChatModel` bean; which one exists depends on `spring.ai.model.chat`. With `cursor`, the
bean comes from `CursorConfig`; the other starters stay inactive for chat. A second provider for chat drafts
(`twinby.ai.chat-provider`) gets its `ChatModel` from `ChatProviders`, which builds it on first use in a child context
of the main one (only that provider's auto-configuration, `spring.ai.model.chat` overridden there).

## Client/server contract

The JSON contract is written twice, once per side, with no shared module. A change on one side needs the other.

| Server (`device/`) | Client (`client/`) | Checked by |
|---|---|---|
| `ObserveRequest` | `Snapshot.toJson(deviceId, autoSwipe, closeAds, activity)`; `BotApi.observe` adds `limits` and the screenshot | `ProtocolTest.snapshotJsonMatchesServerShape` |
| `UiNode` (+ nested `Bounds`) | `UiNode` (flat `left/top/right/bottom` → serialised as `bounds`) | same |
| `ObserveResponse` | `ObserveResponse.parse` | `ProtocolTest.parsesServerResponse` |
| `DeviceAction.Type` | `DeviceAction.Type` (+ `UNKNOWN` for forward compatibility) | — |
| `SwipeLimits` | `BotSettings` limits (seconds in the app, ms on the wire) | — |
| `X-Device-Token`, `/api/v1/*` | `BotApi.request` | — |

Ref conventions shared by both sides: the client's `Notifications.slotFor` keeps one hint per slot by ref prefix
(`decision:` → profile, `draft:`/`match:` → chat, anything else → other), and `ActionExecutor` treats taps with a ref
starting `ad-` as ad closing that also needs the `closeAds` switch. Server refs starting `ad-` (`ad-close:`,
`ad-swipe:`, `ad-menu-back:`, `ad-stuck:`) come from `AdAdvisor`; pop-up taps use `popup-close:`.

`ProtocolTest` is at
[android/app/src/test/java/io/github/michael1297/twinbybot/client/ProtocolTest.java](../../android/app/src/test/java/io/github/michael1297/twinbybot/client/ProtocolTest.java);
it was not run for this document.
