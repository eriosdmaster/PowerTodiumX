package org.powertodium.server.net;

import com.fasterxml.jackson.databind.JsonNode;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.ReferenceCounted;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.math.vector.Vector3i;
import org.cloudburstmc.protocol.bedrock.data.*;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.definitions.SimpleItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemVersion;
import org.cloudburstmc.protocol.bedrock.data.payload.ServerTelemetryData;
import org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType;
import org.cloudburstmc.protocol.bedrock.data.payload.creative.*;
import org.cloudburstmc.protocol.bedrock.data.payload.editor.ServerEditorConnectionPolicy;
import org.cloudburstmc.protocol.bedrock.data.payload.experiment.Experiments;
import org.cloudburstmc.protocol.bedrock.data.payload.pack.PackIdVersion;
import org.cloudburstmc.protocol.bedrock.data.payload.pack.PackInfoData;
import org.powertodium.server.resourcepack.ResourcePackManager;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.cloudburstmc.protocol.common.util.OptionalBoolean;
import org.powertodium.data.BedrockRuntimeRegistries;
import org.powertodium.api.CustomItemDefinition;
import org.powertodium.api.CustomBlockDefinition;
import org.powertodium.api.CustomItemRegistry;
import org.powertodium.api.CustomBlockRegistry;
import java.util.ArrayList;
import org.powertodium.protocol.BedrockCodecPacketEncoder;
import org.powertodium.server.gameplay.GameplayWorld;
import org.powertodium.server.gameplay.GameplayRuntime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Resource-pack negotiation, StartGame registries and starter-world chunk streaming. */
public final class BedrockWorldBootstrap {
    private final BedrockRuntimeRegistries registries;
    private final BedrockFlatChunkGenerator chunks;
    private final GameplayWorld world;
    private final Map<String,ItemDefinition> cachedItemDefinitions;
    private final org.cloudburstmc.nbt.NbtList<NbtMap> blockPalette;
    private final ResourcePackManager resourcePacks;

    public BedrockWorldBootstrap(BedrockRuntimeRegistries registries,GameplayWorld world)throws Exception{
        this(registries,world,new CustomItemRegistry(),new CustomBlockRegistry(),null);
    }
    public BedrockWorldBootstrap(BedrockRuntimeRegistries registries,GameplayWorld world,
                                 CustomItemRegistry customItems,CustomBlockRegistry customBlocks)throws Exception{
        this(registries,world,customItems,customBlocks,null);
    }
    public BedrockWorldBootstrap(BedrockRuntimeRegistries registries,GameplayWorld world,
                                 CustomItemRegistry customItems,CustomBlockRegistry customBlocks,
                                 ResourcePackManager resourcePacks)throws Exception{
        this.registries=registries;this.world=world;this.resourcePacks=resourcePacks;this.cachedItemDefinitions=buildItemDefinitions(customItems);
        if(registries.biomeDefinitions().isEmpty())throw new IllegalStateException("BedrockExtractor biome_definitions.nbt is required for StartGame");
        if(registries.entityIdentifiers().isEmpty())throw new IllegalStateException("BedrockExtractor entity_identifiers.nbt is required for StartGame");
        List<NbtMap> palette=new ArrayList<>(registries.blockPalette());
        int blockVersion=palette.isEmpty()?0:palette.get(0).getInt("version");
        for(CustomBlockDefinition definition:customBlocks.all()){
            palette.add(CustomBlockNbt.createState(definition,blockVersion));
        }
        this.blockPalette=new org.cloudburstmc.nbt.NbtList<>(NbtType.COMPOUND,palette);
        this.chunks=new BedrockFlatChunkGenerator(registries,customBlocks.all());
    }

