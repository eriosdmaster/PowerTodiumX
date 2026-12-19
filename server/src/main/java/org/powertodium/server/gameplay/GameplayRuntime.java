package org.powertodium.server.gameplay;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Authoritative gameplay domain model shared by the NetherNet packet adapter and PHP API.
 * Network packet decoding stays in the transport layer; this class never trusts client state.
 */
public final class GameplayRuntime {
    public record Position(double x, double y, double z, float yaw, float pitch) {
        public Position {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch)) throw new IllegalArgumentException("Non-finite position");
        }
        public double distanceSquared(Position other) {
            double dx=x-other.x, dy=y-other.y, dz=z-other.z;
            return dx*dx+dy*dy+dz*dz;
        }
    }
    public record ItemStack(String identifier, int count, int damage) {
        public ItemStack {
            if (identifier==null || identifier.isBlank() || count<1 || count>64 || damage<0)
                throw new IllegalArgumentException("Invalid item stack");
        }
        public ItemStack withCount(int value) { return value==0 ? null : new ItemStack(identifier,value,damage); }
    }
    public record BlockState(String identifier, int runtimeId) {
        public BlockState { if(identifier==null||identifier.isBlank()||runtimeId<0)throw new IllegalArgumentException("Invalid block state"); }
    }
    public record BlockPosition(int x,int y,int z) {}
    public record EntityState(UUID id,String identifier,Position position,double health,double maxHealth,boolean alive) {}
    public record ExplosionResult(int affectedBlocks,int damagedPlayers,int damagedEntities) {}

    public interface WorldAccess {
        boolean isChunkLoaded(int x,int z);
        boolean isInsideBuildHeight(int y);
        boolean isSolid(BlockPosition position);
        BlockState block(BlockPosition position);
        void setBlock(BlockPosition position,BlockState state);
        default boolean canInteract(UUID player,BlockPosition position){return true;}
        default boolean canMove(Position from,Position to){return true;}
        default int explodeBlocks(BlockPosition center,double power,boolean breaksBlocks){return 0;}
        default void broadcastBlock(BlockPosition position,BlockState state){}
        default void broadcastPosition(UUID player,Position position){}
        default void broadcastInventory(UUID player,List<ItemStack> contents){}
        default void broadcastInventory(UUID player,List<ItemStack> contents,int[] netIds){broadcastInventory(player,contents);}
        default void broadcastHeldItem(UUID player,int slot,ItemStack item,int netId){}
        default void entityChanged(EntityState entity){}
        default void entityRemoved(UUID id){}
        default Collection<EntityState> persistedEntities(){return List.of();}
        default void broadcastChat(UUID player,String message){}
    }
    public interface Events {
        default boolean cancel(String event,Map<String,Object> data){return false;}
        default void dispatch(String event,Map<String,Object> data){}
    }
    public static final class PlayerSession {
        private final UUID id;
        private final String xuid,name;
        private Position position;
        private final ItemStack[] inventory=new ItemStack[36];
        private final int[] inventoryNetIds=new int[36];
        private double health=20, maxHealth=20, food=20;
        private double velocityX,velocityY,velocityZ;
        private boolean connected=true, operator, sprinting, sneaking;
        private int selectedHotbarSlot;
        private final Set<String> permissions=new HashSet<>();
        private final Set<String> tags=new HashSet<>();
        private long lastMovementTick;
        private PlayerSession(UUID id,String xuid,String name,Position spawn,boolean operator){
            this.id=id;this.xuid=xuid;this.name=name;this.position=spawn;this.operator=operator;
        }
        public UUID id(){return id;} public String xuid(){return xuid;} public String name(){return name;}
        public Position position(){return position;} public double health(){return health;}
        public EntityActor.Velocity velocity(){return new EntityActor.Velocity(velocityX,velocityY,velocityZ);}
        public double food(){return food;} public boolean connected(){return connected;}
        public boolean operator(){return operator;}
        public boolean sprinting(){return sprinting;} public boolean sneaking(){return sneaking;}
        public int selectedHotbarSlot(){return selectedHotbarSlot;}
        public List<ItemStack> inventory(){return Collections.unmodifiableList(Arrays.asList(inventory.clone()));}
        public int inventoryNetId(int slot){return slot<0||slot>=inventoryNetIds.length?0:inventoryNetIds[slot];}
        public boolean hasPermission(String permission){return operator||permissions.contains("*")||permissions.contains(permission);}
        public void grantPermission(String permission){permissions.add(Objects.requireNonNull(permission));}
        public void revokePermission(String permission){permissions.remove(permission);}
        public Set<String> tags(){return Collections.unmodifiableSet(new HashSet<>(tags));}
        public boolean addTag(String tag){return tag!=null&&!tag.isBlank()&&tags.add(tag);}
        public boolean removeTag(String tag){return tags.remove(tag);}
    }
    private final Map<UUID,PlayerSession> players=new ConcurrentHashMap<>();
    private final Map<String,Integer> customItemMaxStackSizes=new ConcurrentHashMap<>();
    private final Map<UUID,EntityState> entities=new ConcurrentHashMap<>();
    private final WorldAccess world;
    private final Events events;
    private final BiConsumer<String,Map<String,Object>> phpEvents;
    private volatile java.util.function.Consumer<PlayerSession> playerStateSink=player->{};
    private volatile BiConsumer<String,Map<String,Object>> scriptEventSink=(event,data)->{};
    private final BlockState air=new BlockState("minecraft:air",0);
    private long tick;
    private int nextStackNetworkId=1;

    public GameplayRuntime(WorldAccess world,Events events,BiConsumer<String,Map<String,Object>> phpEvents){
        this.world=Objects.requireNonNull(world);this.events=events==null?new Events(){}:events;
        this.phpEvents=phpEvents==null?(e,d)->{}:phpEvents;
        for(EntityState entity:this.world.persistedEntities())if(entity!=null&&entity.alive())entities.put(entity.id(),entity);
    }
    public void setPlayerStateSink(java.util.function.Consumer<PlayerSession> sink){this.playerStateSink=sink==null?player->{}:sink;}
    public void setScriptEventSink(BiConsumer<String,Map<String,Object>> sink){this.scriptEventSink=sink==null?(event,data)->{}:sink;}
    public void syncPlayerState(UUID id){PlayerSession p=players.get(id);if(p!=null)playerStateSink.accept(p);}
    public synchronized boolean applyPlayerImpulse(UUID id,double x,double y,double z){
        PlayerSession player=players.get(id);if(player==null||!player.connected||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||Math.abs(x)>100||Math.abs(y)>100||Math.abs(z)>100)return false;
        double vx=player.velocityX+x,vy=player.velocityY+y,vz=player.velocityZ+z;if(Math.abs(vx)>100||Math.abs(vy)>100||Math.abs(vz)>100)return false;
        player.velocityX=vx;player.velocityY=vy;player.velocityZ=vz;return true;
    }
    public synchronized boolean clearPlayerVelocity(UUID id){PlayerSession player=players.get(id);if(player==null)return false;player.velocityX=player.velocityY=player.velocityZ=0;return true;}
    public synchronized boolean setHealth(UUID id,double health){PlayerSession p=players.get(id);if(p==null||!Double.isFinite(health))return false;p.health=Math.max(0,Math.min(p.maxHealth,health));playerStateSink.accept(p);return true;}
    public synchronized boolean setFood(UUID id,double food){PlayerSession p=players.get(id);if(p==null||!Double.isFinite(food))return false;p.food=Math.max(0,Math.min(20,food));playerStateSink.accept(p);return true;}

    /** Validates, dispatches cancellable chat hooks, then broadcasts an authenticated player's message. */
    public synchronized boolean chat(UUID id,String message) {
        PlayerSession player=players.get(id);
        if(player==null||!player.connected||message==null||message.isBlank()||message.length()>512)return false;
        String normalized=message.replaceAll("[\\p{Cntrl}&&[^\\t]]","");
        if(normalized.isBlank())return false;
        Map<String,Object> payload=new LinkedHashMap<>();
        payload.put("player",playerPayload(player));payload.put("sender",playerPayload(player));payload.put("message",normalized);
        if(events.cancel("player.chat",payload))return false;
        world.broadcastChat(id,normalized);
        emit("player.chat",payload);
        return true;
    }
    public synchronized PlayerSession join(UUID id,String xuid,String name,Position spawn,boolean operator){
        Objects.requireNonNull(id);if(name==null||name.isBlank())throw new IllegalArgumentException("Player name is required");
        if(players.size()>=1000)throw new IllegalStateException("Player capacity reached");
        if(players.values().stream().anyMatch(p->p.xuid.equals(xuid)&&p.connected))throw new IllegalStateException("XUID already online");
        PlayerSession p=new PlayerSession(id,xuid==null?"":xuid,name,spawn,operator);
        if(events.cancel("player.join",Map.of("player",name)))return null;
        players.put(id,p);syncInventory(p);playerStateSink.accept(p);emit("player.join",Map.of("player",playerPayload(p),"joinMessage",""));return p;
    }
    public synchronized boolean quit(UUID id,String reason){
        PlayerSession p=players.get(id);if(p==null)return false;
        if(events.cancel("player.quit",Map.of("player",p.name,"reason",reason==null?"":reason)))return false;
        players.remove(id);p.connected=false;
        emit("player.quit",Map.of("player",playerPayload(p),"reason",reason==null?"":reason));return true;
    }
    public void registerCustomItem(String identifier,int maxStackSize){
        if(identifier==null||identifier.isBlank()||maxStackSize<1||maxStackSize>64)
            throw new IllegalArgumentException("Invalid custom item stack definition");
        customItemMaxStackSizes.put(identifier,maxStackSize);
    }
    private int maxStackSize(String identifier){return customItemMaxStackSizes.getOrDefault(identifier,64);}
    public PlayerSession player(UUID id){return players.get(id);}
    public PlayerSession player(String name){return players.values().stream().filter(p->p.name.equalsIgnoreCase(name)).findFirst().orElse(null);}
    public List<PlayerSession> onlinePlayers(){return List.copyOf(players.values());}
    public int onlineCount(){return players.size();}

    /** Accepts client movement only after server-side bounds, chunk and collision checks. */
    public synchronized boolean move(UUID id,Position requested){
        PlayerSession p=players.get(id);if(p==null||!p.connected||requested==null)return false;
        Position old=p.position;
        if(Math.abs(requested.x())>30_000_000||Math.abs(requested.z())>30_000_000
                ||requested.y()<-64||requested.y()>320)return false;
        int cx=(int)Math.floor(requested.x())>>4,cz=(int)Math.floor(requested.z())>>4;
        if(!world.isChunkLoaded(cx,cz)||!world.isInsideBuildHeight((int)Math.floor(requested.y())))return false;
        double maxDistanceSquared=1.25*1.25;
        if(old.distanceSquared(requested)>maxDistanceSquared||!world.canMove(old,requested))return false;
        if(events.cancel("player.move",Map.of("player",p.name,"from",old,"to",requested)))return false;
        p.position=requested;p.lastMovementTick=tick;world.broadcastPosition(id,requested);
        emit("player.move",Map.of("player",playerPayload(p),"from",Map.of("x",old.x(),"y",old.y(),"z",old.z()),"to",Map.of("x",requested.x(),"y",requested.y(),"z",requested.z())));
        return true;
    }
    public synchronized boolean teleport(UUID id,Position destination){
        PlayerSession p=players.get(id);if(p==null||destination==null)return false;
        int cx=(int)Math.floor(destination.x())>>4,cz=(int)Math.floor(destination.z())>>4;
        if(!world.isChunkLoaded(cx,cz)||!world.isInsideBuildHeight((int)Math.floor(destination.y())))return false;
        if(events.cancel("player.teleport",Map.of("player",p.name,"to",destination)))return false;
        p.position=destination;world.broadcastPosition(id,destination);
        emit("player.teleport",Map.of("player",playerPayload(p),"to",Map.of("x",destination.x(),"y",destination.y(),"z",destination.z())));return true;
    }

    public synchronized boolean selectHotbar(UUID id,int slot){
        PlayerSession p=players.get(id);if(p==null||slot<0||slot>8)return false;int previous=p.selectedHotbarSlot;if(previous==slot)return true;p.selectedHotbarSlot=slot;world.broadcastHeldItem(id,slot,p.inventory[slot],p.inventoryNetIds[slot]);emit("player.hotbar_select",Map.of("player",playerPayload(p),"previousSlot",previous,"newSlot",slot));return true;
    }
    public synchronized boolean setPlayerFlags(UUID id,Boolean sprinting,Boolean sneaking){
        PlayerSession p=players.get(id);if(p==null)return false;
        if(sprinting!=null)p.sprinting=sprinting;if(sneaking!=null)p.sneaking=sneaking;return true;
    }
    public synchronized boolean setSlot(UUID id,int slot,ItemStack stack){
        PlayerSession p=players.get(id);if(p==null||slot<0||slot>=p.inventory.length||(stack!=null&&stack.count()>maxStackSize(stack.identifier())))return false;
        p.inventory[slot]=stack;syncInventory(p);return true;
    }
    /** Applies a complete client inventory transaction only when every source slot still matches. */
    public synchronized boolean applyInventoryTransaction(UUID id,Map<Integer,ItemStack> expected,Map<Integer,ItemStack> updates){
        PlayerSession p=players.get(id);if(p==null||expected==null||updates==null||updates.isEmpty())return false;
        for(var entry:expected.entrySet()){
            int slot=entry.getKey();if(slot<0||slot>=p.inventory.length||!Objects.equals(p.inventory[slot],entry.getValue()))return false;
        }
        for(var entry:updates.entrySet()){
            int slot=entry.getKey();ItemStack stack=entry.getValue();
            if(slot<0||slot>=p.inventory.length)return false;
            if(stack!=null&&(stack.count()<1||stack.count()>maxStackSize(stack.identifier())))return false;
        }
        updates.forEach((slot,stack)->p.inventory[slot]=stack);
        syncInventory(p);return true;
    }

    /** Replaces the complete player inventory after a validated multi-action Bedrock request. */
    public synchronized boolean replaceInventory(UUID id,List<ItemStack> contents){
        PlayerSession p=players.get(id);if(p==null||contents==null||contents.size()!=p.inventory.length)return false;
        for(ItemStack stack:contents)if(stack!=null&&(stack.count()<1||stack.count()>maxStackSize(stack.identifier())))return false;
        for(int i=0;i<p.inventory.length;i++)p.inventory[i]=contents.get(i);
        syncInventory(p);return true;
    }
    public synchronized boolean addItem(UUID id,ItemStack incoming){
        PlayerSession p=players.get(id);if(p==null||incoming==null)return false;
        ItemStack[] before=p.inventory.clone();
        int maxStack=maxStackSize(incoming.identifier());
        int remaining=incoming.count();
        for(int i=0;i<p.inventory.length&&remaining>0;i++){
            ItemStack current=p.inventory[i];
            if(current!=null&&current.identifier().equals(incoming.identifier())&&current.damage()==incoming.damage()&&current.count()<maxStack){
                int add=Math.min(maxStack-current.count(),remaining);p.inventory[i]=current.withCount(current.count()+add);remaining-=add;
            }
        }
        for(int i=0;i<p.inventory.length&&remaining>0;i++)if(p.inventory[i]==null){
            int add=Math.min(maxStack,remaining);p.inventory[i]=new ItemStack(incoming.identifier(),add,incoming.damage());remaining-=add;
        }
        if(remaining>0)System.arraycopy(before,0,p.inventory,0,before.length);
        syncInventory(p);return remaining==0;
    }
    public synchronized boolean removeItem(UUID id,String identifier,int amount){
        PlayerSession p=players.get(id);if(p==null||identifier==null||amount<1)return false;
        int available=Arrays.stream(p.inventory).filter(Objects::nonNull).filter(s->s.identifier().equals(identifier)).mapToInt(ItemStack::count).sum();
        if(available<amount)return false;
        int left=amount;
        for(int i=0;i<p.inventory.length&&left>0;i++){ItemStack s=p.inventory[i];if(s!=null&&s.identifier().equals(identifier)){
            int take=Math.min(left,s.count());p.inventory[i]=s.withCount(s.count()-take);left-=take;
        }}
        syncInventory(p);return true;
    }
    public synchronized boolean breakBlock(UUID id,BlockPosition pos){
        PlayerSession p=players.get(id);if(p==null||pos==null||!validBlockTarget(p,pos)||!world.isSolid(pos))return false;
        if(events.cancel("block.break",Map.of("player",p.name,"x",pos.x(),"y",pos.y(),"z",pos.z())))return false;
        world.setBlock(pos,air);world.broadcastBlock(pos,air);emit("block.break",Map.of("player",playerPayload(p),"block",Map.of("x",pos.x(),"y",pos.y(),"z",pos.z())));return true;
    }
    public synchronized boolean placeBlock(UUID id,BlockPosition pos,BlockState state,String requiredItem){
        PlayerSession p=players.get(id);if(p==null||pos==null||state==null||state.identifier().equals("minecraft:air")
                ||!validBlockTarget(p,pos)||world.isSolid(pos))return false;
        if(requiredItem!=null&&!removeItem(id,requiredItem,1))return false;
        if(events.cancel("block.place",Map.of("player",p.name,"x",pos.x(),"y",pos.y(),"z",pos.z(),"block",state.identifier()))){
            if(requiredItem!=null)addItem(id,new ItemStack(requiredItem,1,0));return false;
        }
        world.setBlock(pos,state);world.broadcastBlock(pos,state);
        emit("block.place",Map.of("player",playerPayload(p),"block",Map.of("x",pos.x(),"y",pos.y(),"z",pos.z(),"type",state.identifier())));return true;
    }
    private boolean validBlockTarget(PlayerSession p,BlockPosition pos){
        if(!world.isInsideBuildHeight(pos.y())||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!world.canInteract(p.id,pos))return false;
        double dx=pos.x()+0.5-p.position.x(),dy=pos.y()+0.5-p.position.y(),dz=pos.z()+0.5-p.position.z();
        return dx*dx+dy*dy+dz*dz<=36;
    }

    public synchronized boolean spawnEntity(String identifier,UUID id,Position pos,double maxHealth){
        if(identifier==null||identifier.isBlank()||id==null||pos==null||maxHealth<=0||entities.containsKey(id))return false;
        EntityState entity=new EntityState(id,identifier,pos,maxHealth,maxHealth,true);entities.put(id,entity);world.entityChanged(entity);
        emit("entity.spawn",Map.of("id",id.toString(),"type",identifier));return true;
    }
    public synchronized boolean damagePlayer(UUID id,double amount,UUID attacker){return damagePlayer(id,amount,attacker,"entity_attack");}
    public synchronized boolean damagePlayer(UUID id,double amount,UUID attacker,String cause){
        PlayerSession player=players.get(id);if(player==null||!player.connected||!Double.isFinite(amount)||amount<=0||player.health<=0)return false;
        Map<String,Object> event=new LinkedHashMap<>();event.put("entity",playerPayload(player));event.put("damage",amount);
        event.put("attacker",attacker==null?"":attacker.toString());event.put("cause",cause==null?"custom":cause);
        if(events.cancel("entity.damage",event))return false;
        player.health=Math.max(0,player.health-amount);playerStateSink.accept(player);emit("entity.damage",event);
        if(player.health==0)emit("player.death",Map.of("player",playerPayload(player)));
        return true;
    }
    public synchronized boolean damageEntity(UUID target,double amount,UUID attacker){return damageEntity(target,amount,attacker,"custom");}
    public synchronized boolean damageEntity(UUID target,double amount,UUID attacker,String cause){
        EntityState e=entities.get(target);if(e==null||!e.alive()||!Double.isFinite(amount)||amount<=0)return false;
        Map<String,Object> event=new LinkedHashMap<>();event.put("entity",Map.of("id",e.id().toString(),"type",e.identifier(),"health",e.health()));event.put("damage",amount);event.put("attacker",attacker==null?"":attacker.toString());event.put("cause",cause==null?"custom":cause);
        if(events.cancel("entity.damage",event))return false;
        double hp=Math.max(0,e.health()-amount);EntityState updated=new EntityState(e.id(),e.identifier(),e.position(),hp,e.maxHealth(),hp>0);
        entities.put(target,updated);world.entityChanged(updated);emit("entity.damage",event);
        if(hp==0){emit("entity.death",Map.of("entity",target.toString(),"type",e.identifier()));entities.remove(target);world.entityRemoved(target);}
        return true;
    }
    public synchronized ExplosionResult explode(Position center,double power,boolean breaksBlocks,UUID source){
        if(center==null||!Double.isFinite(power)||power<=0||power>32)throw new IllegalArgumentException("Explosion power must be in (0,32]");
        Map<String,Object> event=new LinkedHashMap<>();event.put("x",center.x());event.put("y",center.y());event.put("z",center.z());event.put("power",power);event.put("source",source==null?"":source.toString());event.put("breaksBlocks",breaksBlocks);
        if(events.cancel("block.explode",event))return new ExplosionResult(0,0,0);
        int affected=world.explodeBlocks(new BlockPosition((int)Math.floor(center.x()),(int)Math.floor(center.y()),(int)Math.floor(center.z())),power,breaksBlocks);
        double radius=power*2.0;int damagedPlayers=0,damagedEntities=0;
        for(PlayerSession player:new ArrayList<>(players.values())){
            if(!player.connected||player.health<=0)continue;
            double dx=player.position.x()-center.x(),dy=player.position.y()-center.y(),dz=player.position.z()-center.z(),distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(distance>radius)continue;double impact=1.0-distance/radius;double damage=((impact*impact+impact)/2.0)*7.0*radius+1.0;
            if(damagePlayer(player.id,damage,source,"explosion")){damagedPlayers++;double magnitude=Math.sqrt(dx*dx+dy*dy+dz*dz);if(magnitude<0.0001){dx=0;dy=1;dz=0;magnitude=1;}double strength=impact*1.5;applyPlayerImpulse(player.id,dx/magnitude*strength,dy/magnitude*strength+0.25,dz/magnitude*strength);}
        }
        for(EntityState entity:new ArrayList<>(entities.values())){
            if(!entity.alive())continue;double dx=entity.position().x()-center.x(),dy=entity.position().y()-center.y(),dz=entity.position().z()-center.z(),distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(distance>radius)continue;double impact=1.0-distance/radius;double damage=((impact*impact+impact)/2.0)*7.0*radius+1.0;
            if(damageEntity(entity.id(),damage,source,"explosion")){damagedEntities++;double magnitude=Math.sqrt(dx*dx+dy*dy+dz*dz);if(magnitude<0.0001){dx=0;dy=1;dz=0;magnitude=1;}double strength=impact*1.5;EntityState current=entities.get(entity.id());if(current!=null&&current.alive()){Position pushed=new Position(current.position().x()+dx/magnitude*strength,current.position().y()+dy/magnitude*strength+0.25,current.position().z()+dz/magnitude*strength,current.position().yaw(),current.position().pitch());EntityState moved=new EntityState(current.id(),current.identifier(),pushed,current.health(),current.maxHealth(),true);entities.put(moved.id(),moved);world.entityChanged(moved);}}
        }
        emit("block.explode",event);return new ExplosionResult(affected,damagedPlayers,damagedEntities);
    }
    public EntityState entity(UUID id){return entities.get(id);}
    public Collection<EntityState> entities(){return List.copyOf(entities.values());}

    public synchronized void tick(){
        tick++;
        for(PlayerSession player:players.values()){
            if(!player.connected||(player.velocityX==0&&player.velocityY==0&&player.velocityZ==0))continue;
            Position from=player.position,to=new Position(from.x()+player.velocityX,from.y()+player.velocityY,from.z()+player.velocityZ,from.yaw(),from.pitch());
            if(world.canMove(from,to)){player.position=to;world.broadcastPosition(player.id,to);}
            else player.velocityX=player.velocityY=player.velocityZ=0;
            player.velocityX*=0.91;player.velocityY*=0.98;player.velocityZ*=0.91;
            if(Math.abs(player.velocityX)<0.001)player.velocityX=0;if(Math.abs(player.velocityY)<0.001)player.velocityY=0;if(Math.abs(player.velocityZ)<0.001)player.velocityZ=0;
        }
    }
    public long currentTick(){return tick;}
    public void dispatchPluginEvent(String event,Map<String,Object> data){phpEvents.accept(event,Map.copyOf(data));}
    private Map<String,Object> playerPayload(PlayerSession p){
        return Map.of("name",p.name,"xuid",p.xuid,"uuid",p.id.toString(),"op",p.operator,"world","world",
                "health",p.health,"x",p.position.x(),"y",p.position.y(),"z",p.position.z());
    }
    private void syncInventory(PlayerSession p){for(int i=0;i<p.inventory.length;i++)p.inventoryNetIds[i]=p.inventory[i]==null?0:nextStackNetworkId++;world.broadcastInventory(p.id,p.inventory(),p.inventoryNetIds.clone());world.broadcastHeldItem(p.id,p.selectedHotbarSlot,p.inventory[p.selectedHotbarSlot],p.inventoryNetIds[p.selectedHotbarSlot]);}
    public synchronized void syncInventory(UUID playerId){PlayerSession p=players.get(playerId);if(p!=null)syncInventory(p);}
    private void emit(String event,Map<String,Object> data){Map<String,Object> immutable=Map.copyOf(data);events.dispatch(event,data);phpEvents.accept(event,immutable);scriptEventSink.accept(event,immutable);}
}
