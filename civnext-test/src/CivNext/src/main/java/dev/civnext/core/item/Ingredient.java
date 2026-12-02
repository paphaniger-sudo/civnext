package dev.civnext.core.item;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record Ingredient(String customId, Set<String> materials) {
   public static Ingredient parse(String token) {
      return token.startsWith("mat_") ? new Ingredient(token, Set.of()) : new Ingredient(null, new LinkedHashSet<>(Arrays.asList(token.split("\\|"))));
   }

   public boolean isCustom() {
      return this.customId != null;
   }

   public List<String> materialList() {
      return List.copyOf(this.materials);
   }

   public boolean test(Slot s, ItemCatalog catalog) {
      if (s == null) {
         return false;
      }

      if (this.customId != null) {
         if (this.customId.equals(s.customId())) {
            return true;
         }

         ItemDef def = catalog.get(this.customId);
         return !s.isCustom() && def != null && def.acceptsVanilla() && def.material().equals(s.material());
      } else {
         return !s.isCustom() && this.materials.contains(s.material());
      }
   }

   @Override
   public String toString() {
      return this.customId != null ? this.customId : String.join("|", this.materials);
   }
}
