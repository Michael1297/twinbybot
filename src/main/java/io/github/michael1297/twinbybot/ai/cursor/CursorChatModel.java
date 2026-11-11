package io.github.michael1297.twinbybot.ai.cursor;

import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.extern.slf4j.Slf4j;

/**
 * Cursor as a Spring AI chat model, through the local SDK Bridge ({@link CursorBridge}). Each request is one local
 * agent with no built-in tools — it cannot read files or run commands, it only answers: {@code CreateAgent}, then
 * {@code Send} with the prompt, reading the run's stream to its {@code result} (the final assistant text), then
 * {@code DeleteAgent}. A fresh agent per request keeps answers independent: a second message to the same agent would
 * carry the whole earlier conversation.
 * <p>
 * Cursor's message has no system role: system and user texts go in as one text, system first. Screenshots go in as
 * the message's images.
 */
@Slf4j
public class CursorChatModel implements ChatModel {

    private static final String AGENTS = "SdkAgentService";

    private final CursorBridge bridge;
    private final CursorProperties props;
    private final ObjectMapper json;

    public CursorChatModel(CursorBridge bridge, CursorProperties props, ObjectMapper json) {
        this.bridge = bridge;
        this.props = props;
        this.json = json;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        String model = model(prompt.getOptions());
        String agentId = createAgent(model);
        try {
            Outcome outcome = send(agentId, prompt);
            if (!outcome.finished()) {
                throw new IllegalStateException("Cursor run ended " + outcome.status()
                        + (outcome.error().isBlank() ? "" : ": " + outcome.error()));
            }
            if (outcome.text().isBlank()) {
                throw new IllegalStateException("Cursor run finished without a reply");
            }
            log.info("Cursor ({}) answered in {} ms", model, outcome.durationMs());
            return new ChatResponse(List.of(new Generation(new AssistantMessage(outcome.text()))));
        } finally {
            deleteAgent(agentId);
        }
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return ChatOptions.builder().model(props.chat().options().model()).build();
    }

    private String model(ChatOptions options) {
        return options != null && options.getModel() != null && !options.getModel().isBlank()
                ? options.getModel().strip() : props.chat().options().model();
    }

    /** A local agent in the bridge's workspace, with the given model and no built-in tools. */
    private String createAgent(String model) {
        ObjectNode body = json.createObjectNode();
        ObjectNode options = body.putObject("options");
        options.putObject("model").put("id", model);
        options.put("apiKey", props.apiKey());
        options.putObject("local").putArray("cwd").add(bridge.workspace().toString());
        // ToolList present and empty: no built-in tools (files, terminal, search) — the agent only answers.
        options.putObject("tools").putArray("names");
        String agentId = bridge.unary(AGENTS, "CreateAgent", body).path("agentId").asText("");
        if (agentId.isEmpty()) {
            throw new IllegalStateException("Cursor bridge CreateAgent returned no agentId");
        }
        return agentId;
    }

    private record Outcome(String status, String text, String error, long durationMs) {

        boolean finished() {
            return status.endsWith("FINISHED");
        }
    }

    /** Sends the prompt and reads the run's stream to its terminal result. */
    private Outcome send(String agentId, Prompt prompt) {
        ObjectNode body = json.createObjectNode().put("agentId", agentId);
        ObjectNode message = body.putObject("message");
        StringBuilder text = new StringBuilder();
        ArrayNode images = json.createArrayNode();
        for (Message m : prompt.getInstructions()) {
            if (m.getText() != null && !m.getText().isBlank()) {
                text.append(text.isEmpty() ? "" : "\n\n").append(m.getText());
            }
            if (m instanceof UserMessage user) {
                for (Media media : user.getMedia()) {
                    images.addObject().putObject("data")
                            .put("data", Base64.getEncoder().encodeToString(media.getDataAsByteArray()))
                            .put("mimeType", media.getMimeType().toString());
                }
            }
        }
        message.put("text", text.toString());
        if (!images.isEmpty()) {
            message.set("images", images);
        }

        String[] runId = {""};
        String[] lastStatus = {""};
        Outcome[] outcome = {null};
        try {
            bridge.stream(AGENTS, "Send", body, props.timeout(), event -> {
                JsonNode sdkMessage = event.path("sdkMessage");
                if (!sdkMessage.isMissingNode()) {
                    JsonNode payload = sdkMessage.path("message");
                    String id = payload.path("run_id").asText(payload.path("runId").asText(""));
                    if (!id.isEmpty()) {
                        runId[0] = id;
                    }
                    if ("status".equals(sdkMessage.path("type").asText()) && payload.hasNonNull("message")) {
                        lastStatus[0] = payload.get("message").asText();
                    }
                }
                JsonNode result = event.path("result");
                if (!result.isMissingNode()) {
                    JsonNode run = result.path("result");
                    String status = enumName(run.path("status"));
                    if (status.isEmpty() || status.endsWith("UNSPECIFIED")) {
                        status = enumName(result.path("status"));
                    }
                    String error = run.path("errorMessage").asText(result.path("errorCode").asText(lastStatus[0]));
                    outcome[0] = new Outcome(status, run.path("result").asText(""), error,
                            run.path("durationMs").asLong());
                    runId[0] = runId[0].isEmpty() ? result.path("runId").asText("") : runId[0];
                }
                // "done" closes the stream; keepalives (no envelope) are skipped.
                return !event.has("done");
            });
        } catch (TimeoutException e) {
            cancel(runId[0], agentId);
            throw new IllegalStateException(e.getMessage(), e);
        }
        if (outcome[0] == null) {
            throw new IllegalStateException("Cursor run stream ended without a result"
                    + (lastStatus[0].isEmpty() ? "" : ": " + lastStatus[0]));
        }
        return outcome[0];
    }

    /** RunLifecycleStatus as JSON: its name ("RUN_LIFECYCLE_STATUS_FINISHED") or its number. */
    private static String enumName(JsonNode status) {
        if (status.isNumber()) {
            return switch (status.asInt()) {
                case 1 -> "CREATING";
                case 2 -> "RUNNING";
                case 3 -> "FINISHED";
                case 4 -> "ERROR";
                case 5 -> "CANCELLED";
                case 6 -> "EXPIRED";
                default -> "UNSPECIFIED";
            };
        }
        return status.asText("").replace("RUN_LIFECYCLE_STATUS_", "");
    }

    private void cancel(String runId, String agentId) {
        if (runId.isEmpty()) {
            return;
        }
        try {
            bridge.unary(AGENTS, "CancelRun", json.createObjectNode().put("runId", runId).put("agentId", agentId));
        } catch (RuntimeException e) {
            log.debug("Cannot cancel Cursor run {}: {}", runId, e.getMessage());
        }
    }

    /** Agents are stored by the bridge; one per request would pile up. */
    private void deleteAgent(String agentId) {
        ObjectNode body = json.createObjectNode().put("agentId", agentId);
        body.putObject("options").put("cwd", bridge.workspace().toString()).put("apiKey", props.apiKey());
        try {
            bridge.unary(AGENTS, "DeleteAgent", body);
        } catch (RuntimeException e) {
            log.warn("Cannot delete Cursor agent {}: {}", agentId, e.getMessage());
        }
    }
}
