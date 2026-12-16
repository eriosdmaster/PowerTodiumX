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

/** Verified read-only access to assets restored to their manifest paths. */
public final class BedrockDataAccess {
    private final GameDataSet dataSet;
    private final ObjectMapper mapper;

    public BedrockDataAccess(GameDataSet dataSet) { this(dataSet, new ObjectMapper()); }
    BedrockDataAccess(GameDataSet dataSet, ObjectMapper mapper) {
        this.dataSet = dataSet;
        this.mapper = mapper;
    }

    public Set<String> assetNames() { return Set.copyOf(new TreeSet<>(dataSet.sha256().keySet())); }

    public boolean hasAsset(String name) {
        return findManifestKey(name) != null;
    }

    public JsonNode readJson(String name) throws IOException {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (!lower.endsWith(".json") && !lower.endsWith(".json.gz"))
            throw new IllegalArgumentException("Not a JSON asset: " + name);
        try (InputStream raw = openAsset(name);
             InputStream input = lower.endsWith(".gz") ? new GZIPInputStream(raw) : raw) {
            return mapper.readTree(input);
        }
    }

    public InputStream openAsset(String name) throws IOException {
        String key = findManifestKey(name);
        if (key == null) throw new IOException("Asset is not listed in BedrockExtractor manifest: " + name);
        Path path = dataSet.directory().resolve(key).normalize();
        if (!path.startsWith(dataSet.directory())) throw new IOException("Asset path escapes data directory: " + key);
        if (!Files.isRegularFile(path)) throw new IOException("Missing BedrockExtractor asset: " + key);
        String actual = sha256(path);
        if (!actual.equalsIgnoreCase(dataSet.sha256().get(key)))
            throw new IOException("SHA-256 mismatch after startup: " + key);
        return Files.newInputStream(path);
    }

    private String findManifestKey(String name) {
        if (dataSet.sha256().containsKey(name)) return name;
        String match = null;
        for (String key : dataSet.sha256().keySet()) {
            if (key.endsWith("/" + name)) {
                if (match != null) return null;
                match = key;
            }
        }
        return match;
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