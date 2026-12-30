[English](README.md) | **Русский**

# Tolmach

Библиотека серверных переводов Minecraft для плагинов на Paper и Folia: переводит названия материалов, предметов, эффектов зелий, зачарований и сущностей в версиях Minecraft от 1.21.0 до 26.x. Языковые файлы загружаются из официальных метаданных Mojang с проверкой SHA-1, кэшируются на диске с привязкой к версии и ищутся в памяти без блокировок и без нагрузки на игровые потоки.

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

## Когда Tolmach нужен (а когда нет)

Если вы показываете ванильные названия только игрокам внутри игры (чат, action bar, скорборд, описание предметов), библиотека не нужна - отправьте Adventure `Component.translatable`, и клиент Minecraft сам переведёт ключ на язык игрока:

```java
player.sendMessage(Component.translatable(Material.DIAMOND_SWORD.translationKey()));
```

Tolmach нужен там, где готовая строка (или fallback-строка) требуется на стороне сервера:
- Логи сервера и аудит действий игроков
- Вебхуки Discord, боты Telegram и веб-панели
- Текстовые выгрузки, плейсхолдеры и поиск/фильтрация предметов по локализованным названиям
- Свои ключи переводов и fallback-строки в `Component.translatable(key, fallback)`

## Требования

- Paper или Folia 1.21.0+ (проверено на 1.21, 1.21.11, 26.3 и 26.4)
- Java 21+ (для Minecraft 26.x требуется Java 25)
- Gson уже включён в Paper на этапе выполнения; Tolmach не упаковывает Gson в свой jar

## Подключение

Публикуется в `https://repo.seetch.ru/releases` с координатами `me.seetch:tolmach:2.0.0`.
Подключайте библиотеку через shadow/shade с relocation пакета `me.seetch.tolmach`, чтобы разные плагины на сервере не конфликтовали между собой.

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

Javadoc публикуется вместе с jar по адресу `https://repo.seetch.ru/javadoc/releases/me/seetch/tolmach/2.0.0/`.

## Быстрый старт

Каждый плагин создаёт собственный экземпляр `Tolmach` через `Tolmach.builder(plugin)` и закрывает его в `onDisable()`. Полный компилируемый пример: [QuickStartExample.java](src/examples/java/me/seetch/tolmach/examples/QuickStartExample.java).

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

### Загрузка языков и безопасные колбэки для Paper/Folia

- `loadLanguageAsync(LanguageId)` / `loadLanguageAsync(LanguageId, MinecraftVersion)` - выполняется на виртуальных потоках и объединяет параллельные запросы для одной пары версия + язык в один `CompletableFuture`.
- `loadLanguage(LanguageId, Consumer<LoadResult>)` - вызывает колбэк через `Bukkit.getGlobalRegionScheduler()`.
- `loadLanguageForEntity(LanguageId, Entity, Consumer<LoadResult>)` - вызывает колбэк через `Entity.getScheduler()`.
- `loadLanguageAtLocation(LanguageId, Location, Consumer<LoadResult>)` - вызывает колбэк через `Bukkit.getRegionScheduler()`.
- `LoadResult` - sealed-интерфейс (`LoadResult.Loaded` и `LoadResult.Failure`).

### Серверные строки и цепочка отката

Поиск выполняется без блокировок, без I/O и без аллокаций на горячем пути. Цепочка отката:
`запрошенный язык -> язык по умолчанию -> en_us -> сам ключ`.

```java
LanguageId ru = LanguageId.of("ru_ru");

String material = tolmach.translate(ru, Material.DIAMOND);
String effect = tolmach.translate(ru, PotionEffectType.SPEED);
String enchantment = tolmach.translate(ru, Enchantment.SHARPNESS);
String entity = tolmach.translate(ru, EntityType.ZOMBIE);
String byPlayerLocale = tolmach.translate(player, Material.NETHERITE_SWORD);
```

### ItemStack: тип предмета и отображаемое имя

