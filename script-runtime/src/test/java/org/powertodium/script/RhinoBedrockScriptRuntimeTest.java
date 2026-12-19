package org.powertodium.script;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class RhinoBedrockScriptRuntimeTest {
    @TempDir Path temp;

    @Test void entityTeleportUsesTheAuthoritativeHostOperation() throws Exception {
        java.util.List<String> teleports=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public Collection<RhinoBedrockScriptRuntime.Entity> entities(String dimension){
                return List.of(new RhinoBedrockScriptRuntime.Entity("00000000-0000-0000-0000-000000000001","minecraft:zombie",1,64,2,20,20,false));
            }
            @Override public boolean teleportEntity(String id,double x,double y,double z){
                teleports.add(id+":"+x+","+y+","+z);return true;
            }
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("entity-teleport.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const entity=world.getEntity("00000000-0000-0000-0000-000000000001");
                if(!entity.teleport({x:12,y:70,z:-8}))throw new Error("entity teleport failed");
                """);
            runtime.loadModule(script);
            assertEquals(List.of("00000000-0000-0000-0000-000000000001:12.0,70.0,-8.0"),teleports);
        }finally{runtime.close();}
    }

    @Test void playerDynamicPropertiesUsePlayerScopedStorage() throws Exception {
        Map<String,Object> values=new java.util.LinkedHashMap<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of(new RhinoBedrockScriptRuntime.Player(){
                @Override public String name(){return "Alex";}
                @Override public String id(){return "player-1";}
                @Override public void sendMessage(String message){}
            });}
            @Override public void runCommand(String command){}
            @Override public Collection<RhinoBedrockScriptRuntime.Entity> entities(String dimension){
                return List.of(new RhinoBedrockScriptRuntime.Entity("player-1","minecraft:player",0,64,0,20,20,true));
            }
            @Override public Object playerDynamicProperty(String id,String key){return values.get(key);}
            @Override public boolean setPlayerDynamicProperty(String id,String key,Object value){values.put(key,value);return true;}
            @Override public List<String> playerDynamicPropertyIds(String id){return List.copyOf(values.keySet());}
            @Override public void clearPlayerDynamicProperties(String id){values.clear();}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("player-dynamic-properties.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const player=world.getPlayers()[0];
                player.setDynamicProperty("profile:coins",125);
                if(player.getDynamicProperty("profile:coins")!==125)throw new Error("player property read failed");
                if(!player.getDynamicPropertyIds().includes("profile:coins"))throw new Error("player property ids failed");
                if(player.getDynamicPropertyTotalByteCount()<=0)throw new Error("player property byte count failed");
                const entity=world.getEntity("player-1");
                if(entity.getDynamicProperty("profile:coins")!==125)throw new Error("Entity player view did not share player storage");
                entity.clearDynamicProperties();
                if(player.getDynamicProperty("profile:coins")!==undefined)throw new Error("player property clear failed");
                """);
            runtime.loadModule(script);
            assertTrue(values.isEmpty());
        }finally{runtime.close();}
    }

    @Test void exposesVectorBlockDimensionAndTickApisAgainstHost() throws Exception {
        AtomicInteger writes = new AtomicInteger();
        AtomicInteger messages = new AtomicInteger();
        RhinoBedrockScriptRuntime runtime = new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players() { return List.of(); }
            @Override public void runCommand(String command) {}
            @Override public RhinoBedrockScriptRuntime.Block blockAt(String dimension,int x,int y,int z) {
                assertEquals("minecraft:overworld",dimension);
                assertEquals(4,x);assertEquals(65,y);assertEquals(-2,z);
                return new RhinoBedrockScriptRuntime.Block("minecraft:stone",1,true,false);
            }
            @Override public boolean setBlockAt(String dimension,int x,int y,int z,String typeId) {
                assertEquals("minecraft:gold_block",typeId);writes.incrementAndGet();return true;
            }
            @Override public void log(String level,String message) { if(message.equals("tick"))messages.incrementAndGet(); }
        });
        try {
            Path script=temp.resolve("main.js");
            Files.writeString(script, """
                import { world, system, Vector3 } from "@minecraft/server";
                const sum = Vector3.add({x: 1, y: 2, z: 3}, {x: 3, y: 4, z: 5});
                if (sum.x !== 4 || sum.y !== 6 || sum.z !== 8) throw new Error("Vector3.add failed");
                const dimension = world.getDimension("overworld");
                const block = dimension.getBlock({x: 4, y: 65, z: -2});
                if (block.typeId !== "minecraft:stone" || !block.isSolid) throw new Error("Block read failed");
                if (!block.matches("stone") || block.matches("minecraft:dirt")) throw new Error("Block.matches failed");
                if (!block.setType("minecraft:gold_block")) throw new Error("Block write failed");
                system.runTimeout(() => console.log("tick"), 1);
                """);
            runtime.loadModule(script);
            runtime.tick(1);
            assertEquals(1,writes.get());
            assertEquals(1,messages.get());
        } finally {
            runtime.close();
        }
    }
    @Test void dispatchesCancellableBeforeEventsIntoGameplayDecisions() throws Exception {
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("before-events.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                world.beforeEvents.playerBreakBlock.subscribe(event => { if(event.player === "Alex") event.cancel = true; });
                world.beforeEvents.playerPlaceBlock.subscribe(event => { event.cancel = false; });
                world.beforeEvents.entityHurt.subscribe(event => { if(event.damage > 5) event.cancel = true; });
                world.beforeEvents.playerLeave.subscribe(event => { if(event.reason === "blocked") event.cancel = true; });
                """);
            runtime.loadModule(script);
            assertTrue(runtime.emitCancellableEvent("block.break",Map.of("player","Alex")));
            assertFalse(runtime.emitCancellableEvent("block.place",Map.of("player","Alex")));
            assertTrue(runtime.emitCancellableEvent("entity.damage",Map.of("damage",10)));
            assertFalse(runtime.emitCancellableEvent("entity.damage",Map.of("damage",2)));
            assertTrue(runtime.emitCancellableEvent("player.quit",Map.of("reason","blocked")));
        }finally{runtime.close();}
    }

    @Test void playsAndStopsDimensionSounds() throws Exception {
        java.util.List<String> sounds=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public boolean playSound(String dimension,String sound,double x,double y,double z,double volume,double pitch){sounds.add("play:"+sound+":"+volume+":"+pitch);return true;}
            @Override public void stopSound(String sound){sounds.add("stop:"+sound);}
            @Override public void stopAllSounds(){sounds.add("stop-all");}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("sounds.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const dimension=world.getDimension("overworld");
                dimension.playSound("random.pop",{x:1,y:65,z:2},{volume:0.5,pitch:1.2});
                dimension.stopSound("random.pop");
                dimension.stopAllSounds();
                """);
            runtime.loadModule(script);
            assertEquals(List.of("play:random.pop:0.5:1.2","stop:random.pop","stop-all"),sounds);
        }finally{runtime.close();}
    }

    @Test void spawnsExperienceOrbsThroughDimensionApi() throws Exception {
        java.util.List<String> spawned=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public boolean spawnXp(String dimension,double x,double y,double z,int amount){
                spawned.add(dimension+"|"+x+","+y+","+z+"|"+amount);return true;
            }
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("spawn-xp.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                world.getDimension("overworld").spawnXp({x:10,y:70,z:-4},7);
                """);
            runtime.loadModule(script);
            assertEquals(List.of("minecraft:overworld|10.0,70.0,-4.0|7"),spawned);
            Path invalid=temp.resolve("spawn-xp-invalid.js");
            Files.writeString(invalid,"""
                import { world } from "@minecraft/server";
                world.getDimension("overworld").spawnXp({x:0,y:0,z:0},0);
                """);
            assertThrows(IllegalArgumentException.class,()->runtime.loadModule(invalid));
        }finally{runtime.close();}
    }

    @Test void spawnsParticlesWithTypedMolangVariableMaps() throws Exception {
        java.util.List<String> emitted=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public boolean spawnParticle(String dimension,String effect,double x,double y,double z,String molang){
                emitted.add(dimension+"|"+effect+"|"+x+","+y+","+z+"|"+molang);return true;
            }
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("particles.js");
            Files.writeString(script,"""
                import { world, MolangVariableMap } from "@minecraft/server";
                const variables=new MolangVariableMap();
                variables.setFloat("variable.speed",1.5);
                variables.setVector3("variable.offset",{x:1,y:2,z:3});
                variables.setColorRGB("variable.color",{red:1,green:0.5,blue:0});
                if(variables.getFloat("variable.speed")!==1.5)throw new Error("Molang getFloat failed");
                variables.setSpeed("variable.motion_speed",2.5);
                if(variables.getSpeed("variable.motion_speed")!==2.5)throw new Error("Molang getSpeed failed");
                const color=variables.getColorRGB("variable.color");
                if(color.red!==1||color.green!==0.5||color.blue!==0)throw new Error("Molang getColorRGB failed");
                world.getDimension("overworld").spawnParticle("minecraft:colored_flame_particle",{x:10,y:70,z:-4},variables);
                """);
            runtime.loadModule(script);
            assertEquals(1,emitted.size());
            assertTrue(emitted.get(0).contains("overworld|minecraft:colored_flame_particle|10.0,70.0,-4.0"));
            assertTrue(emitted.get(0).contains("\"variable.speed\":1.5"));
            assertTrue(emitted.get(0).contains("\"variable.offset\":{"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"x\":1.0"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"y\":2.0"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"z\":3.0"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"variable.color\":{"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"red\":1.0"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"green\":0.5"),emitted.get(0));
            assertTrue(emitted.get(0).contains("\"blue\":0.0"),emitted.get(0));
        }finally{runtime.close();}
    }

    @Test void dispatchesCancellableAndAfterChatSendEvents() throws Exception {
        java.util.List<String> messages=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){messages.add(message);}
        });
        try{
            Path script=temp.resolve("chat-events.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                world.beforeEvents.chatSend.subscribe(event => {
                    if(event.sender.name === "Alex" && event.message === "blocked") event.cancel = true;
                });
                world.afterEvents.chatSend.subscribe(event => console.log(event.sender.name + ":" + event.message));
                """);
            runtime.loadModule(script);
            assertTrue(runtime.emitCancellableEvent("player.chat",Map.of("sender",Map.of("name","Alex"),"message","blocked")));
            assertFalse(runtime.emitCancellableEvent("player.chat",Map.of("sender",Map.of("name","Alex"),"message","hello")));
            runtime.emitEvent("player.chat",Map.of("sender",Map.of("name","Alex"),"message","hello"));
            assertEquals(List.of("Alex:hello"),messages);
        }finally{runtime.close();}
    }

    @Test void dispatchesGameplayAfterEventsIntoScriptSubscriptions() throws Exception {
        java.util.List<String> received=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){received.add(message);}
        });
        try{
            Path script=temp.resolve("gameplay-events.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                world.afterEvents.playerJoin.subscribe(e => console.log("join:" + e.player.name));
                world.afterEvents.playerLeave.subscribe(e => console.log("leave:" + e.player.name));
                world.afterEvents.playerBreakBlock.subscribe(e => console.log("break:" + e.player));
                world.afterEvents.playerPlaceBlock.subscribe(e => console.log("place:" + e.player));
                world.afterEvents.entityHurt.subscribe(e => console.log("hurt:" + e.damage));
                """);
            runtime.loadModule(script);
            runtime.emitEvent("player.join",Map.of("player",Map.of("name","Alex")));
            runtime.emitEvent("player.quit",Map.of("player",Map.of("name","Alex")));
            runtime.emitEvent("block.break",Map.of("player","Alex"));
            runtime.emitEvent("block.place",Map.of("player","Alex"));
            runtime.emitEvent("entity.damage",Map.of("damage",3));
            assertEquals(List.of("join:Alex","leave:Alex","break:Alex","place:Alex","hurt:3"),received);
        }finally{runtime.close();}
    }

    @Test void exposesServerUiFormsAndResolvesPromisesFromBedrockResponses() throws Exception {
        Map<Integer,String> forms=new java.util.LinkedHashMap<>();java.util.List<String> logs=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of(new RhinoBedrockScriptRuntime.Player(){
                @Override public String name(){return "Alex";}
                @Override public String id(){return "player-1";}
                @Override public void sendMessage(String message){}
            });}
            @Override public boolean openForm(String playerId,int formId,String json){forms.put(formId,json);return true;}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){logs.add(message);}
        });
        try{
            Path script=temp.resolve("server-ui.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                import { ActionFormData, MessageFormData, ModalFormData, FormCancelationReason } from "@minecraft/server-ui";
                if(FormCancelationReason.UserClosed!=="UserClosed"||FormCancelationReason.UserBusy!=="UserBusy")throw new Error("FormCancelationReason enum failed");
                const player=world.getPlayers()[0];

                new ActionFormData().title("Choose").body("Pick one").header("Options").label("Pick a server").divider().button("First").button("Second","textures/items/diamond")
                    .show(player).then(response=>{console.log("action:"+response.canceled+":"+response.selection);});
                new MessageFormData().title("Confirm").body("Continue?").button1("Yes").button2("No")
                    .show(player).then(response=>{console.log("message:"+response.canceled+":"+response.selection);});
                new ModalFormData().title("Profile").textField("Name","Your name",{defaultValue:"Alex",tooltip:"Player name"}).toggle("VIP",{defaultValue:true,tooltip:"VIP status"})
                    .dropdown("Class",["Warrior","Mage"],{defaultValueIndex:1,tooltip:"Choose a class"}).slider("Level",1,10,{valueStep:1,defaultValue:5,tooltip:"Player level"})
                    .submitButton("Save profile")
                    .show(player).then(response=>{console.log("custom:"+response.canceled+":"+JSON.stringify(response.formValues));});
                new ActionFormData().title("Wait").button("Close").show(player)
                    .then(response=>{console.log("cancelled:"+response.canceled+":"+response.cancelationReason);});
                """);
            runtime.loadModule(script);
            assertEquals(4,forms.size());
            assertTrue(forms.values().stream().anyMatch(json->json.contains("\"type\":\"form\"")&&json.contains("Second")&&json.contains("Options")&&json.contains("Pick a server")&&json.contains("────────────────────")));
            assertTrue(forms.values().stream().anyMatch(json->json.contains("\"data\":\"textures/items/diamond\"")));
            assertTrue(forms.values().stream().anyMatch(json->json.contains("\"type\":\"modal\"")&&json.contains("Continue?")));
            assertTrue(forms.values().stream().anyMatch(json->json.contains("\"type\":\"custom_form\"")&&json.contains("dropdown")&&json.contains("submitButton")&&json.contains("Player name")&&json.contains("\"default\":5.0")));
            for(Integer id:forms.keySet()){
                String json=forms.get(id);
                if(json.contains("Wait"))continue;
                if(json.contains("\"type\":\"form\""))runtime.handleFormResponse("player-1",id,"1");
                else if(json.contains("\"type\":\"modal\""))runtime.handleFormResponse("player-1",id,"true");
                else runtime.handleFormResponse("player-1",id,"[\"Alex\",true,1,5]");
            }
            runtime.cancelPendingForms("player-1");
            assertTrue(logs.contains("action:false:1"),logs.toString());
            assertTrue(logs.contains("message:false:true"),logs.toString());
            assertTrue(logs.contains("custom:false:[\"Alex\",true,1,5]"),logs.toString());
            assertTrue(logs.contains("cancelled:true:UserClosed"),logs.toString());
        }finally{runtime.close();}
    }

    @Test void exposesPlayerDynamicPropertyMethods() throws Exception {
        Map<String,Object> properties=new java.util.LinkedHashMap<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of(new RhinoBedrockScriptRuntime.Player(){
                @Override public String name(){return "Alex";}
                @Override public String id(){return "player-id";}
                @Override public void sendMessage(String message){}
            });}
            @Override public Object playerDynamicProperty(String id,String propertyId){return properties.get(propertyId);}
            @Override public boolean setPlayerDynamicProperty(String id,String propertyId,Object value){if(value==null)properties.remove(propertyId);else properties.put(propertyId,value);return true;}
            @Override public List<String> playerDynamicPropertyIds(String id){return new java.util.ArrayList<>(properties.keySet());}
            @Override public void clearPlayerDynamicProperties(String id){properties.clear();}
            @Override public void runCommand(String command){}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("player-dynamic-properties.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const player=world.getPlayers()[0];
                player.setDynamicProperties({ "test:coins": 42, "test:vip": true, "test:home": {x:1,y:70,z:2} });
                if(player.getDynamicProperty("test:coins")!==42||player.getDynamicProperty("test:vip")!==true)throw new Error("Player dynamic property read/write failed");
                if(player.getDynamicPropertyIds().length!==3||player.getDynamicPropertyTotalByteCount()<=0)throw new Error("Player dynamic property metadata failed");
                player.setDynamicProperty("test:vip",undefined);
                if(player.getDynamicPropertyIds().includes("test:vip"))throw new Error("Player dynamic property delete failed");
                player.clearDynamicProperties();
                if(player.getDynamicPropertyIds().length!==0||player.getDynamicPropertyTotalByteCount()!==0)throw new Error("Player dynamic property clear failed");
                """);
            runtime.loadModule(script);
        }finally{runtime.close();}
    }

    @Test void exposesPersistentScoreboardApiAndObjectiveDisplaySlots() throws Exception {
        Map<String,String> participantNames=new java.util.LinkedHashMap<>();
        Map<String,Map<String,Integer>> scores=new java.util.LinkedHashMap<>();
        Map<String,String> displayObjectives=new java.util.LinkedHashMap<>(),displayOrders=new java.util.LinkedHashMap<>();
        Map<String,String> objectiveNames=new java.util.LinkedHashMap<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public boolean addScoreboardObjective(String id,String displayName){if(objectiveNames.putIfAbsent(id,displayName)!=null)return false;scores.put(id,new java.util.LinkedHashMap<>());return true;}
            @Override public boolean removeScoreboardObjective(String id){objectiveNames.remove(id);scores.remove(id);displayObjectives.values().removeIf(value->value.equals(id));return true;}
            @Override public List<RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot> scoreboardObjectives(){return objectiveNames.entrySet().stream().map(e->new RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot(e.getKey(),e.getValue(),scores.get(e.getKey()))).toList();}
            @Override public RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot scoreboardObjective(String id){return objectiveNames.containsKey(id)?new RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot(id,objectiveNames.get(id),scores.get(id)):null;}
            @Override public boolean registerScoreboardParticipant(String id,String name){participantNames.put(id,name);return true;}
            @Override public String scoreboardParticipantName(String id){return participantNames.get(id);}
            @Override public java.util.Set<String> scoreboardParticipantIds(){return participantNames.keySet();}
            @Override public Integer scoreboardScore(String objectiveId,String participantId){return scores.getOrDefault(objectiveId,Map.of()).get(participantId);}
            @Override public boolean setScoreboardScore(String objectiveId,String participantId,int score){if(!scores.containsKey(objectiveId)||!participantNames.containsKey(participantId))return false;scores.get(objectiveId).put(participantId,score);return true;}
            @Override public boolean removeScoreboardParticipant(String objectiveId,String participantId){return scores.getOrDefault(objectiveId,Map.of()).remove(participantId)!=null;}
            @Override public boolean removeScoreboardIdentity(String participantId){participantNames.remove(participantId);scores.values().forEach(values->values.remove(participantId));return true;}
            @Override public String scoreboardDisplayObjective(String slot){return displayObjectives.get(slot);}
            @Override public String scoreboardDisplaySortOrder(String slot){return displayOrders.get(slot);}
            @Override public String setScoreboardDisplayObjective(String slot,String objectiveId,String sortOrder){if(!objectiveNames.containsKey(objectiveId))return null;String old=displayObjectives.put(slot,objectiveId);displayOrders.put(slot,sortOrder);return old;}
            @Override public String clearScoreboardDisplayObjective(String slot){displayOrders.remove(slot);return displayObjectives.remove(slot);}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("scoreboard.js");
            Files.writeString(script,"""
                import { world, DisplaySlotId, ObjectiveSortOrder } from "@minecraft/server";
                const objective=world.scoreboard.addObjective("coins","Coins");
                const alex={id:"player:alex",displayName:"Alex"};
                objective.setScore(alex,100);
                objective.addScore(alex,25);
                if(objective.getScore(alex)!==125||!objective.hasParticipant(alex))throw new Error("Scoreboard score API failed");
                const objectiveParticipants=objective.getParticipants();
                if(objectiveParticipants.length!==1)throw new Error("Scoreboard participant count failed: "+objectiveParticipants.length);
                if(objectiveParticipants[0].displayName!=="Alex")throw new Error("Scoreboard participant display name failed: "+objectiveParticipants[0].displayName);
                if(world.scoreboard.getObjectives().length!==1||world.scoreboard.getParticipants().length!==1)throw new Error("Scoreboard registry failed");
                world.scoreboard.setObjectiveAtDisplaySlot(DisplaySlotId.Sidebar,{objective,sortOrder:ObjectiveSortOrder.Descending});
                const display=world.scoreboard.getObjectiveAtDisplaySlot(DisplaySlotId.Sidebar);
                if(display.objective.id!=="coins"||display.sortOrder!=="descending")throw new Error("Scoreboard display slot failed");
                if(world.scoreboard.clearObjectiveAtDisplaySlot(DisplaySlotId.Sidebar).id!=="coins")throw new Error("Scoreboard display clear failed");
                if(!world.scoreboard.removeObjective(objective)||world.scoreboard.getObjective("coins")!==undefined||objective.isValid)throw new Error("Scoreboard objective removal failed");
                """);
            runtime.loadModule(script);
        }finally{runtime.close();}
    }

    @Test void exposesDimensionSearchChunkAndLightingApis() throws Exception {
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public RhinoBedrockScriptRuntime.Block blockAt(String dimension,int x,int y,int z){
                if(y==70||y==60)return new RhinoBedrockScriptRuntime.Block("minecraft:stone",1,true,false);
                return new RhinoBedrockScriptRuntime.Block("minecraft:air",0,false,true);
            }
            @Override public boolean isChunkLoaded(String dimension,int x,int z){return true;}
            @Override public int skyLightAt(String dimension,int x,int y,int z){return 12;}
            @Override public int blockLightAt(String dimension,int x,int y,int z){return 3;}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("dimension-search.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const dimension=world.getDimension("overworld");
                const above=dimension.getBlockAbove({x:4,y:65,z:-2},{maxDistance:10});
                const below=dimension.getBlockBelow({x:4,y:65,z:-2},{maxDistance:10});
                if(above.typeId!=="minecraft:stone"||above.location.y!==70)throw new Error("getBlockAbove failed");
                if(below.typeId!=="minecraft:stone"||below.location.y!==60)throw new Error("getBlockBelow failed");
                if(!dimension.isChunkLoaded({x:4,y:65,z:-2}))throw new Error("isChunkLoaded failed");
                if(dimension.getSkyLightLevel({x:4,y:65,z:-2})!==12||dimension.getLightLevel({x:4,y:65,z:-2})!==12)throw new Error("Dimension light query failed");
                if(dimension.getTopmostBlock({x:4,z:-2},75).location.y!==70)throw new Error("getTopmostBlock minHeight failed");
                if(dimension.heightRange.min>=dimension.heightRange.max||dimension.getHeightRange().min!==dimension.heightRange.min)throw new Error("Dimension height range failed");
                """);
            runtime.loadModule(script);
        }finally{runtime.close();}
    }

    @Test void exposesExpandedVectorMathAndCoreEnumExports() throws Exception {
        RhinoBedrockScriptRuntime runtime = new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players() { return List.of(); }
            @Override public void runCommand(String command) {}
            @Override public void log(String level,String message) {}
        });
        try {
            Path script=temp.resolve("vectors.js");
            Files.writeString(script, """
                import { Vector3, Vector2, EntityDamageCause, EntityHealCause, EntityComponentTypes, BlockComponentTypes, Difficulty, WeatherType, world } from "@minecraft/server";
                const a = {x: 1, y: 2, z: 3};
                const b = {x: 4, y: 5, z: 6};
                const cross = Vector3.cross(a, b);
                if (cross.x !== -3 || cross.y !== 6 || cross.z !== -3) throw new Error("Vector3.cross failed");
                if (Vector3.dot(a, b) !== 32) throw new Error("Vector3.dot failed");
                if (Vector3.distanceSquared(a, b) !== 27) throw new Error("Vector3.distanceSquared failed");
                const middle = Vector3.lerp(a, b, 0.5);
                if (middle.x !== 2.5 || middle.y !== 3.5 || middle.z !== 4.5) throw new Error("Vector3.lerp failed");
                const sum2 = Vector2.add({x: 2, y: 3}, {x: 4, y: 5});
                if (sum2.x !== 6 || sum2.y !== 8) throw new Error("Vector2.add failed");
                if (EntityDamageCause.entityAttack !== "entityAttack") throw new Error("EntityDamageCause export failed");
                if (Difficulty.Hard !== "Hard" || WeatherType.Thunder !== "Thunder") throw new Error("Enum export failed");
                if (EntityHealCause.Heal !== "Heal") throw new Error("EntityHealCause export failed");
                if (EntityComponentTypes.Health !== "minecraft:health") throw new Error("EntityComponentTypes export failed");
                if (BlockComponentTypes.FluidContainer !== "minecraft:fluid_container") throw new Error("BlockComponentTypes export failed");
                world.setAbsoluteTime(48000);
                if (world.getDay() !== 2 || world.getTimeOfDay() !== 0) throw new Error("World absolute time failed");
                world.setTimeOfDay(1200);
                if (world.getTimeOfDay() !== 1200) throw new Error("World time of day failed");
                world.setDynamicProperties({ "test:count": 7, "test:enabled": true });
                if (world.getDynamicProperty("test:count") !== 7 || world.getDynamicProperty("test:enabled") !== true) throw new Error("Bulk dynamic properties failed");
                if (world.getDynamicPropertyTotalByteCount() <= 0) throw new Error("World dynamic property byte count failed");
                world.setDynamicProperties({ "test:count": undefined });
                if (world.getDynamicProperty("test:count") !== undefined || world.getDynamicPropertyIds().includes("test:count")) throw new Error("Undefined dynamic property removal failed");
                """);
            runtime.loadModule(script);
        } finally {
            runtime.close();
        }
    }

    @Test void exposesWorldClockRegistryMarkersAndEvents() throws Exception {
        AtomicInteger markers = new AtomicInteger();
        AtomicInteger paused = new AtomicInteger();
        RhinoBedrockScriptRuntime runtime = new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players() { return List.of(); }
            @Override public void runCommand(String command) {}
            @Override public void log(String level,String message) { if(message.startsWith("marker:"))markers.incrementAndGet(); if(message.equals("paused"))paused.incrementAndGet(); }
        });
        try {
            Path script=temp.resolve("world-clocks.js");
            Files.writeString(script, """
                import { system, world } from "@minecraft/server";
                system.beforeEvents.startup.subscribe((event) => {
                    event.worldClockRegistry.registerClock("test:round", {
                        timeMarkers: [
                            { name: "test:halfway", time: 2 },
                            { name: "test:repeat", time: 3, period: 2 }
                        ]
                    });
                });
                world.afterEvents.worldClockOnTimeMarker.subscribe((event) => {
                    if (event.clock.name === "test:round") console.log("marker:" + event.timeMarker.name);
                });
                world.afterEvents.worldClockOnPaused.subscribe((event) => {
                    if (event.clock.name === "test:round") console.log("paused");
                });
                """);
            runtime.loadModule(script);
            runtime.emitStartup();
            Path control=temp.resolve("clock-control.js");
            Files.writeString(control, """
                import { world } from "@minecraft/server";
                const clock = world.getClock("test:round");
                if (clock.name !== "test:round" || clock.time !== 0 || clock.isPaused) throw new Error("clock initial state failed");
                if (clock.timeMarkers.length !== 2) throw new Error("clock markers missing");
                clock.time = 2;
                if (clock.time !== 2) throw new Error("clock time setter failed");
                clock.isPaused = true;
                if (!clock.isPaused) throw new Error("clock pause setter failed");
                clock.isPaused = false;
                clock.skipTo("test:repeat");
                if (clock.time !== 3) throw new Error("clock skipTo failed");
                clock.skipTo("test:repeat");
                if (clock.time !== 5) throw new Error("clock periodic skipTo failed");
                clock.removeTimeMarker("test:halfway");
                if (clock.timeMarkers.length !== 1) throw new Error("clock marker removal failed");
                """);
            runtime.loadModule(control);
            runtime.tick(1);
            runtime.tick(2);
            assertEquals(4,markers.get());
            assertEquals(1,paused.get());
        } finally {
            runtime.close();
        }
    }

    @Test void worldClockRestartCanBeModifiedOrCancelled() throws Exception {
        AtomicInteger restarts = new AtomicInteger();
        RhinoBedrockScriptRuntime runtime = new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players() { return List.of(); }
            @Override public void runCommand(String command) {}
            @Override public void log(String level,String message) { if(message.equals("restart"))restarts.incrementAndGet(); }
        });
        try {
            Path script=temp.resolve("clock-restart.js");
            Files.writeString(script, """
                import { system, world } from "@minecraft/server";
                system.beforeEvents.startup.subscribe((event) => {
                    event.worldClockRegistry.registerClock("test:rollover");
                    event.worldClockRegistry.registerClock("test:cancel");
                });
                world.beforeEvents.worldClockOnRestart.subscribe((event) => {
                    if (event.clock.name === "test:rollover") event.newTime = 42;
                    if (event.clock.name === "test:cancel") event.cancel = true;
                    console.log("restart");
                });
                """);
            runtime.loadModule(script);
            runtime.emitStartup();
            Path control=temp.resolve("clock-restart-control.js");
            Files.writeString(control, """
                import { world } from "@minecraft/server";
                world.getClock("test:rollover").time = 2147483647;
                world.getClock("test:cancel").time = 2147483647;
                """);
            runtime.loadModule(control);
            runtime.tick(1);
            if (restarts.get() != 2) throw new AssertionError("restart event count mismatch");
            Path verify=temp.resolve("clock-restart-verify.js");
            Files.writeString(verify, """
                import { world } from "@minecraft/server";
                if (world.getClock("test:rollover").time !== 42) throw new Error("restart newTime was ignored");
                if (world.getClock("test:cancel").time !== 2147483647) throw new Error("restart cancellation was ignored");
                """);
            runtime.loadModule(verify);
        } finally {
            runtime.close();
        }
    }

    @Test void runsGeneratorJobsAcrossTicksAndStopsWhenComplete() throws Exception {
        AtomicInteger completed = new AtomicInteger();
        RhinoBedrockScriptRuntime runtime = new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players() { return List.of(); }
            @Override public void runCommand(String command) {}
            @Override public void log(String level,String message) { if(message.equals("job-complete"))completed.incrementAndGet(); }
        });
        try {
            Path script=temp.resolve("job.js");
            Files.writeString(script, """
                import { system } from "@minecraft/server";
                let steps = 0;
                const work = {
                    next() {
                        steps++;
                        if (steps === 3) console.log("job-complete");
                        return { done: steps >= 3, value: steps };
                    }
                };
                system.runJob(work);
                """);
            runtime.loadModule(script);
            runtime.tick(1);
            assertEquals(0,completed.get());
            runtime.tick(2);
            assertEquals(0,completed.get());
            runtime.tick(3);
            assertEquals(1,completed.get());
            runtime.tick(4);
            assertEquals(1,completed.get());
        } finally {
            runtime.close();
        }
    }

    @Test void exposesBehaviorEntityComponentsAndGroups() throws Exception {
        RhinoBedrockScriptRuntime.Entity entity = new RhinoBedrockScriptRuntime.Entity(
                "entity-1","minecraft:zombie",4,65,-2,12,20,false,List.of("undead","monster"),List.of("boss"),
                Map.of("minecraft:movement",Map.of("value",0.25),"minecraft:navigation",Map.of(),"minecraft:fire_immune",Map.of()),
                Map.of("minecraft:health",20.0),List.of("minecraft:adult","todium:elite"),1.5,0.8,2.1,Map.of("todium:level",5));
        Map<String,Object> entityProperties=new java.util.LinkedHashMap<>(entity.properties());
        Map<String,Object> dynamicProperties=new java.util.LinkedHashMap<>();
        Map<String,RhinoBedrockScriptRuntime.EntityEffectSnapshot> activeEffects=new java.util.LinkedHashMap<>();
        double[] currentHealth={12};
        double[] movementValue={0.25};
        boolean[] navigating={false};
        RhinoBedrockScriptRuntime runtime = new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host() {
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players() { return List.of(); }
            @Override public Collection<RhinoBedrockScriptRuntime.Entity> entities(String dimension) { return List.of(entity); }
            @Override public Integer scoreboardScore(String objectiveId,String participantId) { return objectiveId.equals("todium:coins")&&participantId.equals("entity-1")?8:null; }
            @Override public Double entityHealth(String id){return currentHealth[0];}
            @Override public Object entityComponentValue(String id,String component,String property){return component.equals("minecraft:movement")?movementValue[0]:null;}
            @Override public boolean setEntityComponentValue(String id,String component,String property,Object value){if(!component.equals("minecraft:movement"))return false;movementValue[0]=((Number)value).doubleValue();return true;}
            @Override public boolean navigateEntityTo(String id,int x,int y,int z,int maxDistance){navigating[0]=true;return x==8&&y==65&&z==-2&&maxDistance==16;}
            @Override public boolean stopEntityNavigation(String id){navigating[0]=false;return true;}
            @Override public boolean entityIsNavigating(String id){return navigating[0];}
            @Override public boolean setEntityHealth(String id,double value){if(value<0||value>20)return false;currentHealth[0]=value;return true;}
            @Override public boolean addEntityEffect(String id,String type,int duration,int amplifier,boolean ambient,boolean particles){String normalized=type.contains(":")?type:"minecraft:"+type;activeEffects.put(normalized,new RhinoBedrockScriptRuntime.EntityEffectSnapshot(normalized,amplifier,duration,ambient,particles));return true;}
            @Override public RhinoBedrockScriptRuntime.EntityEffectSnapshot entityEffect(String id,String type){return activeEffects.get(type.contains(":")?type:"minecraft:"+type);}
            @Override public List<RhinoBedrockScriptRuntime.EntityEffectSnapshot> entityEffects(String id){return new java.util.ArrayList<>(activeEffects.values());}
            @Override public boolean removeEntityEffect(String id,String type){return activeEffects.remove(type.contains(":")?type:"minecraft:"+type)!=null;}
            @Override public RhinoBedrockScriptRuntime.Block blockAt(String dimension,int x,int y,int z) {
                return x==4&&y==64&&z==-2?new RhinoBedrockScriptRuntime.Block("minecraft:stone",1,true,false)
                        :new RhinoBedrockScriptRuntime.Block("minecraft:air",0,false,true);
            }
            @Override public Object entityProperty(String id,String propertyId) { return entityProperties.get(propertyId); }
            @Override public boolean setEntityProperty(String id,String propertyId,Object value) { entityProperties.put(propertyId,value);return true; }
            @Override public Object resetEntityProperty(String id,String propertyId) { Object value=Map.of("todium:level",5).get(propertyId);if(value!=null)entityProperties.put(propertyId,value);return value; }
            @Override public List<String> entityPropertyIds(String id) { return new java.util.ArrayList<>(entityProperties.keySet()); }
            @Override public boolean triggerEntityEvent(String id,String event) { return event.equals("todium:elite_spawn"); }
            @Override public Object entityDynamicProperty(String id,String propertyId) { return dynamicProperties.get(propertyId); }
            @Override public boolean setEntityDynamicProperty(String id,String propertyId,Object value) { if(value==null)dynamicProperties.remove(propertyId);else dynamicProperties.put(propertyId,value);return true; }
            @Override public List<String> entityDynamicPropertyIds(String id) { return new java.util.ArrayList<>(dynamicProperties.keySet()); }
            @Override public void clearEntityDynamicProperties(String id) { dynamicProperties.clear(); }
            @Override public void runCommand(String command) {}
            @Override public void log(String level,String message) {}
        });
        try {
            Path script=temp.resolve("components.js");
            Files.writeString(script, """
                import { world } from "@minecraft/server";
                const zombie = world.getDimension("overworld").getEntities()[0];
                if(!zombie.addEffect(EffectTypes.Speed,200,{amplifier:1,ambient:true,showParticles:false}))throw new Error("Entity addEffect failed");
                const speed=zombie.getEffect("speed");
                if(speed.typeId!=="minecraft:speed"||speed.amplifier!==1||speed.duration!==200||!speed.ambient||speed.showParticles)throw new Error("Entity effect snapshot failed");
                if(zombie.getEffects().length!==1||!zombie.removeEffect(EffectTypes.Speed)||zombie.getEffects().length!==0)throw new Error("Entity effect registry failed");
                const health = zombie.getComponent("minecraft:health");
                if(health.currentValue!==12||!health.setCurrentValue(18)||health.currentValue!==18)throw new Error("Entity health increase failed");
                if(!health.setCurrentValue(5)||health.currentValue!==5)throw new Error("Entity health decrease failed");
                if(!health.resetToDefaultValue()||health.currentValue!==20)throw new Error("Entity health reset failed");
                const movement = zombie.getComponent("minecraft:movement");
                const box = zombie.getComponent("minecraft:collision_box");
                const families = zombie.getComponent("minecraft:type_family").getTypeFamilies();
                if (movement.value !== 0.25) throw new Error("Movement component data missing");
                if(movement.currentValue!==0.25||!movement.setCurrentValue(0.5)||movement.currentValue!==0.5)throw new Error("Mutable movement component failed");
                const navigation=zombie.getComponent("minecraft:navigation");
                if(!navigation.isNavigable||navigation.isPathing||!navigation.navigateTo({x:8,y:65,z:-2},{maxDistance:16})||!navigation.isPathing)throw new Error("Entity navigation start failed");
                if(!navigation.stop()||navigation.isPathing)throw new Error("Entity navigation stop failed");
                if (box.width !== 0.8 || box.height !== 2.1) throw new Error("Collision box component data missing");
                if (!families.includes("undead") || !zombie.hasComponent("fire_immune")) throw new Error("Entity component registry failed");
                if (zombie.getComponentGroups().length !== 2 || zombie.getComponentGroups()[1] !== "todium:elite") throw new Error("Component groups missing");
                if (zombie.getComponent("scale").value !== 1.5) throw new Error("Scale component missing");
                if (zombie.getComponents().length < 5) throw new Error("Component enumeration incomplete");
                const standing = zombie.getBlockStandingOn();
                if (!standing || standing.typeId !== "minecraft:stone") throw new Error("Entity standing block lookup failed");
                const standingBlocks = zombie.getAllBlocksStandingOn();
                if (standingBlocks.length !== 1 || standingBlocks[0].typeId !== "minecraft:stone") throw new Error("Entity standing block enumeration failed");
                const aabb = zombie.getAABB();
                if (aabb.center.x !== 4 || aabb.center.y !== 66.05 || aabb.extent.x !== 0.4 || aabb.extent.y !== 1.05) throw new Error("Entity AABB geometry failed");
                if (!zombie.matches({ type: "minecraft:zombie", families: ["undead"], maxDistance: 1 })) throw new Error("Entity query matching failed");
                if (zombie.matches({ type: "minecraft:skeleton" })) throw new Error("Entity query matching false positive");
                const filtered = world.getDimension("overworld").getEntities({
                    location: { x: 3, y: 64, z: -3 },
                    volume: { x: 2, y: 2, z: 2 },
                    namespaces: ["minecraft"],
                    propertyOptions: [{ propertyId: "todium:level", value: { equals: 5 } }]
                });
                if (filtered.length !== 1 || filtered[0].id !== "entity-1") throw new Error("Entity volume/property query failed");
                const excluded = world.getDimension("overworld").getEntities({
                    propertyOptions: [{ propertyId: "todium:level", value: { equals: 5 }, exclude: true }]
                });
                if (excluded.length !== 0) throw new Error("Entity property exclusion failed");
                if (world.getDimension("overworld").getEntities({ excludeNamespaces: ["minecraft"] }).length !== 0) throw new Error("Entity excluded namespace filter failed");
                const scoreFiltered=world.getDimension("overworld").getEntities({scoreOptions:[{objective:"todium:coins",minScore:5,maxScore:10}]});
                if(scoreFiltered.length!==1||!zombie.matches({scoreOptions:[{objective:"todium:coins",minScore:5,maxScore:10}]}))throw new Error("Entity scoreboard query filter failed");
                if(world.getDimension("overworld").getEntities({scoreOptions:[{objective:"todium:coins",minScore:5,maxScore:10,exclude:true}]}).length!==0)throw new Error("Entity scoreboard exclusion failed");
                if (zombie.getProperty("todium:level") !== 5) throw new Error("Entity property read failed");
                if (!zombie.setProperty("todium:level", 8) || zombie.getProperty("todium:level") !== 8) throw new Error("Entity property write failed");
                if (zombie.resetProperty("todium:level") !== 5 || zombie.getProperty("todium:level") !== 5) throw new Error("Entity property reset failed");
                if (!zombie.triggerEvent("todium:elite_spawn")) throw new Error("Entity behavior event dispatch failed");
                zombie.setDynamicProperties({ "todium:rage": true, "todium:score": 42, "todium:title": "Boss" });
                if (zombie.getDynamicProperty("todium:rage") !== true || !zombie.getDynamicPropertyIds().includes("todium:rage")) throw new Error("Entity dynamic property failed");
                if (zombie.getDynamicPropertyTotalByteCount() <= 0) throw new Error("Entity dynamic property byte count failed");
                zombie.clearDynamicProperties();
                if (zombie.getDynamicPropertyIds().length !== 0 || zombie.getDynamicPropertyTotalByteCount() !== 0) throw new Error("Entity dynamic property clearing failed");
                """);
            runtime.loadModule(script);
        } finally {
            runtime.close();
        }
    }


    @Test void dimensionCreateExplosionCallsAuthoritativeHost()throws Exception{
        java.util.List<String> calls=new java.util.ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public RhinoBedrockScriptRuntime.ExplosionResult createExplosion(String dimension,double x,double y,double z,double power,boolean breaksBlocks,String source){
                calls.add(dimension+":"+x+","+y+","+z+":"+power+":"+breaksBlocks+":"+source);
                return new RhinoBedrockScriptRuntime.ExplosionResult(4,1,2);
            }
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("dimension-explosion.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const result=world.getDimension("overworld").createExplosion({x:2,y:64,z:-3},4,{breaksBlocks:false});
                if(result.affectedBlocks!==4||result.damagedPlayers!==1||result.damagedEntities!==2)throw new Error("explosion result missing");
                """);
            runtime.loadModule(script);
            assertEquals(List.of("minecraft:overworld:2.0,64.0,-3.0:4.0:false:"),calls);
        }finally{runtime.close();}
    }

    @Test void worldStructureManagerCallsPersistentHostOperations()throws Exception{
        List<String> calls=new ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public List<String> structureIds(String dimension){return List.of("demo:house");}
            @Override public boolean createStructure(String id,String dimension,int fx,int fy,int fz,int tx,int ty,int tz){calls.add("create:"+id+":"+dimension+":"+fx+":"+fy+":"+fz+":"+tx+":"+ty+":"+tz);return true;}
            @Override public boolean placeStructure(String id,String dimension,int x,int y,int z,String rotation,String mirror){calls.add("place:"+id+":"+dimension+":"+x+":"+y+":"+z+":"+rotation+":"+mirror);return true;}
            @Override public boolean deleteStructure(String id,String dimension){calls.add("delete:"+id+":"+dimension);return true;}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("structure-manager.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const structures=world.structureManager;
                if(!structures.getWorldStructureIds().includes("demo:house"))throw new Error("structure ids missing");
                if(structures.get("demo:house").id!=="demo:house")throw new Error("structure lookup missing");
                if(!structures.createFromWorld("demo:house","overworld",{x:0,y:64,z:0},{x:1,y:65,z:1}))throw new Error("structure save failed");
                if(!structures.place("demo:house","overworld",{x:10,y:64,z:10},{rotation:"Rotate90",mirror:"None"}))throw new Error("structure placement failed");
                if(!structures.delete("demo:house"))throw new Error("structure delete failed");
                """);
            runtime.loadModule(script);
            assertEquals(List.of("create:demo:house:overworld:0:64:0:1:65:1","place:demo:house:overworld:10:64:10:Rotate90:None","delete:demo:house:minecraft:overworld"),calls);
        }finally{runtime.close();}
    }

    @Test void dimensionBiomeQueriesExposeRegistryClimateAndTags()throws Exception{
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public RhinoBedrockScriptRuntime.BiomeSnapshot biomeAt(String dimension,int x,int z){return new RhinoBedrockScriptRuntime.BiomeSnapshot("minecraft:plains",0.8,0.4,List.of("overworld","plains"));}
            @Override public List<RhinoBedrockScriptRuntime.BiomeSnapshot> biomeTypes(){return List.of(new RhinoBedrockScriptRuntime.BiomeSnapshot("minecraft:plains",0.8,0.4,List.of("plains")),new RhinoBedrockScriptRuntime.BiomeSnapshot("minecraft:desert",2.0,0,List.of("desert")));}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("dimension-biome.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const dimension=world.getDimension("overworld");
                const biome=dimension.getBiome({x:10,y:64,z:-20});
                if(biome.id!=="minecraft:plains"||biome.temperature!==0.8||biome.downfall!==0.4)throw new Error("biome data missing");
                if(!biome.hasTag("plains")||!biome.getTags().includes("overworld"))throw new Error("biome tags missing");
                if(dimension.getBiomeTypes().length!==2)throw new Error("biome registry enumeration missing");
                """);
            runtime.loadModule(script);
        }finally{runtime.close();}
    }

    @Test void dimensionWeatherQueriesAndChangesUsePersistentHostState()throws Exception{
        List<String> changes=new ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public String weather(String dimension){return "rain";}
            @Override public boolean setWeather(String dimension,String type,int duration){changes.add(dimension+":"+type+":"+duration);return true;}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("dimension-weather.js");
            Files.writeString(script,"""
                const world=require("@minecraft/server").world;
                const d=world.getDimension("overworld");
                if(d.getWeather()!=="rain")throw new Error("weather query");
                if(!d.setWeather("thunder",2400))throw new Error("weather update");
                """);
            runtime.loadModule(script);
            assertEquals(List.of("minecraft:overworld:thunder:2400"),changes);
        }finally{runtime.close();}
    }

    @Test void entityVelocityAndImpulseMethodsUseHostPhysics()throws Exception{
        List<String> calls=new ArrayList<>();
        RhinoBedrockScriptRuntime runtime=new RhinoBedrockScriptRuntime(new RhinoBedrockScriptRuntime.Host(){
            @Override public Collection<RhinoBedrockScriptRuntime.Player> players(){return List.of();}
            @Override public void runCommand(String command){}
            @Override public Collection<RhinoBedrockScriptRuntime.Entity> entities(String dimension){return List.of(new RhinoBedrockScriptRuntime.Entity("entity-1","demo:mob",0,64,0,20,20,false));}
            @Override public RhinoBedrockScriptRuntime.Vector3Snapshot entityVelocity(String id){return new RhinoBedrockScriptRuntime.Vector3Snapshot(0.1,0.2,0.3);}
            @Override public boolean applyEntityImpulse(String id,double x,double y,double z){calls.add("impulse:"+id+":"+x+":"+y+":"+z);return true;}
            @Override public boolean clearEntityVelocity(String id){calls.add("clear:"+id);return true;}
            @Override public void log(String level,String message){}
        });
        try{
            Path script=temp.resolve("entity-velocity.js");
            Files.writeString(script,"""
                import { world } from "@minecraft/server";
                const entity=world.getDimension("overworld").getEntities()[0];
                const velocity=entity.getVelocity();
                if(velocity.x!==0.1||velocity.y!==0.2||velocity.z!==0.3)throw new Error("velocity query failed");
                if(!entity.applyImpulse({x:1,y:0.5,z:-1}))throw new Error("impulse failed");
                if(!entity.clearVelocity())throw new Error("clear velocity failed");
                """);
            runtime.loadModule(script);
            assertEquals(List.of("impulse:entity-1:1.0:0.5:-1.0","clear:entity-1"),calls);
        }finally{runtime.close();}
    }
}
