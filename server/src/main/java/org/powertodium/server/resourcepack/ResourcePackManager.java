package org.powertodium.server.resourcepack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.cloudburstmc.protocol.bedrock.data.PackType;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkRequestPacket;
import io.netty.buffer.Unpooled;
import org.yaml.snakeyaml.Yaml;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Loads Bedrock .zip/.mcpack/.mcaddon and unpacked packs, validates manifests,
 * builds the resource/behavior stack and serves bounded chunks to Bedrock clients.
 */
public final class ResourcePackManager {
    private static final Logger LOG = Logger.getLogger("PowerTodiumX/ResourcePacks");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_CHUNK_SIZE = 256 * 1024;
    private final Map<UUID, Pack> byId = new LinkedHashMap<>();
    private final List<Pack> resourcePacks = new ArrayList<>();
    private final List<Pack> behaviorPacks = new ArrayList<>();
    private final int chunkSize;
    private final boolean requiredOverride;
    private volatile boolean required;
    private final Path resourceDirectory;
    private final Path behaviorDirectory;
    private final Path configFile;
    private volatile String cdnBaseUrl = "";
    private volatile String cdnBind = "127.0.0.1";
    private volatile int cdnPort;
    private final Map<UUID, String> sourceNames = new HashMap<>();

    public record Pack(UUID id, String name, String version, byte[] content, byte[] sha256,
                       String subPackName, String contentKey, List<UUID> dependencies,
                       boolean scripts, boolean raytracing, boolean addonPack, PackType type, String cdnUrl) {
        public long size() { return content.length; }
        public int chunkCount(int size) { return (content.length + size - 1) / size; }
        public byte[] chunk(int index, int size) {
            if (index < 0 || index >= chunkCount(size)) throw new IllegalArgumentException("Invalid resource-pack chunk " + index);
            int offset = Math.multiplyExact(index, size);
            return Arrays.copyOfRange(content, offset, Math.min(content.length, offset + size));
        }
    }

    public ResourcePackManager(Path directory) throws IOException { this(directory, null, DEFAULT_CHUNK_SIZE, false); }
    public ResourcePackManager(Path directory, int chunkSize, boolean required) throws IOException { this(directory, null, chunkSize, required); }
    public ResourcePackManager(Path resourceDirectory, Path behaviorDirectory, int chunkSize, boolean required) throws IOException {
        if (chunkSize < 1024 || chunkSize > 1024 * 1024) throw new IllegalArgumentException("Resource-pack chunk size must be 1 KiB..1 MiB");
        this.chunkSize = chunkSize;
        this.requiredOverride = required;
        this.resourceDirectory = resourceDirectory.toAbsolutePath().normalize();
        this.behaviorDirectory = behaviorDirectory == null ? null : behaviorDirectory.toAbsolutePath().normalize();
        Files.createDirectories(this.resourceDirectory);
        this.configFile = this.resourceDirectory.resolve("resource_packs.yml");
        if (!Files.exists(configFile)) Files.writeString(configFile,
                "# PowerTodiumX resource pack configuration\nforce_resources: false\nresource_stack: []\nbehavior_stack: []\nsubpacks: {}\ncdn_url: \"\"\ncdn_bind: 127.0.0.1\ncdn_port: 0\n");
        reload();
    }

