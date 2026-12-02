package dev.civnext.paper.command;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.ConsumeLevel;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.CampService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Ui;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class CampCommand extends CivCommandBase {
   public CampCommand(CivContext ctx) {
      super(ctx);
   }

   private CampService svc() {
      return this.ctx.camps;
   }

   private Camp myCamp(Resident r) {
      Camp c = this.ctx.civ.campOf(r);
      if (c == null) {
         throw Msg.fail("Вы не живёте в лагере. Лагерь основывается Дверью лагеря (рецепт — /res book).");
      } else {
         return c;
      }
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "":
            this.menu(p);
            break;
         case "help":
            this.help(p);
            break;
         case "info":
            this.info(p, this.myCamp(r));
            break;
         case "add":
            need(a, 2, "/camp add <игрок>");
            this.invite(p, a[1]);
            break;
         case "remove":
            need(a, 2, "/camp remove <игрок>");
            this.kick(p, a[1]);
            break;
         case "leave":
            Ui.confirm(p, "§6Покинуть лагерь?", List.of(this.leaveWarning(r)), "Покинуть", pl -> Msg.ok(pl, this.svc().leave(this.ctx.civ.resident(pl))));
            break;
         case "setowner":
            need(a, 2, "/camp setowner <житель лагеря>");
            this.setOwner(p, a[1]);
            break;
         case "disband":
            this.disband(p);
            break;
         case "undo":
            this.undo(p);
            break;
         case "refresh":
            Camp c = this.myCamp(r);
            this.svc().refresh(c);
            Msg.ok(p, "Двери, печи, сундуки и таблички лагеря восстановлены.");
            break;
         case "upgrade":
            this.upgrade(p, tail(a, 1));
            break;
         default:
            this.help(p);
      }
   }

   private void menu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Camp c = this.ctx.civ.campOf(r);
      if (c == null) {
         Ui.notice(
            p,
            "§6Лагерь",
            List.of(
               "§7Вы не живёте в лагере.",
               "",
               "§fЛагерь — временное убежище до провинции: сад, дробилка и Большой дом,",
               "§fкоторый из хлеба делает §6жетоны лидерства§f для флага провинции.",
               "",
               "§eКак основать:§7 скрафтите §fДверь лагеря§7 (/res book → Особые предметы)",
               "§7и нажмите ей ПКМ по ровной земле вдали от городов.",
               "§eИли вступите:§7 попросите владельца лагеря: /camp add " + p.getName()
            ),
            null
         );
      } else {
         boolean owner = p.getUniqueId().equals(c.owner());
         List<Ui.Button> b = new ArrayList<>();
         b.add(Ui.Button.of("§eПодробно", pl -> this.info(pl, c)));
         b.add(Ui.Button.of("§aУлучшения", pl -> this.upgradeMenu(pl)));
         b.add(Ui.Button.of("§bЖители (" + c.members().size() + ")", this::membersMenu));
         if (owner) {
            b.add(
               Ui.Button.of(
                  "§aПригласить",
                  pl -> Ui.input(pl, "§6Пригласить в лагерь", List.of("§7Игрок получит приглашение и ответит /accept."), "Ник игрока", "", 16, this::invite)
               )
            );
         }

         b.add(Ui.Button.of("§7Восстановить блоки", pl -> pl.performCommand("camp refresh")));
         if (owner && this.svc().undoAllowed(c)) {
            b.add(Ui.Button.of("§6Отменить постройку", pl -> this.undo(pl)));
         }

         b.add(Ui.Button.of("§cПокинуть", pl -> pl.performCommand("camp leave")));
         if (owner) {
            b.add(Ui.Button.of("§4Распустить", this::disband));
         }

         Ui.menu(p, "§6Лагерь «" + c.name() + "»", this.summary(c, p), b);
      }
   }

   private List<String> summary(Camp c, Player viewer) {
      long now = System.currentTimeMillis();
      long raid = c.nextRaidStart(now, this.svc().raidLengthMs());
      ConsumeLevel lh = this.svc().longhouse(c);
      List<String> l = new ArrayList<>();
      l.add("§7Основатель: §f" + this.ctx.civ.name(c.owner()) + (viewer.getUniqueId().equals(c.owner()) ? " §a(вы)" : ""));
      l.add("§7Огонь: §e" + Math.max(0, c.firepoints()) + " / " + this.svc().maxFirepoints() + " §7(4 угля в час в печах у костра)");
      l.add("§7Контрольный блок: §c" + c.controlHp() + " / " + this.svc().controlHp());
      l.add(
         c.raidOpen(now, this.svc().raidLengthMs())
            ? "§c§lИДЁТ РЕЙД§r§c — ещё " + Msg.duration(raid + this.svc().raidLengthMs() - now)
            : "§7Рейд: через §f" + Msg.duration(raid - now) + " §7(" + new SimpleDateFormat("dd.MM HH:mm").format(new Date(raid)) + ", 2 ч)"
      );
      l.add("§7Улучшения: " + (c.upgrades().isEmpty() ? "§8нет" : "§a" + String.join(", ", c.upgrades().stream().map(CampService::upgradeName).toList())));
      if (c.has("longhouse")) {
         l.add(
            "§7Большой дом: уровень §f"
               + lh.level()
               + " "
               + lh.countString()
               + "§7, ест §f"
               + lh.needed()
               + " хлеба/ч§7, даёт §6"
               + Msg.num(lh.current().coins())
               + " монет§7 + жетон"
         );
      }

      return l;
   }

   private void info(Player p, Camp c) {
      List<String> l = new ArrayList<>(this.summary(c, p));
      l.add("§7Жители: §f" + String.join(", ", c.members().stream().map(this.ctx.civ::name).toList()));
      l.add("§7Координаты: §f" + c.x() + " " + c.y() + " " + c.z());
      Ui.notice(p, "§6Лагерь «" + c.name() + "»", l, null);
   }

   private void membersMenu(Player p) {
      Camp c = this.myCamp(this.ctx.civ.resident(p));
      boolean owner = p.getUniqueId().equals(c.owner());
      List<Ui.Button> b = new ArrayList<>();

      for (UUID m : c.members()) {
         String n = this.ctx.civ.name(m);
         boolean isOwner = m.equals(c.owner());
         if (owner && !isOwner) {
            b.add(
               new Ui.Button(
                  "§f" + n,
                  "§7Нажмите — меню жителя",
                  pl -> Ui.menu(
                     pl,
                     "§6" + n,
                     List.of("§7Житель лагеря"),
                     List.of(Ui.Button.of("§eСделать основателем", x -> this.setOwner(x, n)), Ui.Button.of("§cВыгнать", x -> this.kick(x, n)))
                  )
               )
            );
         } else {
            b.add(new Ui.Button((isOwner ? "§6★ " : "§f") + n, isOwner ? "§7Основатель лагеря" : "§7Житель лагеря", null));
         }
      }

      Ui.menu(p, "§6Жители лагеря «" + c.name() + "»", List.of(), null, b, 2);
   }

   private void invite(Player p, String name) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      this.ctx.civ.require(me, Roles.Action.CAMP_INVITE);
      Player t = this.online(name);
      Resident tr = this.ctx.civ.resident(t);
      String block = Roles.joinBlocker(tr, "camp");
      if (block != null) {
         throw Msg.fail(t.getName() + ": " + block + ".");
      }

      this.ctx.invites.send(t, p.getName() + " приглашает вас в лагерь «" + c.name() + "».", () -> {
         Resident r2 = this.ctx.civ.resident(t);
         String b2 = Roles.joinBlocker(r2, "camp");
         if (b2 == null && this.ctx.civ.camp(c.name()) != null) {
            c.members().add(t.getUniqueId());
            r2.setCamp(c.name());
            this.svc().tell(c, "§a" + t.getName() + " вступил в лагерь.");
         } else {
            Msg.err(t, "Вступить нельзя: " + (b2 != null ? b2 : "лагерь исчез") + ".");
         }
      }, () -> Msg.info(p, t.getName() + " отказался от приглашения."));
      Msg.ok(p, "Приглашение отправлено: " + t.getName() + ".");
   }

   private void kick(Player p, String name) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      this.ctx.civ.require(me, Roles.Action.CAMP_KICK);
      Resident t = this.known(name);
      if (c.isMember(t.id()) && !t.id().equals(c.owner())) {
         c.members().remove(t.id());
         t.setCamp(null);
         this.svc().tell(c, "§e" + t.name() + " выгнан из лагеря.");
         Player tp = Bukkit.getPlayer(t.id());
         if (tp != null) {
            Msg.err(tp, "Вас выгнали из лагеря «" + c.name() + "».");
         }
      } else {
         throw Msg.fail(name + " — не житель вашего лагеря.");
      }
   }

   private void setOwner(Player p, String name) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      this.ctx.civ.require(me, Roles.Action.CAMP_SET_OWNER);
      Resident t = this.known(name);
      if (!c.isMember(t.id())) {
         throw Msg.fail(name + " не живёт в вашем лагере.");
      }

      c.setOwner(t.id());
      this.svc().tell(c, "§eНовый основатель лагеря: " + t.name() + ".");
   }

   private String leaveWarning(Resident r) {
      Camp c = this.myCamp(r);
      if (!r.id().equals(c.owner())) {
         return "§7Вы выйдете из лагеря «" + c.name() + "».";
      } else {
         return c.members().size() <= 1
            ? "§cВы последний житель: покинутый лагерь сгорит (сундуки уцелеют)."
            : "§eЛагерь перейдёт к " + this.ctx.civ.name(c.members().stream().filter(m -> !m.equals(r.id())).findFirst().orElse(r.id())) + ".";
      }
   }

   private void disband(Player p) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      this.ctx.civ.require(me, Roles.Action.CAMP_DISBAND);
      Ui.confirm(
         p,
         "§4Распустить лагерь «" + c.name() + "»?",
         List.of("§7Лагерь будет снесён, местность восстановлена как до постройки.", "§cВсё содержимое сундуков и печей лагеря пропадёт!"),
         "Распустить",
         pl -> {
            this.svc().tell(c, "§cЛагерь «" + c.name() + "» распущен основателем.");
            this.svc().restore(c);
            Msg.ok(pl, "Лагерь распущен.");
         }
      );
   }

   private void undo(Player p) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      this.ctx.civ.require(me, Roles.Action.CAMP_DISBAND);
      if (!this.svc().undoAllowed(c)) {
         throw Msg.fail("Отменить постройку можно только в первые минуты после неё.");
      }

      this.svc().restore(c);
      p.getInventory().addItem(new ItemStack[]{this.ctx.items.create("mat_found_camp", 1)}).values().forEach(st -> p.getWorld().dropItem(p.getLocation(), st));
      Msg.ok(p, "Постройка отменена, Дверь лагеря возвращена.");
   }

   private void upgrade(Player p, String[] a) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      switch (sub(a)) {
         case "":
         case "list":
            this.upgradeMenu(p);
            break;
         case "purchased":
            Msg.info(p, "Куплено: " + (c.upgrades().isEmpty() ? "ничего" : String.join(", ", c.upgrades().stream().map(CampService::upgradeName).toList())));
            break;
         case "buy":
            need(a, 2, "/camp upgrade buy <Сад|Дробилка|Большой_дом>");
            this.ctx.civ.require(me, Roles.Action.CAMP_UPGRADE);
            String id = CampService.upgradeId(String.join("", tail(a, 1)));
            if (id == null) {
               throw Msg.fail("Улучшения: Сад, Дробилка, Большой_дом.");
            }

            this.svc().buyUpgrade(p, c, id);
            break;
         default:
            throw Msg.fail("/camp upgrade list | purchased | buy <название>");
      }
   }

   private void upgradeMenu(Player p) {
      Resident me = this.ctx.civ.resident(p);
      Camp c = this.myCamp(me);
      boolean canBuy = Roles.can(this.ctx.civ.roles(me), Roles.Action.CAMP_UPGRADE);
      List<Ui.Button> b = new ArrayList<>();
      String[][] ups = new String[][]{
         {"garden", "Позволяет выращивать растения на грядках лагеря (вне сада они не растут)."},
         {"sifter", "Булыжник → гравий, иногда золотой самородок или железный слиток."},
         {"longhouse", "Каждый час ест хлеб и даёт монеты владельцу и жетон лидерства."}
      };
      List<String> lines = new ArrayList<>();

      for (String[] u : ups) {
         boolean has = c.has(u[0]);
         lines.add((has ? "§a✔ " : "§7• ") + "§f" + CampService.upgradeName(u[0]) + " §7— " + u[1]);
         if (!has && canBuy) {
            b.add(
               new Ui.Button(
                  "§aКупить «" + CampService.upgradeName(u[0]) + "» — " + Msg.coins(this.svc().upgradeCost(u[0])),
                  "§7Списывается с кошелька основателя лагеря",
                  pl -> {
                     this.svc().buyUpgrade(pl, c, u[0]);
                     this.upgradeMenu(pl);
                  }
               )
            );
         }
      }

      if (!canBuy) {
         lines.add("§8Покупает только основатель лагеря.");
      }

      lines.add("§7Кошелёк основателя: §6" + Msg.coins(this.ctx.civ.resident(c.owner()).coins()));
      Ui.menu(p, "§6Улучшения лагеря", lines, null, b, 1);
   }

   private void help(Player p) {
      p.sendMessage(
         new String[]{
            "§6=== Команды лагеря ===",
            "§e/camp§r — окно лагеря",
            "§e/camp info§r — состояние, огонь, рейд",
            "§e/camp add <ник>§r / §e/camp remove <ник>§r — пригласить / выгнать (основатель)",
            "§e/camp leave§r — покинуть лагерь",
            "§e/camp setowner <ник>§r — передать лагерь",
            "§e/camp upgrade [list|purchased|buy <название>]§r — Сад, Дробилка, Большой дом (по 500 монет)",
            "§e/camp refresh§r — восстановить двери, печи, сундуки",
            "§e/camp undo§r — отменить постройку в первые минуты",
            "§e/camp disband§r — распустить лагерь"
         }
      );
   }

   @Override
   protected List<String> complete(CommandSender s, String[] a) {
      if (a.length == 1) {
         return List.of("info", "add", "remove", "leave", "setowner", "upgrade", "refresh", "undo", "disband", "help");
      }

      if (a.length != 2 || !sub(a).equals("add") && !sub(a).equals("remove") && !sub(a).equals("setowner")) {
         if (a.length == 2 && sub(a).equals("upgrade")) {
            return List.of("list", "purchased", "buy");
         } else {
            return a.length == 3 && sub(a).equals("upgrade") ? List.of("Сад", "Дробилка", "Большой_дом") : List.of();
         }
      } else {
         return this.onlineNames();
      }
   }
}
