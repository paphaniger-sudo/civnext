package dev.civnext.paper.map;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Плитки в раскладке Dynmap HDMap: {@code tiles/<мир>/<карта>/<x>>5>_<y>>5>/<z..z_><x>_<y>.png}, 128×128,
 * 4 пикселя на блок, ось Y плиток перевёрнута (y = -1 - floor(z/32)). Уровни отдаления 1..5 собираются из четырёх
 * «детей». Все методы — только из потока рендера; HTTP читает готовые файлы с диска.
 */
final class TileStore {
   static final int TILE = 128;
   static final int ZOOMOUT = 5;
   private static final int CACHE = 384;
   private final File root;
   private final String prefix;
   private final BiConsumer<String, String> onWritten;
   private final LinkedHashMap<String, Tile> cache = new LinkedHashMap<>(64, 0.75F, true);
   private final List<Set<Long>> dirtyZoom = new ArrayList<>();
   private final Map<String, Integer> worldIds = new LinkedHashMap<>();
   private final List<String> worlds = new ArrayList<>();

   private static final class Tile {
      final String world;
      final int level;
      final int x;
      final int y;
      final int[] px;
      boolean dirty;
      long since;

      Tile(String world, int level, int x, int y, int[] px) {
         this.world = world;
         this.level = level;
         this.x = x;
         this.y = y;
         this.px = px;
      }
   }

   /** onWritten(мир, имя плитки для клиента) — после записи файла. */
   TileStore(File root, String prefix, BiConsumer<String, String> onWritten) {
      this.root = root;
      this.prefix = prefix;
      this.onWritten = onWritten;

      for (int i = 0; i <= ZOOMOUT; i++) {
         this.dirtyZoom.add(new LinkedHashSet<>());
      }
   }

   File worldDir(String world) {
      return new File(new File(this.root, world), this.prefix);
   }

   static String zoomPrefix(int level) {
      return level == 0 ? "" : "zzzzzzzzzz".substring(0, level) + "_";
   }

   /** Имя плитки, как его строит hdmap.js: карта/папка/имя.png. */
   String name(int level, int x, int y) {
      return this.prefix + "/" + (x >> 5) + "_" + (y >> 5) + "/" + zoomPrefix(level) + x + "_" + y + ".png";
   }

   File file(String world, int level, int x, int y) {
      return new File(new File(this.worldDir(world), (x >> 5) + "_" + (y >> 5)), zoomPrefix(level) + x + "_" + y + ".png");
   }

   /** Базовая плитка, в которую попадает чанк, и смещение чанка в ней. */
   static int tileX(int cx) {
      return cx >> 1;
   }

   static int tileY(int cz) {
      return -1 - (cz >> 1);
   }

   boolean baseExists(String world, int cx, int cz) {
      return this.file(world, 0, tileX(cx), tileY(cz)).isFile();
   }

   void putChunk(String world, int cx, int cz, int[] px64) {
      Tile t = this.tile(world, 0, tileX(cx), tileY(cz));
      int ox = (cx & 1) * ChunkRender.PX;
      int oy = (cz & 1) * ChunkRender.PX;

      for (int row = 0; row < ChunkRender.PX; row++) {
         System.arraycopy(px64, row * ChunkRender.PX, t.px, (oy + row) * TILE + ox, ChunkRender.PX);
      }

      this.markDirty(t);
   }

   private void markDirty(Tile t) {
      if (!t.dirty) {
         t.dirty = true;
         t.since = System.currentTimeMillis();
      }
   }

   private String cacheKey(String world, int level, int x, int y) {
      return world + "/" + level + "/" + x + "/" + y;
   }

   private Tile tile(String world, int level, int x, int y) {
      String k = this.cacheKey(world, level, x, y);
      Tile t = this.cache.get(k);
      if (t == null) {
         int[] px = null;
         File f = this.file(world, level, x, y);
         if (f.isFile()) {
            try {
               px = Png.decode(Files.readAllBytes(f.toPath()), TILE, TILE);
            } catch (IOException ignored) {
            }
         }

         t = new Tile(world, level, x, y, px != null ? px : new int[TILE * TILE]);
         this.cache.put(k, t);
         this.evict();
      }

      return t;
   }

   private void evict() {
      if (this.cache.size() > CACHE) {
         Iterator<Map.Entry<String, Tile>> it = this.cache.entrySet().iterator();

         while (this.cache.size() > CACHE * 3 / 4 && it.hasNext()) {
            Tile t = it.next().getValue();
            if (t.dirty) {
               this.write(t);
            }

            it.remove();
         }
      }
   }

