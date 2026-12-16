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
import org.cloudburstmc.protocol.bedrock.data.ResourcePackResponse;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestChunkRadiusPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.UnknownPacket;
import org.powertodium.data.BedrockRuntimeRegistries;
import org.powertodium.protocol.BedrockPacketHeader;
import org.powertodium.protocol.BedrockPacketWriter;
import org.powertodium.protocol.BedrockProtocolProfile;
import org.powertodium.protocol.LoginPacketDecoder;
import org.powertodium.server.auth.BedrockEncryptionSession;
import org.powertodium.server.auth.BedrockLegacyChainAuthenticator;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** NetherNet transport with encrypted login, resource-pack negotiation, StartGame and chunk streaming. */
public final class NetherNetTransport implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX/NetherNet");
    private static final BedrockCodec CODEC=Bedrock_v2259.CODEC;
    private final NioEventLoopGroup boss=new NioEventLoopGroup(1);
    private final NioEventLoopGroup workers=new NioEventLoopGroup();
    private final AtomicBoolean closed=new AtomicBoolean();
    private final BedrockLegacyChainAuthenticator authenticator=new BedrockLegacyChainAuthenticator();
    private final BedrockWorldBootstrap worldBootstrap;
    private Channel server;

    public NetherNetTransport(BedrockRuntimeRegistries registries)throws Exception{
        this.worldBootstrap=new BedrockWorldBootstrap(registries);
    }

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
                            private final org.powertodium.protocol.BedrockPacketDispatcher packetDispatcher =
                                    new org.powertodium.protocol.BedrockPacketDispatcher(packet ->
                                            LOG.fine("Decoded but not yet gameplay-handled packet: " + packet.getClass().getSimpleName()));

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
                                LOG.fine("Sent Bedrock 1.26.70 NetworkSettingsPacket");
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
                                    if(!future.isSuccess()){
                                        LOG.log(Level.WARNING,"Failed to send ServerToClientHandshake",future.cause());ctx.close();return;
                                    }
                                    try{
                                        encryption.install(ctx,player.publicKey());encryptionReady=true;
                                        LOG.info("ECDH P-384 and AES-256-CFB8 enabled for "+player.displayName());
                                    }catch(Exception cryptoFailure){
                                        LOG.log(Level.WARNING,"Could not initialise Bedrock encryption",cryptoFailure);ctx.close();
                                    }
                                });
                            }
                            private void handleClientHandshake(ChannelHandlerContext ctx,ByteBuf body)throws Exception{
                                if(!loginSeen||!encryptionReady||player==null||body.isReadable())
                                    throw new IllegalArgumentException("Unexpected ClientToServerHandshakePacket");
                                ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(0));
                                worldBootstrap.sendResourcePacksInfo(ctx);
                                LOG.info("Encrypted login complete; sent empty ResourcePacksInfo to "+player.displayName());
                            }
                            private void handleGamePacket(ChannelHandlerContext ctx,int packetId,ByteBuf body)throws Exception{
                                BedrockPacket decoded=CODEC.tryDecode(CODEC.createHelper(),body,packetId,PacketRecipient.SERVER);
                                packetDispatcher.dispatch(decoded);
                            }
                            private void handleResourcePackResponse(ChannelHandlerContext ctx,ResourcePackClientResponsePacket packet)throws Exception{
                                ResourcePackResponse response=packet.getResponse();
                                if(response==null)throw new IllegalArgumentException("ResourcePackClientResponse has no status");
                                switch(response){
                                    case CANCEL->{
                                        ctx.channel().writeAndFlush(BedrockPacketWriter.disconnect("Resource pack negotiation was cancelled."));ctx.close();
                                    }
                                    case DOWNLOADING->{}
                                    case DOWNLOADING_FINISHED->{
                                        if(!resourcePackStackSent){worldBootstrap.sendResourcePackStack(ctx);resourcePackStackSent=true;}
                                    }
                                    case RESOURCE_PACK_STACK_FINISHED->{
                                        if(!resourcePackStackSent){worldBootstrap.sendResourcePackStack(ctx);resourcePackStackSent=true;}
                                        if(!gameStarted){
                                            worldBootstrap.sendStartGame(ctx);gameStarted=true;
                                            worldBootstrap.sendSpawnChunk(ctx,0,0);sentChunks.add(chunkKey(0,0));
                                            ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(3));playerSpawnStatusSent=true;
                                            LOG.info("Sent StartGame, extracted registries and spawn chunk to "+player.displayName());
                                        }
                                    }
                                }
                            }
                            private void handleChunkRadius(ChannelHandlerContext ctx,RequestChunkRadiusPacket request)throws Exception{
                                if(!gameStarted)throw new IllegalArgumentException("Chunk radius requested before StartGame");
                                int radius=Math.max(2,Math.min(4,request.getChunkRadius()));
                                worldBootstrap.sendChunkRadiusUpdated(ctx,radius);
                                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                                    long key=chunkKey(x,z);if(sentChunks.add(key))worldBootstrap.sendSpawnChunk(ctx,x,z);
                                }
                                if(!playerSpawnStatusSent){ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(3));playerSpawnStatusSent=true;}
                                LOG.fine("Streamed flat starter chunks at radius "+radius+" to "+player.displayName());
                            }
                            private long chunkKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
                            @Override public void channelActive(ChannelHandlerContext ctx)throws Exception{
                                packetDispatcher.register(ResourcePackClientResponsePacket.class,
                                        packet -> handleResourcePackResponse(ctx, packet));
                                packetDispatcher.register(RequestChunkRadiusPacket.class,
                                        packet -> handleChunkRadius(ctx, packet));
                                LOG.info("NetherNet channel active: "+ctx.channel().remoteAddress());super.channelActive(ctx);
                            }
                            @Override public void exceptionCaught(ChannelHandlerContext ctx,Throwable cause){
                                LOG.log(Level.WARNING,"NetherNet child channel failed",cause);ctx.close();
                            }
                        });
                    }
                });
        server=bootstrap.bind(address).sync().channel();
        LOG.info("NetherNet bound at "+address+" for Bedrock "+BedrockProtocolProfile.GAME_VERSION
                +" / protocol "+BedrockProtocolProfile.PROTOCOL_VERSION);
    }
    public void awaitClose()throws InterruptedException{
        if(server==null)throw new IllegalStateException("NetherNet has not been bound");
        server.closeFuture().sync();
    }
    @Override public void close(){
        if(!closed.compareAndSet(false,true))return;
        if(server!=null)server.close().syncUninterruptibly();
        boss.shutdownGracefully().syncUninterruptibly();workers.shutdownGracefully().syncUninterruptibly();
    }
}
