package me.seetch.tolmach.source;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import me.seetch.tolmach.api.MinecraftVersion;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Loads en_us translations directly from the running Minecraft server jar resource
 * (assets/minecraft/lang/en_us.json) without network access.
 */
public final class ServerResourceLanguageSource implements LanguageSource {

    public static final String EN_US_RESOURCE_PATH = "assets/minecraft/lang/en_us.json";

    private final MinecraftVersion serverVersion;
    private final Supplier<InputStream> streamSupplier;

    public ServerResourceLanguageSource(MinecraftVersion serverVersion, ClassLoader classLoader) {
        this(serverVersion, () -> Objects.requireNonNull(classLoader, "classLoader")
                .getResourceAsStream(EN_US_RESOURCE_PATH));
    }

    public ServerResourceLanguageSource(MinecraftVersion serverVersion, Supplier<InputStream> streamSupplier) {
        this.serverVersion = serverVersion;
        this.streamSupplier = Objects.requireNonNull(streamSupplier, "streamSupplier");
    }

    @Override
    public String name() {
        return "server-resource";
    }

    @Override
    public boolean requiresNetwork() {
        return false;
    }

    @Override
    public SourceFetchResult fetch(MinecraftVersion version, LanguageId language) {
        if (!LanguageId.EN_US.equals(language)) {
            return new SourceFetchResult.NotFound("Server resource only provides en_us");
        }
        if (serverVersion != null && !serverVersion.equals(version)) {
            return new SourceFetchResult.NotFound(
                    "Server resource matches " + serverVersion + ", not requested " + version);
        }
        try (InputStream stream = streamSupplier.get()) {
            if (stream == null) {
                return new SourceFetchResult.NotFound("Resource not found: " + EN_US_RESOURCE_PATH);
            }
            byte[] bytes = stream.readAllBytes();
            return new SourceFetchResult.Found(bytes, LoadResult.LoadSource.SERVER_RESOURCE);
        } catch (IOException e) {
            return new SourceFetchResult.Error(
                    LoadResult.FailureReason.IO_ERROR,
                    "Failed to read server resource " + EN_US_RESOURCE_PATH + ": " + e.getMessage(),
                    e
            );
        }
    }
}
