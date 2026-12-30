package me.seetch.tolmach.source;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import me.seetch.tolmach.api.MinecraftVersion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Primary LanguageSource resolving language assets through Mojang's official metadata pipeline
 * (version_manifest_v2 -> version json -> asset index -> hashed object) with SHA-1 verification.
 */
public final class MojangLanguageSource implements LanguageSource {

    public static final URI DEFAULT_MANIFEST_URI =
            URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    public static final URI DEFAULT_RESOURCES_BASE_URI =
            URI.create("https://resources.download.minecraft.net/");

    private static final String LANG_PREFIX = "minecraft/lang/";
    private static final String LANG_SUFFIX = ".json";

    private final HttpTransport transport;
    private final URI manifestUri;
    private final String resourcesBaseUrl;

    private volatile Map<String, VersionRef> manifestCache;
    private final ConcurrentHashMap<MinecraftVersion, Map<String, String>> assetIndexCache = new ConcurrentHashMap<>();

    public MojangLanguageSource(HttpTransport transport) {
        this(transport, DEFAULT_MANIFEST_URI, DEFAULT_RESOURCES_BASE_URI);
    }

    public MojangLanguageSource(HttpTransport transport, URI manifestUri, URI resourcesBaseUri) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.manifestUri = Objects.requireNonNull(manifestUri, "manifestUri");
        String base = Objects.requireNonNull(resourcesBaseUri, "resourcesBaseUri").toString();
        this.resourcesBaseUrl = base.endsWith("/") ? base : base + "/";
    }

    @Override
    public String name() {
        return "mojang";
    }

    @Override
    public SourceFetchResult fetch(MinecraftVersion version, LanguageId language) throws InterruptedException {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(language, "language");

        Map<String, String> langHashes = assetIndexCache.get(version);
        if (langHashes == null) {
            AssetIndexLookup lookup = loadAssetIndexForVersion(version);
            if (lookup instanceof AssetIndexLookup.NotFound(String detail)) {
                return new SourceFetchResult.NotFound(detail);
            }
            if (lookup instanceof AssetIndexLookup.Error(
                    LoadResult.FailureReason reason, String detail, Throwable cause)) {
                return new SourceFetchResult.Error(reason, detail, cause);
            }
            langHashes = ((AssetIndexLookup.Ready) lookup).hashes();
            assetIndexCache.put(version, langHashes);
        }

        String hash = langHashes.get(language.code());
        if (hash == null || hash.length() < 2) {
            return new SourceFetchResult.NotFound(
                    "Language " + language + " is not present in Mojang asset index for " + version);
        }

        URI objectUri = URI.create(resourcesBaseUrl + hash.substring(0, 2) + "/" + hash);
        HttpTransport.HttpResult result = transport.getBytes(objectUri, hash);
        return switch (result) {
            case HttpTransport.HttpResult.Ok(byte[] body) ->
                    new SourceFetchResult.Found(body, LoadResult.LoadSource.NETWORK);
            case HttpTransport.HttpResult.NotFound(String detail) ->
                    new SourceFetchResult.NotFound(detail);
            case HttpTransport.HttpResult.Failure(
                    LoadResult.FailureReason reason, String detail, Throwable cause) ->
                    new SourceFetchResult.Error(reason, detail, cause);
        };
    }

    private AssetIndexLookup loadAssetIndexForVersion(MinecraftVersion version) throws InterruptedException {
        Map<String, VersionRef> manifest = manifestCache;
        VersionRef versionRef = manifest == null ? null : manifest.get(version.canonical());

        if (versionRef == null) {
            HttpTransport.HttpResult manifestResult = transport.getBytes(manifestUri, null);
            switch (manifestResult) {
                case HttpTransport.HttpResult.Ok(byte[] body) -> {
                    try {
                        manifest = parseManifest(body);
                        manifestCache = manifest;
                    } catch (IOException e) {
                        return new AssetIndexLookup.Error(
                                LoadResult.FailureReason.INVALID_DATA,
                                "Invalid Mojang version manifest: " + e.getMessage(),
                                e
                        );
                    }
                }
                case HttpTransport.HttpResult.NotFound(String detail) -> {
                    return new AssetIndexLookup.NotFound(detail);
                }
                case HttpTransport.HttpResult.Failure(
                        LoadResult.FailureReason reason, String detail, Throwable cause) -> {
                    return new AssetIndexLookup.Error(reason, detail, cause);
                }
            }
            versionRef = manifest.get(version.canonical());
        }

        if (versionRef == null) {
            return new AssetIndexLookup.NotFound("Version " + version + " not found in Mojang manifest");
        }

        HttpTransport.HttpResult versionJsonResult = transport.getBytes(URI.create(versionRef.url()), versionRef.sha1());
        AssetIndexRef assetIndexRef;
        switch (versionJsonResult) {
            case HttpTransport.HttpResult.Ok(byte[] body) -> {
                try {
                    assetIndexRef = parseAssetIndexRef(body);
                } catch (IOException e) {
                    return new AssetIndexLookup.Error(
                            LoadResult.FailureReason.INVALID_DATA,
                            "Invalid Mojang version metadata for " + version + ": " + e.getMessage(),
                            e
                    );
                }
            }
            case HttpTransport.HttpResult.NotFound(String detail) -> {
                return new AssetIndexLookup.NotFound(detail);
            }
            case HttpTransport.HttpResult.Failure(
                    LoadResult.FailureReason reason, String detail, Throwable cause) -> {
                return new AssetIndexLookup.Error(reason, detail, cause);
            }
        }

        if (assetIndexRef == null || assetIndexRef.url() == null) {
            return new AssetIndexLookup.Error(
                    LoadResult.FailureReason.INVALID_DATA,
                    "Missing assetIndex in Mojang metadata for " + version,
                    null
            );
        }

        HttpTransport.HttpResult indexResult = transport.getBytes(URI.create(assetIndexRef.url()), assetIndexRef.sha1());
        return switch (indexResult) {
            case HttpTransport.HttpResult.Ok(byte[] body) -> {
                try {
                    yield new AssetIndexLookup.Ready(parseLanguageHashes(body));
                } catch (IOException e) {
                    yield new AssetIndexLookup.Error(
                            LoadResult.FailureReason.INVALID_DATA,
                            "Invalid Mojang asset index for " + version + ": " + e.getMessage(),
                            e
                    );
                }
            }
            case HttpTransport.HttpResult.NotFound(String detail) ->
                    new AssetIndexLookup.NotFound(detail);
            case HttpTransport.HttpResult.Failure(
                    LoadResult.FailureReason reason, String detail, Throwable cause) ->
                    new AssetIndexLookup.Error(reason, detail, cause);
        };
    }

    private static Map<String, VersionRef> parseManifest(byte[] body) throws IOException {
        Map<String, VersionRef> versions = new HashMap<>(1024);
        try (JsonReader reader = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(body), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if ("versions".equals(name)) {
                    reader.beginArray();
                    while (reader.hasNext()) {
                        String id = null;
                        String url = null;
                        String sha1 = null;
                        reader.beginObject();
                        while (reader.hasNext()) {
                            String field = reader.nextName();
                            switch (field) {
                                case "id" -> id = reader.nextString();
                                case "url" -> url = reader.nextString();
                                case "sha1" -> sha1 = reader.nextString();
                                default -> reader.skipValue();
                            }
                        }
                        reader.endObject();
                        if (id != null && url != null) {
                            versions.put(id, new VersionRef(url, sha1));
                        }
                    }
                    reader.endArray();
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        } catch (IllegalStateException e) {
            throw new IOException("Malformed manifest JSON", e);
        }
        return Map.copyOf(versions);
    }

    private static AssetIndexRef parseAssetIndexRef(byte[] body) throws IOException {
        try (JsonReader reader = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(body), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if ("assetIndex".equals(name)) {
                    String url = null;
                    String sha1 = null;
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String field = reader.nextName();
                        switch (field) {
                            case "url" -> url = reader.nextString();
                            case "sha1" -> sha1 = reader.nextString();
                            default -> reader.skipValue();
                        }
                    }
                    reader.endObject();
                    return new AssetIndexRef(url, sha1);
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        } catch (IllegalStateException e) {
            throw new IOException("Malformed version JSON", e);
        }
        return null;
    }

    private static Map<String, String> parseLanguageHashes(byte[] body) throws IOException {
        Map<String, String> langHashes = new HashMap<>(256);
        try (JsonReader reader = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(body), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if ("objects".equals(name)) {
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String assetKey = reader.nextName();
                        if (assetKey.startsWith(LANG_PREFIX) && assetKey.endsWith(LANG_SUFFIX)) {
                            String code = assetKey.substring(
                                    LANG_PREFIX.length(),
                                    assetKey.length() - LANG_SUFFIX.length()
                            );
                            String hash = null;
                            reader.beginObject();
                            while (reader.hasNext()) {
                                String field = reader.nextName();
                                if ("hash".equals(field) && reader.peek() == JsonToken.STRING) {
                                    hash = reader.nextString();
                                } else {
                                    reader.skipValue();
                                }
                            }
                            reader.endObject();
                            if (hash != null && !hash.isEmpty()) {
                                langHashes.put(code, hash);
                            }
                        } else {
                            reader.skipValue();
                        }
                    }
                    reader.endObject();
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        } catch (IllegalStateException e) {
            throw new IOException("Malformed asset index JSON", e);
        }
        return Map.copyOf(langHashes);
    }

    private record VersionRef(String url, String sha1) {}

    private record AssetIndexRef(String url, String sha1) {}

    private sealed interface AssetIndexLookup
            permits AssetIndexLookup.Ready, AssetIndexLookup.NotFound, AssetIndexLookup.Error {
        record Ready(Map<String, String> hashes) implements AssetIndexLookup {}
        record NotFound(String detail) implements AssetIndexLookup {}
        record Error(LoadResult.FailureReason reason, String detail, Throwable cause) implements AssetIndexLookup {}
    }
}
