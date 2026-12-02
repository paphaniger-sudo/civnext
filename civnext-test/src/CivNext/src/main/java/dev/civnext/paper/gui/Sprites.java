package dev.civnext.paper.gui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.object.ObjectContents;
import org.bukkit.Material;

/**
 * Значок предмета прямо в тексте (компонент «object», клиенты 1.21.9+): спрайт из атласа предметов или блоков.
 * Список текстур клиента 26.2 — ui/sprites.txt; для предметов без плоской текстуры подбирается похожая.
 */
public final class Sprites {
   /** Ширина значка-спрайта в строке текста (AtlasGlyphProvider: 8 px). */
   public static final int ADVANCE = 8;
   private static final Key ITEMS = Key.key("minecraft", "items");
   private static final Key BLOCKS = Key.key("minecraft", "blocks");
   private static final Map<String, String> OVERRIDE = Map.ofEntries(
      Map.entry("chest", "block/barrel_side"),
      Map.entry("trapped_chest", "block/barrel_side"),
      Map.entry("ender_chest", "block/obsidian"),
      Map.entry("player_head", "item/name_tag"),
      Map.entry("enchanting_table", "block/enchanting_table_top"),
      Map.entry("crafting_table", "block/crafting_table_front"),
      Map.entry("furnace", "block/furnace_front"),
      Map.entry("blast_furnace", "block/blast_furnace_front"),
      Map.entry("smoker", "block/smoker_front"),
      Map.entry("grass_block", "block/grass_block_side"),
      Map.entry("beacon", "block/beacon"),
      Map.entry("spawner", "block/spawner"),
      Map.entry("shield", "item/iron_ingot"),
      Map.entry("white_banner", "item/flower_banner_pattern"),
      Map.entry("villager_spawn_egg", "item/emerald"),
      Map.entry("comparator", "item/comparator"),
      Map.entry("tnt", "block/tnt_side"),
      Map.entry("hay_block", "block/hay_block_side"),
      Map.entry("anvil", "block/anvil_top"),
      Map.entry("jukebox", "block/jukebox_top")
   );
   private static final List<String> STRIP = List.of("_stairs", "_slab", "_wall", "_fence_gate", "_fence", "_pressure_plate", "_button", "_carpet");
   private static final Set<String> NAMES = load();
   private static final Map<Material, String> CACHE = new ConcurrentHashMap<>();

   private Sprites() {
   }

   private static Set<String> load() {
      Set<String> out = new HashSet<>();

      try (InputStream in = Sprites.class.getClassLoader().getResourceAsStream("ui/sprites.txt")) {
         if (in != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));

            for (String l = r.readLine(); l != null; l = r.readLine()) {
               if (!l.isBlank() && !l.startsWith("#")) {
                  out.add(l.trim());
               }
            }
         }
      } catch (IOException ignored) {
      }

      return out;
   }

   /** Путь спрайта для материала ("item/emerald", "block/stone") или "" — подходящей плоской текстуры нет. */
   static String path(Material m) {
      return m == null ? "" : CACHE.computeIfAbsent(m, Sprites::resolve);
   }

   private static String resolve(Material m) {
      String k = m.getKey().getKey().toLowerCase(Locale.ROOT);
      String o = OVERRIDE.get(k);
      if (o != null && NAMES.contains(o)) {
         return o;
      }

      for (String c : new String[]{"item/" + k, "block/" + k, "block/" + k + "_front", "block/" + k + "_side", "block/" + k + "_top"}) {
         if (NAMES.contains(c)) {
            return c;
         }
      }

      for (String suf : STRIP) {
         if (k.endsWith(suf)) {
            String base = k.substring(0, k.length() - suf.length());
            String wood = base.replace("_wood", "");
            for (String c : new String[]{"block/" + base, "block/" + base + "s", "block/" + base + "_planks", "block/" + wood + "_planks", "block/" + base + "_block"}) {
               if (NAMES.contains(c)) {
                  return c;
               }
            }
         }
      }

      return "";
   }

   public static boolean has(Material m) {
      return !path(m).isEmpty();
   }

   /** Значок материала без тени или null, если значка нет. */
   public static Component of(Material m) {
      String path = path(m);
      if (path.isEmpty()) {
         return null;
      }

      Key atlas = path.startsWith("item/") ? ITEMS : BLOCKS;
      return Component.object(ObjectContents.sprite(atlas, Key.key("minecraft", path))).style(Style.style().shadowColor(ShadowColor.none()).build());
   }
}
