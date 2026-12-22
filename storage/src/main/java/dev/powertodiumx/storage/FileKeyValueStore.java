package dev.powertodiumx.storage;

import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

public final class FileKeyValueStore implements KeyValueStore {
    private final Path path;
    private final Map<String, String> values = new HashMap<>();

    public FileKeyValueStore(Path path) throws IOException {
        this.path = Preconditions.requireNonNull(path, "path").toAbsolutePath();
        if (this.path.getFileName() == null) {
            throw new IllegalArgumentException("path must name a file");
        }
        Files.createDirectories(this.path.getParent());
        if (Files.exists(this.path)) {
            Properties properties = new Properties();
            try (InputStream input = Files.newInputStream(this.path)) {
                properties.load(input);
            }
            for (String key : properties.stringPropertyNames()) {
                values.put(key, properties.getProperty(key));
            }
        }
    }

    @Override
    public synchronized Optional<String> get(String key) {
        Preconditions.requireNotBlank(key, "key");
        return Optional.ofNullable(values.get(key));
    }

    @Override
    public synchronized void put(String key, String value) {
        Preconditions.requireNotBlank(key, "key");
        Preconditions.requireNonNull(value, "value");
        String previous = values.put(key, value);
        try {
            persist();
        } catch (IOException exception) {
            if (previous == null) {
                values.remove(key);
            } else {
                values.put(key, previous);
            }
            throw new UncheckedIOException(exception);
        }
    }

    @Override
    public synchronized boolean remove(String key) {
        Preconditions.requireNotBlank(key, "key");
        if (!values.containsKey(key)) {
            return false;
        }
        String previous = values.remove(key);
        try {
            persist();
        } catch (IOException exception) {
            values.put(key, previous);
            throw new UncheckedIOException(exception);
        }
        return true;
    }

    @Override
    public synchronized boolean contains(String key) {
        Preconditions.requireNotBlank(key, "key");
        return values.containsKey(key);
    }

    @Override
    public synchronized Set<String> keys() {
        return Set.copyOf(values.keySet());
    }

    @Override
    public synchronized int size() {
        return values.size();
    }

    private void persist() throws IOException {
        Properties properties = new Properties();
        properties.putAll(values);
        Path temporary = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) {
                properties.store(output, null);
            }
            try {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
