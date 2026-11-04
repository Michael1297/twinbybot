package io.github.michael1297.twinbybot.policy;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Small key-value store in SQLite for state that must survive restarts (pauses, last action time). */
@Component
public class AppStateStore {

    private final JdbcClient jdbc;

    public AppStateStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> get(String key) {
        return jdbc.sql("select value from app_state where key = ?")
                .param(key)
                .query(String.class)
                .optional();
    }

    public void put(String key, String value) {
        jdbc.sql("insert into app_state (key, value) values (?, ?) on conflict (key) do update set value = excluded.value")
                .params(key, value)
                .update();
    }

    public void remove(String key) {
        jdbc.sql("delete from app_state where key = ?").param(key).update();
    }
}
