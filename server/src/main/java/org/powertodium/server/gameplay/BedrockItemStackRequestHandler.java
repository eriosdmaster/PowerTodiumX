package org.powertodium.server.gameplay;

import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerEnumName;
import org.cloudburstmc.protocol.bedrock.data.inventory.FullContainerName;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequestSlotInfo;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.response.ItemStackNetResult;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.response.ItemStackResponseContainerInfo;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.response.ItemStackResponseInfo;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.response.ItemStackResponseSlotInfo;
import org.cloudburstmc.protocol.bedrock.data.payload.common.RedactableString;
import org.cloudburstmc.protocol.bedrock.data.payload.inventory.net.ItemStackNetId;
import org.cloudburstmc.protocol.bedrock.data.payload.inventory.net.ItemStackRequestId;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ItemStackResponsePacket;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Authoritative protocol-2259 ItemStackRequest processor.
 *
 * This first server-side processor intentionally supports only the ordinary player hotbar and
 * inventory containers. It rejects unsupported windows/actions instead of trusting client state.
 */
public final class BedrockItemStackRequestHandler {
    private final GameplayRuntime gameplay;
    private final UUID playerId;
    private final Consumer<BedrockPacket> sender;
    private final AtomicInteger stackNetworkIds=new AtomicInteger(1);

    public BedrockItemStackRequestHandler(GameplayRuntime gameplay,UUID playerId,Consumer<BedrockPacket> sender){
        this.gameplay=Objects.requireNonNull(gameplay);this.playerId=Objects.requireNonNull(playerId);
        this.sender=sender==null?packet->{}:sender;
    }

