package dev.powertodiumx.phpruntime;

import com.google.gson.JsonObject;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class PhpRuntime implements AutoCloseable {
    private final Path executable;
    private final Duration timeout;
    private volatile PhpJavaBridge javaBridge;
    private PhpProcess process;

    public PhpRuntime() {
        this(defaultExecutable());
    }

    public PhpRuntime(Path executable) {
        this(executable, Duration.ofSeconds(15), (method, arguments) -> {
            throw new UnsupportedOperationException("No Java bridge configured for " + method);
        });
    }

    public PhpRuntime(Path executable, Duration timeout, PhpJavaBridge javaBridge) {
        this.executable = Preconditions.requireNonNull(executable, "executable");
        this.timeout = Preconditions.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        this.javaBridge = Preconditions.requireNonNull(javaBridge, "javaBridge");
    }

    public static Path defaultExecutable() {
        String configured = System.getProperty("powertodiumx.php.binary");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv().getOrDefault("PHP_BINARY", "php");
        }
        return Path.of(configured);
    }

    public void setJavaBridge(PhpJavaBridge javaBridge) {
        if (process != null) {
            throw new IllegalStateException("Cannot replace the Java bridge while PHP is running");
        }
        this.javaBridge = Preconditions.requireNonNull(javaBridge, "javaBridge");
    }

    public PhpResult execute(String code) {
        Preconditions.requireNotBlank(code, "code");
        return execute(List.of("-d", "display_errors=stderr", "-r", code));
    }

    public PhpResult execute(Path script, List<String> arguments) {
        Preconditions.requireNonNull(script, "script");
        Preconditions.requireNonNull(arguments, "arguments");
        if (!Files.isRegularFile(script)) {
            throw new IllegalArgumentException("PHP script does not exist: " + script);
        }
        List<String> command = new ArrayList<>();
        command.add(script.toAbsolutePath().toString());
        command.addAll(arguments);
        return execute(command);
    }

    public synchronized JsonObject request(String action, Map<String, Object> parameters) {
        Preconditions.requireNotBlank(action, "action");
        Preconditions.requireNonNull(parameters, "parameters");
        if (process == null) {
            try {
                process = new PhpProcess(executable, timeout, javaBridge);
                process.start();
            } catch (IOException exception) {
                throw new PhpExecutionException("Cannot start PHP runtime: " + executable, exception);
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

    private PhpResult execute(List<String> arguments) {
        try {
            List<String> command = new ArrayList<>();
            command.add(executable.toString());
            command.addAll(arguments);
            Path stdout = Files.createTempFile("powertodiumx-php-stdout-", ".txt");
            Path stderr = Files.createTempFile("powertodiumx-php-stderr-", ".txt");
            try {
                Process process = new ProcessBuilder(command)
                        .redirectOutput(stdout.toFile())
                        .redirectError(stderr.toFile())
                        .start();
                if (!process.waitFor(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS)) {
                    process.destroy();
                    if (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly();
                    }
                    throw new PhpExecutionException("PHP execution timed out after " + timeout);
                }
                return new PhpResult(process.exitValue(), Files.readString(stdout), Files.readString(stderr));
            } finally {
                Files.deleteIfExists(stdout);
                Files.deleteIfExists(stderr);
            }
        } catch (IOException | InterruptedException exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new PhpExecutionException("PHP execution failed", exception);
        }
    }
}
