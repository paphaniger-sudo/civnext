package dev.civnext.gen;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.plugin.java.JavaPlugin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Генератор мира CivNext (загружается ДО миров, {@code load: STARTUP}). Подключается в {@code bukkit.yml}:
 * <pre>
 * worlds:
 *   world:
 *     generator: CivNextGen
 * </pre>
 * Отдаёт серверу {@link ZonedBiomeProvider}: ванильный мир с искусственно увеличенными областями мессы, мега-тайги и ледяных пиков.
 * Действует только на НОВЫЕ чанки — мир нужно создать заново. Зоны сохраняются в {@code zones-<мир>.yml}, чтобы смена настроек не
 * сдвигала их в уже созданном мире. Команда {@code /civbiomes list | map [блоков на пиксель] | tp <номер>}.
 */
public final class CivNextGen extends JavaPlugin {

    private final Map<String, ZonedBiomeProvider> providers = new HashMap<>();

    // Сервер принимает «генератор» из bukkit.yml только как ChunkGenerator: отдаём полностью ванильный (все этапы — ванильные),
    // свой у него только источник биомов.
    @Override
    public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        BiomeProvider biomes = getDefaultBiomeProvider(worldName, id);
        return new org.bukkit.generator.ChunkGenerator() {
            @Override
            public BiomeProvider getDefaultBiomeProvider(org.bukkit.generator.WorldInfo worldInfo) {
                return biomes;
            }

            @Override
            public boolean shouldGenerateNoise() {
                return true;
            }

            @Override
            public boolean shouldGenerateSurface() {
                return true;
            }

            @Override
            public boolean shouldGenerateCaves() {
                return true;
            }

            @Override
            public boolean shouldGenerateDecorations() {
                return true;
            }

            @Override
            public boolean shouldGenerateMobs() {
                return true;
            }

            @Override
            public boolean shouldGenerateStructures() {
                return true;
            }
        };
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(String worldName, String id) {
        return providers.computeIfAbsent(worldName, w -> {
            ZoneSettings s = ZoneSettings.load(new File(getDataFolder().getParentFile(), "CivNext/config.yml"));
            File file = new File(getDataFolder(), "zones-" + w + ".yml");
            ZonedBiomeProvider p = new ZonedBiomeProvider(s, zones -> save(file, zones));
            if (file.isFile()) {
                YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
                List<Zone> known = new ArrayList<>();
                for (Map<?, ?> m : y.getMapList("zones")) {
                    known.add(new Zone(Zone.Type.valueOf(String.valueOf(m.get("type"))), ((Number) m.get("x")).intValue(), ((Number) m.get("z")).intValue(),
                            ((Number) m.get("radius")).intValue(), ((Number) m.get("salt")).longValue()));
                }
                p.preset(known, y.getLong("seed"));
            }
            getLogger().info("Мир '" + w + "': зоны биомов " + (s.enabled() ? "включены" : "выключены") + ", карта " + s.area() + "×" + s.area()
                    + ", месса " + s.count(Zone.Type.BADLANDS) + "×r" + s.radius(Zone.Type.BADLANDS)
                    + ", мега-тайга " + s.count(Zone.Type.MEGA_TAIGA) + "×r" + s.radius(Zone.Type.MEGA_TAIGA)
                    + ", ледяные пики " + s.count(Zone.Type.ICE_SPIKES) + "×r" + s.radius(Zone.Type.ICE_SPIKES));
            return p;
        });
    }

