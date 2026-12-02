package dev.civnext.core.item;

import java.util.List;
import java.util.Map;

public record ItemDef(
   String id,
   String name,
   String material,
   String category,
   int tier,
   boolean shiny,
   double tradeValue,
   boolean vanillaResult,
   int amount,
   boolean acceptsVanilla,
   boolean craftWithoutTech,
   double noTechMultiplier,
   List<String> techs,
   Map<String, Object> components,
   List<Recipe> recipes
) {
   public boolean flag(String key) {
      return Boolean.TRUE.equals(this.components.get(key));
   }

   public double num(String key, double def) {
      return this.components.get(key) instanceof Number n ? n.doubleValue() : def;
   }

   public boolean has(String key) {
      return this.components.containsKey(key);
   }

   public String str(String key) {
      Object v = this.components.get(key);
      return v == null ? null : v.toString();
   }

   public boolean craftable() {
      return !this.recipes.isEmpty();
   }

   public String armorClass() {
      return this.str("armor-class");
   }
}
