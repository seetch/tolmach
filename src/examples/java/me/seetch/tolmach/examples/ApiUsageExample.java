package me.seetch.tolmach.examples;

import me.seetch.tolmach.Tolmach;
import me.seetch.tolmach.TranslationKeys;
import me.seetch.tolmach.api.LanguageId;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;

public final class ApiUsageExample {

    private ApiUsageExample() {
    }

    public static void demonstrateTranslations(Tolmach tolmach, Player player, ItemStack item) {
        LanguageId ru = LanguageId.of("ru_ru");

        String material = tolmach.translate(ru, Material.DIAMOND);
        String effect = tolmach.translate(ru, PotionEffectType.SPEED);
        String enchantment = tolmach.translate(ru, Enchantment.SHARPNESS);
        String entity = tolmach.translate(ru, EntityType.ZOMBIE);
        String byPlayerLocale = tolmach.translate(player, Material.NETHERITE_SWORD);

        // ItemStack: separate methods for underlying type and effective display name.
        String itemType = tolmach.translateItemType(ru, item);
        String itemDisplay = tolmach.translateItemDisplayName(ru, item);

        // Adventure component translated by the client with a server-side fallback string.
        Component clientTranslated = tolmach.itemTypeComponent(item);
        player.sendMessage(clientTranslated);

        // Plugin-owned custom keys and foreign namespaces.
        String customKey = TranslationKeys.custom("boss_blade");
        String foreignKey = TranslationKeys.namespaced("item", "myplugin", "ruby");
        tolmach.registerCustomTranslations(ru, Map.of(
                customKey, "Клинок босса",
                foreignKey, "Рубин"
        ));

        String customText = tolmach.translate(ru, customKey);
        String foreignText = tolmach.translate(ru, foreignKey);

        if (material.isEmpty() || effect.isEmpty() || enchantment.isEmpty() || entity.isEmpty()
                || byPlayerLocale.isEmpty() || itemType.isEmpty() || itemDisplay.isEmpty()
                || customText.isEmpty() || foreignText.isEmpty()) {
            throw new IllegalStateException("Unexpected empty translation");
        }
    }
}
