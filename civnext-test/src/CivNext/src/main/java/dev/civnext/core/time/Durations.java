package dev.civnext.core.time;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Durations {
   private static final Pattern PART = Pattern.compile("(\\d+)([dhms])");

   private Durations() {
   }

   public static long parse(String text) {
      String s = text.trim().toLowerCase();
      if (s.isEmpty()) {
         throw new IllegalArgumentException("empty duration");
      }

      Matcher m = PART.matcher(s);
      long total = 0L;

      int end;
      for (end = 0; m.find(); end = m.end()) {
         if (m.start() != end) {
            throw new IllegalArgumentException("bad duration: " + text);
         }

         long n = Long.parseLong(m.group(1));

         total += switch (m.group(2)) {
            case "d" -> n * 86400000L;
            case "h" -> n * 3600000L;
            case "m" -> n * 60000L;
            default -> n * 1000L;
         };
      }

      if (end != s.length()) {
         throw new IllegalArgumentException("bad duration: " + text);
      } else {
         return total;
      }
   }

   public static String format(long ms) {
      long s = Math.max(0L, ms / 1000L);
      long d = s / 86400L;
      s %= 86400L;
      long h = s / 3600L;
      s %= 3600L;
      long m = s / 60L;
      s %= 60L;
      StringBuilder sb = new StringBuilder();
      if (d > 0L) {
         sb.append(d).append("д ");
      }

      if (h > 0L || d > 0L) {
         sb.append(h).append("ч ");
      }

      if (m > 0L || h > 0L || d > 0L) {
         sb.append(m).append("м ");
      }

      sb.append(s).append("с");
      return sb.toString();
   }
}
