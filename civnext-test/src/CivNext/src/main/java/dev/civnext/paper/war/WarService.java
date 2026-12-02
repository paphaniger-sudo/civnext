package dev.civnext.paper.war;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

public final class WarService {
   public static final Set<Material> WAR_DIGGABLE = Set.of(
      Material.DIRT,
      Material.GRASS_BLOCK,
      Material.COARSE_DIRT,
      Material.ROOTED_DIRT,
      Material.PODZOL,
      Material.MYCELIUM,
      Material.DIRT_PATH,
      Material.FARMLAND,
      Material.MUD,
      Material.SAND,
      Material.RED_SAND,
      Material.SUSPICIOUS_SAND
   );
   private final CivContext ctx;
   private final File file;
   private final Map<String, WarService.Pact> pacts = new LinkedHashMap<>();
   private Boolean manual;
   private BukkitTask clockTask;

   public WarService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "wars.yml");
   }

   public void load() {
      this.pacts.clear();
      this.manual = null;
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String w : y.getStringList("wars")) {
            this.pacts.put(w, new WarService.Pact(WarService.Relation.WAR, null, 0L));
         }

         ConfigurationSection rs = y.getConfigurationSection("relations");
         if (rs != null) {
            for (String k : rs.getKeys(false)) {
               ConfigurationSection s = rs.getConfigurationSection(k);
               if (s != null) {
                  WarService.Relation r = WarService.Relation.parse(s.getString("state"));
                  if (r != null && r != WarService.Relation.NEUTRAL) {
                     this.pacts.put(k.replace('+', '|'), new WarService.Pact(r, s.getString("aggressor"), s.getLong("since")));
                  }
               }
            }
         }

         if (y.contains("manual")) {
            this.manual = y.getBoolean("manual");
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, WarService.Pact> e : this.pacts.entrySet()) {
         String p = "relations." + e.getKey().replace('|', '+') + ".";
         y.set(p + "state", e.getValue().state().name());
         y.set(p + "aggressor", e.getValue().aggressor());
         y.set(p + "since", e.getValue().since());
      }

      y.set("manual", this.manual);

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("wars.yml: " + e.getMessage());
      }
   }

   private static String pair(String a, String b) {
      return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
   }

   public WarService.Relation relation(Civilization a, Civilization b) {
      if (a != null && b != null && a != b) {
         WarService.Pact p = this.pacts.get(pair(a.key(), b.key()));
         return p == null ? WarService.Relation.NEUTRAL : p.state();
      } else {
         return WarService.Relation.NEUTRAL;
      }
   }

   public boolean atWar(Civilization a, Civilization b) {
      return this.relation(a, b) == WarService.Relation.WAR;
   }

   public boolean hostile(Civilization a, Civilization b) {
      WarService.Relation r = this.relation(a, b);
      return r == WarService.Relation.WAR || r == WarService.Relation.HOSTILE;
   }

   public boolean allied(Civilization a, Civilization b) {
      return a != null && (a == b || this.relation(a, b) == WarService.Relation.ALLY);
   }

   public boolean fighting(Civilization a, Civilization b) {
      return this.ctx.warActive && this.atWar(a, b);
   }

   public List<Civilization> enemiesOf(Civilization c) {
      List<Civilization> out = new ArrayList<>();
      if (c == null) {
         return out;
      }

      for (Civilization o : this.ctx.civ.civs.values()) {
         if (this.atWar(c, o)) {
            out.add(o);
         }
      }

      return out;
   }

   public List<Civilization> withRelation(Civilization c, WarService.Relation r) {
      List<Civilization> out = new ArrayList<>();

      for (Civilization o : this.ctx.civ.civs.values()) {
         if (o != c && this.relation(c, o) == r) {
            out.add(o);
         }
      }

      return out;
   }

   private void set(Civilization a, Civilization b, WarService.Relation r, String aggressor) {
      if (r == WarService.Relation.NEUTRAL) {
         this.pacts.remove(pair(a.key(), b.key()));
      } else {
         this.pacts.put(pair(a.key(), b.key()), new WarService.Pact(r, aggressor, System.currentTimeMillis()));
      }

      this.save();
      this.ctx.effects.invalidate();
   }

   public void declare(Civilization a, Civilization b, WarService.Relation r, boolean force) {
      if (a == b) {
         throw Msg.fail("Нельзя объявить войну самим себе.");
      }

      if (r != WarService.Relation.WAR && r != WarService.Relation.HOSTILE) {
         throw Msg.fail("Объявить можно только hostile или war.");
      }

      if (a.conquered()) {
         throw Msg.fail("Покорённая цивилизация не ведёт дипломатию — только революция.");
      }

      if (b.conquered()) {
         throw Msg.fail("«" + b.name() + "» покорена — воевать с ней нельзя.");
      }

      WarService.Relation cur = this.relation(a, b);
      if (cur == r) {
         throw Msg.fail("С «" + b.name() + "» уже " + r.ru + ".");
      }

      if (r == WarService.Relation.WAR && cur == WarService.Relation.ALLY) {
         throw Msg.fail("Сначала расторгните союз: /civ dip dissolution " + b.name() + ".");
      }

      if (r == WarService.Relation.WAR && !force) {
         double min = this.ctx.victory.anyCountdown() ? this.cfg("war.declare-min-hours-victory", 24.0) : this.cfg("war.declare-min-hours", 72.0);
         Duration left = this.untilNextWar();
         if (!this.ctx.warActive && left != null && left.toMinutes() < min * 60.0) {
            throw Msg.fail(
               "Войну нельзя объявить позже чем за "
                  + Msg.num(min)
                  + " ч до Времени Войны (осталось "
                  + Msg.duration(left.toMillis())
                  + "). Объявите после окончания ближайшей войны."
            );
         }
      }

      this.set(a, b, r, r == WarService.Relation.WAR ? a.key() : null);
      if (r == WarService.Relation.WAR) {
         Bukkit.broadcast(
            Component.text(
               "§6[Civ] §r§c§l⚔ "
                  + a.title()
                  + " «"
                  + a.name()
                  + "» объявляет войну: "
                  + b.title().toLowerCase(Locale.ROOT)
                  + " «"
                  + b.name()
                  + "»!"
                  + (this.ctx.warActive ? " §7Время Войны уже идёт." : " §7Бои за постройки — во Время Войны (" + this.nextWarText() + ").")
            )
         );
      } else {
         Bukkit.broadcast(
            Component.text(
               "§6[Civ] §r§e" + a.title() + " «" + a.name() + "» объявляет враждебность: «" + b.name() + "». §7Башни стреляют, PvP в городах включён."
            )
         );
      }
   }

   public void force(Civilization a, Civilization b, WarService.Relation r) {
      this.set(a, b, r, r == WarService.Relation.WAR ? a.key() : null);
   }

   public void agree(Civilization a, Civilization b, WarService.Relation r) {
      WarService.Relation was = this.relation(a, b);
      this.set(a, b, r, null);
      Bukkit.broadcast(
         Component.text(
            "§6[Civ] §r" + r.color + "☮ «" + a.name() + "» и «" + b.name() + "»: " + r.ru + (was == WarService.Relation.WAR ? " — война окончена." : ".")
         )
      );
   }

   public void dissolve(Civilization a, Civilization b) {
      WarService.Relation r = this.relation(a, b);
      if (r != WarService.Relation.PEACE && r != WarService.Relation.ALLY) {
         throw Msg.fail("С «" + b.name() + "» нет ни мира, ни союза (сейчас " + r.ru + ").");
      }

      this.set(a, b, WarService.Relation.NEUTRAL, null);
      Bukkit.broadcast(Component.text("§6[Civ] §r§7«" + a.name() + "» расторгает " + r.ru + " с «" + b.name() + "»."));
   }

   public List<String> list() {
      List<String> out = new ArrayList<>();

      for (Entry<String, WarService.Pact> e : this.pacts.entrySet()) {
         String[] p = e.getKey().split("\\|");
         Civilization a = this.ctx.civ.civs.get(p[0]);
         Civilization b = this.ctx.civ.civs.get(p[1]);
         out.add((a == null ? p[0] : a.name()) + " " + e.getValue().state().color + e.getValue().state().ru + "§r " + (b == null ? p[1] : b.name()));
      }

      return out;
   }

   public double upkeepMultiplier(Civilization c) {
      if (c == null) {
         return 1.0;
      }

      double m = 1.0;

      for (Entry<String, WarService.Pact> e : this.pacts.entrySet()) {
         WarService.Pact p = e.getValue();
         if (p.state() == WarService.Relation.WAR && c.key().equals(p.aggressor())) {
            String[] k = e.getKey().split("\\|");
            Civilization victim = this.ctx.civ.civs.get(k[0].equals(c.key()) ? k[1] : k[0]);
            boolean notre = victim != null
               && this.ctx
                  .structures
                  .values()
                  .stream()
                  .anyMatch(
                     s -> s.def().id().equals("w_notre_dame") && this.ctx.civ.town(s.town()) != null && victim.key().equals(this.ctx.civ.town(s.town()).civ())
                  );
            m = Math.max(m, notre ? this.cfg("war.aggressor-upkeep-notre-dame", 5.0) : this.cfg("war.aggressor-upkeep", 2.5));
         }
      }

      if (this.ctx.talents.has(c, 8, 3)) {
         m = 1.0 + (m - 1.0) * 0.35;
      }

      if (m > 1.0) {
         for (String id : List.of("barracks", "dojo", "castle", "fortress", "arsenal")) {
            boolean has = this.ctx
               .structures
               .values()
               .stream()
               .anyMatch(
                  s -> s.def().id().equals(id) && s.hp() > 0.0 && this.ctx.civ.town(s.town()) != null && c.key().equals(this.ctx.civ.town(s.town()).civ())
               );
            if (has) {
               m = 1.0 + (m - 1.0) * (id.equals("arsenal") ? 0.9 : 0.75);
            }
         }
      }

      if (m > 1.0 && this.ctx.events.world("world_wars")) {
         m = Math.max(1.0, m - 0.5);
      }

      return m;
   }

   private double cfg(String k, double d) {
      return this.ctx.plugin.getConfig().getDouble(k, d);
   }

   private ZoneId zone() {
      try {
         return ZoneId.of(this.ctx.plugin.getConfig().getString("war.time.zone", "Europe/Moscow"));
      } catch (RuntimeException e) {
         return ZoneId.of("Europe/Moscow");
      }
   }

   public ZonedDateTime nextWarStart() {
      FileConfiguration c = this.ctx.plugin.getConfig();
      if (!c.getBoolean("war.time.enabled", true)) {
         return null;
      }

      DayOfWeek day;
      LocalTime at;
      try {
         day = DayOfWeek.valueOf(c.getString("war.time.day", "SATURDAY").toUpperCase(Locale.ROOT));
         at = LocalTime.parse(c.getString("war.time.start", "18:00"));
      } catch (RuntimeException e) {
         day = DayOfWeek.SATURDAY;
         at = LocalTime.of(18, 0);
      }

      ZonedDateTime now = ZonedDateTime.now(this.zone());
      ZonedDateTime start = now.with(TemporalAdjusters.previousOrSame(day)).with(at).withSecond(0).withNano(0);
      long hours = (long)(this.cfg("war.time.hours", 2.0) * 60.0);
      if (now.isAfter(start.plusMinutes(hours))) {
         start = start.plusWeeks(1L);
      }

      return start;
   }

   public boolean scheduledActive() {
      ZonedDateTime s = this.nextWarStart();
      if (s == null) {
         return false;
      }

      ZonedDateTime now = ZonedDateTime.now(this.zone());
      return !now.isBefore(s) && now.isBefore(s.plusMinutes((long)(this.cfg("war.time.hours", 2.0) * 60.0)));
   }

   public Duration untilNextWar() {
      ZonedDateTime s = this.nextWarStart();
      return s == null ? null : Duration.between(ZonedDateTime.now(this.zone()), s);
   }

   public String nextWarText() {
      ZonedDateTime s = this.nextWarStart();
      return s == null
         ? "по решению администрации"
         : s.getDayOfWeek().getDisplayName(TextStyle.FULL, new Locale("ru"))
            + " "
            + s.toLocalTime()
            + " МСК, через "
            + Msg.duration(Math.max(0L, this.untilNextWar().toMillis()));
   }

   /** Сколько осталось до конца идущей войны, мс; −1 — войны нет или она включена вручную (конца по расписанию нет). */
   public long warLeftMs() {
      if (!this.ctx.warActive || this.manual != null) {
         return -1L;
      }

      ZonedDateTime s = this.nextWarStart();
      if (s == null) {
         return -1L;
      }

      ZonedDateTime end = s.plusMinutes((long)(this.cfg("war.time.hours", 2.0) * 60.0));
      return Math.max(0L, Duration.between(ZonedDateTime.now(this.zone()), end).toMillis());
   }

   public void setManual(Boolean on) {
      this.manual = on;
      this.save();
      this.tickClock();
   }

   public Boolean manual() {
      return this.manual;
   }

   public void start() {
      if (this.clockTask != null) {
         this.clockTask.cancel();
      }

      this.clockTask = Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tickClock, 40L, 20L);
   }

   public void stop() {
      if (this.clockTask != null) {
         this.clockTask.cancel();
      }

      this.clockTask = null;
   }

   private void tickClock() {
      boolean want = this.manual != null ? this.manual : this.scheduledActive();
      if (want == this.ctx.warActive) {
         if (want) {
            this.ctx.control.tickHolograms();
         }
      } else {
         this.ctx.warActive = want;
         if (want) {
            this.ctx.warSinceGameMs = this.ctx.clock.now();
            this.ctx.foundationSweep();
            this.ctx.control.resetAll();
            Bukkit.broadcast(Component.text("§6[Civ] §r§4§l⚔ Началось Время Войны! §cВоюющие цивилизации могут ломать постройки и контрольные блоки врага."));
         } else {
            this.ctx.control.clearHolograms();
            Bukkit.broadcast(Component.text("§6[Civ] §r§a§lВремя Войны закончилось. §7Разрушенные постройки чинятся: /build repairnearest (½ цены)."));
         }

         this.ctx.effects.invalidate();
      }
   }

   public Boolean warBreak(Player p, Block b) {
      if (!this.ctx.warActive) {
         return null;
      }

      Town t = this.ctx.civ.townAt(b);
      Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (t == null) {
         return WAR_DIGGABLE.contains(b.getType()) ? null : Boolean.FALSE;
      }

      Civilization owner = this.ctx.civ.civOf(t);
      return mine == null || owner == null || (mine != owner || t.captured()) && !this.atWar(mine, owner) ? null : Boolean.TRUE;
   }

   public boolean warPlace(Player p, Block b) {
      if (!this.ctx.warActive) {
         return false;
      }

      Town t = this.ctx.civ.townAt(b);
      if (t == null) {
         return false;
      }

      Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      Civilization owner = this.ctx.civ.civOf(t);
      return mine != null && owner != null && (mine == owner && !t.captured() || this.atWar(mine, owner));
   }

   public boolean canSiege(Player p, String structureTown) {
      Town t = this.ctx.civ.town(structureTown);
      Resident r = this.ctx.civ.resident(p);
      return t != null && this.fighting(this.ctx.civ.civOf(r), this.ctx.civ.civOf(t));
   }

   public boolean pvpAllowedInTown(Player attacker, Player victim, Town where) {
      if (this.ctx.warActive) {
         return true;
      }

      Civilization ca = this.ctx.civ.civOf(this.ctx.civ.resident(attacker));
      Civilization cv = this.ctx.civ.civOf(this.ctx.civ.resident(victim));
      return this.hostile(ca, cv)
         ? true
         : where != null && (where.outlaws().contains(victim.getUniqueId()) || where.outlaws().contains(attacker.getUniqueId()));
   }

   public void capture(Town t, Civilization by) {
      Civilization victim = this.ctx.civ.civOf(t);
      if (victim != null && by != null && victim != by) {
         boolean capital = t.name().equalsIgnoreCase(victim.capital());
         List<Town> taken = new ArrayList<>();
         if (capital) {
            for (Town o : this.ctx.civ.townsOf(victim)) {
               taken.add(o);
            }
         } else {
            taken.add(t);
         }

         long now = System.currentTimeMillis();

         for (Town o : taken) {
            if (o.motherCiv() == null) {
               o.setMotherCiv(o.civ());
            }

            o.setCiv(by.key());
            o.setCapturedAt(now);
         }

         if (capital) {
            victim.setConqueredBy(by.key());
            this.ctx.space.onConquered(victim);
            victim.setConqueredAt(now);
            this.set(victim, by, WarService.Relation.NEUTRAL, null);
            Bukkit.broadcast(
               Component.text(
                  "§6[Civ] §r§4§l"
                     + victim.title()
                     + " «"
                     + victim.name()
                     + "» пала! §cКапитолий захвачен цивилизацией «"
                     + by.name()
                     + "», все её города ("
                     + taken.size()
                     + ") захвачены."
               )
            );
            // как на Cristalix: крупный заголовок всему серверу
            Title defeat = Title.title(
               Component.text("§4§l" + victim.title() + " «" + victim.name() + "» побеждена!"),
               Component.text("§7захвачена цивилизацией §f«" + by.name() + "»"),
               Times.times(Duration.ofMillis(300L), Duration.ofSeconds(5L), Duration.ofSeconds(1L))
            );

            for (Player o : Bukkit.getOnlinePlayers()) {
               o.showTitle(defeat);
               o.playSound(o.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6F, 1.0F);
            }
         } else {
            Bukkit.broadcast(Component.text("§6[Civ] §r§c§lГород " + t.name() + " («" + victim.name() + "») захвачен цивилизацией «" + by.name() + "»!"));
            Title lost = Title.title(
               Component.text("§c§lГород " + t.name() + " захвачен"),
               Component.text("§7цивилизацией §f«" + by.name() + "»"),
               Times.times(Duration.ofMillis(300L), Duration.ofSeconds(4L), Duration.ofSeconds(1L))
            );

            for (Player o : Bukkit.getOnlinePlayers()) {
               // жители захваченного города уже числятся за победителем — их узнаём по списку жителей
               boolean losers = this.ctx.civ.civOf(this.ctx.civ.resident(o)) == victim || t.residents().contains(o.getUniqueId());
               if (losers || this.ctx.civ.civOf(this.ctx.civ.resident(o)) == by) {
                  o.showTitle(lost);
                  o.playSound(o.getLocation(), losers ? Sound.ENTITY_WITHER_SPAWN : Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.0F);
               }
            }
         }

         this.ctx.effects.invalidate();
         this.ctx.save();
      }
   }

   public void capitulate(Town t) {
      if (!t.captured()) {
         throw Msg.fail("Город " + t.name() + " не захвачен.");
      }

      t.setMotherCiv(null);
      t.setAnnexed(true);
      this.ctx.effects.invalidate();
      Civilization c = this.ctx.civ.civOf(t);
      Bukkit.broadcast(Component.text("§6[Civ] §r§7Город " + t.name() + " капитулировал и присоединён к «" + (c == null ? "?" : c.name()) + "»."));
      this.ctx.save();
   }

   public void liberate(Town t) {
      if (!t.captured()) {
         throw Msg.fail("Город " + t.name() + " не захвачен.");
      }

      Civilization mother = this.ctx.civ.civs.get(t.motherCiv());
      if (mother == null) {
         throw Msg.fail("Родной цивилизации города больше нет.");
      }

      t.setCiv(mother.key());
      t.setMotherCiv(null);
      t.setCapturedAt(0L);
      if (t.name().equalsIgnoreCase(mother.capital())) {
         mother.setConqueredBy(null);
         mother.setConqueredAt(0L);
      }

      this.ctx.effects.invalidate();
      Bukkit.broadcast(Component.text("§6[Civ] §r§aГород " + t.name() + " возвращён цивилизации «" + mother.name() + "»."));
      this.ctx.save();
   }

   public void hourly() {
      long days = (long)this.cfg("war.auto-capitulate-days", 7.0);
      long now = System.currentTimeMillis();

      for (Town t : List.copyOf(this.ctx.civ.towns())) {
         if (t.captured() && now - t.capturedAt() >= days * 86400000L) {
            Civilization mother = this.ctx.civ.civs.get(t.motherCiv());
            if (mother != null && mother.conquered() && t.name().equalsIgnoreCase(mother.capital())) {
               mother.setConqueredBy(null);
               this.ctx.civ.civs.remove(mother.key());
            }

            this.capitulate(t);
         }
      }
   }

   public double revolutionCost(Civilization c) {
      int towns = 0;

      for (Town t : this.ctx.civ.towns()) {
         if (c.key().equals(t.motherCiv())) {
            towns++;
         }
      }

      return this.cfg("revolution.base", 500000.0)
         + Math.max(0, towns - 1) * this.cfg("revolution.per-town", 250000.0)
         + this.ctx.research.points(c) * this.cfg("revolution.per-point", 0.1);
   }

   public boolean revolutionWindow() {
      FileConfiguration c = this.ctx.plugin.getConfig();
      if (c.getBoolean("revolution.always", false)) {
         return true;
      }

      DayOfWeek day = DayOfWeek.valueOf(c.getString("revolution.day", "TUESDAY").toUpperCase(Locale.ROOT));
      LocalTime at = LocalTime.parse(c.getString("revolution.start", "18:00"));
      ZonedDateTime now = ZonedDateTime.now(this.zone());
      ZonedDateTime s = now.with(TemporalAdjusters.previousOrSame(day)).with(at).withSecond(0).withNano(0);
      return !now.isBefore(s) && now.isBefore(s.plusHours((long)this.cfg("revolution.hours", 24.0)));
   }

   public void revolution(Player p, Civilization c) {
      if (!c.conquered()) {
         throw Msg.fail("Ваша цивилизация свободна — революция не нужна.");
      }

      if (!c.isLeader(p.getUniqueId())) {
         throw Msg.fail("Революцию начинает только лидер покорённой цивилизации.");
      }

      if (!this.revolutionWindow()) {
         throw Msg.fail("Революция проводится со вторника 18:00 до среды 18:00 (МСК).");
      }

      long minDays = (long)this.cfg("revolution.after-days", 3.0);
      if (System.currentTimeMillis() - c.conqueredAt() < minDays * 86400000L) {
         throw Msg.fail("Революция возможна через " + minDays + " дня после захвата Капитолия.");
      }

      Civilization lord = this.ctx.civ.civs.get(c.conqueredBy());
      boolean liberty = lord != null
         && this.ctx
            .structures
            .values()
            .stream()
            .anyMatch(
               s -> s.def().id().equals("w_statue_of_liberty")
                  && s.hp() > 0.0
                  && this.ctx.civ.town(s.town()) != null
                  && lord.key().equals(this.ctx.civ.town(s.town()).civ())
            )
         && this.ctx.nations.is(lord, "american");
      if (lord == null || !this.ctx.talents.has(lord, 10, 3) && !liberty) {
         double cost = this.revolutionCost(c);
         Resident r = this.ctx.civ.resident(p);
         if (!r.withdraw(cost)) {
            throw Msg.fail("Революция стоит " + Msg.coins(cost) + ", у вас " + Msg.coins(r.coins()) + ".");
         }

         Civilization conqueror = this.ctx.civ.civs.get(c.conqueredBy());
         int back = 0;

         for (Town t : this.ctx.civ.towns()) {
            if (c.key().equals(t.motherCiv())) {
               t.setCiv(c.key());
               t.setMotherCiv(null);
               t.setCapturedAt(0L);
               back++;
            }
         }

         c.setConqueredBy(null);
         c.setConqueredAt(0L);
         this.ctx.research.forgetLast(c, (int)this.cfg("revolution.lost-techs", 3.0));
         c.setGovernment("anarchy");
         c.setPendingGovernment("tribalism");
         c.setAnarchyEndsAt(this.ctx.clock.now() + (long)(this.cfg("gov.max-anarchy-hours", 24.0) * 3600000.0));
         this.ctx.effects.invalidate();
         Bukkit.broadcast(
            Component.text(
               "§6[Civ] §r§6§l✊ Революция! §e«"
                  + c.name()
                  + "» свергает власть «"
                  + (conqueror == null ? "?" : conqueror.name())
                  + "» и возвращает "
                  + back
                  + " город(ов)."
            )
         );
         this.ctx.save();
      } else {
         throw Msg.fail("«" + lord.name() + "» не допускает революций (талант 10 уровня" + (liberty ? " / Статуя Свободы" : "") + ").");
      }
   }

   private record Pact(WarService.Relation state, String aggressor, long since) {
   }

   public enum Relation {
      WAR("война", "§c"),
      HOSTILE("враждебность", "§e"),
      NEUTRAL("нейтралитет", "§7"),
      PEACE("мир", "§b"),
      ALLY("союз", "§a");

      public final String ru;
      public final String color;

      Relation(String ru, String color) {
         this.ru = ru;
         this.color = color;
      }

      public static WarService.Relation parse(String s) {
         if (s == null) {
            return null;
         }

         return switch (s.toLowerCase(Locale.ROOT)) {
            case "war", "война" -> WAR;
            case "hostile", "враждебность" -> HOSTILE;
            case "neutral", "нейтралитет" -> NEUTRAL;
            case "peace", "мир" -> PEACE;
            case "ally", "союз" -> ALLY;
            default -> null;
         };
      }
   }
}
