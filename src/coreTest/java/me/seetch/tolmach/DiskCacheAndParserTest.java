package me.seetch.tolmach;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.cache.DiskLanguageCache;
import me.seetch.tolmach.parse.StreamingLangParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiskCacheAndParserTest {

    @TempDir
    Path tempDir;

    @Test
    void isolatesDiskCacheByVersionAndIgnoresLegacyUnversionedFiles() throws IOException {
        // Reproduces bug #3: v1 cached under languages/<lang>.json ignoring version.
        DiskLanguageCache cache = new DiskLanguageCache(tempDir);
        MinecraftVersion v121 = MinecraftVersion.parse("1.21");
        MinecraftVersion v264 = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        // Legacy unversioned 1.x file must not be read blindly.
        Files.writeString(tempDir.resolve("ru_ru.json"), "{\"block.minecraft.stone\":\"Legacy\"}");
        assertInstanceOf(DiskLanguageCache.ReadResult.Miss.class,
                cache.read(v121, ru, TranslationKeyFilter.defaultPrefixes()));

        cache.write(v121, ru, "{\"block.minecraft.stone\":\"Камень 1.21\"}".getBytes(StandardCharsets.UTF_8));
        cache.write(v264, ru, "{\"block.minecraft.stone\":\"Камень 26.4.1\"}".getBytes(StandardCharsets.UTF_8));

        var hit121 = assertInstanceOf(DiskLanguageCache.ReadResult.Hit.class,
                cache.read(v121, ru, TranslationKeyFilter.defaultPrefixes()));
        var hit264 = assertInstanceOf(DiskLanguageCache.ReadResult.Hit.class,
                cache.read(v264, ru, TranslationKeyFilter.defaultPrefixes()));

        assertEquals("Камень 1.21", hit121.entries().get("block.minecraft.stone"));
        assertEquals("Камень 26.4.1", hit264.entries().get("block.minecraft.stone"));
    }

    @Test
    void rejectsMalformedJsonBeforeWritingToDisk() {
        // Reproduces bug #6: invalid/truncated JSON must never be written to cache.
        DiskLanguageCache cache = new DiskLanguageCache(tempDir);
        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        assertThrows(IOException.class, () -> cache.write(version, ru, "{\"block.minecraft.stone\":".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class, () -> cache.write(version, ru, "{}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class, () -> cache.write(version, ru, "{\"block.minecraft.stone\": 123}".getBytes(StandardCharsets.UTF_8)));
        assertFalse(Files.exists(cache.resolvePath(version, ru)));
    }

    @Test
    void deletesCorruptedCachedFileOnRead() throws IOException {
        // Reproduces bug #6: corrupted cached file must be removed so caller can re-download.
        DiskLanguageCache cache = new DiskLanguageCache(tempDir);
        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        Path file = cache.resolvePath(version, ru);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{not-valid-json");

        assertInstanceOf(DiskLanguageCache.ReadResult.Corrupted.class,
                cache.read(version, ru, TranslationKeyFilter.defaultPrefixes()));
        assertFalse(Files.exists(file), "Corrupted cache file must be deleted");
    }

    @Test
    void streamingParserFiltersPrefixesAndProducesImmutableMap() throws IOException {
        String json = """
                {
                  "block.minecraft.stone": "Stone",
                  "item.custommod.wand": "Magic Wand",
                  "effect.minecraft.speed": "Speed",
                  "enchantment.minecraft.sharpness": "Sharpness",
                  "entity.minecraft.zombie": "Zombie",
                  "subtitles.block.anvil.destroy": "Anvil destroyed",
                  "gui.done": "Done"
                }
                """;
        Map<String, String> filtered = StreamingLangParser.parse(
                json.getBytes(StandardCharsets.UTF_8),
                TranslationKeyFilter.defaultPrefixes()
        );

        assertEquals(5, filtered.size());
        assertEquals("Stone", filtered.get("block.minecraft.stone"));
        assertEquals("Magic Wand", filtered.get("item.custommod.wand"));
        assertFalse(filtered.containsKey("subtitles.block.anvil.destroy"));
        assertFalse(filtered.containsKey("gui.done"));
        assertThrows(UnsupportedOperationException.class, () -> filtered.put("a", "b"));

        Map<String, String> all = StreamingLangParser.parse(
                json.getBytes(StandardCharsets.UTF_8),
                TranslationKeyFilter.allowAll()
        );
        assertEquals(7, all.size());
        assertTrue(all.containsKey("gui.done"));
    }
}
