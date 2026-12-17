package org.powertodium.server.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.powertodium.script.PhpPluginRuntime;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket;
import org.powertodium.api.CustomItemDefinition;
import org.powertodium.api.CustomBlockDefinition;
import org.powertodium.api.CustomItemRegistry;
import org.powertodium.api.CustomBlockRegistry;
import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayServices;
import org.powertodium.server.ui.DataDrivenUiManager;
import org.powertodium.server.resourcepack.ResourcePackManager;
import org.cloudburstmc.protocol.bedrock.data.ddui.DataStoreUpdate;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/** PocketMine-shaped PHP plugin loader and live gameplay bridge. */
public final class PhpPluginManager implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX/Plugins");
    private static final ObjectMapper JSON=new ObjectMapper();
    private final Path dataRoot;
    private final Map<String,CommandOwner> commands=new LinkedHashMap<>();
    private final Map<String,List<String>> eventSubscriptions=new LinkedHashMap<>();
    private final Map<String,String> permissionDefaults=new LinkedHashMap<>();
    private PhpPluginRuntime runtime;
    private GameplayRuntime gameplay;
    private volatile boolean currentEventCancelled;
    private volatile java.util.function.BiConsumer<String,String> messageSender=(name,message)->{};
    private org.powertodium.server.gameplay.GameplayServices services;
    private DataDrivenUiManager dataDrivenUi;
    private ResourcePackManager resourcePackManager;
    private org.powertodium.server.entity.EntityRuntime entityRuntime;
    private org.powertodium.server.entity.GameplayEntityWorldAccess entityWorld;
    private org.powertodium.server.behavior.VillagerTradeRuntime villagerTrades;
    private long tick;
    private final CustomItemRegistry customItems = new CustomItemRegistry();
    private final CustomBlockRegistry customBlocks = new CustomBlockRegistry();

    public PhpPluginManager(Path dataRoot){this.dataRoot=dataRoot;}
    public CustomItemRegistry customItems(){return customItems;}
    public CustomBlockRegistry customBlocks(){return customBlocks;}
    public void attachGameplay(GameplayRuntime gameplay,org.powertodium.server.gameplay.GameplayServices services){this.gameplay=gameplay;this.services=services;}
    public void attachEntities(org.powertodium.server.entity.EntityRuntime runtime,org.powertodium.server.entity.GameplayEntityWorldAccess world){this.entityRuntime=runtime;this.entityWorld=world;}
    public void attachVillagerTrades(org.powertodium.server.behavior.VillagerTradeRuntime runtime){this.villagerTrades=runtime;}
    public void attachDataDrivenUi(DataDrivenUiManager manager){this.dataDrivenUi=manager;}
    public void attachResourcePacks(ResourcePackManager manager){this.resourcePackManager=manager;}
    public void setMessageSender(java.util.function.BiConsumer<String,String> sender){this.messageSender=sender==null?(name,message)->{}:sender;}
    public void broadcastMessage(String message){messageSender.accept("*",message);}
    public void sendMessage(String playerName,String message){messageSender.accept(playerName,message);}

    public List<String> load(Path pluginsDirectory)throws Exception{
        if(!Files.isDirectory(pluginsDirectory)){LOG.info("PHP plugins directory not found: "+pluginsDirectory);return List.of();}
        List<Descriptor> descriptors=new ArrayList<>();
        try(var paths=Files.list(pluginsDirectory)){
            for(Path folder:paths.filter(Files::isDirectory).sorted().toList()){
                Path manifest=folder.resolve("plugin.yml");if(Files.isRegularFile(manifest))descriptors.add(readDescriptor(folder,manifest));
            }
        }
        Map<String,Descriptor> byName=new HashMap<>();
        for(Descriptor d:descriptors)if(byName.putIfAbsent(key(d.name()),d)!=null)throw new IOException("Duplicate plugin name: "+d.name());
        validateDependencies(descriptors,byName);
        List<Descriptor> ordered=topologicalOrder(descriptors,byName);
        List<Map<String,Object>> boot=new ArrayList<>();
        for(Descriptor d:ordered){
            Path pluginData=dataRoot.resolve(safeFolderName(d.name()));
            Map<String,Object> item=new LinkedHashMap<>();
            item.put("name",d.name());item.put("version",d.version());item.put("main",d.main());item.put("api",d.api());
            item.put("path",d.path().toAbsolutePath().toString());item.put("dataFolder",pluginData.toAbsolutePath().toString());
            item.put("commands",d.commands());item.put("permissions",d.permissions());boot.add(item);
            d.permissions().forEach((name,definition)->permissionDefaults.put(key(name),String.valueOf(asMap(definition).getOrDefault("default","op"))));
            for(Map.Entry<String,Object> command:d.commands().entrySet()){
                if(commands.putIfAbsent(key(command.getKey()),new CommandOwner(d.name(),command.getValue()))!=null)
                    throw new IOException("Duplicate command: "+command.getKey());
                for(String alias:stringList(asMap(command.getValue()).get("aliases")))
                    if(commands.putIfAbsent(key(alias),new CommandOwner(d.name(),command.getValue()))!=null)
                        throw new IOException("Duplicate command alias: "+alias);
            }
        }
        if(boot.isEmpty())return List.of();
        Path root=dataRoot.toAbsolutePath().getParent();if(root==null)root=Path.of(".").toAbsolutePath();
        runtime=new PhpPluginRuntime(root,this::handleHostCall);
        return runtime.boot(boot);
    }

    private Descriptor readDescriptor(Path folder,Path manifest)throws IOException{
        LoaderOptions options=new LoaderOptions();options.setAllowDuplicateKeys(false);options.setMaxAliasesForCollections(20);
        Object value;try(BufferedReader reader=Files.newBufferedReader(manifest)){value=new Yaml(new SafeConstructor(options)).load(reader);}
        if(!(value instanceof Map<?,?> raw))throw new IOException("plugin.yml must be a YAML object: "+manifest);
        Map<String,Object> map=stringMap(raw);String name=required(map,"name"),main=required(map,"main");
        if(!validClassName(main))throw new IOException("Invalid PHP main class: "+main);
        String load=String.valueOf(map.getOrDefault("load","POSTWORLD")).toUpperCase(Locale.ROOT);
        if(!Set.of("STARTUP","POSTWORLD").contains(load))throw new IOException("Unsupported plugin load phase: "+load);
        return new Descriptor(name,String.valueOf(map.getOrDefault("version","1.0.0")),main,
                String.valueOf(map.getOrDefault("api","1.0.0")),folder,asMap(map.get("commands")),
                asMap(map.get("permissions")),stringList(map.get("depend")),stringList(map.get("softdepend")),load);
    }
    private static boolean validClassName(String name){
        if(name==null||name.isBlank())return false;
        for(String part:name.split("\\\\"))if(!part.matches("[A-Za-z_][A-Za-z0-9_]*"))return false;
        return true;
    }
    private void validateDependencies(List<Descriptor> descriptors,Map<String,Descriptor> all)throws IOException{
        for(Descriptor d:descriptors)for(String dep:d.depend())if(!all.containsKey(key(dep)))throw new IOException("Plugin "+d.name()+" requires missing dependency "+dep);
        Set<String> visited=new LinkedHashSet<>(),active=new LinkedHashSet<>();
        for(Descriptor d:descriptors)visit(d,all,visited,active);
    }
    private void visit(Descriptor d,Map<String,Descriptor> all,Set<String> visited,Set<String> active)throws IOException{
        String id=key(d.name());if(visited.contains(id))return;if(!active.add(id))throw new IOException("Plugin dependency cycle at "+d.name());
        for(String dep:d.depend())visit(all.get(key(dep)),all,visited,active);active.remove(id);visited.add(id);
    }
    private List<Descriptor> topologicalOrder(List<Descriptor> descriptors,Map<String,Descriptor> all){
        List<Descriptor> sorted=new ArrayList<>(descriptors);
        sorted.sort(Comparator.comparingInt((Descriptor d)->"STARTUP".equals(d.load())?0:1).thenComparing(d->key(d.name())));
        List<Descriptor> result=new ArrayList<>();Set<String> visited=new LinkedHashSet<>();
        for(Descriptor d:sorted)append(d,all,visited,result);return result;
    }
    private void append(Descriptor d,Map<String,Descriptor> all,Set<String> visited,List<Descriptor> result){
        if(!visited.add(key(d.name())))return;
        for(String dep:d.depend())append(all.get(key(dep)),all,visited,result);
        for(String dep:d.softDepend())if(all.containsKey(key(dep)))append(all.get(key(dep)),all,visited,result);
        result.add(d);
    }

    private JsonNode handleHostCall(String method,JsonNode args){
        return switch(method){
            case "logger.info","logger.warning","logger.error","logger.debug"->{LOG.info("["+args.path("plugin").asText("PHP")+"] "+args.path("message").asText());yield NullNode.getInstance();}
            case "events.register"->{String event=args.path("event").asText();eventSubscriptions.computeIfAbsent(event,k->new ArrayList<>()).add(args.path("plugin").asText()+"::"+args.path("method").asText());yield NullNode.getInstance();}
            case "events.cancelled"->{currentEventCancelled|=args.path("cancelled").asBoolean(false);yield JSON.getNodeFactory().booleanNode(currentEventCancelled);}
            case "scheduler.currentTick"->JSON.getNodeFactory().numberNode(tick);
            case "sender.hasPermission"->JSON.getNodeFactory().booleanNode(senderHasPermission(args));
            case "sender.sendMessage"->{String name=args.path("name").asText("Console"),message=args.path("message").asText();if(name.equalsIgnoreCase("Console"))LOG.info(message);else messageSender.accept(name,message);yield NullNode.getInstance();}
            case "server.name"->JSON.getNodeFactory().textNode("PowerTodiumX");
            case "server.version"->JSON.getNodeFactory().textNode("0.2.0-SNAPSHOT");
            case "server.onlinePlayers"->onlinePlayers();
            case "server.getPlayer"->playerData(gameplay==null?null:gameplay.player(args.path("name").asText()));
            case "server.dispatchCommand"->JSON.getNodeFactory().booleanNode(dispatchFromPhp(args));
            case "items.register"->{Map<String,String> components=new LinkedHashMap<>();JsonNode values=args.path("components");if(values.isObject())values.fields().forEachRemaining(e->components.put(e.getKey(),e.getValue().toString()));customItems.register(new CustomItemDefinition(args.path("identifier").asText(),args.path("displayName").asText(args.path("identifier").asText()),args.path("maxStackSize").asInt(64),args.path("maxDamage").asInt(0),components));yield JSON.getNodeFactory().booleanNode(true);}
            case "blocks.register"->{Map<String,String> states=new LinkedHashMap<>();JsonNode values=args.path("states");if(values.isObject())values.fields().forEachRemaining(e->states.put(e.getKey(),e.getValue().toString()));customBlocks.register(new CustomBlockDefinition(args.path("identifier").asText(),args.path("displayName").asText(args.path("identifier").asText()),args.path("hardness").asDouble(1),args.path("resistance").asDouble(1),args.path("solid").asBoolean(true),args.path("transparent").asBoolean(false),states));yield JSON.getNodeFactory().booleanNode(true);}
            case "items.count"->JSON.getNodeFactory().numberNode(customItems.size());
            case "blocks.count"->JSON.getNodeFactory().numberNode(customBlocks.size());
            case "player.teleport"->JSON.getNodeFactory().booleanNode(teleportFromPhp(args));
            case "player.kick"->JSON.getNodeFactory().booleanNode(kickFromPhp(args));
            case "player.sendForm"->sendForm(args);
            case "ddui.open"->JSON.getNodeFactory().booleanNode(openDdui(args));
            case "ddui.set"->JSON.getNodeFactory().booleanNode(dataDrivenUi!=null&&dataDrivenUi.set(playerId(args),args.path("variable").asText(),jsonValue(args.path("value"))));
            case "ddui.close"->JSON.getNodeFactory().booleanNode(dataDrivenUi!=null&&dataDrivenUi.close(playerId(args)));
            case "resourcepacks.reload"->reloadResourcePacks();
            case "resourcepacks.list"->resourcePackList();
            case "crafting.craft"->JSON.getNodeFactory().booleanNode(services!=null&&services.craft(playerId(args),args.path("recipe").asText()));
            case "villager.trade.open"->JSON.getNodeFactory().booleanNode(openVillagerTrade(args));
            case "villager.trade.offers"->villagerTradeOffers(args);
            case "villager.trade.execute"->JSON.getNodeFactory().booleanNode(villagerTrades!=null&&safeTradeExecute(args));
            case "villager.trade.close"->{if(villagerTrades!=null)villagerTrades.close(playerId(args));yield NullNode.getInstance();}
            case "scoreboard.set"->{if(services!=null)services.setScore(args.path("objective").asText(),args.path("entry").asText(),args.path("score").asInt());yield NullNode.getInstance();}
            case "scoreboard.display"->{if(services!=null)services.displayObjective(playerId(args),args.path("objective").asText());yield NullNode.getInstance();}
            case "scoreboard.remove"->{if(services!=null)services.removeScore(args.path("objective").asText(),args.path("entry").asText());yield NullNode.getInstance();}
            case "scoreboard.removeObjective"->{if(services!=null)services.removeObjective(args.path("objective").asText());yield NullNode.getInstance();}
            case "scoreboard.clear"->{if(services!=null)services.clearObjective(playerId(args));yield NullNode.getInstance();}
            case "entity.spawn"->spawnEntity(args);
            case "entity.damage"->JSON.getNodeFactory().booleanNode(damageEntity(args));
            case "entity.get"->entityData(args);
            case "entity.list"->entityList(args);
            case "entity.count"->JSON.getNodeFactory().numberNode(entityCount(args));
            case "entity.remove"->JSON.getNodeFactory().booleanNode(removeEntity(args));
            case "container.create"->createContainer(args);
            case "container.open"->JSON.getNodeFactory().booleanNode(services!=null&&services.openContainer(playerId(args),java.util.UUID.fromString(args.path("id").asText()),args.path("windowId").asInt(1)));
            case "container.openVirtual"->JSON.getNodeFactory().booleanNode(services!=null&&services.openVirtualContainer(playerId(args),java.util.UUID.fromString(args.path("id").asText()),args.path("windowId").asInt(1),args.path("title").asText("")));
            case "container.closeVirtual"->{if(services!=null)services.closeVirtualContainer(playerId(args),args.path("windowId").asInt(-1));yield NullNode.getInstance();}
            case "container.closeWindow"->JSON.getNodeFactory().booleanNode(services!=null&&services.closeWindow(playerId(args),args.path("windowId").asInt(-1)));
            case "container.transfer"->JSON.getNodeFactory().booleanNode(transferContainer(args));
            case "container.withdraw"->JSON.getNodeFactory().booleanNode(withdrawContainer(args));
            case "container.close"->JSON.getNodeFactory().booleanNode(services!=null&&services.closeContainer(java.util.UUID.fromString(args.path("id").asText())));
            case "inventory.add"->JSON.getNodeFactory().booleanNode(inventoryAdd(args));
            case "inventory.remove"->JSON.getNodeFactory().booleanNode(inventoryRemove(args));
            case "inventory.setSlot"->JSON.getNodeFactory().booleanNode(inventorySetSlot(args));
            case "inventory.contents"->inventoryContents(args);
            default->throw new IllegalArgumentException("Unsupported PHP host API call: "+method);
        };
    }

    private boolean openVillagerTrade(JsonNode args){
        if(villagerTrades==null||gameplay==null)return false;
        GameplayRuntime.PlayerSession player=gameplay.player(args.path("player").asText(args.path("name").asText()));
        if(player==null)return false;
        try{villagerTrades.open(player.id(),UUID.fromString(args.path("villagerId").asText()),args.path("table").asText(),args.path("tier").asInt(0));return true;}
        catch(RuntimeException failure){LOG.warning("Could not open villager trade session: "+failure.getMessage());return false;}
    }
    private ArrayNode villagerTradeOffers(JsonNode args){
        ArrayNode result=JSON.createArrayNode();if(villagerTrades==null||gameplay==null)return result;
        GameplayRuntime.PlayerSession player=gameplay.player(args.path("player").asText(args.path("name").asText()));if(player==null)return result;
        try{for(var offer:villagerTrades.offers(player.id())){ObjectNode node=result.addObject();node.put("index",offer.index());node.put("maxUses",offer.maxUses());node.put("uses",offer.uses());node.put("traderExperience",offer.traderExperience());
            ArrayNode costs=node.putArray("costs");for(var item:offer.costs()){ObjectNode entry=costs.addObject();entry.put("item",item.identifier());entry.put("count",item.count());}
            ArrayNode rewards=node.putArray("rewards");for(var item:offer.rewards()){ObjectNode entry=rewards.addObject();entry.put("item",item.identifier());entry.put("count",item.count());}}
        }catch(RuntimeException failure){LOG.warning("Could not read villager offers: "+failure.getMessage());}return result;
    }
    private boolean safeTradeExecute(JsonNode args){
        if(gameplay==null)return false;GameplayRuntime.PlayerSession player=gameplay.player(args.path("player").asText(args.path("name").asText()));if(player==null)return false;
        try{return villagerTrades.execute(player.id(),UUID.fromString(args.path("villagerId").asText()),args.path("offer").asInt(-1));}
        catch(RuntimeException failure){LOG.warning("Villager trade rejected: "+failure.getMessage());return false;}
    }

    private boolean senderHasPermission(JsonNode args){
        if(args.path("name").asText().equalsIgnoreCase("Console")||args.path("op").asBoolean(false))return true;
        GameplayRuntime.PlayerSession p=gameplay==null?null:gameplay.player(args.path("name").asText());
        if(p!=null&&p.hasPermission(args.path("permission").asText()))return true;
        String fallback=permissionDefaults.getOrDefault(key(args.path("permission").asText()),"op");
        return fallback.equalsIgnoreCase("true")||fallback.equalsIgnoreCase("not op");
    }
    private ArrayNode onlinePlayers(){
        ArrayNode result=JSON.createArrayNode();
        if(gameplay!=null)for(GameplayRuntime.PlayerSession p:gameplay.onlinePlayers())result.add(playerNode(p));
        return result;
    }
    private JsonNode playerData(GameplayRuntime.PlayerSession p){return p==null?NullNode.getInstance():playerNode(p);}
    private ObjectNode playerNode(GameplayRuntime.PlayerSession p){
        ObjectNode node=JSON.createObjectNode();node.put("name",p.name());node.put("xuid",p.xuid());node.put("uuid",p.id().toString());
        node.put("op",p.operator());node.put("world","world");node.put("health",p.health());
        node.put("x",p.position().x());node.put("y",p.position().y());node.put("z",p.position().z());return node;
    }
    private boolean dispatchFromPhp(JsonNode args){
        String command=args.path("command").asText("").trim();if(command.startsWith("/"))command=command.substring(1);
        if(command.isBlank())return false;String[] parts=command.split("\\s+");
        try{return dispatchCommand(parts[0],Map.of("name",args.path("sender").asText("Console"),"op",args.path("sender").asText("Console").equalsIgnoreCase("Console")),List.of(parts).subList(1,parts.length));}
        catch(Exception e){LOG.warning("PHP command dispatch failed: "+e.getMessage());return false;}
    }
    private boolean teleportFromPhp(JsonNode args){
        if(gameplay==null)return false;GameplayRuntime.PlayerSession p=gameplay.player(args.path("name").asText());JsonNode pos=args.path("position");
        if(p==null||!pos.isObject())return false;
        return gameplay.teleport(p.id(),new GameplayRuntime.Position(pos.path("x").asDouble(),pos.path("y").asDouble(),pos.path("z").asDouble(),
                (float)pos.path("yaw").asDouble(0),(float)pos.path("pitch").asDouble(0)));
    }
    private boolean kickFromPhp(JsonNode args){if(gameplay==null)return false;GameplayRuntime.PlayerSession p=gameplay.player(args.path("name").asText());return p!=null&&gameplay.quit(p.id(),args.path("reason").asText("Kicked"));}
    private java.util.UUID playerId(JsonNode args){GameplayRuntime.PlayerSession p=gameplay==null?null:gameplay.player(args.path("name").asText());return p==null?new java.util.UUID(0,0):p.id();}
    private JsonNode reloadResourcePacks(){
        if(resourcePackManager==null)return JSON.getNodeFactory().numberNode(-1);
        try{return JSON.getNodeFactory().numberNode(resourcePackManager.reload());}
        catch(IOException e){LOG.warning("Resource pack reload failed: "+e.getMessage());return JSON.getNodeFactory().numberNode(-1);}
    }
    private ArrayNode resourcePackList(){
        ArrayNode result=JSON.createArrayNode();
        if(resourcePackManager==null)return result;
        for(var pack:resourcePackManager.allPacks()){
            ObjectNode node=result.addObject();
            node.put("uuid",pack.id().toString());node.put("name",pack.name());node.put("version",pack.version());
            node.put("type",pack.type().name());node.put("size",pack.size());node.put("subpack",pack.subPackName());
            node.put("cdnUrl",pack.cdnUrl());
        }
        return result;
    }
    private Object jsonValue(JsonNode value){
        if(value==null||value.isNull())return null;
        if(value.isBoolean())return value.booleanValue();
        if(value.isNumber())return value.doubleValue();
        if(value.isTextual())return value.textValue();
        return null;
    }
    private boolean openDdui(JsonNode args){
        if(dataDrivenUi==null||gameplay==null)return false;
        JsonNode vars=args.path("variables");
        Map<String,Object> values=new LinkedHashMap<>();
        if(vars.isObject())vars.fields().forEachRemaining(e->values.put(e.getKey(),jsonValue(e.getValue())));
        return dataDrivenUi.open(playerId(args),args.path("screenId").asText(),args.path("formId").asInt(-1),
                args.path("dataInstanceId").asInt(0),values);
    }
    public void dispatchDataDrivenUpdate(UUID playerId,DataStoreUpdate update)throws Exception{
        GameplayRuntime.PlayerSession player=gameplay==null?null:gameplay.player(playerId);
        if(player==null||update==null)return;
        Map<String,Object> payload=new LinkedHashMap<>();
        payload.put("player",JSON.convertValue(playerNode(player),Map.class));
        payload.put("variableName",update.getVariableName());
        payload.put("value",update.getData());
        payload.put("valueType",update.getType()==null?"":update.getType().name());
        dispatchEvent("pocketmine\\event\\player\\PlayerDataDrivenScreenUpdateEvent",payload);
    }
    public void dispatchDataDrivenClosed(UUID playerId,int formId,String reason)throws Exception{
        GameplayRuntime.PlayerSession player=gameplay==null?null:gameplay.player(playerId);
        if(player==null)return;
        Map<String,Object> payload=new LinkedHashMap<>();
        payload.put("player",JSON.convertValue(playerNode(player),Map.class));
        payload.put("formId",formId);
        payload.put("reason",reason==null?"":reason);
        dispatchEvent("pocketmine\\event\\player\\PlayerDataDrivenScreenClosedEvent",payload);
    }
    private JsonNode sendForm(JsonNode args){
        if(services==null||gameplay==null)return JSON.getNodeFactory().numberNode(-1);
        var p=gameplay.player(args.path("name").asText());if(p==null)return JSON.getNodeFactory().numberNode(-1);
        int id=args.path("formId").asInt();if(id<0)return JSON.getNodeFactory().numberNode(-1);
        services.openForm(p.id(),id,args.path("json").asText("{}"));return JSON.getNodeFactory().numberNode(id);
    }
    private boolean inventoryAdd(JsonNode args){
        if(gameplay==null)return false;var p=gameplay.player(args.path("name").asText());if(p==null)return false;
        try{return gameplay.addItem(p.id(),new GameplayRuntime.ItemStack(args.path("item").asText(),args.path("count").asInt(1),args.path("damage").asInt(0)));}
        catch(IllegalArgumentException e){return false;}
    }
    private boolean inventoryRemove(JsonNode args){
        if(gameplay==null)return false;var p=gameplay.player(args.path("name").asText());return p!=null&&gameplay.removeItem(p.id(),args.path("item").asText(),args.path("count").asInt(1));
    }
    private boolean inventorySetSlot(JsonNode args){
        if(gameplay==null)return false;var p=gameplay.player(args.path("name").asText());if(p==null)return false;
        String item=args.path("item").asText("");if(item.isBlank())return gameplay.setSlot(p.id(),args.path("slot").asInt(-1),null);
        try{return gameplay.setSlot(p.id(),args.path("slot").asInt(-1),new GameplayRuntime.ItemStack(item,args.path("count").asInt(1),args.path("damage").asInt(0)));}
        catch(IllegalArgumentException e){return false;}
    }
    private JsonNode inventoryContents(JsonNode args){
        ArrayNode result=JSON.createArrayNode();if(gameplay==null)return result;
        var p=gameplay.player(args.path("name").asText());if(p==null)return result;
        for(var stack:p.inventory()){
            if(stack==null){result.add(NullNode.getInstance());continue;}
            ObjectNode item=JSON.createObjectNode();item.put("id",stack.identifier());item.put("count",stack.count());item.put("damage",stack.damage());result.add(item);
        }
        return result;
    }
    private boolean withdrawContainer(JsonNode args){
        if(services==null||gameplay==null)return false;
        GameplayRuntime.PlayerSession player=gameplay.player(args.path("name").asText());if(player==null)return false;
        return services.withdraw(player.id(),java.util.UUID.fromString(args.path("container").asText()),
                args.path("playerSlot").asInt(-1),args.path("containerSlot").asInt(-1),
                args.path("amount").asInt(0),args.path("revision").asLong(-1));
    }
    private JsonNode createContainer(JsonNode args){
        if(services==null)return NullNode.getInstance();
        var container=services.createContainer(java.util.UUID.fromString(args.path("id").asText()),args.path("size").asInt(27));
        return JSON.getNodeFactory().textNode(container.id().toString());
    }
    private boolean transferContainer(JsonNode args){
        if(services==null||gameplay==null)return false;
        GameplayRuntime.PlayerSession player=gameplay.player(args.path("name").asText());if(player==null)return false;
        return services.transfer(player.id(),java.util.UUID.fromString(args.path("container").asText()),
                args.path("playerSlot").asInt(-1),args.path("containerSlot").asInt(-1),
                args.path("amount").asInt(0),args.path("revision").asLong(-1));
    }
    private JsonNode spawnEntity(JsonNode args){
        if(entityRuntime==null||entityWorld==null)return NullNode.getInstance();
        String identifier=args.path("identifier").asText("");if(identifier.isBlank())return NullNode.getInstance();
        var actor=entityRuntime.spawn(identifier,args.path("x").asDouble(),args.path("y").asDouble(),args.path("z").asDouble(),entityWorld);
        return JSON.getNodeFactory().textNode(actor.id().toString());
    }
    private boolean damageEntity(JsonNode args){
        if(entityRuntime==null||entityWorld==null)return false;
        try{return entityRuntime.damage(java.util.UUID.fromString(args.path("id").asText()),args.path("amount").asDouble(),entityWorld);}
        catch(IllegalArgumentException e){return false;}
    }
    private ObjectNode entityNode(org.powertodium.server.entity.EntityActor actor){
        ObjectNode node=JSON.createObjectNode();
        node.put("id",actor.id().toString());node.put("identifier",actor.identifier());
        node.put("x",actor.x());node.put("y",actor.y());node.put("z",actor.z());
        node.put("health",actor.health());node.put("alive",actor.alive());
        node.put("maxHealth",actor.instance().maxHealth());node.put("scale",actor.instance().scale());
        return node;
    }
    private JsonNode entityData(JsonNode args){
        if(entityRuntime==null)return NullNode.getInstance();
        try{var actor=entityRuntime.entity(java.util.UUID.fromString(args.path("id").asText()));
            return actor==null?NullNode.getInstance():entityNode(actor);}
        catch(IllegalArgumentException e){return NullNode.getInstance();}
    }
    private JsonNode entityList(JsonNode args){
        ArrayNode result=JSON.createArrayNode();if(entityRuntime==null)return result;
        String identifier=args.path("identifier").asText("");
        for(var actor:entityRuntime.entities())if(identifier.isBlank()||identifier.equals(actor.identifier()))result.add(entityNode(actor));
        return result;
    }
    private int entityCount(JsonNode args){
        if(entityRuntime==null)return 0;
        String identifier=args.path("identifier").asText("");
        return identifier.isBlank()?entityRuntime.entities().size():entityRuntime.count(identifier);
    }
    private boolean removeEntity(JsonNode args){
        if(entityRuntime==null||entityWorld==null)return false;
        try{return entityRuntime.remove(java.util.UUID.fromString(args.path("id").asText()),entityWorld);}
        catch(IllegalArgumentException e){return false;}
    }
    private boolean hasPermission(String permission,boolean console,boolean op){
        if(console||op)return true;String fallback=permissionDefaults.getOrDefault(key(permission),"op");
        return fallback.equalsIgnoreCase("true")||fallback.equalsIgnoreCase("not op");
    }
    public boolean dispatchCommand(String name,Map<String,Object> sender,List<String> args)throws Exception{
        if(runtime==null)return false;CommandOwner owner=commands.get(key(name));if(owner==null)return false;
        Map<String,Object> senderData=sender==null?Map.of("name","Console","op",true):sender;
        String permission=String.valueOf(asMap(owner.definition()).getOrDefault("permission",""));
        if(!permission.isBlank()&&!hasPermission(permission,"Console".equalsIgnoreCase(String.valueOf(senderData.get("name"))),Boolean.TRUE.equals(senderData.get("op"))))return false;
        return runtime.dispatchCommand(name,JSON.valueToTree(senderData),args,owner.plugin());
    }
    public boolean dispatchCancellableEvent(String eventClass,Map<String,Object> payload)throws Exception{
        currentEventCancelled=false;
        if(runtime!=null&&eventSubscriptions.containsKey(eventClass))runtime.dispatchEvent(eventClass,JSON.valueToTree(payload),tick);
        return currentEventCancelled;
    }
    public void dispatchFormResponse(UUID playerId,ModalFormResponsePacket packet)throws Exception{
        if(gameplay==null||services==null||playerId==null||packet==null)return;
        GameplayServices.Form form=services.consumeFormResponse(playerId,packet.getFormID());
        if(form==null)return;
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);
        if(player==null)return;
        Object response=null;
        String raw=packet.getJsonResponse();
        if(raw!=null&&!raw.isBlank()&&!raw.equals("null")){
            try{response=JSON.readTree(raw);}catch(IOException e){LOG.warning("Rejected malformed form response from "+player.name()+": "+e.getMessage());return;}
        }
        Map<String,Object> payload=new LinkedHashMap<>();
        payload.put("player",JSON.convertValue(playerNode(player),Map.class));
        payload.put("formId",form.id());
        payload.put("response",response);
        payload.put("cancelReason",packet.getFormCancelReason()==null?null:packet.getFormCancelReason().map(Enum::name).orElse(null));
        dispatchEvent("pocketmine\\event\\player\\PlayerFormRespondedEvent",payload);
    }
    public void dispatchEvent(String eventClass,Map<String,Object> payload)throws Exception{
        if(runtime!=null&&eventSubscriptions.containsKey(eventClass))runtime.dispatchEvent(eventClass,JSON.valueToTree(payload),tick);
    }
    public void tick()throws Exception{tick++;if(runtime!=null)runtime.tick(tick);}
    public Map<String,List<String>> eventSubscriptions(){Map<String,List<String>> copy=new LinkedHashMap<>();eventSubscriptions.forEach((k,v)->copy.put(k,List.copyOf(v)));return Map.copyOf(copy);}
    public Set<String> permissions(){return Set.copyOf(permissionDefaults.keySet());}
    @Override public void close()throws Exception{if(runtime!=null)runtime.close();}

    private static String key(String s){return s.toLowerCase(Locale.ROOT);}
    private static String safeFolderName(String s){return s.replaceAll("[^A-Za-z0-9_.-]","_");}
    private static String required(Map<String,Object> map,String key)throws IOException{Object v=map.get(key);if(!(v instanceof String s)||s.isBlank())throw new IOException("plugin.yml requires "+key);return s;}
    private static Map<String,Object> stringMap(Map<?,?> raw){Map<String,Object> m=new LinkedHashMap<>();raw.forEach((k,v)->m.put(String.valueOf(k),v));return m;}
    private static Map<String,Object> asMap(Object value){return value instanceof Map<?,?> m?stringMap(m):Map.of();}
    private static List<String> stringList(Object value){if(value instanceof String s)return List.of(s);if(!(value instanceof List<?> l))return List.of();return l.stream().map(String::valueOf).toList();}
    private record Descriptor(String name,String version,String main,String api,Path path,Map<String,Object> commands,Map<String,Object> permissions,List<String> depend,List<String> softDepend,String load){}
    private record CommandOwner(String plugin,Object definition){}
}