    private void save(File file, List<Zone> zones) {
        getDataFolder().mkdirs();
        YamlConfiguration y = new YamlConfiguration();
        String world = file.getName().replaceFirst("^zones-", "").replaceFirst("\\.yml$", "");
        y.set("seed", providerSeed(world));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Zone z : zones) {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("type", z.type().name());
            m.put("x", z.x());
            m.put("z", z.z());
            m.put("radius", z.radius());
            m.put("salt", z.salt());
            list.add(m);
        }
        y.set("zones", list);
        try {
            y.save(file);
        } catch (IOException e) {
            getLogger().warning(file + ": " + e.getMessage());
        }
        for (Zone z : zones) getLogger().info("  зона " + z.type().ru + ": центр " + z.x() + " " + z.z() + ", радиус " + z.radius());
    }

    private long providerSeed(String world) {
        ZonedBiomeProvider p = providers.get(world);
        return p == null ? 0 : p.seed();
    }

    // ------------------------------------------------------------------ команда

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        World w = s instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
        ZonedBiomeProvider prov = providers.get(w.getName());
        if (prov == null) {
            s.sendMessage("§c[CivNextGen] Мир '" + w.getName() + "' создан не этим генератором (bukkit.yml → worlds." + w.getName() + ".generator: CivNextGen).");
            return true;
        }
        List<Zone> zones = prov.zones(w);
        String sub = a.length == 0 ? "list" : a[0].toLowerCase();
        switch (sub) {
            case "list" -> {
                s.sendMessage("§6[CivNextGen] §fЗоны биомов мира " + w.getName() + ": " + zones.size());
                for (int i = 0; i < zones.size(); i++) {
                    Zone z = zones.get(i);
                    s.sendMessage("§7" + (i + 1) + ". §e" + z.type().ru + " §7— центр §f" + z.x() + " " + z.z() + "§7, радиус §f" + z.radius());
                }
            }
            case "tp" -> {
                if (!(s instanceof Player p) || a.length < 2) {
                    s.sendMessage("§c/civbiomes tp <номер>");
                    return true;
                }
                Zone z = zones.get(Math.max(0, Math.min(zones.size() - 1, Integer.parseInt(a[1]) - 1)));
                w.getChunkAtAsync(z.x() >> 4, z.z() >> 4).thenRun(() -> {
                    int y = w.getHighestBlockYAt(z.x(), z.z()) + 2;
                    p.teleport(new Location(w, z.x() + 0.5, y, z.z() + 0.5));
                    p.sendMessage("§6[CivNextGen] §f" + z.type().ru + " §7— биом здесь: §f" + ZonedBiomeProvider.key(w.getBiome(z.x(), y - 2, z.z())));
                });
            }
            case "map" -> {
                int bpp = a.length > 1 ? Math.max(4, Integer.parseInt(a[1])) : 16;
                int area = Math.max(prov.area(), 1000);
                s.sendMessage("§6[CivNextGen] §7Рисую карту биомов " + area + "×" + area + " (" + bpp + " бл./пикс.)…");
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                    File out = new File(getDataFolder(), "biomes-" + w.getName() + ".png");
                    Map<String, Integer> stats = new HashMap<>();
                    try {
                        render(w, prov, area, bpp, out, stats);
                        Bukkit.getScheduler().runTask(this, () -> {
                            s.sendMessage("§6[CivNextGen] §fГотово: " + out.getPath());
                            long total = stats.values().stream().mapToLong(Integer::longValue).sum();
                            for (String k : List.of("badlands", "old_growth", "ice_spikes")) {
                                int n = stats.getOrDefault(k, 0);
                                s.sendMessage("§7  " + k + ": §f" + String.format("%.1f%%", 100.0 * n / Math.max(1, total)) + " карты");
                            }
                        });
                    } catch (IOException | RuntimeException e) {
                        Bukkit.getScheduler().runTask(this, () -> s.sendMessage("§c[CivNextGen] " + e));
                    }
                });
            }
            default -> s.sendMessage("§c/civbiomes list | map [блоков на пиксель] | tp <номер>");
        }
        return true;
    }

    /** PNG с биомами всей карты (по источнику биомов — не требует генерации чанков). */
    private void render(World w, ZonedBiomeProvider prov, int area, int bpp, File out, Map<String, Integer> stats) throws IOException {
        int n = area / bpp;
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        int half = area / 2;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int x = -half + i * bpp, z = -half + j * bpp;
                Biome b = prov.getBiome(w, x, 70, z);
                String k = ZonedBiomeProvider.key(b);
                img.setRGB(i, j, color(k));
                String cat = k.contains("badlands") ? "badlands" : k.startsWith("old_growth") && k.contains("taiga") ? "old_growth" : k.equals("ice_spikes") ? "ice_spikes" : "other";
                stats.merge(cat, 1, Integer::sum);
            }
        }
        // центры зон и спавн
        for (Zone z : prov.zones(w)) mark(img, (z.x() + half) / bpp, (z.z() + half) / bpp, 0xFFFFFF);
        mark(img, half / bpp, half / bpp, 0xFF0000);
        getDataFolder().mkdirs();
        ImageIO.write(img, "png", out);
    }

    private static void mark(BufferedImage img, int cx, int cz, int rgb) {
        for (int d = -3; d <= 3; d++) {
            if (cx + d >= 0 && cx + d < img.getWidth() && cz >= 0 && cz < img.getHeight()) img.setRGB(cx + d, cz, rgb);
            if (cz + d >= 0 && cz + d < img.getHeight() && cx >= 0 && cx < img.getWidth()) img.setRGB(cx, cz + d, rgb);
        }
    }

    private static int color(String k) {
        if (k.equals("eroded_badlands")) return 0xE07B39;
        if (k.equals("wooded_badlands")) return 0xA0582A;
        if (k.contains("badlands")) return 0xD2691E;
        if (k.equals("old_growth_pine_taiga")) return 0x0E6B5A;
        if (k.equals("old_growth_spruce_taiga")) return 0x138A6E;
        if (k.equals("ice_spikes")) return 0xA8E4F5;
        if (k.equals("frozen_river")) return 0x9FC9E8;
        if (k.startsWith("deep") && k.contains("ocean")) return 0x16357A;
        if (k.contains("frozen") && k.contains("ocean")) return 0x6B8FC9;
        if (k.contains("ocean")) return 0x1F4FA0;
        if (k.contains("river")) return 0x3F76E4;
        if (k.contains("beach") || k.contains("shore")) return 0xE8D9A0;
        if (k.contains("snowy") || k.contains("frozen") || k.equals("grove")) return 0xE6EEF2;
        if (k.contains("taiga")) return 0x3D7A5A;
        if (k.contains("desert")) return 0xE3D18A;
        if (k.contains("jungle") || k.contains("bamboo")) return 0x3AA12C;
        if (k.contains("swamp") || k.contains("mangrove")) return 0x4C6B3C;
        if (k.contains("savanna")) return 0xBDB25F;
        if (k.contains("peaks") || k.contains("windswept") || k.contains("stony")) return 0x9A9A9A;
        if (k.contains("mushroom")) return 0x9C6F9C;
        if (k.contains("cherry")) return 0xF0B0D0;
        if (k.contains("dark_forest")) return 0x2F5A1C;
        if (k.contains("forest") || k.contains("birch")) return 0x4F8F2F;
        if (k.contains("meadow")) return 0x9CC66A;
        if (k.contains("plains")) return 0x8DB360;
        return 0x777777;
    }
}
