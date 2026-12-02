package dev.civnext.paper.world;

import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.civ.ConstructionService;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

public final class TemplatePaster {
   private final Plugin plugin;
   private final LegacyBlockMapper legacy;
   private final int blocksPerTick;

   public TemplatePaster(Plugin plugin, LegacyBlockMapper legacy, int blocksPerTick) {
      this.plugin = plugin;
      this.legacy = legacy;
      this.blocksPerTick = Math.max(500, blocksPerTick);
   }

   public void paste(final Template t, final World world, final int cx, final int cy, final int cz, final Consumer<List<TemplatePaster.MarkerPos>> onDone) {
      final boolean full = t.blocks().size() >= (long)t.sizeX() * t.sizeY() * t.sizeZ();
      final List<TemplatePaster.MarkerPos> markers = new ArrayList<>();
      (new BukkitRunnable() {
         int phase = full ? 1 : 0;
         long clearIndex = 0L;
         final long volume = (long)t.sizeX() * t.sizeY() * t.sizeZ();
         int blockIndex = 0;

         public void run() {
            int budget = TemplatePaster.this.blocksPerTick;
            if (this.phase == 0) {
               BlockData air = Material.AIR.createBlockData();

               while (budget-- > 0 && this.clearIndex < this.volume) {
                  long i = this.clearIndex++;
                  int x = (int)(i % t.sizeX());
                  int z = (int)(i / t.sizeX() % t.sizeZ());
                  int y = (int)(i / ((long)t.sizeX() * t.sizeZ()));
                  world.getBlockAt(cx + x, cy + y, cz + z).setBlockData(air, false);
               }

               if (this.clearIndex >= this.volume) {
                  this.phase = 1;
               }
            } else {
               List<TemplateBlock> list = t.blocks();

               while (budget-- > 0 && this.blockIndex < list.size()) {
                  TemplateBlock b = list.get(this.blockIndex++);
                  Block target = world.getBlockAt(cx + b.x(), cy + b.y(), cz + b.z());
                  if ("control".equals(b.marker())) {
                     target.setType(Material.OBSIDIAN, false);
                     markers.add(new TemplatePaster.MarkerPos("control", target.getX(), target.getY(), target.getZ(), b.signLines(), b.legacyData()));
                  } else if (ConstructionService.positional(b.marker())) {
                     target.setType(Material.AIR, false);
                     markers.add(new TemplatePaster.MarkerPos(b.marker(), target.getX(), target.getY(), target.getZ(), b.signLines(), b.legacyData()));
                  } else {
                     BlockData data = TemplatePaster.this.resolve(b);
                     target.setBlockData(data, false);
                     if (b.signLines() != null) {
                        if (b.marker() != null) {
                           markers.add(new TemplatePaster.MarkerPos(b.marker(), target.getX(), target.getY(), target.getZ(), b.signLines(), b.legacyData()));
                        }

                        if (target.getState() instanceof Sign sign) {
                           for (int i = 0; i < 4; i++) {
                              sign.getSide(Side.FRONT).line(i, Component.text(b.signLines()[i]));
                           }

                           sign.update(true, false);
                        }
                     }
                  }
               }

               if (this.blockIndex >= list.size()) {
                  this.cancel();
                  onDone.accept(markers);
               }
            }
         }
      }).runTaskTimer(this.plugin, 1L, 1L);
   }

   private BlockData resolve(TemplateBlock b) {
      if (b.spec().startsWith("legacy:")) {
         return this.legacy.map(b.legacyId(), b.legacyData());
      }

      try {
         return Bukkit.createBlockData(b.spec());
      } catch (IllegalArgumentException e) {
         return Material.STONE.createBlockData();
      }
   }

   public record MarkerPos(String marker, int x, int y, int z, String[] lines, int data) {
      public String key(String k) {
         if (this.lines == null) {
            return null;
         }

         for (String l : this.lines) {
            if (l != null && l.startsWith(k + ":")) {
               return l.substring(k.length() + 1).trim();
            }
         }

         return null;
      }
   }
}
