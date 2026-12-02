package dev.civnext.paper.arena;

import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.mob.BossService;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.World.Environment;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.Event.Result;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPortalEnterEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class BossArena implements Listener, TabExecutor {
   final CivContext ctx;
   private final File file;
   private final File stateFile;
   private String worldName = "factions";
   private Location entry;
   private Location center;
   private Location bossSpawn;
   private Location podium;
   private Location exitHint;
   private final List<Location> anchors = new ArrayList<>();
   private double leash = 150.0;
   private int countdownSeconds = 15;
   private int emptySeconds = 120;
   private final Map<String, Long> next = new HashMap<>();
   private final Map<UUID, Location> returnTo = new HashMap<>();
   private Fight fight;
   private long countdownAt;
   private int emptyFor;
   private boolean loaded;
   private final NamespacedKey skyArrow;
   private final Map<UUID, Long> warned = new HashMap<>();

   public BossArena(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "bossarena.yml");
      this.stateFile = new File(ctx.plugin.getDataFolder(), "bossarena-state.yml");
      this.skyArrow = new NamespacedKey(ctx.plugin, "sky_arrow");
   }

   public void load() {
      this.loaded = false;

      try {
         if (!this.file.exists()) {
            this.ctx.plugin.getDataFolder().mkdirs();

            try (InputStream in = this.ctx.plugin.getResource("bossarena.yml")) {
               if (in != null) {
                  Files.copy(in, this.file.toPath());
               }
            }
         }
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("bossarena.yml: " + e.getMessage());
      }

      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
      this.worldName = y.getString("world", "factions");
      World w = Bukkit.getWorld(this.worldName);
      // с 26.x измерения лежат в world/dimensions/minecraft/<имя>; старую папку рядом с сервером Paper переносит туда сам
      File dir = dev.civnext.paper.world.WorldFolders.dimension(this.worldName);
      if (w == null && dev.civnext.paper.world.WorldFolders.exists(this.worldName)) {
         try {
            w = new WorldCreator(this.worldName).environment(Environment.NORMAL).generator(new BossArena.VoidGen()).createWorld();
         } catch (RuntimeException e) {
            this.ctx.plugin.getLogger().warning("Мир боссов '" + this.worldName + "' не загрузился: " + e.getMessage());
         }
      }

      if (w == null) {
         this.ctx.plugin.getLogger().info("Мир боссов: папки мира '" + this.worldName + "' нет — арена выключена (положите карту в " + dir + ").");
      } else {
         this.entry = loc(w, y.getConfigurationSection("entry"));
         this.center = loc(w, y.getConfigurationSection("center"));
         this.bossSpawn = loc(w, y.getConfigurationSection("boss-spawn"));
         this.podium = loc(w, y.getConfigurationSection("podium"));
         this.exitHint = loc(w, y.getConfigurationSection("exit"));
         this.leash = y.getDouble("leash", 150.0);
         this.countdownSeconds = y.getInt("countdown-seconds", 15);
         this.emptySeconds = y.getInt("empty-seconds", 120);
         this.anchors.clear();

         for (Map<?, ?> m : y.getMapList("anchors")) {
            this.anchors.add(new Location(w, ((Number)m.get("x")).doubleValue(), ((Number)m.get("y")).doubleValue(), ((Number)m.get("z")).doubleValue()));
         }

         if (this.entry != null && this.center != null && this.bossSpawn != null && this.podium != null) {
            this.applyRules(w);
            this.next.clear();
            if (this.stateFile.exists()) {
               YamlConfiguration st = YamlConfiguration.loadConfiguration(this.stateFile);
               ConfigurationSection nx = st.getConfigurationSection("next");
               if (nx != null) {
                  for (String id : nx.getKeys(false)) {
                     this.next.put(id, nx.getLong(id));
                  }
               }
            }

            this.loaded = true;
            this.ctx.plugin.getLogger().info("Мир боссов: '" + this.worldName + "', якорей " + this.anchors.size() + ", боссов " + this.bossIds().size());
         } else {
            this.ctx.plugin.getLogger().warning("bossarena.yml: не заданы entry/center/boss-spawn/podium — арена выключена.");
         }
      }
   }

   private static Location loc(World w, ConfigurationSection s) {
      return s == null ? null : new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float)s.getDouble("yaw"), (float)s.getDouble("pitch"));
   }

   private void applyRules(World w) {
      // правила игры 26.x (org.bukkit.GameRules): огонь не распространяется при радиусе 0
      w.setGameRule(org.bukkit.GameRules.MOB_GRIEFING, false);
      w.setGameRule(org.bukkit.GameRules.SPAWN_MOBS, false);
      w.setGameRule(org.bukkit.GameRules.KEEP_INVENTORY, true);
      w.setGameRule(org.bukkit.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
      w.setGameRule(org.bukkit.GameRules.ADVANCE_TIME, false);
      w.setGameRule(org.bukkit.GameRules.ADVANCE_WEATHER, false);
      w.setGameRule(org.bukkit.GameRules.IMMEDIATE_RESPAWN, true);
      w.setGameRule(org.bukkit.GameRules.SPAWN_PATROLS, false);
      w.setGameRule(org.bukkit.GameRules.SPAWN_WANDERING_TRADERS, false);
      w.setGameRule(org.bukkit.GameRules.SPAWN_WARDENS, false);
      w.setDifficulty(Difficulty.NORMAL);
      w.setPVP(false);
      w.setTime(13000L);
      w.setStorm(false);
      w.setSpawnLocation(this.entry);
   }

   private void saveState() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, Long> e : this.next.entrySet()) {
         y.set("next." + e.getKey(), e.getValue());
      }

      try {
         y.save(this.stateFile);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("bossarena-state.yml: " + e.getMessage());
      }
   }

   public boolean active() {
      return this.loaded && this.world() != null;
   }

   World world() {
      return Bukkit.getWorld(this.worldName);
   }

   public boolean isArena(World w) {
      return this.loaded && w != null && w.getName().equals(this.worldName);
   }

   Location center() {
      return this.center.clone();
   }

   Location bossSpawn() {
      return this.bossSpawn.clone();
   }

   Location podium() {
      return this.podium.clone();
   }

   List<Location> anchors() {
      return this.anchors;
   }

   double leash() {
      return this.leash;
   }

   public List<String> bossIds() {
      List<String> ids = new ArrayList<>();

      for (BossService.Def d : this.ctx.bosses.all().values()) {
         if (d.arena()) {
            ids.add(d.id());
         }
      }

      return ids;
   }

   public boolean fighting() {
      return this.fight != null && !this.fight.ended;
   }

   Fight fight() {
      return this.fight;
   }

   public int playersInside() {
      World w = this.world();
      return w == null ? 0 : w.getPlayers().size();
   }

   public void enter(Player p) {
      if (!this.hasSkySet(p)) {
         throw Msg.fail("Для телепортации в Мир Боссов нужен полный сет небесной брони (шлем, нагрудник, поножи, ботинки).");
      }

      this.enterUnchecked(p);
   }

   public boolean hasSkySet(Player p) {
      ItemStack[] arm = p.getInventory().getArmorContents();
      if (arm.length < 4) {
         return false;
      }

      for (ItemStack a : arm) {
         ItemDef d = a == null ? null : this.ctx.items.defOf(a);
         if (d == null || !d.has("sky-defense")) {
            return false;
         }
      }

      return true;
   }

   private void enterUnchecked(Player p) {
      if (!this.active()) {
         throw Msg.fail("Мир боссов сейчас закрыт (карта не установлена администратором).");
      }

      if (this.isArena(p.getWorld())) {
         throw Msg.fail("Вы уже в Мире Боссов.");
      }

      this.returnTo.put(p.getUniqueId(), p.getLocation().clone());
      p.teleport(this.entry);
      p.setFallDistance(0.0F);
      Msg.info(
         p,
         "§5Вы в Мире Боссов. §7Блоки здесь не ломаются, PvP выключен, смерть не забирает вещи. Выход — гигантский портал на севере. Босс появится через "
            + this.countdownSeconds
            + " с после входа первого игрока."
      );
   }

   public void leave(Player p) {
      Location to = this.returnTo.remove(p.getUniqueId());
      if (to == null || to.getWorld() == null || this.isArena(to.getWorld())) {
         to = ((World)Bukkit.getWorlds().get(0)).getSpawnLocation();
      }

      p.teleport(to);
      p.setFallDistance(0.0F);
      Msg.info(p, "§7Вы вернулись из Мира Боссов.");
   }

   public void openPortal(Player p, StructureInstance si) {
      Screen s = new Screen("§5Портал в Мир Боссов").columns(1).width(360);
      if (!this.active()) {
         s.text("§eПортал пока не настроен: администратор должен положить карту «" + this.worldName + "» в папку сервера.");
         s.show(p);
      } else {
         s.card(
            Material.END_PORTAL_FRAME,
            "§5Мир Боссов",
            "§7Арена с Древним Драконом Края и Иссушающим Королём. Лут получит нанёсший последний удар,",
            "§7монеты делятся по урону внутри его цивилизации.",
            "§7Игроков сейчас внутри: §f" + this.playersInside(),
            this.fighting() ? "§cИдёт бой: §f" + Fight.plain(this.fight.def.mob().name()) : "§aБоя нет — первый вошедший запускает отсчёт."
         );
         long now = this.ctx.clock.now();
         List<String> st = new ArrayList<>();

         for (String id : this.bossIds()) {
            BossService.Def d = this.ctx.bosses.all().get(id);
            long left = Math.max(0L, this.next.getOrDefault(id, 0L) - now);
            st.add(
               d.mob().name()
                  + "§7: "
                  + (this.fighting() && this.fight.def.id().equals(id) ? "§cсражается" : (left <= 0L ? "§aготов" : "§7через " + Msg.duration(left)))
            );
         }

         s.card(Material.DRAGON_HEAD, "§dБоссы", st);
         s.card(
            Material.NETHERITE_CHESTPLATE,
            this.hasSkySet(p) ? "§aНебесный сет надет" : "§cНужен полный сет небесной брони",
            "§7Для телепортации нужны все 4 части: небесный шлем, нагрудник, поножи и ботинки.",
            "§7В Мире Боссов защищает ТОЛЬКО небесная броня, а урон наносят ТОЛЬКО небесный клинок и небесный лук.",
            "§7Обычная броня и оружие там не работают (а небесные не работают в обычном мире)."
         );
         s.card(
            Material.SHIELD,
            "§bКак убить летающего босса",
            "§71. У босса броня: пока живы §fякоря§7, он получает лишь §f10% §7урона.",
            "§7   Дракон — Кристаллы на земле (бейте стрелой или мечом). Король — Стражи душ.",
            "§72. Разбили все якоря — босс §cоглушён §7на ~20 с: садится на землю, урон по нему §c×10§7.",
            "§73. Броня возвращается, якорей становится больше. Всего нужно 2–4 таких окна.",
            "§74. Следите за красными кругами на земле — это удары умений. Прыгайте через кольца."
         );
         s.card(
            Material.BARRIER,
            "§cПравила арены",
            "§7Блоки не ломаются и не ставятся. PvP выключен. Смерть — без потери вещей, возрождение у входа.",
            "§7Здоровье босса растёт на 35% за каждого игрока сверх первого. Выход — портал на севере или /boss exit."
         );
         s.button(Material.ENDER_EYE, "§a➤ Войти в Мир Боссов", "§7Вы окажетесь у южных ворот арены.", x -> this.enter(x));
         s.show(p);
      }
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 40L, 20L);
   }

   private void tick() {
      if (this.active()) {
         World w = this.world();
         if (this.fight != null) {
            if (this.fight.ended) {
               this.fight = null;
            } else {
               if (w.getPlayers().isEmpty()) {
                  if (++this.emptyFor >= this.emptySeconds) {
                     this.fightEnded(this.fight, false, "в Мире Боссов никого нет — босс скрылся");
                  }
               } else {
                  this.emptyFor = 0;
               }
            }
         } else {
            this.emptyFor = 0;
            if (w.getPlayers().isEmpty()) {
               this.countdownAt = 0L;
            } else {
               String id = this.readyBoss();
               if (id != null) {
                  long nowMs = System.currentTimeMillis();
                  if (this.countdownAt == 0L) {
                     this.countdownAt = nowMs + this.countdownSeconds * 1000L;

                     for (Player p : w.getPlayers()) {
                        p.sendMessage(
                           "§6[Civ] §r§5"
                              + Fight.plain(this.ctx.bosses.all().get(id).mob().name())
                              + "§d пробуждается через "
                              + this.countdownSeconds
                              + " с. Готовьтесь!"
                        );
                     }
                  } else if (nowMs >= this.countdownAt) {
                     this.countdownAt = 0L;
                     this.startFight(id);
                  }
               }
            }
         }
      }
   }

   private String readyBoss() {
      long now = this.ctx.clock.now();
      String best = null;
      long bestAt = Long.MAX_VALUE;

      for (String id : this.bossIds()) {
         long at = this.next.getOrDefault(id, 0L);
         if (at <= now && at < bestAt) {
            best = id;
            bestAt = at;
         }
      }

      return best;
   }

   public Fight startFight(String id) {
      if (!this.active()) {
         throw new IllegalStateException("арена не настроена");
      }

      BossService.Def d = this.ctx.bosses.all().get(id);
      if (d != null && d.arena()) {
         if (this.fight != null) {
            this.fightEnded(this.fight, false, "заменён новым боем");
         }
         Fight f = switch (d.cfg().getString("fight", "dragon")) {
            case "wither" -> new WitherFight(this, d);
            default -> new DragonFight(this, d);
         };
         // /difficulty в 26.x меняет сложность всех миров, а на мирной монстры (и боссы) не появляются — мир боссов всегда не мирный
         World w = this.world();
         if (w != null && w.getDifficulty() == Difficulty.PEACEFUL) {
            w.setDifficulty(Difficulty.NORMAL);
         }

         this.fight = f;

         try {
            f.begin(this.playersInside());
         } catch (RuntimeException e) {
            // босс не появился — не оставлять «пустой» бой (иначе статус и тики падают на boss == null)
            f.stop();
            this.fight = null;
            throw e;
         }

         return f;
      } else {
         throw new IllegalArgumentException("нет босса арены " + id);
      }
   }

   void fightEnded(Fight f, boolean killed, String why) {
      if (!f.ended) {
         f.stop();
         if (this.fight == f) {
            this.fight = null;
         }

         BossService.Def d = f.def;
         long interval = d.intervalMs();
         this.next.put(d.id(), this.ctx.clock.now() + (killed ? interval : Math.min(interval, 600000L)));
         this.saveState();
         if (!killed) {
            this.ctx.bosses.despawn(d, why);
         } else {
            for (Player p : this.world().getPlayers()) {
               p.showTitle(
                  Title.title(
                     Ui.plain("§6§lПОБЕДА"),
                     Ui.plain("§7" + Fight.plain(d.mob().name()) + " повержен"),
                     Times.times(Duration.ofMillis(300L), Duration.ofSeconds(4L), Duration.ofSeconds(1L))
                  )
               );
            }
         }
      }
   }

   private static Player playerOf(Entity damager) {
      if (damager instanceof Player p) {
         return p;
      } else {
         return damager instanceof Projectile pr && pr.getShooter() instanceof Player p ? p : null;
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onShoot(EntityShootBowEvent e) {
      if (e.getEntity() instanceof Player p && this.in(p.getWorld())) {
         ItemDef d = e.getBow() == null ? null : this.ctx.items.defOf(e.getBow());
         if (d != null && d.has("sky-ranged-attack")) {
            double dmg = d.num("sky-ranged-attack", 0.0) * this.ctx.techs.multiplier(p, d) * Math.min(1.0, e.getForce() * 1.05);
            e.getProjectile().getPersistentDataContainer().set(this.skyArrow, PersistentDataType.DOUBLE, dmg);
         }
      }
   }

   private void deny(Player p, String what) {
      long now = System.currentTimeMillis();
      if (now - this.warned.getOrDefault(p.getUniqueId(), 0L) >= 2500L) {
         this.warned.put(p.getUniqueId(), now);
         p.sendActionBar(Ui.plain("§c" + what + " §7В Мире Боссов работает только оружие небесной долины (клинок и лук)."));
      }
   }

   @EventHandler(priority = EventPriority.HIGHEST)
   public void onDamage(EntityDamageEvent e) {
      if (this.in(e.getEntity().getWorld())) {
         if (e.getEntity() instanceof Player victim) {
            this.armorRule(e, victim);
         } else {
            Player attacker = null;
            if (e instanceof EntityDamageByEntityEvent ee) {
               attacker = playerOf(ee.getDamager());
               if (attacker != null && !this.weaponRule(ee, attacker)) {
                  return;
               }
            }

            Fight fa = this.fight;
            if (fa != null && !fa.ended && fa.anchors.contains(e.getEntity().getUniqueId()) && e.getEntity() instanceof EnderCrystal) {
               e.setCancelled(true);
               if (attacker != null) {
                  fa.hitAnchor(e.getEntity().getUniqueId(), e.getDamage(), attacker);
               }
            } else {
               this.bossRule(e, attacker);
            }
         }
      }
   }

   private boolean weaponRule(EntityDamageByEntityEvent ee, Player p) {
      if (ee.getCause() == DamageCause.PROJECTILE && !(ee.getDamager() instanceof Projectile)) {
         return true;
      }

      if (this.fight != null && this.fight.redirecting) {
         return true;
      }

      if (ee.getDamager() instanceof Projectile pr) {
         Double v = (Double)pr.getPersistentDataContainer().get(this.skyArrow, PersistentDataType.DOUBLE);
         if (v == null) {
            ee.setCancelled(true);
            this.deny(p, "Эта стрела здесь не наносит урона.");
            return false;
         } else {
            ee.setDamage(v);
            return true;
         }
      } else {
         ItemDef d = this.ctx.items.defOf(p.getInventory().getItemInMainHand());
         if (d != null && d.has("sky-attack")) {
            double dmg = d.num("sky-attack", 0.0) * this.ctx.techs.multiplier(p, d);
            if (ee.isCritical() && this.ctx.plugin.getConfig().getBoolean("combat.keep-critical-hits", true)) {
               dmg *= 1.5;
            }

            ee.setDamage(dmg);
            return true;
         } else {
            ee.setCancelled(true);
            this.deny(p, "Оружие обычного мира здесь не работает.");
            return false;
         }
      }
   }

   private void armorRule(EntityDamageEvent e, Player victim) {
      switch (e.getCause()) {
         case FALL:
         case VOID:
         case SUICIDE:
         case STARVATION:
         case DROWNING:
         case SUFFOCATION:
         case CUSTOM:
         case KILL:
         case WORLD_BORDER:
            return;
         default:
            double base = e.getOriginalDamage(DamageModifier.BASE);
            double def = 0.0;

            for (ItemStack a : victim.getInventory().getArmorContents()) {
               ItemDef d = a == null ? null : this.ctx.items.defOf(a);
               if (d != null && d.has("sky-defense")) {
                  def += d.num("sky-defense", 0.0) * this.ctx.techs.multiplier(victim, d);
               }
            }

            e.setDamage(Math.max(0.5, base - def));
            if (e.isApplicable(DamageModifier.ARMOR)) {
               e.setDamage(DamageModifier.ARMOR, 0.0);
            }
      }
   }

   private void bossRule(EntityDamageEvent e, Player p) {
      Fight f = this.fight;
      if (f != null && !f.ended && f.boss != null && e.getEntity().getUniqueId().equals(f.boss.getUniqueId())) {
         if (!f.redirecting) {
            if (e instanceof EntityDamageByEntityEvent ee) {
               if (p == null) {
                  e.setCancelled(true);
               } else {
                  boolean projectile = ee.getDamager() instanceof Projectile;
                  double dmg = e.getDamage() * f.multiplier() / f.hpScale;
                  if (f instanceof WitherFight && projectile) {
                     e.setCancelled(true);
                     f.redirecting = true;

                     try {
                        f.boss.damage(dmg, p);
                     } finally {
                        f.redirecting = false;
                     }
                  } else {
                     e.setDamage(dmg);
                     if (f.state == Fight.State.STUN) {
                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 1.2F);
                     }
                  }
               }
            } else {
               if (e.getCause() != DamageCause.CUSTOM) {
                  e.setCancelled(true);
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onDeath(EntityDeathEvent e) {
      Fight f = this.fight;
      if (f != null) {
         UUID id = e.getEntity().getUniqueId();
         if (f.boss != null && id.equals(f.boss.getUniqueId())) {
            this.fightEnded(f, true, "босс повержен");
         } else if (f.anchors.contains(id)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            f.anchorDied(id, e.getEntity().getLocation(), e.getEntity().getKiller());
         } else if (f.minions.contains(id)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            f.minions.remove(id);
         }
      }
   }

   private boolean in(World w) {
      return this.isArena(w);
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBreak(BlockBreakEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onPlace(BlockPlaceEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBucket(PlayerBucketEmptyEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBucketFill(PlayerBucketFillEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onIgnite(BlockIgniteEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBurn(BlockBurnEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onSpread(BlockSpreadEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onFlow(BlockFromToEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onLeaves(LeavesDecayEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onExplode(EntityExplodeEvent e) {
      if (this.in(e.getEntity().getWorld())) {
         e.blockList().clear();
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBlockExplode(BlockExplodeEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.blockList().clear();
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onChangeBlock(EntityChangeBlockEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onHanging(HangingBreakEvent e) {
      if (this.in(e.getEntity().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onArmorStand(PlayerArmorStandManipulateEvent e) {
      if (this.in(e.getRightClicked().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onInteractEntity(PlayerInteractEntityEvent e) {
      if (this.in(e.getRightClicked().getWorld()) && !(e.getRightClicked() instanceof LivingEntity)) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onInteract(PlayerInteractEvent e) {
      if (e.getClickedBlock() != null && this.in(e.getClickedBlock().getWorld())) {
         if (e.getAction() == Action.RIGHT_CLICK_BLOCK || e.getAction() == Action.PHYSICAL) {
            e.setUseInteractedBlock(Result.DENY);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onTeleport(PlayerTeleportEvent e) {
      if (this.in(e.getFrom().getWorld()) && this.in(e.getTo().getWorld())) {
         if (e.getCause() == TeleportCause.ENDER_PEARL || e.getCause() == TeleportCause.CONSUMABLE_EFFECT) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onSpawn(CreatureSpawnEvent e) {
      if (this.in(e.getLocation().getWorld())) {
         if (e.getSpawnReason() != SpawnReason.CUSTOM) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onPortalEnter(EntityPortalEnterEvent e) {
      if (e.getEntity() instanceof Player p && this.in(p.getWorld())) {
         e.setCancelled(true);
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
            if (p.isOnline() && this.in(p.getWorld())) {
               this.leave(p);
            }
         });
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onPortal(PlayerPortalEvent e) {
      if (this.in(e.getFrom().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onPlayerDeath(PlayerDeathEvent e) {
      if (this.in(e.getEntity().getWorld())) {
         e.setKeepInventory(true);
         e.setKeepLevel(true);
         e.getDrops().clear();
         e.setDroppedExp(0);
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onRespawn(PlayerRespawnEvent e) {
      Player p = e.getPlayer();
      if (this.in(p.getWorld())) {
         e.setRespawnLocation(this.entry);
         Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
            if (p.isOnline()) {
               p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 4));
            }
         }, 2L);
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      if (this.in(p.getWorld()) && !this.returnTo.containsKey(p.getUniqueId())) {
         Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
            if (p.isOnline() && this.in(p.getWorld())) {
               p.teleport(((World)Bukkit.getWorlds().get(0)).getSpawnLocation());
            }
         }, 10L);
      }
   }

   public String status() {
      if (!this.active()) {
         return "выключена (нет карты)";
      }

      StringBuilder sb = new StringBuilder("игроков внутри " + this.playersInside());
      if (this.fighting()) {
         sb.append(", бой: ")
            .append(Fight.plain(this.fight.def.mob().name()))
            .append(" ")
            .append(this.fight.state)
            .append(" волна ")
            .append(this.fight.wave)
            .append(" якорей ")
            .append(this.fight.anchors.size())
            .append(" ХП ")
            .append(Math.round(this.fight.hp()))
            .append("/")
            .append(Math.round(this.fight.maxHp));
      } else {
         sb.append(", боя нет");
      }

      return sb.toString();
   }

   public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
      if (s instanceof Player p) {
         try {
            if (a.length > 0 && (a[0].equalsIgnoreCase("exit") || a[0].equalsIgnoreCase("leave"))) {
               if (!this.isArena(p.getWorld())) {
                  throw Msg.fail("Вы не в Мире Боссов.");
               }

               this.leave(p);
            } else {
               Msg.info(
                  p,
                  "§5Мир Боссов: §7" + this.status() + (this.isArena(p.getWorld()) ? ". Выйти: /boss exit" : ". Вход — через здание «Портал» вашего города.")
               );
            }
         } catch (Msg.Fail f) {
            Msg.err(p, f.getMessage());
         }

         return true;
      } else {
         return true;
      }
   }

   public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
      return a.length == 1 ? List.of("exit") : List.of();
   }

   public void forceEnter(Player p) {
      this.enterUnchecked(p);
   }

   public void stunNow() {
      if (!this.fighting()) {
         throw new IllegalStateException("боя нет");
      }

      for (UUID id : new ArrayList<>(this.fight.anchors)) {
         Entity en = Bukkit.getEntity(id);
         if (en != null) {
            en.remove();
         }
      }
   }

   public boolean breakOneAnchor(Player by) {
      if (this.fighting() && !this.fight.anchors.isEmpty()) {
         UUID id = this.fight.anchors.get(0);
         Entity en = Bukkit.getEntity(id);
         if (en instanceof EnderCrystal) {
            this.fight.hitAnchor(id, 1000000.0, by);
         } else if (en instanceof LivingEntity le) {
            le.setHealth(0.0);
         }

         return true;
      } else {
         return false;
      }
   }

   public String fightInfo() {
      return this.status();
   }

   public void resetTimers() {
      this.next.clear();
      this.saveState();
   }

   public void stopFight() {
      if (this.fight != null) {
         this.fightEnded(this.fight, false, "убран администратором");
      }
   }

   public List<Location> anchorList() {
      return new ArrayList<>(this.anchors);
   }

   public LivingEntity bossEntity() {
      return this.fight == null ? null : this.fight.boss;
   }

   public String stateName() {
      return this.fight == null ? "none" : this.fight.state.name();
   }

   public int anchorCount() {
      return this.fight == null ? 0 : this.fight.anchors.size();
   }

   public double multiplierNow() {
      return this.fight == null ? 1.0 : this.fight.multiplier();
   }

   public double hpScale() {
      return this.fight == null ? 1.0 : this.fight.hpScale;
   }

   public int waveNow() {
      return this.fight == null ? 0 : this.fight.wave;
   }

   public boolean isWither() {
      return this.fight != null && this.fight.boss instanceof Wither;
   }

   private static final class VoidGen extends ChunkGenerator {
   }
}
