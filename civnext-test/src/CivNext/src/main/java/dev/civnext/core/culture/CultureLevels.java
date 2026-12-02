package dev.civnext.core.culture;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class CultureLevels {
   private final List<CultureLevels.Level> levels;

   public CultureLevels(List<CultureLevels.Level> levels) {
      List<CultureLevels.Level> sorted = new ArrayList<>(levels);
      sorted.sort(Comparator.comparingInt(CultureLevels.Level::level));
      if (sorted.isEmpty()) {
         throw new IllegalArgumentException("no culture levels");
      }

      this.levels = List.copyOf(sorted);
   }

   public static CultureLevels vimeworld() {
      return new CultureLevels(
         List.of(
            new CultureLevels.Level(1, 0.0, 8),
            new CultureLevels.Level(2, 500.0, 10),
            new CultureLevels.Level(3, 10000.0, 13),
            new CultureLevels.Level(4, 20000.0, 15),
            new CultureLevels.Level(5, 100000.0, 17),
            new CultureLevels.Level(6, 250000.0, 19),
            new CultureLevels.Level(7, 500000.0, 22),
            new CultureLevels.Level(8, 1000000.0, 26),
            new CultureLevels.Level(9, 2000000.0, 32),
            new CultureLevels.Level(10, 4000000.0, 40),
            new CultureLevels.Level(11, 6500000.0, 50)
         )
      );
   }

   public CultureLevels.Level forCulture(double culture) {
      CultureLevels.Level current = this.levels.get(0);

      for (CultureLevels.Level l : this.levels) {
         if (culture + 1.0E-9 >= l.requiredCulture()) {
            current = l;
         }
      }

      return current;
   }

   public CultureLevels.Level byNumber(int level) {
      for (CultureLevels.Level l : this.levels) {
         if (l.level() == level) {
            return l;
         }
      }

      throw new IllegalArgumentException("no culture level " + level);
   }

   public CultureLevels.Level next(CultureLevels.Level l) {
      int i = this.levels.indexOf(l);
      return i >= 0 && i + 1 < this.levels.size() ? this.levels.get(i + 1) : null;
   }

   public int maxLevel() {
      return this.levels.get(this.levels.size() - 1).level();
   }

   public List<CultureLevels.Level> all() {
      return this.levels;
   }

   public record Level(int level, double requiredCulture, int radiusChunks) {
   }
}
