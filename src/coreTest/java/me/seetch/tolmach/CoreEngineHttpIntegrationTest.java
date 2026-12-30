package me.seetch.tolmach;

import com.sun.net.httpserver.HttpServer;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.core.TolmachCore;
import me.seetch.tolmach.source.HttpTransport;
import me.seetch.tolmach.source.RetryPolicy;
import me.seetch.tolmach.source.ServerResourceLanguageSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreEngineHttpIntegrationTest {

    @TempDir
    Path tempDir;

    private HttpServer server;
    private URI baseUri;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void registerMojangEndpoints(
            String versionId,
            Map<String, byte[]> langPayloads,
            AtomicInteger assetRequestCounter,
            boolean corruptAssetPayload,
            long delayMillis
    ) {
        StringBuilder objectsJson = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, byte[]> entry : langPayloads.entrySet()) {
            String lang = entry.getKey();
            byte[] payload = entry.getValue();
            String sha1 = HttpTransport.sha1Hex(payload);
            if (!first) {
                objectsJson.append(',');
            }
            first = false;
            objectsJson.append("\"minecraft/lang/").append(lang).append(".json\":{")
                    .append("\"hash\":\"").append(sha1).append("\",")
                    .append("\"size\":").append(payload.length).append('}');

            String objectPath = "/resources/" + sha1.substring(0, 2) + "/" + sha1;
            server.createContext(objectPath, exchange -> {
                if (assetRequestCounter != null) {
                    assetRequestCounter.incrementAndGet();
                }
                if (delayMillis > 0) {
                    try {
                        Thread.sleep(delayMillis);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
                byte[] responseBody = corruptAssetPayload
                        ? "{\"block.minecraft.stone\":\"tampered\"}".getBytes(StandardCharsets.UTF_8)
                        : payload;
                sendBytes(exchange, 200, responseBody);
            });
        }
        objectsJson.append('}');

        byte[] indexBytes = ("{\"objects\":" + objectsJson + "}").getBytes(StandardCharsets.UTF_8);
        String indexSha1 = HttpTransport.sha1Hex(indexBytes);
        String indexUrl = baseUri + "/index/" + versionId + ".json";
        server.createContext("/index/" + versionId + ".json", exchange -> sendBytes(exchange, 200, indexBytes));

        byte[] versionBytes = ("{\"id\":\"" + versionId + "\",\"assetIndex\":{\"url\":\""
                + indexUrl + "\",\"sha1\":\"" + indexSha1 + "\"}}").getBytes(StandardCharsets.UTF_8);
        String versionSha1 = HttpTransport.sha1Hex(versionBytes);
        String versionUrl = baseUri + "/versions/" + versionId + ".json";
        server.createContext("/versions/" + versionId + ".json", exchange -> sendBytes(exchange, 200, versionBytes));

        byte[] manifestBytes = ("{\"versions\":[{\"id\":\"" + versionId + "\",\"url\":\""
                + versionUrl + "\",\"sha1\":\"" + versionSha1 + "\"}]}").getBytes(StandardCharsets.UTF_8);
        server.createContext("/manifest.json", exchange -> sendBytes(exchange, 200, manifestBytes));
    }

    private static void sendBytes(com.sun.net.httpserver.HttpExchange exchange, int code, byte[] body) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(code, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    @Test
    void loadsFromMojangPipelineWithSha1AndCachesToDisk() {
        byte[] ruJson = """
                {
                  "block.minecraft.stone": "Камень",
                  "item.minecraft.diamond_sword": "Алмазный меч",
                  "gui.done": "Готово"
                }
                """.getBytes(StandardCharsets.UTF_8);
        AtomicInteger requests = new AtomicInteger();
        registerMojangEndpoints("26.4.1", Map.of("ru_ru", ruJson), requests, false, 0);

        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        try (TolmachCore core = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(version)
                .defaultLanguage(ru)
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            LoadResult first = core.loadSync(ru, version);
            var loaded = assertInstanceOf(LoadResult.Loaded.class, first);
            assertEquals(LoadResult.LoadSource.NETWORK, loaded.source());
            assertEquals(2, loaded.entryCount());
            assertEquals("Камень", core.translate(ru, "block.minecraft.stone"));
            assertEquals(1, requests.get());

            LoadResult second = core.loadSync(ru, version);
            assertEquals(LoadResult.LoadSource.MEMORY_CACHE,
                    assertInstanceOf(LoadResult.Loaded.class, second).source());
            assertEquals(1, requests.get());
        }

        // New instance in offline mode must read from disk cache without hitting network.
        try (TolmachCore offline = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(version)
                .defaultLanguage(ru)
                .offlineMode(true)
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            LoadResult fromDisk = offline.loadSync(ru, version);
            assertEquals(LoadResult.LoadSource.DISK_CACHE,
                    assertInstanceOf(LoadResult.Loaded.class, fromDisk).source());
            assertEquals("Алмазный меч", offline.translate(ru, "item.minecraft.diamond_sword"));
            assertEquals(1, requests.get());

            LoadResult uncached = offline.loadSync(LanguageId.of("de_de"), version);
            assertEquals(LoadResult.FailureReason.OFFLINE,
                    assertInstanceOf(LoadResult.Failure.class, uncached).reason());
        }
    }

    @Test
    void detectsSha1MismatchAndFallsBackToMinecraftAssetsMirror() {
        byte[] ruJson = "{\"block.minecraft.stone\":\"Камень\"}".getBytes(StandardCharsets.UTF_8);
        registerMojangEndpoints("26.4.1", Map.of("ru_ru", ruJson), null, true, 0);

        byte[] fallbackJson = "{\"block.minecraft.stone\":\"Камень (mirror)\"}".getBytes(StandardCharsets.UTF_8);
        server.createContext("/assets/26.4.1/assets/minecraft/lang/ru_ru.json",
                exchange -> sendBytes(exchange, 200, fallbackJson));

        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        try (TolmachCore core = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(version)
                .maxRetries(0)
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            LoadResult result = core.loadSync(ru, version);
            assertTrue(result.isSuccess());
            assertEquals("Камень (mirror)", core.translate(ru, "block.minecraft.stone"));
        }
    }

    @Test
    void reloadsCorruptedDiskCacheAutomaticallyFromNetwork() throws IOException {
        // Reproduces bug #6 end-to-end.
        byte[] ruJson = "{\"block.minecraft.stone\":\"Восстановленный камень\"}".getBytes(StandardCharsets.UTF_8);
        registerMojangEndpoints("26.4.1", Map.of("ru_ru", ruJson), null, false, 0);

        Path cachedFile = tempDir.resolve("26.4.1").resolve("ru_ru.json");
        Files.createDirectories(cachedFile.getParent());
        Files.writeString(cachedFile, "{corrupted");

        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        try (TolmachCore core = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(version)
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            LoadResult result = core.loadSync(ru, version);
            assertEquals(LoadResult.LoadSource.NETWORK,
                    assertInstanceOf(LoadResult.Loaded.class, result).source());
            assertEquals("Восстановленный камень", core.translate(ru, "block.minecraft.stone"));
            assertTrue(Files.readString(cachedFile).contains("Восстановленный камень"));
        }
    }

    @Test
    void deduplicatesConcurrentLoadsForSameVersionAndLanguage() throws Exception {
        // Reproduces bug #7: concurrent calls must share a single in-flight future and HTTP request.
        byte[] ruJson = "{\"block.minecraft.stone\":\"Камень\"}".getBytes(StandardCharsets.UTF_8);
        AtomicInteger assetRequests = new AtomicInteger();
        registerMojangEndpoints("26.4.1", Map.of("ru_ru", ruJson), assetRequests, false, 150);

        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        try (TolmachCore core = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(version)
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            int callers = 24;
            CountDownLatch ready = new CountDownLatch(callers);
            CountDownLatch go = new CountDownLatch(1);
            List<CompletableFuture<LoadResult>> returnedFutures = new ArrayList<>(callers);
            List<Thread> threads = new ArrayList<>(callers);

            for (int i = 0; i < callers; i++) {
                Thread t = Thread.ofVirtual().start(() -> {
                    ready.countDown();
                    try {
                        go.await();
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                    CompletableFuture<LoadResult> f = core.loadAsync(ru, version);
                    synchronized (returnedFutures) {
                        returnedFutures.add(f);
                    }
                });
                threads.add(t);
            }

            ready.await();
            go.countDown();
            for (Thread t : threads) {
                t.join();
            }

            CompletableFuture<LoadResult> first = returnedFutures.get(0);
            for (CompletableFuture<LoadResult> f : returnedFutures) {
                assertSame(first, f, "All concurrent callers must receive the exact same in-flight future");
                assertTrue(f.join().isSuccess());
            }
            assertEquals(1, assetRequests.get(), "Asset must be downloaded only once");
        }
    }

    @Test
    void enforcesFallbackChainRequestedToDefaultToEnUsToKeyAndCustomTranslations() {
        // Reproduces bug #9: fallback chain requested -> default -> en_us -> key.
        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        LanguageId de = LanguageId.of("de_de");
        LanguageId ru = LanguageId.of("ru_ru");

        byte[] enJson = """
                {
                  "block.minecraft.stone": "Stone",
                  "block.minecraft.dirt": "Dirt",
                  "block.minecraft.sand": "Sand"
                }
                """.getBytes(StandardCharsets.UTF_8);
        byte[] ruJson = """
                {
                  "block.minecraft.stone": "Камень",
                  "block.minecraft.dirt": "Земля"
                }
                """.getBytes(StandardCharsets.UTF_8);
        byte[] deJson = """
                {
                  "block.minecraft.stone": "Stein"
                }
                """.getBytes(StandardCharsets.UTF_8);

        registerMojangEndpoints("26.4.1", Map.of("ru_ru", ruJson, "de_de", deJson), null, false, 0);

        try (TolmachCore core = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(version)
                .defaultLanguage(ru)
                .prependSource(new ServerResourceLanguageSource(version, () -> new ByteArrayInputStream(enJson)))
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .customTranslations(ru, Map.of("tolmach.greeting", "Привет", "item.myplugin.ruby", "Рубин"))
                .build()) {

            LoadResult enResult = core.loadSync(LanguageId.EN_US, version);
            assertEquals(LoadResult.LoadSource.SERVER_RESOURCE,
                    assertInstanceOf(LoadResult.Loaded.class, enResult).source());
            assertTrue(core.loadSync(ru, version).isSuccess());
            assertTrue(core.loadSync(de, version).isSuccess());

            assertEquals("Stein", core.translate(de, "block.minecraft.stone"));
            assertEquals("Земля", core.translate(de, "block.minecraft.dirt"));
            assertEquals("Sand", core.translate(de, "block.minecraft.sand"));
            assertEquals("block.minecraft.unknown", core.translate(de, "block.minecraft.unknown"));

            assertEquals("Привет", core.translate(de, "tolmach.greeting"));
            assertEquals("Рубин", core.translate(ru, "item.myplugin.ruby"));
        }
    }

    @Test
    void retriesTransientErrorsAndRespectsRequestTimeout() {
        AtomicInteger attempts = new AtomicInteger();
        byte[] ruJson = "{\"block.minecraft.stone\":\"Успех\"}".getBytes(StandardCharsets.UTF_8);
        server.createContext("/assets/26.4.1/assets/minecraft/lang/ru_ru.json", exchange -> {
            if (attempts.incrementAndGet() < 3) {
                sendBytes(exchange, 503, "busy".getBytes(StandardCharsets.UTF_8));
            } else {
                sendBytes(exchange, 200, ruJson);
            }
        });
        server.createContext("/assets/26.4.1/assets/minecraft/lang/fr_fr.json", exchange -> {
            try {
                Thread.sleep(600);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            sendBytes(exchange, 200, ruJson);
        });
        server.createContext("/manifest.json", exchange -> sendBytes(exchange, 404, new byte[0]));

        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        try (TolmachCore core = TolmachCore.builder()
                .defaultVersion(version)
                .requestTimeout(Duration.ofMillis(200))
                .retryPolicy(new RetryPolicy(2, Duration.ofMillis(20), Duration.ofMillis(50)))
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            LoadResult retried = core.loadSync(LanguageId.of("ru_ru"), version);
            assertTrue(retried.isSuccess());
            assertEquals(3, attempts.get());

            LoadResult timedOut = core.loadSync(LanguageId.of("fr_fr"), version);
            assertEquals(LoadResult.FailureReason.IO_ERROR,
                    assertInstanceOf(LoadResult.Failure.class, timedOut).reason());
        }
    }

    @Test
    void supportsMultipleIndependentInstancesAndCleanClose() {
        // Reproduces bug #10: no global singleton; each instance owns its config and closes cleanly.
        MinecraftVersion version = MinecraftVersion.parse("26.4.1");
        byte[] enJson = "{\"block.minecraft.stone\":\"Stone\"}".getBytes(StandardCharsets.UTF_8);

        TolmachCore a = TolmachCore.builder()
                .cacheDirectory(tempDir.resolve("plugin-a"))
                .defaultVersion(version)
                .defaultLanguage(LanguageId.EN_US)
                .prependSource(new ServerResourceLanguageSource(version, () -> new ByteArrayInputStream(enJson)))
                .offlineMode(true)
                .build();
        TolmachCore b = TolmachCore.builder()
                .cacheDirectory(tempDir.resolve("plugin-b"))
                .defaultVersion(version)
                .defaultLanguage(LanguageId.of("ru_ru"))
                .offlineMode(true)
                .build();

        assertTrue(a.loadSync(LanguageId.EN_US, version).isSuccess());
        assertFalse(b.isLoaded(LanguageId.EN_US, version));

        a.close();
        assertTrue(a.isClosed());
        assertFalse(b.isClosed());

        LoadResult afterClose = a.loadSync(LanguageId.of("ru_ru"), version);
        assertEquals(LoadResult.FailureReason.CLOSED,
                assertInstanceOf(LoadResult.Failure.class, afterClose).reason());
        b.close();
    }

    @Test
    void isolatesMemoryCacheByVersion() {
        // Reproduces bug #3 in memory: same language for different versions must not overwrite each other.
        MinecraftVersion v121 = MinecraftVersion.parse("1.21");
        MinecraftVersion v264 = MinecraftVersion.parse("26.4.1");
        LanguageId ru = LanguageId.of("ru_ru");

        server.createContext("/assets/1.21/assets/minecraft/lang/ru_ru.json",
                exchange -> sendBytes(exchange, 200, "{\"block.minecraft.stone\":\"Старый\"}".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/assets/26.4.1/assets/minecraft/lang/ru_ru.json",
                exchange -> sendBytes(exchange, 200, "{\"block.minecraft.stone\":\"Новый\"}".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/manifest.json", exchange -> sendBytes(exchange, 404, new byte[0]));

        AtomicReference<String> userAgent = new AtomicReference<>();
        server.createContext("/assets/1.21/assets/minecraft/lang/de_de.json", exchange -> {
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            sendBytes(exchange, 200, "{\"block.minecraft.stone\":\"Stein\"}".getBytes(StandardCharsets.UTF_8));
        });

        try (TolmachCore core = TolmachCore.builder()
                .cacheDirectory(tempDir)
                .defaultVersion(v264)
                .mojangMirrors(URI.create(baseUri + "/manifest.json"), URI.create(baseUri + "/resources/"))
                .assetsMirror(URI.create(baseUri + "/assets/"))
                .build()) {

            assertTrue(core.loadSync(ru, v121).isSuccess());
            assertTrue(core.loadSync(ru, v264).isSuccess());
            assertTrue(core.loadSync(LanguageId.of("de_de"), v121).isSuccess());

            assertEquals("Старый", core.translate(v121, ru, "block.minecraft.stone"));
            assertEquals("Новый", core.translate(v264, ru, "block.minecraft.stone"));
            assertTrue(userAgent.get() != null && userAgent.get().startsWith("Tolmach/2.0.0"));
        }
    }
}
