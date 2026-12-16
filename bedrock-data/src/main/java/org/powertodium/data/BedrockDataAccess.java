package org.powertodium.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;

/**
 * Read-only access to the exact files exported by BedrockExtractor.
 * Only manifest-listed assets are exposed, and their SHA-256 is checked again
 * when opened so a file changed after startup cannot silently enter the runtime.
 */
public final class BedrockDataAccess {
    private final GameDataSet dataSet;
    private final ObjectMapper mapper;

    public BedrockDataAccess(GameDataSet dataSet) {
        this(dataSet, new ObjectMapper());
    }

    BedrockDataAccess(GameDataSet dataSet, ObjectMapper mapper) {
        this.dataSet = dataSet;
        this.mapper = mapper;
    }

    /** Names are the original release asset names, sorted for stable diagnostics. */
    public Set<String> assetNames() {
        return Set.copyOf(new TreeSet<>(dataSet.sha256().keySet()));
    }

    public boolean hasAsset(String name) {
        return dataSet.sha256().containsKey(name);
    }

    /**
     * Parses a JSON or JSON.GZ BedrockExtractor asset. NBT and other binary
     * assets remain available through openAsset() for their respective codecs.
     */
    public JsonNode readJson(String name) throws IOException {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (!lower.endsWith(".json") && !lower.endsWith(".json.gz")) {
            throw new IllegalArgumentException("Not a JSON asset: " + name);
        }
        try (InputStream raw = openAsset(name);
             InputStream input = lower.endsWith(".gz") ? new GZIPInputStream(raw) : raw) {
            return mapper.readTree(input);
        }
    }

    /** Opens a verified release asset as a stream. Caller must close it. */
    public InputStream openAsset(String name) throws IOException {
        String expected = dataSet.sha256().get(name);
        if (expected == null) throw new IOException("Asset is not listed in BedrockExtractor manifest: " + name);
        Path path = dataSet.directory().resolve(name).normalize();
        if (!path.startsWith(dataSet.directory())) throw new IOException("Asset path escapes data directory: " + name);
        if (!Files.isRegularFile(path)) throw new IOException("Missing BedrockExtractor asset: " + name);
        String actual = sha256(path);
        if (!actual.equalsIgnoreCase(expected)) throw new IOException("SHA-256 mismatch after startup: " + name);
        return Files.newInputStream(path);
    }

    private static String sha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(path)) {
                byte[] buffer = new byte[16_384];
                int count;
                while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("JVM does not provide SHA-256", impossible);
        }
    }
}
