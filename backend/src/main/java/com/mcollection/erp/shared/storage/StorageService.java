package com.mcollection.erp.shared.storage;

import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Local filesystem storage implementation. The interface is the seam for
 * future S3/object-storage backends — callers only ever see keys and streams.
 */
public interface StorageService {

    /** Stores bytes under a new key; returns the key. */
    String store(String prefix, String originalFileName, InputStream data);

    InputStream open(String key);

    void delete(String key);

    boolean exists(String key);
}

@Service
class LocalStorageService implements StorageService {

    private final Path root;

    LocalStorageService(@Value("${mc.storage.local-root}") String rootDir) {
        this.root = Path.of(rootDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create media storage root " + root, e);
        }
    }

    @Override
    public String store(String prefix, String originalFileName, InputStream data) {
        String ext = "";
        int dot = originalFileName.lastIndexOf('.');
        if (dot >= 0 && dot < originalFileName.length() - 1) {
            ext = originalFileName.substring(dot).toLowerCase();
        }
        String key = (prefix + "/" + java.util.UUID.randomUUID() + ext).replaceFirst("^/", "");
        Path target = resolve(key);
        try (data) {
            Files.createDirectories(target.getParent());
            Files.copy(data, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to store object " + key, e);
        }
        return key;
    }

    @Override
    public InputStream open(String key) {
        try {
            return Files.newInputStream(resolve(key));
        } catch (IOException e) {
            throw new ApiExceptions.NotFoundException("Stored object not found");
        }
    }

    @Override
    public void delete(String key) {
        try (Stream<Path> walk = Files.walk(resolve(key), 1)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) { }
            });
        } catch (IOException ignored) { }
    }

    @Override
    public boolean exists(String key) {
        return Files.exists(resolve(key));
    }

    /** Path-traversal guard: resolved key must stay under the storage root. */
    private Path resolve(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root)) {
            throw new ApiExceptions.BadRequestException("Invalid storage key");
        }
        return p;
    }
}
