package org.powertodium.server.gameplay;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/**
 * Protocol boundary for gameplay packets. Uses the decoded v2259 packet objects and
 * reflective accessors so this module does not duplicate Cloudburst codec classes.
 * Unknown packet families are reported, never silently interpreted as successful actions.
 */
public final class BedrockGameplayPacketAdapter {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX/GameplayPackets");
    private final GameplayRuntime gameplay;
    private final UUID playerId;
    private final BiConsumer<String,String> commandExecutor;
    private final java.util.function.ToIntFunction<String> blockRuntimeIdResolver;
    private final java.util.function.BiConsumer<Long,Double> entityAttack;

    public BedrockGameplayPacketAdapter(GameplayRuntime gameplay, UUID playerId,
                                        BiConsumer<String,String> commandExecutor,
                                        java.util.function.ToIntFunction<String> blockRuntimeIdResolver,
                                        java.util.function.BiConsumer<Long,Double> entityAttack) {
        this.gameplay=Objects.requireNonNull(gameplay);
        this.playerId=Objects.requireNonNull(playerId);
        this.commandExecutor=commandExecutor==null?(name,command)->{}:commandExecutor;
        this.blockRuntimeIdResolver=blockRuntimeIdResolver==null?id->-1:blockRuntimeIdResolver;
        this.entityAttack=entityAttack==null?(id,damage)->{}:entityAttack;
    }

    public boolean handle(Object packet) {
        if(packet==null)return false;
        String type=packet.getClass().getSimpleName();
        try {
            return switch(type) {
                case "PlayerAuthInputPacket" -> playerAuthInput(packet);
                case "MovePlayerPacket" -> movement(packet);
                case "PlayerActionPacket" -> playerAction(packet);
                case "ChatPacket" -> chat(packet);
                case "CommandRequestPacket" -> command(packet);
                case "InventoryTransactionPacket" -> inventoryTransaction(packet);
                case "InteractPacket" -> interact(packet);
                case "MobEquipmentPacket", "PlayerHotbarPacket" -> hotbar(packet);
                default -> false;
            };
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LOG.warning("Could not process "+type+": "+failure.getMessage());
            return false;
        }
    }

    /**
     * Applies the current input state carried by PlayerAuthInputPacket after the
     * movement sample has passed the authoritative world checks. The codec exposes
     * inputData as an iterable enum set; names are inspected without depending on
     * a particular Cloudburst enum implementation.
     */
    private boolean playerAuthInput(Object packet)throws ReflectiveOperationException {
        Object rawInput=first(packet,"getInputData","getInputFlags");
        boolean accepted=movement(packet);
        if(!accepted)return false;
        if(rawInput instanceof Iterable<?> flags){
            boolean sprinting=false,sneaking=false;
            for(Object flag:flags){
                if(flag==null)continue;
                String name=flag.toString().toUpperCase(Locale.ROOT);
                if(name.contains("SPRINT")&&!name.contains("STOP"))sprinting=true;
                if(name.contains("SNEAK")&&!name.contains("STOP"))sneaking=true;
            }
            gameplay.setPlayerFlags(playerId,sprinting,sneaking);
        }
        return true;
    }

    private boolean movement(Object packet)throws ReflectiveOperationException {
        Object vector=first(packet,"getPosition","getPositionVector");
        if(vector==null)return false;
        double x=number(vector,"getX"),y=number(vector,"getY"),z=number(vector,"getZ");
        Object rotation=first(packet,"getRotation","getRotationVector");
        float yaw=rotation==null?0:(float)number(rotation,"getX");
        float pitch=rotation==null?0:(float)number(rotation,"getY");
        return gameplay.move(playerId,new GameplayRuntime.Position(x,y,z,yaw,pitch));
    }

