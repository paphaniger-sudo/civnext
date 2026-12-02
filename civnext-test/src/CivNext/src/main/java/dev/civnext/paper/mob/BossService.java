package dev.civnext.paper.mob;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarFlag;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

public final class BossService implements Listener {
   public static final String TIMER = "boss.minute";
   private static final long HOUR = 3600000L;
   private static final long MINUTE = 60000L;
   private final CivContext ctx;
   private final Map<String, BossService.Def> defs = new LinkedHashMap<>();
   private final Map<String, List<BossService.Point>> points = new HashMap<>();
   private final Map<String, Long> nextSpawn = new HashMap<>();
   private final Map<String, BossService.Live> live = new HashMap<>();
   private final Map<String, Boolean> warned = new HashMap<>();
   private final File stateFile;

   public BossService(CivContext ctx) {
      this.ctx = ctx;
      this.stateFile = new File(ctx.plugin.getDataFolder(), "bosses-state.yml");
   }

   public void load() {
      this.defs.clear();
      InputStream res = this.ctx.plugin.getResource("bosses.yml");
      if (res != null) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
         ConfigurationSection root = y.getConfigurationSection("bosses");
         if (root != null) {
            for (String id : root.getKeys(false)) {
               ConfigurationSection s = root.getConfigurationSection(id);
               if (s != null) {
                  this.defs
                     .put(
                        id,
                        new BossService.Def(
                           id,
                           MobService.parse("boss:" + id, s),
                           (long)(s.getDouble("interval-hours", 6.0) * 3600000.0),
                           (long)(s.getDouble("lifetime-minutes", 60.0) * 60000.0),
                           (long)(s.getDouble("warn-minutes", 15.0) * 60000.0),
                           s.getString("loot-to", "last-hit"),
                           s.getDouble("coins-base"),
                           s.getDouble("coins-per-era"),
                           new ArrayList<>(s.getMapList("guaranteed")),
                           new ArrayList<>(s.getMapList("one-of")),
                           s.getBoolean("arena", false),
                           s
                        )
                     );
               }
            }
         }
      }

      this.points.clear();
      this.nextSpawn.clear();
      if (this.stateFile.exists()) {
         YamlConfiguration st = YamlConfiguration.loadConfiguration(this.stateFile);
         ConfigurationSection sp = st.getConfigurationSection("spawns");
         if (sp != null) {
            for (String id : sp.getKeys(false)) {
               List<BossService.Point> l = new ArrayList<>();

               for (String s : sp.getStringList(id)) {
                  l.add(BossService.Point.decode(s));
               }

               this.points.put(id, l);
            }
         }

         ConfigurationSection nx = st.getConfigurationSection("next");
         if (nx != null) {
            for (String id : nx.getKeys(false)) {
               this.nextSpawn.put(id, nx.getLong(id));
            }
         }
      }

      // пропущенный слот (сервер был выключен) не догоняется; время из прежних ускоренных часов — тоже пересчитывается
      long now = this.now();
      for (String id : List.copyOf(this.nextSpawn.keySet())) {
         BossService.Def d = this.defs.get(id);
         long next = this.nextSpawn.get(id);
         if (d != null && (next < now || next > now + 7L * 24 * 3600000L)) {
            this.nextSpawn.put(id, this.nextSlot(d, now));
         }
      }

