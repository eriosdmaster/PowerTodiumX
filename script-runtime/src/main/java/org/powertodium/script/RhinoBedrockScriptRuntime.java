package org.powertodium.script;

import org.mozilla.javascript.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentHashMap;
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
        default Block blockAt(String dimension,int x,int y,int z){return null;}
        default boolean setBlockAt(String dimension,int x,int y,int z,String typeId){return false;}
        default Block resolveBlockPermutation(String dimension,String typeId,Map<String,Object> states){return null;}
        default boolean setBlockPermutationAt(String dimension,int x,int y,int z,String typeId,Map<String,Object> states){
            return states==null||states.isEmpty()?setBlockAt(dimension,x,y,z,typeId):false;
        }
        default boolean isChunkLoaded(String dimension,int x,int z){return true;}
        default int skyLightAt(String dimension,int x,int y,int z){return 0;}
        default int blockLightAt(String dimension,int x,int y,int z){return 0;}
        default Collection<Entity> entities(String dimension){return List.of();}
        default Entity spawnEntity(String dimension,String typeId,double x,double y,double z){return null;}
        default boolean spawnXp(String dimension,double x,double y,double z,int amount){return false;}
        default ExplosionResult createExplosion(String dimension,double x,double y,double z,double power,boolean breaksBlocks,String sourceEntityId){return null;}
        default BiomeSnapshot biomeAt(String dimension,int x,int z){return null;}
        default List<BiomeSnapshot> biomeTypes(){return List.of();}
        default String weather(String dimension){return "clear";}
        default boolean setWeather(String dimension,String weather,int durationTicks){return false;}
        default boolean damageEntity(String id,double amount,String cause){return false;}
        default Double entityHealth(String id){return null;}
        default boolean setEntityHealth(String id,double value){return false;}
        default Object entityComponentValue(String id,String componentId,String propertyId){return null;}
        default boolean setEntityComponentValue(String id,String componentId,String propertyId,Object value){return false;}
        default boolean navigateEntityTo(String id,int x,int y,int z,int maxDistance){return false;}
        default boolean stopEntityNavigation(String id){return false;}
        default boolean entityIsNavigating(String id){return false;}
        default boolean addEntityEffect(String id,String typeId,int durationTicks,int amplifier,boolean ambient,boolean showParticles){return false;}
        default EntityEffectSnapshot entityEffect(String id,String typeId){return null;}
        default List<EntityEffectSnapshot> entityEffects(String id){return List.of();}
        default boolean removeEntityEffect(String id,String typeId){return false;}
        default boolean removeEntity(String id){return false;}
        default boolean teleportEntity(String id,double x,double y,double z){return false;}
        default boolean teleportPlayer(Player player,double x,double y,double z){return false;}
        default Vector3Snapshot entityVelocity(String id){return new Vector3Snapshot(0,0,0);}
        default boolean applyEntityImpulse(String id,double x,double y,double z){return false;}
        default boolean clearEntityVelocity(String id){return false;}
        default boolean setPlayerHealth(Player player,double health){return false;}
        default boolean givePlayerItem(Player player,String typeId,int amount){return false;}
        default boolean setPlayerSlot(Player player,int slot,String typeId,int amount){return false;}
        default boolean removePlayerItem(Player player,String typeId,int amount){return false;}
        default List<Item> playerInventory(Player player){return List.of();}
        default List<Item> blockInventory(String dimension,int x,int y,int z){return List.of();}
        default int itemMaxDurability(String typeId){return 0;}
        default boolean createStructure(String id,String dimension,int fromX,int fromY,int fromZ,int toX,int toY,int toZ){return false;}
        default boolean placeStructure(String id,String dimension,int x,int y,int z,String rotation,String mirror){return false;}
        default boolean deleteStructure(String id,String dimension){return false;}
        default List<String> structureIds(String dimension){return List.of();}
        default Map<String,Object> itemComponents(String typeId){return Map.of();}
        default boolean setBlockInventorySlot(String dimension,int x,int y,int z,int slot,String typeId,int amount,int damage){return false;}
        default List<String> entityTags(String id){return List.of();}
        default boolean addEntityTag(String id,String tag){return false;}
        default boolean removeEntityTag(String id,String tag){return false;}
        default Object entityProperty(String id,String propertyId){return null;}
        default boolean setEntityProperty(String id,String propertyId,Object value){return false;}
        default Object resetEntityProperty(String id,String propertyId){return null;}
        default List<String> entityPropertyIds(String id){return List.of();}
        default boolean triggerEntityEvent(String id,String event){return false;}
        default Object entityDynamicProperty(String id,String propertyId){return null;}
        default boolean setEntityDynamicProperty(String id,String propertyId,Object value){return false;}
        default List<String> entityDynamicPropertyIds(String id){return List.of();}
        default void clearEntityDynamicProperties(String id){}
        default Object playerDynamicProperty(String id,String propertyId){return null;}
        default boolean setPlayerDynamicProperty(String id,String propertyId,Object value){return false;}
        default List<String> playerDynamicPropertyIds(String id){return List.of();}
        default void clearPlayerDynamicProperties(String id){}
        default Object worldDynamicProperty(String propertyId){return null;}
        default boolean setWorldDynamicProperty(String propertyId,Object value){return false;}
        default List<String> worldDynamicPropertyIds(){return List.of();}
        default void clearWorldDynamicProperties(){}
        default boolean openForm(String playerId,int formId,String json){return false;}
        default boolean spawnParticle(String dimension,String effectName,double x,double y,double z,String molangJson){return false;}
        default boolean playSound(String dimension,String soundId,double x,double y,double z,double volume,double pitch){return false;}
        default void stopSound(String soundId){}
        default void stopAllSounds(){}
        default WorldClockSnapshot worldClockState(String name){return null;}
        default boolean saveWorldClockState(String name,long time,boolean paused){return false;}
        default void retainWorldClockStates(Set<String> names){}
        default List<ScoreboardObjectiveSnapshot> scoreboardObjectives(){return List.of();}
        default ScoreboardObjectiveSnapshot scoreboardObjective(String id){return null;}
        default boolean addScoreboardObjective(String id,String displayName){return false;}
        default boolean removeScoreboardObjective(String id){return false;}
        default boolean registerScoreboardParticipant(String id,String displayName){return false;}
        default String scoreboardParticipantName(String id){return null;}
        default Set<String> scoreboardParticipantIds(){return Set.of();}
        default Integer scoreboardScore(String objectiveId,String participantId){return null;}
        default boolean setScoreboardScore(String objectiveId,String participantId,int score){return false;}
        default boolean removeScoreboardParticipant(String objectiveId,String participantId){return false;}
        default boolean removeScoreboardIdentity(String participantId){return false;}
        default String scoreboardDisplayObjective(String slot){return null;}
        default String scoreboardDisplaySortOrder(String slot){return null;}
        default String setScoreboardDisplayObjective(String slot,String objectiveId,String sortOrder){return null;}
        default String clearScoreboardDisplayObjective(String slot){return null;}
        void log(String level, String message);
    }
    public record Block(String typeId,int runtimeId,boolean solid,boolean air,Map<String,Object> states,List<String> tags) {
        public Block(String typeId,int runtimeId,boolean solid,boolean air){this(typeId,runtimeId,solid,air,Map.of(),List.of());}
        public Block {
            states=states==null?Map.of():Map.copyOf(states);
            tags=tags==null?List.of():List.copyOf(tags);
        }
    }
    public record Entity(String id,String typeId,double x,double y,double z,double health,double maxHealth,boolean player,List<String> families,List<String> tags,
                         Map<String,Map<String,Object>> components,Map<String,Double> attributes,List<String> componentGroups,double scale,double collisionWidth,double collisionHeight,Map<String,Object> properties) {
        public Entity(String id,String typeId,double x,double y,double z,double health,double maxHealth,boolean player) {
            this(id,typeId,x,y,z,health,maxHealth,player,List.of(),List.of(),Map.of(),Map.of(),List.of(),1.0,0.6,1.8,Map.of());
        }
        public Entity(String id,String typeId,double x,double y,double z,double health,double maxHealth,boolean player,List<String> families) {
            this(id,typeId,x,y,z,health,maxHealth,player,families,List.of(),Map.of(),Map.of(),List.of(),1.0,0.6,1.8,Map.of());
        }
        public Entity(String id,String typeId,double x,double y,double z,double health,double maxHealth,boolean player,List<String> families,List<String> tags) {
            this(id,typeId,x,y,z,health,maxHealth,player,families,tags,Map.of(),Map.of(),List.of(),1.0,0.6,1.8,Map.of());
        }
        public Entity {
            families=families==null?List.of():List.copyOf(families);tags=tags==null?List.of():List.copyOf(tags);
            components=components==null?Map.of():Map.copyOf(components);attributes=attributes==null?Map.of():Map.copyOf(attributes);
            componentGroups=componentGroups==null?List.of():List.copyOf(componentGroups);properties=properties==null?Map.of():Map.copyOf(properties);
        }
    }
    public record Item(String typeId,int amount,int slot,int maxAmount,int damage) {
        public Item(String typeId,int amount,int slot){this(typeId,amount,slot,64,0);}
        public Item {
            if(typeId==null||typeId.isBlank()||amount<1||slot<0||maxAmount<1||maxAmount>99||amount>maxAmount||damage<0)
                throw new IllegalArgumentException("Invalid script inventory item snapshot");
        }
    }
    public record ExplosionResult(int affectedBlocks,int damagedPlayers,int damagedEntities) {}
    public record Vector3Snapshot(double x,double y,double z) {}
    public record BiomeSnapshot(String id,double temperature,double downfall,List<String> tags){public BiomeSnapshot{tags=List.copyOf(tags);}}
    public record WorldClockSnapshot(long time,boolean paused) {}
    public record EntityEffectSnapshot(String typeId,int amplifier,int durationTicks,boolean ambient,boolean showParticles) {}
    public record ScoreboardObjectiveSnapshot(String id,String displayName,Map<String,Integer> scores) {
        public ScoreboardObjectiveSnapshot { scores=scores==null?Map.of():Map.copyOf(scores); }
    }
    public interface Player {
        String name();
        String id();
        void sendMessage(String message);
    }

    private final Host host;
    private final Queue<Task> tasks = new ConcurrentLinkedQueue<>();
    private final Set<Long> stoppedTasks = new HashSet<>();
    private final AtomicLong ids = new AtomicLong();
    private final List<String> modules = new ArrayList<>();
    private final Map<Path,Scriptable> moduleCache = new LinkedHashMap<>();
    private final Map<String,List<Function>> eventListeners = new HashMap<>();
    private final Map<String,Object> dynamicProperties = new HashMap<>();
    private final Map<String,Scriptable> dimensions = new HashMap<>();
    private final Map<String,ClockState> worldClocks = new LinkedHashMap<>();
    private final Map<Scriptable,Map<String,Object>> molangMaps=new IdentityHashMap<>();
    private enum FormKind { ACTION, MESSAGE, CUSTOM }
    private static final class FormBuilder {
        final FormKind kind;String title="",body="",button1="Yes",button2="No";
        final List<String> buttons=new ArrayList<>();
        final List<String> actionContent=new ArrayList<>();
        final List<String> controls=new ArrayList<>();String submitButton;
        FormBuilder(FormKind kind){this.kind=kind;}
    }
    private record PendingForm(Function resolve,Function reject,FormKind kind) {}
    private final Map<Scriptable,FormBuilder> formBuilders=new IdentityHashMap<>();
    private final Map<String,PendingForm> pendingForms=new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger nextFormId=new java.util.concurrent.atomic.AtomicInteger(1000);
    private static final class ClockMarker {
        final String name; final long time; final long period;
        ClockMarker(String name,long time,long period){this.name=name;this.time=time;this.period=period;}
    }
    private static final class ClockState {
        final String name; long time; boolean paused;
        final Map<String,ClockMarker> markers=new LinkedHashMap<>();
        ClockState(String name,long time){this.name=name;this.time=time;}
    }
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
        WorldClockSnapshot savedOverworld=host.worldClockState("minecraft:overworld");
        ClockState overworldClock=new ClockState("minecraft:overworld",savedOverworld==null?0:savedOverworld.time());
        if(savedOverworld!=null)overworldClock.paused=savedOverworld.paused();
        overworldClock.markers.put("minecraft:day",new ClockMarker("minecraft:day",0,24000));
        overworldClock.markers.put("minecraft:noon",new ClockMarker("minecraft:noon",6000,24000));
        overworldClock.markers.put("minecraft:sunset",new ClockMarker("minecraft:sunset",12000,24000));
        overworldClock.markers.put("minecraft:night",new ClockMarker("minecraft:night",13000,24000));
        overworldClock.markers.put("minecraft:midnight",new ClockMarker("minecraft:midnight",18000,24000));
        overworldClock.markers.put("minecraft:sunrise",new ClockMarker("minecraft:sunrise",23000,24000));
        worldClocks.put("minecraft:overworld",overworldClock);
        installSystem();
        installWorld();
        put(scope, "require", function(args -> {
            String module = args.length == 0 ? "" : Context.toString(args[0]);
            if ("@minecraft/server".equals(module)) return scope;
            if ("@minecraft/server-ui".equals(module)) return scope;
            throw new IllegalArgumentException("Unsupported behavior-pack module: " + module);
        }));
        put(scope, "TicksPerSecond", 20);
        put(scope, "TicksPerDay", 24000);
        put(scope, "MoonPhaseCount", 8);
        put(scope, "HudElementsCount", 13);
        put(scope, "HudVisibilityCount", 2);
        installValueTypes();
        installServerUiModule();
        Context.exit();
        context = null;
    }

    private Scriptable createFormBuilder(FormKind kind) {
        FormBuilder state=new FormBuilder(kind);Scriptable builder=object();formBuilders.put(builder,state);
        put(builder,"title",function(args -> {state.title=args.length==0?"":Context.toString(args[0]);return builder;}));
        if(kind==FormKind.ACTION||kind==FormKind.MESSAGE)put(builder,"body",function(args -> {state.body=args.length==0?"":Context.toString(args[0]);return builder;}));
        if(kind==FormKind.ACTION){
            put(builder,"header",function(args -> {state.actionContent.add("§l"+(args.length==0?"":Context.toString(args[0]))+"§r");return builder;}));
            put(builder,"label",function(args -> {state.actionContent.add(args.length==0?"":Context.toString(args[0]));return builder;}));
            put(builder,"divider",function(args -> {state.actionContent.add("§7────────────────────§r");return builder;}));
        }
        if(kind==FormKind.ACTION)put(builder,"button",function(args -> {
            if(args.length==0)throw new IllegalArgumentException("button requires text");
            StringBuilder button=new StringBuilder("{\"text\":").append(jsonQuote(Context.toString(args[0])));
            if(args.length>1&&args[1]!=null&&args[1]!=Undefined.instance){
                if(args[1] instanceof Scriptable image){
                    String type=stringOption(image,"type"),data=stringOption(image,"data");
                    if(type.isBlank())type="path";
                    button.append(",\"image\":{\"type\":").append(jsonQuote(type)).append(",\"data\":").append(jsonQuote(data)).append('}');
                }else button.append(",\"image\":{\"type\":\"path\",\"data\":").append(jsonQuote(Context.toString(args[1]))).append('}');
            }
            button.append('}');state.buttons.add(button.toString());return builder;
        }));
        if(kind==FormKind.MESSAGE){
            put(builder,"button1",function(args -> {state.button1=args.length==0?"":Context.toString(args[0]);return builder;}));
            put(builder,"button2",function(args -> {state.button2=args.length==0?"":Context.toString(args[0]);return builder;}));
        }
        if(kind==FormKind.CUSTOM){
            put(builder,"label",function(args -> {state.controls.add("{\"type\":\"label\",\"text\":"+jsonQuote(args.length==0?"":Context.toString(args[0]))+"}");return builder;}));
            put(builder,"header",function(args -> {state.controls.add("{\"type\":\"header\",\"text\":"+jsonQuote(args.length==0?"":Context.toString(args[0]))+"}");return builder;}));
            put(builder,"divider",function(args -> {state.controls.add("{\"type\":\"divider\"}");return builder;}));
            put(builder,"textField",function(args -> {
                String label=args.length>0?Context.toString(args[0]):"",placeholder=args.length>1?Context.toString(args[1]):"",value="";
                Scriptable options=args.length>2&&args[2] instanceof Scriptable optionObject?optionObject:null;
                if(options!=null)value=stringOption(options,"defaultValue");
                else if(args.length>2&&args[2]!=null&&args[2]!=Undefined.instance)value=Context.toString(args[2]);
                String tooltip=options==null?"":stringOption(options,"tooltip");
                String json="{\"type\":\"input\",\"text\":"+jsonQuote(label)+",\"placeholder\":"+jsonQuote(placeholder)+",\"default\":"+jsonQuote(value);
                if(!tooltip.isBlank())json+=",\"tooltip\":"+jsonQuote(tooltip);
                state.controls.add(json+"}");return builder;
            }));
            put(builder,"toggle",function(args -> {
                String label=args.length>0?Context.toString(args[0]):"";boolean value=false;String tooltip="";
                if(args.length>1&&args[1] instanceof Scriptable options){Object raw=ScriptableObject.getProperty(options,"defaultValue");if(raw!=Scriptable.NOT_FOUND)value=Context.toBoolean(raw);tooltip=stringOption(options,"tooltip");}
                else if(args.length>1&&args[1]!=null&&args[1]!=Undefined.instance)value=Context.toBoolean(args[1]);
                String json="{\"type\":\"toggle\",\"text\":"+jsonQuote(label)+",\"default\":"+value;
                if(!tooltip.isBlank())json+=",\"tooltip\":"+jsonQuote(tooltip);
                state.controls.add(json+"}");return builder;
            }));
            put(builder,"dropdown",function(args -> {
                if(args.length<2||!(args[1] instanceof Scriptable choices))throw new IllegalArgumentException("dropdown requires a label and options");
                String label=Context.toString(args[0]);int selected=0;String tooltip="";
                if(args.length>2&&args[2] instanceof Scriptable options){Object raw=ScriptableObject.getProperty(options,"defaultValueIndex");if(raw!=Scriptable.NOT_FOUND)selected=(int)Context.toNumber(raw);tooltip=stringOption(options,"tooltip");}
                else if(args.length>2&&args[2]!=null&&args[2]!=Undefined.instance)selected=(int)Context.toNumber(args[2]);
                List<String> options=new ArrayList<>();for(Object key:choices.getIds()){Object value=key instanceof Number n?ScriptableObject.getProperty(choices,n.intValue()):ScriptableObject.getProperty(choices,String.valueOf(key));options.add(Context.toString(value));}
                if(options.isEmpty())throw new IllegalArgumentException("dropdown requires at least one option");
                if(selected<0||selected>=options.size())throw new IllegalArgumentException("dropdown defaultValueIndex is out of range");
                String json="{\"type\":\"dropdown\",\"text\":"+jsonQuote(label)+",\"options\":"+jsonStringArray(options)+",\"default\":"+selected;
                if(!tooltip.isBlank())json+=",\"tooltip\":"+jsonQuote(tooltip);
                state.controls.add(json+"}");return builder;
            }));
            put(builder,"slider",function(args -> {
                if(args.length<3)throw new IllegalArgumentException("slider requires label, min and max");
                String label=Context.toString(args[0]);double min=Context.toNumber(args[1]),max=Context.toNumber(args[2]),step=1,selected=min;String tooltip="";
                if(args.length>3&&args[3] instanceof Scriptable options){
                    Object raw=ScriptableObject.getProperty(options,"valueStep");if(raw!=Scriptable.NOT_FOUND)step=Context.toNumber(raw);
                    raw=ScriptableObject.getProperty(options,"defaultValue");if(raw!=Scriptable.NOT_FOUND)selected=Context.toNumber(raw);
                    tooltip=stringOption(options,"tooltip");
                }else{
                    if(args.length>3&&args[3]!=null&&args[3]!=Undefined.instance)step=Context.toNumber(args[3]);
                    if(args.length>4&&args[4]!=null&&args[4]!=Undefined.instance)selected=Context.toNumber(args[4]);
                }
                if(!Double.isFinite(min)||!Double.isFinite(max)||min>max||!Double.isFinite(step)||step<=0||selected<min||selected>max)throw new IllegalArgumentException("Invalid slider range, valueStep or defaultValue");
                String json="{\"type\":\"slider\",\"text\":"+jsonQuote(label)+",\"min\":"+min+",\"max\":"+max+",\"step\":"+step+",\"default\":"+selected;
                if(!tooltip.isBlank())json+=",\"tooltip\":"+jsonQuote(tooltip);
                state.controls.add(json+"}");return builder;
            }));
            put(builder,"submitButton",function(args -> {
                if(args.length==0)throw new IllegalArgumentException("submitButton requires text");
                state.submitButton=Context.toString(args[0]);return builder;
            }));
            put(builder,"stepSlider",function(args -> {
                if(args.length<2||!(args[1] instanceof Scriptable choices))throw new IllegalArgumentException("stepSlider requires a label and steps");
                String label=Context.toString(args[0]);int selected=args.length>2?(int)Context.toNumber(args[2]):0;
                List<String> options=new ArrayList<>();for(Object key:choices.getIds()){Object value=key instanceof Number n?ScriptableObject.getProperty(choices,n.intValue()):ScriptableObject.getProperty(choices,String.valueOf(key));options.add(Context.toString(value));}
                state.controls.add("{\"type\":\"step_slider\",\"text\":"+jsonQuote(label)+",\"steps\":"+jsonStringArray(options)+",\"default\":"+selected+"}");return builder;
            }));
        }
        put(builder,"show",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable player))throw new IllegalArgumentException("show requires a Player");
            Object playerId=ScriptableObject.getProperty(player,"id");if(playerId==Scriptable.NOT_FOUND)throw new IllegalArgumentException("show requires a valid Player");
            String id=Context.toString(playerId);int formId=nextFormId.getAndIncrement();
            Object promiseValue=ScriptableObject.getProperty(scope,"Promise");
            if(!(promiseValue instanceof Function promiseConstructor))throw new IllegalStateException("Rhino Promise support is unavailable for server-ui");
            final Function[] callbacks=new Function[2];
            BaseFunction executor=new BaseFunction(){
                @Override public Object call(Context cx,Scriptable callScope,Scriptable thisObj,Object[] promiseArgs){
                    if(promiseArgs.length>0&&promiseArgs[0] instanceof Function resolve)callbacks[0]=resolve;
                    if(promiseArgs.length>1&&promiseArgs[1] instanceof Function reject)callbacks[1]=reject;
                    return Undefined.instance;
                }
            };
            Scriptable promise=promiseConstructor.construct(Context.getCurrentContext(),scope,new Object[]{executor});
            if(callbacks[0]==null||callbacks[1]==null)throw new IllegalStateException("Promise executor did not initialize");
            String key=id+":"+formId;pendingForms.put(key,new PendingForm(callbacks[0],callbacks[1],state.kind));
            if(!host.openForm(id,formId,buildFormJson(state))){
                pendingForms.remove(key);
                callbacks[1].call(Context.getCurrentContext(),scope,scope,new Object[]{new IllegalStateException("Could not open Bedrock form")});
            }
            return promise;
        }));
        return builder;
    }
    private Scriptable createMolangVariableMap() {
        Scriptable variables=object(),valuesObject=object();Map<String,Object> values=new LinkedHashMap<>();molangMaps.put(variables,values);put(variables,"__molangValues",valuesObject);
        put(variables,"setFloat",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("setFloat requires a variable name and value");
            String name=Context.toString(args[0]);double value=Context.toNumber(args[1]);if(!Double.isFinite(value))throw new IllegalArgumentException("Molang float must be finite");
            values.put(name,value);put(valuesObject,name,value);return Undefined.instance;
        }));
        put(variables,"setVector3",function(args -> {
            if(args.length<2||!(args[1] instanceof Scriptable vector))throw new IllegalArgumentException("setVector3 requires a vector");
            String name=Context.toString(args[0]);Map<String,Object> value=Map.of("x",coord(vector,"x"),"y",coord(vector,"y"),"z",coord(vector,"z"));values.put(name,value);put(valuesObject,name,value);return Undefined.instance;
        }));
        put(variables,"setColorRGB",function(args -> {
            if(args.length<2||!(args[1] instanceof Scriptable color))throw new IllegalArgumentException("setColorRGB requires a color");
            String name=Context.toString(args[0]);Map<String,Object> value=Map.of("red",coord(color,"red"),"green",coord(color,"green"),"blue",coord(color,"blue"));values.put(name,value);put(valuesObject,name,value);return Undefined.instance;
        }));
        put(variables,"setColorRGBA",function(args -> {
            if(args.length<2||!(args[1] instanceof Scriptable color))throw new IllegalArgumentException("setColorRGBA requires a color");
            String name=Context.toString(args[0]);Map<String,Object> value=Map.of("red",coord(color,"red"),"green",coord(color,"green"),"blue",coord(color,"blue"),"alpha",coord(color,"alpha"));values.put(name,value);put(valuesObject,name,value);return Undefined.instance;
        }));
        put(variables,"setSpeed",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("setSpeed requires a variable name and speed");
            double speed=Context.toNumber(args[1]);if(!Double.isFinite(speed))throw new IllegalArgumentException("Molang speed must be finite");
            String name=Context.toString(args[0]);values.put(name,speed);put(valuesObject,name,speed);return Undefined.instance;
        }));
        put(variables,"getFloat",function(args -> {
            if(args.length==0)return Undefined.instance;Object value=values.get(Context.toString(args[0]));return value instanceof Number?value:Undefined.instance;
        }));
        put(variables,"getSpeed",function(args -> {
            if(args.length==0)return Undefined.instance;Object value=values.get(Context.toString(args[0]));return value instanceof Number?value:Undefined.instance;
        }));
        put(variables,"getColorRGB",function(args -> {
            if(args.length==0)return Undefined.instance;Object value=values.get(Context.toString(args[0]));
            if(!(value instanceof Map<?,?> map)||!map.containsKey("red"))return Undefined.instance;
            Scriptable color=object();put(color,"red",map.get("red"));put(color,"green",map.get("green"));put(color,"blue",map.get("blue"));return color;
        }));
        put(variables,"getColorRGBA",function(args -> {
            if(args.length==0)return Undefined.instance;Object value=values.get(Context.toString(args[0]));
            if(!(value instanceof Map<?,?> map)||!map.containsKey("alpha"))return Undefined.instance;
            Scriptable color=object();put(color,"red",map.get("red"));put(color,"green",map.get("green"));put(color,"blue",map.get("blue"));put(color,"alpha",map.get("alpha"));return color;
        }));
        put(variables,"getVector3",function(args -> {
            if(args.length==0)return Undefined.instance;Object value=values.get(Context.toString(args[0]));
            if(!(value instanceof Map<?,?> map))return Undefined.instance;
            return vector(((Number)map.get("x")).doubleValue(),((Number)map.get("y")).doubleValue(),((Number)map.get("z")).doubleValue());
        }));
        return variables;
    }
    private String serializeMolangMap(Scriptable variables) {
        Object raw=ScriptableObject.getProperty(variables,"__molangValues");
        if(!(raw instanceof Scriptable values))throw new IllegalArgumentException("Expected a MolangVariableMap");
        StringBuilder json=new StringBuilder("{");boolean first=true;
        for(Object key:values.getIds()){
            Object value=key instanceof Number n?ScriptableObject.getProperty(values,n.intValue()):ScriptableObject.getProperty(values,String.valueOf(key));
            if(!first)json.append(',');first=false;json.append(jsonQuote(String.valueOf(key))).append(':').append(jsonValue(value));
        }
        return json.append('}').toString();
    }
    private static String jsonValue(Object value) {
        if(value==null)return "null";
        if(value instanceof String text)return jsonQuote(text);
        if(value instanceof Number number)return Double.isFinite(number.doubleValue())?number.toString():"null";
        if(value instanceof Boolean bool)return bool.toString();
        if(value instanceof Map<?,?> map){
            StringBuilder json=new StringBuilder("{");boolean first=true;
            for(Map.Entry<?,?> entry:map.entrySet()){if(!first)json.append(',');first=false;json.append(jsonQuote(String.valueOf(entry.getKey()))).append(':').append(jsonValue(entry.getValue()));}
            return json.append('}').toString();
        }
        return "null";
    }

    private void installServerUiModule() {
        Scriptable cancelationReasons=object();put(cancelationReasons,"UserBusy","UserBusy");put(cancelationReasons,"UserClosed","UserClosed");
        put(scope,"FormCancelationReason",cancelationReasons);
        put(scope,"ActionFormData",function(args -> createFormBuilder(FormKind.ACTION)));
        put(scope,"MessageFormData",function(args -> createFormBuilder(FormKind.MESSAGE)));
        put(scope,"ModalFormData",function(args -> createFormBuilder(FormKind.CUSTOM)));
    }
    private String buildFormJson(FormBuilder state) {
        StringBuilder json=new StringBuilder();
        if(state.kind==FormKind.ACTION){
            String content=state.body;if(!state.actionContent.isEmpty())content+=(content.isBlank()?"":"\n")+String.join("\n",state.actionContent);json.append("{\"type\":\"form\",\"title\":").append(jsonQuote(state.title)).append(",\"content\":").append(jsonQuote(content)).append(",\"buttons\":[");
            for(int i=0;i<state.buttons.size();i++){if(i>0)json.append(',');json.append(state.buttons.get(i));}
            return json.append("]}").toString();
        }
        if(state.kind==FormKind.MESSAGE)return "{\"type\":\"modal\",\"title\":"+jsonQuote(state.title)+",\"content\":"+jsonQuote(state.body)+",\"button1\":"+jsonQuote(state.button1)+",\"button2\":"+jsonQuote(state.button2)+"}";
        String customJson="{\"type\":\"custom_form\",\"title\":"+jsonQuote(state.title)+",\"content\":["+String.join(",",state.controls)+"]";if(state.submitButton!=null)customJson+=",\"submitButton\":"+jsonQuote(state.submitButton);return customJson+"}";
    }
    private static String jsonQuote(String value) {
        StringBuilder out=new StringBuilder("\"");
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            switch(c){case '"'->out.append("\\\"");case '\\'->out.append("\\\\");case '\n'->out.append("\n");case '\r'->out.append("\\r");case '\t'->out.append("\\t");default->{if(c<0x20)out.append(String.format("\\u%04x",(int)c));else out.append(c);}}
        }
        return out.append('"').toString();
    }
    private static String jsonStringArray(List<String> values) {
        List<String> quoted=new ArrayList<>();for(String value:values)quoted.add(jsonQuote(value));return "["+String.join(",",quoted)+"]";
    }
    private static void processPromiseJobs(Context context) {
        try{Context.class.getMethod("processMicrotasks").invoke(context);}
        catch(ReflectiveOperationException ignored){}
    }

    public void cancelPendingForms(String playerId) {
        String prefix=playerId+":";
        for(String key:new ArrayList<>(pendingForms.keySet())){
            if(!key.startsWith(prefix))continue;
            PendingForm pending=pendingForms.remove(key);if(pending==null)continue;
            Context cx=Context.enter();
            try{
                Scriptable response=object();put(response,"canceled",true);put(response,"selection",Undefined.instance);put(response,"formValues",Undefined.instance);put(response,"cancelationReason","UserClosed");
                pending.resolve().call(cx,scope,scope,new Object[]{response});
                processPromiseJobs(cx);
            }catch(Exception error){log("WARN","Could not cancel pending form: "+error.getMessage());}
            finally{Context.exit();}
        }
    }

    public void handleFormResponse(String playerId,int formId,String responseJson) {
        PendingForm pending=pendingForms.remove(playerId+":"+formId);if(pending==null)return;
        Context cx=Context.enter();
        try{
            Scriptable response=object();boolean cancelled=responseJson==null||responseJson.equals("null");
            put(response,"canceled",cancelled);
            if(cancelled){put(response,"selection",Undefined.instance);put(response,"formValues",Undefined.instance);put(response,"cancelationReason","UserClosed");}
            else{
                Object jsonObject=ScriptableObject.getProperty(scope,"JSON");
                Function parse=(Function)ScriptableObject.getProperty((Scriptable)jsonObject,"parse");
                Object parsed=parse.call(cx,scope,(Scriptable)jsonObject,new Object[]{responseJson});
                if(pending.kind()==FormKind.CUSTOM)put(response,"formValues",parsed);
                else put(response,"selection",parsed);
            }
            pending.resolve().call(cx,scope,scope,new Object[]{response});
            processPromiseJobs(cx);
        }catch(Exception error){
            pending.reject().call(cx,scope,scope,new Object[]{error});
        }finally{Context.exit();}
    }

    private void installValueTypes() {
        Scriptable vector3=object();
        put(vector3,"create",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable value))throw new IllegalArgumentException("Vector3.create requires a vector");
            return vector(coord(value,"x"),coord(value,"y"),coord(value,"z"));
        }));
        put(vector3,"add",function(args -> vector3Binary(args,(a,b)->a+b)));
        put(vector3,"subtract",function(args -> vector3Binary(args,(a,b)->a-b)));
        put(vector3,"multiply",function(args -> vector3Binary(args,(a,b)->a*b)));
        put(vector3,"divide",function(args -> vector3Binary(args,(a,b)->{if(b==0)throw new IllegalArgumentException("Vector3 division by zero");return a/b;})));
        put(vector3,"scale",function(args -> vector3Scale(args)));
        put(vector3,"min",function(args -> vector3Binary(args,Math::min)));
        put(vector3,"max",function(args -> vector3Binary(args,Math::max)));
        put(vector3,"floor",function(args -> vector3Round(args,Math::floor)));
        put(vector3,"ceil",function(args -> vector3Round(args,Math::ceil)));
        put(vector3,"round",function(args -> vector3Round(args,Math::round)));
        put(vector3,"magnitude",function(args -> vector3Magnitude(args,false)));
        put(vector3,"magnitudeSquared",function(args -> vector3Magnitude(args,true)));
        put(vector3,"distance",function(args -> vector3Distance(args,false)));
        put(vector3,"distanceSquared",function(args -> vector3Distance(args,true)));
        put(vector3,"dot",function(args -> vector3Dot(args)));
        put(vector3,"cross",function(args -> vector3Cross(args)));
        put(vector3,"equals",function(args -> vector3Equals(args)));
        put(vector3,"lerp",function(args -> vector3Lerp(args)));
        put(vector3,"normalize",function(args -> {
            Scriptable a=requireVector(args,0);double x=coord(a,"x"),y=coord(a,"y"),z=coord(a,"z"),m=Math.sqrt(x*x+y*y+z*z);
            return m==0?vector(0,0,0):vector(x/m,y/m,z/m);
        }));
        put(vector3,"ZERO",vector(0,0,0));put(vector3,"ONE",vector(1,1,1));
        put(vector3,"UP",vector(0,1,0));put(vector3,"DOWN",vector(0,-1,0));
        put(vector3,"NORTH",vector(0,0,-1));put(vector3,"SOUTH",vector(0,0,1));
        put(vector3,"EAST",vector(1,0,0));put(vector3,"WEST",vector(-1,0,0));
        put(scope,"Vector3",vector3);
        Scriptable blockPermutationApi=object();
        put(blockPermutationApi,"resolve",function(args -> {
            if(args.length==0)throw new IllegalArgumentException("BlockPermutation.resolve requires a block type");
            String typeId=Context.toString(args[0]);if(!typeId.contains(":"))typeId="minecraft:"+typeId;
            Map<String,Object> states=args.length>1&&args[1] instanceof Scriptable values?scriptObjectMap(values):Map.of();
            Block resolved=host.resolveBlockPermutation("minecraft:overworld",typeId,states);
            if(resolved==null)throw new IllegalArgumentException("Unknown block permutation: "+typeId);
            return blockPermutation("minecraft:overworld",resolved);
        }));
        put(scope,"BlockPermutation",blockPermutationApi);
        put(scope,"MolangVariableMap",function(args -> createMolangVariableMap()));
        Scriptable effectTypes=object();
        Map<String,String> effectNames=Map.ofEntries(Map.entry("Speed","speed"),Map.entry("Slowness","slowness"),Map.entry("Haste","haste"),Map.entry("MiningFatigue","mining_fatigue"),Map.entry("Strength","strength"),Map.entry("InstantHealth","instant_health"),Map.entry("InstantDamage","instant_damage"),Map.entry("JumpBoost","jump_boost"),Map.entry("Nausea","nausea"),Map.entry("Regeneration","regeneration"),Map.entry("Resistance","resistance"),Map.entry("FireResistance","fire_resistance"),Map.entry("WaterBreathing","water_breathing"),Map.entry("Invisibility","invisibility"),Map.entry("Blindness","blindness"),Map.entry("NightVision","night_vision"),Map.entry("Hunger","hunger"),Map.entry("Weakness","weakness"),Map.entry("Poison","poison"),Map.entry("Wither","wither"),Map.entry("HealthBoost","health_boost"),Map.entry("Absorption","absorption"),Map.entry("Saturation","saturation"),Map.entry("Levitation","levitation"),Map.entry("FatalPoison","fatal_poison"),Map.entry("ConduitPower","conduit_power"),Map.entry("SlowFalling","slow_falling"),Map.entry("BadOmen","bad_omen"),Map.entry("HeroOfTheVillage","village_hero"),Map.entry("Darkness","darkness"));
        effectNames.forEach((name,id)->put(effectTypes,name,"minecraft:"+id));put(scope,"EffectTypes",effectTypes);


        Scriptable vector2=object();
        put(vector2,"create",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable v))throw new IllegalArgumentException("Vector2.create requires a vector");
            return vector2(coord(v,"x"),coord(v,"y"));
        }));
        put(vector2,"add",function(args -> vector2Binary(args,(a,b)->a+b)));
        put(vector2,"subtract",function(args -> vector2Binary(args,(a,b)->a-b)));
        put(vector2,"scale",function(args -> {Scriptable a=requireVector(args,0);double n=Context.toNumber(args[1]);return vector2(coord(a,"x")*n,coord(a,"y")*n);}));
        put(vector2,"min",function(args -> vector2Binary(args,Math::min)));
        put(vector2,"max",function(args -> vector2Binary(args,Math::max)));
        put(vector2,"floor",function(args -> vector2Round(args,Math::floor)));
        put(vector2,"ceil",function(args -> vector2Round(args,Math::ceil)));
        put(vector2,"round",function(args -> vector2Round(args,Math::round)));
        put(vector2,"magnitude",function(args -> {Scriptable a=requireVector(args,0);return Math.hypot(coord(a,"x"),coord(a,"y"));}));
        put(vector2,"distance",function(args -> {Scriptable a=requireVector(args,0),b=requireVector(args,1);return Math.hypot(coord(a,"x")-coord(b,"x"),coord(a,"y")-coord(b,"y"));}));
        put(vector2,"dot",function(args -> {Scriptable a=requireVector(args,0),b=requireVector(args,1);return coord(a,"x")*coord(b,"x")+coord(a,"y")*coord(b,"y");}));
        put(vector2,"normalize",function(args -> {Scriptable a=requireVector(args,0);double x=coord(a,"x"),y=coord(a,"y"),m=Math.hypot(x,y);return m==0?vector2(0,0):vector2(x/m,y/m);}));
        put(vector2,"ZERO",vector2(0,0));put(vector2,"ONE",vector2(1,1));
        put(scope,"Vector2",vector2);

        put(scope,"Direction",enumObject("Down","Up","North","South","West","East"));
        put(scope,"GameMode",enumObject("Survival","Creative","Adventure","Spectator"));
        put(scope,"Difficulty",enumObject("Peaceful","Easy","Normal","Hard"));
        put(scope,"WeatherType",enumObject("Clear","Rain","Thunder"));
        put(scope,"MoonPhase",enumObject("NewMoon","WaningCrescent","FirstQuarter","WaningGibbous","FullMoon","WaxingGibbous","LastQuarter","WaxingCrescent"));
        put(scope,"EquipmentSlot",enumObject("Head","Chest","Legs","Feet","Mainhand","Offhand"));
        put(scope,"EntityDamageCause",enumObject("anvil","blockExplosion","campfire","charging","contact","drowning","entityAttack","entityExplosion","fall","fallingBlock","fire","fireTick","fireworks","flyIntoWall","freezing","lava","lightning","maceSmash","magic","magma","none","override","piston","projectile","ramAttack","selfDestruct","sonicBoom","soulCampfire","stalactite","stalagmite","starve","suffocation","temperature","thorns","void","wither"));
        put(scope,"EntityHealCause",enumPairs("Heal","Heal","Regeneration","Regeneration","SelfHeal","SelfHeal","TotemOfUndying","TotemOfUndying"));
        put(scope,"ItemLockMode",enumObject("none","inventory","slot"));
        put(scope,"InputPermissionCategory",enumObject("Camera","Movement","Jump","Sneak","Mount","Dismount"));
        put(scope,"BlockComponentTypes",enumPairs("Inventory","minecraft:inventory","FluidContainer","minecraft:fluid_container","Piston","minecraft:piston","Sign","minecraft:sign","RecordPlayer","minecraft:record_player","CraftingTable","minecraft:crafting_table","Cauldron","minecraft:cauldron","Waterlogged","minecraft:waterlogged"));
        put(scope,"EntityComponentTypes",enumPairs("TypeFamily","minecraft:type_family","Health","minecraft:health","Inventory","minecraft:inventory","Equippable","minecraft:equippable","Movement","minecraft:movement","Rideable","minecraft:rideable","Tameable","minecraft:tameable","Variant","minecraft:variant","SkinId","minecraft:skin_id","Scale","minecraft:scale","OnFire","minecraft:onfire","Projectile","minecraft:projectile","NavigationWalk","minecraft:navigation.walk","Breathable","minecraft:breathable","DamageSensor","minecraft:damage_sensor","Nameable","minecraft:nameable","CollisionBox","minecraft:collision_box","Pushable","minecraft:pushable","KnockbackResistance","minecraft:knockback_resistance","CanClimb","minecraft:can_climb","CanFly","minecraft:can_fly","CanSwim","minecraft:can_swim","IsBaby","minecraft:is_baby","IsSitting","minecraft:is_sitting","IsTamed","minecraft:is_tamed"));
        put(scope,"ItemComponentTypes",enumPairs("Durability","minecraft:durability","Enchantable","minecraft:enchantable","Food","minecraft:food","Cooldown","minecraft:cooldown","Dyeable","minecraft:dyeable","Repairable","minecraft:repairable","Stack","minecraft:stack","Potion","minecraft:potion","Wearable","minecraft:wearable"));
        put(scope,"TicksPerSecond",20);put(scope,"TicksPerDay",24000);put(scope,"MoonPhaseCount",8);
        put(scope,"HudElementsCount",13);put(scope,"HudVisibilityCount",2);
    }

    private interface DoubleBinary { double apply(double a,double b); }
    private interface DoubleUnary { double apply(double value); }
    private Scriptable requireVector(Object[] args,int index) {
        if(args.length<=index||!(args[index] instanceof Scriptable value))throw new IllegalArgumentException("Expected Vector3 argument at index "+index);
        return value;
    }
    private Object vector3Binary(Object[] args,DoubleBinary operation) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);
        return vector(operation.apply(coord(a,"x"),coord(b,"x")),operation.apply(coord(a,"y"),coord(b,"y")),operation.apply(coord(a,"z"),coord(b,"z")));
    }
    private Object vector3Scale(Object[] args) {
        Scriptable a=requireVector(args,0);double n=Context.toNumber(args[1]);
        return vector(coord(a,"x")*n,coord(a,"y")*n,coord(a,"z")*n);
    }
    private Object vector3Round(Object[] args,DoubleUnary operation) {
        Scriptable a=requireVector(args,0);return vector(operation.apply(coord(a,"x")),operation.apply(coord(a,"y")),operation.apply(coord(a,"z")));
    }
    private double vector3Magnitude(Object[] args,boolean squared) {
        Scriptable a=requireVector(args,0);double x=coord(a,"x"),y=coord(a,"y"),z=coord(a,"z"),v=x*x+y*y+z*z;return squared?v:Math.sqrt(v);
    }
    private double vector3Distance(Object[] args,boolean squared) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);double x=coord(a,"x")-coord(b,"x"),y=coord(a,"y")-coord(b,"y"),z=coord(a,"z")-coord(b,"z"),v=x*x+y*y+z*z;return squared?v:Math.sqrt(v);
    }
    private double vector3Dot(Object[] args) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);return coord(a,"x")*coord(b,"x")+coord(a,"y")*coord(b,"y")+coord(a,"z")*coord(b,"z");
    }
    private Object vector3Cross(Object[] args) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);
        return vector(coord(a,"y")*coord(b,"z")-coord(a,"z")*coord(b,"y"),coord(a,"z")*coord(b,"x")-coord(a,"x")*coord(b,"z"),coord(a,"x")*coord(b,"y")-coord(a,"y")*coord(b,"x"));
    }
    private boolean vector3Equals(Object[] args) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);
        return coord(a,"x")==coord(b,"x")&&coord(a,"y")==coord(b,"y")&&coord(a,"z")==coord(b,"z");
    }
    private Object vector3Lerp(Object[] args) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);double t=Context.toNumber(args[2]);
        return vector(coord(a,"x")+(coord(b,"x")-coord(a,"x"))*t,coord(a,"y")+(coord(b,"y")-coord(a,"y"))*t,coord(a,"z")+(coord(b,"z")-coord(a,"z"))*t);
    }
    private Scriptable vector2(double x,double y) { Scriptable value=object();put(value,"x",x);put(value,"y",y);return value; }
    private Object vector2Binary(Object[] args,DoubleBinary operation) {
        Scriptable a=requireVector(args,0),b=requireVector(args,1);return vector2(operation.apply(coord(a,"x"),coord(b,"x")),operation.apply(coord(a,"y"),coord(b,"y")));
    }
    private Object vector2Round(Object[] args,DoubleUnary operation) {
        Scriptable a=requireVector(args,0);return vector2(operation.apply(coord(a,"x")),operation.apply(coord(a,"y")));
    }
    private Scriptable enumObject(String... values) {
        Scriptable result=object();for(String value:values)put(result,value,value);return result;
    }
    private Scriptable enumPairs(String... pairs) {
        if((pairs.length&1)!=0)throw new IllegalArgumentException("Enum pairs must contain key/value pairs");
        Scriptable result=object();for(int i=0;i<pairs.length;i+=2)put(result,pairs[i],pairs[i+1]);return result;
    }

    private void installSystem() {
        Scriptable system = object();
        Scriptable systemBefore=object();
        put(systemBefore,"startup",signal("system.beforeEvents.startup"));
        put(system,"beforeEvents",systemBefore);
        put(system, "currentTick", 0);
        put(system, "run", function(args -> schedule(args, 0, 0)));
        put(system, "runTimeout", function(args -> schedule(args, (int) number(args, 1, 1), 0)));
        put(system, "runInterval", function(args -> schedule(args, (int) number(args, 1, 1), Math.max(1, (int) number(args, 1, 1)))));
        put(system, "clearRun", function(args -> {
            if (args.length > 0) {
                long id=(long)Context.toNumber(args[0]);tasks.removeIf(task -> task.id == id);stoppedTasks.add(id);
            }
            return Undefined.instance;
        }));
        put(system, "clearJob", function(args -> {
            if(args.length>0){long id=(long)Context.toNumber(args[0]);tasks.removeIf(task->task.id==id);stoppedTasks.add(id);}
            return Undefined.instance;
        }));
        put(system, "runJob", function(args -> scheduleJob(args)));
        put(scope, "system", system);
    }

    private Scriptable wrapBiome(BiomeSnapshot biome){
        Scriptable value=object();put(value,"id",biome.id());put(value,"temperature",biome.temperature());put(value,"downfall",biome.downfall());
        put(value,"getTags",function(args -> stringArray(biome.tags())));
        put(value,"hasTag",function(args -> args.length>0&&biome.tags().contains(Context.toString(args[0]))));
        return value;
    }

    private Scriptable structureManager(){
        Scriptable manager=object();
        put(manager,"getWorldStructureIds",function(args -> stringArray(host.structureIds("minecraft:overworld"))));
        put(manager,"createFromWorld",function(args -> {
            if(args.length<4||!(args[2] instanceof Scriptable from)||!(args[3] instanceof Scriptable to))throw new IllegalArgumentException("createFromWorld requires id, dimension, from and to");
            String id=Context.toString(args[0]),dimension=Context.toString(args[1]);
            return host.createStructure(id,dimension,(int)Math.floor(coord(from,"x")),(int)Math.floor(coord(from,"y")),(int)Math.floor(coord(from,"z")),(int)Math.floor(coord(to,"x")),(int)Math.floor(coord(to,"y")),(int)Math.floor(coord(to,"z")));
        }));
        put(manager,"place",function(args -> {
            if(args.length<3||!(args[2] instanceof Scriptable location))throw new IllegalArgumentException("place requires id, dimension and location");
            String id=Context.toString(args[0]),dimension=Context.toString(args[1]);Scriptable options=args.length>3&&args[3] instanceof Scriptable value?value:null;
            String rotation=options==null?"0":stringOption(options,"rotation"),mirror=options==null?"none":stringOption(options,"mirror");if(rotation.isBlank())rotation="0";if(mirror.isBlank())mirror="none";
            return host.placeStructure(id,dimension,(int)Math.floor(coord(location,"x")),(int)Math.floor(coord(location,"y")),(int)Math.floor(coord(location,"z")),rotation,mirror);
        }));
        put(manager,"delete",function(args -> args.length>0&&host.deleteStructure(Context.toString(args[0]),"minecraft:overworld")));
        put(manager,"get",function(args -> {if(args.length==0)return null;String id=Context.toString(args[0]);return host.structureIds("minecraft:overworld").contains(id)?structureDescriptor(id):null;}));
        return manager;
    }
    private Scriptable structureDescriptor(String id){Scriptable value=object();put(value,"id",id);return value;}

    private void installWorld() {
        Scriptable world = object();
        Scriptable after = object();
        Scriptable before = object();
        put(after, "worldLoad", signal("afterEvents.worldLoad"));
        put(after,"worldClockOnPaused",signal("afterEvents.worldClockOnPaused"));
        put(after,"worldClockOnResumed",signal("afterEvents.worldClockOnResumed"));
        put(after,"worldClockOnTimeMarker",signal("afterEvents.worldClockOnTimeMarker"));
        put(after,"worldClockOnTimeModified",signal("afterEvents.worldClockOnTimeModified"));
        put(after, "playerSpawn", signal("afterEvents.playerSpawn"));
        put(after,"playerJoin",signal("afterEvents.playerJoin"));
        put(after,"playerLeave",signal("afterEvents.playerLeave"));
        put(after,"chatSend",signal("afterEvents.chatSend"));
        put(after,"explosion",signal("afterEvents.explosion"));
        put(after,"playerBreakBlock",signal("afterEvents.playerBreakBlock"));
        put(after,"playerPlaceBlock",signal("afterEvents.playerPlaceBlock"));
        put(after,"playerHotbarSelectedSlotChange",signal("afterEvents.playerHotbarSelectedSlotChange"));
        put(after, "entitySpawn", signal("afterEvents.entitySpawn"));
        put(after, "entityDie", signal("afterEvents.entityDie"));
        put(after, "entityRemove", signal("afterEvents.entityRemove"));
        put(after, "itemDrop", signal("afterEvents.itemDrop"));
        put(after, "itemPickup", signal("afterEvents.itemPickup"));
        put(after, "entityHurt", signal("afterEvents.entityHurt"));
        put(before, "chatSend", signal("beforeEvents.chatSend"));
        put(before,"explosion",signal("beforeEvents.explosion"));
        put(before,"entityHurt",signal("beforeEvents.entityHurt"));
        put(before,"playerBreakBlock",signal("beforeEvents.playerBreakBlock"));
        put(before,"playerPlaceBlock",signal("beforeEvents.playerPlaceBlock"));
        put(before,"playerLeave",signal("beforeEvents.playerLeave"));
        put(before,"worldClockOnRestart",signal("beforeEvents.worldClockOnRestart"));
        put(world, "afterEvents", after);
        put(world, "beforeEvents", before);
        put(world,"structureManager",structureManager());
        put(world, "getAllPlayers", function(args -> players()));
        put(world,"getClock",function(args -> {
            if(args.length==0)throw new IllegalArgumentException("getClock requires a clock name");
            String name=Context.toString(args[0]);ClockState state=worldClocks.get(name);
            if(state==null)throw new IllegalArgumentException("WorldClockNotFoundError: "+name);
            return wrapClock(state);
        }));
        put(world, "getEntity", function(args -> args.length == 0 ? null : entityById(Context.toString(args[0]))));
        put(world, "getDimension", function(args -> {
            String dimension = args.length == 0 ? "overworld" : Context.toString(args[0]);
            String id = dimension.startsWith("minecraft:") ? dimension : "minecraft:" + dimension;
            if (!Set.of("minecraft:overworld", "minecraft:nether", "minecraft:the_end").contains(id))
                throw new IllegalArgumentException("Unknown dimension: " + dimension);
            return dimensions.computeIfAbsent(id, this::createDimension);
        }));
        put(world, "getPlayers", function(args -> filterPlayers(players(), args.length == 0 ? null : args[0])));
        put(world, "sendMessage", function(args -> {
            String message = args.length == 0 ? "" : Context.toString(args[0]);
            for (Player player : host.players()) player.sendMessage(message);
            return Undefined.instance;
        }));
        put(world, "getDynamicProperty", function(args -> {
            if(args.length==0)return Undefined.instance;
            String key=Context.toString(args[0]);Object value=host.worldDynamicProperty(key);
            if(value==null)value=dynamicProperties.get(key);
            if(value instanceof Map<?,?> map)return vector(((Number)map.get("x")).doubleValue(),((Number)map.get("y")).doubleValue(),((Number)map.get("z")).doubleValue());
            return value==null?Undefined.instance:value;
        }));
        put(world, "setDynamicProperty", function(args -> {
            if (args.length < 2) throw new IllegalArgumentException("setDynamicProperty requires an identifier and value");
            String key = Context.toString(args[0]);
            Object value = args[1];
            Object stored=toJavaValue(value);
            if(stored instanceof Map<?,?> map&&!(map.get("x") instanceof Number&&map.get("y") instanceof Number&&map.get("z") instanceof Number))
                throw new IllegalArgumentException("Dynamic property objects must be Vector3 values");
            if(!(stored==null||stored instanceof String||stored instanceof Number||stored instanceof Boolean||stored instanceof Map<?,?>))
                throw new IllegalArgumentException("Dynamic property value must be a string, number, boolean, Vector3 or undefined");
            if(!host.setWorldDynamicProperty(key,stored)){
                if(stored==null)dynamicProperties.remove(key);else dynamicProperties.put(key,stored);
            }
            return Undefined.instance;
        }));
        put(world, "getDynamicPropertyIds", function(args -> {
            LinkedHashSet<String> all=new LinkedHashSet<>(host.worldDynamicPropertyIds());all.addAll(dynamicProperties.keySet());
            Scriptable ids = Context.getCurrentContext().newArray(scope, all.size()); int i = 0;
            for (String key : all) ids.put(i++, ids, key);
            return ids;
        }));
        put(world, "getDynamicPropertyTotalByteCount", function(args -> {
            Map<String,Object> values=new LinkedHashMap<>();
            for(String key:host.worldDynamicPropertyIds())values.put(key,host.worldDynamicProperty(key));
            values.putAll(dynamicProperties);
            int total=0;
            for(Map.Entry<String,Object> entry:values.entrySet()){
                total+=entry.getKey().getBytes(java.nio.charset.StandardCharsets.UTF_8).length+1;
                Object value=entry.getValue();
                if(value instanceof String text)total+=text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                else if(value instanceof Boolean)total+=1;
                else if(value instanceof Number)total+=8;
                else if(value instanceof Map<?,?>)total+=24;
            }
            return total;
        }));
        put(world, "clearDynamicProperties", function(args -> { dynamicProperties.clear();host.clearWorldDynamicProperties();return Undefined.instance; }));
        put(world, "getAbsoluteTime", function(args -> worldClocks.get("minecraft:overworld").time));
        put(world, "setAbsoluteTime", function(args -> {
            if(args.length==0)throw new IllegalArgumentException("setAbsoluteTime requires a tick value");
            long value=(long)Context.toNumber(args[0]);if(value<0)throw new IllegalArgumentException("Absolute time cannot be negative");
            setClockTime(worldClocks.get("minecraft:overworld"),value,true);return Undefined.instance;
        }));
        put(world, "getDay", function(args -> Math.floor(worldClocks.get("minecraft:overworld").time / 24000.0)));
        put(world, "getTimeOfDay", function(args -> Math.floorMod(worldClocks.get("minecraft:overworld").time,24000)));
        put(world, "setTimeOfDay", function(args -> {
            if(args.length==0)throw new IllegalArgumentException("setTimeOfDay requires a time value");
            long value=(long)Context.toNumber(args[0]);if(value<0||value>=24000)throw new IllegalArgumentException("Time of day must be between 0 and 23999");
            long current=worldClocks.get("minecraft:overworld").time;setClockTime(worldClocks.get("minecraft:overworld"),(long)Math.floor(current/24000.0)*24000+value,true);return Undefined.instance;
        }));
        put(world, "getMoonPhase", function(args -> {
            String[] phases={"FullMoon","WaningGibbous","LastQuarter","WaningCrescent","NewMoon","WaxingCrescent","FirstQuarter","WaxingGibbous"};
            int day=(int)Math.floor(worldClocks.get("minecraft:overworld").time/24000.0);return phases[Math.floorMod(day,8)];
        }));
        put(world, "setDynamicProperties", function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable values))throw new IllegalArgumentException("setDynamicProperties requires an object");
            for(Object id:values.getIds()){
                String key=String.valueOf(id);Object value=ScriptableObject.getProperty(values,key);
                Object stored=toJavaValue(value);
                if(stored instanceof Map<?,?> map&&!(map.get("x") instanceof Number&&map.get("y") instanceof Number&&map.get("z") instanceof Number))
                    throw new IllegalArgumentException("Dynamic property objects must be Vector3 values");
                if(!(stored==null||stored instanceof String||stored instanceof Number||stored instanceof Boolean||stored instanceof Map<?,?>))
                    throw new IllegalArgumentException("Unsupported dynamic property value for "+key);
                if(!host.setWorldDynamicProperty(key,stored)){
                    if(stored==null)dynamicProperties.remove(key);else dynamicProperties.put(key,stored);
                }
            }
            return Undefined.instance;
        }));
        put(world,"scoreboard",scoreboard());
        Scriptable displaySlots=object();put(displaySlots,"List","list");put(displaySlots,"Sidebar","sidebar");put(displaySlots,"BelowName","belowname");put(scope,"DisplaySlotId",displaySlots);
        Scriptable sortOrders=object();put(sortOrders,"Ascending","ascending");put(sortOrders,"Descending","descending");put(scope,"ObjectiveSortOrder",sortOrders);
        put(scope, "world", world);
        put(scope, "Minecraft", object());
    }

    private String scoreboardParticipantId(Object participant) {
        if(participant instanceof Scriptable value){
            Object id=ScriptableObject.getProperty(value,"id");
            if(id!=Scriptable.NOT_FOUND)return Context.toString(id);
        }
        return Context.toString(participant);
    }
    private String scoreboardParticipantDisplayName(Object participant,String fallback) {
        if(participant instanceof Scriptable value){
            Object displayName=ScriptableObject.getProperty(value,"displayName");
            if(displayName!=Scriptable.NOT_FOUND&&displayName!=null)return Context.toString(displayName);
        }
        return fallback;
    }
    private Scriptable effectObject(EntityEffectSnapshot effect) {
        Scriptable wrapped=object();put(wrapped,"typeId",effect.typeId());put(wrapped,"amplifier",effect.amplifier());
        put(wrapped,"duration",effect.durationTicks());put(wrapped,"ambient",effect.ambient());put(wrapped,"showParticles",effect.showParticles());
        put(wrapped,"displayName",effect.typeId().substring(effect.typeId().indexOf(':')+1).replace('_',' '));
        put(wrapped,"isValid",true);return wrapped;
    }
    private Scriptable scoreboardIdentity(String id,String displayName) {
        host.registerScoreboardParticipant(id,displayName);
        Scriptable identity=object();
        put(identity,"id",id);put(identity,"displayName",displayName);put(identity,"type","Entity");
        ((ScriptableObject)identity).defineProperty("isValid",()->host.scoreboardParticipantName(id)!=null,null,ScriptableObject.EMPTY);
        put(identity,"getEntity",function(args -> {Scriptable entity=entityById(id);return entity==null?Undefined.instance:entity;}));
        return identity;
    }
    private Scriptable scoreboardObjective(String id) {
        ScoreboardObjectiveSnapshot snapshot=host.scoreboardObjective(id);
        if(snapshot==null)return null;
        Scriptable objective=object();
        put(objective,"id",snapshot.id());put(objective,"displayName",snapshot.displayName());
        ((ScriptableObject)objective).defineProperty("isValid",()->host.scoreboardObjective(id)!=null,null,ScriptableObject.EMPTY);
        put(objective,"getScore",function(args -> {
            if(args.length==0)return Undefined.instance;Integer score=host.scoreboardScore(id,scoreboardParticipantId(args[0]));
            return score==null?Undefined.instance:score;
        }));
        put(objective,"setScore",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("setScore requires a participant and score");
            String participant=scoreboardParticipantId(args[0]);if(host.scoreboardParticipantName(participant)==null)host.registerScoreboardParticipant(participant,scoreboardParticipantDisplayName(args[0],participant));
            int score=(int)Context.toNumber(args[1]);
            if(!host.setScoreboardScore(id,participant,score))throw new IllegalStateException("Could not set scoreboard score for "+participant);
            return score;
        }));
        put(objective,"addScore",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("addScore requires a participant and score");
            String participant=scoreboardParticipantId(args[0]);if(host.scoreboardParticipantName(participant)==null)host.registerScoreboardParticipant(participant,scoreboardParticipantDisplayName(args[0],participant));
            int next=Optional.ofNullable(host.scoreboardScore(id,participant)).orElse(0)+(int)Context.toNumber(args[1]);
            if(!host.setScoreboardScore(id,participant,next))throw new IllegalStateException("Could not update scoreboard score for "+participant);
            return next;
        }));
        put(objective,"hasParticipant",function(args -> args.length>0&&host.scoreboardScore(id,scoreboardParticipantId(args[0]))!=null));
        put(objective,"removeParticipant",function(args -> args.length>0&&host.removeScoreboardParticipant(id,scoreboardParticipantId(args[0]))));
        put(objective,"getParticipants",function(args -> {
            ScoreboardObjectiveSnapshot current=host.scoreboardObjective(id);
            Scriptable result=Context.getCurrentContext().newArray(scope,0);int index=0;
            if(current!=null)for(String participant:current.scores().keySet()){
                String name=host.scoreboardParticipantName(participant);result.put(index++,result,scoreboardIdentity(participant,name==null?participant:name));
            }
            return result;
        }));
        put(objective,"getScores",function(args -> {
            ScoreboardObjectiveSnapshot current=host.scoreboardObjective(id);
            Scriptable result=Context.getCurrentContext().newArray(scope,0);int index=0;
            if(current!=null)for(Map.Entry<String,Integer> entry:current.scores().entrySet()){
                Scriptable score=object();String name=host.scoreboardParticipantName(entry.getKey());
                put(score,"participant",scoreboardIdentity(entry.getKey(),name==null?entry.getKey():name));put(score,"score",entry.getValue());
                result.put(index++,result,score);
            }
            return result;
        }));
        put(objective,"remove",function(args -> host.removeScoreboardObjective(id)));
        return objective;
    }
    private Scriptable scoreboard() {
        Scriptable scoreboard=object();
        put(scoreboard,"addObjective",function(args -> {
            if(args.length==0)throw new IllegalArgumentException("addObjective requires an identifier");
            String id=Context.toString(args[0]),displayName=args.length>1?Context.toString(args[1]):id;
            if(!host.addScoreboardObjective(id,displayName))throw new IllegalArgumentException("Scoreboard objective already exists or is invalid: "+id);
            return scoreboardObjective(id);
        }));
        put(scoreboard,"getObjective",function(args -> {
            if(args.length==0)return Undefined.instance;Scriptable objective=scoreboardObjective(Context.toString(args[0]));
            return objective==null?Undefined.instance:objective;
        }));
        put(scoreboard,"getObjectives",function(args -> {
            Scriptable result=Context.getCurrentContext().newArray(scope,0);int index=0;
            for(ScoreboardObjectiveSnapshot objective:host.scoreboardObjectives())result.put(index++,result,scoreboardObjective(objective.id()));
            return result;
        }));
        put(scoreboard,"removeObjective",function(args -> {
            if(args.length==0)return false;String id=args[0] instanceof Scriptable value?Context.toString(ScriptableObject.getProperty(value,"id")):Context.toString(args[0]);
            return host.removeScoreboardObjective(id);
        }));
        put(scoreboard,"getParticipants",function(args -> {
            Scriptable result=Context.getCurrentContext().newArray(scope,0);int index=0;
            for(String participant:host.scoreboardParticipantIds()){
                String name=host.scoreboardParticipantName(participant);result.put(index++,result,scoreboardIdentity(participant,name==null?participant:name));
            }
            return result;
        }));
        put(scoreboard,"setObjectiveAtDisplaySlot",function(args -> {
            if(args.length<2||!(args[1] instanceof Scriptable options))throw new IllegalArgumentException("setObjectiveAtDisplaySlot requires display options");
            Object objectiveValue=ScriptableObject.getProperty(options,"objective");
            if(!(objectiveValue instanceof Scriptable objective))throw new IllegalArgumentException("Scoreboard display options require an objective");
            String slot=Context.toString(args[0]),id=stringOption(objective,"id");
            String order=stringOption(options,"sortOrder");if(order.isBlank())order="ascending";
            String previous=host.setScoreboardDisplayObjective(slot,id,order);
            return previous==null?Undefined.instance:scoreboardObjective(previous);
        }));
        put(scoreboard,"getObjectiveAtDisplaySlot",function(args -> {
            if(args.length==0)return Undefined.instance;String slot=Context.toString(args[0]),id=host.scoreboardDisplayObjective(slot);
            if(id==null)return Undefined.instance;
            Scriptable result=object();put(result,"objective",scoreboardObjective(id));put(result,"sortOrder",host.scoreboardDisplaySortOrder(slot));return result;
        }));
        put(scoreboard,"clearObjectiveAtDisplaySlot",function(args -> {
            if(args.length==0)return Undefined.instance;String previous=host.clearScoreboardDisplayObjective(Context.toString(args[0]));
            return previous==null?Undefined.instance:scoreboardObjective(previous);
        }));
        return scoreboard;
    }

    private Scriptable wrapClock(ClockState state) {
        Scriptable clock=object();
        put(clock,"name",state.name);
        ((ScriptableObject)clock).defineProperty("time",() -> state.time,value -> setClockTime(state,(long)Context.toNumber(value),true),ScriptableObject.EMPTY);
        ((ScriptableObject)clock).defineProperty("isPaused",() -> state.paused,value -> {
            boolean next=Context.toBoolean(value);if(next!=state.paused){state.paused=next;persistClock(state);emitClockEvent(next?"afterEvents.worldClockOnPaused":"afterEvents.worldClockOnResumed",Map.of("clock",clockEventValue(state)));}
        },ScriptableObject.EMPTY);
        ((ScriptableObject)clock).defineProperty("timeMarkers",() -> clockMarkers(state),null,ScriptableObject.EMPTY);
        put(clock,"addTimeMarker",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable options))throw new IllegalArgumentException("addTimeMarker requires TimeMarkerOptions");
            ClockMarker marker=readClockMarker(options);
            if(marker.name.startsWith("minecraft:"))throw new IllegalArgumentException("The minecraft namespace is reserved for built-in time markers");
            if(state.markers.containsKey(marker.name))throw new IllegalArgumentException("Duplicate time marker: "+marker.name);
            if(state.markers.size()>=256)throw new IllegalStateException("World clock marker limit reached");
            state.markers.put(marker.name,marker);return Undefined.instance;
        }));
        put(clock,"removeTimeMarker",function(args -> {
            if(args.length==0)throw new IllegalArgumentException("removeTimeMarker requires a marker name");
            String name=args[0] instanceof Scriptable marker?Context.toString(ScriptableObject.getProperty(marker,"name")):Context.toString(args[0]);
            if(name.startsWith("minecraft:"))throw new IllegalArgumentException("WorldClockRemoveMinecraftTimeMarkerError: "+name);
            if(state.markers.remove(name)==null)throw new IllegalArgumentException("WorldClockTimeMarkerNotFoundError: "+name);
            return Undefined.instance;
        }));
        put(clock,"set",function(args -> {ClockMarker marker=requireClockMarker(state,args);setClockTime(state,marker.time,true);return Undefined.instance;}));
        put(clock,"skipTo",function(args -> {
            ClockMarker marker=requireClockMarker(state,args);long target=marker.time;
            if(marker.period>0&&target<=state.time)target+=((state.time-target)/marker.period+1)*marker.period;
            setClockTime(state,target,true);return Undefined.instance;
        }));
        put(clock,"rewindTo",function(args -> {
            ClockMarker marker=requireClockMarker(state,args);long target=marker.time;
            if(marker.period>0){if(state.time<target)throw new IllegalStateException("WorldClockRewindError: marker has not occurred");target+=((state.time-target)/marker.period)*marker.period;}
            else if(state.time<target)throw new IllegalStateException("WorldClockRewindError: marker is in the future");
            setClockTime(state,target,true);return Undefined.instance;
        }));
        return clock;
    }
    private ClockMarker readClockMarker(Scriptable options) {
        String name=stringOption(options,"name");
        if(!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||name.length()>128||name.startsWith("minecraft:"))
            throw new IllegalArgumentException("Invalid or reserved time marker identifier: "+name);
        long time=(long)numberOption(options,"time",-1),period=(long)numberOption(options,"period",0);
        Object rawPeriod=ScriptableObject.getProperty(options,"period");
        if(time<0||time>Integer.MAX_VALUE||rawPeriod!=Scriptable.NOT_FOUND&&period<=0)
            throw new IllegalArgumentException("Time marker time/period is out of range");
        return new ClockMarker(name,time,period);
    }
    private ClockMarker requireClockMarker(ClockState state,Object[] args) {
        if(args.length==0)throw new IllegalArgumentException("A time marker is required");
        String name=args[0] instanceof Scriptable marker?Context.toString(ScriptableObject.getProperty(marker,"name")):Context.toString(args[0]);
        ClockMarker result=state.markers.get(name);
        if(result==null)throw new IllegalArgumentException("WorldClockTimeMarkerNotFoundError: "+name);
        return result;
    }
    private Scriptable clockMarkers(ClockState state) {
        Scriptable result=Context.getCurrentContext().newArray(scope,state.markers.size());int i=0;
        for(ClockMarker marker:state.markers.values()){
            Scriptable value=object();put(value,"name",marker.name);put(value,"time",marker.time);
            if(marker.period>0)put(value,"period",marker.period);
            result.put(i++,result,value);
        }
        return result;
    }
    private void persistClock(ClockState state){host.saveWorldClockState(state.name,state.time,state.paused);}
    private void setClockTime(ClockState state,long time,boolean emit) {
        if(time<0||time>Integer.MAX_VALUE)throw new IllegalArgumentException("World clock time must be between 0 and 2147483647");
        long previous=state.time;state.time=time;persistClock(state);
        // World time is independent from the server scheduler tick.
        if(emit&&previous!=time){
            emitClockEvent("afterEvents.worldClockOnTimeModified",Map.of("clock",clockEventValue(state)));
            for(ClockMarker marker:state.markers.values())if(marker.time==time||(marker.period>0&&time>=marker.time&&(time-marker.time)%marker.period==0))
                emitClockEvent("afterEvents.worldClockOnTimeMarker",Map.of("clock",clockEventValue(state),"timeMarker",Map.of("name",marker.name,"time",marker.time,"period",marker.period)));
        }
    }
    private Map<String,Object> clockEventValue(ClockState state){return Map.of("name",state.name,"time",state.time,"isPaused",state.paused);}
    private void emitClockEvent(String key,Map<String,Object> payload) {
        List<Function> listeners=eventListeners.get(key);if(listeners==null||listeners.isEmpty())return;
        Context cx=Context.getCurrentContext();boolean entered=false;
        if(cx==null){cx=Context.enter();entered=true;}
        try{Scriptable event=object();payload.forEach((k,v)->put(event,k,toJavaScript(v)));
            for(Function listener:List.copyOf(listeners))try{listener.call(cx,scope,scope,new Object[]{event});}catch(Exception e){log("ERROR",key+" subscriber failed: "+e.getMessage());}
        }finally{if(entered)Context.exit();}
    }
    private record ClockRestartResult(boolean cancelled,long newTime) {}
    private ClockRestartResult emitClockRestart(ClockState state) {
        List<Function> listeners=eventListeners.get("beforeEvents.worldClockOnRestart");
        if(listeners==null||listeners.isEmpty())return new ClockRestartResult(false,0);
        Context cx=Context.getCurrentContext();boolean entered=false;
        if(cx==null){cx=Context.enter();entered=true;}
        try{
            Scriptable event=object();put(event,"clock",wrapClock(state));put(event,"cancel",false);put(event,"newTime",0);
            for(Function listener:List.copyOf(listeners))try{listener.call(cx,scope,scope,new Object[]{event});}
            catch(Exception e){log("ERROR","worldClockOnRestart subscriber failed: "+e.getMessage());}
            return new ClockRestartResult(Context.toBoolean(ScriptableObject.getProperty(event,"cancel")),
                    (long)Context.toNumber(ScriptableObject.getProperty(event,"newTime")));
        }finally{if(entered)Context.exit();}
    }
    private void advanceClock(ClockState state) {
        if(state.paused)return;
        if(state.time<Integer.MAX_VALUE){
            long previous=state.time;state.time++;persistClock(state);emitReachedClockMarkers(state,previous,state.time);return;
        }
        ClockRestartResult restart=emitClockRestart(state);
        if(restart.cancelled()){persistClock(state);return;}
        if(restart.newTime()<0||restart.newTime()>Integer.MAX_VALUE)throw new IllegalArgumentException("World clock restart newTime is out of range");
        state.time=restart.newTime();persistClock(state);emitClockMarkersAtTime(state,state.time);
    }
    private void advanceWorldClocks() {
        for(ClockState state:worldClocks.values())if(!state.name.equals("minecraft:overworld"))advanceClock(state);
    }
    private void emitClockMarkersAtTime(ClockState state,long time) {
        for(ClockMarker marker:state.markers.values())if(marker.time==time||(marker.period>0&&time>=marker.time&&(time-marker.time)%marker.period==0)){
            Map<String,Object> markerData=new LinkedHashMap<>();markerData.put("name",marker.name);markerData.put("time",marker.time);
            if(marker.period>0)markerData.put("period",marker.period);
            emitClockEvent("afterEvents.worldClockOnTimeMarker",Map.of("clock",clockEventValue(state),"timeMarker",markerData));
        }
    }
    private void emitReachedClockMarkers(ClockState state,long previous,long current) {
        for(ClockMarker marker:state.markers.values()){
            long occurrence=marker.time;
            if(marker.period>0&&occurrence<=previous)occurrence+=((previous-occurrence)/marker.period+1)*marker.period;
            if(occurrence>previous&&occurrence<=current){
                Map<String,Object> markerData=new LinkedHashMap<>();markerData.put("name",marker.name);markerData.put("time",marker.time);
                if(marker.period>0)markerData.put("period",marker.period);
                emitClockEvent("afterEvents.worldClockOnTimeMarker",Map.of("clock",clockEventValue(state),"timeMarker",markerData));
            }
        }
    }
    private Scriptable createDimension(String dimensionId) {
        Scriptable result = object();
        put(result, "id", dimensionId);
        Scriptable height=object();
        int minY=dimensionId.equals("minecraft:nether")?0:dimensionId.equals("minecraft:the_end")?0:-64;
        int maxY=dimensionId.equals("minecraft:nether")?128:dimensionId.equals("minecraft:the_end")?256:320;
        put(height,"min",minY);put(height,"max",maxY);put(result, "heightRange", height);
        put(result,"getHeightRange",function(args -> height));
        put(result, "getPlayers", function(args -> filterPlayers(players(), args.length == 0 ? null : args[0])));
        put(result, "getEntities", function(args -> queryEntities(dimensionId, args.length == 0 ? null : args[0])));
        put(result, "getEntitiesAtBlockLocation", function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable location))throw new IllegalArgumentException("getEntitiesAtBlockLocation requires a Vector3 location");
            int x=(int)Math.floor(coord(location,"x")),y=(int)Math.floor(coord(location,"y")),z=(int)Math.floor(coord(location,"z"));
            Scriptable all=queryEntities(dimensionId,null);Scriptable matches=Context.getCurrentContext().newArray(scope,0);int index=0;
            for(Object key:all.getIds()){Object value=ScriptableObject.getProperty(all,String.valueOf(key));if(!(value instanceof Scriptable entity))continue;Scriptable pos=(Scriptable)ScriptableObject.getProperty(entity,"location");if((int)Math.floor(coord(pos,"x"))==x&&(int)Math.floor(coord(pos,"y"))==y&&(int)Math.floor(coord(pos,"z"))==z)matches.put(index++,matches,entity);}
            return matches;
        }));
        put(result,"getWeather",function(args -> host.weather(dimensionId)));
        put(result,"setWeather",function(args -> {
            if(args.length<1)throw new IllegalArgumentException("setWeather requires a weather type");
            String type=Context.toString(args[0]);int duration=args.length>1?(int)Context.toNumber(args[1]):6000;
            if(!host.setWeather(dimensionId,type,duration))throw new IllegalArgumentException("Unsupported weather type or duration");
            return true;
        }));
        put(result,"getBiome",function(args -> {
            Scriptable location=requireVector(args,0);BiomeSnapshot biome=host.biomeAt(dimensionId,(int)Math.floor(coord(location,"x")),(int)Math.floor(coord(location,"z")));
            return biome==null?null:wrapBiome(biome);
        }));
        put(result,"getBiomeTypes",function(args -> {
            List<BiomeSnapshot> types=host.biomeTypes();Scriptable resultArray=Context.getCurrentContext().newArray(scope,types.size());
            for(int index=0;index<types.size();index++)resultArray.put(index,resultArray,wrapBiome(types.get(index)));
            return resultArray;
        }));
        put(result, "getBlock", function(args -> {
            if(args.length==0 || !(args[0] instanceof Scriptable location)) throw new IllegalArgumentException("getBlock requires a Vector3 location");
            return block(dimensionId, location);
        }));
        put(result, "getTopmostBlock", function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable location))throw new IllegalArgumentException("getTopmostBlock requires a VectorXZ location");
            int x=(int)Math.floor(coord(location,"x")),z=(int)Math.floor(coord(location,"z"));
            if(!host.isChunkLoaded(dimensionId,Math.floorDiv(x,16),Math.floorDiv(z,16)))return Undefined.instance;
            int startY=args.length>1?(int)Context.toNumber(args[1]):maxY-1;startY=Math.min(maxY-1,startY);
            for(int y=startY;y>=minY;y--){Block candidate=host.blockAt(dimensionId,x,y,z);if(candidate!=null&&!candidate.air())return block(dimensionId,vector(x,y,z));}
            return Undefined.instance;
        }));
        put(result,"getBlockAbove",function(args -> searchVerticalBlock(dimensionId,args,1)));
        put(result,"getBlockBelow",function(args -> searchVerticalBlock(dimensionId,args,-1)));
        put(result,"isChunkLoaded",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable location))throw new IllegalArgumentException("isChunkLoaded requires a location");
            return host.isChunkLoaded(dimensionId,Math.floorDiv((int)Math.floor(coord(location,"x")),16),Math.floorDiv((int)Math.floor(coord(location,"z")),16));
        }));
        put(result,"getSkyLightLevel",function(args -> {
            Scriptable location=requireVector(args,0);return host.skyLightAt(dimensionId,(int)Math.floor(coord(location,"x")),(int)Math.floor(coord(location,"y")),(int)Math.floor(coord(location,"z")));
        }));
        put(result,"getLightLevel",function(args -> {
            Scriptable location=requireVector(args,0);int x=(int)Math.floor(coord(location,"x")),y=(int)Math.floor(coord(location,"y")),z=(int)Math.floor(coord(location,"z"));
            return Math.max(host.skyLightAt(dimensionId,x,y,z),host.blockLightAt(dimensionId,x,y,z));
        }));
        put(result,"spawnParticle",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("spawnParticle requires an effect identifier and location");
            String effect=Context.toString(args[0]);Scriptable location=requireVector(args,1);
            String molang=args.length>2&&args[2] instanceof Scriptable variables?serializeMolangMap(variables):null;
            if(!host.spawnParticle(dimensionId,effect,coord(location,"x"),coord(location,"y"),coord(location,"z"),molang))
                throw new IllegalStateException("Could not spawn particle "+effect+" in "+dimensionId);
            return Undefined.instance;
        }));
        put(result,"playSound",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("playSound requires a sound identifier and location");
            String sound=Context.toString(args[0]);Scriptable location=requireVector(args,1);
            Scriptable options=args.length>2&&args[2] instanceof Scriptable value?value:null;
            double volume=options==null?1:numberOption(options,"volume",1),pitch=options==null?1:numberOption(options,"pitch",1);
            if(!host.playSound(dimensionId,sound,coord(location,"x"),coord(location,"y"),coord(location,"z"),volume,pitch))
                throw new IllegalStateException("Could not play sound "+sound+" in "+dimensionId);
            return Undefined.instance;
        }));
        put(result,"stopSound",function(args -> {if(args.length==0)throw new IllegalArgumentException("stopSound requires a sound identifier");host.stopSound(Context.toString(args[0]));return Undefined.instance;}));
        put(result,"stopAllSounds",function(args -> {host.stopAllSounds();return Undefined.instance;}));
        put(result, "getBlockFromRay", function(args -> {
            if(args.length<2||!(args[0] instanceof Scriptable origin)||!(args[1] instanceof Scriptable direction))throw new IllegalArgumentException("getBlockFromRay requires origin and direction vectors");
            return blockRaycast(dimensionId,origin,direction,args.length>2&&args[2] instanceof Scriptable options?options:null);
        }));
        put(result, "getEntitiesFromRay", function(args -> {
            if(args.length<2||!(args[0] instanceof Scriptable origin)||!(args[1] instanceof Scriptable direction))throw new IllegalArgumentException("getEntitiesFromRay requires origin and direction vectors");
            return entityRaycast(dimensionId,origin,direction,args.length>2&&args[2] instanceof Scriptable options?options:null);
        }));
        put(result,"spawnXp",function(args -> {
            if(args.length<2||!(args[0] instanceof Scriptable location))throw new IllegalArgumentException("spawnXp requires a location and amount");
            double raw=Context.toNumber(args[1]);if(!Double.isFinite(raw)||raw<1||raw>32767||raw!=Math.rint(raw))throw new IllegalArgumentException("spawnXp amount must be an integer from 1 to 32767");
            int amount=(int)raw;
            if(!host.spawnXp(dimensionId,coord(location,"x"),coord(location,"y"),coord(location,"z"),amount))
                throw new IllegalStateException("Could not spawn experience orb in "+dimensionId);
            return Undefined.instance;
        }));
        put(result, "spawnEntity", function(args -> {
            if(args.length<2) throw new IllegalArgumentException("spawnEntity requires typeId and location");
            String type=Context.toString(args[0]); Scriptable pos=(Scriptable)args[1];
            Entity spawned=host.spawnEntity(dimensionId,type,coord(pos,"x"),coord(pos,"y"),coord(pos,"z"));
            return spawned==null?null:wrapEntity(spawned,dimensionId);
        }));
        put(result, "runCommand", function(args -> {
            if (args.length == 0) throw new IllegalArgumentException("runCommand requires a command");
            host.runCommand(Context.toString(args[0])); return commandResult();
        }));
        put(result, "runCommandAsync", function(args -> {
            if (args.length == 0) throw new IllegalArgumentException("runCommandAsync requires a command");
            host.runCommand(Context.toString(args[0])); return commandResult();
        }));
        put(result, "createExplosion", function(args -> {
            if(args.length<2||!(args[0] instanceof Scriptable location))throw new IllegalArgumentException("createExplosion requires a location and power");
            double power=Context.toNumber(args[1]);Scriptable options=args.length>2&&args[2] instanceof Scriptable value?value:null;
            Object breakOption=options==null?Scriptable.NOT_FOUND:ScriptableObject.getProperty(options,"breaksBlocks");
            boolean breaksBlocks=breakOption==Scriptable.NOT_FOUND||Context.toBoolean(breakOption);
            String source=options==null?"":stringOption(options,"source");
            ExplosionResult explosion=host.createExplosion(dimensionId,coord(location,"x"),coord(location,"y"),coord(location,"z"),power,breaksBlocks,source);
            if(explosion==null)throw new IllegalStateException("Could not create explosion in "+dimensionId);
            Scriptable resultObject=object();put(resultObject,"affectedBlocks",explosion.affectedBlocks());put(resultObject,"damagedPlayers",explosion.damagedPlayers());put(resultObject,"damagedEntities",explosion.damagedEntities());return resultObject;
        }));
        return result;
    }

    private Object searchVerticalBlock(String dimension,Object[] args,int direction) {
        Scriptable location=requireVector(args,0);
        int x=(int)Math.floor(coord(location,"x")),z=(int)Math.floor(coord(location,"z")),start=(int)Math.floor(coord(location,"y"));
        if(!host.isChunkLoaded(dimension,Math.floorDiv(x,16),Math.floorDiv(z,16)))return Undefined.instance;
        Scriptable options=args.length>1&&args[1] instanceof Scriptable value?value:null;
        int maxDistance=options==null?64:(int)numberOption(options,"maxDistance",64);
        if(maxDistance<0)throw new IllegalArgumentException("maxDistance cannot be negative");
        boolean includePassable=options!=null&&Context.toBoolean(ScriptableObject.getProperty(options,"includePassableBlocks"));
        for(int step=1;step<=maxDistance;step++){
            int y=start+direction*step;Block candidate=host.blockAt(dimension,x,y,z);
            if(candidate==null||candidate.air()||(!includePassable&&!candidate.solid()))continue;
            return block(dimension,vector(x,y,z));
        }
        return Undefined.instance;
    }

    private Scriptable blockRaycast(String dimension,Scriptable origin,Scriptable direction,Scriptable options) {
        double dx=coord(direction,"x"),dy=coord(direction,"y"),dz=coord(direction,"z");
        double magnitude=Math.sqrt(dx*dx+dy*dy+dz*dz);if(magnitude==0)throw new IllegalArgumentException("Ray direction cannot be zero");
        dx/=magnitude;dy/=magnitude;dz/=magnitude;
        double maxDistance=options==null?8:numberOption(options,"maxDistance",8);
        boolean includePassable=options!=null&&Context.toBoolean(ScriptableObject.getProperty(options,"includePassableBlocks"));
        int previousX=Integer.MIN_VALUE,previousY=Integer.MIN_VALUE,previousZ=Integer.MIN_VALUE;
        for(double distance=0;distance<=maxDistance;distance+=0.1){
            double px=coord(origin,"x")+dx*distance,py=coord(origin,"y")+dy*distance,pz=coord(origin,"z")+dz*distance;
            int x=(int)Math.floor(px),y=(int)Math.floor(py),z=(int)Math.floor(pz);
            if(x==previousX&&y==previousY&&z==previousZ)continue;
            previousX=x;previousY=y;previousZ=z;
            Block hit=host.blockAt(dimension,x,y,z);
            if(hit==null||hit.air()||(!includePassable&&!hit.solid()))continue;
            Scriptable result=object();put(result,"block",block(dimension,vector(x,y,z)));
            String face="Up";
            if(distance>0){int sx=x-(int)Math.floor(px-dx*0.1),sy=y-(int)Math.floor(py-dy*0.1),sz=z-(int)Math.floor(pz-dz*0.1);
                if(sx>0)face="West";else if(sx<0)face="East";else if(sy>0)face="Down";else if(sy<0)face="Up";else if(sz>0)face="North";else if(sz<0)face="South";}
            put(result,"face",face);put(result,"faceLocation",vector(px,py,pz));put(result,"distance",distance);return result;
        }
        return null;
    }

    private Scriptable entityRaycast(String dimension,Scriptable origin,Scriptable direction,Scriptable options) {
        double dx=coord(direction,"x"),dy=coord(direction,"y"),dz=coord(direction,"z");
        double magnitude=Math.sqrt(dx*dx+dy*dy+dz*dz);if(magnitude==0)throw new IllegalArgumentException("Ray direction cannot be zero");
        dx/=magnitude;dy/=magnitude;dz/=magnitude;
        double maxDistance=options==null?8:numberOption(options,"maxDistance",8);
        List<RayEntityHit> hits=new ArrayList<>();
        for(Entity entity:host.entities(dimension)){
            double rx=entity.x()-coord(origin,"x"),ry=entity.y()-coord(origin,"y"),rz=entity.z()-coord(origin,"z");
            double projection=rx*dx+ry*dy+rz*dz;if(projection<0||projection>maxDistance)continue;
            double px=rx-dx*projection,py=ry-dy*projection,pz=rz-dz*projection;
            if(px*px+py*py+pz*pz>0.75*0.75)continue;
            hits.add(new RayEntityHit(entity,projection));
        }
        hits.sort(Comparator.comparingDouble(RayEntityHit::distance));
        Scriptable result=Context.getCurrentContext().newArray(scope,hits.size());
        for(int i=0;i<hits.size();i++){Scriptable hit=object();put(hit,"entity",wrapEntity(hits.get(i).entity()));put(hit,"distance",hits.get(i).distance());result.put(i,result,hit);}
        return result;
    }
    private record RayEntityHit(Entity entity,double distance) {}
    private record GameplayBlockCandidate(int x,int y,int z,double distance) {}

    private Object block(String dimension, Scriptable location) {
        int x=(int)Math.floor(coord(location,"x")), y=(int)Math.floor(coord(location,"y")), z=(int)Math.floor(coord(location,"z"));
        if(!host.isChunkLoaded(dimension,Math.floorDiv(x,16),Math.floorDiv(z,16)))return Undefined.instance;
        Block data=host.blockAt(dimension,x,y,z); if(data==null)return Undefined.instance;
        Scriptable block=object(); Scriptable pos=vector(x,y,z);
        put(block,"typeId",data.typeId()); put(block,"location",pos); put(block,"isAir",data.air()); put(block,"isSolid",data.solid()); put(block,"isValid",true);
        put(block,"permutation",blockPermutation(dimension,data));
        put(block,"setType",function(args -> {if(args.length==0)throw new IllegalArgumentException("setType requires a block type");return host.setBlockAt(dimension,x,y,z,Context.toString(args[0]));}));
        put(block,"setPermutation",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable perm))throw new IllegalArgumentException("setPermutation requires a permutation");
            String typeId=stringOption(perm,"typeId");
            if(typeId.isBlank()){Object type=ScriptableObject.getProperty(perm,"type");Object id=type instanceof Scriptable s?ScriptableObject.getProperty(s,"id"):Scriptable.NOT_FOUND;if(id!=Scriptable.NOT_FOUND)typeId=Context.toString(id);}
            if(typeId.isBlank())throw new IllegalArgumentException("Invalid permutation");
            Object rawStates=ScriptableObject.getProperty(perm,"states");
            Map<String,Object> states=rawStates instanceof Scriptable values?scriptObjectMap(values):Map.of();
            return host.setBlockPermutationAt(dimension,x,y,z,typeId,states);
        }));
        put(block,"matches",function(args -> {
            if(args.length==0)return false;
            String expected=Context.toString(args[0]);
            if(!expected.contains(":"))expected="minecraft:"+expected;
            if(!data.typeId().equals(expected))return false;
            if(args.length>1&&args[1] instanceof Scriptable states&&!matchesBlockStates(data.states(),states))return false;
            return true;
        }));
        put(block,"getComponent",function(args -> {if(args.length==0)return null;String component=Context.toString(args[0]);if(!component.contains(":"))component="minecraft:"+component;if(!component.equals("minecraft:inventory"))return null;int size=blockContainerSize(data.typeId());return size==0?null:blockInventoryComponent(dimension,x,y,z,size);}));
        put(block,"hasComponent",function(args -> args.length>0&&"minecraft:inventory".equals(Context.toString(args[0]).contains(":")?Context.toString(args[0]):"minecraft:"+Context.toString(args[0]))&&blockContainerSize(data.typeId())>0));
        put(block,"getComponents",function(args -> {Scriptable result=Context.getCurrentContext().newArray(scope,0);if(blockContainerSize(data.typeId())>0)result.put(0,result,blockInventoryComponent(dimension,x,y,z,blockContainerSize(data.typeId())));return result;}));
        put(block,"getTags",function(args -> stringArray(data.tags())));
        return block;
    }

    private Scriptable blockPermutation(String dimension,Block data) {
        Scriptable type=object();put(type,"id",data.typeId());
        Scriptable states=scriptObject(data.states());
        Scriptable permutation=object();put(permutation,"type",type);put(permutation,"typeId",data.typeId());put(permutation,"states",states);
        put(permutation,"getAllStates",function(args -> scriptObject(data.states())));
        put(permutation,"getState",function(args -> args.length==0?Undefined.instance:data.states().getOrDefault(Context.toString(args[0]),Undefined.instance)));
        put(permutation,"getTags",function(args -> stringArray(data.tags())));
        put(permutation,"matches",function(args -> {
            if(args.length==0)return false;
            String expected=Context.toString(args[0]);if(!expected.contains(":"))expected="minecraft:"+expected;
            return data.typeId().equals(expected)&&(args.length<2||!(args[1] instanceof Scriptable expectedStates)||matchesBlockStates(data.states(),expectedStates));
        }));
        put(permutation,"withState",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("withState requires a state name and value");
            Map<String,Object> updated=new LinkedHashMap<>(data.states());updated.put(Context.toString(args[0]),toJavaValue(args[1]));
            Block resolved=host.resolveBlockPermutation(dimension,data.typeId(),updated);
            if(resolved==null)throw new IllegalArgumentException("Invalid block permutation state: "+args[0]);
            return blockPermutation(dimension,resolved);
        }));
        return permutation;
    }

    private Scriptable scriptObject(Map<String,Object> values) {
        Scriptable result=object();values.forEach((key,value)->put(result,key,toScriptValue(value)));return result;
    }
    private Map<String,Object> scriptObjectMap(Scriptable values) {
        Map<String,Object> result=new LinkedHashMap<>();
        for(Object key:values.getIds()){
            String name=String.valueOf(key);
            Object raw=key instanceof Number n?ScriptableObject.getProperty(values,n.intValue()):ScriptableObject.getProperty(values,name);
            result.put(name,toJavaValue(raw));
        }
        return result;
    }
    private boolean matchesBlockStates(Map<String,Object> actual,Scriptable expected) {
        for(Object key:expected.getIds()){
            String name=String.valueOf(key);
            Object raw=key instanceof Number n?ScriptableObject.getProperty(expected,n.intValue()):ScriptableObject.getProperty(expected,name);
            if(!sameBlockStateValue(actual.get(name),toJavaValue(raw)))return false;
        }
        return true;
    }

    private static boolean sameBlockStateValue(Object left,Object right) {
        if(left instanceof Number a&&right instanceof Number b)return Double.compare(a.doubleValue(),b.doubleValue())==0;
        return Objects.equals(left,right);
    }

    private Scriptable queryEntities(String dimension,Object optionsValue) {
        Scriptable array=Context.getCurrentContext().newArray(scope,0); int index=0;
        String type="",name=""; double maxDistance=Double.POSITIVE_INFINITY,minDistance=0;
        int limit=Integer.MAX_VALUE,closest=0,farthest=0;
        Scriptable origin=null,volume=null,propertyOptions=null,scoreOptions=null;
        Set<String> families=new HashSet<>(),excludeFamilies=new HashSet<>(),tags=new HashSet<>(),excludeTags=new HashSet<>(),excludeTypes=new HashSet<>(),excludeNames=new HashSet<>(),namespaces=new HashSet<>(),excludeNamespaces=new HashSet<>();
        if(optionsValue instanceof Scriptable options){
            type=stringOption(options,"type");name=stringOption(options,"name");
            maxDistance=numberOption(options,"maxDistance",Double.POSITIVE_INFINITY);minDistance=numberOption(options,"minDistance",0);
            limit=(int)numberOption(options,"limit",Integer.MAX_VALUE);closest=(int)numberOption(options,"closest",0);farthest=(int)numberOption(options,"farthest",0);
            Object loc=ScriptableObject.getProperty(options,"location");if(loc instanceof Scriptable value)origin=value;
            Object volumeValue=ScriptableObject.getProperty(options,"volume");if(volumeValue instanceof Scriptable value)volume=value;
            Object propertyValue=ScriptableObject.getProperty(options,"propertyOptions");if(propertyValue instanceof Scriptable value)propertyOptions=value;
            Object scoreValue=ScriptableObject.getProperty(options,"scoreOptions");if(scoreValue instanceof Scriptable value)scoreOptions=value;
            readStringSet(options,"families",families);readStringSet(options,"excludeFamilies",excludeFamilies);
            readStringSet(options,"tags",tags);readStringSet(options,"excludeTags",excludeTags);readStringSet(options,"excludeTypes",excludeTypes);
            readStringSet(options,"excludeNames",excludeNames);readStringSet(options,"namespaces",namespaces);readStringSet(options,"excludeNamespaces",excludeNamespaces);
        }
        List<Entity> candidates=new ArrayList<>();
        for(Entity entity:host.entities(dimension)){
            if(!type.isEmpty()&&!type.equals(entity.typeId()))continue;
            String entityName=entity.player()?host.players().stream().filter(player->player.id().equals(entity.id())).map(Player::name).findFirst().orElse("Player"):entity.typeId();
            if(!name.isEmpty()&&!name.equals(entityName))continue;
            if(excludeNames.contains(entityName)||excludeTypes.contains(entity.typeId()))continue;
            if(!namespaces.isEmpty()){
                int separator=entity.typeId().indexOf(':');String namespace=separator<0?"minecraft":entity.typeId().substring(0,separator);
                if(!namespaces.contains(namespace))continue;
            }
            if(!excludeNamespaces.isEmpty()){
                int separator=entity.typeId().indexOf(':');String namespace=separator<0?"minecraft":entity.typeId().substring(0,separator);
                if(excludeNamespaces.contains(namespace))continue;
            }
            if(!families.isEmpty()&&!entity.families().containsAll(families))continue;
            if(!excludeFamilies.isEmpty()&&!Collections.disjoint(excludeFamilies,entity.families()))continue;
            if(propertyOptions!=null&&!matchesPropertyOptions(entity,propertyOptions))continue;
            if(scoreOptions!=null&&!matchesScoreOptions(entity.id(),scoreOptions))continue;
            if(volume!=null){
                if(origin==null)throw new IllegalArgumentException("Entity query volume requires location");
                double vx=coord(volume,"x"),vy=coord(volume,"y"),vz=coord(volume,"z");
                if(vx<0||vy<0||vz<0)throw new IllegalArgumentException("Entity query volume cannot be negative");
                if(entity.x()<coord(origin,"x")||entity.x()>=coord(origin,"x")+vx
                        ||entity.y()<coord(origin,"y")||entity.y()>=coord(origin,"y")+vy
                        ||entity.z()<coord(origin,"z")||entity.z()>=coord(origin,"z")+vz)continue;
            }
            if(Double.isFinite(maxDistance)||minDistance>0){
                // The official query uses a location origin; without one no distance filter can be applied.
                if(origin!=null){
                    double d=Math.sqrt(Math.pow(entity.x()-coord(origin,"x"),2)+Math.pow(entity.y()-coord(origin,"y"),2)+Math.pow(entity.z()-coord(origin,"z"),2));
                    if(d>maxDistance||d<minDistance)continue;
                }
            }
            if(!tags.isEmpty()&&!entity.tags().containsAll(tags))continue;
            if(!excludeTags.isEmpty()&&!Collections.disjoint(excludeTags,entity.tags()))continue;
            candidates.add(entity);
        }
        if(origin!=null&&(closest>0||farthest>0)){
            final Scriptable center=origin;
            candidates.sort(Comparator.comparingDouble(e->Math.pow(e.x()-coord(center,"x"),2)+Math.pow(e.y()-coord(center,"y"),2)+Math.pow(e.z()-coord(center,"z"),2)));
            if(farthest>0)Collections.reverse(candidates);
        }
        int count=Math.min(candidates.size(),Math.max(0,Math.min(limit,closest>0?closest:farthest>0?farthest:limit)));
        for(int i=0;i<count;i++)array.put(index++,array,wrapEntity(candidates.get(i),dimension));
        return array;
    }

    private boolean entityMatchesQuery(Entity entity,Scriptable options) {
        String type=stringOption(options,"type"),name=stringOption(options,"name");
        if(!type.isEmpty()&&!type.equals(entity.typeId()))return false;
        String entityName=entity.player()?host.players().stream().filter(player->player.id().equals(entity.id())).map(Player::name).findFirst().orElse("Player"):entity.typeId();
        if(!name.isEmpty()&&!name.equals(entityName))return false;
        Set<String> values=new HashSet<>();
        readStringSet(options,"excludeNames",values);if(values.contains(entityName))return false;
        values.clear();readStringSet(options,"excludeTypes",values);if(values.contains(entity.typeId()))return false;
        values.clear();readStringSet(options,"namespaces",values);
        int separator=entity.typeId().indexOf(':');String namespace=separator<0?"minecraft":entity.typeId().substring(0,separator);
        if(!values.isEmpty()&&!values.contains(namespace))return false;
        values.clear();readStringSet(options,"excludeNamespaces",values);if(values.contains(namespace))return false;
        values.clear();readStringSet(options,"families",values);if(!entity.families().containsAll(values))return false;
        values.clear();readStringSet(options,"excludeFamilies",values);if(!Collections.disjoint(values,entity.families()))return false;
        values.clear();readStringSet(options,"tags",values);if(!entity.tags().containsAll(values))return false;
        values.clear();readStringSet(options,"excludeTags",values);if(!Collections.disjoint(values,entity.tags()))return false;
        Object propertyValue=ScriptableObject.getProperty(options,"propertyOptions");
        if(propertyValue instanceof Scriptable propertyOptions&&!matchesPropertyOptions(entity,propertyOptions))return false;
        Object scoreValue=ScriptableObject.getProperty(options,"scoreOptions");
        if(scoreValue instanceof Scriptable scoreOptions&&!matchesScoreOptions(entity.id(),scoreOptions))return false;
        Object locationValue=ScriptableObject.getProperty(options,"location");
        Scriptable origin=locationValue instanceof Scriptable value?value:vector(entity.x(),entity.y(),entity.z());
        double dx=entity.x()-coord(origin,"x"),dy=entity.y()-coord(origin,"y"),dz=entity.z()-coord(origin,"z");
        double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
        double minDistance=numberOption(options,"minDistance",0),maxDistance=numberOption(options,"maxDistance",Double.POSITIVE_INFINITY);
        if(distance<minDistance||distance>maxDistance)return false;
        Object volumeValue=ScriptableObject.getProperty(options,"volume");
        if(volumeValue instanceof Scriptable volume){
            double vx=coord(volume,"x"),vy=coord(volume,"y"),vz=coord(volume,"z");
            if(vx<0||vy<0||vz<0)throw new IllegalArgumentException("Entity query volume cannot be negative");
            if(entity.x()<coord(origin,"x")||entity.x()>=coord(origin,"x")+vx
                    ||entity.y()<coord(origin,"y")||entity.y()>=coord(origin,"y")+vy
                    ||entity.z()<coord(origin,"z")||entity.z()>=coord(origin,"z")+vz)return false;
        }
        return true;
    }

    private int dynamicPropertyByteCount(String entityId,boolean player) {
        int total=0;
        List<String> identifiers=player?host.playerDynamicPropertyIds(entityId):host.entityDynamicPropertyIds(entityId);
        for(String identifier:identifiers){
            Object value=player?host.playerDynamicProperty(entityId,identifier):host.entityDynamicProperty(entityId,identifier);
            total+=identifier.getBytes(java.nio.charset.StandardCharsets.UTF_8).length+1;
            if(value instanceof String text)total+=text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            else if(value instanceof Boolean)total+=1;
            else if(value instanceof Number)total+=8;
            else if(value instanceof Map<?,?>)total+=24;
        }
        return total;
    }

    private boolean matchesScoreOptions(String participantId,Scriptable options) {
        for(Object key:options.getIds()){
            Object raw=key instanceof Number n?ScriptableObject.getProperty(options,n.intValue()):ScriptableObject.getProperty(options,String.valueOf(key));
            if(!(raw instanceof Scriptable option))continue;
            String objective=stringOption(option,"objective");if(objective.isBlank())return false;
            Integer score=host.scoreboardScore(objective,participantId);
            int min=(int)numberOption(option,"minScore",Integer.MIN_VALUE),max=(int)numberOption(option,"maxScore",Integer.MAX_VALUE);
            boolean inRange=score!=null&&score>=min&&score<=max;
            Object exclude=ScriptableObject.getProperty(option,"exclude");
            boolean isExcluded=exclude!=Scriptable.NOT_FOUND&&Context.toBoolean(exclude);
            if(isExcluded?inRange:!inRange)return false;
        }
        return true;
    }

    private boolean matchesPropertyOptions(Entity entity,Scriptable options) {
        for(Object key:options.getIds()){
            Object raw=key instanceof Number n?ScriptableObject.getProperty(options,n.intValue()):ScriptableObject.getProperty(options,String.valueOf(key));
            if(!(raw instanceof Scriptable option))continue;
            String propertyId=stringOption(option,"propertyId");if(propertyId.isBlank())return false;
            Object actual=entity.properties().get(propertyId);if(actual==null)return false;
            Object expected=ScriptableObject.getProperty(option,"value");
            boolean matched=matchesPropertyValue(actual,expected);
            Object exclude=ScriptableObject.getProperty(option,"exclude");
            boolean isExcluded=exclude!=Scriptable.NOT_FOUND&&Context.toBoolean(exclude);
            if(isExcluded?matched:!matched)return false;
        }
        return true;
    }
    private boolean matchesPropertyValue(Object actual,Object expected) {
        if(!(expected instanceof Scriptable comparison))return Objects.equals(actual,expected)||String.valueOf(actual).equals(Context.toString(expected));
        for(String operator:List.of("equals","notEquals","greaterThan","greaterThanOrEquals","lessThan","lessThanOrEquals","range")){
            Object boundary=ScriptableObject.getProperty(comparison,operator);
            if(boundary==Scriptable.NOT_FOUND)continue;
            if(operator.equals("range")){
                if(!(boundary instanceof Scriptable range))return false;
                double value=Context.toNumber(actual),min=numberOption(range,"min",Double.NEGATIVE_INFINITY),max=numberOption(range,"max",Double.POSITIVE_INFINITY);
                return value>=min&&value<=max;
            }
            int compare;
            if(actual instanceof Number number&&boundary instanceof Number other)compare=Double.compare(number.doubleValue(),other.doubleValue());
            else compare=String.valueOf(actual).compareTo(Context.toString(boundary));
            return switch(operator){
                case "equals" -> compare==0;
                case "notEquals" -> compare!=0;
                case "greaterThan" -> compare>0;
                case "greaterThanOrEquals" -> compare>=0;
                case "lessThan" -> compare<0;
                case "lessThanOrEquals" -> compare<=0;
                default -> false;
            };
        }
        return false;
    }

    private static void readStringSet(Scriptable options,String key,Set<String> target) {
        Object value=ScriptableObject.getProperty(options,key);
        if(value instanceof Scriptable array){
            for(Object id:array.getIds()){Object item=id instanceof Number n?ScriptableObject.getProperty(array,n.intValue()):ScriptableObject.getProperty(array,String.valueOf(id));target.add(Context.toString(item));}
        } else if(value!=Scriptable.NOT_FOUND&&value!=null) target.add(Context.toString(value));
    }

    private Scriptable entityById(String id) {
        for(Entity entity:host.entities("minecraft:overworld"))if(entity.id().equals(id))return wrapEntity(entity,"minecraft:overworld");
        for(Entity entity:host.entities("minecraft:nether"))if(entity.id().equals(id))return wrapEntity(entity,"minecraft:nether");
        for(Entity entity:host.entities("minecraft:the_end"))if(entity.id().equals(id))return wrapEntity(entity,"minecraft:the_end");
        return null;
    }

    private Scriptable wrapEntity(Entity entity){return wrapEntity(entity,"minecraft:overworld");}
    private Scriptable wrapEntity(Entity entity,String dimensionId) {
        Scriptable wrapped=object();put(wrapped,"id",entity.id());put(wrapped,"typeId",entity.typeId());put(wrapped,"isValid",true);put(wrapped,"scoreboardIdentity",scoreboardIdentity(entity.id(),entity.typeId()));
        String visibleName=entity.player()?host.players().stream().filter(player->player.id().equals(entity.id())).map(Player::name).findFirst().orElse("Player"):entity.typeId();
        put(wrapped,"nameTag",visibleName);put(wrapped,"location",vector(entity.x(),entity.y(),entity.z()));
        if(entity.player()){
            Player player=host.players().stream().filter(value->value.id().equals(entity.id())).findFirst().orElse(null);
            if(player!=null){
                put(wrapped,"sendMessage",function(args -> {player.sendMessage(args.length==0?"":Context.toString(args[0]));return Undefined.instance;}));
                put(wrapped,"runCommand",function(args -> {if(args.length==0)throw new IllegalArgumentException("runCommand requires a command");host.runPlayerCommand(player,Context.toString(args[0]));return commandResult();}));
                put(wrapped,"runCommandAsync",function(args -> {if(args.length==0)throw new IllegalArgumentException("runCommandAsync requires a command");host.runPlayerCommand(player,Context.toString(args[0]));return commandResult();}));
            }
        }
        put(wrapped,"addTag",function(args -> args.length>0&&host.addEntityTag(entity.id(),Context.toString(args[0]))));
        put(wrapped,"removeTag",function(args -> args.length>0&&host.removeEntityTag(entity.id(),Context.toString(args[0]))));
        put(wrapped,"hasTag",function(args -> args.length>0&&host.entityTags(entity.id()).contains(Context.toString(args[0]))));
        put(wrapped,"getTags",function(args -> {
            List<String> values=host.entityTags(entity.id());Scriptable a=Context.getCurrentContext().newArray(scope,values.size());
            for(int i=0;i<values.size();i++)a.put(i,a,values.get(i));return a;
        }));
        put(wrapped,"dimension",dimensions.computeIfAbsent(dimensionId,this::createDimension));
        put(wrapped,"getComponent",function(args -> {
            if(args.length==0)return null;String component=Context.toString(args[0]);
            if(!component.contains(":"))component="minecraft:"+component;
            if(component.equals("minecraft:health")){
                Scriptable health=object();Double current=host.entityHealth(entity.id());
                ((ScriptableObject)health).defineProperty("currentValue",()->{Double value=host.entityHealth(entity.id());return value==null?entity.health():value;},null,ScriptableObject.EMPTY);put(health,"effectiveMax",entity.maxHealth());put(health,"defaultValue",entity.maxHealth());
                put(health,"setCurrentValue",function(values -> {
                    if(values.length==0)return false;double target=Context.toNumber(values[0]);
                    if(entity.player()){
                        Player player=host.players().stream().filter(value->value.id().equals(entity.id())).findFirst().orElse(null);
                        return player!=null&&host.setPlayerHealth(player,target);
                    }
                    return host.setEntityHealth(entity.id(),target);
                }));
                put(health,"resetToDefaultValue",function(values -> entity.player()
                    ?host.players().stream().filter(value->value.id().equals(entity.id())).findFirst().map(player->host.setPlayerHealth(player,entity.maxHealth())).orElse(false)
                    :host.setEntityHealth(entity.id(),entity.maxHealth())));
                return health;
            }
            if(component.equals("minecraft:inventory")&&entity.player()){Player p=host.players().stream().filter(value->value.id().equals(entity.id())).findFirst().orElse(null);return p==null?null:inventoryComponent(p);}
            Map<String,Object> values=entity.components().get(component);
            if(values!=null){
                Scriptable componentObject=object();put(componentObject,"typeId",component);put(componentObject,"isValid",true);
                for(Map.Entry<String,Object> entry:values.entrySet())put(componentObject,entry.getKey(),toScriptValue(entry.getValue()));
                if(component.equals("minecraft:type_family"))put(componentObject,"getTypeFamilies",function(ignored -> stringArray(entity.families())));
                if(component.equals("minecraft:movement")){
                    final String componentId=component;
                    Object defaultValue=values.get("value");
                    ((ScriptableObject)componentObject).defineProperty("currentValue",()->{
                        Object currentValue=host.entityComponentValue(entity.id(),componentId,"value");
                        return currentValue==null?defaultValue:currentValue;
                    },null,ScriptableObject.EMPTY);
                    put(componentObject,"setCurrentValue",function(valuesToSet -> valuesToSet.length>0&&host.setEntityComponentValue(entity.id(),componentId,"value",Context.toNumber(valuesToSet[0]))));
                }
                if(component.equals("minecraft:scale"))put(componentObject,"value",entity.scale());
                if(component.equals("minecraft:collision_box")){put(componentObject,"width",entity.collisionWidth());put(componentObject,"height",entity.collisionHeight());}
                if(component.equals("minecraft:navigation")){
                    put(componentObject,"isNavigable",true);
                    ((ScriptableObject)componentObject).defineProperty("isPathing",()->host.entityIsNavigating(entity.id()),null,ScriptableObject.EMPTY);
                    put(componentObject,"navigateTo",function(valuesToSet -> {
                        if(valuesToSet.length==0||!(valuesToSet[0] instanceof Scriptable destination))return false;
                        int x=(int)Math.floor(coord(destination,"x")),y=(int)Math.floor(coord(destination,"y")),z=(int)Math.floor(coord(destination,"z"));
                        int maxDistance=valuesToSet.length>1&&valuesToSet[1] instanceof Scriptable options?(int)numberOption(options,"maxDistance",24):24;
                        return host.navigateEntityTo(entity.id(),x,y,z,maxDistance);
                    }));
                    put(componentObject,"stop",function(ignored -> host.stopEntityNavigation(entity.id())));
                }
                return componentObject;
            }
            if(component.equals("minecraft:type_family")){Scriptable c=object();put(c,"typeId",component);put(c,"getTypeFamilies",function(ignored -> stringArray(entity.families())));return c;}
            if(component.equals("minecraft:scale")){Scriptable c=object();put(c,"typeId",component);put(c,"value",entity.scale());return c;}
            if(component.equals("minecraft:collision_box")){Scriptable c=object();put(c,"typeId",component);put(c,"width",entity.collisionWidth());put(c,"height",entity.collisionHeight());return c;}
            return null;
        }));
        put(wrapped,"getComponents",function(args -> {
            Scriptable a=Context.getCurrentContext().newArray(scope,0);int i=0;
            Function getter=(Function)ScriptableObject.getProperty(wrapped,"getComponent");
            LinkedHashSet<String> ids=new LinkedHashSet<>(entity.components().keySet());ids.add("minecraft:health");
            if(entity.player())ids.add("minecraft:inventory");ids.add("minecraft:type_family");ids.add("minecraft:scale");ids.add("minecraft:collision_box");
            for(String component:ids){Object value=getter.call(Context.getCurrentContext(),scope,wrapped,new Object[]{component});if(value!=null&&value!=Undefined.instance)a.put(i++,a,value);}
            return a;
        }));
        put(wrapped,"triggerEvent",function(args -> args.length>0&&host.triggerEntityEvent(entity.id(),Context.toString(args[0]))));
        put(wrapped,"getDynamicProperty",function(args -> args.length==0?null:toScriptValue(entity.player()?host.playerDynamicProperty(entity.id(),Context.toString(args[0])):host.entityDynamicProperty(entity.id(),Context.toString(args[0])))));
        put(wrapped,"setDynamicProperty",function(args -> args.length<2?false:(entity.player()?host.setPlayerDynamicProperty(entity.id(),Context.toString(args[0]),toJavaValue(args[1])):host.setEntityDynamicProperty(entity.id(),Context.toString(args[0]),toJavaValue(args[1])))));
        put(wrapped,"getDynamicPropertyIds",function(args -> stringArray(entity.player()?host.playerDynamicPropertyIds(entity.id()):host.entityDynamicPropertyIds(entity.id()))));
        put(wrapped,"clearDynamicProperties",function(args -> {if(entity.player())host.clearPlayerDynamicProperties(entity.id());else host.clearEntityDynamicProperties(entity.id());return Undefined.instance;}));
        put(wrapped,"getProperty",function(args -> {
            if(args.length==0)return null;String propertyId=Context.toString(args[0]);Object current=host.entityProperty(entity.id(),propertyId);
            return toScriptValue(current!=null?current:entity.properties().get(propertyId));
        }));
        put(wrapped,"setProperty",function(args -> args.length<2?false:host.setEntityProperty(entity.id(),Context.toString(args[0]),toJavaValue(args[1]))));
        put(wrapped,"resetProperty",function(args -> {
            if(args.length==0)throw new IllegalArgumentException("resetProperty requires a property identifier");
            Object value=host.resetEntityProperty(entity.id(),Context.toString(args[0]));
            return value==null?Undefined.instance:toScriptValue(value);
        }));
        put(wrapped,"setDynamicProperties",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable values))throw new IllegalArgumentException("setDynamicProperties requires a record");
            for(Object key:values.getIds()){
                String identifier=String.valueOf(key);
                Object raw=key instanceof Number n?ScriptableObject.getProperty(values,n.intValue()):ScriptableObject.getProperty(values,identifier);
                if(!host.setEntityDynamicProperty(entity.id(),identifier,toJavaValue(raw)))
                    throw new IllegalArgumentException("Could not set entity dynamic property: "+identifier);
            }
            return Undefined.instance;
        }));
        put(wrapped,"getBlockStandingOn",function(args -> {
            int y=(int)Math.floor(entity.y()-0.01);
            if(!host.isChunkLoaded("minecraft:overworld",Math.floorDiv((int)Math.floor(entity.x()),16),Math.floorDiv((int)Math.floor(entity.z()),16)))return Undefined.instance;
            int minX=(int)Math.floor(entity.x()-entity.collisionWidth()/2.0),maxX=(int)Math.floor(entity.x()+entity.collisionWidth()/2.0);
            int minZ=(int)Math.floor(entity.z()-entity.collisionWidth()/2.0),maxZ=(int)Math.floor(entity.z()+entity.collisionWidth()/2.0);
            GameplayBlockCandidate best=null;
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
                Block candidate=host.blockAt("minecraft:overworld",x,y,z);
                if(candidate==null||!candidate.solid())continue;
                double dx=x+0.5-entity.x(),dz=z+0.5-entity.z(),distance=dx*dx+dz*dz;
                if(best==null||distance<best.distance())best=new GameplayBlockCandidate(x,y,z,distance);
            }
            return best==null?Undefined.instance:block("minecraft:overworld",vector(best.x(),best.y(),best.z()));
        }));
        put(wrapped,"getAllBlocksStandingOn",function(args -> {
            int y=(int)Math.floor(entity.y()-0.01);
            int minX=(int)Math.floor(entity.x()-entity.collisionWidth()/2.0),maxX=(int)Math.floor(entity.x()+entity.collisionWidth()/2.0);
            int minZ=(int)Math.floor(entity.z()-entity.collisionWidth()/2.0),maxZ=(int)Math.floor(entity.z()+entity.collisionWidth()/2.0);
            Scriptable blocks=Context.getCurrentContext().newArray(scope,0);int index=0;
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
                Block candidate=host.blockAt("minecraft:overworld",x,y,z);
                if(candidate!=null&&candidate.solid())blocks.put(index++,blocks,block("minecraft:overworld",vector(x,y,z)));
            }
            return blocks;
        }));
        put(wrapped,"getAABB",function(args -> {
            Scriptable bounds=object();
            double halfWidth=entity.collisionWidth()/2.0,halfHeight=entity.collisionHeight()/2.0;
            put(bounds,"center",vector(entity.x(),entity.y()+halfHeight,entity.z()));
            put(bounds,"extent",vector(halfWidth,halfHeight,halfWidth));
            return bounds;
        }));
        put(wrapped,"matches",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable supplied))throw new IllegalArgumentException("matches requires EntityQueryOptions");
            return entityMatchesQuery(entity,supplied);
        }));
        put(wrapped,"getDynamicPropertyTotalByteCount",function(args -> dynamicPropertyByteCount(entity.id(),entity.player())));
        put(wrapped,"getPropertyIds",function(args -> stringArray(host.entityPropertyIds(entity.id()).isEmpty()?entity.properties().keySet():host.entityPropertyIds(entity.id()))));
        put(wrapped,"getComponentGroups",function(args -> stringArray(entity.componentGroups())));
        put(wrapped,"hasComponent",function(args -> {
            if(args.length==0)return false;String component=Context.toString(args[0]);if(!component.contains(":"))component="minecraft:"+component;
            return component.equals("minecraft:health")||entity.player()&&component.equals("minecraft:inventory")||entity.components().containsKey(component)||component.equals("minecraft:type_family")||component.equals("minecraft:scale")||component.equals("minecraft:collision_box");
        }));
        put(wrapped,"addEffect",function(args -> {
            if(args.length<2)throw new IllegalArgumentException("addEffect requires an effect type and duration");
            String type=Context.toString(args[0]);int duration=(int)Context.toNumber(args[1]);
            Scriptable options=args.length>2&&args[2] instanceof Scriptable value?value:null;
            int amplifier=options==null?0:(int)numberOption(options,"amplifier",0);
            boolean ambient=options!=null&&Context.toBoolean(ScriptableObject.getProperty(options,"ambient"));
            Object particles=options==null?Scriptable.NOT_FOUND:ScriptableObject.getProperty(options,"showParticles");
            boolean showParticles=particles==Scriptable.NOT_FOUND||Context.toBoolean(particles);
            if(!host.addEntityEffect(entity.id(),type,duration,amplifier,ambient,showParticles))return Undefined.instance;
            EntityEffectSnapshot effect=host.entityEffect(entity.id(),type);return effect==null?Undefined.instance:effectObject(effect);
        }));
        put(wrapped,"getEffect",function(args -> {
            if(args.length==0)return Undefined.instance;EntityEffectSnapshot effect=host.entityEffect(entity.id(),Context.toString(args[0]));
            return effect==null?Undefined.instance:effectObject(effect);
        }));
        put(wrapped,"getEffects",function(args -> {
            List<EntityEffectSnapshot> effects=host.entityEffects(entity.id());Scriptable result=Context.getCurrentContext().newArray(scope,effects.size());
            for(int i=0;i<effects.size();i++)result.put(i,result,effectObject(effects.get(i)));return result;
        }));
        put(wrapped,"removeEffect",function(args -> args.length>0&&host.removeEntityEffect(entity.id(),Context.toString(args[0]))));
        put(wrapped,"applyDamage",function(args -> args.length>0&&host.damageEntity(entity.id(),Context.toNumber(args[0]),"entity_attack")));
        put(wrapped,"kill",function(args -> host.damageEntity(entity.id(),entity.health()+entity.maxHealth(),"override")));
        put(wrapped,"teleport",function(args -> {if(args.length==0||!(args[0] instanceof Scriptable pos))throw new IllegalArgumentException("teleport requires a destination");return host.teleportEntity(entity.id(),coord(pos,"x"),coord(pos,"y"),coord(pos,"z"));}));
        put(wrapped,"getVelocity",function(args -> {Vector3Snapshot velocity=host.entityVelocity(entity.id());return vector(velocity.x(),velocity.y(),velocity.z());}));
        put(wrapped,"applyImpulse",function(args -> {if(args.length==0||!(args[0] instanceof Scriptable impulse))throw new IllegalArgumentException("applyImpulse requires a vector");return host.applyEntityImpulse(entity.id(),coord(impulse,"x"),coord(impulse,"y"),coord(impulse,"z"));}));
        put(wrapped,"clearVelocity",function(args -> host.clearEntityVelocity(entity.id())));
        return wrapped;
    }

    private static int blockContainerSize(String typeId){return switch(typeId){case "minecraft:chest","minecraft:trapped_chest","minecraft:barrel"->27;case "minecraft:hopper"->5;case "minecraft:dispenser","minecraft:dropper"->9;case "minecraft:furnace","minecraft:blast_furnace","minecraft:smoker"->3;case "minecraft:brewing_stand"->5;default->0;};}

    private Scriptable blockInventoryComponent(String dimension,int x,int y,int z,int size){
        Scriptable component=object(),container=object();put(component,"typeId","minecraft:inventory");put(component,"isValid",true);put(container,"size",size);
        java.util.function.Supplier<List<Item>> contents=()->host.blockInventory(dimension,x,y,z);
        ((ScriptableObject)container).defineProperty("emptySlotsCount",()->Math.max(0,size-(int)contents.get().stream().filter(item->item.amount()>0).count()),null,ScriptableObject.EMPTY);
        put(container,"getItem",function(args->{if(args.length==0)return null;int slot=(int)Context.toNumber(args[0]);if(slot<0||slot>=size)return null;Item item=contents.get().stream().filter(value->value.slot()==slot).findFirst().orElse(null);return item==null?null:itemStack(item.typeId(),item.amount(),item.maxAmount(),item.damage());}));
        put(container,"setItem",function(args->{if(args.length<2||!(args[1] instanceof Scriptable stack))return false;int slot=(int)Context.toNumber(args[0]);String type=stringOption(stack,"typeId");int amount=(int)numberOption(stack,"amount",1),damage=(int)numberOption(stack,"damage",0);if(amount==0)return host.setBlockInventorySlot(dimension,x,y,z,slot,"minecraft:air",0,0);return !type.isBlank()&&host.setBlockInventorySlot(dimension,x,y,z,slot,type,amount,damage);}));
        put(container,"addItem",function(args->{if(args.length==0||!(args[0] instanceof Scriptable stack))return null;String type=stringOption(stack,"typeId");int remaining=(int)numberOption(stack,"amount",1),damage=(int)numberOption(stack,"damage",0);if(type.isBlank()||remaining<1)return args[0];for(Item existing:new ArrayList<>(contents.get())){if(!existing.typeId().equals(type)||existing.damage()!=damage||existing.amount()>=existing.maxAmount())continue;int moved=Math.min(remaining,existing.maxAmount()-existing.amount());if(host.setBlockInventorySlot(dimension,x,y,z,existing.slot(),type,existing.amount()+moved,damage))remaining-=moved;if(remaining==0)return null;}for(int slot=0;slot<size&&remaining>0;slot++){final int target=slot;if(contents.get().stream().anyMatch(item->item.slot()==target))continue;int moved=Math.min(remaining,64);if(host.setBlockInventorySlot(dimension,x,y,z,slot,type,moved,damage))remaining-=moved;}return remaining==0?null:itemStack(type,remaining,64,damage);}));
        put(container,"removeItem",function(args->{if(args.length<2)return false;int slot=(int)Context.toNumber(args[0]),amount=(int)Context.toNumber(args[1]);Item item=contents.get().stream().filter(value->value.slot()==slot).findFirst().orElse(null);if(item==null||amount<1||amount>item.amount())return false;return host.setBlockInventorySlot(dimension,x,y,z,slot,item.typeId(),item.amount()-amount,item.damage());}));
        put(container,"contains",function(args->{if(args.length==0||!(args[0] instanceof Scriptable stack))return false;String type=stringOption(stack,"typeId");int amount=(int)numberOption(stack,"amount",1);return contents.get().stream().filter(item->item.typeId().equals(type)).mapToInt(Item::amount).sum()>=amount;}));
        put(component,"container",container);return component;
    }

    private Scriptable inventoryComponent(Player player) {
        Scriptable component=object();
        Scriptable container=object();
        put(container,"size",36);
        ((ScriptableObject)container).defineProperty("emptySlotsCount",
                ()->Math.max(0,36-host.playerInventory(player).size()),null,ScriptableObject.EMPTY);
        put(container,"getItem",function(args -> {
            if(args.length==0)return null;int slot=(int)Context.toNumber(args[0]);
            Item item=host.playerInventory(player).stream().filter(value->value.slot()==slot).findFirst().orElse(null);
            return item==null?null:itemStack(item.typeId(),item.amount(),item.maxAmount(),item.damage());
        }));
        put(container,"setItem",function(args -> {
            if(args.length<2||!(args[1] instanceof Scriptable stack))return false;
            int slot=(int)Context.toNumber(args[0]);String type=stringOption(stack,"typeId");int amount=(int)numberOption(stack,"amount",1);
            return host.setPlayerSlot(player,slot,type,amount);
        }));
        put(container,"addItem",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable stack))return null;
            String type=stringOption(stack,"typeId");int amount=(int)numberOption(stack,"amount",1);
            return host.givePlayerItem(player,type,amount)?null:args[0];
        }));
        put(container,"removeItem",function(args -> {
            if(args.length<2)return false;int slot=(int)Context.toNumber(args[0]);int amount=(int)Context.toNumber(args[1]);
            Item item=host.playerInventory(player).stream().filter(value->value.slot()==slot).findFirst().orElse(null);
            return item!=null&&host.removePlayerItem(player,item.typeId(),Math.min(amount,item.amount()));
        }));
        put(container,"contains",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable stack))return false;
            String type=stringOption(stack,"typeId");int amount=(int)numberOption(stack,"amount",1);
            return host.playerInventory(player).stream().filter(item->item.typeId().equals(type)).mapToInt(Item::amount).sum()>=amount;
        }));
        put(component,"container",container);
        return component;
    }

    private Scriptable itemStack(String typeId,int amount) {
        return itemStack(typeId,amount,64,0);
    }

    private Scriptable itemStack(String typeId,int amount,int maxAmount,int damage) {
        int maxDurability=Math.max(0,host.itemMaxDurability(typeId));
        if(typeId==null||typeId.isBlank()||maxAmount<1||maxAmount>99||amount<0||amount>maxAmount||damage<0||(maxDurability>0&&damage>maxDurability))
            throw new IllegalArgumentException("Invalid ItemStack data");
        Scriptable stack=object();int[] currentAmount={amount},currentDamage={damage};
        put(stack,"typeId",typeId);
        ((ScriptableObject)stack).defineProperty("amount",()->currentAmount[0],value->{
            double numeric=Context.toNumber(value);
            if(!Double.isFinite(numeric)||numeric!=Math.rint(numeric)||numeric<0||numeric>maxAmount)
                throw Context.reportRuntimeError("ItemStack amount must be an integer between 0 and maxAmount");
            currentAmount[0]=(int)numeric;
        },ScriptableObject.EMPTY);
        ((ScriptableObject)stack).defineProperty("damage",()->currentDamage[0],value->{
            double numeric=Context.toNumber(value);
            if(!Double.isFinite(numeric)||numeric!=Math.rint(numeric)||numeric<0||(maxDurability>0&&numeric>maxDurability))
                throw Context.reportRuntimeError("ItemStack damage is outside the item's durability range");
            currentDamage[0]=(int)numeric;
        },ScriptableObject.EMPTY);
        put(stack,"maxAmount",maxAmount);put(stack,"isStackable",maxAmount>1);
        ((ScriptableObject)stack).defineProperty("isEmpty",()->currentAmount[0]==0,null,ScriptableObject.EMPTY);
        ((ScriptableObject)stack).defineProperty("isValid",()->currentAmount[0]>0,null,ScriptableObject.EMPTY);
        put(stack,"clone",function(args -> itemStack(typeId,currentAmount[0],maxAmount,currentDamage[0])));
        put(stack,"matches",function(args -> {
            if(args.length==0||!(args[0] instanceof Scriptable other))return false;
            String otherType=stringOption(other,"typeId");int otherDamage=(int)numberOption(other,"damage",0);
            return typeId.equals(otherType)&&currentDamage[0]==otherDamage;
        }));
        put(stack,"hasComponent",function(args -> {if(args.length==0)return false;String id=normalizeIdentifier(Context.toString(args[0]));return id.equals("minecraft:durability")&&maxDurability>0||host.itemComponents(typeId).containsKey(id);}));
        put(stack,"getComponent",function(args -> {
            if(args.length==0)return null;String id=normalizeIdentifier(Context.toString(args[0]));
            if(id.equals("minecraft:durability")&&maxDurability>0){
                Scriptable durability=object();put(durability,"typeId",id);put(durability,"maxDurability",maxDurability);
                ((ScriptableObject)durability).defineProperty("damage",()->currentDamage[0],value->{double numeric=Context.toNumber(value);if(!Double.isFinite(numeric)||numeric!=Math.rint(numeric)||numeric<0||numeric>maxDurability)throw Context.reportRuntimeError("Durability damage out of range");currentDamage[0]=(int)numeric;},ScriptableObject.EMPTY);
                put(durability,"isValid",true);return durability;
            }
            Object raw=host.itemComponents(typeId).get(id);if(!(raw instanceof Map<?,?> values))return null;
            Scriptable component=object();put(component,"typeId",id);put(component,"isValid",true);
            values.forEach((key,value)->put(component,String.valueOf(key),toScriptValue(value)));return component;
        }));
        put(stack,"getComponents",function(args -> {
            Scriptable result=Context.getCurrentContext().newArray(scope,0);int index=0;
            if(maxDurability>0){Object getterValue=ScriptableObject.getProperty(stack,"getComponent");if(getterValue instanceof Function getter){Object value=getter.call(Context.getCurrentContext(),scope,stack,new Object[]{"minecraft:durability"});result.put(index++,result,value);}}
            for(String id:host.itemComponents(typeId).keySet()){Object getterValue=ScriptableObject.getProperty(stack,"getComponent");if(getterValue instanceof Function getter){Object value=getter.call(Context.getCurrentContext(),scope,stack,new Object[]{id});if(value!=null)result.put(index++,result,value);}}
            return result;
        }));
        return stack;
    }

    private static String normalizeIdentifier(String id){return id.contains(":")?id:"minecraft:"+id;}

    private Object toJavaValue(Object value){
        if(value==null||value==Undefined.instance)return null;
        if(value instanceof NativeJavaObject wrapped)return toJavaValue(wrapped.unwrap());
        if(value instanceof Scriptable scriptable){
            Object length=ScriptableObject.getProperty(scriptable,"length");
            if(length!=Scriptable.NOT_FOUND&&length instanceof Number n){
                List<Object> result=new ArrayList<>();for(int i=0;i<n.intValue();i++)result.add(toJavaValue(ScriptableObject.getProperty(scriptable,i)));return result;
            }
            Map<String,Object> result=new LinkedHashMap<>();for(Object key:scriptable.getIds())result.put(String.valueOf(key),toJavaValue(ScriptableObject.getProperty(scriptable,String.valueOf(key))));return result;
        }
        if(value instanceof Number||value instanceof String||value instanceof Boolean)return value;
        return Context.toString(value);
    }
    private Scriptable stringArray(Collection<String> values){Scriptable a=Context.getCurrentContext().newArray(scope,values.size());int i=0;for(String value:values)a.put(i++,a,value);return a;}
    @SuppressWarnings("unchecked")
    private Object toScriptValue(Object value){
        if(value==null)return null;
        if(value instanceof Map<?,?> map){Scriptable result=object();for(Map.Entry<?,?> entry:map.entrySet())put(result,String.valueOf(entry.getKey()),toScriptValue(entry.getValue()));return result;}
        if(value instanceof Collection<?> collection){Scriptable result=Context.getCurrentContext().newArray(scope,collection.size());int i=0;for(Object item:collection)result.put(i++,result,toScriptValue(item));return result;}
        return value;
    }

    private Scriptable vector(double x,double y,double z){Scriptable v=object();put(v,"x",x);put(v,"y",y);put(v,"z",z);return v;}
    private static double coord(Scriptable v,String key){Object n=ScriptableObject.getProperty(v,key);if(n==Scriptable.NOT_FOUND)throw new IllegalArgumentException("Vector3 missing "+key);return Context.toNumber(n);}


    private Scriptable commandResult() {
        Scriptable result = object();
        put(result, "successCount", 1);
        put(result, "statusMessage", "");
        return result;
    }

    private Scriptable filterPlayers(Scriptable source, Object optionsValue) {
        if (!(optionsValue instanceof Scriptable options)) return source;
        String name=stringOption(options,"name"),type=stringOption(options,"type");
        int limit=(int)numberOption(options,"limit",Integer.MAX_VALUE);
        double maxDistance=numberOption(options,"maxDistance",Double.POSITIVE_INFINITY),minDistance=numberOption(options,"minDistance",0);
        Scriptable origin=ScriptableObject.getProperty(options,"location") instanceof Scriptable value?value:null;
        Set<String> requiredTags=new HashSet<>(),excludedTags=new HashSet<>();
        Object scoreValue=ScriptableObject.getProperty(options,"scoreOptions");Scriptable scoreOptions=scoreValue instanceof Scriptable value?value:null;
        readStringSet(options,"tags",requiredTags);readStringSet(options,"excludeTags",excludedTags);
        List<Scriptable> matches=new ArrayList<>();
        for(Object value:source.getIds()){
            Object candidate=value instanceof Number n?ScriptableObject.getProperty(source,n.intValue()):ScriptableObject.getProperty(source,String.valueOf(value));
            if(!(candidate instanceof Scriptable player))continue;
            String playerName=Context.toString(ScriptableObject.getProperty(player,"name"));
            String playerType=Context.toString(ScriptableObject.getProperty(player,"typeId"));
            String id=Context.toString(ScriptableObject.getProperty(player,"id"));
            if(!name.isEmpty()&&!name.equals(playerName))continue;
            if(!type.isEmpty()&&!type.equals(playerType))continue;
            Set<String> playerTags=new HashSet<>(host.entityTags(id));
            if(!playerTags.containsAll(requiredTags)||!Collections.disjoint(playerTags,excludedTags))continue;
            if(scoreOptions!=null&&!matchesScoreOptions(id,scoreOptions))continue;
            if(origin!=null){
                Scriptable loc=(Scriptable)ScriptableObject.getProperty(player,"location");
                double distance=Math.sqrt(Math.pow(coord(loc,"x")-coord(origin,"x"),2)+Math.pow(coord(loc,"y")-coord(origin,"y"),2)+Math.pow(coord(loc,"z")-coord(origin,"z"),2));
                if(distance>maxDistance||distance<minDistance)continue;
            }
            matches.add(player);
        }
        if(origin!=null&&(numberOption(options,"closest",0)>0||numberOption(options,"farthest",0)>0)){
            matches.sort(Comparator.comparingDouble(player->{Scriptable loc=(Scriptable)ScriptableObject.getProperty(player,"location");return Math.pow(coord(loc,"x")-coord(origin,"x"),2)+Math.pow(coord(loc,"y")-coord(origin,"y"),2)+Math.pow(coord(loc,"z")-coord(origin,"z"),2);}));
            if(numberOption(options,"farthest",0)>0)Collections.reverse(matches);
        }
        int closest=(int)numberOption(options,"closest",0),farthest=(int)numberOption(options,"farthest",0);
        int count=Math.min(matches.size(),Math.max(0,Math.min(limit,closest>0?closest:farthest>0?farthest:limit)));
        Scriptable filtered=Context.getCurrentContext().newArray(scope,count);
        for(int i=0;i<count;i++)filtered.put(i,filtered,matches.get(i));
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
            put(wrapped,"scoreboardIdentity",scoreboardIdentity(player.id(),player.name()));
            put(wrapped, "isValid", true);
            Entity snapshot=host.entities("minecraft:overworld").stream().filter(e->e.player()&&e.id().equals(player.id())).findFirst().orElse(null);
            put(wrapped,"location",snapshot==null?vector(0,0,0):vector(snapshot.x(),snapshot.y(),snapshot.z()));
            put(wrapped,"nameTag",player.name());
            put(wrapped,"addTag",function(args -> args.length>0&&host.addEntityTag(player.id(),Context.toString(args[0]))));
            put(wrapped,"removeTag",function(args -> args.length>0&&host.removeEntityTag(player.id(),Context.toString(args[0]))));
            put(wrapped,"hasTag",function(args -> args.length>0&&host.entityTags(player.id()).contains(Context.toString(args[0]))));
            put(wrapped,"getTags",function(args -> {
                List<String> values=host.entityTags(player.id());Scriptable a=Context.getCurrentContext().newArray(scope,values.size());
                for(int i=0;i<values.size();i++)a.put(i,a,values.get(i));return a;
            }));
            put(wrapped,"getDynamicProperty",function(args -> {
                if(args.length==0)return Undefined.instance;Object value=host.playerDynamicProperty(player.id(),Context.toString(args[0]));
                if(value instanceof Map<?,?> map)return vector(((Number)map.get("x")).doubleValue(),((Number)map.get("y")).doubleValue(),((Number)map.get("z")).doubleValue());
                return value==null?Undefined.instance:value;
            }));
            put(wrapped,"setDynamicProperty",function(args -> {
                if(args.length<2)throw new IllegalArgumentException("setDynamicProperty requires an identifier and value");
                String id=Context.toString(args[0]);Object value=toJavaValue(args[1]);
                if(!(value==null||value instanceof String||value instanceof Number||value instanceof Boolean||value instanceof Map<?,?>))throw new IllegalArgumentException("Unsupported player dynamic property value");
                if(!host.setPlayerDynamicProperty(player.id(),id,value))throw new IllegalArgumentException("Could not set player dynamic property: "+id);
                return Undefined.instance;
            }));
            put(wrapped,"setDynamicProperties",function(args -> {
                if(args.length==0||!(args[0] instanceof Scriptable values))throw new IllegalArgumentException("setDynamicProperties requires a record");
                for(Object key:values.getIds()){
                    String id=String.valueOf(key);Object raw=key instanceof Number n?ScriptableObject.getProperty(values,n.intValue()):ScriptableObject.getProperty(values,id);
                    if(!host.setPlayerDynamicProperty(player.id(),id,toJavaValue(raw)))throw new IllegalArgumentException("Could not set player dynamic property: "+id);
                }
                return Undefined.instance;
            }));
            put(wrapped,"getDynamicPropertyIds",function(args -> stringArray(host.playerDynamicPropertyIds(player.id()))));
            put(wrapped,"getDynamicPropertyTotalByteCount",function(args -> dynamicPropertyByteCount(player.id(),true)));
            put(wrapped,"clearDynamicProperties",function(args -> {host.clearPlayerDynamicProperties(player.id());return Undefined.instance;}));
            put(wrapped,"getComponent",function(args -> {
                if(args.length==0)return null;String component=Context.toString(args[0]);
                if(component.equals("minecraft:health")||component.equals("health")){
                    Scriptable health=object();double current=snapshot==null?20:snapshot.health();
                    put(health,"currentValue",current);put(health,"effectiveMax",20);put(health,"defaultValue",20);
                    put(health,"setCurrentValue",function(values -> values.length>0&&host.setPlayerHealth(player,Context.toNumber(values[0]))));
                    return health;
                }
                if(component.equals("minecraft:inventory")||component.equals("inventory"))return inventoryComponent(player);
                return null;
            }));
            put(wrapped,"getComponents",function(args -> {Scriptable a=Context.getCurrentContext().newArray(scope,0);a.put(0,a,ScriptableObject.getProperty(wrapped,"getComponent"));return a;}));
            put(wrapped,"hasComponent",function(args -> args.length>0&&(Context.toString(args[0]).contains("health")||Context.toString(args[0]).contains("inventory"))));
            put(wrapped,"teleport",function(args -> {
                if(args.length==0||!(args[0] instanceof Scriptable pos))return false;
                return host.teleportPlayer(player,coord(pos,"x"),coord(pos,"y"),coord(pos,"z"));
            }));
            put(wrapped,"sendMessage", function(args -> {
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

    private Object scheduleJob(Object[] args) {
        if(args.length==0||!(args[0] instanceof Scriptable iterator))throw new IllegalArgumentException("system.runJob requires a generator iterator");
        Object nextValue=ScriptableObject.getProperty(iterator,"next");
        if(!(nextValue instanceof Function next))throw new IllegalArgumentException("system.runJob argument must provide next()");
        long id=ids.incrementAndGet();
        Function callback=function(ignored -> {
            Context cx=Context.getCurrentContext();
            Object stepValue=next.call(cx,scope,iterator,Context.emptyArgs);
            if(!(stepValue instanceof Scriptable step))throw new IllegalStateException("Generator next() must return an iterator result");
            Object done=ScriptableObject.getProperty(step,"done");
            if(Context.toBoolean(done))stoppedTasks.add(id);
            return Undefined.instance;
        });
        tasks.add(new Task(id,tick+1,1,callback));
        return id;
    }

    private record ModuleProgram(String source,Map<String,String> exports) {}

    private ModuleProgram preprocessModule(String source) {
        Map<String,String> exports=new LinkedHashMap<>();
        java.util.regex.Matcher declaration=java.util.regex.Pattern.compile(
                "(?m)^\\s*export\\s+(?:const|let|var|function|class)\\s+([A-Za-z_$][\\w$]*)").matcher(source);
        while(declaration.find())exports.put(declaration.group(1),declaration.group(1));

        java.util.regex.Matcher exportList=java.util.regex.Pattern.compile(
                "(?m)^\\s*export\\s*\\{([^}]+)}\\s*;?\\s*$").matcher(source);
        StringBuffer exportRewritten=new StringBuffer();
        while(exportList.find()){
            for(String raw:exportList.group(1).split(",")){
                String[] alias=raw.trim().split("\\s+as\\s+");
                String local=alias[0].trim(), exported=alias.length>1?alias[1].trim():local;
                if(!local.matches("[A-Za-z_$][\\w$]*")||!exported.matches("[A-Za-z_$][\\w$]*"))
                    throw new IllegalArgumentException("Invalid JavaScript export: "+raw);
                exports.put(exported,local);
            }
            exportList.appendReplacement(exportRewritten,"");
        }
        exportList.appendTail(exportRewritten);
        source=exportRewritten.toString();
        source=source.replaceAll("(?m)^\\s*export\\s+(?=(const|let|var|function|class)\\b)","");
        source=source.replaceAll("(?m)^\\s*(?:const|let)\\s+(?=[A-Za-z_$])","var ");
        source=source.replaceAll("(?m)^\\s*export\\s+default\\s+","exports.default = ");

        java.util.regex.Pattern namespaceImport=java.util.regex.Pattern.compile(
                "(?m)^\\s*import\\s+\\*\\s+as\\s+([A-Za-z_$][\\w$]*)\\s+from\\s+['\"]([^'\"]+)['\"];?\\s*$");
        java.util.regex.Matcher namespaceMatcher=namespaceImport.matcher(source);
        StringBuffer rewritten=new StringBuffer();
        while(namespaceMatcher.find()){
            String statement="const "+namespaceMatcher.group(1)+" = require("+jsonQuote(namespaceMatcher.group(2))+");";
            namespaceMatcher.appendReplacement(rewritten,java.util.regex.Matcher.quoteReplacement(statement));
        }
        namespaceMatcher.appendTail(rewritten);
        source=rewritten.toString();

        java.util.regex.Pattern namedImport=java.util.regex.Pattern.compile(
                "(?m)^\\s*import\\s*\\{([^}]+)}\\s*from\\s*['\"]([^'\"]+)['\"];?\\s*$");
        java.util.regex.Matcher namedMatcher=namedImport.matcher(source);
        rewritten=new StringBuffer();
        int importIndex=0;
        while(namedMatcher.find()){
            String moduleSpecifier=namedMatcher.group(2);
            String moduleVariable="__powertodium_import_"+(importIndex++);
            StringBuilder declarations=new StringBuilder("const "+moduleVariable+" = require("+jsonQuote(moduleSpecifier)+");\n");
            boolean builtIn=moduleSpecifier.startsWith("@minecraft/");
            for(String raw:namedMatcher.group(1).split(",")){
                String[] alias=raw.trim().split("\\s+as\\s+");
                String imported=alias[0].trim(),local=alias.length>1?alias[1].trim():imported;
                if(!imported.matches("[A-Za-z_$][\\w$]*")||!local.matches("[A-Za-z_$][\\w$]*"))
                    throw new IllegalArgumentException("Invalid JavaScript import: "+raw);
                if(builtIn&&local.equals(imported))continue;
                declarations.append("const ").append(local).append(" = ").append(moduleVariable).append(".").append(imported).append(";\n");
            }
            namedMatcher.appendReplacement(rewritten,java.util.regex.Matcher.quoteReplacement(declarations.toString()));
        }
        namedMatcher.appendTail(rewritten);
        source=rewritten.toString();

        java.util.regex.Pattern defaultImport=java.util.regex.Pattern.compile(
                "(?m)^\\s*import\\s+([A-Za-z_$][\\w$]*)\\s+from\\s+['\"]([^'\"]+)['\"];?\\s*$");
        java.util.regex.Matcher defaultMatcher=defaultImport.matcher(source);
        rewritten=new StringBuffer();
        while(defaultMatcher.find()){
            String statement="const "+defaultMatcher.group(1)+" = require("+jsonQuote(defaultMatcher.group(2))+").default;";
            defaultMatcher.appendReplacement(rewritten,java.util.regex.Matcher.quoteReplacement(statement));
        }
        defaultMatcher.appendTail(rewritten);
        source=rewritten.toString();

        java.util.regex.Pattern sideEffectImport=java.util.regex.Pattern.compile(
                "(?m)^\\s*import\\s+['\"]([^'\"]+)['\"];?\\s*$");
        java.util.regex.Matcher sideEffectMatcher=sideEffectImport.matcher(source);
        rewritten=new StringBuffer();
        while(sideEffectMatcher.find()){
            sideEffectMatcher.appendReplacement(rewritten,java.util.regex.Matcher.quoteReplacement("require("+jsonQuote(sideEffectMatcher.group(1))+");"));
        }
        sideEffectMatcher.appendTail(rewritten);
        return new ModuleProgram(rewritten.toString(),exports);
    }

    private Path moduleRoot(Path entryPoint) throws java.io.IOException {
        Path realEntry=entryPoint.toRealPath();
        Path cursor=realEntry.getParent();
        while(cursor!=null){
            if(Files.isRegularFile(cursor.resolve("manifest.json")))return cursor.toRealPath();
            cursor=cursor.getParent();
        }
        return realEntry.getParent();
    }

    private Object requireModule(String specifier,Path importer,Path root,int depth) throws Exception {
        if("@minecraft/server".equals(specifier)||"@minecraft/server-ui".equals(specifier))return scope;
        if(depth>64)throw new IllegalStateException("JavaScript module dependency depth exceeded");
        if(specifier==null||!specifier.startsWith("."))
            throw new IllegalArgumentException("Unsupported behavior-pack module: "+specifier);
        Path requested=importer.getParent().resolve(specifier).normalize();
        if(!requested.startsWith(root))throw new SecurityException("JavaScript import escapes its behavior pack: "+specifier);
        Path resolved=requested;
        if(!Files.isRegularFile(resolved)&&!resolved.toString().endsWith(".js"))resolved=Path.of(resolved+".js");
        if(!Files.isRegularFile(resolved)&&Files.isDirectory(requested))resolved=requested.resolve("index.js");
        if(!Files.isRegularFile(resolved))throw new IllegalArgumentException("JavaScript module not found: "+specifier);
        Path realRoot=root.toRealPath(),realResolved=resolved.toRealPath();
        if(!realResolved.startsWith(realRoot))throw new SecurityException("JavaScript import resolves outside its behavior pack: "+specifier);
        return loadModuleInternal(realResolved,realRoot,depth+1);
    }

    private Scriptable loadModuleInternal(Path entryPoint,Path root,int depth) throws Exception {
        if(!Files.isRegularFile(entryPoint))throw new IllegalArgumentException("Script entry does not exist: "+entryPoint);
        Path absolute=entryPoint.toRealPath();
        Path normalizedRoot=root.toRealPath();
        if(!absolute.startsWith(normalizedRoot))throw new SecurityException("JavaScript module is outside its behavior pack");
        if(moduleCache.size()>=512&&!moduleCache.containsKey(absolute))throw new IllegalStateException("Behavior pack module limit exceeded");
        Scriptable cached=moduleCache.get(absolute);
        if(cached!=null)return cached;
        if(!Files.isRegularFile(absolute))throw new IllegalArgumentException("Script entry does not exist: "+absolute);
        String source=Files.readString(absolute);
        if(source.length()>2*1024*1024)throw new IllegalArgumentException("Script exceeds 2 MiB");
        ModuleProgram program=preprocessModule(source);
        Context cx=Context.getCurrentContext();
        boolean entered=false;
        if(cx==null){cx=Context.enter();entered=true;cx.setClassShutter(name->false);}
        Scriptable exports=object();
        moduleCache.put(absolute,exports);
        try{
            cx.setOptimizationLevel(-1);
            cx.setLanguageVersion(Context.VERSION_ES6);
            Scriptable moduleScope=cx.newObject(scope);
            moduleScope.setPrototype(scope);
            moduleScope.setParentScope(null);
            put(moduleScope,"exports",exports);
            Scriptable module=object();
            put(module,"exports",exports);
            put(moduleScope,"module",module);
            put(moduleScope,"require",function(args->{
                if(args.length==0)throw new IllegalArgumentException("require needs a module specifier");
                try{return requireModule(Context.toString(args[0]),absolute,normalizedRoot,depth);}
                catch(RuntimeException error){throw error;}
                catch(Exception error){throw new IllegalStateException("Could not load JavaScript dependency: "+error.getMessage(),error);}
            }));
            cx.evaluateString(moduleScope,program.source(),absolute.toString(),1,null);
            for(Map.Entry<String,String> exported:program.exports().entrySet()){
                Object value=ScriptableObject.getProperty(moduleScope,exported.getValue());
                if(value==Scriptable.NOT_FOUND)throw new IllegalStateException("Export was not defined: "+exported.getValue()+" in "+absolute);
                put(exports,exported.getKey(),value);
            }
            modules.add(absolute.toString());
            return exports;
        }catch(Exception error){
            moduleCache.remove(absolute);
            throw error;
        }finally{
            if(entered)Context.exit();
        }
    }

    @Override public void loadModule(Path entryPoint) throws Exception {
        ensureOpen();
        Path absolute=entryPoint.toAbsolutePath().normalize();
        if(!Files.isRegularFile(absolute))throw new IllegalArgumentException("Script entry does not exist: "+entryPoint);
        loadModuleInternal(absolute,moduleRoot(absolute),0);
    }

    /** Dispatches a cancellable gameplay event through the matching official before-event signal. */
    public boolean emitCancellableEvent(String eventName,Map<String,Object> payload) {
        String key=switch(eventName){
            case "entity.damage"->"beforeEvents.entityHurt";
            case "block.break"->"beforeEvents.playerBreakBlock";
            case "block.place"->"beforeEvents.playerPlaceBlock";
            case "player.quit"->"beforeEvents.playerLeave";
            case "player.chat"->"beforeEvents.chatSend";
            case "block.explode"->"beforeEvents.explosion";
            default->null;
        };
        if(key==null)return false;
        List<Function> listeners=eventListeners.get(key);
        if(listeners==null||listeners.isEmpty())return false;
        Context cx=Context.enter();
        try{
            Scriptable event=object();
            payload.forEach((name,value)->put(event,name,toJavaScript(value)));
            put(event,"cancel",false);
            for(Function listener:List.copyOf(listeners)){
                try{listener.call(cx,scope,scope,new Object[]{event});}
                catch(Exception e){log("ERROR",key+" subscriber failed: "+e.getMessage());}
            }
            return Context.toBoolean(ScriptableObject.getProperty(event,"cancel"));
        }finally{Context.exit();}
    }

    public void emitEvent(String eventName,Map<String,Object> payload) {
        String key=switch(eventName){
            case "entity.spawn"->"afterEvents.entitySpawn";
            case "entity.death"->"afterEvents.entityDie";
            case "entity.despawn"->"afterEvents.entityRemove";
            case "item.drop"->"afterEvents.itemDrop";
            case "item.pickup"->"afterEvents.itemPickup";
            case "entity.hurt","entity.damage"->"afterEvents.entityHurt";
            case "player.join"->"afterEvents.playerJoin";
            case "player.quit"->"afterEvents.playerLeave";
            case "player.chat"->"afterEvents.chatSend";
            case "block.explode"->"afterEvents.explosion";
            case "block.break"->"afterEvents.playerBreakBlock";
            case "block.place"->"afterEvents.playerPlaceBlock";
            case "player.death"->"afterEvents.entityDie";
            case "player.hotbar_select"->"afterEvents.playerHotbarSelectedSlotChange";
            case "world.load"->"afterEvents.worldLoad";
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
            Entity snapshot=host.entities("minecraft:overworld").stream().filter(entity->entity.player()&&entity.id().equals(found.id())).findFirst().orElse(null);
            Scriptable player=snapshot==null?object():wrapEntity(snapshot);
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

    @Override public void emitStartup() {
        log("INFO", "JavaScript behavior runtime started (" + modules.size() + " modules)");
        List<Function> startup=eventListeners.get("system.beforeEvents.startup");
        if(startup!=null&&!startup.isEmpty()){
            Context cx=Context.enter();
            try{
                Scriptable registry=object();
                put(registry,"registerClock",function(args -> {
                    if(args.length==0)throw new IllegalArgumentException("registerClock requires a name");
                    String name=Context.toString(args[0]);
                    if(!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||name.length()>128||name.startsWith("minecraft:"))
                        throw new IllegalArgumentException("Invalid or reserved world clock identifier: "+name);
                    if(worldClocks.containsKey(name))throw new IllegalArgumentException("World clock already registered: "+name);
                    if(worldClocks.size()>=256)throw new IllegalStateException("World clock limit reached");
                    WorldClockSnapshot saved=host.worldClockState(name);
                    ClockState state=new ClockState(name,saved==null?0:saved.time());if(saved!=null)state.paused=saved.paused();
                    if(args.length>1&&args[1] instanceof Scriptable options){
                        Object markers=ScriptableObject.getProperty(options,"timeMarkers");
                        if(markers instanceof Scriptable list)for(Object index:list.getIds()){
                            Object raw=index instanceof Number numericIndex?ScriptableObject.getProperty(list,numericIndex.intValue()):ScriptableObject.getProperty(list,String.valueOf(index));
                            if(raw instanceof Scriptable markerOptions){
                                ClockMarker marker=readClockMarker(markerOptions);
                                if(state.markers.size()>=256)throw new IllegalStateException("World clock marker limit reached");
                                if(state.markers.putIfAbsent(marker.name,marker)!=null)throw new IllegalArgumentException("Duplicate time marker: "+marker.name);
                            }
                        }
                    }
                    worldClocks.put(name,state);persistClock(state);return wrapClock(state);
                }));
                Scriptable event=object();put(event,"worldClockRegistry",registry);
                for(Function listener:List.copyOf(startup))try{listener.call(cx,scope,scope,new Object[]{event});}catch(Exception e){log("ERROR","startup subscriber failed: "+e.getMessage());}
            }finally{Context.exit();}
        }
        host.retainWorldClockStates(worldClocks.keySet());
        emitEvent("world.load",Map.of());
    }

    @Override public void tick(long tickNumber) throws Exception {
        ensureOpen();
        tick = tickNumber;
        ClockState overworld=worldClocks.get("minecraft:overworld");
        if(overworld!=null)advanceClock(overworld);
        put((Scriptable) ScriptableObject.getProperty(scope, "system"), "currentTick", tickNumber);
        advanceWorldClocks();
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
            if (task.interval > 0 && !stoppedTasks.remove(task.id)) tasks.add(new Task(task.id, tickNumber + task.interval, task.interval, task.callback));
        }
    }

    @Override public void close() {
        closed = true;
        tasks.clear();
        stoppedTasks.clear();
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
