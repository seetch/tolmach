**English** | [Russian](README.ru.md)

# Tolmach

Server-side Minecraft translation library for Paper and Folia plugins providing localized names for materials, items, potion effects, enchantments, and entities across Minecraft 1.21.0 through 26.x. Translations are fetched from official Mojang assets with SHA-1 verification, cached per version on disk, and looked up lock-free in memory without blocking game threads.

```java
Tolmach tolmach = Tolmach.builder(this)
        .defaultLanguage(LanguageId.of("ru_ru"))
        .build();

tolmach.loadLanguage(LanguageId.of("ru_ru"), result -> {
    if (result instanceof LoadResult.Loaded) {
        getLogger().info(tolmach.translate(Material.DIAMOND_SWORD));
    }
});
```

## When you need Tolmach (and when you do not)

If you only display vanilla names to players inside Minecraft (chat, action bar, scoreboards, item lore), you do not need this library - send an Adventure `Component.translatable` and let the player's client render it in their chosen language:

```java
player.sendMessage(Component.translatable(Material.DIAMOND_SWORD.translationKey()));
```

Tolmach is for cases where the server itself needs a resolved string (or a server-side fallback string):
- Server logs and audit trails
- Discord webhooks, Telegram bots, and web dashboards
- Plain-text exports, placeholders, and search/filtering by localized item names
- Custom keys or fallback strings attached to `Component.translatable(key, fallback)`

## Requirements

- Paper or Folia 1.21.0+ (tested on 1.21, 1.21.11, 26.3, and 26.4)
- Java 21+ (Java 25 for Minecraft 26.x)
- Paper provides Gson at runtime; Tolmach does not shade Gson

## Installation

Published to `https://repo.seetch.ru/releases` under `me.seetch:tolmach:2.0.0`.
Always shade and relocate `me.seetch.tolmach` into your plugin package so multiple plugins do not conflict on classpaths.

### Gradle (Kotlin DSL)

```kotlin
plugins {
    java
    id("com.gradleup.shadow") version "9.0.0-beta12"
}

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.seetch.ru/releases")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21-R0.1-SNAPSHOT")
    implementation("me.seetch:tolmach:2.0.0")
}

tasks.shadowJar {
    relocate("me.seetch.tolmach", "your.plugin.libs.tolmach")
}
```

### Maven

```xml
<repositories>
    <repository>
        <id>seetch-repo-releases</id>
        <url>https://repo.seetch.ru/releases</url>
    </repository>
</repositories>

<dependencies>
    <dependency>
        <groupId>me.seetch</groupId>
        <artifactId>tolmach</artifactId>
        <version>2.0.0</version>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-shade-plugin</artifactId>
            <version>3.6.0</version>
            <executions>
                <execution>
                    <phase>package</phase>
                    <goals>
                        <goal>shade</goal>
                    </goals>
                    <configuration>
                        <relocations>
                            <relocation>
                                <pattern>me.seetch.tolmach</pattern>
                                <shadedPattern>your.plugin.libs.tolmach</shadedPattern>
                            </relocation>
                        </relocations>
                    </configuration>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

### Javadoc

Javadoc is published alongside the jar at `https://repo.seetch.ru/javadoc/releases/me/seetch/tolmach/2.0.0/`.

## Quick start

Each plugin owns its own `Tolmach` instance created via `Tolmach.builder(plugin)` and closed in `onDisable()`. See [QuickStartExample.java](src/examples/java/me/seetch/tolmach/examples/QuickStartExample.java).

```java
public final class QuickStartExample extends JavaPlugin {

    private Tolmach tolmach;

    @Override
    public void onEnable() {
        LanguageId ru = LanguageId.of("ru_ru");

        tolmach = Tolmach.builder(this)
                .defaultLanguage(ru)
                .build();

        tolmach.loadLanguageAsync(LanguageId.EN_US);
        tolmach.loadLanguage(ru, result -> {
            if (result instanceof LoadResult.Loaded loaded) {
                getLogger().info("Loaded " + loaded.entryCount() + " keys from " + loaded.source());
                getLogger().info("Diamond sword: " + tolmach.translate(Material.DIAMOND_SWORD));
            } else if (result instanceof LoadResult.Failure failure) {
                getLogger().warning("Failed to load " + failure.language() + ": " + failure.message());
            }
        });
    }

    @Override
    public void onDisable() {
        if (tolmach != null) {
            tolmach.close();
        }
    }
}
```

## API

