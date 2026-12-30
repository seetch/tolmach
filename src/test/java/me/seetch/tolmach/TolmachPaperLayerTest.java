package me.seetch.tolmach;

import com.destroystokyo.paper.profile.PlayerProfile;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;
import me.seetch.tolmach.core.TolmachCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.translation.Translatable;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TolmachPaperLayerTest {

    private Tolmach tolmach;
    private Plugin plugin;

    @BeforeEach
    void setUp() {
        TranslationKeys.clearCachesForTests();
        plugin = mock(Plugin.class);

        LanguageId ru = LanguageId.of("ru_ru");
        TolmachCore core = TolmachCore.builder()
                .defaultVersion(MinecraftVersion.parse("26.4.1"))
                .defaultLanguage(ru)
                .offlineMode(true)
                .customTranslations(ru, Map.ofEntries(
                        Map.entry("block.minecraft.air", "Воздух"),
                        Map.entry("block.minecraft.stone", "Камень"),
                        Map.entry("block.minecraft.player_head", "Голова игрока"),
                        Map.entry("block.minecraft.player_head.named", "Голова %s"),
                        Map.entry("item.minecraft.diamond_sword", "Алмазный меч"),
                        Map.entry("item.minecraft.potion.effect.swiftness", "Зелье стремительности"),
                        Map.entry("item.minecraft.splash_potion.effect.healing", "Взрывное зелье исцеления"),
                        Map.entry("item.minecraft.lingering_potion.effect.empty", "Несоздаваемое туманное зелье"),
                        Map.entry("item.minecraft.tipped_arrow.effect.poison", "Стрела отравления"),
                        Map.entry("effect.minecraft.speed", "Скорость"),
                        Map.entry("enchantment.minecraft.sharpness", "Острота"),
                        Map.entry("enchantment.myplugin.vampirism", "Вампиризм"),
                        Map.entry("tolmach.custom_blade", "Особый клинок")
                ))
                .customTranslations(LanguageId.EN_US, Map.ofEntries(
                        Map.entry("block.minecraft.stone", "Stone"),
                        Map.entry("block.minecraft.player_head.named", "%s's Head"),
                        Map.entry("item.minecraft.potion.effect.swiftness", "Potion of Swiftness"),
                        Map.entry("effect.minecraft.speed", "Speed")
                ))
                .build();

        tolmach = Tolmach.wrap(plugin, core);
    }

    @AfterEach
    void tearDown() {
        if (tolmach != null) {
            tolmach.close();
        }
    }

    @Test
    void publicApiUsesPotionEffectTypeInsteadOfBukkitEffect() {
        // Reproduces bug #2: Effect (particles/sounds) must not appear in Tolmach public methods.
        for (Method method : Tolmach.class.getMethods()) {
            for (Class<?> param : method.getParameterTypes()) {
                assertFalse(param == Effect.class, "Method must not accept org.bukkit.Effect: " + method);
            }
        }
        PotionEffectType speed = PotionEffectType.SPEED;
        assertEquals("Скорость", tolmach.translate(speed));
        assertEquals("Speed", tolmach.translate(LanguageId.EN_US, speed));
    }

    @Test
    void usesPaperTranslationKeyForEnchantmentsIncludingForeignNamespaces() {
        // Reproduces bug #4: delegates to Paper Translatable.translationKey(), supporting custom namespaces.
        Enchantment sharpness = Enchantment.SHARPNESS;
        Enchantment vampirism = new TestRegistryAccess.StubEnchantment(new NamespacedKey("myplugin", "vampirism"));

        assertEquals("Острота", tolmach.translate(sharpness));
        assertEquals("Вампиризм", tolmach.translate(vampirism));
        assertEquals("tolmach.custom_blade", TranslationKeys.custom("Custom-Blade"));
        assertEquals("item.myplugin.ruby", TranslationKeys.namespaced("item", new NamespacedKey("myplugin", "ruby")));
    }

    @Test
    void resolvesPotionAndTippedArrowTypeNamesIncludingLongStrongAndEmpty() {
        // Reproduces bug #5 for potions and tipped arrows.
        ItemStack swiftPotion = mockPotionItem(Material.POTION, PotionType.LONG_SWIFTNESS);
        ItemStack healSplash = mockPotionItem(Material.SPLASH_POTION, PotionType.STRONG_HEALING);
        ItemStack emptyLingering = mockPotionItem(Material.LINGERING_POTION, null);
        ItemStack poisonArrow = mockPotionItem(Material.TIPPED_ARROW, PotionType.STRONG_POISON);

        assertEquals("Зелье стремительности", tolmach.translateItemType(swiftPotion));
        assertEquals("Potion of Swiftness", tolmach.translateItemType(LanguageId.EN_US, swiftPotion));
        assertEquals("Взрывное зелье исцеления", tolmach.translateItemType(healSplash));
        assertEquals("Несоздаваемое туманное зелье", tolmach.translateItemType(emptyLingering));
        assertEquals("Стрела отравления", tolmach.translateItemType(poisonArrow));
    }

    @Test
    void resolvesPlayerHeadWithOwnerAndUnnamedHead() {
        // Reproduces bug #5 for player heads.
        PlayerProfile profile = mock(PlayerProfile.class);
        when(profile.getName()).thenReturn("Notch");

        SkullMeta namedMeta = mock(SkullMeta.class);
        when(namedMeta.getPlayerProfile()).thenReturn(profile);

        ItemStack namedHead = mock(ItemStack.class);
        when(namedHead.getType()).thenReturn(Material.PLAYER_HEAD);
        when(namedHead.hasItemMeta()).thenReturn(true);
        when(namedHead.getItemMeta()).thenReturn(namedMeta);

        assertEquals("Голова Notch", tolmach.translateItemType(namedHead));
        assertEquals("Notch's Head", tolmach.translateItemType(LanguageId.EN_US, namedHead));

        Component component = tolmach.itemTypeComponent(namedHead);
        var translatable = assertInstanceOf(TranslatableComponent.class, component);
        assertEquals("block.minecraft.player_head.named", translatable.key());
        assertEquals("Голова Notch", translatable.fallback());

        SkullMeta emptyMeta = mock(SkullMeta.class);
        ItemStack unnamedHead = mock(ItemStack.class);
        when(unnamedHead.getType()).thenReturn(Material.PLAYER_HEAD);
        when(unnamedHead.hasItemMeta()).thenReturn(true);
        when(unnamedHead.getItemMeta()).thenReturn(emptyMeta);

        assertEquals("Голова игрока", tolmach.translateItemType(unnamedHead));
    }

    @Test
    void distinguishesItemTypeFromCustomNameAndItemName() {
        // Reproduces bug #5: separate type name and display name with custom_name -> item_name -> type precedence.
        ItemMeta metaWithBoth = mock(ItemMeta.class);
        when(metaWithBoth.hasDisplayName()).thenReturn(true);
        when(metaWithBoth.displayName()).thenReturn(Component.text("Экскалибур"));
        when(metaWithBoth.hasItemName()).thenReturn(true);
        when(metaWithBoth.itemName()).thenReturn(Component.translatable("tolmach.custom_blade"));

        ItemStack swordCustom = mock(ItemStack.class);
        when(swordCustom.getType()).thenReturn(Material.DIAMOND_SWORD);
        when(swordCustom.hasItemMeta()).thenReturn(true);
        when(swordCustom.getItemMeta()).thenReturn(metaWithBoth);
        when(swordCustom.translationKey()).thenReturn("item.minecraft.diamond_sword");

        assertEquals("Алмазный меч", tolmach.translateItemType(swordCustom));
        assertEquals("Экскалибур", tolmach.translateItemDisplayName(swordCustom));

        ItemMeta metaWithItemNameOnly = mock(ItemMeta.class);
        when(metaWithItemNameOnly.hasDisplayName()).thenReturn(false);
        when(metaWithItemNameOnly.hasItemName()).thenReturn(true);
        when(metaWithItemNameOnly.itemName()).thenReturn(Component.translatable("tolmach.custom_blade"));

        ItemStack swordItemName = mock(ItemStack.class);
        when(swordItemName.getType()).thenReturn(Material.DIAMOND_SWORD);
        when(swordItemName.hasItemMeta()).thenReturn(true);
        when(swordItemName.getItemMeta()).thenReturn(metaWithItemNameOnly);
        when(swordItemName.translationKey()).thenReturn("item.minecraft.diamond_sword");

        assertEquals("Алмазный меч", tolmach.translateItemType(swordItemName));
        assertEquals("Особый клинок", tolmach.translateItemDisplayName(swordItemName));
    }

    @Test
    void translatesForPlayerLocaleAndBuildsAdventureTranslatableWithFallback() {
        Player englishPlayer = mock(Player.class);
        when(englishPlayer.locale()).thenReturn(Locale.US);

        Player russianPlayer = mock(Player.class);
        when(russianPlayer.locale()).thenReturn(Locale.forLanguageTag("ru-RU"));

        assertEquals("Stone", tolmach.translate(englishPlayer, "block.minecraft.stone"));
        assertEquals("Камень", tolmach.translate(russianPlayer, "block.minecraft.stone"));

        Component comp = tolmach.translatableComponent("block.minecraft.stone");
        var tc = assertInstanceOf(TranslatableComponent.class, comp);
        assertEquals("block.minecraft.stone", tc.key());
        assertEquals("Камень", tc.fallback());
    }

    private static ItemStack mockPotionItem(Material material, PotionType baseType) {
        PotionMeta meta = mock(PotionMeta.class);
        when(meta.hasBasePotionType()).thenReturn(baseType != null);
        when(meta.getBasePotionType()).thenReturn(baseType);

        ItemStack stack = mock(ItemStack.class, Mockito.withSettings());
        when(stack.getType()).thenReturn(material);
        when(stack.hasItemMeta()).thenReturn(true);
        when(stack.getItemMeta()).thenReturn(meta);
        return stack;
    }
}
