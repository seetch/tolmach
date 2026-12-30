package me.seetch.tolmach.examples;

import me.seetch.tolmach.Tolmach;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.TranslationKeyFilter;
import org.bukkit.plugin.Plugin;

import java.net.URI;
import java.time.Duration;
import java.util.List;

public final class OfflineAndMirrorsExample {

    private OfflineAndMirrorsExample() {
    }

    public static Tolmach createOfflineInstance(Plugin plugin) {
        return Tolmach.builder(plugin)
                .defaultLanguage(LanguageId.of("ru_ru"))
                .offlineMode(true)
                .build();
    }

    public static Tolmach createCustomMirrorInstance(Plugin plugin) {
        return Tolmach.builder(plugin)
                .defaultLanguage(LanguageId.of("de_de"))
                .keyFilter(TranslationKeyFilter.prefixes(List.of("block.", "item.", "entity.")))
                .connectTimeout(Duration.ofSeconds(5))
                .requestTimeout(Duration.ofSeconds(15))
                .maxRetries(3)
                .retryBaseDelay(Duration.ofMillis(300))
                .mojangMirrors(
                        URI.create("https://mirror.example.com/mc/version_manifest_v2.json"),
                        URI.create("https://mirror.example.com/mc/resources/")
                )
                .assetsMirror(URI.create("https://mirror.example.com/minecraft-assets/"))
                .build();
    }
}
