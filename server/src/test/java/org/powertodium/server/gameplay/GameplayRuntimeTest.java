package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GameplayRuntimeTest {
    static final class World implements GameplayRuntime.WorldAccess {
        final Map<GameplayRuntime.BlockPosition,GameplayRuntime.BlockState> blocks=new HashMap<>();
        java.util.function.BiConsumer<UUID,String> chatRecorder=(player,message)->{};
        int explosionBlocks=0;
        @Override public int explodeBlocks(GameplayRuntime.BlockPosition center,double power,boolean breaksBlocks){return breaksBlocks?explosionBlocks:0;}
        final Map<UUID,GameplayRuntime.EntityState> savedEntities=new HashMap<>();
        @Override public Collection<GameplayRuntime.EntityState> persistedEntities(){return List.copyOf(savedEntities.values());}
        @Override public void entityChanged(GameplayRuntime.EntityState entity){savedEntities.put(entity.id(),entity);}
        @Override public void entityRemoved(UUID id){savedEntities.remove(id);}
        void setChatRecorder(java.util.function.BiConsumer<UUID,String> sink){chatRecorder=sink;}
        @Override public void broadcastChat(UUID player,String message){chatRecorder.accept(player,message);}
        public boolean isChunkLoaded(int x,int z){return true;}
        public boolean isInsideBuildHeight(int y){return y>=-64&&y<=320;}
        public boolean isSolid(GameplayRuntime.BlockPosition p){return !block(p).identifier().equals("minecraft:air");}
        public GameplayRuntime.BlockState block(GameplayRuntime.BlockPosition p){return blocks.getOrDefault(p,new GameplayRuntime.BlockState("minecraft:air",0));}
        public void setBlock(GameplayRuntime.BlockPosition p,GameplayRuntime.BlockState s){blocks.put(p,s);}
    }
    @Test void playerMovementIsBoundedAndServerAuthoritative(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();var p=game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        assertNotNull(p);
        assertTrue(game.move(id,new GameplayRuntime.Position(0.5,64,0,0,0)));
        assertFalse(game.move(id,new GameplayRuntime.Position(20,64,0,0,0)));
        assertEquals(0.5,p.position().x());
    }
    @Test void inventoryAndBlocksAreValidated(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();game.join(id,"x","Steve",new GameplayRuntime.Position(0,64,0,0,0),false);
        assertTrue(game.addItem(id,new GameplayRuntime.ItemStack("minecraft:dirt",4,0)));
        var pos=new GameplayRuntime.BlockPosition(1,64,0);
        assertTrue(game.placeBlock(id,pos,new GameplayRuntime.BlockState("minecraft:dirt",1),"minecraft:dirt"));
        assertEquals("minecraft:dirt",world.block(pos).identifier());
        assertTrue(game.removeItem(id,"minecraft:dirt",3));
    }
    @Test void inventoryTransactionChecksAllSourceSlotsBeforeApplying(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();game.join(id,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        game.setSlot(id,0,new GameplayRuntime.ItemStack("minecraft:stone",5,0));
        Map<Integer,GameplayRuntime.ItemStack> expected=Map.of(0,new GameplayRuntime.ItemStack("minecraft:stone",5,0));
        Map<Integer,GameplayRuntime.ItemStack> updates=Map.of(0,new GameplayRuntime.ItemStack("minecraft:stone",2,0),1,new GameplayRuntime.ItemStack("minecraft:stone",3,0));
        assertTrue(game.applyInventoryTransaction(id,expected,updates));
        assertEquals(2,game.player(id).inventory().get(0).count());
        assertEquals(3,game.player(id).inventory().get(1).count());
        assertFalse(game.applyInventoryTransaction(id,expected,updates));
    }
    @Test void failedAddItemDoesNotPartiallyMutateInventory(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();game.join(id,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        for(int i=0;i<36;i++)game.setSlot(id,i,new GameplayRuntime.ItemStack("minecraft:stone",64,0));
        assertFalse(game.addItem(id,new GameplayRuntime.ItemStack("minecraft:dirt",1,0)));
        assertTrue(game.player(id).inventory().stream().noneMatch(s->s!=null&&s.identifier().equals("minecraft:dirt")));
    }
    @Test void damageCanKillAndRemoveEntity(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();assertTrue(game.spawnEntity("minecraft:pig",id,new GameplayRuntime.Position(0,64,0,0,0),10));
        assertTrue(game.damageEntity(id,10,null));assertNull(game.entity(id));
    }
    @Test void cancellablePlayerLeaveKeepsSessionConnected(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,new GameplayRuntime.Events(){
            @Override public boolean cancel(String event,Map<String,Object> payload){return event.equals("player.quit");}
        },null);
        UUID id=UUID.randomUUID();var player=game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        assertNotNull(player);assertFalse(game.quit(id,"blocked"));assertSame(player,game.player(id));assertTrue(player.connected());
    }
    @Test void forwardsPlayerJoinLeaveAndHotbarEventsToScriptBridge(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        List<String> events=new ArrayList<>();game.setScriptEventSink((event,payload)->events.add(event));
        UUID id=UUID.randomUUID();assertNotNull(game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false));
        assertTrue(game.selectHotbar(id,2));
        assertTrue(game.quit(id,"bye"));
        assertEquals(List.of("player.join","player.hotbar_select","player.quit"),events);
    }
    @Test void chatUsesAuthenticatedSessionAndHonorsCancellableEvents(){
        World world=new World();
        List<String> broadcasts=new ArrayList<>(),scriptEvents=new ArrayList<>();
        worldChatSink(world,broadcasts);
        GameplayRuntime game=new GameplayRuntime(world,new GameplayRuntime.Events(){
            @Override public boolean cancel(String event,Map<String,Object> payload){
                return event.equals("player.chat")&&"blocked".equals(payload.get("message"));
            }
        },null);
        game.setScriptEventSink((event,payload)->scriptEvents.add(event));
        UUID id=UUID.randomUUID();
        assertNotNull(game.join(id,"xuid","Alex",new GameplayRuntime.Position(0,64,0,0,0),false));
        assertFalse(game.chat(id,"blocked"));
        assertTrue(game.chat(id,"hello"));
        assertFalse(game.chat(UUID.randomUUID(),"forged"));
        assertEquals(List.of("Alex:hello"),broadcasts);
        assertEquals(List.of("player.join","player.chat"),scriptEvents);
    }

    private static void worldChatSink(World world,List<String> broadcasts){
        world.setChatRecorder((player,message)->broadcasts.add("Alex:"+message));
    }

    @Test void permissionsAndQuitAreSessionScoped(){
        World world=new World();GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID id=UUID.randomUUID();var p=game.join(id,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        assertFalse(p.hasPermission("server.admin"));p.grantPermission("server.admin");assertTrue(p.hasPermission("server.admin"));
        assertTrue(game.quit(id,"bye"));assertNull(game.player(id));
    }

    @Test void explosionsDamagePlayersApplyKnockbackAndDelegateBlockDestruction(){
        World world=new World();world.explosionBlocks=3;
        GameplayRuntime game=new GameplayRuntime(world,null,null);
        UUID playerId=UUID.randomUUID();var player=game.join(playerId,"xuid","Alex",new GameplayRuntime.Position(1,64,0,0,0),false);
        var result=game.explode(new GameplayRuntime.Position(0,64,0,0,0),4,true,null);
        assertEquals(3,result.affectedBlocks());assertEquals(1,result.damagedPlayers());assertTrue(result.damagedEntities()>=0);
        assertTrue(player.health()<20);assertNotEquals(1.0,player.position().x());
        assertEquals(0,game.explode(new GameplayRuntime.Position(0,64,0,0,0),4,false,null).affectedBlocks());
    }
}
