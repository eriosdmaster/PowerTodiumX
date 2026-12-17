package org.powertodium.server.entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Bounded A* navigator on the horizontal block grid at a fixed entity Y level. */
public final class EntityNavigator {
    private static final int MAX_VISITED = 2048;
    private static final int[][] DIRECTIONS={{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}};
    private EntityNavigator() {}

    public static List<Node> findPath(EntityWorldAccess world, int startX, int y, int startZ,
                                      int goalX, int goalZ, int maxDistance) {
        return findPath(world,null,startX,y,startZ,goalX,goalZ,maxDistance);\n    }\n\n    public static List<Node> findPath(EntityWorldAccess world,EntityInstance entity,int startX,int y,int startZ,int goalX,int goalZ,int maxDistance){\n        if (Math.abs(goalX-startX)+Math.abs(goalZ-startZ)>maxDistance*2) return List.of();
        Node start=new Node(startX,startZ), goal=new Node(goalX,goalZ);
        PriorityQueue<Open> open=new PriorityQueue<>();
        Map<Node,Integer> cost=new HashMap<>();
        Map<Node,Node> previous=new HashMap<>();
        Set<Node> closed=new HashSet<>();
        cost.put(start,0); open.add(new Open(start,heuristic(start,goal),0));
        int visited=0;
        while(!open.isEmpty() && visited++<MAX_VISITED) {
            Open current=open.poll();
            if(!closed.add(current.node())) continue;
            if(current.node().equals(goal)) return reconstruct(previous,start,goal);
            for(int[] d:DIRECTIONS) {
                Node next=new Node(current.node().x()+d[0],current.node().z()+d[1]);
                if(Math.abs(next.x()-startX)>maxDistance||Math.abs(next.z()-startZ)>maxDistance||closed.contains(next)) continue;
                if(!world.isPassable(entity,next.x(),y,next.z())) continue;
                if(d[0]!=0&&d[1]!=0&&(!world.isPassable(current.node().x()+d[0],y,current.node().z())
                        ||!world.isPassable(current.node().x(),y,current.node().z()+d[1]))) continue;
                int nextCost=current.cost()+(d[0]==0||d[1]==0?10:14);
                if(nextCost<cost.getOrDefault(next,Integer.MAX_VALUE)) {
                    cost.put(next,nextCost); previous.put(next,current.node());
                    open.add(new Open(next,nextCost+heuristic(next,goal),nextCost));
                }
            }
        }
        return List.of();
    }

    private static int heuristic(Node a,Node b) {
        int dx=Math.abs(a.x()-b.x()), dz=Math.abs(a.z()-b.z());
        return 10*(dx+dz)-6*Math.min(dx,dz);
    }
    private static List<Node> reconstruct(Map<Node,Node> previous,Node start,Node goal) {
        List<Node> path=new ArrayList<>(); Node current=goal;
        while(!current.equals(start)) {
            path.add(current); current=previous.get(current);
            if(current==null) return List.of();
        }
        Collections.reverse(path); return List.copyOf(path);
    }
    public record Node(int x,int z) {}
    private record Open(Node node,int score,int cost) implements Comparable<Open> {
        @Override public int compareTo(Open other){return Integer.compare(score,other.score);}
    }
}
