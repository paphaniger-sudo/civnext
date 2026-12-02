package dev.civnext.core.template;

public final class Legacy18 {
   private static final String[] COLORS = new String[]{
      "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
   };
   private static final String[] WOODS = new String[]{"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"};
   private static final String[] STAIRS = new String[]{"east", "west", "south", "north"};
   private static final String[] WALL = new String[]{"north", "north", "north", "south", "west", "east", "north", "north"};
   private static final String[] FACING6 = new String[]{"down", "up", "north", "south", "west", "east", "down", "down"};
   private static final String[] SWNE = new String[]{"south", "west", "north", "east"};
   private static final String[] DOOR = new String[]{"east", "south", "west", "north"};
   private static final String[] TRAPDOOR = new String[]{"north", "south", "west", "east"};
   private static final String[] RAIL = new String[]{
      "north_south",
      "east_west",
      "ascending_east",
      "ascending_west",
      "ascending_north",
      "ascending_south",
      "south_east",
      "south_west",
      "north_west",
      "north_east"
   };
   private static final String[] SLABS = new String[]{
      "smooth_stone", "sandstone", "petrified_oak", "cobblestone", "brick", "stone_brick", "nether_brick", "quartz"
   };

   private Legacy18() {
   }

   public static String spec(int id, int d) {
      String s = name(id, d & 15);
      return s == null ? null : "minecraft:" + s;
   }

   private static String stairs(String base, int d) {
      return base + "_stairs[facing=" + STAIRS[d & 3] + ",half=" + ((d & 4) != 0 ? "top" : "bottom") + ",shape=straight]";
   }

   private static String door(String base, int d) {
      return (d & 8) != 0
         ? base + "_door[half=upper,hinge=" + ((d & 1) != 0 ? "right" : "left") + ",powered=" + ((d & 2) != 0) + "]"
         : base + "_door[half=lower,facing=" + DOOR[d & 3] + ",open=" + ((d & 4) != 0) + "]";
   }

   private static String torch(String floor, String wall, int d) {
      return switch (d & 7) {
         case 1 -> wall + "[facing=east]";
         case 2 -> wall + "[facing=west]";
         case 3 -> wall + "[facing=south]";
         case 4 -> wall + "[facing=north]";
         default -> floor;
      };
   }

   private static String button(String base, int d) {
      String p = ",powered=" + ((d & 8) != 0) + "]";

      return switch (d & 7) {
         case 0 -> base + "[face=ceiling,facing=north" + p;
         case 1 -> base + "[face=wall,facing=east" + p;
         case 2 -> base + "[face=wall,facing=west" + p;
         case 3 -> base + "[face=wall,facing=south" + p;
         case 4 -> base + "[face=wall,facing=north" + p;
         default -> base + "[face=floor,facing=north" + p;
      };
   }

   private static String axisLog(String wood, int d, String suffixLog, String suffixWood) {
      return switch (d & 12) {
         case 4 -> wood + suffixLog + "[axis=x]";
         case 8 -> wood + suffixLog + "[axis=z]";
         case 12 -> wood + suffixWood + "[axis=y]";
         default -> wood + suffixLog + "[axis=y]";
      };
   }

