package io.github.michael1297.twinbybot.observe;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import net.greypanther.natsort.CaseInsensitiveSimpleNaturalComparator;

import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

import io.github.michael1297.twinbybot.device.ObserveRequest;
import io.github.michael1297.twinbybot.screen.ScreenType;

/**
 * Saves what the phone sent, to tune screen recognition against the real Twinby UI.
 * Off by default; turn on with TWINBY_DUMP_SCREENS=true. Files land in $TWINBY_HOME/dumps, newest {@value #KEEP} kept.
 * They contain other people's profiles and chats: delete them when done.
 */
@Component
@Slf4j
public class ScreenDumper {

    private static final int KEEP = 100;
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final boolean enabled;
    private final Path dir;
    private final ObjectMapper mapper;

    public ScreenDumper(@Value("${twinby.debug.dump-screens:false}") boolean enabled,
            @Value("${TWINBY_HOME:${user.home}/twinby-bot}") String home, ObjectMapper mapper) {
        this.enabled = enabled;
        this.dir = Path.of(home, "dumps");
        this.mapper = mapper;
        if (enabled) {
            log.warn("Screen dumps are on: observations are saved to {}", dir.toAbsolutePath());
        }
    }

    public void dump(ObserveRequest request, ScreenType type) {
        if (!enabled) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(LocalDateTime.now().format(NAME) + "-" + type + ".json");
            mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), request);
            prune();
        } catch (IOException e) {
            log.warn("Cannot save screen dump to {}: {}", dir, e.getMessage());
        }
    }

    private void prune() throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(p -> p.toString().endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString(),
                            CaseInsensitiveSimpleNaturalComparator.getInstance()))
                    .toList();
        }
        for (int i = 0; i < files.size() - KEEP; i++) {
            Files.deleteIfExists(files.get(i));
        }
    }
}
