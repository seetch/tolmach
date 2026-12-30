package me.seetch.tolmach;

import com.destroystokyo.paper.profile.PlayerProfile;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.core.TolmachCore;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionType;

import java.lang.reflect.Method;

/**
 * Resolves Minecraft item type names and display names across Paper 1.21 through 26.x.
 */
final class ItemTranslationResolver {

    static final String AIR_KEY = "block.minecraft.air";
    static final String PLAYER_HEAD_KEY = "block.minecraft.player_head";
    static final String PLAYER_HEAD_NAMED_KEY = "block.minecraft.player_head.named";

    // Optional PotionMeta.hasCustomPotionName / getCustomPotionName introduced after Paper 1.21.0.
    private static final Method HAS_CUSTOM_POTION_NAME = findMethod(PotionMeta.class, "hasCustomPotionName");
    private static final Method GET_CUSTOM_POTION_NAME = findMethod(PotionMeta.class, "getCustomPotionName");

    private ItemTranslationResolver() {
    }

    static String resolveTypeKey(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return AIR_KEY;
        }
        Material type = item.getType();
        if (isPotionOrTippedArrow(type)) {
            return resolvePotionKey(type, item.hasItemMeta() ? item.getItemMeta() : null);
        }
        if (type == Material.PLAYER_HEAD) {
            String owner = extractSkullOwnerName(item.hasItemMeta() ? item.getItemMeta() : null);
            return owner != null ? PLAYER_HEAD_NAMED_KEY : PLAYER_HEAD_KEY;
        }
        if (!item.hasItemMeta()) {
            return TranslationKeys.ofMaterial(type);
        }
        return item.translationKey();
    }

    static String translateType(TolmachCore core, LanguageId language, ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return core.translate(language, AIR_KEY);
        }
        Material type = item.getType();
        if (type == Material.PLAYER_HEAD && item.hasItemMeta()) {
            String owner = extractSkullOwnerName(item.getItemMeta());
            if (owner != null) {
                String template = core.translate(language, PLAYER_HEAD_NAMED_KEY);
                return TolmachComponentRenderer.formatTemplate(template, new String[]{owner});
            }
            return core.translate(language, PLAYER_HEAD_KEY);
        }
        return core.translate(language, resolveTypeKey(item));
    }

    static Component typeComponent(TolmachCore core, LanguageId fallbackLanguage, ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return Component.translatable(AIR_KEY, core.translate(fallbackLanguage, AIR_KEY));
        }
        Material type = item.getType();
        if (type == Material.PLAYER_HEAD && item.hasItemMeta()) {
            String owner = extractSkullOwnerName(item.getItemMeta());
            if (owner != null) {
                String fallback = TolmachComponentRenderer.formatTemplate(
                        core.translate(fallbackLanguage, PLAYER_HEAD_NAMED_KEY),
                        new String[]{owner}
                );
                return Component.translatable(PLAYER_HEAD_NAMED_KEY, fallback, Component.text(owner));
            }
            return Component.translatable(PLAYER_HEAD_KEY, core.translate(fallbackLanguage, PLAYER_HEAD_KEY));
        }
        String key = resolveTypeKey(item);
        return Component.translatable(key, core.translate(fallbackLanguage, key));
    }

    static String translateDisplayName(TolmachCore core, LanguageId language, ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return core.translate(language, AIR_KEY);
        }
        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                Component customName = extractCustomName(meta);
                if (customName != null) {
                    return TolmachComponentRenderer.renderPlain(customName, core, language);
                }
                if (meta.hasItemName()) {
                    Component itemName = meta.itemName();
                    if (itemName != null) {
                        return TolmachComponentRenderer.renderPlain(itemName, core, language);
                    }
                }
            }
        }
        return translateType(core, language, item);
    }

    static Component displayNameComponent(TolmachCore core, LanguageId fallbackLanguage, ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return Component.translatable(AIR_KEY, core.translate(fallbackLanguage, AIR_KEY));
        }
        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                Component customName = extractCustomName(meta);
                if (customName != null) {
                    return customName;
                }
                if (meta.hasItemName()) {
                    Component itemName = meta.itemName();
                    if (itemName != null) {
                        return itemName;
                    }
                }
            }
        }
        return typeComponent(core, fallbackLanguage, item);
    }

    // In Paper 1.21 ItemMeta.displayName() maps to minecraft:custom_name, and in 26.x it delegates to customName().
    private static Component extractCustomName(ItemMeta meta) {
        if (!meta.hasDisplayName()) {
            return null;
        }
        return meta.displayName();
    }

    private static boolean isPotionOrTippedArrow(Material type) {
        return type == Material.POTION
                || type == Material.SPLASH_POTION
                || type == Material.LINGERING_POTION
                || type == Material.TIPPED_ARROW;
    }

    private static String resolvePotionKey(Material type, ItemMeta meta) {
        String materialKey = switch (type) {
            case POTION -> "potion";
            case SPLASH_POTION -> "splash_potion";
            case LINGERING_POTION -> "lingering_potion";
            case TIPPED_ARROW -> "tipped_arrow";
            default -> type.getKey().getKey();
        };

        if (meta instanceof PotionMeta potionMeta) {
            String customPotionName = extractCustomPotionName(potionMeta);
            if (customPotionName != null && !customPotionName.isEmpty()) {
                return "item.minecraft." + materialKey + ".effect." + customPotionName;
            }
            if (potionMeta.hasBasePotionType()) {
                PotionType base = potionMeta.getBasePotionType();
                if (base != null) {
                    NamespacedKey potionKey = base.getKey();
                    String effectKey = stripPotionVariantPrefix(potionKey.getKey());
                    return "item." + potionKey.getNamespace() + "." + materialKey + ".effect." + effectKey;
                }
            }
        }
        return "item.minecraft." + materialKey + ".effect.empty";
    }

    private static String stripPotionVariantPrefix(String key) {
        if (key.startsWith("long_")) {
            return key.substring("long_".length());
        }
        if (key.startsWith("strong_")) {
            return key.substring("strong_".length());
        }
        return key;
    }

    private static String extractCustomPotionName(PotionMeta meta) {
        if (HAS_CUSTOM_POTION_NAME == null || GET_CUSTOM_POTION_NAME == null) {
            return null;
        }
        try {
            Object has = HAS_CUSTOM_POTION_NAME.invoke(meta);
            if (Boolean.TRUE.equals(has)) {
                Object name = GET_CUSTOM_POTION_NAME.invoke(meta);
                return name instanceof String s ? s : null;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return null;
    }

    private static String extractSkullOwnerName(ItemMeta meta) {
        if (!(meta instanceof SkullMeta skullMeta)) {
            return null;
        }
        PlayerProfile paperProfile = skullMeta.getPlayerProfile();
        if (paperProfile != null && paperProfile.getName() != null && !paperProfile.getName().isBlank()) {
            return paperProfile.getName();
        }
        OfflinePlayer owning = skullMeta.getOwningPlayer();
        if (owning != null && owning.getName() != null && !owning.getName().isBlank()) {
            return owning.getName();
        }
        return null;
    }

    private static Method findMethod(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }
}
