package dev.civnext.paper.civ;

import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Торговый бафф «Отравление» (вики VimeWorld, «Торговые ресурсы»): жителей города с баффом нельзя отравить; их удар по
 * игроку накладывает Яд I на 3 с (не чаще раза в 3 с на одну цель), если у цели в городе нет того же баффа.
 */
public final class PoisonBuffListener implements Listener {
   private static final String BUFF = "poison";
   private static final int TICKS = 60;
   private static final long COOLDOWN_MS = 3000L;
   private final CivContext ctx;
   private final Map<UUID, Long> lastPoisoned = new HashMap<>();

   public PoisonBuffListener(CivContext ctx) {
      this.ctx = ctx;
   }

   private boolean has(Player p) {
      Town t = this.ctx.civ.townOf(this.ctx.civ.resident(p));
      return t != null && this.ctx.trade.buff(t, BUFF) > 0;
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHit(EntityDamageByEntityEvent e) {
      if (!(e.getEntity() instanceof Player victim)) {
         return;
      }

      Entity src = e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager();
      if (!(src instanceof Player attacker) || attacker == victim || !this.has(attacker) || this.has(victim)) {
         return;
      }

      long now = System.currentTimeMillis();
      if (this.lastPoisoned.getOrDefault(victim.getUniqueId(), 0L) + COOLDOWN_MS > now) {
         return;
      }

      this.lastPoisoned.put(victim.getUniqueId(), now);
      victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, TICKS, 0));
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onEffect(EntityPotionEffectEvent e) {
      if (e.getEntity() instanceof Player p
         && e.getNewEffect() != null
         && PotionEffectType.POISON.equals(e.getNewEffect().getType())
         && (e.getAction() == EntityPotionEffectEvent.Action.ADDED || e.getAction() == EntityPotionEffectEvent.Action.CHANGED)
         && this.has(p)) {
         e.setCancelled(true);
      }
   }
}
