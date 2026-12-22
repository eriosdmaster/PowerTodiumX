package dev.powertodiumx.phpruntime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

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
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

final class PhpProcess implements AutoCloseable {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final java.lang.reflect.Type MAP_TYPE = new TypeToken<Map<String, Object>>() { }.getType();

    private final Path executable;
    private final Duration timeout;
    private final PhpJavaBridge javaBridge;
    private final BlockingQueue<String> responses = new LinkedBlockingQueue<>();
    private final Object writeLock = new Object();
    private Path directory;
    private Process process;
    private BufferedWriter input;
    private Path errorOutput;
    private Thread readerThread;
    private long nextId;
    private volatile boolean closed;

    PhpProcess(Path executable, Duration timeout, PhpJavaBridge javaBridge) {
        this.executable = executable;
        this.timeout = timeout;
        this.javaBridge = javaBridge;
    }

    void start() throws IOException {
        directory = Files.createTempDirectory("powertodiumx-php-runtime-");
        Path script = directory.resolve("runtime.php");
        try (InputStream resource = PhpProcess.class.getResourceAsStream("/todium/runtime.php")) {
            if (resource == null) {
                throw new IOException("Missing PHP runtime resource: /todium/runtime.php");
            }
            Files.copy(resource, script);
        }
        errorOutput = directory.resolve("stderr.log");
        process = new ProcessBuilder(executable.toString(), script.toString())
                .redirectError(errorOutput.toFile())
                .start();
        input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        readerThread = new Thread(() -> readResponses(output), "powertodiumx-php-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    JsonObject request(String action, Map<String, Object> parameters) {
        ensureRunning();
        long id = ++nextId;
        JsonObject request = new JsonObject();
        request.addProperty("id", id);
        request.addProperty("action", action);
        request.add("params", com.google.gson.JsonParser.parseString(
                GSON.toJson(parameters)).getAsJsonObject());
        try {
            write(request);
            while (true) {
                String line = responses.poll(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS);
                if (line == null) {
                    throw new PhpExecutionException("PHP request timed out: " + action + "; "
                            + Files.readString(errorOutput));
                }
                JsonObject response = JsonParser.parseString(line).getAsJsonObject();
                if (response.has("javaCall")) {
                    handleJavaCall(response.getAsJsonObject("javaCall"));
                    continue;
                }
                if (response.has("id") && response.get("id").getAsLong() != id) {
                    throw new PhpExecutionException("PHP response id does not match request: " + line);
                }
                if (!response.has("ok") || !response.get("ok").getAsBoolean()) {
                    String error = response.has("error") ? response.get("error").getAsString() : "Unknown PHP error";
                    throw new PhpExecutionException("PHP request failed: " + action + ": " + error);
                }
                if (!response.has("result") || !response.get("result").isJsonObject()) {
                    throw new PhpExecutionException("PHP response has no object result: " + action);
                }
                return response.getAsJsonObject("result");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new PhpExecutionException("Interrupted while waiting for PHP", exception);
        } catch (IOException exception) {
            throw new PhpExecutionException("PHP process communication failed", exception);
        } catch (RuntimeException exception) {
            if (exception instanceof PhpExecutionException phpException) {
                throw phpException;
            }
            throw new PhpExecutionException("Invalid response from PHP: " + action, exception);
        }
    }

    boolean isRunning() {
        return !closed && process != null && process.isAlive();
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

    private void readResponses(BufferedReader output) {
        try {
            String line;
            while ((line = output.readLine()) != null) {
                responses.offer(line);
            }
        } catch (IOException exception) {
            if (!closed) {
                responses.offer("{\"ok\":false,\"error\":\"PHP output stream failed\"}");
            }
        }
    }

    private void handleJavaCall(JsonObject call) {
        long id = call.get("id").getAsLong();
        String method = call.get("method").getAsString();
        Map<String, Object> arguments = GSON.fromJson(
                call.getAsJsonObject("params"), MAP_TYPE);
        JsonObject response = new JsonObject();
        response.addProperty("id", id);
        try {
            Object result = javaBridge.call(method, arguments);
            response.addProperty("ok", true);
            response.add("result", GSON.toJsonTree(result));
        } catch (Exception exception) {
            response.addProperty("ok", false);
            response.addProperty("error", exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage());
        }
        try {
            write(response);
        } catch (IOException exception) {
            throw new PhpExecutionException("Cannot return Java bridge result", exception);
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

    private void ensureRunning() {
        if (closed || process == null || !process.isAlive()) {
            throw new PhpExecutionException("PHP process is not running");
        }
    }
}
