package dev.civnext.paper.command;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Plot;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.Shape;
import dev.civnext.paper.gui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class PlotCommand extends CivCommandBase {
   public PlotCommand(CivContext ctx) {
      super(ctx);
   }

   private PlotCommand.Here here(Player p) {
      Town t = this.ctx.civ.townAt(p.getLocation().getBlock());
      if (t == null) {
         throw Msg.fail("Здесь не участок города.");
      } else {
         return new PlotCommand.Here(t, t.plot(p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4));
      }
   }

   private void requireOwner(Player p, PlotCommand.Here h) {
      Resident r = this.ctx.civ.resident(p);
      boolean admin = h.town().isResident(r.id()) && Roles.can(this.ctx.civ.roles(r), Roles.Action.TOWN_SETTINGS);
      if (!admin && !p.getUniqueId().equals(h.plot().owner())) {
         throw Msg.fail("Управлять участком может его владелец, мэр или помощник.");
      }
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      Player p = player(s);
      switch (sub(a)) {
         case "":
         case "info":
            this.info(p);
            break;
         case "perm":
            this.perm(p, tail(a, 1));
            break;
         case "setowner": {
            need(a, 2, "/plot setowner <ник|none>");
            PlotCommand.Here h = this.here(p);
            this.requireOwner(p, h);
            if (a[1].equalsIgnoreCase("none")) {
               h.plot().setOwner(null);
            } else {
               Resident x = this.known(a[1]);
               if (!h.town().isResident(x.id())) {
                  throw Msg.fail("Владелец участка должен быть жителем города.");
               }

               h.plot().setOwner(x.id());
            }

            Msg.ok(p, "Владелец участка: " + (h.plot().owner() == null ? "город" : this.ctx.civ.name(h.plot().owner())));
            break;
         }
         case "addgroup":
         case "removegroup": {
            need(a, 2, "/plot " + sub(a) + " <группа>");
            PlotCommand.Here h = this.here(p);
            this.requireOwner(p, h);
            String g = a[1].toLowerCase(Locale.ROOT);
            if (h.town().group(g) == null) {
               throw Msg.fail("В городе нет группы " + g + ".");
            }

            if (sub(a).equals("addgroup")) {
               h.plot().groups().add(g);
            } else {
               h.plot().groups().remove(g);
            }

            Msg.ok(p, "Группы участка: " + String.join(", ", h.plot().groups()));
            break;
         }
         case "cleargroups": {
            PlotCommand.Here h = this.here(p);
            this.requireOwner(p, h);
            h.plot().groups().clear();
            Msg.ok(p, "Группы участка очищены.");
            break;
         }
         case "toggle":
            need(a, 2, "/plot toggle <mobs|fire>");
            PlotCommand.Here hx = this.here(p);
            this.requireOwner(p, hx);
            switch (a[1].toLowerCase(Locale.ROOT)) {
               case "mobs":
                  hx.plot().setMobs(!hx.plot().mobs());
                  break;
               case "fire":
                  hx.plot().setFire(!hx.plot().fire());
                  break;
               default:
                  throw Msg.fail("/plot toggle mobs|fire");
            }

            Msg.ok(p, "Мобы: " + onOff(hx.plot().mobs()) + ", огонь: " + onOff(hx.plot().fire()));
            break;
         case "fs": {
            need(a, 2, "/plot fs <цена>");
            PlotCommand.Here h = this.here(p);
            this.requireOwner(p, h);
            h.plot().setForSale(amount(a[1]));
            Msg.ok(p, "Участок выставлен на продажу за " + Msg.coins(h.plot().forSale()) + ".");
            break;
         }
         case "nfs": {
            PlotCommand.Here h = this.here(p);
            this.requireOwner(p, h);
            h.plot().setForSale(-1.0);
            Msg.ok(p, "Участок снят с продажи.");
            break;
         }
         case "buy":
            this.buy(p);
            break;
         case "farminfo":
            TownCommand.stage3(p, "plot farminfo");
            break;
         default:
            this.help(p);
      }
   }

   private static String onOff(boolean b) {
      return b ? "§aвкл§r" : "§cвыкл§r";
   }

   private void info(Player p) {
      PlotCommand.Here h = this.here(p);
      Plot pl = h.plot();
      List<String> l = new ArrayList<>();
      l.add("§7Город: §b" + h.town().name() + "§7, чанк " + (p.getLocation().getBlockX() >> 4) + ", " + (p.getLocation().getBlockZ() >> 4));
      l.add("§7Владелец: §f" + (pl.owner() == null ? "город" : this.ctx.civ.name(pl.owner())));
      l.add("§7Группы: §f" + (pl.groups().isEmpty() ? "нет" : String.join(", ", pl.groups())));

      for (Plot.Circle c : Plot.Circle.values()) {
         l.add("§7" + circle(c) + ": §f" + perms(pl, c));
      }

      l.add("§7Мобы: " + onOff(pl.mobs()) + "§7, огонь: " + onOff(pl.fire()));
      if (pl.forSale() >= 0.0) {
         l.add("§eПродаётся за " + Msg.coins(pl.forSale()) + " — /plot buy");
      }

      Ui.notice(p, "§bУчасток", l, null);
   }

   private static String circle(Plot.Circle c) {
      return switch (c) {
         case OWNER -> "Владелец";
         case GROUP -> "Группы";
         case OTHERS -> "Остальные";
      };
   }

   private static String perms(Plot pl, Plot.Circle c) {
      List<String> out = new ArrayList<>();

      for (Plot.Perm pm : Plot.Perm.values()) {
         out.add((pl.perms(c).contains(pm) ? "§a" : "§8") + pm.name().toLowerCase(Locale.ROOT));
      }

      return String.join(" ", out);
   }

   private void perm(Player p, String[] a) {
      if (a.length == 0) {
         this.info(p);
      } else {
         need(a, 4, "/plot perm set <owner|group|others> <build|destroy|interact|itemuse> <on|off>");
         if (!sub(a).equals("set")) {
            throw Msg.fail("/plot perm set <круг> <право> <on|off>");
         }

         PlotCommand.Here h = this.here(p);
         this.requireOwner(p, h);

         Plot.Circle c;
         Plot.Perm pm;
         try {
            c = Plot.Circle.valueOf(a[1].toUpperCase(Locale.ROOT).replace("GROUPS", "GROUP"));
            pm = Plot.Perm.valueOf(a[2].toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException e) {
            throw Msg.fail("Круги: owner, group, others. Права: build, destroy, interact, itemuse.");
         }

         boolean on = a.length < 4 || a[3].equalsIgnoreCase("on") || a[3].equalsIgnoreCase("true");
         h.plot().set(c, pm, on);
         Msg.ok(p, circle(c) + ": " + perms(h.plot(), c));
      }
   }

   private void buy(Player p) {
      PlotCommand.Here h = this.here(p);
      Resident r = this.ctx.civ.resident(p);
      if (!h.town().isResident(r.id())) {
         throw Msg.fail("Покупать участки могут только жители этого города.");
      }

      if (h.plot().forSale() < 0.0) {
         throw Msg.fail("Участок не продаётся.");
      }

      double price = h.plot().forSale();
      if (!r.withdraw(price)) {
         throw Msg.fail("Нужно " + Msg.coins(price) + ".");
      }

      UUID seller = h.plot().owner();
      if (seller == null) {
         h.town().add(Town.Resource.COINS, price);
      } else {
         this.ctx.civ.resident(seller).deposit(price);
      }

      h.plot().setOwner(r.id());
      h.plot().setForSale(-1.0);
      Msg.ok(p, "Участок куплен за " + Msg.coins(price) + ".");
   }

   private void help(Player p) {
      p.sendMessage(
         new String[]{
            "§b=== Участки (/plot) ===",
            "§e/plot info§r — владелец, группы, права; §e/plot perm set <owner|group|others> <build|destroy|interact|itemuse> <on|off>",
            "§e/plot setowner <ник|none>§r; §e/plot addgroup|removegroup <группа>§r; §e/plot cleargroups",
            "§e/plot toggle mobs|fire§r; §e/plot fs <цена>§r; §e/plot nfs§r; §e/plot buy"
         }
      );
   }

   @Override
   protected List<String> complete(CommandSender s, String[] a) {
      if (a.length == 1) {
         return List.of("info", "perm", "setowner", "addgroup", "removegroup", "cleargroups", "toggle", "fs", "nfs", "buy");
      }

      if (sub(a).equals("perm")) {
         return switch (a.length) {
            case 2 -> List.of("set");
            case 3 -> List.of("owner", "group", "others");
            case 4 -> List.of("build", "destroy", "interact", "itemuse");
            default -> List.of("on", "off");
         };
      } else {
         return sub(a).equals("toggle") ? List.of("mobs", "fire") : List.of();
      }
   }

   private record Here(Town town, Plot plot) {
   }

   public static final class Here2 extends CivCommandBase {
      public Here2(CivContext ctx) {
         super(ctx);
      }

      @Override
      protected void run(CommandSender s, String label, String[] a) {
         Player p = player(s);
         int cx = p.getLocation().getBlockX() >> 4;
         int cz = p.getLocation().getBlockZ() >> 4;
         List<String> l = new ArrayList<>();
         Town claim = this.ctx.civ.townAtChunk(p.getWorld().getName(), cx, cz);
         Town culture = this.ctx.camps.cultureOwner(p.getWorld().getName(), cx, cz);
         l.add("§7Чанк: §f" + cx + ", " + cz + "§7, биом §f" + this.ctx.biomeCache.biomeAt(p.getWorld(), cx, cz));
         l.add("§7Участок: " + (claim == null ? "§8дикая земля" : "§bгород " + claim.name()));
         l.add("§7Культура: " + (culture == null ? "§8ничья" : "§bгорода " + culture.name()));
         Shape sh = this.ctx.civ.shapeAt(p.getLocation().getBlock().getRelative(0, -1, 0));
         if (sh != null) {
            if (sh.owner().startsWith("camp:")) {
               Camp c = this.ctx.civ.camp(sh.owner().substring(5));
               l.add("§7Лагерь: §6" + (c == null ? "?" : c.name()));
            } else {
               StructureInstance si = this.ctx.structures.get(sh.owner().substring(10));
               l.add("§7Постройка: §a" + (si == null ? "строится" : si.def().nameRu()));
            }
         }

         Ui.notice(p, "§eЗдесь", l, null);
      }
   }
}
