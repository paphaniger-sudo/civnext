package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class CivBonuses {
   private final CivContext ctx;

   public CivBonuses(CivContext ctx) {
      this.ctx = ctx;
   }

   private static int chunks(Map<String, Integer> biomes, String... parts) {
      int n = 0;

      for (Entry<String, Integer> e : biomes.entrySet()) {
         for (String p : parts) {
            if (e.getKey().contains(p)) {
               n += e.getValue();
            }
         }
      }

      return n;
   }

   public CivBonuses.Bonus of(Town t, Civilization c, Map<String, Integer> biomes, List<String> mine) {
      double happy = 0.0;
      double unhappy = 0.0;
      double hA = 0.0;
      double hP = 0.0;
      double bA = 0.0;
      double bP = 0.0;
      double cA = 0.0;
      double cP = 0.0;
      double coinsP = 0.0;
      if (c == null) {
         return new CivBonuses.Bonus(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
      }

      boolean capital = t.name().equalsIgnoreCase(c.capital());
      ReligionService R = this.ctx.religion;
      TalentService T = this.ctx.talents;
      NationService N = this.ctx.nations;
      bA += 160.0 * R.buff(c, "atheism");
      cP += 0.3 * R.buff(c, "buddhism");
      unhappy -= 2.0 * R.buff(c, "orthodoxy");
      coinsP += 0.0;
      if (capital) {
         hP += T.value(c, 1, 1, 0.1);
         bP += T.value(c, 1, 2, 0.15);
         cP += T.value(c, 1, 3, 0.1);
         happy += T.value(c, 2, 1, 4.0);
         cP += T.value(c, 6, 1, 0.3);
      }

      cP += T.value(c, 1, 3, 0.05);
      happy += T.value(c, 2, 2, 2.0);
      if (T.has(c, 2, 3)) {
         long wonders = this.ctx.structures.values().stream().filter(s -> s.def().wonder() && s.hp() > 0.0).count();
         happy += 1L + wonders / 3L;
      }

      int science = 0;
      int culture = 0;

      for (String id : mine) {
         StructureDef d = this.ctx.catalog.get(id);
         if (d != null) {
            if ("science".equals(d.category())) {
               science++;
            }

            if ("culture".equals(d.category())) {
               culture++;
            }
         }
      }

      bA += science * T.value(c, 3, 2, 20.0);
      cA += culture * T.value(c, 3, 3, 20.0);
      happy += culture * T.value(c, 3, 3, 0.5);
      bP += T.value(c, 5, 3, 0.05);
      cP += T.value(c, 6, 2, 0.1);
      cA += T.value(c, 6, 3, 100.0) * this.ctx.trade.townRes(t).size();
      if (T.has(c, 8, 2)) {
         unhappy -= 2 * (this.ctx.civ.townsOf(c).size() / 6);
      }

      bP += this.ctx.wonders.civBeakersPct(c);
      hP += this.ctx.wonders.civHammersPct(c);
      int desert = chunks(biomes, "desert");
      int jungle = chunks(biomes, "jungle");
      int water = chunks(biomes, "ocean", "river");
      // нации: числа — config.yml → nations.<id>.* (ребаланс 07.10, см. NationService)
      if (N.is(c, "egyptian")) {
         hA += N.val("egyptian", "desert-chunk-hammers", 1.5) * desert;
         cA += N.val("egyptian", "desert-chunk-culture", 0.5) * desert;
         happy += N.val("egyptian", "desert-town-happiness", 0.5) * this.ctx.civ.townsOf(c).stream().filter(x -> this.hasBiome(x, "desert")).count();
      }

      if (N.is(c, "aztec")) {
         happy += N.val("aztec", "jungle-town-happiness", 0.5) * this.ctx.civ.townsOf(c).stream().filter(x -> this.hasBiome(x, "jungle")).count();
         hA += N.val("aztec", "jungle-chunk-hammers", 0.5) * jungle;
      }

      if (N.is(c, "japanese")) {
         hA += N.val("japanese", "water-chunk-hammers", 0.5) * water;
         cA += N.val("japanese", "culture-per-era", 10.0) * this.ctx.research.era(c) * culture;
      }

      if (N.is(c, "turkish")) {
         hA += 100L * mine.stream().filter("fishing_boat"::equals).count();
         hP += N.val("turkish", "hammers-pct", 10.0) / 100.0;
         bA += N.val("turkish", "water-chunk-beakers", 0.25) * water;
      }

      if (N.is(c, "american")) {
         coinsP += N.val("american", "coins-pct", 10.0) / 100.0;
         cP += N.val("american", "culture-pct", 10.0) / 100.0;
      }

      if (N.is(c, "french")) {
         cP += N.val("french", "culture-pct", 15.0) / 100.0;
         happy += N.val("french", "town-happiness", 1.0);
      }

      cA += this.ctx.workshops.culture(t);
      TradeService TR = this.ctx.trade;
      if (mine.contains("blacksmith")) {
         hA += 100 * (TR.count(t, "oil") + TR.count(t, "copper") + TR.count(t, "silver"));
      }

      if (mine.contains("gunpowder_workshop")) {
         hA += 150 * Math.min(2, TR.count(t, "saltpeter"));
      }

      if (mine.contains("plant")) {
         hA += 250 * Math.min(2, TR.count(t, "silver"));
      }

      if (mine.contains("factory")) {
         hA += 200 * Math.min(2, TR.count(t, "coal"));
      }

      if (mine.contains("nuclear_plant")) {
         hA += 300 * Math.min(2, TR.count(t, "uranium"));
      }

      String[][] nat = new String[][]{
         {"tomb", "hemlock", "sugar", "gold"}, {"mosque", "incense", "tea", "herbs", "silk"}, {"pagoda", "salmon", "tuna", "rice", "cotton"}
      };

      for (String[] n : nat) {
         if (mine.contains(n[0])) {
            int k = 0;

            for (int i = 1; i < n.length; i++) {
               k += TR.count(t, n[i]);
            }

            happy += 0.5 * k;
            cA += 25 * k;
         }
      }

      if (mine.contains("chateau")) {
         double per = N.val("french", "chateau-culture-per-level", 8.0);
         for (StructureInstance s : this.ctx.structures.values()) {
            if (s.def().id().equals("cottage") && s.town().equalsIgnoreCase(t.name()) && s.hp() > 0.0) {
               cA += per * s.level();
            }
         }
      }

      if (mine.contains("w_statue_of_zeus")) {
         // +500 культуры в день за захваченный город → в час
         cA += 500.0 / 24.0 * this.capturedCount(c);
      }

      return new CivBonuses.Bonus(happy, unhappy, hA, hP, bA, bP, cA, cP, coinsP);
   }

   public int capturedCount(Civilization c) {
      return c == null ? 0 : (int)this.ctx.civ.townsOf(c).stream().filter(Town::captured).count();
   }

   private boolean hasBiome(Town t, String part) {
      for (String k : this.ctx.effects.biomesOf(t).keySet()) {
         if (k.contains(part)) {
            return true;
         }
      }

      return false;
   }

   public double perCaptured(Civilization c, Town captured) {
      if (c == null) {
         return 0.0;
      } else if (!(this.ctx.religion.buff(c, "paganism") > 0.0) && !this.ctx.talents.has(c, 8, 1) && !this.ctx.wonders.civHas(c, "w_colossus")) {
         String mother = captured.motherCiv();
         Civilization m = mother == null ? null : this.ctx.civ.civs.get(mother);
         return m != null && this.ctx.nations.of(c) != null && this.ctx.nations.of(c).equals(this.ctx.nations.of(m))
            ? 1.0
            : this.ctx.plugin.getConfig().getDouble("effects.happiness.per-captured-town", 2.0);
      } else {
         return 0.0;
      }
   }

   public double dailyCoins(Town t, List<String> mine) {
      TradeService TR = this.ctx.trade;
      double v = 0.0;
      if (mine.contains("blacksmith")) {
         v += 1500 * TR.count(t, "copper");
      }

      if (mine.contains("gunpowder_workshop")) {
         v += 2000 * Math.min(2, TR.count(t, "saltpeter"));
      }

      if (mine.contains("plant")) {
         v += 4000 * Math.min(2, TR.count(t, "silver"));
      }

      if (mine.contains("factory")) {
         v += 4000 * Math.min(2, TR.count(t, "coal"));
      }

      if (mine.contains("nuclear_plant")) {
         v += 7500 * Math.min(2, TR.count(t, "uranium"));
      }

      if (mine.contains("w_statue_of_zeus")) {
         // Статуя Зевса: +10 000 монет в день за каждый захваченный город цивилизации
         v += 10000 * this.capturedCount(this.ctx.civ.civOf(t));
      }

      return v;
   }

   public static boolean tower(StructureInstance s) {
      String id = s.def().id();
      return id.equals("arrow_tower") || id.equals("cannon_tower") || id.equals("tesla_tower");
   }

   public record Bonus(
      double happy,
      double unhappy,
      double hammersAdd,
      double hammersPct,
      double beakersAdd,
      double beakersPct,
      double cultureAdd,
      double culturePct,
      double coinsPct
   ) {
   }
}
