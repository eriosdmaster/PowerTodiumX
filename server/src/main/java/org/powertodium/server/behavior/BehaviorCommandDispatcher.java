package org.powertodium.server.behavior;

import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayWorld;
import org.powertodium.server.entity.EntityRuntime;
import org.powertodium.server.entity.EntityWorldAccess;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/** Small authoritative command surface used by behavior-pack functions. */
public final class BehaviorCommandDispatcher implements Consumer<String> {
    private final GameplayRuntime gameplay;
    private final GameplayWorld world;
    private final Consumer<String> broadcast;
    private BehaviorPackRuntime functions;
    private final EntityRuntime entities;
    private final EntityWorldAccess entityWorld;

    public BehaviorCommandDispatcher(GameplayRuntime gameplay, GameplayWorld world, Consumer<String> broadcast) {
        this.gameplay = Objects.requireNonNull(gameplay);
        this.world = Objects.requireNonNull(world);
        this.broadcast = Objects.requireNonNull(broadcast);
        this.functions = null;
        this.entities = null;
        this.entityWorld = null;
    }

    public BehaviorCommandDispatcher(GameplayRuntime gameplay, GameplayWorld world, Consumer<String> broadcast,
                                     BehaviorPackRuntime functions) {
        this(gameplay, world, broadcast, functions, null, null);
    }

    public BehaviorCommandDispatcher(GameplayRuntime gameplay, GameplayWorld world, Consumer<String> broadcast,
                                     BehaviorPackRuntime functions, EntityRuntime entities, EntityWorldAccess entityWorld) {
        this.gameplay = Objects.requireNonNull(gameplay);
        this.world = Objects.requireNonNull(world);
        this.broadcast = Objects.requireNonNull(broadcast);
        this.functions = functions;
        this.entities = entities;
        this.entityWorld = entityWorld;
    }

    public void setFunctions(BehaviorPackRuntime functions) { this.functions = functions; }

    @Override public void accept(String raw) {
        String command = raw == null ? "" : raw.trim();
        if (command.startsWith("/")) command = command.substring(1);
        if (command.isEmpty()) return;
        String[] args = command.split("\\s+");
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "say" -> {
                require(args.length >= 2, "Usage: say <message>");
                broadcast.accept(String.join(" ", List.of(args).subList(1, args.length)));
            }
            case "me" -> {
                require(args.length >= 2, "Usage: me <action>");
                broadcast.accept("* " + String.join(" ", List.of(args).subList(1, args.length)));
            }
            case "list" -> broadcast.accept("There are " + gameplay.onlineCount() + " players online: "
                    + gameplay.onlinePlayers().stream().map(GameplayRuntime.PlayerSession::name).sorted().toList());
            case "kill" -> {
                require(args.length == 2, "Usage: kill <player|@a>");
                List<GameplayRuntime.PlayerSession> targets = args[1].equals("@a")
                        ? gameplay.onlinePlayers() : List.of(requirePlayer(args[1]));
                for (GameplayRuntime.PlayerSession target : targets)
                    gameplay.damagePlayer(target.id(), Math.max(2048, target.health() + 1), null);
            }
            case "summon" -> {
                require(args.length >= 5, "Usage: summon <entity> <x> <y> <z>");
                require(entities != null && entityWorld != null, "Entity runtime is unavailable");
                entities.spawn(args[1], Double.parseDouble(args[2]), Double.parseDouble(args[3]),
                        Double.parseDouble(args[4]), entityWorld);
            }
            case "give" -> {
                require(args.length >= 3, "Usage: give <player> <item> [count]");
                GameplayRuntime.PlayerSession player = requirePlayer(args[1]);
                String item = args[2];
                int count = args.length > 3 ? Integer.parseInt(args[3]) : 1;
                require(count > 0 && count <= 64, "Item count must be 1..64");
                require(gameplay.addItem(player.id(), new GameplayRuntime.ItemStack(item, count, 0)), "Player inventory is full");
            }
            case "setblock" -> {
                require(args.length >= 5, "Usage: setblock <x> <y> <z> <block>");
                int x = Integer.parseInt(args[1]), y = Integer.parseInt(args[2]), z = Integer.parseInt(args[3]);
                String identifier = args[4];
                GameplayRuntime.BlockPosition position=new GameplayRuntime.BlockPosition(x,y,z);
                GameplayRuntime.BlockState state=new GameplayRuntime.BlockState(identifier,0);
                world.setBlock(position,state);
                world.broadcastBlock(position,state);
            }
            case "tp", "teleport" -> {
                require(args.length >= 5, "Usage: tp <player> <x> <y> <z>");
                GameplayRuntime.PlayerSession player = requirePlayer(args[1]);
                GameplayRuntime.Position current = player.position();
                require(gameplay.teleport(player.id(), new GameplayRuntime.Position(Double.parseDouble(args[2]),
                        Double.parseDouble(args[3]), Double.parseDouble(args[4]), current.yaw(), current.pitch())), "Teleport rejected");
            }
            case "function" -> {
                require(functions != null && args.length == 2, "Usage: function <namespace:path>");
                require(functions.execute(args[1]), "Unknown behavior function: " + args[1]);
            }
            default -> throw new IllegalArgumentException("Unsupported behavior command: " + args[0]);
        }
    }
    private GameplayRuntime.PlayerSession requirePlayer(String name) {
        GameplayRuntime.PlayerSession player = gameplay.player(name);
        if (player == null) throw new IllegalArgumentException("Player is not online: " + name);
        return player;
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}