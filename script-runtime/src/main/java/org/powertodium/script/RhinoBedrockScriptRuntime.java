package org.powertodium.script;

import org.mozilla.javascript.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Sandboxed JavaScript runtime for Bedrock behavior-pack modules.
 * Implements the core @minecraft/server world/player/system surface and deterministic tick scheduling.
 * Java classes are never exposed to scripts; all host access is through explicit functions below.
 */
public final class RhinoBedrockScriptRuntime implements ScriptRuntime {
    public interface Host {
        Collection<Player> players();
        void runCommand(String command);
        default void runPlayerCommand(Player player,String command){runCommand(command);}
        void log(String level, String message);
    }
    public interface Player {
        String name();
        String id();
        void sendMessage(String message);
    }

    private final Host host;
    private final Queue<Task> tasks = new ConcurrentLinkedQueue<>();
    private final AtomicLong ids = new AtomicLong();
    private final List<String> modules = new ArrayList<>();
    private final Map<String,List<Function>> eventListeners = new HashMap<>();
    private final Map<String,Object> dynamicProperties = new HashMap<>();
    private final Map<String,Scriptable> dimensions = new HashMap<>();
    private Context context;
    private Scriptable scope;
    private long tick;
    private boolean closed;

    public RhinoBedrockScriptRuntime(Host host) {
        this.host = Objects.requireNonNull(host);
        initialize();
    }

    private void initialize() {
        context = Context.enter();
        context.setOptimizationLevel(-1);
        context.setLanguageVersion(Context.VERSION_ES6);
        context.setClassShutter(name -> false);
        scope = context.initSafeStandardObjects(null, true);
        Scriptable console = object();
        put(console, "log", function(args -> { log("INFO", join(args)); return Undefined.instance; }));
        put(console, "warn", function(args -> { log("WARN", join(args)); return Undefined.instance; }));
        put(console, "error", function(args -> { log("ERROR", join(args)); return Undefined.instance; }));
        put(scope, "console", console);
        installSystem();
        installWorld();
        put(scope, "require", function(args -> {
            String module = args.length == 0 ? "" : Context.toString(args[0]);
            if ("@minecraft/server".equals(module)) return scope;
            if ("@minecraft/server-ui".equals(module)) throw new IllegalArgumentException("@minecraft/server-ui requires the UI host bridge");
            throw new IllegalArgumentException("Unsupported behavior-pack module: " + module);
        }));
        put(scope, "TicksPerSecond", 20);
        put(scope, "TicksPerDay", 24000);
        put(scope, "MoonPhaseCount", 8);
        put(scope, "HudElementsCount", 13);
        put(scope, "HudVisibilityCount", 2);
        Context.exit();
        context = null;
    }

    private void installSystem() {
        Scriptable system = object();
        put(system, "currentTick", 0);
        put(system, "run", function(args -> schedule(args, 0, 0)));
        put(system, "runTimeout", function(args -> schedule(args, (int) number(args, 1, 1), 0)));
        put(system, "runInterval", function(args -> schedule(args, (int) number(args, 1, 1), Math.max(1, (int) number(args, 1, 1)))));
        put(system, "clearRun", function(args -> {
            if (args.length > 0) tasks.removeIf(task -> task.id == (long) Context.toNumber(args[0]));
            return Undefined.instance;
        }));
        put(scope, "system", system);
    }

