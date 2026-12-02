package dev.civnext.paper.gui;

import dev.civnext.libs.gui.builder.item.ItemBuilder;
import dev.civnext.libs.gui.components.GuiAction;
import dev.civnext.libs.gui.guis.GuiItem;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

public final class Icons {
   private Icons() {
   }

   private static Component line(String legacy) {
      return Ui.c(legacy).decoration(TextDecoration.ITALIC, false);
   }

   public static ItemStack of(Material m, String name, List<String> lore) {
      ItemStack st = new ItemStack(m);
      st.editMeta(meta -> {
         meta.displayName(line(name));
         if (lore != null && !lore.isEmpty()) {
            List<Component> l = new ArrayList<>();

            for (String s : lore) {
               for (String part : s.split("\n")) {
                  l.add(line(part));
               }
            }

            meta.lore(l);
         }

         meta.addItemFlags(ItemFlag.values());
      });
      return st;
   }

   public static ItemStack of(Material m, String name, String... lore) {
      return of(m, name, List.of(lore));
   }

   public static ItemStack head(OfflinePlayer p, String name, List<String> lore) {
      ItemStack st = of(Material.PLAYER_HEAD, name, lore);
      st.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(p));
      return st;
   }

   public static GuiItem show(ItemStack st) {
      return ItemBuilder.from(st).asGuiItem();
   }

   public static GuiItem button(ItemStack st, GuiAction<InventoryClickEvent> click) {
      return ItemBuilder.from(st).asGuiItem(click);
   }

   public static GuiItem filler() {
      ItemStack st = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
      st.editMeta(meta -> meta.setHideTooltip(true));
      return ItemBuilder.from(st).asGuiItem();
   }

   public static String bar(double fraction, int length, String fill, String rest) {
      double f = Math.max(0.0, Math.min(1.0, fraction));
      int n = (int)Math.round(f * length);
      return fill + "█".repeat(n) + rest + "█".repeat(length - n) + " §f" + Math.round(f * 100.0) + "%";
   }

   public static String bar(double fraction) {
      return bar(fraction, 12, "§a", "§8");
   }
}
