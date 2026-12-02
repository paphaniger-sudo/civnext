package dev.civnext.paper.gui;

import dev.civnext.paper.CivContext;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

/**
 * Горячие клавиши без клиентского мода: сервер видит только ванильные действия, поэтому меню висит на сочетаниях
 * («Shift+F Help Menu»): Shift+F (смена рук в приседе) — главное меню CivNext. Обычная F меняет руки как всегда.
 */
public final class Hotkeys implements Listener {
   private final CivContext ctx;

   public Hotkeys(CivContext ctx) {
      this.ctx = ctx;
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onSwap(PlayerSwapHandItemsEvent e) {
      if (e.getPlayer().isSneaking()) {
         e.setCancelled(true);
         Ui.runSafe(() -> this.ctx.screens.hub().open(e.getPlayer()), e.getPlayer());
      }
   }
}