    private void installWorld() {
        Scriptable world = object();
        Scriptable after = object();
        Scriptable before = object();
        put(after, "playerSpawn", signal("afterEvents.playerSpawn"));
        put(after, "entitySpawn", signal("afterEvents.entitySpawn"));
        put(after, "entityDie", signal("afterEvents.entityDie"));
        put(after, "entityRemove", signal("afterEvents.entityRemove"));
        put(after, "itemDrop", signal("afterEvents.itemDrop"));
        put(after, "itemPickup", signal("afterEvents.itemPickup"));
        put(after, "entityHurt", signal("afterEvents.entityHurt"));
        put(before, "chatSend", signal("beforeEvents.chatSend"));
        put(world, "afterEvents", after);
        put(world, "beforeEvents", before);
        put(world, "getAllPlayers", function(args -> players()));
        put(world, "getPlayers", function(args -> filterPlayers(players(), args.length == 0 ? null : args[0])));
        put(world, "sendMessage", function(args -> {
            String message = args.length == 0 ? "" : Context.toString(args[0]);
            for (Player player : host.players()) player.sendMessage(message);
            return Undefined.instance;
        }));
        put(world, "getDimension", function(args -> {
            String dimension = args.length == 0 ? "overworld" : Context.toString(args[0]);
            String id = dimension.startsWith("minecraft:") ? dimension : "minecraft:" + dimension;
            if (!Set.of("minecraft:overworld", "minecraft:nether", "minecraft:the_end").contains(id))
                throw new IllegalArgumentException("Unknown dimension: " + dimension);
            return dimensions.computeIfAbsent(id, this::createDimension);
        }));
        put(world, "getDynamicProperty", function(args -> args.length == 0 ? Undefined.instance : dynamicProperties.getOrDefault(Context.toString(args[0]), Undefined.instance)));
        put(world, "setDynamicProperty", function(args -> {
            if (args.length < 2) throw new IllegalArgumentException("setDynamicProperty requires an identifier and value");
            String key = Context.toString(args[0]);
            Object value = args[1];
            if (!(value instanceof String || value instanceof Number || value instanceof Boolean || value == null || value == Undefined.instance))
                throw new IllegalArgumentException("Dynamic property value must be a string, number, boolean or undefined");
            if (value == null || value == Undefined.instance) dynamicProperties.remove(key); else dynamicProperties.put(key, value);
            return Undefined.instance;
        }));
        put(world, "getDynamicPropertyIds", function(args -> {
            Scriptable ids = Context.getCurrentContext().newArray(scope, dynamicProperties.size()); int i = 0;
            for (String key : dynamicProperties.keySet()) ids.put(i++, ids, key);
            return ids;
        }));
        put(world, "clearDynamicProperties", function(args -> { dynamicProperties.clear(); return Undefined.instance; }));
        put(world, "getAbsoluteTime", function(args -> tick));
        put(world, "getDay", function(args -> Math.floor(tick / 24000.0)));
        put(world, "getTimeOfDay", function(args -> tick % 24000));
        put(scope, "world", world);
        put(scope, "Minecraft", object());
    }

    private Scriptable createDimension(String dimensionId) {
        Scriptable result = object();
        put(result, "id", dimensionId);
        put(result, "getPlayers", function(args -> filterPlayers(players(), args.length == 0 ? null : args[0])));
        put(result, "getEntities", function(args -> { throw new UnsupportedOperationException("Dimension.getEntities requires the live entity-query adapter"); }));
        put(result, "runCommand", function(args -> {
            if (args.length == 0) throw new IllegalArgumentException("runCommand requires a command");
            host.runCommand(Context.toString(args[0]));
            return commandResult();
        }));
        put(result, "runCommandAsync", function(args -> {
            if (args.length == 0) throw new IllegalArgumentException("runCommandAsync requires a command");
            host.runCommand(Context.toString(args[0]));
            return commandResult();
        }));
        return result;
    }

    private Scriptable commandResult() {
        Scriptable result = object();
        put(result, "successCount", 1);
        put(result, "statusMessage", "");
        return result;
    }

