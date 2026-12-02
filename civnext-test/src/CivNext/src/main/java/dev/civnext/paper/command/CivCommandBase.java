package dev.civnext.paper.command;

import dev.civnext.core.civ.Resident;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

public abstract class CivCommandBase implements TabExecutor {
   protected final CivContext ctx;

   protected CivCommandBase(CivContext ctx) {
      this.ctx = ctx;
   }

   protected abstract void run(CommandSender var1, String var2, String[] var3);

   protected List<String> complete(CommandSender s, String[] a) {
      return List.of();
   }

   public final boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
      try {
         this.run(s, label, a);
      } catch (Msg.Fail f) {
         Msg.err(s, f.getMessage());
      } catch (NumberFormatException e) {
         Msg.err(s, "Ожидалось число.");
      }

      return true;
   }

   public final List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
      List<String> opts = new ArrayList<>(this.complete(s, a));
      String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
      return opts.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(last)).toList();
   }

   protected static Player player(CommandSender s) {
      if (s instanceof Player p) {
         return p;
      } else {
         throw Msg.fail("Команда только для игрока.");
      }
   }

   protected Resident me(CommandSender s) {
      return this.ctx.civ.resident(player(s));
   }

   protected static String sub(String[] a) {
      return a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
   }

   protected static void need(String[] a, int n, String usage) {
      if (a.length < n) {
         throw Msg.fail("Использование: " + usage);
      }
   }

   protected static String[] tail(String[] a, int from) {
      return a.length <= from ? new String[0] : Arrays.copyOfRange(a, from, a.length);
   }

   protected static double amount(String s) {
      double v = Double.parseDouble(s.replace(",", "."));
      if (!(v <= 0.0) && !Double.isNaN(v) && !Double.isInfinite(v)) {
         return Math.floor(v * 100.0) / 100.0;
      } else {
         throw Msg.fail("Сумма должна быть больше нуля.");
      }
   }

   protected Player online(String name) {
      Player p = Bukkit.getPlayerExact(name);
      if (p == null) {
         throw Msg.fail("Игрок " + name + " не в сети.");
      } else {
         return p;
      }
   }

   protected Resident known(String name) {
      Resident r = this.ctx.civ.residentByName(name);
      if (r == null) {
         throw Msg.fail("Игрок " + name + " ещё не заходил на сервер.");
      } else {
         return r;
      }
   }

   protected List<String> onlineNames() {
      return Bukkit.getOnlinePlayers().stream().<String>map(Player::getName).toList();
   }
}
