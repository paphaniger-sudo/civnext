package dev.civnext.core.template;

public record TemplateBlock(int x, int y, int z, String spec, String[] signLines, String marker) {
   public boolean isAir() {
      return this.spec.equals("legacy:0:0")
         || this.spec.startsWith("legacy:0:")
         || this.spec.equals("minecraft:air")
         || this.spec.equals("minecraft:cave_air")
         || this.spec.equals("minecraft:void_air");
   }

   public int legacyId() {
      if (!this.spec.startsWith("legacy:")) {
         return -1;
      }

      String[] p = this.spec.split(":");
      return Integer.parseInt(p[1]);
   }

   public int legacyData() {
      if (!this.spec.startsWith("legacy:")) {
         return 0;
      }

      String[] p = this.spec.split(":");
      return p.length > 2 ? Integer.parseInt(p[2]) : 0;
   }
}
