package dev.civnext.paper.civ;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

public final class UndoStore {
   private final File dir;

   public UndoStore(File dataFolder) {
      this.dir = new File(dataFolder, "undo");
   }

   private File file(String key) {
      return new File(this.dir, key.replaceAll("[^A-Za-z0-9_.\\-]", "_") + ".txt");
   }

   public void save(String key, World w, int x, int y, int z, int sx, int sy, int sz) throws IOException {
      this.dir.mkdirs();
      Map<String, Integer> palette = new HashMap<>();
      List<String> order = new ArrayList<>();
      StringBuilder body = new StringBuilder();

      for (int dy = 0; dy < sy; dy++) {
         for (int dz = 0; dz < sz; dz++) {
            for (int dx = 0; dx < sx; dx++) {
               String s = w.getBlockAt(x + dx, y + dy, z + dz).getBlockData().getAsString();
               Integer idx = palette.get(s);
               if (idx == null) {
                  idx = order.size();
                  palette.put(s, idx);
                  order.add(s);
               }

               body.append(idx).append((char)(dx == sx - 1 ? '\n' : ' '));
            }
         }
      }

      try (BufferedWriter out = Files.newBufferedWriter(this.file(key).toPath(), StandardCharsets.UTF_8)) {
         out.write(w.getName() + " " + x + " " + y + " " + z + " " + sx + " " + sy + " " + sz + "\n");
         out.write(order.size() + "\n");

         for (String s : order) {
            out.write(s + "\n");
         }

         out.write(body.toString());
      }
   }

   public boolean restore(String key) throws IOException {
      File f = this.file(key);
      if (!f.exists()) {
         return false;
      }

      try (BufferedReader in = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
         String[] h = in.readLine().split(" ");
         World w = Bukkit.getWorld(h[0]);
         if (w == null) {
            return false;
         }

         int x = Integer.parseInt(h[1]);
         int y = Integer.parseInt(h[2]);
         int z = Integer.parseInt(h[3]);
         int sx = Integer.parseInt(h[4]);
         int sy = Integer.parseInt(h[5]);
         int sz = Integer.parseInt(h[6]);
         int n = Integer.parseInt(in.readLine().trim());
         BlockData[] pal = new BlockData[n];

         for (int i = 0; i < n; i++) {
            pal[i] = Bukkit.createBlockData(in.readLine());
         }

         for (int dy = 0; dy < sy; dy++) {
            for (int dz = 0; dz < sz; dz++) {
               String[] row = in.readLine().trim().split(" ");

               for (int dx = 0; dx < sx; dx++) {
                  w.getBlockAt(x + dx, y + dy, z + dz).setBlockData(pal[Integer.parseInt(row[dx])], false);
               }
            }
         }
      }

      f.delete();
      return true;
   }

   public void delete(String key) {
      this.file(key).delete();
   }
}
