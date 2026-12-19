# Project map

TwinbyBot is a copilot for the Twinby dating app. An Android client reads Twinby's screen through an
accessibility service and posts it to a Spring Boot server; the server recognises the screen with rules, scores
profiles and drafts chat messages with an LLM (Spring AI), and answers with actions: hints, a draft copied to the
clipboard, and, only when the phone has auto-swipe switched on, gestures (swipe, Back, tap).

User-facing docs (Russian): [README.md](../../README.md), [android/README.md](../../android/README.md), [docs/](../).
This folder is the AI context; start here, then go to the document for the area you touch:

| Document | What it answers |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | How the parts fit, the request lifecycle, design decisions, cross-cutting concerns |
| [MODULES.md](MODULES.md) | Every server package and client class: purpose, key classes and methods |
| [DATABASE.md](DATABASE.md) | SQLite schema, JPA entities, repositories, raw SQL, connection setup |
| [DEPENDENCIES.md](DEPENDENCIES.md) | Libraries, bean wiring, package-to-package dependencies, the client/server contract |
| [BUSINESS_LOGIC.md](BUSINESS_LOGIC.md) | Screen classification, pauses, scoring, swiping, chat drafts, ads, pop-ups |

## Repository layout

| Path | What |
|---|---|
| [pom.xml](../../pom.xml) | Server build: Spring Boot 3.5, Java 17, packages `target/twinby-bot.jar` and `target/twinby-bot.war` |
| [lombok.config](../../lombok.config) | Lombok: copies `@Value` onto generated constructor parameters |
| [src/main/java/io/github/michael1297/twinbybot/](../../src/main/java/io/github/michael1297/twinbybot/) | Server code (packages below) |
| [src/main/resources/application.yml](../../src/main/resources/application.yml) | All server settings and their env variables |
| [src/main/resources/search-schema.sql](../../src/main/resources/search-schema.sql) | SQLite FTS5 objects registered with Hibernate |
| [src/main/resources/prompts/](../../src/main/resources/prompts/) | LLM prompt templates and the default criteria, persona, stop words |
| [src/main/resources/templates/](../../src/main/resources/templates/) | Thymeleaf web pages: `dashboard` (stats at `/`), `profile`, `login`, shared `fragments` |
| [src/main/resources/static/](../../src/main/resources/static/) | `app.css` for the pages, `dashboard.js` that draws the bar charts |
| [src/main/resources/META-INF/spring.factories](../../src/main/resources/META-INF/spring.factories) | Registers `LineEndingCleaner` |
| [src/main/resources/certs/russian_trusted_root_ca.crt](../../src/main/resources/certs/russian_trusted_root_ca.crt) | CA certificate for GigaChat |
| `src/test/java/...` | Empty folders: the server has no tests |
| [android/](../../android/) | Android client (Gradle project `TwinbyBotClient`, module `:app`) |
| [docs/](../) | User docs: provider overview (`ai-providers.md`) and one file per provider (`deepseek`, `openai`, `anthropic`, `gigachat`, `cursor`, `openrouter-models`, `bothub`, `yandex`, `ollama`), device token, APK recon notes |
| [tools/recon/](../../tools/recon/) | Python scripts used to analyse the Twinby APK (strings, DEX references, binary XML) |
| `data/`, `target/` | Local only, git-ignored (a local database and build output) |

## Server packages

Base: `src/main/java/io/github/michael1297/twinbybot/`.

