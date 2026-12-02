package dev.civnext.core.grid;

public final class ChunkGrid {
   private ChunkGrid() {
   }

   public static int chunkOf(int block) {
      return block >> 4;
   }

   public static int snapDown(int block) {
      return block >> 4 << 4;
   }

   public static int[] cornerInFront(int playerX, int playerZ, String facing, int chunksX, int chunksZ) {
      int cx = chunkOf(playerX);
      int cz = chunkOf(playerZ);
      switch (facing) {
         case "north":
            cz -= chunksZ;
            cx -= (chunksX - 1) / 2;
            break;
         case "south":
            cz++;
            cx -= (chunksX - 1) / 2;
            break;
         case "west":
            cx -= chunksX;
            cz -= (chunksZ - 1) / 2;
            break;
         default:
            cx++;
            cz -= (chunksZ - 1) / 2;
      }

      return new int[]{cx << 4, cz << 4};
   }

   /**
    * Культура — ромб, как на карте VimeWorld: чанк входит, если манхэттенское расстояние до центрального чанка
    * строго меньше радиуса уровня (у 11-го уровня с радиусом 50 вершина ромба — в 49 чанках от центра).
    */
   public static boolean inCultureRadius(int centerCx, int centerCz, int cx, int cz, int radius) {
      return cultureDistance(centerCx, centerCz, cx, cz) < radius;
   }

   /** Расстояние «по культуре» между чанками — манхэттенское (ромбы). */
   public static long cultureDistance(int ax, int az, int bx, int bz) {
      return Math.abs((long)ax - bx) + Math.abs((long)az - bz);
   }
}
