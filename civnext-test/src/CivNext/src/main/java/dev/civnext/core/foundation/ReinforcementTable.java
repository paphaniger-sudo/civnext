package dev.civnext.core.foundation;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class ReinforcementTable {
   private final Map<String, Double> values = new HashMap<>();
   private double defaultSolid = 1.0;
   private double defaultNonSolid = 0.0;

   public static ReinforcementTable defaults() {
      ReinforcementTable t = new ReinforcementTable();
      t.put("iron_block", 4.0);
      t.put("reinforced_deepslate", 4.0);

      for (String k : new String[]{
         "stone_bricks",
         "mossy_stone_bricks",
         "cracked_stone_bricks",
         "chiseled_stone_bricks",
         "deepslate_bricks",
         "cracked_deepslate_bricks",
         "deepslate_tiles",
         "cracked_deepslate_tiles",
         "polished_blackstone_bricks",
         "cracked_polished_blackstone_bricks",
         "obsidian",
         "crying_obsidian"
      }) {
         t.put(k, 3.0);
      }

      for (String k : new String[]{
         "stone",
         "smooth_stone",
         "deepslate",
         "polished_deepslate",
         "cobbled_deepslate",
         "andesite",
         "polished_andesite",
         "diorite",
         "polished_diorite",
         "granite",
         "polished_granite",
         "tuff",
         "polished_tuff",
         "blackstone",
         "polished_blackstone",
         "cobblestone",
         "mossy_cobblestone",
         "bedrock"
      }) {
         t.put(k, 2.0);
      }

      for (String k : new String[]{"air", "cave_air", "void_air", "water", "lava", "cobweb", "powder_snow", "scaffolding"}) {
         t.put(k, 0.0);
      }

      return t;
   }

   public void put(String key, double value) {
      this.values.put(normalize(key), value);
   }

   public void setDefaultSolid(double v) {
      this.defaultSolid = v;
   }

   public void setDefaultNonSolid(double v) {
      this.defaultNonSolid = v;
   }

   public double valueOf(String key, boolean solid) {
      Double v = this.values.get(normalize(key));
      if (v != null) {
         return v;
      } else {
         return solid ? this.defaultSolid : this.defaultNonSolid;
      }
   }

   private static String normalize(String key) {
      String k = key.toLowerCase(Locale.ROOT);
      return k.startsWith("minecraft:") ? k.substring("minecraft:".length()) : k;
   }
}
