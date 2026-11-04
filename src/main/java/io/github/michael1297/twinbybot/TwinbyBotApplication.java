package io.github.michael1297.twinbybot;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TwinbyBotApplication {

    private static final String SQLITE_PREFIX = "jdbc:sqlite:";

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(TwinbyBotApplication.class);
        app.addListeners(TwinbyBotApplication::createDatabaseDirectory);
        app.run(args);
    }

    /** sqlite-jdbc creates the database file but not its parent directory. */
    static void createDatabaseDirectory(org.springframework.context.ApplicationEvent event) {
        if (!(event instanceof ApplicationEnvironmentPreparedEvent prepared)) {
            return;
        }
        String url = prepared.getEnvironment().getProperty("spring.datasource.url", "");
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
