package dev.civnext.paper.civ;

import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import java.util.BitSet;

public record Shape(String owner, String world, int minX, int minY, int minZ, int sx, int sy, int sz, BitSet cells) {
   public static Shape of(String owner, String world, int x, int y, int z, Template t) {
      BitSet bits = new BitSet(t.sizeX() * t.sizeY() * t.sizeZ());

      for (TemplateBlock b : t.blocks()) {
         if ((!b.isAir() || b.marker() != null) && b.x() >= 0 && b.y() >= 0 && b.z() >= 0 && b.x() < t.sizeX() && b.y() < t.sizeY() && b.z() < t.sizeZ()) {
            bits.set((b.y() * t.sizeZ() + b.z()) * t.sizeX() + b.x());
         }
      }

      return new Shape(owner, world, x, y, z, t.sizeX(), t.sizeY(), t.sizeZ(), bits);
   }

   public boolean inBox(String w, int x, int y, int z) {
      return this.world.equals(w)
         && x >= this.minX
         && y >= this.minY
         && z >= this.minZ
         && x < this.minX + this.sx
         && y < this.minY + this.sy
         && z < this.minZ + this.sz;
   }

   public boolean contains(String w, int x, int y, int z) {
      return !this.inBox(w, x, y, z) ? false : this.cells.get(((y - this.minY) * this.sz + (z - this.minZ)) * this.sx + (x - this.minX));
   }

   public boolean overlaps(String w, int x, int y, int z, int ox, int oy, int oz) {
      boolean box = this.world.equals(w)
         && x < this.minX + this.sx
         && x + ox > this.minX
         && y < this.minY + this.sy
         && y + oy > this.minY
         && z < this.minZ + this.sz
         && z + oz > this.minZ;
      if (!box || !this.sparse()) {
         return box;
      }

      // редкая форма (стена-линия по диагонали): пересечение — только по занятым клеткам
      int x0 = Math.max(x, this.minX);
      int x1 = Math.min(x + ox, this.minX + this.sx);
      int y0 = Math.max(y, this.minY);
      int y1 = Math.min(y + oy, this.minY + this.sy);
      int z0 = Math.max(z, this.minZ);
      int z1 = Math.min(z + oz, this.minZ + this.sz);
      for (int yy = y0; yy < y1; yy++) {
         for (int zz = z0; zz < z1; zz++) {
            for (int xx = x0; xx < x1; xx++) {
               if (this.cells.get(((yy - this.minY) * this.sz + (zz - this.minZ)) * this.sx + (xx - this.minX))) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** Занято меньше десятой части коробки — например, стена-линия. */
   public boolean sparse() {
      long volume = (long)this.sx * this.sy * this.sz;
      return volume > 4096 && this.cells.cardinality() * 10L < volume;
   }

   public int minChunkX() {
      return this.minX >> 4;
   }

   public int maxChunkX() {
      return this.minX + this.sx - 1 >> 4;
   }

   public int minChunkZ() {
      return this.minZ >> 4;
   }

   public int maxChunkZ() {
      return this.minZ + this.sz - 1 >> 4;
   }
}
