package org.powertodium.server.gameplay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent authoritative dimension world with deterministic terrain and block edits. */
public final class GameplayWorld implements GameplayRuntime.WorldAccess, AutoCloseable {
    public enum DimensionType { OVERWORLD, NETHER, END }
    private static final int MAGIC_V1=0x50545731, MAGIC_V2=0x50545732, MAGIC_V3=0x50545733, MAGIC_V4=0x50545734, MAGIC_V5=0x50545735, MAGIC_V6=0x50545736, MAGIC_V7=0x50545737, MAGIC_V8=0x50545738, MAGIC_V9=0x50545739, MAGIC_V10=0x5054573A, MAGIC_V11=0x5054573B, CHUNK_MAGIC=0x50544331;
    private static final long DEFAULT_SEED=0x5054585F574F524CL;
    private final Set<Long> loadedChunks=ConcurrentHashMap.newKeySet();
    private final Map<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blocks=new ConcurrentHashMap<>();
    private final Map<String,Boolean> customBlockSolidity=new ConcurrentHashMap<>();
    private final Map<String,Object> dynamicProperties=new ConcurrentHashMap<>();
    public record WorldClockData(long time,boolean paused) {}
    private final Map<String,WorldClockData> worldClockStates=new ConcurrentHashMap<>();
    private final Map<java.util.UUID,Map<String,Object>> playerDynamicProperties=new ConcurrentHashMap<>();
    private final Map<java.util.UUID,Map<String,Object>> entityDynamicProperties=new ConcurrentHashMap<>();
    private final Map<java.util.UUID,GameplayRuntime.EntityState> persistedEntities=new ConcurrentHashMap<>();
    private final Map<GameplayRuntime.BlockPosition,List<GameplayRuntime.ItemStack>> blockInventories=new ConcurrentHashMap<>();
    private final List<org.powertodium.server.entity.EntityRuntime.PersistedEntity> persistedBehaviorEntities=new ArrayList<>();
    private volatile java.util.function.Supplier<List<org.powertodium.server.entity.EntityRuntime.PersistedEntity>> behaviorEntitySnapshotSupplier=List::of;
    public record ScoreboardObjectiveData(String id,String displayName,Map<String,Integer> scores) {
        public ScoreboardObjectiveData { scores=Map.copyOf(scores); }
    }
    public record ScoreboardDisplayData(String objectiveId,String sortOrder) {}
    private final Map<String,ScoreboardObjectiveData> scoreboardObjectives=new ConcurrentHashMap<>();
    private final Map<String,String> scoreboardParticipants=new ConcurrentHashMap<>();
    private final Map<String,ScoreboardDisplayData> scoreboardDisplaySlots=new ConcurrentHashMap<>();
    private final Map<Long,Integer> surfaceHeightCache=new ConcurrentHashMap<>();
    private final Path file;
    private final Path chunkDirectory;
    private final DimensionType dimensionType;
    private final ChunkLightEngine lightEngine=new ChunkLightEngine();
    public record ParticleEvent(String dimension,float x,float y,float z,String effectName,String molangJson) {}
    public record SoundEvent(String dimension,String soundId,float x,float y,float z,float volume,float pitch,boolean stopAll) {}
    private volatile java.util.function.Consumer<SoundEvent> soundSink=event->{};
    private volatile java.util.function.BiConsumer<java.util.UUID,String> chatSink=(player,message)->{};
    public void setChatSink(java.util.function.BiConsumer<java.util.UUID,String> sink){chatSink=sink==null?(player,message)->{}:sink;}
    @Override public void broadcastChat(java.util.UUID player,String message){chatSink.accept(player,message);}
    public void setSoundSink(java.util.function.Consumer<SoundEvent> sink){soundSink=sink==null?event->{}:sink;}
    public void playSound(String dimension,String soundId,double x,double y,double z,double volume,double pitch){
        if(dimension==null||soundId==null||soundId.isBlank()||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(volume)||!Double.isFinite(pitch)||volume<0||pitch<=0)throw new IllegalArgumentException("Invalid sound event");
        soundSink.accept(new SoundEvent(dimension,soundId,(float)x,(float)y,(float)z,(float)volume,(float)pitch,false));
    }
    public void stopSound(String soundId){
        soundSink.accept(new SoundEvent("minecraft:overworld",soundId==null?"":soundId,0,0,0,0,0,false));
    }
    public void stopAllSounds(){
        soundSink.accept(new SoundEvent("minecraft:overworld","",0,0,0,0,0,true));
    }
    private volatile java.util.function.Consumer<ParticleEvent> particleSink=event->{};
    public void setParticleSink(java.util.function.Consumer<ParticleEvent> sink){particleSink=sink==null?event->{}:sink;}
    public void spawnParticle(String dimension,double x,double y,double z,String effectName,String molangJson){
        if(dimension==null||effectName==null||effectName.isBlank()||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IllegalArgumentException("Invalid particle event");
        particleSink.accept(new ParticleEvent(dimension,(float)x,(float)y,(float)z,effectName,molangJson));
    }
    private final Map<Long,ChunkLightEngine.LightData> lightCache=new ConcurrentHashMap<>();
    private volatile long seed=DEFAULT_SEED;
    private volatile java.util.function.BiConsumer<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blockUpdateSink=(p,s)->{};
    private volatile java.util.function.Consumer<org.cloudburstmc.protocol.bedrock.packet.BedrockPacket> entityPacketSink=packet->{};
    @FunctionalInterface public interface InventoryUpdateSink{void accept(java.util.UUID id,java.util.List<GameplayRuntime.ItemStack> items,int[] netIds);}
    private volatile InventoryUpdateSink inventoryUpdateSink=(id,items,netIds)->{};
    private volatile java.util.function.BiConsumer<java.util.UUID,GameplayRuntime.Position> positionUpdateSink=(id,pos)->{};
    private volatile HeldItemUpdateSink heldItemUpdateSink=(id,slot,item,netId)->{};
    @FunctionalInterface public interface HeldItemUpdateSink{void accept(java.util.UUID id,int slot,GameplayRuntime.ItemStack item,int netId);}
    private static final GameplayRuntime.BlockState AIR=new GameplayRuntime.BlockState("minecraft:air",0);
    private static final GameplayRuntime.BlockState BEDROCK=new GameplayRuntime.BlockState("minecraft:bedrock",0);
    private static final GameplayRuntime.BlockState STONE=new GameplayRuntime.BlockState("minecraft:stone",0);
    private static final GameplayRuntime.BlockState DIRT=new GameplayRuntime.BlockState("minecraft:dirt",0);
    private static final GameplayRuntime.BlockState GRASS=new GameplayRuntime.BlockState("minecraft:grass_block",0);

    public GameplayWorld(Path file)throws IOException{this(file,DEFAULT_SEED,DimensionType.OVERWORLD);}
    public GameplayWorld(Path file,long seed)throws IOException{this(file,seed,DimensionType.OVERWORLD);}
    public GameplayWorld(Path file,DimensionType dimensionType)throws IOException{this(file,DEFAULT_SEED,dimensionType);}
    public GameplayWorld(Path file,long seed,DimensionType dimensionType)throws IOException{this.file=Objects.requireNonNull(file);this.chunkDirectory=file.resolveSibling(file.getFileName()+".chunks");this.seed=seed;this.dimensionType=Objects.requireNonNull(dimensionType);load();}
    public DimensionType dimensionType(){return dimensionType;}
    public long seed(){return seed;}
    public Object dynamicProperty(String identifier){return dynamicProperties.get(identifier);}
    public Set<String> dynamicPropertyIds(){return Set.copyOf(dynamicProperties.keySet());}
    public synchronized boolean setDynamicProperty(String identifier,Object value){
        if(identifier==null||identifier.isBlank()||identifier.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65535)return false;
        if(!dynamicProperties.containsKey(identifier)&&dynamicProperties.size()>=10000)return false;
        if(value==null){dynamicProperties.remove(identifier);return true;}
        Object stored=value;
        if(value instanceof Number number){
            double normalized=number.doubleValue();if(!Double.isFinite(normalized))return false;stored=normalized;
        }else if(value instanceof Map<?,?> map){
            if(map.size()!=3)return false;
            Object x=map.get("x"),y=map.get("y"),z=map.get("z");
            if(!(x instanceof Number)||!(y instanceof Number)||!(z instanceof Number))return false;
            double vx=((Number)x).doubleValue(),vy=((Number)y).doubleValue(),vz=((Number)z).doubleValue();
            if(!Double.isFinite(vx)||!Double.isFinite(vy)||!Double.isFinite(vz))return false;
            stored=Map.of("x",vx,"y",vy,"z",vz);
        }else if(!(value instanceof String||value instanceof Boolean))return false;
        if(stored instanceof String text&&text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65535)return false;
        dynamicProperties.put(identifier,stored);return true;
    }
    public synchronized void clearDynamicProperties(){dynamicProperties.clear();}
    public Object playerDynamicProperty(java.util.UUID playerId,String identifier){
        Map<String,Object> values=playerDynamicProperties.get(playerId);return values==null?null:values.get(identifier);
    }
    public Set<String> playerDynamicPropertyIds(java.util.UUID playerId){
        Map<String,Object> values=playerDynamicProperties.get(playerId);return values==null?Set.of():Set.copyOf(values.keySet());
    }
    public boolean setPlayerDynamicProperty(java.util.UUID playerId,String identifier,Object value){
        if(playerId==null||!validDynamicPropertyIdentifier(identifier))return false;
        if(value==null){
            Map<String,Object> existing=playerDynamicProperties.get(playerId);if(existing==null)return true;
            existing.remove(identifier);if(existing.isEmpty())playerDynamicProperties.remove(playerId,existing);return true;
        }
        Map<String,Object> values=playerDynamicProperties.computeIfAbsent(playerId,key->new ConcurrentHashMap<>());
        return setScopedDynamicProperty(values,identifier,value);
    }
    public void clearPlayerDynamicProperties(java.util.UUID playerId){playerDynamicProperties.remove(playerId);}
    public Object entityDynamicProperty(java.util.UUID entityId,String identifier){
        Map<String,Object> values=entityDynamicProperties.get(entityId);return values==null?null:values.get(identifier);
    }
    public Set<String> entityDynamicPropertyIds(java.util.UUID entityId){
        Map<String,Object> values=entityDynamicProperties.get(entityId);return values==null?Set.of():Set.copyOf(values.keySet());
    }
    public boolean setEntityDynamicProperty(java.util.UUID entityId,String identifier,Object value){
        if(entityId==null||!validDynamicPropertyIdentifier(identifier))return false;
        if(value==null){
            Map<String,Object> existing=entityDynamicProperties.get(entityId);if(existing==null)return true;
            existing.remove(identifier);if(existing.isEmpty())entityDynamicProperties.remove(entityId,existing);return true;
        }
        Map<String,Object> values=entityDynamicProperties.computeIfAbsent(entityId,key->new ConcurrentHashMap<>());
        return setScopedDynamicProperty(values,identifier,value);
    }
    public void clearEntityDynamicProperties(java.util.UUID entityId){entityDynamicProperties.remove(entityId);}

    private static boolean validDynamicPropertyIdentifier(String identifier){
        return identifier!=null&&!identifier.isBlank()&&identifier.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=65535;
    }
    private static boolean setScopedDynamicProperty(Map<String,Object> values,String identifier,Object value){
        if(value==null){values.remove(identifier);return true;}
        Object stored=value;
        if(value instanceof Number number){double v=number.doubleValue();if(!Double.isFinite(v))return false;stored=v;}
        else if(value instanceof Map<?,?> map){
            if(map.size()!=3||!(map.get("x") instanceof Number)||!(map.get("y") instanceof Number)||!(map.get("z") instanceof Number))return false;
            double x=((Number)map.get("x")).doubleValue(),y=((Number)map.get("y")).doubleValue(),z=((Number)map.get("z")).doubleValue();
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))return false;stored=Map.of("x",x,"y",y,"z",z);
        }else if(!(value instanceof String||value instanceof Boolean))return false;
        if(stored instanceof String text&&text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65535)return false;
        if(!values.containsKey(identifier)&&values.size()>=10000)return false;
        values.put(identifier,stored);return true;
    }
    public WorldClockData worldClockState(String name){return worldClockStates.get(name);}
    public Map<String,WorldClockData> worldClockStates(){return Map.copyOf(worldClockStates);}
    public synchronized void retainWorldClockStates(Set<String> names){worldClockStates.keySet().retainAll(names);}
    public synchronized boolean setWorldClockState(String name,long time,boolean paused){
        if(name==null||!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||time<0||time>Integer.MAX_VALUE)return false;
        if(!worldClockStates.containsKey(name)&&worldClockStates.size()>=256)return false;
        worldClockStates.put(name,new WorldClockData(time,paused));return true;
    }
    public synchronized boolean addScoreboardObjective(String id,String displayName){
        if(id==null||id.isBlank()||id.length()>16||scoreboardObjectives.size()>=1000||scoreboardObjectives.containsKey(id))return false;
        scoreboardObjectives.put(id,new ScoreboardObjectiveData(id,displayName==null?id:displayName,Map.of()));return true;
    }
    public ScoreboardObjectiveData scoreboardObjective(String id){return scoreboardObjectives.get(id);}
    public List<ScoreboardObjectiveData> scoreboardObjectives(){return scoreboardObjectives.values().stream().sorted(Comparator.comparing(ScoreboardObjectiveData::id)).toList();}
    public synchronized boolean removeScoreboardObjective(String id){
        if(scoreboardObjectives.remove(id)==null)return false;
        scoreboardDisplaySlots.entrySet().removeIf(entry->entry.getValue().objectiveId().equals(id));return true;
    }
    public synchronized boolean registerScoreboardParticipant(String id,String displayName){
        if(id==null||id.isBlank()||id.length()>256)return false;
        if(!scoreboardParticipants.containsKey(id)&&scoreboardParticipants.size()>=100000)return false;
        scoreboardParticipants.put(id,displayName==null||displayName.isBlank()?id:displayName);return true;
    }
    public String scoreboardParticipantName(String id){return scoreboardParticipants.get(id);}
    public Set<String> scoreboardParticipantIds(){return Set.copyOf(scoreboardParticipants.keySet());}
    public Integer scoreboardScore(String objectiveId,String participantId){
        ScoreboardObjectiveData objective=scoreboardObjectives.get(objectiveId);return objective==null?null:objective.scores().get(participantId);
    }
    public synchronized boolean setScoreboardScore(String objectiveId,String participantId,int score){
        ScoreboardObjectiveData objective=scoreboardObjectives.get(objectiveId);
        if(objective==null||!scoreboardParticipants.containsKey(participantId))return false;
        Map<String,Integer> scores=new LinkedHashMap<>(objective.scores());scores.put(participantId,score);
        if(scores.size()>100000)return false;
        scoreboardObjectives.put(objectiveId,new ScoreboardObjectiveData(objective.id(),objective.displayName(),scores));return true;
    }
    public synchronized boolean removeScoreboardParticipant(String objectiveId,String participantId){
        ScoreboardObjectiveData objective=scoreboardObjectives.get(objectiveId);if(objective==null||!objective.scores().containsKey(participantId))return false;
        Map<String,Integer> scores=new LinkedHashMap<>(objective.scores());scores.remove(participantId);
        scoreboardObjectives.put(objectiveId,new ScoreboardObjectiveData(objective.id(),objective.displayName(),scores));return true;
    }
    public synchronized boolean removeScoreboardIdentity(String participantId){
        if(scoreboardParticipants.remove(participantId)==null)return false;
        for(ScoreboardObjectiveData objective:scoreboardObjectives.values())if(objective.scores().containsKey(participantId)){
            Map<String,Integer> scores=new LinkedHashMap<>(objective.scores());scores.remove(participantId);
            scoreboardObjectives.put(objective.id(),new ScoreboardObjectiveData(objective.id(),objective.displayName(),scores));
        }
        return true;
    }
    public Map<String,Integer> scoreboardScores(String objectiveId){
        ScoreboardObjectiveData objective=scoreboardObjectives.get(objectiveId);return objective==null?Map.of():objective.scores();
    }
    public String scoreboardDisplayObjective(String slot){
        ScoreboardDisplayData data=scoreboardDisplaySlots.get(slot);return data==null?null:data.objectiveId();
    }
    public String scoreboardDisplaySortOrder(String slot){
        ScoreboardDisplayData data=scoreboardDisplaySlots.get(slot);return data==null?null:data.sortOrder();
    }
    public synchronized String setScoreboardDisplayObjective(String slot,String objectiveId,String sortOrder){
        if(slot==null||!Set.of("list","sidebar","belowname").contains(slot)||!scoreboardObjectives.containsKey(objectiveId))return null;
        ScoreboardDisplayData previous=scoreboardDisplaySlots.put(slot,new ScoreboardDisplayData(objectiveId,sortOrder==null?"ascending":sortOrder));
        return previous==null?null:previous.objectiveId();
    }
    public synchronized String clearScoreboardDisplayObjective(String slot){
        ScoreboardDisplayData previous=scoreboardDisplaySlots.remove(slot);return previous==null?null:previous.objectiveId();
    }
    public void markChunkLoaded(int x,int z){loadedChunks.add(key(x,z));}
    @Override public Collection<GameplayRuntime.EntityState> persistedEntities(){return List.copyOf(persistedEntities.values());}
    @Override public void entityChanged(GameplayRuntime.EntityState entity){if(entity!=null&&entity.alive())persistedEntities.put(entity.id(),entity);}
    @Override public void entityRemoved(java.util.UUID id){if(id!=null)persistedEntities.remove(id);}
    public synchronized List<org.powertodium.server.entity.EntityRuntime.PersistedEntity> persistedBehaviorEntities(){return List.copyOf(persistedBehaviorEntities);}
    public void setBehaviorEntitySnapshotSupplier(java.util.function.Supplier<List<org.powertodium.server.entity.EntityRuntime.PersistedEntity>> supplier){behaviorEntitySnapshotSupplier=supplier==null?List::of:supplier;}
    public static int blockContainerSize(String typeId){return switch(typeId){case "minecraft:chest","minecraft:trapped_chest","minecraft:barrel"->27;case "minecraft:hopper"->5;case "minecraft:dispenser","minecraft:dropper"->9;case "minecraft:furnace","minecraft:blast_furnace","minecraft:smoker"->3;case "minecraft:brewing_stand"->5;default->0;};}
    public List<GameplayRuntime.ItemStack> blockInventory(GameplayRuntime.BlockPosition pos){int size=blockContainerSize(block(pos).identifier());if(size==0)return List.of();List<GameplayRuntime.ItemStack> slots=blockInventories.getOrDefault(pos,List.of());List<GameplayRuntime.ItemStack> result=new ArrayList<>(Collections.nCopies(size,null));for(int i=0;i<Math.min(size,slots.size());i++)result.set(i,slots.get(i));return Collections.unmodifiableList(result);}
    public synchronized boolean setBlockInventorySlot(GameplayRuntime.BlockPosition pos,int slot,GameplayRuntime.ItemStack item){int size=blockContainerSize(block(pos).identifier());if(size==0||slot<0||slot>=size)return false;List<GameplayRuntime.ItemStack> slots=new ArrayList<>(blockInventories.getOrDefault(pos,new ArrayList<>(Collections.nCopies(size,null))));while(slots.size()<size)slots.add(null);slots.set(slot,item);if(slots.stream().allMatch(Objects::isNull))blockInventories.remove(pos);else blockInventories.put(pos,slots);return true;}
    public Set<Long> loadedChunkKeys(){return Set.copyOf(loadedChunks);}
    public void setBlockUpdateSink(java.util.function.BiConsumer<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> sink){this.blockUpdateSink=sink==null?(p,s)->{}:sink;}
    public void setEntityPacketSink(java.util.function.Consumer<org.cloudburstmc.protocol.bedrock.packet.BedrockPacket> sink){this.entityPacketSink=sink==null?packet->{}:sink;}
    public void setInventoryUpdateSink(InventoryUpdateSink sink){this.inventoryUpdateSink=sink==null?(id,items,netIds)->{}:sink;}
    public void setPositionUpdateSink(java.util.function.BiConsumer<java.util.UUID,GameplayRuntime.Position> sink){this.positionUpdateSink=sink==null?(id,pos)->{}:sink;}
    public void setHeldItemUpdateSink(HeldItemUpdateSink sink){this.heldItemUpdateSink=sink==null?(id,slot,item,netId)->{}:sink;}
    @Override public void broadcastHeldItem(java.util.UUID player,int slot,GameplayRuntime.ItemStack item,int netId){heldItemUpdateSink.accept(player,slot,item,netId);}
    @Override public void broadcastPosition(java.util.UUID player,GameplayRuntime.Position position){positionUpdateSink.accept(player,position);}
    @Override public void broadcastInventory(java.util.UUID player,java.util.List<GameplayRuntime.ItemStack> contents){inventoryUpdateSink.accept(player,contents,new int[contents.size()]);}
    @Override public void broadcastInventory(java.util.UUID player,java.util.List<GameplayRuntime.ItemStack> contents,int[] netIds){inventoryUpdateSink.accept(player,contents,netIds);}
    public void broadcastEntityPacket(org.cloudburstmc.protocol.bedrock.packet.BedrockPacket packet){entityPacketSink.accept(packet);}
    @Override public void broadcastBlock(GameplayRuntime.BlockPosition position,GameplayRuntime.BlockState state){blockUpdateSink.accept(position,state);}
    public boolean isChunkLoaded(int x,int z){return loadedChunks.contains(key(x,z));}
    public boolean isInsideBuildHeight(int y){return switch(dimensionType){case OVERWORLD->y>=-64&&y<=319;case NETHER->y>=0&&y<=127;case END->y>=0&&y<=255;};}
    public void registerCustomBlock(String identifier,boolean solid){customBlockSolidity.put(Objects.requireNonNull(identifier),solid);}
    public boolean isSolid(GameplayRuntime.BlockPosition p){
        String identifier=block(p).identifier();
        if(identifier.equals("minecraft:air"))return false;
        return customBlockSolidity.getOrDefault(identifier,true);
    }

    /** Explicit edits override deterministic terrain; unmodified terrain is generated lazily. */
    public GameplayRuntime.BlockState block(GameplayRuntime.BlockPosition p){
        GameplayRuntime.BlockState stored=blocks.get(p);if(stored!=null)return stored;
        if(!isInsideBuildHeight(p.y()))return AIR;
        int surface=surfaceHeight(p.x(),p.z());
        if(dimensionType==DimensionType.NETHER){
            if(p.y()==0||p.y()==127)return BEDROCK;
            if(p.y()>surface)return AIR;
            if(isCave(p.x(),p.y(),p.z(),surface))return AIR;
            return new GameplayRuntime.BlockState("minecraft:netherrack",0);
        }
        if(dimensionType==DimensionType.END){
            if(p.y()==0)return BEDROCK;
            if(p.y()>surface)return AIR;
            return new GameplayRuntime.BlockState("minecraft:end_stone",0);
        }
        if(p.y()==-64)return BEDROCK;
        if(p.y()>surface)return AIR;
        if(p.y()==surface)return GRASS;
        if(p.y()>=surface-3)return DIRT;
        if(isCave(p.x(),p.y(),p.z(),surface))return AIR;
        return STONE;
    }
    public int surfaceHeight(int x,int z){
        long key=((long)x<<32)|(z&0xffffffffL);
        return surfaceHeightCache.computeIfAbsent(key,ignored->{
            double broad=valueNoise(x/112.0,z/112.0,seed)*9.0;
            double detail=valueNoise(x/31.0,z/31.0,seed^0x9E3779B97F4A7C15L)*3.0;
            double ridge=Math.abs(valueNoise(x/57.0,z/57.0,seed^0xD1B54A32D192ED03L));
            return switch(dimensionType){
                case OVERWORLD->Math.max(48,Math.min(92,64+(int)Math.round(broad+detail+(ridge-0.5)*4.0)));
                case NETHER->Math.max(48,Math.min(88,64+(int)Math.round(broad*0.45+detail)));
                case END->{double distance=Math.sqrt((double)x*x+(double)z*z);if(distance<96)yield 60+(int)Math.round(broad*0.4);double island=valueNoise(x/37.0,z/37.0,seed^0xA0761D6478BD642FL);yield distance<150&&island>0.48?48+(int)Math.round(island*12):-100;}
            };
        });
    }
    private boolean isCave(int x,int y,int z,int surface){
        if(y>surface-5||y<-56)return false;
        long s=seed^((long)x*0x9E3779B97F4A7C15L)^((long)y*0xC2B2AE3D27D4EB4FL)^((long)z*0x165667B19E3779F9L);
        return (mix(s)&0xffff)<900;
    }
    private static double valueNoise(double x,double z,long seed){
        int x0=(int)Math.floor(x),z0=(int)Math.floor(z);double fx=x-x0,fz=z-z0;
        fx=fx*fx*(3-2*fx);fz=fz*fz*(3-2*fz);
        double a=noiseValue(x0,z0,seed),b=noiseValue(x0+1,z0,seed);
        double c=noiseValue(x0,z0+1,seed),d=noiseValue(x0+1,z0+1,seed);
        return lerp(lerp(a,b,fx),lerp(c,d,fx),fz);
    }
    private static double noiseValue(int x,int z,long seed){
        long h=mix(seed^((long)x*0x9E3779B97F4A7C15L)^((long)z*0xC2B2AE3D27D4EB4FL));
        return ((h>>>11)*0x1.0p-52)-1.0;
    }
    private static long mix(long z){z=(z^(z>>>30))*0xBF58476D1CE4E5B9L;z=(z^(z>>>27))*0x94D049BB133111EBL;return z^(z>>>31);}
    private static double lerp(double a,double b,double t){return a+(b-a)*t;}
    public int skyLightAt(int x,int y,int z){if(!isInsideBuildHeight(y))return 0;return lightData(Math.floorDiv(x,16),Math.floorDiv(z,16)).skyLight(x,y,z);}
    public int blockLightAt(int x,int y,int z){if(!isInsideBuildHeight(y))return 0;return lightData(Math.floorDiv(x,16),Math.floorDiv(z,16)).blockLight(x,y,z);}
    public ChunkLightEngine.LightData lightData(int chunkX,int chunkZ){return lightCache.computeIfAbsent(key(chunkX,chunkZ),ignored->lightEngine.compute(this,chunkX,chunkZ));}
    public void invalidateLighting(){lightCache.clear();}
    public void setBlock(GameplayRuntime.BlockPosition p,GameplayRuntime.BlockState state){
        Objects.requireNonNull(p);Objects.requireNonNull(state);
        if(!isInsideBuildHeight(p.y()))throw new IllegalArgumentException("Block position outside build height");
        blocks.put(p,state);
        loadedChunks.add(key(Math.floorDiv(p.x(),16),Math.floorDiv(p.z(),16)));lightCache.clear();
    }
    @Override public synchronized int explodeBlocks(GameplayRuntime.BlockPosition center,double power,boolean breaksBlocks){
        if(!breaksBlocks)return 0;
        int radius=(int)Math.ceil(power*2.0),affected=0;double maxRadius=power*2.0;
        for(int x=center.x()-radius;x<=center.x()+radius;x++)for(int y=Math.max(-64,center.y()-radius);y<=Math.min(320,center.y()+radius);y++)for(int z=center.z()-radius;z<=center.z()+radius;z++){
            double dx=x+0.5-center.x(),dy=y+0.5-center.y(),dz=z+0.5-center.z(),distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(distance>maxRadius)continue;
            GameplayRuntime.BlockPosition pos=new GameplayRuntime.BlockPosition(x,y,z);GameplayRuntime.BlockState state=block(pos);
            if(state.identifier().equals("minecraft:air"))continue;
            double energy=power*(1.0-distance/maxRadius);
            double resistance=switch(state.identifier()){
                case "minecraft:bedrock","minecraft:obsidian","minecraft:crying_obsidian","minecraft:reinforced_deepslate","minecraft:barrier"->Double.POSITIVE_INFINITY;
                case "minecraft:water","minecraft:lava"->100.0;
                case "minecraft:stone","minecraft:deepslate","minecraft:iron_block","minecraft:gold_block","minecraft:diamond_block"->6.0;
                case "minecraft:dirt","minecraft:grass_block","minecraft:sand","minecraft:gravel","minecraft:glass"->0.5;
                default->1.5;
            };
            if(energy<=resistance)continue;
            setBlock(pos,AIR);blockUpdateSink.accept(pos,AIR);affected++;
        }
        return affected;
    }
    public boolean canMove(GameplayRuntime.Position from,GameplayRuntime.Position to){
        int x=(int)Math.floor(to.x()),y=(int)Math.floor(to.y()),z=(int)Math.floor(to.z());
        return !isSolid(new GameplayRuntime.BlockPosition(x,y,z))&&!isSolid(new GameplayRuntime.BlockPosition(x,y+1,z));
    }
    public synchronized void save()throws IOException{
        Set<Long> chunks=new TreeSet<>(loadedChunks);
        for(GameplayRuntime.BlockPosition p:blocks.keySet())chunks.add(key(Math.floorDiv(p.x(),16),Math.floorDiv(p.z(),16)));
        Files.createDirectories(chunkDirectory);
        Set<String> keep=new HashSet<>();
        for(long packed:chunks){
            int cx=(int)(packed>>32),cz=(int)packed;String name=chunkName(cx,cz);keep.add(name);
            writeChunk(cx,cz,chunkDirectory.resolve(name));
        }
        try(var files=Files.list(chunkDirectory)){
            for(Path path:files.filter(p->p.getFileName().toString().endsWith(".ptc")).toList())
                if(!keep.contains(path.getFileName().toString()))Files.deleteIfExists(path);
        }
        Path parent=file.toAbsolutePath().getParent();if(parent!=null)Files.createDirectories(parent);
        Path temp=file.resolveSibling(file.getFileName()+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
            out.writeInt(MAGIC_V11);out.writeLong(seed);out.writeInt(chunks.size());
            for(long packed:chunks){out.writeInt((int)(packed>>32));out.writeInt((int)packed);}
            List<String> propertyIds=dynamicProperties.keySet().stream().sorted().toList();
            out.writeInt(propertyIds.size());
            for(String id:propertyIds){
                out.writeUTF(id);Object value=dynamicProperties.get(id);
                if(value instanceof String text){out.writeByte(1);out.writeUTF(text);}
                else if(value instanceof Number number){out.writeByte(2);out.writeDouble(number.doubleValue());}
                else if(value instanceof Boolean bool){out.writeByte(3);out.writeBoolean(bool);}
                else if(value instanceof Map<?,?> vector&&vector.size()==3){out.writeByte(4);out.writeDouble(((Number)vector.get("x")).doubleValue());out.writeDouble(((Number)vector.get("y")).doubleValue());out.writeDouble(((Number)vector.get("z")).doubleValue());}
                else throw new IOException("Unsupported world dynamic property type for "+id);
            }
            List<String> clockNames=worldClockStates.keySet().stream().sorted().toList();
            out.writeInt(clockNames.size());
            for(String name:clockNames){WorldClockData clock=worldClockStates.get(name);out.writeUTF(name);out.writeLong(clock.time());out.writeBoolean(clock.paused());}
            out.writeInt(playerDynamicProperties.size());
            List<java.util.UUID> playerIds=playerDynamicProperties.keySet().stream().sorted(Comparator.comparing(java.util.UUID::toString)).toList();
            for(java.util.UUID playerId:playerIds){
                out.writeUTF(playerId.toString());Map<String,Object> values=playerDynamicProperties.get(playerId);
                List<String> ids=values.keySet().stream().sorted().toList();out.writeInt(ids.size());
                for(String id:ids){out.writeUTF(id);writeDynamicPropertyValue(out,values.get(id));}
            }
            List<String> objectiveIds=scoreboardObjectives.keySet().stream().sorted().toList();out.writeInt(objectiveIds.size());
            for(String objectiveId:objectiveIds){
                ScoreboardObjectiveData objective=scoreboardObjectives.get(objectiveId);out.writeUTF(objective.id());out.writeUTF(objective.displayName());
                List<String> participants=objective.scores().keySet().stream().sorted().toList();out.writeInt(participants.size());
                for(String participant:participants){out.writeUTF(participant);out.writeInt(objective.scores().get(participant));}
            }
            List<String> participantIds=scoreboardParticipants.keySet().stream().sorted().toList();out.writeInt(participantIds.size());
            for(String participantId:participantIds){out.writeUTF(participantId);out.writeUTF(scoreboardParticipants.get(participantId));}
            List<String> slots=scoreboardDisplaySlots.keySet().stream().sorted().toList();out.writeInt(slots.size());
            for(String slot:slots){ScoreboardDisplayData display=scoreboardDisplaySlots.get(slot);out.writeUTF(slot);out.writeUTF(display.objectiveId());out.writeUTF(display.sortOrder());}
            out.writeInt(entityDynamicProperties.size());
            List<java.util.UUID> entityIds=entityDynamicProperties.keySet().stream().sorted(Comparator.comparing(java.util.UUID::toString)).toList();
            for(java.util.UUID entityId:entityIds){
                out.writeUTF(entityId.toString());Map<String,Object> values=entityDynamicProperties.get(entityId);
                List<String> ids=values.keySet().stream().sorted().toList();out.writeInt(ids.size());
                for(String id:ids){out.writeUTF(id);writeDynamicPropertyValue(out,values.get(id));}
            }
            List<GameplayRuntime.EntityState> actors=persistedEntities.values().stream().filter(GameplayRuntime.EntityState::alive).sorted(Comparator.comparing(e->e.id().toString())).toList();
            out.writeInt(actors.size());
            for(GameplayRuntime.EntityState actor:actors){
                out.writeUTF(actor.id().toString());out.writeUTF(actor.identifier());
                out.writeDouble(actor.position().x());out.writeDouble(actor.position().y());out.writeDouble(actor.position().z());
                out.writeFloat(actor.position().yaw());out.writeFloat(actor.position().pitch());
                out.writeDouble(actor.health());out.writeDouble(actor.maxHealth());out.writeBoolean(actor.alive());
            }
            List<GameplayRuntime.BlockPosition> containerPositions=blockInventories.keySet().stream().sorted(Comparator.comparingInt(GameplayRuntime.BlockPosition::x).thenComparingInt(GameplayRuntime.BlockPosition::y).thenComparingInt(GameplayRuntime.BlockPosition::z)).toList();
            out.writeInt(containerPositions.size());
            for(GameplayRuntime.BlockPosition pos:containerPositions){List<GameplayRuntime.ItemStack> inventorySlots=blockInventories.get(pos);out.writeInt(pos.x());out.writeInt(pos.y());out.writeInt(pos.z());out.writeInt(inventorySlots.size());for(GameplayRuntime.ItemStack stack:inventorySlots){out.writeBoolean(stack!=null);if(stack!=null){out.writeUTF(stack.identifier());out.writeInt(stack.count());out.writeInt(stack.damage());}}}
            List<org.powertodium.server.entity.EntityRuntime.PersistedEntity> behaviorActors=behaviorEntitySnapshotSupplier.get();if(behaviorActors==null)behaviorActors=List.of();out.writeInt(behaviorActors.size());
            for(var actor:behaviorActors){out.writeUTF(actor.id().toString());out.writeUTF(actor.identifier());out.writeDouble(actor.x());out.writeDouble(actor.y());out.writeDouble(actor.z());out.writeDouble(actor.health());
                out.writeInt(actor.tags().size());for(String tag:actor.tags())out.writeUTF(tag);
                out.writeInt(actor.dynamicProperties().size());for(var entry:actor.dynamicProperties().entrySet()){out.writeUTF(entry.getKey());writeDynamicPropertyValue(out,entry.getValue());}
                out.writeInt(actor.componentOverrides().size());for(var component:actor.componentOverrides().entrySet()){out.writeUTF(component.getKey());out.writeInt(component.getValue().size());for(var property:component.getValue().entrySet()){out.writeUTF(property.getKey());if(!(property.getValue() instanceof Number number))throw new IOException("Unsupported persisted entity component override");out.writeDouble(number.doubleValue());}}
                out.writeInt(actor.effects().size());for(var effect:actor.effects()){out.writeUTF(effect.typeId());out.writeInt(effect.effectId());out.writeInt(effect.amplifier());out.writeInt(effect.durationTicks());out.writeBoolean(effect.ambient());out.writeBoolean(effect.showParticles());}
            }
        }
        moveAtomically(temp,file);
    }

    private static void writeDynamicPropertyValue(DataOutputStream out,Object value)throws IOException{
        if(value instanceof String text){out.writeByte(1);out.writeUTF(text);}
        else if(value instanceof Number number){out.writeByte(2);out.writeDouble(number.doubleValue());}
        else if(value instanceof Boolean bool){out.writeByte(3);out.writeBoolean(bool);}
        else if(value instanceof Map<?,?> vector){out.writeByte(4);out.writeDouble(((Number)vector.get("x")).doubleValue());out.writeDouble(((Number)vector.get("y")).doubleValue());out.writeDouble(((Number)vector.get("z")).doubleValue());}
        else throw new IOException("Unsupported scoped dynamic property value");
    }
    private static Object readDynamicPropertyValue(DataInputStream in)throws IOException{
        return switch(in.readUnsignedByte()){
            case 1 -> in.readUTF();
            case 2 -> {double value=in.readDouble();if(!Double.isFinite(value))throw new IOException("Non-finite dynamic property number");yield value;}
            case 3 -> in.readBoolean();
            case 4 -> {
                double x=in.readDouble(),y=in.readDouble(),z=in.readDouble();
                if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IOException("Non-finite dynamic property vector");
                yield Map.of("x",x,"y",y,"z",z);
            }
            default -> throw new IOException("Unknown scoped dynamic property type");
        };
    }
    private void writeChunk(int cx,int cz,Path target)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            List<Map.Entry<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState>> entries=blocks.entrySet().stream()
                    .filter(e->Math.floorDiv(e.getKey().x(),16)==cx&&Math.floorDiv(e.getKey().z(),16)==cz)
                    .sorted(Comparator.comparingInt((Map.Entry<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> e)->e.getKey().y())
                            .thenComparingInt(e->e.getKey().x()).thenComparingInt(e->e.getKey().z())).toList();
            out.writeInt(CHUNK_MAGIC);out.writeInt(cx);out.writeInt(cz);out.writeInt(entries.size());
            for(var entry:entries){
                var p=entry.getKey();var b=entry.getValue();
                out.writeByte(Math.floorMod(p.x(),16));out.writeInt(p.y());out.writeByte(Math.floorMod(p.z(),16));
                out.writeUTF(b.identifier());out.writeInt(b.runtimeId());
            }
        }
        byte[] payload=bytes.toByteArray();java.util.zip.CRC32 crc=new java.util.zip.CRC32();crc.update(payload);
        Path temp=target.resolveSibling(target.getFileName()+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
            out.write(payload);out.writeInt((int)crc.getValue());
        }
        moveAtomically(temp,target);
    }

    private void load()throws IOException{
        if(!Files.isRegularFile(file))return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            int magic=in.readInt();
            if(magic==MAGIC_V11||magic==MAGIC_V10||magic==MAGIC_V9||magic==MAGIC_V8||magic==MAGIC_V7||magic==MAGIC_V6||magic==MAGIC_V5||magic==MAGIC_V4||magic==MAGIC_V3){
                seed=in.readLong();int count=in.readInt();
                if(count<0||count>1_000_000)throw new IOException("Invalid chunk count in world metadata");
                for(int i=0;i<count;i++){int cx=in.readInt(),cz=in.readInt();loadedChunks.add(key(cx,cz));readChunk(cx,cz,chunkDirectory.resolve(chunkName(cx,cz)));}
                if(magic==MAGIC_V4||magic==MAGIC_V5||magic==MAGIC_V6||magic==MAGIC_V7||magic==MAGIC_V8||magic==MAGIC_V11||magic==MAGIC_V10||magic==MAGIC_V9){
                    int propertyCount=in.readInt();if(propertyCount<0||propertyCount>10000)throw new IOException("Invalid world dynamic property count");
                    for(int i=0;i<propertyCount;i++){
                        String id=in.readUTF();Object value=readDynamicPropertyValue(in);
                        if(id.isBlank()||dynamicProperties.putIfAbsent(id,value)!=null)throw new IOException("Invalid or duplicate world dynamic property "+id);
                    }
                }
                if(magic==MAGIC_V5||magic==MAGIC_V6||magic==MAGIC_V7||magic==MAGIC_V8||magic==MAGIC_V11||magic==MAGIC_V10||magic==MAGIC_V9){
                    int clockCount=in.readInt();if(clockCount<0||clockCount>256)throw new IOException("Invalid world clock count");
                    for(int i=0;i<clockCount;i++){
                        String name=in.readUTF();long time=in.readLong();boolean paused=in.readBoolean();
                        if(!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||time<0||time>Integer.MAX_VALUE||worldClockStates.putIfAbsent(name,new WorldClockData(time,paused))!=null)
                            throw new IOException("Invalid or duplicate world clock "+name);
                    }
                }
                if(magic==MAGIC_V6||magic==MAGIC_V7||magic==MAGIC_V8||magic==MAGIC_V11||magic==MAGIC_V10||magic==MAGIC_V9){
                    int playerCount=in.readInt();if(playerCount<0||playerCount>100000)throw new IOException("Invalid player dynamic property owner count");
                    for(int i=0;i<playerCount;i++){
                        java.util.UUID playerId;
                        try{playerId=java.util.UUID.fromString(in.readUTF());}catch(IllegalArgumentException invalid){throw new IOException("Invalid player UUID in dynamic property data",invalid);}
                        int propertyCount=in.readInt();if(propertyCount<0||propertyCount>10000)throw new IOException("Invalid player dynamic property count");
                        Map<String,Object> values=new ConcurrentHashMap<>();
                        for(int j=0;j<propertyCount;j++){
                            String id=in.readUTF();Object value=readDynamicPropertyValue(in);
                            if(!validDynamicPropertyIdentifier(id)||values.putIfAbsent(id,value)!=null)throw new IOException("Invalid or duplicate player dynamic property "+id);
                        }
                        if(playerDynamicProperties.putIfAbsent(playerId,values)!=null)throw new IOException("Duplicate player dynamic property owner "+playerId);
                    }
                }
                if(magic==MAGIC_V7||magic==MAGIC_V8||magic==MAGIC_V11||magic==MAGIC_V10||magic==MAGIC_V9){
                    int objectiveCount=in.readInt();if(objectiveCount<0||objectiveCount>1000)throw new IOException("Invalid scoreboard objective count");
                    for(int i=0;i<objectiveCount;i++){
                        String id=in.readUTF(),displayName=in.readUTF();int scoreCount=in.readInt();
                        if(id.isBlank()||id.length()>16||scoreCount<0||scoreCount>100000)throw new IOException("Invalid scoreboard objective data");
                        Map<String,Integer> scores=new LinkedHashMap<>();
                        for(int j=0;j<scoreCount;j++){String participant=in.readUTF();int score=in.readInt();if(participant.isBlank()||scores.putIfAbsent(participant,score)!=null)throw new IOException("Invalid or duplicate scoreboard score participant");}
                        if(scoreboardObjectives.putIfAbsent(id,new ScoreboardObjectiveData(id,displayName,scores))!=null)throw new IOException("Duplicate scoreboard objective "+id);
                    }
                    int participantCount=in.readInt();if(participantCount<0||participantCount>100000)throw new IOException("Invalid scoreboard participant count");
                    for(int i=0;i<participantCount;i++){String id=in.readUTF(),name=in.readUTF();if(id.isBlank()||scoreboardParticipants.putIfAbsent(id,name)!=null)throw new IOException("Invalid or duplicate scoreboard participant "+id);}
                    int displayCount=in.readInt();if(displayCount<0||displayCount>3)throw new IOException("Invalid scoreboard display slot count");
                    for(int i=0;i<displayCount;i++){String slot=in.readUTF(),objective=in.readUTF(),order=in.readUTF();if(!Set.of("list","sidebar","belowname").contains(slot)||!scoreboardObjectives.containsKey(objective)||scoreboardDisplaySlots.putIfAbsent(slot,new ScoreboardDisplayData(objective,order))!=null)throw new IOException("Invalid scoreboard display slot "+slot);}
                }
                if(magic==MAGIC_V8||magic==MAGIC_V11||magic==MAGIC_V10||magic==MAGIC_V9){
                    int entityCount=in.readInt();if(entityCount<0||entityCount>1000000)throw new IOException("Invalid entity dynamic property owner count");
                    for(int i=0;i<entityCount;i++){
                        java.util.UUID entityId;
                        try{entityId=java.util.UUID.fromString(in.readUTF());}catch(IllegalArgumentException invalid){throw new IOException("Invalid entity UUID in dynamic property data",invalid);}
                        int propertyCount=in.readInt();if(propertyCount<0||propertyCount>10000)throw new IOException("Invalid entity dynamic property count");
                        Map<String,Object> values=new ConcurrentHashMap<>();
                        for(int j=0;j<propertyCount;j++){String id=in.readUTF();Object value=readDynamicPropertyValue(in);if(!validDynamicPropertyIdentifier(id)||values.putIfAbsent(id,value)!=null)throw new IOException("Invalid or duplicate entity dynamic property "+id);}
                        if(entityDynamicProperties.putIfAbsent(entityId,values)!=null)throw new IOException("Duplicate entity dynamic property owner "+entityId);
                    }
                }
                if(magic==MAGIC_V9||magic==MAGIC_V11||magic==MAGIC_V10){
                    int actorCount=in.readInt();if(actorCount<0||actorCount>1000000)throw new IOException("Invalid persisted entity count");
                    for(int i=0;i<actorCount;i++){
                        java.util.UUID id;try{id=java.util.UUID.fromString(in.readUTF());}catch(IllegalArgumentException invalid){throw new IOException("Invalid persisted entity UUID",invalid);}
                        String type=in.readUTF();double x=in.readDouble(),y=in.readDouble(),z=in.readDouble();float yaw=in.readFloat(),pitch=in.readFloat();double health=in.readDouble(),maxHealth=in.readDouble();boolean alive=in.readBoolean();
                        if(type.isBlank()||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||!Float.isFinite(pitch)||!Double.isFinite(health)||!Double.isFinite(maxHealth)||maxHealth<=0||health<0||health>maxHealth||!alive)throw new IOException("Invalid persisted entity record");
                        var entity=new GameplayRuntime.EntityState(id,type,new GameplayRuntime.Position(x,y,z,yaw,pitch),health,maxHealth,true);
                        if(persistedEntities.putIfAbsent(id,entity)!=null)throw new IOException("Duplicate persisted entity UUID");
                    }
                }
                if(magic==MAGIC_V10||magic==MAGIC_V11){
                    int containerCount=in.readInt();if(containerCount<0||containerCount>1000000)throw new IOException("Invalid block container count");
                    for(int i=0;i<containerCount;i++){
                        GameplayRuntime.BlockPosition pos=new GameplayRuntime.BlockPosition(in.readInt(),in.readInt(),in.readInt());int size=in.readInt();int expected=blockContainerSize(block(pos).identifier());
                        if(size<1||size>54||expected==0||size!=expected)throw new IOException("Invalid block container record");
                        List<GameplayRuntime.ItemStack> slots=new ArrayList<>(Collections.nCopies(size,null));
                        for(int slot=0;slot<size;slot++)if(in.readBoolean()){String id=in.readUTF();int amount=in.readInt(),damage=in.readInt();try{slots.set(slot,new GameplayRuntime.ItemStack(id,amount,damage));}catch(IllegalArgumentException invalid){throw new IOException("Invalid block container item",invalid);}}
                        if(blockInventories.putIfAbsent(pos,slots)!=null)throw new IOException("Duplicate block container position");
                    }
                }
                if(magic==MAGIC_V11){
                    int actorCount=in.readInt();if(actorCount<0||actorCount>1000000)throw new IOException("Invalid behavior entity count");
                    for(int i=0;i<actorCount;i++){
                        java.util.UUID id;try{id=java.util.UUID.fromString(in.readUTF());}catch(IllegalArgumentException invalid){throw new IOException("Invalid behavior entity UUID",invalid);}
                        String identifier=in.readUTF();double x=in.readDouble(),y=in.readDouble(),z=in.readDouble(),health=in.readDouble();
                        if(identifier.isBlank()||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(health)||health<=0)throw new IOException("Invalid behavior entity snapshot");
                        int tagCount=in.readInt();if(tagCount<0||tagCount>10000)throw new IOException("Invalid entity tag count");List<String> tags=new ArrayList<>();for(int j=0;j<tagCount;j++)tags.add(in.readUTF());
                        int propertyCount=in.readInt();if(propertyCount<0||propertyCount>10000)throw new IOException("Invalid entity dynamic property count");Map<String,Object> properties=new LinkedHashMap<>();for(int j=0;j<propertyCount;j++){String key=in.readUTF();Object value=readDynamicPropertyValue(in);if(properties.putIfAbsent(key,value)!=null)throw new IOException("Duplicate entity dynamic property");}
                        int componentCount=in.readInt();if(componentCount<0||componentCount>1000)throw new IOException("Invalid entity component override count");Map<String,Map<String,Object>> components=new LinkedHashMap<>();for(int j=0;j<componentCount;j++){String component=in.readUTF();int values=in.readInt();if(values<0||values>1000)throw new IOException("Invalid entity component property count");Map<String,Object> propertiesForComponent=new LinkedHashMap<>();for(int k=0;k<values;k++){String key=in.readUTF();double value=in.readDouble();if(!Double.isFinite(value)||propertiesForComponent.putIfAbsent(key,value)!=null)throw new IOException("Invalid entity component override");}if(components.putIfAbsent(component,propertiesForComponent)!=null)throw new IOException("Duplicate entity component override");}
                        int effectCount=in.readInt();if(effectCount<0||effectCount>256)throw new IOException("Invalid entity effect count");List<org.powertodium.server.entity.EntityActor.EffectState> effects=new ArrayList<>();for(int j=0;j<effectCount;j++){String type=in.readUTF();int effectId=in.readInt(),amplifier=in.readInt(),duration=in.readInt();boolean ambient=in.readBoolean(),particles=in.readBoolean();if(type.isBlank()||effectId<0||amplifier<0||duration<1)throw new IOException("Invalid persisted entity effect");effects.add(new org.powertodium.server.entity.EntityActor.EffectState(type,effectId,amplifier,duration,ambient,particles));}
                        persistedBehaviorEntities.add(new org.powertodium.server.entity.EntityRuntime.PersistedEntity(id,identifier,x,y,z,health,tags,properties,components,effects));
                    }
                }
            }else if(magic==MAGIC_V2||magic==MAGIC_V1){
                if(magic==MAGIC_V2)seed=in.readLong();
                int count=in.readInt();if(count<0||count>5_000_000)throw new IOException("Invalid legacy block count");
                for(int i=0;i<count;i++){
                    var p=new GameplayRuntime.BlockPosition(in.readInt(),in.readInt(),in.readInt());
                    var b=new GameplayRuntime.BlockState(in.readUTF(),in.readInt());blocks.put(p,b);
                    loadedChunks.add(key(Math.floorDiv(p.x(),16),Math.floorDiv(p.z(),16)));
                }
            }else throw new IOException("Invalid PowerTodium world file");
            if(in.read()!=-1)throw new IOException("Trailing bytes in world metadata");
        }
    }

    private void readChunk(int expectedX,int expectedZ,Path path)throws IOException{
        if(!Files.isRegularFile(path))throw new IOException("Missing persisted chunk "+expectedX+","+expectedZ);
        byte[] all=Files.readAllBytes(path);if(all.length<20)throw new IOException("Truncated chunk file "+path);
        int checksum=java.nio.ByteBuffer.wrap(all,all.length-4,4).getInt();
        java.util.zip.CRC32 crc=new java.util.zip.CRC32();crc.update(all,0,all.length-4);
        if((int)crc.getValue()!=checksum)throw new IOException("Chunk checksum mismatch: "+path);
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(all,0,all.length-4))){
            if(in.readInt()!=CHUNK_MAGIC)throw new IOException("Invalid chunk file magic: "+path);
            int cx=in.readInt(),cz=in.readInt();if(cx!=expectedX||cz!=expectedZ)throw new IOException("Chunk coordinate mismatch: "+path);
            int count=in.readInt();if(count<0||count>100000)throw new IOException("Invalid block edit count: "+path);
            for(int i=0;i<count;i++){
                int x=in.readUnsignedByte(),y=in.readInt(),z=in.readUnsignedByte();
                var p=new GameplayRuntime.BlockPosition((cx<<4)+x,y,(cz<<4)+z);
                blocks.put(p,new GameplayRuntime.BlockState(in.readUTF(),in.readInt()));
            }
            if(in.read()!=-1)throw new IOException("Trailing bytes in chunk file: "+path);
        }
    }
    private static String chunkName(int x,int z){return x+"_"+z+".ptc";}
    private static void moveAtomically(Path from,Path to)throws IOException{
        try{Files.move(from,to,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException ignored){Files.move(from,to,StandardCopyOption.REPLACE_EXISTING);}
    }
    private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    @Override public void close()throws IOException{save();}
}
