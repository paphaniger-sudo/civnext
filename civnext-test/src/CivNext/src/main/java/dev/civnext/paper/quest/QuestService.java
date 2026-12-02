package dev.civnext.paper.quest;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;

public final class QuestService implements Listener {
   private static final long HOUR = 3600000L;
   private final CivContext ctx;
   private final File file;
   private final Map<String, QuestService.Quest> quests = new LinkedHashMap<>();
   private final Map<String, Set<String>> done = new HashMap<>();
   private final List<QuestService.Active> buffs = new ArrayList<>();
   private final Map<String, Map<String, Double>> counters = new HashMap<>();
   private final Map<String, Map<String, Double>> baseline = new HashMap<>();

   public QuestService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "quests-state.yml");
   }

   public void load() {
      this.quests.clear();
      InputStream res = this.ctx.plugin.getResource("quests.yml");
      if (res != null) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));

         for (Map<?, ?> m : y.getMapList("quests")) {
            String id = String.valueOf(m.get("id"));
            List<QuestService.Obj> objs = new ArrayList<>();

            for (Object o : (List)m.get("objectives")) {
               Map<?, ?> om = (Map<?, ?>)o;
               objs.add(
                  new QuestService.Obj(
                     String.valueOf(om.get("type")), om.get("arg") == null ? "" : String.valueOf(om.get("arg")), ((Number)om.get("n")).doubleValue()
                  )
               );
            }

            List<String> needs = new ArrayList<>();
            List<QuestService.Buff> bl = (List<QuestService.Buff>)m.get("needs");
            if (bl instanceof List) {
               for (Object o : bl) {
                  needs.add(String.valueOf(o));
               }
            }

            Map<?, ?> rw = m.get("reward") instanceof Map<?, ?> r ? r : Map.of();
            bl = new ArrayList<>();
            Object var11 = rw.get("buffs");
            if (var11 instanceof List) {
               for (Object o : (List)var11) {
                  Map<?, ?> bm = (Map<?, ?>)o;
                  Stat st = Stat.valueOf(String.valueOf(bm.get("stat")).toUpperCase(Locale.ROOT));
                  bl.add(
                     new QuestService.Buff(
                        st,
                        bm.get("add") == null ? 0.0 : ((Number)bm.get("add")).doubleValue(),
                        bm.get("pct") == null ? 0.0 : ((Number)bm.get("pct")).doubleValue(),
                        bm.get("hours") == null ? 0.0 : ((Number)bm.get("hours")).doubleValue()
                     )
                  );
               }
            }

            this.quests
               .put(
                  id,
                  new QuestService.Quest(
                     id,
                     String.valueOf(m.get("scope")),
                     String.valueOf(m.get("name")),
                     Material.matchMaterial(String.valueOf(m.get("icon"))) == null ? Material.PAPER : Material.matchMaterial(String.valueOf(m.get("icon"))),
                     String.valueOf(m.get("desc")),
                     needs,
                     objs,
                     rw.get("coins") == null ? 0.0 : ((Number)rw.get("coins")).doubleValue(),
                     bl,
                     rw.get("text") == null ? "" : String.valueOf(rw.get("text"))
                  )
               );
         }
      }

      this.done.clear();
      this.buffs.clear();
      this.counters.clear();
      this.baseline.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         ConfigurationSection d = y.getConfigurationSection("done");
         if (d != null) {
            for (String k : d.getKeys(false)) {
               this.done.put(k, new HashSet<>(d.getStringList(k)));
            }
         }

         for (Map<?, ?> m : y.getMapList("buffs")) {
            this.buffs
               .add(
                  new QuestService.Active(
                     String.valueOf(m.get("scope")),
                     String.valueOf(m.get("quest")),
                     new QuestService.Buff(
                        Stat.valueOf(String.valueOf(m.get("stat"))),
                        ((Number)m.get("add")).doubleValue(),
                        ((Number)m.get("pct")).doubleValue(),
                        ((Number)m.get("hours")).doubleValue()
                     ),
                     ((Number)m.get("until")).longValue()
                  )
               );
         }

         ConfigurationSection c = y.getConfigurationSection("counters");
         if (c != null) {
            for (String k : c.getKeys(false)) {
               Map<String, Double> m = new HashMap<>();

               for (String s : c.getConfigurationSection(k).getKeys(false)) {
                  m.put(s, c.getDouble(k + "." + s));
               }

               this.counters.put(k, m);
            }
         }

         ConfigurationSection b = y.getConfigurationSection("baseline");
         if (b != null) {
            for (String k : b.getKeys(false)) {
               Map<String, Double> m = new HashMap<>();

               for (String s : b.getConfigurationSection(k).getKeys(false)) {
                  m.put(s, b.getDouble(k + "." + s));
               }

               this.baseline.put(k, m);
            }
         }
      }

      this.ctx.plugin.getLogger().info("Задания: " + this.quests.size());
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, Set<String>> e : this.done.entrySet()) {
         y.set("done." + e.getKey(), new ArrayList<>(e.getValue()));
      }

      List<Map<String, Object>> bl = new ArrayList<>();

      for (QuestService.Active a : this.buffs) {
         Map<String, Object> m = new LinkedHashMap<>();
         m.put("scope", a.scopeKey());
         m.put("quest", a.quest());
         m.put("stat", a.buff().stat().name());
         m.put("add", a.buff().add());
         m.put("pct", a.buff().pct());
         m.put("hours", a.buff().hours());
         m.put("until", a.until());
         bl.add(m);
      }

      y.set("buffs", bl);

      for (Entry<String, Map<String, Double>> e : this.counters.entrySet()) {
         for (Entry<String, Double> c : e.getValue().entrySet()) {
            y.set("counters." + e.getKey() + "." + c.getKey(), c.getValue());
         }
      }

      for (Entry<String, Map<String, Double>> e : this.baseline.entrySet()) {
         for (Entry<String, Double> c : e.getValue().entrySet()) {
            y.set("baseline." + e.getKey() + "." + c.getKey(), c.getValue());
         }
      }

      try {
         y.save(this.file);
      } catch (IOException ex) {
         this.ctx.plugin.getLogger().warning("quests-state.yml: " + ex.getMessage());
      }
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 100L, 200L);
   }

   public Map<String, QuestService.Quest> all() {
      return this.quests;
   }

   private static String keyTown(Town t) {
      return "town:" + t.name().toLowerCase(Locale.ROOT);
   }

   private static String keyCiv(Civilization c) {
      return "civ:" + c.key();
   }

   private static String keyRes(Resident r) {
      return "res:" + r.id();
   }

   private double counter(String key, String name) {
      return this.counters.getOrDefault(key, Map.of()).getOrDefault(name, 0.0);
   }

   private double value(QuestService.Obj o, String scope, Town t, Civilization c, Resident r) {
      List<Town> towns = scope.equals("civ") && c != null ? this.ctx.civ.townsOf(c) : (t == null ? List.of() : List.of(t));
      Set<String> ids = new HashSet<>(List.of(o.arg().split(",")));
      switch (o.type()) {
         case "build": {
            int n = 0;

            for (StructureInstance s : this.ctx.structures.values()) {
               if (ids.contains(s.def().id()) && towns.stream().anyMatch(x -> x.name().equalsIgnoreCase(s.town()))) {
                  n++;
               }
            }

            return n;
         }
         case "structures": {
            int n = 0;

            for (StructureInstance s : this.ctx.structures.values()) {
               if (towns.stream().anyMatch(x -> x.name().equalsIgnoreCase(s.town()))) {
                  n++;
               }
            }

            return n;
         }
         case "wonders": {
            int n = 0;

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.def().wonder() && towns.stream().anyMatch(x -> x.name().equalsIgnoreCase(s.town()))) {
                  n++;
               }
            }

            return n;
         }
         case "research": {
            return c != null && c.hasTech(o.arg()) ? 1.0 : 0.0;
         }
         case "techs": {
            return c == null ? 0.0 : c.techs().size();
         }
         case "era": {
            return c == null ? 0.0 : this.ctx.research.era(c);
         }
         case "culture": {
            return t == null ? 0.0 : t.cultureLevel(this.ctx.cultureLevels).level();
         }
         case "residents": {
            return t == null ? 0.0 : t.residents().size();
         }
         case "treasury": {
            return scope.equals("civ") ? (c == null ? 0.0 : c.treasury()) : (t == null ? 0.0 : t.treasury());
         }
         case "towns": {
            return c == null ? 0.0 : this.ctx.civ.townsOf(c).size();
         }
         case "happiness": {
            return t == null ? 0.0 : t.get(Town.Resource.HAPPINESS);
         }
         case "home": {
            return r == null || this.ctx.civ.townOf(r) == null && this.ctx.civ.campOf(r) == null ? 0.0 : 1.0;
         }
         case "coins": {
            return r == null ? 0.0 : r.coins();
         }
         case "mobs": {
            String key = scope.equals("civ") && c != null ? keyCiv(c) : (t != null ? keyTown(t) : "");
            return this.counter(key, "mobs") - this.baseline.getOrDefault(key, Map.of()).getOrDefault("mobs:" + o.arg() + o.n(), 0.0);
         }
         default: {
            return 0.0;
         }
      }
   }

   private Set<String> doneOf(String key) {
      return this.done.computeIfAbsent(key, k -> new HashSet<>());
   }

   public List<QuestService.View> views(String scope, Town t, Civilization c, Resident r) {
      String key = scope.equals("civ")
         ? (c == null ? null : keyCiv(c))
         : (scope.equals("town") ? (t == null ? null : keyTown(t)) : (r == null ? null : keyRes(r)));
      List<QuestService.View> out = new ArrayList<>();
      if (key == null) {
         return out;
      }

      Set<String> dn = this.doneOf(key);

      for (QuestService.Quest q : this.quests.values()) {
         if (q.scope().equals(scope)) {
            if (dn.contains(q.id())) {
               out.add(new QuestService.View(q, QuestService.State.DONE, List.of("§aВыполнено · " + q.rewardText()), 1.0));
            } else {
               boolean unlocked = dn.containsAll(q.needs());
               List<String> lines = new ArrayList<>();
               double frac = 0.0;

               for (QuestService.Obj o : q.objectives()) {
                  double v = this.value(o, scope, t, c, r);
                  frac += Math.min(1.0, v / Math.max(1.0, o.n())) / q.objectives().size();
                  lines.add((v >= o.n() ? "§a✔ " : "§7• ") + this.describe(o) + " §8(" + trim(Math.min(v, o.n())) + "/" + trim(o.n()) + ")");
               }

               if (!unlocked) {
                  List<String> miss = new ArrayList<>();

                  for (String n : q.needs()) {
                     if (!dn.contains(n)) {
                        miss.add(this.quests.get(n) == null ? n : this.quests.get(n).name());
                     }
                  }

                  lines = new ArrayList<>(List.of("§8Сначала: " + String.join(", ", miss)));
                  frac = 0.0;
               }

               lines.add("§6Награда: §f" + q.rewardText());
               out.add(new QuestService.View(q, unlocked ? QuestService.State.ACTIVE : QuestService.State.LOCKED, lines, frac));
            }
         }
      }

      return out;
   }

   private String describe(QuestService.Obj o) {
      return switch (o.type()) {
         case "build" -> "Постройте: " + this.names(o.arg());
         case "structures" -> "Зданий в городе";
         case "wonders" -> "Чудес света построено";
         case "research" -> "Изучите: " + this.ctx.research.name(o.arg());
         case "techs" -> "Изучено технологий";
         case "era" -> "Эра цивилизации";
         case "culture" -> "Уровень культуры города";
         case "residents" -> "Жителей в городе";
         case "treasury" -> "Монет в казне";
         case "towns" -> "Городов в цивилизации";
         case "happiness" -> "Счастье города, %";
         case "home" -> "Вступите в город или создайте лагерь";
         case "coins" -> "Монет на личном счёте";
         case "mobs" -> "Убито мобов жителями";
         default -> o.type();
      };
   }

   private String names(String ids) {
      List<String> l = new ArrayList<>();

      for (String id : ids.split(",")) {
         StructureDef d = this.ctx.catalog.get(id);
         l.add(d == null ? id : d.nameRu());
      }

      return String.join(" / ", l);
   }

   public String tracker(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.townOf(r);
      Civilization c = this.ctx.civ.civOf(r);

      for (String scope : new String[]{"res", "town", "civ"}) {
         for (QuestService.View v : this.views(scope, t, c, r)) {
            if (v.state() == QuestService.State.ACTIVE) {
               String first = v.lines().isEmpty() ? "" : v.lines().get(0).replaceAll("§.", "");
               return "§e" + v.q().name() + " §7— " + first;
            }
         }
      }

      return null;
   }

   private void tick() {
      boolean changed = false;
      long now = this.ctx.clock.now();
      if (this.buffs.removeIf(a -> a.until() > 0L && a.until() <= now)) {
         this.ctx.effects.invalidate();
         changed = true;
      }

      for (Town t : new ArrayList<>(this.ctx.towns.values())) {
         Civilization c = this.ctx.civ.civOf(t);
         changed |= this.check("town", t, c, null);
      }

      for (Civilization c : new ArrayList<>(this.ctx.civ.civs.values())) {
         changed |= this.check("civ", null, c, null);
      }

      for (Player p : Bukkit.getOnlinePlayers()) {
         Resident r = this.ctx.civ.resident(p);
         changed |= this.check("res", this.ctx.civ.townOf(r), this.ctx.civ.civOf(r), r);
      }

      if (changed) {
         this.save();
      }
   }

   private boolean check(String scope, Town t, Civilization c, Resident r) {
      boolean any = false;
      boolean progress = true;

      while (progress) {
         progress = false;

         for (QuestService.View v : this.views(scope, t, c, r)) {
            if (v.state() == QuestService.State.ACTIVE) {
               boolean ok = true;

               for (QuestService.Obj o : v.q().objectives()) {
                  if (this.value(o, scope, t, c, r) < o.n()) {
                     ok = false;
                  }
               }

               if (ok && !v.q().objectives().isEmpty()) {
                  this.complete(v.q(), scope, t, c, r);
                  any = true;
                  progress = true;
                  break;
               }
            }
         }
      }

      return any;
   }

   private void complete(QuestService.Quest q, String scope, Town t, Civilization c, Resident r) {
      String key = scope.equals("civ") ? keyCiv(c) : (scope.equals("town") ? keyTown(t) : keyRes(r));
      this.doneOf(key).add(q.id());
      List<Player> audience = new ArrayList<>();
      switch (scope) {
         case "civ": {
            for (Town x : this.ctx.civ.townsOf(c)) {
               for (UUID id : x.residents()) {
                  if (Bukkit.getPlayer(id) != null) {
                     audience.add(Bukkit.getPlayer(id));
                  }
               }
            }

            if (q.coins() > 0.0) {
               c.deposit(q.coins());
            }
            break;
         }
         case "town": {
            for (UUID id : t.residents()) {
               if (Bukkit.getPlayer(id) != null) {
                  audience.add(Bukkit.getPlayer(id));
               }
            }

            if (q.coins() > 0.0) {
               t.add(Town.Resource.COINS, q.coins());
            }
            break;
         }
         default: {
            Player p = Bukkit.getPlayer(r.id());
            if (p != null) {
               audience.add(p);
            }

            if (q.coins() > 0.0) {
               r.deposit(q.coins());
            }
         }
      }

      long now = this.ctx.clock.now();

      for (QuestService.Buff b : q.buffs()) {
         long until = b.hours() > 0.0 ? now + (long)(b.hours() * 3600000.0) : 0L;
         this.buffs.add(new QuestService.Active(key, q.id(), b, until));
      }

      if (!q.buffs().isEmpty()) {
         this.ctx.effects.invalidate();
      }

      this.counters.computeIfAbsent(key, k -> new HashMap<>());

      for (QuestService.Quest nq : this.quests.values()) {
         if (nq.scope().equals(scope)) {
            for (QuestService.Obj o : nq.objectives()) {
               if (o.type().equals("mobs")) {
                  this.baseline.computeIfAbsent(key, k -> new HashMap<>()).putIfAbsent("mobs:" + o.arg() + o.n(), this.counter(key, "mobs"));
               }
            }
         }
      }

      String who = scope.equals("civ") ? "Цивилизация выполнила" : (scope.equals("town") ? "Город выполнил" : "Вы выполнили");

      for (Player p : audience) {
         p.showTitle(
            Title.title(
               Ui.plain("§6§lЗадание выполнено"),
               Ui.plain("§f" + q.name()),
               Times.times(Duration.ofMillis(300L), Duration.ofSeconds(3L), Duration.ofMillis(600L))
            )
         );
         p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
         Msg.ok(p, who + " задание «" + q.name() + "»! Награда: " + q.rewardText() + ".");
      }

      this.save();
   }

   public List<QuestService.Active> activeBuffs(Town t, Civilization c) {
      List<QuestService.Active> out = new ArrayList<>();
      long now = this.ctx.clock.now();
      String kt = t == null ? null : keyTown(t);
      String kc = c == null ? null : keyCiv(c);

      for (QuestService.Active a : this.buffs) {
         if ((a.until() <= 0L || a.until() > now) && (a.scopeKey().equals(kt) || a.scopeKey().equals(kc))) {
            out.add(a);
         }
      }

      return out;
   }

   public double[] bonus(Town t, Civilization c, Stat s) {
      double add = 0.0;
      double pct = 0.0;

      for (QuestService.Active a : this.activeBuffs(t, c)) {
         if (a.buff().stat() == s) {
            add += a.buff().add();
            pct += a.buff().pct();
         }
      }

      return new double[]{add, pct};
   }

   public String remaining(QuestService.Active a) {
      return a.until() == 0L ? "навсегда" : "ещё " + Msg.duration(Math.max(0L, a.until() - this.ctx.clock.now()));
   }

   @EventHandler
   public void onKill(EntityDeathEvent e) {
      if (e.getEntity().getKiller() != null && this.ctx.mobs.isCustom(e.getEntity())) {
         Player p = e.getEntity().getKiller();
         Resident r = this.ctx.civ.resident(p);
         Town t = this.ctx.civ.townOf(r);
         Civilization c = this.ctx.civ.civOf(r);
         if (t != null) {
            this.counters.computeIfAbsent(keyTown(t), k -> new HashMap<>()).merge("mobs", 1.0, Double::sum);
         }

         if (c != null) {
            this.counters.computeIfAbsent(keyCiv(c), k -> new HashMap<>()).merge("mobs", 1.0, Double::sum);
         }
      }
   }

   public void open(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.townOf(r);
      Civilization c = this.ctx.civ.civOf(r);
      Screen s = new Screen("§6Задания").columns(1).width(380);
      s.text(
         "§7Задания выполняются сами — стройте, изучайте, растите. За каждое — монеты и §aбаффы§7 на город или всю цивилизацию.",
         "§8Баффы складываются с бонусами зданий и культуры; смотрите их в окне «Откуда баффы» города."
      );
      this.section(s, "§eЛичные", "res", t, c, r);
      if (t != null) {
         this.section(s, "§bЗадания города «" + t.name() + "»", "town", t, c, r);
      } else {
         s.text("", "§8Задания города появятся, когда вы вступите в город.");
      }

      if (c != null) {
         this.section(s, "§dЗадания " + c.title().toLowerCase(Locale.ROOT) + " «" + c.name() + "»", "civ", t, c, r);
      }

      List<QuestService.Active> act = this.activeBuffs(t, c);
      if (!act.isEmpty()) {
         List<String> l = new ArrayList<>();

         for (QuestService.Active a : act) {
            l.add(
               "§a" + a.buff().text().replaceAll(" на \\d+(\\.\\d+)? ч", "") + " §7— " + this.remaining(a) + " §8(" + this.quests.get(a.quest()).name() + ")"
            );
         }

         s.card(Material.BREWING_STAND, "§aДействующие баффы", l);
      }

      s.back("К книге", pl -> this.ctx.screens.hub().open(pl));
      s.show(p);
   }

   private void section(Screen s, String title, String scope, Town t, Civilization c, Resident r) {
      List<QuestService.View> vs = this.views(scope, t, c, r);
      if (!vs.isEmpty()) {
         s.header(title);
         int shownLocked = 0;

         for (QuestService.View v : vs) {
            if (v.state() == QuestService.State.LOCKED) {
               if (++shownLocked > 2) {
                  continue;
               }
            }

            String head = (v.state() == QuestService.State.DONE ? "§a✔ " : (v.state() == QuestService.State.ACTIVE ? "§e▶ " : "§8\ud83d\udd12 "))
               + v.q().name()
               + (v.state() == QuestService.State.ACTIVE ? " §7" + Math.round(v.fraction() * 100.0) + "%" : "");
            List<String> lines = new ArrayList<>();
            if (v.state() != QuestService.State.DONE) {
               lines.add("§7" + v.q().desc());
            }

            lines.addAll(v.lines());
            s.card(v.q().icon(), head, lines);
         }
      }
   }

   public void checkNow() {
      this.tick();
   }

   public boolean isDone(String scopeKey, String id) {
      return this.done.getOrDefault(scopeKey, Set.of()).contains(id);
   }

   public String scopeKeyTown(Town t) {
      return keyTown(t);
   }

   public String scopeKeyCiv(Civilization c) {
      return keyCiv(c);
   }

   public int doneCount(String scopeKey) {
      return this.done.getOrDefault(scopeKey, Set.of()).size();
   }

   private static String trim(double d) {
      return d == Math.floor(d) ? String.valueOf((long)d) : String.format(Locale.ROOT, "%.1f", d);
   }

   public record Active(String scopeKey, String quest, QuestService.Buff buff, long until) {
   }

   public record Buff(Stat stat, double add, double pct, double hours) {
      String text() {
         String v = (this.pct != 0.0 ? "+" + QuestService.trim(this.pct) + "%" : "")
            + (this.add != 0.0 ? (this.add > 0.0 ? "+" : "") + QuestService.trim(this.add) : "");
         return v + " " + this.stat.nameRu.toLowerCase(Locale.ROOT) + (this.hours > 0.0 ? " на " + QuestService.trim(this.hours) + " ч" : " навсегда");
      }
   }

   public record Obj(String type, String arg, double n) {
   }

   public record Quest(
      String id,
      String scope,
      String name,
      Material icon,
      String desc,
      List<String> needs,
      List<QuestService.Obj> objectives,
      double coins,
      List<QuestService.Buff> buffs,
      String rewardText
   ) {
   }

   public enum State {
      DONE,
      ACTIVE,
      LOCKED;
   }

   public record View(QuestService.Quest q, QuestService.State state, List<String> lines, double fraction) {
   }
}
