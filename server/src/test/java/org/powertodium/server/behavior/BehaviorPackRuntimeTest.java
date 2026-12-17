package org.powertodium.server.behavior;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.powertodium.api.CustomBlockRegistry;
import org.powertodium.api.CustomItemRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class BehaviorPackRuntimeTest {
    @TempDir Path temporary;

    @Test void loadsCustomDefinitionsAndExecutesMcfunction() throws Exception {
        Path pack=temporary.resolve("demo-pack");
        Files.createDirectories(pack.resolve("items"));
        Files.createDirectories(pack.resolve("blocks"));
        Files.createDirectories(pack.resolve("functions"));
        Files.writeString(pack.resolve("manifest.json"), """
                {"header":{"name":"Demo","uuid":"d9e7a110-41a2-4e31-ae9c-4e89f3dfb91c","version":[1,0,0]},"modules":[{"type":"data","uuid":"c9e7a110-41a2-4e31-ae9c-4e89f3dfb91c","version":[1,0,0]}]}
                """);
        Files.writeString(pack.resolve("items/wand.json"), """
                {"format_version":"1.21.0","minecraft:item":{"description":{"identifier":"demo:wand"},"components":{"minecraft:max_stack_size":1,"minecraft:display_name":{"value":"Wand"}}}}
                """);
        Files.writeString(pack.resolve("blocks/tile.json"), """
                {"format_version":"1.21.0","minecraft:block":{"description":{"identifier":"demo:tile","states":{"demo:active":false}},"components":{"minecraft:destructible_by_mining":{"seconds_to_destroy":3},"minecraft:destructible_by_explosion":{"explosion_resistance":5}}}}
                """);
        Files.writeString(pack.resolve("functions/hello.mcfunction"), "say hello from behavior pack\n");

        List<String> dispatched=new ArrayList<>();
        BehaviorPackRuntime runtime=new BehaviorPackRuntime(dispatched::add);
        CustomItemRegistry items=new CustomItemRegistry();
        CustomBlockRegistry blocks=new CustomBlockRegistry();

        var result=runtime.load(temporary,items,blocks);

        assertEquals(1,result.items());
        assertEquals(1,result.blocks());
        assertEquals(1,result.functions());
        assertTrue(items.contains("demo:wand"));
        assertEquals(1,items.get("demo:wand").maxStackSize());
        assertTrue(blocks.contains("demo:tile"));
        assertTrue(runtime.execute("demo-pack:hello"));
        assertEquals(java.util.List.of("say hello from behavior pack"),dispatched);
    }

    @Test void rejectsRecursiveFunctionCalls() throws Exception {
        Path pack=temporary.resolve("recursive");
        Files.createDirectories(pack.resolve("functions"));
        Files.writeString(pack.resolve("manifest.json"), """
                {"header":{"name":"Recursive","uuid":"d9e7a110-41a2-4e31-ae9c-4e89f3dfb91d","version":[1,0,0]},"modules":[{"type":"data"}]}
                """);
        Files.writeString(pack.resolve("functions/loop.mcfunction"), "function recursive:loop\n");
        BehaviorPackRuntime runtime=new BehaviorPackRuntime(command -> fail("Recursive call must not dispatch"));
        runtime.load(temporary,new CustomItemRegistry(),new CustomBlockRegistry());
        assertThrows(IllegalStateException.class,()->runtime.execute("recursive:loop"));
    }
}