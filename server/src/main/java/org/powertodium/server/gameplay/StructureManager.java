package org.powertodium.server.gameplay;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Persistent block-volume structures with validated placement transforms. */
public final class StructureManager {
    private static final int MAGIC=0x50545331,MAX_VOLUME=65536;
    public record Structure(String id,int width,int height,int depth,List<GameplayRuntime.BlockState> blocks){
        public Structure{blocks=List.copyOf(blocks);if(width<1||height<1||depth<1||(long)width*height*depth!=blocks.size())throw new IllegalArgumentException("Invalid structure dimensions");}
    }
    private final Path root;
    private final Map<String,Structure> cache=new java.util.concurrent.ConcurrentHashMap<>();
    public StructureManager(Path root)throws IOException{this.root=root.toAbsolutePath().normalize();Files.createDirectories(this.root);}
    public synchronized boolean createFromWorld(String id,GameplayWorld world,GameplayRuntime.BlockPosition from,GameplayRuntime.BlockPosition to)throws IOException{
        Path file=path(id);int minX=Math.min(from.x(),to.x()),minY=Math.min(from.y(),to.y()),minZ=Math.min(from.z(),to.z());
        int w=Math.abs(to.x()-from.x())+1,h=Math.abs(to.y()-from.y())+1,d=Math.abs(to.z()-from.z())+1;long volume=(long)w*h*d;
        if(volume<1||volume>MAX_VOLUME||minY<-64||minY+h-1>320)return false;
        List<GameplayRuntime.BlockState> blocks=new ArrayList<>((int)volume);
        for(int y=minY;y<minY+h;y++)for(int z=minZ;z<minZ+d;z++)for(int x=minX;x<minX+w;x++){
            if(!world.isChunkLoaded(Math.floorDiv(x,16),Math.floorDiv(z,16)))return false;
            blocks.add(world.block(new GameplayRuntime.BlockPosition(x,y,z)));
        }
        Structure structure=new Structure(id,w,h,d,blocks);write(file,structure);cache.put(id,structure);return true;
    }
    public synchronized boolean place(String id,GameplayWorld world,GameplayRuntime.BlockPosition target,String rotation,String mirror){
        Structure s=get(id);if(s==null||target==null)return false;
        int turns=switch(rotation==null?"0":rotation.toLowerCase(Locale.ROOT)){case "0","none","rotate0"->0;case "90","clockwise_90","rotate90"->1;case "180","rotate180"->2;case "270","counterclockwise_90","rotate270"->3;default->-1;};
        String flip=mirror==null?"none":mirror.toLowerCase(Locale.ROOT);if(turns<0||!Set.of("none","x","z").contains(flip))return false;
        for(int y=0;y<s.height();y++)for(int z=0;z<s.depth();z++)for(int x=0;x<s.width();x++){
            int[] transformed=transform(x,z,s.width(),s.depth(),turns,flip);int wx=target.x()+transformed[0],wy=target.y()+y,wz=target.z()+transformed[1];
            if(!world.isInsideBuildHeight(wy)||!world.isChunkLoaded(Math.floorDiv(wx,16),Math.floorDiv(wz,16)))return false;
        }
        int index=0;for(int y=0;y<s.height();y++)for(int z=0;z<s.depth();z++)for(int x=0;x<s.width();x++){
            GameplayRuntime.BlockState block=s.blocks().get(index++);int[] transformed=transform(x,z,s.width(),s.depth(),turns,flip);
            GameplayRuntime.BlockPosition pos=new GameplayRuntime.BlockPosition(target.x()+transformed[0],target.y()+y,target.z()+transformed[1]);
            world.setBlock(pos,block);world.broadcastBlock(pos,block);
        }
        return true;
    }
    private static int[] transform(int x,int z,int width,int depth,int turns,String mirror){
        int mx=mirror.equals("x")?width-1-x:x,mz=mirror.equals("z")?depth-1-z:z;
        return switch(turns){case 0->new int[]{mx,mz};case 1->new int[]{depth-1-mz,mx};case 2->new int[]{width-1-mx,depth-1-mz};default->new int[]{mz,width-1-mx};};
    }
    public Structure get(String id){Structure value=cache.get(id);if(value!=null)return value;try{value=read(path(id));if(value!=null)cache.put(id,value);return value;}catch(IOException invalid){return null;}}
    public synchronized boolean delete(String id)throws IOException{return cache.remove(id)!=null|Files.deleteIfExists(path(id));}
    public Set<String> ids(){Set<String> ids=new TreeSet<>(cache.keySet());try(var paths=Files.walk(root)){for(Path file:paths.filter(p->p.toString().endsWith(".ptstruct")).toList()){String relative=root.relativize(file).toString().replace(File.separatorChar,'/');ids.add(relative.substring(0,relative.length()-9).replace('/',':'));}}catch(IOException ignored){}return Set.copyOf(ids);}
    private Path path(String id){if(id==null||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("Structure identifier must be namespaced");String[] p=id.split(":",2);Path file=root.resolve(p[0]).resolve(p[1]+".ptstruct").normalize();if(!file.startsWith(root))throw new IllegalArgumentException("Invalid structure path");return file;}
    private static void write(Path file,Structure s)throws IOException{Files.createDirectories(file.getParent());Path temp=file.resolveSibling(file.getFileName()+".tmp");try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){out.writeInt(MAGIC);out.writeUTF(s.id());out.writeInt(s.width());out.writeInt(s.height());out.writeInt(s.depth());for(var block:s.blocks()){out.writeUTF(block.identifier());out.writeInt(block.runtimeId());}}try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException ignored){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}}
    private static Structure read(Path file)throws IOException{if(!Files.isRegularFile(file))return null;try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){if(in.readInt()!=MAGIC)throw new IOException("Invalid structure file");String id=in.readUTF();int w=in.readInt(),h=in.readInt(),d=in.readInt();long volume=(long)w*h*d;if(w<1||h<1||d<1||volume>MAX_VOLUME)throw new IOException("Invalid structure volume");List<GameplayRuntime.BlockState> blocks=new ArrayList<>((int)volume);for(int i=0;i<volume;i++)blocks.add(new GameplayRuntime.BlockState(in.readUTF(),in.readInt()));if(in.read()!=-1)throw new IOException("Trailing structure data");return new Structure(id,w,h,d,blocks);}}
}
