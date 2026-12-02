package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.TownLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Улучшения «как стройка» (spec-fixes.md 7.4, 7.7): деньги списываются сразу, затем улучшение набирает молоточки
 * города по минутному тику строек (та же скорость, что у построек). Уровень растёт, когда молоточки набраны.
 *
 * <ul>
 *   <li>town — уровень города (молоточки этого города), одно улучшение на город;</li>
 *   <li>warcamp — уровень военных лагерей цивилизации (деньги из казны цивилизации, молоточки столицы).</li>
 * </ul>
 */
public final class UpgradeService {
   /** Военный лагерь по вики: цена и молоточки улучшения до уровня 2..5. */
   public static final double[] CAMP_COST = {0.0, 0.0, 5_000_000.0, 10_000_000.0, 20_000_000.0, 50_000_000.0};
   public static final double[] CAMP_HAMMERS = {0.0, 0.0, 500_000.0, 1_000_000.0, 2_000_000.0, 5_000_000.0};
   private final CivContext ctx;
   /** Идущие улучшения: ключ «town:<город>» или «warcamp:<цивилизация>». */
   private final Map<String, Job> jobs = new LinkedHashMap<>();
   /** Уровень военных лагерей цивилизации (1..5). */
   private final Map<String, Integer> campLevel = new HashMap<>();

   public static final class Job {
      public final String kind;
      public final String owner;
      public final String town;
      public final int target;
      public final double hammersRequired;
      public final double paid;
      public double hammersDone;

      Job(String kind, String owner, String town, int target, double hammersRequired, double paid) {
         this.kind = kind;
         this.owner = owner;
         this.town = town;
         this.target = target;
         this.hammersRequired = hammersRequired;
         this.paid = paid;
      }

      public double progress() {
         return this.hammersRequired <= 0.0 ? 1.0 : Math.min(1.0, this.hammersDone / this.hammersRequired);
      }
   }

   public UpgradeService(CivContext ctx) {
      this.ctx = ctx;
   }

   private File file() {
      return new File(this.ctx.plugin.getDataFolder(), "upgrades.yml");
   }

   public Job townJob(Town t) {
      return this.jobs.get("town:" + t.name().toLowerCase(Locale.ROOT));
   }

   public Job campJob(Civilization c) {
      return this.jobs.get("warcamp:" + c.key());
   }

   public List<Job> jobsOf(Town t) {
      List<Job> out = new ArrayList<>();
      for (Job j : this.jobs.values()) {
         if (j.town.equalsIgnoreCase(t.name())) {
            out.add(j);
         }
      }

      return out;
   }

   public String label(Job j) {
      return j.kind.equals("town")
         ? "Улучшение города → " + this.ctx.townSvc.levels.get(j.target).title()
         : "Улучшение военного лагеря → " + j.target + " уровень";
   }

   // ------------------------------------------------------------------ город

   /** Начать улучшение города до следующего уровня (деньги уже проверены и списываются здесь). */
   public void startTown(Town t, TownLevels.Level next, double cost) {
      if (this.townJob(t) != null) {
         throw Msg.fail("Город уже улучшается: " + this.label(this.townJob(t)) + " (/t upgrade cancel — отменить).");
      }

      if (!t.withdraw(cost)) {
         throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
      }

      Job j = new Job("town", t.name().toLowerCase(Locale.ROOT), t.name(), next.level(), next.hammers(), cost);
      this.jobs.put("town:" + j.owner, j);
      this.save();
      this.ctx.townSvc.tell(t, "§dНачато улучшение города до «" + next.title() + "»: нужно " + Msg.num(next.hammers()) + " молоточков.");
      if (next.hammers() <= 0.0) {
         this.finish(j);
      }
   }

   /** Отменить улучшение города: деньги возвращаются полностью, молоточки сгорают. */
   public void cancelTown(Town t) {
      Job j = this.townJob(t);
      if (j == null) {
         throw Msg.fail("Город сейчас не улучшается.");
      }

      this.jobs.remove("town:" + j.owner);
      t.add(Town.Resource.COINS, j.paid);
      this.save();
      this.ctx.townSvc.tell(t, "§eУлучшение города отменено, " + Msg.coins(j.paid) + " возвращено в казну.");
   }

   /** Уровень поднят мгновенно (свиток): идущее улучшение отменяется с возвратом денег. */
   public void onInstantLevel(Town t) {
      if (this.townJob(t) != null) {
         this.cancelTown(t);
      }
   }

   // ------------------------------------------------------------------ военный лагерь

   public int campLevel(Civilization c) {
      if (c == null) {
         return 1;
      }

      if (!this.campLevel.containsKey(c.key())) {
         // переход со старой схемы (уровень у каждого лагеря): цивилизации — наибольший уровень её лагерей
         int best = 1;
         for (dev.civnext.core.structure.StructureInstance s : this.ctx.structures.values()) {
            Town t = this.ctx.civ.town(s.town());
            if (dev.civnext.paper.war.WarCampService.isCamp(s) && t != null && c.key().equals(t.civ())) {
               best = Math.max(best, s.level());
            }
         }

         this.campLevel.put(c.key(), Math.min(5, best));
      }

      return Math.max(1, Math.min(5, this.campLevel.get(c.key())));
   }

