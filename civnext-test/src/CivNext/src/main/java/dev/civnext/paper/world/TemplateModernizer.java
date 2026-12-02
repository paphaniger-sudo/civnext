package dev.civnext.paper.world;

import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Bisected.Half;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Gate;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.Wall;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.block.data.type.Stairs.Shape;
import org.bukkit.block.data.type.Wall.Height;

public final class TemplateModernizer {
   private static final BlockFace[] SIDES = new BlockFace[]{BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};
   private static final Set<Material> TALL_PLANTS = EnumSet.of(
      Material.SUNFLOWER, Material.LILAC, Material.TALL_GRASS, Material.LARGE_FERN, Material.ROSE_BUSH, Material.PEONY
   );
   private static final Set<Material> NO_CONNECT = EnumSet.of(
      Material.BARRIER, Material.PUMPKIN, Material.CARVED_PUMPKIN, Material.JACK_O_LANTERN, Material.MELON
   );
   private final Map<Long, BlockData> at = new HashMap<>();

   private TemplateModernizer() {
   }

   private static long key(int x, int y, int z) {
      return (long)(x & 4194303) << 42 | (long)(y & 1048575) << 22 | z & 4194303;
   }

   private BlockData get(int x, int y, int z) {
      return this.at.get(key(x, y, z));
   }

   public static Template modernize(Template t, LegacyBlockMapper legacy, Map<String, Integer> unknown) {
      return new TemplateModernizer().run(t, legacy, unknown);
   }

   private Template run(Template t, LegacyBlockMapper legacy, Map<String, Integer> unknown) {
      List<TemplateBlock> src = t.blocks();
      BlockData[] data = new BlockData[src.size()];

      for (int i = 0; i < src.size(); i++) {
         TemplateBlock b = src.get(i);
         if (b.marker() == null) {
            BlockData bd;
            if (b.spec().startsWith("legacy:")) {
               int id = b.legacyId();
               int d = b.legacyData();
               if (id == 0) {
                  continue;
               }

               bd = legacy.map(id, d);
               if (bd.getMaterial() == Material.STONE && (id != 1 || d != 0) && unknown != null) {
                  unknown.merge(id + ":" + d, 1, Integer::sum);
               }
            } else {
               try {
                  bd = Bukkit.createBlockData(b.spec());
               } catch (IllegalArgumentException e) {
                  continue;
               }
            }

            if (!bd.getMaterial().isAir()) {
               data[i] = bd;
               this.at.put(key(b.x(), b.y(), b.z()), bd);
            }
         }
      }

      for (int i = 0; i < data.length; i++) {
         BlockData bd = data[i];
         if (bd != null) {
            TemplateBlock b = src.get(i);
            if (bd instanceof Leaves l) {
               l.setPersistent(true);
            }

            if (bd instanceof Door d
               && d.getHalf() == Half.TOP
               && this.get(b.x(), b.y() - 1, b.z()) instanceof Door lower
               && lower.getMaterial() == d.getMaterial()) {
               d.setFacing(lower.getFacing());
               d.setOpen(lower.isOpen());
               lower.setHinge(d.getHinge());
            }

            if (TALL_PLANTS.contains(bd.getMaterial()) && bd instanceof Bisected top && top.getHalf() == Half.TOP) {
               BlockData lower = this.get(b.x(), b.y() - 1, b.z());
               if (lower != null && TALL_PLANTS.contains(lower.getMaterial()) && lower.getMaterial() != bd.getMaterial()) {
                  Bisected fixed = (Bisected)lower.getMaterial().createBlockData();
                  fixed.setHalf(Half.TOP);
                  data[i] = fixed;
                  this.at.put(key(b.x(), b.y(), b.z()), fixed);
               }
            }
         }
      }

      for (int i = 0; i < data.length; i++) {
         BlockData bd = data[i];
         if (bd != null) {
            TemplateBlock b = src.get(i);
            int x = b.x();
            int y = b.y();
            int z = b.z();
            if (bd instanceof Stairs s) {
               s.setShape(this.stairsShape(s, x, y, z));
            }

            TemplateModernizer.Kind k = kind(bd);
            if (k == TemplateModernizer.Kind.WALL && bd instanceof Wall w) {
               boolean[] c = new boolean[4];

               for (int f = 0; f < 4; f++) {
                  c[f] = connects(k, this.get(x + SIDES[f].getModX(), y, z + SIDES[f].getModZ()), SIDES[f]);
                  w.setHeight(SIDES[f], c[f] ? Height.LOW : Height.NONE);
               }

               boolean straight = c[0] && c[2] && !c[1] && !c[3] || c[1] && c[3] && !c[0] && !c[2];
               w.setUp(!straight);
            } else if (k != TemplateModernizer.Kind.NONE && bd instanceof MultipleFacing mf) {
               for (BlockFace f : SIDES) {
                  if (mf.getAllowedFaces().contains(f)) {
                     mf.setFace(f, connects(k, this.get(x + f.getModX(), y, z + f.getModZ()), f));
                  }
               }
            }
         }
      }

      this.pairChests(src, data);
      List<TemplateBlock> out = new ArrayList<>(src.size());

      for (int i = 0; i < src.size(); i++) {
         TemplateBlock b = src.get(i);
         if (b.marker() != null) {
            out.add(b);
         } else if (data[i] != null) {
            out.add(new TemplateBlock(b.x(), b.y(), b.z(), data[i].getAsString(), b.signLines(), null));
         } else if (!b.isAir() && !b.spec().startsWith("legacy:")) {
            out.add(b);
         }
      }

      return new Template(t.id(), t.sizeX(), t.sizeY(), t.sizeZ(), out);
   }

