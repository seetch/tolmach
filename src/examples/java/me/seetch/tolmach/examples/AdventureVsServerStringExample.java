package me.seetch.tolmach.examples;

import me.seetch.tolmach.Tolmach;
import me.seetch.tolmach.api.LanguageId;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

public final class AdventureVsServerStringExample {

    private AdventureVsServerStringExample() {
    }

    // In-game messages for vanilla objects do not need Tolmach: the Minecraft client translates them.
    public static void sendToPlayerWithoutTolmach(Player player) {
        player.sendMessage(Component.translatable(Material.DIAMOND_SWORD.translationKey()));
    }

    // Logs, Discord webhooks, web panels, and exports need a plain server-side string.
    public static void logAndNotifyOutsideGame(Tolmach tolmach, Consumer<String> discordWebhook) {
        String name = tolmach.translate(LanguageId.of("ru_ru"), Material.DIAMOND_SWORD);
        discordWebhook.accept("Player crafted: " + name);
    }
}
