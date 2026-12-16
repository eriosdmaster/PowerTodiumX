package org.powertodium.server.gameplay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Shared server-side world state for gameplay validation and block transactions. */
public final class GameplayWorld implements GameplayRuntime.WorldAccess, AutoCloseable {
    private static final int MAGIC=0x50545731;
    private final Set<Long> loadedChunks=ConcurrentHashMap.newKeySet();
    private final Map<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blocks=new ConcurrentHashMap<>();
    private final Path file;
    private volatile java.util.function.BiConsumer<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blockUpdateSink=(p,s)->{};
    private volatile java.util.function.Consumer<org.cloudburstmc.protocol.bedrock.packet.BedrockPacket> entityPacketSink=packet->{};
    private final GameplayRuntime.BlockState air=new GameplayRuntime.BlockState("minecraft:air",0);
    private final GameplayRuntime.BlockState stone=new GameplayRuntime.BlockState("minecraft:stone",1);
    private final GameplayRuntime.BlockState bedrock=new GameplayRuntime.BlockState("minecraft:bedrock",2);

    public GameplayWorld(Path file)throws IOException{this.file=file;load();}
    public void markChunkLoaded(int x,int z){loadedChunks.add(key(x,z));}
    public void setBlockUpdateSink(java.util.function.BiConsumer<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> sink){this.blockUpdateSink=sink==null?(p,s)->{}:sink;}
    public void setEntityPacketSink(java.util.function.Consumer<org.cloudburstmc.protocol.bedrock.packet.BedrockPacket> sink){this.entityPacketSink=sink==null?packet->{}:sink;}
    public void broadcastEntityPacket(org.cloudburstmc.protocol.bedrock.packet.BedrockPacket packet){entityPacketSink.accept(packet);}
    @Override public void broadcastBlock(GameplayRuntime.BlockPosition position,GameplayRuntime.BlockState state){blockUpdateSink.accept(position,state);}
    public boolean isChunkLoaded(int x,int z){return loadedChunks.contains(key(x,z));}
    public boolean isInsideBuildHeight(int y){return y>=-64&&y<=319;}
    public boolean isSolid(GameplayRuntime.BlockPosition p){return !block(p).identifier().equals("minecraft:air");}
    public GameplayRuntime.BlockState block(GameplayRuntime.BlockPosition p){
        GameplayRuntime.BlockState stored=blocks.get(p);if(stored!=null)return stored;
        if(p.y()==0)return bedrock;
        if(p.y()==63)return stone;
        return air;
    }
    public void setBlock(GameplayRuntime.BlockPosition p,GameplayRuntime.BlockState state){
        blocks.put(p,state);
    }
    public boolean canMove(GameplayRuntime.Position from,GameplayRuntime.Position to){
        int x=(int)Math.floor(to.x()),y=(int)Math.floor(to.y()),z=(int)Math.floor(to.z());
        return !isSolid(new GameplayRuntime.BlockPosition(x,y,z))
                && !isSolid(new GameplayRuntime.BlockPosition(x,y+1,z));
    }
    public synchronized void save()throws IOException{
        Path parent=file.toAbsolutePath().getParent();if(parent!=null)Files.createDirectories(parent);
        Path temp=file.resolveSibling(file.getFileName()+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
            out.writeInt(MAGIC);out.writeInt(blocks.size());
            for(var entry:blocks.entrySet()){
                var p=entry.getKey();var b=entry.getValue();
                out.writeInt(p.x());out.writeInt(p.y());out.writeInt(p.z());
                out.writeUTF(b.identifier());out.writeInt(b.runtimeId());
            }
        }
        try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException ignored){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
    }
    private void load()throws IOException{
        if(!Files.isRegularFile(file))return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            if(in.readInt()!=MAGIC)throw new IOException("Invalid PowerTodium world file");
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
