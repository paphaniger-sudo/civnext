package dev.civnext.paper.command;

import dev.civnext.core.civ.Resident;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Invites;
import dev.civnext.paper.civ.Msg;
import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class SimpleCommands {
   private SimpleCommands() {
   }

   public static final class Answer extends CivCommandBase {
      private final boolean accept;

      public Answer(CivContext ctx, boolean accept) {
         super(ctx);
         this.accept = accept;
      }

      @Override
      protected void run(CommandSender s, String label, String[] a) {
         Player p = player(s);
         Invites.Invite i = this.ctx.invites.take(p.getUniqueId());
         if (i == null) {
            throw Msg.fail("Нет активных приглашений.");
         }

         if (this.accept) {
            i.onAccept().run();
         } else {
            Msg.info(p, "Приглашение отклонено.");
            if (i.onDeny() != null) {
               i.onDeny().run();
            }
         }
      }
   }

   public static final class Money extends CivCommandBase {
      public Money(CivContext ctx) {
         super(ctx);
      }

      @Override
      protected void run(CommandSender s, String label, String[] a) {
         Resident r = this.me(s);
         Msg.info(s, "Баланс: §6" + Msg.coins(r.coins()) + (r.debt() > 0.0 ? " §c(долг " + Msg.coins(r.debt()) + ")" : ""));
      }
   }

   public static final class Pay extends CivCommandBase {
      public Pay(CivContext ctx) {
         super(ctx);
      }

      @Override
      protected void run(CommandSender s, String label, String[] a) {
         need(a, 2, "/pay <игрок> <сумма>");
         Player p = player(s);
         Player t = this.online(a[0]);
         if (t == p) {
            throw Msg.fail("Себе переводить нельзя.");
         }

         double v = amount(a[1]);
         Resident from = this.ctx.civ.resident(p);
         Resident to = this.ctx.civ.resident(t);
         if (!from.withdraw(v)) {
            throw Msg.fail("Не хватает монет: у вас " + Msg.coins(from.coins()) + ".");
         }

         to.deposit(v);
         Msg.ok(p, "Переведено " + Msg.coins(v) + " игроку " + t.getName() + ".");
         Msg.ok(t, p.getName() + " перевёл вам " + Msg.coins(v) + ".");
      }

      @Override
      protected List<String> complete(CommandSender s, String[] a) {
         return a.length == 1 ? this.onlineNames() : List.of();
      }
   }
}
