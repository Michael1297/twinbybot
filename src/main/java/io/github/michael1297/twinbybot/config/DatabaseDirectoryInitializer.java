package io.github.michael1297.twinbybot.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * sqlite-jdbc creates the database file but not its parent directory.
 * Registered in META-INF/spring.factories so it runs both for {@code java -jar} and inside Tomcat.
 */
public class DatabaseDirectoryInitializer implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    private static final String SQLITE_PREFIX = "jdbc:sqlite:";

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        String url = event.getEnvironment().getProperty("spring.datasource.url", "");
        if (!url.startsWith(SQLITE_PREFIX) || url.contains(":memory:")) {
            return;
        }
        Path parent = Path.of(url.substring(SQLITE_PREFIX.length()).split("\\?")[0]).toAbsolutePath().getParent();
        try {
            Files.createDirectories(parent);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create database directory " + parent, e);
        }
    }
}
