package io.github.michael1297.twinbybot.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sql.DataSource;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.zaxxer.hikari.HikariDataSource;

import lombok.extern.slf4j.Slf4j;

import io.github.michael1297.twinbybot.util.SqliteDatabase;
import io.github.michael1297.twinbybot.util.SqlitePoolDataSource;

/**
 * The SQLite database through a Hikari pool: {@code TWINBY_DB} when set, otherwise {@code twinby-bot.db} in
 * {@code TWINBY_HOME}; its folder is created when missing (sqlite-jdbc creates the file, not the folder). Pool
 * settings come from {@code spring.datasource.hikari}. Hibernate's dialect is set in application.yml.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class DataSourceConfig {

    @Bean
    public DataSource dataSource(
            @Value("${TWINBY_HOME:${user.home}/twinby-bot}") String home,
            @Value("${TWINBY_DB:}") String databaseFile,
            Environment environment) {
        Path dbFile = StringUtils.isBlank(databaseFile) ? SqliteDatabase.databaseFile(Path.of(home)) : Path.of(databaseFile.strip()).toAbsolutePath();
        try {
            Files.createDirectories(dbFile.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create the database folder " + dbFile.getParent(), e);
        }
        log.info("Using SQLite DataSource at {}", dbFile);

        DataSourceProperties sqlite = new DataSourceProperties();
        sqlite.setUrl("jdbc:sqlite:" + dbFile);
        HikariDataSource dataSource = sqlite.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        Binder.get(environment).bind("spring.datasource.hikari", Bindable.ofInstance(dataSource));
        applySqliteDataSource(dataSource);
        return dataSource;
    }

    /**
     * {@link SqlitePoolDataSource} applies {@link SqliteDatabase#config()} on open and ignores the
     * extra {@code COMMIT} Hikari issues from {@code setAutoCommit(true)} after Hibernate has
     * already committed. sqlite-jdbc reports that as "cannot commit - no transaction is active".
     * Leaving pool auto-commit on avoids {@code BEGIN IMMEDIATE} on every new connection.
     */
    private static void applySqliteDataSource(HikariDataSource dataSource) {
        SqlitePoolDataSource sqlite = new SqlitePoolDataSource(SqliteDatabase.config());
        sqlite.setUrl(dataSource.getJdbcUrl());
        dataSource.setDataSource(sqlite);
    }
}
