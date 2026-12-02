package dev.civnext.paper.mob;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class MobService implements Listener {
   private final CivContext ctx;
   public final NamespacedKey key;
   private final NamespacedKey spawnBiomeKey;
   private final NamespacedKey nameKey;
   private final Map<String, MobService.MobDef> defs = new LinkedHashMap<>();
   private final Set<UUID> tracked = new HashSet<>();
   private final Map<UUID, Long> splitCooldown = new HashMap<>();
   private static final Set<SpawnReason> VANILLA_HOSTILE_REASONS = Set.of(
      SpawnReason.NATURAL,
      SpawnReason.JOCKEY,
      SpawnReason.REINFORCEMENTS,
      SpawnReason.PATROL,
      SpawnReason.RAID,
      SpawnReason.VILLAGE_INVASION,
      SpawnReason.TRAP,
      SpawnReason.SLIME_SPLIT,
      SpawnReason.LIGHTNING,
      SpawnReason.DEFAULT,
      SpawnReason.NETHER_PORTAL
   );

   public MobService(CivContext ctx) {
      this.ctx = ctx;
      this.key = new NamespacedKey(ctx.plugin, "mob");
      this.spawnBiomeKey = new NamespacedKey(ctx.plugin, "mob_biome");
      this.nameKey = new NamespacedKey(ctx.plugin, "mob_name");
   }

   /** Биом, в котором моб появился сам (null — заспавнен командой, подземельем, ударом по Yobo). */
   public String spawnBiome(Entity e) {
      return (String)e.getPersistentDataContainer().get(this.spawnBiomeKey, PersistentDataType.STRING);
   }

   public void load() {
      this.defs.clear();
      InputStream res = this.ctx.plugin.getResource("mobs.yml");
      if (res != null) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
         ConfigurationSection root = y.getConfigurationSection("mobs");
         if (root != null) {
            for (String id : root.getKeys(false)) {
               ConfigurationSection s = root.getConfigurationSection(id);
               if (s != null) {
                  this.defs.put(id, parse(id, s));
               }
            }

            this.ctx.plugin.getLogger().info("Кастомные мобы: " + this.defs.size());
            this.checkBiomes();
         }
      }
   }

   /** Опечатка в ключе биома молча выключила бы моба в этом биоме — предупреждаем в консоль при загрузке. */
   private void checkBiomes() {
      Set<String> known = new HashSet<>();
      for (org.bukkit.block.Biome b : org.bukkit.Registry.BIOME) {
         known.add(b.key().value());
      }

      for (MobService.MobDef d : this.defs.values()) {
         for (String b : d.biomes().keySet()) {
            if (!known.contains(b)) {
               this.ctx.plugin.getLogger().warning("mobs.yml: у моба " + d.id() + " неизвестный биом «" + b + "» — там он не появится");
            }
         }
      }
   }

   public static MobService.MobDef parse(String id, ConfigurationSection s) {
      List<MobService.Drop> drops = new ArrayList<>();

      for (Map<?, ?> d : s.getMapList("drops")) {
         double chance = ((Number)d.get("chance")).doubleValue();
         if (d.get("item") != null) {
            drops.add(new MobService.Drop(String.valueOf(d.get("item")), null, chance));
         } else {
            drops.add(new MobService.Drop(null, Material.matchMaterial(String.valueOf(d.get("vanilla"))), chance));
         }
      }

      List<Integer> xp = s.getIntegerList("xp");
      double weight = s.getDouble("spawn-weight", 0.0);
      // biomes: {биом: вес} или список биомов (вес = spawn-weight); пусто — сам не появляется
      Map<String, Double> biomes = new LinkedHashMap<>();
      ConfigurationSection bs = s.getConfigurationSection("biomes");
      if (bs != null) {
         for (String b : bs.getKeys(false)) {
            biomes.put(b.toLowerCase(Locale.ROOT), bs.getDouble(b));
         }
      } else {
         for (String b : s.getStringList("biomes")) {
            biomes.put(b.toLowerCase(Locale.ROOT), weight);
         }
      }

      return new MobService.MobDef(
         id,
         s.getString("name", id),
         s.getString("family", id),
         s.getString("tier", ""),
         EntityType.valueOf(s.getString("entity", "ZOMBIE")),
         s.getDouble("health", 20.0),
         s.getDouble("damage", -1.0),
         s.getDouble("armor", 0.0),
         s.getDouble("speed", 0.25),
         s.getDouble("knockback-resist", 0.0),
         s.getDouble("follow-range", 32.0),
         xp.size() > 0 ? xp.get(0) : 1,
         xp.size() > 1 ? xp.get(1) : 10,
         s.getBoolean("fire-proof"),
         s.getBoolean("baby"),
         s.getInt("size"),
         s.getBoolean("angry"),
         s.getDouble("scale", 1.0),
         drops,
         biomes,
         s.getBoolean("water"),
         weight,
         s.getString("split"),
         s.getBoolean("pure-damage"),
         s.getBoolean("blast")
      );
   }

   public MobService.MobDef def(String id) {
      return this.defs.get(id);
   }

   public Map<String, MobService.MobDef> all() {
      return this.defs;
   }

   public String idOf(Entity e) {
      return (String)e.getPersistentDataContainer().get(this.key, PersistentDataType.STRING);
   }

   public boolean isCustom(Entity e) {
      return this.idOf(e) != null;
   }

   public LivingEntity spawn(String id, Location loc) {
      MobService.MobDef d = this.defs.get(id);
      if (d == null) {
         throw new IllegalArgumentException("нет моба " + id);
      } else {
         return this.spawn(d, loc);
      }
   }

   /** С Minecraft 26.x на мирной сложности сервер не создаёт монстров (бросает исключение) — проверяем заранее. */
   public static boolean canSpawn(World w, Class<? extends Entity> cls) {
      return w.getDifficulty() != org.bukkit.Difficulty.PEACEFUL || cls == null || !org.bukkit.entity.Enemy.class.isAssignableFrom(cls);
   }

   public LivingEntity spawn(MobService.MobDef d, Location loc) {
      World w = loc.getWorld();
      Class<? extends Entity> cls = d.type().getEntityClass();
      if (!canSpawn(w, cls)) {
         throw new IllegalStateException("на мирной сложности монстры не появляются (" + d.id() + ")");
      }

      LivingEntity le = (LivingEntity)w.spawn(loc, cls, e -> {
         LivingEntity l = (LivingEntity)e;
         l.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, d.id());
         this.apply(l, d);
      });
      this.tracked.add(le.getUniqueId());
      return le;
   }

   private static void attr(LivingEntity l, Attribute a, double v) {
      AttributeInstance ai = l.getAttribute(a);
      if (ai != null) {
         ai.setBaseValue(v);
      }
   }

   void apply(LivingEntity l, MobService.MobDef d) {
      if (l instanceof Slime sl && d.size() > 0) {
         sl.setSize(d.size());
      }

      attr(l, Attribute.MAX_HEALTH, d.health());
      l.setHealth(Math.min(d.health(), l.getAttribute(Attribute.MAX_HEALTH) == null ? d.health() : l.getAttribute(Attribute.MAX_HEALTH).getValue()));
      if (d.damage() >= 0.0) {
         attr(l, Attribute.ATTACK_DAMAGE, d.damage());
      }

      // броня мобов — плоская (вычитается из урона, см. onArmor): ванильный атрибут при этом не должен резать урон второй раз
      attr(l, Attribute.ARMOR, this.flatArmor() ? 0.0 : Math.min(30.0, d.armor()));
      if (d.pure()) {
         l.getPersistentDataContainer().set(PURE, PersistentDataType.BYTE, (byte)1);
      }

      attr(l, Attribute.MOVEMENT_SPEED, d.speed());
      attr(l, Attribute.KNOCKBACK_RESISTANCE, Math.min(1.0, d.kbResist()));
      attr(l, Attribute.FOLLOW_RANGE, d.followRange());
      if (d.scale() != 1.0) {
         attr(l, Attribute.SCALE, d.scale());
      }

      l.getPersistentDataContainer().set(this.nameKey, PersistentDataType.STRING, d.name());
      this.refreshName(l);
      l.setCustomNameVisible(true);
      l.setRemoveWhenFarAway(true);
      l.setCanPickupItems(false);
      if (d.baby() && l instanceof Ageable a) {
         a.setBaby();
      }

      if (d.baby() && l instanceof Zombie z) {
         z.setBaby(true);
      }

      if (l instanceof Wolf wf) {
         wf.setAngry(true);
      }

      if (d.fireProof()) {
         l.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, -1, 0, false, false));
      }
   }

   /** Имя моба с текущим здоровьем справа: «Elite Savage ❤ 40» (mobs.show-health). */
   public void refreshName(LivingEntity l) {
      String base = l.getPersistentDataContainer().get(this.nameKey, PersistentDataType.STRING);
      if (base != null) {
         boolean show = this.ctx.plugin.getConfig().getBoolean("mobs.show-health", true);
         l.customName(Ui.plain(show ? base + " §c❤ §f" + (long)Math.max(1.0, Math.ceil(l.getHealth())) : base));
      }
   }

   private void refreshLater(Entity e) {
      if (e instanceof LivingEntity l && l.getPersistentDataContainer().has(this.nameKey, PersistentDataType.STRING)) {
         // здоровье после урона/лечения известно только на следующем тике
         org.bukkit.Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
            if (l.isValid() && !l.isDead()) {
               this.refreshName(l);
            }
         });
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHurt(org.bukkit.event.entity.EntityDamageEvent e) {
      this.refreshLater(e.getEntity());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHeal(org.bukkit.event.entity.EntityRegainHealthEvent e) {
      this.refreshLater(e.getEntity());
   }

   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onSpawn(CreatureSpawnEvent e) {
      if (this.ctx.plugin.getConfig().getBoolean("mobs.disable-vanilla-hostiles", true)) {
         LivingEntity le = e.getEntity();
         if (!this.isCustom(le) && le instanceof Enemy) {
            if (le.getWorld().getEnvironment() == Environment.NORMAL) {
               if (VANILLA_HOSTILE_REASONS.contains(e.getSpawnReason())) {
                  e.setCancelled(true);
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onDeath(EntityDeathEvent e) {
      String id = this.idOf(e.getEntity());
      this.tracked.remove(e.getEntity().getUniqueId());
      if (id != null) {
         MobService.MobDef d = this.defs.get(id);
         if (d != null) {
            e.getDrops().clear();
            ThreadLocalRandom r = ThreadLocalRandom.current();
            e.getDrops().addAll(this.rollDrops(d));
            e.setDroppedExp(d.xpMin() + (d.xpMax() > d.xpMin() ? r.nextInt(d.xpMax() - d.xpMin() + 1) : 0));
         }
      }
   }

   public List<ItemStack> rollDrops(MobService.MobDef d) {
      ThreadLocalRandom r = ThreadLocalRandom.current();
      List<ItemStack> out = new ArrayList<>();

      for (MobService.Drop dr : d.drops()) {
         if (!(r.nextDouble() >= dr.chance())) {
            ItemStack st = dr.item() != null ? this.ctx.items.create(dr.item(), 1) : (dr.vanilla() == null ? null : new ItemStack(dr.vanilla()));
            if (st != null) {
               out.add(st);
            }
         }
      }

      return out;
   }

   /** Броня мобов как в CivCraft: очки брони вычитаются из урона удара (выше приоритета CombatListener, который задаёт урон оружия). */
   public boolean flatArmor() {
      return this.ctx.plugin.getConfig().getBoolean("combat.mob-armor-flat", true);
   }

   /** Урон по мобу после брони: не меньше combat.mob-min-damage (0,5 — как минимум удара по игроку). */
   public double afterArmor(double damage, double armor) {
      return Math.max(this.ctx.plugin.getConfig().getDouble("combat.mob-min-damage", 0.5), damage - armor);
   }

   /** Ключ «бьёт чистым уроном»: такой удар по игроку игнорирует броню (защиту предметов, ванильную броню, свойства брони Души). */
   public static final NamespacedKey PURE = new NamespacedKey("civnext", "mob_pure");

   /** Удар кастомного моба с чистым уроном (pure-damage в mobs.yml) по игроку. */
   public static boolean pureHit(EntityDamageByEntityEvent e) {
      return e.getEntity() instanceof org.bukkit.entity.Player && e.getDamager().getPersistentDataContainer().has(PURE, PersistentDataType.BYTE);
   }

   /** Чистый урон: ровно damage моба, броню игрока не считаем (Сопротивление и Поглощение действуют как обычно). */
   @SuppressWarnings("deprecation")
   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onPure(EntityDamageByEntityEvent e) {
      if (pureHit(e)) {
         MobService.MobDef d = this.defs.get(this.idOf(e.getDamager()));
         if (d != null && d.damage() > 0.0) {
            e.setDamage(d.damage());
         }

         if (e.isApplicable(org.bukkit.event.entity.EntityDamageEvent.DamageModifier.ARMOR)) {
            e.setDamage(org.bukkit.event.entity.EntityDamageEvent.DamageModifier.ARMOR, 0.0);
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onArmor(EntityDamageByEntityEvent e) {
      if (this.flatArmor()) {
         String id = this.idOf(e.getEntity());
         MobService.MobDef d = id == null ? null : this.defs.get(id);
         if (d != null && d.armor() > 0.0) {
            e.setDamage(this.afterArmor(e.getDamage(), d.armor()));
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHit(EntityDamageByEntityEvent e) {
      String id = this.idOf(e.getEntity());
      if (id != null) {
         MobService.MobDef d = this.defs.get(id);
         if (d != null && d.split() != null && this.defs.get(d.split()) != null) {
            if ((e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager()) instanceof Player p) {
               long var15 = System.currentTimeMillis();
               if (this.splitCooldown.getOrDefault(e.getEntity().getUniqueId(), 0L) <= var15) {
                  this.splitCooldown.put(e.getEntity().getUniqueId(), var15 + 30000L);
                  Location base = e.getEntity().getLocation();

                  for (int i = 0; i < 6; i++) {
                     double a = i * Math.PI / 3.0;
                     if (this.spawn(d.split(), base.clone().add(Math.cos(a) * 2.0, 0.5, Math.sin(a) * 2.0)) instanceof Mob m) {
                        m.setTarget(p);
                     }
                  }
               }
            }
         }
      }
   }

   public void start() {
      int period = Math.max(20, this.ctx.plugin.getConfig().getInt("mobs.spawn-interval-ticks", 100));
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::spawnTick, 200L, period);
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::aggroTick, 100L, 40L);
      new RuffianBlast(this.ctx, this).start();
   }

   /** Живые кастомные мобы (для умений вроде направленного взрыва Ruffian). */
   List<UUID> trackedIds() {
      return new ArrayList<>(this.tracked);
   }

   /** Моб бьёт направленным взрывом (blast в mobs.yml), а не зельями. */
   public boolean blasts(Entity e) {
      String id = e == null ? null : this.idOf(e);
      MobService.MobDef d = id == null ? null : this.defs.get(id);
      return d != null && d.blast();
   }

   /** Ruffian (ведьмы) не кидают зелья — их атака в RuffianBlast. */
   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onThrow(org.bukkit.event.entity.ProjectileLaunchEvent e) {
      if (e.getEntity() instanceof org.bukkit.entity.ThrownPotion tp && tp.getShooter() instanceof Entity shooter && this.blasts(shooter)) {
         e.setCancelled(true);
      }
   }

   private void spawnTick() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      if (cfg.getBoolean("mobs.enabled", true)) {
         int cap = cfg.getInt("mobs.max-per-player", 6);
         int min = cfg.getInt("mobs.spawn-distance-min", 24);
         int max = cfg.getInt("mobs.spawn-distance-max", 44);
         ThreadLocalRandom r = ThreadLocalRandom.current();

         for (Player p : Bukkit.getOnlinePlayers()) {
            World w = p.getWorld();
            if (w.getEnvironment() == Environment.NORMAL
               && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
               && (this.ctx.dungeon == null || !this.ctx.dungeon.inside(p.getLocation()))
               && (this.ctx.arena == null || !this.ctx.arena.isArena(w))
               && this.ctx.civ.townAt(p.getLocation().getBlock()) == null) {
               long near = w.getNearbyEntities(
                     p.getLocation(),
                     48.0,
                     48.0,
                     48.0,
                     xx -> this.isCustom(xx) && !"rat".equals(this.idOf(xx)) && (this.idOf(xx) == null || !this.idOf(xx).startsWith("boss:"))
                  )
                  .size();
               if (near < cap) {
                  for (int attempt = 0; attempt < 6; attempt++) {
                     double ang = r.nextDouble(Math.PI * 2);
                     double dist = min + r.nextDouble(Math.max(1, max - min));
                     int x = p.getLocation().getBlockX() + (int)(Math.cos(ang) * dist);
                     int z = p.getLocation().getBlockZ() + (int)(Math.sin(ang) * dist);
                     if (w.isChunkLoaded(x >> 4, z >> 4) && this.ctx.civ.townAtChunk(w.getName(), x >> 4, z >> 4) == null) {
                        int y = w.getHighestBlockYAt(x, z);
                        Block ground = w.getBlockAt(x, y, z);
                        boolean inWater = ground.isLiquid();
                        Location loc = new Location(w, x + 0.5, y + 1, z + 0.5);
                        if (inWater || ground.getType().isSolid()) {
                           String biome = w.getBiome(x, y, z).key().value();
                           MobService.MobDef pick = this.choose(biome, inWater);
                           if (pick != null && canSpawn(w, pick.type().getEntityClass())) {
                              if (inWater) {
                                 loc = new Location(w, x + 0.5, y - 1, z + 0.5);
                              }

                              // биом появления — для /cvdev mob near (моб потом может уйти в соседний биом)
                              this.spawn(pick, loc).getPersistentDataContainer().set(this.spawnBiomeKey, PersistentDataType.STRING, biome);
                              break;
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /** Кто может сам появиться в биоме (ключ без namespace): моб → вес. Мобы без биомов сами не появляются нигде. */
   public Map<MobService.MobDef, Double> candidates(String biome, boolean water) {
      Map<MobService.MobDef, Double> c = new LinkedHashMap<>();

      for (MobService.MobDef d : this.defs.values()) {
         Double w = d.biomes().get(biome);
         if (w != null && w > 0.0 && d.water() == water) {
            c.put(d, w);
         }
      }

      return c;
   }

   private MobService.MobDef choose(String biome, boolean water) {
      Map<MobService.MobDef, Double> c = this.candidates(biome, water);
      if (c.isEmpty()) {
         return null;
      }

      double total = 0.0;
      for (double w : c.values()) {
         total += w;
      }

      double roll = ThreadLocalRandom.current().nextDouble(total);
      MobService.MobDef last = null;

      for (Map.Entry<MobService.MobDef, Double> en : c.entrySet()) {
         last = en.getKey();
         roll -= en.getValue();
         if (roll <= 0.0) {
            return last;
         }
      }

      return last;
   }

   private void aggroTick() {
      for (UUID id : new ArrayList<>(this.tracked)) {
         if (!(Bukkit.getEntity(id) instanceof Mob m && m.isValid())) {
            this.tracked.remove(id);
         } else if (m.getTarget() == null || !m.getTarget().isValid()) {
            MobService.MobDef d = this.defs.get(this.idOf(m));
            double range = d == null ? 24.0 : Math.min(32.0, d.followRange());
            Player best = null;
            double bd = range * range;

            for (Player p : m.getWorld().getPlayers()) {
               if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
                  double dd = p.getLocation().distanceSquared(m.getLocation());
                  if (dd < bd) {
                     bd = dd;
                     best = p;
                  }
               }
            }

            if (best != null) {
               m.setTarget(best);
            }
         }
      }
   }

   public int count() {
      return this.tracked.size();
   }

   public static String tierColor(String tier) {
      return switch (tier) {
         case "greater" -> "§e";
         case "elite" -> "§d";
         case "brutal" -> "§c";
         default -> "§a";
      };
   }

   public List<String> ids() {
      return new ArrayList<>(this.defs.keySet());
   }

   public String describe(MobService.MobDef d) {
      return d.name() + " §7(" + d.type().name().toLowerCase(Locale.ROOT) + ", ХП " + d.health() + ", урон " + d.damage() + ", броня " + d.armor() + ")";
   }

   public record Drop(String item, Material vanilla, double chance) {
   }

   public record MobDef(
      String id,
      String name,
      String family,
      String tier,
      EntityType type,
      double health,
      double damage,
      double armor,
      double speed,
      double kbResist,
      double followRange,
      int xpMin,
      int xpMax,
      boolean fireProof,
      boolean baby,
      int size,
      boolean angry,
      double scale,
      List<MobService.Drop> drops,
      Map<String, Double> biomes,
      boolean water,
      double weight,
      String split,
      boolean pure,
      boolean blast
   ) {
   }
}
