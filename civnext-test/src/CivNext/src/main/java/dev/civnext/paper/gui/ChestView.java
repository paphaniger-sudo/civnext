package dev.civnext.paper.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Окно-сундук для любого {@link Screen} (игроки без клиентского мода): сверху — инфо-предметы (текст и карточки, без
 * клика), ниже — кнопки (клик = действие кнопки), внизу — «Назад», страницы и «Закрыть». Предметы настоящие, с
 * названиями и подсказками, как в книге рецептов. Страницы листаются внутри одного окна.
 */
final class ChestView extends Menu {
   /** Предмет окна: click == null — только показ. */
   record Entry(ItemStack stack, Consumer<Player> click) {
   }

   private static final int PAGE = 45;
   private final List<Entry> entries;
   private final Runnable back;
   private final String backLabel;
   private final Player viewer;
   private int page;

   ChestView(Player viewer, Component title, List<Entry> entries, Runnable back, String backLabel) {
      super(6, title);
      this.viewer = viewer;
      this.entries = entries;
      this.back = back;
      this.backLabel = backLabel;
      this.render();
      this.open(viewer);
   }

   private static ItemStack dark() {
      ItemStack st = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
      st.editMeta(m -> m.setHideTooltip(true));
      return st;
   }

   private void render() {
      this.clear();
      int pages = Math.max(1, (this.entries.size() + PAGE - 1) / PAGE);
      this.page = Math.max(0, Math.min(this.page, pages - 1));
      for (int i = 0; i < PAGE; i++) {
         int idx = this.page * PAGE + i;
         Entry e = idx < this.entries.size() ? this.entries.get(idx) : null;
         if (e != null) {
            this.set(i, e.stack(), e.click() == null ? null : ev -> e.click().accept((Player)ev.getWhoClicked()));
         }
      }

      for (int s = PAGE; s < 54; s++) {
         this.getInventory().setItem(s, dark());
      }

      if (this.back != null) {
         this.set(45, Icons.of(Material.ARROW, "§e← " + this.backLabel, "§7Вернуться на предыдущий экран"), ev -> {
            this.viewer.closeInventory();
            Ui.runSafe(this.back, this.viewer);
         });
      }

      if (pages > 1) {
         if (this.page > 0) {
            this.set(47, Icons.of(Material.SPECTRAL_ARROW, "§f← Предыдущая страница"), ev -> {
               this.page--;
               this.render();
            });
         }

         this.set(49, Icons.of(Material.PAPER, "§fСтраница " + (this.page + 1) + " из " + pages));
         if (this.page + 1 < pages) {
            this.set(51, Icons.of(Material.SPECTRAL_ARROW, "§fСледующая страница →"), ev -> {
               this.page++;
               this.render();
            });
         }
      }

      this.set(53, Icons.of(Material.BARRIER, "§cЗакрыть"), ev -> this.viewer.closeInventory());
   }

   /** Заполнить сетку: инфо-предметы, добивка до конца ряда, затем кнопки. */
   static List<Entry> layout(List<Entry> info, List<Entry> actions) {
      List<Entry> out = new ArrayList<>(info);
      if (!info.isEmpty() && !actions.isEmpty()) {
         while (out.size() % 9 != 0) {
            out.add(null);
         }
      }

      out.addAll(actions);
      return out;
   }
}