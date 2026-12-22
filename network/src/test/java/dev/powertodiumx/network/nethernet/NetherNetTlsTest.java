package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.bedrockcodec.BedrockPacketCodec;
import dev.powertodiumx.network.SessionManager;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.util.SelfSignedCertificate;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.junit.jupiter.api.Test;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherNetTlsTest {
    @Test
    void servesHttpsWithConfiguredCertificate() throws Exception {
        int port = availablePort();
        SelfSignedCertificate certificate = new SelfSignedCertificate("localhost");
        try {
            SslContext sslContext = SslContextBuilder.forServer(certificate.certificate(), certificate.privateKey()).build();
            NetherNetSettings settings = settings(port, true, sslContext);
            try (NetherNetTransport transport = new NetherNetTransport(settings, new SessionManager(),
                    new BedrockPacketCodec(Bedrock_v2259.CODEC), (session, packet, reliable) -> { })) {
                transport.start();

                HttpsURLConnection connection = (HttpsURLConnection) URI.create("https://localhost:" + port + "/v1/join")
                        .toURL().openConnection();
                connection.setSSLSocketFactory(trustingContext(certificate.cert()).getSocketFactory());
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                assertEquals(200, connection.getResponseCode());
                assertTrue(new String(connection.getInputStream().readAllBytes()).contains("\"protocol\":2259"));
                connection.disconnect();
            }
        } finally {
            certificate.delete();
        }
    }

    @Test
    void refusesToStartRequiredTlsWithoutContext() throws Exception {
        NetherNetSettings settings = settings(availablePort(), true, null);
        try (NetherNetTransport transport = new NetherNetTransport(settings, new SessionManager(),
                new BedrockPacketCodec(Bedrock_v2259.CODEC), (session, packet, reliable) -> { })) {
            assertThrows(IllegalStateException.class, transport::start);
        }
    }

    private static NetherNetSettings settings(int port, boolean requiresTls, SslContext sslContext) throws Exception {
        return new NetherNetSettings(new InetSocketAddress("127.0.0.1", port), OperatorIdentity.generate("loopback.test"),
                TokenTrust.ANY, new PongData.Builder()
                .setServerName("PowerTodiumX")
                .setProtocol(2259)
                .setVersion("1.26.70")
                .setTransportLayer(2)
                .build(), true, requiresTls, sslContext);
    }

    private static int availablePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static SSLContext trustingContext(X509Certificate expected) throws Exception {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                if (chain == null || chain.length == 0 || !expected.equals(chain[0])) {
                    throw new CertificateException("Untrusted certificate");
                }
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[]{expected};
            }
        }}, null);
        return context;
    }
}
