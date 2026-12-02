package dev.civnext.paper.item;

import dev.civnext.core.item.ItemCatalog;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.item.Slot;
import java.util.function.Supplier;
import org.bukkit.Keyed;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

public final class CraftListener implements Listener {
   private static final String P = "§6[CivNext] §r";
   private final Supplier<ItemRegistry> items;
   private final TechGate techs;

   public CraftListener(Supplier<ItemRegistry> items, TechGate techs) {
      this.items = items;
      this.techs = techs;
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onPrepare(PrepareItemCraftEvent e) {
      ItemRegistry reg = this.items.get();
      CraftingInventory inv = e.getInventory();
      ItemStack[] matrix = inv.getMatrix();
      Slot[] grid = new Slot[matrix.length];
      boolean anyCustom = false;

      for (int i = 0; i < matrix.length; i++) {
         grid[i] = reg.slotOf(matrix[i]);
         if (grid[i] != null && grid[i].isCustom()) {
            anyCustom = true;
         }
      }

      int width = matrix.length == 4 ? 2 : 3;
      ItemCatalog.Match m = reg.catalog().find(grid, width);
      if (m != null && e.getRecipe() != null) {
         inv.setResult(reg.create(m.item(), Math.max(1, m.item().amount()), m.tag()));
      } else {
         boolean ourRecipe = e.getRecipe() instanceof Keyed k && k.getKey().getNamespace().equals("civnext");
         if (anyCustom || ourRecipe) {
            inv.setResult(null);
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onCraft(CraftItemEvent e) {
      if (e.getWhoClicked() instanceof Player p) {
         ItemRegistry var9 = this.items.get();
         ItemStack result = e.getInventory().getResult();
         ItemDef d = var9.defOf(result);
         if (d == null && result != null) {
            ItemStack[] matrix = e.getInventory().getMatrix();
            Slot[] grid = new Slot[matrix.length];

            for (int i = 0; i < matrix.length; i++) {
               grid[i] = var9.slotOf(matrix[i]);
            }

            ItemCatalog.Match m = var9.catalog().find(grid, matrix.length == 4 ? 2 : 3);
            if (m != null) {
               d = m.item();
            }
         }

         if (d != null && !d.craftWithoutTech() && !this.techs.hasAll(p, d)) {
            e.setCancelled(true);
            p.sendMessage("§6[CivNext] §r§cНужно исследование: §e" + String.join(", ", d.techs()));
         }
      }
   }
}
