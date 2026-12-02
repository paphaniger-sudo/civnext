package dev.civnext.paper.command;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.wiki.WikiPage;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /wiki [запрос], /wiki page &lt;id&gt;, /wiki fav, /wiki reload (ТЗ spec-wiki.md §4.5). */
public final class WikiCommand extends CivCommandBase {
   public WikiCommand(CivContext ctx) {
      super(ctx);
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      switch (sub(a)) {
         case "reload" -> {
            if (!s.hasPermission("civnext.dev")) {
               throw Msg.fail("Нет прав.");
            }

            this.ctx.wiki.load();
            Msg.info(s, "Вики перестроена: " + this.ctx.wiki.size() + " страниц, предупреждений: " + this.ctx.wiki.warnings().size() + ".");
            this.ctx.wiki.warnings().stream().limit(10).forEach(w -> Msg.err(s, w));
         }
         case "page" -> {
            need(a, 2, "/wiki page <id>");
            this.ctx.wiki.open(player(s), a[1]);
         }
         case "fav" -> this.ctx.wiki.go(player(s), "fav");
         case "back" -> this.ctx.wiki.back(player(s));
         case "" -> this.ctx.wiki.home(player(s));
         default -> {
            Player p = player(s);
            String q = String.join(" ", a).trim();
            if (WikiPage.norm(q).length() < 2) {
               throw Msg.fail("Запрос — от 2 символов.");
            }

            this.ctx.wiki.query(p, q);
         }
      }
   }

   @Override
   protected List<String> complete(CommandSender s, String[] a) {
      if (a.length == 1) {
         List<String> out = new ArrayList<>(List.of("page", "fav"));
         if (s.hasPermission("civnext.dev")) {
            out.add("reload");
         }

         return out;
      }

      return a.length == 2 && a[0].equalsIgnoreCase("page") ? this.ctx.wiki.ids() : List.of();
   }
}
