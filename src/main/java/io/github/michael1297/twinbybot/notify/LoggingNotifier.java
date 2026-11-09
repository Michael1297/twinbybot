package io.github.michael1297.twinbybot.notify;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class LoggingNotifier implements Notifier {

    @Override
    public void send(String title, String text) {
        log.warn("[notify] {}: {}", title, text);
    }
}