### Loading languages and Folia-safe callbacks

- `loadLanguageAsync(LanguageId)` / `loadLanguageAsync(LanguageId, MinecraftVersion)` - runs on virtual threads and deduplicates concurrent loads per version and language.
- `loadLanguage(LanguageId, Consumer<LoadResult>)` - delivers the result on `Bukkit.getGlobalRegionScheduler()`.
- `loadLanguageForEntity(LanguageId, Entity, Consumer<LoadResult>)` - delivers on `Entity.getScheduler()`.
- `loadLanguageAtLocation(LanguageId, Location, Consumer<LoadResult>)` - delivers on `Bukkit.getRegionScheduler()`.
- `LoadResult` is a sealed interface (`LoadResult.Loaded` or `LoadResult.Failure`).

### Server-side strings and fallback chain

Lookups never lock, perform I/O, or allocate on the hot path. Resolution follows the chain:
`requested language -> default language -> en_us -> raw key`.

```java
LanguageId ru = LanguageId.of("ru_ru");

String material = tolmach.translate(ru, Material.DIAMOND);
String effect = tolmach.translate(ru, PotionEffectType.SPEED);
String enchantment = tolmach.translate(ru, Enchantment.SHARPNESS);
String entity = tolmach.translate(ru, EntityType.ZOMBIE);
String byPlayerLocale = tolmach.translate(player, Material.NETHERITE_SWORD);
```

### ItemStack type name vs display name

- `translateItemType(...)` / `itemTypeComponent(...)` - resolves the underlying item type, including potions (`POTION`, `SPLASH_POTION`, `LINGERING_POTION`), tipped arrows (`TIPPED_ARROW`), and named player heads (`block.minecraft.player_head.named`), while ignoring `custom_name` and `item_name`.
- `translateItemDisplayName(...)` / `itemDisplayNameComponent(...)` - follows Minecraft precedence: `custom_name -> item_name -> item type name`, rendering nested `TranslatableComponent` nodes in the requested language.

### Adventure components and custom translations

- `translatableComponent(key, args...)`, `materialComponent(material)`, `effectComponent(effect)`, `enchantmentComponent(enchantment)`, `entityComponent(entityType)`, `itemTypeComponent(item)` - return `Component.translatable` with a server-side fallback string.
- `registerCustomTranslation` / `registerCustomTranslations` - add plugin-owned keys (`TranslationKeys.custom("boss_blade")` -> `tolmach.boss_blade`) or foreign namespaces (`TranslationKeys.namespaced("item", "myplugin", "ruby")` -> `item.myplugin.ruby`).

All API examples are compiled in CI from [src/examples/java](src/examples/java/me/seetch/tolmach/examples/ApiUsageExample.java).

## Translation sources and disk cache

By default, Tolmach checks sources in this order:
1. **In-memory store** keyed by `(MinecraftVersion, LanguageId)`.
2. **Versioned disk cache** under `<pluginDataFolder>/languages/<version>/<language>.json`. Every file is validated with streaming `JsonReader` before saving and moved atomically (`ATOMIC_MOVE`). Corrupted files on disk are deleted and automatically re-downloaded.
3. **Server resource source** (`ServerResourceLanguageSource`) - reads `assets/minecraft/lang/en_us.json` directly from the running Paper server jar without network access.
4. **Mojang official metadata** (`MojangLanguageSource`) - resolves `version_manifest_v2.json -> version json -> asset index -> hashed object` with SHA-1 verification. Supports custom mirror URIs.
5. **Fallback mirror** (`MinecraftAssetsLanguageSource`) - `InventivetalentDev/minecraft-assets` (also configurable via `assetsMirror(URI)`).

To reduce heap usage, Tolmach keeps only `block.`, `item.`, `effect.`, `enchantment.`, and `entity.` keys by default. Use `keyFilter(TranslationKeyFilter.allowAll())` or `keyFilter(TranslationKeyFilter.prefixes(...))` to customize.

## Offline mode

Enable `offlineMode(true)` to forbid all network calls. Tolmach will still read `en_us` from the server jar and any pre-populated files from `<pluginDataFolder>/languages/<version>/<language>.json`. See [OfflineAndMirrorsExample.java](src/examples/java/me/seetch/tolmach/examples/OfflineAndMirrorsExample.java).

```java
Tolmach offline = Tolmach.builder(plugin)
        .defaultLanguage(LanguageId.of("ru_ru"))
        .offlineMode(true)
        .build();
```

## Benchmarks