    /** Reloads packs from disk. Existing client sessions keep their already-negotiated stack. */
    public synchronized int reload() throws IOException {
        byId.clear();
        resourcePacks.clear();
        behaviorPacks.clear();
        sourceNames.clear();
        Object parsed;
        try (var input = Files.newInputStream(configFile)) { parsed = new Yaml().load(input); }
        Map<?, ?> config = parsed instanceof Map<?, ?> map ? map : Map.of();
        this.required = requiredOverride || Boolean.TRUE.equals(config.get("force_resources"));
        this.cdnBaseUrl = String.valueOf(config.containsKey("cdn_url") ? config.get("cdn_url") : "").trim().replaceAll("/+$", "");
        this.cdnBind = String.valueOf(config.containsKey("cdn_bind") ? config.get("cdn_bind") : "127.0.0.1");
        Object port = config.get("cdn_port");
        this.cdnPort = port instanceof Number n ? n.intValue() : 0;
        if (cdnPort < 0 || cdnPort > 65535) throw new IOException("cdn_port must be 0..65535");
        if (!cdnBaseUrl.isBlank() && !cdnBaseUrl.matches("https?://[^\\s]+")) throw new IOException("cdn_url must be an http(s) URL");
        loadDirectory(resourceDirectory);
        if (behaviorDirectory != null && !behaviorDirectory.equals(resourceDirectory)) loadDirectory(behaviorDirectory);
        applyConfiguredOrder(config);
        orderByDependencies();
        applyCdnUrls();
        LOG.info("Resource packs reloaded: resource=" + resourcePacks.size() + ", behavior=" + behaviorPacks.size()
                + ", chunkSize=" + chunkSize + ", required=" + this.required + ", CDN=" + (cdnBaseUrl.isBlank() ? "disabled" : cdnBaseUrl));
        return byId.size();
    }

    public String cdnBind() { return cdnBind; }
    public int cdnPort() { return cdnPort; }
    public String cdnBaseUrl() { return cdnBaseUrl; }

    private void loadDirectory(Path directory) throws IOException {
        Files.createDirectories(directory);
        List<Path> files;
        try (var stream = Files.list(directory)) { files = stream.sorted().toList(); }
        for (Path path : files) {
            String filename = path.getFileName().toString().toLowerCase(Locale.ROOT);
            if (Files.isDirectory(path)) {
                if (Files.isRegularFile(path.resolve("manifest.json"))) loadAndRegister(zipDirectory(path), path.getFileName().toString());
            } else if (filename.endsWith(".zip") || filename.endsWith(".mcpack")) {
                loadAndRegister(Files.readAllBytes(path), path.getFileName().toString());
            } else if (filename.endsWith(".mcaddon")) {
                loadMcAddon(Files.readAllBytes(path), path.getFileName().toString());
            }
        }
    }