   /**
    * Сундуки шаблонов без модернизации (сгенерированные, .schem): собрать соседние одиночные в пары.
    * Метки (функциональные сундуки) не трогает — их ставит ConstructionService.
    */
   public static Template pairChests(Template t) {
      TemplateModernizer m = new TemplateModernizer();
      List<TemplateBlock> src = t.blocks();
      BlockData[] data = new BlockData[src.size()];
      boolean any = false;

      for (int i = 0; i < src.size(); i++) {
         TemplateBlock b = src.get(i);
         if (b.marker() == null && !b.spec().startsWith("legacy:") && b.spec().contains("chest")) {
            try {
               BlockData bd = Bukkit.createBlockData(b.spec());
               if (bd instanceof Chest) {
                  data[i] = bd;
                  m.at.put(key(b.x(), b.y(), b.z()), bd);
                  any = true;
               }
            } catch (IllegalArgumentException e) {
            }
         }
      }

      if (!any) {
         return t;
      }

      m.pairChests(src, data);
      List<TemplateBlock> out = new ArrayList<>(src.size());

      for (int i = 0; i < src.size(); i++) {
         TemplateBlock b = src.get(i);
         out.add(data[i] == null ? b : new TemplateBlock(b.x(), b.y(), b.z(), data[i].getAsString(), b.signLines(), null));
      }

      return new Template(t.id(), t.sizeX(), t.sizeY(), t.sizeZ(), out);
   }

   /**
    * Пары сундуков по правилу ванили: type=left — вторая половина по часовой стрелке от facing, right — против.
    * Половинки без правильной пары сбрасываются, соседние одиночные собираются в пары так, как их соединил бы
    * сам игрок (сначала по часовой стрелке). В 1.8 соседние сундуки сливались всегда, поэтому если оба смотрят
    * вдоль линии пары, их разворачивают поперёк — лицом к свободной стороне.
    */
   private void pairChests(List<TemplateBlock> src, BlockData[] data) {
      Set<Long> paired = new HashSet<>();

      for (int i = 0; i < data.length; i++) {
         if (data[i] instanceof Chest c && c.getType() != Type.SINGLE) {
            TemplateBlock b = src.get(i);
            BlockFace side = c.getType() == Type.LEFT ? clockwise(c.getFacing()) : counterClockwise(c.getFacing());
            Type want = c.getType() == Type.LEFT ? Type.RIGHT : Type.LEFT;
            if (this.get(b.x() + side.getModX(), b.y(), b.z() + side.getModZ()) instanceof Chest o
               && o.getMaterial() == c.getMaterial()
               && o.getFacing() == c.getFacing()
               && o.getType() == want) {
               paired.add(key(b.x(), b.y(), b.z()));
            } else {
               c.setType(Type.SINGLE);
            }
         }
      }

      for (int i = 0; i < data.length; i++) {
         if (data[i] instanceof Chest c && c.getType() == Type.SINGLE) {
            TemplateBlock b = src.get(i);
            int x = b.x();
            int y = b.y();
            int z = b.z();
            if (!paired.contains(key(x, y, z))) {
               for (BlockFace side : SIDES) {
                  int nx = x + side.getModX();
                  int nz = z + side.getModZ();
                  if (this.get(nx, y, nz) instanceof Chest o
                     && o.getMaterial() == c.getMaterial()
                     && o.getType() == Type.SINGLE
                     && !paired.contains(key(nx, y, nz))) {
                     BlockFace face = across(c.getFacing(), side)
                        ? c.getFacing()
                        : (across(o.getFacing(), side) ? o.getFacing() : this.openFace(x, y, z, nx, nz, side));
                     c.setFacing(face);
                     o.setFacing(face);
                     boolean cw = side == clockwise(face);
                     c.setType(cw ? Type.LEFT : Type.RIGHT);
                     o.setType(cw ? Type.RIGHT : Type.LEFT);
                     paired.add(key(x, y, z));
                     paired.add(key(nx, y, nz));
                     break;
                  }
               }
            }
         }
      }
   }

