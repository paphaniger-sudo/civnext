package dev.civnext.paper.map;

import dev.civnext.paper.CivContext;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.scheduler.BukkitTask;

/**
 * Отрисовка плиток веб-карты. Главный поток снимает ChunkSnapshot, фоновый поток рисует и пишет плитки.
 * Что перерисовывается: новые (ещё не нарисованные) чанки при загрузке — в том числе при предгенерации;
 * чанки, где сработали события блоков; чанки вокруг игроков раз в полминуты (ловит постройки плагина, WorldEdit);
 * первичная отрисовка всего мира по спирали от центра границы — один раз, с продолжением после перезапуска.
 */
public final class MapRenderer implements Listener {
   private final CivContext ctx;
   private final WebMap web;
   private final File dir;
   private ScheduledExecutorService worker;
   private BlockModels models;
   private ChunkRender render;
   private TileStore tiles;
   private final Set<String> worlds = new LinkedHashSet<>();
   private final Map<String, LinkedHashSet<Long>> dirty = new HashMap<>();
   private final AtomicInteger backlog = new AtomicInteger();
   private final Map<String, Map<Long, AtomicLongArray>> rendered = new ConcurrentHashMap<>();
   private final Set<String> renderedChanged = ConcurrentHashMap.newKeySet();
   private final LinkedHashMap<String, Integer> recent = lru(8192);
   private final LinkedHashMap<String, Boolean> regionFiles = lru(16384);
   // только поток рендера
   private final LinkedHashMap<String, short[]> southRows = lru(65536);
   private final LinkedHashMap<String, short[]> eastCols = lru(65536);
   private final LinkedHashMap<String, Integer> hashes = lru(131072);
   private final Map<String, FullRender> full = new HashMap<>();
   private final AtomicInteger renderedTotal = new AtomicInteger();
   private BukkitTask pumpTask;
   private int tick;
   private int chunksPerTick;
   private int concurrent;
   private int sweepRadius;

   private static final class FullRender {
      final String world;
      int centerX;
      int centerZ;
      int radius;
      long total;
      long next;
      boolean complete;
      boolean paused;
      int inflight;
      long startedAt;
      long doneAtStart;

      FullRender(String world) {
         this.world = world;
      }
   }

   MapRenderer(CivContext ctx, WebMap web) {
      this.ctx = ctx;
      this.web = web;
      this.dir = new File(ctx.plugin.getDataFolder(), "webmap");
   }

   private static <V> LinkedHashMap<String, V> lru(int max) {
      return new LinkedHashMap<>(256, 0.75F, true) {
         @Override
         protected boolean removeEldestEntry(Map.Entry<String, V> e) {
            return this.size() > max;
         }
      };
   }

   String mapName() {
      return this.ctx.plugin.getConfig().getString("webmap.map-title", "Поверхность");
   }

   File tilesRoot() {
      return new File(this.dir, "tiles");
   }

   Set<String> worlds() {
      return this.worlds;
   }

   void start() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      this.chunksPerTick = Math.max(1, cfg.getInt("webmap.render.chunks-per-tick", 4));
      this.concurrent = Math.max(1, cfg.getInt("webmap.render.concurrent-loads", 8));
      this.sweepRadius = Math.max(0, cfg.getInt("webmap.render.player-sweep-radius", 4));
      List<String> names = cfg.getStringList("webmap.worlds");
      if (names.isEmpty()) {
         this.worlds.add(Bukkit.getWorlds().get(0).getName());
      } else {
         this.worlds.addAll(names);
      }

      this.dir.mkdirs();
      this.models = BlockModels.open(cfg.getString("webmap.textures", ""), this.ctx.plugin.getDataFolder(), Bukkit.getMinecraftVersion(), this.ctx.plugin.getLogger());
      this.render = new ChunkRender(this.models);
      this.tiles = new TileStore(this.tilesRoot(), this.mapName(), this.web::tileWritten);
      this.worker = Executors.newSingleThreadScheduledExecutor(r -> {
         Thread t = new Thread(r, "CivNext-MapRender");
         t.setDaemon(true);
         t.setPriority(Thread.MIN_PRIORITY + 1);
         return t;
      });

