package org.powertodium.server.gameplay;

import java.util.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/** Transactional gameplay services: containers, shapeless recipes, scoreboards, forms and commands. */
public final class GameplayServices {
    public record Ingredient(String identifier,int count){
        public Ingredient{if(identifier==null||identifier.isBlank()||count<1)throw new IllegalArgumentException("Invalid ingredient");}
    }
    public record Recipe(String id,List<Ingredient> ingredients,GameplayRuntime.ItemStack result){
        public Recipe{if(id==null||id.isBlank()||ingredients==null||ingredients.isEmpty()||result==null)throw new IllegalArgumentException("Invalid recipe");ingredients=List.copyOf(ingredients);}
    }
    public record Form(UUID player,int id,String json){}
    public interface ScoreboardSink{void display(UUID player,String objective,Map<String,Integer> scores);void remove(UUID player,String objective,String entry);void clear(UUID player,String objective);}
    public record CommandResult(boolean handled,String message){}
    public interface ContainerWindowSink{void open(UUID player,int windowId,Container container);void update(UUID player,int windowId,Container container);void close(UUID player,int windowId);}
    public interface VirtualContainerSink{void open(UUID player,int windowId,String title,Container container);void close(UUID player,int windowId);}
    private record WindowKey(UUID player,int windowId){}

    public static final class Container {
        private final UUID id;
        private final int size;
        private final GameplayRuntime.ItemStack[] slots;
        private final int[] networkIds;
        private long revision;
        private Container(UUID id,int size){this.id=id;this.size=size;this.slots=new GameplayRuntime.ItemStack[size];this.networkIds=new int[size];}
        public UUID id(){return id;} public int size(){return size;} public long revision(){return revision;}
        public synchronized List<GameplayRuntime.ItemStack> contents(){return Collections.unmodifiableList(Arrays.asList(slots.clone()));}
        public synchronized GameplayRuntime.ItemStack get(int slot){check(slot);return slots[slot];}
        public synchronized int networkId(int slot){check(slot);return networkIds[slot];}
        private void check(int slot){if(slot<0||slot>=size)throw new IndexOutOfBoundsException("Container slot "+slot);}
    }

    private final GameplayRuntime gameplay;
    private volatile java.util.function.BiConsumer<UUID,Form> formSender=(player,form)->{};
    private volatile ScoreboardSink scoreboardSink=new ScoreboardSink(){public void display(UUID p,String o,Map<String,Integer>s){}public void remove(UUID p,String o,String e){}public void clear(UUID p,String o){}};
    private final Map<UUID,Container> containers=new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger nextStackNetworkId=new java.util.concurrent.atomic.AtomicInteger(1);
    private final Map<WindowKey,UUID> openWindows=new ConcurrentHashMap<>();
    private final Map<UUID,Container> virtualContainers=new ConcurrentHashMap<>();
    private volatile ContainerWindowSink containerWindowSink=new ContainerWindowSink(){public void open(UUID p,int w,Container c){}public void update(UUID p,int w,Container c){}public void close(UUID p,int w){}};
    private volatile VirtualContainerSink virtualContainerSink=new VirtualContainerSink(){public void open(UUID p,int w,String t,Container c){}public void close(UUID p,int w){}};
    private final Map<String,Recipe> recipes=new ConcurrentHashMap<>();
    private final Map<Integer,String> recipeNetworkIds=new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger nextRecipeNetworkId=new java.util.concurrent.atomic.AtomicInteger(1);
    private final Map<String,Map<String,Integer>> scores=new ConcurrentHashMap<>();
    private final Map<UUID,String> displayedObjectives=new ConcurrentHashMap<>();
    private final Map<UUID,Map<Integer,Form>> forms=new ConcurrentHashMap<>();
    private final Map<String,Command> commands=new ConcurrentHashMap<>();

