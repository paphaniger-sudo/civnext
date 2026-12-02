package dev.civnext.paper.gui;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

public final class MenuListener implements Listener {
   @EventHandler(priority = EventPriority.LOWEST)
   public void onClick(InventoryClickEvent e) {
      if (e.getView().getTopInventory().getHolder(false) instanceof Menu menu) {
         e.setCancelled(true);
         if (e.getClickedInventory() == e.getView().getTopInventory()) {
            menu.click(e);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onDrag(InventoryDragEvent e) {
      if (e.getView().getTopInventory().getHolder(false) instanceof Menu) {
         e.setCancelled(true);
      }
   }
}
