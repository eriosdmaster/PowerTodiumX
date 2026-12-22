package dev.powertodiumx.phpruntime;

import dev.powertodiumx.command.CommandDispatcher;
import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.events.EventPriority;
import dev.powertodiumx.player.Player;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.AsyncTask;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.scoreboard.Scoreboard;
import dev.powertodiumx.scoreboard.ScoreEntry;
import dev.powertodiumx.scoreboard.ScoreboardCriteria;
import dev.powertodiumx.scoreboard.ScoreboardObjective;
import dev.powertodiumx.scoreboard.ScoreboardSortOrder;
import dev.powertodiumx.storage.KeyValueStore;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldManager;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class JavaApiBridge implements PhpJavaBridge {
    private static final System.Logger LOGGER = System.getLogger(JavaApiBridge.class.getName());

    private final CommandDispatcher commands;
    private final EventBus events;
    private final PlayerRegistry players;
    private final WorldManager worlds;
    private final KeyValueStore storage;
    private final ServerScheduler scheduler;
    private final Scoreboard scoreboard;
    private final Map<String, List<PhpCommand>> phpCommands = new ConcurrentHashMap<>();
    private final Map<String, List<AutoCloseable>> eventRegistrations = new ConcurrentHashMap<>();
    private final Map<String, List<AsyncTask>> tasks = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> scoreboardObjectives = new ConcurrentHashMap<>();
    private final Map<String, CommandSender> senders = new ConcurrentHashMap<>();
    private volatile PhpRuntime runtime;

    JavaApiBridge(CommandDispatcher commands, EventBus events, PlayerRegistry players,
                  WorldManager worlds, KeyValueStore storage, ServerScheduler scheduler) {
        this(commands, events, players, worlds, storage, scheduler, new Scoreboard());
    }

    JavaApiBridge(CommandDispatcher commands, EventBus events, PlayerRegistry players,
                  WorldManager worlds, KeyValueStore storage, ServerScheduler scheduler, Scoreboard scoreboard) {
        this.commands = commands;
        this.events = events;
        this.players = players;
        this.worlds = worlds;
        this.storage = storage;
        this.scheduler = scheduler;
        this.scoreboard = scoreboard;
    }

    void setRuntime(PhpRuntime runtime) {
        this.runtime = runtime;
    }

    void registerSender(CommandSender sender) {
        senders.put(sender.getName(), sender);
    }

    void unregisterSender(String name) {
        senders.remove(name);
    }

    void unregisterOwner(String owner) {
        List<PhpCommand> ownerCommands = phpCommands.remove(owner);
        if (ownerCommands != null) {
            for (PhpCommand command : ownerCommands) {
                commands.unregister(command.getName());
            }
        }
        List<AutoCloseable> registrations = eventRegistrations.remove(owner);
        if (registrations != null) {
            for (AutoCloseable registration : registrations) {
                try {
                    registration.close();
                } catch (Exception exception) {
                    LOGGER.log(System.Logger.Level.WARNING, "Cannot close PHP event registration", exception);
                }
            }
        }
        List<AsyncTask> ownerTasks = tasks.remove(owner);
        if (ownerTasks != null) {
            ownerTasks.forEach(task -> task.cancel(true));
        }
        Set<String> ownerObjectives = scoreboardObjectives.remove(owner);
        if (ownerObjectives != null) {
            for (String objective : ownerObjectives) {
                scoreboard.unregisterObjective(objective);
            }
        }
    }

    @Override
    public Object call(String method, Map<String, Object> arguments) {
        return switch (method) {
            case "players.list" -> Map.of("players", players.ids().stream().map(players::require).map(JavaApiBridge::playerData).toList());
            case "players.get" -> java.util.Collections.singletonMap("player", findPlayer((String) arguments.get("name"))
                    .map(JavaApiBridge::playerData).orElse(null));
            case "worlds.list" -> Map.of("worlds", worlds.getWorlds().stream().map(JavaApiBridge::worldData).toList());
            case "worlds.get" -> java.util.Collections.singletonMap("world", worlds.getWorld((String) arguments.get("name"))
                    .map(JavaApiBridge::worldData).orElse(null));
            case "storage.get" -> storageResult(arguments);
            case "storage.put" -> putStorage(arguments);
            case "storage.remove" -> Map.of("removed", storage.remove((String) arguments.get("key")));
            case "logger.log" -> log(arguments);
            case "commands.register" -> registerCommand(arguments);
            case "events.listen" -> registerEvent(arguments);
            case "scheduler.schedule" -> schedule(arguments);
            case "scoreboard.objective.register" -> registerObjective(arguments);
            case "scoreboard.objective.unregister" -> unregisterObjective(arguments);
            case "scoreboard.objectives.list" -> Map.of("objectives", scoreboard.getObjectives().stream()
                    .map(JavaApiBridge::objectiveData).toList());
            case "scoreboard.scores.set" -> setScore(arguments);
            case "scoreboard.scores.get" -> getScore(arguments);
            case "scoreboard.scores.remove" -> Map.of("removed", scoreboard.removeScore(
                    (String) arguments.get("scoreHolder"), (String) arguments.get("objective")));
            case "scoreboard.scores.clear" -> {
                scoreboard.clearScores((String) arguments.get("objective"));
                yield Map.of("cleared", true);
            }
            case "scoreboard.scores.list" -> Map.of("scores", scoreboard.getScores((String) arguments.get("objective"))
                    .stream().map(JavaApiBridge::scoreData).toList());
            case "sender.message" -> sendMessage(arguments);
            case "sender.permission" -> Map.of("allowed", sender((String) arguments.get("sender"))
                    .map(sender -> sender.hasPermission((String) arguments.get("permission"))).orElse(false));
            default -> throw new IllegalArgumentException("Unknown Java bridge method: " + method);
        };
    }

    private Map<String, Object> registerObjective(Map<String, Object> arguments) {
        String owner = (String) arguments.get("owner");
        ScoreboardObjective objective = new ScoreboardObjective(
                (String) arguments.get("name"),
                (String) arguments.get("displayName"),
                ScoreboardCriteria.valueOf(((String) arguments.get("criteria")).toUpperCase(Locale.ROOT)),
                ScoreboardSortOrder.valueOf(((String) arguments.get("sortOrder")).toUpperCase(Locale.ROOT)));
        scoreboard.registerObjective(objective);
        scoreboardObjectives.computeIfAbsent(owner, ignored -> ConcurrentHashMap.newKeySet()).add(objective.name());
        return Map.of("registered", true);
    }

    private Map<String, Object> unregisterObjective(Map<String, Object> arguments) {
        String owner = (String) arguments.get("owner");
        String name = (String) arguments.get("objective");
        Set<String> owned = scoreboardObjectives.get(owner);
        if (owned == null || !owned.contains(name)) {
            throw new IllegalArgumentException("Scoreboard objective is not owned by PHP plugin: " + owner);
        }
        boolean removed = scoreboard.unregisterObjective(name);
        owned.remove(name);
        if (owned.isEmpty()) {
            scoreboardObjectives.remove(owner, owned);
        }
        return Map.of("removed", removed);
    }

    private Map<String, Object> setScore(Map<String, Object> arguments) {
        scoreboard.setScore((String) arguments.get("scoreHolder"), (String) arguments.get("objective"),
                ((Number) arguments.get("score")).intValue());
        return Map.of("stored", true);
    }

    private Map<String, Object> getScore(Map<String, Object> arguments) {
        OptionalInt score = scoreboard.getScore((String) arguments.get("scoreHolder"), (String) arguments.get("objective"));
        return java.util.Collections.singletonMap("score", score.isPresent() ? score.getAsInt() : null);
    }

    private Map<String, Object> storageResult(Map<String, Object> arguments) {
        Optional<String> value = storage.get((String) arguments.get("key"));
        Map<String, Object> result = new HashMap<>();
        result.put("value", value.orElse(null));
        return result;
    }

    private Map<String, Object> putStorage(Map<String, Object> arguments) {
        storage.put((String) arguments.get("key"), (String) arguments.get("value"));
        return Map.of("stored", true);
    }

    private Map<String, Object> log(Map<String, Object> arguments) {
        System.Logger.Level level = switch ((String) arguments.get("level")) {
            case "ERROR" -> System.Logger.Level.ERROR;
            case "WARNING" -> System.Logger.Level.WARNING;
            default -> System.Logger.Level.INFO;
        };
        LOGGER.log(level, (String) arguments.get("message"));
        return Map.of("logged", true);
    }

    private Map<String, Object> registerCommand(Map<String, Object> arguments) {
        String owner = (String) arguments.get("owner");
        List<String> aliases = stringList(arguments.get("aliases"));
        PhpCommand command = new PhpCommand((String) arguments.get("name"), aliases,
                (String) arguments.get("permission"), runtime, (String) arguments.get("callback"));
        commands.register(command);
        phpCommands.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(command);
        return Map.of("registered", true);
    }

    private Map<String, Object> registerEvent(Map<String, Object> arguments) {
        String owner = (String) arguments.get("owner");
        String eventName = (String) arguments.get("event");
        String callback = (String) arguments.get("callback");
        AutoCloseable registration = events.register(PhpEvent.class, EventPriority.NORMAL, event -> {
            if (event.name().equals(eventName)) {
                runtime.request("event.dispatch", Map.of("event", eventName, "data", event.data()));
            }
        });
        eventRegistrations.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(registration);
        return Map.of("registered", true, "callback", callback);
    }

    private Map<String, Object> schedule(Map<String, Object> arguments) {
        String owner = (String) arguments.get("owner");
        String callback = (String) arguments.get("callback");
        long delayTicks = ((Number) arguments.get("delayTicks")).longValue();
        AsyncTask task = scheduler.scheduleAsync(() -> {
            try {
                runtime.request("task.run", Map.of("callback", callback));
            } catch (RuntimeException exception) {
                LOGGER.log(System.Logger.Level.ERROR, "PHP scheduled task failed", exception);
            }
        }, Duration.ofMillis(delayTicks * 50L));
        tasks.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(task);
        return Map.of("scheduled", true);
    }

    private Map<String, Object> sendMessage(Map<String, Object> arguments) {
        String name = (String) arguments.get("sender");
        sender(name).ifPresent(sender -> sender.sendMessage((String) arguments.get("message")));
        return Map.of("sent", true);
    }

    private Optional<CommandSender> sender(String name) {
        return Optional.ofNullable(senders.get(name));
    }

    private Optional<Player> findPlayer(String name) {
        return players.ids().stream().map(players::require)
                .filter(player -> player.name().equals(name)).findFirst();
    }

    private static List<String> stringList(Object value) {
        if (value == null) {
            return List.of();
        }
        return ((List<?>) value).stream().map(String::valueOf).toList();
    }

    private static Map<String, Object> objectiveData(ScoreboardObjective objective) {
        return Map.of(
                "name", objective.name(),
                "displayName", objective.displayName(),
                "criteria", objective.criteria().name(),
                "sortOrder", objective.sortOrder().name());
    }

    private static Map<String, Object> scoreData(ScoreEntry entry) {
        return Map.of("scoreHolder", entry.scoreHolder(), "score", entry.score());
    }

    private static Map<String, Object> playerData(Player player) {
        Map<String, Object> result = new HashMap<>();
        result.put("id", player.id().toString());
        result.put("name", player.name());
        result.put("gameMode", player.gameMode().name());
        result.put("position", positionData(player.position().x(), player.position().y(), player.position().z()));
        return result;
    }

    private static Map<String, Object> worldData(World world) {
        Map<String, Object> result = new HashMap<>();
        result.put("name", world.getName());
        result.put("time", world.getTime());
        result.put("weather", world.getWeather().name());
        BlockPos spawn = world.getSpawn();
        result.put("spawn", positionData(spawn.x(), spawn.y(), spawn.z()));
        return result;
    }

    private static Map<String, Object> positionData(double x, double y, double z) {
        return Map.of("x", x, "y", y, "z", z);
    }
}
