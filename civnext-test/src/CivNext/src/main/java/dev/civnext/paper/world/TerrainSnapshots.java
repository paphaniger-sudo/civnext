package dev.civnext.paper.world;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * Слепки местности под постройками: перед стройкой запоминается зона (чанки здания на высоту расчистки), при сносе
 * постройки (/build demolish, перенос города, Капитолий вместо Ратуши, отмена стройки) местность возвращается как была.
 * Файлы — plugins/CivNext/terrain/&lt;uid&gt;.bin.gz (палитра состояний блоков + индексы). Чанки снимаются синхронно
 * (ChunkSnapshot), разбор и запись — асинхронно; восстановление идёт партиями по тикам.
 */
public final class TerrainSnapshots {
   private static final int MAGIC = 0x43545331; // "CTS1"
   private final CivContext ctx;
   private final File dir;
   /** Слепки, ещё не дописанные на диск (снос сразу после начала стройки берёт их отсюда). */
   private final Map<String, java.util.concurrent.CompletableFuture<Snap>> pending = new ConcurrentHashMap<>();

   public TerrainSnapshots(CivContext ctx) {
      this.ctx = ctx;
      this.dir = new File(ctx.plugin.getDataFolder(), "terrain");
   }

   private record Snap(String world, int x, int y, int z, int w, int d, int h, List<String> palette, int[] cells) {
   }

   private File file(String uid) {
      return new File(this.dir, uid.replaceAll("[^A-Za-z0-9_-]", "_") + ".bin.gz");
   }

   public boolean has(String uid) {
      return this.pending.containsKey(uid) || this.file(uid).isFile();
   }

   /** Запомнить местность в коробке (x..x+w-1, y..y+h-1, z..z+d-1) под постройкой uid. Вызывать до расчистки. */
   public void capture(String uid, World world, int x, int y, int z, int w, int d, int h) {
      int y0 = Math.max(world.getMinHeight(), y);
      int y1 = Math.min(world.getMaxHeight(), y + h);
      if (y1 <= y0 || w <= 0 || d <= 0) {
         return;
      }

      Map<Long, ChunkSnapshot> chunks = new HashMap<>();
      for (int cx = x >> 4; cx <= x + w - 1 >> 4; cx++) {
         for (int cz = z >> 4; cz <= z + d - 1 >> 4; cz++) {
            chunks.put(key(cx, cz), world.getChunkAt(cx, cz).getChunkSnapshot(false, false, false));
         }
      }

      int hh = y1 - y0;
      String worldName = world.getName();
      java.util.concurrent.CompletableFuture<Snap> fut = new java.util.concurrent.CompletableFuture<>();
      this.pending.put(uid, fut);
      Bukkit.getScheduler().runTaskAsynchronously(this.ctx.plugin, () -> {
         Map<String, Integer> index = new HashMap<>();
         List<String> palette = new ArrayList<>();
         int[] cells = new int[w * d * hh];
         int i = 0;
         for (int ry = 0; ry < hh; ry++) {
            for (int rz = 0; rz < d; rz++) {
               for (int rx = 0; rx < w; rx++) {
                  int bx = x + rx;
                  int bz = z + rz;
                  ChunkSnapshot cs = chunks.get(key(bx >> 4, bz >> 4));
                  String spec = cs.getBlockData(bx & 15, y0 + ry, bz & 15).getAsString();
                  Integer p = index.get(spec);
                  if (p == null) {
                     p = palette.size();
                     palette.add(spec);
                     index.put(spec, p);
                  }

                  cells[i++] = p;
               }
            }
         }

         Snap s = new Snap(worldName, x, y0, z, w, d, hh, palette, cells);
         fut.complete(s);
         try {
            this.write(uid, s);
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Слепок местности " + uid + " не сохранён: " + e.getMessage());
         } finally {
            // слепок уже использован и забыт (снос сразу после начала стройки) — файл не нужен
            if (!this.pending.remove(uid, fut)) {
               this.file(uid).delete();
            }
         }
      });
   }

   private static long key(int cx, int cz) {
      return (long)cx << 32 | cz & 0xFFFFFFFFL;
   }

