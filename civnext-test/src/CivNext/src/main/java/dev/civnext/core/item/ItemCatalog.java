package dev.civnext.core.item;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class ItemCatalog {
   private final Map<String, ItemDef> items = new LinkedHashMap<>();
   private final Map<String, ItemCatalog.Category> categories = new LinkedHashMap<>();
   private final List<String> removedVanilla = new ArrayList<>();
   private final Map<String, Object> settings = new LinkedHashMap<>();

   public ItemDef get(String id) {
      return id == null ? null : this.items.get(id);
   }

   public Collection<ItemDef> all() {
      return this.items.values();
   }

   public int size() {
      return this.items.size();
   }

   public Collection<ItemCatalog.Category> categories() {
      return this.categories.values();
   }

   public ItemCatalog.Category category(String key) {
      return this.categories.get(key);
   }

   public List<ItemDef> inCategory(String key) {
      return this.items.values().stream().filter(i -> i.category().equals(key)).toList();
   }

   public List<String> removedVanillaRecipes() {
      return this.removedVanilla;
   }

   public Map<String, Object> settings() {
      return this.settings;
   }

   public List<ItemDef> usages(String id) {
      List<ItemDef> out = new ArrayList<>();

      for (ItemDef d : this.items.values()) {
         boolean uses = d.recipes().stream().flatMap(r -> r.ingredients().stream()).anyMatch(i -> id.equals(i.customId()));
         if (uses) {
            out.add(d);
         }
      }

      return out;
   }

   public ItemCatalog.Match find(Slot[] grid, int width) {
      for (ItemDef d : this.items.values()) {
         for (int r = 0; r < d.recipes().size(); r++) {
            if (d.recipes().get(r).matches(grid, width, this)) {
               if (!d.flag("tagged")) {
                  return new ItemCatalog.Match(d, r, null);
               }

               String tag = commonTag(grid);
               if (tag != null) {
                  return new ItemCatalog.Match(d, r, tag.isEmpty() ? null : tag);
               }
            }
         }
      }

      return null;
   }

   static String commonTag(Slot[] grid) {
      String tag = null;
      boolean first = true;

      for (Slot s : grid) {
         if (s != null) {
            String t = s.tag() == null ? "" : s.tag();
            if (first) {
               tag = t;
               first = false;
            } else if (!t.equals(tag)) {
               return null;
            }
         }
      }

      return tag == null ? "" : tag;
   }

   public static ItemCatalog fromMap(Map<String, Object> root) {
      ItemCatalog c = new ItemCatalog();
      Map<String, Object> cats = (Map<String, Object>)root.getOrDefault("categories", Map.of());

      for (Entry<String, Object> e : cats.entrySet()) {
         Map<String, Object> m = (Map<String, Object>)e.getValue();
         c.categories.put(e.getKey(), new ItemCatalog.Category(e.getKey(), String.valueOf(m.get("name")), String.valueOf(m.getOrDefault("icon", "BOOK"))));
      }

      for (Object o : (List)root.getOrDefault("removed-vanilla-recipes", List.of())) {
         c.removedVanilla.add(o.toString());
      }

      c.settings.putAll((Map<? extends String, ? extends Object>)root.getOrDefault("settings", Map.of()));
      Map<String, Object> items = (Map<String, Object>)root.getOrDefault("items", Map.of());

      for (Entry<String, Object> e : items.entrySet()) {
         Map<String, Object> m = (Map<String, Object>)e.getValue();
         List<Recipe> recipes = new ArrayList<>();

         for (Object ro : (List)m.getOrDefault("recipes", List.of())) {
            recipes.add(parseRecipe((Map<String, Object>)ro));
         }

         List<String> techs = new ArrayList<>();

         for (Object t : (List)m.getOrDefault("techs", List.of())) {
            techs.add(t.toString());
         }

         c.items
            .put(
               e.getKey(),
               new ItemDef(
                  e.getKey(),
                  String.valueOf(m.getOrDefault("name", e.getKey())),
                  String.valueOf(m.get("material")),
                  String.valueOf(m.getOrDefault("category", "misc")),
                  num(m.get("tier"), 0).intValue(),
                  Boolean.TRUE.equals(m.get("shiny")),
                  num(m.get("trade-value"), 0).doubleValue(),
                  Boolean.TRUE.equals(m.get("vanilla-result")),
                  num(m.get("amount"), 1).intValue(),
                  Boolean.TRUE.equals(m.get("accepts-vanilla")),
                  Boolean.TRUE.equals(m.get("craft-without-tech")),
                  num(m.get("no-tech-multiplier"), 0.5).doubleValue(),
                  List.copyOf(techs),
                  Map.copyOf((Map<? extends String, ? extends Object>)m.getOrDefault("components", Map.of())),
                  List.copyOf(recipes)
               )
            );
      }

      return c;
   }

   private static Recipe parseRecipe(Map<String, Object> r) {
      if (r.containsKey("shapeless")) {
         List<Ingredient> ings = new ArrayList<>();

         for (Entry<String, Object> e : ((Map<String, Object>)r.get("shapeless")).entrySet()) {
            int n = num(e.getValue(), 1).intValue();

            for (int i = 0; i < n; i++) {
               ings.add(Ingredient.parse(e.getKey()));
            }
         }

         return new Recipe.Shapeless(ings);
      } else {
         List<String> shape = new ArrayList<>();

         for (Object row : (List)r.get("shape")) {
            shape.add(row.toString());
         }

         Map<Character, Ingredient> keys = new LinkedHashMap<>();

         for (Entry<String, Object> e : ((Map<String, Object>)r.get("keys")).entrySet()) {
            keys.put(e.getKey().charAt(0), Ingredient.parse(e.getValue().toString()));
         }

         return new Recipe.Shaped(shape, keys);
      }
   }

   private static Number num(Object o, Number def) {
      return o instanceof Number n ? n : def;
   }

   public record Category(String key, String name, String icon) {
   }

   public record Match(ItemDef item, int recipeIndex, String tag) {
   }
}
