package dev.powertodiumx.javascriptapi;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.powertodiumx.behaviorpack.BehaviorPack;
import dev.powertodiumx.block.Block;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.events.EventPriority;
import dev.powertodiumx.entity.Entity;
import dev.powertodiumx.entity.EntityRegistry;
import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.forms.CustomForm;
import dev.powertodiumx.forms.CustomFormResponse;
import dev.powertodiumx.forms.Dropdown;
import dev.powertodiumx.forms.DropdownValue;
import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormElement;
import dev.powertodiumx.forms.FormManager;
import dev.powertodiumx.forms.FormResponse;
import dev.powertodiumx.forms.FormSender;
import dev.powertodiumx.forms.FormSenderProvider;
import dev.powertodiumx.forms.FormValue;
import dev.powertodiumx.forms.ModalForm;
import dev.powertodiumx.forms.ModalFormResponse;
import dev.powertodiumx.forms.SimpleForm;
import dev.powertodiumx.forms.SimpleFormResponse;
import dev.powertodiumx.forms.Slider;
import dev.powertodiumx.forms.SliderValue;
import dev.powertodiumx.forms.TextInput;
import dev.powertodiumx.forms.TextValue;
import dev.powertodiumx.forms.Toggle;
import dev.powertodiumx.forms.ToggleValue;
import dev.powertodiumx.inventory.Inventory;
import dev.powertodiumx.item.Item;
import dev.powertodiumx.item.ItemRegistry;
import dev.powertodiumx.item.ItemStack;
import dev.powertodiumx.player.GameMode;
import dev.powertodiumx.player.Player;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.AsyncTask;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.utilities.Preconditions;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldManager;
import dev.powertodiumx.world.Weather;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class JavaScriptPackManager implements JavaScriptBridge, AutoCloseable {
    private static final Gson GSON = new Gson();

    private final Path root;
    private final JavaScriptRuntime runtime;
    private final EventBus events;
    private final PlayerRegistry players;
    private final EntityRegistry entities;
    private final WorldManager worlds;
    private final ServerScheduler scheduler;
    private final ItemRegistry items = new ItemRegistry();
    private FormManager forms;
    private FormSenderProvider formSenderProvider;
    private final Map<Form, String> formCallbacks = new IdentityHashMap<>();
    private final Map<String, Pack> loaded = new LinkedHashMap<>();
    private final Map<String, List<AutoCloseable>> eventRegistrations = new HashMap<>();
    private final Map<String, List<AsyncTask>> tasks = new HashMap<>();
    private final Map<String, AsyncTask> callbackTasks = new HashMap<>();

    public JavaScriptPackManager(Path root, EventBus events, PlayerRegistry players,
                                 WorldManager worlds, ServerScheduler scheduler) {
        this(root, new JavaScriptRuntime(), events, players, worlds, scheduler, new EntityRegistry());
    }

    public JavaScriptPackManager(Path root, JavaScriptRuntime runtime, EventBus events,
                                 PlayerRegistry players, WorldManager worlds, ServerScheduler scheduler) {
        this(root, runtime, events, players, worlds, scheduler, new EntityRegistry());
    }

    public JavaScriptPackManager(Path root, JavaScriptRuntime runtime, EventBus events,
                                 PlayerRegistry players, WorldManager worlds, ServerScheduler scheduler,
                                 EntityRegistry entities) {
        this.root = Preconditions.requireNonNull(root, "root").toAbsolutePath().normalize();
        this.runtime = Preconditions.requireNonNull(runtime, "runtime");
        this.events = Preconditions.requireNonNull(events, "events");
        this.players = Preconditions.requireNonNull(players, "players");
        this.entities = Preconditions.requireNonNull(entities, "entities");
        this.worlds = Preconditions.requireNonNull(worlds, "worlds");
        this.scheduler = Preconditions.requireNonNull(scheduler, "scheduler");
        this.forms = new FormManager(this::onFormResponse);
        runtime.setBridge(this);
    }

    public JavaScriptPackManager(Path root, EventBus events, PlayerRegistry players,
                                 WorldManager worlds, ServerScheduler scheduler, EntityRegistry entities) {
        this(root, new JavaScriptRuntime(), events, players, worlds, scheduler, entities);
    }

    public synchronized void loadAll() throws IOException {
        if (!loaded.isEmpty()) {
            throw new IllegalStateException("JavaScript packs are already loaded");
        }
        Map<String, Pack> packs = discoverPacks();
        String loading = null;
        try {
            for (Pack pack : sort(packs)) {
                loading = pack.name();
                runtime.request("loadScript", Map.of("name", pack.name(), "path", pack.entry().toString()));
                loaded.put(pack.name(), pack);
                loading = null;
            }
        } catch (RuntimeException exception) {
            if (loading != null && !loaded.containsKey(loading)) {
                try {
                    runtime.request("unloadScript", Map.of("name", loading, "path", packs.get(loading).entry().toString()));
                } catch (RuntimeException cleanupFailure) {
                    exception.addSuppressed(cleanupFailure);
                } finally {
                    unregisterOwner(loading);
                }
            }
            try {
                closeLoaded();
            } catch (RuntimeException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
    }

    public synchronized void unload(String name) {
        Pack pack = loaded.get(Preconditions.requireNotBlank(name, "name"));
        if (pack == null) {
            throw new IllegalArgumentException("Unknown JavaScript pack: " + name);
        }
        List<String> dependents = loaded.values().stream()
                .filter(candidate -> candidate.dependencies().contains(pack.uuid()))
                .map(candidate -> candidate.name())
                .sorted()
                .toList();
        if (!dependents.isEmpty()) {
            throw new IllegalStateException("Cannot unload " + name + " while required by " + dependents);
        }
        try {
            runtime.request("unloadScript", Map.of("name", name, "path", pack.entry().toString()));
        } finally {
            try {
                unregisterOwner(name);
            } finally {
                loaded.remove(name);
            }
        }
    }

    public void publishEvent(String name, Map<String, Object> data) {
        events.publish(new JavaScriptEvent(name, data));
    }

    public synchronized List<String> getLoadedPacks() {
        return List.copyOf(loaded.keySet());
    }

    public ItemRegistry getItemRegistry() {
        return items;
    }

    public FormManager getFormManager() {
        return forms;
    }

    public synchronized void setFormManager(FormManager forms) {
        this.forms = Preconditions.requireNonNull(forms, "forms");
        forms.setCallback(this::onFormResponse);
    }

    public synchronized void setFormSenderProvider(FormSenderProvider formSenderProvider) {
        this.formSenderProvider = formSenderProvider;
    }

    @Override
    public synchronized void close() {
        try {
            closeLoaded();
        } finally {
            runtime.close();
        }
    }

    @Override
    public Object call(String method, Map<String, Object> arguments) {
        return switch (method) {
            case "players.list" -> Map.of("players", players.ids().stream().map(players::require).map(JavaScriptPackManager::playerData).toList());
            case "players.get" -> Collections.singletonMap("player", players.get(java.util.UUID.fromString((String) arguments.get("id")))
                    .map(JavaScriptPackManager::playerData).orElse(null));
            case "worlds.dimension" -> Collections.singletonMap("world", findDimension((String) arguments.get("dimension"))
                    .map(JavaScriptPackManager::worldData).orElse(null));
            case "world.getBlock" -> blockData(world(arguments).getBlock(position(arguments)).orElse(null));
            case "world.breakBlock" -> blockData(world(arguments).breakBlock(position(arguments)).orElse(null));
            case "world.setBlock" -> setBlock(arguments);
            case "world.getTime" -> world(arguments).getTime();
            case "world.setTime" -> setTime(arguments);
            case "world.getWeather" -> world(arguments).getWeather().name().toLowerCase(java.util.Locale.ROOT);
            case "world.setWeather" -> setWeather(arguments);
            case "world.getSpawn" -> blockPosData(world(arguments).getSpawn());
            case "world.setSpawn" -> setSpawn(arguments);
            case "entities.list" -> Map.of("entities", entities.ids().stream().map(entities::require)
                    .map(JavaScriptPackManager::entityData).toList());
            case "entities.get" -> Collections.singletonMap("entity", entities.get(java.util.UUID.fromString((String) arguments.get("id")))
                    .map(JavaScriptPackManager::entityData).orElse(null));
            case "entity.teleport" -> entityTeleport(arguments);
            case "entity.damage" -> entityDamage(arguments, false);
            case "entity.heal" -> entityDamage(arguments, true);
            case "entity.remove" -> removeEntity(arguments);
            case "entity.getProperty" -> getProperty(arguments);
            case "entity.setProperty" -> setProperty(arguments);
            case "items.get" -> Collections.singletonMap("item", items.get((String) arguments.get("id"))
                    .map(JavaScriptPackManager::itemData).orElse(null));
            case "player.teleport" -> playerTeleport(arguments);
            case "player.gameMode" -> playerGameMode(arguments);
            case "inventory.size" -> Map.of("size", player(arguments).inventory().size());
            case "inventory.getItem" -> Collections.singletonMap("item", player(arguments).inventory()
                    .getItem(((Number) arguments.get("slot")).intValue())
                    .map(JavaScriptPackManager::itemStackData).orElse(null));
            case "inventory.setItem" -> setInventoryItem(arguments);
            case "inventory.addItem" -> addInventoryItem(arguments);
            case "inventory.removeItem" -> removeInventoryItem(arguments);
            case "inventory.clear" -> clearInventory(arguments);
            case "forms.show" -> showForm(arguments);
            case "events.listen" -> listen(arguments);
            case "scheduler.schedule" -> schedule(arguments);
            case "scheduler.cancel" -> cancelTask(arguments);
            default -> throw new IllegalArgumentException("Unknown JavaScript bridge method: " + method);
        };
    }

    private Map<String, Object> setWeather(Map<String, Object> arguments) {
        String value = (String) arguments.get("weather");
        World world = world(arguments);
        world.setWeather(Weather.valueOf(value.toUpperCase(java.util.Locale.ROOT)));
        return Map.of("success", true);
    }

    private Map<String, Object> setSpawn(Map<String, Object> arguments) {
        world(arguments).setSpawn(new BlockPos(((Number) arguments.get("x")).intValue(),
                ((Number) arguments.get("y")).intValue(), ((Number) arguments.get("z")).intValue()));
        return Map.of("success", true);
    }

    private Map<String, Object> entityTeleport(Map<String, Object> arguments) {
        Entity entity = entity(arguments);
        entity.teleport(vector(arguments));
        return Map.of("success", true);
    }

    private Map<String, Object> entityDamage(Map<String, Object> arguments, boolean heal) {
        Entity entity = entity(arguments);
        double amount = ((Number) arguments.get("amount")).doubleValue();
        if (heal) entity.heal(amount);
        else entity.damage(amount);
        return Map.of("success", true);
    }

    private Map<String, Object> removeEntity(Map<String, Object> arguments) {
        java.util.UUID id = java.util.UUID.fromString((String) arguments.get("id"));
        entities.require(id);
        entities.unregister(id);
        return Map.of("success", true);
    }

    private Map<String, Object> getProperty(Map<String, Object> arguments) {
        Entity entity = entity(arguments);
        String key = (String) arguments.get("key");
        return Collections.singletonMap("value", entity.getMetadata(key)
                .map(JavaScriptPackManager::decodeProperty).orElse(null));
    }

    private Map<String, Object> setProperty(Map<String, Object> arguments) {
        Entity entity = entity(arguments);
        String key = (String) arguments.get("key");
        Object value = arguments.get("value");
        if (value == null) entity.removeMetadata(key);
        else entity.setMetadata(key, GSON.toJson(value));
        return Map.of("success", true);
    }

    private Player player(Map<String, Object> arguments) {
        return players.require(java.util.UUID.fromString((String) arguments.get("player")));
    }

    private Map<String, Object> playerTeleport(Map<String, Object> arguments) {
        Player player = player(arguments);
        players.update(player.withPosition(vector(arguments)));
        return Map.of("success", true);
    }

    private Map<String, Object> playerGameMode(Map<String, Object> arguments) {
        Player player = player(arguments);
        GameMode gameMode = GameMode.valueOf(((String) arguments.get("gameMode"))
                .toUpperCase(java.util.Locale.ROOT));
        players.update(player.withGameMode(gameMode));
        return Map.of("success", true);
    }

    private Map<String, Object> setInventoryItem(Map<String, Object> arguments) {
        player(arguments).inventory().setItem(((Number) arguments.get("slot")).intValue(),
                itemStack(arguments.get("stack")));
        return Map.of("success", true);
    }

    private Map<String, Object> addInventoryItem(Map<String, Object> arguments) {
        ItemStack leftover = player(arguments).inventory().addItem(itemStack(arguments.get("stack")))
                .orElse(null);
        return Collections.singletonMap("leftover", leftover == null ? null : itemStackData(leftover));
    }

    private Map<String, Object> removeInventoryItem(Map<String, Object> arguments) {
        return Map.of("success", player(arguments).inventory()
                .removeItem(((Number) arguments.get("slot")).intValue()));
    }

    private Map<String, Object> clearInventory(Map<String, Object> arguments) {
        player(arguments).inventory().clear();
        return Map.of("success", true);
    }

    private ItemStack itemStack(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Item stack must be an object");
        }
        Item item = items.require((String) map.get("typeId"));
        Map<String, Integer> enchantments = new HashMap<>();
        if (map.get("enchantments") instanceof Map<?, ?> values) {
            values.forEach((key, level) -> enchantments.put(String.valueOf(key), ((Number) level).intValue()));
        }
        return new ItemStack(item, intValue(map, "count", 1), intValue(map, "damage", 0), enchantments);
    }

    private static int intValue(Map<?, ?> map, String key, int fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static double doubleValue(Map<?, ?> map, String key, double fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private static String stringValue(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value instanceof String text ? text : fallback;
    }

    private static boolean booleanValue(Map<?, ?> map, String key, boolean fallback) {
        Object value = map.get(key);
        return value instanceof Boolean bool ? bool : fallback;
    }

    private Map<String, Object> cancelTask(Map<String, Object> arguments) {
        AsyncTask task = callbackTasks.remove((String) arguments.get("callback"));
        if (task == null) {
            return Map.of("cancelled", false);
        }
        task.cancel(true);
        return Map.of("cancelled", true);
    }

    private Map<String, Object> showForm(Map<String, Object> arguments) {
        Player player = player(arguments);
        if (!(arguments.get("form") instanceof Map<?, ?> definition)) {
            throw new IllegalArgumentException("Form definition must be an object");
        }
        Form form = form(definition);
        String callback = (String) arguments.get("callback");
        FormSenderProvider provider = formSenderProvider;
        FormSender sender = provider != null
                ? provider.sender(player.id().toString(), player.name())
                : new EventFormSender(player, definition);
        formCallbacks.put(form, callback);
        try {
            forms.send(sender, form);
        } catch (RuntimeException exception) {
            formCallbacks.remove(form);
            throw exception;
        }
        return Map.of("sent", true);
    }

    private Form form(Map<?, ?> definition) {
        String kind = (String) definition.get("kind");
        String title = (String) definition.get("title");
        String content = (String) definition.get("content");
        return switch (kind) {
            case "action" -> new SimpleForm(title, content, stringList(definition.get("buttons")));
            case "message" -> new ModalForm(title, content, (String) definition.get("yesText"),
                    (String) definition.get("noText"));
            case "modal" -> new CustomForm(title, formElements(definition.get("elements")));
            default -> throw new IllegalArgumentException("Unknown form kind: " + kind);
        };
    }

    private static List<FormElement> formElements(Object value) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException("Custom form elements must be a list");
        }
        List<FormElement> result = new ArrayList<>();
        for (int index = 0; index < list.size(); index++) {
            if (!(list.get(index) instanceof Map<?, ?> element)) {
                throw new IllegalArgumentException("Form element must be an object");
            }
            String name = element.get("name") == null ? "field" + index : (String) element.get("name");
            String label = (String) element.get("label");
            String type = (String) element.get("type");
            result.add(switch (type) {
                case "text" -> new TextInput(name, label, stringValue(element, "placeholder", ""),
                        stringValue(element, "defaultValue", ""));
                case "dropdown" -> new Dropdown(name, label, stringList(element.get("options")),
                        intValue(element, "defaultIndex", 0));
                case "slider" -> new Slider(name, label, doubleValue(element, "min", 0),
                        doubleValue(element, "max", 1), doubleValue(element, "step", 1),
                        doubleValue(element, "defaultValue", doubleValue(element, "min", 0)));
                case "toggle" -> new Toggle(name, label, booleanValue(element, "defaultValue", false));
                default -> throw new IllegalArgumentException("Unknown form element type: " + type);
            });
        }
        return List.copyOf(result);
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException("Expected a list of strings");
        }
        return list.stream().map(String::valueOf).toList();
    }

    private void onFormResponse(FormSender sender, Form form, FormResponse response) {
        String callback = formCallbacks.remove(form);
        if (callback == null) {
            return;
        }
        runtime.request("form.response", Map.of("callback", callback, "response", formResponse(response)));
    }

    private static Map<String, Object> formResponse(FormResponse response) {
        Map<String, Object> result = new HashMap<>();
        if (response instanceof SimpleFormResponse simple) {
            result.put("type", "action");
            result.put("selected", simple.selectedButton().isPresent() ? simple.selectedButton().orElseThrow() : null);
        } else if (response instanceof ModalFormResponse modal) {
            result.put("type", "message");
            result.put("confirmed", switch (modal.decision()) {
                case CONFIRMED -> true;
                case DENIED -> false;
                case CLOSED -> null;
            });
        } else if (response instanceof CustomFormResponse custom) {
            List<Object> values = new ArrayList<>();
            for (FormValue value : custom.values()) {
                if (value instanceof TextValue text) values.add(text.value());
                else if (value instanceof DropdownValue dropdown) values.add(dropdown.index());
                else if (value instanceof SliderValue slider) values.add(slider.value());
                else if (value instanceof ToggleValue toggle) values.add(toggle.value());
                else throw new IllegalArgumentException("Unsupported form value: " + value);
            }
            result.put("type", "modal");
            result.put("values", values);
        } else {
            throw new IllegalArgumentException("Unsupported form response: " + response);
        }
        return result;
    }

    private Entity entity(Map<String, Object> arguments) {
        return entities.require(java.util.UUID.fromString((String) arguments.get("id")));
    }

    private static Vector3 vector(Map<String, Object> arguments) {
        return new Vector3(((Number) arguments.get("x")).doubleValue(),
                ((Number) arguments.get("y")).doubleValue(), ((Number) arguments.get("z")).doubleValue());
    }

    private static Object decodeProperty(String value) {
        return GSON.fromJson(value, Object.class);
    }

    private Map<String, Pack> discoverPacks() throws IOException {
        Map<String, Pack> result = new HashMap<>();
        for (BehaviorPack behaviorPack : BehaviorPack.discover(root)) {
            JsonObject manifest = JsonParser.parseString(behaviorPack.manifestJson()).getAsJsonObject();
            JsonObject header = manifest.getAsJsonObject("header");
            String uuid = header != null && header.has("uuid") ? header.get("uuid").getAsString()
                    : behaviorPack.path().getFileName().toString();
            Path entry = scriptEntry(behaviorPack, manifest);
            if (entry == null) {
                continue;
            }
            String name = behaviorPack.path().getFileName().toString();
            if (result.containsKey(name)) {
                throw new IOException("Duplicate JavaScript pack name: " + name);
            }
            result.put(name, new Pack(name, uuid, behaviorPack, entry, dependencies(manifest)));
        }
        return result;
    }

    private Path scriptEntry(BehaviorPack pack, JsonObject manifest) throws IOException {
        JsonArray modules = manifest.has("modules") ? manifest.getAsJsonArray("modules") : new JsonArray();
        Path entry = null;
        for (var element : modules) {
            JsonObject module = element.getAsJsonObject();
            if (!"script".equals(module.has("type") ? module.get("type").getAsString() : null)) {
                continue;
            }
            if (entry != null || !module.has("entry")) {
                throw new IOException("Behavior pack must declare exactly one script entry: " + pack.path());
            }
            String value = module.get("entry").getAsString();
            Path packRoot = pack.path().toAbsolutePath().normalize();
            Path candidate = value.startsWith("scripts/") ? packRoot.resolve(value) : packRoot.resolve("scripts").resolve(value);
            candidate = candidate.normalize();
            if (!candidate.startsWith(packRoot) || !Files.isRegularFile(candidate)) {
                throw new IOException("JavaScript entry not found: " + candidate);
            }
            entry = candidate;
        }
        return entry;
    }

    private List<String> dependencies(JsonObject manifest) {
        List<String> result = new ArrayList<>();
        if (manifest.has("dependencies")) {
            for (var element : manifest.getAsJsonArray("dependencies")) {
                JsonObject dependency = element.getAsJsonObject();
                if (dependency.has("uuid")) {
                    result.add(dependency.get("uuid").getAsString());
                }
            }
        }
        return List.copyOf(result);
    }

    private List<Pack> sort(Map<String, Pack> packs) throws IOException {
        Map<String, Pack> byUuid = new HashMap<>();
        packs.values().forEach(pack -> byUuid.put(pack.uuid(), pack));
        List<Pack> result = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        for (Pack pack : packs.values().stream().sorted((a, b) -> a.name().compareTo(b.name())).toList()) {
            visit(pack, byUuid, visiting, visited, result);
        }
        return result;
    }

    private void visit(Pack pack, Map<String, Pack> byUuid, Set<String> visiting,
                       Set<String> visited, List<Pack> result) throws IOException {
        if (visited.contains(pack.name())) {
            return;
        }
        if (!visiting.add(pack.name())) {
            throw new IOException("JavaScript pack dependency cycle at: " + pack.name());
        }
        for (String uuid : pack.dependencies()) {
            Pack dependency = byUuid.get(uuid);
            if (dependency != null) {
                visit(dependency, byUuid, visiting, visited, result);
            }
        }
        visiting.remove(pack.name());
        visited.add(pack.name());
        result.add(pack);
    }

    private World world(Map<String, Object> arguments) {
        return worlds.requireWorld((String) arguments.get("world"));
    }

    private BlockPos position(Map<String, Object> arguments) {
        return new BlockPos(((Number) arguments.get("x")).intValue(),
                ((Number) arguments.get("y")).intValue(), ((Number) arguments.get("z")).intValue());
    }

    private Map<String, Object> setBlock(Map<String, Object> arguments) {
        Block block = new Block((String) arguments.get("typeId"), strings(arguments.get("states")), strings(arguments.get("properties")));
        world(arguments).setBlock(position(arguments), block);
        return Map.of("success", true);
    }

    private Map<String, Object> setTime(Map<String, Object> arguments) {
        world(arguments).setTime(((Number) arguments.get("time")).longValue());
        return Map.of("success", true);
    }

    private Map<String, Object> listen(Map<String, Object> arguments) {
        String owner = (String) arguments.get("owner");
        String eventName = (String) arguments.get("event");
        String callback = (String) arguments.get("callback");
        AutoCloseable registration = events.register(JavaScriptEvent.class, EventPriority.NORMAL, event -> {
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
        long delay = ((Number) arguments.get("delayTicks")).longValue();
        AsyncTask task = scheduler.scheduleAsync(() -> {
            try {
                runtime.request("task.run", Map.of("callback", callback));
            } catch (RuntimeException exception) {
                System.getLogger(JavaScriptPackManager.class.getName()).log(System.Logger.Level.ERROR, "JavaScript task failed", exception);
            }
        }, Duration.ofMillis(delay * 50L));
        tasks.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(task);
        callbackTasks.put(callback, task);
        return Map.of("scheduled", true);
    }

    private void unregisterOwner(String owner) {
        List<AutoCloseable> registrations = eventRegistrations.remove(owner);
        if (registrations != null) {
            registrations.forEach(registration -> {
                try {
                    registration.close();
                } catch (Exception exception) {
                    throw new IllegalStateException("Could not close JavaScript event registration", exception);
                }
            });
        }
        List<AsyncTask> ownerTasks = tasks.remove(owner);
        if (ownerTasks != null) {
            ownerTasks.forEach(task -> task.cancel(true));
            callbackTasks.values().removeIf(ownerTasks::contains);
        }
    }

    private void closeLoaded() {
        RuntimeException failure = null;
        List<Pack> reverse = new ArrayList<>(loaded.values());
        for (int index = reverse.size() - 1; index >= 0; index--) {
            Pack pack = reverse.get(index);
            try {
                runtime.request("unloadScript", Map.of("name", pack.name(), "path", pack.entry().toString()));
            } catch (RuntimeException exception) {
                if (failure == null) failure = exception;
                else failure.addSuppressed(exception);
            } finally {
                try {
                    unregisterOwner(pack.name());
                } catch (RuntimeException exception) {
                    if (failure == null) failure = exception;
                    else failure.addSuppressed(exception);
                }
                loaded.remove(pack.name());
            }
        }
        if (failure != null) throw failure;
    }

    private java.util.Optional<World> findDimension(String name) {
        Dimension dimension = switch (name.toLowerCase()) {
            case "overworld" -> Dimension.OVERWORLD;
            case "nether" -> Dimension.NETHER;
            case "the_end", "end" -> Dimension.THE_END;
            default -> null;
        };
        if (dimension == null) return java.util.Optional.empty();
        return worlds.getWorlds().stream().filter(world -> world.getSettings().dimension() == dimension).findFirst();
    }

    private static Map<String, Object> itemData(Item item) {
        return Map.of("id", item.id(), "typeId", item.id(), "maxStackSize", item.maxStackSize(),
                "maxDurability", item.maxDurability(), "components", item.components());
    }

    private static Map<String, Object> itemStackData(ItemStack stack) {
        return Map.of("typeId", stack.item().id(), "count", stack.count(), "damage", stack.damage(),
                "maxStackSize", stack.item().maxStackSize(), "maxDurability", stack.item().maxDurability(),
                "components", stack.item().components(), "enchantments", stack.enchantments());
    }

    private static Map<String, Object> playerData(Player player) {
        return Map.of("id", player.id().toString(), "name", player.name(), "typeId", "minecraft:player",
                "gameMode", player.gameMode().name().toLowerCase(java.util.Locale.ROOT),
                "location", vectorData(player.position()));
    }

    private static Map<String, Object> entityData(Entity entity) {
        return Map.of("id", entity.getId().toString(), "typeId", entity.getType().id(),
                "location", vectorData(entity.getPosition()), "health", entity.getHealth(),
                "maxHealth", entity.getMaxHealth(), "state", entity.getState().name().toLowerCase(java.util.Locale.ROOT));
    }

    private static Map<String, Object> vectorData(Vector3 vector) {
        return Map.of("x", vector.x(), "y", vector.y(), "z", vector.z());
    }

    private static Map<String, Object> blockPosData(BlockPos position) {
        return Map.of("x", position.x(), "y", position.y(), "z", position.z());
    }

    private static Map<String, Object> worldData(World world) {
        return Map.of("id", world.getName(), "dimension", world.getSettings().dimension().name());
    }

    private static Object blockData(dev.powertodiumx.block.Block block) {
        if (block == null) return null;
        return Map.of("typeId", block.id(), "states", block.states(), "properties", block.properties());
    }

    private static Map<String, String> strings(Object value) {
        Map<String, String> result = new HashMap<>();
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, item) -> result.put(String.valueOf(key), String.valueOf(item)));
        }
        return result;
    }

    private final class EventFormSender implements FormSender {
        private final Player player;
        private final Map<?, ?> definition;

        private EventFormSender(Player player, Map<?, ?> definition) {
            this.player = player;
            this.definition = definition;
        }

        @Override
        public String getName() {
            return player.name();
        }

        @Override
        public void sendForm(String formId, Form form) {
            events.publish(new JavaScriptEvent("form.send", Map.of(
                    "player", player.id().toString(), "formId", formId, "form", definition)));
        }
    }

    private record Pack(String name, String uuid, BehaviorPack behaviorPack, Path entry, List<String> dependencies) {
    }
}
