package org.powertodium.server.behavior;

import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayWorld;
import org.powertodium.server.gameplay.GameplayServices;
import java.util.concurrent.ThreadLocalRandom;
import org.powertodium.server.entity.EntityRuntime;
import org.powertodium.server.entity.EntityWorldAccess;
import java.util.List;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Small authoritative command surface used by behavior-pack functions. */
public final class BehaviorCommandDispatcher implements Consumer<String> {
    private final GameplayRuntime gameplay;
    private final GameplayWorld world;
    private final Consumer<String> broadcast;
    private BehaviorPackRuntime functions;
    private final EntityRuntime entities;
    private final EntityWorldAccess entityWorld;
    private GameplayServices services;
    private String commandSource;
    private java.util.function.BiConsumer<String,String> directMessageSink=(target,message)->broadcast.accept(target+": "+message);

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
    public void setGameplayServices(GameplayServices services) { this.services = services; }
    public void setDirectMessageSink(java.util.function.BiConsumer<String,String> sink){this.directMessageSink=sink==null?(target,message)->broadcast.accept(target+": "+message):sink;}
    public void execute(String raw, String sourceName) { this.commandSource = sourceName; try { accept(raw); } finally { this.commandSource = null; } }
    public boolean canHandle(String raw) {
        if (raw == null) return false;
        String command = raw.trim().replaceFirst("^/", "");
        if (command.isEmpty()) return false;
        String name = command.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        return Set.of("say","me","list","kill","summon","give","clear","scoreboard","execute","tag","setblock","fill","testforblock","tp","teleport","function","tell","msg","w","help","?").contains(name);
    }

