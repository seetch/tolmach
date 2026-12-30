package me.seetch.tolmach.examples;

import me.seetch.tolmach.Tolmach;
import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.LoadResult;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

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
