package org.powertodium.server.gameplay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent authoritative overworld with deterministic seeded terrain and block edits. */
public final class GameplayWorld implements GameplayRuntime.WorldAccess, AutoCloseable {
    private static final int MAGIC_V1=0x50545731, MAGIC_V2=0x50545732;
    private static final long DEFAULT_SEED=0x5054585F574F524CL;
    private final Set<Long> loadedChunks=ConcurrentHashMap.newKeySet();
    private final Map<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blocks=new ConcurrentHashMap<>();
    private final Path file;
    private volatile long seed=DEFAULT_SEED;
    private volatile java.util.function.BiConsumer<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blockUpdateSink=(p,s)->{};
    private volatile java.util.function.Consumer<org.cloudburstmc.protocol.bedrock.packet.BedrockPacket> entityPacketSink=packet->{};
    private volatile java.util.function.BiConsumer<java.util.UUID,java.util.List<GameplayRuntime.ItemStack>> inventoryUpdateSink=(id,items)->{};
    private static final GameplayRuntime.BlockState AIR=new GameplayRuntime.BlockState("minecraft:air",0);
    private static final GameplayRuntime.BlockState BEDROCK=new GameplayRuntime.BlockState("minecraft:bedrock",0);
    private static final GameplayRuntime.BlockState STONE=new GameplayRuntime.BlockState("minecraft:stone",0);
    private static final GameplayRuntime.BlockState DIRT=new GameplayRuntime.BlockState("minecraft:dirt",0);
    private static final GameplayRuntime.BlockState GRASS=new GameplayRuntime.BlockState("minecraft:grass_block",0);

    public GameplayWorld(Path file)throws IOException{this(file,DEFAULT_SEED);}
    public GameplayWorld(Path file,long seed)throws IOException{this.file=Objects.requireNonNull(file);this.seed=seed;load();}
    public long seed(){return seed;}
    public void markChunkLoaded(int x,int z){loadedChunks.add(key(x,z));}
    public Set<Long> loadedChunkKeys(){return Set.copyOf(loadedChunks);}
    public void setBlockUpdateSink(java.util.function.BiConsumer<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> sink){this.blockUpdateSink=sink==null?(p,s)->{}:sink;}
    public void setEntityPacketSink(java.util.function.Consumer<org.cloudburstmc.protocol.bedrock.packet.BedrockPacket> sink){this.entityPacketSink=sink==null?packet->{}:sink;}
    public void setInventoryUpdateSink(java.util.function.BiConsumer<java.util.UUID,java.util.List<GameplayRuntime.ItemStack>> sink){this.inventoryUpdateSink=sink==null?(id,items)->{}:sink;}
    @Override public void broadcastInventory(java.util.UUID player,java.util.List<GameplayRuntime.ItemStack> contents){inventoryUpdateSink.accept(player,contents);}
    public void broadcastEntityPacket(org.cloudburstmc.protocol.bedrock.packet.BedrockPacket packet){entityPacketSink.accept(packet);}
    @Override public void broadcastBlock(GameplayRuntime.BlockPosition position,GameplayRuntime.BlockState state){blockUpdateSink.accept(position,state);}
    public boolean isChunkLoaded(int x,int z){return loadedChunks.contains(key(x,z));}
    public boolean isInsideBuildHeight(int y){return y>=-64&&y<=319;}
    public boolean isSolid(GameplayRuntime.BlockPosition p){return !block(p).identifier().equals("minecraft:air");}

    /** Explicit edits override deterministic terrain; unmodified terrain is generated lazily. */
    public GameplayRuntime.BlockState block(GameplayRuntime.BlockPosition p){
        GameplayRuntime.BlockState stored=blocks.get(p);if(stored!=null)return stored;
        if(!isInsideBuildHeight(p.y()))return AIR;
        int surface=surfaceHeight(p.x(),p.z());
        if(p.y()==-64)return BEDROCK;
        if(p.y()>surface)return AIR;
        if(p.y()==surface)return GRASS;
        if(p.y()>=surface-3)return DIRT;
        if(isCave(p.x(),p.y(),p.z(),surface))return AIR;
        return STONE;
    }
    public int surfaceHeight(int x,int z){
        double broad=valueNoise(x/112.0,z/112.0,seed)*9.0;
        double detail=valueNoise(x/31.0,z/31.0,seed^0x9E3779B97F4A7C15L)*3.0;
        double ridge=Math.abs(valueNoise(x/57.0,z/57.0,seed^0xD1B54A32D192ED03L));
        return Math.max(48,Math.min(92,64+(int)Math.round(broad+detail+(ridge-0.5)*4.0)));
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
    public void setBlock(GameplayRuntime.BlockPosition p,GameplayRuntime.BlockState state){
        Objects.requireNonNull(p);Objects.requireNonNull(state);
        if(!isInsideBuildHeight(p.y()))throw new IllegalArgumentException("Block position outside build height");
        blocks.put(p,state);
    }
    public boolean canMove(GameplayRuntime.Position from,GameplayRuntime.Position to){
        int x=(int)Math.floor(to.x()),y=(int)Math.floor(to.y()),z=(int)Math.floor(to.z());
        return !isSolid(new GameplayRuntime.BlockPosition(x,y,z))&&!isSolid(new GameplayRuntime.BlockPosition(x,y+1,z));
    }
    public synchronized void save()throws IOException{
        Path parent=file.toAbsolutePath().getParent();if(parent!=null)Files.createDirectories(parent);
        Path temp=file.resolveSibling(file.getFileName()+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
            out.writeInt(MAGIC_V2);out.writeLong(seed);out.writeInt(blocks.size());
            for(var entry:blocks.entrySet()){
                var p=entry.getKey();var b=entry.getValue();
                out.writeInt(p.x());out.writeInt(p.y());out.writeInt(p.z());out.writeUTF(b.identifier());out.writeInt(b.runtimeId());
            }
        }
        try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException ignored){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
    }
    private void load()throws IOException{
        if(!Files.isRegularFile(file))return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            int magic=in.readInt();
            if(magic==MAGIC_V2)seed=in.readLong();else if(magic!=MAGIC_V1)throw new IOException("Invalid PowerTodium world file");
            int count=in.readInt();if(count<0||count>5_000_000)throw new IOException("Invalid block count");
            for(int i=0;i<count;i++){
                var p=new GameplayRuntime.BlockPosition(in.readInt(),in.readInt(),in.readInt());
                var b=new GameplayRuntime.BlockState(in.readUTF(),in.readInt());blocks.put(p,b);
            }
            if(in.read()!=-1)throw new IOException("Trailing bytes in world file");
        }
    }
    private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    @Override public void close()throws IOException{save();}
}
