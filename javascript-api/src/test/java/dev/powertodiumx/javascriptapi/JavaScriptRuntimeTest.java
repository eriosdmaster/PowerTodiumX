package dev.powertodiumx.javascriptapi;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaScriptRuntimeTest {
    @Test
    void executesQuickJsAndMaintainsPersistentRuntime() {
        try (JavaScriptRuntime runtime = new JavaScriptRuntime(Duration.ofSeconds(5),
                (method, arguments) -> Map.of("value", 42))) {
            JavaScriptResult result = runtime.execute("console.log(JSON.stringify({ok: true}));");
            assertTrue(result.isSuccess(), result.stderr());
            assertEquals("{\"ok\":true}", result.stdout().trim());

            JsonObject ping = runtime.request("ping", Map.of());
            assertEquals("quickjs", ping.get("runtime").getAsString());
            assertEquals("@minecraft/server", ping.get("namespace").getAsString());
            assertTrue(runtime.isRunning());
        }
    }

    @Test
    void returnsRealQuickJsErrors() {
        try (JavaScriptRuntime runtime = new JavaScriptRuntime()) {
            JavaScriptResult result = runtime.execute("console.error('expected error'); throw new Error('boom');");
            assertFalse(result.isSuccess());
            assertEquals(1, result.exitCode());
            assertTrue(result.stderr().contains("expected error"));
            assertTrue(result.stderr().contains("boom"));
        }
    }
}
