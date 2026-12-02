package dev.civnext.gen;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

/**
 * Настройки зон из {@code plugins/CivNext/config.yml} (раздел {@code worldgen}): размер мира — {@code worldgen.pregen.size},
 * число и радиус зон — {@code worldgen.biomes.*} (0 — авто). Авто на карте 10000×10000: 3 мессы радиусом 700, 3 мега-тайги по 600,
 * 3 зоны ледяных пиков по 330 (вчетверо меньше по площади); на маленьких картах зон меньше и они мельче.
 */
public record ZoneSettings(boolean enabled, int area, int spawnSafe, int[] counts, int[] radii) {

    private static final int[] BASE_COUNT = {3, 3, 3};
    private static final int[] BASE_RADIUS = {700, 600, 330};
    private static final String[] KEY = {"badlands", "mega-taiga", "ice-spikes"};

    public static ZoneSettings load(File civnextConfig) {
        YamlConfiguration y = civnextConfig.isFile() ? YamlConfiguration.loadConfiguration(civnextConfig) : new YamlConfiguration();
        int area = Math.max(500, y.getInt("worldgen.pregen.size", 3000));
        ConfigurationSection b = y.getConfigurationSection("worldgen.biomes");
        boolean enabled = b == null || b.getBoolean("enabled", true);
        int safe = b == null ? 200 : b.getInt("spawn-safe", 200);
        double k = area / 10000.0;
        int[] counts = new int[3], radii = new int[3];
        for (int i = 0; i < 3; i++) {
            int c = b == null ? 0 : b.getInt(KEY[i] + ".count", 0);
            int r = b == null ? 0 : b.getInt(KEY[i] + ".radius", 0);
            counts[i] = c > 0 ? c : Math.max(1, (int) Math.round(BASE_COUNT[i] * k * k));
            radii[i] = r > 0 ? r : (int) Math.round(BASE_RADIUS[i] * Math.max(0.55, Math.min(1.0, k)));
        }
        return new ZoneSettings(enabled, area, safe, counts, radii);
    }

    public int count(Zone.Type t) {
        return counts[t.ordinal()];
    }

    public int radius(Zone.Type t) {
        return radii[t.ordinal()];
    }
}
