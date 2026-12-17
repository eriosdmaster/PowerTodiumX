package org.powertodium.server.net;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.powertodium.api.CustomItemDefinition;
import java.io.IOException;

/** Converts JSON component values into the NBT component_data payload used by Bedrock item definitions. */
public final class CustomItemNbt {
    private static final ObjectMapper JSON = new ObjectMapper();
    private CustomItemNbt() {}

    public static NbtMap componentData(CustomItemDefinition definition) {
        NbtMapBuilder components=NbtMap.builder();
        definition.components().forEach((key,raw)->putValue(components,key,raw));
        components.putCompound("minecraft:display_name",
                NbtMap.builder().putString("value",definition.displayName()).build());
        components.putInt("minecraft:max_stack_size",definition.maxStackSize());
        if(definition.maxDamage()>0){
            components.putCompound("minecraft:durability",
                    NbtMap.builder().putInt("max_durability",definition.maxDamage()).build());
        }
        return NbtMap.builder().putCompound("components",components.build()).build();
    }

    private static void putValue(NbtMapBuilder target,String key,String raw) {
        try {
            JsonNode value=JSON.readTree(raw);
            if(value==null||value.isNull())return;
            if(value.isTextual())target.putString(key,value.asText());
            else if(value.isBoolean())target.putBoolean(key,value.asBoolean());
            else if(value.isIntegralNumber()){
                if(value.canConvertToInt())target.putInt(key,value.asInt());
                else target.putLong(key,value.asLong());
            }else if(value.isFloatingPointNumber())target.putDouble(key,value.asDouble());
            else if(value.isObject())target.putCompound(key,toCompound(value));
            else target.putString(key,raw);
        }catch(IOException|RuntimeException invalidJson){
            target.putString(key,raw);
        }
    }

    private static NbtMap toCompound(JsonNode object) {
        NbtMapBuilder result=NbtMap.builder();
        object.fields().forEachRemaining(entry->putValue(result,entry.getKey(),entry.getValue().toString()));
        return result.build();
    }
}
