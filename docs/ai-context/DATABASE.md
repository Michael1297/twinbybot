# Database

One SQLite file. Schema: [src/main/resources/schema.sql](../../src/main/resources/schema.sql). Access: Spring Data
JPA for entities, `JdbcClient` for the key-value table and statistics.

## Location and connections

- File: `TWINBY_DB` if set, else `$TWINBY_HOME/twinby-bot.db` (`TWINBY_HOME` defaults to `~/twinby-bot`); the folder is
  created on start. Code: `config/DataSourceConfig.dataSource`, `util/SqliteDatabase.databaseFile`.
- Pool: HikariCP, `spring.datasource.hikari.maximum-pool-size: 4`, bound onto the data source in `DataSourceConfig`.
- Connection settings (`util/SqliteDatabase.config`): WAL journal, `synchronous=NORMAL`, foreign keys on, busy timeout
  10 s, transaction mode `IMMEDIATE`.
- `util/SqlitePoolDataSource` wraps each connection: ignores sqlite-jdbc's "cannot commit - no transaction is active"
  on Hikari's auto-commit reset, implements `commit()`/`rollback()` without the driver's follow-up `BEGIN IMMEDIATE`,
  and rethrows other failures with SQLState `08003` so Hikari evicts the connection.
- Hibernate: `org.hibernate.community.dialect.SQLiteDialect`, `ddl-auto: none`, `open-in-view: false`.

## Schema management

`spring.sql.init.mode: always` runs `schema.sql` on every start. It has only `CREATE TABLE/INDEX IF NOT EXISTS`, so:

- New tables and indexes appear on the next start.
- The full-text index of profiles is not in `schema.sql` (its triggers contain `;`, on which `spring.sql.init` splits
  scripts): `search-schema.sql`, statements separated by `@@`, read as UTF-8 and run after `spring.sql.init` by
  `config/SearchIndexInitializer` (an `ApplicationRunner` with `ResourceDatabasePopulator`). Also idempotent.
- For existing databases, `SearchIndexInitializer` checks `pragma_table_info` and adds `profile.seen_count`
  if missing. Old profiles start at one because earlier repeat visits were not recorded.

## Tables

```
profile 1 ──< decision                 (decision.profile_id NOT NULL)
profile 1 ──< conversation             (conversation.profile_id nullable)
conversation 1 ──< chat_message        (NOT NULL)
conversation 1 ──< draft               (NOT NULL)
chat_message 1 ──< draft.reply_to_id   (nullable: null = opener)
app_state                              (standalone key-value)
```

| Table | Columns | Constraints | Entity |
|---|---|---|---|
| `profile` | `id`, `fingerprint`, `name`, `age`, `bio`, `raw_text`, `first_seen`, `seen_count` | `fingerprint` UNIQUE NOT NULL | `profile/Profile` |
| `decision` | `id`, `profile_id`, `verdict` (`LIKE`/`SKIP`), `score`, `reasons`, `red_flags` (newline-separated), `source` (`RULES`/`MODEL`/`REFUSED`), `executed`, `created_at` | indexes on `profile_id`, `created_at` | `profile/Decision` (`@ManyToOne` LAZY to `Profile`) |
| `conversation` | `id`, `peer_name`, `profile_id`, `matched_at`, `last_seen_at` | `peer_name` UNIQUE NOT NULL | `chat/Conversation` (`@ManyToOne` **EAGER** to `Profile`) |
| `chat_message` | `id`, `conversation_id`, `direction` (`IN`/`OUT`), `text`, `seen_at` | UNIQUE (`conversation_id`, `direction`, `text`) | `chat/ChatMessage` (LAZY to `Conversation`) |
| `draft` | `id`, `conversation_id`, `reply_to_id`, `text`, `handoff`, `handoff_reason`, `created_at` | — | `chat/Draft` (LAZY to `Conversation`, `ChatMessage`) |
| `app_state` | `key` PK, `value` | — | none; `policy/AppStateStore` |
| `profile_fts` | FTS5 virtual table, `rowid` = `profile.id`; `name`, `bio`, `raw_text`, `ai` (reasons + red flags of all decisions), tokenizer `unicode61 remove_diacritics 2`, "ё" stored as "е" | kept by triggers `profile_fts_insert` (after insert on `profile`), `profile_fts_decision_insert` / `_update` (decision reasons, red flags); profiles missing from it are added at start | `review/ProfileFts` (read-only: `rowid` and the hidden column `profile_fts` only), used by `review/ProfileSearchService` |

