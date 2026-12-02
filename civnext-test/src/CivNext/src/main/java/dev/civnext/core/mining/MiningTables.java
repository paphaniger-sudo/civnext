package dev.civnext.core.mining;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.random.RandomGenerator;

public final class MiningTables {
   private static final MiningTables.Drop[] TROMMEL_ORDER = new MiningTables.Drop[]{
      MiningTables.Drop.IRON,
      MiningTables.Drop.GOLD,
      MiningTables.Drop.REDSTONE,
      MiningTables.Drop.CHROMIUM,
      MiningTables.Drop.DIAMOND,
      MiningTables.Drop.EMERALD
   };
   private static final double[] TROMMEL_BASE = new double[]{0.06, 0.06, 0.04, 0.01, 0.005, 0.002};

   private MiningTables() {
   }

   public static double quarryLevelMult(int level) {
      return new double[]{1.0, 1.05, 1.1, 1.15}[Math.max(1, Math.min(4, level)) - 1];
   }

   public static double trommelLevelMult(int level) {
      return new double[]{1.0, 1.025, 1.05, 1.075}[Math.max(1, Math.min(4, level)) - 1];
   }

   public static double[] quarryBase(boolean guarana) {
      double dirt = guarana ? 0.2 : 0.4;
      double other = 0.1;
      return new double[]{dirt, 1.0 - dirt - other, other};
   }

   public static List<MiningTables.Drop> quarryRoll(RandomGenerator rnd, double oreMult, boolean guarana) {
      List<MiningTables.Drop> out = new ArrayList<>(3);
      double[] b = quarryBase(guarana);
      double r = rnd.nextDouble();
      out.add(r < b[0] ? MiningTables.Drop.DIRT : (r < b[0] + b[1] ? MiningTables.Drop.COBBLE : MiningTables.Drop.OTHER_STONE));
      if (rnd.nextDouble() < 0.05 * oreMult) {
         out.add(MiningTables.Drop.COAL);
      }

      if (rnd.nextDouble() < 0.02 * oreMult) {
         out.add(MiningTables.Drop.IRON);
      }

      if (rnd.nextDouble() < 0.0075 * oreMult) {
         out.add(MiningTables.Drop.REDSTONE);
      }

      if (rnd.nextDouble() < 1.0E-4 * oreMult) {
         out.add(MiningTables.Drop.GOLD);
      }

      if (rnd.nextDouble() < 9.0E-5 * oreMult) {
         out.add(rnd.nextBoolean() ? MiningTables.Drop.DIAMOND : MiningTables.Drop.EMERALD);
         if (rnd.nextDouble() < 0.75) {
            out.add(MiningTables.Drop.OBSIDIAN);
         }
      }

      if (rnd.nextDouble() < 4.0E-5 * oreMult) {
         out.add(MiningTables.Drop.TUNGSTEN);
      }

      return out;
   }

   public static Map<MiningTables.Drop, Double> quarryChances(double oreMult, boolean guarana) {
      Map<MiningTables.Drop, Double> m = new EnumMap<>(MiningTables.Drop.class);
      double[] b = quarryBase(guarana);
      m.put(MiningTables.Drop.DIRT, b[0]);
      m.put(MiningTables.Drop.COBBLE, b[1]);
      m.put(MiningTables.Drop.OTHER_STONE, b[2]);
      m.put(MiningTables.Drop.COAL, Math.min(1.0, 0.05 * oreMult));
      m.put(MiningTables.Drop.IRON, Math.min(1.0, 0.02 * oreMult));
      m.put(MiningTables.Drop.REDSTONE, Math.min(1.0, 0.0075 * oreMult));
      m.put(MiningTables.Drop.GOLD, Math.min(1.0, 1.0E-4 * oreMult));
      m.put(MiningTables.Drop.DIAMOND, Math.min(1.0, 4.5E-5 * oreMult));
      m.put(MiningTables.Drop.EMERALD, Math.min(1.0, 4.5E-5 * oreMult));
      m.put(MiningTables.Drop.OBSIDIAN, Math.min(1.0, 6.75E-6 * oreMult));
      m.put(MiningTables.Drop.TUNGSTEN, Math.min(1.0, 4.0E-5 * oreMult));
      return m;
   }

   public static Map<MiningTables.Drop, Double> trommelChances(MiningTables.Stone stone, double mult) {
      Map<MiningTables.Drop, Double> m = new EnumMap<>(MiningTables.Drop.class);

      for (int i = 0; i < TROMMEL_ORDER.length; i++) {
         m.put(TROMMEL_ORDER[i], Math.min(1.0, TROMMEL_BASE[i] * stone.mult * mult));
      }

      return m;
   }

   public static List<MiningTables.Drop> trommelRoll(RandomGenerator rnd, MiningTables.Stone stone, double mult) {
      List<MiningTables.Drop> out = new ArrayList<>(2);

      for (Entry<MiningTables.Drop, Double> e : trommelChances(stone, mult).entrySet()) {
         if (rnd.nextDouble() < e.getValue()) {
            out.add(e.getKey());
         }
      }

      if (out.isEmpty()) {
         out.add(MiningTables.Drop.GRAVEL);
      }

      return out;
   }

   public static double tradeBoost(int miningResources) {
      return 1.0 + 0.5 * Math.max(0, miningResources);
   }

   public static double opsPerMinute(double base, double govMult) {
      return Math.max(0.0, base * govMult);
   }

   public enum Drop {
      DIRT,
      COBBLE,
      OTHER_STONE,
      COAL,
      IRON,
      REDSTONE,
      GOLD,
      DIAMOND,
      EMERALD,
      OBSIDIAN,
      TUNGSTEN,
      CHROMIUM,
      GRAVEL;
   }

   public enum Stone {
      SANDSTONE(0.6),
      TERRACOTTA(0.8),
      STONE(1.0),
      MIXED(1.1),
      OBSIDIAN(4.0);

      public final double mult;

      Stone(double mult) {
         this.mult = mult;
      }
   }
}
