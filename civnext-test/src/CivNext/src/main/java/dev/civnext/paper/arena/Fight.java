package dev.civnext.paper.arena;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.mob.BossService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarFlag;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

abstract class Fight {
   static final int STEP = 5;
   final BossArena arena;
   final CivContext ctx;
   final BossService.Def def;
   final ConfigurationSection cfg;
   final World world;
   final double shieldMult;
   final double stunMult;
   final double anchorMaxHp;
   final double attackDamage;
   final int stunSeconds;
   final int baseAnchors;
   final int maxAnchors;
   LivingEntity boss;
   BossBar bar;
   Fight.State state = Fight.State.SHIELD;
   int wave;
   boolean enraged;
   int steps;
   int stunStartStep;
   double maxHp;
   double hpScale = 1.0;
   boolean redirecting;
   boolean ended;
   private BukkitTask task;
   private int lifetimeSteps;
   private final Set<Long> ticketed = new HashSet<>();
   final List<UUID> anchors = new ArrayList<>();
   final Map<UUID, Double> anchorHp = new HashMap<>();
   final Set<UUID> minions = new HashSet<>();
   private final Map<String, Integer> cooldown = new HashMap<>();

   Fight(BossArena arena, BossService.Def def) {
      this.arena = arena;
      this.ctx = arena.ctx;
      this.def = def;
      this.cfg = def.cfg();
      this.world = arena.world();
      this.shieldMult = this.cfg.getDouble("shield-mult", 0.1);
      this.stunMult = this.cfg.getDouble("stun-mult", 10.0);
      this.stunSeconds = this.cfg.getInt("stun-seconds", 20);
      this.baseAnchors = this.cfg.getInt("anchors", 4);
      this.maxAnchors = this.cfg.getInt("max-anchors", 8);
      this.anchorMaxHp = this.cfg.getDouble("anchor-hp", 70.0);
      this.attackDamage = this.cfg.getDouble("attack-damage", 10.0);
   }

   void begin(int playersInside) {
      Location at = this.arena.bossSpawn();
      this.boss = this.ctx.bosses.spawn(this.def.id(), at);
      double per = this.cfg.getDouble("hp-per-player", 0.35);
      this.maxHp = this.def.mob().health() * (1.0 + per * Math.max(0, Math.min(8, playersInside) - 1));
      this.hpScale = Math.max(1.0, this.maxHp / 1000.0);
      AttributeInstance ai = this.boss.getAttribute(Attribute.MAX_HEALTH);
      if (ai != null) {
         ai.setBaseValue(this.maxHp / this.hpScale);
      }

      this.boss.setHealth(this.maxHp / this.hpScale);
      this.lifetimeSteps = (int)(this.def.lifetimeMs() / 60000L * 60L * 20L / 5L);
      this.bar = Bukkit.createBossBar(this.def.mob().name(), BarColor.PURPLE, BarStyle.SEGMENTED_10, new BarFlag[0]);
      this.prepare();
      this.enterShield();

      for (Player p : this.players()) {
         p.showTitle(
            Title.title(
               Ui.plain(this.def.mob().name()),
               Ui.plain("§7Разбейте якоря — и только потом бейте босса!"),
               Times.times(Duration.ofMillis(300L), Duration.ofSeconds(3L), Duration.ofMillis(600L))
            )
         );
         p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.6F, 0.8F);
      }