Entity notes:
- Entities use Lombok `@Getter` and a protected no-args constructor; mutation only through domain methods:
  `Decision.markExecuted`, `Conversation.linkProfile`, `markMatched` (first time only), `touch`.
- Enums are stored as strings (`@Enumerated(EnumType.STRING)`).
- IDs are `IDENTITY` (SQLite `AUTOINCREMENT`).
- `StatsService` reads `created_at`, `matched_at` as epoch milliseconds (`rs.getLong`); its javadoc states timestamps
  are stored that way by the dialect. Not checked against a real database file here.

### `app_state` keys

| Key | Written by | Value |
|---|---|---|
| `paused_until` | `PolicyEngine.pause` | ISO instant; `9999-12-31T00:00:00Z` = until resumed |
| `pause_reason` | `PolicyEngine.pause` | `ScreenType` name |
| `swipe_limits` | `PolicyEngine.updateLimits` | `maxLikes,minDelayMs,maxDelayMs` (`SwipeLimits.encode`) |

`AppStateStore` javadoc also mentions "last action time"; no code writes such a key.

## Queries

| Repository / class | Method or SQL | Used by |
|---|---|---|
| `ProfileRepository` | `findByFingerprint` | `FeedProfiles.stored` |
| | `findFirstByNameOrderByFirstSeenDesc` | `ChatAdvisor.chat` (link a chat to a profile by name) |
| `DecisionRepository` | `findFirstByProfileOrderByCreatedAtDesc` | `FeedAdvisor` |
| | `countByVerdictAndExecutedTrueAndCreatedAtAfter` | `PolicyEngine.autoLikesToday` |
| | `findRecent(Pageable)` (JPQL, `join fetch profile`) | `ChatAdvisor.onMatch` (last 50), `ReviewService.recentDecisions` |
| `ConversationRepository` | `findByPeerName` | `ChatAdvisor` |
| `ChatMessageRepository` | `findByConversationAndDirectionAndText` | `ChatAdvisor.chat` (dedupe) |
| | `findLatest(conversation, Pageable)` (newest first) | `ChatAdvisor.history` (`historyLimit`, default 20) |
| `DraftRepository` | `findFirstByConversationAndReplyToOrderByIdDesc` | `ChatAdvisor.chat` (one draft per incoming message) |
| | `findFirstByConversationAndReplyToIsNullOrderByIdDesc` | opener lookup |
| | `findRecent(Pageable)` (`join fetch conversation`) | `ReviewService.recentDrafts` |
| `AppStateStore` | `select/insert … on conflict do update/delete` on `app_state` | `PolicyEngine` |
| `StatsService` | raw `select count(*)`, per-day selects on `decision`, `conversation`, `draft`, `chat_message` | `WebController.dashboard` |
| `ProfileSearchService` | Criteria API (Hibernate's `HibernateCriteriaBuilder`): `profile` + latest `decision` (entity left join on a `max(id)` subquery), optional join to `ProfileFts` with `profile_fts = ?` (FTS5's `MATCH`; quoted prefix words, column filter), `snippet()` / `bm25()` through `cb.function`, `setFirstResult/setMaxResults` + `count` | `WebController.profiles` |

## Data rules worth knowing before a change

- A profile is identified by its fingerprint: SHA-256 of Twinby's own profile id (the 15-20 digit number first on a
  loaded card) when the card shows it, otherwise of name + age + bio prefix (the only kind before; such profiles are
  still found by it). With the id, a half-loaded card or an edited bio is the same profile.
- A conversation is identified only by the name in the chat header: two matches with the same name merge
  (also stated in the README).
- Message order is the order the bot saw them (`id`), not the chat's own order.
- No `@Transactional`: find-or-create sequences (`Profile`, `Conversation`, `ChatMessage`) are separate statements; a
  concurrent duplicate would hit the UNIQUE constraints. The client sends one observation at a time, so this was not
  observed as a problem; it is a property of the code, not a reported bug.
- The local `data/twinby-bot.db` in the working tree is git-ignored and was not opened.