   /** Направление поперёк линии пары (иначе сундуки не соединятся). */
   private static boolean across(BlockFace face, BlockFace side) {
      return axisX(face) != axisX(side);
   }

   /** Из двух направлений поперёк пары — то, где перед обоими сундуками нет сплошного блока. */
   private BlockFace openFace(int x, int y, int z, int nx, int nz, BlockFace side) {
      BlockFace a = clockwise(side);
      BlockFace b = counterClockwise(side);
      return !this.blocked(x, y, z, a) && !this.blocked(nx, y, nz, a) ? a : (!this.blocked(x, y, z, b) && !this.blocked(nx, y, nz, b) ? b : a);
   }

   private boolean blocked(int x, int y, int z, BlockFace f) {
      BlockData d = this.get(x + f.getModX(), y, z + f.getModZ());
      return d != null && d.getMaterial().isOccluding();
   }

   private Shape stairsShape(Stairs s, int x, int y, int z) {
      BlockFace f = s.getFacing();
      if (this.get(x + f.getModX(), y, z + f.getModZ()) instanceof Stairs behind && behind.getHalf() == s.getHalf()) {
         BlockFace bf = behind.getFacing();
         if (axisX(bf) != axisX(f) && this.canTakeShape(s, x - bf.getModX(), y, z - bf.getModZ())) {
            return bf == counterClockwise(f) ? Shape.OUTER_LEFT : Shape.OUTER_RIGHT;
         }
      }

      if (this.get(x - f.getModX(), y, z - f.getModZ()) instanceof Stairs front && front.getHalf() == s.getHalf()) {
         BlockFace ff = front.getFacing();
         if (axisX(ff) != axisX(f) && this.canTakeShape(s, x + ff.getModX(), y, z + ff.getModZ())) {
            return ff == counterClockwise(f) ? Shape.INNER_LEFT : Shape.INNER_RIGHT;
         }
      }

      return Shape.STRAIGHT;
   }

   private boolean canTakeShape(Stairs s, int x, int y, int z) {
      return !(this.get(x, y, z) instanceof Stairs o && o.getFacing() == s.getFacing() && o.getHalf() == s.getHalf());
   }

   private static boolean axisX(BlockFace f) {
      return f == BlockFace.EAST || f == BlockFace.WEST;
   }

   private static BlockFace counterClockwise(BlockFace f) {
      return switch (f) {
         case NORTH -> BlockFace.WEST;
         case WEST -> BlockFace.SOUTH;
         case SOUTH -> BlockFace.EAST;
         default -> BlockFace.NORTH;
      };
   }

   private static BlockFace clockwise(BlockFace f) {
      return switch (f) {
         case NORTH -> BlockFace.EAST;
         default -> BlockFace.NORTH;
         case SOUTH -> BlockFace.WEST;
         case EAST -> BlockFace.SOUTH;
      };
   }

   private static TemplateModernizer.Kind kind(BlockData bd) {
      if (bd instanceof Wall) {
         return TemplateModernizer.Kind.WALL;
      } else {
         Material m = bd.getMaterial();
         String n = m.name();
         if (m == Material.NETHER_BRICK_FENCE) {
            return TemplateModernizer.Kind.NETHER_FENCE;
         } else if (n.endsWith("_FENCE")) {
            return TemplateModernizer.Kind.FENCE;
         } else {
            return !n.endsWith("_PANE") && m != Material.IRON_BARS ? TemplateModernizer.Kind.NONE : TemplateModernizer.Kind.PANE;
         }
      }
   }

   private static boolean connects(TemplateModernizer.Kind k, BlockData nb, BlockFace towards) {
      if (nb == null) {
         return false;
      }

      TemplateModernizer.Kind nk = kind(nb);
      boolean gate = nb instanceof Gate;
      switch (k) {
         case FENCE:
         case NETHER_FENCE:
            if (nk == k || gate) {
               return true;
            }
            break;
         case PANE:
            if (nk == TemplateModernizer.Kind.PANE || nk == TemplateModernizer.Kind.WALL) {
               return true;
            }
            break;
         case WALL:
            if (nk == TemplateModernizer.Kind.WALL || nk == TemplateModernizer.Kind.PANE || gate) {
               return true;
            }
            break;
         default:
            return false;
      }

      if (nk == TemplateModernizer.Kind.NONE && !(nb instanceof Leaves) && !NO_CONNECT.contains(nb.getMaterial())) {
         try {
            return nb.isFaceSturdy(towards.getOppositeFace(), BlockSupport.FULL);
         } catch (Throwable e) {
            return nb.getMaterial().isOccluding();
         }
      } else {
         return false;
      }
   }

   private enum Kind {
      NONE,
      FENCE,
      NETHER_FENCE,
      PANE,
      WALL;
   }
}