      this.task = Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::run, 20L, 5L);
   }

   private void run() {
      if (!this.ended) {
         try {
            if (this.boss == null || !this.boss.isValid() || this.boss.isDead()) {
               this.arena.fightEnded(this, this.boss != null && this.boss.isDead(), "босс погиб");
               return;
            }

            this.steps++;
            if (this.steps > this.lifetimeSteps) {
               this.arena.fightEnded(this, false, "время боя вышло — босс исчез вместе с наградой");
               return;
            }

            this.leash();
            this.keepChunks();
            this.anchors.removeIf(id -> {
               Entity e = Bukkit.getEntity(id);
               boolean gone = e == null || !e.isValid();
               if (gone) {
                  this.anchorHp.remove(id);
               }

               return gone;
            });
            if (!this.enraged && this.hp() <= this.maxHp / 2.0) {
               this.enraged = true;
               this.say("§c§l" + plain(this.def.mob().name()) + " в ярости! §7Умения чаще, волны якорей крепче.");
               this.onEnrage();
            }

            if (this.state == Fight.State.SHIELD) {
               if (this.anchors.isEmpty() && this.steps > 8) {
                  this.startStun();
               } else {
                  this.shieldTick();
               }
            } else if (this.steps - this.stunStartStep >= this.stunSeconds * 20 / 5) {
               this.endStun();
            } else {
               this.stunTick();
            }

            this.attacks();
            this.updateBar();
         } catch (RuntimeException ex) {
            this.ctx.plugin.getLogger().warning("Бой " + this.def.id() + ": " + ex);
         }
      }
   }

   void stop() {
      this.ended = true;
      if (this.task != null) {
         this.task.cancel();
      }

      if (this.bar != null) {
         this.bar.removeAll();
      }

      for (UUID id : new ArrayList<>(this.anchors)) {
         Entity e = Bukkit.getEntity(id);
         if (e != null) {
            e.remove();
         }
      }

      for (UUID id : new ArrayList<>(this.minions)) {
         Entity e = Bukkit.getEntity(id);
         if (e != null) {
            e.remove();
         }
      }

      this.anchors.clear();
      this.minions.clear();
      this.releaseChunks();
      this.cleanup();
   }

   void enterShield() {
      this.state = Fight.State.SHIELD;
      this.wave++;
      this.boss.setGlowing(false);
      int n = Math.min(this.maxAnchors, this.baseAnchors + (this.wave - 1) + (this.enraged ? 1 : 0));
      this.spawnAnchors(n);
      this.say(
         "§d\ud83d\udee1 Волна "
            + this.wave
            + ": §f"
            + n
            + " §dякор(ей) держат броню босса. §7Пока они целы, босс получает лишь "
            + Math.round(this.shieldMult * 100.0)
            + "% урона."
      );

      for (Player p : this.players()) {
         p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0F, 0.7F);
      }
   }

   void startStun() {
      this.state = Fight.State.STUN;
      this.stunStartStep = this.steps;
      this.boss.setGlowing(true);
      this.say("§c§l⚡ ОГЛУШЕН! §fУрон по боссу ×" + trim(this.stunMult) + " на " + this.stunSeconds + " с — бейте его сейчас!");

      for (Player p : this.players()) {
         p.showTitle(
            Title.title(
               Ui.plain("§c§l⚡ ×" + trim(this.stunMult)),
               Ui.plain("§fБосс оглушён — бейте!"),
               Times.times(Duration.ofMillis(100L), Duration.ofSeconds(2L), Duration.ofMillis(400L))
            )
         );
         p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8F, 1.2F);
      }

      this.onStunStart();
   }

   void endStun() {
      this.say("§d\ud83d\udee1 Броня босса восстанавливается…");
      this.boss.setGlowing(false);
      this.onStunEnd();
      this.enterShield();
   }

   double hp() {
      return this.boss == null ? 0.0 : this.boss.getHealth() * this.hpScale;
   }

   double multiplier() {
      return this.state == Fight.State.STUN ? this.stunMult : this.shieldMult;
   }

   abstract void hitAnchor(UUID var1, double var2, Player var4);

   void anchorDown(Location at, Player by) {
      this.world.spawnParticle(Particle.FLASH, at, 1, 0.0, 0.0, 0.0, 0.0, Color.WHITE);
      this.world.spawnParticle(Particle.EXPLOSION, at, 6, 0.6, 0.6, 0.6, 0.02);
      this.world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.0F, 1.4F);
      int left = this.anchors.size();
      if (by != null) {
         by.sendActionBar(Ui.plain("§aЯкорь разбит! §7Осталось: §f" + left));
      }

      if (left > 0) {
         this.say("§7Осталось якорей: §f" + left);
      }
   }

   void anchorDied(UUID id, Location at, Player by) {
      if (this.anchors.remove(id)) {
         this.anchorHp.remove(id);
         this.anchorDown(at, by);
      }
   }

   abstract void prepare();

   abstract void spawnAnchors(int var1);

   abstract void shieldTick();

   abstract void stunTick();

   abstract void onStunStart();

   abstract void onStunEnd();

   abstract void attacks();

   abstract void onEnrage();

   abstract void cleanup();

   abstract String shieldText();

   List<Player> players() {
      List<Player> out = new ArrayList<>();

      for (Player p : this.world.getPlayers()) {
         if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
            out.add(p);
         }
      }

      return out;
   }

   List<Player> allPlayers() {
      return this.world.getPlayers();
   }

   void say(String msg) {
      for (Player p : this.allPlayers()) {
         p.sendMessage("§6[Civ] §r" + msg);
      }
   }

   static String plain(String s) {
      return s.replaceAll("§.", "");
   }

   static String trim(double d) {
      return d == Math.floor(d) ? String.valueOf((long)d) : String.valueOf(d);
   }

   boolean ready(String key, int everySteps) {
      int last = this.cooldown.getOrDefault(key, -1000000);
      if (this.steps - last < everySteps) {
         return false;
      }

      this.cooldown.put(key, this.steps);
      return true;
   }

   void resetCooldown(String key, int inSteps) {
      this.cooldown.put(key, this.steps - inSteps);
   }

   static int seconds(double s) {
      return (int)Math.round(s * 20.0 / 5.0);
   }

   private void leash() {
      Location c = this.arena.center();
      Location l = this.boss.getLocation();
      double dx = l.getX() - c.getX();
      double dz = l.getZ() - c.getZ();
      if ((dx * dx + dz * dz > this.arena.leash() * this.arena.leash() || l.getY() > c.getY() + 110.0 || l.getY() < c.getY() - 30.0)
         && this.state == Fight.State.SHIELD) {
         this.boss.teleport(this.arena.bossSpawn());
      }
   }

   private void keepChunks() {
      Location l = this.boss.getLocation();
      int cx = l.getBlockX() >> 4;
      int cz = l.getBlockZ() >> 4;
      Set<Long> want = new HashSet<>();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            want.add((long)(cx + dx) << 32 | cz + dz & 4294967295L);
         }
      }

      for (Long k : new ArrayList<>(this.ticketed)) {
         if (!want.contains(k)) {
            this.world.removePluginChunkTicket((int)(k >> 32), (int)k.longValue(), this.ctx.plugin);
            this.ticketed.remove(k);
         }
      }

      for (Long k : want) {
         if (this.ticketed.add(k)) {
            this.world.addPluginChunkTicket((int)(k >> 32), (int)k.longValue(), this.ctx.plugin);
         }
      }
   }

   private void releaseChunks() {
      for (Long k : this.ticketed) {
         this.world.removePluginChunkTicket((int)(k >> 32), (int)k.longValue(), this.ctx.plugin);
      }

      this.ticketed.clear();
   }

   private void updateBar() {
      double hp = Math.max(0.0, this.hp());
      this.bar.setProgress(Math.max(0.0, Math.min(1.0, hp / this.maxHp)));
      int left = Math.max(0, (this.lifetimeSteps - this.steps) * 5 / 20);
      if (this.state == Fight.State.STUN) {
         int s = Math.max(0, this.stunSeconds - (this.steps - this.stunStartStep) * 5 / 20);
         this.bar.setColor(BarColor.RED);
         this.bar
            .setTitle(
               this.def.mob().name() + " §c§l⚡ ОГЛУШЁН ×" + trim(this.stunMult) + " §7— " + s + " с §8| §f" + Math.round(hp) + "§7/" + Math.round(this.maxHp)
            );
      } else {
         this.bar.setColor(this.enraged ? BarColor.PINK : BarColor.PURPLE);
         this.bar
            .setTitle(
               this.def.mob().name()
                  + " §d\ud83d\udee1 "
                  + this.shieldText()
                  + " §8| §f"
                  + Math.round(hp)
                  + "§7/"
                  + Math.round(this.maxHp)
                  + " §8| §7"
                  + left / 60
                  + ":"
                  + String.format("%02d", left % 60)
            );
      }

      for (Player p : this.allPlayers()) {
         this.bar.addPlayer(p);
      }

      for (Player p : new ArrayList<>(this.bar.getPlayers())) {
         if (p.getWorld() != this.world) {
            this.bar.removePlayer(p);
         }
      }
   }

   void telegraph(final Location c, final double r, final int ticks, final Particle particle, final Runnable boom) {
      (new BukkitRunnable() {
         int t;

         public void run() {
            if (Fight.this.ended) {
               this.cancel();
            } else {
               this.t++;
               double rr = r * (0.35 + 0.65 * this.t / ticks);

               for (int i = 0; i < 20; i++) {
                  double a = i * Math.PI / 10.0;
                  Fight.this.world.spawnParticle(particle, c.getX() + Math.cos(a) * rr, c.getY() + 0.15, c.getZ() + Math.sin(a) * rr, 1, 0.0, 0.0, 0.0, 0.0);
               }

               if (this.t % 4 == 0) {
                  Fight.this.world.playSound(c, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6F, 0.5F + 1.2F * this.t / ticks);
               }

               if (this.t >= ticks) {
                  boom.run();
                  this.cancel();
               }
            }
         }
      }).runTaskTimer(this.ctx.plugin, 0L, 2L);
   }

   void blast(Location c, double r, double damage, Runnable extra) {
      this.world.spawnParticle(Particle.EXPLOSION_EMITTER, c, 1);
      this.world.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.2F, 0.8F);

      for (Player p : this.players()) {
         if (p.getLocation().distanceSquared(c) <= r * r) {
            this.hurt(p, damage);
            if (extra != null) {
               extra.run();
            }
         }
      }
   }

   void hurt(Player p, double damage) {
      if (this.boss != null && this.boss.isValid()) {
         p.damage(damage, this.boss);
      }
   }

   Location groundBelow(Location l) {
      Location g = l.clone();

      for (int i = 0; i < 90 && g.getY() > this.world.getMinHeight(); i++) {
         if (g.getBlock().getType().isSolid()) {
            return g.add(0.0, 1.0, 0.0);
         }

         g.subtract(0.0, 1.0, 0.0);
      }

      return this.arena.center();
   }

   Player randomPlayer() {
      List<Player> ps = this.players();
      return ps.isEmpty() ? null : ps.get(ThreadLocalRandom.current().nextInt(ps.size()));
   }

   List<Player> randomPlayers(int n) {
      List<Player> ps = this.players();
      Collections.shuffle(ps);
      return ps.subList(0, Math.min(n, ps.size()));
   }

   enum State {
      SHIELD,
      STUN;
   }
}
