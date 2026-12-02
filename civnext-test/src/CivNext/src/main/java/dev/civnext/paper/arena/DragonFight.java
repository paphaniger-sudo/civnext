package dev.civnext.paper.arena;

import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.mob.BossService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Player;
import org.bukkit.entity.EnderDragon.Phase;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

final class DragonFight extends Fight {
   private EnderDragon dragon;
   private int takeoffStep = -1;
   private boolean landed;

   DragonFight(BossArena arena, BossService.Def def) {
      super(arena, def);
   }

   @Override
   void prepare() {
      this.dragon = (EnderDragon)this.boss;
      this.dragon.setPodium(this.arena.podium());
      this.dragon.setPhase(Phase.CIRCLING);
   }

   @Override
   void spawnAnchors(int n) {
      List<Location> spots = new ArrayList<>(this.arena.anchors());
      Collections.shuffle(spots);

      for (int i = 0; i < Math.min(n, spots.size()); i++) {
         Location l = spots.get(i).clone().add(0.0, 0.6, 0.0);
         EnderCrystal c = (EnderCrystal)this.world.spawn(l, EnderCrystal.class, e -> {
            e.setShowingBottom(false);
            e.setGlowing(true);
            e.setPersistent(false);
            e.customName(Ui.plain("§dКристалл брони"));
            e.setCustomNameVisible(true);
            e.setBeamTarget(this.boss.getLocation());
         });
         this.anchors.add(c.getUniqueId());
         double hp = this.anchorMaxHp * (1.0 + 0.15 * (this.wave - 1));
         this.anchorHp.put(c.getUniqueId(), hp);
         this.world.spawnParticle(Particle.END_ROD, l, 30, 0.5, 1.0, 0.5, 0.05);
      }

      int mins = Math.min(6, 1 + this.wave);

      for (int i = 0; i < mins && !this.players().isEmpty(); i++) {
         Player t = this.randomPlayer();
         Location l = t.getLocation().add(ThreadLocalRandom.current().nextDouble(-8.0, 8.0), 0.0, ThreadLocalRandom.current().nextDouble(-8.0, 8.0));
         l = this.groundBelow(l.add(0.0, 6.0, 0.0));
         Enderman en = (Enderman)this.world.spawn(l, Enderman.class, e -> {
            e.customName(Ui.plain("§5Приспешник дракона"));
            AttributeInstance mh = e.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) {
               mh.setBaseValue(40.0);
            }

            e.setHealth(40.0);
            AttributeInstance ad = e.getAttribute(Attribute.ATTACK_DAMAGE);
            if (ad != null) {
               ad.setBaseValue(5.0);
            }

            e.setTarget(t);
            e.setPersistent(false);
         });
         this.minions.add(en.getUniqueId());
      }
   }

   @Override
   void hitAnchor(UUID id, double damage, Player by) {
      Double hp = this.anchorHp.get(id);
      if (hp != null && Bukkit.getEntity(id) instanceof EnderCrystal c) {
         hp = hp - Math.max(1.0, damage);
         this.world.spawnParticle(Particle.CRIT, c.getLocation(), 12, 0.4, 0.6, 0.4, 0.2);
         this.world.playSound(c.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.0F, 1.3F);
         if (hp <= 0.0) {
            this.anchors.remove(id);
            this.anchorHp.remove(id);
            Location at = c.getLocation();
            c.remove();
            this.anchorDown(at, by);
         } else {
            this.anchorHp.put(id, hp);
            double max = this.anchorMaxHp * (1.0 + 0.15 * (this.wave - 1));
            c.customName(Ui.plain("§dКристалл брони §f" + Math.round(hp) + "§7/" + Math.round(max)));
         }
      }
   }

   @Override
   void shieldTick() {
      Location bl = this.boss.getLocation();

      for (UUID id : this.anchors) {
         if (Bukkit.getEntity(id) instanceof EnderCrystal c) {
            c.setBeamTarget(bl);
         }
      }

      if (this.steps % 4 == 0) {
         this.world.spawnParticle(Particle.ENCHANT, bl, 25, 4.0, 1.5, 4.0, 0.5);
      }

      Phase ph = this.dragon.getPhase();
      boolean takingOff = this.takeoffStep >= 0 && this.steps < this.takeoffStep + seconds(4.0);

      boolean perching = switch (ph) {
         case FLY_TO_PORTAL, LAND_ON_PORTAL, LEAVE_PORTAL, SEARCH_FOR_BREATH_ATTACK_TARGET, ROAR_BEFORE_ATTACK, BREATH_ATTACK -> true;
         default -> false;
      };
      if (perching && !takingOff) {
         this.dragon.setPhase(Phase.CIRCLING);
      }

      if (this.ready("charge", seconds(this.enraged ? 9.0 : 14.0)) && !this.players().isEmpty()) {
         this.dragon.setPhase(Phase.CHARGE_PLAYER);
      } else if (this.ready("strafe", seconds(this.enraged ? 6.0 : 10.0))) {
         this.dragon.setPhase(Phase.STRAFING);
      }
   }

   @Override
   void onStunStart() {
      this.landed = false;
      this.dragon.setPhase(Phase.FLY_TO_PORTAL);
      this.world.playSound(this.boss.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 4.0F, 0.7F);

      for (UUID id : this.anchors) {
         if (Bukkit.getEntity(id) instanceof EnderCrystal c) {
            c.setBeamTarget(null);
         }
      }
   }

   @Override
   void stunTick() {
      Location pod = this.arena.podium();
      double d2 = this.boss.getLocation().distanceSquared(pod);
      int since = this.steps - this.stunStartStep;
      if (!this.landed && (d2 < 100.0 || since > seconds(8.0))) {
         this.landed = true;
         this.stunStartStep = Math.max(this.stunStartStep, this.steps - seconds(3.0));
         if (d2 > 400.0) {
            this.boss.teleport(pod.clone().add(0.0, 3.0, 0.0));
         }

         this.dragon.setPhase(Phase.LAND_ON_PORTAL);
         this.world.spawnParticle(Particle.EXPLOSION_EMITTER, this.boss.getLocation(), 2, 3.0, 0.5, 3.0, 0.0);
         this.world.playSound(this.boss.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 3.0F, 0.6F);
      }

      if (this.landed) {
         Phase ph = this.dragon.getPhase();
         if (ph == Phase.CIRCLING || ph == Phase.STRAFING || ph == Phase.LEAVE_PORTAL || ph == Phase.CHARGE_PLAYER) {
            this.dragon.setPhase(Phase.LAND_ON_PORTAL);
         }
      }

      if (this.steps % 4 == 0) {
         this.world.spawnParticle(Particle.CRIT, this.boss.getLocation(), 20, 3.0, 1.5, 3.0, 0.3);
      }
   }

   @Override
   void onStunEnd() {
      this.takeoffStep = this.steps;
      this.dragon.setPhase(Phase.LEAVE_PORTAL);
      this.world.playSound(this.boss.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 4.0F, 0.8F);
   }

   @Override
   void onEnrage() {
      this.world.playSound(this.boss.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 4.0F, 0.5F);
   }

   @Override
   void attacks() {
      if (!this.players().isEmpty()) {
         if (this.state == Fight.State.SHIELD) {
            if (this.ready("rain", seconds(this.enraged ? 12.0 : 20.0))) {
               this.fireRain();
            }

            this.wingBlast();
         } else if (this.ready("stunspit", seconds(6.0))) {
            for (Player p : this.players()) {
               if (p.getLocation().distanceSquared(this.boss.getLocation()) < 144.0) {
                  Location at = p.getLocation();
                  this.telegraph(at, 2.5, 14, Particle.FLAME, () -> this.blast(at, 2.5, this.attackDamage * 0.7, () -> {}));
               }
            }
         }

         if (this.takeoffStep >= 0 && this.steps == this.takeoffStep + seconds(4.0)) {
            this.dragon.setPhase(Phase.CIRCLING);
         }
      }
   }

   private void fireRain() {
      this.say("§6\ud83d\udd25 Огненный дождь! §7Уходите с горящих кругов.");

      for (Player t : this.randomPlayers(Math.max(2, Math.min(6, this.players().size() + 1)))) {
         for (int k = 0; k < (this.enraged ? 2 : 1); k++) {
            Location at = this.groundBelow(
               t.getLocation().add(ThreadLocalRandom.current().nextDouble(-4.0, 4.0) * k, 3.0, ThreadLocalRandom.current().nextDouble(-4.0, 4.0) * k)
            );
            this.telegraph(at, 3.2, 30, Particle.FLAME, () -> {
               this.world.spawnParticle(Particle.LAVA, at, 30, 1.5, 0.5, 1.5, 0.0);
               this.blast(at, 3.2, this.attackDamage, () -> {});

               for (Player p : this.players()) {
                  if (p.getLocation().distanceSquared(at) <= 10.240000000000002) {
                     p.setFireTicks(80);
                  }
               }
            });
         }
      }
   }

   private void wingBlast() {
      Location bl = this.boss.getLocation();

      for (Player p : this.players()) {
         if (!(p.getLocation().distanceSquared(bl) > 169.0) && this.ready("wing:" + p.getUniqueId(), seconds(5.0))) {
            Vector away = p.getLocation().toVector().subtract(bl.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) {
               away = new Vector(1, 0, 0);
            }

            p.setVelocity(away.normalize().multiply(1.4).setY(0.55));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
            this.hurt(p, this.attackDamage * 0.6);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1.5F, 0.9F);
         }
      }
   }

   @Override
   void cleanup() {
   }

   @Override
   String shieldText() {
      return "Кристаллов: " + this.anchors.size() + " · волна " + this.wave + " · урон " + Math.round(this.shieldMult * 100.0) + "%";
   }
}