    public void sendResourcePacksInfo(ChannelHandlerContext ctx)throws Exception{
        ResourcePacksInfoPacket packet=new ResourcePacksInfoPacket();
        List<ResourcePackManager.Pack> resources=resourcePacks==null?List.of():resourcePacks.resourcePacks();
        List<ResourcePackManager.Pack> behaviors=resourcePacks==null?List.of():resourcePacks.behaviorPacks();
        packet.setResourcePackRequired(resourcePacks!=null&&resourcePacks.required());
        packet.setHasAddonPacks(!behaviors.isEmpty());
        packet.setHasScripts(java.util.stream.Stream.concat(resources.stream(),behaviors.stream()).anyMatch(ResourcePackManager.Pack::scripts));
        packet.setForceDisableVibrantVisuals(false);
        PackIdVersion template=new PackIdVersion();
        template.setPackUUID(new UUID(0,0));template.setPackVersion("1.0.0");
        packet.setWorldTemplateIdAndVersion(template);
        for(ResourcePackManager.Pack pack:java.util.stream.Stream.concat(behaviors.stream(),resources.stream()).toList()){
            PackInfoData info=new PackInfoData();
            PackIdVersion idVersion=new PackIdVersion();
            idVersion.setPackUUID(pack.id());idVersion.setPackVersion(pack.version());
            info.setPackIdVersion(idVersion);info.setPackSize(pack.size());
            info.setContentKey(pack.contentKey());info.setSubpackName(pack.subPackName());info.setContentIdentity("");
            info.setHasScripts(pack.scripts());info.setAddonPack(pack.addonPack());
            info.setRayTracingCapable(pack.raytracing());info.setCdnUrl(pack.cdnUrl());
            packet.getResourcePacks().add(info);
        }
        send(ctx,packet);
    }
    public void sendResourcePackStack(ChannelHandlerContext ctx)throws Exception{
        ResourcePackStackPacket packet=new ResourcePackStackPacket();
        packet.setTexturePackRequired(resourcePacks!=null&&resourcePacks.required());packet.setBaseGameVersion("*");
        packet.setExperiments(new Experiments());
        if(resourcePacks!=null){
            for(ResourcePackManager.Pack pack:resourcePacks.behaviorPacks())
                packet.getAddonList().add(new org.cloudburstmc.protocol.bedrock.data.payload.pack.PackInstanceId(pack.id().toString(),pack.version(),pack.subPackName()));
            for(ResourcePackManager.Pack pack:resourcePacks.resourcePacks())
                packet.getTexturePackList().add(new org.cloudburstmc.protocol.bedrock.data.payload.pack.PackInstanceId(pack.id().toString(),pack.version(),pack.subPackName()));
        }
        send(ctx,packet);
    }
    public void sendStartGame(ChannelHandlerContext ctx)throws Exception{
        send(ctx,createStartGame());
        send(ctx,createItemRegistry());
        CompressedBiomeDefinitionListPacket biomes=new CompressedBiomeDefinitionListPacket();
        biomes.setDefinitions(registries.biomeDefinitions());send(ctx,biomes);
        AvailableActorIdentifiersPacket actors=new AvailableActorIdentifiersPacket();
        actors.setActorInfoList(registries.entityIdentifiers());send(ctx,actors);
        send(ctx,createCreativeContent());
    }
    public void sendSpawnChunk(ChannelHandlerContext ctx,int chunkX,int chunkZ)throws Exception{
        send(ctx,chunks.create(chunkX,chunkZ,world));
    }
    public void sendChunkRadiusUpdated(ChannelHandlerContext ctx,int radius)throws Exception{
        ChunkRadiusUpdatedPacket packet=new ChunkRadiusUpdatedPacket();
        packet.setChunkRadius(radius);send(ctx,packet);
    }

