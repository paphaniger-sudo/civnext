package dev.civnext.paper.civ;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

public final class CampRuntime {
   public final TreeMap<Integer, CampRuntime.Pos> firepit = new TreeMap<>();
   public final List<CampRuntime.Pos> furnaces = new ArrayList<>();
   public final List<CampRuntime.Pos> foodChests = new ArrayList<>();
   public final Set<CampRuntime.Pos> doors = new HashSet<>();
   public final Set<CampRuntime.Pos> growth = new HashSet<>();
   public final List<CampRuntime.Pos> gardenSigns = new ArrayList<>();
   public final List<CampRuntime.Pos> fires = new ArrayList<>();
   public CampRuntime.Pos sifterIn;
   public CampRuntime.Pos sifterOut;
   public CampRuntime.Pos control;
   public UUID hologram;

   public boolean isStructureContainer(CampRuntime.Pos p) {
      return this.foodChests.contains(p) || p.equals(this.sifterIn) || p.equals(this.sifterOut) || this.furnaces.contains(p);
   }

   public record Pos(String world, int x, int y, int z) {
      public static CampRuntime.Pos of(Block b) {
         return new CampRuntime.Pos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
      }

      public Block block() {
         World w = Bukkit.getWorld(this.world);
         return w == null ? null : w.getBlockAt(this.x, this.y, this.z);
      }

      public Location center() {
         World w = Bukkit.getWorld(this.world);
         return w == null ? null : new Location(w, this.x + 0.5, this.y + 0.5, this.z + 0.5);
      }
   }
}