    private void loadMcAddon(byte[] archive, String source) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".mcpack")) {
                    loadAndRegister(zip.readAllBytes(), source + "!" + entry.getName());
                }
            }
        } catch (Exception e) { LOG.warning("Could not read addon container " + source + ": " + e.getMessage()); }
    }

    private void loadAndRegister(byte[] bytes, String source) {
        try {
            Map<String, byte[]> entries = unzip(bytes);
            byte[] manifestBytes = entries.get("manifest.json");
            if (manifestBytes == null) {
                String prefix = commonRoot(entries.keySet());
                if (prefix != null) {
                    Map<String, byte[]> normalized = new HashMap<>();
                    for (var entry : entries.entrySet()) if (entry.getKey().startsWith(prefix)) normalized.put(entry.getKey().substring(prefix.length()), entry.getValue());
                    entries = normalized;
                    manifestBytes = entries.get("manifest.json");
                    if (manifestBytes != null) bytes = zipEntries(entries);
                }
            }
            if (manifestBytes == null) throw new IllegalArgumentException("manifest.json is missing");
            JsonNode root = JSON.readTree(manifestBytes);
            JsonNode header = root.path("header");
            UUID id = UUID.fromString(header.path("uuid").asText());
            String name = header.path("name").asText(source);
            String version = version(header.path("version"));
            if (version.isBlank()) throw new IllegalArgumentException("header.version is missing");
            boolean behavior = false, scripts = false, raytracing = false;
            for (JsonNode module : root.path("modules")) {
                String type = module.path("type").asText("").toLowerCase(Locale.ROOT);
                if (type.equals("data") || type.equals("script") || type.equals("javascript")) behavior = true;
                if (type.equals("script") || type.equals("javascript")) scripts = true;
            }
            for (JsonNode capability : root.path("capabilities")) if (capability.asText().equalsIgnoreCase("raytraced")) raytracing = true;
            List<UUID> dependencies = new ArrayList<>();
            for (JsonNode dependency : root.path("dependencies")) {
                try { if (dependency.hasNonNull("uuid")) dependencies.add(UUID.fromString(dependency.path("uuid").asText())); }
                catch (IllegalArgumentException ignored) { LOG.warning("Ignoring invalid pack dependency in " + source); }
            }
            String contentKey = "";
            Path keyFile = Path.of(source + ".key");
            if (Files.isRegularFile(keyFile)) {
                contentKey = Files.readString(keyFile).strip();
                if (contentKey.getBytes(java.nio.charset.StandardCharsets.UTF_8).length != 32) throw new IllegalArgumentException("pack key must be exactly 32 bytes");
            }
            Pack pack = new Pack(id, name, version, bytes, MessageDigest.getInstance("SHA-256").digest(bytes),
                    "", contentKey, List.copyOf(dependencies), scripts, raytracing, source.contains("!"),
                    behavior ? PackType.BEHAVIOR : PackType.RESOURCES, "");
            Pack previous = byId.putIfAbsent(id, pack);
            if (previous != null) throw new IllegalArgumentException("duplicate UUID " + id + " (already " + previous.name() + ")");
            sourceNames.put(id, Path.of(source.contains("!") ? source.substring(source.lastIndexOf('!') + 1) : source).getFileName().toString());
            (behavior ? behaviorPacks : resourcePacks).add(pack);
            LOG.info("Loaded " + pack.type() + " pack " + name + " " + version + " (" + bytes.length + " bytes) from " + source);
        } catch (Exception e) { LOG.warning("Skipping invalid pack " + source + ": " + e.getMessage()); }
    }

    private void applyConfiguredOrder(Map<?, ?> config) {
        reorder(resourcePacks, config.get("resource_stack"));
        reorder(behaviorPacks, config.get("behavior_stack"));
        Object subpacks = config.get("subpacks");
        if (subpacks instanceof Map<?, ?> selected) {
            for (var entry : selected.entrySet()) {
                String source = String.valueOf(entry.getKey());
                String selectedName = String.valueOf(entry.getValue());
                for (int i = 0; i < resourcePacks.size(); i++) {
                    Pack pack = resourcePacks.get(i);
                    if (sourceNames.getOrDefault(pack.id(), "").equalsIgnoreCase(source)) replacePack(pack, selectedName);
                }
                for (int i = 0; i < behaviorPacks.size(); i++) {
                    Pack pack = behaviorPacks.get(i);
                    if (sourceNames.getOrDefault(pack.id(), "").equalsIgnoreCase(source)) replacePack(pack, selectedName);
                }
            }
        }
    }

    private void replacePack(Pack old, String subPackName) {
        Pack updated = new Pack(old.id(), old.name(), old.version(), old.content(), old.sha256(),
                subPackName, old.contentKey(), old.dependencies(), old.scripts(), old.raytracing(),
                old.addonPack(), old.type(), old.cdnUrl());
        byId.put(updated.id(), updated);
        List<Pack> list = updated.type() == PackType.BEHAVIOR ? behaviorPacks : resourcePacks;
        int index = list.indexOf(old);
        if (index >= 0) list.set(index, updated);
    }

    private void applyCdnUrls() {
        if (cdnBaseUrl.isBlank()) return;
        for (Pack pack : new ArrayList<>(byId.values())) {
            String url = cdnBaseUrl + "/packs/" + pack.id() + "/" + pack.version();
            Pack updated = new Pack(pack.id(), pack.name(), pack.version(), pack.content(), pack.sha256(),
                    pack.subPackName(), pack.contentKey(), pack.dependencies(), pack.scripts(), pack.raytracing(),
                    pack.addonPack(), pack.type(), url);
            byId.put(updated.id(), updated);
            List<Pack> list = updated.type() == PackType.BEHAVIOR ? behaviorPacks : resourcePacks;
            int index = -1;
            for (int i = 0; i < list.size(); i++) if (list.get(i).id().equals(updated.id())) { index = i; break; }
            if (index >= 0) list.set(index, updated);
        }
    }

    private void reorder(List<Pack> packs, Object configured) {
        if (!(configured instanceof List<?> names) || names.isEmpty()) return;
        List<Pack> ordered = new ArrayList<>();
        Set<UUID> used = new HashSet<>();
        for (Object name : names) {
            String requested = String.valueOf(name);
            for (Pack pack : packs) {
                if (!used.contains(pack.id()) && (sourceNames.getOrDefault(pack.id(), "").equalsIgnoreCase(requested)
                        || pack.id().toString().equalsIgnoreCase(requested))) {
                    ordered.add(pack); used.add(pack.id());
                }
            }
        }
        for (Pack pack : packs) if (used.add(pack.id())) ordered.add(pack);
        packs.clear(); packs.addAll(ordered);
    }

    private void orderByDependencies() {
        List<Pack> all = new ArrayList<>(behaviorPacks); all.addAll(resourcePacks);
        List<Pack> ordered = new ArrayList<>();
        Set<UUID> visited = new HashSet<>(), visiting = new HashSet<>();
        for (Pack pack : all) visit(pack, visited, visiting, ordered);
        behaviorPacks.clear(); resourcePacks.clear();
        for (Pack pack : ordered) (pack.type() == PackType.BEHAVIOR ? behaviorPacks : resourcePacks).add(pack);
    }

    private void visit(Pack pack, Set<UUID> visited, Set<UUID> visiting, List<Pack> ordered) {
        if (visited.contains(pack.id()) || !visiting.add(pack.id())) return;
        for (UUID dependency : pack.dependencies()) {
            Pack requiredPack = byId.get(dependency);
            if (requiredPack != null) visit(requiredPack, visited, visiting, ordered);
        }
        visiting.remove(pack.id());
        if (visited.add(pack.id())) ordered.add(pack);
    }

    private static byte[] zipEntries(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (var entry : new TreeMap<>(entries).entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private static String version(JsonNode node) {
        if (node.isArray()) return node.path(0).asInt(0) + "." + node.path(1).asInt(0) + "." + node.path(2).asInt(0);
        return node.asText("");
    }

    private static String commonRoot(Set<String> names) {
        String prefix = null;
        for (String name : names) {
            int slash = name.indexOf('/');
            if (slash < 0) return null;
            String candidate = name.substring(0, slash + 1);
            if (prefix == null) prefix = candidate;
            else if (!prefix.equals(candidate)) return null;
        }
        return prefix;
    }

    private static Map<String, byte[]> unzip(byte[] bytes) throws IOException {
        Map<String, byte[]> result = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory()) result.put(entry.getName(), zip.readAllBytes());
            }
        }
        return result;
    }

    private static byte[] zipDirectory(Path root) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output); var paths = Files.walk(root)) {
            for (Path file : paths.filter(Files::isRegularFile).sorted().toList()) {
                String name = root.relativize(file).toString().replace('\\', '/');
                zip.putNextEntry(new ZipEntry(name));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    public synchronized List<Pack> resourcePacks() { return List.copyOf(resourcePacks); }
    public synchronized List<Pack> behaviorPacks() { return List.copyOf(behaviorPacks); }
    public synchronized Collection<Pack> allPacks() { List<Pack> all = new ArrayList<>(behaviorPacks); all.addAll(resourcePacks); return List.copyOf(all); }
    public synchronized Pack get(UUID id) { return byId.get(id); }
    public int chunkSize() { return chunkSize; }
    public boolean required() { return required; }

    public synchronized ResourcePackChunkDataPacket createChunk(ResourcePackChunkRequestPacket request) {
        Pack pack = byId.get(request.getPackId());
        if (pack == null || !pack.version().equals(request.getPackVersion())) throw new IllegalArgumentException("Unknown resource pack/version requested");
        byte[] data = pack.chunk(request.getChunk(), chunkSize);
        ResourcePackChunkDataPacket packet = new ResourcePackChunkDataPacket();
        packet.setPackId(pack.id());
        packet.setPackVersion(pack.version());
        packet.setChunkID(request.getChunk());
        packet.setByteOffset((long) request.getChunk() * chunkSize);
        packet.setChunkData(Unpooled.wrappedBuffer(data));
        return packet;
    }

    public synchronized Pack packFromClientId(String value) {
        if (value == null) return null;
        int separator = value.indexOf('_');
        String id = separator < 0 ? value : value.substring(0, separator);
        try { return byId.get(UUID.fromString(id)); } catch (IllegalArgumentException e) { return null; }
    }
}
