package me.seetch.tolmach.bench;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.parse.StreamingLangParser;
import me.seetch.tolmach.store.InMemoryTranslationStore;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@State(Scope.Benchmark)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
@Fork(1)
public class TolmachBenchmark {

    private static final String[] SAMPLE_ENUM_NAMES = {
            "STONE", "DIAMOND_SWORD", "OAK_LOG", "NETHERITE_CHESTPLATE",
            "ENDER_PEARL", "REDSTONE_TORCH", "OBSIDIAN", "GOLDEN_APPLE"
    };
    private static final boolean[] SAMPLE_IS_BLOCK = {
            true, false, true, false, false, true, true, false
    };
    private static final String[] PRECOMPUTED_KEYS = {
            "block.minecraft.stone", "item.minecraft.diamond_sword", "block.minecraft.oak_log",
            "item.minecraft.netherite_chestplate", "item.minecraft.ender_pearl",
            "block.minecraft.redstone_torch", "block.minecraft.obsidian", "item.minecraft.golden_apple"
    };

    private byte[] ruJsonBytes;
    private Gson gson;
    private Map<String, JsonObject> v1LoadedLanguages;
    private InMemoryTranslationStore v2FilteredStore;
    private InMemoryTranslationStore v2FullStore;
    private LanguageId ruId;
    private int cursor;

    @Setup(Level.Trial)
    public void setup() throws IOException {
        Path dataFile = Path.of(System.getProperty("tolmach.bench.langFile", "build/data/ru_ru.json"));
        this.ruJsonBytes = Files.readAllBytes(dataFile);
        this.gson = new Gson();
        this.ruId = LanguageId.of("ru_ru");

        JsonObject v1Json = gson.fromJson(
                new InputStreamReader(new ByteArrayInputStream(ruJsonBytes), StandardCharsets.UTF_8),
                JsonObject.class
        );
        this.v1LoadedLanguages = new ConcurrentHashMap<>();
        this.v1LoadedLanguages.put("ru_ru", v1Json);

        MinecraftVersion version = MinecraftVersion.parse("26.4.1");

        Map<String, String> filtered = StreamingLangParser.parse(ruJsonBytes, TranslationKeyFilter.defaultPrefixes());
        this.v2FilteredStore = new InMemoryTranslationStore(version, ruId);
        this.v2FilteredStore.putCatalog(version, ruId, filtered);

        Map<String, String> full = StreamingLangParser.parse(ruJsonBytes, TranslationKeyFilter.allowAll());
        this.v2FullStore = new InMemoryTranslationStore(version, ruId);
        this.v2FullStore.putCatalog(version, ruId, full);
    }

    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.NANOSECONDS)
    public String lookupBeforeV1() {
        int i = (cursor++) & 7;
        String key = (SAMPLE_IS_BLOCK[i] ? "block.minecraft." : "item.minecraft.")
                + SAMPLE_ENUM_NAMES[i].toLowerCase(Locale.ROOT);
        String code = "ru_ru".toLowerCase(Locale.ROOT);
        JsonObject langJson = v1LoadedLanguages.get(code);
        if (langJson != null && langJson.has(key)) {
            return langJson.get(key).getAsString();
        }
        return key;
    }

    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.NANOSECONDS)
    public String lookupAfterV2Filtered() {
        int i = (cursor++) & 7;
        return v2FilteredStore.translate(ruId, PRECOMPUTED_KEYS[i]);
    }

    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.NANOSECONDS)
    public String lookupAfterV2Full() {
        int i = (cursor++) & 7;
        return v2FullStore.translate(ruId, PRECOMPUTED_KEYS[i]);
    }

    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.MILLISECONDS)
    public JsonObject parseBeforeV1() {
        return gson.fromJson(
                new InputStreamReader(new ByteArrayInputStream(ruJsonBytes), StandardCharsets.UTF_8),
                JsonObject.class
        );
    }

    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.MILLISECONDS)
    public Map<String, String> parseAfterV2Filtered() throws IOException {
        return StreamingLangParser.parse(ruJsonBytes, TranslationKeyFilter.defaultPrefixes());
    }

    @Benchmark
    @BenchmarkMode(Mode.AverageTime)
    @OutputTimeUnit(TimeUnit.MILLISECONDS)
    public Map<String, String> parseAfterV2Full() throws IOException {
        return StreamingLangParser.parse(ruJsonBytes, TranslationKeyFilter.allowAll());
    }
}
