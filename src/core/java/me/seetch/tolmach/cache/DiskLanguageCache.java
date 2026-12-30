package me.seetch.tolmach.cache;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.parse.StreamingLangParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Objects;

/**
 * Version-scoped on-disk cache storing validated Minecraft language JSON files under version/language.json.
 */
public final class DiskLanguageCache {

    private final Path rootDirectory;

    public DiskLanguageCache(Path rootDirectory) {
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory").toAbsolutePath().normalize();
    }

    public Path rootDirectory() {
        return rootDirectory;
    }

    /**
     * Resolves the cache file path for a version and language pair, rejecting paths outside rootDirectory.
     */
    public Path resolvePath(MinecraftVersion version, LanguageId language) {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(language, "language");
        Path resolved = rootDirectory
                .resolve(version.canonical())
                .resolve(language.code() + ".json")
                .normalize();
        if (!resolved.startsWith(rootDirectory)) {
            throw new IllegalArgumentException("Resolved cache path escapes root directory: " + resolved);
        }
        return resolved;
    }

    /**
     * Reads and parses a cached language file if present. When the file exists but cannot be
     * parsed as valid JSON, it is deleted so the caller can fetch a fresh copy.
     */
    public ReadResult read(MinecraftVersion version, LanguageId language, TranslationKeyFilter filter) {
        Path file = resolvePath(version, language);
        if (!Files.isRegularFile(file)) {
            return new ReadResult.Miss();
        }
        try (InputStream in = Files.newInputStream(file)) {
            Map<String, String> parsed = StreamingLangParser.parse(in, filter);
            return new ReadResult.Hit(parsed);
        } catch (IOException e) {
            deleteQuietly(file);
            return new ReadResult.Corrupted(file, e);
        }
    }

    /**
     * Validates rawJson and atomically writes it into the versioned cache directory.
     */
    public Path write(MinecraftVersion version, LanguageId language, byte[] rawJson) throws IOException {
        StreamingLangParser.validate(rawJson);

        Path target = resolvePath(version, language);
        Path parent = target.getParent();
        Files.createDirectories(parent);

        Path temp = Files.createTempFile(parent, language.code() + "-", ".tmp");
        try {
            Files.write(temp, rawJson);
            moveAtomically(temp, target);
            return target;
        } finally {
            deleteQuietly(temp);
        }
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
        }
    }

    public sealed interface ReadResult permits ReadResult.Hit, ReadResult.Miss, ReadResult.Corrupted {
        record Hit(Map<String, String> entries) implements ReadResult {}
        record Miss() implements ReadResult {}
        record Corrupted(Path path, IOException error) implements ReadResult {}
    }
}
