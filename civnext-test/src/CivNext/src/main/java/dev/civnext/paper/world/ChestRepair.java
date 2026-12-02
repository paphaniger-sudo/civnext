package dev.civnext.paper.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.Plugin;

/**
 * Ремонт половинок сундуков в мире. Старые сборки ставили в постройках type=left/right наоборот, и двойные
 * сундуки выглядели «сломанными» половинками и не открывались как двойные. В ванили такая половинка невозможна
 * (игра сбрасывает её при обновлении соседа), поэтому трогаем только их: сбрасываем и собираем в пару с соседним
 * одиночным сундуком того же направления. Содержимое сохраняется — меняется только состояние блока.
 */
public final class ChestRepair implements Listener {
   private final Plugin plugin;

   public ChestRepair(Plugin plugin) {
      this.plugin = plugin;
   }

   /** Чанки, загруженные до включения плагина (спавн), событие загрузки не получат — чиним их сразу. */
   public void repairLoaded() {
      int n = 0;

      for (World w : Bukkit.getWorlds()) {
         for (Chunk c : w.getLoadedChunks()) {
            n += repair(c);
         }
      }

      if (n > 0) {
         this.plugin.getLogger().info("Починено половинок сундуков: " + n);
      }
   }

   @EventHandler
   public void onLoad(ChunkLoadEvent e) {
      Chunk c = e.getChunk();
      Bukkit.getScheduler().runTask(this.plugin, () -> {
         if (c.isLoaded()) {
            repair(c);
         }
      });
   }

   private static boolean isChest(Material m) {
      return m == Material.CHEST || m == Material.TRAPPED_CHEST;
   }

   public static int repair(Chunk c) {
      List<Block> broken = new ArrayList<>();

      for (BlockState st : c.getTileEntities(b -> isChest(b.getType()), false)) {
         Block b = st.getBlock();
         if (b.getBlockData() instanceof Chest d && d.getType() != Type.SINGLE && !validHalf(b, d)) {
            broken.add(b);
         }
      }

      if (broken.isEmpty()) {
         return 0;
      }

      for (Block b : broken) {
         Chest d = (Chest)b.getBlockData();
         d.setType(Type.SINGLE);
         b.setBlockData(d, false);
      }

      Set<Block> paired = new HashSet<>();

      for (Block b : broken) {
         if (!paired.contains(b) && b.getBlockData() instanceof Chest d && d.getType() == Type.SINGLE) {
            BlockFace cw = clockwise(d.getFacing());

            for (BlockFace side : new BlockFace[]{cw, cw.getOppositeFace()}) {
               Block nb = neighbor(b, side);
               if (nb != null
                  && nb.getType() == b.getType()
                  && !paired.contains(nb)
                  && nb.getBlockData() instanceof Chest o
                  && o.getFacing() == d.getFacing()
                  && o.getType() == Type.SINGLE) {
                  d.setType(side == cw ? Type.LEFT : Type.RIGHT);
                  o.setType(side == cw ? Type.RIGHT : Type.LEFT);
                  b.setBlockData(d, false);
                  nb.setBlockData(o, false);
                  paired.add(b);
                  paired.add(nb);
                  break;
               }
            }
         }
      }

      return broken.size();
   }

   /** Правильная половинка: в стороне пары стоит такой же сундук с тем же направлением и противоположным типом. */
   private static boolean validHalf(Block b, Chest d) {
      BlockFace side = d.getType() == Type.LEFT ? clockwise(d.getFacing()) : clockwise(d.getFacing()).getOppositeFace();
      Block nb = neighbor(b, side);
      if (nb == null) {
         return true;
      }

      Type want = d.getType() == Type.LEFT ? Type.RIGHT : Type.LEFT;
      return nb.getType() == b.getType() && nb.getBlockData() instanceof Chest o && o.getFacing() == d.getFacing() && o.getType() == want;
   }

   /** Соседний блок, только если его чанк уже загружен (не грузим чанки ради ремонта). */
   private static Block neighbor(Block b, BlockFace side) {
      int x = b.getX() + side.getModX();
      int z = b.getZ() + side.getModZ();
      return b.getWorld().isChunkLoaded(x >> 4, z >> 4) ? b.getWorld().getBlockAt(x, b.getY(), z) : null;
   }

   private static BlockFace clockwise(BlockFace f) {
      return switch (f) {
         case NORTH -> BlockFace.EAST;
         case EAST -> BlockFace.SOUTH;
         case SOUTH -> BlockFace.WEST;
         default -> BlockFace.NORTH;
      };
   }
}