   public void setCampLevel(Civilization c, int lv) {
      this.campLevel.put(c.key(), Math.max(1, Math.min(5, lv)));
      this.save();
   }

   /** Улучшить военные лагеря цивилизации (только вне Времени Войны). */
   public void startCamp(Civilization c) {
      if (this.ctx.warActive) {
         throw Msg.fail("Улучшение военного лагеря запускается только в мирное время (подготовка к войне).");
      }

      if (this.campJob(c) != null) {
         Job j = this.campJob(c);
         throw Msg.fail(this.label(j) + " уже идёт: " + Math.round(j.progress() * 100.0) + "%.");
      }

      int lv = this.campLevel(c);
      if (lv >= 5) {
         throw Msg.fail("Военные лагеря уже 5 уровня.");
      }

      Town cap = this.ctx.civ.town(c.capital());
      if (cap == null) {
         throw Msg.fail("У цивилизации нет столицы — молоточки берутся из неё.");
      }

      double cost = this.ctx.plugin.getConfig().getDouble("war.camp.upgrades." + (lv + 1) + ".cost", CAMP_COST[lv + 1]);
      double hammers = this.ctx.plugin.getConfig().getDouble("war.camp.upgrades." + (lv + 1) + ".hammers", CAMP_HAMMERS[lv + 1]);
      if (!c.withdraw(cost)) {
         throw Msg.fail("В казне цивилизации нет " + Msg.coins(cost) + " (есть " + Msg.coins(c.treasury()) + ").");
      }

      Job j = new Job("warcamp", c.key(), cap.name(), lv + 1, hammers, cost);
      this.jobs.put("warcamp:" + c.key(), j);
      this.save();
      this.ctx.townSvc.tellCiv(
         c, "§dНачато улучшение военных лагерей до " + (lv + 1) + " уровня: " + Msg.coins(cost) + ", " + Msg.num(hammers) + " молоточков столицы " + cap.name() + "."
      );
   }

   // ------------------------------------------------------------------ тик

   /** Минутный тик строек: улучшения набирают молоточки своего города (в т.ч. во время войны). */
   public void minuteTick() {
      double min = this.ctx.plugin.getConfig().getDouble("construction.min-hammers-per-hour", 300.0);
      for (Job j : List.copyOf(this.jobs.values())) {
         Town t = this.ctx.civ.town(j.town);
         if (t == null) {
            this.jobs.values().remove(j);
            continue;
         }

         double perHour = Math.max(min, t.lastHour(Town.Resource.HAMMERS) * this.ctx.construction.hammerRate());
         j.hammersDone = Math.min(j.hammersRequired, j.hammersDone + perHour / 60.0);
         if (j.progress() >= 1.0) {
            this.finish(j);
         }
      }

      if (!this.jobs.isEmpty()) {
         this.save();
      }
   }

   /** Ускорить (для тестов): все улучшения завершаются. */
   public void finishAll() {
      for (Job j : List.copyOf(this.jobs.values())) {
         j.hammersDone = j.hammersRequired;
         this.finish(j);
      }
   }

   private void finish(Job j) {
      this.jobs.values().remove(j);
      if (j.kind.equals("town")) {
         Town t = this.ctx.civ.town(j.town);
         if (t != null && t.level() < j.target) {
            t.setLevel(j.target);
            this.ctx.townSvc.tell(t, "§d§lГород достиг уровня «" + this.ctx.townSvc.levels.get(j.target).title() + "»!");
         }
      } else {
         Civilization c = this.ctx.civ.civs.get(j.owner);
         if (c != null) {
            this.campLevel.put(c.key(), j.target);
            this.ctx.townSvc.tellCiv(c, "§d§lВоенные лагеря улучшены до " + j.target + " уровня — новые лагеря ставятся этого уровня.");
         }
      }

      this.save();
   }

   // ------------------------------------------------------------------ хранение

   public void load() {
      this.jobs.clear();
      this.campLevel.clear();
      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file());
      ConfigurationSection js = y.getConfigurationSection("jobs");
      if (js != null) {
         for (String k : js.getKeys(false)) {
            ConfigurationSection s = js.getConfigurationSection(k);
            Job j = new Job(s.getString("kind"), s.getString("owner"), s.getString("town"), s.getInt("target"), s.getDouble("required"), s.getDouble("paid"));
            j.hammersDone = s.getDouble("done");
            this.jobs.put(k, j);
         }
      }

      ConfigurationSection cl = y.getConfigurationSection("warcamp-level");
      if (cl != null) {
         for (String k : cl.getKeys(false)) {
            this.campLevel.put(k, cl.getInt(k));
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      for (Map.Entry<String, Job> e : this.jobs.entrySet()) {
         Job j = e.getValue();
         String p = "jobs." + e.getKey().replace('.', '_');
         y.set(p + ".kind", j.kind);
         y.set(p + ".owner", j.owner);
         y.set(p + ".town", j.town);
         y.set(p + ".target", j.target);
         y.set(p + ".required", j.hammersRequired);
         y.set(p + ".paid", j.paid);
         y.set(p + ".done", j.hammersDone);
      }

      for (Map.Entry<String, Integer> e : this.campLevel.entrySet()) {
         y.set("warcamp-level." + e.getKey(), e.getValue());
      }

      try {
         y.save(this.file());
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("upgrades.yml: " + e.getMessage());
      }
   }
}
