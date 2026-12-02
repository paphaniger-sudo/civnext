package dev.civnext.core.civ;

import java.util.List;
import java.util.TreeMap;

public final class TownLevels {
   private final TreeMap<Integer, TownLevels.Level> levels = new TreeMap<>();

   public TownLevels(List<TownLevels.Level> list) {
      for (TownLevels.Level l : list) {
         this.levels.put(l.level(), l);
      }
   }

   public TownLevels.Level get(int level) {
      TownLevels.Level l = this.levels.get(level);
      return l != null ? l : this.levels.firstEntry().getValue();
   }

   public TownLevels.Level next(int level) {
      return this.levels.get(level + 1);
   }

   public int max() {
      return this.levels.lastKey();
   }

   public static TownLevels original() {
      return new TownLevels(
         List.of(
            new TownLevels.Level(1, "Поселение", 500.0, 32, 500.0, 4, 0.0, null, 0.0),
            // названия, технологии и молоточки — по вики VimeWorld («Дерево улучшений») и древу 1.10.9
            new TownLevels.Level(2, "Село", 750.0, 64, 1000.0, 6, 10000.0, "tech_monarchy", 600.0),
            new TownLevels.Level(3, "Деревня", 1250.0, 80, 2000.0, 8, 20000.0, "tech_priesthood", 2000.0),
            new TownLevels.Level(4, "Большая деревня", 2000.0, 128, 3500.0, 12, 30000.0, "tech_writing", 3000.0),
            new TownLevels.Level(5, "Городок", 3500.0, 256, 5000.0, 15, 50000.0, "tech_currency", 3000.0),
            new TownLevels.Level(6, "Город", 5500.0, 512, 7500.0, 17, 125000.0, "tech_alchemy", 6000.0),
            new TownLevels.Level(7, "Большой город", 7000.0, 1024, 15000.0, 20, 250000.0, "tech_machinery", 12000.0),
            new TownLevels.Level(8, "Огромный город", 8000.0, 2048, 20000.0, 25, 500000.0, "tech_scientific_method", 25000.0),
            new TownLevels.Level(9, "Метрополис", 25000.0, 4096, 30000.0, 30, 1000000.0, "tech_innovation", 50000.0)
         )
      );
   }

   public record Level(int level, String title, double upkeep, int plots, double plotCost, int tileImprovements, double upgradeCost, String requiredTech, double hammers) {
   }
}