    public void handle(ItemStackRequestPacket packet){
        if(packet==null)return;
        ItemStackResponsePacket responsePacket=new ItemStackResponsePacket();
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);
        for(ItemStackRequest request:packet.getRequests()){
            List<GameplayRuntime.ItemStack> working=player==null?List.of():new ArrayList<>(player.inventory());
            LinkedHashMap<FullContainerName,LinkedHashSet<Integer>> touched=new LinkedHashMap<>();
            boolean accepted=player!=null&&request.getActions()!=null&&request.getActions().length>0;
            if(accepted){
                for(var action:request.getActions()){
                    try{
                        String type=action.getType().name();
                        ItemStackRequestSlotInfo source=readSlot(action,"getSource");
                        ItemStackRequestSlotInfo destination=readSlot(action,"getDestination");
                        if(type.equals("TAKE")||type.equals("PLACE")){
                            if(source==null||destination==null){accepted=false;break;}
                            int from=inventoryIndex(source),to=inventoryIndex(destination);
                            int amount=readInt(action,"getAmount",1);
                            if(from<0||to<0||from==to||amount<1){accepted=false;break;}
                            GameplayRuntime.ItemStack sourceStack=working.get(from),targetStack=working.get(to);
                            if(sourceStack==null||sourceStack.count()<amount){accepted=false;break;}
                            if(targetStack!=null&&(!sameItem(sourceStack,targetStack)||targetStack.count()+amount>64)){accepted=false;break;}
                            working.set(from,sourceStack.withCount(sourceStack.count()-amount));
                            working.set(to,targetStack==null?new GameplayRuntime.ItemStack(sourceStack.identifier(),amount,sourceStack.damage()):
                                    new GameplayRuntime.ItemStack(targetStack.identifier(),targetStack.count()+amount,targetStack.damage()));
                            touch(touched,source,from);touch(touched,destination,to);
                        }else if(type.equals("SWAP")){
                            if(source==null||destination==null){accepted=false;break;}
                            int from=inventoryIndex(source),to=inventoryIndex(destination);
                            if(from<0||to<0||from==to){accepted=false;break;}
                            GameplayRuntime.ItemStack value=working.get(from);working.set(from,working.get(to));working.set(to,value);
                            touch(touched,source,from);touch(touched,destination,to);
                        }else if(type.equals("DESTROY")||type.equals("CONSUME")){
                            if(source==null){accepted=false;break;}
                            int from=inventoryIndex(source),amount=readInt(action,"getAmount",1);
                            if(from<0||amount<1){accepted=false;break;}
                            GameplayRuntime.ItemStack value=working.get(from);
                            if(value==null||value.count()<amount){accepted=false;break;}
                            working.set(from,value.withCount(value.count()-amount));touch(touched,source,from);
                        }else{
                            // DROP, crafting, creative output and specialized actions require their
                            // own world/recipe semantics; never acknowledge them as if they worked.
                            accepted=false;break;
                        }
                    }catch(ReflectiveOperationException|RuntimeException invalid){
                        accepted=false;break;
                    }
                }
            }
            if(accepted)accepted=gameplay.replaceInventory(playerId,working);
            List<ItemStackResponseContainerInfo> containers=accepted?buildResponseContainers(touched,working):List.of();
            responsePacket.getResponses().add(new ItemStackResponseInfo(
                    accepted?ItemStackNetResult.SUCCESS:ItemStackNetResult.ERROR,
                    new ItemStackRequestId(request.getClientRequestId()),containers));
        }
        sender.accept(responsePacket);
    }

    private static boolean sameItem(GameplayRuntime.ItemStack a,GameplayRuntime.ItemStack b){
        return a.identifier().equals(b.identifier())&&a.damage()==b.damage();
    }
    private static ItemStackRequestSlotInfo readSlot(Object action,String getter)throws ReflectiveOperationException{
        Method method=action.getClass().getMethod(getter);Object value=method.invoke(action);
        return value instanceof ItemStackRequestSlotInfo slot?slot:null;
    }
    private static int readInt(Object action,String getter,int fallback)throws ReflectiveOperationException{
        try{Object value=action.getClass().getMethod(getter).invoke(action);return value instanceof Number n?n.intValue():fallback;}
        catch(NoSuchMethodException ignored){return fallback;}
    }
    private static int inventoryIndex(ItemStackRequestSlotInfo slot){
        FullContainerName full=slot.getFullContainerName();
        if(full==null||full.getContainerName()==null)return -1;
        String name=full.getContainerName().name();int networkSlot=slot.getSlot();
        if(name.equals("HOTBAR_CONTAINER"))return networkSlot>=0&&networkSlot<9?networkSlot:-1;
        if(name.equals("INVENTORY_CONTAINER"))return networkSlot>=0&&networkSlot<27?networkSlot+9:-1;
        return -1;
    }
    private static void touch(Map<FullContainerName,LinkedHashSet<Integer>> touched,ItemStackRequestSlotInfo slot,int inventoryIndex){
        touched.computeIfAbsent(slot.getFullContainerName(),ignored->new LinkedHashSet<>()).add(inventoryIndex);
    }
    private List<ItemStackResponseContainerInfo> buildResponseContainers(
            Map<FullContainerName,LinkedHashSet<Integer>> touched,List<GameplayRuntime.ItemStack> inventory){
        List<ItemStackResponseContainerInfo> result=new ArrayList<>();
        for(var entry:touched.entrySet()){
            FullContainerName full=entry.getKey();ContainerEnumName type=full.getContainerName();
            List<ItemStackResponseSlotInfo> slots=new ArrayList<>();
            for(int index:entry.getValue()){
                GameplayRuntime.ItemStack stack=inventory.get(index);
                int networkSlot=type==ContainerEnumName.INVENTORY_CONTAINER?index-9:index;
                int count=stack==null?0:stack.count(),damage=stack==null?0:stack.damage();
                ItemStackNetId netId=new ItemStackNetId(stack==null?0:stackNetworkIds.getAndIncrement());
                slots.add(new ItemStackResponseSlotInfo(networkSlot,networkSlot,count,netId,new RedactableString("",""),damage));
            }
            result.add(new ItemStackResponseContainerInfo(type,slots,full));
        }
        return result;
    }
}
