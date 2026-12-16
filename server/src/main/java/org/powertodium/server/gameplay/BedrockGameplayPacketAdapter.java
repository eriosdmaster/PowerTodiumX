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

    public BedrockGameplayPacketAdapter(GameplayRuntime gameplay, UUID playerId,
                                        BiConsumer<String,String> commandExecutor) {
        this.gameplay=Objects.requireNonNull(gameplay);
        this.playerId=Objects.requireNonNull(playerId);
        this.commandExecutor=commandExecutor==null?(name,command)->{}:commandExecutor;
    }

    public boolean handle(Object packet) {
        if(packet==null)return false;
        String type=packet.getClass().getSimpleName();
        try {
            return switch(type) {
                case "PlayerAuthInputPacket", "MovePlayerPacket" -> movement(packet);
                case "PlayerActionPacket" -> playerAction(packet);
                case "CommandRequestPacket" -> command(packet);
                case "InventoryTransactionPacket" -> inventoryTransaction(packet);
                case "InteractPacket" -> interact(packet);
                default -> false;
            };
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LOG.warning("Could not process "+type+": "+failure.getMessage());
            return false;
        }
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
        if(!name.contains("BREAK")||block==null)return false;
        int x=(int)number(block,"getX"),y=(int)number(block,"getY"),z=(int)number(block,"getZ");
        if(name.equals("STOP_BREAK")||name.equals("CRACK_BREAK"))
            return gameplay.breakBlock(playerId,new GameplayRuntime.BlockPosition(x,y,z));
        return true;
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
        // Inventory actions require a complete transaction decode and validation.
        // Do not apply partial client-supplied slot changes here.
        Object type=first(packet,"getTransactionType");
        LOG.fine("Received inventory transaction "+(type==null?"unknown":type.toString())+
                "; awaiting validated action conversion");
        return false;
    }

    private boolean interact(Object packet)throws ReflectiveOperationException {
        Object action=first(packet,"getActionType","getAction");
        Object runtimeId=first(packet,"getRuntimeEntityId","getRuntimeEntityID");
        if(action==null||runtimeId==null)return false;
        LOG.fine("Received entity interaction "+action+" target="+runtimeId);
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
