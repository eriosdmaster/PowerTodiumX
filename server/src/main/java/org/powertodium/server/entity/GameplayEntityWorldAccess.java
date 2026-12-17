package org.powertodium.server.entity;

import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.actor.MoveActorAbsoluteData;
import org.cloudburstmc.protocol.bedrock.packet.AddActorPacket;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.MoveActorAbsolutePacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveActorPacket;
import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayWorld;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Bridges behavior-pack AI simulation to world state and Bedrock actor packets. */
public final class GameplayEntityWorldAccess implements EntityWorldAccess {
    private final GameplayWorld world;
    private final GameplayRuntime gameplay;
    private final EntityRuntime entities;
    private final AtomicLong runtimeIds=new AtomicLong(10_000);
    private final Map<UUID,Long> actorRuntimeIds=new HashMap<>();
    private volatile Consumer<BedrockPacket> packetSink=packet->{};
    private volatile java.util.function.BiConsumer<String,Map<String,Object>> eventSink=(event,data)->{};
    public GameplayEntityWorldAccess(GameplayWorld world,GameplayRuntime gameplay,EntityRuntime entities){
        this.world=Objects.requireNonNull(world);this.gameplay=Objects.requireNonNull(gameplay);this.entities=Objects.requireNonNull(entities);
    }
    public void setPacketSink(Consumer<BedrockPacket> sink){packetSink=sink==null?packet->{}:sink;}
    public void setEventSink(java.util.function.BiConsumer<String,Map<String,Object>> sink){eventSink=sink==null?(event,data)->{}:sink;}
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
    }
    @Override public void entityRemoved(EntityActor actor){
        if(actorRuntimeIds.remove(actor.id())==null)return;
        RemoveActorPacket packet=new RemoveActorPacket();packet.setTargetActorID(actor.id().getMostSignificantBits()&Long.MAX_VALUE);
        packetSink.accept(packet);
        eventSink.accept("entity.death",Map.of("entity",Map.of("id",actor.id().toString(),"type",actor.identifier(),"x",actor.x(),"y",actor.y(),"z",actor.z(),"health",actor.health())));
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
            default->{}
        }
    }
    public boolean attackRuntimeEntity(long runtimeId,double damage,UUID attacker){
        for(var entry:actorRuntimeIds.entrySet())if(entry.getValue()==runtimeId)return entities.damage(entry.getKey(),damage,this);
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
