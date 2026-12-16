package org.powertodium.server.net;
import org.cloudburstmc.protocol.bedrock.data.definitions.BlockDefinition;
public record RuntimeBlockDefinition(int runtimeId) implements BlockDefinition {}
