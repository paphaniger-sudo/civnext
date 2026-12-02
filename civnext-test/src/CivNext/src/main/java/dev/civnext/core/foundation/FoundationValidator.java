package dev.civnext.core.foundation;

import dev.civnext.core.template.TemplateBlock;
import java.util.ArrayList;
import java.util.List;

public final class FoundationValidator {
   private final int shallowDepth;
   private final double shallowRequirement;
   private final double deepRequirement;
   private final int maxDepth;

   public FoundationValidator(int shallowDepth, double shallowRequirement, double deepRequirement, int maxDepth) {
      this.shallowDepth = shallowDepth;
      this.shallowRequirement = shallowRequirement;
      this.deepRequirement = deepRequirement;
      this.maxDepth = maxDepth;
   }

   public static FoundationValidator original() {
      return new FoundationValidator(10, 0.8, 0.24, 64);
   }

   public FoundationReport validate(List<TemplateBlock> bottomLayer, int cornerX, int cornerY, int cornerZ, BlockSampler world) {
      List<FoundationReport.Layer> layers = new ArrayList<>();
      if (bottomLayer.isEmpty()) {
         return new FoundationReport(true, layers, -1);
      }

      boolean valid = true;
      int firstBadY = -1;
      int depth = 0;

      for (int y = cornerY - 1; y >= world.minY() && depth < this.maxDepth; y--) {
         depth++;
         double sum = 0.0;

         for (TemplateBlock b : bottomLayer) {
            sum += world.reinforcementAt(cornerX + b.x(), y, cornerZ + b.z());
         }

         double ratio = sum / bottomLayer.size();
         double required = depth <= this.shallowDepth ? this.shallowRequirement : this.deepRequirement;
         boolean ok = ratio + 1.0E-9 >= required;
         layers.add(new FoundationReport.Layer(y, depth, ratio, required, ok));
         if (!ok && valid) {
            valid = false;
            firstBadY = y;
         }
      }

      return new FoundationReport(valid, layers, firstBadY);
   }
}
