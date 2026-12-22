package dev.powertodiumx.phpruntime;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhpRuntimeTest {
    @Test
    void executesPhpAndMaintainsPersistentRuntime() {
        try (PhpRuntime runtime = new PhpRuntime(PhpRuntime.defaultExecutable(), Duration.ofSeconds(5),
                (method, arguments) -> null)) {
            PhpResult result = runtime.execute("echo json_encode(['ok' => true, 'namespace' => 'todium']);");
            assertTrue(result.isSuccess(), result.stderr());
            assertEquals("{\"ok\":true,\"namespace\":\"todium\"}", result.stdout());

            JsonObject ping = runtime.request("ping", Map.of());
            assertEquals("todium", ping.get("namespace").getAsString());
            assertTrue(runtime.isRunning());
        }
    }

    @Test
    void returnsRealPhpErrors() {
        try (PhpRuntime runtime = new PhpRuntime(PhpRuntime.defaultExecutable())) {
            PhpResult result = runtime.execute("fwrite(STDERR, 'expected error'); exit(3);");
            assertFalse(result.isSuccess());
            assertEquals(3, result.exitCode());
            assertTrue(result.stderr().contains("expected error"));
        }
    }
}
