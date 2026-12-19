package org.powertodium.server.gameplay;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Deterministic biome sampler backed by the loaded Bedrock biome registry. */
public final class BiomeRuntime {
    public record Biome(String id,double temperature,double downfall,List<String> tags){
        public Biome{tags=List.copyOf(tags);}
    }
    private final long seed;
    private final Map<String,Biome> biomes;
    private final List<Biome> all;
    public BiomeRuntime(JsonNode registry,long seed){
        this.seed=seed;Map<String,Biome> found=new TreeMap<>();
        if(registry!=null&&registry.isObject())registry.fields().forEachRemaining(entry->{
            String id=entry.getKey().contains(":")?entry.getKey():"minecraft:"+entry.getKey();
            JsonNode value=entry.getValue();JsonNode climate=value.path("minecraft:climate");
            if(climate.isMissingNode())climate=value.path("components").path("minecraft:climate");
            double temperature=finite(climate.path("temperature").asDouble(0.5),0.5),downfall=finite(climate.path("downfall").asDouble(0.5),0.5);
            List<String> tags=new ArrayList<>();JsonNode tagList=value.path("minecraft:tags").path("tags");if(tagList.isMissingNode())tagList=value.path("components").path("minecraft:tags").path("tags");
            if(tagList.isArray())tagList.forEach(tag->{if(tag.isTextual())tags.add(tag.asText());});
            found.put(id,new Biome(id,temperature,downfall,tags));
        });
        if(found.isEmpty())for(String id:List.of("minecraft:plains","minecraft:desert","minecraft:forest","minecraft:snowy_plains","minecraft:nether_wastes","minecraft:the_end"))found.put(id,new Biome(id,0.5,0.5,List.of()));
        this.biomes=Map.copyOf(found);this.all=List.copyOf(found.values());
    }
    public List<Biome> types(){return all;}
    public Biome at(String dimension,int x,int z){
        String dim=dimension==null?"minecraft:overworld":dimension;
        double temperature=0.5+noise(x,z,0x9E3779B97F4A7C15L)*0.5;
        double humidity=0.5+noise(x,z,0xC2B2AE3D27D4EB4FL)*0.5;
        if(dim.equals("minecraft:nether")||dim.equals("nether"))return choose(List.of("minecraft:nether_wastes","minecraft:crimson_forest","minecraft:warped_forest","minecraft:soul_sand_valley","minecraft:basalt_deltas"),x,z);
        if(dim.equals("minecraft:the_end")||dim.equals("the_end")||dim.equals("end"))return choose(List.of("minecraft:the_end","minecraft:end_highlands","minecraft:end_midlands","minecraft:end_barrens","minecraft:small_end_islands"),x,z);
        String wanted;
        if(temperature<0.18)wanted="minecraft:snowy_plains";
        else if(temperature>0.78&&humidity<0.34)wanted="minecraft:desert";
        else if(temperature>0.66&&humidity>0.72)wanted="minecraft:jungle";
        else if(humidity>0.62)wanted="minecraft:forest";
        else if(temperature>0.72)wanted="minecraft:savanna";
        else wanted="minecraft:plains";
        return choose(List.of(wanted,"minecraft:plains","minecraft:forest","minecraft:desert","minecraft:snowy_plains"),x,z);
    }
    private Biome choose(List<String> preferences,int x,int z){
        for(String id:preferences){Biome biome=biomes.get(id);if(biome!=null)return biome;}
        return all.get(Math.floorMod((int)(mix(seed^((long)x<<32)^z)),all.size()));
    }
    private double noise(int x,int z,long salt){
        long value=mix(seed^salt^((long)Math.floorDiv(x,64)<<32)^Math.floorDiv(z,64));
        return (value>>>11)*0x1.0p-52-1.0;
    }
    private static long mix(long value){value=(value^(value>>>30))*0xBF58476D1CE4E5B9L;value=(value^(value>>>27))*0x94D049BB133111EBL;return value^(value>>>31);}
    private static double finite(double value,double fallback){return Double.isFinite(value)?Math.max(0,Math.min(1,value)):fallback;}
}