    public GameplayServices(GameplayRuntime gameplay){this.gameplay=Objects.requireNonNull(gameplay);}
    public void setFormSender(java.util.function.BiConsumer<UUID,Form> sender){this.formSender=sender==null?(player,form)->{}:sender;}
    public void setContainerWindowSink(ContainerWindowSink sink){this.containerWindowSink=sink==null?new ContainerWindowSink(){public void open(UUID p,int w,Container c){}public void update(UUID p,int w,Container c){}public void close(UUID p,int w){}}:sink;}
    public void setVirtualContainerSink(VirtualContainerSink sink){this.virtualContainerSink=sink==null?new VirtualContainerSink(){public void open(UUID p,int w,String t,Container c){}public void close(UUID p,int w){}}:sink;}
    public boolean openVirtualContainer(UUID playerId,UUID containerId,int windowId,String title){if(gameplay.player(playerId)==null||windowId<1||windowId>100)return false;Container c=containers.get(containerId);if(c==null)return false;String safeTitle=title==null?"":title;if(safeTitle.length()>256)return false;virtualContainers.put(playerId,c);virtualContainerSink.open(playerId,windowId,safeTitle,c);return true;}
    public Container virtualContainerForPlayer(UUID playerId){return virtualContainers.get(playerId);}
    public void clearVirtualContainer(UUID playerId,int windowId){virtualContainers.remove(playerId);}
    public void closeVirtualContainer(UUID playerId,int windowId){virtualContainers.remove(playerId);virtualContainerSink.close(playerId,windowId);}
    public boolean openContainer(UUID playerId,UUID containerId,int windowId){if(gameplay.player(playerId)==null||windowId<1||windowId>100)return false;Container c=containers.get(containerId);if(c==null)return false;WindowKey key=new WindowKey(playerId,windowId);if(openWindows.putIfAbsent(key,containerId)!=null)return false;containerWindowSink.open(playerId,windowId,c);return true;}
    public Container containerForWindow(UUID playerId,int windowId){UUID id=openWindows.get(new WindowKey(playerId,windowId));return id==null?null:containers.get(id);}
    public boolean closeWindow(UUID playerId,int windowId){UUID id=openWindows.remove(new WindowKey(playerId,windowId));if(id==null)return false;containerWindowSink.close(playerId,windowId);return true;}
    private void notifyContainerViewers(Container c){for(var entry:openWindows.entrySet())if(entry.getValue().equals(c.id()))containerWindowSink.update(entry.getKey().player(),entry.getKey().windowId(),c);}
    public void setScoreboardSink(ScoreboardSink sink){this.scoreboardSink=sink==null?new ScoreboardSink(){public void display(UUID p,String o,Map<String,Integer>s){}public void remove(UUID p,String o,String e){}public void clear(UUID p,String o){}}:sink;}
    public Container createContainer(UUID id,int size){
        if(size<1||size>54)throw new IllegalArgumentException("Container size must be 1..54");
        Container c=new Container(Objects.requireNonNull(id),size);
        if(containers.putIfAbsent(id,c)!=null)throw new IllegalStateException("Container already exists");
        return c;
    }
    public Container container(UUID id){return containers.get(id);}
    public boolean closeContainer(UUID id){Container removed=containers.remove(id);if(removed==null)return false;for(var entry:new ArrayList<>(openWindows.entrySet()))if(entry.getValue().equals(id))closeWindow(entry.getKey().player(),entry.getKey().windowId());return true;}
    public synchronized boolean transfer(UUID playerId,UUID containerId,int playerSlot,int containerSlot,int amount,long expectedRevision){
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);Container c=containers.get(containerId);
        if(player==null||c==null||amount<1)return false;
        synchronized(c){
            if(c.revision!=expectedRevision||playerSlot<0||playerSlot>=36||containerSlot<0||containerSlot>=c.size)return false;
            GameplayRuntime.ItemStack[] inventory=player.inventory().toArray(GameplayRuntime.ItemStack[]::new);
            GameplayRuntime.ItemStack source=inventory[playerSlot],target=c.slots[containerSlot];
            if(source==null||source.count()<amount)return false;
            if(target!=null&&(!target.identifier().equals(source.identifier())||target.damage()!=source.damage()||target.count()+amount>64))return false;
            GameplayRuntime.ItemStack moved=new GameplayRuntime.ItemStack(source.identifier(),amount,source.damage());
            GameplayRuntime.ItemStack newSource=source.withCount(source.count()-amount);
            GameplayRuntime.ItemStack newTarget=target==null?moved:new GameplayRuntime.ItemStack(target.identifier(),target.count()+amount,target.damage());
            if(!gameplay.setSlot(playerId,playerSlot,newSource))return false;
            c.slots[containerSlot]=newTarget;c.networkIds[containerSlot]=newTarget==null?0:nextStackNetworkId.getAndIncrement();c.revision++;notifyContainerViewers(c);
            return true;
        }
    }
    public synchronized boolean swapContainerSlots(UUID containerId,int first,int second,long expectedRevision){
        Container c=containers.get(containerId);if(c==null||first==second)return false;
        synchronized(c){
            if(c.revision!=expectedRevision||first<0||second<0||first>=c.size||second>=c.size)return false;
            GameplayRuntime.ItemStack value=c.slots[first];c.slots[first]=c.slots[second];c.slots[second]=value;
            c.networkIds[first]=c.slots[first]==null?0:nextStackNetworkId.getAndIncrement();c.networkIds[second]=c.slots[second]==null?0:nextStackNetworkId.getAndIncrement();
            c.revision++;notifyContainerViewers(c);return true;
        }
    }
    public synchronized boolean swapPlayerContainerSlots(UUID playerId,UUID containerId,int playerSlot,int containerSlot,long expectedRevision){
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);Container c=containers.get(containerId);
        if(player==null||c==null)return false;
        synchronized(c){
            if(c.revision!=expectedRevision||playerSlot<0||playerSlot>=36||containerSlot<0||containerSlot>=c.size)return false;
            GameplayRuntime.ItemStack value=player.inventory().get(playerSlot);
            if(!gameplay.setSlot(playerId,playerSlot,c.slots[containerSlot]))return false;
            c.slots[containerSlot]=value;c.networkIds[containerSlot]=value==null?0:nextStackNetworkId.getAndIncrement();c.revision++;notifyContainerViewers(c);return true;
        }
    }
    public synchronized boolean removeFromContainer(UUID containerId,int slot,int amount,long expectedRevision){
        Container c=containers.get(containerId);if(c==null||amount<1)return false;
        synchronized(c){
            if(c.revision!=expectedRevision||slot<0||slot>=c.size)return false;
            GameplayRuntime.ItemStack value=c.slots[slot];if(value==null||value.count()<amount)return false;
            c.slots[slot]=value.withCount(value.count()-amount);c.networkIds[slot]=c.slots[slot]==null?0:nextStackNetworkId.getAndIncrement();c.revision++;notifyContainerViewers(c);return true;
        }
    }

    /** Loads BedrockExtractor recipes; unsupported recipe schemas are skipped safely. */
    public int loadRecipes(JsonNode root){
        if(root==null||root.isMissingNode()||root.isNull())return 0;
        JsonNode list=root.isArray()?root:root.path("recipes");
        if(!list.isArray())return 0;
        int loaded=0;
        for(JsonNode node:list){
            String id=node.path("recipe_id").asText(node.path("id").asText(""));
            JsonNode ingredients=node.path("ingredients");
            JsonNode output=node.path("result");
            if(output.isArray()&&output.size()>0)output=output.get(0);
            if(id.isBlank()||!ingredients.isArray()||!output.isObject())continue;
            List<Ingredient> parsed=new ArrayList<>();
            for(JsonNode ingredient:ingredients){
                String item=ingredient.path("item").asText(ingredient.path("id").asText(""));
                int count=ingredient.path("count").asInt(ingredient.path("quantity").asInt(1));
                if(item.isBlank()||count<1||count>64){parsed.clear();break;}
                parsed.add(new Ingredient(item,count));
            }
            String resultId=output.path("id").asText(output.path("item").asText(""));
            int resultCount=output.path("count").asInt(1);
            int damage=output.path("damage").asInt(0);
            if(parsed.isEmpty()||resultId.isBlank()||resultCount<1||resultCount>64)continue;
            try{registerRecipe(new Recipe(id,parsed,new GameplayRuntime.ItemStack(resultId,resultCount,Math.max(0,damage))));loaded++;}
            catch(IllegalStateException ignored){}
        }
        return loaded;
    }
    /** Withdraws a container stack into a player slot with revision and capacity checks. */
    public synchronized boolean withdraw(UUID playerId,UUID containerId,int playerSlot,int containerSlot,int amount,long expectedRevision){
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);Container c=containers.get(containerId);
        if(player==null||c==null||amount<1)return false;
        synchronized(c){
            if(c.revision!=expectedRevision||playerSlot<0||playerSlot>=36||containerSlot<0||containerSlot>=c.size)return false;
            GameplayRuntime.ItemStack source=c.slots[containerSlot],target=player.inventory().get(playerSlot);
            if(source==null||source.count()<amount)return false;
            if(target!=null&&(!target.identifier().equals(source.identifier())||target.damage()!=source.damage()||target.count()+amount>64))return false;
            GameplayRuntime.ItemStack moved=new GameplayRuntime.ItemStack(source.identifier(),amount,source.damage());
            GameplayRuntime.ItemStack newSource=source.withCount(source.count()-amount);
            GameplayRuntime.ItemStack newTarget=target==null?moved:new GameplayRuntime.ItemStack(target.identifier(),target.count()+amount,target.damage());
            if(!gameplay.setSlot(playerId,playerSlot,newTarget))return false;
            c.slots[containerSlot]=newSource;c.networkIds[containerSlot]=newSource==null?0:nextStackNetworkId.getAndIncrement();c.revision++;notifyContainerViewers(c);return true;
        }
    }
    public void registerRecipe(Recipe recipe){
        if(recipes.putIfAbsent(recipe.id(),recipe)!=null)throw new IllegalStateException("Duplicate recipe "+recipe.id());
        recipeNetworkIds.put(nextRecipeNetworkId.getAndIncrement(),recipe.id());
    }
    public Collection<Recipe> recipes(){return List.copyOf(recipes.values());}
    public int recipeNetworkId(String identifier){return recipeNetworkIds.entrySet().stream().filter(e->e.getValue().equals(identifier)).map(Map.Entry::getKey).findFirst().orElse(-1);}
    public boolean craftByNetworkId(UUID playerId,int networkId){String recipe=recipeNetworkIds.get(networkId);return recipe!=null&&craft(playerId,recipe);}
    public int registerBehaviorRecipes(org.powertodium.server.behavior.RecipeRegistry registry){
        int loaded=0;
        for(var recipe:registry.recipes()){
            Map<String,Integer> counts=new LinkedHashMap<>();
            for(String ingredient:recipe.ingredients())counts.merge(ingredient,1,Integer::sum);
            List<Ingredient> ingredients=counts.entrySet().stream().map(e->new Ingredient(e.getKey(),e.getValue())).toList();
            try{registerRecipe(new Recipe(recipe.identifier(),ingredients,new GameplayRuntime.ItemStack(recipe.result(),recipe.count(),0)));loaded++;}
            catch(IllegalStateException duplicate){ }
        }
        return loaded;
    }
    /** Crafts one recipe atomically: all ingredients must exist before any are consumed. */
    public synchronized boolean craft(UUID playerId,String recipeId){
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);Recipe recipe=recipes.get(recipeId);
        if(player==null||recipe==null)return false;
        Map<String,Integer> required=new HashMap<>();for(Ingredient i:recipe.ingredients())required.merge(i.identifier(),i.count(),Integer::sum);
        Map<String,Integer> available=new HashMap<>();for(var stack:player.inventory())if(stack!=null)available.merge(stack.identifier(),stack.count(),Integer::sum);
        for(var e:required.entrySet())if(available.getOrDefault(e.getKey(),0)<e.getValue())return false;
        // Snapshot is used for rollback if the output cannot fit.
        List<GameplayRuntime.ItemStack> before=player.inventory();
        for(var e:required.entrySet())if(!gameplay.removeItem(playerId,e.getKey(),e.getValue())){restore(playerId,before);return false;}
        if(!gameplay.addItem(playerId,recipe.result())){restore(playerId,before);return false;}
        return true;
    }
    private void restore(UUID playerId,List<GameplayRuntime.ItemStack> slots){for(int i=0;i<slots.size();i++)gameplay.setSlot(playerId,i,slots.get(i));}

    public void createObjective(String objective) {
        if (objective == null || objective.isBlank()) throw new IllegalArgumentException("Objective is required");
        if (scores.putIfAbsent(objective, new ConcurrentHashMap<>()) != null)
            throw new IllegalStateException("Objective already exists: " + objective);
    }
    public List<String> objectiveNames() { return scores.keySet().stream().sorted().toList(); }

    public void setScore(String objective,String entry,int score){
        if(objective==null||objective.isBlank()||entry==null||entry.isBlank())throw new IllegalArgumentException("Objective and entry are required");
        scores.computeIfAbsent(objective,k->new ConcurrentHashMap<>()).put(entry,score);
        for(var shown:displayedObjectives.entrySet())if(shown.getValue().equals(objective))scoreboardSink.display(shown.getKey(),objective,objective(objective));
    }
    public boolean removeScore(String objective,String entry){
        Map<String,Integer> values=scores.get(objective);if(values==null||values.remove(entry)==null)return false;
        for(var shown:displayedObjectives.entrySet())if(shown.getValue().equals(objective))scoreboardSink.remove(shown.getKey(),objective,entry);
        return true;
    }
    public boolean removeObjective(String objective){
        if(scores.remove(objective)==null)return false;
        for(var shown:new ArrayList<>(displayedObjectives.entrySet()))if(shown.getValue().equals(objective)){
            displayedObjectives.remove(shown.getKey(),objective);scoreboardSink.clear(shown.getKey(),objective);
        }
        return true;
    }
    public Map<String,Integer> objective(String objective){return Map.copyOf(scores.getOrDefault(objective,Map.of()));}
    public void displayObjective(UUID player,String objective){
        if(!scores.containsKey(objective))throw new IllegalArgumentException("Unknown objective "+objective);
        displayedObjectives.put(player,objective);scoreboardSink.display(player,objective,objective(objective));
    }
    public String displayedObjective(UUID player){return displayedObjectives.get(player);}
    public void clearObjective(UUID player){String old=displayedObjectives.remove(player);if(old!=null)scoreboardSink.clear(player,old);}

    public Form openForm(UUID player,int formId,String json){
        if(gameplay.player(player)==null||formId<0||json==null||json.length()>65536)throw new IllegalArgumentException("Invalid form");
        Form form=new Form(player,formId,json);forms.computeIfAbsent(player,k->new ConcurrentHashMap<>()).put(formId,form);formSender.accept(player,form);return form;
    }
    public Form consumeFormResponse(UUID player,int formId){
        Map<Integer,Form> playerForms=forms.get(player);if(playerForms==null)return null;
        Form form=playerForms.remove(formId);if(playerForms.isEmpty())forms.remove(player);return form;
    }
    public void closeForms(UUID player){forms.remove(player);}

    public void registerCommand(String name,List<String> aliases,String permission,
                                BiFunction<GameplayRuntime.PlayerSession,List<String>,CommandResult> handler){
        Command command=new Command(name,permission,handler);
        putCommand(name,command);for(String alias:aliases)putCommand(alias,command);
    }
    private void putCommand(String name,Command command){
        String key=name.toLowerCase(Locale.ROOT);if(key.isBlank()||commands.putIfAbsent(key,command)!=null)throw new IllegalStateException("Duplicate command "+name);
    }
    public CommandResult execute(UUID playerId,String label,List<String> args){
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);Command command=commands.get(label.toLowerCase(Locale.ROOT));
        if(player==null||command==null)return new CommandResult(false,"Unknown command");
        if(command.permission!=null&&!command.permission.isBlank()&&!player.hasPermission(command.permission))return new CommandResult(true,"You do not have permission.");
        return command.handler.apply(player,List.copyOf(args));
    }
    private record Command(String name,String permission,BiFunction<GameplayRuntime.PlayerSession,List<String>,CommandResult> handler){}
}
