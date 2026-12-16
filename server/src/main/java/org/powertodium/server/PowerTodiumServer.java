package org.powertodium.server;

import org.powertodium.data.BedrockExtractorUpdater;
import org.powertodium.data.BedrockDataAccess;
import org.powertodium.data.BedrockRuntimeRegistries;
import org.powertodium.data.GameDataLoader;
import org.powertodium.data.GameDataSet;
import org.powertodium.protocol.BedrockProtocolProfile;
import org.powertodium.server.entity.EntityBehaviorPackLoader;
import org.powertodium.server.net.NetherNetTransport;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.logging.Logger;

public final class PowerTodiumServer {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX");
    private PowerTodiumServer() {}
    public static void main(String[] args) throws Exception {
        Path data=Path.of("gamedata"), identity=Path.of("identity","nethernet-operator.pem");
        Path behaviorPacks=null;
        String release=null,name="PowerTodiumX"; int port=19132,maxPlayers=20; boolean update=false;
        for(int i=0;i<args.length;i++) {
            String a=args[i];
            if(a.equals("--update-data")) { update=true; if(i+1<args.length&&!args[i+1].startsWith("--")) release=args[++i]; }
            else if(a.startsWith("--data-dir=")) data=Path.of(a.substring(11));
            else if(a.startsWith("--behavior-packs=")) behaviorPacks=Path.of(a.substring(17));
            else if(a.startsWith("--identity=")) identity=Path.of(a.substring(11));
            else if(a.startsWith("--name=")) name=a.substring(7);
            else if(a.startsWith("--port=")) port=Integer.parseInt(a.substring(7));
            else if(a.startsWith("--max-players=")) maxPlayers=Integer.parseInt(a.substring(14));
            else throw new IllegalArgumentException("Unknown argument: "+a);
        }
        if(port<1||port>65535||maxPlayers<1) throw new IllegalArgumentException("Invalid port/max players");
        LOG.info("PowerTodiumX target: Bedrock "+BedrockProtocolProfile.GAME_VERSION+" / "+BedrockProtocolProfile.PROTOCOL_VERSION);
        if(update) {
            GameDataSet installed=new BedrockExtractorUpdater().update(release==null?"latest":release,data);
            LOG.info("Installed BedrockExtractor "+installed.releaseTag()+" (BDS "+installed.bdsVersion()+")");
        }
        if(!data.toFile().isDirectory()) throw new IllegalStateException("No game data. Run --update-data 1.26.70 first.");
        GameDataSet gameData=new GameDataLoader().load(data);
        if(!BedrockProtocolProfile.supports(gameData.protocolVersion()))
            throw new IllegalStateException("Extractor protocol "+gameData.protocolVersion()+" does not match "+BedrockProtocolProfile.PROTOCOL_VERSION);
        BedrockDataAccess extractedData = new BedrockDataAccess(gameData);
        BedrockRuntimeRegistries registries = BedrockRuntimeRegistries.load(extractedData);
        LOG.info("Loaded verified BedrockExtractor registries: "+registries.names());
        LOG.info("Vanilla registry entries: block states="+registries.blockCount()
                +", items="+registries.entryCount("itemPalette")+", biomes="+registries.entryCount("biomes")
                +", recipes="+registries.entryCount("recipes")+", creative items="+registries.entryCount("creativeItems"));
        LOG.info("Block definitions loaded: "+!registries.blockDefinitions().isEmpty()
                +"; biome definitions loaded: "+!registries.biomeDefinitions().isEmpty()
                +"; entity identifiers loaded: "+!registries.entityIdentifiers().isEmpty()
                +"; item components loaded: "+!registries.itemComponents().isEmpty());
        if (behaviorPacks != null) {
            EntityBehaviorPackLoader.LoadResult loaded = new EntityBehaviorPackLoader().load(behaviorPacks);
            LOG.info("Loaded behavior-pack entity registry: entities="+loaded.entityFiles()
                    +", spawn rule files="+loaded.spawnRuleFiles()
                    +", identifiers="+loaded.registry().identifiers().size());
            loaded.warnings().forEach(warning -> LOG.warning("Behavior pack: "+warning));
        }
        try(NetherNetTransport transport=new NetherNetTransport()) {
            transport.bind(new InetSocketAddress("0.0.0.0",port),name,maxPlayers,identity);
            transport.awaitClose();
        }
    }
}
