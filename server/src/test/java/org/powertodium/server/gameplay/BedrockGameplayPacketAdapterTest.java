package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import org.cloudburstmc.protocol.bedrock.packet.ChatPacket;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

public class BedrockGameplayPacketAdapterTest {
    static final class World implements GameplayRuntime.WorldAccess {
        public boolean isChunkLoaded(int x,int z){return true;}
        public boolean isInsideBuildHeight(int y){return y>=-64&&y<=320;}
        public boolean isSolid(GameplayRuntime.BlockPosition p){return false;}
        public GameplayRuntime.BlockState block(GameplayRuntime.BlockPosition p){return new GameplayRuntime.BlockState("minecraft:air",0);}
        public void setBlock(GameplayRuntime.BlockPosition p,GameplayRuntime.BlockState s){}
    }
    public static final class Vec3 {
        private final double x,y,z;
        Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        public double getX(){return x;} public double getY(){return y;} public double getZ(){return z;}
    }
    public static final class Rotation {
        public double getX(){return 90;} public double getY(){return 10;}
    }
    public static final class PlayerAuthInputPacket {
        private final Vec3 position;
        private final Set<String> inputData;
        PlayerAuthInputPacket(double x,Set<String> inputData){this.position=new Vec3(x,64,0);this.inputData=inputData;}
        public Vec3 getPosition(){return position;}
        public Rotation getRotation(){return new Rotation();}
        public Set<String> getInputData(){return inputData;}
    }

    @Test void signedChatPacketUsesSessionIdentityAndGameplayEvents(){
        class ChatWorld extends World {
            final List<String> broadcasts=new ArrayList<>();
            @Override public void broadcastChat(UUID player,String message){broadcasts.add(player+":"+message);}
        }
        ChatWorld world=new ChatWorld();
        List<String> events=new ArrayList<>();
        GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();
        game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        game.setScriptEventSink((event,payload)->events.add(event+":"+payload.get("message")));
        BedrockGameplayPacketAdapter adapter=new BedrockGameplayPacketAdapter(game,id,null,null,null);
        ChatPacket packet=new ChatPacket();
        packet.getSignedChat().setScanText("hello from Bedrock");
        assertTrue(adapter.handle(packet));
        assertEquals(List.of(id+":hello from Bedrock"),world.broadcasts);
        assertEquals(List.of("player.chat:hello from Bedrock"),events);
    }

    @Test void playerAuthInputAppliesMovementAndCurrentSprintSneakState(){
        GameplayRuntime game=new GameplayRuntime(new World(),null,null);
        UUID id=UUID.randomUUID();
        var player=game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var adapter=new BedrockGameplayPacketAdapter(game,id,null,null,null);

        assertTrue(adapter.handle(new PlayerAuthInputPacket(0.25,Set.of("SPRINTING","SNEAKING"))));
        assertEquals(0.25,player.position().x(),0.0001);
        assertEquals(90,player.position().yaw(),0.0001);
        assertEquals(10,player.position().pitch(),0.0001);
        assertTrue(player.sprinting());
        assertTrue(player.sneaking());

        assertTrue(adapter.handle(new PlayerAuthInputPacket(0.5,Set.of("SPRINTING"))));
        assertTrue(player.sprinting());
        assertFalse(player.sneaking());
    }

    public static final class InteractPacket {
        private final String action;
        private final long runtimeEntityId;
        InteractPacket(String action,long runtimeEntityId){this.action=action;this.runtimeEntityId=runtimeEntityId;}
        public String getActionType(){return action;}
        public long getRuntimeEntityId(){return runtimeEntityId;}
    }

    @Test void legacyDamageInteractionDispatchesAuthoritativeEntityAttack(){
        GameplayRuntime game=new GameplayRuntime(new World(),null,null);
        UUID id=UUID.randomUUID();
        game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        List<String> hits=new ArrayList<>();
        var adapter=new BedrockGameplayPacketAdapter(game,id,null,null,
                (runtimeId,damage)->hits.add(runtimeId+":"+damage));

        assertTrue(adapter.handle(new InteractPacket("DAMAGE",42L)));
        assertEquals(List.of("42:1.0"),hits);
        assertFalse(adapter.handle(new InteractPacket("LEAVE_VEHICLE",42L)));
        assertEquals(1,hits.size());
    }

    @Test void rejectedMovementDoesNotApplyUntrustedInputFlags(){
        GameplayRuntime game=new GameplayRuntime(new World(),null,null);
        UUID id=UUID.randomUUID();
        var player=game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var adapter=new BedrockGameplayPacketAdapter(game,id,null,null,null);

        assertFalse(adapter.handle(new PlayerAuthInputPacket(8.0,Set.of("SPRINTING","SNEAKING"))));
        assertFalse(player.sprinting());
        assertFalse(player.sneaking());
        assertEquals(0,player.position().x(),0.0001);
    }
}
