package dev.civnext.gen;

import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeParameterPoint;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.WorldInfo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Ванильные биомы + искусственные «зоны»: большие области Бесплодных земель (мессы), Мега-тайги (старовозрастные тайги) и Ледяных
 * пиков. Рельеф остаётся ванильным (в 1.18+ он не зависит от биома), меняются поверхность (терракота, подзол, снежные блоки), растения и
 * постройки. Внутри зоны не трогаются океаны, реки, пляжи, грибные острова и пещерные биомы; край зоны неровный (шум), с переходной
 * каймой (обычная тайга, снежная равнина).
 */
public final class ZonedBiomeProvider extends BiomeProvider {

    private final ZoneSettings settings;
    private final Consumer<List<Zone>> onPlaced;
    private volatile BiomeProvider vanilla;
    private volatile List<Zone> zones;
    private volatile long seed;
    private List<Zone> presetZones;
    private long presetSeed;

    public ZonedBiomeProvider(ZoneSettings settings, Consumer<List<Zone>> onPlaced) {
        this.settings = settings;
        this.onPlaced = onPlaced;
    }

    // ------------------------------------------------------------------ ванильный источник и зоны

    private BiomeProvider vanilla(WorldInfo w) {
        BiomeProvider v = vanilla;
        if (v == null) {
            synchronized (this) {
                v = vanilla;
                if (v == null) {
                    v = w.vanillaBiomeProvider();
                    vanilla = v;
                }
            }
        }
        return v;
    }

    public List<Zone> zones(WorldInfo w) {
        List<Zone> z = zones;
        if (z == null) {
            synchronized (this) {
                z = zones;
                if (z == null) {
                    seed = w.getSeed();
                    if (presetZones != null && presetSeed == seed) {
                        z = presetZones;                                        // этот мир уже размечен — берём сохранённые зоны
                        zones = z;
                    } else {
                        BiomeProvider v = vanilla(w);
                        z = settings.enabled() ? ZonePlanner.plan(settings, seed, (x, zz) -> isLand(v.getBiome(w, x, 70, zz))) : List.of();
                        zones = z;
                        if (onPlaced != null) onPlaced.accept(z);
                    }
                }
            }
        }
        return z;
    }

    /** Зоны, уже рассчитанные ранее для этого мира (из файла) — чтобы смена настроек не сдвигала их в готовом мире. */
    public void preset(List<Zone> known, long knownSeed) {
        this.presetZones = known;
        this.presetSeed = knownSeed;
    }

    public long seed() {
        return seed;
    }

    public int area() {
        return settings.area();
    }

    // ------------------------------------------------------------------ BiomeProvider

    @Override
    public Biome getBiome(WorldInfo w, int x, int y, int z) {
        return pick(w, x, y, z, vanilla(w).getBiome(w, x, y, z));
    }

    @Override
    public Biome getBiome(WorldInfo w, int x, int y, int z, BiomeParameterPoint p) {
        return pick(w, x, y, z, vanilla(w).getBiome(w, x, y, z));
    }

    @Override
    public List<Biome> getBiomes(WorldInfo w) {
        // вызывается ещё при создании мира, когда ванильный источник недоступен: отдаём все биомы Верхнего мира
        Set<Biome> all = new LinkedHashSet<>();
        for (Biome b : org.bukkit.Registry.BIOME) {
            String k = key(b);
            if (k.equals("nether_wastes") || k.equals("soul_sand_valley") || k.equals("crimson_forest") || k.equals("warped_forest")
                    || k.equals("basalt_deltas") || k.equals("the_end") || k.startsWith("end_") || k.equals("small_end_islands") || k.equals("the_void")) continue;
            all.add(b);
        }
        all.addAll(List.of(Biome.BADLANDS, Biome.WOODED_BADLANDS, Biome.ERODED_BADLANDS, Biome.OLD_GROWTH_PINE_TAIGA,
                Biome.OLD_GROWTH_SPRUCE_TAIGA, Biome.TAIGA, Biome.ICE_SPIKES, Biome.SNOWY_PLAINS, Biome.FROZEN_RIVER, Biome.SNOWY_BEACH));
        return new ArrayList<>(all);
    }

    private Biome pick(WorldInfo w, int x, int y, int z, Biome v) {
        List<Zone> zs = zones(w);
        if (zs.isEmpty()) return v;
        Zone best = null;
        double bestD = 1.0;
        for (Zone zone : zs) {
            double d = zone.depth(seed, x, z);
            if (d <= bestD) {
                best = zone;
                bestD = d;
            }
        }
        if (best == null) return v;
        String k = key(v);
        if (isCave(k)) return v;                                             // пещерные биомы (пышные, капельниковые, глубокая тьма) — как были
        if (best.type() == Zone.Type.ICE_SPIKES) {
            if (k.contains("river")) return Biome.FROZEN_RIVER;
            if (k.contains("beach")) return Biome.SNOWY_BEACH;
        }
        if (!isLand(v)) return v;
        double n = Noise.value(seed ^ best.salt() ^ 0x5DEECE66DL, x / 170.0, z / 170.0);
        return switch (best.type()) {
            case BADLANDS -> n > 0.35 ? Biome.WOODED_BADLANDS : n < -0.3 ? Biome.ERODED_BADLANDS : Biome.BADLANDS;
            case MEGA_TAIGA -> bestD > 0.88 ? Biome.TAIGA : n > 0 ? Biome.OLD_GROWTH_SPRUCE_TAIGA : Biome.OLD_GROWTH_PINE_TAIGA;
            case ICE_SPIKES -> bestD > 0.8 ? Biome.SNOWY_PLAINS : Biome.ICE_SPIKES;
        };
    }

    @SuppressWarnings("deprecation")
    static String key(Biome b) {
        return b == null ? "" : b.getKey().getKey().toLowerCase(Locale.ROOT);
    }

    private static boolean isCave(String k) {
        return k.contains("caves") || k.equals("deep_dark");
    }

    /** Суша: не океан, не река, не пляж и не грибной остров. */
    static boolean isLand(Biome b) {
        String k = key(b);
        return !(k.contains("ocean") || k.contains("river") || k.contains("beach") || k.contains("shore") || k.contains("mushroom")
                || isCave(k) || k.isEmpty() || k.equals("the_void"));
    }
}
