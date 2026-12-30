package me.seetch.tolmach;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.translation.Translatable;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Resolves and caches Minecraft translation keys using Paper's Adventure Translatable API.
 */
public final class TranslationKeys {

    private static final String CUSTOM_PREFIX = "tolmach.";

    private static final AtomicReferenceArray<String> MATERIAL_KEYS =
            new AtomicReferenceArray<>(Material.values().length);
    private static final AtomicReferenceArray<String> ENTITY_KEYS =
            new AtomicReferenceArray<>(EntityType.values().length);
    private static final ConcurrentHashMap<PotionEffectType, String> EFFECT_KEYS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Enchantment, String> ENCHANTMENT_KEYS = new ConcurrentHashMap<>();

    private TranslationKeys() {
    }

    /**
     * Precomputes translation keys for all registered materials, entity types, potion effects,
     * and enchantments so hot-path lookups avoid repeated Paper bridge calls.
     */
    public static void prewarm() {
        for (Material material : Material.values()) {
            if (material.isLegacy()) {
                continue;
            }
            try {
                ofMaterial(material);
            } catch (RuntimeException ignored) {
                // Skip materials without a translation key on the current server version.
            }
        }
        for (EntityType entityType : EntityType.values()) {
            if (entityType == EntityType.UNKNOWN) {
                continue;
            }
            try {
                ofEntity(entityType);
            } catch (RuntimeException ignored) {
            }
        }
        try {
            RegistryAccess access = RegistryAccess.registryAccess();
            Registry<PotionEffectType> effects = access.getRegistry(RegistryKey.MOB_EFFECT);
            for (PotionEffectType effect : effects) {
                ofEffect(effect);
            }
            Registry<Enchantment> enchantments = access.getRegistry(RegistryKey.ENCHANTMENT);
            for (Enchantment enchantment : enchantments) {
                ofEnchantment(enchantment);
            }
        } catch (RuntimeException ignored) {
            // Safe when invoked in unit tests without an active Paper server.
        }
    }

    /**
     * Returns the translation key of any Adventure Translatable object.
     */
    public static String of(Translatable translatable) {
        Objects.requireNonNull(translatable, "translatable");
        return translatable.translationKey();
    }

    /**
     * Returns the cached translation key of a Material.
     */
    public static String ofMaterial(Material material) {
        Objects.requireNonNull(material, "material");
        int ordinal = material.ordinal();
        String cached = MATERIAL_KEYS.get(ordinal);
        if (cached != null) {
            return cached;
        }
        String key = material.translationKey();
        MATERIAL_KEYS.compareAndSet(ordinal, null, key);
        return key;
    }

    /**
     * Returns the cached translation key of a PotionEffectType.
     */
    public static String ofEffect(PotionEffectType effect) {
        Objects.requireNonNull(effect, "effect");
        return EFFECT_KEYS.computeIfAbsent(effect, Translatable::translationKey);
    }

    /**
     * Returns the cached translation key of an Enchantment.
     */
    public static String ofEnchantment(Enchantment enchantment) {
        Objects.requireNonNull(enchantment, "enchantment");
        return ENCHANTMENT_KEYS.computeIfAbsent(enchantment, Translatable::translationKey);
    }

    /**
     * Returns the cached translation key of an EntityType.
     */
    public static String ofEntity(EntityType entityType) {
        Objects.requireNonNull(entityType, "entityType");
        int ordinal = entityType.ordinal();
        String cached = ENTITY_KEYS.get(ordinal);
        if (cached != null) {
            return cached;
        }
        String key = entityType.translationKey();
        ENTITY_KEYS.compareAndSet(ordinal, null, key);
        return key;
    }

    /**
     * Returns the item type translation key, accounting for potions, tipped arrows, and player heads.
     */
    public static String ofItemType(ItemStack item) {
        return ItemTranslationResolver.resolveTypeKey(item);
    }

    /**
     * Builds a plugin-owned custom key prefixed with "tolmach.".
     */
    public static String custom(String key) {
        Objects.requireNonNull(key, "key");
        return CUSTOM_PREFIX + key.toLowerCase(Locale.ROOT)
                .replace(' ', '_')
                .replace('-', '_');
    }

    /**
     * Builds a translation key for a custom namespace, such as "item.myplugin.ruby".
     */
    public static String namespaced(String category, String namespace, String key) {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(key, "key");
        return category.toLowerCase(Locale.ROOT)
                + "." + namespace.toLowerCase(Locale.ROOT)
                + "." + key.toLowerCase(Locale.ROOT);
    }

    /**
     * Builds a translation key from a category and Bukkit NamespacedKey.
     */
    public static String namespaced(String category, NamespacedKey key) {
        Objects.requireNonNull(key, "key");
        return namespaced(category, key.getNamespace(), key.getKey());
    }

    /**
     * Clears internal key caches. Intended for test isolation only.
     */
    static void clearCachesForTests() {
        for (int i = 0; i < MATERIAL_KEYS.length(); i++) {
            MATERIAL_KEYS.set(i, null);
        }
        for (int i = 0; i < ENTITY_KEYS.length(); i++) {
            ENTITY_KEYS.set(i, null);
        }
        EFFECT_KEYS.clear();
        ENCHANTMENT_KEYS.clear();
    }
}
