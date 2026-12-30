package me.seetch.tolmach;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.api.TranslationKeyFilter;
import me.seetch.tolmach.core.TolmachCore;
import me.seetch.tolmach.source.LanguageSource;
import me.seetch.tolmach.source.RetryPolicy;
import me.seetch.tolmach.source.ServerResourceLanguageSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.translation.Translatable;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Paper and Folia entry point for server-side Minecraft translations and Adventure components.
 * Create one instance per plugin via Tolmach.builder(plugin) and close it in onDisable().
 */
public final class Tolmach implements AutoCloseable {

    private final Plugin plugin;
    private final TolmachCore core;

    private Tolmach(Plugin plugin, TolmachCore core) {
        this.plugin = plugin;
        this.core = core;
    }

    /**
     * Creates a new Tolmach builder bound to the given plugin's data folder and logger.
     */
    public static Builder builder(Plugin plugin) {
        return new Builder(Objects.requireNonNull(plugin, "plugin"));
    }

    /**
     * Wraps an existing TolmachCore instance. Useful for testing or custom wiring.
     */
    public static Tolmach wrap(Plugin plugin, TolmachCore core) {
        return new Tolmach(Objects.requireNonNull(plugin, "plugin"), Objects.requireNonNull(core, "core"));
    }

    public CompletableFuture<LoadResult> loadLanguageAsync(LanguageId language) {
        return core.loadAsync(language);
    }

    public CompletableFuture<LoadResult> loadLanguageAsync(LanguageId language, MinecraftVersion version) {
        return core.loadAsync(language, version);
    }

    public CompletableFuture<LoadResult> loadDefaultLanguageAsync() {
        return core.loadDefaultAsync();
    }

