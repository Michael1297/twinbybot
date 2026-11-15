package io.github.michael1297.twinbybot.config;

import java.nio.charset.StandardCharsets;

import javax.sql.DataSource;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Creates the full-text index of profiles (search-schema.sql: an FTS5 table, triggers that keep it current, and a
 * fill-up of profiles missing from it). Not part of schema.sql: spring.sql.init splits scripts on ";", which the
 * trigger bodies contain. Runs after spring.sql.init has created the tables.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexInitializer implements ApplicationRunner {

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource("search-schema.sql"));
        populator.setSeparator("@@");
        // The script folds "ё" to "е": read it as UTF-8, not in the platform encoding (cp1251 on Windows).
        populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        populator.execute(dataSource);
        log.info("Profile search index is ready");
    }
}