   private void write(String uid, Snap s) throws IOException {
      this.dir.mkdirs();
      File tmp = new File(this.dir, this.file(uid).getName() + ".tmp");
      try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(tmp))))) {
         out.writeInt(MAGIC);
         out.writeUTF(s.world());
         out.writeInt(s.x());
         out.writeInt(s.y());
         out.writeInt(s.z());
         out.writeInt(s.w());
         out.writeInt(s.d());
         out.writeInt(s.h());
         out.writeInt(s.palette().size());
         for (String p : s.palette()) {
            out.writeUTF(p);
         }

         for (int c : s.cells()) {
            writeVarInt(out, c);
         }
      }

      File dst = this.file(uid);
      if (dst.exists() && !dst.delete()) {
         throw new IOException("не удалось заменить " + dst);
      }

      if (!tmp.renameTo(dst)) {
         throw new IOException("не удалось переименовать " + tmp);
      }
   }

   private Snap read(String uid) throws IOException {
      try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(this.file(uid)))))) {
         if (in.readInt() != MAGIC) {
            throw new IOException("неизвестный формат");
         }

         String world = in.readUTF();
         int x = in.readInt();
         int y = in.readInt();
         int z = in.readInt();
         int w = in.readInt();
         int d = in.readInt();
         int h = in.readInt();
         int n = in.readInt();
         List<String> palette = new ArrayList<>(n);
         for (int k = 0; k < n; k++) {
            palette.add(in.readUTF());
         }

         int[] cells = new int[w * d * h];
         for (int k = 0; k < cells.length; k++) {
            cells[k] = readVarInt(in);
         }

         return new Snap(world, x, y, z, w, d, h, palette, cells);
      }
   }

   /**
    * Вернуть местность под постройкой uid. false — слепка нет (постройка старше этой механики): вызывающий решает, что
    * делать с блоками. Восстановление идёт партиями по тикам; done вызывается в главном потоке по окончании.
    */
   public boolean restore(String uid, Runnable done) {
      java.util.concurrent.CompletableFuture<Snap> mem = this.pending.get(uid);
      if (mem == null && !this.file(uid).isFile()) {
         return false;
      }

      if (mem != null) {
         mem.thenAccept(s -> Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.apply(uid, s, done)));
      } else {
         Bukkit.getScheduler().runTaskAsynchronously(this.ctx.plugin, () -> {
            try {
               Snap s = this.read(uid);
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.apply(uid, s, done));
            } catch (IOException e) {
               this.ctx.plugin.getLogger().warning("Слепок местности " + uid + " не прочитан: " + e.getMessage());
            }
         });
      }

      return true;
   }

   private void apply(String uid, Snap s, Runnable done) {
      World w = Bukkit.getWorld(s.world());
      if (w == null) {
         this.ctx.plugin.getLogger().warning("Слепок местности " + uid + ": нет мира " + s.world());
         return;
      }

      BlockData[] data = new BlockData[s.palette().size()];
      for (int k = 0; k < data.length; k++) {
         data[k] = ConstructionService.safeData(s.palette().get(k));
      }

      int perTick = Math.max(2000, this.ctx.plugin.getConfig().getInt("construction.restore-blocks-per-tick", 20000));
      new BukkitRunnable() {
         int i = 0;

         @Override
         public void run() {
            int budget = perTick;
            int total = s.cells().length;
            while (budget-- > 0 && this.i < total) {
               int k = this.i++;
               int rx = k % s.w();
               int rz = k / s.w() % s.d();
               int ry = k / (s.w() * s.d());
               var b = w.getBlockAt(s.x() + rx, s.y() + ry, s.z() + rz);
               BlockData want = data[s.cells()[k]];
               if (!b.getBlockData().equals(want)) {
                  b.setBlockData(want, false);
               }
            }

            if (this.i >= total) {
               this.cancel();
               TerrainSnapshots.this.forget(uid);
               if (done != null) {
                  done.run();
               }
            }
         }
      }.runTaskTimer(this.ctx.plugin, 1L, 1L);
   }

   /** Удалить слепок (постройка исчезла без сноса блоков). */
   public void forget(String uid) {
      this.pending.remove(uid);
      File f = this.file(uid);
      if (f.isFile() && !f.delete()) {
         this.ctx.plugin.getLogger().warning("Не удалось удалить слепок местности " + f);
      }
   }

   private static void writeVarInt(DataOutputStream out, int v) throws IOException {
      while ((v & ~0x7F) != 0) {
         out.writeByte(v & 0x7F | 0x80);
         v >>>= 7;
      }

      out.writeByte(v);
   }

   private static int readVarInt(DataInputStream in) throws IOException {
      int v = 0;
      int shift = 0;
      while (true) {
         int b = in.readUnsignedByte();
         v |= (b & 0x7F) << shift;
         if ((b & 0x80) == 0) {
            return v;
         }

         shift += 7;
      }
   }
}
