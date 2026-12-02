package dev.civnext.core.item;

public record Slot(String customId, String material, String tag) {
   public static Slot vanilla(String material) {
      return new Slot(null, material, null);
   }

   public static Slot custom(String id, String material) {
      return new Slot(id, material, null);
   }

   public boolean isCustom() {
      return this.customId != null;
   }
}
