package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.culture.BiomeYieldTable;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Effect;
import dev.civnext.core.effects.EffectCatalog;
import dev.civnext.core.effects.EffectEngine;
import dev.civnext.core.effects.Happiness;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.ToDoubleFunction;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public final class EffectsService {
   private final CivContext ctx;
   private EffectEngine engine = new EffectEngine(new EffectCatalog());
   private Happiness.Params params = Happiness.Params.vimeworld();
   private final Map<String, EffectsService.Snapshot> cache = new HashMap<>();
   private final Map<String, EffectsService.Scan> scans = new HashMap<>();
   private final Map<String, String> titles = new HashMap<>();
   private boolean dirty = true;
   private boolean scanIncomplete;
   private long computedAt;
   private static final Set<String> STRATEGIC = Set.of("blacksmith", "gunpowder_workshop", "plant", "factory", "nuclear_plant");
   private static final Set<String> TRADE = Set.of("market", "nw_east_india_company");

   public EffectsService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void load() {
      File own = new File(this.ctx.plugin.getDataFolder(), "structure_effects.yml");
      YamlConfiguration y;
      if (own.exists()) {
         y = YamlConfiguration.loadConfiguration(own);
         this.ctx.plugin.getLogger().info("structure_effects.yml: используется файл сервера " + own);
      } else {
         InputStream res = this.ctx.plugin.getResource("structure_effects.yml");
         y = res == null ? new YamlConfiguration() : YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
      }

      this.engine = new EffectEngine(EffectCatalog.fromMap(toMap(y)));
      this.titles.clear();

      for (StructureDef d : this.ctx.catalog.values()) {
         this.titles.put(d.id(), d.nameRu());
      }

      FileConfiguration c = this.ctx.plugin.getConfig();
      Happiness.Params d = Happiness.Params.vimeworld();
      this.params = new Happiness.Params(
         c.getDouble("effects.happiness.base", d.baseHappy()),
         c.getDouble("effects.happiness.per-town", d.perTown()),
         c.getDouble("effects.happiness.resident-unit", d.residentUnit()),
         c.getInt("effects.happiness.resident-max-step", d.residentMaxStep()),
         d.distanceBase(),
         d.distanceTouching(),
         d.distanceApart(),
         c.getDouble("effects.happiness.distance-max", d.distanceMax())
      );
      this.invalidate();
   }

   private static Map<String, Object> toMap(ConfigurationSection s) {
      Map<String, Object> out = new LinkedHashMap<>();

      for (String k : s.getKeys(false)) {
         Object v = s.get(k);
         out.put(k, v instanceof ConfigurationSection cs ? toMap(cs) : v);
      }

      return out;
   }

   public EffectCatalog catalog() {
      return this.engine.catalog();
   }

   public void invalidate() {
      this.dirty = true;
   }

   public EffectsService.Snapshot snapshot(Town t) {
      long age = System.currentTimeMillis() - this.computedAt;
      if (this.dirty || age > 30000L || this.scanIncomplete && age > 3000L) {
         this.recomputeAll();
      }

      EffectsService.Snapshot s = this.cache.get(t.name().toLowerCase(Locale.ROOT));
      if (s == null) {
         this.recomputeAll();
         s = this.cache.get(t.name().toLowerCase(Locale.ROOT));
      }

      return s;
   }

   private EffectsService.Snapshot civSnapshot(Civilization c) {
      if (c == null) {
         return null;
      }

      Town cap = this.ctx.civ.town(c.capital());
      if (cap == null) {
         List<Town> ts = this.ctx.civ.townsOf(c);
         if (ts.isEmpty()) {
            return null;
         }

         cap = ts.get(0);
      }

      return this.snapshot(cap);
   }

   public double civFactor(Civilization c, Stat s) {
      EffectsService.Snapshot sn = this.civSnapshot(c);
      return sn == null ? 1.0 : sn.report().factor(s);
   }

   public double civAdd(Civilization c, Stat s) {
      EffectsService.Snapshot sn = this.civSnapshot(c);
      return sn == null ? 0.0 : sn.report().add(s);
   }

   private void recomputeAll() {
      this.dirty = false;
      this.scanIncomplete = false;
      this.computedAt = System.currentTimeMillis();
      this.cache.clear();
      Map<String, List<String>> byTown = new HashMap<>();
      Map<String, Integer> worldCount = new HashMap<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         if (!(s.hp() <= 0.0)) {
            byTown.computeIfAbsent(s.town().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(s.def().id());
            worldCount.merge(s.def().id(), 1, Integer::sum);
         }
      }

      int townsWorld = 0;

      for (Town t : this.ctx.towns.values()) {
         if (t.civ() != null) {
            townsWorld++;
         }
      }

      int civs = this.ctx.civ.civs.size();

      for (Town t : this.ctx.towns.values()) {
         Civilization civ = this.ctx.civ.civOf(t);
         List<Town> civTowns = civ == null ? List.of(t) : this.ctx.civ.townsOf(civ);
         List<List<String>> civStructs = new ArrayList<>();

         for (Town ct : civTowns) {
            civStructs.add(byTown.getOrDefault(ct.name().toLowerCase(Locale.ROOT), List.of()));
         }

         List<String> mine = byTown.getOrDefault(t.name().toLowerCase(Locale.ROOT), List.of());
         EffectsService.Scan scan = this.scan(t);
         int civTownCount = civTowns.size();
         int townsInWorld = townsWorld;
         ToDoubleFunction<String> counter = ref -> {
            if (ref.startsWith("struct:")) {
               return worldCount.getOrDefault(ref.substring(7), 0).intValue();
            }

            if (ref.startsWith("town:")) {
               String id = ref.substring(5);
               return mine.stream().filter(id::equals).count();
            }

            if (ref.startsWith("chunks:")) {
               String part = ref.substring(7).toLowerCase(Locale.ROOT);
               int n = 0;

               for (Entry<String, Integer> e : scan.chunks().entrySet()) {
                  if (e.getKey().contains(part)) {
                     n += e.getValue();
                  }
               }

               return n;
            } else if (ref.startsWith("res:")) {
               // торговый ресурс города (например, res:uranium)
               return this.ctx.trade.count(t, ref.substring(4).toLowerCase(Locale.ROOT));
            } else if (ref.startsWith("civres:")) {
               // торговый ресурс во всей цивилизации
               int n = 0;
               if (civ != null) {
                  for (Town x : this.ctx.civ.townsOf(civ)) {
                     n += this.ctx.trade.count(x, ref.substring(7).toLowerCase(Locale.ROOT));
                  }
               }

               return n;
            } else {
               return switch (ref) {
                  case "towns-world" -> townsInWorld;
                  case "civs-other" -> Math.max(0, civs - 1);
                  case "civ-towns" -> civTownCount;
                  case "residents" -> t.residents().size();
                  default -> 0.0;
               };
            }
         };
         Map<Stat, Double> base = new EnumMap<>(Stat.class);
         base.put(Stat.HAMMERS, scan.sum().hammers());
         base.put(Stat.BEAKERS, scan.sum().beakers());
         base.put(Stat.GROWTH, scan.sum().growth());
         base.put(Stat.COINS, scan.sum().coins() + this.ctx.baseCoinsPerHour);
         base.put(Stat.CULTURE, this.ctx.baseCulturePerHour);
         EffectEngine.Report r = this.engine.compute(mine, civStructs, counter, base, this.titles);
         double resDiv = 1.0 / Math.max(0.01, r.factor(Stat.RESIDENT_UNHAPPINESS));
         double[] qh = this.ctx.quests.bonus(t, civ, Stat.HAPPINESS);
         CivBonuses.Bonus cb0 = this.ctx.bonuses.of(t, civ, scan.chunks(), mine);
         CivBonuses.Bonus ev = this.ctx.events.bonus(t, civ);
         CivBonuses.Bonus cb = new CivBonuses.Bonus(
            cb0.happy() + ev.happy(),
            cb0.unhappy() + ev.unhappy(),
            cb0.hammersAdd() + ev.hammersAdd(),
            cb0.hammersPct() + ev.hammersPct(),
            cb0.beakersAdd() + ev.beakersAdd(),
            cb0.beakersPct() + ev.beakersPct(),
            cb0.cultureAdd() + ev.cultureAdd(),
            cb0.culturePct() + ev.culturePct(),
            cb0.coinsPct() + ev.coinsPct()
         );
         Happiness.Result h = Happiness.compute(
            this.params,
            scan.sum().happiness(),
            r.add(Stat.HAPPINESS) + qh[0] + this.ctx.trade.happiness(t) + cb.happy(),
            Math.max(0.0, r.add(Stat.UNHAPPINESS) + this.capturedUnhappiness(civ) + cb.unhappy()),
            civTownCount,
            t.residents().size(),
            resDiv,
            this.distanceUnhappiness(t, civ)
         );
         Happiness.State st = h.state();
         Government gv = this.ctx.gov.of(civ);
         Map<Stat, Double> per = new EnumMap<>(Stat.class);

         for (Stat s : new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.CULTURE, Stat.COINS}) {
            per.put(s, r.total(s) * st.rate());
         }

         per.put(Stat.HAMMERS, per.get(Stat.HAMMERS) * gv.hammers());
         per.put(Stat.BEAKERS, per.get(Stat.BEAKERS) * gv.beakers());
         per.put(Stat.CULTURE, per.get(Stat.CULTURE) * gv.culture());
         // торговый бафф «Расширенный поиск»: культура Монумента +50% — половина его вклада с теми же множителями
         if (this.ctx.trade.buff(t, "extended_search") > 0) {
            double monument = r.sources(Stat.CULTURE).stream().filter(x -> "monument".equals(x.id())).mapToDouble(EffectEngine.Source::amount).sum();
            per.put(Stat.CULTURE, per.get(Stat.CULTURE) + 0.5 * monument * r.factor(Stat.CULTURE) * st.rate() * gv.culture());
         }
         per.put(Stat.GROWTH, r.total(Stat.GROWTH) * gv.growth());
         per.put(Stat.RELIGION, r.total(Stat.RELIGION));
         if (gv.anarchy()) {
            per.put(Stat.COINS, 0.0);
         }

         per.put(Stat.COINS, per.get(Stat.COINS) + this.ctx.production.cottageCoins(t));
         per.put(Stat.HAMMERS, per.get(Stat.HAMMERS) + this.ctx.production.mineHammers(t));
         per.put(Stat.COINS, per.get(Stat.COINS) + (gv.anarchy() ? 0.0 : this.ctx.trade.incomePerHour(t, st.rate(), gv)));
         per.put(Stat.HAMMERS, per.get(Stat.HAMMERS) + 100 * this.ctx.trade.buff(t, "construction"));
         if (this.ctx.trade.buff(t, "innovation") > 0) {
            // Академия поднимает максимум баффа «Инновации» с +10% до +20%
            per.put(Stat.BEAKERS, per.get(Stat.BEAKERS) * (mine.contains("academy") ? 1.2 : 1.1));
         }

         if (this.ctx.trade.buff(t, "fine_art") > 0) {
            per.put(Stat.CULTURE, per.get(Stat.CULTURE) * 1.25);
         }

         // Ресурс чуда «Фолианты» (Великая библиотека): +50 науки от каждого научного здания города
         if (this.ctx.trade.count(t, "tomes") > 0) {
            long sci = mine.stream().filter(id -> List.of("library", "school", "university", "academy", "research_lab", "military_lab").contains(id)).count();
            per.put(Stat.BEAKERS, per.get(Stat.BEAKERS) + 50.0 * sci);
         }

         // Ресурс чуда «Сувениры» (Театр «Глобус»): бонус ко всем показателям по счастью города
         if (this.ctx.trade.count(t, "souvenirs") > 0 && st.rate() > 1.0) {
            double bonus = Math.min(0.15, (st.rate() - 1.0) * 0.5);

            for (Stat s : new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.CULTURE, Stat.COINS}) {
               per.put(s, per.get(s) * (1.0 + bonus));
            }
         }

         per.put(
            Stat.GROWTH,
            (per.get(Stat.GROWTH) + 150 * this.ctx.trade.buff(t, "growth") + this.ctx.workshops.farmGrowth(t))
               * (1.0 + 0.2 * this.ctx.trade.buff(t, "abundance") + this.ctx.events.growthPct(t) + this.ctx.wonders.growthPct(t))
         );
         per.put(Stat.HAMMERS, (per.get(Stat.HAMMERS) + cb.hammersAdd()) * (1.0 + cb.hammersPct()));
         per.put(Stat.BEAKERS, (per.get(Stat.BEAKERS) + cb.beakersAdd()) * (1.0 + cb.beakersPct()));
         per.put(Stat.CULTURE, (per.get(Stat.CULTURE) + cb.cultureAdd()) * (1.0 + cb.culturePct()));
         per.put(Stat.COINS, per.get(Stat.COINS) * (1.0 + cb.coinsPct()));

         for (Stat s : new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.CULTURE, Stat.COINS, Stat.GROWTH}) {
            double[] qb = this.ctx.quests.bonus(t, civ, s);
            if (qb[0] != 0.0 || qb[1] != 0.0) {
               per.put(s, (per.get(s) + qb[0]) * (1.0 + qb[1] / 100.0));
            }
         }

         double daily = (this.dailyIncome(r, gv) + (gv.anarchy() ? 0.0 : this.ctx.bonuses.dailyCoins(t, mine))) * st.rate();
         EffectsService.Snapshot sn = new EffectsService.Snapshot(t.name(), r, h, st, per, daily, scan);
         this.cache.put(t.name().toLowerCase(Locale.ROOT), sn);
         boolean frenchCapital = civ != null && this.ctx.nations.is(civ, "french") && t.name().equalsIgnoreCase(civ.capital());
         t.setCultureNeedFactor(r.factor(Stat.CULTURE_NEED) * (frenchCapital ? 0.95 : 1.0) * this.ctx.wonders.cultureNeedFactor(t));
         t.setDailyIncome(daily);

         for (Stat s : new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.CULTURE, Stat.COINS, Stat.GROWTH, Stat.RELIGION}) {
            t.setLastHour(toResource(s), per.get(s));
         }

         t.set(Town.Resource.HAPPINESS, Math.round(h.percent() * 1000.0) / 10.0);
      }
   }

   private double dailyIncome(EffectEngine.Report r, Government gv) {
      if (gv.anarchy()) {
         return 0.0;
      }

      double sum = 0.0;

      for (EffectEngine.Source s : r.sources(Stat.DAILY_COINS)) {
         double m = STRATEGIC.contains(s.id()) ? gv.strategic() : (TRADE.contains(s.id()) ? gv.trade() : 1.0);
         sum += s.amount() * m;
      }

      return sum * r.factor(Stat.DAILY_COINS);
   }

   private static Town.Resource toResource(Stat s) {
      return switch (s) {
         case HAMMERS -> Town.Resource.HAMMERS;
         case BEAKERS -> Town.Resource.BEAKERS;
         case CULTURE -> Town.Resource.CULTURE;
         case COINS -> Town.Resource.COINS;
         case GROWTH -> Town.Resource.GROWTH;
         case RELIGION -> Town.Resource.RELIGION;
         default -> throw new IllegalArgumentException(s.name());
      };
   }

   private double distanceUnhappiness(Town t, Civilization civ) {
      if (civ == null) {
         return 0.0;
      } else {
         Town cap = this.ctx.civ.town(civ.capital());
         if (cap != null && cap != t && cap.world().equals(t.world())) {
            double dx = (t.centerChunkX() - cap.centerChunkX()) * 16.0;
            double dz = (t.centerChunkZ() - cap.centerChunkZ()) * 16.0;
            double blocks = Math.sqrt(dx * dx + dz * dz);
            int rA = t.cultureLevel(this.ctx.cultureLevels).radiusChunks();
            int rB = cap.cultureLevel(this.ctx.cultureLevels).radiusChunks();
            // ромбы культуры соприкасаются, когда манхэттенское расстояние между центрами меньше суммы радиусов
            boolean touching = ChunkGrid.cultureDistance(t.centerChunkX(), t.centerChunkZ(), cap.centerChunkX(), cap.centerChunkZ()) < rA + rB;
            return Happiness.distanceUnhappiness(blocks, touching, this.params);
         } else {
            return 0.0;
         }
      }
   }

   public Map<String, Integer> biomesOf(Town t) {
      return this.scan(t).chunks();
   }

   private double capturedUnhappiness(Civilization civ) {
      if (civ == null) {
         return 0.0;
      }

      double sum = 0.0;

      for (Town x : this.ctx.civ.townsOf(civ)) {
         if (x.captured()) {
            sum += this.ctx.bonuses.perCaptured(civ, x);
         }
      }

      return sum;
   }

   private EffectsService.Scan scan(Town t) {
      World w = Bukkit.getWorld(t.world());
      if (w == null) {
         return EffectsService.Scan.EMPTY;
      }

      int r = t.cultureLevel(this.ctx.cultureLevels).radiusChunks();
      String key = t.name().toLowerCase(Locale.ROOT) + ":" + r + ":" + t.centerChunkX() + ":" + t.centerChunkZ();
      EffectsService.Scan cached = this.scans.get(key);
      if (cached != null) {
         return cached;
      }

      BiomeYieldTable.Yield sum = BiomeYieldTable.Yield.ZERO;
      Map<String, Integer> chunks = new HashMap<>();
      int missing = 0;

      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            int cx = t.centerChunkX() + dx;
            int cz = t.centerChunkZ() + dz;
            if (ChunkGrid.inCultureRadius(t.centerChunkX(), t.centerChunkZ(), cx, cz, r)) {
               String biome = this.ctx.biomeCache.biomeAt(w, cx, cz);
               if (biome == null) {
                  missing++;
               } else {
                  sum = sum.plus(this.ctx.biomes.get(biome));
                  chunks.merge(biome.toLowerCase(Locale.ROOT), 1, Integer::sum);
               }
            }
         }
      }

      int known = chunks.values().stream().mapToInt(Integer::intValue).sum();
      if (missing > 0 && known > 0) {
         double k = 1.0 + (double)missing / known;
         sum = new BiomeYieldTable.Yield(sum.hammers() * k, sum.growth() * k, sum.happiness() * k, sum.beakers() * k, sum.coins() * k);
      }

      EffectsService.Scan s = new EffectsService.Scan(sum, chunks, missing == 0, missing);
      if (missing == 0) {
         this.scans.put(key, s);
      } else {
         this.scanIncomplete = true;
      }

      return s;
   }

   public void hourly() {
      this.invalidate();
      this.recomputeAll();

      for (Town t : this.ctx.towns.values()) {
         EffectsService.Snapshot sn = this.cache.get(t.name().toLowerCase(Locale.ROOT));
         if (sn != null) {
            for (Stat s : new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.CULTURE, Stat.COINS, Stat.GROWTH, Stat.RELIGION}) {
               t.add(toResource(s), sn.perHour().get(s));
            }
         }
      }
   }

   public List<String> describe(String structureId) {
      List<String> out = new ArrayList<>();

      for (Effect e : this.engine.catalog().of(structureId)) {
         out.add(e.shown());
      }

      return out;
   }

   public boolean hasEffects(String structureId) {
      return !this.engine.catalog().of(structureId).isEmpty();
   }

   public Happiness.Params params() {
      return this.params;
   }

   public record Scan(BiomeYieldTable.Yield sum, Map<String, Integer> chunks, boolean complete, int missing) {
      public static final EffectsService.Scan EMPTY = new EffectsService.Scan(BiomeYieldTable.Yield.ZERO, Map.of(), true, 0);
   }

   public record Snapshot(
      String town, EffectEngine.Report report, Happiness.Result happy, Happiness.State state, Map<Stat, Double> perHour, double daily, EffectsService.Scan scan
   ) {
   }
}
