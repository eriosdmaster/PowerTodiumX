package org.powertodium.server.behavior;
import com.fasterxml.jackson.databind.JsonNode;import com.fasterxml.jackson.databind.ObjectMapper;import java.io.IOException;import java.nio.file.*;import java.util.*;import java.util.random.RandomGenerator;import java.util.stream.Stream;
/** Weighted Bedrock loot-table pool evaluator with bounded rolls and set_count. */
public final class LootTableRegistry{
 private static final ObjectMapper JSON=new ObjectMapper();private final Map<String,JsonNode> tables=new LinkedHashMap<>();
 public void load(Path pack)throws IOException{Path root=pack.resolve("loot_tables");if(!Files.isDirectory(root))return;try(Stream<Path>s=Files.walk(root,12)){for(Path f:s.filter(Files::isRegularFile).filter(p->p.toString().endsWith(".json")).sorted().toList()){JsonNode n=JSON.readTree(f.toFile());if(!n.path("pools").isArray())throw new IOException("Loot table missing pools: "+f);String id=pack.getFileName().toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]","_")+":"+root.relativize(f).toString().replace('\\','/').replaceAll("\\.json$","");tables.put(id,n);}}}
 public boolean contains(String id){return tables.containsKey(id);}
 public String resolveReference(String reference){
  if(reference==null||reference.isBlank())return null;
  String normalized=reference.replace((char)92,'/').replaceAll("^/+","").replaceAll("\\.json$","");
  if(normalized.startsWith("loot_tables/"))normalized=normalized.substring("loot_tables/".length());
  if(tables.containsKey(normalized))return normalized;
  if(!normalized.contains(":")){
   String suffix=":"+normalized;
   return tables.keySet().stream().filter(key->key.endsWith(suffix)).findFirst().orElse(null);
  }
  return null;
 }
 public List<ItemDrop> rollReference(String reference,RandomGenerator random){
  String id=resolveReference(reference);
  return id==null?List.of():roll(id,random);
 }
 public Set<String> identifiers(){return Set.copyOf(tables.keySet());}
 public List<ItemDrop> roll(String id,RandomGenerator random){JsonNode table=tables.get(id);if(table==null)throw new IllegalArgumentException("Unknown loot table: "+id);List<ItemDrop> out=new ArrayList<>();for(JsonNode pool:table.path("pools")){int rolls=number(pool.path("rolls"),1,random)+number(pool.path("bonus_rolls"),0,random);rolls=Math.max(0,Math.min(128,rolls));for(int i=0;i<rolls;i++){JsonNode e=choose(pool.path("entries"),random);if(e==null||!e.path("type").asText("item").equals("item"))continue;String item=e.path("name").asText("");if(item.isBlank())continue;int count=1;for(JsonNode fn:e.path("functions"))if(fn.path("function").asText().equals("set_count"))count=number(fn.path("count"),count,random);out.add(new ItemDrop(item,Math.max(1,Math.min(64,count))));}}return List.copyOf(out);}
 private static JsonNode choose(JsonNode es,RandomGenerator r){if(!es.isArray())return null;int total=0;for(JsonNode e:es)total+=Math.max(0,e.path("weight").asInt(1));if(total<=0)return null;int n=r.nextInt(total);for(JsonNode e:es){n-=Math.max(0,e.path("weight").asInt(1));if(n<0)return e;}return null;}
 private static int number(JsonNode n,int fallback,RandomGenerator r){if(n.isIntegralNumber())return n.asInt();if(n.isObject()){int min=n.path("min").asInt(fallback),max=n.path("max").asInt(min);if(max<min)max=min;return min==max?min:r.nextInt(min,max+1);}return fallback;}
 public record ItemDrop(String identifier,int count){}
}
