package io.github.michael1297.twinbybot.policy;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Schema for the key-value store. AppStateStore uses SQLite upserts through JdbcClient. */
@Entity
class AppState {

    @Id
    private String key;
    private String value;
}
