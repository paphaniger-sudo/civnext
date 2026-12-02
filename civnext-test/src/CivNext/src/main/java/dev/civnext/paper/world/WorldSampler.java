package dev.civnext.paper.world;

import dev.civnext.core.foundation.BlockSampler;
import dev.civnext.core.foundation.ReinforcementTable;
import org.bukkit.Material;
import org.bukkit.World;

public final class WorldSampler implements BlockSampler {
   private final World world;
   private final ReinforcementTable table;

   public WorldSampler(World world, ReinforcementTable table) {
      this.world = world;
      this.table = table;
   }

   @Override
   public double reinforcementAt(int x, int y, int z) {
      Material m = this.world.getBlockAt(x, y, z).getType();
      return this.table.valueOf(m.getKey().getKey(), m.isSolid());
   }

   @Override
   public int minY() {
      return this.world.getMinHeight();
   }
}
