package dev.powertodiumx.network.session;

import dev.powertodiumx.network.Session;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.util.List;

@FunctionalInterface
public interface PlayerInitializer {
    List<BedrockPacket> initialize(ClientIdentity identity, Session session) throws Exception;
}
