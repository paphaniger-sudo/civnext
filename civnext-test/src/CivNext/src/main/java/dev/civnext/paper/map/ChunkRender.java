package dev.civnext.paper.map;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;

/**
 * Чанк сверху — 64×64 пикселя (4 на блок), как плитка Dynmap «iso_S_90_lowres»: верх блоков текстурами,
 * полупрозрачная вода с глубиной, оттенки биома, лёгкая тень у уступов рельефа (ступенчатые «горизонтали»).
 * Работает с ChunkSnapshot — можно вызывать не из главного потока (но из одного потока: кэши не синхронизированы).
 */
final class ChunkRender {
   static final int SUB = BlockModels.SUB;
   static final int PX = 16 * SUB;
   private static final double WATER_ALPHA = 0.45;
   private static final double SHADOW = 0.955;
   private final BlockModels models;
   private final BiomeTints tints;
   private final Map<Biome, BiomeTints.Tint> biomeTints = new HashMap<>();

   /** Пиксели чанка и высоты его южного ряда / восточной колонки (для теней соседей). */
   record Result(int[] argb, short[] southRow, short[] eastCol, int hash) {
   }

   private final double waterAvg;

   ChunkRender(BlockModels models) {
      this.models = models;
      this.tints = new BiomeTints(models);
      double sum = 0.0;

      for (int v : models.waterLum()) {
         sum += v;
      }

      this.waterAvg = Math.max(1.0, sum / models.waterLum().length);
   }

   Result render(ChunkSnapshot s, int minY, short[] northRow, short[] westCol) {
      int[] out = new int[PX * PX];
      short[] heights = new short[256];
      boolean[] water = new boolean[256];
      double[] r = new double[SUB * SUB];
      double[] g = new double[SUB * SUB];
      double[] b = new double[SUB * SUB];
      double[] a = new double[SUB * SUB];
      int[] waterLum = this.models.waterLum();

      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            int top = s.getHighestBlockYAt(x, z);
            heights[z * 16 + x] = (short)top;
            if (top < minY) {
               continue;
            }

            Arrays.fill(r, 0.0);
            Arrays.fill(g, 0.0);
            Arrays.fill(b, 0.0);
            Arrays.fill(a, 0.0);
            BiomeTints.Tint tint = this.tint(s, x, top, z);
            int surface = Integer.MIN_VALUE;
            boolean wet = false;

            for (int y = top; y >= minY && y > top - 128; y--) {
               BlockData d = s.getBlockData(x, y, z);
               Material m = d.getMaterial();
               if (m.isAir()) {
                  continue;
               }

               if (m == Material.WATER || m == Material.BUBBLE_COLUMN) {
                  if (surface == Integer.MIN_VALUE) {
                     surface = y;
                     wet = true;
                  }

                  // глубокая вода сходится к цвету океана на карте VimeWorld (≈30,44,162 при обычном оттенке 3F76E4)
                  int wc = tint.water();

                  for (int i = 0; i < a.length; i++) {
                     double l = waterLum[i] / this.waterAvg;
                     int rgb = clamp((wc >> 16 & 0xFF) * 0.48 * l) << 16 | clamp((wc >> 8 & 0xFF) * 0.37 * l) << 8 | clamp((wc & 0xFF) * 0.71 * l);
                     blend(r, g, b, a, i, rgb, 1.0, WATER_ALPHA);
                  }
               } else {
                  int[] px;
                  boolean[] tinted;
                  int tintColor;
                  if (m == Material.LAVA) {
                     px = this.models.lavaTop();
                     tinted = null;
                     tintColor = 0;
                  } else {
                     BlockModels.Top t = this.models.top(d);
                     px = t.argb();
                     tinted = t.tinted();
                     tintColor = switch (t.tint()) {
                        case BlockModels.TINT_FOLIAGE -> tint.foliage();
                        case BlockModels.TINT_WATER -> tint.water();
                        case BlockModels.TINT_FIXED -> t.fixedColor();
                        default -> tint.grass();
                     };
                  }

                  boolean hit = false;

                  for (int i = 0; i < a.length; i++) {
                     int c = px[i];
                     int ca = c >>> 24;
                     if (ca != 0 && a[i] < 0.995) {
                        int rgb = tinted != null && tinted[i] ? multiply(c, tintColor) : c & 0xFFFFFF;
                        blend(r, g, b, a, i, rgb, 1.0, ca / 255.0);
                        hit = true;
                     }
                  }

                  if (hit && surface == Integer.MIN_VALUE) {
                     surface = y;
                  }
               }

               if (opaque(a)) {
                  break;
               }
            }

            heights[z * 16 + x] = (short)(surface == Integer.MIN_VALUE ? top : surface);
            water[z * 16 + x] = wet;

            for (int j = 0; j < SUB; j++) {
               for (int i = 0; i < SUB; i++) {
                  int k = j * SUB + i;
                  out[(z * SUB + j) * PX + x * SUB + i] = 0xFF000000 | clamp(r[k]) << 16 | clamp(g[k]) << 8 | clamp(b[k]);
               }
            }
         }
      }

      // тень у уступа: блок ниже северного или западного соседа чуть темнее (как освещение Dynmap «shadows»)
      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            int idx = z * 16 + x;
            if (water[idx] || out[z * SUB * PX + x * SUB] == 0) {
               continue;
            }

            int h = heights[idx];
            int hn = z > 0 ? heights[idx - 16] : (northRow != null ? northRow[x] : h);
            int hw = x > 0 ? heights[idx - 1] : (westCol != null ? westCol[z] : h);
            if (hn > h || hw > h) {
               for (int j = 0; j < SUB; j++) {
                  for (int i = 0; i < SUB; i++) {
                     int p = (z * SUB + j) * PX + x * SUB + i;
                     out[p] = 0xFF000000 | BlockModels.scale(out[p], SHADOW);
                  }
               }
            }
         }
      }

      short[] south = new short[16];
      short[] east = new short[16];

      for (int i = 0; i < 16; i++) {
         south[i] = heights[15 * 16 + i];
         east[i] = heights[i * 16 + 15];
      }

      return new Result(out, south, east, Arrays.hashCode(out));
   }

   private BiomeTints.Tint tint(ChunkSnapshot s, int x, int y, int z) {
      Biome biome;
      try {
         biome = s.getBiome(x, y, z);
      } catch (RuntimeException e) {
         return this.tints.of("plains");
      }

      BiomeTints.Tint t = this.biomeTints.get(biome);
      if (t == null) {
         t = this.tints.of(biome.getKey().getKey());
         this.biomeTints.put(biome, t);
      }

      return t;
   }

   private static void blend(double[] r, double[] g, double[] b, double[] a, int i, int rgb, double k, double alpha) {
      double w = (1.0 - a[i]) * alpha;
      r[i] += w * (rgb >> 16 & 0xFF) * k;
      g[i] += w * (rgb >> 8 & 0xFF) * k;
      b[i] += w * (rgb & 0xFF) * k;
      a[i] += w;
   }

   private static boolean opaque(double[] a) {
      for (double v : a) {
         if (v < 0.995) {
            return false;
         }
      }

      return true;
   }

   private static int multiply(int c, int tint) {
      int r = (c >> 16 & 0xFF) * (tint >> 16 & 0xFF) / 255;
      int g = (c >> 8 & 0xFF) * (tint >> 8 & 0xFF) / 255;
      int b = (c & 0xFF) * (tint & 0xFF) / 255;
      return r << 16 | g << 8 | b;
   }

   private static int clamp(double v) {
      return Math.max(0, Math.min(255, (int)Math.round(v)));
   }
}
