package dev.civnext.core.effects;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record Effect(Stat stat, boolean civ, double add, double pct, String per, double perMax, boolean hasCap, double cap, String deferredText) {
   private static final Pattern LINE = Pattern.compile(
      "^([a-z-]+)\\s+([+-]?\\d+(?:\\.\\d+)?)(%?)((?:\\s+(?:civ|per\\s+\\S+|max\\s+[+-]?\\d+(?:\\.\\d+)?|cap\\s+[+-]?\\d+(?:\\.\\d+)?%?))*)$"
   );

   public boolean deferred() {
      return this.deferredText != null;
   }

   public boolean done() {
      return this.deferredText != null && this.deferredText.startsWith("✔");
   }

   public String shown() {
      if (!this.deferred()) {
         return "§a" + this.describe();
      } else {
         return this.done() ? "§a" + this.deferredText.substring(2) : "§8⏳ " + this.deferredText;
      }
   }

   public static Effect deferred(String text) {
      return new Effect(null, false, 0.0, 0.0, null, Double.POSITIVE_INFINITY, false, 0.0, text);
   }

   public static Effect parse(String raw) {
      String s = raw.trim();
      if (s.startsWith("~")) {
         return deferred(s.substring(1).trim());
      }

      if (s.startsWith("=")) {
         return deferred("✔ " + s.substring(1).trim());
      }

      Matcher m = LINE.matcher(s.toLowerCase(Locale.ROOT));
      if (!m.matches()) {
         throw new IllegalArgumentException("не разобрал эффект: «" + raw + "»");
      }

      Stat stat = Stat.byKey(m.group(1));
      double v = Double.parseDouble(m.group(2));
      boolean percent = !m.group(3).isEmpty();
      boolean civ = false;
      String per = null;
      double max = Double.POSITIVE_INFINITY;
      boolean hasCap = false;
      double cap = 0.0;
      String[] t = m.group(4).trim().isEmpty() ? new String[0] : m.group(4).trim().split("\\s+");

      for (int i = 0; i < t.length; i++) {
         switch (t[i]) {
            case "civ":
               civ = true;
               break;
            case "per":
               per = t[++i];
               break;
            case "max":
               max = Double.parseDouble(t[++i]);
               break;
            case "cap":
               hasCap = true;
               cap = Double.parseDouble(t[++i].replace("%", ""));
               break;
            default:
               throw new IllegalArgumentException("лишнее слово «" + t[i] + "» в «" + raw + "»");
         }
      }

      return new Effect(stat, civ, percent ? 0.0 : v, percent ? v : 0.0, per, max, hasCap, cap, null);
   }

   public String describe() {
      if (this.deferred()) {
         return this.deferredText;
      }

      StringBuilder sb = new StringBuilder();
      sb.append(this.stat.nameRu).append(this.civ ? " (вся цивилизация): " : ": ");
      if (this.pct != 0.0) {
         sb.append(signed(this.pct)).append('%');
      } else {
         sb.append(signed(this.add));
      }

      if (this.per != null) {
         sb.append(" за ").append(EffectRefs.title(this.per));
         if (this.perMax != Double.POSITIVE_INFINITY) {
            sb.append(" (не более ").append(trim(this.perMax)).append(')');
         }
      }

      return sb.toString();
   }

   private static String signed(double v) {
      return (v >= 0.0 ? "+" : "−") + trim(Math.abs(v));
   }

   private static String trim(double v) {
      return Math.abs(v - Math.rint(v)) < 1.0E-9 ? Long.toString((long)Math.rint(v)) : Double.toString(v);
   }
}
