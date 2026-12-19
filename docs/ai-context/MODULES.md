# Modules

Server base: `src/main/java/io/github/michael1297/twinbybot/`. Client base:
`android/app/src/main/java/io/github/michael1297/twinbybot/client/`. All server beans use constructor injection
(mostly Lombok `@RequiredArgsConstructor`). "Uses" lists direct dependencies only.

## Server

### `device` — the contract with the phone

| Class | Purpose |
|---|---|
| `ObserveController` | `POST /api/v1/observe` → `ObserveService.observe`. |
| `ObserveRequest` | Record: `deviceId`, `packageName`, screen size, `nodes`, optional base64 screenshot + MIME, `autoSwipe`, `closeAds`, foreground `activity`, `limits`. |
| `UiNode` | One accessibility node (text, description, class, `Bounds`, clickable/editable/selected, `depth`, `hint`, `viewId`). `label()` joins text and description (hint for an empty field); `idName()` strips the package from `viewId`. |
| `ObserveResponse` | `screen`, `status`, `actions`. |
| `DeviceAction` | `Type` = `NOTIFY`, `COPY_TEXT`, `SWIPE_RIGHT`, `SWIPE_LEFT`, `BACK`, `TAP`, `STOP`; factories `notify`, `copy`, `stop`, `gesture`, `tap`. |
| `SwipeLimits` | Daily auto-like cap and min/max gesture delay; `DEFAULT` (30, 4 s, 11 s), `normalized`, `encode`/`decode` for `app_state`. |

### `observe` — orchestration

| Class | Purpose | Uses |
|---|---|---|
| `ObserveService` | Entry for every observation; classification, AI ad check for unknown screens, pop-up override, pause handling, dispatch by `ScreenType`, status line. | `ScreenClassifier`, `PolicyEngine`, `FeedAdvisor`, `ChatAdvisor`, `AdAdvisor`, `AdDetector`, `PopupAdvisor`, `ScreenDumper`, `Notifier`, `AiClient` |
| `FeedAdvisor` | Profile card: find or create `Profile`, score once into a `Decision`, hint or swipe; `retryIfStuck`, `swipeDidNotTake`, `skipUnreadable`, static `isFeedCard`. In-memory `Cache<Long, Sent>` of sent swipes. | `ProfileExtractor`, `FeedProfiles`, `DecisionRepository`, `ProfileScorer`, `PolicyEngine`, `Clock` |
| `ChatAdvisor` | `onMatch` (new match sheet → opener) and `onChat` (parse chat, store messages, draft a reply or opener, hand-off). | `ChatScreenParser`, `ChatReader`, `ConversationAgent`, chat and profile repositories, `DecisionRepository`, `Notifier`, `BotProperties`, `Clock` |
| `AdAdvisor` | Closes ads in auto mode: full-screen ads by their cross (rules, then `AdCloseFinder`); feed ads by cross, Back on an open menu, or swipe. Public: `advise(screen, adActivity)`, `findCloseButton(screen)`. Caches tries per ad. | `PolicyEngine`, `AdCloseFinder`, `ProfileExtractor`, `AdCard`, `ScreenClassifier`, `IconShape`, `Clock` |
| `PopupAdvisor` | Twinby pop-ups by title words (`twinby.popups.titles`); `find`, `advise` (tap dismiss button, then Back, notice after 3 tries). | `PolicyEngine`, `Stems`, `Clock` |
| `IconShape` | Package-private: tells a cross from "⋮" on the screenshot by the glyph's bounding box. | `java.awt`/`ImageIO` |
| `ScreenDumper` | Optional JSON dumps of requests to `$TWINBY_HOME/dumps`, keeps 100. | Jackson `ObjectMapper` |

### `screen` — recognition

| Class | Purpose |
|---|---|
| `Screen` | Read-only view over a request: all text `lines()`, case-insensitive `contains*`, `parentOf`/`subtreeEnd` computed from pre-order depths, `hasBottomInput`, `isTwinby`. |
| `ScreenClassifier` | `classify` (ordered rules, see BUSINESS_LOGIC.md); ad helpers `isAdActivity`, `isAdLabel`, `isAdMarking`, `hasLegalAdMarking` (erid, ИНН/ОГРН, "О рекламе"), `firstAdNode`, `hasAdCard`, `profileCardOnTop`, package-private `adOnTop`. |
| `AdCard` | Locates an ad by label or legal marking and its container (`find`, `isCard`). |
| `ScreenType` | `FEED`, `FEED_EMPTY`, `MATCH`, `CHATS_LIST`, `CHAT`, limit/block types, `PAYWALL`, `AD`, `POPUP`, `TECH_WORK`, `NO_CONNECTION`, `OTHER_APP`, `UNKNOWN`. |

