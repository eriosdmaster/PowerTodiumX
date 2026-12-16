package org.powertodium.server.entity;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EntityNavigatorTest {
    @Test void findsPathAroundSolidWall() {
        EntityWorldAccess world=new EntityWorldAccess(){
            public boolean isPassable(int x,int y,int z){return !(x==1&&z==0);}
            public List<LivingTarget> livingTargets(double x,double y,double z,double radius){return List.of();}
            public void applyDamage(String id,double damage,java.util.UUID source){}
        };
        List<EntityNavigator.Node> path=EntityNavigator.findPath(world,0,64,0,2,0,8);
        assertFalse(path.isEmpty());
        assertEquals(2,path.get(path.size()-1).x());
        assertEquals(0,path.get(path.size()-1).z());
        assertTrue(path.stream().noneMatch(n->n.x()==1&&n.z()==0));
    }
}
