package io.github.michael1297.twinbybot.config;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Applies {@code logging.level.*} from application.yml to loggers of Tomcat itself when the app runs as a war in a
 * standalone Tomcat. There Tomcat's connector logs through its own java.util.logging (JULI) to catalina.out, outside
 * the app's Logback, so the yml setting alone reaches only the embedded Tomcat of {@code java -jar}.
 * <p>
 * JULI keeps a separate logger tree per class loader. Tomcat's classes log with the loggers of the class loader that
 * loaded them, so the level is set while that class loader is the thread's context class loader. A logger with no
 * other strong reference may be collected along with its level, so the loggers are kept here.
 * <p>
 * Only {@link #LOGGERS} are handled: Tomcat's loggers that application.yml sets.
 */
@Component
public class TomcatLogLevels implements ApplicationListener<ApplicationStartedEvent> {

    /** "Error parsing HTTP request header": an HTTPS request on the plain HTTP port. */
    static final List<String> LOGGERS = List.of("org.apache.coyote.http11.Http11Processor");

    private static final org.slf4j.Logger log = LoggerFactory.getLogger(TomcatLogLevels.class);
    /** Strong references: java.util.logging keeps loggers weakly, and a collected logger loses its level. */
    private static final List<Logger> KEPT = new CopyOnWriteArrayList<>();

    private final Environment env;

    public TomcatLogLevels(Environment env) {
        this.env = env;
    }

    @Override
    public void onApplicationEvent(ApplicationStartedEvent event) {
        for (String name : LOGGERS) {
            String level = env.getProperty("logging.level." + name);
            Level jul = level == null ? null : toJul(level);
            if (jul == null) {
                continue;
            }
            Class<?> tomcatClass;
            try {
                tomcatClass = Class.forName(name, false, getClass().getClassLoader());
            } catch (ClassNotFoundException | LinkageError e) {
                continue;
            }
            Thread thread = Thread.currentThread();
            ClassLoader previous = thread.getContextClassLoader();
            thread.setContextClassLoader(tomcatClass.getClassLoader());
            try {
                Logger logger = Logger.getLogger(name);
                logger.setLevel(jul);
                KEPT.add(logger);
            } catch (RuntimeException e) {
                log.debug("Cannot set the level of Tomcat's logger {}: {}", name, e.toString());
            } finally {
                thread.setContextClassLoader(previous);
            }
        }
    }

    /** Spring Boot's level names to java.util.logging's; null for an unknown name. */
    static Level toJul(String level) {
        return switch (level.strip().toUpperCase(Locale.ROOT)) {
            case "OFF" -> Level.OFF;
            case "FATAL", "ERROR" -> Level.SEVERE;
            case "WARN", "WARNING" -> Level.WARNING;
            case "INFO" -> Level.INFO;
            case "DEBUG" -> Level.FINE;
            case "TRACE" -> Level.FINEST;
            case "ALL" -> Level.ALL;
            default -> null;
        };
    }
}
