package me.seetch.tolmach.testplugin;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import me.seetch.tolmach.Tolmach;
import me.seetch.tolmach.TranslationKeys;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public final class TolmachTestPlugin extends JavaPlugin {

    private static final LanguageId RU = LanguageId.of("ru_ru");

    private Tolmach tolmach;

    @Override
    public void onEnable() {
        tolmach = Tolmach.builder(this)
                .defaultLanguage(RU)
                .build();

        getLogger().info("Tolmach initialized for Minecraft " + tolmach.defaultVersion()
                + " (getMinecraftVersion=" + Bukkit.getMinecraftVersion()
                + ", getBukkitVersion=" + Bukkit.getBukkitVersion() + ")");

        CompletableFuture<LoadResult> enFuture = tolmach.loadLanguageAsync(LanguageId.EN_US);
        CompletableFuture<LoadResult> ruFuture = tolmach.loadLanguageAsync(RU);

        CompletableFuture.allOf(enFuture, ruFuture).whenComplete((ignored, error) ->
                Bukkit.getGlobalRegionScheduler().run(this, task -> {
                    try {
                        if (error != null) {
                            writeReport(false, List.of("Async load failed: " + error));
                        } else {
                            runVerification(enFuture.join(), ruFuture.join());
                        }
                    } catch (Throwable t) {
                        getLogger().log(Level.SEVERE, "Verification crashed", t);
                        writeReport(false, List.of("Verification crashed: " + t));
                    } finally {
                        Bukkit.shutdown();
                    }
                })
        );
    }

    @Override
    public void onDisable() {
        if (tolmach != null) {
            tolmach.close();
        }
    }

    private void runVerification(LoadResult enResult, LoadResult ruResult) {
        List<String> lines = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        lines.add("detectedVersion=" + tolmach.defaultVersion());
        lines.add("bukkitVersion=" + Bukkit.getBukkitVersion());
        lines.add("minecraftVersion=" + Bukkit.getMinecraftVersion());
        lines.add("javaVersion=" + System.getProperty("java.version"));
        lines.add("enResult=" + enResult);
        lines.add("ruResult=" + ruResult);

        if (!(enResult instanceof LoadResult.Loaded enLoaded)) {
            errors.add("Failed to load en_us: " + enResult);
        } else if (enLoaded.source() != LoadResult.LoadSource.SERVER_RESOURCE
                && enLoaded.source() != LoadResult.LoadSource.DISK_CACHE) {
            lines.add("NOTE: en_us loaded via " + enLoaded.source());
        }
        if (!(ruResult instanceof LoadResult.Loaded)) {
            errors.add("Failed to load ru_ru: " + ruResult);
        }

        List<String> missingMaterialEn = new ArrayList<>();
        List<String> missingMaterialRu = new ArrayList<>();
        int materialCount = 0;
        for (Material material : Material.values()) {
            if (material.isLegacy()) {
                continue;
            }
            materialCount++;
            String key = TranslationKeys.ofMaterial(material);
            if (tolmach.findTranslation(LanguageId.EN_US, key).isEmpty()) {
                missingMaterialEn.add(material.name() + " -> " + key);
            }
            if (tolmach.findTranslation(RU, key).isEmpty()) {
                missingMaterialRu.add(material.name() + " -> " + key);
            }
        }

        List<String> missingEffectEn = new ArrayList<>();
        List<String> missingEffectRu = new ArrayList<>();
        int effectCount = 0;
        Registry<PotionEffectType> effects = RegistryAccess.registryAccess().getRegistry(RegistryKey.MOB_EFFECT);
        for (PotionEffectType effect : effects) {
            effectCount++;
            String key = TranslationKeys.ofEffect(effect);
            if (tolmach.findTranslation(LanguageId.EN_US, key).isEmpty()) {
                missingEffectEn.add(effect.getKey() + " -> " + key);
            }
            if (tolmach.findTranslation(RU, key).isEmpty()) {
                missingEffectRu.add(effect.getKey() + " -> " + key);
            }
        }

        List<String> missingEnchantEn = new ArrayList<>();
        List<String> missingEnchantRu = new ArrayList<>();
        int enchantCount = 0;
        Registry<Enchantment> enchantments = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        for (Enchantment enchantment : enchantments) {
            enchantCount++;
            String key = TranslationKeys.ofEnchantment(enchantment);
            if (tolmach.findTranslation(LanguageId.EN_US, key).isEmpty()) {
                missingEnchantEn.add(enchantment.getKey() + " -> " + key);
            }
            if (tolmach.findTranslation(RU, key).isEmpty()) {
                missingEnchantRu.add(enchantment.getKey() + " -> " + key);
            }
        }

        List<String> missingEntityEn = new ArrayList<>();
        List<String> missingEntityRu = new ArrayList<>();
        int entityCount = 0;
        for (EntityType entityType : EntityType.values()) {
            if (entityType == EntityType.UNKNOWN) {
                continue;
            }
            entityCount++;
            String key = TranslationKeys.ofEntity(entityType);
            if (tolmach.findTranslation(LanguageId.EN_US, key).isEmpty()) {
                missingEntityEn.add(entityType.name() + " -> " + key);
            }
            if (tolmach.findTranslation(RU, key).isEmpty()) {
                missingEntityRu.add(entityType.name() + " -> " + key);
            }
        }

        lines.add("materials=" + materialCount + " missingEn=" + missingMaterialEn.size() + " missingRu=" + missingMaterialRu.size());
        lines.add("effects=" + effectCount + " missingEn=" + missingEffectEn.size() + " missingRu=" + missingEffectRu.size());
        lines.add("enchantments=" + enchantCount + " missingEn=" + missingEnchantEn.size() + " missingRu=" + missingEnchantRu.size());
        lines.add("entities=" + entityCount + " missingEn=" + missingEntityEn.size() + " missingRu=" + missingEntityRu.size());

        logMissing("material(en_us)", missingMaterialEn, lines);
        logMissing("material(ru_ru)", missingMaterialRu, lines);
        logMissing("effect(en_us)", missingEffectEn, lines);
        logMissing("effect(ru_ru)", missingEffectRu, lines);
        logMissing("enchantment(en_us)", missingEnchantEn, lines);
        logMissing("enchantment(ru_ru)", missingEnchantRu, lines);
        logMissing("entity(en_us)", missingEntityEn, lines);
        logMissing("entity(ru_ru)", missingEntityRu, lines);

        verifyItemStacks(lines, errors);

        boolean ok = errors.isEmpty();
        if (!errors.isEmpty()) {
            lines.add("ERRORS:");
            lines.addAll(errors);
        }
        writeReport(ok, lines);
    }

    private void verifyItemStacks(List<String> lines, List<String> errors) {
        ItemStack potion = new ItemStack(Material.POTION);
        potion.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(PotionType.LONG_SWIFTNESS));
        String potionEn = tolmach.translateItemType(LanguageId.EN_US, potion);
        String potionRu = tolmach.translateItemType(RU, potion);
        lines.add("item.potion.long_swiftness=" + potionEn + " | " + potionRu);
        if (potionEn.startsWith("item.")) {
            errors.add("Untranslated potion: " + potionEn);
        }

        ItemStack tippedArrow = new ItemStack(Material.TIPPED_ARROW);
        tippedArrow.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(PotionType.STRONG_POISON));
        String arrowEn = tolmach.translateItemType(LanguageId.EN_US, tippedArrow);
        String arrowRu = tolmach.translateItemType(RU, tippedArrow);
        lines.add("item.tipped_arrow.strong_poison=" + arrowEn + " | " + arrowRu);
        if (arrowEn.startsWith("item.")) {
            errors.add("Untranslated tipped arrow: " + arrowEn);
        }

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(Bukkit.createProfile("Notch")));
        String headEn = tolmach.translateItemType(LanguageId.EN_US, head);
        String headRu = tolmach.translateItemType(RU, head);
        lines.add("item.player_head.named=" + headEn + " | " + headRu);
        if (!headEn.contains("Notch") || !headRu.contains("Notch")) {
            errors.add("Named player head missing owner: " + headEn + " / " + headRu);
        }

        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.editMeta(meta -> {
            meta.displayName(Component.text("Custom Sword"));
            meta.itemName(Component.text("Item Sword"));
        });
        String swordType = tolmach.translateItemType(LanguageId.EN_US, sword);
        String swordDisplay = tolmach.translateItemDisplayName(LanguageId.EN_US, sword);
        lines.add("item.sword.type=" + swordType + " | display=" + swordDisplay);
        if (!"Diamond Sword".equals(swordType)) {
            errors.add("Expected type 'Diamond Sword', got: " + swordType);
        }
        if (!"Custom Sword".equals(swordDisplay)) {
            errors.add("Expected display 'Custom Sword', got: " + swordDisplay);
        }

        ItemStack itemNameOnly = new ItemStack(Material.DIAMOND_SWORD);
        itemNameOnly.editMeta(ItemMeta.class, meta -> meta.itemName(Component.text("Item Sword")));
        String itemNameDisplay = tolmach.translateItemDisplayName(LanguageId.EN_US, itemNameOnly);
        lines.add("item.sword.item_name_only=" + itemNameDisplay);
        if (!"Item Sword".equals(itemNameDisplay)) {
            errors.add("Expected item_name 'Item Sword', got: " + itemNameDisplay);
        }

        Component comp = tolmach.materialComponent(Material.DIAMOND_SWORD);
        if (!(comp instanceof TranslatableComponent tc) || tc.fallback() == null || tc.fallback().startsWith("item.")) {
            errors.add("Adventure component fallback invalid: " + comp);
        } else {
            lines.add("adventure.component=" + tc.key() + " fallback=" + tc.fallback());
        }
    }

    private void logMissing(String category, List<String> missing, List<String> lines) {
        if (missing.isEmpty()) {
            return;
        }
        getLogger().warning("Missing " + category + " keys (" + missing.size() + "):");
        for (String entry : missing) {
            getLogger().warning("  " + entry);
            lines.add("MISSING[" + category + "]: " + entry);
        }
    }

    private void writeReport(boolean ok, List<String> lines) {
        String header = ok ? "STATUS=PASS" : "STATUS=FAIL";
        getLogger().info("=== Tolmach Verification Report (" + header + ") ===");
        for (String line : lines) {
            getLogger().info(line);
        }
        try {
            Files.createDirectories(getDataFolder().toPath());
            Path report = getDataFolder().toPath().resolve("verification-report.txt");
            List<String> full = new ArrayList<>(lines.size() + 1);
            full.add(header);
            full.addAll(lines);
            Files.write(report, full, StandardCharsets.UTF_8);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Failed to write verification report", e);
        }
    }
}
