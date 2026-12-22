package dev.powertodiumx.phpruntime;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

final class PhpPluginManifestReader {
    private PhpPluginManifestReader() {
    }

    static List<PhpPluginManifest> discover(Path root) throws IOException {
        if (Files.notExists(root)) {
            return List.of();
        }
        if (!Files.isDirectory(root)) {
            throw new IOException("PHP plugin root is not a directory: " + root);
        }
        List<Path> manifests;
        try (Stream<Path> paths = Files.list(root)) {
            manifests = paths.filter(Files::isDirectory)
                    .map(path -> path.resolve("plugin.json"))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
        }
        List<PhpPluginManifest> result = new ArrayList<>();
        for (Path manifest : manifests) {
            result.add(read(manifest));
        }
        return List.copyOf(result);
    }

    private static PhpPluginManifest read(Path path) throws IOException {
        JsonObject json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        String name = required(json, "name");
        String version = required(json, "version");
        String api = required(json, "api");
        String main = required(json, "main");
        List<String> depends = new ArrayList<>();
        if (json.has("depends")) {
            JsonArray array = json.getAsJsonArray("depends");
            array.forEach(element -> depends.add(element.getAsString()));
        }
        Path directory = path.toAbsolutePath().getParent().normalize();
        Path mainFile = directory.resolve(main).normalize();
        if (!mainFile.startsWith(directory) || !Files.isRegularFile(mainFile)) {
            throw new IOException("PHP plugin main file not found: " + mainFile);
        }
        String className = json.has("class") ? json.get("class").getAsString() : null;
        return new PhpPluginManifest(name, version, api, depends, directory, mainFile, className);
    }

    private static String required(JsonObject json, String field) {
        if (!json.has(field) || !json.get(field).isJsonPrimitive()
                || json.get(field).getAsString().isBlank()) {
            throw new IllegalArgumentException("Missing PHP plugin manifest field: " + field);
        }
        return json.get(field).getAsString();
    }
}
