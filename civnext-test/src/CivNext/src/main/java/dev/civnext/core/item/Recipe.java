package dev.civnext.core.item;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public sealed interface Recipe permits Recipe.Shaped, Recipe.Shapeless {
   boolean matches(Slot[] var1, int var2, ItemCatalog var3);

   List<Ingredient> ingredients();

   record Shaped(List<String> shape, Map<Character, Ingredient> keys) implements Recipe {
      public Shaped {
         shape = trim(shape);
      }

      public int width() {
         return this.shape.isEmpty() ? 0 : this.shape.get(0).length();
      }

      public int height() {
         return this.shape.size();
      }

      public Ingredient at(int x, int y) {
         char c = this.shape.get(y).charAt(x);
         return c == ' ' ? null : this.keys.get(c);
      }

      @Override
      public boolean matches(Slot[] grid, int gw, ItemCatalog catalog) {
         int gh = grid.length / gw;
         int minX = gw;
         int minY = gh;
         int maxX = -1;
         int maxY = -1;

         for (int i = 0; i < grid.length; i++) {
            if (grid[i] != null) {
               int x = i % gw;
               int y = i / gw;
               minX = Math.min(minX, x);
               minY = Math.min(minY, y);
               maxX = Math.max(maxX, x);
               maxY = Math.max(maxY, y);
            }
         }

         return maxX >= 0 && maxX - minX + 1 == this.width() && maxY - minY + 1 == this.height()
            ? this.fits(grid, gw, minX, minY, false, catalog) || this.fits(grid, gw, minX, minY, true, catalog)
            : false;
      }

      private boolean fits(Slot[] grid, int gw, int ox, int oy, boolean mirror, ItemCatalog catalog) {
         for (int y = 0; y < this.height(); y++) {
            for (int x = 0; x < this.width(); x++) {
               Ingredient ing = this.at(mirror ? this.width() - 1 - x : x, y);
               Slot s = grid[(oy + y) * gw + ox + x];
               if (ing == null ? s != null : !ing.test(s, catalog)) {
                  return false;
               }
            }
         }

         return true;
      }

      @Override
      public List<Ingredient> ingredients() {
         List<Ingredient> out = new ArrayList<>();

         for (int y = 0; y < this.height(); y++) {
            for (int x = 0; x < this.width(); x++) {
               Ingredient i = this.at(x, y);
               if (i != null) {
                  out.add(i);
               }
            }
         }

         return out;
      }

      private static List<String> trim(List<String> rows) {
         int w = rows.stream().mapToInt(String::length).max().orElse(0);
         List<String> padded = new ArrayList<>();

         for (String r : rows) {
            padded.add(String.format("%-" + Math.max(1, w) + "s", r));
         }

         int top = 0;
         int bottom = padded.size() - 1;
         int left = w;
         int right = -1;

         while (top <= bottom && padded.get(top).isBlank()) {
            top++;
         }

         while (bottom >= top && padded.get(bottom).isBlank()) {
            bottom--;
         }

         for (int y = top; y <= bottom; y++) {
            String r = padded.get(y);

            for (int x = 0; x < w; x++) {
               if (r.charAt(x) != ' ') {
                  left = Math.min(left, x);
                  right = Math.max(right, x);
               }
            }
         }

         List<String> out = new ArrayList<>();

         for (int y = top; y <= bottom; y++) {
            out.add(padded.get(y).substring(left, right + 1));
         }

         return List.copyOf(out);
      }
   }

   record Shapeless(List<Ingredient> ingredients) implements Recipe {
      public Shapeless {
         ingredients = List.copyOf(ingredients);
      }

      @Override
      public boolean matches(Slot[] grid, int width, ItemCatalog catalog) {
         List<Slot> filled = new ArrayList<>();

         for (Slot s : grid) {
            if (s != null) {
               filled.add(s);
            }
         }

         return filled.size() != this.ingredients.size() ? false : this.assign(filled, 0, new boolean[this.ingredients.size()], catalog);
      }

      private boolean assign(List<Slot> slots, int i, boolean[] used, ItemCatalog catalog) {
         if (i == slots.size()) {
            return true;
         }

         for (int k = 0; k < this.ingredients.size(); k++) {
            if (!used[k] && this.ingredients.get(k).test(slots.get(i), catalog)) {
               used[k] = true;
               if (this.assign(slots, i + 1, used, catalog)) {
                  return true;
               }

               used[k] = false;
            }
         }

         return false;
      }
   }
}
