package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.BedrockPacketDefinition;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Runtime inventory of every packet registered by the selected Bedrock codec.
 *
 * This deliberately reads the codec registry instead of maintaining a second,
 * inevitably stale list of packet IDs in PowerTodiumX. Presence in this
 * catalogue means the codec can construct/serialize the packet; it does not
 * imply that gameplay semantics are implemented by the server.
 */
public final class BedrockCodecCatalog {
    private static final int MAX_PACKET_ID = 0xFFFF;

    public record Entry(int id, String packetClass, String recipient) {
    }

    private BedrockCodecCatalog() {
    }

    public static List<Entry> inspect(BedrockCodec codec) {
        Objects.requireNonNull(codec, "codec");
        List<Entry> entries = new ArrayList<>();
        for (int id = 0; id <= MAX_PACKET_ID; id++) {
            BedrockPacketDefinition<? extends BedrockPacket> definition =
                    codec.getPacketDefinition(id);
            if (definition == null) {
                continue;
            }
            BedrockPacket packet = definition.getFactory().get();
            entries.add(new Entry(id, packet.getClass().getName(),
                    definition.getRecipient().name()));
        }
        entries.sort(Comparator.comparingInt(Entry::id));
        return List.copyOf(entries);
    }

    public static long countForRecipient(List<Entry> entries, String recipient) {
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(recipient, "recipient");
        return entries.stream().filter(entry -> recipient.equals(entry.recipient())).count();
    }
}
