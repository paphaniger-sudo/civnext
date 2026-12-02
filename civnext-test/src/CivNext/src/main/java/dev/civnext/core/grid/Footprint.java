package dev.civnext.core.grid;

public enum Footprint {
   S(1, 1),
   M(1, 2),
   L(2, 2),
   XL(4, 4),
   CUSTOM(0, 0);

   public final int chunksA;
   public final int chunksB;

   Footprint(int a, int b) {
      this.chunksA = a;
      this.chunksB = b;
   }

   public boolean fits(int sizeX, int sizeZ) {
      if (this == CUSTOM) {
         return true;
      }

      int cx = (sizeX + 15) / 16;
      int cz = (sizeZ + 15) / 16;
      return cx == this.chunksA && cz == this.chunksB || cx == this.chunksB && cz == this.chunksA;
   }

   public static Footprint parse(String s) {
      return switch (s.trim().toUpperCase()) {
         case "S", "1X1" -> S;
         case "M", "1X2", "2X1" -> M;
         case "L", "2X2" -> L;
         case "XL", "4X4" -> XL;
         default -> CUSTOM;
      };
   }
}