- `translateItemType(...)` / `itemTypeComponent(...)` - возвращает название типа предмета с учётом зелий (`POTION`, `SPLASH_POTION`, `LINGERING_POTION`), стрел с эффектами (`TIPPED_ARROW`) и именных голов игроков (`block.minecraft.player_head.named`), игнорируя `custom_name` и `item_name`.
- `translateItemDisplayName(...)` / `itemDisplayNameComponent(...)` - следует приоритету Minecraft: `custom_name -> item_name -> тип предмета`, переводя вложенные `TranslatableComponent` на запрошенный язык.

### Компоненты Adventure и свои переводы

- `translatableComponent(key, args...)`, `materialComponent(material)`, `effectComponent(effect)`, `enchantmentComponent(enchantment)`, `entityComponent(entityType)`, `itemTypeComponent(item)` - возвращают `Component.translatable` с серверной fallback-строкой.
- `registerCustomTranslation` / `registerCustomTranslations` - добавляют переводы плагина (`TranslationKeys.custom("boss_blade")` -> `tolmach.boss_blade`) и ключи сторонних namespace (`TranslationKeys.namespaced("item", "myplugin", "ruby")` -> `item.myplugin.ruby`).

Все примеры API компилируются в CI: [ApiUsageExample.java](src/examples/java/me/seetch/tolmach/examples/ApiUsageExample.java).

## Источники переводов и кэш на диске

По умолчанию источники опрашиваются в следующем порядке:
1. **Хранилище в памяти** с ключом `(MinecraftVersion, LanguageId)`.
2. **Версионированный кэш на диске** `<папкаПлагина>/languages/<версия>/<язык>.json`. Перед записью файл проверяется потоковым `JsonReader` и переносится атомарно (`ATOMIC_MOVE`). Повреждённый кэш удаляется и автоматически скачивается заново.
3. **Ресурсы сервера** (`ServerResourceLanguageSource`) - читает `assets/minecraft/lang/en_us.json` напрямую из jar запущенного сервера без обращения в сеть.
4. **Официальные метаданные Mojang** (`MojangLanguageSource`) - `version_manifest_v2.json -> version json -> asset index -> объект по хешу` с проверкой SHA-1 и поддержкой зеркал.
5. **Запасной источник** (`MinecraftAssetsLanguageSource`) - `InventivetalentDev/minecraft-assets` (поддерживает зеркало через `assetsMirror(URI)`).

Для экономии памяти по умолчанию сохраняются ключи с префиксами `block.`, `item.`, `effect.`, `enchantment.`, `entity.`. Поведение настраивается через `keyFilter(TranslationKeyFilter.allowAll())` или `keyFilter(TranslationKeyFilter.prefixes(...))`.

## Офлайн-режим

При `offlineMode(true)` сетевые запросы полностью отключены: `en_us` берётся из ресурсов сервера, а остальные языки - из кэша `<папкаПлагина>/languages/<версия>/<язык>.json`. См. [OfflineAndMirrorsExample.java](src/examples/java/me/seetch/tolmach/examples/OfflineAndMirrorsExample.java).

```java
Tolmach offline = Tolmach.builder(plugin)
        .defaultLanguage(LanguageId.of("ru_ru"))
        .offlineMode(true)
        .build();
```

## Бенчмарки

Измерено через JMH 1.37 (`-prof gc`, 3 прогревочных + 5 измерительных итераций) и замер удерживаемой памяти (дельта по 20 копиям после стабилизации GC) на Eclipse Temurin JDK 25+36-LTS на реальном файле Minecraft 26.4.1 `ru_ru.json` (788 827 байт, 8 803 ключа):

