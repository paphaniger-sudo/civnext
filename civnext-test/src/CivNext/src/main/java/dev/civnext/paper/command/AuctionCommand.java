package dev.civnext.paper.command;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** /auction — аукцион игроков (лоты за свою цену), доступен в любом месте. */
public final class AuctionCommand implements TabExecutor {
   private final CivContext ctx;

   public AuctionCommand(CivContext ctx) {
      this.ctx = ctx;
   }

   @Override
   public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
      if (!(s instanceof Player p)) {
         s.sendMessage("Только для игроков.");
         return true;
      }

      try {
         this.ctx.market.command(p, a);
      } catch (Msg.Fail f) {
         Msg.err(p, f.getMessage());
      } catch (NumberFormatException e) {
         Msg.err(p, "Цена — число.");
      }

      return true;
   }

   @Override
   public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
      return a.length == 1 ? List.of("sell", "my", "cancel", "buy", "help").stream().filter(x -> x.startsWith(a[0].toLowerCase())).toList() : List.of();
   }
}