### `profile` — profiles and decisions

| Class | Purpose |
|---|---|
| `ProfileExtractor` | `extract(screen)` → `ProfileCard` (name, age, bio, Twinby compatibility %, raw text, fingerprint). Finds the "Name, age" header, restricts text to the top card (`topProfileCard` by `profileFeed-ProfileCard` id, larger/clickable wins) or climbs the tree, and cuts out ad cards. `profileFeed-Button-Compatibility` becomes "Совместимость", so the percentage next to it is found (`readable`, also applied on display to stored profiles). `twinbyId` = the 15-20 digit Twinby id line; `fingerprint` = SHA-256 of `twinby:<id>` when there is one, else of name, age, first 300 chars of normalised bio (also kept as `legacyFingerprint`). Also `headerNode`, `area`. |
| `ProfileCard` | Record read from the screen. |
| `Profile`, `Decision`, `Verdict` | JPA entities and enum (see DATABASE.md). `Decision.Source` = `RULES`, `MODEL`, `REFUSED`. |
| `FeedProfiles` | Records a visit when the readable profile changes on a device. Saves the last profile ID in `app_state` under `last-feed-profile:<deviceId>` in the same transaction. |
| `ProfileRepository`, `DecisionRepository` | Spring Data repositories. |

### `chat` — conversations

| Class | Purpose |
|---|---|
| `ChatScreenParser` | `parse(screen)` → `ChatScreen(peerName, lines, empty)`: name from the top 15 %, bubbles between header and input, direction by which edge is closer (right = ours), time/date and chrome lines removed. |
| `Conversation`, `ChatMessage`, `Draft` | JPA entities (see DATABASE.md). |
| `ConversationRepository`, `ChatMessageRepository`, `DraftRepository` | Spring Data repositories. |

### `ai` — LLM access

| Class | Purpose |
|---|---|
| `AiClient` | The only class that calls `ChatModel`. `complete(system, user, images, type)` on the main provider, `completeChat(system, user, type)` on the chat provider and model; `pause()` (per provider), `provider()`, `model()`, `chatProvider()`, `chatModel()`, `isConfigured()`, `isChatConfigured()`. Fails the start on an unknown `AI_CHAT_PROVIDER`. Exceptions `AiException`, `AiRefusal`. |
| `ChatProviders` | `ChatModel` of a second provider for chat drafts, built on first use in a child context with only that provider's auto-configuration; closed with the server. |
| `AiExchangeDumper` | Debug, only with `twinby.debug.dump-ai` (`TWINBY_DUMP_AI`): a `RestClientCustomizer` + interceptor on the RestClient Spring AI's clients are built from; writes each raw request/response body to `$TWINBY_HOME/ai-dumps` (newest 200), key headers masked, OAuth token exchange skipped. Not Cursor. |
| `Prompts` | Package-private: `render(file, vars)` from `classpath:prompts/` as UTF-8 through Spring AI `PromptTemplate`; `text(Resource)` for criteria/persona. |
| `ProfileScorer` | `score(card, screenshot)` → `ProfileScore`: age range and stop words (`applyRules`), `ProfileFilters.beforeModel`, model with `profile-scoring.md`, `ProfileFilters.afterModel` on the model's `Facts`, own threshold and red-flag rule. |
| `ProfileFilters` | `twinby.scoring.filters`: verification and distance from text; children, smoking, alcohol, height, goal, education, zodiac from the model's facts; `unknown: pass|skip`. |
| `ProfileScore` | Record: verdict, score, reasons, red flags, source. |
| `ConversationAgent` | `draft(peerName, profile, history)` with `conversation.md` + persona, optional separate model (`twinby.ai.chat-model`); forces hand-off on keyword markers in the last incoming message. |
| `ChatReader` | LLM fallback that reads a chat (`chat-reader.md`), lines tagged header/left/right/centre; cached; off with `twinby.chat.ai-reader=false`. |
| `AdDetector` | "Is this screen an ad?" (`ad-check.md`), cached; off with `twinby.ads.ai-check=false`. |
| `AdCloseFinder` | "Which numbered node closes the ad?" (`ad-close.md`), optional screenshot, cached. |

### `ai.cursor` — Cursor provider

Active only when `spring.ai.model.chat=cursor` (`CursorConfig`, `@ConditionalOnProperty`).

