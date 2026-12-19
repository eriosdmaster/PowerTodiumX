package org.powertodium.server.gameplay;

import java.io.*;
import java.nio.file.*;
import java.util.Locale;

/** Persistent world weather state with tick-based expiry. */
public final class WeatherRuntime {
    public record State(String type,int remainingTicks){}
    private static final int MAGIC=0x50545731;
    private final Path file;
    private State state=new State("clear",0);
    public WeatherRuntime(Path file)throws IOException{this.file=file.toAbsolutePath().normalize();load();}
    public synchronized State state(){return state;}
    public synchronized String weather(){return state.type();}
    public synchronized boolean setWeather(String type,int durationTicks)throws IOException{
        String normalized=type==null?"":type.toLowerCase(Locale.ROOT);
        if(!normalized.equals("clear")&&!normalized.equals("rain")&&!normalized.equals("thunder"))return false;
        if(durationTicks<0||durationTicks>72000)return false;
        state=new State(normalized,normalized.equals("clear")?0:durationTicks);save();return true;
    }
    public synchronized boolean tick()throws IOException{
        if(state.remainingTicks()<=0)return false;
        int remaining=state.remainingTicks()-1;
        state=new State(remaining==0?"clear":state.type(),remaining);if(remaining==0||remaining%20==0)save();return remaining==0;
    }
    private void load()throws IOException{
        if(!Files.isRegularFile(file))return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            if(in.readInt()!=MAGIC)throw new IOException("Invalid weather state file");
            String type=in.readUTF();int remaining=in.readInt();
            if((!type.equals("clear")&&!type.equals("rain")&&!type.equals("thunder"))||remaining<0||remaining>72000)throw new IOException("Invalid weather state");
            state=new State(type,remaining);if(in.read()!=-1)throw new IOException("Trailing weather state data");
        }
    }
    private void save()throws IOException{
        Files.createDirectories(file.getParent());Path temp=file.resolveSibling(file.getFileName()+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){out.writeInt(MAGIC);out.writeUTF(state.type());out.writeInt(state.remainingTicks());}
        try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException ignored){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
    }
}
