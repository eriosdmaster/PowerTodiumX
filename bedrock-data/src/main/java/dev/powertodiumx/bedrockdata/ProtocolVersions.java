package dev.powertodiumx.bedrockdata;

public final class ProtocolVersions {
    public static final int BEDROCK_2259 = 2259;
    public static final String MINECRAFT_1_26_70 = "1.26.70";
    public static final String MINECRAFT_1_26_71 = "1.26.71";

    private ProtocolVersions() {
    }

    public static boolean isSupported(int protocolVersion) {
        return protocolVersion == BEDROCK_2259;
    }

    public static boolean isSupportedMinecraftVersion(String version) {
        return MINECRAFT_1_26_70.equals(version) || MINECRAFT_1_26_71.equals(version);
    }
}
