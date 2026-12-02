package dev.civnext.paper.world;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockState;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class WorldEditSchematics {
   private WorldEditSchematics() {
   }

   static Template load(String id, File file) throws IOException {
      ClipboardFormat format = ClipboardFormats.findByFile(file);
      if (format == null) {
         throw new IOException("Неизвестный формат схематика: " + file);
      }

      ClipboardReader reader = format.getReader(new FileInputStream(file));

      Clipboard clip;
      try {
         clip = reader.read();
      } catch (Throwable var16) {
         if (reader != null) {
            try {
               reader.close();
            } catch (Throwable var15) {
               var16.addSuppressed(var15);
            }
         }

         throw var16;
      }

      if (reader != null) {
         reader.close();
      }

      BlockVector3 min = clip.getRegion().getMinimumPoint();
      BlockVector3 max = clip.getRegion().getMaximumPoint();
      int sx = max.x() - min.x() + 1;
      int sy = max.y() - min.y() + 1;
      int sz = max.z() - min.z() + 1;
      List<TemplateBlock> blocks = new ArrayList<>();

      for (int y = 0; y < sy; y++) {
         for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
               BlockState st = clip.getBlock(min.add(x, y, z));
               String spec = st.getAsString().intern();
               if (!spec.equals("minecraft:air")) {
                  blocks.add(new TemplateBlock(x, y, z, spec, null, null));
               }
            }
         }
      }

      return new Template(id, sx, sy, sz, blocks);
   }
}
