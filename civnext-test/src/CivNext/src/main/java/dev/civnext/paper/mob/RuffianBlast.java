package dev.civnext.paper.mob;

import dev.civnext.paper.CivContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Атака Ruffian (mobs.yml: blast): вместо зелий ведьма бьёт направленным взрывом. Цель выбирается по её прицелу:
 * короткая подготовка (линия из частиц показывает направление — можно уйти в сторону), затем взрыв вдоль луча
 * без разрушения блоков; каждый игрок на луче получает фиксированный урон моба (damage в mobs.yml, как и обычный
 * удар моба — броня игрока считается, у pure-damage — нет). Настройки: mobs.blast-range / blast-interval-ticks / blast-windup-ticks.
 */
final class RuffianBlast {
   private static final double BEAM_RADIUS = 1.6;
   /** Сколько взрывов было с запуска (для /cvdev mob count и тестов). */
   static final java.util.concurrent.atomic.AtomicInteger BLASTS = new java.util.concurrent.atomic.AtomicInteger();
   private final CivContext ctx;
   private final MobService mobs;
   /** Время (в тиках сервера), раньше которого моб снова не бьёт. */
   private final Map<UUID, Long> ready = new HashMap<>();
   private long clock;

   RuffianBlast(CivContext ctx, MobService mobs) {
      this.ctx = ctx;
      this.mobs = mobs;
   }

   void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 40L, 10L);
   }

   private void tick() {
      this.clock += 10L;
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      double range = cfg.getDouble("mobs.blast-range", 14.0);
      long interval = Math.max(20L, cfg.getLong("mobs.blast-interval-ticks", 60L));
      long windup = Math.max(5L, cfg.getLong("mobs.blast-windup-ticks", 15L));
      for (UUID id : this.mobs.trackedIds()) {
         Entity e = Bukkit.getEntity(id);
         if (!(e instanceof Mob m) || !m.isValid() || m.isDead() || !this.mobs.blasts(m)) {
            this.ready.remove(id);
            continue;
         }

         if (this.ready.getOrDefault(id, 0L) > this.clock) {
            continue;
         }

         LivingEntity t = m.getTarget();
         if (!(t instanceof Player p) || p.isDead() || !p.isOnline() || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            continue;
         }

         if (!p.getWorld().equals(m.getWorld()) || p.getLocation().distance(m.getLocation()) > range || !m.hasLineOfSight(p)) {
            continue;
         }

         this.ready.put(id, this.clock + interval);
         this.windup(m, p, range, windup);
      }
   }

   private void windup(Mob m, Player target, double range, long windup) {
      Location from = m.getEyeLocation();
      Vector dir = target.getEyeLocation().subtract(0.0, 0.4, 0.0).toVector().subtract(from.toVector());
      double aimed = dir.length();
      if (aimed < 0.5) {
         return;
      }

      dir.normalize();
      double length = Math.min(range, aimed + 2.0);
      m.getWorld().playSound(from, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 1.2F, 1.4F);
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, new java.util.function.Consumer<org.bukkit.scheduler.BukkitTask>() {
         long left = windup;

         @Override
         public void accept(org.bukkit.scheduler.BukkitTask task) {
            if (!m.isValid() || m.isDead()) {
               task.cancel();
               return;
            }

            this.left -= 3L;
            Location origin = m.getEyeLocation();
            if (this.left > 0) {
               line(origin, dir, length, Particle.CRIT, 3.0);
            } else {
               task.cancel();
               blast(m, origin, dir, length);
            }
         }
      }, 3L, 3L);
   }

   private static void line(Location from, Vector dir, double length, Particle p, double step) {
      for (double d = 1.0; d <= length; d += step / 3.0) {
         Location at = from.clone().add(dir.clone().multiply(d));
         from.getWorld().spawnParticle(p, at, 1, 0.0, 0.0, 0.0, 0.0);
      }
   }

   private void blast(Mob m, Location origin, Vector dir, double length) {
      BLASTS.incrementAndGet();
      MobService.MobDef def = this.mobs.def(this.mobs.idOf(m));
      double damage = def == null || def.damage() <= 0.0 ? 10.0 : def.damage();
      for (double d = 1.0; d <= length; d += 1.5) {
         origin.getWorld().spawnParticle(Particle.EXPLOSION, origin.clone().add(dir.clone().multiply(d)), 1, 0.2, 0.2, 0.2, 0.0);
      }

      origin.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, origin.clone().add(dir.clone().multiply(length)), 1);
      origin.getWorld().playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.4F, 1.1F);
      for (Player p : origin.getWorld().getPlayers()) {
         if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.isDead()) {
            continue;
         }

         // расстояние от центра игрока до луча (отрезок origin → origin + dir × length)
         Vector rel = p.getLocation().add(0.0, 0.9, 0.0).toVector().subtract(origin.toVector());
         double along = rel.dot(dir);
         if (along < 0.0 || along > length) {
            continue;
         }

         if (rel.clone().subtract(dir.clone().multiply(along)).length() <= BEAM_RADIUS) {
            p.damage(damage, m);
            p.setVelocity(p.getVelocity().add(dir.clone().multiply(0.6)).add(new Vector(0.0, 0.25, 0.0)));
         }
      }
   }
}
