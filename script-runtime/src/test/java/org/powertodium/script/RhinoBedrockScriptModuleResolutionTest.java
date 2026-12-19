package org.powertodium.script;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class RhinoBedrockScriptModuleResolutionTest {
    @TempDir Path temp;

    @Test void resolvesRelativeNamedNamespaceAndDefaultImports() throws Exception {
        Path pack=temp.resolve("ExamplePack");
        Path scripts=pack.resolve("scripts");
        Files.createDirectories(scripts.resolve("lib"));
        Files.writeString(pack.resolve("manifest.json"), "{\"format_version\":2}");
        Files.writeString(scripts.resolve("lib/math.js"), """
                export const answer = 42;
                export function add(a, b) { return a + b; }
                """);
        Files.writeString(scripts.resolve("lib/text.js"), """
                export default "PowerTodiumX";
                """);
        Path entry=scripts.resolve("main.js");
        Files.writeString(entry, """
                import label from "./lib/text.js";
                import { answer, add as sum } from "./lib/math.js";
                import * as math from "./lib/math.js";
                import { world } from "@minecraft/server";
                if (label !== "PowerTodiumX") throw new Error("default import failed");
                if (answer !== 42 || sum(20, 22) !== 42) throw new Error("named import failed");
                if (math.answer !== 42 || math.add(1, 2) !== 3) throw new Error("namespace import failed");
                if (!world || typeof world.getPlayers !== "function") throw new Error("Bedrock API import failed");
                """);

        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){}
        });
        try {
            runtime.loadModule(entry);
            assertDoesNotThrow(() -> runtime.loadModule(entry));
        } finally {
            runtime.close();
        }
    }

    @Test void rejectsImportsThatEscapeTheBehaviorPack() throws Exception {
        Path pack=temp.resolve("ExamplePack");
        Path scripts=pack.resolve("scripts");
        Files.createDirectories(scripts);
        Files.writeString(pack.resolve("manifest.json"), "{\"format_version\":2}");
        Files.writeString(temp.resolve("outside.js"), "export const secret = true;");
        Path entry=scripts.resolve("main.js");
        Files.writeString(entry, """
                import { secret } from "../../outside.js";
                if (secret) throw new Error("sandbox escape");
                """);
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){}
        });
        try {
            assertThrows(SecurityException.class, () -> runtime.loadModule(entry));
        } finally {
            runtime.close();
        }
    }
}