| Class | Purpose |
|---|---|
| `CursorConfig` | Declares `CursorBridge` and `CursorChatModel` beans. |
| `CursorProperties` | `spring.ai.cursor.*`: key, model, bridge binary and workspace, timeouts. |
| `CursorChatModel` | Spring AI `ChatModel`: per request `CreateAgent` → `Send` (stream to result) → `DeleteAgent`; system and user text merged. |
| `CursorBridge` | Owns the `cursor-sdk-bridge` child process (start on first use, restart, stop on shutdown via `DisposableBean`), speaks the Connect protocol (unary JSON and enveloped streams), maps SDK errors to "HTTP 429/402" messages that `AiClient` understands. |

### `policy`

| Class | Purpose |
|---|---|
| `PolicyEngine` | `pauseFor(type)` (static table), `pause`, `resume`, `currentPause`, `limits`/`updateLimits`, `canAutoSwipe`, `autoLikesToday` (count of executed LIKE decisions since local midnight), `nextActionDelayMs` (random in limits). |
| `AppStateStore` | `get`/`put`/`remove` on the `app_state` table through `JdbcClient`. |

### `review` — status API and web pages

| Class | Purpose |
|---|---|
| `ReviewController` | REST for the phone: `GET /api/v1/status`, `POST /api/v1/resume`. |
| `ReviewService` | Recent decisions and drafts, one profile with its decisions and chat, status, resume; view records `DecisionView`, `ProfileView`, `DraftView`, `StatusView`. |
| `WebController` | Thymeleaf pages: `GET /` (stats, `days` 1-90), `GET /profiles` (search), `GET /profiles/{id}` (404 if unknown), `POST /resume`, `GET /login`. |
| `ProfileSearchService` | Profile search: words through FTS5 (`profile_fts`), filters on the latest decision (verdict, auto, source, score) and the profile (first seen, age), sort, 50 per page, highlighted snippet as escaped HTML; built with the Criteria API. Records `ProfileSearch` (query parameters), `Hit`, `Result`. |
| `ProfileFts` | Read-only entity over the FTS5 table `profile_fts` for the search's Criteria queries. |
| `StatsService` | Totals, per-day likes/skips/auto-swipes/matches/drafts, histogram of model scores; raw SQL through `JdbcClient`. |
| `WebFormat` | Bean `fmt` for the templates: Russian dates in the server's zone, numbers, percentages, names. |

### `config`, `util`, `notify`