| Метрика | До (базовая 1.1.0) | После (Tolmach 2.0.0, `allowAll`) | После (Tolmach 2.0.0, `defaultPrefixes`) |
|---|---|---|---|
| Поиск перевода (время) | 184.56 ± 8.84 ns/op | 17.28 ± 0.53 ns/op | 17.18 ± 1.29 ns/op |
| Поиск перевода (аллокации) | 100.0 B/op | 0 B/op | 0 B/op |
| Разбор `ru_ru.json` (время) | 3.034 ± 0.103 ms/op | 3.472 ± 0.335 ms/op | 2.438 ± 0.103 ms/op |
| Разбор `ru_ru.json` (аллокации) | 2.47 MiB/op | 2.54 MiB/op | 1.29 MiB/op |
| Память на язык в heap | 1 994.32 KiB (8 803 ключа) | 1 580.38 KiB (8 803 ключа) | 533.40 KiB (3 151 ключ) |

Воспроизвести локально:

```bash
./gradlew :benchmarks:memoryReport :benchmarks:jmh
```

## Миграция с mlang 1.x

Tolmach 2.0.0 является продолжением `me.seetch:mlang:1.x` с несовместимым обновлением API.

| 1.x (`me.seetch:mlang`) | 2.0.0 (`me.seetch:tolmach`) | Комментарий |
|---|---|---|
| Координаты `me.seetch:mlang:1.1.0` | `me.seetch:tolmach:2.0.0` | Старые артефакты `mlang` не затрагиваются |
| Пакет `me.seetch.mlang` | `me.seetch.tolmach` | Обновите импорты и relocation в shadow |
| `MLang.getInstance(plugin)` | `Tolmach.builder(plugin).build()` | Экземпляр на плагин, реализует `AutoCloseable` |
| `setDefaultLanguage("ru_ru")` | `.defaultLanguage(LanguageId.of("ru_ru"))` | Валидируемый record `LanguageId` |
| `setDefaultVersion("1.20.4")` | Автоопределение через `Bukkit.getMinecraftVersion()` | При необходимости `.defaultVersion(MinecraftVersion.parse(...))` |
| `CompletableFuture<Boolean>` | `CompletableFuture<LoadResult>` | Sealed `LoadResult.Loaded` / `LoadResult.Failure` |
| `getMaterialTranslation(...)` | `translate(..., Material)` | Использует `translationKey()` и предвычисленный кэш |
| `getEffectTranslation(..., Effect)` | `translate(..., PotionEffectType)` | Исправлен неверный тип `org.bukkit.Effect` |
| `getEnchantmentTranslation(...)` | `translate(..., Enchantment)` | Использует `translationKey()` |
| `getEntityTranslation(...)` | `translate(..., EntityType)` | Использует `translationKey()` |
| `getItemStackTranslation(...)` | `translateItemType(...)` / `translateItemDisplayName(...)` | Учёт зелий, стрел, голов, `custom_name` и `item_name` |
| `TranslationKeyGenerator.getCustomKey(...)` (`mlang.*`) | `TranslationKeys.custom(...)` (`tolmach.*`) | Префикс пользовательских ключей изменён на `tolmach.` |
| `isLanguageLoaded(String)` | `isLanguageLoaded(LanguageId)` | Привязан к версии Minecraft |
| `getLoadedLanguages()` (`String[]`) | `loadedLanguages()` (`Set<LanguageId>`) | Неизменяемое множество |

**Старый кэш на диске (`languages/*.json`)**: версия 1.x сохраняла файлы без версии в `plugins/<Плагин>/languages/<язык>.json`. Tolmach 2.0.0 хранит кэш по пути `plugins/<Плагин>/languages/<версия>/<язык>.json` и намеренно не читает старые файлы `languages/*.json`, чтобы переводы от старой версии Minecraft не подмешивались к новой. После обновления старые `languages/*.json` в корне папки `languages/` можно безопасно удалить.

## Сборка из исходников

```bash
./gradlew check jar sourcesJar javadocJar
```

- `coreTest` запускает юнит-тесты ядра без `paper-api` в classpath.
- `test` запускает юнит-тесты слоя Paper/Adventure.
- `compileExamplesJava` проверяет компиляцию всех примеров из README.
- `:test-plugin:jar` собирает тестовый плагин для проверки реестров на реальных серверах.

## Лицензия

[MIT](LICENSE)
