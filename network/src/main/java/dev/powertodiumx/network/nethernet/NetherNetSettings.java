package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import dev.powertodiumx.utilities.Preconditions;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;

import java.net.InetSocketAddress;

public record NetherNetSettings(
        InetSocketAddress bindAddress,
        OperatorIdentity identity,
        TokenTrust tokenTrust,
        PongData motd,
        boolean serveHttp,
        boolean requiresTls) {
    public NetherNetSettings {
        Preconditions.requireNonNull(bindAddress, "bindAddress");
        Preconditions.requireNonNull(identity, "identity");
        Preconditions.requireNonNull(tokenTrust, "tokenTrust");
        Preconditions.requireNonNull(motd, "motd");
    }

    public static NetherNetSettings create(InetSocketAddress bindAddress, OperatorIdentity identity) {
        Preconditions.requireNonNull(bindAddress, "bindAddress");
        Preconditions.requireNonNull(identity, "identity");
        PongData motd = new PongData.Builder()
                .setServerName("PowerTodiumX")
                .setProtocol(BedrockProtocol2259.PROTOCOL_VERSION)
                .setVersion(BedrockProtocol2259.MINECRAFT_VERSION)
                .setLevelName("World")
                .setTransportLayer(2)
                .build();
        return new NetherNetSettings(bindAddress, identity, TokenTrust.MINECRAFT_AUTH, motd, true, true);
    }
}
