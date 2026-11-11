package io.github.michael1297.twinbybot.ai.cursor;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import org.springframework.beans.factory.DisposableBean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.extern.slf4j.Slf4j;

/**
 * Cursor's SDK Bridge (https://github.com/cursor/sdk-bridge): a local process that embeds Cursor's TypeScript SDK and
 * serves it over the Connect protocol on a loopback port. This class owns that process — starts it on first use,
 * restarts it when it died, stops it with the server — and speaks Connect's JSON variant over HTTP/1.1: unary calls
 * are a POST with a JSON body, server streams send and receive enveloped frames (1 flags byte, 4-byte big-endian
 * length, payload) ending with a frame flagged 0x02 that carries the error, if any.
 * <p>
 * Handshake (docs/protocol.md): the bridge prints {@code cursor-sdk-bridge ready {json}} to stderr with its URL and
 * the file holding the bearer token every call must carry. That line is never logged: older bridges put the token in
 * it. Errors carry an {@code sdk.v1.SdkErrorDetails} (protobuf, base64) with a stable code; rate and usage limits are
 * reported as "HTTP 429" / "HTTP 402" with "Retry-After", the form AiClient reads to pause requests.
 */
@Slf4j
public class CursorBridge implements DisposableBean {

    private static final String READY = "cursor-sdk-bridge ready ";
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(60);
    private static final int END_STREAM = 0x02;
    /** sdk.v1.SdkErrorCode values that mean "slow down" and "out of money / plan". */
    private static final int RATE_LIMIT_EXCEEDED = 18;
    private static final int AGENT_BUSY = 15;
    private static final int USAGE_LIMIT_EXCEEDED = 14;
    private static final int PLAN_REQUIRED = 3;

