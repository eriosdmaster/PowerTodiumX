package org.powertodium.server.net;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.nio.NioEventLoopGroup;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChildChannel;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.data.PacketRecipient;
import org.cloudburstmc.protocol.bedrock.data.ObjectiveSortOrder;
import org.cloudburstmc.protocol.bedrock.data.ResourcePackResponse;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ChatPacket;
import org.cloudburstmc.protocol.bedrock.packet.ServerboundRequestOnlineMusicPlaybackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundOnlineMusicPlaybackResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundMusicPlaybackFailurePacket;
import org.cloudburstmc.protocol.bedrock.data.payload.audio.MusicPlaybackFailureEntry;
import org.cloudburstmc.protocol.bedrock.packet.PlayerToggleArmorVisibilityRequestPacket;
import org.cloudburstmc.protocol.bedrock.data.payload.audio.MusicPlaybackState;
import org.cloudburstmc.protocol.bedrock.packet.InventoryContentPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlayerHotbarPacket;
import org.cloudburstmc.protocol.bedrock.packet.ContainerOpenPacket;
import org.cloudburstmc.protocol.bedrock.packet.ContainerClosePacket;
import org.cloudburstmc.protocol.bedrock.packet.VirtualContainerOpenPacket;
import org.cloudburstmc.protocol.bedrock.packet.VirtualContainerClosePacket;
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerType;
import org.cloudburstmc.protocol.bedrock.packet.SetHealthPacket;
import org.cloudburstmc.protocol.bedrock.packet.UpdateAttributesPacket;
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerId;
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerEnumName;
import org.cloudburstmc.protocol.bedrock.data.inventory.FullContainerName;
import org.cloudburstmc.protocol.bedrock.data.payload.attribute.AttributeData;
import org.cloudburstmc.protocol.bedrock.packet.RequestChunkRadiusPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackDataInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkDataPacket;
import org.cloudburstmc.protocol.bedrock.data.PackType;
import org.powertodium.server.resourcepack.ResourcePackManager;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.SetDisplayObjectivePacket;
import org.cloudburstmc.protocol.bedrock.packet.SetScorePacket;
import org.cloudburstmc.protocol.bedrock.data.payload.scoreboard.ChangeFakePlayerScore;
import org.cloudburstmc.protocol.bedrock.data.payload.scoreboard.RemoveScore;
import org.cloudburstmc.protocol.bedrock.packet.RemoveObjectivePacket;
import org.cloudburstmc.protocol.bedrock.packet.UpdateBlockPacket;
import org.cloudburstmc.protocol.bedrock.packet.SpawnParticleEffectPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlaySoundPacket;
import org.cloudburstmc.protocol.bedrock.packet.StopSoundPacket;
import org.cloudburstmc.protocol.bedrock.packet.TextPacket;
import org.cloudburstmc.protocol.bedrock.data.TextPacketType;
import org.cloudburstmc.protocol.bedrock.data.payload.text.MessageOnly;
import org.cloudburstmc.math.vector.Vector3i;
import org.cloudburstmc.nbt.NbtMap;
import org.powertodium.data.BedrockRuntimeRegistries;
import org.powertodium.protocol.BedrockPacketHeader;
import org.powertodium.protocol.BedrockPacketWriter;
import org.powertodium.protocol.BedrockCodecCatalog;
import org.powertodium.protocol.BedrockCodecPacketRouter;
import org.powertodium.protocol.BedrockPacketSnapshot;
import org.powertodium.protocol.BedrockCodecPacketEncoder;
import org.powertodium.protocol.BedrockProtocolProfile;
import org.powertodium.protocol.LoginPacketDecoder;
import org.powertodium.server.auth.BedrockEncryptionSession;
import org.powertodium.server.auth.BedrockLegacyChainAuthenticator;
import org.powertodium.server.gameplay.BedrockGameplayPacketAdapter;
import org.powertodium.server.behavior.BehaviorCommandDispatcher;
import org.powertodium.script.RhinoBedrockScriptRuntime;
import org.powertodium.server.gameplay.BedrockItemStackRequestHandler;
import org.powertodium.server.gameplay.GameplayRuntime;
import org.powertodium.server.gameplay.GameplayWorld;
import org.powertodium.server.gameplay.GameplayServices;
import org.powertodium.server.entity.GameplayEntityWorldAccess;
import org.powertodium.server.plugin.PhpPluginManager;
import org.powertodium.server.ui.DataDrivenUiManager;
import org.cloudburstmc.protocol.bedrock.packet.ServerboundDataStorePacket;
import org.cloudburstmc.protocol.bedrock.packet.CraftingDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.AvailableCommandsPacket;
import org.cloudburstmc.protocol.bedrock.data.command.CommandData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandParam;
import org.cloudburstmc.protocol.bedrock.data.command.CommandParamData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandOverloadData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandPermissionLevel;
import org.cloudburstmc.protocol.bedrock.data.payload.crafting.ShapedRecipePayload;
import org.cloudburstmc.protocol.bedrock.data.payload.crafting.ShapelessRecipePayload;
import org.cloudburstmc.protocol.bedrock.data.payload.crafting.RecipeNetId;
import org.cloudburstmc.protocol.bedrock.data.payload.crafting.RecipeUnlockingContext;
import org.cloudburstmc.protocol.bedrock.data.payload.crafting.RecipeUnlockingRequirement;
import org.cloudburstmc.protocol.bedrock.data.inventory.descriptor.EmptyDescriptor;
import org.cloudburstmc.protocol.bedrock.data.inventory.descriptor.NameDescriptor;
import org.cloudburstmc.protocol.bedrock.data.inventory.descriptor.RecipeIngredient;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.powertodium.server.behavior.RecipeRegistry;
import org.cloudburstmc.protocol.bedrock.packet.ServerboundDataDrivenScreenClosedPacket;
import org.powertodium.server.net.handler.ResourcePackClientResponsePacketHandler;
import org.powertodium.server.net.handler.ContainerClosePacketHandler;
import org.powertodium.server.net.handler.VirtualContainerClosePacketHandler;
import org.powertodium.server.net.handler.PlayerToggleArmorVisibilityRequestPacketHandler;
import org.powertodium.server.net.handler.ServerboundRequestOnlineMusicPlaybackPacketHandler;
import org.powertodium.server.net.handler.ChatPacketHandler;
import org.powertodium.server.net.handler.ItemStackRequestPacketHandler;
import org.powertodium.server.net.handler.RequestChunkRadiusPacketHandler;
import org.powertodium.server.net.handler.ModalFormResponsePacketHandler;
import org.powertodium.server.net.handler.BedrockGameplayPacketHandlers;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** NetherNet transport with encrypted login, protocol-2259 dispatch and gameplay session lifecycle. */
public final class NetherNetTransport implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX/NetherNet");
    private static final BedrockCodec CODEC=Bedrock_v2259.CODEC;
    private final NioEventLoopGroup boss=new NioEventLoopGroup(1);
    private final NioEventLoopGroup workers=new NioEventLoopGroup();
    private final AtomicBoolean closed=new AtomicBoolean();
    private final BedrockLegacyChainAuthenticator authenticator=new BedrockLegacyChainAuthenticator();
    private final BedrockWorldBootstrap worldBootstrap;
    private final ResourcePackManager resourcePacks;
    private final GameplayRuntime gameplay;
    private final GameplayWorld world;
    private final PhpPluginManager plugins;
    private final GameplayServices services;
    private final GameplayEntityWorldAccess entityWorld;
    private volatile BehaviorCommandDispatcher behaviorCommands;
    private volatile RhinoBedrockScriptRuntime scriptRuntime;
    private volatile RecipeRegistry behaviorRecipes;
    private final BedrockPlayerReplicator playerReplicator;
    private final BedrockVirtualContainerManager virtualContainers;
    private final DataDrivenUiManager dataDrivenUi;
    private final java.util.Map<String,Integer> blockRuntimeIds=new java.util.HashMap<>();
    private final java.util.Map<UUID,io.netty.channel.ChannelHandlerContext> playerChannels=new ConcurrentHashMap<>();
    private Channel server;

    private static org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType resolveDimensionType(int id) {
        Class<?> type=org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType.class;
        for(var method:type.getMethods()){
            if(!java.lang.reflect.Modifier.isStatic(method.getModifiers())||method.getReturnType()!=type||method.getParameterCount()!=1)continue;
            Class<?> parameter=method.getParameterTypes()[0];
            try{
                if(parameter==int.class||parameter==Integer.class)return (org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType)method.invoke(null,id);
            }catch(ReflectiveOperationException ignored){}
        }
        for(var constructor:type.getDeclaredConstructors()){
            if(constructor.getParameterCount()!=1)continue;
            Class<?> parameter=constructor.getParameterTypes()[0];
            try{
                if(parameter==int.class||parameter==Integer.class){constructor.setAccessible(true);return (org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType)constructor.newInstance(id);}
            }catch(ReflectiveOperationException ignored){}
        }
        String[] names=switch(id){case 0->new String[]{"OVERWORLD","OVER_WORLD"};case 1->new String[]{"NETHER"};case 2->new String[]{"THE_END","END"};default->new String[0];};
        for(String name:names)try{
            var field=type.getField(name);if(java.lang.reflect.Modifier.isStatic(field.getModifiers()))return (org.cloudburstmc.protocol.bedrock.data.payload.common.DimensionType)field.get(null);
        }catch(ReflectiveOperationException ignored){}
        throw new IllegalStateException("Cloudburst DimensionType does not expose a mapping for id "+id);
    }

    public NetherNetTransport(BedrockRuntimeRegistries registries,GameplayRuntime gameplay,
                              GameplayWorld world,PhpPluginManager plugins,GameplayServices services,GameplayEntityWorldAccess entityWorld,
                              ResourcePackManager resourcePacks)throws Exception{
        this.resourcePacks=resourcePacks;
        this.worldBootstrap=new BedrockWorldBootstrap(registries,world,plugins.customItems(),plugins.customBlocks(),resourcePacks);
        this.gameplay=gameplay;this.world=world;this.plugins=plugins;this.services=services;this.entityWorld=entityWorld;
        this.entityWorld.setItemDataFactory(stack->this.worldBootstrap.itemDataFor(stack,0));
        this.playerReplicator=new BedrockPlayerReplicator(this::sendPlayerPacket);
        this.virtualContainers=new BedrockVirtualContainerManager(this::sendPlayerPacket,worldBootstrap::itemDataFor,services::clearVirtualContainer);
        this.dataDrivenUi=new DataDrivenUiManager(this::sendPlayerPacket);
        plugins.attachResourcePacks(resourcePacks);
        plugins.attachDataDrivenUi(this.dataDrivenUi);
        for(NbtMap state:registries.blockPalette())blockRuntimeIds.putIfAbsent(state.getString("name"),BedrockFlatChunkGenerator.hashBlockState(state));
        for(var definition:plugins.customBlocks().all()){
            NbtMap state=CustomBlockNbt.createState(definition,registries.blockPalette().get(0).getInt("version"));
            blockRuntimeIds.put(definition.identifier(),BedrockFlatChunkGenerator.hashBlockState(state));
        }
        this.services.setVirtualContainerSink(new GameplayServices.VirtualContainerSink(){
            @Override public void open(UUID playerId,int windowId,String title,GameplayServices.Container container){virtualContainers.open(playerId,windowId,title,container);}
            @Override public void close(UUID playerId,int windowId){virtualContainers.close(playerId,windowId);}
        });
        this.services.setContainerWindowSink(new GameplayServices.ContainerWindowSink(){
            private void sendContents(UUID playerId,int windowId,GameplayServices.Container container){
                var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
                InventoryContentPacket contents=new InventoryContentPacket();contents.setContainerId(windowId);
                contents.setFullContainerName(new FullContainerName(ContainerEnumName.LEVEL_ENTITY_CONTAINER,windowId));
                for(int slot=0;slot<container.size();slot++)contents.getSlots().add(worldBootstrap.itemDataFor(container.get(slot),container.networkId(slot)));
                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(contents));}
                catch(Exception e){LOG.log(Level.WARNING,"Could not synchronize container "+container.id(),e);}
            }
            @Override public void open(UUID playerId,int windowId,GameplayServices.Container container){
                var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
                GameplayRuntime.PlayerSession player=gameplay.player(playerId);if(player==null)return;
                ContainerOpenPacket open=new ContainerOpenPacket();open.setContainerID((byte)windowId);
                open.setContainerType(ContainerType.CONTAINER);
                open.setPosition(Vector3i.from((int)Math.floor(player.position().x()),(int)Math.floor(player.position().y()),(int)Math.floor(player.position().z())));
                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(open));sendContents(playerId,windowId,container);}
                catch(Exception e){LOG.log(Level.WARNING,"Could not open container "+container.id(),e);}
            }
            @Override public void update(UUID playerId,int windowId,GameplayServices.Container container){sendContents(playerId,windowId,container);}
            @Override public void close(UUID playerId,int windowId){
                var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
                ContainerClosePacket close=new ContainerClosePacket();close.setContainerID((byte)windowId);
                close.setContainerType(ContainerType.CONTAINER);close.setServerInitiatedClose(true);
                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(close));}
                catch(Exception e){LOG.log(Level.WARNING,"Could not close container window "+windowId,e);}
            }
        });
        this.world.setPositionUpdateSink(playerReplicator::updatePosition);
        this.world.setHeldItemUpdateSink((playerId,slot,item,netId)->playerReplicator.updateHeldItem(playerId,worldBootstrap.itemDataFor(item,netId),slot));
        this.world.setInventoryUpdateSink((playerId,contents,netIds)->{
            var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
            InventoryContentPacket inventory=new InventoryContentPacket();inventory.setContainerId(ContainerId.INVENTORY);
            inventory.setFullContainerName(new FullContainerName(ContainerEnumName.INVENTORY_CONTAINER,null));
            for(int slot=0;slot<contents.size();slot++)inventory.getSlots().add(worldBootstrap.itemDataFor(contents.get(slot),netIds[slot]));
            PlayerHotbarPacket hotbar=new PlayerHotbarPacket();hotbar.setSelectedSlot(gameplay.player(playerId)==null?0:gameplay.player(playerId).selectedHotbarSlot());hotbar.setContainerID(ContainerId.INVENTORY);hotbar.setShouldSelectSlot(true);
            try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(inventory));ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(hotbar));}
            catch(Exception e){LOG.log(Level.WARNING,"Could not synchronize player inventory "+playerId,e);}
        });
        this.gameplay.setPlayerStateSink(player->{
            var ctx=playerChannels.get(player.id());if(ctx==null||!ctx.channel().isActive())return;
            SetHealthPacket health=new SetHealthPacket();health.setHealth((int)Math.ceil(player.health()));
            UpdateAttributesPacket attributes=new UpdateAttributesPacket();attributes.setRuntimeID(1);
            attributes.getAttributeList().add(new AttributeData("minecraft:health",0,20,(float)player.health(),0,20,20,java.util.List.of()));
            attributes.getAttributeList().add(new AttributeData("minecraft:player.hunger",0,20,(float)player.food(),0,20,20,java.util.List.of()));
            try{
                ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(attributes));
                ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(health));
            }catch(Exception e){LOG.log(Level.WARNING,"Could not synchronize player attributes "+player.name(),e);}
        });
        this.world.setEntityPacketSink(packet->{
            try{ByteBuf encoded=BedrockCodecPacketEncoder.encode(packet);for(var ctx:playerChannels.values())if(ctx.channel().isActive())ctx.channel().writeAndFlush(encoded.retainedDuplicate());encoded.release();}
            catch(Exception e){LOG.log(Level.WARNING,"Could not broadcast entity packet",e);}
        });
        this.world.setBlockUpdateSink((position,state)->{
            UpdateBlockPacket packet=new UpdateBlockPacket();
            packet.setBlockPosition(Vector3i.from(position.x(),position.y(),position.z()));
            packet.setDefinition(new RuntimeBlockDefinition(state.runtimeId()));
            packet.getFlags().add(UpdateBlockPacket.Flag.NEIGHBORS);
            packet.getFlags().add(UpdateBlockPacket.Flag.NETWORK);
            try{
                ByteBuf encoded=BedrockCodecPacketEncoder.encode(packet);
                for(var ctx:playerChannels.values())if(ctx.channel().isActive())ctx.channel().writeAndFlush(encoded.retainedDuplicate());
                encoded.release();
            }catch(Exception e){LOG.log(Level.WARNING,"Could not broadcast block update",e);}
        });
        this.world.setParticleSink(event->{
            int dimensionIndex=switch(event.dimension()){
                case "minecraft:overworld","overworld"->0;
                case "minecraft:nether","nether"->1;
                case "minecraft:the_end","the_end","end"->2;
                default->throw new IllegalArgumentException("Unsupported particle dimension "+event.dimension());
            };
            SpawnParticleEffectPacket packet=new SpawnParticleEffectPacket();
            packet.setDimensionId(resolveDimensionType(dimensionIndex));
            packet.setPosition(org.cloudburstmc.math.vector.Vector3f.from(event.x(),event.y(),event.z()));
            packet.setEffectName(event.effectName());
            if(event.molangJson()!=null&&!event.molangJson().isBlank())packet.setMolangVariables(java.util.Optional.of(event.molangJson()));
            try{
                ByteBuf encoded=BedrockCodecPacketEncoder.encode(packet);
                for(var ctx:playerChannels.values())if(ctx.channel().isActive())ctx.channel().writeAndFlush(encoded.retainedDuplicate());
                encoded.release();
            }catch(Exception e){LOG.log(Level.WARNING,"Could not broadcast particle "+event.effectName(),e);}
        });
        this.world.setSoundSink(event->{
            org.cloudburstmc.protocol.bedrock.packet.BedrockPacket packet;
            if(event.stopAll()||event.volume()==0&&event.pitch()==0){
                StopSoundPacket stop=new StopSoundPacket();stop.setSoundName(event.soundId());stop.setStopAllSounds(event.stopAll());packet=stop;
            }else{
                PlaySoundPacket play=new PlaySoundPacket();play.setName(event.soundId());
                play.setPosition(org.cloudburstmc.math.vector.Vector3f.from(event.x(),event.y(),event.z()));
                play.setVolume(event.volume());play.setPitch(event.pitch());packet=play;
            }
            try{
                ByteBuf encoded=BedrockCodecPacketEncoder.encode(packet);
                for(var ctx:playerChannels.values())if(ctx.channel().isActive())ctx.channel().writeAndFlush(encoded.retainedDuplicate());
                encoded.release();
            }catch(Exception e){LOG.log(Level.WARNING,"Could not broadcast sound "+event.soundId(),e);}
        });
        this.plugins.setMessageSender((name,message)->{
            java.util.Collection<GameplayRuntime.PlayerSession> recipients=name.equals("*")?this.gameplay.onlinePlayers():
                    java.util.Optional.ofNullable(this.gameplay.player(name)).map(java.util.List::of).orElse(java.util.List.of());
            for(GameplayRuntime.PlayerSession player:recipients){
                var ctx=playerChannels.get(player.id());if(ctx==null||!ctx.channel().isActive())continue;
                MessageOnly body=new MessageOnly();body.setMessage(message);
                TextPacket packet=new TextPacket();packet.setMessageType(TextPacketType.RAW);packet.setSendersXUID("");packet.setBody(body);
                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(packet));}
                catch(Exception e){LOG.log(Level.WARNING,"Could not send PHP plugin message to "+player.name(),e);}
            }
        });
        this.services.setFormSender((playerId,form)->{
            var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
            ModalFormRequestPacket packet=new ModalFormRequestPacket();packet.setFormID(form.id());packet.setFormData(form.json());
            try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(packet));}
            catch(Exception e){LOG.log(Level.WARNING,"Could not send Bedrock form to "+playerId,e);}
        });
        this.services.setScoreboardSink(new GameplayServices.ScoreboardSink(){
            @Override public void display(UUID playerId,String objective,java.util.Map<String,Integer> values){
                var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
                SetDisplayObjectivePacket display=new SetDisplayObjectivePacket();
                display.setDisplaySlotName("sidebar");display.setObjectiveName(objective);display.setObjectiveDisplayName(objective);
                display.setCriteriaName("dummy");display.setSortOrder(ObjectiveSortOrder.ASCENDING);
                try{
                    ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(display));
                    SetScorePacket scores=new SetScorePacket();scores.setRemove(false);
                    values.forEach((entry,score)->{
                        ChangeFakePlayerScore info=new ChangeFakePlayerScore();
                        long stableId=java.util.UUID.nameUUIDFromBytes((objective+"|"+entry).getBytes(StandardCharsets.UTF_8)).getMostSignificantBits()&Long.MAX_VALUE;
                        info.setScoreboardId(stableId==0?1:stableId);
                        info.setObjectiveName(objective);info.setScoreValue(score);info.setFakePlayerName(entry);
                        scores.getScoreInfo().add(info);
                    });
                    ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(scores));
                }catch(Exception e){LOG.log(Level.WARNING,"Could not update scoreboard "+objective+" for "+playerId,e);}
            }
            @Override public void remove(UUID playerId,String objective,String entry){
                var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
                SetScorePacket packet=new SetScorePacket();
                RemoveScore removed=new RemoveScore();
                long stableId=java.util.UUID.nameUUIDFromBytes((objective+"|"+entry).getBytes(StandardCharsets.UTF_8)).getMostSignificantBits()&Long.MAX_VALUE;
                removed.setScoreboardId(stableId==0?1:stableId);removed.setObjectiveName(objective);
                packet.getScoreInfo().add(removed);
                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(packet));}
                catch(Exception e){LOG.log(Level.WARNING,"Could not remove scoreboard line "+entry+" for "+playerId,e);}
            }
            @Override public void clear(UUID playerId,String objective){
                var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
                RemoveObjectivePacket packet=new RemoveObjectivePacket();packet.setObjectiveName(objective);
                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(packet));}
                catch(Exception e){LOG.log(Level.WARNING,"Could not remove scoreboard "+objective+" for "+playerId,e);}
            }
        });
    }

    private void handleSignedChat(ChannelHandlerContext ctx,UUID sessionId,ChatPacket packet){
        var signed=packet.getSignedChat();
        if(signed==null||signed.getScanText()==null||signed.getScanText().isBlank())return;
        // ChatPacket v2259 carries Mojang-signed chat. Until the signing-key chain is verified,
        // never relay client-provided text as an authenticated speaker.
        LOG.warning("Rejected unverified signed chat from "+sessionId+" ("+signed.getAuthorName()+")");
        MessageOnly body=new MessageOnly();body.setMessage("O chat assinado ainda não está habilitado neste servidor.");
        TextPacket notice=new TextPacket();notice.setMessageType(TextPacketType.RAW);notice.setSendersXUID("");notice.setBody(body);
        try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(notice));}
        catch(Exception e){LOG.log(Level.WARNING,"Could not notify client about rejected signed chat",e);}
    }

    private AvailableCommandsPacket createAvailableCommandsPacket() {
        AvailableCommandsPacket packet=new AvailableCommandsPacket();
        List<String> names=List.of("say","me","list","help","kill","summon","give","clear","scoreboard","execute","tag",
                "setblock","fill","testforblock","tp","teleport","tell","msg","w","function");
        for(String name:names){
            CommandParamData argument=new CommandParamData();
            argument.setName("args");argument.setOptional(true);argument.setType(CommandParam.RAW_TEXT);
            CommandOverloadData overload=new CommandOverloadData(false,new CommandParamData[]{argument});
            packet.getCommands().add(new CommandData(name,"PowerTodiumX server command",
                    Set.of(CommandData.Flag.NOT_CHEAT),CommandPermissionLevel.ANY,null,List.of(),
                    new CommandOverloadData[]{overload}));
        }
        return packet;
    }

    private CraftingDataPacket createCraftingDataPacket() {
        CraftingDataPacket packet=new CraftingDataPacket();
        packet.setClearRecipes(true);
        Set<String> behaviorIds=new HashSet<>();
        RecipeRegistry behavior=behaviorRecipes;
        if(behavior!=null)for(var recipe:behavior.recipes())behaviorIds.add(recipe.identifier());
        for(GameplayServices.Recipe recipe:services.recipes()){
            if(behaviorIds.contains(recipe.id()))continue;
            try{
                ShapelessRecipePayload payload=new ShapelessRecipePayload();
                payload.setRecipeId(recipe.id());
                for(GameplayServices.Ingredient ingredient:recipe.ingredients()){
                    var item=worldBootstrap.itemDataFor(new GameplayRuntime.ItemStack(ingredient.identifier(),ingredient.count(),0),0);
                    if(item==null||item.getDefinition()==null)throw new IllegalArgumentException("Unknown crafting ingredient "+ingredient.identifier());
                    payload.getIngredients().add(new RecipeIngredient(new NameDescriptor((ItemDefinition)item.getDefinition(),0),ingredient.count()));
                }
                var result=worldBootstrap.itemDataFor(recipe.result(),0);
                if(result==null)continue;
                payload.getResults().add(result);
                payload.setUuid(UUID.nameUUIDFromBytes(recipe.id().getBytes(StandardCharsets.UTF_8)));
                payload.setTag("crafting_table");payload.setPriority(0);
                payload.setUnlockingRequirement(new RecipeUnlockingRequirement(RecipeUnlockingContext.ALWAYS_UNLOCKED));
                int netId=services.recipeNetworkId(recipe.id());if(netId<=0)continue;
                payload.setNetId(new RecipeNetId(netId));
                packet.getShapelessRecipes().add(payload);
            }catch(Exception e){LOG.warning("Skipping recipe from Bedrock crafting UI "+recipe.id()+": "+e.getMessage());}
        }
        if(behavior!=null)for(var recipe:behavior.recipes()){
            try{
                var result=worldBootstrap.itemDataFor(new GameplayRuntime.ItemStack(recipe.result(),recipe.count(),0),0);
                if(result==null)continue;
                UUID uuid=UUID.nameUUIDFromBytes(recipe.identifier().getBytes(StandardCharsets.UTF_8));
                int netId=services.recipeNetworkId(recipe.identifier());if(netId<=0)continue;
                if(recipe.shaped()){
                    ShapedRecipePayload payload=new ShapedRecipePayload();
                    payload.setRecipeId(recipe.identifier());
                    int height=recipe.pattern().size(),width=recipe.pattern().stream().mapToInt(String::length).max().orElse(0);
                    payload.setWidth(width);payload.setHeight(height);
                    for(String row:recipe.pattern())for(int x=0;x<width;x++){
                        char symbol=x<row.length()?row.charAt(x):' ';
                        String ingredient=symbol==' '?null:recipe.key().get(symbol);
                        if(ingredient==null)payload.getIngredients().add(new RecipeIngredient(EmptyDescriptor.INSTANCE,0));
                        else{
                            var item=worldBootstrap.itemDataFor(new GameplayRuntime.ItemStack(ingredient,1,0),0);
                            if(item==null||item.getDefinition()==null)throw new IllegalArgumentException("Unknown ingredient "+ingredient);
                            payload.getIngredients().add(new RecipeIngredient(new NameDescriptor((ItemDefinition)item.getDefinition(),0),1));
                        }
                    }
                    payload.getResults().add(result);payload.setUuid(uuid);payload.setTag("crafting_table");payload.setPriority(0);
                    payload.setAssumeSymmetry(false);payload.setUnlockingRequirement(new RecipeUnlockingRequirement(RecipeUnlockingContext.ALWAYS_UNLOCKED));
                    payload.setNetId(new RecipeNetId(netId));packet.getShapedRecipes().add(payload);
                }else{
                    ShapelessRecipePayload payload=new ShapelessRecipePayload();payload.setRecipeId(recipe.identifier());
                    for(String ingredient:recipe.ingredients()){
                        var item=worldBootstrap.itemDataFor(new GameplayRuntime.ItemStack(ingredient,1,0),0);
                        if(item==null||item.getDefinition()==null)throw new IllegalArgumentException("Unknown ingredient "+ingredient);
                        payload.getIngredients().add(new RecipeIngredient(new NameDescriptor((ItemDefinition)item.getDefinition(),0),1));
                    }
                    payload.getResults().add(result);payload.setUuid(uuid);payload.setTag("crafting_table");payload.setPriority(0);
                    payload.setUnlockingRequirement(new RecipeUnlockingRequirement(RecipeUnlockingContext.ALWAYS_UNLOCKED));
                    payload.setNetId(new RecipeNetId(netId));packet.getShapelessRecipes().add(payload);
                }
            }catch(Exception e){LOG.warning("Skipping behavior recipe from Bedrock crafting UI "+recipe.identifier()+": "+e.getMessage());}
        }
        return packet;
    }

    private void sendPlayerPacket(UUID playerId,BedrockPacket packet){
        var ctx=playerChannels.get(playerId);if(ctx==null||!ctx.channel().isActive())return;
        try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(packet));}
        catch(Exception e){LOG.log(Level.WARNING,"Could not send player replication packet to "+playerId,e);}
    }

    public void setBehaviorCommands(BehaviorCommandDispatcher dispatcher){this.behaviorCommands=dispatcher;}
    public void setScriptRuntime(RhinoBedrockScriptRuntime runtime){this.scriptRuntime=runtime;}
    public void setBehaviorRecipes(RecipeRegistry recipes){this.behaviorRecipes=recipes;}

    public void bind(InetSocketAddress address,String name,int maxPlayers,Path identityPem)throws Exception{
        OperatorIdentity identity=OperatorIdentity.fromPemOrCreate(identityPem.toFile(),"PowerTodiumX");
        PongData status=new PongData.Builder().setServerName(name)
                .setProtocol(BedrockProtocolProfile.PROTOCOL_VERSION)
                .setVersion(BedrockProtocolProfile.GAME_VERSION).setLevelName("PowerTodiumX")
                .setGameType(0).setPlayerCount(0).setMaxPlayerCount(maxPlayers)
                .setTransportLayer(2).setConnectionType(4).setOnlineAuth(true).build();
        NetherNetHTTPServerSignaling signaling=new NetherNetHTTPServerSignaling.Builder()
                .setIdentity(identity).setMotd(status)
                .setMaxConnectionsPerAddress(Math.max(8,maxPlayers*2)).build();

        ServerBootstrap bootstrap=new ServerBootstrap().group(boss,workers)
                .channelFactory(NetherNetChannelFactory.server(signaling))
                .childHandler(new ChannelInitializer<NetherNetChildChannel>(){
                    @Override protected void initChannel(NetherNetChildChannel ch){
                        ch.pipeline().addLast("bedrock-ingress",new io.netty.channel.SimpleChannelInboundHandler<ByteBuf>(){
                            private boolean networkSettingsSent,loginSeen,encryptionReady;
                            private boolean resourcePackStackSent,gameStarted,playerSpawnStatusSent;
                            private final Set<Long> sentChunks=new HashSet<>();
                            private BedrockLegacyChainAuthenticator.AuthenticatedIdentity player;
                            private UUID sessionId;
                            private BedrockGameplayPacketAdapter gameplayPackets;
                            private BedrockItemStackRequestHandler itemStackRequests;
                            // Register every packet class exposed by the v2259 codec (both directions).
                            // The callback below applies native gameplay semantics where implemented;
                            // the remaining registered packet classes are deliberately diagnosed rather
                            // than silently disappearing as unknown Java types.
                            private final BedrockCodecPacketRouter packetDispatcher =
                                    new BedrockCodecPacketRouter(CODEC, packet -> {
                                        if(packet instanceof ModalFormResponsePacket response){new ModalFormResponsePacketHandler(this::handleFormResponse).handle(response);return;}
                                        if(packet instanceof ItemStackRequestPacket request){
                                            if(itemStackRequests!=null)itemStackRequests.handle(request);
                                            return;
                                        }
                                        if(gameplayPackets!=null&&new BedrockGameplayPacketHandlers(gameplayPackets).dispatch(packet))return;
                                        LOG.fine("Decoded protocol-2259 packet without native gameplay handler: "+packet.getClass().getName());
                                    }, packet -> LOG.warning("Decoded packet class is absent from protocol-2259 registry: "+packet.getClass().getName()));

                            @Override protected void channelRead0(ChannelHandlerContext ctx,ByteBuf packet){
                                try{
                                    int id=BedrockPacketHeader.readPacketIdAndAdvance(packet);
                                    if(id==193)handleNetworkSettingsRequest(ctx,packet);
                                    else if(id==1)handleLogin(ctx,packet);
                                    else if(id==4)handleClientHandshake(ctx,packet);
                                    else if(encryptionReady)handleGamePacket(ctx,id,packet);
                                    else LOG.fine("Ignoring pre-game packet id="+id);
                                }catch(Exception failure){
                                    LOG.log(Level.WARNING,"Bedrock packet rejected",failure);
                                    ctx.channel().writeAndFlush(BedrockPacketWriter.disconnect("Invalid or unsupported Bedrock packet."));
                                    ctx.close();
                                }
                            }
                            private void handleNetworkSettingsRequest(ChannelHandlerContext ctx,ByteBuf body){
                                if(networkSettingsSent||body.readableBytes()!=4)throw new IllegalArgumentException("Invalid or repeated RequestNetworkSettingsPacket");
                                int protocol=body.readInt();
                                if(protocol!=BedrockProtocolProfile.PROTOCOL_VERSION){
                                    ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(2));ctx.close();return;
                                }
                                networkSettingsSent=true;ctx.channel().writeAndFlush(BedrockPacketWriter.networkSettings());
                            }
                            private void handleLogin(ChannelHandlerContext ctx,ByteBuf body)throws Exception{
                                if(!networkSettingsSent||loginSeen)throw new IllegalArgumentException("Login arrived before NetworkSettings or was repeated");
                                loginSeen=true;byte[] payloadBytes=new byte[body.readableBytes()];body.readBytes(payloadBytes);
                                LoginPacketDecoder.LoginPacket login=LoginPacketDecoder.decode(ByteBuffer.wrap(payloadBytes));
                                if(login.clientProtocol()!=BedrockProtocolProfile.PROTOCOL_VERSION){
                                    ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(2));ctx.close();return;
                                }
                                player=authenticator.authenticate(login.request());
                                LOG.info("Verified Xbox Live identity: "+player.displayName()+" (XUID "+player.xuid()+")");
                                BedrockEncryptionSession encryption=new BedrockEncryptionSession();
                                ByteBuf handshake=encryption.createHandshakePacket();
                                ctx.channel().writeAndFlush(handshake).addListener(future->{
                                    if(!future.isSuccess()){LOG.log(Level.WARNING,"Failed to send ServerToClientHandshake",future.cause());ctx.close();return;}
                                    try{encryption.install(ctx,player.publicKey());encryptionReady=true;}
                                    catch(Exception cryptoFailure){LOG.log(Level.WARNING,"Could not initialise Bedrock encryption",cryptoFailure);ctx.close();}
                                });
                            }
                            private void handleClientHandshake(ChannelHandlerContext ctx,ByteBuf body)throws Exception{
                                if(!loginSeen||!encryptionReady||player==null||body.isReadable())
                                    throw new IllegalArgumentException("Unexpected ClientToServerHandshakePacket");
                                ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(0));
                                worldBootstrap.sendResourcePacksInfo(ctx);
                            }
                            private void handleGamePacket(ChannelHandlerContext ctx,int packetId,ByteBuf body)throws Exception{
                                BedrockPacket decoded=CODEC.tryDecode(CODEC.createHelper(),body,packetId,PacketRecipient.SERVER);
                                // Every serverbound packet decoded by the v2259 codec is exposed to PHP
                                // plugins before the built-in gameplay dispatcher. Plugins can observe
                                // protocol families that PowerTodiumX has not implemented natively yet,
                                // and cancel a packet when their own validation requires it.
                                if(plugins!=null){
                                    java.util.Map<String,Object> packetEvent=new java.util.LinkedHashMap<>();
                                    packetEvent.put("protocol",BedrockProtocolProfile.PROTOCOL_VERSION);
                                    packetEvent.put("gameVersion",BedrockProtocolProfile.GAME_VERSION);
                                    packetEvent.put("packetId",packetId);
                                    packetEvent.put("packetClass",decoded.getClass().getName());
                                    packetEvent.put("packet",BedrockPacketSnapshot.capture(decoded));
                                    packetEvent.put("direction","SERVERBOUND");
                                    packetEvent.put("player",player==null?java.util.Map.of():java.util.Map.of(
                                            "name",player.displayName(),"xuid",player.xuid(),
                                            "uuid",sessionId==null?"":sessionId.toString()));
                                    try{
                                        if(plugins.dispatchCancellableEvent(
                                                "powertodium\\event\\protocol\\BedrockPacketReceiveEvent",packetEvent))return;
                                    }catch(Exception pluginFailure){
                                        LOG.log(Level.WARNING,"PHP BedrockPacketReceiveEvent listener failed; continuing packet dispatch",pluginFailure);
                                    }
                                }
                                packetDispatcher.dispatch(decoded);
                            }
                            private void handleFormResponse(ModalFormResponsePacket response){
                                if(sessionId==null)return;
                                var form=services.consumeFormResponse(sessionId,response.getFormID());
                                if(form==null)return;
                                if(scriptRuntime!=null)scriptRuntime.handleFormResponse(sessionId.toString(),response.getFormID(),response.getJsonResponse());
                                try{
                                    plugins.dispatchEvent("pocketmine\\event\\player\\PlayerFormRespondedEvent",
                                            java.util.Map.of("player",java.util.Map.of("name",player.displayName(),"xuid",player.xuid(),"uuid",sessionId.toString(),"op",false,"world","world"),
                                                    "formId",response.getFormID(),"response",response.getJsonResponse()==null?"null":response.getJsonResponse()));
                                }catch(Exception e){LOG.log(Level.WARNING,"PHP form response event failed",e);}
                            }
                            private void ensureGameplaySession(ChannelHandlerContext ctx){
                                if(sessionId!=null||player==null)return;
                                sessionId=UUID.nameUUIDFromBytes(player.identity().getBytes(StandardCharsets.UTF_8));
                                var spawn=new GameplayRuntime.Position(0.5,64,0.5,0,0);
                                var session=gameplay.join(sessionId,player.xuid(),player.displayName(),spawn,false);
                                if(session==null){sessionId=null;return;}
                                playerChannels.put(sessionId,ctx);
                                if(scriptRuntime!=null)scriptRuntime.emitPlayerSpawn(sessionId.toString());
                                gameplay.syncInventory(sessionId);gameplay.syncPlayerState(sessionId);
                                itemStackRequests=new BedrockItemStackRequestHandler(
                                        gameplay,services,entityWorld,sessionId,response->sendPlayerPacket(sessionId,response));
                                gameplayPackets=new BedrockGameplayPacketAdapter(gameplay,sessionId,(name,command)->{
                                    try{
                                        BehaviorCommandDispatcher builtins=behaviorCommands;
                                        if(builtins!=null&&builtins.canHandle(command)){builtins.execute(command,name);return;}
                                        String[] parts=command.replaceFirst("^/","").split("\\s+");
                                        if(parts.length>0)plugins.dispatchCommand(parts[0],java.util.Map.of("name",name,"type","player","op",false),java.util.Arrays.asList(parts).subList(1,parts.length));
                                    }catch(Exception e){LOG.log(Level.WARNING,"Command dispatch failed",e);}
                                },identifier->blockRuntimeIds.getOrDefault(identifier,-1),(runtimeId,damage)->entityWorld.attackRuntimeEntity(runtimeId,damage,sessionId));
                            }
                            private void handleResourcePackResponse(ChannelHandlerContext ctx,ResourcePackClientResponsePacket packet)throws Exception{
                                ResourcePackResponse response=packet.getResponse();
                                if(response==null)throw new IllegalArgumentException("ResourcePackClientResponse has no status");
                                switch(response){
                                    case CANCEL->{
                                        if(resourcePacks.required()){
                                            ctx.channel().writeAndFlush(BedrockPacketWriter.disconnect("This server requires its resource packs."));
                                            ctx.close();
                                        }else if(!resourcePackStackSent){
                                            worldBootstrap.sendResourcePackStack(ctx);resourcePackStackSent=true;
                                        }
                                    }
                                    case DOWNLOADING->{
                                        for(String requested:packet.getDownloadingPacks()){
                                            ResourcePackManager.Pack pack=resourcePacks.packFromClientId(requested);
                                            if(pack==null)throw new IllegalArgumentException("Client requested an unknown pack: "+requested);
                                            ResourcePackDataInfoPacket info=new ResourcePackDataInfoPacket();
                                            info.setPackId(pack.id());info.setPackVersion(pack.version());
                                            info.setChunkSize(resourcePacks.chunkSize());info.setNumberOfChunks(pack.chunkCount(resourcePacks.chunkSize()));
                                            info.setFileSize(pack.size());info.setFileHash(pack.sha256());
                                            info.setPackType(pack.type());
                                            ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(info));
                                        }
                                    }
                                    case DOWNLOADING_FINISHED->{
                                        if(!resourcePackStackSent){worldBootstrap.sendResourcePackStack(ctx);resourcePackStackSent=true;}
                                    }
                                    case RESOURCE_PACK_STACK_FINISHED->{
                                        if(!resourcePackStackSent){worldBootstrap.sendResourcePackStack(ctx);resourcePackStackSent=true;}
                                        if(!gameStarted){
                                            worldBootstrap.sendStartGame(ctx);gameStarted=true;
                                            ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(createCraftingDataPacket()));
                                            ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(createAvailableCommandsPacket()));
                                            worldBootstrap.sendSpawnChunk(ctx,0,0);sentChunks.add(chunkKey(0,0));world.markChunkLoaded(0,0);
                                            ensureGameplaySession(ctx);
                                            ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(3));playerSpawnStatusSent=true;
                                        }
                                    }
                                }
                            }
                            private void handleResourcePackChunkRequest(ChannelHandlerContext ctx,ResourcePackChunkRequestPacket request)throws Exception{
                                if(gameStarted)throw new IllegalArgumentException("Resource-pack chunk requested after world start");
                                ResourcePackChunkDataPacket chunk=resourcePacks.createChunk(request);
                                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(chunk));}
                                finally{chunk.release();}
                            }
                            private void handleChunkRadius(ChannelHandlerContext ctx,RequestChunkRadiusPacket request)throws Exception{
                                if(!gameStarted)throw new IllegalArgumentException("Chunk radius requested before StartGame");
                                int radius=Math.max(2,Math.min(4,request.getChunkRadius()));
                                worldBootstrap.sendChunkRadiusUpdated(ctx,radius);
                                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                                    long key=chunkKey(x,z);if(sentChunks.add(key)){worldBootstrap.sendSpawnChunk(ctx,x,z);world.markChunkLoaded(x,z);}
                                }
                                if(!playerSpawnStatusSent){ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(3));playerSpawnStatusSent=true;}
                            }
                            private long chunkKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
                            @Override public void channelActive(ChannelHandlerContext ctx)throws Exception{
                                packetDispatcher.register(ResourcePackClientResponsePacket.class,packet->new ResourcePackClientResponsePacketHandler(value->{try{handleResourcePackResponse(ctx,value);}catch(Exception e){throw new IllegalStateException(e);}}).handle(packet));
                                packetDispatcher.register(ResourcePackChunkRequestPacket.class,packet->{try{handleResourcePackChunkRequest(ctx,packet);}catch(Exception e){throw new IllegalStateException(e);}});
                                packetDispatcher.register(ModalFormResponsePacket.class,packet->new ModalFormResponsePacketHandler(value->{if(sessionId!=null)try{plugins.dispatchFormResponse(sessionId,value);}catch(Exception e){LOG.log(Level.WARNING,"Could not dispatch form response",e);}}).handle(packet));
                                packetDispatcher.register(ServerboundDataStorePacket.class,packet->{
                                    if(sessionId!=null){
                                        var update=dataDrivenUi.clientUpdate(sessionId,packet);
                                        if(update!=null)try{plugins.dispatchDataDrivenUpdate(sessionId,update);}
                                        catch(Exception e){LOG.log(Level.WARNING,"Could not dispatch DDUI update",e);}
                                    }
                                });
                                packetDispatcher.register(ServerboundDataDrivenScreenClosedPacket.class,packet->{
                                    if(sessionId!=null&&dataDrivenUi.closeFromClient(sessionId,packet.getFormId()))try{
                                        plugins.dispatchDataDrivenClosed(sessionId,packet.getFormId(),packet.getCloseReason()==null?"":packet.getCloseReason().name());
                                    }catch(Exception e){LOG.log(Level.WARNING,"Could not dispatch DDUI close",e);}
                                });
                                packetDispatcher.register(ContainerClosePacket.class,packet->new ContainerClosePacketHandler(value->{if(sessionId!=null)services.closeWindow(sessionId,value.getContainerID());}).handle(packet));
                                packetDispatcher.register(VirtualContainerClosePacket.class,packet->new VirtualContainerClosePacketHandler(value->{if(sessionId!=null)virtualContainers.handleClose(sessionId,value);}).handle(packet));
                                packetDispatcher.register(PlayerToggleArmorVisibilityRequestPacket.class,packet->new PlayerToggleArmorVisibilityRequestPacketHandler(value->{if(sessionId!=null)playerReplicator.setArmorHidden(sessionId,value.isHideArmor());}).handle(packet));
                                packetDispatcher.register(ServerboundRequestOnlineMusicPlaybackPacket.class,packet->new ServerboundRequestOnlineMusicPlaybackPacketHandler(value->{
                                    var musicRequest=value;
                                    ClientboundOnlineMusicPlaybackResponsePacket response=new ClientboundOnlineMusicPlaybackResponsePacket();
                                    response.setRequestId(musicRequest.getRequestId());response.setState(MusicPlaybackState.NOT_FOUND);
                                    response.setSharedMetadata("");response.setPlaybackContent("");
                                    ClientboundMusicPlaybackFailurePacket failure=new ClientboundMusicPlaybackFailurePacket();
                                    failure.getFailures().add(new MusicPlaybackFailureEntry(MusicPlaybackState.NOT_FOUND,"No online music catalog is configured."));
                                    try{
                                        ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(response));
                                        ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(failure));
                                    }catch(Exception e){LOG.log(Level.WARNING,"Could not reject unsupported online music request",e);}
                                }).handle(packet));
                                packetDispatcher.register(ChatPacket.class,packet->new ChatPacketHandler(value->handleSignedChat(ctx,sessionId,value)).handle(packet));

