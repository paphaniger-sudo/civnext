package dev.civnext.paper.world;

import dev.civnext.core.template.Legacy18;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

public final class LegacyBlockMapper {
   private static final String[] COLORS = new String[]{
      "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
   };
   private static final String[] WOODS = new String[]{"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"};
   private final Logger log;
   private final Map<Integer, BlockData> cache = new HashMap<>();
   private final Map<Integer, Material> legacyById = new HashMap<>();
   private boolean unsafeAvailable = true;
   private int unknownCount;

   public LegacyBlockMapper(Logger log) {
      this.log = log;

      try {
         for (Material m : Material.values()) {
            if (m.isLegacy()) {
               this.legacyById.put(m.getId(), m);
            }
         }
      } catch (Throwable t) {
         this.unsafeAvailable = false;
         log.warning("Legacy materials unavailable, using fallback table only: " + t);
      }
   }

   public BlockData map(int id, int data) {
      int key = id << 4 | data & 15;
      BlockData cached = this.cache.get(key);
      if (cached != null) {
         return cached.clone();
      }

      BlockData bd = null;
      String spec = Legacy18.spec(id, data);
      if (spec != null) {
         try {
            bd = Bukkit.createBlockData(spec);
         } catch (IllegalArgumentException e) {
            this.log.warning("Legacy " + id + ":" + data + " → " + spec + ": " + e.getMessage());
         }
      }

      if (bd == null && this.unsafeAvailable) {
         try {
            Material legacy = this.legacyById.get(id);
            if (legacy != null) {
               BlockData viaUnsafe = Bukkit.getUnsafe().fromLegacy(legacy, (byte)data);
               bd = viaUnsafe;
            }
         } catch (Throwable t) {
            this.unsafeAvailable = false;
            this.log.warning("UnsafeValues#fromLegacy failed, switching to fallback table: " + t);
         }
      }

      if (bd == null) {
         bd = this.fallback(id, data);
      }

      this.cache.put(key, bd);
      return bd.clone();
   }

   public int unknownCount() {
      return this.unknownCount;
   }

   private BlockData fallback(int id, int d) {
      String s = switch (id) {
         case 0 -> "air";
         case 1 -> {
            switch (d) {
               case 1:
                  yield "granite";
               case 2:
                  yield "polished_granite";
               case 3:
                  yield "diorite";
               case 4:
                  yield "polished_diorite";
               case 5:
                  yield "andesite";
               case 6:
                  yield "polished_andesite";
               default:
                  yield "stone";
            }
         }
         case 2 -> "grass_block";
         case 3 -> "dirt";
         case 4 -> "cobblestone";
         case 5 -> WOODS[Math.min(d, 5)] + "_planks";
         default -> id >= 219 && id <= 234 ? COLORS[id - 219] + "_shulker_box" : (id >= 235 && id <= 250 ? COLORS[id - 235] + "_glazed_terracotta" : null);
         case 7 -> "bedrock";
         case 8, 9 -> "water";
         case 10, 11 -> "lava";
         case 12 -> d == 1 ? "red_sand" : "sand";
         case 13 -> "gravel";
         case 17 -> WOODS[d & 3] + "_log";
         case 18 -> WOODS[d & 3] + "_leaves[persistent=true]";
         case 20 -> "glass";
         case 24 -> "sandstone";
         case 35 -> COLORS[d] + "_wool";
         case 41 -> "gold_block";
         case 42 -> "iron_block";
         case 43 -> "smooth_stone";
         case 44 -> d % 8 == 5 ? "stone_brick_slab" : "smooth_stone_slab";
         case 45 -> "bricks";
         case 48 -> "mossy_cobblestone";
         case 49 -> "obsidian";
         case 50 -> "torch";
         case 54 -> "chest";
         case 58 -> "crafting_table";
         case 61 -> "furnace";
         case 63 -> "oak_sign";
         case 65 -> "ladder";
         case 68 -> "oak_wall_sign";
         case 85 -> "oak_fence";
         case 89 -> "glowstone";
         case 98 -> {
            switch (d) {
               case 1:
                  yield "mossy_stone_bricks";
               case 2:
                  yield "cracked_stone_bricks";
               case 3:
                  yield "chiseled_stone_bricks";
               default:
                  yield "stone_bricks";
            }
         }
         case 102 -> "glass_pane";
         case 155 -> "quartz_block";
         case 159 -> COLORS[d] + "_terracotta";
         case 160 -> COLORS[d] + "_stained_glass_pane";
         case 171 -> COLORS[d] + "_carpet";
         // блоки 1.10–1.12
         case 201 -> "purpur_block";
         case 202 -> "purpur_pillar";
         case 206 -> "end_stone_bricks";
         case 208 -> "dirt_path";
         case 213 -> "magma_block";
         case 214 -> "nether_wart_block";
         case 215 -> "red_nether_bricks";
         case 216 -> "bone_block[axis=" + (d >= 8 ? "z" : (d >= 4 ? "x" : "y")) + "]";
         case 217 -> "air";
         case 218 -> "observer";
         case 251 -> COLORS[d] + "_concrete";
         case 252 -> COLORS[d] + "_concrete_powder";
      };
      if (s == null) {
         this.unknownCount++;
         this.log.warning("Неизвестный старый блок " + id + ":" + d + " — ставится камень");
         s = "stone";
      }

      return Bukkit.createBlockData("minecraft:" + s);
   }
}
