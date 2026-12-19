CREATE TABLE IF NOT EXISTS profile (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    fingerprint TEXT    NOT NULL UNIQUE,
    name        TEXT,
    age         INTEGER,
    bio         TEXT,
    raw_text    TEXT,
    first_seen  TIMESTAMP NOT NULL,
    seen_count  INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS decision (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    profile_id INTEGER NOT NULL REFERENCES profile (id),
    verdict    TEXT    NOT NULL,
    score      INTEGER NOT NULL,
    reasons    TEXT,
    red_flags  TEXT,
    source     TEXT    NOT NULL,
    executed   BOOLEAN NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_decision_profile ON decision (profile_id);
CREATE INDEX IF NOT EXISTS idx_decision_created ON decision (created_at);

CREATE TABLE IF NOT EXISTS conversation (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    peer_name    TEXT    NOT NULL UNIQUE,
    profile_id   INTEGER REFERENCES profile (id),
    matched_at   TIMESTAMP,
    last_seen_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS chat_message (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    conversation_id INTEGER NOT NULL REFERENCES conversation (id),
    direction       TEXT    NOT NULL,
    text            TEXT    NOT NULL,
    seen_at         TIMESTAMP NOT NULL,
    UNIQUE (conversation_id, direction, text)
);

CREATE TABLE IF NOT EXISTS draft (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    conversation_id INTEGER NOT NULL REFERENCES conversation (id),
    reply_to_id     INTEGER REFERENCES chat_message (id),
    text            TEXT    NOT NULL,
    handoff         BOOLEAN NOT NULL DEFAULT 0,
    handoff_reason  TEXT,
    created_at      TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS app_state (
    key   TEXT PRIMARY KEY,
    value TEXT
);