    /**
     * Loads a language asynchronously and dispatches the callback on Paper/Folia's global region thread.
     */
    public CompletableFuture<LoadResult> loadLanguage(LanguageId language, Consumer<LoadResult> onGlobalThread) {
        Objects.requireNonNull(onGlobalThread, "onGlobalThread");
        return core.loadAsync(language).whenComplete((result, error) -> {
            if (error != null || result == null || !plugin.isEnabled()) {
                return;
            }
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> onGlobalThread.accept(result));
        });
    }

    /**
     * Loads a language asynchronously and dispatches the callback on the entity's owning scheduler.
     */
    public CompletableFuture<LoadResult> loadLanguageForEntity(
            LanguageId language,
            Entity entity,
            Consumer<LoadResult> onEntityThread
    ) {
        Objects.requireNonNull(entity, "entity");
        Objects.requireNonNull(onEntityThread, "onEntityThread");
        return core.loadAsync(language).whenComplete((result, error) -> {
            if (error != null || result == null || !plugin.isEnabled()) {
                return;
            }
            entity.getScheduler().run(plugin, task -> onEntityThread.accept(result), null);
        });
    }

    /**
     * Loads a language asynchronously and dispatches the callback on the region scheduler owning location.
     */
    public CompletableFuture<LoadResult> loadLanguageAtLocation(
            LanguageId language,
            Location location,
            Consumer<LoadResult> onRegionThread
    ) {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(onRegionThread, "onRegionThread");
        return core.loadAsync(language).whenComplete((result, error) -> {
            if (error != null || result == null || !plugin.isEnabled()) {
                return;
            }
            Bukkit.getRegionScheduler().run(plugin, location, task -> onRegionThread.accept(result));
        });
    }

    public String translate(LanguageId language, String key) {
        return core.translate(language, key);
    }

    public String translate(String key) {
        return core.translate(key);
    }

    public String translate(Player player, String key) {
        return core.translate(languageOf(player), key);
    }

    public Optional<String> findTranslation(LanguageId language, String key) {
        return core.findTranslation(language, key);
    }

    public String translate(LanguageId language, Translatable translatable) {
        return core.translate(language, TranslationKeys.of(translatable));
    }

    public String translate(Translatable translatable) {
        return core.translate(TranslationKeys.of(translatable));
    }

    public String translate(Player player, Translatable translatable) {
        return core.translate(languageOf(player), TranslationKeys.of(translatable));
    }

    public String translate(LanguageId language, Material material) {
        return core.translate(language, TranslationKeys.ofMaterial(material));
    }

    public String translate(Material material) {
        return core.translate(TranslationKeys.ofMaterial(material));
    }

    public String translate(Player player, Material material) {
        return core.translate(languageOf(player), TranslationKeys.ofMaterial(material));
    }

    public String translate(LanguageId language, PotionEffectType effect) {
        return core.translate(language, TranslationKeys.ofEffect(effect));
    }

    public String translate(PotionEffectType effect) {
        return core.translate(TranslationKeys.ofEffect(effect));
    }

    public String translate(Player player, PotionEffectType effect) {
        return core.translate(languageOf(player), TranslationKeys.ofEffect(effect));
    }

    public String translate(LanguageId language, Enchantment enchantment) {
        return core.translate(language, TranslationKeys.ofEnchantment(enchantment));
    }

    public String translate(Enchantment enchantment) {
        return core.translate(TranslationKeys.ofEnchantment(enchantment));
    }

    public String translate(Player player, Enchantment enchantment) {
        return core.translate(languageOf(player), TranslationKeys.ofEnchantment(enchantment));
    }

    public String translate(LanguageId language, EntityType entityType) {
        return core.translate(language, TranslationKeys.ofEntity(entityType));
    }

    public String translate(EntityType entityType) {
        return core.translate(TranslationKeys.ofEntity(entityType));
    }

    public String translate(Player player, EntityType entityType) {
        return core.translate(languageOf(player), TranslationKeys.ofEntity(entityType));
    }

    /**
     * Translates the item's underlying Minecraft type (including potion effect, tipped arrow effect,
     * and player head owner) while ignoring custom_name and item_name.
     */
    public String translateItemType(LanguageId language, ItemStack item) {
        return ItemTranslationResolver.translateType(core, language, item);
    }

    public String translateItemType(ItemStack item) {
        return ItemTranslationResolver.translateType(core, core.defaultLanguage(), item);
    }

    public String translateItemType(Player player, ItemStack item) {
        return ItemTranslationResolver.translateType(core, languageOf(player), item);
    }

    /**
     * Translates the item's effective display name following Minecraft precedence:
     * custom_name -> item_name -> item type name.
     */
    public String translateItemDisplayName(LanguageId language, ItemStack item) {
        return ItemTranslationResolver.translateDisplayName(core, language, item);
    }

    public String translateItemDisplayName(ItemStack item) {
        return ItemTranslationResolver.translateDisplayName(core, core.defaultLanguage(), item);
    }

    public String translateItemDisplayName(Player player, ItemStack item) {
        return ItemTranslationResolver.translateDisplayName(core, languageOf(player), item);
    }

    /**
     * Builds an Adventure translatable component with a server-side fallback string in the default language.
     */
    public Component translatableComponent(String key, ComponentLike... args) {
        return translatableComponent(core.defaultLanguage(), key, args);
    }

    /**
     * Builds an Adventure translatable component with a server-side fallback string in fallbackLanguage.
     */
    public Component translatableComponent(LanguageId fallbackLanguage, String key, ComponentLike... args) {
        String fallback = core.translate(fallbackLanguage, key);
        if (args == null || args.length == 0) {
            return Component.translatable(key, fallback);
        }
        return Component.translatable(key, fallback, args);
    }

    public Component materialComponent(Material material) {
        return translatableComponent(TranslationKeys.ofMaterial(material));
    }

    public Component effectComponent(PotionEffectType effect) {
        return translatableComponent(TranslationKeys.ofEffect(effect));
    }

    public Component enchantmentComponent(Enchantment enchantment) {
        return translatableComponent(TranslationKeys.ofEnchantment(enchantment));
    }

    public Component entityComponent(EntityType entityType) {
        return translatableComponent(TranslationKeys.ofEntity(entityType));
    }

    public Component itemTypeComponent(ItemStack item) {
        return ItemTranslationResolver.typeComponent(core, core.defaultLanguage(), item);
    }

    public Component itemTypeComponent(LanguageId fallbackLanguage, ItemStack item) {
        return ItemTranslationResolver.typeComponent(core, fallbackLanguage, item);
    }

    public Component itemDisplayNameComponent(ItemStack item) {
        return ItemTranslationResolver.displayNameComponent(core, core.defaultLanguage(), item);
    }

    public Component itemDisplayNameComponent(LanguageId fallbackLanguage, ItemStack item) {
        return ItemTranslationResolver.displayNameComponent(core, fallbackLanguage, item);
    }

    public void registerCustomTranslation(LanguageId language, String key, String value) {
        core.registerCustomTranslation(language, key, value);
    }

    public void registerCustomTranslations(LanguageId language, Map<String, String> entries) {
        core.registerCustomTranslations(language, entries);
    }

    public boolean isLanguageLoaded(LanguageId language) {
        return core.isLoaded(language);
    }

    public boolean isLanguageLoaded(LanguageId language, MinecraftVersion version) {
        return core.isLoaded(language, version);
    }

    public Set<LanguageId> loadedLanguages() {
        return core.loadedLanguages();
    }

    public LanguageId defaultLanguage() {
        return core.defaultLanguage();
    }

    public MinecraftVersion defaultVersion() {
        return core.defaultVersion();
    }

    public TolmachCore core() {
        return core;
    }

    @Override
    public void close() {
        core.close();
    }

    public static LanguageId languageOf(Player player) {
        Objects.requireNonNull(player, "player");
        return LanguageId.fromLocale(player.locale());
    }

    /**
     * Detects the running server's Minecraft version via Bukkit.getMinecraftVersion() with a
     * strict parser fallback on Bukkit.getBukkitVersion().
     */
    public static MinecraftVersion detectServerVersion() {
        try {
            String mcVersion = Bukkit.getMinecraftVersion();
            if (mcVersion != null && !mcVersion.isBlank()) {
                return MinecraftVersion.parsePlatform(mcVersion);
            }
        } catch (RuntimeException ignored) {
        }
        try {
            String bukkitVersion = Bukkit.getBukkitVersion();
            if (bukkitVersion != null && !bukkitVersion.isBlank()) {
                return MinecraftVersion.parsePlatform(bukkitVersion);
            }
        } catch (RuntimeException ignored) {
        }
        return MinecraftVersion.parse("1.21");
    }

    public static final class Builder {

        private final Plugin plugin;
        private final TolmachCore.Builder coreBuilder = TolmachCore.builder();
        private MinecraftVersion versionOverride;
        private boolean useServerResourceForEnUs = true;
        private boolean prewarmKeys = true;
        private boolean customCacheDirectorySet = false;

        private Builder(Plugin plugin) {
            this.plugin = plugin;
            this.coreBuilder.logger(plugin.getLogger());
        }

        public Builder cacheDirectory(Path cacheDirectory) {
            this.customCacheDirectorySet = true;
            this.coreBuilder.cacheDirectory(cacheDirectory);
            return this;
        }

        public Builder defaultLanguage(LanguageId language) {
            this.coreBuilder.defaultLanguage(language);
            return this;
        }

        public Builder defaultVersion(MinecraftVersion version) {
            this.versionOverride = Objects.requireNonNull(version, "version");
            this.coreBuilder.defaultVersion(version);
            return this;
        }

        public Builder keyFilter(TranslationKeyFilter filter) {
            this.coreBuilder.keyFilter(filter);
            return this;
        }

        public Builder offlineMode(boolean offline) {
            this.coreBuilder.offlineMode(offline);
            return this;
        }

        public Builder connectTimeout(Duration timeout) {
            this.coreBuilder.connectTimeout(timeout);
            return this;
        }

        public Builder requestTimeout(Duration timeout) {
            this.coreBuilder.requestTimeout(timeout);
            return this;
        }

        public Builder retryPolicy(RetryPolicy policy) {
            this.coreBuilder.retryPolicy(policy);
            return this;
        }

        public Builder maxRetries(int retries) {
            this.coreBuilder.maxRetries(retries);
            return this;
        }

        public Builder retryBaseDelay(Duration delay) {
            this.coreBuilder.retryBaseDelay(delay);
            return this;
        }

        public Builder mojangMirrors(URI manifestUri, URI resourcesBaseUri) {
            this.coreBuilder.mojangMirrors(manifestUri, resourcesBaseUri);
            return this;
        }

        public Builder assetsMirror(URI baseUri) {
            this.coreBuilder.assetsMirror(baseUri);
            return this;
        }

        public Builder addSource(LanguageSource source) {
            this.coreBuilder.addSource(source);
            return this;
        }

        public Builder sources(List<LanguageSource> sources) {
            this.useServerResourceForEnUs = false;
            this.coreBuilder.sources(sources);
            return this;
        }

        public Builder useServerResourceForEnUs(boolean enabled) {
            this.useServerResourceForEnUs = enabled;
            return this;
        }

        public Builder prewarmKeys(boolean enabled) {
            this.prewarmKeys = enabled;
            return this;
        }

        public Builder customTranslations(LanguageId language, Map<String, String> entries) {
            this.coreBuilder.customTranslations(language, entries);
            return this;
        }

        public Tolmach build() {
            MinecraftVersion detected = versionOverride != null ? versionOverride : detectServerVersion();
            coreBuilder.defaultVersion(detected);

            if (!customCacheDirectorySet) {
                coreBuilder.cacheDirectory(plugin.getDataFolder().toPath().resolve("languages"));
            }

            if (useServerResourceForEnUs) {
                ClassLoader serverLoader = resolveServerClassLoader();
                coreBuilder.prependSource(new ServerResourceLanguageSource(detected, serverLoader));
            }

            if (prewarmKeys) {
                TranslationKeys.prewarm();
            }

            return new Tolmach(plugin, coreBuilder.build());
        }

        private ClassLoader resolveServerClassLoader() {
            try {
                if (Bukkit.getServer() != null) {
                    return Bukkit.getServer().getClass().getClassLoader();
                }
            } catch (RuntimeException ignored) {
            }
            return plugin.getClass().getClassLoader();
        }
    }
}
