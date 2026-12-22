package dev.powertodiumx.pluginloader;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public final class PluginManifestReader {
    public static final String FILE_NAME = "plugin.json";

    private PluginManifestReader() {
    }

    public static List<PluginManifest> discover(Path root) throws IOException {
        Preconditions.requireNonNull(root, "root");
        if (Files.notExists(root)) {
            return List.of();
        }
        if (!Files.isDirectory(root)) {
            throw new IOException("Plugin root is not a directory: " + root);
        }
        List<Path> manifests;
        try (Stream<Path> paths = Files.list(root)) {
            manifests = paths.filter(Files::isDirectory)
                    .map(directory -> directory.resolve(FILE_NAME))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
        }
        List<PluginManifest> result = new ArrayList<>();
        for (Path manifest : manifests) {
            result.add(read(manifest));
        }
        return List.copyOf(result);
    }

    public static PluginManifest read(Path manifestPath) throws IOException {
        Preconditions.requireNonNull(manifestPath, "manifestPath");
        JsonObject json = JsonParser.parseString(Files.readString(manifestPath)).getAsJsonObject();
        String name = requiredString(json, "name");
        String version = requiredString(json, "version");
        String mainClass = requiredString(json, "main");
        String apiVersion = requiredString(json, "api");
        List<String> depends = new ArrayList<>();
        if (json.has("depends")) {
            JsonArray array = json.getAsJsonArray("depends");
            array.forEach(element -> depends.add(element.getAsString()));
        }
        Path directory = manifestPath.toAbsolutePath().getParent();
        Path jar = findJar(directory, json);
        return new PluginManifest(name, version, mainClass, apiVersion, depends, directory, jar);
    }

    private static String requiredString(JsonObject json, String field) {
        if (!json.has(field) || !json.get(field).isJsonPrimitive()) {
            throw new IllegalArgumentException("Missing manifest field: " + field);
        }
        return Preconditions.requireNotBlank(json.get(field).getAsString(), field);
    }

    private static Path findJar(Path directory, JsonObject json) throws IOException {
        if (json.has("jar")) {
            Path jar = directory.resolve(json.get("jar").getAsString()).normalize();
            if (!jar.startsWith(directory) || !Files.isRegularFile(jar)) {
                throw new IOException("Plugin JAR not found: " + jar);
            }
            return jar;
        }
        try (Stream<Path> paths = Files.list(directory)) {
            List<Path> jars = paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .toList();
            if (jars.size() != 1) {
                throw new IOException("Expected exactly one plugin JAR in " + directory + ", found " + jars.size());
            }
            return jars.get(0);
        }
    }
}
