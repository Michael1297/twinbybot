package io.github.michael1297.twinbybot.ai.cursor;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Cursor through its SDK Bridge ({@code spring.ai.cursor.*}), laid out like Spring AI's own providers so the rest of
 * the server reads the key and the model the same way. See docs/cursor.md.
 *
 * @param apiKey         user or service account API key from the Cursor dashboard (Team Admin keys are not accepted)
 * @param chat           {@code chat.options.model}: a model id the account has (the bridge logs them at start)
 * @param bridge         where the {@code cursor-sdk-bridge} executable is and the folder its agents work in
 * @param timeout        longest wait for one answer
 * @param startupTimeout longest wait for the bridge to start and print its ready line
 */
@ConfigurationProperties("spring.ai.cursor")
public record CursorProperties(
        @DefaultValue("not-set") String apiKey,
        @DefaultValue Chat chat,
        @DefaultValue Bridge bridge,
        @DefaultValue("120s") Duration timeout,
        @DefaultValue("30s") Duration startupTimeout) {

    public record Chat(@DefaultValue Options options) {
    }

    public record Options(@DefaultValue("composer-2") String model) {
    }

    /**
     * @param bin       the executable: a path, or a name found on PATH
     * @param workspace the agents' working folder; the bridge is started there. Agents get no tools, so it stays
     *                  empty; it only must exist
     */
    public record Bridge(
            @DefaultValue("cursor-sdk-bridge") String bin,
            @DefaultValue("cursor-workspace") String workspace) {
    }
}