Measured with JMH 1.37 (`-prof gc`, 3 warmup + 5 measurement iterations) and 20-copy GC-stabilized heap delta on Eclipse Temurin JDK 25+36-LTS using the official Minecraft 26.4.1 `ru_ru.json` (788,827 bytes, 8,803 keys):

| Metric | Before (1.1.0 baseline) | After (Tolmach 2.0.0, `allowAll`) | After (Tolmach 2.0.0, `defaultPrefixes`) |
|---|---|---|---|
| Hot-path lookup latency | 184.56 ± 8.84 ns/op | 17.28 ± 0.53 ns/op | 17.18 ± 1.29 ns/op |
| Hot-path lookup allocations | 100.0 B/op | 0 B/op | 0 B/op |
| Parse `ru_ru.json` time | 3.034 ± 0.103 ms/op | 3.472 ± 0.335 ms/op | 2.438 ± 0.103 ms/op |
| Parse `ru_ru.json` allocations | 2.47 MiB/op | 2.54 MiB/op | 1.29 MiB/op |
| Retained heap per language | 1,994.32 KiB (8,803 keys) | 1,580.38 KiB (8,803 keys) | 533.40 KiB (3,151 keys) |

Reproduce locally:

```bash
./gradlew :benchmarks:memoryReport :benchmarks:jmh
```

## Migration from mlang 1.x

Tolmach 2.0.0 is the successor to `me.seetch:mlang:1.x` with a breaking API rewrite.

| 1.x (`me.seetch:mlang`) | 2.0.0 (`me.seetch:tolmach`) | Notes |
|---|---|---|
| Coordinates `me.seetch:mlang:1.1.0` | `me.seetch:tolmach:2.0.0` | Old `mlang` artifacts remain untouched |
| Package `me.seetch.mlang` | `me.seetch.tolmach` | Update imports and shadow relocation |
| `MLang.getInstance(plugin)` | `Tolmach.builder(plugin).build()` | One instance per plugin, implements `AutoCloseable` |
| `setDefaultLanguage("ru_ru")` | `.defaultLanguage(LanguageId.of("ru_ru"))` | Validated `LanguageId` record |
| `setDefaultVersion("1.20.4")` | Auto-detected via `Bukkit.getMinecraftVersion()` | Optional `.defaultVersion(MinecraftVersion.parse(...))` |
| `CompletableFuture<Boolean>` | `CompletableFuture<LoadResult>` | Sealed `LoadResult.Loaded` / `LoadResult.Failure` |
| `getMaterialTranslation(...)` | `translate(..., Material)` | Uses Paper `translationKey()` with precomputed cache |
| `getEffectTranslation(..., Effect)` | `translate(..., PotionEffectType)` | Fixed wrong Bukkit `Effect` parameter |
| `getEnchantmentTranslation(...)` | `translate(..., Enchantment)` | Uses Paper `translationKey()` |
| `getEntityTranslation(...)` | `translate(..., EntityType)` | Uses Paper `translationKey()` |
| `getItemStackTranslation(...)` | `translateItemType(...)` / `translateItemDisplayName(...)` | Handles potions, tipped arrows, heads, `custom_name`, `item_name` |
| `TranslationKeyGenerator.getCustomKey(...)` (`mlang.*`) | `TranslationKeys.custom(...)` (`tolmach.*`) | Custom key prefix changed to `tolmach.` |
| `isLanguageLoaded(String)` | `isLanguageLoaded(LanguageId)` | Scoped to Minecraft version |
| `getLoadedLanguages()` (`String[]`) | `loadedLanguages()` (`Set<LanguageId>`) | Immutable set |

**Legacy disk cache (`languages/*.json`)**: 1.x stored unversioned files directly at `plugins/<Plugin>/languages/<lang>.json`. Tolmach 2.0.0 stores versioned files under `plugins/<Plugin>/languages/<version>/<lang>.json` and intentionally ignores legacy unversioned `languages/*.json` files so outdated translations are never mixed with a new Minecraft version. After upgrading, you can safely delete leftover `languages/*.json` files from the top-level `languages/` directory.

## Building from source

```bash
./gradlew check jar sourcesJar javadocJar
```

- `coreTest` runs Bukkit-free core tests (without `paper-api` on the classpath).
- `test` runs Paper/Adventure integration unit tests.
- `compileExamplesJava` verifies all README code examples compile.
- `:test-plugin:jar` builds the real-server registry verification plugin.

## License

[MIT](LICENSE)