    private StartGamePacket createStartGame(){
        StartGamePacket packet=new StartGamePacket();
        packet.setEntityID(1);packet.setRuntimeID(1);packet.setGameType(GameType.SURVIVAL);
        packet.setPosition(Vector3f.from(0.5f,64f,0.5f));packet.setRotation(Vector2f.from(0f,0f));
        packet.setLevelID("");packet.setLevelName("PowerTodiumX");packet.setTemplateContentIdentity("");
        packet.setTrial(false);
        packet.setMovementSettings(new SyncedPlayerMovementSettings(ServerAuthMovementMode.SERVER_AUTHORITATIVE_V3,0,true));
        packet.setLevelCurrentTime(0);packet.setEnchantmentSeed(0);packet.setMultiplayerCorrelationId("");
        packet.setEnableItemStackNetManager(true);packet.setServerVersion("PowerTodiumX");
        packet.setPlayerPropertyData(NbtMap.EMPTY);packet.setServerBlockTypeRegistryChecksum(0);
        packet.setWorldTemplateID(new UUID(0,0));packet.setServerEnabledClientSideGeneration(false);
        packet.setBlockNetworkIdsAreHashes(true);packet.setTickDeathSystemsEnabled(false);
        packet.setServerTelemetryData(new ServerTelemetryData());packet.setBlockPalette(blockPalette);
        List<NbtMap> properties=registries.blockDefinitions().getList("properties",NbtType.COMPOUND);
        if(properties!=null)for(NbtMap property:properties)
            packet.getBlockProperties().add(new ServerBlockProperty(property.getString("name"),property.getCompound("properties")));

        LevelSettings settings=packet.getSettings();
        settings.setSeed(0);
        SpawnSettings spawn=new SpawnSettings();
        spawn.setType(SpawnBiomeType.DEFAULT);spawn.setUserDefinedBiomeName("");spawn.setDimension(DimensionType.from(0));
        settings.setSpawnSettings(spawn);settings.setGeneratorType(GeneratorType.OVERWORLD);
        settings.setGameType(GameType.SURVIVAL);settings.setHardcore(false);settings.setGameDifficulty(Difficulty.NORMAL);
        settings.setDefaultSpawnBlockPosition(Vector3i.from(0,63,0));
        settings.setAchievementsDisabled(true);settings.setEditorWorldType(EditorWorldType.NON_EDITOR);
        settings.setCreatedInEditor(false);settings.setExportedFromEditor(false);settings.setDayCycleStopTime(0);
        settings.setEducationEditionOffer(EducationEditionOffer.NONE);settings.setEducationFeaturesEnabled(false);
        settings.setEducationProductID("");settings.setRainLevel(0);settings.setLightningLevel(0);
        settings.setHasConfirmedPlatformLockedContent(false);settings.setMultiplayerGameIntent(true);
        settings.setLanBroadcastIntent(false);settings.setXboxLiveBroadcastSetting(GamePublishSetting.NO_MULTI_PLAY);
        settings.setPlatformBroadcastSetting(GamePublishSetting.NO_MULTI_PLAY);settings.setCommandsEnabled(false);
        settings.setTexturePacksRequired(resourcePacks!=null&&resourcePacks.required());settings.setExperiments(new Experiments());
        settings.setWereAnyExperimentsEverToggled(false);settings.setHasBonusChestEnabled(false);
        settings.setStartWithMapEnabled(false);settings.setPlayerPermissions(PlayerPermissionLevel.MEMBER);
        settings.setServerChunkTickRange(4);settings.setHasLockedBehaviorPack(false);
        settings.setHasLockedResourcePack(false);settings.setFromLockedTemplate(false);
        settings.setUseMsaGamertagsOnly(false);settings.setFromWorldTemplate(false);
        settings.setWorldTemplateOptionLocked(false);settings.setOnlySpawnV1Villagers(false);
        settings.setPersonaDisabled(false);settings.setCustomSkinsDisabled(false);settings.setEmoteChatMuted(false);
        settings.setBaseGameVersion("*");settings.setLimitedWorldWidth(0);settings.setLimitedWorldDepth(0);
        settings.setNetherType(false);settings.setEduSharedUriResource(EduSharedUriResource.EMPTY);
        settings.setOverrideForceExperimentalGameplay(OptionalBoolean.empty());
        settings.setChatRestrictionLevel(ChatRestrictionLevel.NONE);settings.setDisablePlayerInteractions(false);
        settings.setServerEditorConnectionPolicy(ServerEditorConnectionPolicy.VANILLA_ONLY);
        settings.setAllowAnonymousBlockDropsInEditorWorlds(false);settings.setTrustingPlayers(true);
        return packet;
    }

