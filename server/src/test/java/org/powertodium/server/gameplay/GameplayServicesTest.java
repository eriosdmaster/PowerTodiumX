package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GameplayServicesTest {
    static class World implements GameplayRuntime.WorldAccess{
        public boolean isChunkLoaded(int x,int z){return true;}public boolean isInsideBuildHeight(int y){return true;}
        public boolean isSolid(GameplayRuntime.BlockPosition p){return false;}
        public GameplayRuntime.BlockState block(GameplayRuntime.BlockPosition p){return new GameplayRuntime.BlockState("minecraft:air",0);}
        public void setBlock(GameplayRuntime.BlockPosition p,GameplayRuntime.BlockState s){}
    }
    @Test void containerTransferUsesRevisionAndDoesNotDuplicate(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        game.addItem(player,new GameplayRuntime.ItemStack("minecraft:stone",8,0));
        var services=new GameplayServices(game);var chest=services.createContainer(UUID.randomUUID(),27);
        assertTrue(services.transfer(player,chest.id(),0,0,3,0));
        assertEquals(3,chest.get(0).count());assertEquals(5,game.player(player).inventory().get(0).count());
        assertFalse(services.transfer(player,chest.id(),0,1,1,0));
    }
    @Test void containerWithdrawalMovesItemsBackToPlayer(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var services=new GameplayServices(game);var chest=services.createContainer(UUID.randomUUID(),27);
        game.addItem(player,new GameplayRuntime.ItemStack("minecraft:iron_ingot",5,0));
        assertTrue(services.transfer(player,chest.id(),0,4,5,0));
        assertTrue(services.withdraw(player,chest.id(),1,4,2,1));
        assertEquals(2,game.player(player).inventory().get(1).count());
        assertEquals(3,chest.get(4).count());
        assertFalse(services.withdraw(player,chest.id(),1,4,1,1));
    }
    @Test void normalAndVirtualContainerWindowsTrackTheirViewers(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var services=new GameplayServices(game);var chest=services.createContainer(UUID.randomUUID(),27);
        int[] opened={0},updated={0},closed={0},virtualOpened={0},virtualClosed={0};
        services.setContainerWindowSink(new GameplayServices.ContainerWindowSink(){
            public void open(UUID p,int w,GameplayServices.Container c){opened[0]++;}
            public void update(UUID p,int w,GameplayServices.Container c){updated[0]++;}
            public void close(UUID p,int w){closed[0]++;}
        });
        services.setVirtualContainerSink(new GameplayServices.VirtualContainerSink(){
            public void open(UUID p,int w,String title,GameplayServices.Container c){virtualOpened[0]++;}
            public void close(UUID p,int w){virtualClosed[0]++;}
        });
        assertTrue(services.openContainer(player,chest.id(),7));
        assertSame(chest,services.containerForWindow(player,7));
        game.addItem(player,new GameplayRuntime.ItemStack("minecraft:stone",4,0));
        assertTrue(services.transfer(player,chest.id(),0,0,2,0));
        assertEquals(1,opened[0]);assertEquals(1,updated[0]);
        assertTrue(services.closeWindow(player,7));assertEquals(1,closed[0]);
        assertNull(services.containerForWindow(player,7));
        assertTrue(services.openVirtualContainer(player,chest.id(),8,"Trade"));
        assertSame(chest,services.virtualContainerForPlayer(player));
        assertEquals(1,virtualOpened[0]);
        services.closeVirtualContainer(player,8);
        assertEquals(1,virtualClosed[0]);assertNull(services.virtualContainerForPlayer(player));
    }

    @Test void containerSwapAndRemovalAreRevisionChecked(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var services=new GameplayServices(game);var chest=services.createContainer(UUID.randomUUID(),9);
        game.addItem(player,new GameplayRuntime.ItemStack("minecraft:stone",5,0));
        assertTrue(services.transfer(player,chest.id(),0,0,5,0));
        game.addItem(player,new GameplayRuntime.ItemStack("minecraft:dirt",2,0));
        assertTrue(services.swapPlayerContainerSlots(player,chest.id(),0,0,1));
        assertEquals("minecraft:stone",game.player(player).inventory().get(0).identifier());
        assertEquals("minecraft:dirt",chest.get(0).identifier());
        assertTrue(services.removeFromContainer(chest.id(),0,1,2));
        assertFalse(services.removeFromContainer(chest.id(),0,1,2));
    }

    @Test void playerAndContainerSlotsUseFreshNetworkIds(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var services=new GameplayServices(game);var chest=services.createContainer(UUID.randomUUID(),9);
        assertTrue(game.addItem(player,new GameplayRuntime.ItemStack("minecraft:stone",4,0)));
        int original=game.player(player).inventoryNetId(0);assertTrue(original>0);
        assertTrue(services.transfer(player,chest.id(),0,0,2,0));
        int containerId=chest.networkId(0);assertTrue(containerId>0);
        int remainingId=game.player(player).inventoryNetId(0);assertTrue(remainingId>0);assertNotEquals(original,remainingId);
        assertTrue(services.withdraw(player,chest.id(),0,0,1,1));
        assertEquals(1,chest.get(0).count());
        assertNotEquals(remainingId,game.player(player).inventoryNetId(0));
        assertNotEquals(containerId,chest.networkId(0));
    }

    @Test void craftingConsumesOnlyWhenOutputFits(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        game.addItem(player,new GameplayRuntime.ItemStack("minecraft:oak_planks",2,0));
        var services=new GameplayServices(game);
        services.registerRecipe(new GameplayServices.Recipe("sticks",List.of(new GameplayServices.Ingredient("minecraft:oak_planks",2)),new GameplayRuntime.ItemStack("minecraft:stick",4,0)));
        assertTrue(services.craft(player,"sticks"));
        assertEquals(4,game.player(player).inventory().stream().filter(Objects::nonNull).filter(s->s.identifier().equals("minecraft:stick")).mapToInt(GameplayRuntime.ItemStack::count).sum());
    }
    @Test void formsAreSingleUseAndScoreboardIsPerObjective(){
        var game=new GameplayRuntime(new World(),null,null);UUID player=UUID.randomUUID();
        game.join(player,"x","Alex",new GameplayRuntime.Position(0,64,0,0,0),false);
        var services=new GameplayServices(game);services.setScore("kills","Alex",4);services.displayObjective(player,"kills");
        assertEquals("kills",services.displayedObjective(player));
        services.openForm(player,1,"{}");assertNotNull(services.consumeFormResponse(player,1));assertNull(services.consumeFormResponse(player,1));
        assertTrue(services.removeScore("kills","Alex"));
        assertFalse(services.removeScore("kills","Alex"));
        services.setScore("deaths","Alex",2);
        services.displayObjective(player,"deaths");
        assertTrue(services.removeObjective("deaths"));
        assertNull(services.displayedObjective(player));
    }
}
