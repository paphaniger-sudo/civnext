package dev.civnext.paper.gui;

import dev.civnext.paper.civ.Msg;
import java.util.List;
import java.util.function.IntConsumer;
import org.bukkit.Material;

final class UiKit {
   private UiKit() {
   }

   static String signed(double v) {
      return (v >= 0.0 ? "+" : "−") + Msg.num(Math.abs(v));
   }

   static String bar(double fraction, int length, String fill) {
      return Icons.bar(fraction, length, fill, "§8");
   }

   static <T> List<T> slice(List<T> all, int page, int size) {
      int from = Math.min(all.size(), Math.max(0, page) * size);
      return all.subList(from, Math.min(all.size(), from + size));
   }

   static int pages(int n, int size) {
      return Math.max(1, (n + size - 1) / size);
   }

   static void pager(Screen s, int page, int total, IntConsumer go) {
      if (total > 1) {
         s.text("§7Страница §f" + (page + 1) + "§7 из §f" + total);
         if (page > 0) {
            s.button(Material.SPECTRAL_ARROW, "§f◀ Предыдущая", "Страница " + page, p -> go.accept(page - 1));
         }

         if (page + 1 < total) {
            s.button(Material.SPECTRAL_ARROW, "§fСледующая ▶", "Страница " + (page + 2), p -> go.accept(page + 1));
         }
      }
   }
}