| Package | Role | Key classes |
|---|---|---|
| (root) | Entry point | [TwinbyBotApplication](../../src/main/java/io/github/michael1297/twinbybot/TwinbyBotApplication.java) |
| `device` | HTTP contract with the phone | [ObserveController](../../src/main/java/io/github/michael1297/twinbybot/device/ObserveController.java), [ObserveRequest](../../src/main/java/io/github/michael1297/twinbybot/device/ObserveRequest.java), [ObserveResponse](../../src/main/java/io/github/michael1297/twinbybot/device/ObserveResponse.java), [DeviceAction](../../src/main/java/io/github/michael1297/twinbybot/device/DeviceAction.java), [UiNode](../../src/main/java/io/github/michael1297/twinbybot/device/UiNode.java), [SwipeLimits](../../src/main/java/io/github/michael1297/twinbybot/device/SwipeLimits.java) |
| `observe` | Orchestration: one observation in, actions out | [ObserveService](../../src/main/java/io/github/michael1297/twinbybot/observe/ObserveService.java), [FeedAdvisor](../../src/main/java/io/github/michael1297/twinbybot/observe/FeedAdvisor.java), [ChatAdvisor](../../src/main/java/io/github/michael1297/twinbybot/observe/ChatAdvisor.java), [AdAdvisor](../../src/main/java/io/github/michael1297/twinbybot/observe/AdAdvisor.java), [PopupAdvisor](../../src/main/java/io/github/michael1297/twinbybot/observe/PopupAdvisor.java), [IconShape](../../src/main/java/io/github/michael1297/twinbybot/observe/IconShape.java), [ScreenDumper](../../src/main/java/io/github/michael1297/twinbybot/observe/ScreenDumper.java) |
| `screen` | Rule-based screen recognition | [ScreenClassifier](../../src/main/java/io/github/michael1297/twinbybot/screen/ScreenClassifier.java), [Screen](../../src/main/java/io/github/michael1297/twinbybot/screen/Screen.java), [ScreenType](../../src/main/java/io/github/michael1297/twinbybot/screen/ScreenType.java), [AdCard](../../src/main/java/io/github/michael1297/twinbybot/screen/AdCard.java) |
| `profile` | Profiles and decisions (JPA) + reading a profile card | [ProfileExtractor](../../src/main/java/io/github/michael1297/twinbybot/profile/ProfileExtractor.java), [Profile](../../src/main/java/io/github/michael1297/twinbybot/profile/Profile.java), [Decision](../../src/main/java/io/github/michael1297/twinbybot/profile/Decision.java), repositories |
| `chat` | Conversations, messages, drafts (JPA) + reading a chat | [ChatScreenParser](../../src/main/java/io/github/michael1297/twinbybot/chat/ChatScreenParser.java), [Conversation](../../src/main/java/io/github/michael1297/twinbybot/chat/Conversation.java), [ChatMessage](../../src/main/java/io/github/michael1297/twinbybot/chat/ChatMessage.java), [Draft](../../src/main/java/io/github/michael1297/twinbybot/chat/Draft.java), repositories |
| `ai` | Everything that calls the LLM | [AiClient](../../src/main/java/io/github/michael1297/twinbybot/ai/AiClient.java), [ProfileScorer](../../src/main/java/io/github/michael1297/twinbybot/ai/ProfileScorer.java), [ProfileFilters](../../src/main/java/io/github/michael1297/twinbybot/ai/ProfileFilters.java), [ConversationAgent](../../src/main/java/io/github/michael1297/twinbybot/ai/ConversationAgent.java), [ChatReader](../../src/main/java/io/github/michael1297/twinbybot/ai/ChatReader.java), [AdDetector](../../src/main/java/io/github/michael1297/twinbybot/ai/AdDetector.java), [AdCloseFinder](../../src/main/java/io/github/michael1297/twinbybot/ai/AdCloseFinder.java), [Prompts](../../src/main/java/io/github/michael1297/twinbybot/ai/Prompts.java) |
| `ai.cursor` | Cursor as a Spring AI `ChatModel` through a local bridge process | [CursorConfig](../../src/main/java/io/github/michael1297/twinbybot/ai/cursor/CursorConfig.java), [CursorChatModel](../../src/main/java/io/github/michael1297/twinbybot/ai/cursor/CursorChatModel.java), [CursorBridge](../../src/main/java/io/github/michael1297/twinbybot/ai/cursor/CursorBridge.java), [CursorProperties](../../src/main/java/io/github/michael1297/twinbybot/ai/cursor/CursorProperties.java) |
| `policy` | Pauses, daily like cap, gesture delays; key-value state | [PolicyEngine](../../src/main/java/io/github/michael1297/twinbybot/policy/PolicyEngine.java), [AppStateStore](../../src/main/java/io/github/michael1297/twinbybot/policy/AppStateStore.java) |
| `review` | Status and resume for the phone; the web pages with stats, history and profiles | [ReviewController](../../src/main/java/io/github/michael1297/twinbybot/review/ReviewController.java), [WebController](../../src/main/java/io/github/michael1297/twinbybot/review/WebController.java), [ReviewService](../../src/main/java/io/github/michael1297/twinbybot/review/ReviewService.java), [StatsService](../../src/main/java/io/github/michael1297/twinbybot/review/StatsService.java), [WebFormat](../../src/main/java/io/github/michael1297/twinbybot/review/WebFormat.java) |
| `config` | Settings, auth, data source, environment fixes | [BotProperties](../../src/main/java/io/github/michael1297/twinbybot/config/BotProperties.java), [DeviceToken](../../src/main/java/io/github/michael1297/twinbybot/config/DeviceToken.java), [DeviceTokenInterceptor](../../src/main/java/io/github/michael1297/twinbybot/config/DeviceTokenInterceptor.java), [SecurityConfig](../../src/main/java/io/github/michael1297/twinbybot/config/SecurityConfig.java), [DataSourceConfig](../../src/main/java/io/github/michael1297/twinbybot/config/DataSourceConfig.java), [LineEndingCleaner](../../src/main/java/io/github/michael1297/twinbybot/config/LineEndingCleaner.java), [AnthropicOptionsFix](../../src/main/java/io/github/michael1297/twinbybot/config/AnthropicOptionsFix.java), [TomcatLogLevels](../../src/main/java/io/github/michael1297/twinbybot/config/TomcatLogLevels.java), [ClockConfig](../../src/main/java/io/github/michael1297/twinbybot/config/ClockConfig.java) |
| `util` | SQLite connection settings and pool adapter; natural file-name order; JSON out of model answers; Russian and English word stems (Lucene Snowball, Porter) | [SqliteDatabase](../../src/main/java/io/github/michael1297/twinbybot/util/SqliteDatabase.java), [SqlitePoolDataSource](../../src/main/java/io/github/michael1297/twinbybot/util/SqlitePoolDataSource.java), [FileNaturalComparator](../../src/main/java/io/github/michael1297/twinbybot/util/FileNaturalComparator.java), [JsonUtils](../../src/main/java/io/github/michael1297/twinbybot/util/JsonUtils.java), [Stems](../../src/main/java/io/github/michael1297/twinbybot/util/Stems.java) |
| `notify` | Out-of-band messages; today only a log line | [Notifier](../../src/main/java/io/github/michael1297/twinbybot/notify/Notifier.java), [LoggingNotifier](../../src/main/java/io/github/michael1297/twinbybot/notify/LoggingNotifier.java) |

