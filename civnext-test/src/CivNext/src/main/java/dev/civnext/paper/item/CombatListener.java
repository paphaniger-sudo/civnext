package dev.civnext.paper.item;

import dev.civnext.core.item.ItemDef;
import java.util.function.Supplier;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class CombatListener implements Listener {
   private static final double ARROW_MAX_VEL_SQ = 6.0;
   private final JavaPlugin plugin;
   private final Supplier<ItemRegistry> items;
   private final TechGate techs;
   private final NamespacedKey keyBow;
   private final NamespacedKey keyMult;
   private final NamespacedKey keyEnh;

   public CombatListener(JavaPlugin plugin, Supplier<ItemRegistry> items, TechGate techs) {
      this.plugin = plugin;
      this.items = items;
      this.techs = techs;
      this.keyBow = new NamespacedKey(plugin, "bow");
      this.keyMult = new NamespacedKey(plugin, "bow_mult");
      this.keyEnh = new NamespacedKey(plugin, "enh");
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onShoot(EntityShootBowEvent e) {
      if (e.getEntity() instanceof Player p && e.getProjectile() instanceof AbstractArrow arrow) {
         ItemDef d = this.items.get().defOf(e.getBow());
         if (d != null && d.has("ranged-attack")) {
            if (this.plugin.getConfig().getBoolean("combat.bows-forbidden-in-metal-armor", true) && this.wearsMetal(p)) {
               e.setCancelled(true);
               p.sendMessage("§6[CivNext] §cВ металлической броне стрелять из лука нельзя.");
            } else {
               PersistentDataContainer pdc = arrow.getPersistentDataContainer();
               pdc.set(this.keyBow, PersistentDataType.STRING, d.id());
               pdc.set(this.keyMult, PersistentDataType.DOUBLE, this.techs.multiplier(p, d));
               pdc.set(this.keyEnh, PersistentDataType.DOUBLE, this.enh(e.getBow()));
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onDamage(EntityDamageByEntityEvent e) {
      if (e.getCause() != DamageCause.ENTITY_SWEEP_ATTACK) {
         ItemRegistry reg = this.items.get();
         if (e.getDamager() instanceof Player attacker && e.getCause() == DamageCause.ENTITY_ATTACK) {
            ItemStack hand = attacker.getInventory().getItemInMainHand();
            ItemDef d = reg.defOf(hand);
            if (d != null && d.has("attack")) {
               double dmg = d.num("attack", 0.5) * this.techs.multiplier(attacker, d) + this.enh(hand);
               if (e.isCritical() && this.plugin.getConfig().getBoolean("combat.keep-critical-hits", true)) {
                  dmg *= 1.5;
               }

               e.setDamage(Math.max(0.5, dmg));
            } else {
               double bare = this.plugin.getConfig().getDouble("combat.non-custom-melee-damage", 0.5);
               if (bare >= 0.0) {
                  e.setDamage(bare);
               }
            }
         } else if (e.getDamager() instanceof AbstractArrow arrow) {
            PersistentDataContainer pdc = arrow.getPersistentDataContainer();
            ItemDef d = reg.catalog().get((String)pdc.get(this.keyBow, PersistentDataType.STRING));
            if (d != null) {
               Vector v = arrow.getVelocity();
               double base = d.num("ranged-attack", 0.0);
               double dmg = Math.min(base, base * v.lengthSquared() / 6.0);
               dmg *= pdc.getOrDefault(this.keyMult, PersistentDataType.DOUBLE, 1.0);
               dmg += pdc.getOrDefault(this.keyEnh, PersistentDataType.DOUBLE, 0.0);
               e.setDamage(Math.max(0.5, dmg));
            }
         }

         if (e.getEntity() instanceof Player victim && !dev.civnext.paper.mob.MobService.pureHit(e)) {
            double dmg = e.getDamage();
            boolean any = false;

            for (ItemStack armor : victim.getInventory().getArmorContents()) {
               ItemDef d = reg.defOf(armor);
               if (d != null && d.has("defense")) {
                  // заточка брони даёт здоровье (ArmorHealthService), а не срезает урон
                  dmg -= d.num("defense", 0.0) * this.techs.multiplier(victim, d);
                  any = true;
               }
            }

            if (any) {
               e.setDamage(Math.max(0.5, dmg));
            }
         }
      }
   }

   private double enh(ItemStack st) {
      return st != null && st.hasItemMeta()
         ? (Double)st.getItemMeta().getPersistentDataContainer().getOrDefault(this.keyEnh, PersistentDataType.DOUBLE, 0.0)
         : 0.0;
   }

   private boolean wearsMetal(Player p) {
      for (ItemStack st : p.getInventory().getArmorContents()) {
         if (st != null && !st.getType().isAir()) {
            ItemDef d = this.items.get().defOf(st);
            if (d != null ? "heavy".equals(d.armorClass()) : !st.getType().name().startsWith("LEATHER_")) {
               return true;
            }
         }
      }

      return false;
   }
}
