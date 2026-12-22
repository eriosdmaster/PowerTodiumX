package dev.powertodiumx.javascriptapi;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.powertodiumx.utilities.Preconditions;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public final class JavaScriptRuntime implements AutoCloseable {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final java.lang.reflect.Type MAP_TYPE = new TypeToken<Map<String, Object>>() { }.getType();

    private final Path executable;
    private final Duration timeout;
    private volatile JavaScriptBridge bridge;
    private NodeProcess process;

    public JavaScriptRuntime() {
        this(defaultExecutable());
    }

    public JavaScriptRuntime(Path executable) {
        this(executable, Duration.ofSeconds(15), (method, arguments) -> {
            throw new UnsupportedOperationException("No JavaScript bridge configured for " + method);
        });
    }

    public JavaScriptRuntime(Path executable, Duration timeout, JavaScriptBridge bridge) {
        this.executable = Preconditions.requireNonNull(executable, "executable");
        this.timeout = Preconditions.requireNonNull(timeout, "timeout");
        this.bridge = Preconditions.requireNonNull(bridge, "bridge");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
    }

    public static Path defaultExecutable() {
        String configured = System.getProperty("powertodiumx.node.binary");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv().getOrDefault("NODE_BINARY", "node");
        }
        return Path.of(configured);
    }

    public void setBridge(JavaScriptBridge bridge) {
        if (process != null) {
            throw new IllegalStateException("Cannot replace the JavaScript bridge while Node is running");
        }
        this.bridge = Preconditions.requireNonNull(bridge, "bridge");
    }

    public JavaScriptResult execute(String code) {
        Preconditions.requireNotBlank(code, "code");
        return execute(List.of("-e", code));
    }

    public synchronized JsonObject request(String action, Map<String, Object> parameters) {
        Preconditions.requireNotBlank(action, "action");
        Preconditions.requireNonNull(parameters, "parameters");
        if (process == null) {
            try {
                process = new NodeProcess(executable, timeout, bridge);
                process.start();
            } catch (IOException exception) {
                throw new JavaScriptExecutionException("Cannot start Node.js runtime: " + executable, exception);
            }
        }
        return process.request(action, parameters);
    }

    public synchronized boolean isRunning() {
        return process != null && process.isRunning();
    }

    @Override
    public synchronized void close() {
        if (process != null) {
            process.close();
            process = null;
        }
    }

    private JavaScriptResult execute(List<String> arguments) {
        try {
            List<String> command = new ArrayList<>();
            command.add(executable.toString());
            command.addAll(arguments);
            Path stdout = Files.createTempFile("powertodiumx-node-stdout-", ".txt");
            Path stderr = Files.createTempFile("powertodiumx-node-stderr-", ".txt");
            try {
                Process child = new ProcessBuilder(command).redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start();
                if (!child.waitFor(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS)) {
                    child.destroy();
                    if (!child.waitFor(250, TimeUnit.MILLISECONDS)) {
                        child.destroyForcibly();
                    }
                    throw new JavaScriptExecutionException("Node.js execution timed out after " + timeout);
                }
                return new JavaScriptResult(child.exitValue(), Files.readString(stdout), Files.readString(stderr));
            } finally {
                Files.deleteIfExists(stdout);
                Files.deleteIfExists(stderr);
            }
        } catch (IOException | InterruptedException exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new JavaScriptExecutionException("Node.js execution failed", exception);
        }
    }

    private static final class NodeProcess implements AutoCloseable {
        private final Path executable;
        private final Duration timeout;
        private final JavaScriptBridge bridge;
        private final BlockingQueue<String> responses = new LinkedBlockingQueue<>();
        private final Object writeLock = new Object();
        private Path directory;
        private Process process;
        private BufferedWriter input;
        private Path errors;
        private long nextId;
        private volatile boolean closed;

        private NodeProcess(Path executable, Duration timeout, JavaScriptBridge bridge) {
            this.executable = executable;
            this.timeout = timeout;
            this.bridge = bridge;
        }

        private void start() throws IOException {
            directory = Files.createTempDirectory("powertodiumx-node-runtime-");
            Path script = directory.resolve("bridge.js");
            try (InputStream resource = JavaScriptRuntime.class.getResourceAsStream("/todium/node-bridge.js")) {
                if (resource == null) {
                    throw new IOException("Missing Node.js bridge resource");
                }
                Files.copy(resource, script);
            }
            errors = directory.resolve("stderr.log");
            process = new ProcessBuilder(executable.toString(), script.toString()).redirectError(errors.toFile()).start();
            input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            Thread reader = new Thread(() -> {
                try {
                    String line;
                    while ((line = output.readLine()) != null) {
                        responses.offer(line);
                    }
                } catch (IOException exception) {
                    if (!closed) {
                        responses.offer("{\"ok\":false,\"error\":\"Node output stream failed\"}");
                    }
                }
            }, "powertodiumx-node-reader");
            reader.setDaemon(true);
            reader.start();
        }

        private JsonObject request(String action, Map<String, Object> parameters) {
            ensureRunning();
            long id = ++nextId;
            JsonObject request = new JsonObject();
            request.addProperty("id", id);
            request.addProperty("action", action);
            request.add("params", GSON.toJsonTree(parameters).getAsJsonObject());
            try {
                write(request);
                while (true) {
                    String line = responses.poll(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS);
                    if (line == null) {
                        throw new JavaScriptExecutionException("Node.js request timed out: " + action + "; " + Files.readString(errors));
                    }
                    JsonObject response = JsonParser.parseString(line).getAsJsonObject();
                    if (response.has("javaCall")) {
                        handleJavaCall(response.getAsJsonObject("javaCall"));
                        continue;
                    }
                    if (response.has("id") && response.get("id").getAsLong() != id) {
                        throw new JavaScriptExecutionException("Node.js response id mismatch: " + line);
                    }
                    if (!response.has("ok") || !response.get("ok").getAsBoolean()) {
                        throw new JavaScriptExecutionException("Node.js request failed: " + action + ": "
                                + (response.has("error") ? response.get("error").getAsString() : "unknown error"));
                    }
                    if (!response.has("result") || !response.get("result").isJsonObject()) {
                        throw new JavaScriptExecutionException("Node.js response has no object result");
                    }
                    return response.getAsJsonObject("result");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new JavaScriptExecutionException("Interrupted while waiting for Node.js", exception);
            } catch (IOException exception) {
                throw new JavaScriptExecutionException("Node.js process communication failed", exception);
            } catch (RuntimeException exception) {
                if (exception instanceof JavaScriptExecutionException javascriptException) {
                    throw javascriptException;
                }
                throw new JavaScriptExecutionException("Invalid response from Node.js: " + action, exception);
            }
        }

        private void handleJavaCall(JsonObject call) {
            JsonObject response = new JsonObject();
            response.addProperty("id", call.get("id").getAsLong());
            try {
                Map<String, Object> arguments = GSON.fromJson(call.getAsJsonObject("params"), MAP_TYPE);
                response.addProperty("ok", true);
                response.add("result", GSON.toJsonTree(bridge.call(call.get("method").getAsString(), arguments)));
            } catch (Exception exception) {
                response.addProperty("ok", false);
                response.addProperty("error", exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage());
            }
            try {
                write(response);
            } catch (IOException exception) {
                throw new JavaScriptExecutionException("Cannot return JavaScript bridge result", exception);
            }
        }

        private void write(JsonObject message) throws IOException {
            synchronized (writeLock) {
                ensureRunning();
                input.write(message.toString());
                input.newLine();
                input.flush();
            }
        }

        private boolean isRunning() {
            return !closed && process != null && process.isAlive();
        }

        private void ensureRunning() {
            if (closed || process == null || !process.isAlive()) {
                throw new JavaScriptExecutionException("Node.js process is not running");
            }
        }

        @Override
        public void close() {
            closed = true;
            if (input != null) {
                try {
                    input.close();
                } catch (IOException ignored) {
                }
            }
            if (process != null) {
                try {
                    if (!process.waitFor(1, TimeUnit.SECONDS)) {
                        process.destroy();
                        if (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                            process.destroyForcibly();
                        }
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    process.destroyForcibly();
                }
            }
            if (directory != null) {
                try (var paths = Files.walk(directory)) {
                    paths.sorted((left, right) -> right.compareTo(left)).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
        }
    }
}
