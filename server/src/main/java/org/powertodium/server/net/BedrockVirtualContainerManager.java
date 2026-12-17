package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.data.payload.inventory.VirtualContainerCloseCause;
import org.cloudburstmc.protocol.bedrock.data.payload.inventory.VirtualContainerCloseKind;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.VirtualContainerClosePacket;
import org.cloudburstmc.protocol.bedrock.packet.VirtualContainerOpenPacket;
import org.powertodium.server.gameplay.GameplayServices;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/** Protocol-2259 virtual-container session handshake, including deferred opens during close. */
public final class BedrockVirtualContainerManager {
    private record Entry(int windowId,String title,GameplayServices.Container container){}
    private static final class State {
        long lastSessionId,currentSessionId,closingSessionId;
        Entry current;
    }
    private final Map<UUID,State> sessions=new HashMap<>();
    private final BiConsumer<UUID,BedrockPacket> sender;
    private final BiFunction<org.powertodium.server.gameplay.GameplayRuntime.ItemStack,Integer,ItemData> itemEncoder;
    private final BiConsumer<UUID,Integer> closeListener;

    public BedrockVirtualContainerManager(BiConsumer<UUID,BedrockPacket> sender,
            BiFunction<org.powertodium.server.gameplay.GameplayRuntime.ItemStack,Integer,ItemData> itemEncoder,
            BiConsumer<UUID,Integer> closeListener){
        this.sender=sender==null?(p,packet)->{}:sender;this.itemEncoder=itemEncoder;this.closeListener=closeListener==null?(p,w)->{}:closeListener;
    }

    public synchronized void open(UUID player,int windowId,String title,GameplayServices.Container container){
        if(player==null||container==null||windowId<1||windowId>100)return;
        State state=sessions.computeIfAbsent(player,ignored->new State());
        state.current=new Entry(windowId,title==null?"":title,container);
        if(state.closingSessionId==0)sendOpen(player,state);
    }

    public synchronized void close(UUID player,int windowId){
        State state=sessions.get(player);if(state==null||state.current==null||state.current.windowId()!=windowId)return;
        state.current=null;
        if(state.currentSessionId!=0){
            state.closingSessionId=state.currentSessionId;state.currentSessionId=0;
            sendClose(player,state.closingSessionId,VirtualContainerCloseKind.REQUEST,VirtualContainerCloseCause.SERVER_REQUESTED);
        }
    }

    public synchronized void handleClose(UUID player,VirtualContainerClosePacket packet){
        if(packet.getKind()!=VirtualContainerCloseKind.CLOSED)return;
        State state=sessions.get(player);
        if(state==null){sendClose(player,packet.getSessionId(),VirtualContainerCloseKind.CONFIRMED,VirtualContainerCloseCause.UNKNOWN);return;}
        long sessionId=packet.getSessionId();
        if(sessionId==state.currentSessionId){Entry closed=state.current;state.current=null;state.currentSessionId=0;if(closed!=null)closeListener.accept(player,closed.windowId());}
        sendClose(player,sessionId,VirtualContainerCloseKind.CONFIRMED,VirtualContainerCloseCause.UNKNOWN);
        if(sessionId==state.closingSessionId){
            state.closingSessionId=0;
            if(state.current!=null)sendOpen(player,state);
        }
        if(state.current==null&&state.closingSessionId==0&&state.currentSessionId==0)sessions.remove(player);
    }

    public synchronized void removePlayer(UUID player){sessions.remove(player);}

    private void sendOpen(UUID player,State state){
        Entry entry=state.current;if(entry==null||state.closingSessionId!=0)return;
        long sessionId=++state.lastSessionId;if(sessionId==0)sessionId=++state.lastSessionId;
        state.currentSessionId=sessionId;
        VirtualContainerOpenPacket packet=new VirtualContainerOpenPacket();
        packet.setWindowId(entry.windowId());packet.setSessionId(sessionId);packet.setTitle(entry.title());
        for(int slot=0;slot<entry.container().size();slot++)packet.getSlots().add(itemEncoder.apply(entry.container().get(slot),entry.container().networkId(slot)));
        sender.accept(player,packet);
    }

    private void sendClose(UUID player,long sessionId,VirtualContainerCloseKind kind,VirtualContainerCloseCause cause){
        if(sessionId==0)return;
        VirtualContainerClosePacket packet=new VirtualContainerClosePacket();
        packet.setSessionId(sessionId);packet.setKind(kind);packet.setCause(cause);sender.accept(player,packet);
    }
}