      for (String w : this.worlds) {
         World world = Bukkit.getWorld(w);
         if (world != null) {
            this.checkWorldIdentity(world);
            this.loadRendered(w);
            if (cfg.getBoolean("webmap.render.full-render", true)) {
               this.loadFull(world);
            }
         }
      }

      this.worker.scheduleWithFixedDelay(this.guard(() -> this.tiles.flush(1000L)), 1L, 1L, TimeUnit.SECONDS);
      this.worker.scheduleWithFixedDelay(this.guard(() -> this.tiles.rebuildZoom(600)), 5L, 5L, TimeUnit.SECONDS);
      this.worker.scheduleWithFixedDelay(this.guard(this::saveRendered), 60L, 60L, TimeUnit.SECONDS);
      this.pumpTask = Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::pump, 40L, 1L);
      int sweep = Math.max(5, cfg.getInt("webmap.render.player-sweep-seconds", 30));
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::sweepPlayers, 20L * sweep, 20L * sweep);
      this.ctx.plugin.getLogger().info("Веб-карта: рендер плиток (" + this.models.source() + "), миры " + this.worlds);
   }

   void stop() {
      if (this.pumpTask != null) {
         this.pumpTask.cancel();
      }

      for (FullRender f : this.full.values()) {
         this.saveFull(f);
      }

      if (this.worker != null) {
         this.worker.execute(() -> {
            this.tiles.flush(0L);
            this.tiles.rebuildZoom(Integer.MAX_VALUE);
            this.saveRendered();
         });
         this.worker.shutdown();

         try {
            this.worker.awaitTermination(20L, TimeUnit.SECONDS);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
      }

      if (this.models != null) {
         this.models.close();
      }
   }

   private Runnable guard(Runnable r) {
      return () -> {
         try {
            r.run();
         } catch (Throwable t) {
            this.ctx.plugin.getLogger().warning("Веб-карта: ошибка рендера: " + t);
         }
      };
   }

   // ------------------------------------------------------------------ очередь

   /** Перерисовать чанк (если он будет загружен, когда дойдёт очередь). */
   public void queue(String world, int cx, int cz) {
      if (this.worlds.contains(world)) {
         this.dirty.computeIfAbsent(world, k -> new LinkedHashSet<>()).add(Outline.key(cx, cz));
      }
   }

   /** Перерисовать прямоугольник блоков (постройка появилась, снесена или строится). */
   public void queueArea(String world, int x0, int z0, int x1, int z1) {
      for (int cx = Math.min(x0, x1) >> 4; cx <= Math.max(x0, x1) >> 4; cx++) {
         for (int cz = Math.min(z0, z1) >> 4; cz <= Math.max(z0, z1) >> 4; cz++) {
            this.queue(world, cx, cz);
         }
      }
   }

   private void queue(Block b) {
      this.queue(b.getWorld().getName(), b.getX() >> 4, b.getZ() >> 4);
   }

   private void pump() {
      this.tick++;
      int budget = this.chunksPerTick;

      for (Map.Entry<String, LinkedHashSet<Long>> e : this.dirty.entrySet()) {
         World w = Bukkit.getWorld(e.getKey());
         var it = e.getValue().iterator();

         while (w != null && budget > 0 && this.backlog.get() < 128 && it.hasNext()) {
            long k = it.next();
            it.remove();
            int cx = Outline.kx(k);
            int cz = Outline.kz(k);
            if (w.isChunkLoaded(cx, cz)) {
               this.submit(w, w.getChunkAt(cx, cz), true);
               budget--;
            }
         }
      }

      for (FullRender f : this.full.values()) {
         this.pumpFull(f);
      }
   }

   private void sweepPlayers() {
      if (this.sweepRadius <= 0) {
         return;
      }

      for (Player p : Bukkit.getOnlinePlayers()) {
         String w = p.getWorld().getName();
         if (this.worlds.contains(w)) {
            int pcx = p.getLocation().getBlockX() >> 4;
            int pcz = p.getLocation().getBlockZ() >> 4;

            for (int dx = -this.sweepRadius; dx <= this.sweepRadius; dx++) {
               for (int dz = -this.sweepRadius; dz <= this.sweepRadius; dz++) {
                  this.queue(w, pcx + dx, pcz + dz);
               }
            }
         }
      }
   }

   /** Снимок чанка (главный поток) → рисование в фоне. force=false — не повторять недавно отправленный. */
   private void submit(World w, Chunk c, boolean force) {
      String rk = w.getName() + ":" + c.getX() + ":" + c.getZ();
      Integer at = this.recent.get(rk);
      if (!force && at != null && this.tick - at < 200) {
         return;
      }

      this.recent.put(rk, this.tick);
      ChunkSnapshot snap = c.getChunkSnapshot(true, true, false);
      String world = w.getName();
      int minY = w.getMinHeight();
      int cx = c.getX();
      int cz = c.getZ();
      this.backlog.incrementAndGet();
      this.worker.execute(() -> {
         try {
            this.draw(world, cx, cz, snap, minY);
         } catch (Throwable t) {
            this.ctx.plugin.getLogger().warning("Веб-карта: чанк " + cx + "," + cz + ": " + t);
         } finally {
            this.backlog.decrementAndGet();
         }
      });
   }

   /** Поток рендера. */
   private void draw(String world, int cx, int cz, ChunkSnapshot snap, int minY) {
      String p = world + ":";
      ChunkRender.Result r = this.render.render(snap, minY, this.southRows.get(p + cx + ":" + (cz - 1)), this.eastCols.get(p + (cx - 1) + ":" + cz));
      String key = p + cx + ":" + cz;
      this.southRows.put(key, r.southRow());
      this.eastCols.put(key, r.eastCol());
      Integer old = this.hashes.put(key, r.hash());
      if (old == null || old != r.hash() || !this.isRendered(world, cx, cz)) {
         this.tiles.putChunk(world, cx, cz, r.argb());
      }

      this.markRendered(world, cx, cz);
   }

   // ------------------------------------------------------------------ события

   @EventHandler(priority = EventPriority.MONITOR)
   public void onChunkLoad(ChunkLoadEvent e) {
      World w = e.getWorld();
      Chunk c = e.getChunk();
      // новый или ещё не нарисованный чанк (предгенерация, путешествия) — рисуем сразу, пока он в памяти;
      // если фон не успевает — пропускаем: чанк останется ненарисованным, и его дорисует первичная отрисовка
      if (this.worlds.contains(w.getName()) && this.backlog.get() < 256 && !this.isRendered(w.getName(), c.getX(), c.getZ())) {
         this.submit(w, c, false);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBurn(BlockBurnEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onFade(BlockFadeEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onForm(BlockFormEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onSpread(BlockSpreadEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onGrow(BlockGrowEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onDecay(LeavesDecayEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onFlow(BlockFromToEvent e) {
      this.queue(e.getToBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPistonOut(BlockPistonExtendEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPistonIn(BlockPistonRetractEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onEntityBlock(EntityChangeBlockEvent e) {
      this.queue(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onExplode(EntityExplodeEvent e) {
      for (Block b : e.blockList()) {
         this.queue(b);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockExplode(BlockExplodeEvent e) {
      for (Block b : e.blockList()) {
         this.queue(b);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onTree(StructureGrowEvent e) {
      for (BlockState s : e.getBlocks()) {
         this.queue(s.getWorld().getName(), s.getX() >> 4, s.getZ() >> 4);
      }
   }

   // ------------------------------------------------------------------ какие чанки уже нарисованы

   private static long region(int cx, int cz) {
      return Outline.key(cx >> 5, cz >> 5);
   }

   boolean isRendered(String world, int cx, int cz) {
      Map<Long, AtomicLongArray> m = this.rendered.get(world);
      AtomicLongArray bits = m == null ? null : m.get(region(cx, cz));
      int i = (cz & 31) * 32 + (cx & 31);
      return bits != null && (bits.get(i >> 6) >>> (i & 63) & 1L) != 0L;
   }

   private void markRendered(String world, int cx, int cz) {
      AtomicLongArray bits = this.rendered.computeIfAbsent(world, k -> new ConcurrentHashMap<>()).computeIfAbsent(region(cx, cz), k -> new AtomicLongArray(16));
      int i = (cz & 31) * 32 + (cx & 31);
      long bit = 1L << (i & 63);
      long old;
      do {
         old = bits.get(i >> 6);
         if ((old & bit) != 0L) {
            return;
         }
      } while (!bits.compareAndSet(i >> 6, old, old | bit));

      this.renderedTotal.incrementAndGet();
      this.renderedChanged.add(world);
   }

   private File renderedFile(String world) {
      return new File(this.dir, "rendered-" + world + ".bin");
   }

   private void loadRendered(String world) {
      Map<Long, AtomicLongArray> m = new ConcurrentHashMap<>();
      File f = this.renderedFile(world);
      if (f.isFile()) {
         try (DataInputStream in = new DataInputStream(new InflaterInputStream(Files.newInputStream(f.toPath())))) {
            int n = in.readInt();

            for (int r = 0; r < n; r++) {
               long key = in.readLong();
               AtomicLongArray bits = new AtomicLongArray(16);

               for (int i = 0; i < 16; i++) {
                  long v = in.readLong();
                  bits.set(i, v);
                  this.renderedTotal.addAndGet(Long.bitCount(v));
               }

               m.put(key, bits);
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Веб-карта: " + f.getName() + ": " + e.getMessage());
         }
      }

      this.rendered.put(world, m);
   }

   private void saveRendered() {
      for (String world : List.copyOf(this.renderedChanged)) {
         this.renderedChanged.remove(world);
         Map<Long, AtomicLongArray> m = this.rendered.get(world);
         if (m == null) {
            continue;
         }

         File f = this.renderedFile(world);
         try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(f.toPath())))) {
            List<Map.Entry<Long, AtomicLongArray>> entries = List.copyOf(m.entrySet());
            out.writeInt(entries.size());

            for (Map.Entry<Long, AtomicLongArray> e : entries) {
               out.writeLong(e.getKey());

               for (int i = 0; i < 16; i++) {
                  out.writeLong(e.getValue().get(i));
               }
            }
         } catch (IOException e) {
            this.renderedChanged.add(world);
         }
      }
   }

   /** Мир пересоздан (другой UID) — старые плитки и отметки не про него: удаляем. */
   private void checkWorldIdentity(World w) {
      File state = new File(this.dir, "world-" + w.getName() + ".yml");
      YamlConfiguration y = YamlConfiguration.loadConfiguration(state);
      String uid = w.getUID().toString();
      String was = y.getString("uid");
      if (was != null && !was.equals(uid)) {
         this.ctx.plugin.getLogger().info("Веб-карта: мир " + w.getName() + " пересоздан — старые плитки удаляются.");
         deleteTree(new File(this.tilesRoot(), w.getName()).toPath());
         this.renderedFile(w.getName()).delete();
         new File(this.dir, "full-" + w.getName() + ".yml").delete();
      }

      y.set("uid", uid);

      try {
         y.save(state);
      } catch (IOException ignored) {
      }
   }

   private static void deleteTree(Path root) {
      if (!Files.exists(root)) {
         return;
      }

      try (Stream<Path> s = Files.walk(root)) {
         s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
      } catch (IOException ignored) {
      }
   }

   // ------------------------------------------------------------------ первичная отрисовка мира

   private File fullFile(String world) {
      return new File(this.dir, "full-" + world + ".yml");
   }

   private void loadFull(World w) {
      FullRender f = new FullRender(w.getName());
      WorldBorder wb = w.getWorldBorder();
      double size = wb.getSize();
      if (size > 200000.0) {
         size = Math.max(1000, this.ctx.plugin.getConfig().getInt("worldgen.pregen.size", 6000));
      }

      f.centerX = (int)Math.floor(wb.getCenter().getX()) >> 4;
      f.centerZ = (int)Math.floor(wb.getCenter().getZ()) >> 4;
      f.radius = (int)Math.ceil(size / 2.0 / 16.0);
      f.total = (2L * f.radius + 1L) * (2L * f.radius + 1L);
      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.fullFile(w.getName()));
      if (y.getInt("radius") == f.radius && y.getInt("cx") == f.centerX && y.getInt("cz") == f.centerZ) {
         f.complete = y.getBoolean("complete");
         // после падения сервера чанки из очереди рендера пропали, а отметки «нарисовано» сохраняются раз в минуту:
         // идём назад с запасом — уже нарисованные чанки пропускаются мгновенно
         f.next = f.complete ? f.total : Math.max(0L, Math.min(f.total, y.getLong("next")) - 16384L);
      }

      f.startedAt = System.currentTimeMillis();
      f.doneAtStart = f.next;
      this.full.put(w.getName(), f);
      if (!f.complete) {
         this.ctx.plugin.getLogger().info("Веб-карта: первичная отрисовка мира " + w.getName() + " — " + f.next + "/" + f.total + " чанков (дорисовываются только ненарисованные).");
      }
   }

   private void saveFull(FullRender f) {
      YamlConfiguration y = new YamlConfiguration();
      y.set("cx", f.centerX);
      y.set("cz", f.centerZ);
      y.set("radius", f.radius);
      y.set("next", Math.max(0L, f.next - f.inflight));
      y.set("complete", f.complete);

      try {
         y.save(this.fullFile(f.world));
      } catch (IOException ignored) {
      }
   }

   private void pumpFull(FullRender f) {
      if (f.complete || f.paused || this.ctx.pregen.running()) {
         return;
      }

      World w = Bukkit.getWorld(f.world);
      if (w == null) {
         return;
      }

      double tps = Bukkit.getTPS()[0];
      int limit = tps < 15.0 ? 1 : (tps < 18.5 ? Math.max(1, this.concurrent / 2) : this.concurrent);
      int scanned = 0;

      while (f.inflight < limit && this.backlog.get() < 192 && f.next < f.total && scanned < 4096) {
         int[] d = spiral(f.next++);
         scanned++;
         int cx = f.centerX + d[0];
         int cz = f.centerZ + d[1];
         if (this.isRendered(f.world, cx, cz) || !this.regionExists(w, cx >> 5, cz >> 5)) {
            continue;
         }

         if (w.isChunkLoaded(cx, cz)) {
            this.submit(w, w.getChunkAt(cx, cz), false);
            continue;
         }

         f.inflight++;
         w.getChunkAtAsync(cx, cz, false).whenComplete((chunk, err) -> {
            Runnable done = () -> {
               f.inflight--;
               if (err == null && chunk != null) {
                  this.submit(w, chunk, false);
               }
            };
            if (Bukkit.isPrimaryThread()) {
               done.run();
            } else {
               Bukkit.getScheduler().runTask(this.ctx.plugin, done);
            }
         });
      }

      if (this.tick % 200 == 0) {
         this.saveFull(f);
      }

      if (f.next >= f.total && f.inflight == 0 && this.backlog.get() == 0) {
         f.complete = true;
         this.saveFull(f);
         this.ctx.plugin.getLogger().info("Веб-карта: первичная отрисовка мира " + f.world + " завершена за " + (System.currentTimeMillis() - f.startedAt) / 1000L + " с.");
      }
   }

   /** Есть ли файл региона r.X.Z.mca — в регион без файла нет смысла просить чанки (там ничего не сгенерировано). */
   private boolean regionExists(World w, int rx, int rz) {
      String k = w.getName() + ":" + rx + ":" + rz;
      Boolean b = this.regionFiles.get(k);
      if (b == null) {
         b = new File(dev.civnext.paper.world.WorldFolders.regionDir(w), "r." + rx + "." + rz + ".mca").isFile();
         this.regionFiles.put(k, b);
      }

      return b;
   }

   /** i-я клетка квадратной спирали вокруг (0,0): кольцами, по часовой, начиная с верхнего края. */
   static int[] spiral(long i) {
      if (i <= 0L) {
         return new int[]{0, 0};
      }

      long r = (long)Math.ceil((Math.sqrt((double)(i + 1L)) - 1.0) / 2.0);

      while ((2L * r + 1L) * (2L * r + 1L) <= i) {
         r++;
      }

      while (r > 1L && (2L * r - 1L) * (2L * r - 1L) > i) {
         r--;
      }

      long off = i - (2L * r - 1L) * (2L * r - 1L);
      long side = 2L * r;
      long seg = off / side;
      long pos = off % side;
      long x;
      long z;
      switch ((int)seg) {
         case 0:
            x = -r + 1L + pos;
            z = -r;
            break;
         case 1:
            x = r;
            z = -r + 1L + pos;
            break;
         case 2:
            x = r - 1L - pos;
            z = r;
            break;
         default:
            x = -r;
            z = r - 1L - pos;
      }

      return new int[]{(int)x, (int)z};
   }

   // ------------------------------------------------------------------ команды

   String status() {
      StringBuilder sb = new StringBuilder();
      sb.append("текстуры: ").append(this.models == null ? "—" : this.models.source());
      sb.append("; нарисовано чанков: ").append(this.renderedTotal.get());
      sb.append("; в очереди рендера: ").append(this.backlog.get());
      int queued = 0;

      for (LinkedHashSet<Long> s : this.dirty.values()) {
         queued += s.size();
      }

      sb.append("; ждут перерисовки: ").append(queued);

      for (FullRender f : this.full.values()) {
         sb.append("; первичная отрисовка ").append(f.world).append(": ");
         if (f.complete) {
            sb.append("готова");
         } else {
            long done = f.next - f.doneAtStart;
            long secs = Math.max(1L, (System.currentTimeMillis() - f.startedAt) / 1000L);
            sb.append(100L * f.next / Math.max(1L, f.total)).append("% (").append(f.next).append("/").append(f.total).append(")");
            if (f.paused) {
               sb.append(", на паузе");
            } else if (this.ctx.pregen.running()) {
               sb.append(", ждёт конца предгенерации");
            } else {
               sb.append(", ").append(done / secs).append(" чанков/с");
            }
         }
      }

      return sb.toString();
   }

   void pauseFull(boolean pause) {
      for (FullRender f : this.full.values()) {
         f.paused = pause;
      }
   }

   /** Нарисовать весь мир заново: сбрасывает отметки «нарисовано» и спираль. */
   void restartFull() {
      for (String w : this.worlds) {
         this.rendered.put(w, new ConcurrentHashMap<>());
         this.renderedChanged.add(w);
      }

      this.renderedTotal.set(0);
      this.worker.execute(() -> this.hashes.clear());

      for (FullRender f : this.full.values()) {
         f.next = 0L;
         f.complete = false;
         f.paused = false;
         f.startedAt = System.currentTimeMillis();
         f.doneAtStart = 0L;
         this.saveFull(f);
      }
   }
}