    private final CursorProperties props;
    private final ObjectMapper json;
    private final Path workspace;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "cursor-sdk-bridge-watchdog");
        t.setDaemon(true);
        return t;
    });

    private Process process;
    private String url;
    private String token;

    public CursorBridge(CursorProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
        this.workspace = Path.of(props.bridge().workspace()).toAbsolutePath().normalize();
    }

    /** The folder the bridge and its agents work in. */
    public Path workspace() {
        return workspace;
    }

    /** A unary call: {@code POST /sdk.v1.<service>/<method>} with a JSON body. */
    public JsonNode unary(String service, String method, JsonNode body) {
        Endpoint endpoint = endpoint();
        HttpRequest request = request(endpoint, service, method, "application/json")
                .timeout(CALL_TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes(body)))
                .build();
        HttpResponse<byte[]> response = send(request, HttpResponse.BodyHandlers.ofByteArray(), method);
        if (response.statusCode() != 200) {
            throw error(method, readTree(response.body()), response.statusCode());
        }
        return response.body().length == 0 ? json.createObjectNode() : readTree(response.body());
    }

    /**
     * A server-streaming call. Each message goes to {@code onMessage}, which returns false to stop reading early. When
     * the stream is not over within {@code timeout}, it is cut and {@link TimeoutException} is thrown (wrapped).
     */
    public void stream(String service, String method, JsonNode body, Duration timeout, Predicate<JsonNode> onMessage)
            throws TimeoutException {
        Endpoint endpoint = endpoint();
        byte[] payload = bytes(body);
        ByteBuffer frame = ByteBuffer.allocate(5 + payload.length).put((byte) 0).putInt(payload.length).put(payload);
        HttpRequest request = request(endpoint, service, method, "application/connect+json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(frame.array()))
                .build();
        HttpResponse<InputStream> response = send(request, HttpResponse.BodyHandlers.ofInputStream(), method);
        AtomicBoolean timedOut = new AtomicBoolean();
        try (InputStream in = response.body()) {
            if (response.statusCode() != 200) {
                throw error(method, readTree(in.readAllBytes()), response.statusCode());
            }
            ScheduledFuture<?> cut = watchdog.schedule(() -> {
                timedOut.set(true);
                closeQuietly(in);
            }, timeout.toMillis(), TimeUnit.MILLISECONDS);
            try {
                DataInputStream frames = new DataInputStream(in);
                while (true) {
                    int flags = frames.readUnsignedByte();
                    byte[] message = new byte[frames.readInt()];
                    frames.readFully(message);
                    JsonNode node = message.length == 0 ? json.createObjectNode() : readTree(message);
                    if ((flags & END_STREAM) != 0) {
                        if (node.hasNonNull("error")) {
                            throw error(method, node.get("error"), 200);
                        }
                        return;
                    }
                    if (!onMessage.test(node)) {
                        return;
                    }
                }
            } finally {
                cut.cancel(false);
            }
        } catch (EOFException e) {
            throw new IllegalStateException("Cursor bridge " + method + ": the stream ended without its last frame", e);
        } catch (IOException e) {
            if (timedOut.get()) {
                throw new TimeoutException("Cursor bridge " + method + ": no answer within " + timeout.toSeconds()
                        + " s");
            }
            throw new UncheckedIOException("Cursor bridge " + method + ": " + e.getMessage(), e);
        }
    }

    private record Endpoint(String url, String token) {
    }

    private HttpRequest.Builder request(Endpoint endpoint, String service, String method, String contentType) {
        return HttpRequest.newBuilder(URI.create(endpoint.url() + "/sdk.v1." + service + "/" + method))
                .header("Content-Type", contentType)
                .header("Connect-Protocol-Version", "1")
                .header("Authorization", "Bearer " + endpoint.token());
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler, String method) {
        try {
            return http.send(request, handler);
        } catch (IOException e) {
            throw new UncheckedIOException("Cursor bridge " + method + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling the Cursor bridge", e);
        }
    }

    // ---- the bridge process ----

    private synchronized Endpoint endpoint() {
        if (process == null || !process.isAlive()) {
            if (process != null) {
                log.warn("cursor-sdk-bridge exited with code {}; starting it again", process.exitValue());
            }
            start();
        }
        return new Endpoint(url, token);
    }

    private void start() {
        try {
            Files.createDirectories(workspace);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create the Cursor workspace " + workspace, e);
        }
        ProcessBuilder builder = new ProcessBuilder(props.bridge().bin(), "--workspace", workspace.toString())
                .directory(workspace.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        builder.environment().put("CURSOR_API_KEY", props.apiKey());
        builder.environment().put("CURSOR_SDK_CLIENT_LANGUAGE", "java");
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start the Cursor SDK Bridge '" + props.bridge().bin()
                    + "' (set CURSOR_SDK_BRIDGE_BIN, see docs/cursor.md): " + e.getMessage(), e);
        }
        JsonNode ready = awaitReadyLine(process);
        if (ready.path("schemaVersion").asInt() != 1 || !"tcp".equals(ready.path("transport").asText())
                || !"connect".equals(ready.path("protocol").asText())) {
            stopProcess();
            throw new IllegalStateException("Unsupported Cursor SDK Bridge: schemaVersion "
                    + ready.path("schemaVersion").asText() + ", transport " + ready.path("transport").asText()
                    + ", protocol " + ready.path("protocol").asText());
        }
        url = ready.hasNonNull("url") ? ready.get("url").asText()
                : "http://" + ready.path("host").asText("127.0.0.1") + ":" + ready.path("port").asInt();
        token = ready.hasNonNull("authToken") ? ready.get("authToken").asText() : readToken(ready);
        JsonNode version = unaryStarted("SdkBridgeControlService", "GetVersion");
        log.info("Cursor SDK Bridge {} (protocol {}) is up at {}, workspace {}",
                version.path("bridgeVersion").asText("?"), version.path("protocolVersion").asText("?"), url,
                workspace);
        logModels();
    }

    /** A call right after the handshake, before {@link #endpoint()} may be re-entered. */
    private JsonNode unaryStarted(String service, String method) {
        Endpoint endpoint = new Endpoint(url, token);
        HttpRequest request = request(endpoint, service, method, "application/json")
                .timeout(CALL_TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<byte[]> response = send(request, HttpResponse.BodyHandlers.ofByteArray(), method);
        if (response.statusCode() != 200) {
            stopProcess();
            throw error(method, readTree(response.body()), response.statusCode());
        }
        return readTree(response.body());
    }

    /** The account's models, once, so the model id for docs/cursor.md can be taken from the log. */
    private void logModels() {
        ObjectNode body = json.createObjectNode();
        body.putObject("options").put("apiKey", props.apiKey());
        try {
            Endpoint endpoint = new Endpoint(url, token);
            HttpRequest request = request(endpoint, "SdkCursorService", "ListModels", "application/json")
                    .timeout(CALL_TIMEOUT)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(bytes(body)))
                    .build();
            HttpResponse<byte[]> response = send(request, HttpResponse.BodyHandlers.ofByteArray(), "ListModels");
            if (response.statusCode() != 200) {
                throw error("ListModels", readTree(response.body()), response.statusCode());
            }
            StringBuilder ids = new StringBuilder();
            for (JsonNode model : readTree(response.body()).path("items")) {
                ids.append(ids.isEmpty() ? "" : ", ").append(model.path("id").asText());
            }
            log.info("Cursor models for this key (CURSOR_MODEL): {}", ids);
        } catch (RuntimeException e) {
            log.warn("Cannot list Cursor models: {}", e.getMessage());
        }
    }

    private JsonNode awaitReadyLine(Process started) {
        CompletableFuture<JsonNode> ready = new CompletableFuture<>();
        Thread reader = new Thread(() -> scanStderr(started, ready), "cursor-sdk-bridge-stderr");
        reader.setDaemon(true);
        reader.start();
        try {
            return ready.get(props.startupTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            stopProcess();
            throw new IllegalStateException("The Cursor SDK Bridge printed no ready line within "
                    + props.startupTimeout().toSeconds() + " s");
        } catch (ExecutionException e) {
            stopProcess();
            throw new IllegalStateException(e.getCause().getMessage(), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            stopProcess();
            throw new IllegalStateException("Interrupted while starting the Cursor SDK Bridge", e);
        }
    }

    /** Reads stderr for as long as the process lives: a full pipe would block the bridge. */
    private void scanStderr(Process started, CompletableFuture<JsonNode> ready) {
        Deque<String> lastLines = new ArrayDeque<>();
        try (BufferedReader err = new BufferedReader(
                new InputStreamReader(started.getErrorStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = err.readLine()) != null) {
                if (!ready.isDone() && line.startsWith(READY)) {
                    try {
                        ready.complete(json.readTree(line.substring(READY.length())));
                    } catch (IOException e) {
                        ready.completeExceptionally(new IllegalStateException("Invalid ready line from the bridge"));
                    }
                    continue;
                }
                log.debug("cursor-sdk-bridge: {}", line);
                if (!ready.isDone()) {
                    lastLines.addLast(line);
                    if (lastLines.size() > 20) {
                        lastLines.removeFirst();
                    }
                }
            }
        } catch (IOException e) {
            log.debug("cursor-sdk-bridge stderr closed: {}", e.getMessage());
        }
        ready.completeExceptionally(new IllegalStateException(
                "The Cursor SDK Bridge exited before it was ready: " + String.join(" | ", lastLines)));
    }

    private String readToken(JsonNode ready) {
        String file = ready.path("authTokenFile").asText("");
        try {
            String value = Files.readString(Path.of(file)).strip();
            if (value.isEmpty()) {
                throw new IllegalStateException("The Cursor bridge's token file " + file + " is empty");
            }
            return value;
        } catch (IOException e) {
            stopProcess();
            throw new UncheckedIOException("Cannot read the Cursor bridge's token file " + file, e);
        }
    }

    @Override
    public synchronized void destroy() {
        if (process != null && process.isAlive()) {
            try {
                ObjectNode body = json.createObjectNode().put("graceSeconds", 2);
                HttpRequest request = request(new Endpoint(url, token), "SdkBridgeControlService", "Shutdown",
                        "application/json").timeout(Duration.ofSeconds(5))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(bytes(body))).build();
                http.send(request, HttpResponse.BodyHandlers.discarding());
            } catch (IOException | RuntimeException e) {
                log.debug("Cursor bridge Shutdown failed: {}", e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        stopProcess();
        watchdog.shutdownNow();
    }

    private void stopProcess() {
        Process p = process;
        process = null;
        if (p == null || !p.isAlive()) {
            return;
        }
        // A launcher script (bridge.cmd / .sh) leaves the real bridge as its child.
        p.descendants().forEach(ProcessHandle::destroy);
        p.destroy();
        try {
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroyForcibly();
        }
    }

    // ---- errors ----

    /** A Connect error ({@code {"code": …, "message": …, "details": […]}}) as an exception AiClient understands. */
    private IllegalStateException error(String method, JsonNode error, int httpStatus) {
        String code = error.path("code").asText("http " + httpStatus);
        String message = error.path("message").asText("");
        SdkError details = sdkError(error.path("details"));
        int sdkCode = details == null ? 0 : details.code();
        String marker = sdkCode == RATE_LIMIT_EXCEEDED || sdkCode == AGENT_BUSY || "resource_exhausted".equals(code)
                ? "HTTP 429 " : sdkCode == USAGE_LIMIT_EXCEEDED || sdkCode == PLAN_REQUIRED ? "HTTP 402 " : "";
        String retryAfter = details != null && details.retryAfterSeconds() > 0
                ? " \"Retry-After\": \"" + details.retryAfterSeconds() + "\"" : "";
        String text = details != null && !details.message().isBlank() ? details.message() : message;
        return new IllegalStateException("Cursor bridge " + method + ": " + marker + code
                + (details == null ? "" : " (sdk error " + sdkCode + ")") + retryAfter + ": " + text
                + (details == null || details.requestId().isBlank() ? "" : " [request " + details.requestId() + "]"));
    }

    private record SdkError(int code, String message, long retryAfterSeconds, String requestId) {
    }

    /** {@code sdk.v1.SdkErrorDetails} from the error's details: base64 protobuf, read by hand (4 fields). */
    private static SdkError sdkError(JsonNode details) {
        for (JsonNode detail : details) {
            if (!detail.path("type").asText().endsWith("SdkErrorDetails")) {
                continue;
            }
            try {
                byte[] bytes = Base64.getDecoder().decode(detail.path("value").asText());
                ProtoReader proto = new ProtoReader(bytes);
                int code = 0;
                String message = "";
                String requestId = "";
                long retryAfter = 0;
                while (proto.more()) {
                    long tag = proto.varint();
                    int field = (int) (tag >>> 3);
                    int wire = (int) (tag & 7);
                    if (field == 2 && wire == 0) {
                        code = (int) proto.varint();
                    } else if (field == 3 && wire == 2) {
                        message = new String(proto.bytes(), StandardCharsets.UTF_8);
                    } else if (field == 1 && wire == 2) {
                        requestId = new String(proto.bytes(), StandardCharsets.UTF_8);
                    } else if (field == 6 && wire == 2) {
                        ProtoReader duration = new ProtoReader(proto.bytes());
                        while (duration.more()) {
                            long t = duration.varint();
                            if ((t >>> 3) == 1 && (t & 7) == 0) {
                                retryAfter = duration.varint();
                            } else {
                                duration.skip((int) (t & 7));
                            }
                        }
                    } else {
                        proto.skip(wire);
                    }
                }
                return new SdkError(code, message, retryAfter, requestId);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    /** Just enough of the protobuf wire format for SdkErrorDetails. */
    private static final class ProtoReader {
        private final byte[] data;
        private int pos;

        ProtoReader(byte[] data) {
            this.data = data;
        }

        boolean more() {
            return pos < data.length;
        }

        long varint() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                byte b = data[pos++];
                value |= (long) (b & 0x7F) << shift;
                if (b >= 0) {
                    return value;
                }
            }
            throw new IllegalArgumentException("bad varint");
        }

        byte[] bytes() {
            int length = (int) varint();
            byte[] out = new byte[length];
            System.arraycopy(data, pos, out, 0, length);
            pos += length;
            return out;
        }

        void skip(int wire) {
            switch (wire) {
                case 0 -> varint();
                case 1 -> pos += 8;
                case 2 -> bytes();
                case 5 -> pos += 4;
                default -> throw new IllegalArgumentException("unsupported wire type " + wire);
            }
        }
    }

    // ---- JSON ----

    private byte[] bytes(JsonNode body) {
        try {
            return json.writeValueAsBytes(body);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private JsonNode readTree(byte[] body) {
        try {
            return body == null || body.length == 0 ? json.createObjectNode() : json.readTree(body);
        } catch (IOException e) {
            return json.createObjectNode().put("code", "unknown")
                    .put("message", new String(body, StandardCharsets.UTF_8));
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // Cutting a stream that timed out.
        }
    }
}
