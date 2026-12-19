package org.powertodium.script;

import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;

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

    @Test void exposesCustomItemDurabilityComponentAndMutableDamage()throws Exception{
        RhinoBedrockScriptRuntime.Player player=new RhinoBedrockScriptRuntime.Player(){
            @Override public String name(){return "DurabilityTester";}@Override public String id(){return "durability-player";}@Override public void sendMessage(String message){}
        };
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of(player);}
            @Override public List<RhinoBedrockScriptRuntime.Item> playerInventory(RhinoBedrockScriptRuntime.Player ignored){return List.of(new RhinoBedrockScriptRuntime.Item("test:durable_tool",1,0,1,12));}
            @Override public int itemMaxDurability(String typeId){return "test:durable_tool".equals(typeId)?250:0;}
            @Override public void runCommand(String command){}@Override public void log(String level,String message){}
        });
        try{
            java.nio.file.Path script=java.nio.file.Files.createTempFile("powertodium-item-durability-",".js");
            java.nio.file.Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const stack=world.getPlayers()[0].getComponent("inventory").container.getItem(0);
                if(stack.damage!==12||!stack.hasComponent("minecraft:durability"))throw new Error("durability metadata missing");
                const durability=stack.getComponent("minecraft:durability");
                if(durability.maxDurability!==250||durability.damage!==12)throw new Error("durability values incorrect");
                durability.damage=40;if(stack.damage!==40)throw new Error("damage mutation failed");
                const clone=stack.clone();if(clone.damage!==40||clone.getComponent("durability").maxDurability!==250)throw new Error("clone lost durability");
                let rejected=false;try{durability.damage=251;}catch(error){rejected=true;}if(!rejected)throw new Error("invalid damage accepted");
                """);
            runtime.loadModule(script);
        }finally{runtime.close();}
    }
    @Test void exposesRegisteredCustomItemComponentMetadata()throws Exception{
        RhinoBedrockScriptRuntime.Player player=new RhinoBedrockScriptRuntime.Player(){
            @Override public String name(){return "ComponentTester";}@Override public String id(){return "component-player";}@Override public void sendMessage(String message){}
        };
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of(player);}
            @Override public List<RhinoBedrockScriptRuntime.Item> playerInventory(RhinoBedrockScriptRuntime.Player ignored){return List.of(new RhinoBedrockScriptRuntime.Item("test:food_item",1,0));}
            @Override public Map<String,Object> itemComponents(String typeId){return "test:food_item".equals(typeId)?Map.of("minecraft:food",Map.of("nutrition",4,"saturationModifier",0.6)):Map.of();}
            @Override public void runCommand(String command){}@Override public void log(String level,String message){}
        });
        try{
            java.nio.file.Path script=java.nio.file.Files.createTempFile("powertodium-item-components-",".js");
            java.nio.file.Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const stack=world.getPlayers()[0].getComponent("inventory").container.getItem(0);
                if(!stack.hasComponent("minecraft:food"))throw new Error("food component missing");
                const food=stack.getComponent("minecraft:food");
                if(food.nutrition!==4||food.saturationModifier!==0.6)throw new Error("component values incorrect");
                if(stack.getComponents().length!==1)throw new Error("component enumeration incorrect");
                """);
            runtime.loadModule(script);
        }finally{runtime.close();}
    }
}