## Android client

Base: `android/app/src/main/java/io/github/michael1297/twinbybot/client/`. Plain Android SDK, no libraries.

| Class | Role |
|---|---|
| [ObserverService](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/ObserverService.java) | Read-only accessibility service: debounces Twinby events, snapshots the tree, posts it, executes the answer |
| [ScreenReader](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/ScreenReader.java), [Snapshot](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/Snapshot.java), [UiNode](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/UiNode.java) | Flatten the accessibility tree (pre-order with depth) into the request JSON |
| [BotApi](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/BotApi.java) | HTTP calls: `/api/v1/observe`, `/status`, `/resume` |
| [ObserveResponse](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/ObserveResponse.java), [DeviceAction](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/DeviceAction.java) | Parse the server's answer |
| [ActionExecutor](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/ActionExecutor.java), [RefTracker](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/RefTracker.java) | Run each action once per `ref`: notification, clipboard, gesture |
| [AutoSwipeService](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/AutoSwipeService.java) | Separate, off-by-default accessibility service that performs swipes, taps and Back |
| [ScreenshotService](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/ScreenshotService.java) | Separate, optional service that takes a JPEG screenshot (Android 11+) |
| [ScreenKeeper](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/ScreenKeeper.java) | Keeps the screen on while Twinby is in front |
| [Notifications](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/Notifications.java) | Notification channels: hints, alerts, persistent status |
| [MainActivity](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/MainActivity.java), [BotSettings](../../android/app/src/main/java/io/github/michael1297/twinbybot/client/BotSettings.java) | Settings screen (built in code) and SharedPreferences |
| [AndroidManifest.xml](../../android/app/src/main/AndroidManifest.xml), [res/xml/](../../android/app/src/main/res/xml/) | The three accessibility services and their capabilities |

