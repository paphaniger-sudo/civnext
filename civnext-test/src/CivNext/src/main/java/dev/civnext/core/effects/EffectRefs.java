package dev.civnext.core.effects;

public final class EffectRefs {
   private EffectRefs() {
   }

   public static String title(String ref) {
      if (ref.startsWith("struct:")) {
         return "каждое такое здание в мире (" + ref.substring(7) + ")";
      }

      if (ref.startsWith("town:")) {
         return "каждое такое здание в городе (" + ref.substring(5) + ")";
      }

      if (ref.startsWith("chunks:")) {
         return "чанк биома «" + ref.substring(7) + "» в культуре города";
      }

      if (ref.startsWith("res:")) {
         return "торговый ресурс «" + ref.substring(4) + "» у города";
      }

      if (ref.startsWith("civres:")) {
         return "торговый ресурс «" + ref.substring(7) + "» у цивилизации";
      }

      return switch (ref) {
         case "towns-world" -> "каждый город в мире";
         case "civs-other" -> "каждую другую цивилизацию в мире";
         case "civ-towns" -> "каждый город цивилизации";
         case "residents" -> "каждого жителя";
         default -> ref;
      };
   }
}
