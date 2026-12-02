package dev.civnext.paper.gui;

import java.util.Map;
import org.bukkit.Material;

public final class StructureIcons {
   private static final Map<String, Material> BY_ID = Map.ofEntries(
      Map.entry("town_hall", Material.BEACON),
      Map.entry("capitol", Material.NETHER_STAR),
      Map.entry("camp", Material.CAMPFIRE),
      Map.entry("library", Material.BOOKSHELF),
      Map.entry("university", Material.ENCHANTING_TABLE),
      Map.entry("school", Material.WRITABLE_BOOK),
      Map.entry("academy", Material.KNOWLEDGE_BOOK),
      Map.entry("research_lab", Material.BREWING_STAND),
      Map.entry("military_lab", Material.TNT),
      Map.entry("monument", Material.LODESTONE),
      Map.entry("museum", Material.PAINTING),
      Map.entry("theatre", Material.NOTE_BLOCK),
      Map.entry("cinema", Material.JUKEBOX),
      Map.entry("stadium", Material.GOLDEN_HELMET),
      Map.entry("amphitheatre", Material.GOLDEN_HELMET),
      Map.entry("broadcast_tower", Material.LIGHTNING_ROD),
      Map.entry("cafe", Material.CAKE),
      Map.entry("temple", Material.LECTERN),
      Map.entry("church", Material.BELL),
      Map.entry("cathedral", Material.BELL),
      Map.entry("altar", Material.SOUL_LANTERN),
      Map.entry("tomb", Material.SKELETON_SKULL),
      Map.entry("mosque", Material.SEA_LANTERN),
      Map.entry("pagoda", Material.CHERRY_SIGN),
      Map.entry("market", Material.EMERALD),
      Map.entry("stock_exchange", Material.GOLD_BLOCK),
      Map.entry("bank", Material.GOLD_INGOT),
      Map.entry("hotel", Material.RED_BED),
      Map.entry("shopping_center", Material.CHEST),
      Map.entry("store", Material.BARREL),
      Map.entry("granary", Material.HAY_BLOCK),
      Map.entry("grocer", Material.BREAD),
      Map.entry("cottage", Material.OAK_DOOR),
      Map.entry("mine", Material.IRON_PICKAXE),
      Map.entry("blacksmith", Material.ANVIL),
      Map.entry("factory", Material.BLAST_FURNACE),
      Map.entry("plant", Material.FURNACE),
      Map.entry("nuclear_plant", Material.CONDUIT),
      Map.entry("gunpowder_workshop", Material.GUNPOWDER),
      Map.entry("stone_quarry", Material.STONECUTTER),
      Map.entry("shipyard", Material.OAK_BOAT),
      Map.entry("trade_ship", Material.CHEST_MINECART),
      Map.entry("lighthouse", Material.SEA_LANTERN),
      Map.entry("road_station", Material.RAIL),
      Map.entry("barracks", Material.IRON_SWORD),
      Map.entry("dojo", Material.IRON_SWORD),
      Map.entry("arsenal", Material.CROSSBOW),
      Map.entry("castle", Material.STONE_BRICKS),
      Map.entry("fortress", Material.STONE_BRICK_WALL),
      Map.entry("scout_tower", Material.SPYGLASS),
      Map.entry("arrow_tower", Material.BOW),
      Map.entry("cannon_tower", Material.FIRE_CHARGE),
      Map.entry("tesla_tower", Material.LIGHTNING_ROD),
      Map.entry("floating_gardens", Material.LILY_PAD),
      Map.entry("chateau", Material.DARK_OAK_DOOR),
      Map.entry("farm", Material.WHEAT),
      Map.entry("rice_field", Material.WHEAT_SEEDS),
      Map.entry("quarry", Material.STONE_PICKAXE),
      Map.entry("sawmill", Material.IRON_AXE),
      Map.entry("windmill", Material.WHEAT),
      Map.entry("apiary", Material.HONEYCOMB),
      Map.entry("beehive", Material.BEEHIVE),
      Map.entry("pasture", Material.LEAD),
      Map.entry("fish_hatchery", Material.FISHING_ROD),
      Map.entry("fishing_boat", Material.COD),
      Map.entry("plantation", Material.SUGAR_CANE),
      Map.entry("trommel", Material.HOPPER)
   );
   public static final String[] CATEGORIES = new String[]{
      "all", "core", "economy", "science", "culture", "religion", "production", "military", "tile", "national", "wonder", "national_wonder"
   };

   private StructureIcons() {
   }

   public static String categoryName(String category) {
      return switch (category) {
         case "all" -> "Все здания";
         case "core" -> "Основа города";
         case "military" -> "Военное";
         case "economy" -> "Экономика";
         case "science" -> "Наука";
         case "culture" -> "Культура и счастье";
         case "religion" -> "Религия";
         case "production" -> "Производство";
         case "tile" -> "Улучшения участков";
         case "national" -> "Национальные постройки";
         case "wonder" -> "Чудеса света";
         case "national_wonder" -> "Национальные чудеса";
         case "special" -> "Особое";
         default -> category;
      };
   }

   public static Material of(String id, String category, boolean wonder) {
      Material m = BY_ID.get(id);
      if (m != null) {
         return m;
      }

      if (wonder || id.startsWith("w_")) {
         return Material.END_CRYSTAL;
      }

      if (id.startsWith("nw_")) {
         return Material.DRAGON_HEAD;
      }

      return switch (category == null ? "" : category) {
         case "military" -> Material.IRON_SWORD;
         case "economy" -> Material.GOLD_INGOT;
         case "science" -> Material.BOOK;
         case "culture" -> Material.PAINTING;
         case "religion" -> Material.BELL;
         case "production" -> Material.ANVIL;
         case "tile" -> Material.OAK_PLANKS;
         case "national" -> Material.DIAMOND;
         default -> Material.BRICKS;
      };
   }
}
