package org.powertodium.server;

import org.powertodium.data.BedrockExtractorUpdater;
import org.powertodium.data.BedrockDataAccess;
import org.powertodium.data.BedrockRuntimeRegistries;
import org.powertodium.data.GameDataLoader;
import org.powertodium.data.GameDataSet;
import org.powertodium.protocol.BedrockProtocolProfile;
import org.powertodium.server.entity.EntityBehaviorPackLoader;
import org.powertodium.server.entity.EntityRegistry;
import org.powertodium.server.entity.EntityComponentRegistry;
import org.powertodium.server.entity.EntitySpawnRuleRegistry;
import org.powertodium.server.entity.EntityRuntime;
import org.powertodium.server.entity.EntityActor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.powertodium.server.entity.GameplayEntityWorldAccess;
import java.util.random.RandomGenerator;
import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayWorld;
import org.powertodium.server.gameplay.GameplayServices;
import org.powertodium.server.gameplay.BiomeRuntime;
import org.powertodium.server.gameplay.StructureManager;
import org.powertodium.server.gameplay.WeatherRuntime;
import org.powertodium.server.net.NetherNetTransport;
import org.powertodium.server.plugin.PhpPluginManager;
import org.powertodium.server.console.ServerConsole;
import org.powertodium.server.behavior.BehaviorPackCatalog;
import org.powertodium.server.behavior.BehaviorPackRuntime;
import org.powertodium.server.behavior.BehaviorCommandDispatcher;
import org.powertodium.server.behavior.VillagerTradeRuntime;
import org.powertodium.server.resourcepack.ResourcePackManager;
import org.powertodium.server.resourcepack.ResourcePackCdnServer;
import org.powertodium.script.RhinoBedrockScriptRuntime;
import java.util.concurrent.atomic.AtomicLong;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class PowerTodiumServer {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX");
    private static final ObjectMapper SCRIPT_JSON=new ObjectMapper();
    private PowerTodiumServer() {}

    private static RhinoBedrockScriptRuntime.Entity toScriptEntity(EntityActor actor) {
        var instance=actor.instance();
        java.util.Map<String,java.util.Map<String,Object>> components=new java.util.LinkedHashMap<>();
        instance.components().forEach((id,node)->{
            Object value=scriptJsonValue(node);
            if(value instanceof java.util.Map<?,?> raw){
                java.util.Map<String,Object> values=new java.util.LinkedHashMap<>();
                raw.forEach((key,item)->values.put(String.valueOf(key),item));
                components.put(id,values);
            } else components.put(id,java.util.Map.of("value",value));
        });
        actor.componentOverrides().forEach((id,overrides)->components.computeIfAbsent(id,key->new java.util.LinkedHashMap<>()).putAll(overrides));
        java.util.Map<String,Object> properties=new java.util.LinkedHashMap<>();
        instance.properties().forEach((id,node)->properties.put(id,scriptJsonValue(node)));
        return new RhinoBedrockScriptRuntime.Entity(actor.id().toString(),actor.identifier(),actor.x(),actor.y(),actor.z(),
                actor.health(),instance.maxHealth(),false,new java.util.ArrayList<>(instance.families()),new java.util.ArrayList<>(actor.tags()),
                components,instance.attributes(),new java.util.ArrayList<>(instance.activeComponentGroups()),
                instance.scale(),instance.collisionWidth(),instance.collisionHeight(),properties);
    }

    private static Object scriptJsonValue(JsonNode node) {
        if(node==null||node.isNull())return null;
        if(node.isObject()){
            java.util.Map<String,Object> result=new java.util.LinkedHashMap<>();
            node.fields().forEachRemaining(entry->result.put(entry.getKey(),scriptJsonValue(entry.getValue())));
            return result;
        }
        if(node.isArray()){
            java.util.List<Object> result=new java.util.ArrayList<>();
            node.forEach(value->result.add(scriptJsonValue(value)));
            return result;
        }
        if(node.isBoolean())return node.booleanValue();
        if(node.isIntegralNumber())return node.longValue();
        if(node.isNumber())return node.doubleValue();
        if(node.isTextual())return node.textValue();
        return node.asText();
    }
    public static void main(String[] args)throws Exception{
        Path data=Path.of("gamedata"),identity=Path.of("identity","nethernet-operator.pem");
        Path behaviorPacks=null,resourcePacks=Path.of("resource_packs"),plugins=Path.of("plugins"),pluginData=Path.of("plugin_data"),worldFile=Path.of("world","overworld.ptw");
        String release=null,name="PowerTodiumX";int port=19132,maxPlayers=20,resourcePackChunkSize=256*1024;boolean update=false,requireResourcePacks=false;
        for(int i=0;i<args.length;i++){
            String a=args[i];
            if(a.equals("--update-data")){update=true;if(i+1<args.length&&!args[i+1].startsWith("--"))release=args[++i];}
            else if(a.startsWith("--data-dir="))data=Path.of(a.substring(11));
            else if(a.startsWith("--behavior-packs="))behaviorPacks=Path.of(a.substring(17));
            else if(a.startsWith("--resource-packs-dir="))resourcePacks=Path.of(a.substring(21));
            else if(a.equals("--require-resource-packs"))requireResourcePacks=true;
            else if(a.startsWith("--resource-pack-chunk-size="))resourcePackChunkSize=Integer.parseInt(a.substring(27));
            else if(a.startsWith("--plugins-dir="))plugins=Path.of(a.substring(14));
            else if(a.startsWith("--plugin-data-dir="))pluginData=Path.of(a.substring(18));
            else if(a.startsWith("--world-file="))worldFile=Path.of(a.substring(13));
            else if(a.startsWith("--identity="))identity=Path.of(a.substring(11));
            else if(a.startsWith("--name="))name=a.substring(7);
            else if(a.startsWith("--port="))port=Integer.parseInt(a.substring(7));
            else if(a.startsWith("--max-players="))maxPlayers=Integer.parseInt(a.substring(14));
            else throw new IllegalArgumentException("Unknown argument: "+a);
        }
        if(port<1||port>65535||maxPlayers<1)throw new IllegalArgumentException("Invalid port/max players");
        LOG.info("PowerTodiumX target: Bedrock "+BedrockProtocolProfile.GAME_VERSION+" / "+BedrockProtocolProfile.PROTOCOL_VERSION);
        if(update){GameDataSet installed=new BedrockExtractorUpdater().update(release==null?"latest":release,data);
            LOG.info("Installed BedrockExtractor "+installed.releaseTag()+" (BDS "+installed.bdsVersion()+")");}
        if(!data.toFile().isDirectory())throw new IllegalStateException("No game data. Run --update-data 1.26.70 first.");
        GameDataSet gameData=new GameDataLoader().load(data);
        if(!BedrockProtocolProfile.supports(gameData.protocolVersion()))throw new IllegalStateException("Extractor protocol mismatch");
        BedrockRuntimeRegistries registries=BedrockRuntimeRegistries.load(new BedrockDataAccess(gameData));
        LOG.info("Loaded verified BedrockExtractor registries: "+registries.names());
        LOG.info("Vanilla registry entries: block states="+registries.blockCount()+", items="+registries.entryCount("itemPalette")
                +", biomes="+registries.entryCount("biomes")+", recipes="+registries.entryCount("recipes")
                +", creative items="+registries.entryCount("creativeItems"));
        EntityRegistry entityRegistry=new EntityRegistry(new EntityComponentRegistry(),new EntitySpawnRuleRegistry());
        if(behaviorPacks!=null){
            BehaviorPackCatalog.Result packCatalog=new BehaviorPackCatalog().load(behaviorPacks);
            LOG.info("Behavior packs indexed: packs="+packCatalog.packs().size()+", entities="+packCatalog.entityDefinitions()
                    +", items="+packCatalog.itemDefinitions()+", blocks="+packCatalog.blockDefinitions()
                    +", functions="+packCatalog.functions());
            packCatalog.warnings().forEach(w->LOG.warning("Behavior pack: "+w));
            EntityBehaviorPackLoader.LoadResult loaded=new EntityBehaviorPackLoader().load(behaviorPacks);
            entityRegistry=loaded.registry();
            LOG.info("Loaded behavior packs: entities="+loaded.entityFiles()+", spawn rules="+loaded.spawnRuleFiles());
            loaded.warnings().forEach(w->LOG.warning("Behavior pack: "+w));
        }
        try(GameplayWorld world=new GameplayWorld(worldFile);
            GameplayWorld netherWorld=new GameplayWorld(worldFile.resolveSibling("DIM-1/world.dat"),GameplayWorld.DimensionType.NETHER);
            GameplayWorld endWorld=new GameplayWorld(worldFile.resolveSibling("DIM1/world.dat"),GameplayWorld.DimensionType.END);
            PhpPluginManager pluginManager=new PhpPluginManager(pluginData)){
            java.util.function.Function<String,GameplayWorld> worldForDimension=dimension->switch(dimension){
                case "minecraft:overworld","overworld"->world;
                case "minecraft:nether","nether"->netherWorld;
                case "minecraft:the_end","the_end","end"->endWorld;
                default->null;
            };
            java.util.function.BiPredicate<String,Integer> dimensionBuildHeight=(dimension,y)->switch(dimension){
                case "minecraft:nether","nether"->y>=0&&y<128;
                case "minecraft:the_end","the_end","end"->y>=0&&y<256;
                default->y>=-64&&y<=320;
            };
            BiomeRuntime biomeRuntime=new BiomeRuntime(registries.get("biomes"),world.seed());
            StructureManager structureManager=new StructureManager(worldFile.resolveSibling("structures"));
            WeatherRuntime weatherRuntime=new WeatherRuntime(worldFile.resolveSibling("weather.dat"));
            java.util.concurrent.atomic.AtomicReference<RhinoBedrockScriptRuntime> scriptRuntimeRef=new java.util.concurrent.atomic.AtomicReference<>();
            GameplayRuntime gameplay=new GameplayRuntime(world,new GameplayRuntime.Events(){
                @Override public boolean cancel(String event,Map<String,Object> payload){
                    String eventClass=switch(event){
                        case "player.move"->"todium\\event\\player\\PlayerMoveEvent";
                        case "player.teleport"->"todium\\event\\player\\PlayerTeleportEvent";
                        case "block.break"->"todium\\event\\block\\BlockBreakEvent";
                        case "block.place"->"todium\\event\\block\\BlockPlaceEvent";
                        case "entity.damage"->"todium\\event\\entity\\EntityDamageEvent";
                        default->null;
                    };
                    if(eventClass!=null)try{if(pluginManager.dispatchCancellableEvent(eventClass,payload))return true;}
                    catch(Exception e){LOG.log(Level.WARNING,"PHP cancellable event failed: "+event,e);}
                    RhinoBedrockScriptRuntime runtime=scriptRuntimeRef.get();
                    return runtime!=null&&runtime.emitCancellableEvent(event,payload);
                }
                @Override public void dispatch(String event,Map<String,Object> payload){
                    String eventClass=switch(event){
                        case "player.join"->"todium\\event\\player\\PlayerJoinEvent";
                        case "player.quit"->"todium\\event\\player\\PlayerQuitEvent";
                        case "player.move"->"todium\\event\\player\\PlayerMoveEvent";
                        case "player.teleport"->"todium\\event\\player\\PlayerTeleportEvent";
                        case "block.break"->"todium\\event\\block\\BlockBreakEvent";
                        case "block.place"->"todium\\event\\block\\BlockPlaceEvent";
                        case "entity.damage"->"todium\\event\\entity\\EntityDamageEvent";
                        case "entity.death"->"todium\\event\\entity\\EntityDeathEvent";
                    case "entity.loot"->"todium\\event\\entity\\EntityLootEvent";
                        case "player.death"->"todium\\event\\player\\PlayerDeathEvent";
                        default->null;
                    };
                    if(eventClass!=null&&!Set.of("player.move","player.teleport","block.break","block.place","entity.damage").contains(event))
                        try{pluginManager.dispatchEvent(eventClass,payload);}catch(Exception e){LOG.log(Level.WARNING,"PHP event dispatch failed: "+event,e);}
                }
            },null);
            world.setChatSink((playerId,message)->{
                GameplayRuntime.PlayerSession sender=gameplay.player(playerId);
                if(sender!=null)pluginManager.broadcastMessage("<"+sender.name()+"> "+message);
            });
            GameplayServices services=new GameplayServices(gameplay);
            for(var objective:world.scoreboardObjectives()){
                try{services.createObjective(objective.id());}catch(IllegalStateException ignored){}
                for(var score:objective.scores().entrySet()){
                    String displayName=world.scoreboardParticipantName(score.getKey());
                    services.setScore(objective.id(),displayName==null?score.getKey():displayName,score.getValue());
                }
            }
            int recipesLoaded=services.loadRecipes(registries.get("recipes"));
            LOG.info("Gameplay recipes loaded: "+recipesLoaded);
            pluginManager.attachGameplay(gameplay,services);
            EntityRuntime entityRuntime=new EntityRuntime(entityRegistry,RandomGenerator.getDefault());
            int restoredBehaviorEntities=entityRuntime.restoreSnapshots(world.persistedBehaviorEntities());
            world.setBehaviorEntitySnapshotSupplier(entityRuntime::snapshots);
            if(restoredBehaviorEntities>0)LOG.info("Restored behavior-pack entities: "+restoredBehaviorEntities);
            GameplayEntityWorldAccess entityWorld=new GameplayEntityWorldAccess(world,gameplay,entityRuntime);
            entityWorld.setEventSink((event,payload)->{
                String eventClass=switch(event){
                    case "entity.spawn"->"todium\\event\\entity\\EntitySpawnEvent";
                    case "entity.death"->"todium\\event\\entity\\EntityDeathEvent";
                    case "entity.loot"->"todium\\event\\entity\\EntityLootEvent";
                    default->null;
                };
                if(eventClass!=null)try{pluginManager.dispatchEvent(eventClass,payload);}catch(Exception e){LOG.log(Level.WARNING,"PHP entity event failed",e);}
            });
            pluginManager.attachEntities(entityRuntime,entityWorld);
            ResourcePackManager resourcePackManager=new ResourcePackManager(resourcePacks,behaviorPacks,resourcePackChunkSize,requireResourcePacks);
            pluginManager.attachResourcePacks(resourcePackManager);
            var loaded=pluginManager.load(plugins);
            LOG.info("PHP plugins enabled: "+loaded);
            BehaviorCommandDispatcher behaviorCommands=new BehaviorCommandDispatcher(gameplay,world,pluginManager::broadcastMessage,null,entityRuntime,entityWorld);
            behaviorCommands.setGameplayServices(services);
            behaviorCommands.setDirectMessageSink(pluginManager::sendMessage);
            entityWorld.setCommandSink(behaviorCommands);
            BehaviorPackRuntime behaviorRuntime=new BehaviorPackRuntime(behaviorCommands);
            behaviorCommands.setFunctions(behaviorRuntime);
            if(behaviorPacks!=null){
                BehaviorPackRuntime.LoadResult behaviorLoaded=behaviorRuntime.load(behaviorPacks,pluginManager.customItems(),pluginManager.customBlocks());
                LOG.info("Behavior Pack runtime loaded: custom items="+behaviorLoaded.items()+", custom blocks="+behaviorLoaded.blocks()
                        +", functions="+behaviorLoaded.functions());
                behaviorLoaded.warnings().forEach(w->LOG.warning("Behavior Pack runtime: "+w));
                int behaviorRecipes=services.registerBehaviorRecipes(behaviorRuntime.recipes());
                LOG.info("Behavior Pack recipes connected to transactional crafting: "+behaviorRecipes);
                entityRuntime.setLootTables(behaviorRuntime.lootTables());
            }
            final RhinoBedrockScriptRuntime scriptRuntime = behaviorPacks == null ? null : new RhinoBedrockScriptRuntime(
                    new RhinoBedrockScriptRuntime.Host() {
                        @Override public java.util.Collection<RhinoBedrockScriptRuntime.Player> players() {
                            return gameplay.onlinePlayers().stream().<RhinoBedrockScriptRuntime.Player>map(player -> new RhinoBedrockScriptRuntime.Player() {
                                @Override public String name() { return player.name(); }
                                @Override public String id() { return player.id().toString(); }
                                @Override public void sendMessage(String message) { pluginManager.sendMessage(player.name(),message); }
                            }).toList();
                        }
                        @Override public void runCommand(String command) { behaviorCommands.accept(command); }
                        @Override public void runPlayerCommand(RhinoBedrockScriptRuntime.Player player,String command) { behaviorCommands.execute(command,player.name()); }
                        @Override public String weather(String dimension) {
                            return "minecraft:overworld".equals(dimension)||"overworld".equals(dimension)?weatherRuntime.weather():"clear";
                        }
                        @Override public boolean setWeather(String dimension,String weather,int durationTicks) {
                            if(!"minecraft:overworld".equals(dimension)&&!"overworld".equals(dimension))return false;
                            try{return weatherRuntime.setWeather(weather,durationTicks);}catch(java.io.IOException failure){LOG.log(Level.WARNING,"Could not persist weather state",failure);return false;}
                        }
                        @Override public RhinoBedrockScriptRuntime.BiomeSnapshot biomeAt(String dimension,int x,int z) {
                            var biome=biomeRuntime.at(dimension,x,z);
                            return new RhinoBedrockScriptRuntime.BiomeSnapshot(biome.id(),biome.temperature(),biome.downfall(),biome.tags());
                        }
                        @Override public java.util.List<RhinoBedrockScriptRuntime.BiomeSnapshot> biomeTypes() {
                            return biomeRuntime.types().stream().map(biome->new RhinoBedrockScriptRuntime.BiomeSnapshot(biome.id(),biome.temperature(),biome.downfall(),biome.tags())).toList();
                        }
                        @Override public RhinoBedrockScriptRuntime.Block blockAt(String dimension,int x,int y,int z) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null)return null;
                            var pos=new GameplayRuntime.BlockPosition(x,y,z);
                            var state=dimensionWorld.block(pos);
                            boolean air=state.identifier().equals("minecraft:air");
                            var paletteState=registries.blockState(state.runtimeId());
                            java.util.Map<String,Object> blockStates=paletteState!=null&&state.identifier().equals(paletteState.get("name"))
                                    ?registries.blockStateValues(state.runtimeId()):java.util.Map.of();
                            return new RhinoBedrockScriptRuntime.Block(state.identifier(),state.runtimeId(),!air&&dimensionWorld.isSolid(pos),air,blockStates,registries.blockTags(state.identifier()));
                        }
                        @Override public boolean isChunkLoaded(String dimension,int x,int z) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);return dimensionWorld!=null&&dimensionWorld.isChunkLoaded(x,z);
                        }
                        @Override public int skyLightAt(String dimension,int x,int y,int z) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);return dimensionWorld==null?0:dimensionWorld.skyLightAt(x,y,z);
                        }
                        @Override public int blockLightAt(String dimension,int x,int y,int z) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);return dimensionWorld==null?0:dimensionWorld.blockLightAt(x,y,z);
                        }
                        @Override public boolean setBlockAt(String dimension,int x,int y,int z,String typeId) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null||!dimensionBuildHeight.test(dimension,y))return false;
                            var pos=new GameplayRuntime.BlockPosition(x,y,z);
                            int runtimeId=registries.resolveBlockRuntimeId(typeId,java.util.Map.of());
                            if(runtimeId<0)return false;
                            var state=new GameplayRuntime.BlockState(typeId,runtimeId);
                            dimensionWorld.setBlock(pos,state);dimensionWorld.broadcastBlock(pos,state);return true;
                        }
                        @Override public RhinoBedrockScriptRuntime.Block resolveBlockPermutation(String dimension,String typeId,java.util.Map<String,Object> states) {
                            if(worldForDimension.apply(dimension)==null)return null;
                            int runtimeId=registries.resolveBlockRuntimeId(typeId,states);
                            if(runtimeId<0)return null;
                            boolean air="minecraft:air".equals(typeId);
                            return new RhinoBedrockScriptRuntime.Block(typeId,runtimeId,!air,air,
                                    registries.blockStateValues(runtimeId),registries.blockTags(typeId));
                        }
                        @Override public boolean setBlockPermutationAt(String dimension,int x,int y,int z,String typeId,java.util.Map<String,Object> states) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null||!dimensionWorld.isInsideBuildHeight(y))return false;
                            int runtimeId=registries.resolveBlockRuntimeId(typeId,states);
                            if(runtimeId<0)return false;
                            var pos=new GameplayRuntime.BlockPosition(x,y,z);
                            var state=new GameplayRuntime.BlockState(typeId,runtimeId);
                            dimensionWorld.setBlock(pos,state);dimensionWorld.broadcastBlock(pos,state);return true;
                        }
                        @Override public java.util.Collection<RhinoBedrockScriptRuntime.Entity> entities(String dimension) {
                            if(!"minecraft:overworld".equals(dimension)) return java.util.List.of();
                            java.util.List<RhinoBedrockScriptRuntime.Entity> result=new java.util.ArrayList<>();
                            for(var player:gameplay.onlinePlayers()) {
                                var pos=player.position();
                                result.add(new RhinoBedrockScriptRuntime.Entity(player.id().toString(),"minecraft:player",pos.x(),pos.y(),pos.z(),player.health(),20,true,java.util.List.of(),new java.util.ArrayList<>(player.tags())));
                            }
                            for(var actor:entityRuntime.entities())
                                result.add(toScriptEntity(actor));
                            return result;
                        }
                        @Override public RhinoBedrockScriptRuntime.Entity spawnEntity(String dimension,String typeId,double x,double y,double z) {
                            if(!"minecraft:overworld".equals(dimension)) return null;
                            var actor=entityRuntime.spawn(typeId,x,y,z,entityWorld);
                            return toScriptEntity(actor);
                        }
                        @Override public Object entityComponentValue(String id,String componentId,String propertyId) {
                            try{var actor=entityRuntime.entity(java.util.UUID.fromString(id));return actor==null?null:actor.componentValue(componentId,propertyId);}
                            catch(IllegalArgumentException ignored){return null;}
                        }
                        @Override public boolean navigateEntityTo(String id,int x,int y,int z,int maxDistance) {
                            try{return entityRuntime.navigateTo(java.util.UUID.fromString(id),x,y,z,maxDistance,entityWorld);}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public boolean stopEntityNavigation(String id) {
                            try{return entityRuntime.stopNavigation(java.util.UUID.fromString(id));}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public boolean entityIsNavigating(String id) {
                            try{return entityRuntime.isNavigating(java.util.UUID.fromString(id));}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public boolean setEntityComponentValue(String id,String componentId,String propertyId,Object value) {
                            try{var actor=entityRuntime.entity(java.util.UUID.fromString(id));return actor!=null&&actor.setComponentValue(componentId,propertyId,value);}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public boolean addEntityEffect(String id,String typeId,int durationTicks,int amplifier,boolean ambient,boolean showParticles) {
                            try{return entityRuntime.addEffect(java.util.UUID.fromString(id),typeId,durationTicks,amplifier,ambient,showParticles,entityWorld);}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public RhinoBedrockScriptRuntime.EntityEffectSnapshot entityEffect(String id,String typeId) {
                            try{
                                var effect=entityRuntime.effect(java.util.UUID.fromString(id),typeId);
                                return effect==null?null:new RhinoBedrockScriptRuntime.EntityEffectSnapshot(effect.typeId(),effect.amplifier(),effect.durationTicks(),effect.ambient(),effect.showParticles());
                            }catch(IllegalArgumentException ignored){return null;}
                        }
                        @Override public java.util.List<RhinoBedrockScriptRuntime.EntityEffectSnapshot> entityEffects(String id) {
                            try{return entityRuntime.effects(java.util.UUID.fromString(id)).stream().map(effect->new RhinoBedrockScriptRuntime.EntityEffectSnapshot(effect.typeId(),effect.amplifier(),effect.durationTicks(),effect.ambient(),effect.showParticles())).toList();}
                            catch(IllegalArgumentException ignored){return java.util.List.of();}
                        }
                        @Override public boolean removeEntityEffect(String id,String typeId) {
                            try{return entityRuntime.removeEffect(java.util.UUID.fromString(id),typeId,entityWorld);}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public Double entityHealth(String id) {
                            try{var actor=entityRuntime.entity(java.util.UUID.fromString(id));return actor==null?null:actor.health();}
                            catch(IllegalArgumentException ignored){return null;}
                        }
                        @Override public boolean setEntityHealth(String id,double value) {
                            try{return entityRuntime.setHealth(java.util.UUID.fromString(id),value,entityWorld);}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public boolean damageEntity(String id,double amount,String cause) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                if(gameplay.player(uuid)!=null)return gameplay.damagePlayer(uuid,amount,null,cause);
                                return entityRuntime.damage(uuid,amount,entityWorld,cause);
                            } catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean removeEntity(String id) {
                            try { return entityRuntime.remove(java.util.UUID.fromString(id),entityWorld); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public RhinoBedrockScriptRuntime.Vector3Snapshot entityVelocity(String id) {
                            try{var actor=entityRuntime.entity(java.util.UUID.fromString(id));if(actor==null)return new RhinoBedrockScriptRuntime.Vector3Snapshot(0,0,0);var velocity=actor.velocity();return new RhinoBedrockScriptRuntime.Vector3Snapshot(velocity.x(),velocity.y(),velocity.z());}
                            catch(IllegalArgumentException invalid){return new RhinoBedrockScriptRuntime.Vector3Snapshot(0,0,0);}
                        }
                        @Override public boolean applyEntityImpulse(String id,double x,double y,double z) {
                            try{return entityRuntime.applyImpulse(java.util.UUID.fromString(id),x,y,z);}catch(IllegalArgumentException invalid){return false;}
                        }
                        @Override public boolean clearEntityVelocity(String id) {
                            try{return entityRuntime.clearVelocity(java.util.UUID.fromString(id));}catch(IllegalArgumentException invalid){return false;}
                        }
                        @Override public boolean teleportEntity(String id,double x,double y,double z) {
                            try {
                                java.util.UUID entityId=java.util.UUID.fromString(id);
                                if(gameplay.player(entityId)!=null)
                                    return gameplay.teleport(entityId,new GameplayRuntime.Position(x,y,z,0,0));
                                boolean moved=entityRuntime.teleport(entityId,x,y,z);
                                if(moved)entityWorld.syncActors();
                                return moved;
                            } catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean teleportPlayer(RhinoBedrockScriptRuntime.Player player,double x,double y,double z) {
                            try { return gameplay.teleport(java.util.UUID.fromString(player.id()),new GameplayRuntime.Position(x,y,z,0,0)); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean setPlayerHealth(RhinoBedrockScriptRuntime.Player player,double health) {
                            try { return gameplay.setHealth(java.util.UUID.fromString(player.id()),health); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean givePlayerItem(RhinoBedrockScriptRuntime.Player player,String typeId,int amount) {
                            try { var uuid=java.util.UUID.fromString(player.id()); for(int i=0;i<amount;i++) if(!gameplay.addItem(uuid,new GameplayRuntime.ItemStack(typeId,1,0)))return false; return true; }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean setPlayerSlot(RhinoBedrockScriptRuntime.Player player,int slot,String typeId,int amount) {
                            try { return gameplay.setSlot(java.util.UUID.fromString(player.id()),slot,amount<=0?null:new GameplayRuntime.ItemStack(typeId,amount,0)); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean removePlayerItem(RhinoBedrockScriptRuntime.Player player,String typeId,int amount) {
                            try { return gameplay.removeItem(java.util.UUID.fromString(player.id()),typeId,amount); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public java.util.List<String> entityTags(String id) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                var player=gameplay.player(uuid);if(player!=null)return new java.util.ArrayList<>(player.tags());
                                var actor=entityRuntime.entity(uuid);return actor==null?java.util.List.of():new java.util.ArrayList<>(actor.tags());
                            } catch(IllegalArgumentException ignored) { return java.util.List.of(); }
                        }
                        @Override public boolean addEntityTag(String id,String tag) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                var player=gameplay.player(uuid);if(player!=null)return player.addTag(tag);
                                var actor=entityRuntime.entity(uuid);return actor!=null&&actor.addTag(tag);
                            } catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public boolean removeEntityTag(String id,String tag) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                var player=gameplay.player(uuid);if(player!=null)return player.removeTag(tag);
                                var actor=entityRuntime.entity(uuid);return actor!=null&&actor.removeTag(tag);
                            } catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public Object entityProperty(String id,String propertyId) {
                            try { var actor=entityRuntime.entity(java.util.UUID.fromString(id));return actor==null?null:scriptJsonValue(actor.instance().property(propertyId)); }
                            catch(IllegalArgumentException ignored) { return null; }
                        }
                        @Override public boolean setEntityProperty(String id,String propertyId,Object value) {
                            try { var actor=entityRuntime.entity(java.util.UUID.fromString(id));if(actor==null)return false;actor.instance().setProperty(propertyId,SCRIPT_JSON.valueToTree(value));return true; }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public Object resetEntityProperty(String id,String propertyId) {
                            try {
                                var actor=entityRuntime.entity(java.util.UUID.fromString(id));
                                if(actor==null)return null;
                                return scriptJsonValue(actor.instance().resetProperty(propertyId));
                            } catch(IllegalArgumentException ignored) { return null; }
                        }
                        @Override public java.util.List<String> entityPropertyIds(String id) {
                            try { var actor=entityRuntime.entity(java.util.UUID.fromString(id));return actor==null?java.util.List.of():new java.util.ArrayList<>(actor.instance().properties().keySet()); }
                            catch(IllegalArgumentException ignored) { return java.util.List.of(); }
                        }
                        @Override public boolean triggerEntityEvent(String id,String event) {
                            try { return entityRuntime.triggerEvent(java.util.UUID.fromString(id),event,entityWorld); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public Object entityDynamicProperty(String id,String propertyId) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                if(gameplay.player(uuid)!=null)return world.playerDynamicProperty(uuid,propertyId);
                                Object persisted=world.entityDynamicProperty(uuid,propertyId);if(persisted!=null)return persisted;
                                var actor=entityRuntime.entity(uuid);return actor==null?null:actor.dynamicProperty(propertyId);
                            } catch(IllegalArgumentException ignored) { return null; }
                        }
                        @Override public boolean setEntityDynamicProperty(String id,String propertyId,Object value) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                if(gameplay.player(uuid)!=null)return world.setPlayerDynamicProperty(uuid,propertyId,value);
                                var actor=entityRuntime.entity(uuid);if(actor==null)return false;
                                boolean stored=world.setEntityDynamicProperty(uuid,propertyId,value);
                                actor.setDynamicProperty(propertyId,value);return stored;
                            } catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public java.util.List<String> entityDynamicPropertyIds(String id) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                if(gameplay.player(uuid)!=null)return new java.util.ArrayList<>(world.playerDynamicPropertyIds(uuid));
                                java.util.LinkedHashSet<String> ids=new java.util.LinkedHashSet<>(world.entityDynamicPropertyIds(uuid));
                                var actor=entityRuntime.entity(uuid);if(actor!=null)ids.addAll(actor.dynamicPropertyIds());
                                return new java.util.ArrayList<>(ids);
                            } catch(IllegalArgumentException ignored) { return java.util.List.of(); }
                        }
                        @Override public void clearEntityDynamicProperties(String id) {
                            try {
                                var uuid=java.util.UUID.fromString(id);
                                if(gameplay.player(uuid)!=null){world.clearPlayerDynamicProperties(uuid);return;}
                                world.clearEntityDynamicProperties(uuid);
                                var actor=entityRuntime.entity(uuid);if(actor!=null)actor.clearDynamicProperties();
                            } catch(IllegalArgumentException ignored) {}
                        }
                        @Override public Object playerDynamicProperty(String id,String propertyId) {
                            try { return world.playerDynamicProperty(java.util.UUID.fromString(id),propertyId); }
                            catch(IllegalArgumentException ignored) { return null; }
                        }
                        @Override public boolean setPlayerDynamicProperty(String id,String propertyId,Object value) {
                            try { return gameplay.player(java.util.UUID.fromString(id))!=null
                                    &&world.setPlayerDynamicProperty(java.util.UUID.fromString(id),propertyId,value); }
                            catch(IllegalArgumentException ignored) { return false; }
                        }
                        @Override public java.util.List<String> playerDynamicPropertyIds(String id) {
                            try { return new java.util.ArrayList<>(world.playerDynamicPropertyIds(java.util.UUID.fromString(id))); }
                            catch(IllegalArgumentException ignored) { return java.util.List.of(); }
                        }
                        @Override public void clearPlayerDynamicProperties(String id) {
                            try { world.clearPlayerDynamicProperties(java.util.UUID.fromString(id)); }
                            catch(IllegalArgumentException ignored) {}
                        }
                        @Override public Object worldDynamicProperty(String propertyId) { return world.dynamicProperty(propertyId); }
                        @Override public boolean setWorldDynamicProperty(String propertyId,Object value) { return world.setDynamicProperty(propertyId,value); }
                        @Override public java.util.List<String> worldDynamicPropertyIds() { return new java.util.ArrayList<>(world.dynamicPropertyIds()); }
                        @Override public void clearWorldDynamicProperties() { world.clearDynamicProperties(); }
                        @Override public boolean playSound(String dimension,String soundId,double x,double y,double z,double volume,double pitch) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null)return false;
                            try{dimensionWorld.playSound(dimension,soundId,x,y,z,volume,pitch);return true;}
                            catch(IllegalArgumentException invalid){return false;}
                        }
                        @Override public void stopSound(String soundId) { world.stopSound(soundId); }
                        @Override public void stopAllSounds() { world.stopAllSounds(); }
                        @Override public boolean spawnXp(String dimension,double x,double y,double z,int amount) {
                            if(!"minecraft:overworld".equals(dimension)&&!"overworld".equals(dimension))return false;
                            try{
                                var packet=new org.cloudburstmc.protocol.bedrock.packet.SpawnExperienceOrbPacket();
                                packet.setPosition(org.cloudburstmc.math.vector.Vector3f.from(x,y,z));packet.setXpValue(amount);
                                world.broadcastEntityPacket(packet);return true;
                            }catch(RuntimeException error){return false;}
                        }
                        @Override public RhinoBedrockScriptRuntime.ExplosionResult createExplosion(String dimension,double x,double y,double z,double power,boolean breaksBlocks,String sourceEntityId) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null||!Double.isFinite(power)||power<=0||power>32)return null;
                            if(dimensionWorld!=world){int affected=dimensionWorld.explodeBlocks(new GameplayRuntime.BlockPosition((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z)),power,breaksBlocks);return new RhinoBedrockScriptRuntime.ExplosionResult(affected,0,0);}
                            try{
                                java.util.UUID source=null;try{if(sourceEntityId!=null&&!sourceEntityId.isBlank())source=java.util.UUID.fromString(sourceEntityId);}catch(IllegalArgumentException ignored){}
                                var result=gameplay.explode(new GameplayRuntime.Position(x,y,z,0,0),power,breaksBlocks,source);
                                int damagedActors=0;double radius=power*2.0;
                                for(var actor:entityRuntime.entities()){
                                    double dx=actor.x()-x,dy=actor.y()-y,dz=actor.z()-z,distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
                                    if(distance>radius)continue;double impact=1.0-distance/radius;double damage=((impact*impact+impact)/2.0)*7.0*radius+1.0;
                                    if(entityRuntime.damage(actor.id(),damage,entityWorld,"explosion")){
                                        damagedActors++;double magnitude=Math.sqrt(dx*dx+dy*dy+dz*dz);if(magnitude<0.0001){dx=0;dy=1;dz=0;magnitude=1;}
                                        double strength=impact*1.5;entityRuntime.teleport(actor.id(),actor.x()+dx/magnitude*strength,actor.y()+dy/magnitude*strength+0.25,actor.z()+dz/magnitude*strength);
                                    }
                                }
                                if(damagedActors>0)entityWorld.syncActors();
                                return new RhinoBedrockScriptRuntime.ExplosionResult(result.affectedBlocks(),result.damagedPlayers(),result.damagedEntities()+damagedActors);
                            }catch(IllegalArgumentException invalid){return null;}
                        }
                        @Override public boolean spawnParticle(String dimension,String effectName,double x,double y,double z,String molangJson) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null)return false;
                            try{dimensionWorld.spawnParticle(dimension,x,y,z,effectName,molangJson);return true;}
                            catch(IllegalArgumentException invalid){return false;}
                        }
                        @Override public boolean openForm(String playerId,int formId,String json) {
                            try{services.openForm(java.util.UUID.fromString(playerId),formId,json);return true;}
                            catch(IllegalArgumentException ignored){return false;}
                        }
                        @Override public RhinoBedrockScriptRuntime.WorldClockSnapshot worldClockState(String name) {
                            var state=world.worldClockState(name);return state==null?null:new RhinoBedrockScriptRuntime.WorldClockSnapshot(state.time(),state.paused());
                        }
                        @Override public boolean saveWorldClockState(String name,long time,boolean paused) {
                            return world.setWorldClockState(name,time,paused);
                        }
                        @Override public void retainWorldClockStates(java.util.Set<String> names) { world.retainWorldClockStates(names); }
                        @Override public java.util.List<RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot> scoreboardObjectives() {
                            return world.scoreboardObjectives().stream().map(objective->new RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot(objective.id(),objective.displayName(),objective.scores())).toList();
                        }
                        @Override public RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot scoreboardObjective(String id) {
                            var objective=world.scoreboardObjective(id);return objective==null?null:new RhinoBedrockScriptRuntime.ScoreboardObjectiveSnapshot(objective.id(),objective.displayName(),objective.scores());
                        }
                        @Override public boolean addScoreboardObjective(String id,String displayName) {
                            if(!world.addScoreboardObjective(id,displayName))return false;
                            try{services.createObjective(id);}catch(IllegalStateException ignored){}
                            return true;
                        }
                        @Override public boolean removeScoreboardObjective(String id) {
                            boolean removed=world.removeScoreboardObjective(id);if(removed)services.removeObjective(id);return removed;
                        }
                        @Override public boolean registerScoreboardParticipant(String id,String displayName) { return world.registerScoreboardParticipant(id,displayName); }
                        @Override public String scoreboardParticipantName(String id) {
                            String stored=world.scoreboardParticipantName(id);if(stored!=null)return stored;
                            try{var player=gameplay.player(java.util.UUID.fromString(id));return player==null?null:player.name();}catch(IllegalArgumentException ignored){return null;}
                        }
                        @Override public java.util.Set<String> scoreboardParticipantIds() {
                            gameplay.onlinePlayers().forEach(player->world.registerScoreboardParticipant(player.id().toString(),player.name()));
                            return world.scoreboardParticipantIds();
                        }
                        @Override public Integer scoreboardScore(String objectiveId,String participantId) { return world.scoreboardScore(objectiveId,participantId); }
                        @Override public boolean setScoreboardScore(String objectiveId,String participantId,int score) {
                            if(!world.setScoreboardScore(objectiveId,participantId,score))return false;
                            String entry=world.scoreboardParticipantName(participantId);services.setScore(objectiveId,entry==null?participantId:entry,score);return true;
                        }
                        @Override public boolean removeScoreboardParticipant(String objectiveId,String participantId) {
                            String entry=world.scoreboardParticipantName(participantId);
                            boolean removed=world.removeScoreboardParticipant(objectiveId,participantId);
                            if(removed)services.removeScore(objectiveId,entry==null?participantId:entry);return removed;
                        }
                        @Override public boolean removeScoreboardIdentity(String participantId) {
                            String entry=world.scoreboardParticipantName(participantId);
                            for(var objective:world.scoreboardObjectives())services.removeScore(objective.id(),entry==null?participantId:entry);
                            return world.removeScoreboardIdentity(participantId);
                        }
                        @Override public String scoreboardDisplayObjective(String slot) { return world.scoreboardDisplayObjective(slot); }
                        @Override public String scoreboardDisplaySortOrder(String slot) { return world.scoreboardDisplaySortOrder(slot); }
                        @Override public String setScoreboardDisplayObjective(String slot,String objectiveId,String sortOrder) {
                            String previous=world.setScoreboardDisplayObjective(slot,objectiveId,sortOrder);
                            if("sidebar".equals(slot))for(var player:gameplay.onlinePlayers())services.displayObjective(player.id(),objectiveId);
                            return previous;
                        }
                        @Override public String clearScoreboardDisplayObjective(String slot) {
                            String previous=world.clearScoreboardDisplayObjective(slot);
                            if(previous!=null&&"sidebar".equals(slot))for(var player:gameplay.onlinePlayers())services.clearObjective(player.id());
                            return previous;
                        }
                        @Override public int itemMaxDurability(String typeId) {
                            var definition=pluginManager.customItems().get(typeId);
                            return definition==null?0:definition.maxDamage();
                        }
                        @Override public java.util.Map<String,Object> itemComponents(String typeId) {
                            var definition=pluginManager.customItems().get(typeId);
                            if(definition==null)return java.util.Map.of();
                            java.util.Map<String,Object> result=new java.util.LinkedHashMap<>();
                            definition.components().forEach((id,raw)->{
                                try {
                                    JsonNode node=SCRIPT_JSON.readTree(raw);
                                    Object value=scriptJsonValue(node);
                                    if(value instanceof java.util.Map<?,?> map){java.util.Map<String,Object> component=new java.util.LinkedHashMap<>();map.forEach((key,item)->component.put(String.valueOf(key),item));result.put(id,component);}
                                } catch(Exception ignored) {}
                            });
                            return java.util.Map.copyOf(result);
                        }
                        @Override public boolean createStructure(String id,String dimension,int fromX,int fromY,int fromZ,int toX,int toY,int toZ) {
                            if(!"minecraft:overworld".equals(dimension)&&!"overworld".equals(dimension))return false;
                            try{return structureManager.createFromWorld(id,world,new GameplayRuntime.BlockPosition(fromX,fromY,fromZ),new GameplayRuntime.BlockPosition(toX,toY,toZ));}
                            catch(java.io.IOException|IllegalArgumentException invalid){return false;}
                        }
                        @Override public boolean placeStructure(String id,String dimension,int x,int y,int z,String rotation,String mirror) {
                            if(!"minecraft:overworld".equals(dimension)&&!"overworld".equals(dimension))return false;
                            try{return structureManager.place(id,world,new GameplayRuntime.BlockPosition(x,y,z),rotation,mirror);}
                            catch(IllegalArgumentException invalid){return false;}
                        }
                        @Override public boolean deleteStructure(String id,String dimension) {
                            if(!"minecraft:overworld".equals(dimension)&&!"overworld".equals(dimension))return false;
                            try{return structureManager.delete(id);}catch(java.io.IOException|IllegalArgumentException invalid){return false;}
                        }
                        @Override public java.util.List<String> structureIds(String dimension) {
                            return "minecraft:overworld".equals(dimension)||"overworld".equals(dimension)?structureManager.ids().stream().sorted().toList():java.util.List.of();
                        }
                        @Override public java.util.List<RhinoBedrockScriptRuntime.Item> blockInventory(String dimension,int x,int y,int z) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null)return java.util.List.of();
                            var pos=new GameplayRuntime.BlockPosition(x,y,z);
                            java.util.List<RhinoBedrockScriptRuntime.Item> result=new java.util.ArrayList<>();
                            java.util.List<GameplayRuntime.ItemStack> slots=dimensionWorld.blockInventory(pos);
                            for(int slot=0;slot<slots.size();slot++){var stack=slots.get(slot);if(stack!=null)result.add(new RhinoBedrockScriptRuntime.Item(stack.identifier(),stack.count(),slot,64,stack.damage()));}
                            return result;
                        }
                        @Override public boolean setBlockInventorySlot(String dimension,int x,int y,int z,int slot,String typeId,int amount,int damage) {
                            GameplayWorld dimensionWorld=worldForDimension.apply(dimension);if(dimensionWorld==null||amount<0||amount>64||damage<0)return false;
                            try {
                                var item=amount==0?null:new GameplayRuntime.ItemStack(typeId,amount,damage);
                                return dimensionWorld.setBlockInventorySlot(new GameplayRuntime.BlockPosition(x,y,z),slot,item);
                            } catch(IllegalArgumentException invalid) { return false; }
                        }
                        @Override public java.util.List<RhinoBedrockScriptRuntime.Item> playerInventory(RhinoBedrockScriptRuntime.Player player) {
                            try {
                                var session=gameplay.player(java.util.UUID.fromString(player.id()));
                                if(session==null)return java.util.List.of();
                                java.util.List<RhinoBedrockScriptRuntime.Item> result=new java.util.ArrayList<>();
                                var slots=session.inventory();
                                for(int slot=0;slot<slots.size();slot++){var stack=slots.get(slot);if(stack!=null)result.add(new RhinoBedrockScriptRuntime.Item(stack.identifier(),stack.count(),slot));}
                                return result;
                            } catch(IllegalArgumentException ignored) { return java.util.List.of(); }
                        }
                        @Override public void log(String level, String message) {
                            LOG.log(level.equals("ERROR") ? Level.SEVERE : level.equals("WARN") ? Level.WARNING : Level.INFO,
                                    "[Behavior JS] " + message);
                        }
                    });
            if(scriptRuntime!=null){
                scriptRuntimeRef.set(scriptRuntime);
                entityWorld.setCancellableEventSink((event,payload)->scriptRuntime.emitCancellableEvent(event,payload));
                gameplay.setScriptEventSink((event,payload)->{
                    scriptRuntime.emitEvent(event,payload);
                    if("player.join".equals(event)){
                        Object playerValue=payload.get("player");
                        if(playerValue instanceof java.util.Map<?,?> playerData){
                            Object uuidValue=playerData.get("uuid");String objective=world.scoreboardDisplayObjective("sidebar");
                            if(uuidValue!=null&&objective!=null)try{services.displayObjective(java.util.UUID.fromString(uuidValue.toString()),objective);}
                            catch(IllegalArgumentException ignored){}
                        }
                    }
                    if("player.quit".equals(event)){
                        Object playerValue=payload.get("player");
                        if(playerValue instanceof java.util.Map<?,?> playerData&&playerData.get("uuid")!=null)
                            scriptRuntime.cancelPendingForms(playerData.get("uuid").toString());
                    }
                });
            }
            if(scriptRuntime!=null) {
                for(var module:behaviorRuntime.scripts().modules()) {
                    if(!module.language().equalsIgnoreCase("javascript")) continue;
                    scriptRuntime.loadModule(module.packDirectory().resolve(module.entry()));
                }
                scriptRuntime.emitStartup();
            }
            entityWorld.setEventSink((event,payload)->{
                String eventClass=switch(event){
                    case "entity.spawn"->"todium\\event\\entity\\EntitySpawnEvent";
                    case "entity.death"->"todium\\event\\entity\\EntityDeathEvent";
                    case "entity.loot"->"todium\\event\\entity\\EntityLootEvent";
                    default->null;
                };
                if(eventClass!=null)try{pluginManager.dispatchEvent(eventClass,payload);}catch(Exception e){LOG.log(Level.WARNING,"PHP entity event failed",e);}
                if(scriptRuntime!=null)scriptRuntime.emitEvent(event,payload);
            });
            AtomicLong scriptTick=new AtomicLong();
            VillagerTradeRuntime villagerTrades=new VillagerTradeRuntime(gameplay,behaviorRuntime.tradeTables());
            pluginManager.attachVillagerTrades(villagerTrades);
            pluginManager.customItems().all().forEach(item->gameplay.registerCustomItem(item.identifier(),item.maxStackSize()));
            pluginManager.customBlocks().all().forEach(block->world.registerCustomBlock(block.identifier(),block.solid()));
            pluginManager.dispatchEvent("todium\\event\\server\\ServerStartedEvent",Map.of());
            var scheduler=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"PowerTodiumX-PHP-Tick");t.setDaemon(true);return t;});
            scheduler.scheduleAtFixedRate(()->{try{pluginManager.tick();weatherRuntime.tick();gameplay.tick();entityRuntime.tick(entityWorld);entityWorld.tickItemActors();entityWorld.syncActors();if(scriptRuntime!=null)scriptRuntime.tick(scriptTick.incrementAndGet());}catch(Exception e){LOG.log(Level.WARNING,"Server tick failed",e);}},50,50,TimeUnit.MILLISECONDS);
            ResourcePackCdnServer packCdn = resourcePackManager.cdnPort()>0 && !resourcePackManager.cdnBaseUrl().isBlank()
                    ? new ResourcePackCdnServer(resourcePackManager,resourcePackManager.cdnBind(),resourcePackManager.cdnPort()) : null;
            try(packCdn; NetherNetTransport transport=new NetherNetTransport(registries,gameplay,world,pluginManager,services,entityWorld,resourcePackManager)){
                transport.setBehaviorCommands(behaviorCommands);
                transport.setScriptRuntime(scriptRuntime);
                transport.setBehaviorRecipes(behaviorRuntime.recipes());
                transport.bind(new InetSocketAddress("0.0.0.0",port),name,maxPlayers,identity);
                final var activeTransport=transport;
                try(ServerConsole console=new ServerConsole(line->{
                    String normalized=ServerConsole.normalize(line);
                    if(normalized.isBlank())return;
                    String[] parts=normalized.split("\\s+");
                    String command=parts[0].toLowerCase(java.util.Locale.ROOT);
                    try{
                        switch(command){
                            case "help" -> LOG.info("Commands: help, list, plugins, version, save-all, stop; plugin commands are also available.");
                            case "version" -> LOG.info("PowerTodiumX 0.2.0-SNAPSHOT | Bedrock "+BedrockProtocolProfile.GAME_VERSION+" | protocol "+BedrockProtocolProfile.PROTOCOL_VERSION);
                            case "list" -> LOG.info("There are "+gameplay.onlineCount()+" players online: "+gameplay.onlinePlayers().stream().map(GameplayRuntime.PlayerSession::name).sorted().toList());
                            case "plugins" -> LOG.info("Loaded PHP plugins: "+loaded);
                            case "save-all" -> { world.save(); LOG.info("World data saved."); }
                            case "function" -> {
                                if(parts.length<2)LOG.warning("Usage: function <namespace:path>");
                                else if(!behaviorRuntime.execute(parts[1]))LOG.warning("Unknown behavior function: "+parts[1]);
                            }
                            case "stop" -> { LOG.info("Stopping server..."); activeTransport.close(); }
                            default -> {
                                if(!pluginManager.dispatchCommand(command,Map.of("name","Console","op",true),java.util.Arrays.asList(parts).subList(1,parts.length)))
                                    LOG.warning("Unknown command: "+command);
                            }
                        }
                    }catch(Exception e){LOG.log(Level.WARNING,"Console command failed: "+command,e);}
                })){
                    console.start();
                    transport.awaitClose();
                }
            }finally{
                scheduler.shutdownNow();
                if(scriptRuntime!=null)scriptRuntime.close();
                pluginManager.dispatchEvent("todium\\event\\server\\ServerStopEvent",Map.of());
            }
        }
    }
}