    private boolean playerAction(Object packet)throws ReflectiveOperationException {
        Object action=first(packet,"getAction");
        Object block=first(packet,"getBlockPosition","getBlockPos");
        if(action==null)return false;
        String name=action.toString().toUpperCase(Locale.ROOT);
        if(name.equals("START_SPRINT")||name.equals("START_SPRINTING"))return gameplay.setPlayerFlags(playerId,true,null);
        if(name.equals("STOP_SPRINT")||name.equals("STOP_SPRINTING"))return gameplay.setPlayerFlags(playerId,false,null);
        if(name.equals("START_SNEAK")||name.equals("START_SNEAKING"))return gameplay.setPlayerFlags(playerId,null,true);
        if(name.equals("STOP_SNEAK")||name.equals("STOP_SNEAKING"))return gameplay.setPlayerFlags(playerId,null,false);
        if(!name.contains("BREAK")||block==null)return false;
        int x=(int)number(block,"getX"),y=(int)number(block,"getY"),z=(int)number(block,"getZ");
        if(name.equals("STOP_BREAK")||name.equals("CRACK_BREAK"))
            return gameplay.breakBlock(playerId,new GameplayRuntime.BlockPosition(x,y,z));
        // START_BREAK only begins a client-side crack animation. Until the server
        // owns mining progress/tool-speed validation, do not acknowledge it as a
        // completed gameplay action.
        return false;
    }

    private boolean chat(Object packet)throws ReflectiveOperationException {
        Object signedChat=first(packet,"getSignedChat");
        if(signedChat==null)return false;
        Object raw=first(signedChat,"getScanText");
        if(!(raw instanceof String message)||message.isBlank())raw=first(signedChat,"getRedactedText");
        return raw instanceof String message&&!message.isBlank()&&gameplay.chat(playerId,message);
    }

    private boolean command(Object packet)throws ReflectiveOperationException {
        Object command=first(packet,"getCommand");
        if(command==null)return false;
        String value=command.toString().trim();
        if(value.isEmpty()||value.length()>512)return false;
        GameplayRuntime.PlayerSession player=gameplay.player(playerId);
        if(player==null)return false;
        commandExecutor.accept(player.name(),value);
        return true;
    }

    private boolean inventoryTransaction(Object packet)throws ReflectiveOperationException {
        Object transaction=first(packet,"getTransaction");
        if(transaction!=null){
            Object type=first(transaction,"getType");
            if(type!=null&&type.toString().equals("ITEM_USE"))return itemUseTransaction(transaction);
            if(type!=null&&type.toString().equals("ITEM_USE_ON_ACTOR"))return actorUseTransaction(transaction);
        }
        Object raw=first(transaction==null?packet:transaction,"getActions");
        if(!(raw instanceof Iterable<?> actions))return false;
        java.util.Map<Integer,GameplayRuntime.ItemStack> expected=new java.util.LinkedHashMap<>();
        java.util.Map<Integer,GameplayRuntime.ItemStack> updates=new java.util.LinkedHashMap<>();
        for(Object action:actions){
            Object source=first(action,"getSource");
            if(source==null)return false;
            Object sourceType=first(source,"getType");
            Object container=first(source,"getContainerId");
            String sourceName=String.valueOf(sourceType).toUpperCase(Locale.ROOT);
            String containerName=String.valueOf(container).toUpperCase(Locale.ROOT);
            if(!sourceName.contains("CONTAINER")||!(containerName.contains("INVENTORY")||"0".equals(containerName)))return false;
            int slot=(int)number(action,"getSlot");
            GameplayRuntime.ItemStack from=stack(first(action,"getFromItem"));
            GameplayRuntime.ItemStack to=stack(first(action,"getToItem"));
            if(expected.containsKey(slot))return false;
            expected.put(slot,from);
            updates.put(slot,to);
        }
        return !updates.isEmpty()&&gameplay.applyInventoryTransaction(playerId,expected,updates);
    }

