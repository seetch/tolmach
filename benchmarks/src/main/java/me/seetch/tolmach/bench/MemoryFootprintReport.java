package me.seetch.tolmach.bench;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.parse.StreamingLangParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Measures retained heap memory per loaded language catalog by retaining N independent copies
 * and computing the stabilized used-heap delta after GC.
 */
public final class MemoryFootprintReport {

    private static final int COPIES = 20;

    public static void main(String[] args) throws Exception {
        Path dataFile = Path.of(args.length > 0 ? args[0] : "build/data/ru_ru.json");
        byte[] rawBytes = Files.readAllBytes(dataFile);
        Gson gson = new Gson();

        JsonObject sampleV1 = gson.fromJson(
                new InputStreamReader(new ByteArrayInputStream(rawBytes), StandardCharsets.UTF_8),
                JsonObject.class
        );
        Map<String, String> sampleV2All = StreamingLangParser.parse(rawBytes, TranslationKeyFilter.allowAll());
        Map<String, String> sampleV2Filtered = StreamingLangParser.parse(rawBytes, TranslationKeyFilter.defaultPrefixes());

        long v1Bytes = measureRetainedPerCopy(() -> gson.fromJson(
                new InputStreamReader(new ByteArrayInputStream(rawBytes), StandardCharsets.UTF_8),
                JsonObject.class
        ));
        long v2AllBytes = measureRetainedPerCopy(() -> parseUnchecked(rawBytes, TranslationKeyFilter.allowAll()));
        long v2FilteredBytes = measureRetainedPerCopy(() -> parseUnchecked(rawBytes, TranslationKeyFilter.defaultPrefixes()));

        System.out.printf(Locale.ROOT, "Input file: %s (%d bytes)%n", dataFile.getFileName(), rawBytes.length);
        System.out.printf(Locale.ROOT, "Before (v1 JsonObject, %d entries):          %,d bytes (%.2f KiB)%n",
                sampleV1.size(), v1Bytes, v1Bytes / 1024.0);
        System.out.printf(Locale.ROOT, "After  (v2 Map allowAll, %d entries):        %,d bytes (%.2f KiB)%n",
                sampleV2All.size(), v2AllBytes, v2AllBytes / 1024.0);
        System.out.printf(Locale.ROOT, "After  (v2 Map defaultPrefixes, %d entries): %,d bytes (%.2f KiB)%n",
                sampleV2Filtered.size(), v2FilteredBytes, v2FilteredBytes / 1024.0);
    }

    private static Map<String, String> parseUnchecked(byte[] rawBytes, TranslationKeyFilter filter) {
        try {
            return StreamingLangParser.parse(rawBytes, filter);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static long measureRetainedPerCopy(Supplier<Object> factory) throws InterruptedException {
        forceGc();
        long before = usedHeap();
        List<Object> retained = new ArrayList<>(COPIES);
        for (int i = 0; i < COPIES; i++) {
            retained.add(factory.get());
        }
        forceGc();
        long after = usedHeap();
        // Keep list strongly reachable until after measurement.
        if (retained.size() != COPIES) {
            throw new AssertionError();
        }
        return Math.max(0L, (after - before) / COPIES);
    }

    private static void forceGc() throws InterruptedException {
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(60);
        }
    }

    private static long usedHeap() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }
}