    private Map<String,ItemDefinition> buildItemDefinitions(CustomItemRegistry customItems){
        Map<String,ItemDefinition> definitions=new HashMap<>();
        JsonNode items=registries.get("itemPalette").path("items");
        for(JsonNode item:items){
            String name=item.path("name").asText();if(name.isBlank())continue;
            int runtimeId=item.path("id").asInt();
            int version=Math.max(0,Math.min(ItemVersion.values().length-1,item.path("version").asInt(0)));
            boolean componentBased=item.path("component_based").asBoolean(false);
            Object raw=registries.itemComponents().get(name);
            NbtMap componentData=raw instanceof NbtMap map?map:NbtMap.EMPTY;
            definitions.put(name,new SimpleItemDefinition(name,runtimeId,ItemVersion.from(version),
                    componentBased,componentBased?componentData:null));
        }
        definitions.putIfAbsent("minecraft:air",ItemDefinition.AIR);
        int nextRuntimeId=definitions.values().stream().mapToInt(ItemDefinition::getRuntimeId).max().orElse(0)+1;
        ItemVersion customVersion=ItemVersion.values()[ItemVersion.values().length-1];
        for(CustomItemDefinition custom:customItems.all()){
            NbtMap componentData=CustomItemNbt.componentData(custom);
            definitions.put(custom.identifier(),new SimpleItemDefinition(custom.identifier(),nextRuntimeId++,
                    customVersion,true,componentData));
        }
        return definitions;
    }
    private ItemRegistryPacket createItemRegistry(){
        ItemRegistryPacket packet=new ItemRegistryPacket();
        for(ItemDefinition definition:cachedItemDefinitions.values())
            if(definition.isComponentBased())packet.getItemData().add(definition);
        return packet;
    }
    private CreativeContentPacket createCreativeContent(){
        CreativeContentPacket packet=new CreativeContentPacket();
        Map<String,ItemDefinition> definitions=cachedItemDefinitions;
        JsonNode root=registries.get("creativeItems");
        for(JsonNode group:root.path("groups")){
            CreativeGroupInfoPayload info=new CreativeGroupInfoPayload();
            int category=group.path("creative_category").asInt(CreativeItemCategory.UNDEFINED.ordinal());
            if(category<0||category>=CreativeItemCategory.values().length)category=CreativeItemCategory.UNDEFINED.ordinal();
            info.setCreativeCategory(CreativeItemCategory.from(category));
            info.setName(group.path("name").asText(""));
            String icon=group.path("icon").path("id").asText("minecraft:air");
            info.setGroupIconItem(itemData(definitions.getOrDefault(icon,ItemDefinition.AIR),0));
            packet.getGroups().add(info);
        }
        int netId=1;
        for(JsonNode entry:root.path("items")){
            ItemDefinition definition=definitions.get(entry.path("id").asText(""));
            if(definition==null)continue;
            CreativeItemEntryPayload item=new CreativeItemEntryPayload();
            item.setCreativeNetId(new CreativeItemNetId(netId++));
            item.setItemInstance(itemData(definition,entry.path("damage").asInt(0)));
            item.setGroupIndex(entry.path("group_index").asInt(-1));
            packet.getEntries().add(item);
        }
        java.util.Set<String> vanillaIds=new java.util.HashSet<>();
        for(JsonNode entry:root.path("items"))vanillaIds.add(entry.path("id").asText(""));
        int customNetId=netId;
        for(ItemDefinition definition:definitions.values()){
            if(vanillaIds.contains(definition.getIdentifier())||definition.getIdentifier().equals("minecraft:air"))continue;
            CreativeItemEntryPayload customEntry=new CreativeItemEntryPayload();
            customEntry.setCreativeNetId(new CreativeItemNetId(customNetId++));
            customEntry.setItemInstance(itemData(definition,0));
            customEntry.setGroupIndex(-1);
            packet.getEntries().add(customEntry);
        }
        return packet;
    }
    public ItemData itemDataFor(GameplayRuntime.ItemStack stack){return itemDataFor(stack,0);}
    public ItemData itemDataFor(GameplayRuntime.ItemStack stack,int netId){
        if(stack==null)return ItemData.AIR;
        ItemDefinition definition=cachedItemDefinitions.get(stack.identifier());
        if(definition==null)return ItemData.AIR;
        return ItemData.builder().definition(definition).damage(stack.damage()).count(stack.count()).usingNetId(true).netId(netId).build();
    }
    private static ItemData itemData(ItemDefinition definition,int damage){
        if(definition==null||definition.getRuntimeId()==0)return ItemData.AIR;
        return ItemData.builder().definition(definition).damage(damage).count(1).build();
    }
    private void send(ChannelHandlerContext ctx,BedrockPacket packet)throws Exception{
        try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(packet));}
        finally{if(packet instanceof ReferenceCounted counted)counted.release();}
    }
}
