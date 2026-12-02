package dev.civnext.core.effects;

public final class Happiness {
   public static final Happiness.State[] STATES = new Happiness.State[]{
      new Happiness.State(0, "Бунт", "§4", 0.0, 0.2),
      new Happiness.State(1, "Беспорядки", "§c", 0.2, 0.5),
      new Happiness.State(2, "Несчастье", "§6", 0.4, 0.75),
      new Happiness.State(3, "Стандарт", "§f", 0.5, 1.0),
      new Happiness.State(4, "Счастье", "§a", 0.7, 1.15),
      new Happiness.State(5, "Ликование", "§b", 0.85, 1.3),
      new Happiness.State(6, "Экстаз", "§d", 0.92, 1.5)
   };

   private Happiness() {
   }

   public static Happiness.State stateOf(double percent) {
      Happiness.State cur = STATES[0];

      for (Happiness.State s : STATES) {
         if (percent + 1.0E-12 >= s.minPercent()) {
            cur = s;
         }
      }

      return cur;
   }

   public static double residentsUnhappiness(int residents, Happiness.Params p, double divisor) {
      double sum = 0.0;

      for (int i = 0; i < residents; i++) {
         sum += p.residentUnit() * Math.pow(2.0, Math.min(i, p.residentMaxStep()));
      }

      return sum / Math.max(1.0E-9, divisor);
   }

   public static double distanceUnhappiness(double blocks, boolean touching, Happiness.Params p) {
      if (blocks <= 0.0) {
         return 0.0;
      }

      double v = p.distanceBase() * Math.pow(blocks, touching ? p.distanceTouching() : p.distanceApart());
      return Math.min(v, p.distanceMax());
   }

   public static Happiness.Result compute(
      Happiness.Params p,
      double fromBiomes,
      double buildingHappy,
      double buildingUnhappy,
      int civTowns,
      int residents,
      double residentDivisor,
      double distanceUnhappy
   ) {
      double happy = p.baseHappy() + fromBiomes + buildingHappy;
      double towns = p.perTown() * civTowns;
      double res = residentsUnhappiness(residents, p, residentDivisor);
      double unhappy = Math.max(0.0, towns + res + distanceUnhappy + buildingUnhappy);
      return new Happiness.Result(happy, unhappy, p.baseHappy(), fromBiomes, buildingHappy, towns, res, distanceUnhappy, buildingUnhappy);
   }

   public record Params(
      double baseHappy,
      double perTown,
      double residentUnit,
      int residentMaxStep,
      double distanceBase,
      double distanceTouching,
      double distanceApart,
      double distanceMax
   ) {
      public static Happiness.Params vimeworld() {
         return new Happiness.Params(12.0, 1.25, 0.125, 4, 0.01, 0.75, 1.05, 15.0);
      }
   }

   public record Result(
      double happy,
      double unhappy,
      double base,
      double fromBiomes,
      double fromBuildings,
      double civTowns,
      double residents,
      double distance,
      double fromBuildingsUnhappy
   ) {
      public double percent() {
         double total = this.happy + this.unhappy;
         return total <= 0.0 ? 1.0 : Math.min(1.0, this.happy / total);
      }

      public Happiness.State state() {
         return Happiness.stateOf(this.percent());
      }
   }

   public record State(int level, String name, String color, double minPercent, double rate) {
   }
}
