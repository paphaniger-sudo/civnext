package dev.civnext.core.foundation;

import java.util.List;

public record FoundationReport(boolean valid, List<FoundationReport.Layer> layers, int firstBadY) {
   public double averageTop(int n) {
      if (this.layers.isEmpty()) {
         return 0.0;
      }

      int k = Math.min(n, this.layers.size());
      double s = 0.0;

      for (int i = 0; i < k; i++) {
         s += this.layers.get(i).ratio();
      }

      return s / k;
   }

   public record Layer(int y, int depth, double ratio, double required, boolean ok) {
   }
}
