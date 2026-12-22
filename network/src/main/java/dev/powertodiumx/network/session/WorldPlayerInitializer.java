package dev.powertodiumx.network.session;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.block.BlockPropertyRegistry;
import dev.powertodiumx.block.BlockRegistry;
import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.inventory.Inventory;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.player.GameMode;
import dev.powertodiumx.player.Player;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.utilities.Preconditions;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.Chunk;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.Weather;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldManager;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.math.vector.Vector3i;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.protocol.bedrock.data.AuthoritativeMovementMode;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.data.ChatRestrictionLevel;
import org.cloudburstmc.protocol.bedrock.data.GamePublishSetting;
import org.cloudburstmc.protocol.bedrock.data.GameType;
import org.cloudburstmc.protocol.bedrock.data.PlayerPermission;
import org.cloudburstmc.protocol.bedrock.data.SpawnBiomeType;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetSpawnPositionPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetTimePacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
import org.cloudburstmc.protocol.common.util.OptionalBoolean;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class WorldPlayerInitializer implements PlayerInitializer {
    private static final long LUNAR_CYCLE_TICKS = 192_000L;
    private static final AtomicLong RUNTIME_IDS = new AtomicLong(1);

    private final WorldManager worlds;
    private final PlayerRegistry players;
    private final BlockRegistry blocks;
    private final BlockPropertyRegistry blockProperties;

    public WorldPlayerInitializer(WorldManager worlds, PlayerRegistry players) {
        this(worlds, players, new BlockRegistry(), BlockPropertyRegistry.loadDefault());
    }

    public WorldPlayerInitializer(WorldManager worlds, PlayerRegistry players, BlockRegistry blocks) {
        this(worlds, players, blocks, BlockPropertyRegistry.loadDefault());
    }

    public WorldPlayerInitializer(WorldManager worlds, PlayerRegistry players, BlockRegistry blocks,
                                  BlockPropertyRegistry blockProperties) {
        this.worlds = Preconditions.requireNonNull(worlds, "worlds");
        this.players = Preconditions.requireNonNull(players, "players");
        this.blocks = Preconditions.requireNonNull(blocks, "blocks");
        this.blockProperties = Preconditions.requireNonNull(blockProperties, "blockProperties");
    }

    @Override
    public synchronized List<BedrockPacket> initialize(ClientIdentity identity, Session session) {
        Preconditions.requireNonNull(identity, "identity");
        Preconditions.requireNonNull(session, "session");
        World world = worlds.getActiveWorld().orElseThrow(() ->
                new IllegalStateException("No active world is available for player initialization"));
        Player player = players.get(identity.id()).orElseGet(() -> createPlayer(identity, world));
        long uniqueEntityId = positive(identity.id().getMostSignificantBits(), 1);
        long runtimeEntityId = RUNTIME_IDS.updateAndGet(value -> value == Long.MAX_VALUE ? 1 : value + 1);

        StartGamePacket startGame = createStartGame(world, player, uniqueEntityId, runtimeEntityId);
        SetSpawnPositionPacket spawn = new SetSpawnPositionPacket();
        spawn.setSpawnType(SetSpawnPositionPacket.Type.WORLD_SPAWN);
        spawn.setBlockPosition(vector(world.getSpawn()));
        spawn.setSpawnPosition(vector(world.getSpawn()));
        spawn.setDimensionId(dimensionId(world.getSettings().dimension()));
        SetTimePacket time = new SetTimePacket();
        time.setTime(networkTime(world.getTime()));
        return List.of(startGame, spawn, time);
    }

    private Player createPlayer(ClientIdentity identity, World world) {
        BlockPos spawn = world.getSpawn();
        Player player = new Player(identity.id(), identity.name(), GameMode.SURVIVAL,
                new Vector3(spawn.x(), spawn.y(), spawn.z()), new Inventory(36));
        players.register(player);
        return player;
    }

    private StartGamePacket createStartGame(World world, Player player, long uniqueEntityId, long runtimeEntityId) {
        StartGamePacket packet = new StartGamePacket();
        packet.setUniqueEntityId(uniqueEntityId);
        packet.setRuntimeEntityId(runtimeEntityId);
        packet.setPlayerGameType(gameType(player.gameMode()));
        Vector3 position = player.position();
        packet.setPlayerPosition(Vector3f.from(position.x(), position.y(), position.z()));
        packet.setRotation(Vector2f.from(0, 0));
        packet.setSeed(world.getSettings().seed());
        packet.setDimensionId(dimensionId(world.getSettings().dimension()));
        packet.setTrustingPlayers(false);
        packet.setLevelGameType(GameType.SURVIVAL);
        packet.setDifficulty(1);
        packet.setDefaultSpawn(vector(world.getSpawn()));
        packet.setAchievementsDisabled(true);
        packet.setDayCycleStopTime(networkTime(world.getTime()));
        packet.setCurrentTick(0);
        packet.setRainLevel(world.getWeather() == Weather.CLEAR ? 0.0f : 1.0f);
        packet.setLightningLevel(world.getWeather() == Weather.THUNDER ? 1.0f : 0.0f);
        packet.setCommandsEnabled(true);
        packet.setMultiplayerGame(true);
        packet.setBroadcastingToLan(true);
        packet.setLevelId("");
        packet.setLevelName(world.getName());
        packet.setGeneratorId(1);
        packet.setXblBroadcastMode(GamePublishSetting.PUBLIC);
        packet.setPlatformBroadcastMode(GamePublishSetting.PUBLIC);
        packet.setDefaultPlayerPermission(PlayerPermission.MEMBER);
        packet.setServerChunkTickRange(4);
        packet.setBehaviorPackLocked(false);
        packet.setResourcePackLocked(false);
        packet.setFromLockedWorldTemplate(false);
        packet.setUsingMsaGamertagsOnly(false);
        packet.setFromWorldTemplate(false);
        packet.setWorldTemplateOptionLocked(false);
        packet.setVanillaVersion(BedrockProtocol2259.MINECRAFT_VERSION);
        packet.setPremiumWorldTemplateId("00000000-0000-0000-0000-000000000000");
        packet.setMultiplayerCorrelationId("");
        packet.setInventoriesServerAuthoritative(true);
        packet.setRewindHistorySize(0);
        packet.setAuthoritativeMovementMode(AuthoritativeMovementMode.SERVER);
        packet.setServerAuthoritativeBlockBreaking(true);
        packet.setServerEngine("");
        packet.setPlayerPropertyData(NbtMap.EMPTY);
        packet.setWorldTemplateId(UUID.nameUUIDFromBytes(
                ("powertodiumx-world:" + world.getName()).getBytes(StandardCharsets.UTF_8)));
        packet.setChatRestrictionLevel(ChatRestrictionLevel.NONE);
        packet.setSpawnBiomeType(SpawnBiomeType.DEFAULT);
        packet.setCustomBiomeName("");
        packet.setEducationProductionId("");
        packet.setForceExperimentalGameplay(OptionalBoolean.empty());
        packet.setServerId("");
        packet.setWorldId("");
        packet.setScenarioId("");
        packet.setOwnerId("");
        packet.setBlockNetworkIdsHashed(true);
        packet.getBlockProperties().addAll(createBlockProperties(world));
        return packet;
    }

    private List<BlockPropertyData> createBlockProperties(World world) {
        Map<String, NbtMap> registered = new TreeMap<>();
        blockProperties.entries().forEach((id, properties) -> {
            if (!properties.isEmpty()) {
                registered.put(id, nbtProperties(properties));
            }
        });
        for (String id : blocks.ids()) {
            Block block = blocks.require(id);
            if (!block.properties().isEmpty()) {
                registered.put(id, nbtProperties(block.properties()));
            }
        }
        for (ChunkPos position : world.getLoadedChunks()) {
            Chunk chunk = world.getChunk(position).orElseThrow();
            for (Block block : chunk.getBlocks().values()) {
                if (!block.properties().isEmpty()) {
                    registered.putIfAbsent(block.id(), nbtProperties(block.properties()));
                }
            }
        }
        return registered.entrySet().stream()
                .map(entry -> new BlockPropertyData(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static NbtMap nbtProperties(Map<String, ?> properties) {
        NbtMapBuilder builder = NbtMap.builder();
        properties.forEach((key, value) -> builder.put(key, nbtValue(value)));
        return builder.build();
    }

    private static Object nbtValue(Object value) {
        if (value instanceof String string) {
            Object parsed = stateValue(string);
            return parsed instanceof String ? parsed : nbtValue(parsed);
        }
        if (value instanceof Boolean bool) {
            return (byte) (bool ? 1 : 0);
        }
        if (value instanceof Integer || value instanceof Long || value instanceof Double) {
            return value;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return String.valueOf(value);
    }

    private static Object stateValue(String value) {
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ignored) {
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ignored) {
        }
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ignored) {
            return value;
        }
    }

    private static GameType gameType(GameMode gameMode) {
        return switch (gameMode) {
            case SURVIVAL -> GameType.SURVIVAL;
            case CREATIVE -> GameType.CREATIVE;
            case ADVENTURE -> GameType.ADVENTURE;
            case SPECTATOR -> GameType.SPECTATOR;
        };
    }

    private static int dimensionId(Dimension dimension) {
        return switch (dimension) {
            case OVERWORLD -> 0;
            case NETHER -> 1;
            case THE_END -> 2;
        };
    }

    private static Vector3i vector(BlockPos position) {
        return Vector3i.from(position.x(), position.y(), position.z());
    }

    private static int networkTime(long time) {
        return (int) Math.floorMod(time, LUNAR_CYCLE_TICKS);
    }

    private static long positive(long value, long fallback) {
        long result = value & Long.MAX_VALUE;
        return result == 0 ? fallback : result;
    }
}
