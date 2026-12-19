package org.powertodium.script;

import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class RhinoBedrockScriptBlockPermutationTest {
    @Test void readsResolvesAndWritesRealBlockStates() throws Exception {
        AtomicReference<Map<String,Object>> written=new AtomicReference<>();
        RhinoBedrockScriptRuntime.Block original=new RhinoBedrockScriptRuntime.Block(
                "minecraft:oak_log",17,true,false,Map.of("pillar_axis","y"),List.of("wood","log"));
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public RhinoBedrockScriptRuntime.Block blockAt(String dimension,int x,int y,int z){return original;}
            @Override public RhinoBedrockScriptRuntime.Block resolveBlockPermutation(String dimension,String typeId,Map<String,Object> states){
                if(!"minecraft:oak_log".equals(typeId))return null;
                Object axis=states.getOrDefault("pillar_axis","y");
                if(!List.of("x","y","z").contains(axis))return null;
                return new RhinoBedrockScriptRuntime.Block(typeId,axis.equals("x")?18:axis.equals("z")?19:17,true,false,
                        Map.of("pillar_axis",axis),List.of("wood","log"));
            }
            @Override public boolean setBlockPermutationAt(String dimension,int x,int y,int z,String typeId,Map<String,Object> states){
                written.set(Map.copyOf(states));return true;
            }
            @Override public void log(String level,String message){}
        });
        try {
            java.nio.file.Path script=java.nio.file.Files.createTempFile("powertodium-block-permutation-",".js");
            java.nio.file.Files.writeString(script, """
                    import { world, BlockPermutation } from "@minecraft/server";
                    const dimension = world.getDimension("overworld");
                    const block = dimension.getBlock({x:4,y:65,z:-2});
                    if (block.typeId !== "minecraft:oak_log") throw new Error("block type missing");
                    if (block.permutation.getState("pillar_axis") !== "y") throw new Error("block state read failed");
                    if (block.permutation.getAllStates().pillar_axis !== "y") throw new Error("block state snapshot failed");
                    if (!block.getTags().includes("wood") || !block.permutation.getTags().includes("log")) throw new Error("block tags failed");
                    if (!block.matches("minecraft:oak_log", {pillar_axis:"y"})) throw new Error("block state match failed");
                    const rotated = block.permutation.withState("pillar_axis","x");
                    if (rotated.getState("pillar_axis") !== "x") throw new Error("withState failed");
                    if (!rotated.matches("oak_log", {pillar_axis:"x"})) throw new Error("permutation match failed");
                    const resolved = BlockPermutation.resolve("minecraft:oak_log", {pillar_axis:"z"});
                    if (resolved.getState("pillar_axis") !== "z") throw new Error("BlockPermutation.resolve failed");
                    if (!block.setPermutation(rotated)) throw new Error("block permutation write failed");
                    """);
            runtime.loadModule(script);
            assertEquals(Map.of("pillar_axis","x"),written.get());
        } finally {
            runtime.close();
        }
    }

    @Test void blockInventoryComponentReadsAndWritesAuthoritativeSlots()throws Exception{
        java.util.concurrent.atomic.AtomicReference<RhinoBedrockScriptRuntime.Item> written=new java.util.concurrent.atomic.AtomicReference<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public boolean isChunkLoaded(String dimension,int x,int z){return true;}
            @Override public RhinoBedrockScriptRuntime.Block blockAt(String dimension,int x,int y,int z){return new RhinoBedrockScriptRuntime.Block("minecraft:chest",1,true,false);}
            @Override public List<RhinoBedrockScriptRuntime.Item> blockInventory(String dimension,int x,int y,int z){return List.of(new RhinoBedrockScriptRuntime.Item("minecraft:diamond",3,0));}
            @Override public boolean setBlockInventorySlot(String dimension,int x,int y,int z,int slot,String typeId,int amount,int damage){written.set(amount==0?null:new RhinoBedrockScriptRuntime.Item(typeId,amount,slot,64,damage));return true;}
            @Override public void log(String level,String message){}
        });
        try{
            java.nio.file.Path script=java.nio.file.Files.createTempFile("powertodium-block-inventory-",".js");
            java.nio.file.Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const block=world.getDimension("overworld").getBlock({x:4,y:65,z:-2});
                const inventory=block.getComponent("minecraft:inventory");
                if(!inventory||inventory.container.size!==27)throw new Error("chest inventory missing");
                if(inventory.container.getItem(0).amount!==3)throw new Error("item read failed");
                if(!inventory.container.setItem(2,{typeId:"minecraft:emerald",amount:5}))throw new Error("slot write failed");
                """);
            runtime.loadModule(script);
            assertEquals(new RhinoBedrockScriptRuntime.Item("minecraft:emerald",5,2,64,0),written.get());
        }finally{runtime.close();}
    }
}
