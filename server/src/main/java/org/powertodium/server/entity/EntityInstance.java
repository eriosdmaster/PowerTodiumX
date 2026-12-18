package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Mutable runtime entity state: active components, groups, attributes and declared properties. */
public final class EntityInstance {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_EVENT_DEPTH = 32;
    private final EntityDefinition definition;
    private final EntityComponentRegistry componentRegistry;
    private final Map<String, JsonNode> activeComponents = new LinkedHashMap<>();
    private final Set<String> activeGroups = new LinkedHashSet<>();
    private final Map<String, Double> attributes = new LinkedHashMap<>();
    private final Map<String, JsonNode> properties = new LinkedHashMap<>();
    private final Map<String, JsonNode> builtInValues = new LinkedHashMap<>();
    private final Set<String> families = new LinkedHashSet<>();
    private double maxHealth = 20.0;
    private double scale = 1.0;
    private double collisionWidth = 0.6, collisionHeight = 1.8;
    private boolean hasGravity = true, hasCollision = true;
    private int ageTicks;
    private int timerRemaining = -1;
    private int ageableRemaining = -1;
    private final Set<Integer> activeEnvironmentTriggers = new LinkedHashSet<>();

    EntityInstance(EntityDefinition definition, EntityComponentRegistry componentRegistry) {
        this.definition = definition;
        this.componentRegistry = componentRegistry;
        initializeProperties(definition.properties());
        rebuildComponents();
    }

    private void initializeProperties(JsonNode schema) {
        if (!schema.isObject()) return;
        schema.fields().forEachRemaining(entry -> {
            JsonNode spec = entry.getValue();
            JsonNode defaultValue = spec.has("default") ? spec.get("default") : NullNode.getInstance();
            properties.put(entry.getKey(), defaultValue.deepCopy());
        });
    }

    public EntityDefinition definition() { return definition; }
    public String identifier() { return definition.identifier(); }
    public Map<String, JsonNode> components() { return immutableCopy(activeComponents); }
    public Set<String> activeComponentGroups() { return Collections.unmodifiableSet(new LinkedHashSet<>(activeGroups)); }
    public Map<String, Double> attributes() { return Collections.unmodifiableMap(new LinkedHashMap<>(attributes)); }
    public Map<String, JsonNode> properties() { return immutableCopy(properties); }
    public Set<String> families() { return Collections.unmodifiableSet(new LinkedHashSet<>(families)); }
    public double health() { return attributes.getOrDefault("minecraft:health", maxHealth); }
    public double maxHealth() { return maxHealth; }
    public double scale() { return scale; }
    public boolean fireImmune() { return activeComponents.containsKey("minecraft:fire_immune"); }
    public double collisionWidth() { return collisionWidth; }
    public double collisionHeight() { return collisionHeight; }
    public boolean hasGravity() { return hasGravity; }
    public boolean hasCollision() { return hasCollision; }
    public double attribute(String id, double fallback) { return attributes.getOrDefault(id, fallback); }
    /** Returns the active Bedrock loot-table reference, if this entity declares one. */
    public String lootTableReference() {
        JsonNode loot = activeComponents.get("minecraft:loot");
        if (loot == null || loot.isNull()) return null;
        if (loot.isTextual()) return loot.asText();
        if (loot.isObject()) return loot.path("table").asText(loot.path("loot_table").asText(null));
        return null;
    }
    public JsonNode builtInValue(String id) { return builtInValues.getOrDefault(id, NullNode.getInstance()).deepCopy(); }
    public JsonNode property(String id) { return properties.getOrDefault(id, NullNode.getInstance()).deepCopy(); }

    public DamageResponse onDamage(String cause) {
        List<String> fired=new java.util.ArrayList<>();
        boolean dealsDamage=true;
        JsonNode sensor=activeComponents.get("minecraft:damage_sensor");
        JsonNode triggers=sensor==null?null:sensor.path("triggers");
        if(triggers!=null&&triggers.isArray())for(JsonNode trigger:triggers){
            JsonNode causeNode=trigger.path("cause");
            boolean causeMatches=causeNode.isMissingNode()||causeNode.asText("all").equals("all")||causeNode.asText().equals(cause);
            if(causeNode.isArray()){causeMatches=false;for(JsonNode item:causeNode)if(item.asText().equals("all")||item.asText().equals(cause)){causeMatches=true;break;}}
            if(!causeMatches||!matchesFilters(trigger.path("filters")))continue;
            if(trigger.has("deals_damage")&&!trigger.path("deals_damage").asBoolean(true))dealsDamage=false;
            String event=eventName(trigger.path("on_damage"));
            if(event!=null&&definition.events().containsKey(event))fired.add(event);
        }
        return new DamageResponse(List.copyOf(fired),dealsDamage);
    }
    public record DamageResponse(List<String> events,boolean dealsDamage){}

