package dev.civnext.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Расстановка зон по карте: случайно (от зерна мира), но так, чтобы зоны не пересекались, не накрывали спавн и стояли на суше
 * (по ванильным биомам: из 13 точек круга не меньше 10 — суша; если места не нашлось — требование ослабляется).
 */
final class ZonePlanner {

    interface LandTest {
        boolean land(int x, int z);
    }

    private ZonePlanner() {
    }

    static List<Zone> plan(ZoneSettings s, long seed, LandTest land) {
        SplittableRandom rnd = new SplittableRandom(seed ^ 0xC1F7E57L);
        List<Zone> out = new ArrayList<>();
        int half = s.area() / 2;
        for (Zone.Type t : Zone.Type.values()) {
            int r = s.radius(t);
            for (int n = 0; n < s.count(t); n++) {
                Zone placed = null;
                for (int attempt = 0; attempt < 4000 && placed == null; attempt++) {
                    int need = attempt < 1500 ? 10 : attempt < 3000 ? 7 : 0;
                    double sepK = attempt < 3000 ? 1.15 : 0.9;
                    int max = Math.max(1, half - (int) (r * 0.95));                  // зона целиком внутри границы мира
                    int x = rnd.nextInt(-max, max + 1), z = rnd.nextInt(-max, max + 1);
                    if (Math.hypot(x, z) < s.spawnSafe() + r * 1.25) continue;
                    boolean clash = false;
                    for (Zone o : out) {
                        if (Math.hypot(x - o.x(), z - o.z()) < (r + o.radius()) * sepK + 100) {
                            clash = true;
                            break;
                        }
                    }
                    if (clash) continue;
                    if (need > 0 && landScore(land, x, z, r) < need) continue;
                    placed = new Zone(t, x, z, r, rnd.nextLong());
                }
                if (placed != null) out.add(placed);
            }
        }
        return out;
    }

    private static int landScore(LandTest land, int x, int z, int r) {
        int n = land.land(x, z) ? 1 : 0;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            if (land.land(x + (int) (Math.cos(a) * r * 0.5), z + (int) (Math.sin(a) * r * 0.5))) n++;
            if (land.land(x + (int) (Math.cos(a + 0.5) * r * 0.85), z + (int) (Math.sin(a + 0.5) * r * 0.85))) n++;
        }
        return n;
    }
}
