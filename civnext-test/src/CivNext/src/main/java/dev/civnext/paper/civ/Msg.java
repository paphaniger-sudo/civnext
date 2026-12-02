package dev.civnext.paper.civ;

import java.util.Locale;
import org.bukkit.command.CommandSender;

public final class Msg {
   public static final String P = "§6[Civ] §r";

   private Msg() {
   }

   public static void ok(CommandSender s, String text) {
      s.sendMessage("§6[Civ] §r§a" + text);
   }

   public static void info(CommandSender s, String text) {
      s.sendMessage("§6[Civ] §r" + text);
   }

   public static void err(CommandSender s, String text) {
      s.sendMessage("§6[Civ] §r§c" + text);
   }

   public static String coins(double v) {
      return num(v) + " монет";
   }

   public static String num(double v) {
      return Math.abs(v - Math.rint(v)) < 1.0E-9
         ? String.format(Locale.ROOT, "%,d", (long)Math.rint(v)).replace(',', ' ')
         : String.format(Locale.ROOT, "%,.2f", v).replace(',', ' ');
   }

   public static String duration(long ms) {
      if (ms < 0L) {
         ms = 0L;
      }

      long m = ms / 60000L;
      long h = m / 60L;
      long d = h / 24L;
      if (d > 0L) {
         return d + " д " + h % 24L + " ч";
      } else {
         return h > 0L ? h + " ч " + m % 60L + " мин" : m + " мин";
      }
   }

   public static boolean validName(String s) {
      return s != null && s.matches("[\\p{L}0-9_\\-]{3,24}");
   }

   public static boolean validLatinName(String s) {
      return s != null && s.matches("[A-Za-z0-9_\\-]{3,24}");
   }

   public static Msg.Fail fail(String text) {
      return new Msg.Fail(text);
   }

   public static final class Fail extends RuntimeException {
      public Fail(String message) {
         super(message);
      }
   }
}
