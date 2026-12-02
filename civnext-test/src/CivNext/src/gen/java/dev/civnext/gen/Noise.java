package dev.civnext.gen;

/** Простой двумерный value-noise в диапазоне [-1, 1] (детерминированный от зерна, без внешних зависимостей). */
final class Noise {

    private Noise() {
    }

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return h;
    }

    private static double at(long seed, int x, int z) {
        long h = mix(seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL));
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    static double value(long seed, double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = smooth(x - x0), fz = smooth(z - z0);
        double a = at(seed, x0, z0), b = at(seed, x0 + 1, z0), c = at(seed, x0, z0 + 1), d = at(seed, x0 + 1, z0 + 1);
        double top = a + (b - a) * fx, bot = c + (d - c) * fx;
        return top + (bot - top) * fz;
    }
}
