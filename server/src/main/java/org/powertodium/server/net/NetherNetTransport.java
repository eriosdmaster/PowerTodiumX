package org.powertodium.server.net;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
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
import org.powertodium.server.auth.BedrockLegacyChainAuthenticator;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** NetherNet listener with the Bedrock pre-login negotiation and strict legacy-chain authentication. */
public final class NetherNetTransport implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger("PowerTodiumX/NetherNet");
    private final NioEventLoopGroup boss=new NioEventLoopGroup(1);
    private final NioEventLoopGroup workers=new NioEventLoopGroup();
    private final AtomicBoolean closed=new AtomicBoolean();
    private final BedrockLegacyChainAuthenticator authenticator=new BedrockLegacyChainAuthenticator();
    private Channel server;

    public void bind(InetSocketAddress address,String name,int maxPlayers,java.nio.file.Path identityPem) throws Exception {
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

                            @Override protected void channelRead0(io.netty.channel.ChannelHandlerContext ctx,ByteBuf packet) {
                                try {
                                    int id=BedrockPacketHeader.readPacketIdAndAdvance(packet);
                                    if (id==193) {
                                        handleNetworkSettingsRequest(ctx,packet);
                                    } else if (id==1) {
                                        handleLogin(ctx,packet);
                                    } else {
                                        String type=BedrockProtocolProfile.PacketIds.CORE_NAMES.getOrDefault(id,"UnknownPacket");
                                        LOG.fine("Ignoring packet before login: id="+id+" ("+type+")");
                                    }
                                } catch (Exception failure) {
                                    LOG.log(Level.WARNING,"Bedrock pre-login packet rejected",failure);
                                    ctx.writeAndFlush(BedrockPacketWriter.disconnect("Invalid login packet."));
                                    ctx.close();
                                }
                            }

                            private void handleNetworkSettingsRequest(io.netty.channel.ChannelHandlerContext ctx,ByteBuf body) {
                                if (networkSettingsSent || body.readableBytes()!=4) {
                                    throw new IllegalArgumentException("Invalid or repeated RequestNetworkSettingsPacket");
                                }
                                int protocol=body.readInt();
                                if (protocol!=BedrockProtocolProfile.PROTOCOL_VERSION) {
                                    ctx.writeAndFlush(BedrockPacketWriter.playStatus(2));
                                    ctx.close();
                                    return;
                                }
                                networkSettingsSent=true;
                                ctx.writeAndFlush(BedrockPacketWriter.networkSettings());
                                LOG.fine("Sent NetworkSettingsPacket for protocol "+protocol);
                            }

                            private void handleLogin(io.netty.channel.ChannelHandlerContext ctx,ByteBuf body) throws Exception {
                                if (!networkSettingsSent || loginSeen) {
                                    throw new IllegalArgumentException("Login arrived before NetworkSettings or was repeated");
                                }
                                loginSeen=true;
                                ByteBuffer payload=body.nioBuffer(body.readerIndex(),body.readableBytes());
                                LoginPacketDecoder.LoginPacket login=LoginPacketDecoder.decode(payload);
                                if (login.clientProtocol()!=BedrockProtocolProfile.PROTOCOL_VERSION) {
                                    ctx.writeAndFlush(BedrockPacketWriter.playStatus(2));
                                    ctx.close();
                                    return;
                                }
                                BedrockLegacyChainAuthenticator.AuthenticatedIdentity player=authenticator.authenticate(login.request());
                                LOG.info("Xbox Live identity verified: "+player.displayName()+" (XUID "+player.xuid()+")");
                                // Do not claim a successful join yet: the encrypted session handshake and
                                // gameplay packet codecs are the next implementation stage.
                                ctx.writeAndFlush(BedrockPacketWriter.disconnect(
                                        "Authentication verified, but encrypted gameplay sessions are not enabled in this build."));
                                ctx.close();
                            }

                            @Override public void channelActive(io.netty.channel.ChannelHandlerContext ctx) throws Exception {
                                LOG.info("NetherNet channels active: "+ctx.channel().remoteAddress());
                                super.channelActive(ctx);
                            }
                            @Override public void exceptionCaught(io.netty.channel.ChannelHandlerContext ctx,Throwable cause) {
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