packetDispatcher.register(ItemStackRequestPacket.class,request->new ItemStackRequestPacketHandler(value->{
                                    var stackRequest=value;
                                    if(sessionId==null)return;
                                    new org.powertodium.server.gameplay.BedrockItemStackRequestHandler(gameplay,services,sessionId,
                                            response->{
                                                try{ctx.channel().writeAndFlush(BedrockCodecPacketEncoder.encode(response));}
                                                catch(Exception e){LOG.log(Level.WARNING,"Could not send ItemStackResponsePacket",e);}
                                            }).handle(request);
                                }).handle(request));
                                packetDispatcher.register(RequestChunkRadiusPacket.class,packet->new RequestChunkRadiusPacketHandler(value->{try{handleChunkRadius(ctx,value);}catch(Exception e){throw new IllegalStateException(e);}}).handle(packet));
                                LOG.info("NetherNet channel active: "+ctx.channel().remoteAddress());super.channelActive(ctx);
                            }
                            @Override public void channelInactive(ChannelHandlerContext ctx)throws Exception{
                                if(sessionId!=null){virtualContainers.removePlayer(sessionId);playerReplicator.quit(sessionId);playerChannels.remove(sessionId);services.closeForms(sessionId);gameplay.quit(sessionId,"Disconnected");}
                                super.channelInactive(ctx);
                            }
                            @Override public void exceptionCaught(ChannelHandlerContext ctx,Throwable cause){
                                LOG.log(Level.WARNING,"NetherNet child channel failed",cause);ctx.close();
                            }
                        });
                    }
                });
        server=bootstrap.bind(address).sync().channel();
        LOG.info("Bedrock protocol codec registry: "+BedrockCodecCatalog.inspect(CODEC).size()+" packet definitions loaded for protocol "+CODEC.getProtocolVersion());
        LOG.info("NetherNet bound at "+address+" for Bedrock "+BedrockProtocolProfile.GAME_VERSION+" / protocol "+BedrockProtocolProfile.PROTOCOL_VERSION);
    }
    public void awaitClose()throws InterruptedException{if(server==null)throw new IllegalStateException("NetherNet has not been bound");server.closeFuture().sync();}
    @Override public void close(){
        if(!closed.compareAndSet(false,true))return;
        if(server!=null)server.close().syncUninterruptibly();
        boss.shutdownGracefully().syncUninterruptibly();workers.shutdownGracefully().syncUninterruptibly();
    }
}