    private Scriptable filterPlayers(Scriptable source, Object optionsValue) {
        if (!(optionsValue instanceof Scriptable options)) return source;
        String name = stringOption(options, "name");
        String type = stringOption(options, "type");
        int limit = (int) numberOption(options, "limit", Integer.MAX_VALUE);
        Scriptable filtered = Context.getCurrentContext().newArray(scope, 0);
        int index = 0;
        for (Object value : source.getIds()) {
            Object candidate = ScriptableObject.getProperty(source, String.valueOf(value));
            if (!(candidate instanceof Scriptable player)) continue;
            if (!name.isEmpty() && !name.equals(Context.toString(ScriptableObject.getProperty(player, "name")))) continue;
            if (!type.isEmpty() && !"minecraft:player".equals(type)) continue;
            if (index >= limit) break;
            filtered.put(index++, filtered, player);
        }
        return filtered;
    }

    private static String stringOption(Scriptable options, String name) {
        Object value = ScriptableObject.getProperty(options, name);
        return value == Scriptable.NOT_FOUND || value == null ? "" : Context.toString(value);
    }

    private static double numberOption(Scriptable options, String name, double fallback) {
        Object value = ScriptableObject.getProperty(options, name);
        return value == Scriptable.NOT_FOUND ? fallback : Context.toNumber(value);
    }

    private Scriptable players() {
        Scriptable array = Context.getCurrentContext().newArray(scope, 0);
        int index = 0;
        for (Player player : host.players()) {
            Scriptable wrapped = object();
            put(wrapped, "name", player.name());
            put(wrapped, "id", player.id());
            put(wrapped, "typeId", "minecraft:player");
            put(wrapped, "isValid", true);
            put(wrapped, "sendMessage", function(args -> {
                player.sendMessage(args.length == 0 ? "" : Context.toString(args[0]));
                return Undefined.instance;
            }));
            put(wrapped, "runCommand", function(args -> {
                if (args.length == 0) throw new IllegalArgumentException("runCommand requires a command");
                host.runPlayerCommand(player,Context.toString(args[0]));
                return commandResult();
            }));
            put(wrapped, "runCommandAsync", function(args -> {
                if (args.length == 0) throw new IllegalArgumentException("runCommandAsync requires a command");
                host.runPlayerCommand(player,Context.toString(args[0]));
                return commandResult();
            }));
            put(wrapped, "kill", function(args -> { host.runPlayerCommand(player, "kill @s"); return Undefined.instance; }));
            array.put(index++, array, wrapped);
        }
        return array;
    }

    private Scriptable signal(String key) {
        Scriptable signal = object();
        List<Function> listeners = eventListeners.computeIfAbsent(key, ignored -> new ArrayList<>());
        put(signal, "subscribe", function(args -> {
            if (args.length > 0 && args[0] instanceof Function f && !listeners.contains(f)) listeners.add(f);
            return listeners.size();
        }));
        put(signal, "unsubscribe", function(args -> {
            if (args.length > 0 && args[0] instanceof Function f) listeners.remove(f);
            return Undefined.instance;
        }));
        return signal;
    }

    private Object schedule(Object[] args, int delay, int interval) {
        if (args.length == 0 || !(args[0] instanceof Function callback))
            throw new IllegalArgumentException("system.run requires a callback");
        long id = ids.incrementAndGet();
        tasks.add(new Task(id, tick + Math.max(1, delay), interval, callback));
        return id;
    }

