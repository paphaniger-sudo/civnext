package dev.civnext.core.template;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Template {
   private final String id;
   private final int sizeX;
   private final int sizeY;
   private final int sizeZ;
   private final List<TemplateBlock> blocks;
   private final List<TemplateBlock> markers;

   public Template(String id, int sizeX, int sizeY, int sizeZ, List<TemplateBlock> blocks) {
      this.id = id;
      this.sizeX = sizeX;
      this.sizeY = sizeY;
      this.sizeZ = sizeZ;
      this.blocks = Collections.unmodifiableList(new ArrayList<>(blocks));
      List<TemplateBlock> m = new ArrayList<>();

      for (TemplateBlock b : blocks) {
         if (b.marker() != null) {
            m.add(b);
         }
      }

      this.markers = Collections.unmodifiableList(m);
   }

   public String id() {
      return this.id;
   }

   public int sizeX() {
      return this.sizeX;
   }

   public int sizeY() {
      return this.sizeY;
   }

   public int sizeZ() {
      return this.sizeZ;
   }

   public List<TemplateBlock> blocks() {
      return this.blocks;
   }

   public List<TemplateBlock> markers() {
      return this.markers;
   }

   public List<TemplateBlock> bottomLayer() {
      List<TemplateBlock> out = new ArrayList<>();

      for (TemplateBlock b : this.blocks) {
         if (b.y() == 0 && !b.isAir()) {
            out.add(b);
         }
      }

      return out;
   }

   public int chunksX() {
      return (this.sizeX + 15) / 16;
   }

   public int chunksZ() {
      return (this.sizeZ + 15) / 16;
   }
}
