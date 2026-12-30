package me.seetch.tolmach.api;

import java.util.Objects;

/**
 * Outcome of loading a translation catalog for a specific Minecraft version and language.
 */
public sealed interface LoadResult permits LoadResult.Loaded, LoadResult.Failure {

    MinecraftVersion version();

    LanguageId language();

    default boolean isSuccess() {
        return this instanceof Loaded;
    }

    enum LoadSource {
        MEMORY_CACHE,
        DISK_CACHE,
        SERVER_RESOURCE,
        NETWORK
    }

    enum FailureReason {
        NOT_FOUND,
        OFFLINE,
        INVALID_DATA,
        CHECKSUM_MISMATCH,
        IO_ERROR,
        CLOSED
    }

    record Loaded(
            MinecraftVersion version,
            LanguageId language,
            LoadSource source,
            int entryCount
    ) implements LoadResult {
        public Loaded {
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(language, "language");
            Objects.requireNonNull(source, "source");
        }
    }

    record Failure(
            MinecraftVersion version,
            LanguageId language,
            FailureReason reason,
            String message,
            Throwable cause
    ) implements LoadResult {
        public Failure {
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(language, "language");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(message, "message");
        }

        public Failure(MinecraftVersion version, LanguageId language, FailureReason reason, String message) {
            this(version, language, reason, message, null);
        }
    }
}