    private String preprocessModule(String source) {
        // Bedrock packs use ES module imports. Bind named and namespace imports to host exports.
        java.util.regex.Pattern namespaceImport = java.util.regex.Pattern.compile(
                "(?m)^\\s*import\\s+\\*\\s+as\\s+([A-Za-z_$][\\w$]*)\\s+from\\s+['\"]@minecraft/server['\"];?\\s*$");
        java.util.regex.Matcher namespaceMatcher = namespaceImport.matcher(source);
        StringBuffer rewritten = new StringBuffer();
        while (namespaceMatcher.find()) {
            namespaceMatcher.appendReplacement(rewritten, "const " + namespaceMatcher.group(1) + " = require('@minecraft/server');");
        }
        namespaceMatcher.appendTail(rewritten);
        source = rewritten.toString();

        java.util.regex.Pattern namedImport = java.util.regex.Pattern.compile(
                "(?m)^\\s*import\\s*\\{([^}]+)}\\s*from\\s*['\"]@minecraft/server['\"];?\\s*$");
        java.util.regex.Matcher namedMatcher = namedImport.matcher(source);
        rewritten = new StringBuffer();
        while (namedMatcher.find()) {
            StringBuilder declarations = new StringBuilder();
            for (String raw : namedMatcher.group(1).split(",")) {
                String[] alias = raw.trim().split("\\s+as\\s+");
                String exported = alias[0].trim();
                String local = alias.length > 1 ? alias[1].trim() : exported;
                if (!exported.matches("[A-Za-z_$][\\w$]*") || !local.matches("[A-Za-z_$][\\w$]*"))
                    throw new IllegalArgumentException("Invalid @minecraft/server import: " + raw);
                if (!local.equals(exported)) declarations.append("const ").append(local).append(" = ").append(exported).append(";\n");
            }
            namedMatcher.appendReplacement(rewritten, java.util.regex.Matcher.quoteReplacement(declarations.toString()));
        }
        namedMatcher.appendTail(rewritten);
        source = rewritten.toString();
        source = source.replaceAll("(?m)^\\s*import\\s*['\"]@minecraft/server['\"];?\\s*$", "");
        source = source.replaceAll("(?m)^\\s*export\\s+(?=(const|let|var|function|class)\\b)", "");
        source = source.replaceAll("(?m)^\\s*export\\s+default\\s+", "");
        source = source.replaceAll("(?m)^\\s*export\\s*\\{[^}]*}\\s*;?\\s*$", "");
        return source;
    }

    @Override public void loadModule(Path entryPoint) throws Exception {
        ensureOpen();
        if (!Files.isRegularFile(entryPoint)) throw new IllegalArgumentException("Script entry does not exist: " + entryPoint);
        String source = preprocessModule(Files.readString(entryPoint));

        if (source.length() > 2 * 1024 * 1024) throw new IllegalArgumentException("Script exceeds 2 MiB");
        Context cx = Context.enter();
        try {
            cx.setOptimizationLevel(-1);
            cx.setLanguageVersion(Context.VERSION_ES6);
            cx.setClassShutter(name -> false);
            Scriptable moduleScope = cx.newObject(scope);
            moduleScope.setPrototype(scope);
            moduleScope.setParentScope(null);
            cx.evaluateString(moduleScope, source, entryPoint.toString(), 1, null);
            modules.add(entryPoint.toString());
        } finally { Context.exit(); }
    }

    public void emitEvent(String eventName,Map<String,Object> payload) {
        String key=switch(eventName){
            case "entity.spawn"->"afterEvents.entitySpawn";
            case "entity.death"->"afterEvents.entityDie";
            case "entity.despawn"->"afterEvents.entityRemove";
            case "item.drop"->"afterEvents.itemDrop";
            case "item.pickup"->"afterEvents.itemPickup";
            case "entity.hurt"->"afterEvents.entityHurt";
            default->null;
        };
        if(key==null)return;
        List<Function> listeners=eventListeners.get(key);
        if(listeners==null||listeners.isEmpty())return;
        Context cx=Context.enter();
        try{
            Scriptable event=object();
            payload.forEach((name,value)->put(event,name,toJavaScript(value)));
            for(Function listener:List.copyOf(listeners)){
                try{listener.call(cx,scope,scope,new Object[]{event});}
                catch(Exception e){log("ERROR",key+" subscriber failed: "+e.getMessage());}
            }
        }finally{Context.exit();}
    }
    private Object toJavaScript(Object value){
        if(value==null)return null;
        if(value instanceof Map<?,?> map){
            Scriptable object=object();
            map.forEach((key,item)->put(object,String.valueOf(key),toJavaScript(item)));
            return object;
        }
        if(value instanceof Collection<?> collection){
            Scriptable array=Context.getCurrentContext().newArray(scope,collection.size());
            int index=0;for(Object item:collection)array.put(index++,array,toJavaScript(item));
            return array;
        }
        if(value instanceof Number||value instanceof Boolean||value instanceof String)return value;
        return Context.toString(value);
    }

