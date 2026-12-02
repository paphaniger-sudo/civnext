package dev.civnext.paper.gui;

import dev.civnext.libs.gui.guis.BaseGui;
import dev.civnext.libs.gui.guis.Gui;
import dev.civnext.libs.gui.guis.PaginatedGui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class Frame {
   private Frame() {
   }

   public static Gui window(String title) {
      Gui g = Gui.gui().title(Ui.c(title)).rows(6).disableAllInteractions().create();
      g.getFiller().fillBorder(Icons.filler());
      return g;
   }

   public static PaginatedGui pages(String title) {
      PaginatedGui g = Gui.paginated().title(Ui.c(title)).rows(6).pageSize(28).disableAllInteractions().create();
      g.getFiller().fillBorder(Icons.filler());
      return g;
   }

   public static void nav(BaseGui g, Consumer<Player> back, String backLabel) {
      if (back != null) {
         g.setItem(
            6, 2, Icons.button(Icons.of(Material.ARROW, "§e← " + backLabel, "§7Вернуться на предыдущий экран"), e -> back.accept((Player)e.getWhoClicked()))
         );
      }

      g.setItem(6, 8, Icons.button(Icons.of(Material.BARRIER, "§cЗакрыть"), e -> e.getWhoClicked().closeInventory()));
   }

   public static void pager(PaginatedGui g, String title, List<String> extraLore) {
      int total = Math.max(1, g.getPagesNum());
      int cur = g.getCurrentPageNum();
      g.setItem(
         6, 4, Icons.button(Icons.of(cur > 1 ? Material.SPECTRAL_ARROW : Material.GRAY_DYE, "§f← Предыдущая", "§7Страница " + cur + " из " + total), e -> {
            g.previous();
            pager(g, title, extraLore);
         })
      );
      List<String> lore = new ArrayList<>(extraLore == null ? List.of() : extraLore);
      lore.add(0, "§7Страница §f" + cur + "§7 из §f" + total);
      g.setItem(6, 5, Icons.show(Icons.of(Material.PAPER, title, lore)));
      g.setItem(
         6, 6, Icons.button(Icons.of(cur < total ? Material.SPECTRAL_ARROW : Material.GRAY_DYE, "§fСледующая →", "§7Страница " + cur + " из " + total), e -> {
            g.next();
            pager(g, title, extraLore);
         })
      );
      g.update();
   }
}
