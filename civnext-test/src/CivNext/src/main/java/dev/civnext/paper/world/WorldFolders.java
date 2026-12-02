package dev.civnext.paper.world;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;

/**
 * Где лежат файлы мира. С Minecraft 26.x все измерения хранятся внутри основного мира:
 * {@code <level-name>/dimensions/<ns>/<имя>/region}; до 26.x — {@code <мир>/region} (и DIM-1/DIM1 у ада и края).
 * Проверяем обе раскладки, чтобы код работал и на перенесённых, и на старых мирах.
 */
public final class WorldFolders {
   private WorldFolders() {
   }

   /** Папка level-name (основной мир) внутри контейнера миров. */
   public static File mainWorld() {
      String level = Bukkit.getWorlds().isEmpty() ? "world" : Bukkit.getWorlds().get(0).getName();
      return new File(Bukkit.getWorldContainer(), level);
   }

   /** Папка измерения по имени (для миров плагинов, например арены «factions»). */
   public static File dimension(String name) {
      File modern = new File(new File(new File(mainWorld(), "dimensions"), "minecraft"), name);
      if (modern.isDirectory()) {
         return modern;
      }

      return new File(Bukkit.getWorldContainer(), name);
   }

   /** Есть ли папка с таким миром в старой или новой раскладке. */
   public static boolean exists(String name) {
      return new File(Bukkit.getWorldContainer(), name).isDirectory()
         || new File(new File(new File(mainWorld(), "dimensions"), "minecraft"), name).isDirectory();
   }

   /** Папка region/ мира (первая существующая из возможных; иначе — самая вероятная). */
   public static File regionDir(World w) {
      List<File> c = new ArrayList<>();
      NamespacedKey key = w.getKey();
      File dims = new File(mainWorld(), "dimensions");
      c.add(new File(new File(new File(dims, key.getNamespace()), key.getKey()), "region"));
      c.add(new File(new File(new File(dims, "minecraft"), w.getName()), "region"));
      File folder = w.getWorldFolder();
      c.add(new File(folder, "region"));
      c.add(new File(new File(folder, "DIM-1"), "region"));
      c.add(new File(new File(folder, "DIM1"), "region"));

      for (File f : c) {
         if (f.isDirectory()) {
            return f;
         }
      }

      return c.get(0);
   }
}
