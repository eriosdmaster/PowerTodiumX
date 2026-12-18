package org.powertodium.server.entity;

import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.actor.MoveActorAbsoluteData;
import org.cloudburstmc.protocol.bedrock.packet.AddActorPacket;
import org.cloudburstmc.protocol.bedrock.packet.AddItemActorPacket;
import org.cloudburstmc.protocol.bedrock.packet.TakeItemActorPacket;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.MoveActorAbsolutePacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveActorPacket;
import org.cloudburstmc.protocol.bedrock.packet.MobEffectPacket;
import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayWorld;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;

/** Bridges behavior-pack AI simulation to world state and Bedrock actor packets. */
public final class GameplayEntityWorldAccess implements EntityWorldAccess {
    private final GameplayWorld world;
    private final GameplayRuntime gameplay;
    private final EntityRuntime entities;
    private final AtomicLong runtimeIds=new AtomicLong(10_000);
    private final Map<UUID,Long> actorRuntimeIds=new HashMap<>();
    private final Map<UUID,ItemActor> itemActors=new LinkedHashMap<>();
    private volatile Function<GameplayRuntime.ItemStack,ItemData> itemDataFactory;
    private long itemTick;
    private static final double ITEM_PICKUP_RADIUS=1.35;
    private static final double ITEM_MERGE_RADIUS=0.75;
    private static final class ItemActor {
        final UUID id=UUID.randomUUID();
        final long runtimeId;
        GameplayRuntime.ItemStack stack;
        double x,y,z,vy;
        int age;
        ItemActor(long runtimeId,GameplayRuntime.ItemStack stack,double x,double y,double z){
            this.runtimeId=runtimeId;this.stack=stack;this.x=x;this.y=y;this.z=z;
        }
    }
    private volatile Consumer<BedrockPacket> packetSink=packet->{};
    private volatile java.util.function.BiConsumer<String,Map<String,Object>> eventSink=(event,data)->{};
    private volatile java.util.function.BiPredicate<String,Map<String,Object>> cancellableEventSink=(event,data)->false;
    private volatile Consumer<String> commandSink=command->{};
    public GameplayEntityWorldAccess(GameplayWorld world,GameplayRuntime gameplay,EntityRuntime entities){
        this.world=Objects.requireNonNull(world);this.gameplay=Objects.requireNonNull(gameplay);this.entities=Objects.requireNonNull(entities);
    }
    public void setPacketSink(Consumer<BedrockPacket> sink){packetSink=sink==null?packet->{}:sink;}
    public void setEventSink(java.util.function.BiConsumer<String,Map<String,Object>> sink){eventSink=sink==null?(event,data)->{}:sink;}
    public void setCancellableEventSink(java.util.function.BiPredicate<String,Map<String,Object>> sink){cancellableEventSink=sink==null?(event,data)->false:sink;}
    public void setCommandSink(java.util.function.Consumer<String> sink){commandSink=sink==null?command->{}:sink;}
    public void setItemDataFactory(Function<GameplayRuntime.ItemStack,ItemData> factory){itemDataFactory=factory;}
    public synchronized int spawnItemStack(GameplayRuntime.ItemStack stack,double x,double y,double z){
        Objects.requireNonNull(stack);
        int remaining=stack.count(),spawned=0;
        while(remaining>0){
            int amount=Math.min(64,remaining);
            GameplayRuntime.ItemStack part=new GameplayRuntime.ItemStack(stack.identifier(),amount,stack.damage());
            ItemActor actor=new ItemActor(runtimeIds.incrementAndGet(),part,x,y,z);
            itemActors.put(actor.id,actor);sendItemSpawn(actor);remaining-=amount;spawned++;
        }
        return spawned;
    }
    public int dropItemStack(UUID playerId,GameplayRuntime.ItemStack stack){
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);
        if(player==null||stack==null||stack.count()<=0)return 0;
        var position=player.position();
        int count=spawnItemStack(stack,position.x(),position.y()+1.0,position.z());
        eventSink.accept("item.drop",Map.of("player",player.name(),"item",stack.identifier(),"count",stack.count()));
        return count;
    }
    private void sendItemSpawn(ItemActor actor){
        Function<GameplayRuntime.ItemStack,ItemData> factory=itemDataFactory;
        if(factory==null)return;
        ItemData item=factory.apply(actor.stack);
        if(item==null)return;
        AddItemActorPacket packet=new AddItemActorPacket();
        packet.setTargetActorID(actor.id.getMostSignificantBits()&Long.MAX_VALUE);
        packet.setTargetRuntimeID(actor.runtimeId);packet.setItem(item);
        packet.setPosition(Vector3f.from((float)actor.x,(float)actor.y,(float)actor.z));
        packet.setVelocity(Vector3f.from(0,0.12f,0));packet.setFromFishing(false);
        packetSink.accept(packet);
    }
    private void refreshItemActor(ItemActor actor){
        RemoveActorPacket remove=new RemoveActorPacket();
        remove.setTargetActorID(actor.id.getMostSignificantBits()&Long.MAX_VALUE);
        packetSink.accept(remove);
        sendItemSpawn(actor);
    }
    private void removeItemActor(ItemActor actor){
        itemActors.remove(actor.id);
        RemoveActorPacket packet=new RemoveActorPacket();
        packet.setTargetActorID(actor.id.getMostSignificantBits()&Long.MAX_VALUE);
        packetSink.accept(packet);
    }
    public synchronized void tickItemActors(){
        itemTick++;
        List<ItemActor> snapshot=new ArrayList<>(itemActors.values());
        for(ItemActor item:snapshot){
            if(!itemActors.containsKey(item.id))continue;
            if(++item.age>=6000){removeItemActor(item);continue;}
            item.vy=Math.max(-0.32,item.vy-0.04);
            double nextY=item.y+item.vy;
            if(isPassable((int)Math.floor(item.x),(int)Math.floor(nextY-0.1),(int)Math.floor(item.z)))item.y=nextY;
            else item.vy=0;
            for(ItemActor other:new ArrayList<>(itemActors.values())){
                if(other==item||!itemActors.containsKey(other.id))continue;
                if(!sameItem(item.stack,other.stack)||distanceSquared(item.x,item.y,item.z,other.x,other.y,other.z)>ITEM_MERGE_RADIUS*ITEM_MERGE_RADIUS)continue;
                int room=64-item.stack.count();if(room<=0)break;
                int moved=Math.min(room,other.stack.count());
                item.stack=new GameplayRuntime.ItemStack(item.stack.identifier(),item.stack.count()+moved,item.stack.damage());
                refreshItemActor(item);
                int left=other.stack.count()-moved;
                if(left==0)removeItemActor(other);
                else {other.stack=new GameplayRuntime.ItemStack(other.stack.identifier(),left,other.stack.damage());refreshItemActor(other);}
            }
            for(GameplayRuntime.PlayerSession player:gameplay.onlinePlayers()){
                var pos=player.position();
                if(distanceSquared(item.x,item.y,item.z,pos.x(),pos.y()+0.8,pos.z())>ITEM_PICKUP_RADIUS*ITEM_PICKUP_RADIUS)continue;
                if(!gameplay.addItem(player.id(),item.stack))continue;
                TakeItemActorPacket take=new TakeItemActorPacket();
                take.setItemRuntimeID(item.runtimeId);take.setActorRuntimeID(1L);packetSink.accept(take);
                itemActors.remove(item.id);
                eventSink.accept("item.pickup",Map.of("player",player.name(),"item",item.stack.identifier(),"count",item.stack.count()));
                break;
            }
            if(itemActors.containsKey(item.id)&&itemTick%2==0)syncItemActor(item);
        }
    }
    private void syncItemActor(ItemActor item){
        MoveActorAbsoluteData move=new MoveActorAbsoluteData();
        move.setActorRuntimeID(item.runtimeId);move.setPos(Vector3f.from((float)item.x,(float)item.y,(float)item.z));
        move.setRotation(Vector3f.ZERO);move.setOnGround(true);move.setTeleported(false);move.setForceMove(false);
        MoveActorAbsolutePacket packet=new MoveActorAbsolutePacket();packet.setMoveData(move);packetSink.accept(packet);
    }
    private static boolean sameItem(GameplayRuntime.ItemStack a,GameplayRuntime.ItemStack b){
        return a.identifier().equals(b.identifier())&&a.damage()==b.damage();
    }
    private static double distanceSquared(double ax,double ay,double az,double bx,double by,double bz){
        double dx=ax-bx,dy=ay-by,dz=az-bz;return dx*dx+dy*dy+dz*dz;
    }
    public synchronized int itemActorCount(){return itemActors.size();}
    @Override public boolean isPassable(int x,int y,int z){
        if(!world.isChunkLoaded(x>>4,z>>4)||!world.isInsideBuildHeight(y))return false;
        return !world.isSolid(new GameplayRuntime.BlockPosition(x,y,z));
    }
    @Override public List<LivingTarget> livingTargets(double x,double y,double z,double radius){
        double max=radius*radius;List<LivingTarget> result=new ArrayList<>();
        for(GameplayRuntime.PlayerSession p:gameplay.onlinePlayers()){
            var pos=p.position();double dx=pos.x()-x,dy=pos.y()-y,dz=pos.z()-z;
            if(dx*dx+dy*dy+dz*dz<=max&&p.health()>0)
                result.add(new LivingTarget("player:"+p.id(),pos.x(),pos.y(),pos.z(),p.health(),p.connected(),true,"player"));
        }
        for(EntityActor actor:entities.entities()){
            double dx=actor.x()-x,dy=actor.y()-y,dz=actor.z()-z;
            if(dx*dx+dy*dy+dz*dz<=max&&actor.alive()){
                String family=actor.instance().families().stream().findFirst().orElse(null);
                result.add(new LivingTarget("entity:"+actor.id(),actor.x(),actor.y(),actor.z(),actor.health(),true,true,family));
            }
        }
        return result;
    }
    @Override public void applyDamage(String targetId,double amount,UUID sourceEntity){
        if(targetId==null)return;
        try{
            if(targetId.startsWith("player:"))gameplay.damagePlayer(UUID.fromString(targetId.substring(7)),amount,sourceEntity);
            else if(targetId.startsWith("entity:"))entities.damage(UUID.fromString(targetId.substring(7)),amount,this);
        }catch(IllegalArgumentException ignored){}
    }
    @Override public void entitySpawned(EntityActor actor){
        long runtimeId=runtimeIds.incrementAndGet();actorRuntimeIds.put(actor.id(),runtimeId);
        AddActorPacket packet=new AddActorPacket();
        packet.setTargetActorID(actor.id().getMostSignificantBits()&Long.MAX_VALUE);
        packet.setTargetRuntimeID(runtimeId);packet.setActorType(actor.identifier());
        packet.setPosition(Vector3f.from((float)actor.x(),(float)actor.y(),(float)actor.z()));
        packet.setVelocity(Vector3f.ZERO);packet.setRotation(Vector2f.from(0,0));
        packet.setHeadRotation(0);packet.setBodyRotation(0);packetSink.accept(packet);
        eventSink.accept("entity.spawn",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier(),"x",actor.x(),"y",actor.y(),"z",actor.z(),"health",actor.health())));
    }
    @Override public void entityLootDropped(EntityActor actor,List<org.powertodium.server.behavior.LootTableRegistry.ItemDrop> drops){
        List<Map<String,Object>> items=drops.stream().map(drop->Map.<String,Object>of("identifier",drop.identifier(),"count",drop.count())).toList();
        eventSink.accept("entity.loot",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier(),"x",actor.x(),"y",actor.y(),"z",actor.z()),"drops",items));
        for(var drop:drops)if(drop.count()>0)spawnItemStack(new GameplayRuntime.ItemStack(drop.identifier(),drop.count(),0),actor.x(),actor.y()+0.25,actor.z());
    }
    @Override public void entityRemoved(EntityActor actor){
        if(actorRuntimeIds.remove(actor.id())==null)return;
        RemoveActorPacket packet=new RemoveActorPacket();packet.setTargetActorID(actor.id().getMostSignificantBits()&Long.MAX_VALUE);
        packetSink.accept(packet);
        eventSink.accept("entity.death",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier(),"x",actor.x(),"y",actor.y(),"z",actor.z(),"health",actor.health())));
    }
    @Override public boolean cancelDamage(EntityActor actor,double damage,String cause){
        return cancellableEventSink.test("entity.damage",Map.of(
                "entity",Map.of("id",actor.id().toString(),"type",actor.identifier(),"health",actor.health()),
                "damage",damage,"attacker","","cause",cause==null?"none":cause));
    }
    @Override public void entityHurt(EntityActor actor,double damage,String cause){
        eventSink.accept("entity.hurt",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier()),
                "damage",damage,"cause",cause));
    }
    @Override public void applyEffect(EntityActor actor,EntityActor.EffectState effect){
        MobEffectPacket packet=new MobEffectPacket();packet.setTargetRuntimeID(actor.id().getMostSignificantBits()&Long.MAX_VALUE);
        packet.setEvent(MobEffectPacket.Event.ADD);packet.setEffectID(effect.effectId());packet.setEffectAmplifier(effect.amplifier());
        packet.setEffectDurationTicks(effect.durationTicks());packet.setAmbient(effect.ambient());packet.setShowParticles(effect.showParticles());
        packetSink.accept(packet);
        eventSink.accept("entity.effect_add",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier()),
                "effect",effect.typeId(),"amplifier",effect.amplifier(),"duration",effect.durationTicks()));
    }
    @Override public void removeEffect(EntityActor actor,EntityActor.EffectState effect){
        MobEffectPacket packet=new MobEffectPacket();packet.setTargetRuntimeID(actor.id().getMostSignificantBits()&Long.MAX_VALUE);
        packet.setEvent(MobEffectPacket.Event.REMOVE);packet.setEffectID(effect.effectId());packet.setEffectAmplifier(effect.amplifier());
        packet.setEffectDurationTicks(0);packet.setAmbient(effect.ambient());packet.setShowParticles(effect.showParticles());
        packetSink.accept(packet);
        eventSink.accept("entity.effect_remove",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier()),"effect",effect.typeId()));
    }
    @Override public void entityDespawned(EntityActor actor){
        Long runtimeId=actorRuntimeIds.remove(actor.id());
        if(runtimeId!=null){RemoveActorPacket packet=new RemoveActorPacket();packet.setTargetActorID(actor.id().getMostSignificantBits()&Long.MAX_VALUE);packetSink.accept(packet);}
        eventSink.accept("entity.despawn",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier(),"x",actor.x(),"y",actor.y(),"z",actor.z())));
    }
    @Override public void executeAction(EntityActor actor,EntityInstance.Action action){
        switch(action.type()){
            case "spawn_entity"->{
                String identifier=action.payload().path("entity").asText(action.payload().path("identifier").asText(""));
                if(!identifier.isBlank())entities.spawn(identifier,actor.x(),actor.y(),actor.z(),this);
            }
            case "transform_to"->{
                String identifier=action.payload().path("into").asText(action.payload().path("entity").asText(""));
                if(!identifier.isBlank()){entities.spawn(identifier,actor.x(),actor.y(),actor.z(),this);entities.remove(actor.id(),this);}
            }
            case "queue_command"->{
                if(action.payload().isTextual())commandSink.accept(action.payload().asText());
                else if(action.payload().path("command").isTextual())commandSink.accept(action.payload().path("command").asText());
                else if(action.payload().path("command").isArray())action.payload().path("command").forEach(value->{if(value.isTextual())commandSink.accept(value.asText());});
            }
            case "play_sound","emit_particle"->eventSink.accept("entity."+action.type(),Map.of(
                    "entity",actor.id().toString(),"identifier",action.payload().path("effect").asText(action.payload().path("particle").asText(action.payload().path("sound").asText(""))),
                    "x",actor.x(),"y",actor.y(),"z",actor.z(),"payload",action.payload().toString()));
            default->{}
        }
    }
    @Override public boolean shouldDespawn(EntityActor actor){
        var components=actor.instance().components();
        if(components.containsKey("minecraft:persistent"))return false;
        var despawn=actor.instance().builtInValue("minecraft:despawn");
        if(despawn.isMissingNode()||despawn.isNull())return false;
        double nearest=Double.POSITIVE_INFINITY;
        for(GameplayRuntime.PlayerSession player:gameplay.onlinePlayers()){
            var p=player.position();
            nearest=Math.min(nearest,distanceSquared(actor.x(),actor.y(),actor.z(),p.x(),p.y(),p.z()));
        }
        if(!Double.isFinite(nearest))return false;
        nearest=Math.sqrt(nearest);
        var distance=despawn.path("despawn_from_distance");
        if(distance.isObject()){
            double min=distance.path("min_distance").asDouble(32);
            double max=distance.path("max_distance").asDouble(128);
            if(nearest>max)return true;
            if(nearest<min)return false;
        }
        var chance=despawn.path("despawn_from_chance");
        if(chance.isObject()){
            double min=chance.path("min_range").asDouble(0),max=chance.path("max_range").asDouble(Double.MAX_VALUE);
            double probability=chance.path("despawn_chance").asDouble(0);
            if(nearest>=min&&nearest<=max&&probability>0&&Math.random()<probability)return true;
        }
        return false;
    }
    public boolean attackRuntimeEntity(long runtimeId,double damage,UUID attacker){
        for(var entry:actorRuntimeIds.entrySet())if(entry.getValue()==runtimeId)return entities.damage(entry.getKey(),damage,this,"entity_attack");
        return false;
    }
    public void syncActors(){
        for(EntityActor actor:entities.entities()){
            Long runtimeId=actorRuntimeIds.get(actor.id());if(runtimeId==null)continue;
            MoveActorAbsoluteData move=new MoveActorAbsoluteData();
            move.setActorRuntimeID(runtimeId);move.setPos(Vector3f.from((float)actor.x(),(float)actor.y(),(float)actor.z()));
            move.setRotation(Vector3f.ZERO);move.setOnGround(true);move.setTeleported(false);move.setForceMove(false);
            MoveActorAbsolutePacket packet=new MoveActorAbsolutePacket();packet.setMoveData(move);packetSink.accept(packet);
        }
    }
}
