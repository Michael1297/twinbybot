# Business logic

Server paths are relative to `src/main/java/io/github/michael1297/twinbybot/`. Numbers are the constants in the code
at the time of writing; check the class before relying on one.

## Modes

| Mode | Condition | What the server may send |
|---|---|---|
| Copilot (default) | request `autoSwipe=false` | `NOTIFY`, `COPY_TEXT`, `STOP` |
| Auto-like | request `autoSwipe=true` (the phone's switch on **and** `AutoSwipeService` running) | also `SWIPE_LEFT/RIGHT`, `BACK`, `TAP` |
| Close ads | `autoSwipe && closeAds` (`ObserveService.closesAds`) | ad handling via `AdAdvisor` |

Gestures are further limited by `PolicyEngine.canAutoSwipe`: no active pause and fewer executed LIKEs today than the
phone's cap. Over the cap the feed falls back to hints; the status line says so (`ObserveService.botStatus`).

## 1. Screen classification — `screen/ScreenClassifier.classify`

First match wins:

1. Package not `com.twinby` → `OTHER_APP` (a null package counts as Twinby).
2. Foreground activity of an ad SDK (`isAdActivity`: `adactivity`, `.ads.`, `interstitial`, `rewarded`) → `AD`.
3. Text markers → `BLOCKED`, `RESTRICTED`, `ANOMALY_LIMIT` ("Слишком много лайков"), `MESSAGE_RATE_LIMIT`,
   `LIKES_LIMIT`, `VERIFICATION`, `CAPTCHA`, `TECH_WORK`, `NO_CONNECTION`, `MATCH` ("Новая пара"…), `FEED_EMPTY`.
4. Editable field + "Сообщение"/"Message" → `CHAT`; an input in the lower 45 % on a screen with no profile → `CHAT`.
5. A profile card and an ad card both present and which is on top can be told (`adOnTop`: larger area, then
   clickable) → `AD`, `FEED`, or `UNKNOWN` (profile on top but its header unreadable).
6. Legal ad marking with no profile → `AD`.
7. Profile + ad card, order unknown → `FEED`.
8. ≥2 paywall words (премиум, подписка, безлимит, …; matched by Russian and English stems, `util/Stems`) outside the profile cards
   (`profileFeed-ProfileCard` subtrees: a profile may write about Premium) → `PAYWALL`.
9. Readable profile → `FEED`.
10. Sponsored label → `AD`; "Чаты" → `CHATS_LIST`; else `UNKNOWN`.

Then in `ObserveService.observe`:
- `UNKNOWN` + close-ads mode + no profile card on top + a close-like button in the top-right
  (`AdAdvisor.findCloseButton`) + `AdDetector.isAd` (LLM, cached) → `AD`.
- Any type except `OTHER_APP`, `CHAT` and pause screens: a configured pop-up title on screen → `POPUP`.

The text markers come from Twinby 2.5.0's strings; the class javadoc says they still need checking on real dumps.

## 2. Pauses — `policy/PolicyEngine`

| Screen | Pause |
|---|---|
| `ANOMALY_LIMIT` | 24 h |
| `LIKES_LIMIT` | 12 h |
| `MESSAGE_RATE_LIMIT` | 1 h |
| `BLOCKED`, `RESTRICTED`, `VERIFICATION`, `CAPTCHA` | until `POST /api/v1/resume` |

On such a screen: store the pause in `app_state`, notify once (`Notifier`), answer `STOP` with a Russian reason.
While a pause is active every observation gets no actions. `resume` clears both keys.

Separately, `AiClient` pauses **LLM requests** (not the bot) after HTTP 402 (10 min) or 429 (1 min) or the
`Retry-After` value, per provider: a paused chat provider (`AI_CHAT_PROVIDER`) stops only drafts. The reason is
appended to the phone's status line (the chat provider's as "Черновики (<provider>): …").

## 3. Feed: scoring and swiping — `observe/FeedAdvisor.advise`

1. `ProfileExtractor.extract` → `ProfileCard`; no header → nothing. A top card (known by its card id) that shows no
   Twinby id yet is still loading: nothing for up to 5 s (`FeedAdvisor.stillLoading`), then it is taken as it is.
