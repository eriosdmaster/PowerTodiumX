package org.powertodium.server.net;

import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.actor.ActorDataMap;
import org.cloudburstmc.protocol.bedrock.data.actor.ActorFlags;
import org.cloudburstmc.protocol.bedrock.data.command.CommandPermissionLevel;
import org.cloudburstmc.protocol.bedrock.data.payload.abilities.SerializedAbilitiesData;
import org.cloudburstmc.protocol.bedrock.data.*;
import org.cloudburstmc.protocol.bedrock.data.payload.skin.SerializedSkin;
import org.cloudburstmc.protocol.bedrock.data.payload.list.PlayerListAddEntry;
import org.cloudburstmc.protocol.bedrock.data.payload.list.PlayerListRemoveEntry;
import org.cloudburstmc.protocol.bedrock.data.payload.attribute.AttributeData;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.cloudburstmc.protocol.bedrock.data.payload.move.PositionMode;
import org.powertodium.server.auth.BedrockLegacyChainAuthenticator;
import org.powertodium.server.gameplay.GameplayRuntime;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

/** Replicates authenticated players, their verified skins and live attributes to other sessions. */
public final class BedrockPlayerReplicator {
    private record PlayerView(UUID id,String name,String xuid,String playFabId,long actorId,long runtimeId,
                              GameplayRuntime.Position position,SerializedSkin skin){}
    private final Map<UUID,PlayerView> players=new LinkedHashMap<>();
    private final AtomicLong runtimeIds=new AtomicLong(10);
    private long currentTick;
    private final BiConsumer<UUID,BedrockPacket> sender;

    public BedrockPlayerReplicator(BiConsumer<UUID,BedrockPacket> sender){this.sender=sender==null?(id,p)->{}:sender;}

    public synchronized void join(GameplayRuntime.PlayerSession session,
                                  BedrockLegacyChainAuthenticator.AuthenticatedIdentity identity){
        if(players.containsKey(session.id()))return;
        SerializedSkin skin=identity.skin();
        if(skin==null)skin=new SerializedSkin();
        long actorId=session.id().getMostSignificantBits()^session.id().getLeastSignificantBits();
        long runtimeId=runtimeIds.getAndIncrement();
        PlayerView joined=new PlayerView(session.id(),session.name(),session.xuid(),identity.playFabId(),
                actorId,runtimeId,session.position(),skin);
        List<PlayerView> existing=List.copyOf(players.values());

        // The joining client needs the complete player list and actor spawns for everyone already online.
        for(PlayerView other:existing){
            sendListAdd(session.id(),other);
            sendActor(session.id(),other);
        }
        sendListAdd(session.id(),joined);

        // Existing clients learn the new identity/skin before its actor is spawned.
        for(PlayerView other:existing){
            sendListAdd(other.id(),joined);
            sendActor(other.id(),joined);
        }
        players.put(joined.id(),joined);
    }

    public synchronized void quit(UUID playerId){
        PlayerView removed=players.remove(playerId);if(removed==null)return;
        for(PlayerView recipient:players.values()){
            RemoveActorPacket actor=new RemoveActorPacket();actor.setTargetActorID(removed.actorId());
            sender.accept(recipient.id(),actor);
            PlayerListPacket list=new PlayerListPacket();PlayerListRemoveEntry entry=new PlayerListRemoveEntry();
            entry.setUuid(removed.id());list.getEntries().add(entry);sender.accept(recipient.id(),list);
        }
    }

    public synchronized void updateHeldItem(UUID playerId,ItemData item,int slot){
        PlayerView player=players.get(playerId);if(player==null)return;
        MobEquipmentPacket packet=new MobEquipmentPacket();packet.setTargetRuntimeID(player.runtimeId());
        packet.setItem(item==null?ItemData.AIR:item);packet.setSlot(slot);packet.setSelectedSlot(slot);
        for(PlayerView recipient:players.values())if(!recipient.id().equals(playerId))sender.accept(recipient.id(),packet);
    }

