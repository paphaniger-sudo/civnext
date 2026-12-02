package dev.civnext.paper.map;

import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.scheduler.BukkitTask;

public final class WorldPregen implements Listener {
   private final CivContext ctx;
   private final File state;
   private List<int[]> order = new ArrayList<>();
   private int next;
   private final AtomicInteger inflight = new AtomicInteger();
   private final AtomicInteger finished = new AtomicInteger();
   private BukkitTask task;
   private boolean running;
   private boolean complete;
   private int size;
   private String worldName;
   private long startedAt;
   private int lastPercent = -1;

   public WorldPregen(CivContext ctx) {
      this.ctx = ctx;
      this.state = new File(ctx.plugin.getDataFolder(), "pregen-state.yml");
   }

   public void start() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      if (cfg.getBoolean("worldgen.pregen.enabled", true)) {
         this.begin(cfg.getInt("worldgen.pregen.size", 3000), cfg.getString("worldgen.pregen.world", ""));
      }
   }

   private void begin(int sizeBlocks, String world) {
      World w = world != null && !world.isEmpty() ? Bukkit.getWorld(world) : (World)Bukkit.getWorlds().get(0);
      if (w == null) {
         this.ctx.plugin.getLogger().warning("Предгенерация: мир '" + world + "' не найден.");
      } else {
         this.worldName = w.getName();
         this.size = sizeBlocks;
         if (this.ctx.plugin.getConfig().getBoolean("worldgen.pregen.border", true)) {
            WorldBorder wb = w.getWorldBorder();
            wb.setCenter(0.0, 0.0);
            wb.setSize(this.size);
         }

         int r = (int)Math.ceil(this.size / 32.0);
         this.order = new ArrayList<>();

         for (int x = -r; x < r; x++) {
            for (int z = -r; z < r; z++) {
               this.order.add(new int[]{x, z});
            }
         }

         this.order
            .sort(
               Comparator.<int[]>comparingInt(c -> Math.max(Math.abs(c[0] * 2 + 1), Math.abs(c[1] * 2 + 1)))
                  .thenComparingDouble(c -> Math.atan2(c[1] + 0.5, c[0] + 0.5))
            );
         this.next = 0;
         this.finished.set(0);
         this.complete = false;
         if (this.state.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(this.state);
            if (y.getInt("size") == this.size && this.worldName.equals(y.getString("world"))) {
               this.next = Math.min(this.order.size(), y.getInt("next"));
               this.finished.set(this.next);
               this.complete = y.getBoolean("complete");
            }
         }

         this.ctx
            .plugin
            .getLogger()
            .info(
               "Предгенерация: мир '"
                  + this.worldName
                  + "', "
                  + this.size
                  + "×"
                  + this.size
                  + " блоков, чанков "
                  + this.order.size()
                  + ", уже готово "
                  + this.next
                  + (this.complete ? " (завершена)" : "")
            );
         if (!this.complete) {
            this.resume();
         }
      }
   }

   public void resume() {
      if (!this.running && !this.complete && !this.order.isEmpty()) {
         this.running = true;
         this.startedAt = System.currentTimeMillis();
         int base = this.next;
         this.task = Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, () -> this.pump(base), 20L, 1L);
      }
   }

   public void stop() {
      this.running = false;
      if (this.task != null) {
         this.task.cancel();
      }

      this.save();
   }

   private void pump(int base) {
      World w = Bukkit.getWorld(this.worldName);
      if (w != null && this.running) {
         int limit = this.ctx.plugin.getConfig().getInt("worldgen.pregen.concurrent", 24);
         double tps = Bukkit.getTPS()[0];
         if (tps < 14.0) {
            limit = Math.max(2, limit / 4);
         } else if (Bukkit.getOnlinePlayers().size() > 0 && tps < 18.0) {
            limit = Math.max(4, limit / 2);
         }

         while (this.inflight.get() < limit && this.next < this.order.size()) {
            int[] c = this.order.get(this.next++);
            this.inflight.incrementAndGet();
            // новый чанк рисует веб-карта сама (MapRenderer ловит его загрузку)
            w.getChunkAtAsync(c[0], c[1], true).whenComplete((chunk, err) -> Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
               if (err != null) {
                  this.ctx.plugin.getLogger().warning("Предгенерация " + c[0] + "," + c[1] + ": " + err);
               }

               this.inflight.decrementAndGet();
               this.finished.incrementAndGet();
            }));
         }

         int percent = (int)(100L * this.finished.get() / Math.max(1, this.order.size()));
         if (percent / 5 != this.lastPercent / 5) {
            this.lastPercent = percent;
            this.ctx
               .plugin
               .getLogger()
               .info("Предгенерация: " + percent + "% (" + this.finished.get() + "/" + this.order.size() + " чанков, TPS " + String.format("%.1f", tps) + ")");
            this.save();
         }

         if (this.next >= this.order.size() && this.inflight.get() == 0) {
            this.complete = true;
            this.running = false;
            this.task.cancel();
            this.save();
            this.ctx.plugin.getLogger().info("Предгенерация завершена за " + (System.currentTimeMillis() - this.startedAt) / 1000L + " с.");
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("world", this.worldName);
      y.set("size", this.size);
      y.set("next", Math.max(0, this.next - this.inflight.get() - 1));
      y.set("complete", this.complete);

      try {
         y.save(this.state);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("pregen-state.yml: " + e.getMessage());
      }
   }

   public String status() {
      return (this.complete ? "завершена" : (this.running ? "идёт" : "остановлена"))
         + ", "
         + this.finished.get()
         + "/"
         + this.order.size()
         + " чанков ("
         + 100L * this.finished.get() / Math.max(1, this.order.size())
         + "%), размер "
         + this.size
         + "×"
         + this.size
         + ", мир "
         + this.worldName;
   }

   public boolean complete() {
      return this.complete;
   }

   /** Идёт генерация — первичная отрисовка веб-карты ждёт (новые чанки карта рисует по мере генерации). */
   public boolean running() {
      return this.running;
   }

   public int size() {
      return this.size;
   }

   public String world() {
      return this.worldName;
   }

   public void restart(int sizeBlocks) {
      this.stop();
      if (this.state.exists()) {
         this.state.delete();
      }

      this.begin(sizeBlocks, this.worldName == null ? "" : this.worldName);
   }
}
