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
import org.powertodium.server.entity.GameplayEntityWorldAccess;

import java.lang.reflect.Method;
import java.util.*;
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
    private final GameplayServices services;
    private final GameplayEntityWorldAccess entityWorld;


    public BedrockItemStackRequestHandler(GameplayRuntime gameplay,UUID playerId,Consumer<BedrockPacket> sender){this(gameplay,null,null,playerId,sender);}
    public BedrockItemStackRequestHandler(GameplayRuntime gameplay,GameplayServices services,UUID playerId,Consumer<BedrockPacket> sender){this(gameplay,services,null,playerId,sender);}
    public BedrockItemStackRequestHandler(GameplayRuntime gameplay,GameplayServices services,GameplayEntityWorldAccess entityWorld,UUID playerId,Consumer<BedrockPacket> sender){
        this.gameplay=Objects.requireNonNull(gameplay);this.services=services;this.entityWorld=entityWorld;this.playerId=Objects.requireNonNull(playerId);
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
            boolean crafted=false;
            List<GameplayRuntime.ItemStack> dropped=new ArrayList<>();
            List<ItemStackResponseContainerInfo> containerResponse=null;
            if(accepted){
                for(var action:request.getActions()){
                    try{
                        String type=action.getType().name();
                        ItemStackRequestSlotInfo source=readSlot(action,"getSource");
                        ItemStackRequestSlotInfo destination=readSlot(action,"getDestination");
                        if((type.equals("TAKE")||type.equals("PLACE"))&&source!=null&&destination!=null
                                &&(isWindow(source)||isWindow(destination))){
                            if(request.getActions().length!=1||services==null){accepted=false;break;}
                            boolean fromWindow=isWindow(source),toWindow=isWindow(destination);
                            if(fromWindow==toWindow){accepted=false;break;}
                            ItemStackRequestSlotInfo windowSlot=fromWindow?source:destination;
                            ItemStackRequestSlotInfo playerSlot=fromWindow?destination:source;
                            GameplayServices.Container container=resolveWindow(windowSlot);
                            int pslot=inventoryIndex(playerSlot),cslot=windowSlot.getSlot();
                            int amount=readInt(action,"getAmount",1);
                            if(container==null||pslot<0||cslot<0||cslot>=container.size()||amount<1
                                    ||!validPlayerStack(playerSlot,player,pslot)||!validContainerStack(windowSlot,container,cslot)){accepted=false;break;}
                            accepted=fromWindow?services.withdraw(playerId,container.id(),pslot,cslot,amount,container.revision())
                                    :services.transfer(playerId,container.id(),pslot,cslot,amount,container.revision());
                            if(!accepted)break;
                            GameplayRuntime.PlayerSession updated=gameplay.player(playerId);
                            containerResponse=new ArrayList<>();
                            containerResponse.add(responseContainer(playerSlot,updated.inventory().get(pslot),playerSlot.getSlot(),updated.inventoryNetId(pslot)));
                            containerResponse.add(responseContainer(windowSlot,container.get(cslot),cslot,container.networkId(cslot)));
                            break;
                        }
                        if(type.equals("SWAP")&&source!=null&&destination!=null&&(isWindow(source)||isWindow(destination))){
                            if(request.getActions().length!=1||services==null){accepted=false;break;}
                            boolean sourceWindow=isWindow(source),destinationWindow=isWindow(destination);
                            GameplayServices.Container container=resolveWindow(sourceWindow?source:destination);
                            if(container==null){accepted=false;break;}
                            if(sourceWindow&&destinationWindow){
                                if(!sameWindow(source,destination)||!validContainerStack(source,container,source.getSlot())||!validContainerStack(destination,container,destination.getSlot())){accepted=false;break;}
                                accepted=services.swapContainerSlots(container.id(),source.getSlot(),destination.getSlot(),container.revision());
                            }else{
                                ItemStackRequestSlotInfo playerSlot=sourceWindow?destination:source;
                                ItemStackRequestSlotInfo windowSlot=sourceWindow?source:destination;
                                int playerIndex=inventoryIndex(playerSlot);
                                accepted=playerIndex>=0&&validPlayerStack(playerSlot,player,playerIndex)&&validContainerStack(windowSlot,container,windowSlot.getSlot())
                                        &&services.swapPlayerContainerSlots(playerId,container.id(),playerIndex,windowSlot.getSlot(),container.revision());
                            }
                            if(!accepted)break;
                            containerResponse=new ArrayList<>();
                            if(!sourceWindow||!destinationWindow){
                                ItemStackRequestSlotInfo playerSlot=sourceWindow?destination:source;
                                int playerIndex=inventoryIndex(playerSlot);
                                containerResponse.add(responseContainer(playerSlot,gameplay.player(playerId).inventory().get(playerIndex),playerSlot.getSlot(),gameplay.player(playerId).inventoryNetId(playerIndex)));
                            }
                            ItemStackRequestSlotInfo windowSlot=sourceWindow?source:destination;
                            containerResponse.add(responseContainer(windowSlot,container.get(windowSlot.getSlot()),windowSlot.getSlot(),container.networkId(windowSlot.getSlot())));
                            if(sourceWindow&&destinationWindow)containerResponse.add(responseContainer(destination,container.get(destination.getSlot()),destination.getSlot(),container.networkId(destination.getSlot())));
                            break;
                        }
                        if((type.equals("DESTROY")||type.equals("CONSUME"))&&source!=null&&isWindow(source)){
                            if(request.getActions().length!=1||services==null){accepted=false;break;}
                            GameplayServices.Container container=resolveWindow(source);
                            int amount=readInt(action,"getAmount",1);
                            accepted=container!=null&&validContainerStack(source,container,source.getSlot())
                                    &&services.removeFromContainer(container.id(),source.getSlot(),amount,container.revision());
                            if(!accepted)break;
                            containerResponse=List.of(responseContainer(source,container.get(source.getSlot()),source.getSlot(),container.networkId(source.getSlot())));
                            break;
                        }
                        if(type.equals("TAKE")||type.equals("PLACE")){
                            if(source==null||destination==null){accepted=false;break;}
                            int from=inventoryIndex(source),to=inventoryIndex(destination);
                            int amount=readInt(action,"getAmount",1);
                            if(from>=0&&!validPlayerStack(source,player,from)||to>=0&&!validPlayerStack(destination,player,to)){accepted=false;break;}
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
                            if(from<0||to<0||from==to||!validPlayerStack(source,player,from)||!validPlayerStack(destination,player,to)){accepted=false;break;}
                            GameplayRuntime.ItemStack value=working.get(from);working.set(from,working.get(to));working.set(to,value);
                            touch(touched,source,from);touch(touched,destination,to);
                        }else if(type.equals("DESTROY")||type.equals("CONSUME")){
                            if(source==null){accepted=false;break;}
                            int from=inventoryIndex(source),amount=readInt(action,"getAmount",1);
                            if(from<0||amount<1||!validPlayerStack(source,player,from)){accepted=false;break;}
                            GameplayRuntime.ItemStack value=working.get(from);
                            if(value==null||value.count()<amount){accepted=false;break;}
                            working.set(from,value.withCount(value.count()-amount));touch(touched,source,from);
                        }else if(type.equals("DROP")){
                            if(source==null||entityWorld==null){accepted=false;break;}
                            int from=inventoryIndex(source),amount=readInt(action,"getAmount",1);
                            if(from<0||amount<1||!validPlayerStack(source,player,from)){accepted=false;break;}
                            GameplayRuntime.ItemStack value=working.get(from);
                            if(value==null||value.count()<amount){accepted=false;break;}
                            dropped.add(value.withCount(amount));
                            working.set(from,value.withCount(value.count()-amount));touch(touched,source,from);
                        }else if(type.equals("CRAFT_RECIPE")||type.equals("CRAFT_RECIPE_AUTO")){
                            if(services==null){accepted=false;break;}
                            int recipeNetworkId=readInt(action,"getRecipeNetworkId",-1);
                            accepted=recipeNetworkId>0&&services.craftByNetworkId(playerId,recipeNetworkId);
                            if(!accepted)break;
                            crafted=true;
                        }else{
                            accepted=false;break;
                        }
                    }catch(ReflectiveOperationException|RuntimeException invalid){
                        accepted=false;break;
                    }
                }
            }
            if(accepted&&containerResponse==null&&!crafted)accepted=gameplay.replaceInventory(playerId,working);
            if(accepted&&entityWorld!=null)for(GameplayRuntime.ItemStack drop:dropped)entityWorld.dropItemStack(playerId,drop);
            List<ItemStackResponseContainerInfo> containers=accepted?(containerResponse!=null?containerResponse:buildResponseContainers(touched,working)):List.of();
            responsePacket.getResponses().add(new ItemStackResponseInfo(
                    accepted?ItemStackNetResult.SUCCESS:ItemStackNetResult.ERROR,
                    new ItemStackRequestId(request.getClientRequestId()),containers));
        }
        sender.accept(responsePacket);
    }

    private GameplayServices.Container resolveWindow(ItemStackRequestSlotInfo slot){
        String name=slot.getFullContainerName().getContainerName().name();
        if(name.equals("VIRTUAL_CONTAINER"))return services==null?null:services.virtualContainerForPlayer(playerId);
        return services==null?null:services.containerForWindow(playerId,windowId(slot));
    }
    private static boolean sameWindow(ItemStackRequestSlotInfo a,ItemStackRequestSlotInfo b){
        return a.getFullContainerName().getContainerName()==b.getFullContainerName().getContainerName()
                &&Objects.equals(a.getFullContainerName().getDynamicID(),b.getFullContainerName().getDynamicID());
    }
    private static boolean isWindow(ItemStackRequestSlotInfo slot){
        String name=slot.getFullContainerName().getContainerName().name();
        return name.equals("LEVEL_ENTITY_CONTAINER")||name.equals("CONTAINER")||name.equals("VIRTUAL_CONTAINER");
    }
    private static int windowId(ItemStackRequestSlotInfo slot){
        Integer id=slot.getFullContainerName().getDynamicID();return id==null?-1:id;
    }
    private ItemStackResponseContainerInfo responseContainer(ItemStackRequestSlotInfo slot,GameplayRuntime.ItemStack stack,int networkSlot,int netId){
        FullContainerName full=slot.getFullContainerName();
        int count=stack==null?0:stack.count(),damage=stack==null?0:stack.damage();
        ItemStackNetId stackNetId=new ItemStackNetId(stack==null?0:netId);
        ItemStackResponseSlotInfo info=new ItemStackResponseSlotInfo(networkSlot,networkSlot,count,stackNetId,new RedactableString("",""),damage);
        return new ItemStackResponseContainerInfo(full.getContainerName(),List.of(info),full);
    }
    private static boolean validPlayerStack(ItemStackRequestSlotInfo slot,GameplayRuntime.PlayerSession player,int index){
        return slot.getStackNetworkId()==player.inventoryNetId(index);
    }
    private static boolean validContainerStack(ItemStackRequestSlotInfo slot,GameplayServices.Container container,int index){
        return slot.getStackNetworkId()==container.networkId(index);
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
                GameplayRuntime.PlayerSession player=gameplay.player(playerId);
                int netId=stack==null||player==null?0:player.inventoryNetId(index);
                slots.add(new ItemStackResponseSlotInfo(networkSlot,networkSlot,count,new ItemStackNetId(netId),new RedactableString("",""),damage));
            }
            result.add(new ItemStackResponseContainerInfo(type,slots,full));
        }
        return result;
    }
}
