package org.powertodium.script;

import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class RhinoBedrockScriptItemStackTest {
    @Test void exposesMutableValidatedItemStackSnapshots() throws Exception {
        RhinoBedrockScriptRuntime.Player player=new RhinoBedrockScriptRuntime.Player() {
            @Override public String name(){return "Tester";}
            @Override public String id(){return "player-1";}
            @Override public void sendMessage(String message){}
        };
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of(player);}
            @Override public List<RhinoBedrockScriptRuntime.Item> playerInventory(RhinoBedrockScriptRuntime.Player ignored){
                return List.of(new RhinoBedrockScriptRuntime.Item("minecraft:ender_pearl",4,0,16,2));
            }
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){}
        });
        try {
            java.nio.file.Path script=java.nio.file.Files.createTempFile("powertodium-itemstack-",".js");
            java.nio.file.Files.writeString(script, """
                    import { world } from "@minecraft/server";
                    const player = world.getPlayers()[0];
                    const inventory = player.getComponent("minecraft:inventory").container;
                    if (inventory.size !== 36 || inventory.emptySlotsCount !== 35) throw new Error("container size snapshot failed");
                    const stack = inventory.getItem(0);
                    if (stack.typeId !== "minecraft:ender_pearl" || stack.amount !== 4 || stack.maxAmount !== 16) throw new Error("item stack snapshot failed");
                    if (!stack.isStackable || stack.isEmpty || !stack.isValid) throw new Error("item stack flags failed");
                    const copy = stack.clone();
                    copy.amount = 2;
                    if (copy.amount !== 2 || stack.amount !== 4) throw new Error("clone must be independent");
                    if (!stack.matches({typeId:"minecraft:ender_pearl",damage:2})) throw new Error("item stack matching failed");
                    if (stack.matches({typeId:"minecraft:ender_pearl",damage:3})) throw new Error("item stack metadata mismatch was ignored");
                    stack.amount = 0;
                    if (!stack.isEmpty || stack.isValid) throw new Error("empty item stack flags failed");
                    let rejected = false;
                    try { stack.amount = 17; } catch (error) { rejected = true; }
                    if (!rejected) throw new Error("invalid item amount was accepted");
                    """);
            runtime.loadModule(script);
        } finally {
            runtime.close();
        }
    }

    @Test void rejectsInvalidItemStackSnapshots() {
        assertThrows(IllegalArgumentException.class,()->new RhinoBedrockScriptRuntime.Item("minecraft:stone",65,0,64,0));
        assertThrows(IllegalArgumentException.class,()->new RhinoBedrockScriptRuntime.Item("minecraft:stone",1,0,0,0));
    }
}
