package dev.civnext.core.culture;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class BiomeYieldTable {
   private final Map<String, BiomeYieldTable.Yield> yields = new HashMap<>();
   private BiomeYieldTable.Yield fallback = BiomeYieldTable.Yield.ZERO;

   public void put(String biome, BiomeYieldTable.Yield y) {
      this.yields.put(normalize(biome), y);
   }

   public void setFallback(BiomeYieldTable.Yield y) {
      this.fallback = y;
   }

   public BiomeYieldTable.Yield get(String biome) {
      return this.yields.getOrDefault(normalize(biome), this.fallback);
   }

   public boolean has(String biome) {
      return this.yields.containsKey(normalize(biome));
   }

   /** Ключи биомов таблицы (для справочника /wiki). */
   public java.util.Set<String> biomes() {
      return java.util.Collections.unmodifiableSet(this.yields.keySet());
   }

   public int size() {
      return this.yields.size();
   }

   private static String normalize(String s) {
      String k = s.toLowerCase(Locale.ROOT);
      int i = k.indexOf(58);
      return i >= 0 ? k.substring(i + 1) : k;
   }

   public record Yield(double hammers, double growth, double happiness, double beakers, double coins) {
      public static final BiomeYieldTable.Yield ZERO = new BiomeYieldTable.Yield(0.0, 0.0, 0.0, 0.0, 0.0);

      public BiomeYieldTable.Yield plus(BiomeYieldTable.Yield o) {
         return new BiomeYieldTable.Yield(
            this.hammers + o.hammers, this.growth + o.growth, this.happiness + o.happiness, this.beakers + o.beakers, this.coins + o.coins
         );
      }
   }
}