## Entry points

| Entry point | Where |
|---|---|
| `java -jar` | `TwinbyBotApplication.main` |
| War in an external Tomcat | `TwinbyBotApplication.configure` (`SpringBootServletInitializer`) |
| Before the context starts | `LineEndingCleaner` (an `EnvironmentPostProcessor` from `spring.factories`) |
| `POST /api/v1/observe` | `ObserveController.observe` → `ObserveService.observe` |
| `GET /api/v1/status`, `POST /api/v1/resume` | `ReviewController` → `ReviewService` |
| `GET /?days=14` | `WebController.dashboard` → `StatsService.stats`, `ReviewService` → `templates/dashboard.html` |
| `GET /profiles?q=…` | `WebController.profiles` → `ProfileSearchService.search` → `templates/profiles.html` |
| `GET /profiles/{id}` | `WebController.profile` → `ReviewService.profile` → `templates/profile.html` |
| `POST /resume` (web) | `WebController.resume`, back to `/` |
| `GET /login`, `POST /login`, `POST /logout` | `WebController.login` (page); the POSTs are Spring Security (`SecurityConfig`) |
| `GET /actuator/health` | Spring Boot Actuator, no token |
| Android | `MainActivity` (launcher) and `ObserverService.onAccessibilityEvent` |

## Where to change what

| Task | Start in |
|---|---|
| A Twinby screen is recognised wrongly | `ScreenClassifier.classify`, then `ProfileExtractor`, `AdCard`, `ChatScreenParser` |
| What happens on a given screen | The `switch` in `ObserveService.observe`, then the matching advisor |
| Scoring rules, thresholds, filters | `ProfileScorer`, `ProfileFilters`, `BotProperties.Scoring`, `prompts/profile-scoring.md` |
| Chat drafts and hand-off | `ChatAdvisor`, `ConversationAgent`, `prompts/conversation.md` |
| Ads and pop-ups | `AdAdvisor`, `IconShape`, `AdDetector`, `AdCloseFinder`, `PopupAdvisor` |
| A new AI provider or provider quirk | `application.yml` (`spring.ai.*`), `AiClient`, `ai.cursor` as the example of a custom `ChatModel` |
| New action or request field | Server `device/*` **and** client `DeviceAction`, `ObserveResponse`, `Snapshot`, `UiNode` (the contract is duplicated, see DEPENDENCIES.md) |
| Schema change | JPA mappings, plus Hibernate auxiliary SQL for FTS5 (see DATABASE.md) |

## Known gaps in this context

Collected from the other documents; each one lists its own in detail.

- Not read line by line: the private helpers of `AdAdvisor` (area and close-button search, lines 261-644),
  `CursorBridge` / `CursorChatModel` beyond their structure and javadoc, the chart drawing in `static/dashboard.js`, the prompt texts, the Python recon scripts beyond their headers.
- Not run: nothing was built or started while writing these documents; behaviour is described from the code.
- The server has no tests; the client has one, `android/app/src/test/.../ProtocolTest.java`.
