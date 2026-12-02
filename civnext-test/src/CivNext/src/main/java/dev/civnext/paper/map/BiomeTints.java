package dev.civnext.paper.map;

import java.util.HashMap;
import java.util.Map;

/** Оттенки травы, листвы и воды по биому — ванильный климат (температура/осадки) и особые цвета. */
final class BiomeTints {
   /** grass/foliage/water — RGB без альфы. */
   record Tint(int grass, int foliage, int water) {
   }

   private record Climate(double temp, double downfall, int water, int grassOverride, int foliageOverride) {
   }

   private static final int WATER = 0x3F76E4;
   private static final Map<String, Climate> CLIMATE = new HashMap<>();
   private final Map<String, Tint> cache = new HashMap<>();
   private final BlockModels models;

   static {
      c("plains", 0.8, 0.4);
      c("sunflower_plains", 0.8, 0.4);
      c("snowy_plains", 0.0, 0.5);
      c("ice_spikes", 0.0, 0.5);
      c("desert", 2.0, 0.0);
      c("swamp", 0.8, 0.9, 0x617B64, 0x6A7039, 0x6A7039);
      c("mangrove_swamp", 0.8, 0.9, 0x3A7A6A, 0x6A7039, 0x8DB127);
      c("forest", 0.7, 0.8);
      c("flower_forest", 0.7, 0.8);
      c("birch_forest", 0.6, 0.6);
      c("old_growth_birch_forest", 0.6, 0.6);
      c("dark_forest", 0.7, 0.8, WATER, -2, 0);
      c("pale_garden", 0.7, 0.8, 0x76889D, 0x778272, 0x878D76);
      c("taiga", 0.25, 0.8);
      c("snowy_taiga", -0.5, 0.4, 0x3D57D6, 0, 0);
      c("old_growth_pine_taiga", 0.3, 0.8);
      c("old_growth_spruce_taiga", 0.25, 0.8);
      c("savanna", 2.0, 0.0);
      c("savanna_plateau", 2.0, 0.0);
      c("windswept_savanna", 2.0, 0.0);
      c("windswept_hills", 0.2, 0.3);
      c("windswept_gravelly_hills", 0.2, 0.3);
      c("windswept_forest", 0.2, 0.3);
      c("jungle", 0.95, 0.9);
      c("sparse_jungle", 0.95, 0.8);
      c("bamboo_jungle", 0.95, 0.9);
      c("badlands", 2.0, 0.0, WATER, 0x90814D, 0x9E814D);
      c("eroded_badlands", 2.0, 0.0, WATER, 0x90814D, 0x9E814D);
      c("wooded_badlands", 2.0, 0.0, WATER, 0x90814D, 0x9E814D);
      c("meadow", 0.5, 0.8, 0x0E4ECF, 0, 0);
      c("cherry_grove", 0.5, 0.8, 0x5DB7EF, 0xB6DB61, 0xB6DB61);
      c("grove", -0.2, 0.8);
      c("snowy_slopes", -0.3, 0.9);
      c("frozen_peaks", -0.7, 0.9);
      c("jagged_peaks", -0.7, 0.9);
      c("stony_peaks", 1.0, 0.3);
      c("river", 0.5, 0.5);
      c("frozen_river", 0.0, 0.5, 0x3938C9, 0, 0);
      c("beach", 0.8, 0.4);
      c("snowy_beach", 0.05, 0.3, 0x3D57D6, 0, 0);
      c("stony_shore", 0.2, 0.3);
      c("ocean", 0.5, 0.5);
      c("deep_ocean", 0.5, 0.5);
      c("cold_ocean", 0.5, 0.5, 0x3D57D6, 0, 0);
      c("deep_cold_ocean", 0.5, 0.5, 0x3D57D6, 0, 0);
      c("frozen_ocean", 0.0, 0.5, 0x3938C9, 0, 0);
      c("deep_frozen_ocean", 0.5, 0.5, 0x3938C9, 0, 0);
      c("lukewarm_ocean", 0.5, 0.5, 0x45ADF2, 0, 0);
      c("deep_lukewarm_ocean", 0.5, 0.5, 0x45ADF2, 0, 0);
      c("warm_ocean", 0.5, 0.5, 0x43D5EE, 0, 0);
      c("mushroom_fields", 0.9, 1.0);
      c("deep_dark", 0.8, 0.4);
      c("lush_caves", 0.5, 0.5);
      c("dripstone_caves", 0.8, 0.4);
   }

   private static void c(String id, double temp, double downfall) {
      c(id, temp, downfall, WATER, 0, 0);
   }

   /** grassOverride -2 — формула тёмного леса. */
   private static void c(String id, double temp, double downfall, int water, int grass, int foliage) {
      CLIMATE.put(id, new Climate(temp, downfall, water, grass, foliage));
   }

   BiomeTints(BlockModels models) {
      this.models = models;
   }

   Tint of(String biomeKey) {
      Tint t = this.cache.get(biomeKey);
      if (t == null) {
         Climate c = CLIMATE.getOrDefault(biomeKey, CLIMATE.get("plains"));
         int grass = this.models.grassColor(c.temp, c.downfall);
         if (c.grassOverride == -2) {
            grass = ((grass & 0xFEFEFE) + 0x28340A) >> 1;
         } else if (c.grassOverride != 0) {
            grass = c.grassOverride;
         }

         int foliage = c.foliageOverride != 0 ? c.foliageOverride : this.models.foliageColor(c.temp, c.downfall);
         t = new Tint(grass, foliage, c.water);
         this.cache.put(biomeKey, t);
      }

      return t;
   }
}