    /** Advances timer and ageable components and returns behavior event identifiers that fired. */
    public List<String> tickBehaviorEvents() {
        List<String> fired = new java.util.ArrayList<>();
        JsonNode timer = activeComponents.get("minecraft:timer");
        if (timer != null && timer.isObject()) {
            if (timerRemaining < 0) timerRemaining = durationTicks(timer.path("time"), 20);
            if (timerRemaining > 0 && --timerRemaining == 0) {
                String event = eventName(timer.path("time_down_event"));
                if (event != null && definition.events().containsKey(event)) fired.add(event);
                if (timer.path("looping").asBoolean(false)) timerRemaining = durationTicks(timer.path("time"), 20);
            }
        } else timerRemaining = -1;
        JsonNode sensor = activeComponents.get("minecraft:environment_sensor");
        JsonNode triggers = sensor == null ? null : sensor.path("triggers");
        if (triggers != null && triggers.isArray()) {
            Set<Integer> nowActive = new LinkedHashSet<>();
            for (int i=0;i<triggers.size();i++) {
                JsonNode trigger=triggers.get(i);
                if (!matchesFilters(trigger.path("filters"))) continue;
                nowActive.add(i);
                if (!activeEnvironmentTriggers.contains(i)) {
                    String event=eventName(trigger.path("event"));
                    if(event!=null&&definition.events().containsKey(event))fired.add(event);
                }
            }
            activeEnvironmentTriggers.clear();
            activeEnvironmentTriggers.addAll(nowActive);
        } else activeEnvironmentTriggers.clear();
        JsonNode ageable = activeComponents.get("minecraft:ageable");
        if (ageable != null && ageable.isObject()) {
            ageTicks++;
            if (ageableRemaining < 0) ageableRemaining = durationTicks(ageable.path("duration"), 20);
            if (ageableRemaining > 0 && ageTicks >= ageableRemaining) {
                String event = eventName(ageable.path("grow_up"));
                if (event != null && definition.events().containsKey(event)) fired.add(event);
                ageableRemaining = -1;
                activeComponents.remove("minecraft:ageable");
            }
        } else { ageTicks = 0; ageableRemaining = -1; }
        return List.copyOf(fired);
    }

    private static int durationTicks(JsonNode value, int multiplier) {
        double seconds = value.isNumber() ? value.asDouble() : value.isArray() && value.size() > 0
                ? (value.get(0).asDouble() + value.get(value.size()-1).asDouble()) / 2.0
                : value.isObject() ? (value.path("range_min").asDouble(value.path("min").asDouble(1))
                + value.path("range_max").asDouble(value.path("max").asDouble(1))) / 2.0 : 1.0;
        return Math.max(1, Math.min(20 * 60 * 60, (int) Math.ceil(seconds * multiplier)));
    }