    @Override public void accept(String raw) {
        String command = raw == null ? "" : raw.trim();
        if (command.startsWith("/")) command = command.substring(1);
        if (command.isEmpty()) return;
        String[] args = tokenize(command).toArray(String[]::new);
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "say" -> {
                require(args.length >= 2, "Usage: say <message>");
                broadcast.accept(String.join(" ", List.of(args).subList(1, args.length)));
            }
            case "help","?" -> broadcast.accept("PowerTodiumX commands: "+String.join(", ",List.of("say","me","list","kill","summon","give","clear","scoreboard","execute","tag","setblock","fill","testforblock","tp","function","tell","msg","w","help")));
            case "tell","msg","w" -> {
                require(args.length>=3,"Usage: tell <targets> <message>");
                String message=String.join(" ",Arrays.copyOfRange(args,2,args.length));
                for(var target:resolveTargets(args[1]))directMessageSink.accept(target.name(),message);
            }
            case "me" -> {
                require(args.length >= 2, "Usage: me <action>");
                broadcast.accept("* " + String.join(" ", List.of(args).subList(1, args.length)));
            }
            case "list" -> broadcast.accept("There are " + gameplay.onlineCount() + " players online: "
                    + gameplay.onlinePlayers().stream().map(GameplayRuntime.PlayerSession::name).sorted().toList());
            case "kill" -> {
                require(args.length == 2, "Usage: kill <player|@a>");
                List<GameplayRuntime.PlayerSession> targets = resolveTargets(args[1]);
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
                require(args.length >= 3, "Usage: give <targets> <item> [count]");
                String item = args[2];
                int count = args.length > 3 ? Integer.parseInt(args[3]) : 1;
                require(count > 0 && count <= 64, "Item count must be 1..64");
                for (GameplayRuntime.PlayerSession target : resolveTargets(args[1]))
                    require(gameplay.addItem(target.id(), new GameplayRuntime.ItemStack(item, count, 0)), "Inventory full for " + target.name());
            }
            case "clear" -> {
                require(args.length >= 2, "Usage: clear <targets> [item] [maxCount]");
                String item = args.length > 2 ? args[2] : null;
                int amount = args.length > 3 ? Integer.parseInt(args[3]) : Integer.MAX_VALUE;
                require(amount > 0, "maxCount must be positive");
                for (GameplayRuntime.PlayerSession target : resolveTargets(args[1])) {
                    if (item == null || item.equals("*")) {
                        for (int slot = 0; slot < 36; slot++) gameplay.setSlot(target.id(), slot, null);
                    } else gameplay.removeItem(target.id(), item, amount);
                }
            }
            case "scoreboard" -> executeScoreboard(args);
            case "execute" -> executeExecute(args);
            case "tag" -> executeTag(args);
            case "setblock" -> {
                require(args.length >= 5, "Usage: setblock <x> <y> <z> <block> [replace|keep|destroy]");
                int x=Integer.parseInt(args[1]),y=Integer.parseInt(args[2]),z=Integer.parseInt(args[3]);
                String identifier=args[4],mode=args.length>5?args[5]:"replace";
                GameplayRuntime.BlockPosition position=new GameplayRuntime.BlockPosition(x,y,z);
                GameplayRuntime.BlockState current=world.block(position);
                if(mode.equals("keep")&&!current.identifier().equals("minecraft:air"))break;
                require(Set.of("replace","keep","destroy").contains(mode),"Unsupported setblock mode: "+mode);
                GameplayRuntime.BlockState state=new GameplayRuntime.BlockState(identifier,0);
                world.setBlock(position,state);world.broadcastBlock(position,state);
            }
            case "fill" -> executeFill(args);
            case "testforblock" -> {
                require(args.length>=5,"Usage: testforblock <x> <y> <z> <block>");
                var position=new GameplayRuntime.BlockPosition(Integer.parseInt(args[1]),Integer.parseInt(args[2]),Integer.parseInt(args[3]));
                require(world.block(position).identifier().equals(args[4]),"Block does not match at "+args[1]+" "+args[2]+" "+args[3]);
            }
            case "tp", "teleport" -> {
                require(args.length >= 5, "Usage: tp <targets> <x> <y> <z>");
                for (GameplayRuntime.PlayerSession player : resolveTargets(args[1])) {
                    GameplayRuntime.Position current = player.position();
                    require(gameplay.teleport(player.id(), new GameplayRuntime.Position(Double.parseDouble(args[2]),
                            Double.parseDouble(args[3]), Double.parseDouble(args[4]), current.yaw(), current.pitch())), "Teleport rejected");
                }
            }
            case "function" -> {
                require(functions != null && args.length == 2, "Usage: function <namespace:path>");
                require(functions.execute(args[1]), "Unknown behavior function: " + args[1]);
            }
            default -> throw new IllegalArgumentException("Unsupported behavior command: " + args[0]);
        }
    }
    private void executeExecute(String[] args) {
        require(args.length>=2,"Usage: execute [as <targets>] [if|unless entity <targets>] run <command>");
        int index=1;
        List<GameplayRuntime.PlayerSession> targets=commandSource==null?gameplay.onlinePlayers():List.of(requirePlayer(commandSource));
        if(index<args.length&&args[index].equals("as")){
            require(index+1<args.length,"execute as requires targets");
            targets=resolveTargets(args[index+1]);index+=2;
        }
        if(index<args.length&&(args[index].equals("if")||args[index].equals("unless"))){
            boolean expected=args[index].equals("if");index++;
            require(index+1<args.length&&args[index].equals("entity"),"Only execute if|unless entity is currently supported");
            boolean exists=!resolveTargets(args[index+1]).isEmpty();index+=2;
            if(exists!=expected)return;
        }
        require(index<args.length&&args[index].equals("run")&&index+1<args.length,"execute requires run <command>");
        String nested=String.join(" ",Arrays.copyOfRange(args,index+1,args.length));
        String previous=commandSource;
        try{for(GameplayRuntime.PlayerSession target:targets){commandSource=target.name();accept(nested);}}
        finally{commandSource=previous;}
    }

    private static List<String> tokenize(String command) {
        List<String> result=new java.util.ArrayList<>();
        StringBuilder token=new StringBuilder();char quote=0;boolean escaped=false;
        for(int i=0;i<command.length();i++){
            char ch=command.charAt(i);
            if(escaped){token.append(ch);escaped=false;continue;}
            if(ch=='\\'&&quote!=0){escaped=true;continue;}
            if(quote!=0){if(ch==quote)quote=0;else token.append(ch);continue;}
            if(ch=='"'||ch=='\''){quote=ch;continue;}
            if(Character.isWhitespace(ch)){if(token.length()>0){result.add(token.toString());token.setLength(0);}continue;}
            token.append(ch);
        }
        if(quote!=0)throw new IllegalArgumentException("Unclosed quoted command argument");
        if(token.length()>0)result.add(token.toString());
        return result;
    }

    private void executeFill(String[] args) {
        require(args.length>=8,"Usage: fill <x1> <y1> <z1> <x2> <y2> <z2> <block> [replace|keep|outline|hollow|destroy]");
        int x1=Integer.parseInt(args[1]),y1=Integer.parseInt(args[2]),z1=Integer.parseInt(args[3]);
        int x2=Integer.parseInt(args[4]),y2=Integer.parseInt(args[5]),z2=Integer.parseInt(args[6]);
        String block=args[7],mode=args.length>8?args[8]:"replace";
        require(Set.of("replace","keep","outline","hollow","destroy").contains(mode),"Unsupported fill mode: "+mode);
        int minX=Math.min(x1,x2),maxX=Math.max(x1,x2),minY=Math.min(y1,y2),maxY=Math.max(y1,y2),minZ=Math.min(z1,z2),maxZ=Math.max(z1,z2);
        long volume=(long)(maxX-minX+1)*(maxY-minY+1)*(maxZ-minZ+1);
        require(volume<=32768,"Fill volume exceeds 32768 blocks");
        int changed=0;
        for(int x=minX;x<=maxX;x++)for(int y=minY;y<=maxY;y++)for(int z=minZ;z<=maxZ;z++){
            boolean edge=x==minX||x==maxX||y==minY||y==maxY||z==minZ||z==maxZ;
            if(mode.equals("outline")&&!edge)continue;
            if(mode.equals("keep")&&!world.block(new GameplayRuntime.BlockPosition(x,y,z)).identifier().equals("minecraft:air"))continue;
            String placed=mode.equals("hollow")&&!edge?"minecraft:air":block;
            var position=new GameplayRuntime.BlockPosition(x,y,z);
            GameplayRuntime.BlockState state=new GameplayRuntime.BlockState(placed,0);
            world.setBlock(position,state);world.broadcastBlock(position,state);changed++;
        }
        broadcast.accept("Filled "+changed+" blocks");
    }

    private List<GameplayRuntime.PlayerSession> resolveTargets(String selector) {
        List<GameplayRuntime.PlayerSession> all=gameplay.onlinePlayers();
        if(!selector.startsWith("@"))return List.of(requirePlayer(selector));
        String kind=selector.substring(0,2);
        Map<String,String> filters=new LinkedHashMap<>();
        int bracket=selector.indexOf('[');
        if(bracket>=0){
            require(selector.endsWith("]"),"Malformed selector: "+selector);
            String body=selector.substring(bracket+1,selector.length()-1);
            for(String part:body.split(",")){int eq=part.indexOf('=');if(eq>0)filters.put(part.substring(0,eq).trim(),part.substring(eq+1).trim());}
        }
        List<GameplayRuntime.PlayerSession> selected=new java.util.ArrayList<>();
        switch(kind){
            case "@a","@e" -> selected.addAll(all);
            case "@s" -> {if(commandSource!=null&&gameplay.player(commandSource)!=null)selected.add(requirePlayer(commandSource));}
            case "@p" -> {if(!all.isEmpty()){GameplayRuntime.PlayerSession origin=commandSource==null?null:gameplay.player(commandSource);selected.add(all.stream().min(java.util.Comparator.comparingDouble(p->origin==null?0:p.position().distanceSquared(origin.position()))).orElseThrow());}}
            case "@r" -> {if(!all.isEmpty())selected.add(all.get(ThreadLocalRandom.current().nextInt(all.size())));}
            default -> throw new IllegalArgumentException("Unsupported selector: "+selector);
        }
        selected.removeIf(player->{
            String name=filters.get("name");
            if(name!=null){boolean matches=player.name().equals(name.startsWith("!")?name.substring(1):name);if(name.startsWith("!")?matches:!matches)return true;}
            String type=filters.get("type");if(type!=null&&!type.equals("minecraft:player")&&!type.equals("player"))return true;
            String tag=filters.get("tag");if(tag!=null){boolean has=player.tags().contains(tag.startsWith("!")?tag.substring(1):tag);if(tag.startsWith("!")?has:!has)return true;}
            return false;
        });
        String count=filters.get("c");
        if(count!=null){int limit=Integer.parseInt(count);if(limit<0){Collections.reverse(selected);limit=-limit;}if(selected.size()>limit)selected=new java.util.ArrayList<>(selected.subList(0,limit));}
        return List.copyOf(selected);
    }

    private void executeTag(String[] args) {
        require(args.length>=3,"Usage: tag <targets> add|remove|list [tag]");
        List<GameplayRuntime.PlayerSession> targets=resolveTargets(args[1]);
        switch(args[2]){
            case "list" -> {for(var player:targets)broadcast.accept(player.name()+" tags: "+player.tags());}
            case "add" -> {require(args.length==4,"Usage: tag <targets> add <tag>");for(var player:targets)require(player.addTag(args[3]),"Tag already exists or is invalid for "+player.name());}
            case "remove" -> {require(args.length==4,"Usage: tag <targets> remove <tag>");for(var player:targets)player.removeTag(args[3]);}
            default -> throw new IllegalArgumentException("Unsupported tag operation: "+args[2]);
        }
    }

    private void executeScoreboard(String[] args) {
        require(services != null, "Scoreboard service is unavailable");
        require(args.length >= 2, "Usage: scoreboard objectives|players ...");
        switch (args[1]) {
            case "objectives" -> {
                require(args.length >= 3, "Usage: scoreboard objectives add|remove|list ...");
                switch (args[2]) {
                    case "add" -> { require(args.length >= 4, "Usage: scoreboard objectives add <name>"); services.createObjective(args[3]); }
                    case "remove" -> { require(args.length == 4, "Usage: scoreboard objectives remove <name>"); require(services.removeObjective(args[3]), "Unknown objective"); }
                    case "list" -> broadcast.accept("Objectives: " + services.objectiveNames());
                    default -> throw new IllegalArgumentException("Unsupported scoreboard objectives operation: " + args[2]);
                }
            }
            case "players" -> {
                require(args.length >= 3, "Usage: scoreboard players set|add|remove|get ...");
                switch (args[2]) {
                    case "set", "add", "remove" -> {
                        require(args.length == 6, "Usage: scoreboard players set|add|remove <target> <objective> <score>");
                        int value = Integer.parseInt(args[5]);
                        for (GameplayRuntime.PlayerSession target : resolveTargets(args[3])) {
                            int old = services.objective(args[4]).getOrDefault(target.name(), 0);
                            int next = args[2].equals("set") ? value : args[2].equals("add") ? old + value : old - value;
                            services.setScore(args[4], target.name(), next);
                        }
                    }
                    case "get" -> {
                        require(args.length == 5, "Usage: scoreboard players get <target> <objective>");
                        GameplayRuntime.PlayerSession target = requirePlayer(args[3]);
                        Integer score = services.objective(args[4]).get(target.name());
                        broadcast.accept(score == null ? "No score for " + target.name() : target.name() + " has " + score);
                    }
                    default -> throw new IllegalArgumentException("Unsupported scoreboard players operation: " + args[2]);
                }
            }
            default -> throw new IllegalArgumentException("Unsupported scoreboard operation: " + args[1]);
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