package org.powertodium.server.net;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChildChannel;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.powertodium.protocol.BedrockPacketHeader;
import org.powertodium.protocol.BedrockPacketWriter;
import org.powertodium.protocol.BedrockProtocolProfile;
import org.powertodium.protocol.LoginPacketDecoder;
import org.powertodium.server.auth.BedrockEncryptionSession;
import org.powertodium.server.auth.BedrockLegacyChainAuthenticator;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** NetherNet listener with Bedrock network negotiation, login verification and encrypted handshake. */
public final class NetherNetTransport implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX/NetherNet");
    private final NioEventLoopGroup boss=new NioEventLoopGroup(1);
    private final NioEventLoopGroup workers=new NioEventLoopGroup();
    private final AtomicBoolean closed=new AtomicBoolean();
    private final BedrockLegacyChainAuthenticator authenticator=new BedrockLegacyChainAuthenticator();
    private Channel server;

    public void bind(InetSocketAddress address,String name,int maxPlayers,Path identityPem) throws Exception {
        OperatorIdentity identity=OperatorIdentity.fromPemOrCreate(identityPem.toFile(),"PowerTodiumX");
        PongData status=new PongData.Builder().setServerName(name)
                .setProtocol(BedrockProtocolProfile.PROTOCOL_VERSION)
                .setVersion(BedrockProtocolProfile.GAME_VERSION).setLevelName("Bedrock level")
                .setGameType(0).setPlayerCount(0).setMaxPlayerCount(maxPlayers)
                .setTransportLayer(2).setConnectionType(4).setOnlineAuth(true).build();
        NetherNetHTTPServerSignaling signaling=new NetherNetHTTPServerSignaling.Builder()
                .setIdentity(identity).setMotd(status)
                .setMaxConnectionsPerAddress(Math.max(8,maxPlayers*2)).build();

        ServerBootstrap bootstrap=new ServerBootstrap().group(boss,workers)
                .channelFactory(NetherNetChannelFactory.server(signaling))
                .childHandler(new ChannelInitializer<NetherNetChildChannel>() {
                    @Override protected void initChannel(NetherNetChildChannel ch) {
                        ch.pipeline().addLast("bedrock-ingress",new SimpleChannelInboundHandler<ByteBuf>() {
                            private boolean networkSettingsSent;
                            private boolean loginSeen;
                            private boolean encryptionReady;
                            private BedrockLegacyChainAuthenticator.AuthenticatedIdentity player;

                            @Override protected void channelRead0(ChannelHandlerContext ctx,ByteBuf packet) {
                                try {
                                    int id=BedrockPacketHeader.readPacketIdAndAdvance(packet);
                                    if (id==193) handleNetworkSettingsRequest(ctx,packet);
                                    else if (id==1) handleLogin(ctx,packet);
                                    else if (id==4) handleClientHandshake(ctx,packet);
                                    else LOG.fine("Ignoring pre-game packet id="+id);
                                } catch (Exception failure) {
                                    LOG.log(Level.WARNING,"Bedrock packet rejected",failure);
                                    ctx.channel().writeAndFlush(BedrockPacketWriter.disconnect("Invalid or unsupported login packet."));
                                    ctx.close();
                                }
                            }

                            private void handleNetworkSettingsRequest(ChannelHandlerContext ctx,ByteBuf body) {
                                if (networkSettingsSent || body.readableBytes()!=4) {
                                    throw new IllegalArgumentException("Invalid or repeated RequestNetworkSettingsPacket");
                                }
                                int protocol=body.readInt();
                                if (protocol!=BedrockProtocolProfile.PROTOCOL_VERSION) {
                                    ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(2));
                                    ctx.close();
                                    return;
                                }
                                networkSettingsSent=true;
                                ctx.channel().writeAndFlush(BedrockPacketWriter.networkSettings());
                                LOG.fine("Sent Bedrock 1.26.70 NetworkSettingsPacket");
                            }

                            private void handleLogin(ChannelHandlerContext ctx,ByteBuf body) throws Exception {
                                if (!networkSettingsSent || loginSeen) {
                                    throw new IllegalArgumentException("Login arrived before NetworkSettings or was repeated");
                                }
                                loginSeen=true;
                                byte[] payloadBytes=new byte[body.readableBytes()];
                                body.readBytes(payloadBytes);
                                LoginPacketDecoder.LoginPacket login=LoginPacketDecoder.decode(ByteBuffer.wrap(payloadBytes));
                                if (login.clientProtocol()!=BedrockProtocolProfile.PROTOCOL_VERSION) {
                                    ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(2));
                                    ctx.close();
                                    return;
                                }
                                player=authenticator.authenticate(login.request());
                                LOG.info("Verified Xbox Live identity: "+player.displayName()+" (XUID "+player.xuid()+")");

                                BedrockEncryptionSession encryption=new BedrockEncryptionSession();
                                ByteBuf handshake=encryption.createHandshakePacket();
                                ctx.channel().writeAndFlush(handshake).addListener(future -> {
                                    if (!future.isSuccess()) {
                                        LOG.log(Level.WARNING,"Failed to send ServerToClientHandshake",future.cause());
                                        ctx.close();
                                        return;
                                    }
                                    try {
                                        encryption.install(ctx,player.publicKey());
                                        encryptionReady=true;
                                        LOG.info("ECDH P-384 and AES-256-CFB8 enabled for "+player.displayName());
                                    } catch (Exception cryptoFailure) {
                                        LOG.log(Level.WARNING,"Could not initialise Bedrock encryption",cryptoFailure);
                                        ctx.close();
                                    }
                                });
                            }

                            private void handleClientHandshake(ChannelHandlerContext ctx,ByteBuf body) {
                                if (!loginSeen || !encryptionReady || player==null || body.isReadable()) {
                                    throw new IllegalArgumentException("Unexpected ClientToServerHandshakePacket");
                                }
                                ctx.channel().writeAndFlush(BedrockPacketWriter.playStatus(0));
                                LOG.info("Encrypted login handshake completed for "+player.displayName()
                                        +"; resource-pack and world-start sequence remains to be implemented.");
                            }

                            @Override public void channelActive(ChannelHandlerContext ctx) throws Exception {
                                LOG.info("NetherNet channel active: "+ctx.channel().remoteAddress());
                                super.channelActive(ctx);
                            }

                            @Override public void exceptionCaught(ChannelHandlerContext ctx,Throwable cause) {
                                LOG.log(Level.WARNING,"NetherNet child channel failed",cause);
                                ctx.close();
                            }
                        });
                    }
                });
        server=bootstrap.bind(address).sync().channel();
        LOG.info("NetherNet bound at "+address+" for Bedrock "+BedrockProtocolProfile.GAME_VERSION
                +" / protocol "+BedrockProtocolProfile.PROTOCOL_VERSION);
    }

    public void awaitClose() throws InterruptedException {
        if(server==null) throw new IllegalStateException("NetherNet has not been bound");
        server.closeFuture().sync();
    }

    @Override public void close() {
        if(!closed.compareAndSet(false,true)) return;
        if(server!=null) server.close().syncUninterruptibly();
        boss.shutdownGracefully().syncUninterruptibly();
        workers.shutdownGracefully().syncUninterruptibly();
    }
}
