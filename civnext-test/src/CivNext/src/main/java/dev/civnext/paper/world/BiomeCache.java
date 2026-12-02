package dev.civnext.paper.world;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.World;
import org.bukkit.block.Biome;

public final class BiomeCache {
   private final Map<String, String> cache = new HashMap<>();
   private final Set<String> pending = new HashSet<>();
   private final int maxPending;

   public BiomeCache(int maxPending) {
      this.maxPending = maxPending;
   }

   public String biomeAt(World w, int cx, int cz) {
      String key = w.getName() + ":" + cx + ":" + cz;
      String b = this.cache.get(key);
      if (b != null) {
         return b;
      }

      if (w.isChunkLoaded(cx, cz)) {
         b = sample(w, cx, cz);
         this.cache.put(key, b);
         return b;
      }

      b = computed(w, cx, cz);
      if (b != null) {
         this.cache.put(key, b);
      }

      return b;
   }

   public int pendingCount() {
      return this.pending.size();
   }

   public int cachedCount() {
      return this.cache.size();
   }

   private static String computed(World w, int cx, int cz) {
      int x = (cx << 4) + 8;
      int z = (cz << 4) + 8;
      String last = null;

      for (int y : new int[]{110, 80, 150, 64}) {
         String id = w.getComputedBiome(x, y, z).getKey().getKey();
         last = id;
         if (!id.contains("caves") && !id.equals("deep_dark")) {
            return id;
         }
      }

      return last;
   }

   private static String sample(World w, int cx, int cz) {
      int x = (cx << 4) + 8;
      int z = (cz << 4) + 8;
      int y = w.getHighestBlockYAt(x, z);
      Biome biome = w.getBiome(x, y, z);
      return biome.getKey().getKey();
   }
}
