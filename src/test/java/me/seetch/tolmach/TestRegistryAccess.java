package me.seetch.tolmach;

import io.papermc.paper.enchantments.EnchantmentRarity;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentTarget;
import org.bukkit.entity.EntityCategory;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Minimal ServiceLoader implementation of Paper's RegistryAccess so Bukkit registry classes
 * (Enchantment, PotionEffectType) can initialize in unit tests without a running server.
 */
public final class TestRegistryAccess implements RegistryAccess {

    private static final Registry<Keyed> EMPTY = new Registry<>() {
        @Override
        public @Nullable Keyed get(@NotNull NamespacedKey key) {
            return null;
        }

        @Override
        public @NotNull Stream<Keyed> stream() {
            return Stream.empty();
        }

        @Override
        public @NotNull Iterator<Keyed> iterator() {
            return Collections.emptyIterator();
        }
    };

    private static final Registry<Enchantment> ENCHANTMENTS = new StubRegistry<>(StubEnchantment::new);
    private static final Registry<PotionEffectType> EFFECTS = new StubRegistry<>(StubPotionEffectType::new);

    @Override
    @SuppressWarnings("unchecked")
    public <T extends Keyed> @NotNull Registry<T> getRegistry(@NotNull RegistryKey<T> registryKey) {
        if (RegistryKey.ENCHANTMENT.equals(registryKey)) {
            return (Registry<T>) ENCHANTMENTS;
        }
        if (RegistryKey.MOB_EFFECT.equals(registryKey)) {
            return (Registry<T>) EFFECTS;
        }
        return (Registry<T>) EMPTY;
    }

    @Override
    @Deprecated
    @SuppressWarnings({"unchecked", "removal"})
    public <T extends Keyed> @Nullable Registry<T> getRegistry(@NotNull Class<T> type) {
        if (type == Enchantment.class) {
            return (Registry<T>) ENCHANTMENTS;
        }
        if (type == PotionEffectType.class) {
            return (Registry<T>) EFFECTS;
        }
        return (Registry<T>) EMPTY;
    }

    private static final class StubRegistry<T extends Keyed> implements Registry<T> {
        private final java.util.function.Function<NamespacedKey, T> factory;
        private final Map<NamespacedKey, T> entries = new ConcurrentHashMap<>();

        private StubRegistry(java.util.function.Function<NamespacedKey, T> factory) {
            this.factory = factory;
        }

        @Override
        public @NotNull T get(@NotNull NamespacedKey key) {
            return entries.computeIfAbsent(key, factory);
        }

        @Override
        public @NotNull Stream<T> stream() {
            return entries.values().stream();
        }

        @Override
        public @NotNull Iterator<T> iterator() {
            return entries.values().iterator();
        }
    }

    @SuppressWarnings({"deprecation", "removal"})
    static final class StubEnchantment extends Enchantment {
        private final NamespacedKey key;

        StubEnchantment(NamespacedKey key) {
            this.key = key;
        }

        @Override
        public @NotNull NamespacedKey getKey() {
            return key;
        }

        @Override
        public @NotNull String translationKey() {
            return "enchantment." + key.getNamespace() + "." + key.getKey();
        }

        @Override
        public @NotNull String getTranslationKey() {
            return translationKey();
        }

        @Override public @NotNull String getName() { return key.getKey(); }
        @Override public int getMaxLevel() { return 1; }
        @Override public int getStartLevel() { return 1; }
        @Override public @NotNull EnchantmentTarget getItemTarget() { return EnchantmentTarget.ALL; }
        @Override public boolean isTreasure() { return false; }
        @Override public boolean isCursed() { return false; }
        @Override public boolean conflictsWith(@NotNull Enchantment other) { return false; }
        @Override public boolean canEnchantItem(@NotNull ItemStack item) { return true; }
        @Override public @NotNull Component displayName(int level) { return Component.translatable(translationKey()); }
        @Override public boolean isTradeable() { return true; }
        @Override public boolean isDiscoverable() { return true; }
        @Override public int getMinModifiedCost(int level) { return 1; }
        @Override public int getMaxModifiedCost(int level) { return 10; }
        @Override public int getAnvilCost() { return 1; }
        @Override public @NotNull EnchantmentRarity getRarity() { return EnchantmentRarity.COMMON; }
        @Override public float getDamageIncrease(int level, @NotNull EntityCategory entityCategory) { return 0; }
        @Override public float getDamageIncrease(int level, @NotNull EntityType entityType) { return 0; }
        @Override public @NotNull Set<EquipmentSlotGroup> getActiveSlotGroups() { return Set.of(); }
    }

    @SuppressWarnings({"deprecation", "removal"})
    static final class StubPotionEffectType extends PotionEffectType {
        private final NamespacedKey key;

        StubPotionEffectType(NamespacedKey key) {
            this.key = key;
        }

        @Override
        public @NotNull NamespacedKey getKey() {
            return key;
        }

        @Override
        public @NotNull String translationKey() {
            return "effect." + key.getNamespace() + "." + key.getKey();
        }

        @Override
        public @NotNull String getTranslationKey() {
            return translationKey();
        }

        @Override public @NotNull PotionEffect createEffect(int duration, int amplifier) {
            throw new UnsupportedOperationException();
        }
        @Override public double getDurationModifier() { return 1.0; }
        @Override public int getId() { return 0; }
        @Override public @NotNull String getName() { return key.getKey(); }
        @Override public boolean isInstant() { return false; }
        @Override public @NotNull PotionEffectTypeCategory getCategory() { return PotionEffectTypeCategory.NEUTRAL; }
        @Override public @NotNull Category getEffectCategory() { return Category.NEUTRAL; }
        @Override public @NotNull Color getColor() { return Color.WHITE; }
        @Override public @NotNull Map<org.bukkit.attribute.Attribute, org.bukkit.attribute.AttributeModifier> getEffectAttributes() {
            return Map.of();
        }
        @Override public double getAttributeModifierAmount(@NotNull org.bukkit.attribute.Attribute attribute, int effectAmplifier) {
            return 0;
        }
    }
}
