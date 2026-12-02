package dev.civnext.paper.civ;

import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import io.papermc.paper.math.Position;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

public final class BuildPreview {
   private final CivContext ctx;
   private final Map<UUID, BuildPreview.Active> active = new HashMap<>();

   public BuildPreview(CivContext ctx) {
      this.ctx = ctx;
   }

   public int show(Player p, Template t, int x, int y, int z, Object payload) {
      this.clear(p);
      World w = p.getWorld();
      int sx = t.sizeX();
      int sy = t.sizeY();
      int sz = t.sizeZ();
      BitSet solid = new BitSet(sx * sy * sz);

      for (TemplateBlock b : t.blocks()) {
         if ((!b.isAir() || b.marker() != null) && inBox(b, sx, sy, sz)) {
            solid.set((b.y() * sz + b.z()) * sx + b.x());
         }
      }

      Map<Position, BlockData> fake = new HashMap<>();
      List<int[]> cells = new ArrayList<>();

      for (TemplateBlock b : t.blocks()) {
         if ((!b.isAir() || b.marker() != null) && (!inBox(b, sx, sy, sz) || !buried(solid, b.x(), b.y(), b.z(), sx, sy, sz))) {
            BlockData d = "control".equals(b.marker()) ? Material.OBSIDIAN.createBlockData() : this.dataOf(b);
            put(fake, cells, x + b.x(), y + b.y(), z + b.z(), d);
         }
      }

      int zw = t.chunksX() * 16;
      int zd = t.chunksZ() * 16;
      int zh = this.ctx.construction.clearHeight(t);
      long volume = (long)zw * zd * zh;
      if (volume <= this.ctx.plugin.getConfig().getInt("construction.preview-clear-max-volume", 400000)) {
         BlockData air = Material.AIR.createBlockData();

         for (int ry = 0; ry < zh; ry++) {
            for (int rz = 0; rz < zd; rz++) {
               for (int rx = 0; rx < zw; rx++) {
                  boolean solidHere = rx < sx && ry < sy && rz < sz && solid.get((ry * sz + rz) * sx + rx);
                  if (!solidHere && !w.getBlockAt(x + rx, y + ry, z + rz).getType().isAir()) {
                     put(fake, cells, x + rx, y + ry, z + rz, air);
                  }
               }
            }
         }
      }

      BlockData bedrock = Material.BEDROCK.createBlockData();

      for (int[] c : ConstructionService.ringCells(x, y, z, t.chunksX() * 16, t.chunksZ() * 16, t.sizeY())) {
         put(fake, cells, c[0], c[1], c[2], bedrock);
      }

      p.sendMultiBlockChange(fake);
      int seconds = this.ctx.plugin.getConfig().getInt("construction.preview-seconds", 60);
      BukkitTask task = Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
         if (this.active.containsKey(p.getUniqueId())) {
            this.clear(p);
            if (p.isOnline()) {
               Msg.info(p, "§7Превью здания скрыто (время вышло).");
            }
         }
      }, seconds * 20L);
      this.active.put(p.getUniqueId(), new BuildPreview.Active(w.getName(), cells, task, payload));
      return cells.size();
   }

   public Object payload(Player p) {
      BuildPreview.Active a = this.active.get(p.getUniqueId());
      return a == null ? null : a.payload();
   }

   public void clear(Player p) {
      BuildPreview.Active a = this.active.remove(p.getUniqueId());
      if (a != null) {
         a.expire().cancel();
         World w = Bukkit.getWorld(a.world());
         if (w != null && p.isOnline() && p.getWorld().equals(w)) {
            Map<Position, BlockData> real = new HashMap<>();

            for (int[] c : a.cells()) {
               real.put(Position.block(c[0], c[1], c[2]), w.getBlockAt(c[0], c[1], c[2]).getBlockData());
            }

            p.sendMultiBlockChange(real);
         }
      }
   }

   public void clearAll() {
      for (UUID id : List.copyOf(this.active.keySet())) {
         Player p = Bukkit.getPlayer(id);
         if (p != null) {
            this.clear(p);
         }
      }

      this.active.clear();
   }

   public boolean has(Player p) {
      return this.active.containsKey(p.getUniqueId());
   }

   private static void put(Map<Position, BlockData> m, List<int[]> cells, int x, int y, int z, BlockData d) {
      if (m.put(Position.block(x, y, z), d) == null) {
         cells.add(new int[]{x, y, z});
      }
   }

   private static boolean inBox(TemplateBlock b, int sx, int sy, int sz) {
      return b.x() >= 0 && b.y() >= 0 && b.z() >= 0 && b.x() < sx && b.y() < sy && b.z() < sz;
   }

   private static boolean buried(BitSet solid, int x, int y, int z, int sx, int sy, int sz) {
      return x != 0 && y != 0 && z != 0 && x != sx - 1 && y != sy - 1 && z != sz - 1
         ? solid.get((y * sz + z) * sx + x - 1)
            && solid.get((y * sz + z) * sx + x + 1)
            && solid.get(((y - 1) * sz + z) * sx + x)
            && solid.get(((y + 1) * sz + z) * sx + x)
            && solid.get((y * sz + z - 1) * sx + x)
            && solid.get((y * sz + z + 1) * sx + x)
         : false;
   }

   private BlockData dataOf(TemplateBlock b) {
      if (b.spec().startsWith("legacy:")) {
         return this.ctx.legacy.map(b.legacyId(), b.legacyData());
      }

      try {
         return Bukkit.createBlockData(b.spec());
      } catch (IllegalArgumentException e) {
         return Material.STONE.createBlockData();
      }
   }

   private record Active(String world, List<int[]> cells, BukkitTask expire, Object payload) {
   }
}