    public void emitPlayerSpawn(String playerId) {
        Player found = host.players().stream().filter(player -> player.id().equals(playerId)).findFirst().orElse(null);
        if (found == null) return;
        Context cx = Context.enter();
        try {
            Scriptable player = object();
            put(player, "name", found.name()); put(player, "id", found.id()); put(player, "typeId", "minecraft:player");
            put(player, "sendMessage", function(args -> { found.sendMessage(args.length == 0 ? "" : Context.toString(args[0])); return Undefined.instance; }));
            Scriptable event = object();
            put(event, "player", player); put(event, "initialSpawn", true);
            for (Function listener : List.copyOf(eventListeners.getOrDefault("afterEvents.playerSpawn", List.of()))) {
                try { listener.call(cx, scope, scope, new Object[]{event}); }
                catch (Exception e) { log("ERROR", "playerSpawn subscriber failed: " + e.getMessage()); }
            }
        } finally { Context.exit(); }
    }

    @Override public void emitStartup() { log("INFO", "JavaScript behavior runtime started (" + modules.size() + " modules)"); }

    @Override public void tick(long tickNumber) throws Exception {
        ensureOpen();
        tick = tickNumber;
        put((Scriptable) ScriptableObject.getProperty(scope, "system"), "currentTick", tickNumber);
        int budget = 1024;
        List<Task> due = new ArrayList<>();
        for (Task task : tasks) if (task.nextTick <= tickNumber && budget-- > 0) due.add(task);
        for (Task task : due) {
            tasks.remove(task);
            Context cx = Context.enter();
            try {
                cx.setOptimizationLevel(-1);
                task.callback.call(cx, scope, scope, Context.emptyArgs);
            } catch (Exception e) {
                log("ERROR", "JavaScript scheduled callback failed: " + e.getMessage());
            } finally { Context.exit(); }
            if (task.interval > 0) tasks.add(new Task(task.id, tickNumber + task.interval, task.interval, task.callback));
        }
    }

    @Override public void close() {
        closed = true;
        tasks.clear();
        modules.clear();
        eventListeners.clear();
        dimensions.clear();
        dynamicProperties.clear();
        context = null;
    }

    private Scriptable object() { return Context.getCurrentContext().newObject(scope); }
    private void defineFunction(String path, java.util.function.Function<Object[], Object> fn) {
        String[] parts = path.split("\\.");
        Scriptable target = scope;
        for (int i=0;i<parts.length-1;i++) {
            Object child = ScriptableObject.getProperty(target, parts[i]);
            if (!(child instanceof Scriptable)) { Scriptable next = object(); put(target, parts[i], next); target = next; }
            else target = (Scriptable) child;
        }
        put(target, parts[parts.length-1], function(fn));
    }
    private Function function(java.util.function.Function<Object[], Object> body) {
        return new BaseFunction(scope, ScriptableObject.getFunctionPrototype(scope)) {
            @Override public Object call(Context cx, Scriptable callScope, Scriptable thisObj, Object[] args) {
                return body.apply(args);
            }
        };
    }
    private static void put(Scriptable target, String name, Object value) { ScriptableObject.putProperty(target, name, value); }
    private static double number(Object[] args, int index, double fallback) {
        return args.length > index ? Context.toNumber(args[index]) : fallback;
    }
    private static String join(Object[] args) {
        return String.join(" ", Arrays.stream(args).map(Context::toString).toList());
    }
    private void log(String level, String message) { host.log(level, message); }
    private void ensureOpen() { if (closed) throw new IllegalStateException("JavaScript runtime is closed"); }
    private record Task(long id, long nextTick, int interval, Function callback) {}
}