    private static String eventName(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) return null;
        if (value.isTextual()) return value.asText();
        String event = value.path("event").asText("");
        return event.isBlank() ? null : event;
    }

    /** Restores a declared entity property to the default from its behavior definition. */
    public JsonNode resetProperty(String id) {
        JsonNode schema=definition.properties().path(id);
        if(schema.isMissingNode()||schema.isNull())throw new IllegalArgumentException("Undeclared entity property: "+id);
        JsonNode defaultValue=schema.has("default")?schema.get("default"):NullNode.getInstance();
        properties.put(id,defaultValue.deepCopy());
        return defaultValue.deepCopy();
    }

    public void setProperty(String id, JsonNode value) {
        JsonNode schema = definition.properties().path(id);
        if (schema.isMissingNode()) throw new IllegalArgumentException("Undeclared entity property: " + id);
        String type = schema.path("type").asText("");
        if (!matchesType(type, value)) throw new IllegalArgumentException("Invalid value type for property " + id);
        JsonNode allowed = schema.path("values");
        if (allowed.isMissingNode()) allowed = schema.path("enum");
        if (allowed.isArray()) {
            boolean found = false;
            for (JsonNode option : allowed) if (option.equals(value)) { found = true; break; }
            if (!found) throw new IllegalArgumentException("Value is not allowed for property " + id);
        }
        properties.put(id, value.deepCopy());
    }

    private static boolean matchesType(String type, JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) return false;
        return switch (type) {
            case "int" -> value.isIntegralNumber();
            case "float" -> value.isNumber();
            case "bool" -> value.isBoolean();
            case "enum" -> value.isTextual();
            default -> false;
        };
    }

    public void triggerEvent(String eventId, RandomGenerator random, ActionSink sink) {
        if (random == null) throw new IllegalArgumentException("RandomGenerator is required");
        triggerEvent(eventId, random, sink == null ? ActionSink.NOOP : sink, 0);
    }

    private void triggerEvent(String eventId, RandomGenerator random, ActionSink sink, int depth) {
        if (depth >= MAX_EVENT_DEPTH) throw new IllegalStateException("Entity event recursion limit reached");
        JsonNode event = definition.events().get(eventId);
        if (event == null) throw new IllegalArgumentException("Unknown entity event: " + eventId);
        executeNode(event, random, sink, depth + 1);
    }

    private void executeNode(JsonNode node, RandomGenerator random, ActionSink sink, int depth) {
        if (depth >= MAX_EVENT_DEPTH) throw new IllegalStateException("Entity event recursion limit reached");
        if (node == null || node.isNull() || !node.isObject()) return;
        JsonNode condition = node.path("condition");
        if (condition.isTextual() && !org.powertodium.server.behavior.MolangExpression.test(condition.asText(), molangVariables())) return;
        if (!matchesFilters(node.path("filters"))) return;
        JsonNode sequence = node.path("sequence");
        if (sequence.isArray()) {
            for (JsonNode child : sequence) executeNode(child, random, sink, depth + 1);
        }
        JsonNode randomize = node.path("randomize");
        if (randomize.isArray() && !randomize.isEmpty()) {
            double total = 0;
            for (JsonNode option : randomize) total += Math.max(0, option.path("weight").asDouble(1));
            if (total > 0) {
                double selected = random.nextDouble(total);
                for (JsonNode option : randomize) {
                    selected -= Math.max(0, option.path("weight").asDouble(1));
                    if (selected < 0) { executeNode(option, random, sink, depth + 1); break; }
                }
            }
        }
        applyGroupOperation(node.path("remove"), false);
        applyGroupOperation(node.path("add"), true);
        JsonNode trigger = node.path("trigger");
        if (trigger.isTextual()) triggerEvent(trigger.asText(), random, sink, depth + 1);
        emitResponse(node, "queue_command", sink);
        for (String action : List.of("spawn_entity", "play_sound", "emit_particle", "transform_to")) {
            emitResponse(node, action, sink);
        }
        JsonNode setProperty = node.path("set_property");
        if (setProperty.isObject()) setProperty.fields().forEachRemaining(entry -> {
            JsonNode schema=definition.properties().path(entry.getKey());
            JsonNode value=entry.getValue();
            if(value.isTextual()&&schema.isObject()){
                String type=schema.path("type").asText("");
                if(type.equals("int")||type.equals("float")||type.equals("bool")){
                    double evaluated=org.powertodium.server.behavior.MolangExpression.evaluate(value.asText(),molangVariables());
                    value=type.equals("bool")?JSON.getNodeFactory().booleanNode(evaluated!=0)
                            :type.equals("int")?JSON.getNodeFactory().numberNode((int)evaluated):JSON.getNodeFactory().numberNode(evaluated);
                }
            }
            setProperty(entry.getKey(),value);
        });
    }

    private boolean matchesFilters(JsonNode filters) {
        if(filters==null||filters.isMissingNode()||filters.isNull())return true;
        if(filters.isArray()){for(JsonNode filter:filters)if(!matchesFilters(filter))return false;return true;}
        if(!filters.isObject())return true;
        JsonNode all=filters.path("all_of");
        if(all.isArray())for(JsonNode filter:all)if(!matchesFilters(filter))return false;
        JsonNode any=filters.path("any_of");
        if(any.isArray()&&!any.isEmpty()){boolean found=false;for(JsonNode filter:any)if(matchesFilters(filter)){found=true;break;}if(!found)return false;}
        JsonNode not=filters.path("none_of");
        if(not.isArray())not=filters.path("not");
        if(not.isArray()){for(JsonNode filter:not)if(matchesFilters(filter))return false;}
        else if(not.isObject()&&!not.isMissingNode()&&matchesFilters(not))return false;
        String test=filters.path("test").asText("");
        if(test.isBlank())return true;
        JsonNode expected=filters.path("value");
        if(test.equals("has_component"))return activeComponents.containsKey(expected.asText());
        if(test.equals("is_family"))return families.contains(expected.asText());
        if(test.equals("has_property"))return properties.containsKey(expected.asText());
        if(test.equals("random_chance"))return randomChance(expected.asDouble(0));
        JsonNode actualNode;
        switch(test){
            case "bool_property","int_property","float_property","enum_property" -> {
                String propertyId=filters.path("domain").asText(filters.path("property").asText(""));
                actualNode=properties.get(propertyId);
            }
            case "is_variant" -> actualNode=builtInValues.get("minecraft:variant");
            case "is_mark_variant" -> actualNode=builtInValues.get("minecraft:mark_variant");
            default -> { return false; }
        }
        if(actualNode==null||actualNode.isNull())return false;
        String actual=actualNode.asText(),wanted=expected.asText();
        int compare;
        try{compare=Double.compare(Double.parseDouble(actual),Double.parseDouble(wanted));}
        catch(Exception ignored){compare=actual.compareToIgnoreCase(wanted);}
        String operator=filters.path("operator").asText("==");
        return switch(operator){case "!="->compare!=0;case ">"->compare>0;case ">="->compare>=0;case "<"->compare<0;case "<="->compare<=0;case "equals","=="->compare==0;default->compare==0;};
    }
    private static boolean randomChance(double chance){return chance>=1||(chance>0&&Math.random()<chance);}

    private Map<String,Double> molangVariables() {
        Map<String,Double> values=new LinkedHashMap<>();
        attributes.forEach(values::put);
        properties.forEach((key,value)->{if(value.isNumber())values.put("property."+key,value.asDouble());else if(value.isBoolean())values.put("property."+key,value.asBoolean()?1.0:0.0);});
        values.put("query.health",health());values.put("query.max_health",maxHealth);values.put("query.scale",scale);
        return values;
    }

    private void emitResponse(JsonNode node, String key, ActionSink sink) {
        JsonNode payload = node.path(key);
        if (!payload.isMissingNode()) sink.accept(new Action(key, payload.deepCopy()));
    }

    private void applyGroupOperation(JsonNode operation, boolean add) {
        JsonNode groups = operation.path("component_groups");
        if (groups.isTextual()) {
            if (add) addGroup(groups.asText()); else removeGroup(groups.asText());
        } else if (groups.isArray()) {
            for (JsonNode group : groups) if (group.isTextual()) {
                if (add) addGroup(group.asText()); else removeGroup(group.asText());
            }
        }
    }

    public void addGroup(String groupId) {
        if (!definition.componentGroups().containsKey(groupId))
            throw new IllegalArgumentException("Unknown component group: " + groupId);
        activeGroups.add(groupId);
        rebuildComponents();
    }

    public void removeGroup(String groupId) {
        if (!definition.componentGroups().containsKey(groupId))
            throw new IllegalArgumentException("Unknown component group: " + groupId);
        activeGroups.remove(groupId);
        rebuildComponents();
    }

    private void rebuildComponents() {
        activeComponents.clear();
        attributes.clear();
        builtInValues.clear();
        families.clear();
        maxHealth = 20.0;
        scale = 1.0;
        collisionWidth = 0.6; collisionHeight = 1.8; hasGravity = true; hasCollision = true;
        definition.components().forEach(this::putComponent);
        for (String group : activeGroups) definition.componentGroups().get(group).forEach(this::putComponent);
    }

    private void putComponent(String id, JsonNode value) {
        JsonNode copy = value.deepCopy();
        activeComponents.put(id, copy);
        componentRegistry.apply(this, id, copy);
    }

    void applyCollisionBoxComponent(JsonNode value) {
        collisionWidth = Math.max(0.1, Math.min(16.0, value.path("width").asDouble(0.6)));
        collisionHeight = Math.max(0.1, Math.min(16.0, value.path("height").asDouble(1.8)));
    }
    void applyPhysicsComponent(JsonNode value) {
        hasGravity = value.path("has_gravity").asBoolean(true);
        hasCollision = value.path("has_collision").asBoolean(true);
    }
    void applyHealthComponent(JsonNode value) {
        maxHealth = Math.max(0.0, value.path("max").asDouble(value.path("value").asDouble(20.0)));
        attributes.put("minecraft:health", Math.max(0.0, value.path("value").asDouble(maxHealth)));
    }
    void applyMovementComponent(JsonNode value) { attributes.put("minecraft:movement", value.path("value").asDouble(0.0)); }
    void applyAttackComponent(JsonNode value) { attributes.put("minecraft:attack", value.path("damage").asDouble(0.0)); }
    void applyScaleComponent(JsonNode value) { scale = Math.max(0.0, value.path("value").asDouble(1.0)); }
    void setBuiltInValue(String id, JsonNode value) { if (value != null && !value.isMissingNode()) builtInValues.put(id, value.deepCopy()); }
    void setFamilies(JsonNode value) {
        families.clear();
        if (value.isArray()) value.forEach(v -> { if (v.isTextual()) families.add(v.asText()); });
    }

    private static Map<String, JsonNode> immutableCopy(Map<String, JsonNode> source) {
        Map<String, JsonNode> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> copy.put(key, value.deepCopy()));
        return Collections.unmodifiableMap(copy);
    }

    public record Action(String type, JsonNode payload) {}
    @FunctionalInterface public interface ActionSink {
        ActionSink NOOP = action -> {};
        void accept(Action action);
    }
}
