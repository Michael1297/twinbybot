package io.github.michael1297.twinbybot.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.greypanther.natsort.SimpleNaturalComparator;

import org.apache.commons.logging.Log;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.env.SystemEnvironmentPropertySourceEnvironmentPostProcessor;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * A setenv.sh (or start.sh) saved with Windows line endings gives every variable a trailing "\r": AI_PROVIDER
 * "openai\r" leaves no ChatModel, the device token stops matching the phone, API keys break the HTTP header.
 * This strips trailing CR/LF from environment variables and JVM system properties ({@code -D} in CATALINA_OPTS);
 * application.yml and .properties files are parsed correctly and are not touched.
 * <p>
 * Runs before Boot's own environment post-processor wraps the environment variables, so that wrapper picks up the
 * cleaned values. Registered in META-INF/spring.factories so it runs both for {@code java -jar} and inside Tomcat.
 */
public class LineEndingCleaner implements EnvironmentPostProcessor, Ordered {

    /** Right before Boot replaces the environment variables with its own wrapper. */
    static final int ORDER = SystemEnvironmentPropertySourceEnvironmentPostProcessor.DEFAULT_ORDER - 1;

    private final Log log;

    public LineEndingCleaner(DeferredLogFactory logFactory) {
        this.log = logFactory.getLog(LineEndingCleaner.class);
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        MutablePropertySources sources = env.getPropertySources();
        // Natural order (VAR2 before VAR10); case-sensitive, so names differing in case stay apart.
        TreeSet<String> cleaned = new TreeSet<>(SimpleNaturalComparator.getInstance());
        cleanEnvironment(sources, cleaned);
        cleanSystemProperties(sources, cleaned);
        if (!cleaned.isEmpty()) {
            // Names only: values may be keys or tokens
            log.warn("Removed Windows line endings (\\r) from " + cleaned
                    + "; convert the script that sets them to Unix line endings (sed -i 's/\\r$//' setenv.sh)");
        }
    }

    /** Environment variables never change at runtime, so a cleaned copy is enough. */
    private static void cleanEnvironment(MutablePropertySources sources, TreeSet<String> cleaned) {
        String name = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
        PropertySource<?> source = sources.get(name);
        if (source == null || !(source.getSource() instanceof Map<?, ?> map)) {
            return;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        List<String> dirty = new ArrayList<>();
        map.forEach((key, value) -> {
            Object clean = strip(value);
            if (clean != value) {
                dirty.add(String.valueOf(key));
            }
            copy.put(String.valueOf(key), clean);
        });
        if (dirty.isEmpty()) {
            return;
        }
        cleaned.addAll(dirty);
        // Keep SystemEnvironmentPropertySource: Boot maps SPRING_AI_MODEL_CHAT to spring.ai.model.chat only for it
        sources.replace(name, new SystemEnvironmentPropertySource(name, copy));
    }

    /** System properties can be set later at runtime, so wrap the live map instead of copying it. */
    @SuppressWarnings("unchecked")
    private static void cleanSystemProperties(MutablePropertySources sources, TreeSet<String> cleaned) {
        String name = StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME;
        PropertySource<?> source = sources.get(name);
        if (source == null || source instanceof Cleaned || !(source.getSource() instanceof Map<?, ?> map)) {
            return;
        }
        List<String> dirty = map.entrySet().stream()
                .filter(e -> strip(e.getValue()) != e.getValue())
                .map(e -> String.valueOf(e.getKey()))
                .toList();
        if (dirty.isEmpty()) {
            return;
        }
        cleaned.addAll(dirty);
        sources.replace(name, new Cleaned(name, (Map<String, Object>) map));
    }

    /**
     * Returns the same instance when there is nothing to strip. A value made only of line breaks is left alone:
     * it is meant that way (line.separator is "\r\n" on Windows and "\n" on Linux).
     */
    static Object strip(Object value) {
        if (value instanceof String s && (s.endsWith("\r") || s.endsWith("\n"))) {
            String stripped = s.replaceAll("[\r\n]+$", "");
            return stripped.isEmpty() ? value : stripped;
        }
        return value;
    }

    private static final class Cleaned extends PropertiesPropertySource {

        Cleaned(String name, Map<String, Object> source) {
            super(name, source);
        }

        @Override
        public Object getProperty(String name) {
            return strip(super.getProperty(name));
        }
    }
}
