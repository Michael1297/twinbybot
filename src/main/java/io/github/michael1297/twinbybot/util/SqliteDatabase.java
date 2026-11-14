package io.github.michael1297.twinbybot.util;

import java.nio.file.Path;

import org.sqlite.SQLiteConfig;

import lombok.experimental.UtilityClass;

/** Where TwinbyBot's SQLite database lives and how every connection to it is opened. */
@UtilityClass
public final class SqliteDatabase {

    public static final String FILE_NAME = "twinby-bot.db";

    public static Path databaseFile(Path dataDir) {
        return dataDir.resolve(FILE_NAME).toAbsolutePath();
    }

    public static SQLiteConfig config() {
        SQLiteConfig config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
        config.enforceForeignKeys(true);
        config.setBusyTimeout(10_000);
        // BEGIN IMMEDIATE takes the write lock up front, so pooled writers wait on busy_timeout
        // instead of failing with SQLITE_BUSY_SNAPSHOT when upgrading a read snapshot.
        config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
        return config;
    }
}
