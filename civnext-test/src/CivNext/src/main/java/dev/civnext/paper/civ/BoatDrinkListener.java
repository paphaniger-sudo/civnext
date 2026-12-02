package dev.civnext.paper.civ;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;

/**
 * Зелья на ходу: игрок в лодке выпивает зелье мгновенно по правому клику — без зажатия кнопки и остановки лодки.
 */
public final class BoatDrinkListener implements Listener {
   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onUse(PlayerInteractEvent e) {
      if ((e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) || e.getHand() == null || e.useItemInHand() == Event.Result.DENY) {
         return;
      }

      Player p = e.getPlayer();
      ItemStack item = e.getItem();
      if (!(p.getVehicle() instanceof Boat) || item == null || item.getType() != Material.POTION || !(item.getItemMeta() instanceof PotionMeta pm)) {
         return;
      }

      List<PotionEffect> effects = new ArrayList<>();
      if (pm.getBasePotionType() != null) {
         effects.addAll(pm.getBasePotionType().getPotionEffects());
      }

      effects.addAll(pm.getCustomEffects());
      if (effects.isEmpty()) {
         return;
      }

      e.setCancelled(true);
      ItemStack one = item.clone();
      one.setAmount(1);
      PlayerItemConsumeEvent ce = new PlayerItemConsumeEvent(p, one, e.getHand());
      if (!ce.callEvent()) {
         return;
      }

      for (PotionEffect ef : effects) {
         p.addPotionEffect(ef);
      }

      p.swingHand(e.getHand());
      p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0F, 1.0F);
      ItemStack bottle = new ItemStack(Material.GLASS_BOTTLE);
      if (item.getAmount() > 1) {
         item.setAmount(item.getAmount() - 1);
         p.getInventory().addItem(bottle).values().forEach(r -> p.getWorld().dropItem(p.getLocation(), r));
      } else {
         p.getInventory().setItem(e.getHand(), bottle);
      }
   }
}