   /** Пишет изменённые плитки, простоявшие дольше minAgeMs (0 — все). */
   void flush(long minAgeMs) {
      long now = System.currentTimeMillis();

      for (Tile t : this.cache.values()) {
         if (t.dirty && now - t.since >= minAgeMs) {
            this.write(t);
         }
      }
   }

   private void write(Tile t) {
      t.dirty = false;
      File f = this.file(t.world, t.level, t.x, t.y);
      f.getParentFile().mkdirs();
      File tmp = new File(f.getParentFile(), f.getName() + ".tmp");

      try {
         Files.write(tmp.toPath(), Png.encode(t.px, TILE, TILE));

         try {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException e) {
         // файл могли держать открытым (Windows) — повторим при следующем сбросе
         t.dirty = true;
         return;
      }

      this.onWritten.accept(t.world, this.name(t.level, t.x, t.y));
      if (t.level < ZOOMOUT) {
         int s = 1 << t.level;
         int parentScale = s * 2;
         int px = Math.floorDiv(t.x, parentScale) * parentScale;
         int row = -t.y / s;
         int py = -parentScale * Math.floorDiv(row, 2);
         this.dirtyZoom.get(t.level + 1).add(this.zkey(t.world, px, py));
      }
   }

   private long zkey(String world, int x, int y) {
      Integer id = this.worldIds.get(world);
      if (id == null) {
         id = this.worlds.size();
         this.worlds.add(world);
         this.worldIds.put(world, id);
      }

      // мир в старших битах, x и y по 28 бит — хватает на ±4 млн блоков
      return (long)id << 56 | ((long)x & 0xFFFFFFFL) << 28 | (long)y & 0xFFFFFFFL;
   }

   private static int sx(long k) {
      return (int)(k << 8 >> 36);
   }

   private static int sy(long k) {
      return (int)(k << 36 >> 36);
   }

   /** Пересобирает уровни отдаления из изменённых плиток. Возвращает, сколько плиток перерисовано. */
   int rebuildZoom(int budget) {
      int done = 0;

      for (int level = 1; level <= ZOOMOUT && done < budget; level++) {
         this.flush(0L);
         Set<Long> set = this.dirtyZoom.get(level);
         Iterator<Long> it = set.iterator();

         while (it.hasNext() && done < budget) {
            long k = it.next();
            it.remove();
            String world = this.worlds.get((int)(k >>> 56));
            this.compose(world, level, sx(k), sy(k));
            done++;
         }
      }

      this.flush(0L);
      return done;
   }

   boolean zoomPending() {
      for (Set<Long> s : this.dirtyZoom) {
         if (!s.isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private void compose(String world, int level, int x, int y) {
      int s = 1 << level;
      int half = s / 2;
      int row = -y / s;
      Tile parent = this.tile(world, level, x, y);

      for (int qy = 0; qy < 2; qy++) {
         for (int qx = 0; qx < 2; qx++) {
            int cx = x + qx * half;
            int cy = -half * (row * 2 + qy);
            File f = this.file(world, level - 1, cx, cy);
            String k = this.cacheKey(world, level - 1, cx, cy);
            int[] child = null;
            Tile cached = this.cache.get(k);
            if (cached != null) {
               child = cached.px;
            } else if (f.isFile()) {
               try {
                  child = Png.decode(Files.readAllBytes(f.toPath()), TILE, TILE);
               } catch (IOException ignored) {
               }
            }

            int ox = qx * (TILE / 2);
            int oy = qy * (TILE / 2);

            for (int j = 0; j < TILE / 2; j++) {
               for (int i = 0; i < TILE / 2; i++) {
                  parent.px[(oy + j) * TILE + ox + i] = child == null ? 0 : average(child, i * 2, j * 2);
               }
            }
         }
      }

      this.markDirty(parent);
   }

   private static int average(int[] px, int x, int y) {
      int a = 0;
      int r = 0;
      int g = 0;
      int b = 0;

      for (int dy = 0; dy < 2; dy++) {
         for (int dx = 0; dx < 2; dx++) {
            int c = px[(y + dy) * TILE + x + dx];
            a += c >>> 24;
            r += c >> 16 & 0xFF;
            g += c >> 8 & 0xFF;
            b += c & 0xFF;
         }
      }

      return (a / 4) << 24 | (r / 4) << 16 | (g / 4) << 8 | b / 4;
   }
}