2. Find `Profile` by fingerprint (then by the legacy name/age/bio fingerprint of profiles stored earlier), or save a
   new one.
3. If the profile has no `Decision`, score it (`ai/ProfileScorer.score`) and save the decision:
   1. Rules (`Decision.Source.RULES`, score 0, SKIP): age outside `min-age`..`max-age`; a stop word or phrase matched
      by stems (`util/Stems`); `ProfileFilters.beforeModel` (not verified when `verified-only`; distance over
      `max-distance-km`, or unknown with `unknown: skip`).
   2. Model with `prompts/profile-scoring.md` (+ criteria file, + screenshot if `AI_SEND_IMAGES`): answer
      `verdict`, `score`, `reasons`, `redFlags`, `facts`.
   3. Model refused (prose, not JSON) → SKIP, source `REFUSED`, so the feed moves on.
   4. `ProfileFilters.afterModel` on `facts` (children, smoking, alcohol, height, looking-for, education, zodiac) →
      SKIP with "Фильтр: …" first among the reasons.
   5. The server's own rule: LIKE becomes SKIP if `score < like-threshold` (75) or any red flag.
   6. LLM unavailable → no decision is saved; the phone gets `NOTIFY "ИИ недоступен"`.
4. Decision not yet executed:
   - auto-like allowed → mark executed, remember the send time, `SWIPE_RIGHT` (LIKE) / `SWIPE_LEFT` (SKIP) after a random
     delay; ref `decision:<id>`.
   - otherwise → hint `NOTIFY` "👍 Лайк · 82% · Имя" with reasons and ⚠ red flags.
5. Decision already executed and the card is still there (auto mode, `retryIfStuck`): after 20 s re-send the swipe
   (ref `:retryN`), twice; then notify "Свайп не срабатывает" once and keep retrying every 60 s. The send times live in
   a Caffeine cache, so after a restart the count starts from the first observation.

A profile is scored once ever (per fingerprint); copilot hints are shown once per decision ref.

Related branches in `ObserveService`:
- `FEED` with an ad card next to the profile, close-ads mode, top card unknown, and the profile's swipe sent ≥20 s ago
  (`FeedAdvisor.swipeDidNotTake`) → treat as an ad on top: `AdAdvisor.advise`.
- `UNKNOWN` screen that has `profileFeed-…` labels (`FeedAdvisor.isFeedCard`) → `skipUnreadable`: in auto mode
  `SWIPE_LEFT`, at most once per 30 s window; nothing is stored.
- `PAYWALL` in auto mode with swipes allowed → `BACK`.

## 4. New match — `observe/ChatAdvisor.onMatch`

Among the last 50 decisions, take LIKEs; pick the one whose name appears on screen, else the most recent. None →
`NOTIFY "Профиль не найден в истории бота"`. Find or create the `Conversation` by name, set `matched_at` once, link the
profile, notify "Новая пара" the first time, then reuse or create the opener draft (`replyTo = null`) and send it.

## 5. Chat — `observe/ChatAdvisor.onChat`

1. `ChatScreenParser.parse` (layout rules). If it found nothing, found no bubbles on a non-empty chat, or took every
   bubble as ours, ask `ChatReader` (LLM, cached per screen text; off with `twinby.chat.ai-reader=false`). An LLM error
   falls back to the rules' result when there is one.
2. Find or create the conversation by peer name; link a profile by name if none; update `last_seen_at`.
3. Store each bubble unless the same (conversation, direction, text) exists.
4. No messages → opener draft (once). Last message ours → nothing (wait). Last message theirs → one draft per incoming
   message (`replyTo`), built from the last `history-limit` (20) messages.
5. Drafting (`ai/ConversationAgent.draft`): `prompts/conversation.md` + persona, via `AiClient.completeChat`: optional `AI_CHAT_PROVIDER` (another provider)
   and `AI_CHAT_MODEL`. Hand-off if the
   model says so **or** the last incoming message contains a marker (телефон, встрет, свидан, телеграм, instagram,
   "ты бот", нейросет, chatgpt, …). Hand-off also goes to `Notifier`.
