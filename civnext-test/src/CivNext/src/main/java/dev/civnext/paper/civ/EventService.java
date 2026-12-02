package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;

public final class EventService implements Listener {
   public static final Map<String, EventService.TownEvent> TOWN = new LinkedHashMap<>();
   public static final Map<String, String[]> WORLD = new LinkedHashMap<>();
   private final CivContext ctx;
   private final File file;
   private long phaseStart;
   private final Map<String, String> active = new LinkedHashMap<>();
   private final Map<String, Long> until = new LinkedHashMap<>();
   private final Map<String, Double> plaguePenalty = new LinkedHashMap<>();
   private final Map<String, int[]> plague = new LinkedHashMap<>();
   private String world;
   private long worldUntil;
   private long worldStarted;

   private static void t(EventService.TownEvent e) {
      TOWN.put(e.id(), e);
   }

   private static void w(String id, String name, String text) {
      WORLD.put(id, new String[]{name, text});
   }

   public EventService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "events.yml");
   }

   public String worldEvent() {
      return this.world != null && System.currentTimeMillis() < this.worldUntil ? this.world : null;
   }

   public boolean world(String id) {
      return id.equals(this.worldEvent());
   }

   public String townEvent(Town t) {
      String k = t.name().toLowerCase(Locale.ROOT);
      String e = this.active.get(k);
      return e != null && System.currentTimeMillis() < this.until.getOrDefault(k, 0L) ? e : null;
   }

   public CivBonuses.Bonus bonus(Town t, Civilization c) {
      double happy = 0.0;
      double unhappy = 0.0;
      double hA = 0.0;
      double hP = 0.0;
      double bP = 0.0;
      double cP = 0.0;
      String e = this.townEvent(t);
      if (e != null) {
         switch (e) {
            case "truffles":
               happy += 3.0;
               break;
            case "diligence":
               hP += 0.1;
               break;
            case "herbs":
               happy += 5.0;
               break;
            case "breakthrough":
               bP += 0.15;
               break;
            case "heritage":
               cP += 0.1;
               break;
            case "fair":
               happy += 3.0;
               hA += 100.0;
         }
      }

      unhappy += this.plaguePenalty.getOrDefault(t.name().toLowerCase(Locale.ROOT), 0.0);
      String we = this.worldEvent();
      if (we != null) {
         switch (we) {
            case "cultural_bloom":
               cP += 0.2;
               hP -= 0.1;
               break;
            case "science_bloom":
               bP += 0.15;
               break;
            case "perestroika":
               hP += 0.15;
               break;
            case "pacifism":
               boolean aggressor = c != null && this.ctx.wars.upkeepMultiplier(c) > 1.0;
               boolean atWar = c != null && !this.ctx.wars.enemiesOf(c).isEmpty();
               unhappy += aggressor ? 1.0 : (atWar ? 0.0 : -1.0);
               break;
            case "religious_fast":
               cP -= 0.1;
               break;
            case "circus":
               happy += 3.0;
               bP -= 0.05;
               hP -= 0.05;
               break;
            case "diligence_shine":
               happy -= 3.0;
         }
      }

      return new CivBonuses.Bonus(happy, unhappy, hA, hP, 0.0, bP, 0.0, cP, 0.0);
   }

   public double growthPct(Town t) {
      return "black_soil".equals(this.townEvent(t)) ? 0.4 : 0.0;
   }

   public double religionFactor() {
      return this.world("religious_fast") ? 1.25 : (this.world("diligence_shine") ? 0.75 : 1.0);
   }

   public double factor(String key) {
      String we = this.worldEvent();
      if (we == null) {
         return 1.0;
      }

      return switch (we + ":" + key) {
         case "depression:bank", "depression:cottage", "depression:market", "depression:trade" -> 0.9;
         case "depression:upkeep" -> 1.05;
         case "science_bloom:tech-coin", "perestroika:build-coin" -> 1.15;
         case "changes:gov" -> 0.5;
         case "diligence_shine:upgrade" -> 0.85;
         case "diligence_shine:unit" -> 0.9;
         case "diligence_shine:tech-coin" -> 0.95;
         default -> 1.0;
      };
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 400L, 1200L);
   }

   private ZoneId zone() {
      return ZoneId.of(this.ctx.plugin.getConfig().getString("war.time.zone", "Europe/Moscow"));
   }

   private void tick() {
      long now = System.currentTimeMillis();
      if (this.phaseStart == 0L) {
         this.phaseStart = now;
         this.save();
      }

      FileConfiguration cfg = this.ctx.plugin.getConfig();
      ZonedDateTime z = ZonedDateTime.now(this.zone());
      ZonedDateTime st = z.with(TemporalAdjusters.previousOrSame(DayOfWeek.valueOf(cfg.getString("events.world.day", "TUESDAY"))))
         .with(LocalTime.parse(cfg.getString("events.world.start", "12:00")))
         .withSecond(0)
         .withNano(0);
      if (st.isAfter(z)) {
         st = st.minusWeeks(1L);
      }

      long at = st.toInstant().toEpochMilli();
      if (cfg.getBoolean("events.world.enabled", true) && this.worldStarted < at && now < at + 259200000L) {
         this.startWorld(new ArrayList<>(WORLD.keySet()).get(ThreadLocalRandom.current().nextInt(WORLD.size())), at);
      }

      double perMinute = 1.0 / (cfg.getDouble("events.town.every-hours", 24.0) * 60.0);
      if (!(now - this.phaseStart < cfg.getDouble("events.town.after-days", 3.0) * 8.64E7)) {
         for (Town t : List.copyOf(this.ctx.civ.towns())) {
            if (t.civ() != null && this.townEvent(t) == null && ThreadLocalRandom.current().nextDouble() < perMinute) {
               this.startTown(t, this.pickTown());
            }
         }

         for (Entry<String, int[]> e : List.copyOf(this.plague.entrySet())) {
            String k = e.getKey();
            if (now >= this.until.getOrDefault(k, 0L)) {
               int[] v = e.getValue();
               this.plague.remove(k);
               double share = v[0] == 0 ? 0.0 : 1.0 - (double)v[1] / v[0];
               double pen = Math.round(10.0 * share * 10.0) / 10.0;
               Town t = this.ctx.civ.town(k);
               if (pen > 0.0) {
                  this.plaguePenalty.put(k, pen);
                  this.until.put(k + "#pen", now + 172800000L);
                  if (t != null) {
                     this.ctx
                        .townSvc
                        .tell(t, "§cЧума отступила, но унесла жизни: +" + Msg.num(pen) + " несчастья на 48 ч (убито " + v[1] + " из " + v[0] + ").");
                  }
               } else if (t != null) {
                  this.ctx.townSvc.tell(t, "§aЧума побеждена — все слизни уничтожены!");
               }

               this.ctx.effects.invalidate();
               this.save();
            }
         }

         for (String k : List.copyOf(this.plaguePenalty.keySet())) {
            if (now >= this.until.getOrDefault(k + "#pen", 0L)) {
               this.plaguePenalty.remove(k);
               this.ctx.effects.invalidate();
            }
         }
      }
   }

   private String pickTown() {
      List<String> ids = new ArrayList<>(TOWN.keySet());
      return ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
   }

   public void startTown(Town t, String id) {
      EventService.TownEvent e = TOWN.get(id);
      if (e == null) {
         throw Msg.fail("Нет события " + id);
      }

      String k = t.name().toLowerCase(Locale.ROOT);
      long now = System.currentTimeMillis();
      if (id.equals("gold_rush")) {
         t.add(Town.Resource.COINS, this.ctx.plugin.getConfig().getDouble("events.town.gold-rush", 75000.0));
         this.ctx.townSvc.tell(t, "§6§lСлучайное событие: Золотая лихорадка! §e+75 000 монет в казну.");
         this.active.put(k, id);
         this.until.put(k, now + 3600000L);
         this.save();
      } else {
         this.active.put(k, id);
         this.until.put(k, now + (long)(e.hours() * 3600000.0));
         if (id.equals("plague")) {
            this.spawnPlague(t);
         }

         this.ctx.effects.invalidate();
         this.save();
         this.ctx.townSvc.tell(t, "§d§lСлучайное событие: " + e.name() + "! §7" + e.text() + (e.hours() > 1.0 ? " (" + Msg.num(e.hours()) + " ч)." : "."));
      }
   }

   private void spawnPlague(Town t) {
      StructureInstance hall = null;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name()) && (s.def().id().equals("town_hall") || s.def().id().equals("capitol"))) {
            hall = s;
         }
      }

      World w = Bukkit.getWorld(t.world());
      if (w != null) {
         int n = this.ctx.plugin.getConfig().getInt("events.town.plague-slimes", 12);
         double cx = hall != null ? hall.cornerX() + 16 : t.centerChunkX() * 16 + 8;
         double cz = hall != null ? hall.cornerZ() + 16 : t.centerChunkZ() * 16 + 8;
         int spawned = 0;

         for (int i = 0; i < n; i++) {
            double x = cx + ThreadLocalRandom.current().nextDouble(-40.0, 40.0);
            double z = cz + ThreadLocalRandom.current().nextDouble(-40.0, 40.0);
            if (w.isChunkLoaded((int)x >> 4, (int)z >> 4) && dev.civnext.paper.mob.MobService.canSpawn(w, Slime.class)) {
               Location l = new Location(w, x, w.getHighestBlockYAt((int)x, (int)z) + 1, z);
               w.spawn(
                  l,
                  Slime.class,
                  s -> {
                     s.setSize(2);
                     s.getPersistentDataContainer()
                        .set(new NamespacedKey(this.ctx.plugin, "plague"), PersistentDataType.STRING, t.name().toLowerCase(Locale.ROOT));
                  }
               );
               spawned++;
            }
         }

         this.plague.put(t.name().toLowerCase(Locale.ROOT), new int[]{Math.max(spawned, 1), 0});
      }
   }

   @EventHandler
   public void onSlimeDeath(EntityDeathEvent e) {
      if (e.getEntity() instanceof Slime s) {
         String k = (String)s.getPersistentDataContainer().get(new NamespacedKey(this.ctx.plugin, "plague"), PersistentDataType.STRING);
         if (k != null) {
            e.getDrops().clear();
            int[] v = this.plague.get(k);
            if (v != null) {
               v[1] = Math.min(v[0], v[1] + 1);
            }
         }
      }
   }

   public void startWorld(String id, long at) {
      this.world = id;
      this.worldStarted = at;
      this.worldUntil = at + 259200000L;
      this.save();
      this.ctx.effects.invalidate();
      String[] w = WORLD.get(id);
      Bukkit.broadcast(Component.text("§6[Civ] §r§b§lМировое событие: " + w[0] + "! §7" + w[1] + " (3 дня, /civ event)."));
   }

   public void showTown(Player p, Town t) {
      String e = this.townEvent(t);
      List<String> l = new ArrayList<>();
      if (e == null) {
         l.add("§7Сейчас в городе нет случайного события.");
      } else {
         l.add(
            "§d"
               + TOWN.get(e).name()
               + "§7 — "
               + TOWN.get(e).text()
               + ", ещё "
               + Msg.duration(this.until.get(t.name().toLowerCase(Locale.ROOT)) - System.currentTimeMillis())
         );
      }

      Double pen = this.plaguePenalty.get(t.name().toLowerCase(Locale.ROOT));
      if (pen != null) {
         l.add("§cПоследствия чумы: +" + Msg.num(pen) + " несчастья");
      }

      this.showWorld(l);
      Ui.notice(p, "§dСобытия " + t.name(), l, null);
   }

   public void showCiv(Player p, Civilization c) {
      List<String> l = new ArrayList<>();

      for (Town t : this.ctx.civ.townsOf(c)) {
         String e = this.townEvent(t);
         l.add("§b" + t.name() + "§7: " + (e == null ? "нет" : TOWN.get(e).name() + " — " + TOWN.get(e).text()));
      }

      this.showWorld(l);
      Ui.notice(p, "§dСобытия «" + c.name() + "»", l, null);
   }

   private void showWorld(List<String> l) {
      String we = this.worldEvent();
      l.add("");
      l.add(
         we == null
            ? "§7Мирового события нет (каждый вторник в 12:00 МСК на 3 дня)."
            : "§bМировое событие: " + WORLD.get(we)[0] + "§7 — " + WORLD.get(we)[1] + ", ещё " + Msg.duration(this.worldUntil - System.currentTimeMillis())
      );
   }

   public void load() {
      this.active.clear();
      this.until.clear();
      this.plaguePenalty.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         this.phaseStart = y.getLong("phase-start");
         this.world = y.getString("world");
         this.worldUntil = y.getLong("world-until");
         this.worldStarted = y.getLong("world-started");
         ConfigurationSection a = y.getConfigurationSection("active");
         if (a != null) {
            for (String k : a.getKeys(false)) {
               this.active.put(k, a.getString(k));
            }
         }

         ConfigurationSection u = y.getConfigurationSection("until");
         if (u != null) {
            for (String k : u.getKeys(false)) {
               this.until.put(k.replace('+', '#'), u.getLong(k));
            }
         }

         ConfigurationSection pp = y.getConfigurationSection("plague-penalty");
         if (pp != null) {
            for (String k : pp.getKeys(false)) {
               this.plaguePenalty.put(k, pp.getDouble(k));
            }
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("phase-start", this.phaseStart);
      y.set("world", this.world);
      y.set("world-until", this.worldUntil);
      y.set("world-started", this.worldStarted);

      for (Entry<String, String> e : this.active.entrySet()) {
         y.set("active." + e.getKey(), e.getValue());
      }

      for (Entry<String, Long> e : this.until.entrySet()) {
         y.set("until." + e.getKey().replace('#', '+'), e.getValue());
      }

      for (Entry<String, Double> e : this.plaguePenalty.entrySet()) {
         y.set("plague-penalty." + e.getKey(), e.getValue());
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("events.yml: " + e.getMessage());
      }
   }

   public void setPhaseStart(long ms) {
      this.phaseStart = ms;
      this.save();
   }

   public long phaseStart() {
      return this.phaseStart == 0L ? System.currentTimeMillis() : this.phaseStart;
   }

   static {
      t(new EventService.TownEvent("truffles", "Трюфели", "+3 счастья", 72.0));
      t(new EventService.TownEvent("diligence", "Дух трудолюбия", "+10% молоточков", 72.0));
      t(new EventService.TownEvent("herbs", "Травы", "+5 счастья", 120.0));
      t(new EventService.TownEvent("gold_rush", "Золотая лихорадка", "+75 000 монет в казну", 0.0));
      t(new EventService.TownEvent("black_soil", "Чернозём", "+40% растительности", 72.0));
      t(new EventService.TownEvent("breakthrough", "Научный прорыв", "+15% науки", 72.0));
      t(new EventService.TownEvent("heritage", "Культурное наследие", "+10% культуры", 72.0));
      t(new EventService.TownEvent("fair", "Ярмарка", "+3 счастья и +100 молоточков", 72.0));
      t(new EventService.TownEvent("plague", "Чума", "в городе слизни — перебейте их за час, иначе несчастье", 1.0));
      w("depression", "Великая депрессия", "банки, коттеджи, рынки и торговля −10%; налог +5%");
      w("fat_rats", "Жирные крысы", "крысы канализации: здоровье +25%, урон +4, меркурий +50%");
      w("cultural_bloom", "Культурный расцвет", "культура +20%, молоточки −10%");
      w("science_bloom", "Научный расцвет", "наука +15%, цена технологий в монетах +15%");
      w("perestroika", "Перестройка", "молоточки +15%, цена построек и чудес в монетах +15%");
      w("changes", "Перемены", "смена государственного строя вдвое быстрее");
      w("pacifism", "Пацифизм", "агрессоры +1 несчастья в городах, мирные −1");
      w("world_wars", "Мировые войны", "налог войны −0,5; военные постройки −25%; военные технологии −5% монет");
      w("religious_fast", "Религиозный пост", "религия +25%, культура −10%");
      w("circus", "Цирк", "счастье +3, наука −5%, молоточки −5%");
      w("diligence_shine", "Блеск трудолюбия", "улучшения −15%, юниты −10%, изучения −5%; счастье −3, религия −25%");
   }

   public record TownEvent(String id, String name, String text, double hours) {
   }
}