    public synchronized void updatePosition(UUID playerId,GameplayRuntime.Position position){
        PlayerView player=players.get(playerId);if(player==null||position==null)return;
        PlayerView updated=new PlayerView(player.id(),player.name(),player.xuid(),player.playFabId(),player.actorId(),player.runtimeId(),position,player.skin());
        players.put(playerId,updated);
        MovePlayerPacket packet=new MovePlayerPacket();
        packet.setPlayerRuntimeID(player.runtimeId());
        packet.setPosition(Vector3f.from((float)position.x(),(float)position.y(),(float)position.z()));
        packet.setRotation(Vector3f.from(position.pitch(),position.yaw(),position.yaw()));
        packet.setPositionMode(PositionMode.NORMAL);packet.setOnGround(true);packet.setRidingRuntimeID(0);packet.setTick(++currentTick);
        for(PlayerView recipient:players.values())if(!recipient.id().equals(playerId))sender.accept(recipient.id(),packet);
    }

    public synchronized void setArmorHidden(UUID playerId,boolean hidden){
        PlayerView player=players.get(playerId);if(player==null)return;
        ActorDataMap data=new ActorDataMap();data.setFlag(ActorFlags.HIDE_ARMOR,hidden);
        SetActorDataPacket packet=new SetActorDataPacket();packet.setTargetRuntimeID(player.runtimeId());packet.setActorData(data);
        for(PlayerView recipient:players.values())sender.accept(recipient.id(),packet);
    }

    public synchronized void updateAttributes(GameplayRuntime.PlayerSession session){
        PlayerView source=players.get(session.id());if(source==null)return;
        UpdateAttributesPacket packet=new UpdateAttributesPacket();packet.setRuntimeID(source.runtimeId());
        packet.getAttributeList().add(attribute("minecraft:health",session.health(),20));
        packet.getAttributeList().add(attribute("minecraft:player.hunger",session.food(),20));
        for(PlayerView recipient:players.values())sender.accept(recipient.id(),packet);
    }

    private static AttributeData attribute(String name,double value,double maximum){
        return new AttributeData(name,0,(float)maximum,(float)value,0,(float)maximum,(float)maximum,List.of());
    }

    private void sendListAdd(UUID recipient,PlayerView player){
        PlayerListPacket packet=new PlayerListPacket();
        PlayerListAddEntry entry=new PlayerListAddEntry();
        entry.setUuid(player.id());entry.setActorUniqueID(player.actorId());entry.setPlayerName(player.name());
        entry.setXblXUID(player.xuid());entry.setPlayFabID(player.playFabId()==null?"":player.playFabId());
        entry.setPlatformOnlineID("");entry.setBuildPlatform(BuildPlatform.UNKNOWN);
        entry.setSerializedSkin(player.skin());entry.setPlayerColor(0xffffffff);
        packet.getEntries().add(entry);sender.accept(recipient,packet);
    }

    private void sendActor(UUID recipient,PlayerView player){
        AddPlayerPacket packet=new AddPlayerPacket();
        packet.setUuid(player.id());packet.setPlayerName(player.name());
        packet.setTargetActorID(player.actorId());packet.setTargetRuntimeID(player.runtimeId());
        GameplayRuntime.Position p=player.position();
        packet.setPosition(Vector3f.from((float)p.x(),(float)p.y(),(float)p.z()));
        packet.setVelocity(Vector3f.from(0,0,0));
        packet.setRotation(Vector3f.from(p.pitch(),p.yaw(),p.yaw()));
        packet.setCarriedItem(ItemData.AIR);packet.setDeviceId("");packet.setPlatformChatId("");
        packet.setBuildPlatform(BuildPlatform.UNKNOWN);packet.setPlayerGameType(GameType.SURVIVAL);
        packet.setActorData(new ActorDataMap());
        SerializedAbilitiesData abilities=new SerializedAbilitiesData();
        abilities.setTargetPlayerRawId(player.actorId());
        abilities.setCommandPermissions(CommandPermissionLevel.ANY);
        abilities.setPlayerPermissions(PlayerPermissionLevel.MEMBER);
        packet.setAbilitiesData(abilities);
        sender.accept(recipient,packet);
    }
}
