package dev.civnext.gen;

/** Искусственная зона биома: центр, радиус и «соль» для шума неровного края. */
public record Zone(Type type, int x, int z, int radius, long salt) {

    public enum Type {
        BADLANDS("Бесплодные земли (месса)"), MEGA_TAIGA("Мега-тайга"), ICE_SPIKES("Ледяные пики");

        public final String ru;

        Type(String ru) {
            this.ru = ru;
        }
    }

    /**
     * Насколько точка «внутри» зоны: 0 — центр, 1 — край, больше 1 — снаружи. Край колышется на ±30% радиуса двумя октавами шума,
     * поэтому зона выглядит как естественное пятно, а не круг.
     */
    public double depth(long seed, int px, int pz) {
        double dx = px - x, dz = pz - z;
        double lim = radius * 1.35;
        if (Math.abs(dx) > lim || Math.abs(dz) > lim) return 99;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist > lim) return 99;
        double wob = 0.22 * Noise.value(seed ^ salt, px / (radius * 0.55), pz / (radius * 0.55))
                + 0.08 * Noise.value(seed ^ (salt * 31 + 7), px / (radius * 0.18), pz / (radius * 0.18));
        return dist / (radius * (1 + wob));
    }
}
