package dev.civnext.core.economy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Production {
   public static final int COTTAGE_MAX = 6;
   public static final int MINE_MAX = 5;
   private static final int[][] COTTAGE_FOOD = new int[][]{{1, 1, 0, 0}, {2, 2, 1, 0}, {3, 4, 4, 0}, {4, 5, 5, 0}, {5, 6, 6, 1}, {7, 9, 9, 3}};
   private static final int[] COTTAGE_COINS = new int[]{80, 175, 290, 360, 450, 540};
   private static final double[][] COTTAGE_RES = new double[][]{
      {2.0, 1.0, 0.0, 0.0, 0.0, 0.0},
      {4.0, 2.0, 0.5, 0.0, 0.0, 0.0},
      {8.0, 3.0, 1.0, 0.0, 0.25, 0.0},
      {10.0, 5.0, 2.0, 0.0, 0.5, 0.0},
      {12.0, 7.0, 3.0, 0.5, 1.0, 0.5},
      {16.0, 12.0, 4.0, 0.5, 2.0, 1.0}
   };
   private static final int[] HOURS = new int[]{24, 48, 96, 120, 144, 288};
   private static final int[] MINE_REDSTONE = new int[]{10, 15, 20, 25, 30};
   private static final int[] MINE_HAMMERS = new int[]{100, 125, 150, 200, 250};
   public static final Set<String> COTTAGE_INFRA = Set.of(
      "stadium", "library", "monument", "museum", "hotel", "tavern", "theatre", "shopping_center", "university", "temple", "school", "world_market",
      // национальные замены: Амфитеатр, Кинотеатр, Академия, Алтарь
      "amphitheatre", "cinema", "academy", "altar"
   );
   public static final Set<String> MINE_INFRA = Set.of("nuclear_plant", "plant", "stone_quarry", "blacksmith", "gunpowder_workshop", "store", "factory");
   public static final double INFRA_RANGE = 100.0;
   public static final double INFRA_STEP = 0.05;

   private Production() {
   }

   private static int idx(int level, int max) {
      return Math.max(1, Math.min(max, level)) - 1;
   }

   public static int[] cottageFood(int level, boolean preservative) {
      int[] f = (int[])COTTAGE_FOOD[idx(level, 6)].clone();
      if (preservative) {
         for (int i = 0; i < f.length; i++) {
            f[i] = (f[i] + 1) / 2;
         }
      }

      return f;
   }

   public static int cottageCoins(int level) {
      return COTTAGE_COINS[idx(level, 6)];
   }

   public static double[] cottageResources(int level) {
      return (double[])COTTAGE_RES[idx(level, 6)].clone();
   }

   public static int hoursToNext(int level) {
      return HOURS[idx(level, 6)];
   }

   public static int mineRedstone(int level) {
      return MINE_REDSTONE[idx(level, 5)];
   }

   public static int mineHammers(int level) {
      return MINE_HAMMERS[idx(level, 5)];
   }

   public static Production.Progress advance(int level, int points, boolean fed, int maxLevel) {
      int lv = Math.max(1, Math.min(maxLevel, level));
      int pts = Math.max(0, points);
      if (fed) {
         if (lv < maxLevel && ++pts >= hoursToNext(lv)) {
            lv++;
            pts = 0;
         }
      } else if (--pts < 0) {
         if (lv > 1) {
            lv--;
            pts = hoursToNext(lv) - 1;
         } else {
            pts = 0;
         }
      }

      return new Production.Progress(lv, pts);
   }

   public static double infraBonus(int distinctInRange) {
      return 0.05 * Math.max(0, distinctInRange);
   }

   public static int infraCount(Set<String> infraTypes, double cx, double cz, List<Production.Site> others) {
      HashSet<String> seen = new HashSet<>();

      for (Production.Site s : others) {
         if (infraTypes.contains(s.type()) && Math.hypot(s.cx() - cx, s.cz() - cz) <= 100.0) {
            seen.add(s.type());
         }
      }

      return seen.size();
   }

   public static double cottageIncome(int level, double happinessRate, double govMult, double infraBonus, double marketBonus, double demandBonus) {
      return cottageCoins(level) * happinessRate * govMult * (1.0 + infraBonus + marketBonus + demandBonus);
   }

   public static double mineHammersOut(int level, double infraBonus, double govHammers) {
      return mineHammers(level) * (1.0 + infraBonus) * govHammers;
   }

   public record Progress(int level, int points) {
   }

   public record Site(String type, double cx, double cz) {
   }
}
