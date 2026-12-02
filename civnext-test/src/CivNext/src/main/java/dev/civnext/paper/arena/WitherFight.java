package dev.civnext.paper.arena;

import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.mob.BossService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

final class WitherFight extends Fight {
   private Wither wither;
   private BukkitRunnable descent;

   WitherFight(BossArena arena, BossService.Def def) {
      super(arena, def);
   }

   @Override
   void prepare() {
      this.wither = (Wither)this.boss;
      this.wither.setInvulnerableTicks(0);
      if (this.wither.getBossBar() != null) {
         this.wither.getBossBar().setVisible(false);
      }
   }

   @Override
   void spawnAnchors(int n) {
      List<Location> spots = new ArrayList<>(this.arena.anchors());
      Collections.shuffle(spots);
      double hp = this.anchorMaxHp * (1.0 + 0.15 * (this.wave - 1));

      for (int i = 0; i < Math.min(n, spots.size()); i++) {
         Location l = spots.get(i).clone().add(0.0, 0.2, 0.0);
         WitherSkeleton g = (WitherSkeleton)this.world.spawn(l, WitherSkeleton.class, e -> {
            e.customName(Ui.plain("§8Страж души"));
            e.setCustomNameVisible(true);
            e.setGlowing(true);
            e.setPersistent(false);
            e.setRemoveWhenFarAway(false);
            e.setCanPickupItems(false);
            AttributeInstance mh = e.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) {
               mh.setBaseValue(hp);
            }

            e.setHealth(hp);
            AttributeInstance ad = e.getAttribute(Attribute.ATTACK_DAMAGE);
            if (ad != null) {
               ad.setBaseValue(this.attackDamage * 0.6);
            }

            AttributeInstance fr = e.getAttribute(Attribute.FOLLOW_RANGE);
            if (fr != null) {
               fr.setBaseValue(60.0);
            }

            AttributeInstance kb = e.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (kb != null) {
               kb.setBaseValue(0.6);
            }

            Player t = this.randomPlayer();
            if (t != null) {
               e.setTarget(t);
            }
         });
         this.anchors.add(g.getUniqueId());
         this.world.spawnParticle(Particle.SOUL, l, 25, 0.5, 1.0, 0.5, 0.05);
         this.world.playSound(l, Sound.ENTITY_WITHER_SKELETON_AMBIENT, 1.0F, 0.6F);
      }
   }

   @Override
   void hitAnchor(UUID id, double damage, Player by) {
   }

   @Override
   void shieldTick() {
      if (this.steps % 4 == 0) {
         this.world.spawnParticle(Particle.SOUL, this.boss.getLocation().add(0.0, 1.5, 0.0), 12, 1.2, 1.2, 1.2, 0.02);
      }

      for (UUID id : this.anchors) {
         if (Bukkit.getEntity(id) instanceof Mob m && m.getTarget() == null) {
            Player t = this.randomPlayer();
            if (t != null) {
               m.setTarget(t);
            }
         }
      }
   }

   @Override
   void onStunStart() {
      this.wither.setAI(false);
      this.wither.setGravity(false);
      this.world.playSound(this.boss.getLocation(), Sound.ENTITY_WITHER_BREAK_BLOCK, 3.0F, 0.6F);
      this.descent = new BukkitRunnable() {
         public void run() {
            if (!WitherFight.this.ended && WitherFight.this.boss.isValid() && WitherFight.this.state == Fight.State.STUN) {
               Location cur = WitherFight.this.boss.getLocation();
               Location pad = WitherFight.this.arena.podium();
               double dx = pad.getX() - cur.getX();
               double dz = pad.getZ() - cur.getZ();
               double dist = Math.hypot(dx, dz);
               double step = Math.min(0.9, dist);
               double nx = dist < 0.05 ? cur.getX() : cur.getX() + dx / dist * step;
               double nz = dist < 0.05 ? cur.getZ() : cur.getZ() + dz / dist * step;
               double target = pad.getY() + 0.2;
               double ny = cur.getY() > target ? Math.max(target, cur.getY() - 0.5) : target;
               if (dist < 0.1 && cur.getY() <= target + 0.1) {
                  WitherFight.this.world.spawnParticle(Particle.EXPLOSION_EMITTER, cur, 2, 1.5, 0.2, 1.5, 0.0);
                  WitherFight.this.world.playSound(cur, Sound.ENTITY_GENERIC_EXPLODE, 2.0F, 0.7F);
                  this.cancel();
               } else {
                  Location to = new Location(cur.getWorld(), nx, ny, nz, cur.getYaw(), cur.getPitch());
                  WitherFight.this.boss.teleport(to);
               }
            } else {
               this.cancel();
            }
         }
      };
      this.descent.runTaskTimer(this.ctx.plugin, 0L, 1L);
   }

   @Override
   void stunTick() {
      if (this.steps % 4 == 0) {
         this.world.spawnParticle(Particle.CRIT, this.boss.getLocation().add(0.0, 1.5, 0.0), 20, 1.5, 1.5, 1.5, 0.3);
      }
   }

   @Override
   void onStunEnd() {
      if (this.descent != null) {
         this.descent.cancel();
      }

      this.wither.setAI(true);
      this.wither.setGravity(false);
      this.boss.teleport(this.boss.getLocation().add(0.0, 6.0, 0.0));
      this.world.playSound(this.boss.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 3.0F, 0.6F);
   }

   @Override
   void onEnrage() {
      this.world.playSound(this.boss.getLocation(), Sound.ENTITY_WITHER_SPAWN, 3.0F, 0.6F);
   }

   @Override
   void attacks() {
      if (!this.players().isEmpty()) {
         if (this.state == Fight.State.SHIELD) {
            if (this.ready("wave", seconds(this.enraged ? 11.0 : 16.0))) {
               this.witheringWave();
            }

            if (this.ready("souls", seconds(this.enraged ? 14.0 : 22.0))) {
               this.soulColumns();
            }

            if (this.enraged && this.ready("dash", seconds(24.0))) {
               this.dash();
            }
         } else if (this.ready("stunwave", seconds(9.0))) {
            this.witheringWave();
         }
      }
   }

   private void witheringWave() {
      this.say("§8☠ Иссушающая волна! §7Прыгайте, когда кольцо дойдёт до вас.");
      final Location c = this.groundBelow(this.boss.getLocation());
      final Set<UUID> hit = new HashSet<>();
      (new BukkitRunnable() {
            int t;

            public void run() {
               this.t++;
               if (!WitherFight.this.ended && this.t <= 40) {
                  double r = 2.0 + this.t * 0.45;

                  for (int i = 0; i < 48; i++) {
                     double a = i * Math.PI / 24.0;
                     WitherFight.this.world
                        .spawnParticle(Particle.SOUL_FIRE_FLAME, c.getX() + Math.cos(a) * r, c.getY() + 0.2, c.getZ() + Math.sin(a) * r, 1, 0.0, 0.05, 0.0, 0.0);
                  }

                  if (this.t % 5 == 0) {
                     WitherFight.this.world.playSound(c, Sound.ENTITY_WITHER_SHOOT, 0.6F, 0.6F);
                  }

                  for (Player p : WitherFight.this.players()) {
                     if (!hit.contains(p.getUniqueId())) {
                        double d = Math.hypot(p.getLocation().getX() - c.getX(), p.getLocation().getZ() - c.getZ());
                        if (Math.abs(d - r) < 1.4 && p.getLocation().getY() - c.getY() < 1.2) {
                           hit.add(p.getUniqueId());
                           WitherFight.this.hurt(p, WitherFight.this.attackDamage * 0.8);
                           p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 80, 1));
                           Vector away = p.getLocation().toVector().subtract(c.toVector()).setY(0);
                           if (away.lengthSquared() > 0.01) {
                              p.setVelocity(away.normalize().multiply(0.9).setY(0.35));
                           }
                        }
                     }
                  }
               } else {
                  this.cancel();
               }
            }
         })
         .runTaskTimer(this.ctx.plugin, 0L, 1L);
   }

   private void soulColumns() {
      this.say("§8☠ Души-столбы! §7Выходите из тёмных кругов.");

      for (Player t : this.randomPlayers(Math.max(2, Math.min(6, this.players().size() + 1)))) {
         Location at = this.groundBelow(
            t.getLocation().add(ThreadLocalRandom.current().nextDouble(-2.0, 2.0), 2.0, ThreadLocalRandom.current().nextDouble(-2.0, 2.0))
         );
         this.telegraph(at, 3.0, 30, Particle.SOUL_FIRE_FLAME, () -> {
            for (int y = 0; y < 12; y++) {
               this.world.spawnParticle(Particle.SOUL_FIRE_FLAME, at.clone().add(0.0, y * 0.5, 0.0), 20, 0.8, 0.1, 0.8, 0.02);
            }

            this.blast(at, 3.0, this.attackDamage, () -> {});

            for (Player p : this.players()) {
               if (p.getLocation().distanceSquared(at) <= 9.0) {
                  p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
               }
            }
         });
      }
   }

   private void dash() {
      Player t = this.randomPlayer();
      if (t != null) {
         this.world.playSound(this.boss.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 2.0F, 0.5F);
         Location to = t.getLocation().add(t.getLocation().getDirection().setY(0).normalize().multiply(-3)).add(0.0, 2.0, 0.0);
         Location from = this.boss.getLocation();
         this.world.spawnParticle(Particle.PORTAL, from, 60, 1.5, 1.5, 1.5, 0.5);
         this.boss.teleport(to);
         this.world.spawnParticle(Particle.PORTAL, to, 60, 1.5, 1.5, 1.5, 0.5);

         for (Player p : this.players()) {
            if (!(p.getLocation().distanceSquared(to) > 36.0)) {
               Vector away = p.getLocation().toVector().subtract(to.toVector()).setY(0);
               if (away.lengthSquared() < 0.01) {
                  away = new Vector(1, 0, 0);
               }

               p.setVelocity(away.normalize().multiply(1.2).setY(0.5));
               this.hurt(p, this.attackDamage * 0.7);
            }
         }
      }
   }

   @Override
   void cleanup() {
      if (this.descent != null) {
         this.descent.cancel();
      }
   }

   @Override
   String shieldText() {
      return "Стражей: " + this.anchors.size() + " · волна " + this.wave + " · урон " + Math.round(this.shieldMult * 100.0) + "%";
   }

   boolean isPowered() {
      return this.wither != null && this.hp() <= this.maxHp / 2.0;
   }

   Entity bossEntity() {
      return this.wither;
   }
}