      this.ctx.plugin.getLogger().info("Боссы: " + this.defs.size() + ", точек появления: " + this.points.values().stream().mapToInt(List::size).sum());
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, List<BossService.Point>> e : this.points.entrySet()) {
         y.set("spawns." + e.getKey(), e.getValue().stream().map(BossService.Point::encode).toList());
      }

      for (Entry<String, Long> e : this.nextSpawn.entrySet()) {
         y.set("next." + e.getKey(), e.getValue());
      }

      try {
         y.save(this.stateFile);
      } catch (IOException ex) {
         this.ctx.plugin.getLogger().warning("Не удалось сохранить bosses-state.yml: " + ex.getMessage());
      }
   }

   /** Реальное время (мс): таймеры боссов не зависят от ускорения игровых часов. */
   private long now() {
      return System.currentTimeMillis();
   }

   /**
    * Ближайшее время появления после after: по расписанию bosses.schedule (часы по bosses.timezone, по умолчанию
    * 04:00, 10:00, 16:00, 22:00 МСК), а если расписание пустое — after + interval-hours.
    */
   public long nextSlot(BossService.Def d, long after) {
      List<String> schedule = this.ctx.plugin.getConfig().getStringList("bosses.schedule");
      if (!this.ctx.plugin.getConfig().isSet("bosses.schedule")) {
         schedule = List.of("04:00", "10:00", "16:00", "22:00");
      }

      if (schedule.isEmpty()) {
         return after + (d == null ? 6L * 3600000L : d.intervalMs());
      }

      java.time.ZoneId zone = java.time.ZoneId.of(this.ctx.plugin.getConfig().getString("bosses.timezone", "Europe/Moscow"));
      java.time.ZonedDateTime from = java.time.Instant.ofEpochMilli(after).atZone(zone);
      long best = Long.MAX_VALUE;
      for (int day = 0; day <= 1; day++) {
         for (String hm : schedule) {
            String[] p = hm.trim().split(":");
            java.time.ZonedDateTime at = from.toLocalDate().plusDays(day).atTime(Integer.parseInt(p[0]), p.length > 1 ? Integer.parseInt(p[1]) : 0).atZone(zone);
            long ms = at.toInstant().toEpochMilli();
            if (ms > after && ms < best) {
               best = ms;
            }
         }
      }

      return best;
   }

   /** Ближайшее появление любого мирового босса (мс) или −1. */
   public long nextAny() {
      return this.nextSpawn.values().stream().mapToLong(Long::longValue).filter(v -> v > this.now()).min().orElse(-1L);
   }

   public Map<String, BossService.Def> all() {
      return this.defs;
   }

   public List<BossService.Point> pointsOf(String id) {
      return this.points.getOrDefault(id, List.of());
   }

   public void addPoint(String id, Location l) {
      if (!this.defs.containsKey(id)) {
         throw new IllegalArgumentException("нет босса " + id);
      }

      this.points.computeIfAbsent(id, k -> new ArrayList<>()).add(new BossService.Point(l.getWorld().getName(), l.getX(), l.getY(), l.getZ()));
      this.nextSpawn.putIfAbsent(id, this.nextSlot(this.defs.get(id), this.now()));
      this.save();
   }

   public void clearPoints(String id) {
      this.points.remove(id);
      this.save();
   }

   public boolean alive(String id) {
      return this.live.containsKey(id);
   }

   public List<BossService.Info> liveBosses() {
      List<BossService.Info> out = new ArrayList<>();

      for (Entry<String, BossService.Live> en : this.live.entrySet()) {
         BossService.Def d = this.defs.get(en.getKey());
         if (d != null && Bukkit.getEntity(en.getValue().entity) instanceof LivingEntity le) {
            Location l = le.getLocation();
            double max = le.getAttribute(Attribute.MAX_HEALTH) == null ? le.getHealth() : le.getAttribute(Attribute.MAX_HEALTH).getValue();
            out.add(
               new BossService.Info(
                  d.id(),
                  d.mob().name(),
                  l.getWorld().getName(),
                  l.getX(),
                  l.getY(),
                  l.getZ(),
                  le.getHealth(),
                  max,
                  Math.max(0L, en.getValue().expiresAt - this.now())
               )
            );
         }
      }

      return out;
   }

   public LivingEntity entity(String id) {
      BossService.Live l = this.live.get(id);
      return l != null && Bukkit.getEntity(l.entity) instanceof LivingEntity le ? le : null;
   }

   public String status(String id) {
      BossService.Def d = this.defs.get(id);
      if (d == null) {
         return "нет такого босса";
      }

      BossService.Live l = this.live.get(id);
      if (l != null) {
         return "§aжив§7, исчезнет через " + Msg.duration(l.expiresAt - this.now());
      }

      long next = this.nextSpawn.getOrDefault(id, 0L);
      return this.pointsOf(id).isEmpty()
         ? "§cнет точек появления (/cvdev boss addspawn " + id + ")"
         : "§7появится через " + Msg.duration(Math.max(0L, next - this.now()));
   }

   public void start() {
      // реальное время (не ускоренные игровые часы): проверка раз в 20 секунд
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 200L, 400L);
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::updateBars, 20L, 20L);
      if (this.ctx.plugin.getConfig().getBoolean("bosses.auto-points", true)) {
         Bukkit.getScheduler().runTaskLater(this.ctx.plugin, this::autoPoints, 200L);
      }
   }

   /**
    * Автоматические точки появления: если у мирового босса нет точек, выбираем случайные места в
    * дикой местности основного мира (вне культуры городов, на суше, далеко от спавна).
    */
   private void autoPoints() {
      World w = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
      if (w == null) {
         return;
      }

      int count = this.ctx.plugin.getConfig().getInt("bosses.auto-points-count", 3);
      double min = this.ctx.plugin.getConfig().getDouble("bosses.auto-points-min-distance", 1500.0);
      double max = this.ctx.plugin.getConfig().getDouble("bosses.auto-points-max-distance", 4000.0);
      ThreadLocalRandom rnd = ThreadLocalRandom.current();
      int added = 0;

      for (BossService.Def d : this.defs.values()) {
         if (!d.arena() && this.pointsOf(d.id()).isEmpty()) {
            List<BossService.Point> l = new ArrayList<>();

            for (int attempt = 0; attempt < 60 && l.size() < count; attempt++) {
               double ang = rnd.nextDouble() * Math.PI * 2.0;
               double dist = min + rnd.nextDouble() * (max - min);
               int x = w.getSpawnLocation().getBlockX() + (int)(Math.cos(ang) * dist);
               int z = w.getSpawnLocation().getBlockZ() + (int)(Math.sin(ang) * dist);
               if (this.ctx.camps.cultureOwner(w.getName(), x >> 4, z >> 4) == null) {
                  int y = w.getHighestBlockYAt(x, z);
                  Material m = w.getBlockAt(x, y, z).getType();
                  if (y > w.getMinHeight() + 40 && m.isSolid() && !m.name().contains("LEAVES") && !m.name().contains("LOG")) {
                     l.add(new BossService.Point(w.getName(), x + 0.5, y + 1, z + 0.5));
                  }
               }
            }

            if (!l.isEmpty()) {
               this.points.put(d.id(), l);
               this.nextSpawn.putIfAbsent(d.id(), this.nextSlot(d, this.now()));
               added += l.size();
            }
         }
      }

      if (added > 0) {
         this.save();
         this.ctx.plugin.getLogger().info("Боссы: автоматически добавлено точек появления: " + added + " (/cvdev boss addspawn — свои точки).");
      }
   }

   private void tick() {
      long now = this.now();

      for (BossService.Def d : this.defs.values()) {
         if (!d.arena()) {
            BossService.Live l = this.live.get(d.id());
            if (l != null) {
               if (now >= l.expiresAt) {
                  this.despawn(d, "время вышло — босс исчез вместе с наградой");
               }
            } else {
               List<BossService.Point> pts = this.pointsOf(d.id());
               if (!pts.isEmpty()) {
                  long next = this.nextSpawn.getOrDefault(d.id(), now);
                  if (!this.warned.getOrDefault(d.id(), false) && next - now <= d.warnMs() && next > now) {
                     this.warned.put(d.id(), true);
                     Bukkit.broadcast(
                        Component.text(
                           "§6[Civ] §r§5" + d.mob().name() + "§d появится через " + Msg.duration(next - now) + ". Подсчёт убийств и урона включается сейчас!"
                        )
                     );
                  }

                  Location at = pts.get(ThreadLocalRandom.current().nextInt(pts.size())).loc();
                  // на мирной сложности босс не появляется (26.x запрещает монстров), ждём смены сложности
                  if (now >= next && at != null && MobService.canSpawn(at.getWorld(), d.mob().type().getEntityClass())) {
                     this.spawn(d.id(), at);
                  }
               }
            }
         }
      }
   }

   public LivingEntity spawn(String id, Location at) {
      BossService.Def d = this.defs.get(id);
      if (d == null) {
         throw new IllegalArgumentException("нет босса " + id);
      }

      if (at == null) {
         throw new IllegalArgumentException("мир точки не загружен");
      }

      if (this.live.containsKey(id)) {
         this.despawn(d, "заменён новым");
      }

      LivingEntity e = this.ctx.mobs.spawn(d.mob(), at);
      e.setRemoveWhenFarAway(false);
      e.setPersistent(true);
      BossService.Live l = new BossService.Live();
      l.entity = e.getUniqueId();
      l.expiresAt = this.now() + d.lifetimeMs();
      l.bar = Bukkit.createBossBar(d.mob().name(), BarColor.PURPLE, BarStyle.SEGMENTED_10, new BarFlag[0]);
      this.live.put(id, l);
      this.warned.put(id, false);
      if (!d.arena()) {
         Bukkit.broadcast(
            Component.text(
               "§6[Civ] §r"
                  + d.mob().name()
                  + "§d появился на "
                  + (int)at.getX()
                  + " "
                  + (int)at.getY()
                  + " "
                  + (int)at.getZ()
                  + "! Живёт "
                  + Msg.duration(d.lifetimeMs())
                  + ". Лут получит тот, кто нанесёт последний удар."
            )
         );
      }

      return e;
   }

   public void despawn(BossService.Def d, String why) {
      BossService.Live l = this.live.remove(d.id());
      if (l != null) {
         Entity e = Bukkit.getEntity(l.entity);
         if (e != null) {
            e.remove();
         }

         if (l.bar != null) {
            l.bar.removeAll();
         }

         this.nextSpawn.put(d.id(), this.nextSlot(d, this.now()));
         this.save();
         Bukkit.broadcast(Component.text("§6[Civ] §r§7" + d.mob().name() + "§7: " + why + "."));
      }
   }

   private void updateBars() {
      for (Entry<String, BossService.Live> en : this.live.entrySet()) {
         BossService.Live l = en.getValue();
         if (!this.defs.get(en.getKey()).arena() && Bukkit.getEntity(l.entity) instanceof LivingEntity le && le.isValid()) {
            double max = le.getAttribute(Attribute.MAX_HEALTH) == null ? le.getHealth() : le.getAttribute(Attribute.MAX_HEALTH).getValue();
            l.bar.setProgress(Math.max(0.0, Math.min(1.0, le.getHealth() / max)));
            l.bar
               .setTitle(
                  this.defs.get(en.getKey()).mob().name()
                     + " §7— "
                     + Math.round(le.getHealth())
                     + " ХП, ~"
                     + Msg.duration(Math.max(0L, l.expiresAt - this.now()))
               );

            for (Player p : le.getWorld().getPlayers()) {
               if (p.getLocation().distanceSquared(le.getLocation()) < 40000.0) {
                  l.bar.addPlayer(p);
               } else {
                  l.bar.removePlayer(p);
               }
            }
         }
      }
   }

   private static String legacy(String s) {
      return s;
   }

   private String bossIdOf(Entity e) {
      String id = this.ctx.mobs.idOf(e);
      return id != null && id.startsWith("boss:") ? id.substring(5) : null;
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onDamage(EntityDamageByEntityEvent e) {
      String id = this.bossIdOf(e.getEntity());
      if (id != null) {
         BossService.Live l = this.live.get(id);
         if (l != null) {
            if ((e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager()) instanceof Player p) {
               l.damage.merge(p.getUniqueId(), e.getFinalDamage(), Double::sum);
               l.lastHit = p.getUniqueId();
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onDeath(EntityDeathEvent e) {
      String id = this.bossIdOf(e.getEntity());
      if (id != null) {
         BossService.Def d = this.defs.get(id);
         BossService.Live l = this.live.remove(id);
         e.getDrops().clear();
         e.setDroppedExp(0);
         if (d != null && l != null) {
            if (l.bar != null) {
               l.bar.removeAll();
            }

            this.nextSpawn.put(id, this.nextSlot(d, this.now()));
            this.save();
            UUID killerId = d.lootTo().equals("top-damage")
               ? l.damage.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(l.lastHit)
               : (l.lastHit != null ? l.lastHit : (e.getEntity().getKiller() == null ? null : e.getEntity().getKiller().getUniqueId()));
            Player killer = killerId == null ? null : Bukkit.getPlayer(killerId);
            if (killer == null) {
               Bukkit.broadcast(Component.text("§6[Civ] §r§7" + d.mob().name() + "§7 погиб, но убийцы нет в сети — награда потеряна."));
            } else {
               List<ItemStack> loot = this.rollLoot(d);

               for (ItemStack st : loot) {
                  HashMap<Integer, ItemStack> left = killer.getInventory().addItem(new ItemStack[]{st});

                  for (ItemStack rest : left.values()) {
                     killer.getWorld().dropItemNaturally(killer.getLocation(), rest);
                  }
               }

               Bukkit.broadcast(
                  Component.text(
                     "§6[Civ] §r§6"
                        + killer.getName()
                        + "§e нанёс последний удар и убил "
                        + d.mob().name()
                        + "§e! Награда: "
                        + String.join(", ", loot.stream().map(s -> plainName(s) + " ×" + s.getAmount()).toList())
                        + "."
                  )
               );
               this.payCoins(d, l, killer);
            }
         }
      }
   }

   private static String plainName(ItemStack s) {
      return s.getItemMeta() != null && s.getItemMeta().hasDisplayName()
         ? PlainTextComponentSerializer.plainText().serialize(s.getItemMeta().displayName())
         : s.getType().name().toLowerCase();
   }

   public List<ItemStack> rollLoot(BossService.Def d) {
      List<ItemStack> out = new ArrayList<>();

      for (Map<?, ?> m : d.guaranteed()) {
         out.add(this.stack(m));
      }

      if (!d.oneOf().isEmpty()) {
         out.add(this.stack(d.oneOf().get(ThreadLocalRandom.current().nextInt(d.oneOf().size()))));
      }

      return out;
   }

   private ItemStack stack(Map<?, ?> m) {
      int amount = m.get("amount") == null ? 1 : ((Number)m.get("amount")).intValue();
      ItemStack st;
      if (m.get("item") != null) {
         st = this.ctx.items.create(String.valueOf(m.get("item")), amount);
      } else {
         st = new ItemStack(Material.valueOf(String.valueOf(m.get("vanilla"))), amount);
         if (m.get("name") != null) {
            String name = String.valueOf(m.get("name"));
            st.editMeta(meta -> meta.displayName(Ui.plain(name).decoration(TextDecoration.ITALIC, false)));
         }
      }

      return st;
   }

   private void payCoins(BossService.Def d, BossService.Live l, Player killer) {
      Resident kr = this.ctx.civ.resident(killer);
      Civilization civ = this.ctx.civ.civOf(kr);
      if (civ != null) {
         double total = d.coinsBase() + d.coinsPerEra() * this.ctx.research.era(civ);
         if (!(total <= 0.0)) {
            double sum = 0.0;
            Map<UUID, Double> mine = new HashMap<>();

            for (Entry<UUID, Double> en : l.damage.entrySet()) {
               Resident r = this.ctx.civ.resident(en.getKey());
               if (r != null && this.ctx.civ.civOf(r) == civ) {
                  mine.put(en.getKey(), en.getValue());
                  sum += en.getValue();
               }
            }

            if (!(sum <= 0.0)) {
               for (Entry<UUID, Double> en : mine.entrySet()) {
                  double share = total * en.getValue() / sum;
                  Resident r = this.ctx.civ.resident(en.getKey());
                  r.deposit(share);
                  Player p = Bukkit.getPlayer(en.getKey());
                  if (p != null) {
                     Msg.ok(p, "Ваша доля награды за босса: " + Msg.coins(Math.round(share)) + ".");
                  }
               }
            }
         }
      }
   }

   public boolean isBoss(Entity e) {
      return this.bossIdOf(e) != null;
   }

   public Town townOf(Player p) {
      return this.ctx.civ.townOf(this.ctx.civ.resident(p));
   }

   public record Def(
      String id,
      MobService.MobDef mob,
      long intervalMs,
      long lifetimeMs,
      long warnMs,
      String lootTo,
      double coinsBase,
      double coinsPerEra,
      List<Map<?, ?>> guaranteed,
      List<Map<?, ?>> oneOf,
      boolean arena,
      ConfigurationSection cfg
   ) {
   }

   public record Info(String id, String name, String world, double x, double y, double z, double hp, double maxHp, long leftMs) {
   }

   private static final class Live {
      UUID entity;
      final Map<UUID, Double> damage = new HashMap<>();
      UUID lastHit;
      long expiresAt;
      BossBar bar;
   }

   public record Point(String world, double x, double y, double z) {
      Location loc() {
         World w = Bukkit.getWorld(this.world);
         return w == null ? null : new Location(w, this.x, this.y, this.z);
      }

      String encode() {
         return this.world + ";" + this.x + ";" + this.y + ";" + this.z;
      }

      static BossService.Point decode(String s) {
         String[] p = s.split(";");
         return new BossService.Point(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
      }
   }
}
