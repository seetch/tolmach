package me.seetch.tolmach.store;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lock-free, allocation-free in-memory translation store keyed by Minecraft version and language,
 * supporting custom plugin overlays and the fallback chain requested -> default -> en_us -> key.
 */
public final class InMemoryTranslationStore {

    private final ConcurrentHashMap<MinecraftVersion, ConcurrentHashMap<LanguageId, Map<String, String>>> catalogs =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<LanguageId, ConcurrentHashMap<String, String>> customTranslations =
            new ConcurrentHashMap<>();

    private volatile MinecraftVersion defaultVersion;
    private volatile LanguageId defaultLanguage;

    public InMemoryTranslationStore(MinecraftVersion defaultVersion, LanguageId defaultLanguage) {
        this.defaultVersion = Objects.requireNonNull(defaultVersion, "defaultVersion");
        this.defaultLanguage = Objects.requireNonNull(defaultLanguage, "defaultLanguage");
    }

    public MinecraftVersion defaultVersion() {
        return defaultVersion;
    }

    public LanguageId defaultLanguage() {
        return defaultLanguage;
    }

    public void setDefaultVersion(MinecraftVersion version) {
        this.defaultVersion = Objects.requireNonNull(version, "version");
    }

    public void setDefaultLanguage(LanguageId language) {
        this.defaultLanguage = Objects.requireNonNull(language, "language");
    }

    public void putCatalog(MinecraftVersion version, LanguageId language, Map<String, String> entries) {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(entries, "entries");
        catalogs.computeIfAbsent(version, ignored -> new ConcurrentHashMap<>())
                .put(language, entries);
    }

    public Map<String, String> getCatalog(MinecraftVersion version, LanguageId language) {
        ConcurrentHashMap<LanguageId, Map<String, String>> perVersion = catalogs.get(version);
        return perVersion == null ? null : perVersion.get(language);
    }

    public boolean isLoaded(MinecraftVersion version, LanguageId language) {
        return getCatalog(version, language) != null;
    }

    public Set<LanguageId> loadedLanguages(MinecraftVersion version) {
        ConcurrentHashMap<LanguageId, Map<String, String>> perVersion = catalogs.get(version);
        if (perVersion == null || perVersion.isEmpty()) {
            return Set.of();
        }
        return Collections.unmodifiableSet(Set.copyOf(perVersion.keySet()));
    }

    public void registerCustomTranslation(LanguageId language, String key, String value) {
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        customTranslations.computeIfAbsent(language, ignored -> new ConcurrentHashMap<>())
                .put(key, value);
    }

    public void registerCustomTranslations(LanguageId language, Map<String, String> entries) {
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(entries, "entries");
        if (entries.isEmpty()) {
            return;
        }
        ConcurrentHashMap<String, String> target =
                customTranslations.computeIfAbsent(language, ignored -> new ConcurrentHashMap<>());
        entries.forEach((k, v) -> {
            Objects.requireNonNull(k, "translation key");
            Objects.requireNonNull(v, "translation value");
            target.put(k, v);
        });
    }

    /**
     * Looks up a translation on the default version using the fallback chain without locking, I/O, or allocations.
     */
    public String translate(LanguageId language, String key) {
        return translate(defaultVersion, language, key);
    }

    /**
     * Looks up a translation on the default version and default language.
     */
    public String translate(String key) {
        return translate(defaultVersion, defaultLanguage, key);
    }

    /**
     * Looks up a translation for an explicit version and language using the fallback chain.
     */
    public String translate(MinecraftVersion version, LanguageId language, String key) {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(key, "key");
        String resolved = resolveOrNull(version, language, key);
        return resolved != null ? resolved : key;
    }

    public Optional<String> findTranslation(MinecraftVersion version, LanguageId language, String key) {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(key, "key");
        return Optional.ofNullable(resolveOrNull(version, language, key));
    }

    public Optional<String> findTranslation(LanguageId language, String key) {
        return findTranslation(defaultVersion, language, key);
    }

    private String resolveOrNull(MinecraftVersion version, LanguageId requested, String key) {
        ConcurrentHashMap<LanguageId, Map<String, String>> perVersion = catalogs.get(version);

        String value = lookupSingleLanguage(perVersion, requested, key);
        if (value != null) {
            return value;
        }

        LanguageId fallbackDefault = this.defaultLanguage;
        if (!requested.equals(fallbackDefault)) {
            value = lookupSingleLanguage(perVersion, fallbackDefault, key);
            if (value != null) {
                return value;
            }
        }

        if (!LanguageId.EN_US.equals(requested) && !LanguageId.EN_US.equals(fallbackDefault)) {
            return lookupSingleLanguage(perVersion, LanguageId.EN_US, key);
        }
        return null;
    }

    private String lookupSingleLanguage(
            ConcurrentHashMap<LanguageId, Map<String, String>> perVersion,
            LanguageId language,
            String key
    ) {
        ConcurrentHashMap<String, String> custom = customTranslations.get(language);
        if (custom != null) {
            String customValue = custom.get(key);
            if (customValue != null) {
                return customValue;
            }
        }
        if (perVersion != null) {
            Map<String, String> vanilla = perVersion.get(language);
            if (vanilla != null) {
                return vanilla.get(key);
            }
        }
        return null;
    }
}