6. Actions: normal draft → `NOTIFY` + `COPY_TEXT` (ref `draft:<id>`); hand-off → `NOTIFY "✋ Ответьте сами"` with the draft
   in the text, **not** copied. LLM unavailable → `NOTIFY "ИИ недоступен — черновика нет"`.

The server never sends a message; the person pastes and sends.

## 6. Ads — `observe/AdAdvisor.advise` (close-ads mode only)

Background on Twinby's ad types: [docs/recon-ads-popups.md](../recon-ads-popups.md). Tries are grouped in 15 s windows.

- **Full-screen ad** (ad SDK activity): find the cross in the top-right of the screen by label, then as an unlabelled
  button, then as an icon; if none, `AdCloseFinder` (LLM, numbered nodes, optional screenshot). Found → `TAP`;
  nothing (e.g. a countdown) → wait and log once.
- **Feed ad card** (`skipFeedAd`), area = the ad's container or the band around its label, without Twinby's bars:
  - its menu is open (≥2 menu items) → `BACK`, then the next sighting within 30 s is swiped;
  - first try: a labelled cross, or an unlabelled Flutter icon in the corner that `IconShape` does not see as "⋮" →
    `TAP` (nodes of the native Yandex card, recognised by Android class names, and `ad_feedback` are never tapped);
  - otherwise or after a tap that did not help → swipe: the first swipe left (a left swipe on a profile only skips it),
    later ones in the direction of Twinby's "Свайпнуть вправо/влево" hint;
  - on the 3rd try → `NOTIFY "Реклама не уходит"`, and the bot keeps trying. Tries are forgotten after 4 windows.
- "Paid removal" buttons (Премиум, "Скрыть рекламу", …) are excluded from close candidates.

## 7. Twinby pop-ups — `observe/PopupAdvisor`

Found by a node whose stems contain all stems of a configured title (`TWINBY_POPUP_TITLES`, default
"Дайте о себе знать"), container = nearest ancestor ≥60 % wide and ≥12 % high.
- Copilot → `NOTIFY "Окно Twinby мешает ленте"`.
- Auto → first 10 s window: `TAP` the dismiss button (best first: "Не сейчас"/"Позже"/"Нет, спасибо", then
  "Закрыть"/"Пропустить"/×, then "Понятно"; "OK" is never used), else a small unlabelled clickable in the top-right
  corner; later windows → `BACK`; from the 3rd window on → also `NOTIFY "Окно Twinby не закрывается"`.

## 8. Status and review

- Status line for the phone: `paused: <reason> …`, `copilot`, `auto-like`, or `auto-like: дневной лимит N исчерпан…`,
  plus the AI pause reason on a second line (`ObserveService.status`).
- `GET /api/v1/status`: pause, today's auto-likes vs cap, provider, model, chat model, whether a key is set, AI pause.
- Web page `/` (Thymeleaf, behind the token login): totals, per-day series in the server's time zone for 7/14/30/90
  days, histogram of model scores (source `MODEL`), the 20 latest decisions and 8 latest drafts, the pause banner
  with "Снять паузу"; reloads itself once a minute while visible.
- `/profiles/{id}`: the stored profile (name, age, bio, raw card text, first seen), its chat's peer and match time if
  any, and every decision on it, newest first; 404 for an unknown id. A row of "Последние решения" links to it.

## Client-side rules that complete the logic

- `ObserverService`: debounce 700 ms; resend an unchanged screen after 30 s (this is what drives the server's retry
  timers); one request in flight.
- `ActionExecutor`: once per ref; gestures only with the phone's auto-swipe on and the service running; ad taps
  (`ad-…`) also need close-ads; gestures run after `delayMs`.
- `BotSettings`: limits default to 30 likes and 4–11 s; bounds 0–500 likes, 1–120 s delays.

## Not verified

- No end-to-end run; flows are traced from the code.
- The private search helpers of `AdAdvisor` (area, candidates, ranks; lines 261-644) are summarised from their
  javadoc and the calls above, not traced line by line.
- Prompt texts in `src/main/resources/prompts/` were not reviewed; only how they are filled and parsed.