| Class | Purpose |
|---|---|
| `BotProperties` | `@ConfigurationProperties("twinby")` record: `deviceToken`, `ai` (sendImages, chatModel), `scoring` (thresholds, stop words, criteria, `Filters`), `conversation` (persona, historyLimit). Other `twinby.*` keys (`chat.ai-reader`, `ads.ai-check`, `popups.titles`, `debug.dump-screens`) are read with `@Value`. |
| `DeviceToken` | The validated `twinby.device-token`, compared in constant time. |
| `DeviceTokenInterceptor` | `X-Device-Token` check on `/api/**` + its own `WebMvcConfigurer` registration. |
| `SecurityConfig` | Spring Security: a stateless open chain for `/api/**` and `/actuator/**`, form login with the token, CSRF and remember-me for the pages. |
| `DataSourceConfig` | Builds the Hikari `DataSource` over `SqlitePoolDataSource`. |
| `LineEndingCleaner` | `EnvironmentPostProcessor` that strips `\r`/`\n` endings. |
| `AnthropicOptionsFix` | `BeanPostProcessor` nulling Anthropic sampling options. |
| `TomcatLogLevels` | Sets JULI levels for Tomcat loggers on `ApplicationStartedEvent`. |
| `ClockConfig` | `Clock.systemDefaultZone()` bean. |
| `util.SqliteDatabase` | DB file name and `SQLiteConfig` (WAL, NORMAL sync, FKs, busy timeout, IMMEDIATE). |
| `util.SqlitePoolDataSource` | Wraps connections so Hikari's auto-commit reset and commit/rollback work with sqlite-jdbc. |
| `util.JsonUtils` | `jsonObject(text)`: the JSON object in a model's answer (code fences, lost braces); `strictJson(json)`: strict JSON, a Python dict read by Serpent (`ast.literal_eval` rules), then Jackson with single quotes. |
| `util.FileNaturalComparator` | `Comparator<Path>` by file name in natural order, ignoring case (java-nat-sort's `CaseInsensitiveSimpleNaturalComparator`); `INSTANCE`. |
| `util.Stems` | `of(text)` → Russian (Snowball) and English (Porter) stems; `containsPhrase`. Used by `ProfileScorer` (stop words), `PopupAdvisor` (titles) and `ScreenClassifier` (paywall words). |
| `notify.Notifier` / `LoggingNotifier` | Out-of-band messages; only a log implementation exists. |

## Resources

| Path | Used by |
|---|---|
| [prompts/profile-scoring.md](../../src/main/resources/prompts/profile-scoring.md) (`{criteria}`) | `ProfileScorer` |
| [prompts/criteria.md](../../src/main/resources/prompts/criteria.md) | default `twinby.scoring.criteria` |
| [prompts/stop-words.txt](../../src/main/resources/prompts/stop-words.txt) | default `twinby.scoring.stop-words` |
| [prompts/conversation.md](../../src/main/resources/prompts/conversation.md) (`{persona}`) | `ConversationAgent` |
| [prompts/persona.md](../../src/main/resources/prompts/persona.md) | default `twinby.conversation.persona` |
| [prompts/chat-reader.md](../../src/main/resources/prompts/chat-reader.md) | `ChatReader` |
| [prompts/ad-check.md](../../src/main/resources/prompts/ad-check.md) | `AdDetector` |
| [prompts/ad-close.md](../../src/main/resources/prompts/ad-close.md) | `AdCloseFinder` |
| [templates/dashboard.html](../../src/main/resources/templates/dashboard.html) | Stats page; a decision row links to `/profiles/{id}`; chart numbers inlined for `static/dashboard.js` |
| [templates/profiles.html](../../src/main/resources/templates/profiles.html) | Profile search: form with the filters, result table, pager; `static/rows.js` makes rows clickable (also on the stats page) |
| [search-schema.sql](../../src/main/resources/search-schema.sql) | FTS5 table `profile_fts`, its triggers and fill-up; registered by `config/SearchSchemaContributor` for Hibernate schema updates |
| [templates/profile.html](../../src/main/resources/templates/profile.html) | One stored profile: bio, decisions, the card's raw text |
| [templates/login.html](../../src/main/resources/templates/login.html), [fragments.html](../../src/main/resources/templates/fragments.html) | Token login form; shared head, tile and decision cells |

## Android client

| Class | Purpose |
|---|---|
| `ObserverService` | Accessibility service (window content, no gestures, only `com.twinby`). Debounce 700 ms, resend unchanged screen after 30 s, and look again 30 s after every answer even without events (a still screen fires none), one request in flight with a "pending" flag, remembers the foreground activity class, drives `ScreenKeeper`, shows status/alerts. |
| `ScreenReader` | Walks `AccessibilityNodeInfo` pre-order (≤1500 nodes, depth ≤40) into `Snapshot`. |
| `Snapshot`, `UiNode` | Request model and JSON (`org.json`); `Snapshot.signature` for change detection. |
| `BotApi` | `HttpURLConnection` calls with `X-Device-Token`; `observe`, `status`, `resume`; `ApiException`. |
| `ObserveResponse`, `DeviceAction` | Parse the answer; unknown action types map to `UNKNOWN`. |
| `ActionExecutor` | Executes actions once per ref: hint notification, clipboard copy, alert on `STOP`, delayed gesture through `AutoSwipeService`; ad taps (`ref` starting `ad-`) also need `closeAds`. |
| `RefTracker` | LRU set of seen refs (capacity 500). |
| `AutoSwipeService` | Gesture service: a randomised swipe (from 15-27 % to 93-99 % of width, at 42-60 % of height, slight slope and arc, 200-320 ms), 60 ms tap, global Back; records the last result for the settings screen. |
| `ScreenshotService` | `takeScreenshot` (Android 11+), ≤1/1.1 s, scaled to 720 px JPEG q70, detects black (FLAG_SECURE) frames. |
| `ScreenKeeper` | Keeps the screen on with an overlay/wake lock while Twinby is in front, released after 10 min idle. |
| `Notifications` | Channels `hints`, `alerts`, `status`; hint slots by ref prefix; hints time out after 10 min. |
| `BotSettings` | SharedPreferences: server URL, token, auto-swipe, close ads, keep screen on, device id, limits with bounds. |
| `MainActivity` | Settings UI built in code; status/resume buttons; shows which services are enabled. |

## Tooling outside the build

| Path | Purpose |
|---|---|
| [tools/recon/](../../tools/recon/) | APK analysis: `strs.py` (strings from `libapp.so`), `dexlib.py` + `dexcallers.py`, `dexrefs.py`, `dexpkg.py`, `dexclass.py`, `dexstrusers.py` (DEX lookups), `axml.py` (binary XML/resources). Only headers were read for this document. |
