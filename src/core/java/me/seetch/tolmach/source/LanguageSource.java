package me.seetch.tolmach.source;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;

/**
 * Pluggable source of raw Minecraft language JSON files.
 */
public interface LanguageSource {

    /**
     * Human-readable name of this source for diagnostics and logging.
     */
    String name();

    /**
     * Whether this source performs network I/O and should be skipped when offline mode is enabled.
     */
    default boolean requiresNetwork() {
        return true;
    }

    /**
     * Fetches the raw UTF-8 JSON bytes for the given Minecraft version and language.
     *
     * @param version  target Minecraft version
     * @param language target language
     * @return fetch outcome
     * @throws InterruptedException if the calling thread is interrupted while fetching
     */
    SourceFetchResult fetch(MinecraftVersion version, LanguageId language) throws InterruptedException;
}