    private boolean actorUseTransaction(Object transaction)throws ReflectiveOperationException{
        Object action=first(transaction,"getActionType");
        if(action==null||!action.toString().equals("ATTACK"))return false;
        long runtimeId=(long)number(transaction,"getRuntimeId");
        entityAttack.accept(runtimeId,1.0);return true;
    }
    private boolean hotbar(Object packet)throws ReflectiveOperationException{
        Object selected=first(packet,"getSelectedSlot","getSlot");
        if(!(selected instanceof Number n))return false;
        return gameplay.selectHotbar(playerId,n.intValue());
    }
    private boolean itemUseTransaction(Object transaction)throws ReflectiveOperationException{
        Object action=first(transaction,"getActionType");
        Object position=first(transaction,"getPosition");
        if(action==null||position==null)return false;
        String actionName=action.toString().toUpperCase(Locale.ROOT);
        var blockPos=new GameplayRuntime.BlockPosition((int)number(position,"getX"),(int)number(position,"getY"),(int)number(position,"getZ"));
        if(actionName.equals("DESTROY"))return gameplay.breakBlock(playerId,blockPos);
        if(!actionName.equals("PLACE"))return false;
        Object item=first(transaction,"getItem");
        GameplayRuntime.ItemStack held=stack(item);
        if(held==null)return false;
        int runtimeId=blockRuntimeIdResolver.applyAsInt(held.identifier());
        if(runtimeId<0)return false;
        int x=blockPos.x(),y=blockPos.y(),z=blockPos.z();
        int face=(int)number(transaction,"getFace");
        switch(face){case 0->y--;case 1->y++;case 2->z--;case 3->z++;case 4->x--;case 5->x++;default->{return false;}}
        return gameplay.placeBlock(playerId,new GameplayRuntime.BlockPosition(x,y,z),
                new GameplayRuntime.BlockState(held.identifier(),runtimeId),held.identifier());
    }

    private boolean placeBlockFromTransaction(Object packet,Object block)throws ReflectiveOperationException{
        Object definition=first(packet,"getBlockDefinition");
        Object held=first(packet,"getItemInHand");
        if(definition==null||held==null)return false;
        Object identifier=first(definition,"getIdentifier");
        Object runtimeId=first(definition,"getRuntimeId");
        GameplayRuntime.ItemStack heldStack=stack(held);
        if(identifier==null||!(runtimeId instanceof Number)||heldStack==null)return false;
        int x=(int)number(block,"getX"),y=(int)number(block,"getY"),z=(int)number(block,"getZ");
        int face=(int)number(packet,"getBlockFace");
        switch(face){
            case 0->y--;case 1->y++;case 2->z--;case 3->z++;case 4->x--;case 5->x++;default->{return false;}
        }
        return gameplay.placeBlock(playerId,new GameplayRuntime.BlockPosition(x,y,z),
                new GameplayRuntime.BlockState(identifier.toString(),((Number)runtimeId).intValue()),heldStack.identifier());
    }

    private static GameplayRuntime.ItemStack stack(Object item)throws ReflectiveOperationException{
        if(item==null)return null;
        int count=(int)number(item,"getCount");if(count<=0)return null;
        Object definition=first(item,"getDefinition");
        if(definition==null)return null;
        Object identifier=first(definition,"getIdentifier");
        if(identifier==null)return null;
        int damage=(int)number(item,"getDamage");
        return new GameplayRuntime.ItemStack(identifier.toString(),count,Math.max(0,damage));
    }

    private boolean interact(Object packet)throws ReflectiveOperationException {
        Object action=first(packet,"getActionType","getAction");
        Object runtimeId=first(packet,"getRuntimeEntityId","getRuntimeEntityID");
        if(action==null||runtimeId==null)return false;
        String actionName=action.toString().toUpperCase(Locale.ROOT);
        long target=((Number)runtimeId).longValue();
        // InteractPacket's DAMAGE action is the legacy entity-hit path. The
        // entityAttack callback resolves the runtime ID against the live entity
        // world and applies the authoritative combat rules.
        if(actionName.equals("DAMAGE")||actionName.equals("ATTACK")){
            entityAttack.accept(target,1.0);
            return true;
        }
        LOG.fine("Unsupported entity interaction "+actionName+" target="+runtimeId);
        return false;
    }

    private static Object first(Object target,String...names)throws ReflectiveOperationException {
        for(String name:names)try{return target.getClass().getMethod(name).invoke(target);}
        catch(NoSuchMethodException ignored){}
        return null;
    }
    private static double number(Object target,String getter)throws ReflectiveOperationException {
        Object value=target.getClass().getMethod(getter).invoke(target);
        if(!(value instanceof Number n))throw new IllegalArgumentException("Expected numeric "+getter);
        return n.doubleValue();
    }
}
