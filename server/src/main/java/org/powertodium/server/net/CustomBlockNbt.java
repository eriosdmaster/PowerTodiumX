package org.powertodium.server.net;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.powertodium.api.CustomBlockDefinition;
import java.io.IOException;

/** Converts JSON-encoded custom block state values into correctly typed Bedrock NBT values. */
public final class CustomBlockNbt {
    private static final ObjectMapper JSON = new ObjectMapper();
    private CustomBlockNbt() {}

    public static NbtMap createState(CustomBlockDefinition definition, int version) {
        NbtMapBuilder states=NbtMap.builder();
        definition.states().forEach((key,raw)->putValue(states,key,raw));
        return NbtMap.builder().putString("name",definition.identifier())
                .putCompound("states",states.build()).putInt("version",version).build();
    }

    private static void putValue(NbtMapBuilder target,String key,String raw) {
        try {
            JsonNode value=JSON.readTree(raw);
            if(value==null||value.isNull()){target.putString(key,"");return;}
            if(value.isTextual())target.putString(key,value.asText());
            else if(value.isBoolean())target.putBoolean(key,value.asBoolean());
            else if(value.isIntegralNumber()){
                if(value.canConvertToInt())target.putInt(key,value.asInt());
                else target.putLong(key,value.asLong());
            }else if(value.isFloatingPointNumber())target.putDouble(key,value.asDouble());
            else if(value.isObject())target.putCompound(key,toCompound(value));
            else target.putString(key,raw);
        } catch(IOException|RuntimeException invalidJson) {
            target.putString(key,raw);
        }
    }

    private static NbtMap toCompound(JsonNode object) {
        NbtMapBuilder result=NbtMap.builder();
        object.fields().forEachRemaining(entry->putValue(result,entry.getKey(),entry.getValue().toString()));
        return result.build();
    }
}
