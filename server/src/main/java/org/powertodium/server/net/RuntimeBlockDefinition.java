package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.data.definitions.BlockDefinition;

/** Minimal protocol definition for an already-resolved Bedrock block runtime ID. */
public final class RuntimeBlockDefinition implements BlockDefinition {
    private final int runtimeId;
    public RuntimeBlockDefinition(int runtimeId){this.runtimeId=runtimeId;}
    @Override public int getRuntimeId(){return runtimeId;}
}
