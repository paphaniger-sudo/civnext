package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class ResearchService {
   private static final Set<String> PROVINCE_ALLOWED = Set.of("tech_artillery", "tech_advanced_artillery", "tech_monarchy");
   private final CivContext ctx;
   private TechTree tree = new TechTree(List.of(), List.of());

   public ResearchService(CivContext ctx) {
      this.ctx = ctx;
   }

   public TechTree tree() {
      return this.tree;
   }

   public void load() {
      InputStream res = this.ctx.plugin.getResource("techs.yml");
      if (res != null) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
         List<TechTree.Tech> list = new ArrayList<>();
         ConfigurationSection root = y.getConfigurationSection("techs");
         if (root != null) {
            for (String id : root.getKeys(false)) {
               ConfigurationSection s = root.getConfigurationSection(id);
               if (s != null) {
                  list.add(
                     new TechTree.Tech(
                        id,
                        s.getString("name", id),
                        s.getInt("era"),
                        s.getDouble("beakers"),
                        s.getDouble("coins"),
                        s.getInt("points"),
                        s.getStringList("requires"),
                        s.getBoolean("wonder")
                     )
                  );
               }
            }
         }

         this.tree = new TechTree(list, y.getStringList("eras"));
      }
   }

   public int era(Civilization c) {
      return this.tree.eraOf(c.techs());
   }

   public int leaderEra() {
      int max = 0;

      for (Civilization c : this.ctx.civ.civs.values()) {
         max = Math.max(max, this.era(c));
      }

      return max;
   }

   private double mult(TechTree.Tech t, Civilization c, double perTown) {
      return TechTree.costMultiplier(t.era(), this.era(c), this.leaderEra(), this.ctx.civ.townsOf(c).size(), perTown);
   }

   public double coinCost(TechTree.Tech t, Civilization c) {
      return Math.round(
         t.coins()
            * this.mult(t, c, 0.05)
            * this.ctx.effects.civFactor(c, Stat.TECH_COST)
            * this.ctx.effects.civFactor(c, Stat.TECH_COIN_COST)
            * this.ctx.events.factor("tech-coin")
      );
   }

   public double beakerCost(TechTree.Tech t, Civilization c) {
      double sg = Math.min(0.1, 0.05 * this.ctx.trade.civBuff(c, "science_growth"));
      return Math.round(t.beakers() * this.mult(t, c, 0.075) * this.ctx.effects.civFactor(c, Stat.TECH_COST) * (1.0 - sg));
   }

   public String blocker(TechTree.Tech t, Civilization c) {
      if (c.hasTech(t.id())) {
         return "уже изучено";
      }

      if (!c.techs().containsAll(t.requires())) {
         List<String> miss = new ArrayList<>();

         for (String r : t.requires()) {
            if (!c.hasTech(r)) {
               miss.add(this.name(r));
            }
         }

         return "сначала изучите: " + String.join(", ", miss);
      } else {
         return this.hardBlocker(t, c);
      }
   }

   /** Запрет, который не снять изучением требований (провинции — Средневековье и чудеса); null — нет. */
   public String hardBlocker(TechTree.Tech t, Civilization c) {
      if (c.province() && t.era() >= 2 && !PROVINCE_ALLOWED.contains(t.id())) {
         return "провинции недоступно Средневековье и позже (кроме артиллерии и монархии)";
      } else {
         return c.province() && t.wonder() ? "провинция не строит чудеса света" : null;
      }
   }

   /**
    * Путь к t: все ещё не изученные (и не исследуемые сейчас) требования по цепочке и сама t — в порядке изучения
    * (каждая технология после своих требований).
    */
   public List<TechTree.Tech> pathTo(TechTree.Tech t, Civilization c) {
      List<TechTree.Tech> out = new ArrayList<>();
      this.collectPath(t, c, new java.util.HashSet<>(), out);
      return out;
   }

   private void collectPath(TechTree.Tech t, Civilization c, java.util.Set<String> seen, List<TechTree.Tech> out) {
      if (t == null || !seen.add(t.id()) || c.hasTech(t.id()) || t.id().equals(c.researching())) {
         return;
      }

      for (String r : t.requires()) {
         this.collectPath(this.tree.get(r), c, seen, out);
      }

      out.add(t);
   }

   /** Переставить очередь так, чтобы каждая технология шла после своих требований из очереди (иначе порядок прежний). */
   public void sortQueue(Civilization c) {
      List<String> q = c.researchQueue();
      java.util.Set<String> inQueue = new java.util.HashSet<>(q);
      java.util.LinkedHashSet<String> sorted = new java.util.LinkedHashSet<>();
      for (String id : q) {
         this.visitQueued(id, inQueue, sorted, new java.util.HashSet<>());
      }

      q.clear();
      q.addAll(sorted);
   }

   private void visitQueued(String id, java.util.Set<String> inQueue, java.util.Set<String> sorted, java.util.Set<String> stack) {
      if (sorted.contains(id) || !stack.add(id)) {
         return;
      }

      TechTree.Tech t = this.tree.get(id);
      if (t != null) {
         for (String r : t.requires()) {
            if (inQueue.contains(r)) {
               this.visitQueued(r, inQueue, sorted, stack);
            }
         }
      }

      sorted.add(id);
   }

   public String name(String id) {
      TechTree.Tech t = this.tree.get(id);
      return t == null ? id : t.name();
   }

   public void start(Civilization c, TechTree.Tech t) {
      String why = this.blocker(t, c);
      if (why != null) {
         throw Msg.fail(t.name() + ": " + why + ".");
      }

      double cost = this.coinCost(t, c);
      if (!c.withdraw(cost)) {
         throw Msg.fail("В казне " + c.title().toLowerCase() + " нет " + Msg.coins(cost) + " (сейчас " + Msg.coins(c.treasury()) + "; /civ deposit <сумма>).");
      }

      // наука, накопленная пока ничего не изучалось (излишек прошлого исследования, налоги, руины), переходит в новое;
      // при смене одного исследования на другое прогресс, как и раньше, не переносится
      boolean idle = c.researching() == null || this.tree.get(c.researching()) == null;
      double carried = idle ? Math.max(0.0, c.researchProgress()) : 0.0;
      c.setResearching(t.id());
      c.setResearchProgress(carried);
      this.ctx.townSvc.tellCiv(
         c, "§aНачато исследование «" + t.name() + "»: " + Msg.num(this.beakerCost(t, c)) + " науки" + (carried > 0.0 ? " §7(уже накоплено " + Msg.num(carried) + ")" : "") + "."
      );
   }

   public double beakersPerHour(Civilization c) {
      double base = this.ctx.plugin.getConfig().getDouble("research.base-beakers-per-town-hour", 25.0);
      double sum = 0.0;

      for (Town t : this.ctx.civ.townsOf(c)) {
         sum += base + Math.max(0.0, t.lastHour(Town.Resource.BEAKERS));
      }

      return sum;
   }

   public void hourly() {
   }

   public void minuteTick() {
      for (Civilization c : this.ctx.civ.civs.values()) {
         TechTree.Tech t = this.tree.get(c.researching());
         if (t != null) {
            c.setResearchProgress(c.researchProgress() + this.beakersPerHour(c) / 60.0);
            this.finishIfDone(c);
         }
      }
   }

   /** Добавить пробирки в текущее исследование разом (разработка: /cvdev give|set <город> beakers); изучает, если хватило. */
   public void addBeakers(Civilization c, double amount) {
      c.setResearchProgress(Math.max(0.0, c.researchProgress() + amount));
      this.finishIfDone(c);
   }

   /** Изучено ли текущее исследование; излишек науки не сгорает: переходит в следующее исследование из очереди (или копится до старта нового). */
   private void finishIfDone(Civilization c) {
      for (int guard = 0; guard < 100; guard++) {
         TechTree.Tech t = this.tree.get(c.researching());
         if (t == null || c.researchProgress() + 1.0E-9 < this.beakerCost(t, c)) {
            return;
         }

         double over = Math.max(0.0, c.researchProgress() - this.beakerCost(t, c));
         c.techs().add(t.id());
         c.setResearching(null);
         c.setResearchProgress(over);
         this.ctx.townSvc.tellCiv(c, "§a§lИзучено: " + t.name() + "!");

         while (!c.researchQueue().isEmpty()) {
            TechTree.Tech next = this.tree.get(c.researchQueue().remove(0));
            if (next != null) {
               try {
                  this.start(c, next);
                  break;
               } catch (Msg.Fail f) {
                  this.ctx.townSvc.tellCiv(c, "§eИз очереди не начато «" + next.name() + "»: " + f.getMessage());
               }
            }
         }

         this.ctx.townSvc.checkCivilizationStatus(c);
         this.ctx.researchActions.fireChanged(c);
      }
   }

   public double points(Civilization c) {
      double sum = 0.0;

      for (String id : c.techs()) {
         TechTree.Tech t = this.tree.get(id);
         if (t != null) {
            sum += t.points();
         }
      }

      for (StructureInstance s : this.ctx.structures.values()) {
         Town t = this.ctx.civ.town(s.town());
         if (t != null && c.key().equals(t.civ())) {
            CivContext.Stats st = this.ctx.stats(s.def().id());
            if (st != null) {
               sum += st.points();
            }
         }
      }

      return sum;
   }

   /** Очки всех цивилизаций за один проход по постройкам (ключ цивилизации → очки) — для рейтингов и побед. */
   public java.util.Map<String, Double> allPoints() {
      java.util.Map<String, Double> out = new java.util.HashMap<>();

      for (Civilization c : this.ctx.civ.civs.values()) {
         double sum = 0.0;

         for (String id : c.techs()) {
            TechTree.Tech t = this.tree.get(id);
            if (t != null) {
               sum += t.points();
            }
         }

         out.put(c.key(), sum);
      }

      for (StructureInstance s : this.ctx.structures.values()) {
         Town t = this.ctx.civ.town(s.town());
         if (t != null && t.civ() != null && out.containsKey(t.civ())) {
            CivContext.Stats st = this.ctx.stats(s.def().id());
            if (st != null) {
               out.merge(t.civ(), st.points(), Double::sum);
            }
         }
      }

      return out;
   }

   public List<String> forgetLast(Civilization c, int n) {
      List<String> lost = new ArrayList<>();

      for (int i = 0; i < n; i++) {
         TechTree.Tech best = null;

         for (String id : c.techs()) {
            TechTree.Tech t = this.tree.get(id);
            if (t != null) {
               boolean needed = false;

               for (String o : c.techs()) {
                  TechTree.Tech ot = this.tree.get(o);
                  if (ot != null && ot.requires().contains(id)) {
                     needed = true;
                     break;
                  }
               }

               if (!needed && (best == null || t.era() > best.era() || t.era() == best.era() && t.beakers() > best.beakers())) {
                  best = t;
               }
            }
         }

         if (best == null) {
            break;
         }

         c.techs().remove(best.id());
         lost.add(best.name());
      }

      return lost;
   }

   public String eta(Civilization c) {
      TechTree.Tech t = this.tree.get(c.researching());
      if (t == null) {
         return "-";
      }

      return Msg.duration(this.etaMs(c));
   }

   /** Пробирок в час из налогов (последнее часовое начисление; до первого — по доходу городов прошлого часа). */
   public double taxBeakersPerHour(Civilization c) {
      TownService.TaxScience ts = this.ctx.townSvc.taxScience(c);
      if (ts != null) {
         return ts.beakers();
      }

      double coins = 0.0;
      for (Town t : this.ctx.civ.townsOf(c)) {
         coins += this.ctx.townSvc.taxableCoins(t) * this.ctx.gov.effectiveTax(c) * c.sciencePercent();
      }

      return coins / this.ctx.townSvc.coinsPerBeaker(c);
   }

   /** Сколько реального времени до конца исследования, мс (наука городов + наука из налогов); −1 — ничего не идёт. */
   public long etaMs(Civilization c) {
      TechTree.Tech t = this.tree.get(c.researching());
      if (t == null) {
         return -1L;
      }

      double left = Math.max(0.0, this.beakerCost(t, c) - c.researchProgress());
      double perHour = Math.max(1.0, this.beakersPerHour(c) + this.taxBeakersPerHour(c));
      return (long)(left / perHour * 3600000.0 / Math.max(0.001, this.ctx.clock.speed()));
   }
}
