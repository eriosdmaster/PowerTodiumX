package dev.powertodiumx.javascriptapi;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.powertodiumx.utilities.Preconditions;
import io.github.stefanrichterhuber.quickjswasmjava.QuickJSContext;
import io.github.stefanrichterhuber.quickjswasmjava.QuickJSRuntime;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

public final class JavaScriptRuntime implements AutoCloseable {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final java.lang.reflect.Type MAP_TYPE = new TypeToken<Map<String, Object>>() { }.getType();
    private static final long MEMORY_LIMIT = 64L * 1024 * 1024;

    private final Duration timeout;
    private volatile JavaScriptBridge bridge;
    private QuickJSRuntime quickRuntime;
    private QuickJSContext context;

    public JavaScriptRuntime() {
        this(Duration.ofSeconds(15), (method, arguments) -> {
            throw new UnsupportedOperationException("No JavaScript bridge configured for " + method);
        });
    }

    public JavaScriptRuntime(JavaScriptBridge bridge) {
        this(Duration.ofSeconds(15), bridge);
    }

    public JavaScriptRuntime(Duration timeout, JavaScriptBridge bridge) {
        this.timeout = Preconditions.requireNonNull(timeout, "timeout");
        this.bridge = Preconditions.requireNonNull(bridge, "bridge");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
    }

    public synchronized void setBridge(JavaScriptBridge bridge) {
        if (context != null) {
            throw new IllegalStateException("Cannot replace the JavaScript bridge while QuickJS is running");
        }
        this.bridge = Preconditions.requireNonNull(bridge, "bridge");
    }

    public synchronized JavaScriptResult execute(String code) {
        Preconditions.requireNotBlank(code, "code");
        try {
            QuickJSContext current = ensureContext();
            current.eval("__powertodiumResetOutput();");
            Object result = current.eval(code);
            current.drainPendingJobs();
            String stdout = output(current, "__powertodiumOutput");
            String stderr = output(current, "__powertodiumErrors");
            current.eval("__powertodiumResetOutput();");
            if (!stdout.isEmpty()) {
                return new JavaScriptResult(0, stdout, stderr);
            }
            return new JavaScriptResult(0, result == null ? "" : String.valueOf(result), stderr);
        } catch (Exception exception) {
            return failure(exception);
        }
    }

    public synchronized JsonObject request(String action, Map<String, Object> parameters) {
        Preconditions.requireNotBlank(action, "action");
        Preconditions.requireNonNull(parameters, "parameters");
        try {
            QuickJSContext current = ensureContext();
            current.eval("__powertodiumResetOutput();");
            return switch (action) {
                case "ping" -> object("{\"runtime\":\"quickjs\",\"namespace\":\"@minecraft/server\"}");
                case "loadScript" -> loadScript(current, parameters);
                case "unloadScript" -> {
                    current.eval("__powertodiumUnloadScript(" + GSON.toJson(parameters.get("name")) + ");");
                    current.drainPendingJobs();
                    yield object(GSON.toJson(Map.of("name", parameters.get("name"))));
                }
                case "event.dispatch" -> {
                    String event = GSON.toJson(parameters.get("event"));
                    String data = GSON.toJson(parameters.get("data"));
                    String result = (String) current.eval("__powertodiumDispatchEvent(" + event + ", " + data + ");");
                    current.drainPendingJobs();
                    yield object(result);
                }
                case "form.response" -> {
                    String callback = GSON.toJson(parameters.get("callback"));
                    String arguments = GSON.toJson(GSON.toJson(java.util.List.of(parameters.get("response"))));
                    current.eval("__powertodiumRunCallback(" + callback + ", " + arguments + ", true); true;");
                    current.drainPendingJobs();
                    yield object("{\"executed\":true}");
                }
                case "task.run" -> {
                    current.eval("__powertodiumRunCallback(" + GSON.toJson(parameters.get("callback")) + ", '[]');");
                    current.drainPendingJobs();
                    yield object("{\"executed\":true}");
                }
                case "shutdown" -> {
                    current.eval("__powertodiumShutdown();");
                    yield object("{\"stopped\":true}");
                }
                default -> throw new JavaScriptExecutionException("Unknown JavaScript action: " + action);
            };
        } catch (JavaScriptExecutionException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new JavaScriptExecutionException("QuickJS request failed: " + action, exception);
        }
    }

    public synchronized boolean isRunning() {
        return context != null;
    }

    @Override
    public synchronized void close() {
        QuickJSContext current = context;
        QuickJSRuntime runtime = quickRuntime;
        context = null;
        quickRuntime = null;
        try {
            if (current != null) {
                current.close();
            }
        } catch (Exception exception) {
            if (runtime != null) {
                try {
                    runtime.close();
                } catch (Exception runtimeFailure) {
                    exception.addSuppressed(runtimeFailure);
                }
            }
            throw new JavaScriptExecutionException("Could not close QuickJS context", exception);
        }
        try {
            if (runtime != null) {
                runtime.close();
            }
        } catch (Exception exception) {
            throw new JavaScriptExecutionException("Could not close QuickJS runtime", exception);
        }
    }

    private QuickJSContext ensureContext() throws IOException {
        if (context != null) {
            return context;
        }
        try {
            quickRuntime = new QuickJSRuntime()
                    .withScriptRuntimeLimit(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS)
                    .withScriptMemoryLimit(MEMORY_LIMIT);
            context = quickRuntime.createContext();
            context.setGlobal("__powertodiumJava", (BiFunction<String, String, String>) (method, json) -> {
                try {
                    Map<String, Object> arguments = GSON.fromJson(json, MAP_TYPE);
                    if (arguments == null) {
                        arguments = Map.of();
                    }
                    return GSON.toJson(bridge.call(method, arguments));
                } catch (Exception exception) {
                    throw new JavaScriptExecutionException("JavaScript Java bridge failed: " + method, exception);
                }
            });
            context.eval(bootstrap());
            return context;
        } catch (IOException | RuntimeException exception) {
            try {
                close();
            } catch (RuntimeException closeFailure) {
                exception.addSuppressed(closeFailure);
            }
            throw exception;
        }
    }

    private JsonObject loadScript(QuickJSContext current, Map<String, Object> parameters) throws IOException {
        String name = (String) parameters.get("name");
        Path path = Path.of((String) parameters.get("path")).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            throw new IOException("JavaScript entry not found: " + path);
        }
        String source = Files.readString(path);
        current.eval("__powertodiumLoadScript(" + GSON.toJson(name) + ", " + GSON.toJson(source) + ", "
                + GSON.toJson(path.toString()) + ");");
        current.drainPendingJobs();
        return object(GSON.toJson(Map.of("name", name)));
    }

    private JavaScriptResult failure(Exception exception) {
        String errors = "";
        if (context != null) {
            try {
                errors = output(context, "__powertodiumErrors");
                context.eval("__powertodiumResetOutput();");
            } catch (Exception ignored) {
            }
        }
        String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
        if (!errors.isEmpty()) {
            message = errors + (message.isEmpty() ? "" : "\n" + message);
        }
        return new JavaScriptResult(1, "", message);
    }

    private static String output(QuickJSContext context, String name) {
        Object value = context.eval(name + ".join('\\n')");
        return value == null ? "" : String.valueOf(value);
    }

    private static JsonObject object(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static String bootstrap() throws IOException {
        try (InputStream resource = JavaScriptRuntime.class.getResourceAsStream("/todium/quickjs-bootstrap.js")) {
            if (resource == null) {
                throw new IOException("Missing QuickJS bootstrap resource");
            }
            return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