   private static String name(int id, int d) {
      return switch (id) {
         case 0, 36, 119, 209 -> "air";
         case 1 -> new String[]{"stone", "granite", "polished_granite", "diorite", "polished_diorite", "andesite", "polished_andesite", "stone"}[d & 7];
         case 2 -> "grass_block";
         case 3 -> d == 1 ? "coarse_dirt" : (d == 2 ? "podzol" : "dirt");
         case 4 -> "cobblestone";
         case 5 -> WOODS[Math.min(d & 7, 5)] + "_planks";
         case 6 -> WOODS[Math.min(d & 7, 5)] + "_sapling";
         case 7 -> "bedrock";
         case 8, 9 -> "water[level=" + (id == 9 ? 0 : d) + "]";
         case 10, 11 -> "lava[level=" + (id == 11 ? 0 : d) + "]";
         case 12 -> d == 1 ? "red_sand" : "sand";
         case 13 -> "gravel";
         case 14 -> "gold_ore";
         case 15 -> "iron_ore";
         case 16 -> "coal_ore";
         case 17 -> axisLog(WOODS[d & 3], d, "_log", "_wood");
         case 18 -> WOODS[d & 3] + "_leaves[persistent=true]";
         case 19 -> d == 1 ? "wet_sponge" : "sponge";
         case 20 -> "glass";
         case 21 -> "lapis_ore";
         case 22 -> "lapis_block";
         case 23 -> "dispenser[facing=" + FACING6[d & 7] + "]";
         case 24 -> d == 1 ? "chiseled_sandstone" : (d == 2 ? "cut_sandstone" : "sandstone");
         case 25 -> "note_block";
         case 26 -> "red_bed[facing=" + SWNE[d & 3] + ",part=" + ((d & 8) != 0 ? "head" : "foot") + "]";
         case 27 -> "powered_rail[shape=" + RAIL[Math.min(d & 7, 5)] + ",powered=" + ((d & 8) != 0) + "]";
         case 28 -> "detector_rail[shape=" + RAIL[Math.min(d & 7, 5)] + "]";
         case 29 -> "sticky_piston[facing=" + FACING6[d & 7] + "]";
         case 30 -> "cobweb";
         case 31 -> d == 0 ? "dead_bush" : (d == 2 ? "fern" : "short_grass");
         case 32 -> "dead_bush";
         case 33 -> "piston[facing=" + FACING6[d & 7] + "]";
         case 34 -> "piston_head[facing=" + FACING6[d & 7] + ",type=" + ((d & 8) != 0 ? "sticky" : "normal") + "]";
         case 35 -> COLORS[d] + "_wool";
         case 37 -> "dandelion";
         case 38 -> new String[]{
            "poppy",
            "blue_orchid",
            "allium",
            "azure_bluet",
            "red_tulip",
            "orange_tulip",
            "white_tulip",
            "pink_tulip",
            "oxeye_daisy",
            "poppy",
            "poppy",
            "poppy",
            "poppy",
            "poppy",
            "poppy",
            "poppy"
         }[d];
         case 39 -> "brown_mushroom";
         case 40 -> "red_mushroom";
         case 41 -> "gold_block";
         case 42 -> "iron_block";
         case 43 -> {
            switch (d) {
               case 8:
                  yield "smooth_stone";
               case 9:
                  yield "smooth_sandstone";
               case 15:
                  yield "smooth_quartz";
               default:
                  yield SLABS[d & 7] + "_slab[type=double]";
            }
         }
         case 44 -> SLABS[d & 7] + "_slab[type=" + ((d & 8) != 0 ? "top" : "bottom") + "]";
         case 45 -> "bricks";
         case 46 -> "tnt";
         case 47 -> "bookshelf";
         case 48 -> "mossy_cobblestone";
         case 49 -> "obsidian";
         case 50 -> torch("torch", "wall_torch", d);
         case 51 -> "fire";
         case 52 -> "spawner";
         case 53 -> stairs("oak", d);
         case 54 -> "chest[facing=" + WALL[d & 7] + "]";
         case 55 -> "redstone_wire[power=" + d + "]";
         case 56 -> "diamond_ore";
         case 57 -> "diamond_block";
         case 58 -> "crafting_table";
         case 59 -> "wheat[age=" + (d & 7) + "]";
         case 60 -> "farmland[moisture=" + (d & 7) + "]";
         case 61 -> "furnace[facing=" + WALL[d & 7] + "]";
         case 62 -> "furnace[facing=" + WALL[d & 7] + ",lit=true]";
         case 63 -> "oak_sign[rotation=" + d + "]";
         case 64 -> door("oak", d);
         case 65 -> "ladder[facing=" + WALL[d & 7] + "]";
         case 66 -> "rail[shape=" + RAIL[Math.min(d, 9)] + "]";
         case 67 -> stairs("cobblestone", d);
         case 68 -> "oak_wall_sign[facing=" + WALL[d & 7] + "]";
         case 69 -> {
            String p = ",powered=" + ((d & 8) != 0) + "]";
            switch (d & 7) {
               case 0:
                  yield "lever[face=ceiling,facing=west" + p;
               case 1:
                  yield "lever[face=wall,facing=east" + p;
               case 2:
                  yield "lever[face=wall,facing=west" + p;
               case 3:
                  yield "lever[face=wall,facing=south" + p;
               case 4:
                  yield "lever[face=wall,facing=north" + p;
               case 5:
                  yield "lever[face=floor,facing=north" + p;
               case 6:
                  yield "lever[face=floor,facing=east" + p;
               default:
                  yield "lever[face=ceiling,facing=north" + p;
            }
         }
         case 70 -> "stone_pressure_plate";
         case 71 -> door("iron", d);
         case 72 -> "oak_pressure_plate";
         case 73 -> "redstone_ore";
         case 74 -> "redstone_ore[lit=true]";
         case 75 -> torch("redstone_torch[lit=false]", "redstone_wall_torch", d).replace("wall_torch[", "wall_torch[lit=false,");
         case 76 -> torch("redstone_torch", "redstone_wall_torch", d);
         case 77 -> button("stone_button", d);
         case 78 -> "snow[layers=" + Math.min(8, (d & 7) + 1) + "]";
         case 79 -> "ice";
         case 80 -> "snow_block";
         case 81 -> "cactus[age=" + d + "]";
         case 82 -> "clay";
         case 83 -> "sugar_cane[age=" + d + "]";
         case 84 -> "jukebox";
         case 85 -> "oak_fence";
         case 86 -> "carved_pumpkin[facing=" + SWNE[d & 3] + "]";
         case 87 -> "netherrack";
         case 88 -> "soul_sand";
         case 89 -> "glowstone";
         case 90 -> "nether_portal[axis=" + (d == 2 ? "z" : "x") + "]";
         case 91 -> "jack_o_lantern[facing=" + SWNE[d & 3] + "]";
         case 92 -> "cake[bites=" + Math.min(d, 6) + "]";
         case 93, 94 -> "repeater[facing=" + SWNE[d & 3] + ",delay=" + ((d >> 2) + 1) + (id == 94 ? ",powered=true" : "") + "]";
         case 95 -> COLORS[d] + "_stained_glass";
         case 96 -> "oak_trapdoor[facing=" + TRAPDOOR[d & 3] + ",open=" + ((d & 4) != 0) + ",half=" + ((d & 8) != 0 ? "top" : "bottom") + "]";
         case 97 -> new String[]{
            "stone", "cobblestone", "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "chiseled_stone_bricks", "stone", "stone"
         }[d & 7];
         case 98 -> new String[]{"stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "chiseled_stone_bricks"}[d & 3];
         case 99, 100 -> {
            String b = id == 99 ? "brown_mushroom_block" : "red_mushroom_block";
            yield d != 10 && d != 15 ? (d == 0 ? b + "[north=false,east=false,south=false,west=false,up=false,down=false]" : b) : "mushroom_stem";
         }
         case 101 -> "iron_bars";
         case 102 -> "glass_pane";
         case 103 -> "melon";
         case 104 -> "pumpkin_stem[age=" + (d & 7) + "]";
         case 105 -> "melon_stem[age=" + (d & 7) + "]";
         case 106 -> "vine[south="
            + ((d & 1) != 0)
            + ",west="
            + ((d & 2) != 0)
            + ",north="
            + ((d & 4) != 0)
            + ",east="
            + ((d & 8) != 0)
            + ",up="
            + (d == 0)
            + "]";
         case 107 -> gate("oak", d);
         case 108 -> stairs("brick", d);
         case 109 -> stairs("stone_brick", d);
         case 110 -> "mycelium";
         case 111 -> "lily_pad";
         case 112 -> "nether_bricks";
         case 113 -> "nether_brick_fence";
         case 114 -> stairs("nether_brick", d);
         case 115 -> "nether_wart[age=" + (d & 3) + "]";
         case 116 -> "enchanting_table";
         case 117 -> "brewing_stand";
         case 118 -> d <= 0 ? "cauldron" : "water_cauldron[level=" + Math.min(3, d) + "]";
         case 120 -> "end_portal_frame[facing=" + SWNE[d & 3] + ",eye=" + ((d & 4) != 0) + "]";
         case 121 -> "end_stone";
         case 122 -> "dragon_egg";
         case 123 -> "redstone_lamp";
         case 124 -> "redstone_lamp[lit=true]";
         case 125 -> WOODS[Math.min(d & 7, 5)] + "_slab[type=double]";
         case 126 -> WOODS[Math.min(d & 7, 5)] + "_slab[type=" + ((d & 8) != 0 ? "top" : "bottom") + "]";
         case 127 -> "cocoa[facing=" + SWNE[d & 3] + ",age=" + Math.min(2, d >> 2) + "]";
         case 128 -> stairs("sandstone", d);
         case 129 -> "emerald_ore";
         case 130 -> "ender_chest[facing=" + WALL[d & 7] + "]";
         case 131 -> "tripwire_hook[facing=" + SWNE[d & 3] + ",attached=" + ((d & 4) != 0) + "]";
         case 132 -> "tripwire";
         case 133 -> "emerald_block";
         case 134 -> stairs("spruce", d);
         case 135 -> stairs("birch", d);
         case 136 -> stairs("jungle", d);
         case 137 -> "command_block";
         case 138 -> "beacon";
         case 139 -> d == 1 ? "mossy_cobblestone_wall" : "cobblestone_wall";
         case 140 -> "flower_pot";
         case 141 -> "carrots[age=" + (d & 7) + "]";
         case 142 -> "potatoes[age=" + (d & 7) + "]";
         case 143 -> button("oak_button", d);
         case 144 -> (d & 7) >= 2 ? "skeleton_wall_skull[facing=" + WALL[d & 7] + "]" : "skeleton_skull";
         case 145 -> new String[]{"anvil", "chipped_anvil", "damaged_anvil", "anvil"}[d >> 2 & 3] + "[facing=" + SWNE[d & 3] + "]";
         case 146 -> "trapped_chest[facing=" + WALL[d & 7] + "]";
         case 147 -> "light_weighted_pressure_plate";
         case 148 -> "heavy_weighted_pressure_plate";
         case 149, 150 -> "comparator[facing=" + SWNE[d & 3] + "]";
         case 151 -> "daylight_detector";
         case 152 -> "redstone_block";
         case 153 -> "nether_quartz_ore";
         case 154 -> "hopper[facing=" + (FACING6[d & 7].equals("up") ? "down" : FACING6[d & 7]) + "]";
         case 155 -> {
            switch (d) {
               case 1:
                  yield "chiseled_quartz_block";
               case 2:
                  yield "quartz_pillar[axis=y]";
               case 3:
                  yield "quartz_pillar[axis=x]";
               case 4:
                  yield "quartz_pillar[axis=z]";
               default:
                  yield "quartz_block";
            }
         }
         case 156 -> stairs("quartz", d);
         case 157 -> "activator_rail[shape=" + RAIL[Math.min(d & 7, 5)] + ",powered=" + ((d & 8) != 0) + "]";
         case 158 -> "dropper[facing=" + FACING6[d & 7] + "]";
         case 159 -> COLORS[d] + "_terracotta";
         case 160 -> COLORS[d] + "_stained_glass_pane";
         case 161 -> ((d & 1) == 0 ? "acacia" : "dark_oak") + "_leaves[persistent=true]";
         case 162 -> axisLog((d & 1) == 0 ? "acacia" : "dark_oak", d, "_log", "_wood");
         case 163 -> stairs("acacia", d);
         case 164 -> stairs("dark_oak", d);
         case 165 -> "slime_block";
         case 166 -> "barrier";
         case 167 -> "iron_trapdoor[facing=" + TRAPDOOR[d & 3] + ",open=" + ((d & 4) != 0) + ",half=" + ((d & 8) != 0 ? "top" : "bottom") + "]";
         case 168 -> d == 1 ? "prismarine_bricks" : (d == 2 ? "dark_prismarine" : "prismarine");
         case 169 -> "sea_lantern";
         case 170 -> "hay_block[axis=" + ((d & 12) == 4 ? "x" : ((d & 12) == 8 ? "z" : "y")) + "]";
         case 171 -> COLORS[d] + "_carpet";
         case 172 -> "terracotta";
         case 173 -> "coal_block";
         case 174 -> "packed_ice";
         case 175 -> {
            String[] p = new String[]{"sunflower", "lilac", "tall_grass", "large_fern", "rose_bush", "peony", "tall_grass", "tall_grass"};
            yield (d & 8) != 0 ? "sunflower[half=upper]" : p[d & 7] + "[half=lower]";
         }
         case 176 -> "white_banner[rotation=" + d + "]";
         case 177 -> "white_wall_banner[facing=" + WALL[d & 7] + "]";
         case 178 -> "daylight_detector[inverted=true]";
         case 179 -> d == 1 ? "chiseled_red_sandstone" : (d == 2 ? "cut_red_sandstone" : "red_sandstone");
         case 180 -> stairs("red_sandstone", d);
         case 181 -> d == 8 ? "smooth_red_sandstone" : "red_sandstone_slab[type=double]";
         case 182 -> "red_sandstone_slab[type=" + ((d & 8) != 0 ? "top" : "bottom") + "]";
         case 183 -> gate("spruce", d);
         case 184 -> gate("birch", d);
         case 185 -> gate("jungle", d);
         case 186 -> gate("dark_oak", d);
         case 187 -> gate("acacia", d);
         case 188 -> "spruce_fence";
         case 189 -> "birch_fence";
         case 190 -> "jungle_fence";
         case 191 -> "dark_oak_fence";
         case 192 -> "acacia_fence";
         case 193 -> door("spruce", d);
         case 194 -> door("birch", d);
         case 195 -> door("jungle", d);
         case 196 -> door("acacia", d);
         case 197 -> door("dark_oak", d);
         default -> null;
      };
   }

   private static String gate(String wood, int d) {
      return wood + "_fence_gate[facing=" + SWNE[d & 3] + ",open=" + ((d & 4) != 0) + "]";
   }
}
