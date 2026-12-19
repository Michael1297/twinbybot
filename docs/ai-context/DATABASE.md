# Database

One SQLite file. Hibernate derives the schema from JPA mappings. Access: Spring Data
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
- Hibernate: `config.SQLiteDialect`, `ddl-auto: update`, `open-in-view: false`.

## Schema management

Hibernate updates tables and indexes on startup. The mappings declare defaults for required columns such as
`profile.seen_count` so existing rows start at one. SQLite cannot add foreign keys with ALTER TABLE, so
`@JoinColumn` declares inline references. `SQLiteDialect` uses Hibernate's standard UNIQUE handling for schema
creation. During updates it includes all unique constraints in CREATE TABLE and suppresses unsupported
ALTER TABLE commands for adding or dropping those constraints.
Changes that require rebuilding tables need an explicit migration.

Hibernate discovers `config/SearchSchemaContributor` via `META-INF/services`. After the mapped tables, it runs
[search-schema.sql](../../src/main/resources/search-schema.sql) as auxiliary SQL. The statements create the FTS5
virtual table and triggers if absent and backfill missing profiles. The separator is `@@` because trigger bodies
contain semicolons. Hibernate inspects mapped tables individually because FTS5 creates untyped columns
that break grouped JDBC metadata extraction on restart. `ProfileFts` uses a read-only subselect to keep Hibernate from creating an ordinary table.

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
| `app_state` | `key` PK, `value` | — | `policy/AppState`, accessed through `policy/AppStateStore` |
| `profile_fts` | FTS5 virtual table, `rowid` = `profile.id`; `name`, `bio`, `raw_text`, `ai` (reasons + red flags of all decisions), tokenizer `unicode61 remove_diacritics 2`, "ё" stored as "е" | kept by triggers `profile_fts_insert` (after insert on `profile`), `profile_fts_decision_insert` / `_update` (decision reasons, red flags); profiles missing from it are added at start | `review/ProfileFts` (read-only: `rowid` and the hidden column `profile_fts` only), used by `review/ProfileSearchService` |

Entity notes:
- Entities use Lombok `@Getter` and a protected no-args constructor; mutation only through domain methods:
  `Decision.markExecuted`, `Conversation.linkProfile`, `markMatched` (first time only), `touch`.
- Enums are stored as strings (`@Enumerated(EnumType.STRING)`).
- Generated IDs use SQLite integer primary keys (`IDENTITY`). Existing AUTOINCREMENT tables are unchanged.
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
