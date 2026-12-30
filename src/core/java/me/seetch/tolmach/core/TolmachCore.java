package me.seetch.tolmach.core;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.cache.DiskLanguageCache;
import me.seetch.tolmach.parse.StreamingLangParser;
import me.seetch.tolmach.source.HttpTransport;
import me.seetch.tolmach.source.LanguageSource;
import me.seetch.tolmach.source.MinecraftAssetsLanguageSource;
import me.seetch.tolmach.source.MojangLanguageSource;
import me.seetch.tolmach.source.RetryPolicy;
import me.seetch.tolmach.source.SourceFetchResult;
import me.seetch.tolmach.store.InMemoryTranslationStore;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Bukkit-independent translation engine managing version-scoped loading, disk caching,
 * in-flight deduplication, fallback lookup, and resource lifecycle.
 */
public final class TolmachCore implements AutoCloseable {

    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(20);

    private final InMemoryTranslationStore store;
    private final DiskLanguageCache diskCache;
    private final TranslationKeyFilter keyFilter;
    private final List<LanguageSource> sources;
    private final boolean offlineMode;
    private final HttpClient ownedHttpClient;
    private final ExecutorService loaderExecutor;
    private final Logger logger;

    private final ConcurrentHashMap<CatalogKey, CompletableFuture<LoadResult>> inFlight = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private TolmachCore(
            InMemoryTranslationStore store,
            DiskLanguageCache diskCache,
            TranslationKeyFilter keyFilter,
            List<LanguageSource> sources,
            boolean offlineMode,
            HttpClient ownedHttpClient,
            ExecutorService loaderExecutor,
            Logger logger
    ) {
        this.store = store;
        this.diskCache = diskCache;
        this.keyFilter = keyFilter;
        this.sources = List.copyOf(sources);
        this.offlineMode = offlineMode;
        this.ownedHttpClient = ownedHttpClient;
        this.loaderExecutor = loaderExecutor;
        this.logger = logger;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Asynchronously loads the given language for the default version on a virtual thread.
     * Concurrent requests for the same version and language share a single in-flight future.
     */
    public CompletableFuture<LoadResult> loadAsync(LanguageId language) {
        return loadAsync(language, store.defaultVersion());
    }

    /**
     * Asynchronously loads the default language for the default version.
     */
    public CompletableFuture<LoadResult> loadDefaultAsync() {
        return loadAsync(store.defaultLanguage(), store.defaultVersion());
    }

    /**
     * Asynchronously loads a language catalog for a specific Minecraft version.
     */
    public CompletableFuture<LoadResult> loadAsync(LanguageId language, MinecraftVersion version) {
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(version, "version");

        if (closed.get()) {
            return CompletableFuture.completedFuture(new LoadResult.Failure(
                    version, language, LoadResult.FailureReason.CLOSED, "Tolmach instance is closed"));
        }

        Map<String, String> existing = store.getCatalog(version, language);
        if (existing != null) {
            return CompletableFuture.completedFuture(new LoadResult.Loaded(
                    version, language, LoadResult.LoadSource.MEMORY_CACHE, existing.size()));
        }

        CatalogKey key = new CatalogKey(version, language);
        return inFlight.computeIfAbsent(key, ignored -> {
            CompletableFuture<LoadResult> future = new CompletableFuture<>();
            try {
                loaderExecutor.execute(() -> {
                    try {
                        future.complete(performLoad(version, language));
                    } catch (Throwable t) {
                        future.complete(new LoadResult.Failure(
                                version, language, LoadResult.FailureReason.IO_ERROR,
                                "Unexpected error loading " + language + " for " + version, t));
                    } finally {
                        inFlight.remove(key, future);
                    }
                });
            } catch (RuntimeException e) {
                inFlight.remove(key, future);
                future.complete(new LoadResult.Failure(
                        version, language, LoadResult.FailureReason.CLOSED,
                        "Loader executor rejected task: " + e.getMessage(), e));
            }
            return future;
        });
    }

    /**
     * Blocking load helper intended for background threads and tests.
     * Never call from a game tick thread.
     */
    public LoadResult loadSync(LanguageId language, MinecraftVersion version) {
        return loadAsync(language, version).join();
    }

    public LoadResult loadSync(LanguageId language) {
        return loadAsync(language).join();
    }

    private LoadResult performLoad(MinecraftVersion version, LanguageId language) {
        if (closed.get()) {
            return new LoadResult.Failure(
                    version, language, LoadResult.FailureReason.CLOSED, "Tolmach instance is closed");
        }

        Map<String, String> existing = store.getCatalog(version, language);
        if (existing != null) {
            return new LoadResult.Loaded(version, language, LoadResult.LoadSource.MEMORY_CACHE, existing.size());
        }

        if (diskCache != null) {
            DiskLanguageCache.ReadResult diskResult = diskCache.read(version, language, keyFilter);
            if (diskResult instanceof DiskLanguageCache.ReadResult.Hit(Map<String, String> entries)) {
                store.putCatalog(version, language, entries);
                return new LoadResult.Loaded(version, language, LoadResult.LoadSource.DISK_CACHE, entries.size());
            }
            if (diskResult instanceof DiskLanguageCache.ReadResult.Corrupted(Path path, IOException error)) {
                logger.log(Level.WARNING, "Removed corrupted cached language file: " + path, error);
            }
        }

        LoadResult.Failure lastFailure = null;
        boolean skippedNetworkBecauseOffline = false;

        for (LanguageSource source : sources) {
            if (closed.get()) {
                return new LoadResult.Failure(
                        version, language, LoadResult.FailureReason.CLOSED, "Tolmach instance is closed");
            }
            if (offlineMode && source.requiresNetwork()) {
                skippedNetworkBecauseOffline = true;
                continue;
            }

            SourceFetchResult fetched;
            try {
                fetched = source.fetch(version, language);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new LoadResult.Failure(
                        version, language, LoadResult.FailureReason.IO_ERROR,
                        "Interrupted while fetching from " + source.name(), e);
            }

            if (fetched instanceof SourceFetchResult.Found(byte[] jsonBytes, LoadResult.LoadSource loadSource)) {
                Map<String, String> parsed;
                try {
                    parsed = StreamingLangParser.parse(jsonBytes, keyFilter);
                } catch (IOException e) {
                    logger.log(Level.WARNING, "Invalid language JSON from source " + source.name()
                            + " for " + version + "/" + language, e);
                    lastFailure = new LoadResult.Failure(
                            version, language, LoadResult.FailureReason.INVALID_DATA,
                            "Invalid JSON from " + source.name() + ": " + e.getMessage(), e);
                    continue;
                }

                if (diskCache != null && loadSource == LoadResult.LoadSource.NETWORK) {
                    try {
                        diskCache.write(version, language, jsonBytes);
                    } catch (IOException e) {
                        logger.log(Level.WARNING, "Failed to persist language file to disk cache: "
                                + version + "/" + language, e);
                    }
                }

                store.putCatalog(version, language, parsed);
                return new LoadResult.Loaded(version, language, loadSource, parsed.size());
            }

            if (fetched instanceof SourceFetchResult.NotFound(String detail)) {
                if (lastFailure == null) {
                    lastFailure = new LoadResult.Failure(
                            version, language, LoadResult.FailureReason.NOT_FOUND, detail);
                }
            } else if (fetched instanceof SourceFetchResult.Error(
                    LoadResult.FailureReason reason, String detail, Throwable cause)) {
                logger.log(Level.FINE, "Source " + source.name() + " failed for "
                        + version + "/" + language + ": " + detail, cause);
                lastFailure = new LoadResult.Failure(version, language, reason, detail, cause);
            }
        }

        if (skippedNetworkBecauseOffline && lastFailure == null) {
            return new LoadResult.Failure(
                    version, language, LoadResult.FailureReason.OFFLINE,
                    "Offline mode enabled and language " + version + "/" + language + " is not cached");
        }
        return lastFailure != null
                ? lastFailure
                : new LoadResult.Failure(
                        version, language, LoadResult.FailureReason.NOT_FOUND,
                        "No language source could provide " + version + "/" + language);
    }

    public String translate(LanguageId language, String key) {
        return store.translate(language, key);
    }

    public String translate(String key) {
        return store.translate(key);
    }

    public String translate(MinecraftVersion version, LanguageId language, String key) {
        return store.translate(version, language, key);
    }

    public Optional<String> findTranslation(LanguageId language, String key) {
        return store.findTranslation(language, key);
    }

    public Optional<String> findTranslation(MinecraftVersion version, LanguageId language, String key) {
        return store.findTranslation(version, language, key);
    }

    public void registerCustomTranslation(LanguageId language, String key, String value) {
        store.registerCustomTranslation(language, key, value);
    }

    public void registerCustomTranslations(LanguageId language, Map<String, String> entries) {
        store.registerCustomTranslations(language, entries);
    }

    public boolean isLoaded(LanguageId language) {
        return store.isLoaded(store.defaultVersion(), language);
    }

    public boolean isLoaded(LanguageId language, MinecraftVersion version) {
        return store.isLoaded(version, language);
    }

    public Set<LanguageId> loadedLanguages() {
        return store.loadedLanguages(store.defaultVersion());
    }

    public Set<LanguageId> loadedLanguages(MinecraftVersion version) {
        return store.loadedLanguages(version);
    }

    public LanguageId defaultLanguage() {
        return store.defaultLanguage();
    }

    public MinecraftVersion defaultVersion() {
        return store.defaultVersion();
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        loaderExecutor.shutdownNow();
        if (ownedHttpClient != null) {
            ownedHttpClient.close();
        }
    }

    private record CatalogKey(MinecraftVersion version, LanguageId language) {}

    public static final class Builder {

        private Path cacheDirectory;
        private LanguageId defaultLanguage = LanguageId.EN_US;
        private MinecraftVersion defaultVersion = MinecraftVersion.parse("1.21");
        private TranslationKeyFilter keyFilter = TranslationKeyFilter.defaultPrefixes();
        private boolean offlineMode = false;
        private Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;
        private Duration requestTimeout = DEFAULT_REQUEST_TIMEOUT;
        private RetryPolicy retryPolicy = RetryPolicy.DEFAULT;
        private URI mojangManifestUri = MojangLanguageSource.DEFAULT_MANIFEST_URI;
        private URI mojangResourcesBaseUri = MojangLanguageSource.DEFAULT_RESOURCES_BASE_URI;
        private URI assetsMirrorUri = MinecraftAssetsLanguageSource.DEFAULT_BASE_URI;
        private boolean includeDefaultNetworkSources = true;
        private final List<LanguageSource> leadingSources = new ArrayList<>();
        private final List<LanguageSource> trailingSources = new ArrayList<>();
        private final Map<LanguageId, Map<String, String>> customTranslations = new LinkedHashMap<>();
        private Logger logger = Logger.getLogger("Tolmach");

        private Builder() {
        }

        public Builder cacheDirectory(Path cacheDirectory) {
            this.cacheDirectory = cacheDirectory;
            return this;
        }

        public Builder defaultLanguage(LanguageId defaultLanguage) {
            this.defaultLanguage = Objects.requireNonNull(defaultLanguage, "defaultLanguage");
            return this;
        }

        public Builder defaultVersion(MinecraftVersion defaultVersion) {
            this.defaultVersion = Objects.requireNonNull(defaultVersion, "defaultVersion");
            return this;
        }

        public Builder keyFilter(TranslationKeyFilter keyFilter) {
            this.keyFilter = Objects.requireNonNull(keyFilter, "keyFilter");
            return this;
        }

        public Builder offlineMode(boolean offlineMode) {
            this.offlineMode = offlineMode;
            return this;
        }

        public Builder connectTimeout(Duration connectTimeout) {
            this.connectTimeout = Objects.requireNonNull(connectTimeout, "connectTimeout");
            return this;
        }

        public Builder requestTimeout(Duration requestTimeout) {
            this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout");
            return this;
        }

        public Builder retryPolicy(RetryPolicy retryPolicy) {
            this.retryPolicy = Objects.requireNonNull(retryPolicy, "retryPolicy");
            return this;
        }

        public Builder maxRetries(int maxRetries) {
            this.retryPolicy = new RetryPolicy(maxRetries, retryPolicy.baseDelay(), retryPolicy.maxDelay());
            return this;
        }

        public Builder retryBaseDelay(Duration baseDelay) {
            this.retryPolicy = new RetryPolicy(retryPolicy.maxRetries(), baseDelay, retryPolicy.maxDelay());
            return this;
        }

        public Builder mojangMirrors(URI manifestUri, URI resourcesBaseUri) {
            this.mojangManifestUri = Objects.requireNonNull(manifestUri, "manifestUri");
            this.mojangResourcesBaseUri = Objects.requireNonNull(resourcesBaseUri, "resourcesBaseUri");
            return this;
        }

        public Builder assetsMirror(URI baseUri) {
            this.assetsMirrorUri = Objects.requireNonNull(baseUri, "baseUri");
            return this;
        }

        public Builder prependSource(LanguageSource source) {
            this.leadingSources.add(Objects.requireNonNull(source, "source"));
            return this;
        }

        public Builder addSource(LanguageSource source) {
            this.trailingSources.add(Objects.requireNonNull(source, "source"));
            return this;
        }

        public Builder sources(List<LanguageSource> customSources) {
            Objects.requireNonNull(customSources, "customSources");
            this.includeDefaultNetworkSources = false;
            this.leadingSources.clear();
            this.trailingSources.clear();
            this.trailingSources.addAll(customSources);
            return this;
        }

        public Builder customTranslations(LanguageId language, Map<String, String> entries) {
            Objects.requireNonNull(language, "language");
            Objects.requireNonNull(entries, "entries");
            customTranslations.computeIfAbsent(language, ignored -> new LinkedHashMap<>()).putAll(entries);
            return this;
        }

        public Builder logger(Logger logger) {
            this.logger = Objects.requireNonNull(logger, "logger");
            return this;
        }

        public TolmachCore build() {
            InMemoryTranslationStore store = new InMemoryTranslationStore(defaultVersion, defaultLanguage);
            customTranslations.forEach(store::registerCustomTranslations);

            DiskLanguageCache diskCache = cacheDirectory != null ? new DiskLanguageCache(cacheDirectory) : null;

            HttpClient httpClient = null;
            List<LanguageSource> resolvedSources = new ArrayList<>(leadingSources);

            if (includeDefaultNetworkSources) {
                httpClient = HttpClient.newBuilder()
                        .connectTimeout(connectTimeout)
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
                HttpTransport transport = new HttpTransport(httpClient, requestTimeout, retryPolicy);
                resolvedSources.add(new MojangLanguageSource(transport, mojangManifestUri, mojangResourcesBaseUri));
                resolvedSources.add(new MinecraftAssetsLanguageSource(transport, assetsMirrorUri));
            }
            resolvedSources.addAll(trailingSources);

            ExecutorService executor = Executors.newThreadPerTaskExecutor(
                    Thread.ofVirtual().name("tolmach-loader-", 0).factory());

            return new TolmachCore(
                    store,
                    diskCache,
                    keyFilter,
                    Collections.unmodifiableList(resolvedSources),
                    offlineMode,
                    httpClient,
                    executor,
                    logger
            );
        }
    }
}
