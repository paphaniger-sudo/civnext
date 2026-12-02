package dev.civnext.paper.command;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.time.Durations;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.BarracksService;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.TradeService;
import dev.civnext.paper.gui.TechTreeScreen;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.war.WarService;
import dev.civnext.paper.world.CleanupService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class CivCommand extends CivCommandBase {
   public CivCommand(CivContext ctx) {
      super(ctx);
   }

   private Civilization myCiv(Resident r) {
      Civilization c = this.ctx.civ.civOf(r);
      if (c == null) {
         throw Msg.fail("Вы не состоите в провинции или цивилизации.");
      } else {
         return c;
      }
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "": {
            this.ctx.screens.civ().open(p);
            break;
         }
         case "help": {
            this.help(p);
            break;
         }
         case "info": {
            this.info(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "towns": {
            this.ctx.screens.civ().towns(p);
            break;
         }
         case "people": {
            this.ctx.screens.civ().people(p, this.myCiv(r), 0);
            break;
         }
         case "show": {
            need(a, 2, "/civ show <название>");
            Civilization cx = this.ctx.civ.civ(a[1]);
            if (cx == null) {
               throw Msg.fail("Нет цивилизации " + a[1] + ".");
            }

            this.info(p, cx, new String[0]);
            break;
         }
         case "list": {
            this.list(p);
            break;
         }
         case "top5": {
            this.top5(p);
            break;
         }
         case "members": {
            this.members(p, this.myCiv(r));
            break;
         }
         case "townlist": {
            Msg.info(p, "Города: " + String.join(", ", this.ctx.civ.townsOf(this.myCiv(r)).stream().map(Town::name).toList()));
            break;
         }
         case "location": {
            for (Town t : this.ctx.civ.townsOf(this.myCiv(r))) {
               Msg.info(p, t.name() + ": ≈ " + (t.centerChunkX() * 16 + 8) + ", " + (t.centerChunkZ() * 16 + 8));
            }
            break;
         }
         case "deposit": {
            need(a, 2, "/civ deposit <сумма>");
            Civilization cx = this.myCiv(r);
            double v = amount(a[1]);
            if (!r.withdraw(v)) {
               throw Msg.fail("У вас только " + Msg.coins(r.coins()) + ".");
            }

            cx.deposit(v);
            this.ctx.townSvc.tellCiv(cx, "§7" + p.getName() + " положил в казну " + Msg.coins(v) + ".");
            break;
         }
         case "withdraw": {
            need(a, 2, "/civ withdraw <сумма|all>");
            Civilization cx = this.myCiv(r);
            this.ctx.civ.require(r, Roles.Action.CIV_WITHDRAW);
            double v = !a[1].equalsIgnoreCase("all") && !a[1].equalsIgnoreCase("alla") ? amount(a[1]) : Math.floor(cx.treasury());
            if (!cx.withdraw(v)) {
               throw Msg.fail("В казне только " + Msg.coins(cx.treasury()) + ".");
            }

            r.deposit(v);
            this.ctx.townSvc.tellCiv(cx, "§7" + p.getName() + " забрал из казны " + Msg.coins(v) + ".");
            break;
         }
         case "group": {
            this.group(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "set": {
            this.set(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "motd": {
            Civilization c = this.myCiv(r);
            if (a.length == 1) {
               Msg.info(p, "Новость дня: " + (c.motd().isEmpty() ? "нет" : c.motd()));
            } else {
               this.ctx.civ.require(r, Roles.Action.CIV_SETTINGS);
               c.setMotd(String.join(" ", tail(a, 1)));
               this.ctx.townSvc.tellCiv(c, "§eНовость дня: §f" + c.motd());
            }
            break;
         }
         case "changeowner": {
            need(a, 2, "/civ changeowner <ник>");
            Civilization c = this.myCiv(r);
            if (!p.getUniqueId().equals(c.leader())) {
               throw Msg.fail("Передать лидерство может только текущий лидер.");
            }

            Resident x = this.known(a[1]);
            if (this.ctx.civ.civOf(x) != c) {
               throw Msg.fail(x.name() + " не состоит в вашей цивилизации.");
            }

            c.leaders().remove(c.leader());
            c.setLeader(x.id());
            this.ctx.townSvc.tellCiv(c, "§6Новый лидер: " + x.name() + ".");
            break;
         }
         case "research": {
            this.research(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "gov": {
            this.gov(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "time": {
            Msg.info(p, this.ctx.warActive ? "§c§lСейчас идёт Время Войны!" : "Ближайшее Время Войны: §f" + this.ctx.wars.nextWarText());
            Msg.info(
               p,
               "Революции: "
                  + (this.ctx.wars.revolutionWindow() ? "§aокно открыто" : "со вторника 18:00 до среды 18:00 МСК")
                  + "§7. Игровое время: "
                  + Durations.format(this.ctx.clock.now())
                  + ", скорость x"
                  + this.ctx.clock.speed()
                  + "."
            );
            long clean = this.ctx.cleanup.msToNext();
            Msg.info(
               p,
               (clean < 0L ? "Очистка мира выключена" : "Очистка предметов и мобов через §f" + CleanupService.mmss(clean))
                  + "§7, крысы в подземелье через §f"
                  + CleanupService.mmss(this.ctx.dungeon.msToRats())
                  + "§7."
            );
            long boss = this.ctx.bosses.nextAny();
            if (boss > 0L) {
               java.time.ZonedDateTime at = java.time.Instant.ofEpochMilli(boss)
                  .atZone(java.time.ZoneId.of(this.ctx.plugin.getConfig().getString("bosses.timezone", "Europe/Moscow")));
               Msg.info(
                  p,
                  "Следующий мировой босс: §f"
                     + String.format("%02d:%02d", at.getHour(), at.getMinute())
                     + " МСК§7 (через "
                     + Durations.format(boss - System.currentTimeMillis())
                     + ")."
               );
            }
            break;
         }
         case "revolution": {
            Civilization own = null;

            for (Civilization x : this.ctx.civ.civs.values()) {
               if (x.conquered() && x.isLeader(p.getUniqueId())) {
                  own = x;
               }
            }

            if (own == null) {
               throw Msg.fail("Революцию поднимает лидер покорённой цивилизации.");
            }

            Civilization c0 = own;
            if (a.length > 1 && a[1].equalsIgnoreCase("confirm")) {
               this.ctx.wars.revolution(p, c0);
            } else {
               Ui.confirm(
                  p,
                  "§6Революция «" + c0.name() + "»",
                  List.of(
                     "§7Цена: §6" + Msg.coins(this.ctx.wars.revolutionCost(c0)) + "§7 (500 000 + 250 000 за каждый город сверх первого + 0,1 за очко).",
                     "§7Все города, помнящие родину, вернутся. Строй — трибализм через анархию, теряются 3 последних изучения.",
                     this.ctx.wars.revolutionWindow() ? "§aОкно революции открыто." : "§cСейчас не время: вторник 18:00 — среда 18:00 МСК."
                  ),
                  "Восстать",
                  pl -> this.ctx.wars.revolution(pl, c0)
               );
            }
            break;
         }
         case "claimowner": {
            Civilization cx = this.myCiv(r);
            Resident old = this.ctx.civ.resident(cx.leader());
            long days = (long)this.ctx.plugin.getConfig().getDouble("civ.inactive-days", 7.0);
            if (old != null && Bukkit.getPlayer(old.id()) == null && System.currentTimeMillis() - old.lastSeen() < days * 86400000L
               || old != null && Bukkit.getPlayer(old.id()) != null) {
               throw Msg.fail("Лидер " + (old == null ? "" : old.name()) + " не был неактивен " + days + " дней.");
            }

            if (p.getUniqueId().equals(cx.leader())) {
               throw Msg.fail("Вы и так лидер.");
            }

            cx.setLeader(p.getUniqueId());
            this.ctx.townSvc.tellCiv(cx, "§6" + p.getName() + " заявил права на лидерство (прежний лидер неактивен " + days + "+ дней).");
            break;
         }
         case "disbandtown": {
            need(a, 2, "/civ disbandtown <город>");
            Civilization cx = this.myCiv(r);
            if (!cx.isLeader(p.getUniqueId())) {
               throw Msg.fail("Расформировать город может лидер цивилизации.");
            }

            Town t = this.ctx.civ.town(a[1]);
            if (t == null || !cx.key().equals(t.civ())) {
               throw Msg.fail("В вашей цивилизации нет города " + a[1] + ".");
            }

            if (t.name().equalsIgnoreCase(cx.capital())) {
               throw Msg.fail("Столицу так не распустить.");
            }

            // город без мэров (жители ушли — город не распадается сам): лидер распускает его без согласия мэра
            if (t.group("mayors").isEmpty()) {
               Ui.confirm(
                  p,
                  "§4Распустить город " + t.name() + "?",
                  List.of("§7В городе нет мэра" + (t.residents().isEmpty() ? " и жителей" : "") + ".", "§cВсе участки и постройки города исчезнут."),
                  "Распустить",
                  pl -> this.ctx.townSvc.disband(t, "распущен лидером цивилизации")
               );
               break;
            }

            Player mayor = null;

            for (UUID id : t.group("mayors")) {
               if (Bukkit.getPlayer(id) != null) {
                  mayor = Bukkit.getPlayer(id);
               }
            }

            if (mayor == null) {
               throw Msg.fail("Город распускается с согласия мэра (/accept), а мэров " + t.name() + " нет в сети.");
            }

            this.ctx
               .invites
               .send(
                  mayor,
                  "Лидер " + p.getName() + " предлагает распустить город " + t.name() + ". Все участки и постройки исчезнут!",
                  () -> this.ctx.townSvc.disband(t, "распущен лидером цивилизации и мэром"),
                  () -> Msg.info(p, "Мэр " + t.name() + " отказался.")
               );
            Msg.ok(p, "Запрос мэру отправлен.");
            break;
         }
         case "wonders": {
            Msg.info(
               p,
               "Построенные чудеса: "
                  + String.join(
                     ", ", this.ctx.structures.values().stream().filter(x -> x.def().wonder()).map(x -> x.def().nameRu() + " (" + x.town() + ")").toList()
                  )
            );
            break;
         }
         case "dip": {
            this.dip(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "p":
         case "progress": {
            // /c p — исследование, налоги → наука, все города (нажатие выбирает город)
            this.myCiv(r);
            this.ctx.screens.civ().progress(p);
            break;
         }
         case "debt": {
            Civilization cx = this.myCiv(r);
            if (a.length <= 1 || !a[1].equalsIgnoreCase("pay")) {
               Msg.info(p, "Долг цивилизации: " + Msg.coins(cx.debt()) + (cx.debt() > 0.0 ? " — /civ debt pay" : "") + ". Долги городов:");

               for (Town t : this.ctx.civ.townsOf(cx)) {
                  if (t.debt() > 0.0) {
                     Msg.info(p, "  " + t.name() + ": " + Msg.coins(t.debt()));
                  }
               }
               break;
            }

            if (cx.debt() <= 0.0) {
               throw Msg.fail("Долгов нет.");
            }

            double pay = Math.min(cx.debt(), cx.treasury());
            cx.withdraw(pay);
            cx.setDebt(cx.debt() - pay);
            Msg.ok(p, "Погашено " + Msg.coins(pay) + ", осталось " + Msg.coins(cx.debt()) + ".");
            break;
         }
         case "scouts": {
            boolean off = r.toggles().remove("scouts-off") ? false : r.toggles().add("scouts-off");
            Msg.ok(p, off ? "Сообщения башен разведчиков выключены." : "Сообщения башен разведчиков включены.");
            break;
         }
         case "settler": {
            Msg.info(
               p,
               "Поселенцев тренируют лидеры цивилизации в Бараках: табличка «Тренировать» или /t barracks train settler (из казны города, 25 000 × число городов, 500 молоточков). Готовый поселенец появится в сундуке Бараков."
            );
            break;
         }
         case "trade": {
            this.ctx.trade.command(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "market": {
            this.ctx.worldMarket.command(p);
            break;
         }
         case "war":
         case "warcamp": {
            this.ctx.warcamps.command(p, tail(a, 1));
            break;
         }
         case "wartarget": {
            this.ctx.packHud.cycleTarget(p, a.length > 1 && a[1].equalsIgnoreCase("prev") ? -1 : 1);
            break;
         }
         case "religion": {
            this.ctx.religion.command(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "talent":
         case "talents": {
            this.ctx.talents.command(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "nation": {
            this.ctx.nations.command(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "event": {
            this.ctx.events.showCiv(p, this.myCiv(r));
            break;
         }
         case "space": {
            this.ctx.space.command(p, this.myCiv(r), tail(a, 1));
            break;
         }
         case "victory": {
            this.ctx.victory.show(p);
            break;
         }
         case "votes":
         case "vote":
         case "mute":
         case "perm":
         case "warning": {
            TownCommand.stage3(p, "civ " + sub(a));
            break;
         }
         default: {
            this.help(p);
         }
      }
   }

   private void menu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Civilization c = this.ctx.civ.civOf(r);
      if (c == null) {
         Ui.notice(
            p,
            "§dЦивилизация",
            List.of(
               "§7Вы не состоите в провинции или цивилизации.",
               "",
               "§fПуть по VimeWorld: §6лагерь → жетоны лидерства → Корона → Флаг основания провинции§f.",
               "§fФлаг: ПКМ по ровной земле, нужно §6"
                  + Msg.coins(this.ctx.plugin.getConfig().getDouble("founding.province-coins-on-hand", 25000.0))
                  + "§f на руках.",
               "§fСписок цивилизаций — §e/civ list§f."
            ),
            null
         );
      } else {
         List<Roles.Role> roles = this.ctx.civ.roles(r);
         List<Ui.Button> b = new ArrayList<>();
         b.add(Ui.Button.of("§eПодробно", pl -> this.info(pl, c, new String[0])));
         b.add(Ui.Button.of("§bИсследования", pl -> this.researchMenu(pl)));
         b.add(Ui.Button.of("§fУчастники", pl -> this.members(pl, c)));
         b.add(
            Ui.Button.of(
               "§6Положить в казну",
               pl -> Ui.input(
                  pl,
                  "§6Казна " + c.name(),
                  List.of("§7У вас: " + Msg.coins(this.ctx.civ.resident(pl).coins())),
                  "Сумма",
                  "",
                  12,
                  (x, v) -> x.performCommand("civ deposit " + v)
               )
            )
         );
         if (Roles.can(roles, Roles.Action.CIV_WITHDRAW)) {
            b.add(
               Ui.Button.of(
                  "§cЗабрать из казны",
                  pl -> Ui.input(
                     pl,
                     "§6Казна " + c.name(),
                     List.of("§7В казне: " + Msg.coins(c.treasury())),
                     "Сумма или all",
                     "",
                     12,
                     (x, v) -> x.performCommand("civ withdraw " + v)
                  )
               )
            );
         }

         if (Roles.can(roles, Roles.Action.CIV_SETTINGS)) {
            b.add(Ui.Button.of("§7Налоги и наука", pl -> this.settingsMenu(pl, c)));
         }

         b.add(Ui.Button.of("§7Все цивилизации", this::list));
         Ui.menu(p, "§d" + c.title() + " " + c.name(), this.summary(c, r), b);
      }
   }

   private List<String> summary(Civilization c, Resident viewer) {
      List<String> l = new ArrayList<>();
      l.add("§7Лидер: §f" + this.ctx.civ.name(c.leader()) + "§7, основатель: §f" + this.ctx.civ.name(c.founder()));
      l.add("§7Эра: §f" + this.ctx.research.tree().eraName(this.ctx.research.era(c)) + "§7, изучено технологий: §f" + c.techs().size());
      TechTree.Tech t = this.ctx.research.tree().get(c.researching());
      l.add(
         t == null
            ? "§7Исследование: §8нет (/civ research)"
            : "§7Исследуется: §b"
               + t.name()
               + " §7"
               + Msg.num(c.researchProgress())
               + " / "
               + Msg.num(this.ctx.research.beakerCost(t, c))
               + " науки, ~"
               + this.ctx.research.eta(c)
      );
      l.add("§7Наука в час: §b" + Msg.num(this.ctx.research.beakersPerHour(c)));
      l.add(
         "§7Казна: §6"
            + Msg.coins(c.treasury())
            + "§7, налог с городов §f"
            + Msg.num(c.taxRate() * 100.0)
            + "%§7 (в науку "
            + Msg.num(c.sciencePercent() * 100.0)
            + "%)"
      );
      l.add("§7Городов: §f" + this.ctx.civ.townsOf(c).size() + "§7, участков §f" + this.ctx.townSvc.claimCount(c));
      if (!c.motd().isEmpty()) {
         l.add("§eНовость дня: §f" + c.motd());
      }

      if (c.province()) {
         l.add("");
         l.add("§6Чтобы стать цивилизацией:");
         l.addAll(this.ctx.townSvc.civilizationChecklist(c));
      }

      l.add("");
      l.add("§7Ваши роли: §f" + this.ctx.civ.rolesText(viewer));
      return l;
   }

   private void info(Player p, Civilization c, String[] a) {
      String what = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
      List<String> l = new ArrayList<>();
      switch (what) {
         case "online": {
            for (Player x : Bukkit.getOnlinePlayers()) {
               if (this.ctx.civ.civOf(this.ctx.civ.resident(x)) == c) {
                  l.add("§a● §f" + x.getName());
               }
            }

            if (l.isEmpty()) {
               l.add("§7Никого нет в сети.");
            }
            break;
         }
         case "upkeep": {
            double sum = 0.0;

            for (Town t : this.ctx.civ.townsOf(c)) {
               double u = this.ctx.townSvc.levels.get(t.level()).upkeep();

               for (StructureInstance s : this.ctx.structures.values()) {
                  if (s.town().equalsIgnoreCase(t.name())) {
                     CivContext.Stats st = this.ctx.stats(s.def().id());
                     if (st != null) {
                        u += st.upkeep();
                     }
                  }
               }

               u *= this.ctx.gov.upkeepMultiplier(c);
               sum += u;
               l.add("§b" + t.name() + "§7: §c" + Msg.coins(u) + "/сутки");
            }

            double war = this.ctx.wars.upkeepMultiplier(c);
            l.add("§7Итого: §c" + Msg.coins(sum) + "/сутки" + (war > 1.0 ? " §c(налог агрессора ×" + Msg.num(war) + ")" : ""));
            break;
         }
         case "taxes": {
            l.add("§7Подоходный налог с городов: §f" + Msg.num(c.taxRate() * 100.0) + "%§7, из налогов в науку: §f" + Msg.num(c.sciencePercent() * 100.0) + "%");

            for (Town t : this.ctx.civ.townsOf(c)) {
               l.add("§b" + t.name() + "§7: налог с жителя " + Msg.coins(t.flatTax()) + "/сутки" + (t.captured() ? " §c(захвачен)" : ""));
            }
            break;
         }
         case "beakers": {
            l.add("§bНаука цивилизации: §f" + Msg.num(this.ctx.research.beakersPerHour(c)) + " в час");

            for (Town t : this.ctx.civ.townsOf(c)) {
               l.add("§b" + t.name() + "§7: " + Msg.num(t.lastHour(Town.Resource.BEAKERS)) + " в час");
            }

            if (c.researching() != null) {
               l.add("§7Изучается: §f" + this.ctx.research.name(c.researching()) + "§7, осталось ~" + this.ctx.research.eta(c));
            }
            break;
         }
         case "revenue": {
            double in = 0.0;

            for (Town t : this.ctx.civ.townsOf(c)) {
               double v = t.lastHour(Town.Resource.COINS) * 24.0 + t.dailyIncome();
               in += v;
               l.add("§b" + t.name() + "§7: доход ~§6" + Msg.coins(v) + "/сутки");
            }

            l.add("§7Всего: ~§6" + Msg.coins(in) + "/сутки§7, казна цивилизации §6" + Msg.coins(c.treasury()));
            break;
         }
         case "joinlog": {
            Resident r = this.ctx.civ.resident(p);
            boolean on = !r.toggles().remove("joinlog") && r.toggles().add("joinlog");
            l.add(on ? "§aОповещения о входе/выходе жителей включены." : "§7Оповещения о входе/выходе выключены.");
            break;
         }
         default: {
            l.addAll(this.summary(c, this.ctx.civ.resident(p)));
         }
      }

      Ui.notice(p, "§d" + c.title() + " " + c.name(), l, null);
   }

   private void list(Player p) {
      List<String> l = new ArrayList<>();

      for (Civilization c : this.ctx.civ.civs.values()) {
         l.add("§d" + c.name() + " §7— " + c.title().toLowerCase() + ", лидер " + this.ctx.civ.name(c.leader()) + ", городов " + this.ctx.civ.townsOf(c).size());
      }

      Ui.notice(p, "§dЦивилизации мира", l.isEmpty() ? List.of("§7Пока нет ни одной.") : l, null);
   }

   private void top5(Player p) {
      List<Civilization> cs = new ArrayList<>(this.ctx.civ.civs.values());
      cs.sort(Comparator.<Civilization>comparingDouble(c -> this.ctx.research.points(c)).reversed());
      List<String> l = new ArrayList<>();

      for (int i = 0; i < Math.min(5, cs.size()); i++) {
         l.add(
            "§e"
               + (i + 1)
               + ". §d"
               + cs.get(i).name()
               + " §7— очков "
               + Msg.num(this.ctx.research.points(cs.get(i)))
               + ", технологий "
               + cs.get(i).techs().size()
         );
      }

      Ui.notice(p, "§dТоп-5 цивилизаций", l.isEmpty() ? List.of("§7Пусто.") : l, null);
   }

   private void members(Player p, Civilization c) {
      List<String> l = new ArrayList<>();

      for (Town t : this.ctx.civ.townsOf(c)) {
         l.add("§b" + t.name() + ":");

         for (UUID id : t.residents()) {
            Resident x = this.ctx.civ.resident(id);
            l.add("§7  " + this.ctx.civ.name(id) + " §8— " + (x == null ? "" : this.ctx.civ.rolesText(x)));
         }
      }

      Ui.notice(p, "§dУчастники " + c.name(), l, null);
   }

   private void group(Player p, Civilization c, String[] a) {
      Resident me = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "":
         case "info": {
            Msg.info(p, "leaders: " + this.names(c.leaders()) + "; advisers: " + this.names(c.advisers()));
            break;
         }
         case "add":
         case "remove": {
            need(a, 3, "/civ group " + sub(a) + " <ник> <leaders|advisers>");
            this.ctx.civ.require(me, Roles.Action.CIV_GROUPS);
            Resident x = this.known(a[1]);
            if (this.ctx.civ.civOf(x) != c) {
               throw Msg.fail(x.name() + " не состоит в вашей цивилизации.");
            }
            Set<UUID> g = switch (a[2].toLowerCase(Locale.ROOT)) {
               case "leaders" -> c.leaders();
               case "advisers" -> c.advisers();
               default -> throw Msg.fail("Группы: leaders, advisers.");
            };
            if (sub(a).equals("add")) {
               g.add(x.id());
            } else {
               if (x.id().equals(c.leader())) {
                  throw Msg.fail("Главного лидера не удалить — /civ changeowner.");
               }

               g.remove(x.id());
            }

            Msg.ok(p, "Готово: " + this.ctx.civ.rolesText(x));
            break;
         }
         default: {
            throw Msg.fail("/civ group info|add|remove");
         }
      }
   }

   private void set(Player p, Civilization c, String[] a) {
      this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.CIV_SETTINGS);
      need(a, 2, "/civ set <taxes|science|color|tag> <значение>");
      switch (sub(a)) {
         case "taxes":
         case "taxrate": {
            double v = Double.parseDouble(a[1]) / 100.0;
            double cap = this.ctx.gov.taxCap(c);
            if (v > cap + 1.0E-9) {
               throw Msg.fail("Строй «" + this.ctx.gov.of(c).name() + "» разрешает налог не выше " + Msg.num(cap * 100.0) + "%.");
            }

            c.setTaxRate(v);
            Msg.ok(p, "Налог с дохода городов: " + Msg.num(c.taxRate() * 100.0) + "%");
            break;
         }
         case "science": {
            c.setSciencePercent(Double.parseDouble(a[1]) / 100.0);
            Msg.ok(p, "В науку идёт " + Msg.num(c.sciencePercent() * 100.0) + "% налога (1 наука = 17.5 монет)");
            break;
         }
         case "color": {
            if (!a[1].matches("[0-9A-Fa-f]{6}")) {
               throw Msg.fail("Цвет — 6 hex-цифр, например FF8800.");
            }

            c.setColor(a[1].toUpperCase(Locale.ROOT));
            Msg.ok(p, "Цвет цивилизации: #" + c.color());
            break;
         }
         case "tag": {
            if (!a[1].matches("[A-Za-z]{1,5}")) {
               throw Msg.fail("Тег — до 5 латинских букв.");
            }

            c.setTag(a[1].toUpperCase(Locale.ROOT));
            Msg.ok(p, "Тег цивилизации: [" + c.tag() + "]");
            break;
         }
         default: {
            TownCommand.stage3(p, "civ set " + sub(a));
         }
      }
   }

   private void settingsMenu(Player p, Civilization c) {
      Ui.form(
         p,
         "§dНалоги и наука",
         List.of("§7Налог — доля часового дохода городов в казну цивилизации.", "§7Наука — какая доля налога тратится на науку (17.5 монет за 1 науку)."),
         List.of(new Ui.Field("tax", "Налог, %", Msg.num(c.taxRate() * 100.0), 5), new Ui.Field("sci", "В науку, %", Msg.num(c.sciencePercent() * 100.0), 5)),
         "Сохранить",
         (pl, v) -> {
            pl.performCommand("civ set taxes " + v.get("tax"));
            pl.performCommand("civ set science " + v.get("sci"));
         }
      );
   }

   private void research(Player p, Civilization c, String[] a) {
      Resident me = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "":
         case "list": {
            this.researchMenu(p);
            break;
         }
         case "available":
         case "avail": {
            this.ctx.researchActions.listAvailable(p, c);
            break;
         }
         case "on":
         case "change": {
            need(a, 2, "/civ research on <технология>");
            this.ctx.civ.require(me, Roles.Action.CIV_RESEARCH);
            TechTree.Tech tx = this.ctx.research.tree().find(String.join(" ", tail(a, 1)));
            if (tx == null) {
               throw Msg.fail("Нет технологии «" + String.join(" ", tail(a, 1)) + "» (/civ research list).");
            }

            if (c.researching() != null && sub(a).equals("on")) {
               throw Msg.fail("Уже идёт «" + this.ctx.research.name(c.researching()) + "». Сменить: /civ research change <…> (деньги не вернутся).");
            }

            this.ctx.research.start(c, tx);
            break;
         }
         case "progress":
         case "calc": {
            TechTree.Tech t = this.ctx.research.tree().get(c.researching());
            if (t == null) {
               Msg.info(p, "Сейчас ничего не исследуется.");
            } else {
               Msg.info(
                  p,
                  t.name()
                     + ": "
                     + Msg.num(c.researchProgress())
                     + " / "
                     + Msg.num(this.ctx.research.beakerCost(t, c))
                     + " науки, ~"
                     + this.ctx.research.eta(c)
                     + " ("
                     + Msg.num(this.ctx.research.beakersPerHour(c))
                     + " в час)"
               );
            }
            break;
         }
         case "finished": {
            Msg.info(p, "Изучено: " + (c.techs().isEmpty() ? "ничего" : String.join(", ", c.techs().stream().map(this.ctx.research::name).toList())));
            break;
         }
         case "era": {
            Msg.info(
               p,
               "Ваша эра: "
                  + this.ctx.research.tree().eraName(this.ctx.research.era(c))
                  + ", эра лидера мира: "
                  + this.ctx.research.tree().eraName(this.ctx.research.leaderEra())
            );
            break;
         }
         case "queue": {
            String op = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
            if (op.equals("add")) {
               need(a, 3, "/civ research queue add <технология>");
               this.ctx.civ.require(me, Roles.Action.CIV_RESEARCH);
               TechTree.Tech t = this.ctx.research.tree().find(String.join(" ", tail(a, 2)));
               if (t == null) {
                  throw Msg.fail("Нет такой технологии.");
               }

               c.researchQueue().add(t.id());
               Msg.ok(p, "«" + t.name() + "» добавлена в очередь.");
            } else if (op.equals("cancel")) {
               this.ctx.civ.require(me, Roles.Action.CIV_RESEARCH);
               c.researchQueue().clear();
               Msg.ok(p, "Очередь очищена.");
            } else {
               Msg.info(
                  p,
                  "Очередь: " + (c.researchQueue().isEmpty() ? "пусто" : String.join(" → ", c.researchQueue().stream().map(this.ctx.research::name).toList()))
               );
            }
            break;
         }
         default: {
            throw Msg.fail("/civ research list|on|change|progress|finished|era|calc|queue");
         }
      }
   }

   /** Исследования — дерево технологий по эрам (окно-диалог, без клиентского мода). */
   public void researchMenu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Civilization c = this.myCiv(r);
      new TechTreeScreen(this.ctx).open(p, c);
   }

   private void dip(Player p, Civilization c, String[] a) {
      WarService W = this.ctx.wars;
      String op = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
      switch (op) {
         case "":
         case "list":
         case "show": {
            Civilization o = op.equals("show") && a.length > 1 ? this.ctx.civ.civ(a[1]) : c;
            if (o == null) {
               throw Msg.fail("Цивилизация «" + a[1] + "» не найдена (/civ list).");
            }

            List<String> l = new ArrayList<>();

            for (Civilization x : this.ctx.civ.civs.values()) {
               if (x != o) {
                  WarService.Relation rel = W.relation(o, x);
                  if (rel != WarService.Relation.NEUTRAL) {
                     l.add(rel.color + rel.ru + "§7 — §f" + x.name());
                  }
               }
            }

            l.add("");
            l.add(this.ctx.warActive ? "§c§lИдёт Время Войны" : "§7Время Войны: " + W.nextWarText());
            l.add("§8Остальные цивилизации — нейтралитет.");
            if (op.isEmpty()) {
               l.add("§7/civ dip request <цив.> peace|neutral|ally · declare <цив.> hostile|war · dissolution <цив.> · global");
            }

            Ui.notice(p, "§dДипломатия «" + o.name() + "»", l, null);
            break;
         }
         case "global": {
            List<String> l = W.list();
            Ui.notice(p, "§dДипломатия мира", l.isEmpty() ? List.of("§7Все цивилизации нейтральны.") : l, null);
            break;
         }
         case "wars":
         case "allies":
         case "peaces":
         case "hostiles": {
            WarService.Relation rel = switch (op) {
               case "wars" -> WarService.Relation.WAR;
               case "allies" -> WarService.Relation.ALLY;
               case "peaces" -> WarService.Relation.PEACE;
               default -> WarService.Relation.HOSTILE;
            };
            Msg.info(p, rel.color + rel.ru + "§7: " + String.join(", ", W.withRelation(c, rel).stream().map(Civilization::name).toList()));
            break;
         }
         case "declare": {
            need(a, 3, "/civ dip declare <цивилизация> hostile|war");
            this.manager(p, c);
            Civilization o = this.other(a[1]);
            WarService.Relation rel = WarService.Relation.parse(a[2]);
            if (rel == null) {
               throw Msg.fail("/civ dip declare <цивилизация> hostile|war");
            }

            W.declare(c, o, rel, false);
            break;
         }
         case "request": {
            need(a, 3, "/civ dip request <цивилизация> peace|neutral|ally");
            this.manager(p, c);
            Civilization o = this.other(a[1]);
            WarService.Relation rel = WarService.Relation.parse(a[2]);
            if (rel == null || rel == WarService.Relation.WAR || rel == WarService.Relation.HOSTILE) {
               throw Msg.fail("Запросить можно peace, neutral или ally (войну и враждебность — declare).");
            }

            if (W.relation(c, o) == rel) {
               throw Msg.fail("С «" + o.name() + "» уже " + rel.ru + ".");
            }

            List<Player> them = new ArrayList<>();

            for (Player x : Bukkit.getOnlinePlayers()) {
               if (o.canManage(x.getUniqueId())) {
                  them.add(x);
               }
            }

            if (them.isEmpty()) {
               throw Msg.fail("Ответить может лидер или советник «" + o.name() + "», а их нет в сети.");
            }

            WarService.Relation rr = rel;

            for (Player x : them) {
               this.ctx
                  .invites
                  .send(
                     x,
                     c.title() + " «" + c.name() + "» предлагает: " + rr.color + rr.ru + "§e. Ответ: /civ dip respond yes|no",
                     () -> W.agree(c, o, rr),
                     () -> Msg.info(p, "«" + o.name() + "» отклонили предложение (" + rr.ru + ").")
                  );
            }

            Msg.ok(p, "Предложение (" + rel.ru + ") отправлено: " + String.join(", ", them.stream().map(Player::getName).toList()) + ".");
            break;
         }
         case "respond": {
            need(a, 2, "/civ dip respond yes|no");
            p.performCommand(!a[1].equalsIgnoreCase("yes") && !a[1].equalsIgnoreCase("да") ? "deny" : "accept");
            break;
         }
         case "dissolution": {
            need(a, 2, "/civ dip dissolution <цивилизация>");
            this.manager(p, c);
            Civilization o = this.other(a[1]);
            Ui.confirm(
               p, "§eРасторгнуть отношения с «" + o.name() + "»?", List.of("§7Мир или союз сменится нейтралитетом."), "Расторгнуть", pl -> W.dissolve(c, o)
            );
            break;
         }
         case "liberate": {
            need(a, 2, "/civ dip liberate <город>");
            this.manager(p, c);
            Town t = this.ctx.civ.town(a[1]);
            if (t == null || !c.key().equals(t.civ()) || !t.captured()) {
               throw Msg.fail("У вас нет захваченного города " + a[1] + ".");
            }

            Ui.confirm(
               p,
               "§aВернуть " + t.name() + " родине?",
               List.of("§7Город вернётся цивилизации «" + t.motherCiv() + "».", "§7Если это столица — цивилизация восстановится с одним этим городом."),
               "Вернуть",
               pl -> W.liberate(t)
            );
            break;
         }
         case "capitulate": {
            need(a, 2, "/civ dip capitulate <город>");
            this.manager(p, c);
            Town t = this.ctx.civ.town(a[1]);
            if (t == null || !t.captured() || !c.key().equals(t.motherCiv())) {
               throw Msg.fail("Город " + a[1] + " — не ваш захваченный город.");
            }

            Ui.confirm(
               p, "§cСдать " + t.name() + " победителю?", List.of("§7Город забудет родину и не вернётся при революции."), "Сдать", pl -> W.capitulate(t)
            );
            break;
         }
         default: {
            throw Msg.fail("/civ dip [show|global|wars|allies|peaces|hostiles|request|respond|declare|dissolution|liberate|capitulate]");
         }
      }
   }

   private void manager(Player p, Civilization c) {
      if (!c.canManage(p.getUniqueId())) {
         throw Msg.fail("Дипломатией управляют лидеры и советники цивилизации.");
      }

      if (c.conquered()) {
         throw Msg.fail("Покорённая цивилизация не ведёт дипломатию — только /civ revolution.");
      }
   }

   private Civilization other(String name) {
      Civilization o = this.ctx.civ.civ(name);
      if (o == null) {
         throw Msg.fail("Цивилизация «" + name + "» не найдена (/civ list).");
      } else {
         return o;
      }
   }

   private void gov(Player p, Civilization c, String[] a) {
      switch (sub(a)) {
         case "":
         case "info": {
            this.ctx.screens.civ().government(p, c);
            break;
         }
         case "list": {
            this.ctx.screens.civ().government(p, c);
            break;
         }
         case "remain": {
            Msg.info(
               p,
               c.pendingGovernment() == null
                  ? "Анархии нет."
                  : "До строя «" + Government.byId(c.pendingGovernment()).name() + "»: " + this.ctx.gov.remaining(c)
            );
            break;
         }
         case "change": {
            need(a, 2, "/civ gov change <название>");
            Government g = Government.find(String.join(" ", tail(a, 1)));
            if (g == null) {
               throw Msg.fail("Нет строя «" + String.join(" ", tail(a, 1)) + "» (/civ gov list).");
            }

            this.ctx.gov.change(p, c, g);
            break;
         }
         default: {
            throw Msg.fail("/civ gov info|list|change|remain");
         }
      }
   }

   private String names(Set<UUID> ids) {
      return ids.isEmpty() ? "нет" : String.join(", ", ids.stream().map(this.ctx.civ::name).toList());
   }

   private void help(Player p) {
      p.sendMessage(
         new String[]{
            "§d=== Команды цивилизации (/civ) ===",
            "§e/civ§r — окно; §e/civ info§r; §e/civ show <имя>§r; §e/civ list§r; §e/civ top5§r; §e/civ members§r",
            "§e/civ deposit|withdraw <сумма>§r — казна; §e/civ set taxes|science|color|tag§r; §e/civ motd [текст]",
            "§e/civ group info|add|remove <ник> <leaders|advisers>§r; §e/civ changeowner <ник>",
            "§e/civ research list|on|change|progress|finished|era|calc|queue add|cancel",
            "§e/civ townlist§r; §e/civ location§r; §e/civ time§r; §e/civ wonders§r; §e/civ progress§r; §e/civ debt",
            "§e/civ trade§r — склад торговых ресурсов (§e/c trade§r); §e/civ trade collect|deposit|withdraw|gift|list",
            "§e/civ war§r — военные лагеря и корабли (§e/civ war list|upgrade|destroy|tp|menu§r); §e/civ dip§r — дипломатия",
            "§e/build style§r — стили построек (покупка и выбор темы); §e/build height <±N>§r — смещение постройки по высоте",
            "§e/civ gov info|list|change|remain§r — государственный строй; §e/civ revolution",
            "§e/civ talents§r; §e/civ religion§r; §e/civ nation§r; §e/civ event§r; §e/civ space§r; §e/civ victory§r; §e/civ scouts§r; §e/civ settler",
            "§e/civ market§r — Мировой рынок (нужно здание и технология)"
         }
      );
   }

   @Override
   protected List<String> complete(CommandSender s, String[] a) {
      if (a.length == 1) {
         return List.of(
            "info",
            "show",
            "list",
            "top5",
            "members",
            "townlist",
            "location",
            "deposit",
            "withdraw",
            "group",
            "set",
            "motd",
            "changeowner",
            "research",
            "time",
            "wonders",
            "dip",
            "settler",
            "trade",
            "war",
            "wartarget",
            "market",
            "gov",
            "talents",
            "religion",
            "nation",
            "event",
            "space",
            "victory",
            "scouts",
            "progress",
            "debt",
            "revolution",
            "help"
         );
      }

      return switch (sub(a)) {
         case "trade" -> a.length == 2
            ? List.of("menu", "collect", "list", "deposit", "withdraw", "gift", "help")
            : (a.length == 3 && (a[1].equalsIgnoreCase("deposit") || a[1].equalsIgnoreCase("withdraw"))
               ? TradeService.RES.values().stream().filter(x -> !x.territory().equals("wonder")).map(TradeService.Res::id).toList()
               : (a.length == 3 && a[1].equalsIgnoreCase("gift")
                  ? this.ctx.civ.civs.values().stream().map(Civilization::name).toList()
                  : this.ctx.civ.towns().stream().map(Town::name).toList()));
         case "war" -> a.length == 2 ? List.of("list", "upgrade", "destroy", "tp", "help") : List.of();
         case "wartarget" -> List.of("next", "prev");
         case "market" -> List.of();
         case "research" -> a.length == 2
            ? List.of("list", "available", "on", "change", "progress", "finished", "era", "calc", "queue")
            : this.ctx.research.tree().all().stream().map(TechTree.Tech::name).toList();
         case "group" -> a.length == 2 ? List.of("info", "add", "remove") : (a.length == 3 ? this.onlineNames() : List.of("leaders", "advisers"));
         case "set" -> List.of("taxes", "science", "color", "tag");
         case "show" -> this.ctx.civ.civs.values().stream().map(Civilization::name).toList();
         case "changeowner" -> this.onlineNames();
         default -> List.of();
      };
   }
}
