package org.powertodium.server.gameplay;

import java.util.ArrayDeque;

/** Deterministic 4-bit sky/block lighting simulation for a 16x384x16 chunk column. */
public final class ChunkLightEngine {
    public static final int MIN_Y=-64,HEIGHT=384,VOLUME=16*16*HEIGHT;
    public record LightData(int chunkX,int chunkZ,byte[] sky,byte[] block){
        public LightData{sky=sky.clone();block=block.clone();}
        @Override public byte[] sky(){return sky.clone();}
        @Override public byte[] block(){return block.clone();}
        public int skyLight(int x,int y,int z){return nibble(sky,index(x,y,z,chunkX,chunkZ));}
        public int blockLight(int x,int y,int z){return nibble(block,index(x,y,z,chunkX,chunkZ));}
    }

    public LightData compute(GameplayWorld world,int chunkX,int chunkZ){
        byte[] sky=new byte[VOLUME],block=new byte[VOLUME];
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            int value=15;
            for(int y=MIN_Y+HEIGHT-1;y>=MIN_Y;y--){
                GameplayRuntime.BlockState state=world.block(new GameplayRuntime.BlockPosition((chunkX<<4)+x,y,(chunkZ<<4)+z));
                int opacity=opacity(state.identifier());
                if(opacity>0)value=Math.max(0,value-opacity);
                sky[indexLocal(x,y,z)]=(byte)value;
            }
        }
        ArrayDeque<Integer> queue=new ArrayDeque<>();
        for(int i=0;i<VOLUME;i++){
            int x=i&15,z=(i>>>4)&15,y=(i>>>8)+MIN_Y;
            String id=world.block(new GameplayRuntime.BlockPosition((chunkX<<4)+x,y,(chunkZ<<4)+z)).identifier();
            int emission=emission(id);
            if(emission>0){block[i]=(byte)emission;queue.add(i);}
        }
        while(!queue.isEmpty()){
            int i=queue.removeFirst(),level=block[i]&15;if(level<=1)continue;
            int x=i&15,z=(i>>>4)&15,y=(i>>>8)+MIN_Y;
            if(x>0)propagate(world,chunkX,chunkZ,x-1,y,z,level-1,block,queue);
            if(x<15)propagate(world,chunkX,chunkZ,x+1,y,z,level-1,block,queue);
            if(z>0)propagate(world,chunkX,chunkZ,x,y,z-1,level-1,block,queue);
            if(z<15)propagate(world,chunkX,chunkZ,x,y,z+1,level-1,block,queue);
            if(y>MIN_Y)propagate(world,chunkX,chunkZ,x,y-1,z,level-1,block,queue);
            if(y<MIN_Y+HEIGHT-1)propagate(world,chunkX,chunkZ,x,y+1,z,level-1,block,queue);
        }
        return new LightData(chunkX,chunkZ,sky,block);
    }
    private static void propagate(GameplayWorld world,int cx,int cz,int x,int y,int z,int source,byte[] levels,ArrayDeque<Integer> queue){
        int index=indexLocal(x,y,z);String id=world.block(new GameplayRuntime.BlockPosition((cx<<4)+x,y,(cz<<4)+z)).identifier();
        int next=source-Math.max(1,opacity(id));if(next<=0||(levels[index]&15)>=next)return;
        levels[index]=(byte)next;queue.addLast(index);
    }
    private static int index(int x,int y,int z,int cx,int cz){return indexLocal(Math.floorMod(x,16),y,Math.floorMod(z,16));}
    private static int indexLocal(int x,int y,int z){return ((y-MIN_Y)<<8)|(z<<4)|x;}
    private static int nibble(byte[] data,int index){return data[index]&15;}
    private static int opacity(String id){
        if(id.equals("minecraft:air")||id.contains("glass")||id.contains("torch")||id.contains("flower")||id.contains("sapling")||id.contains("rail"))return 0;
        if(id.contains("leaves")||id.contains("water")||id.contains("ice"))return 1;
        return 15;
    }
    private static int emission(String id){
        if(id.contains("lava")||id.contains("glowstone")||id.contains("sea_lantern")||id.contains("shroomlight")
                ||id.contains("campfire")||id.contains("jack_o_lantern")||id.contains("beacon"))return 15;
        if(id.contains("torch")||id.contains("lantern")||id.contains("fire"))return 14;
        if(id.contains("glow_lichen")||id.contains("magma"))return 7;
        return 0;
    }
}
