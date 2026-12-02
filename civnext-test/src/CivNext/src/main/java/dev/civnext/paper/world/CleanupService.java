package dev.civnext.paper.world;

import dev.civnext.paper.CivContext;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;

/**
 * Очистка мира как на VimeWorld: раз в {@code cleanup.interval-minutes} (20) с земли убираются лежащие предметы
 * и кастомные мобы (боссы остаются). Моменты привязаны к часам (:00, :20, :40), поэтому таймер «До очистки»
 * одинаков у всех игроков и не сбивается рестартом. Сразу после очистки тикает таймер крыс подземелья —
 * одна из их волн всегда совпадает с очисткой (вики «Подземелье»: «Спавн крыс происходит сразу после очистки»).
 */
public final class CleanupService {
   private final CivContext ctx;
   private long slot = -1L;
   private final Set<Integer> warned = new HashSet<>();

   public CleanupService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 20L, 20L);
   }

   public boolean enabled() {
      return this.ctx.plugin.getConfig().getBoolean("cleanup.enabled", true);
   }

   public long intervalMs() {
      return Math.max(1L, this.ctx.plugin.getConfig().getLong("cleanup.interval-minutes", 20L)) * 60000L;
   }

   /** Сколько осталось до очистки, мс (−1 — очистка выключена). */
   public long msToNext() {
      return this.enabled() ? untilBoundary(System.currentTimeMillis(), this.intervalMs()) : -1L;
   }

   /** Таймер как в HUD VimeWorld: «mm:ss», от часа — «h:mm:ss». */
   public static String mmss(long ms) {
      long s = Math.max(0L, (ms + 999L) / 1000L);
      return s >= 3600L
         ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600L, s / 60L % 60L, s % 60L)
         : String.format(Locale.ROOT, "%02d:%02d", s / 60L, s % 60L);
   }

   /** До ближайшей границы интервала, кратного часам UTC (часовые пояса сдвинуты на целые часы — границы те же). */
   public static long untilBoundary(long now, long interval) {
      return interval - Math.floorMod(now, interval);
   }

   private void tick() {
      long now = System.currentTimeMillis();
      if (this.enabled()) {
         long i = this.intervalMs();
         long s = now / i;
         if (this.slot >= 0L && s != this.slot) {
            this.run();
         }

         if (s != this.slot) {
            this.slot = s;
            this.warned.clear();
         }

         int left = (int)((untilBoundary(now, i) + 999L) / 1000L);
         List<Integer> warn = this.ctx.plugin.getConfig().getIntegerList("cleanup.warn-seconds");
         for (int w : warn.isEmpty() ? List.of(60, 10) : warn) {
            // тик раз в секунду; окно в 2 с на случай лага сервера
            if (left <= w && left > w - 2 && this.warned.add(w)) {
               Bukkit.broadcast(Component.text("§6[Civ] §r§7Очистка предметов и мобов через §f" + (w >= 60 ? w / 60 + " мин" : w + " с") + "§7."));
            }
         }
      }

      if (this.ctx.dungeon != null) {
         this.ctx.dungeon.clock(now);
      }
   }

   /** Убрать лежащие предметы и кастомных мобов (кроме боссов и мира арены). Возвращает {предметов, мобов}. */
   public int[] run() {
      int items = 0;
      int mobs = 0;

      for (World w : Bukkit.getWorlds()) {
         if (this.ctx.arena == null || !this.ctx.arena.isArena(w)) {
            for (Entity e : w.getEntities()) {
               if (e instanceof Item) {
                  e.remove();
                  items++;
               } else if (this.ctx.mobs.isCustom(e)) {
                  String id = this.ctx.mobs.idOf(e);
                  if (id == null || !id.startsWith("boss:")) {
                     e.remove();
                     mobs++;
                  }
               }
            }
         }
      }

      if (this.ctx.dungeon != null) {
         this.ctx.dungeon.forgetRats();
      }

      Bukkit.broadcast(Component.text("§6[Civ] §r§7Очистка: убрано предметов §f" + items + "§7, мобов §f" + mobs + "§7."));
      return new int[]{items, mobs};
   }
}
