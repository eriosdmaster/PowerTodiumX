package org.powertodium.server.net;

import com.fasterxml.jackson.databind.JsonNode;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.cloudburstmc.nbt.NBTOutputStream;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.nbt.NbtUtils;
import org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType;
import org.cloudburstmc.protocol.bedrock.packet.LevelChunkPacket;
import org.cloudburstmc.protocol.common.util.VarInts;
import org.powertodium.data.BedrockRuntimeRegistries;
import org.powertodium.api.CustomBlockDefinition;
import java.util.Collection;
import org.powertodium.server.gameplay.GameplayWorld;
import org.powertodium.server.gameplay.GameplayRuntime;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Protocol-2259 flat starter-world chunk serializer based on the extracted block-state NBT. */
public final class BedrockFlatChunkGenerator {
    private static final int MIN_SECTION_Y=-4;
    private static final int SUBCHUNK_COUNT=24;
    private static final int BIOME_SECTION_COUNT=24;
    private final int airHash,stoneHash,bedrockHash,plainsBiomeId;
    private final Map<String,Integer> stateHashes;

    public BedrockFlatChunkGenerator(BedrockRuntimeRegistries registries)throws IOException{
        this(registries,java.util.List.of());
    }
    public BedrockFlatChunkGenerator(BedrockRuntimeRegistries registries,Collection<CustomBlockDefinition> customBlocks)throws IOException{
        Map<String,Integer> hashes=new LinkedHashMap<>();
        for(NbtMap state:registries.blockPalette()){
            String name=state.getString("name");
            hashes.putIfAbsent(name,hashBlockState(state));
        }
        for(CustomBlockDefinition definition:customBlocks){
            NbtMap states=NbtMap.EMPTY;
            if(!definition.states().isEmpty()){
                var builder=NbtMap.builder();
                definition.states().forEach(builder::putString);
                states=builder.build();
            }
            NbtMap state=NbtMap.builder().putString("name",definition.identifier()).putCompound("states",states)
                    .putInt("version",registries.blockPalette().get(0).getInt("version")).build();
            hashes.put(definition.identifier(),hashBlockState(state));
        }
        stateHashes=Map.copyOf(hashes);
        airHash=require(hashes,"minecraft:air");
        stoneHash=require(hashes,"minecraft:stone");
        bedrockHash=hashes.getOrDefault("minecraft:bedrock",stoneHash);
        JsonNode biomes=registries.get("biomes");
        JsonNode plains=biomes.path("minecraft:plains");
        if(plains.isNumber())plainsBiomeId=plains.asInt();
        else{
            var fields=biomes.fields();
            if(!fields.hasNext())throw new IOException("biomes.json has no numeric biome IDs");
            plainsBiomeId=fields.next().getValue().asInt();
        }
    }
    private static int require(Map<String,Integer> values,String name)throws IOException{
        Integer value=values.get(name);
        if(value==null)throw new IOException("block_palette.nbt is missing required block state "+name);
        return value;
    }
    public static int hashBlockState(NbtMap state)throws IOException{
        NbtMap source=state.getCompound("states");
        NbtMapBuilder sorted=NbtMap.builder();
        new TreeMap<String,Object>(source).forEach(sorted::put);
        NbtMap tag=NbtMap.builder().putString("name",state.getString("name"))
                .putCompound("states",sorted.build()).build();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(NBTOutputStream writer=NbtUtils.createWriterLE(bytes)){writer.writeTag(tag);}
        int hash=0x811c9dc5;
        for(byte value:bytes.toByteArray()){hash^=value&0xff;hash*=0x01000193;}
        return hash;
    }
    public LevelChunkPacket create(int chunkX,int chunkZ){return create(chunkX,chunkZ,null);}
    public LevelChunkPacket create(int chunkX,int chunkZ,GameplayWorld world){
        if(world!=null){world.markChunkLoaded(chunkX,chunkZ);world.lightData(chunkX,chunkZ);}
        ByteBuf data=Unpooled.buffer();boolean transferred=false;
        try{
            for(int section=0;section<SUBCHUNK_COUNT;section++){
                int sectionY=MIN_SECTION_Y+section;
                data.writeByte(9);data.writeByte(2);data.writeByte(sectionY);
                int[] primary=new int[4096];Arrays.fill(primary,airHash);
                for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=0;y<16;y++){
                    int worldY=(sectionY<<4)+y;
                    int hash;
                    if(world==null)hash=worldY==-64?bedrockHash:worldY==63?stoneHash:airHash;
                    else{
                        GameplayRuntime.BlockState state=world.block(new GameplayRuntime.BlockPosition((chunkX<<4)+x,worldY,(chunkZ<<4)+z));
                        hash=stateHashes.getOrDefault(state.identifier(),state.identifier().equals("minecraft:air")?airHash:stoneHash);
                    }
                    primary[index(x,z,y)]=hash;
                }
                writePaletteStorage(data,primary);
                int[] secondary=new int[4096];Arrays.fill(secondary,airHash);writePaletteStorage(data,secondary);
            }
            for(int i=0;i<BIOME_SECTION_COUNT;i++){data.writeByte(1);VarInts.writeInt(data,plainsBiomeId);}
            data.writeByte(0);data.writeByte(0);
            LevelChunkPacket packet=new LevelChunkPacket();
            packet.setChunkX(chunkX);packet.setChunkZ(chunkZ);packet.setDimension(DimensionType.from(0));
            packet.setSubChunksCount(SUBCHUNK_COUNT);packet.setCacheEnabled(false);
            packet.setClientNeedsToRequestSubChunks(false);packet.setClientBiomeUpdate(false);
            packet.setSerializedChunkData(data);transferred=true;return packet;
        }finally{if(!transferred)data.release();}
    }
    private static int index(int x,int z,int y){return (x<<8)|(z<<4)|y;}
    private static void writePaletteStorage(ByteBuf out,int[] states){
        Map<Integer,Integer> paletteIndex=new LinkedHashMap<>();int[] indices=new int[states.length];
        for(int i=0;i<states.length;i++){
            int state=states[i];Integer index=paletteIndex.get(state);
            if(index==null){index=paletteIndex.size();paletteIndex.put(state,index);}indices[i]=index;
        }
        if(paletteIndex.size()==1){out.writeByte(1);VarInts.writeInt(out,paletteIndex.keySet().iterator().next());return;}
        int bits=bitsForPalette(paletteIndex.size()),perWord=32/bits;
        int[] words=new int[(indices.length+perWord-1)/perWord];
        for(int i=0;i<indices.length;i++)words[i/perWord]|=indices[i]<<((i%perWord)*bits);
        out.writeByte((bits<<1)|1);for(int word:words)out.writeIntLE(word);
        VarInts.writeInt(out,paletteIndex.size());for(int state:paletteIndex.keySet())VarInts.writeInt(out,state);
    }
    private static int bitsForPalette(int size){
        for(int bits:new int[]{1,2,3,4,5,6,8,16})if(size<=(1<<bits))return bits;
        throw new IllegalArgumentException("Bedrock block palette exceeds 16 bits: "+size);
    }
}
