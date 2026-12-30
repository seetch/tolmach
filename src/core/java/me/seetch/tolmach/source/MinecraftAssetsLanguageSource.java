package me.seetch.tolmach.source;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import me.seetch.tolmach.api.MinecraftVersion;

import java.net.URI;
import java.util.Objects;

/**
 * Fallback LanguageSource backed by InventivetalentDev/minecraft-assets or a compatible mirror.
 */
public final class MinecraftAssetsLanguageSource implements LanguageSource {

    public static final URI DEFAULT_BASE_URI =
            URI.create("https://raw.githubusercontent.com/InventivetalentDev/minecraft-assets/");

    private final HttpTransport transport;
    private final String baseUrl;

    public MinecraftAssetsLanguageSource(HttpTransport transport) {
        this(transport, DEFAULT_BASE_URI);
    }

    public MinecraftAssetsLanguageSource(HttpTransport transport, URI baseUri) {
        this.transport = Objects.requireNonNull(transport, "transport");
        String raw = Objects.requireNonNull(baseUri, "baseUri").toString();
        this.baseUrl = raw.endsWith("/") ? raw : raw + "/";
    }

    @Override
    public String name() {
        return "minecraft-assets";
    }

    @Override
    public SourceFetchResult fetch(MinecraftVersion version, LanguageId language) throws InterruptedException {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(language, "language");

        URI target = URI.create(baseUrl + version.canonical() + "/assets/minecraft/lang/" + language.code() + ".json");
        HttpTransport.HttpResult result = transport.getBytes(target, null);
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
}
