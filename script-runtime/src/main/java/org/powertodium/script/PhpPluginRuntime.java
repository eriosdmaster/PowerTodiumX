package org.powertodium.script;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * PHP 8.2+ worker with a line-delimited JSON RPC boundary.
 * PHP plugins are trusted code and run as a separate OS process, not a sandbox.
 */
public final class PhpPluginRuntime implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = Logger.getLogger("PowerTodiumX/PHP");
    private final AtomicLong requestIds = new AtomicLong();
    private final BiFunction<String, JsonNode, JsonNode> hostCalls;
    private final Path workerFile;
    private final Process process;
    private final BufferedReader input;
    private final BufferedWriter output;
    private volatile boolean closed;
    private long currentTick;

    public PhpPluginRuntime(Path workingDirectory, BiFunction<String, JsonNode, JsonNode> hostCalls) throws Exception {
        this.hostCalls = hostCalls;
        Path runtimeDir = workingDirectory.resolve(".powertodium/php-runtime");
        Files.createDirectories(runtimeDir);
        workerFile = runtimeDir.resolve("worker.php");
        try (InputStream stream = PhpPluginRuntime.class.getResourceAsStream("/php-runtime/worker.php")) {
            if (stream == null) throw new IOException("Embedded PHP worker resource is missing");
            Files.copy(stream, workerFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        String php = System.getProperty("powertodium.php", System.getenv().getOrDefault("PHP_BINARY", "php"));
        process = new ProcessBuilder(php, workerFile.toAbsolutePath().toString())
                .directory(workingDirectory.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        input = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        output = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    }

    public List<String> boot(List<Map<String, Object>> plugins) throws Exception {
        ObjectNode message = JSON.createObjectNode();
        message.put("type", "boot");
        message.set("plugins", JSON.valueToTree(plugins));
        write(message);
        List<String> loaded = new ArrayList<>();
        while (true) {
            JsonNode frame = read();
            String type = frame.path("type").asText();
            if ("host_call".equals(type)) {
                processHostCall(frame);
            } else if ("plugin_loaded".equals(type)) {
                loaded.add(frame.path("name").asText());
                LOG.info("PHP plugin enabled: " + frame.path("name").asText());
            } else if ("plugin_error".equals(type)) {
                LOG.log(Level.SEVERE, "PHP plugin " + frame.path("name").asText() + " failed: " + frame.path("error").asText());
            } else if ("boot_result".equals(type)) {
                return List.copyOf(loaded);
            } else {
                throw new IOException("Unexpected PHP worker boot frame: " + frame);
            }
        }
    }

    public void dispatchEvent(String eventClass, JsonNode payload, long tick) throws Exception {
        currentTick = tick;
        request("dispatch_event", Map.of("event", eventClass, "data", payload, "tick", tick));
    }

    public boolean dispatchCommand(String name, JsonNode sender, List<String> args, String owner) throws Exception {
        ObjectNode values = JSON.createObjectNode();
        values.put("name", name);
        values.set("sender", sender == null ? JSON.createObjectNode() : sender);
        values.set("args", JSON.valueToTree(args));
        if (owner != null) values.put("owner", owner);
        JsonNode result = request("dispatch_command", values);
        return result.path("value").asBoolean(false);
    }

    public void tick(long tick) throws Exception {
        currentTick = tick;
        request("tick", Map.of("tick", tick));
    }

    public long currentTick() { return currentTick; }

    private JsonNode request(String action, Object values) throws Exception {
        long id = requestIds.incrementAndGet();
        ObjectNode message = JSON.createObjectNode();
        message.put("id", id);
        message.put("action", action);
        message.setAll((ObjectNode) JSON.valueToTree(values));
        write(message);
        while (true) {
            JsonNode frame = read();
            if ("host_call".equals(frame.path("type").asText())) {
                processHostCall(frame);
                continue;
            }
            if ("result".equals(frame.path("type").asText()) && frame.path("id").asLong(-1) == id) {
                if (!frame.path("ok").asBoolean(false)) throw new IllegalStateException("PHP worker: " + frame.path("error").asText());
                return frame;
            }
            throw new IOException("Unexpected PHP worker frame: " + frame);
        }
    }

    private void processHostCall(JsonNode frame) throws IOException {
        long id = frame.path("id").asLong();
        String method = frame.path("method").asText();
        JsonNode args = frame.path("arguments");
        ObjectNode response = JSON.createObjectNode();
        response.put("type", "host_result");
        response.put("id", id);
        try {
            JsonNode value = hostCalls.apply(method, args);
            response.put("ok", true);
            if (value != null) response.set("value", value);
        } catch (RuntimeException error) {
            response.put("ok", false);
            response.put("error", error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
        }
        write(response);
    }

    private JsonNode read() throws IOException {
        String line = input.readLine();
        if (line == null) throw new IOException("PHP worker exited (exit=" + (process.isAlive() ? "alive" : process.exitValue()) + ")");
        return JSON.readTree(line);
    }

    private void write(JsonNode message) throws IOException {
        output.write(JSON.writeValueAsString(message));
        output.newLine();
        output.flush();
    }

    @Override public void close() throws Exception {
        if (closed) return;
        closed = true;
        if (process.isAlive()) {
            try { request("shutdown", Map.of()); } catch (Exception ignored) {}
        }
        process.destroy();
        if (process.isAlive()) process.destroyForcibly();
        input.close();
        output.close();
    }
}
