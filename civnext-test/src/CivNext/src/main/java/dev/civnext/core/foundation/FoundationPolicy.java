package dev.civnext.core.foundation;

public final class FoundationPolicy {
   private FoundationPolicy() {
   }

   public static boolean regenAllowed(boolean isWonder, boolean foundationValid, boolean warActive) {
      return !isWonder ? true : foundationValid || !warActive;
   }

   public static int hourlyFoundationDamage(boolean isWonder, boolean foundationValid, boolean warActive) {
      return 0;
   }
}
