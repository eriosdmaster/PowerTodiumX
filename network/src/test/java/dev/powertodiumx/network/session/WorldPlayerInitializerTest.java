package dev.powertodiumx.network.session;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.block.BlockPropertyRegistry;
import dev.powertodiumx.block.BlockRegistry;
import dev.powertodiumx.bedrockcodec.BedrockPacketCodec;
import dev.powertodiumx.bedrockcodec.BedrockPacketFrame;
import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.inventory.Inventory;
import dev.powertodiumx.network.ConnectionId;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.player.GameMode;
import dev.powertodiumx.player.Player;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.Chunk;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldBorder;
import dev.powertodiumx.world.WorldManager;
import dev.powertodiumx.world.WorldSettings;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.data.GameType;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetSpawnPositionPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetTimePacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldPlayerInitializerTest {
    @Test
    void createsAndSerializesWorldInitializationPackets() throws Exception {
        WorldManager worlds = new WorldManager();
        World world = new World("world", new WorldSettings(42, Dimension.OVERWORLD, true),
                new BlockPos(1, 64, 1), new WorldBorder(-100, 100, -100, 100));
        worlds.createWorld(world);
        Chunk chunk = world.loadChunk(new ChunkPos(0, 0), (pos, settings) -> new Chunk(pos));
        chunk.setBlock(new BlockPos(2, 64, 2), new Block("minecraft:stone").withState("facing", "north"));
        BlockRegistry blocks = new BlockRegistry();
        blocks.register(new Block("custom:block").withState("age", "3").withState("lit", "true")
                .withProperty("material", "rock"));
        PlayerRegistry players = new PlayerRegistry();
        UUID playerId = UUID.randomUUID();
        ClientIdentity identity = new ClientIdentity(playerId, "Alex", null,
                OperatorIdentity.generate("test").publicKey(), false, Map.of());
        Session session = new Session(ConnectionId.random(), new InetSocketAddress("127.0.0.1", 19132));
        WorldPlayerInitializer initializer = new WorldPlayerInitializer(worlds, players, blocks);

        List<BedrockPacket> packets = initializer.initialize(identity, session);

        assertEquals(3, packets.size());
        StartGamePacket start = (StartGamePacket) packets.get(0);
        assertEquals("world", start.getLevelName());
        assertEquals(42, start.getSeed());
        assertEquals(0, start.getDimensionId());
        assertEquals(GameType.SURVIVAL, start.getPlayerGameType());
        assertTrue(start.getBlockProperties().stream().anyMatch(entry -> entry.getName().equals("custom:block")));
        assertEquals(new Vector3(1, 64, 1), players.require(playerId).position());
        assertEquals(SetSpawnPositionPacket.Type.WORLD_SPAWN,
                ((SetSpawnPositionPacket) packets.get(1)).getSpawnType());
        assertEquals(0, ((SetTimePacket) packets.get(2)).getTime());

        BedrockPacketCodec codec = new BedrockPacketCodec(Bedrock_v2259.CODEC);
        for (BedrockPacket packet : packets) {
            byte[] encoded = codec.encode(packet);
            try (BedrockPacketFrame frame = codec.decode(encoded)) {
                assertEquals(packet.getClass(), frame.packet().getClass());
                if (frame.packet() instanceof StartGamePacket decoded) {
                    assertEquals("world", decoded.getLevelName());
                    assertEquals(42, decoded.getSeed());
                    assertTrue(decoded.getBlockProperties().stream().anyMatch(entry -> entry.getName().equals("custom:block")));
                }
            }
        }
    }

    @Test
    void includesDataDrivenBlockPropertiesInSerializedStartGame() throws Exception {
        WorldManager worlds = new WorldManager();
        worlds.createWorld(new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100)));
        PlayerRegistry players = new PlayerRegistry();
        BlockPropertyRegistry properties = new BlockPropertyRegistry(Map.of(
                "minecraft:custom_block", Map.of("rotation", 2, "enabled", true),
                "minecraft:other", Map.of("label", "base")));
        WorldPlayerInitializer initializer = new WorldPlayerInitializer(worlds, players, new BlockRegistry(), properties);
        ClientIdentity identity = new ClientIdentity(UUID.randomUUID(), "Alex", null,
                OperatorIdentity.generate("test").publicKey(), false, Map.of());
        Session session = new Session(ConnectionId.random(), new InetSocketAddress("127.0.0.1", 19132));

        StartGamePacket start = (StartGamePacket) initializer.initialize(identity, session).get(0);

        assertEquals(2, start.getBlockProperties().size());
        BlockPropertyData custom = start.getBlockProperties().stream()
                .filter(entry -> entry.getName().equals("minecraft:custom_block")).findFirst().orElseThrow();
        assertEquals(2, custom.getProperties().get("rotation"));
        assertEquals((byte) 1, custom.getProperties().get("enabled"));
        BlockPropertyData other = start.getBlockProperties().stream()
                .filter(entry -> entry.getName().equals("minecraft:other")).findFirst().orElseThrow();
        assertEquals("base", other.getProperties().get("label"));

        BedrockPacketCodec codec = new BedrockPacketCodec(Bedrock_v2259.CODEC);
        try (BedrockPacketFrame frame = codec.decode(codec.encode(start))) {
            StartGamePacket decoded = (StartGamePacket) frame.packet();
            assertEquals(2, decoded.getBlockProperties().size());
            assertEquals("base", decoded.getBlockProperties().stream()
                    .filter(entry -> entry.getName().equals("minecraft:other")).findFirst().orElseThrow()
                    .getProperties().get("label"));
        }
    }

    @Test
    void usesExistingPlayerStateAndRequiresAnActiveWorld() throws Exception {
        WorldManager worlds = new WorldManager();
        PlayerRegistry players = new PlayerRegistry();
        UUID playerId = UUID.randomUUID();
        players.register(new Player(playerId, "Alex", GameMode.CREATIVE, new Vector3(7, 70, 7), new Inventory(36)));
        ClientIdentity identity = new ClientIdentity(playerId, "Alex", null,
                OperatorIdentity.generate("test").publicKey(), false, Map.of());
        Session session = new Session(ConnectionId.random(), new InetSocketAddress("127.0.0.1", 19132));
        WorldPlayerInitializer initializer = new WorldPlayerInitializer(worlds, players);
        assertThrows(IllegalStateException.class, () -> initializer.initialize(identity, session));

        World world = new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
        worlds.createWorld(world);
        StartGamePacket start = (StartGamePacket) initializer.initialize(identity, session).get(0);
        assertEquals(GameType.CREATIVE, start.getPlayerGameType());
        assertEquals(7.0f, start.getPlayerPosition().getX());
        assertEquals(70.0f, start.getPlayerPosition().getY());
        assertEquals(7.0f, start.getPlayerPosition().getZ());
    }
}
