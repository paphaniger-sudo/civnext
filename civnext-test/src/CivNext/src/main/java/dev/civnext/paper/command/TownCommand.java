package dev.civnext.paper.command;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TownLevels;
import dev.civnext.core.culture.BiomeYieldTable;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Effect;
import dev.civnext.core.effects.Happiness;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.MiningService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.ReligionService;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class TownCommand extends CivCommandBase {
   public TownCommand(CivContext ctx) {
      super(ctx);
   }

   private Town myTown(Resident r) {
      Town t = this.ctx.civ.selectedTown(r);
      if (t == null) {
         throw Msg.fail("Вы не житель города. Город основывается Флагом провинции или вас приглашают: /t add <ник>.");
      } else {
         return t;
      }
   }

   private Town ownTown(Resident r) {
      Town t = this.ctx.civ.townOf(r);
      if (t == null) {
         throw Msg.fail("Вы не житель города.");
      } else {
         return t;
      }
   }

   private Town viewTown(Resident r) {
      Town t = this.ctx.civ.selectedTown(r);
      return t == null ? this.myTown(r) : t;
   }

   private void select(Player p, Resident r, String name) {
      if (this.ctx.civ.civOf(r) == null) {
         throw Msg.fail("Выбирать город можно внутри цивилизации.");
      }

      if (name == null) {
         this.ctx.screens.civ().towns(p);
      } else {
         Town t = this.townArg(name);
         if (!this.ctx.civ.canSelect(r, t)) {
            throw Msg.fail("Выбрать чужой город может только лидер или советник его цивилизации.");
         }

         r.setSelectedTown(t.name().toLowerCase(Locale.ROOT));
         Msg.ok(
            p,
            "Выбран город "
               + t.name()
               + (
                  t == this.ctx.civ.townOf(r)
                     ? " (ваш)"
                     : (
                        this.ctx.civ.manages(r, t)
                           ? " — вы управляете им как мэр: /build, /t upgrade, /t claim, казна, группы, бараки"
                           : " — окна покажут его в режиме просмотра"
                     )
               )
               + "."
         );
         this.ctx.screens.town().overview(p, t);
      }
   }

   private Town townArg(String name) {
      Town t = this.ctx.civ.town(name);
      if (t == null) {
         throw Msg.fail("Город " + name + " не найден (/t list).");
      } else {
         return t;
      }
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "": {
            this.ctx.screens.town().open(p);
            break;
         }
         case "help": {
            this.help(p);
            break;
         }
         case "info": {
            this.info(p, a.length > 1 && !a[1].equalsIgnoreCase("help") ? null : this.viewTown(r), tail(a, 1));
            break;
         }
         case "select": {
            this.select(p, r, a.length > 1 ? a[1] : null);
            break;
         }
         case "tp":
         case "teleport": {
            if (a.length < 2) {
               Civilization c = this.ctx.civ.civOf(r);
               List<String> l = new ArrayList<>();
               l.add("§7Телепорт к Ратуше/Капитолию города своей цивилизации: §f/t tp <город>");
               l.add("§7Цена §6" + Msg.coins(this.ctx.plugin.getConfig().getDouble("transport.town-tp-cost", 5000.0)) + "§7, перезарядка "
                  + Msg.duration(this.ctx.plugin.getConfig().getLong("transport.town-tp-cooldown-seconds", 300L) * 1000L) + ".");
               if (c != null) {
                  l.add("§7Города: §f" + String.join("§7, §f", this.ctx.civ.townsOf(c).stream().map(Town::name).toList()));
               }

               Ui.notice(p, "§bТелепорт между городами", l, null);
            } else {
               this.ctx.transport.townTeleport(p, this.townArg(a[1]));
            }
            break;
         }
         case "buildings": {
            this.ctx.screens.town().buildings(p, this.viewTown(r), 0);
            break;
         }
         case "effects": {
            this.ctx.screens.town().effects(p, this.viewTown(r), 0);
            break;
         }
         case "show": {
            need(a, 2, "/t show <город>");
            this.showTown(p, this.townArg(a[1]));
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
            this.members(p, this.myTown(r));
            break;
         }
         case "add": {
            need(a, 2, "/t add <ник>");
            this.ctx.townSvc.invite(p, this.myTown(r), this.online(a[1]));
            break;
         }
         case "evict": {
            need(a, 2, "/t evict <ник>");
            this.evict(p, a[1]);
            break;
         }
         case "leave": {
            Ui.confirm(
               p,
               "§6Покинуть город?",
               List.of("§7Вступить в другой город можно будет через " + (int)this.ctx.plugin.getConfig().getDouble("civ.join-cooldown-hours", 12.0) + " ч."),
               "Покинуть",
               pl -> {
                  this.ctx.townSvc.leave(this.ctx.civ.resident(pl), "покинул город");
                  Msg.ok(pl, "Вы покинули город.");
               }
            );
            break;
         }
         case "claim": {
            this.ctx.townSvc.claim(p, this.myTown(r));
            break;
         }
         case "unclaim": {
            this.ctx.townSvc.unclaim(p, this.myTown(r));
            break;
         }
         case "deposit": {
            need(a, 2, "/t deposit <сумма>");
            this.deposit(p, this.myTown(r), a[1]);
            break;
         }
         case "withdraw": {
            need(a, 2, "/t withdraw <сумма|all>");
            this.withdraw(p, this.myTown(r), a[1]);
            break;
         }
         case "group": {
            this.group(p, this.myTown(r), tail(a, 1));
            break;
         }
         case "leavegroup": {
            need(a, 3, "/t leavegroup <город> <группа>");
            Set<UUID> g = this.townArg(a[1]).group(a[2]);
            if (g == null || !g.remove(p.getUniqueId())) {
               throw Msg.fail("Вы не в этой группе.");
            }

            Msg.ok(p, "Вы вышли из группы " + a[2] + ".");
            break;
         }
         case "set": {
            this.set(p, this.myTown(r), tail(a, 1));
            break;
         }
         case "upgrade": {
            this.upgrade(p, this.myTown(r), tail(a, 1));
            break;
         }
         case "outlaw": {
            this.outlaw(p, this.myTown(r), tail(a, 1));
            break;
         }
         case "location": {
            Town t = this.myTown(r);
            Msg.info(
               p,
               "Центр города "
                  + t.name()
                  + ": чанк "
                  + t.centerChunkX()
                  + ", "
                  + t.centerChunkZ()
                  + " (≈ "
                  + (t.centerChunkX() * 16 + 8)
                  + ", "
                  + (t.centerChunkZ() * 16 + 8)
                  + ")"
            );
            break;
         }
         case "survey": {
            this.survey(p, a);
            break;
         }
         case "happycalc": {
            need(a, 3, "/t happycalc <счастье> <несчастье>");
            double h = Double.parseDouble(a[1]);
            double u = Double.parseDouble(a[2]);
            Msg.info(p, "Счастье: " + Msg.num(h / Math.max(1.0E-4, h + u) * 100.0) + "%");
            break;
         }
         case "chammers": {
            this.chammers(p, this.myTown(r));
            break;
         }
         case "disbandtown": {
            Town t = this.myTown(r);
            this.ctx.civ.require(r, Roles.Action.TOWN_DISBAND);
            Ui.confirm(
               p,
               "§4Распустить город " + t.name() + "?",
               List.of(
                  "§cВсе участки и постройки города исчезнут.",
                  t.name().equalsIgnoreCase(this.ctx.civ.civOf(t) == null ? "" : this.ctx.civ.civOf(t).capital())
                     ? "§cЭто столица — вместе с ней прекратит существование вся цивилизация!"
                     : ""
               ),
               "Распустить",
               pl -> this.ctx.townSvc.disband(t, "распущен мэром")
            );
            break;
         }
         case "capitulate": {
            Town t = this.myTown(r);
            if (!this.ctx.civ.manages(r, t)) {
               throw Msg.fail("Капитулировать может мэр города или лидер цивилизации.");
            }

            if (!t.captured()) {
               throw Msg.fail("Город не захвачен.");
            }

            Ui.confirm(
               p,
               "§cКапитуляция " + t.name(),
               List.of("§7Город окончательно перейдёт к захватчику и забудет родину:", "§7при революции он не вернётся."),
               "Сдаться",
               pl -> this.ctx.wars.capitulate(t)
            );
            break;
         }
         case "claimmayor": {
            Town t = this.ownTown(r);
            long days = (long)this.ctx.plugin.getConfig().getDouble("civ.inactive-days", 7.0);

            for (UUID id : t.group("mayors")) {
               Resident m = this.ctx.civ.resident(id);
               boolean online = Bukkit.getPlayer(id) != null;
               if (online || m != null && System.currentTimeMillis() - m.lastSeen() < days * 86400000L) {
                  throw Msg.fail("Мэр " + (m == null ? "" : m.name()) + " активен — стать мэром можно, если все мэры не заходили " + days + " дней.");
               }
            }

            t.group("mayors").add(p.getUniqueId());
            this.ctx.townSvc.tell(t, "§6" + p.getName() + " объявил себя мэром (прежние мэры неактивны " + days + "+ дней).");
            return;
         }
         case "change":
         case "changetown": {
            need(a, 2, "/t change <город вашей цивилизации>");
            if (this.ctx.warActive) {
               throw Msg.fail("Во Время Войны /t change отключён.");
            }

            Town from = this.ownTown(r);
            Town to = this.townArg(a[1]);
            Civilization c = this.ctx.civ.civOf(from);
            if (to == from) {
               throw Msg.fail("Вы уже в этом городе.");
            }

            if (c == null || c != this.ctx.civ.civOf(to) || to.captured()) {
               throw Msg.fail("Переехать можно только в город своей цивилизации.");
            }

            double cost = this.ctx.plugin.getConfig().getDouble("civ.change-town-cost", 50000.0);
            Ui.confirm(
               p,
               "§bПереезд в " + to.name(),
               List.of("§7Цена: §6" + Msg.coins(cost) + "§7 с вашего счёта, без ожидания и приглашения.", "§7Должности в " + from.name() + " будут сняты."),
               "Переехать",
               pl -> {
                  Resident me = this.ctx.civ.resident(pl);
                  if (from.isMayor(me.id()) && from.group("mayors").size() <= 1 && from.residents().size() > 1) {
                     throw Msg.fail("Вы единственный мэр " + from.name() + " — сначала назначьте другого.");
                  }

                  if (!me.withdraw(cost)) {
                     throw Msg.fail("Нужно " + Msg.coins(cost) + ", у вас " + Msg.coins(me.coins()) + ".");
                  }

                  from.removeResident(me.id());
                  to.addResident(me.id());
                  me.setTown(to.name());
                  this.ctx.townSvc.tell(from, "§7" + pl.getName() + " переехал в " + to.name() + ".");
                  this.ctx.townSvc.tell(to, "§a" + pl.getName() + " переехал в город из " + from.name() + ".");
                  this.ctx.townSvc.emptied(from);
               }
            );
            break;
         }
         case "reset": {
            if (a.length < 2 || !a[1].equalsIgnoreCase("library")) {
               throw Msg.fail("/t reset library — удалить все слоты зачарований библиотеки.");
            }

            Town t = this.myTown(r);
            this.ctx.civ.requireUpgrade(r, t);
            this.ctx.enchants.forceActive(t, List.of());
            Msg.ok(p, "Слоты зачарований библиотеки очищены.");
            break;
         }
         case "quarry": {
            Town t = this.myTown(r);
            StructureInstance q = this.ctx
               .structures
               .values()
               .stream()
               .filter(x -> x.town().equalsIgnoreCase(t.name()) && (x.def().id().equals("quarry") || x.def().id().equals("trommel")))
               .findFirst()
               .orElse(null);
            if (q == null) {
               throw Msg.fail("В городе нет Карьера.");
            }

            this.ctx.mining.open(p, q);
            break;
         }
         case "warning": {
            Msg.info(p, "Предупреждений у города нет.");
            break;
         }
         case "templates": {
            Msg.info(
               p,
               "Стиль построек сервера: §f" + this.ctx.plugin.getConfig().getString("templates.theme", "default") + "§7. Свои стили городов пока не продаются."
            );
            break;
         }
         case "event": {
            this.ctx.events.showTown(p, this.myTown(r));
            break;
         }
         case "enablestructure": {
            stage3(p, sub(a));
            break;
         }
         case "barracks": {
            this.ctx.barracks.command(p, this.myTown(r), a);
            break;
         }
         default: {
            this.help(p);
         }
      }
   }

   static void stage3(Player p, String what) {
      Msg.info(p, "§eКоманда «" + what + "» относится к системам следующего этапа (войны, юниты, события, несколько городов) — появится вместе с ними.");
   }

   private void menu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.townOf(r);
      if (t == null) {
         Ui.notice(
            p,
            "§bГород",
            List.of(
               "§7Вы не житель города.",
               "",
               "§fСвой город: скрафтите §6Флаг основания провинции§f (/res book → Особые)",
               "§fи нажмите им ПКМ по ровной земле вдали от других городов.",
               "§fЧужой город: попросите мэра — §e/t add " + p.getName(),
               "",
               "§8Нельзя быть одновременно в лагере и городе: вступив, вы покинете лагерь."
            ),
            null
         );
      } else {
         List<Roles.Role> roles = this.ctx.civ.roles(r);
         List<Ui.Button> b = new ArrayList<>();
         b.add(Ui.Button.of("§eПодробно", pl -> this.info(pl, t, new String[0])));
         b.add(Ui.Button.of("§bЖители (" + t.residents().size() + ")", pl -> this.members(pl, t)));
         b.add(Ui.Button.of("§6Казна", this::treasuryMenu));
         b.add(Ui.Button.of("§aПостройки", pl -> pl.performCommand("build")));
         if (Roles.can(roles, Roles.Action.TOWN_CLAIM)) {
            b.add(
               new Ui.Button(
                  "§aЗаприватить чанк здесь", "§7Цена: " + Msg.coins(this.ctx.townSvc.levels.get(t.level()).plotCost()), pl -> this.ctx.townSvc.claim(pl, t)
               )
            );
         }

         if (Roles.can(roles, Roles.Action.TOWN_INVITE)) {
            b.add(
               Ui.Button.of(
                  "§aПригласить",
                  pl -> Ui.input(
                     pl,
                     "§bПригласить в город",
                     List.of("§7Игрок получит приглашение и ответит /accept."),
                     "Ник",
                     "",
                     16,
                     (x, n) -> this.ctx.townSvc.invite(x, t, this.online(n))
                  )
               )
            );
         }

         if (this.ctx.civ.canUpgrade(r, t)) {
            b.add(Ui.Button.of("§dУлучшить город", pl -> this.upgradeMenu(pl, t)));
         }

         if (Roles.can(roles, Roles.Action.TOWN_SETTINGS)) {
            b.add(Ui.Button.of("§7Налоги", pl -> this.taxMenu(pl, t)));
         }

         if (Roles.can(roles, Roles.Action.TOWN_GROUPS)) {
            b.add(Ui.Button.of("§7Группы", pl -> this.groupsMenu(pl, t)));
         }

         b.add(Ui.Button.of("§cПокинуть город", pl -> pl.performCommand("t leave")));
         Ui.menu(p, "§bГород " + t.name(), this.summary(t, r), b);
      }
   }

   private List<String> summary(Town t, Resident viewer) {
      TownLevels.Level lv = this.ctx.townSvc.levels.get(t.level());
      CultureLevels.Level cl = t.cultureLevel(this.ctx.cultureLevels);
      Civilization civ = this.ctx.civ.civOf(t);
      List<String> l = new ArrayList<>();
      if (civ != null) {
         l.add("§7" + civ.title() + ": §d" + civ.name() + (t.name().equalsIgnoreCase(civ.capital()) ? " §7(столица)" : ""));
      }

      l.add("§7Уровень: §f" + t.level() + " «" + lv.title() + "»§7, участков §f" + t.plots().size() + " / " + lv.plots());
      l.add(
         "§7Казна: §6"
            + Msg.coins(t.treasury())
            + (t.debt() > 0.0 ? " §c(долг " + Msg.coins(t.debt()) + ")" : "")
            + "§7, содержание §f"
            + Msg.coins(lv.upkeep())
            + "/сутки"
      );
      l.add("§7Культура: §f" + Msg.num(t.get(Town.Resource.CULTURE)) + "§7, уровень §f" + cl.level() + "§7, радиус §f" + cl.radiusChunks() + " чанков");
      l.add(
         "§7В час: §cмолоточки "
            + Msg.num(t.lastHour(Town.Resource.HAMMERS))
            + " §bнаука "
            + Msg.num(t.lastHour(Town.Resource.BEAKERS))
            + " §aрост "
            + Msg.num(t.lastHour(Town.Resource.GROWTH))
            + " §6монеты "
            + Msg.num(t.lastHour(Town.Resource.COINS))
      );
      l.add("§7Счастье: §f" + Msg.num(t.get(Town.Resource.HAPPINESS)));

      for (ConstructionService.Job j : this.ctx.construction.jobsOf(t)) {
         l.add("§eСтроится: §f" + j.def.nameRu() + " §7" + Math.round(j.progress() * 100.0) + "%, ~" + this.ctx.construction.eta(j));
      }

      l.add("§7Ваши роли: §f" + this.ctx.civ.rolesText(viewer));
      return l;
   }

   private void info(Player p, Town t, String[] a) {
      if (t == null) {
         t = this.myTown(this.ctx.civ.resident(p));
      }

      String what = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
      List<String> l = new ArrayList<>(this.summary(t, this.ctx.civ.resident(p)));
      switch (what) {
         case "upkeep":
         case "structures": {
            l.add("§eСодержание в сутки:");
            l.add("§7 уровень города: " + Msg.coins(this.ctx.townSvc.levels.get(t.level()).upkeep()));

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.town().equalsIgnoreCase(t.name())) {
                  CivContext.Stats st = this.ctx.stats(s.def().id());
                  l.add("§7 " + s.def().nameRu() + ": " + Msg.coins(st == null ? 0.0 : st.upkeep()));
               }
            }
            break;
         }
         case "area":
         case "culture": {
            l.clear();
            l.add(
               "§eКультура: §f"
                  + Msg.num(t.get(Town.Resource.CULTURE))
                  + "§7, уровень "
                  + t.cultureLevel(this.ctx.cultureLevels).level()
                  + ", радиус "
                  + t.cultureLevel(this.ctx.cultureLevels).radiusChunks()
                  + " чанков"
            );
            l.addAll(this.ctx.buffs.statLines(t, Stat.CULTURE));
            l.add("§7Что дают земли культуры — /t survey " + t.cultureLevel(this.ctx.cultureLevels).level() + " у ратуши.");
            break;
         }
         case "hammers": {
            l.clear();
            l.add("§cМолоточки: §f" + Msg.num(t.lastHour(Town.Resource.HAMMERS)) + " в час");
            l.addAll(this.ctx.buffs.statLines(t, Stat.HAMMERS));
            break;
         }
         case "beakers": {
            l.clear();
            l.add("§bНаука: §f" + Msg.num(t.lastHour(Town.Resource.BEAKERS)) + " в час");
            l.addAll(this.ctx.buffs.statLines(t, Stat.BEAKERS));
            break;
         }
         case "growth": {
            l.clear();
            l.add("§aРастительность (урожайность): §f" + Msg.num(t.lastHour(Town.Resource.GROWTH)) + " в час");
            l.addAll(this.ctx.buffs.statLines(t, Stat.GROWTH));
            break;
         }
         case "happiness":
         case "rates": {
            l.clear();
            l.addAll(this.ctx.buffs.statLines(t, Stat.HAPPINESS));
            Government g = this.ctx.gov.of(this.ctx.civ.civOf(t));
            l.add(
               "§7Строй «"
                  + g.name()
                  + "»: молотки ×"
                  + Msg.num(g.hammers())
                  + ", наука ×"
                  + Msg.num(g.beakers())
                  + ", культура ×"
                  + Msg.num(g.culture())
                  + ", рост ×"
                  + Msg.num(g.growth())
                  + ", коттеджи ×"
                  + Msg.num(g.cottage())
                  + ", торговля ×"
                  + Msg.num(g.trade())
            );
            break;
         }
         case "cottage":
         case "cottages":
         case "mine":
         case "mines":
         case "temple": {
            l.clear();
            String want = what.startsWith("cottage") ? "cottage" : (what.startsWith("mine") ? "mine" : "temple");

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.town().equalsIgnoreCase(t.name()) && s.def().id().equals(want)) {
                  l.add(
                     "§f"
                        + s.def().nameRu()
                        + " #"
                        + s.uid()
                        + " §7— уровень §f"
                        + s.level()
                        + "§7, очки "
                        + s.points()
                        + (s.hp() <= 0.0 ? " §c(разрушено)" : "")
                  );
               }
            }

            if (l.isEmpty()) {
               l.add("§7В городе нет таких построек.");
            }
            break;
         }
         case "disabled": {
            l.clear();

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.town().equalsIgnoreCase(t.name()) && s.hp() <= 0.0) {
                  l.add("§c" + s.def().nameRu() + " #" + s.uid() + " — разрушено (/build repairnearest)");
               }
            }

            if (l.isEmpty()) {
               l.add("§aВсе постройки работают.");
            }
            break;
         }
         case "religion": {
            l.clear();
            Civilization rc = this.ctx.civ.civOf(t);
            ReligionService.Religion rel = this.ctx.religion.religionOf(rc);
            l.add("§eРелигия в час: §f" + Msg.num(t.lastHour(Town.Resource.RELIGION)) + "§7 (со счастьем)");
            l.add(
               "§7Религия цивилизации: §f"
                  + (
                     rel == null
                        ? "нет (/civ religion)"
                        : rel.name() + " — " + rel.buff() + ", сила " + Math.round(this.ctx.religion.strength(rc) * 100.0) + "%"
                  )
            );
            break;
         }
         case "trade":
         case "tradeship": {
            l.clear();
            l.addAll(this.ctx.trade.townInfo(t));
            break;
         }
         case "control": {
            l.add("§7Контрольные блоки: §f" + this.ctx.control.summary(t) + (t.captured() ? " §c(город захвачен, родина " + t.motherCiv() + ")" : ""));
            break;
         }
         case "help": {
            l.clear();
            l.add(
               "§e/t info §7[upkeep | structures | culture | area | hammers | beakers | growth | happiness | rates | cottage | mine | temple | disabled | control]"
            );
            break;
         }
         default: {
            l.add("§7Мэры: §f" + this.names(t.group("mayors")));
            l.add("§7Помощники: §f" + this.names(t.group("assistants")));
         }
      }

      Ui.notice(p, "§bГород " + t.name(), l, null);
   }

   private void showTown(Player p, Town t) {
      Civilization civ = this.ctx.civ.civOf(t);
      Ui.notice(
         p,
         "§bГород " + t.name(),
         List.of(
            "§7" + (civ == null ? "Без цивилизации" : civ.title() + " " + civ.name()),
            "§7Мэр: §f" + this.names(t.group("mayors")),
            "§7Жителей: §f" + t.residents().size() + "§7, участков §f" + t.plots().size(),
            "§7Уровень культуры: §f" + t.cultureLevel(this.ctx.cultureLevels).level()
         ),
         null
      );
   }

   private void list(Player p) {
      List<String> l = new ArrayList<>();

      for (Town t : this.ctx.civ.towns()) {
         if (t.civ() != null) {
            Civilization c = this.ctx.civ.civOf(t);
            l.add("§b" + t.name() + " §7— " + (c == null ? "?" : c.name()) + ", жителей " + t.residents().size());
         }
      }

      if (l.isEmpty()) {
         l.add("§7Городов пока нет.");
      }

      Ui.notice(p, "§bГорода мира", l, null);
   }

   private void top5(Player p) {
      List<Town> ts = new ArrayList<>(this.ctx.civ.towns());
      ts.removeIf(t -> t.civ() == null);
      ts.sort(Comparator.<Town>comparingDouble(t -> t.get(Town.Resource.CULTURE)).reversed());
      List<String> l = new ArrayList<>();

      for (int i = 0; i < Math.min(5, ts.size()); i++) {
         l.add("§e" + (i + 1) + ". §b" + ts.get(i).name() + " §7— культура " + Msg.num(ts.get(i).get(Town.Resource.CULTURE)));
      }

      Ui.notice(p, "§bТоп-5 городов", l.isEmpty() ? List.of("§7Пусто.") : l, null);
   }

   private void members(Player p, Town t) {
      boolean admin = Roles.can(this.ctx.civ.roles(this.ctx.civ.resident(p)), Roles.Action.TOWN_EVICT);
      List<Ui.Button> b = new ArrayList<>();

      for (UUID id : t.residents()) {
         String n = this.ctx.civ.name(id);
         String role = t.isMayor(id) ? "§6★ Мэр " : (t.group("assistants").contains(id) ? "§e☆ " : "§f");
         if (admin && !id.equals(p.getUniqueId())) {
            b.add(
               new Ui.Button(
                  role + n,
                  "§7Нажмите — действия",
                  pl -> Ui.menu(
                     pl,
                     "§b" + n,
                     List.of("§7" + this.ctx.civ.rolesText(this.ctx.civ.resident(id))),
                     List.of(
                        Ui.Button.of("§eСделать помощником", x -> x.performCommand("t group add " + n + " assistants")),
                        Ui.Button.of("§6Сделать мэром", x -> x.performCommand("t group add " + n + " mayors")),
                        Ui.Button.of("§cВыселить", x -> this.evict(x, n))
                     )
                  )
               )
            );
         } else {
            b.add(new Ui.Button(role + n, "§7" + this.ctx.civ.rolesText(this.ctx.civ.resident(id)), null));
         }
      }

      Ui.menu(p, "§bЖители " + t.name(), List.of(), null, b, 2);
   }

   private void evict(Player p, String name) {
      Resident me = this.ctx.civ.resident(p);
      Town t = this.myTown(me);
      this.ctx.civ.require(me, Roles.Action.TOWN_EVICT);
      Resident x = this.known(name);
      if (!t.isResident(x.id())) {
         throw Msg.fail(name + " не живёт в вашем городе.");
      }

      if (t.isMayor(x.id()) && !this.ctx.civ.manages(me, t)) {
         throw Msg.fail("Помощник не может выселить мэра.");
      }

      this.ctx.townSvc.leave(x, "выселен из города");
      Player xp = Bukkit.getPlayer(x.id());
      if (xp != null) {
         Msg.err(xp, "Вас выселили из города " + t.name() + ".");
      }
   }

   private void treasuryMenu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.myTown(r);
      List<Ui.Button> b = new ArrayList<>();
      b.add(
         Ui.Button.of(
            "§aПоложить",
            pl -> Ui.input(
               pl,
               "§6Положить в казну " + t.name(),
               List.of("§7У вас: " + Msg.coins(this.ctx.civ.resident(pl).coins())),
               "Сумма",
               "",
               12,
               (x, v) -> this.deposit(x, t, v)
            )
         )
      );
      if (Roles.can(this.ctx.civ.roles(r), Roles.Action.TOWN_WITHDRAW)) {
         b.add(
            Ui.Button.of(
               "§cЗабрать",
               pl -> Ui.input(
                  pl,
                  "§6Забрать из казны " + t.name(),
                  List.of("§7В казне: " + Msg.coins(t.treasury())),
                  "Сумма или all",
                  "",
                  12,
                  (x, v) -> this.withdraw(x, t, v)
               )
            )
         );
      }

      Ui.menu(
         p, "§6Казна " + t.name(), List.of("§7В казне: §6" + Msg.coins(t.treasury()), t.debt() > 0.0 ? "§cДолг: " + Msg.coins(t.debt()) : "§7Долгов нет"), b
      );
   }

   private void deposit(Player p, Town t, String v) {
      double amount = amount(v);
      Resident r = this.ctx.civ.resident(p);
      if (!r.withdraw(amount)) {
         throw Msg.fail("У вас только " + Msg.coins(r.coins()) + ".");
      }

      t.add(Town.Resource.COINS, amount);
      if (t.debt() > 0.0) {
         double pay = Math.min(t.debt(), t.treasury());
         t.withdraw(pay);
         t.setDebt(t.debt() - pay);
      }

      this.ctx.townSvc.tell(t, "§7" + p.getName() + " положил в казну " + Msg.coins(amount) + ".");
   }

   private void withdraw(Player p, Town t, String v) {
      Resident r = this.ctx.civ.resident(p);
      this.ctx.civ.require(r, Roles.Action.TOWN_WITHDRAW);
      double amount = !v.equalsIgnoreCase("all") && !v.equalsIgnoreCase("alla") ? amount(v) : Math.floor(t.treasury());
      if (!t.withdraw(amount)) {
         throw Msg.fail("В казне только " + Msg.coins(t.treasury()) + ".");
      }

      r.deposit(amount);
      this.ctx.townSvc.tell(t, "§7" + p.getName() + " забрал из казны " + Msg.coins(amount) + ".");
   }

   private void chammers(Player p, Town t) {
      this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.TOWN_SETTINGS);
      double h = t.get(Town.Resource.HAMMERS);
      if (h < 16.0) {
         throw Msg.fail("Мало накопленных молоточков (нужно от 16).");
      }

      t.add(Town.Resource.HAMMERS, -h);
      Civilization c = this.ctx.civ.civOf(t);
      if (c != null) {
         c.setResearchProgress(c.researchProgress() + h / 16.0);
      }

      Msg.ok(p, Msg.num(h) + " молоточков переведены в " + Msg.num(h / 16.0) + " науки (курс 16:1).");
   }

   private void group(Player p, Town t, String[] a) {
      Resident me = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "":
         case "info": {
            if (a.length > 1) {
               Set<UUID> g = t.group(a[1]);
               if (g == null) {
                  throw Msg.fail("Нет группы " + a[1] + ".");
               }

               Msg.info(p, "Группа " + a[1] + ": " + this.names(g));
            } else {
               this.groupsMenu(p, t);
            }
            break;
         }
         case "new": {
            need(a, 2, "/t group new <название латиницей>");
            this.ctx.civ.require(me, Roles.Action.TOWN_GROUPS);
            String n = a[1].toLowerCase(Locale.ROOT);
            if (!n.matches("[a-z0-9_]{2,16}")) {
               throw Msg.fail("Название группы — латиница, 2–16 символов.");
            }

            if (t.groups().containsKey(n)) {
               throw Msg.fail("Группа уже есть.");
            }

            t.groups().put(n, new LinkedHashSet<>());
            Msg.ok(p, "Группа " + n + " создана.");
            break;
         }
         case "delete": {
            need(a, 2, "/t group delete <название>");
            this.ctx.civ.require(me, Roles.Action.TOWN_GROUPS);
            String n = a[1].toLowerCase(Locale.ROOT);
            if (Town.BUILTIN_GROUPS.contains(n)) {
               throw Msg.fail("Стандартные группы не удаляются.");
            }

            if (t.groups().remove(n) == null) {
               throw Msg.fail("Нет такой группы.");
            }

            Msg.ok(p, "Группа " + n + " удалена.");
            break;
         }
         case "add":
         case "remove": {
            need(a, 3, "/t group " + sub(a) + " <ник> <группа>");
            this.ctx.civ.require(me, Roles.Action.TOWN_GROUPS);
            Resident x = this.known(a[1]);
            String g = a[2].toLowerCase(Locale.ROOT);
            Set<UUID> set = t.group(g);
            if (set == null) {
               throw Msg.fail("Нет группы " + g + ".");
            }

            if (g.equals("residents")) {
               throw Msg.fail("Группа residents — это все жители; меняется вступлением/выселением.");
            }

            if ((g.equals("mayors") || g.equals("assistants")) && !t.isResident(x.id())) {
               throw Msg.fail("Мэром или помощником может быть только житель города.");
            }

            if (g.equals("mayors") && !this.ctx.civ.manages(me, t)) {
               throw Msg.fail("Назначать мэров могут мэр и лидеры цивилизации.");
            }

            if (sub(a).equals("add")) {
               set.add(x.id());
               Msg.ok(p, x.name() + " добавлен в группу " + g + ".");
            } else {
               if (g.equals("mayors") && set.size() <= 1) {
                  throw Msg.fail("В городе должен остаться хотя бы один мэр.");
               }

               set.remove(x.id());
               Msg.ok(p, x.name() + " удалён из группы " + g + ".");
            }
            break;
         }
         default: {
            throw Msg.fail("/t group info|new|delete|add|remove");
         }
      }
   }

   private void groupsMenu(Player p, Town t) {
      List<String> l = new ArrayList<>();

      for (Entry<String, Set<UUID>> e : t.groups().entrySet()) {
         l.add("§e" + e.getKey() + "§7: §f" + this.names(e.getValue()));
      }

      l.add("");
      l.add("§7Стандартные: mayors — мэры, assistants — помощники, residents — все жители.");
      l.add("§7Свои группы: /t group new <имя>, /t group add <ник> <группа>, права участка — /plot perm.");
      Ui.notice(p, "§bГруппы " + t.name(), l, null);
   }

   private void set(Player p, Town t, String[] a) {
      this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.TOWN_SETTINGS);
      need(a, 2, "/t set <taxrate|flattax> <значение>");
      switch (sub(a)) {
         case "taxrate": {
            t.setTaxRate(Double.parseDouble(a[1]) / 100.0);
            Msg.ok(p, "Подоходный налог: " + Msg.num(t.taxRate() * 100.0) + "%");
            break;
         }
         case "flattax": {
            t.setFlatTax(Double.parseDouble(a[1]));
            Msg.ok(p, "Ежедневный налог с жителя: " + Msg.coins(t.flatTax()));
            break;
         }
         case "libraryfee":
         case "bankfee":
         case "blacksmithfee":
         case "grocerfee": {
            int v = (int)Math.round(Double.parseDouble(a[1]));
            if (v < 5 || v > 15) {
               throw Msg.fail("Пошлина — от 5 до 15%.");
            }
            String tag = switch (sub(a)) {
               case "libraryfee" -> "libfee:";
               case "bankfee" -> "bankfee:";
               case "blacksmithfee" -> "bsfee:";
               default -> "grocerfee:";
            };
            t.upgrades().removeIf(u -> u.startsWith(tag));
            t.upgrades().add(tag + v);
            Msg.ok(p, "Пошлина для не-жителей (" + sub(a) + "): " + v + "%.");
            break;
         }
         case "scoutrate": {
            int v = (int)Math.round(Double.parseDouble(a[1]));
            if (v < 10 || v > 60) {
               throw Msg.fail("Интервал разведки — от 10 до 60 секунд.");
            }

            t.upgrades().removeIf(u -> u.startsWith("scoutrate:"));
            t.upgrades().add("scoutrate:" + v);
            Msg.ok(p, "Башни разведчиков докладывают раз в " + v + " с.");
            break;
         }
         default: {
            throw Msg.fail("/t set taxrate <%> | flattax <монет> | libraryfee|bankfee|blacksmithfee|grocerfee <5-15> | scoutrate <10-60>");
         }
      }
   }

   private void taxMenu(Player p, Town t) {
      Ui.form(
         p,
         "§bНалоги " + t.name(),
         List.of("§7Ежедневный налог с каждого жителя уходит в казну города."),
         List.of(new Ui.Field("flat", "Налог с жителя в сутки (монет)", Msg.num(t.flatTax()).replace(" ", ""), 10)),
         "Сохранить",
         (pl, v) -> pl.performCommand("t set flattax " + v.get("flat"))
      );
   }

   private void upgrade(Player p, Town t, String[] a) {
      // /t upgrade <город> [...] — улучшения любого города цивилизации (лидеры и основатель), без /t select
      Town other = a.length > 0 ? this.ctx.civ.town(a[0]) : null;
      if (other != null && other != t) {
         this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), other);
         this.upgrade(p, other, tail(a, 1));
         return;
      }

      switch (sub(a)) {
         case "":
         case "list": {
            // все улучшения города одним меню: мод / окно-сундук / диалоги
            this.ctx.townUpgrades.openMenu(p, t);
            break;
         }
         case "level":
         case "уровень": {
            this.upgradeMenu(p, t);
            break;
         }
         case "purchased": {
            Msg.info(p, "Уровень города: " + t.level() + " «" + this.ctx.townSvc.levels.get(t.level()).title() + "»");
            dev.civnext.paper.civ.UpgradeService.Job job = this.ctx.upgrades.townJob(t);
            if (job != null) {
               Msg.info(p, this.ctx.upgrades.label(job) + ": " + Math.round(job.progress() * 100.0) + "% (" + Msg.num(job.hammersDone) + " / " + Msg.num(job.hammersRequired) + " молоточков)");
            }
            break;
         }
         case "cancel":
         case "отмена": {
            this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
            this.ctx.upgrades.cancelTown(t);
            break;
         }
         case "buy": {
            String what = a.length > 1 ? a[1].toLowerCase() : "";
            Integer lv = a.length > 2 ? MiningService.parseLevel(a[2]) : null;
            String key = this.ctx.townUpgrades.keyOf(what);
            if (key != null && !key.equals("town") && lv == null) {
               // любое улучшение из каталога: /t upgrade buy банк | налогообложение | библиотека | арсенал | …
               this.ctx.townUpgrades.buy(p, t, key);
               return;
            }

            switch (what) {
               case "":
               case "город":
                  this.buyLevel(p, t);
                  return;
               case "карьер":
               case "quarry":
                  this.ctx.mining.buyUpgrade(p, t, true, lv);
                  return;
               case "дробилка":
               case "trommel":
                  this.ctx.mining.buyUpgrade(p, t, false, lv);
                  return;
               case "библиотека":
               case "library":
                  this.ctx.enchants.openLibrary(p, t);
                  return;
               case "банк":
               case "bank":
                  this.ctx.bank.openBank(p, t);
                  return;
               case "улучшенный_амбар":
               case "улучшенный":
               case "granary":
                  this.ctx.production.buyGranaryUpgrade(p, t);
                  return;
               case "бакалея":
               case "grocer":
                  this.ctx.shops.upgradeGrocer(p, t);
                  return;
               case "торговый_корабль":
               case "торговый":
               case "trade_ship":
               case "tradeship":
                  this.ctx.workshops.buyShipUpgrade(p, t);
                  return;
               default:
                  throw Msg.fail("/t upgrade buy [город|банк|налогообложение|библиотека|карьер|дробилка|бакалея|арсенал|амбар|рыбная_ферма|торговый_корабль]");
            }
         }
         default: {
            throw Msg.fail("/t upgrade — меню улучшений | buy <что> | purchased | cancel");
         }
      }
   }

   private void upgradeMenu(Player p, Town t) {
      TownLevels.Level next = this.ctx.townSvc.levels.next(t.level());
      if (next == null) {
         Ui.notice(p, "§dУлучшения города", List.of("§aГород достиг максимального уровня."), null);
      } else {
         Civilization c = this.ctx.civ.civOf(t);
         boolean tech = next.requiredTech() == null || c != null && c.hasTech(next.requiredTech());
         dev.civnext.paper.civ.UpgradeService.Job job = this.ctx.upgrades.townJob(t);
         List<String> lines = new ArrayList<>(List.of(
            "§7Следующий уровень: §f" + next.level() + " «" + next.title() + "»",
            "§7Участков: §f" + next.plots() + "§7, цена участка §f" + Msg.coins(next.plotCost()) + "§7, слотов улучшений §f" + next.tileImprovements(),
            "§7Цена: §6" + Msg.coins(this.levelCost(t, next)) + "§7 из казны города и §c" + Msg.num(next.hammers()) + " молоточков§7 (набираются как стройка)",
            (tech ? "§a✔" : "§c✘") + " §7Исследование: §f" + this.ctx.research.name(next.requiredTech())
         ));
         if (job != null) {
            lines.add("§d⏳ " + this.ctx.upgrades.label(job) + ": " + Math.round(job.progress() * 100.0) + "%");
         }

         Ui.menu(
            p,
            "§dУлучшение города",
            lines,
            job == null
               ? List.of(Ui.Button.of("§aКупить уровень", pl -> this.buyLevel(pl, t)))
               : List.of(Ui.Button.of("§cОтменить улучшение (деньги вернутся)", pl -> {
                  this.ctx.civ.requireUpgrade(this.ctx.civ.resident(pl), t);
                  this.ctx.upgrades.cancelTown(t);
               }))
         );
      }
   }

   /** Цена уровня города: Древо Жизни −20% (цивилизация). */
   private double levelCost(Town t, TownLevels.Level next) {
      return Math.round(next.upgradeCost() * (this.ctx.wonders.civHas(this.ctx.civ.civOf(t), "w_tree_of_life") ? 0.8 : 1.0));
   }

   private void buyLevel(Player p, Town t) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      TownLevels.Level next = this.ctx.townSvc.levels.next(t.level());
      if (next == null) {
         throw Msg.fail("Максимальный уровень.");
      }

      Civilization c = this.ctx.civ.civOf(t);
      if (next.requiredTech() == null || c != null && c.hasTech(next.requiredTech())) {
         // уровень растёт, когда улучшение наберёт молоточки города (как стройка)
         this.ctx.upgrades.startTown(t, next, this.levelCost(t, next));
      } else {
         throw Msg.fail("Нужно исследование «" + this.ctx.research.name(next.requiredTech()) + "».");
      }
   }

   private void outlaw(Player p, Town t, String[] a) {
      switch (sub(a)) {
         case "":
         case "list": {
            Msg.info(p, "Преступники: " + (t.outlaws().isEmpty() ? "нет" : this.names(t.outlaws())));
            break;
         }
         case "add":
         case "remove": {
            need(a, 2, "/t outlaw " + sub(a) + " <ник>");
            this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.TOWN_OUTLAW);
            Resident x = this.known(a[1]);
            if (sub(a).equals("add")) {
               t.outlaws().add(x.id());
               Msg.ok(p, x.name() + " объявлен преступником города.");
            } else {
               t.outlaws().remove(x.id());
               Msg.ok(p, x.name() + " больше не преступник.");
            }
            break;
         }
         case "addall":
         case "removeall":
         case "addallciv":
         case "removeallciv": {
            need(a, 2, "/t outlaw " + sub(a) + (sub(a).endsWith("civ") ? " <цивилизация>" : " <город>"));
            this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.TOWN_OUTLAW);
            List<Town> from = new ArrayList<>();
            if (sub(a).endsWith("civ")) {
               Civilization c = this.ctx.civ.civ(a[1]);
               if (c == null) {
                  throw Msg.fail("Нет цивилизации " + a[1] + ".");
               }

               from.addAll(this.ctx.civ.townsOf(c));
            } else {
               from.add(this.townArg(a[1]));
            }

            boolean add = sub(a).startsWith("add");
            int n = 0;

            for (Town o : from) {
               for (UUID id : o.residents()) {
                  if (!t.isResident(id) && (add ? t.outlaws().add(id) : t.outlaws().remove(id))) {
                     n++;
                  }
               }
            }

            Msg.ok(p, (add ? "Объявлено преступниками: " : "Снято с учёта: ") + n + ".");
            break;
         }
         default: {
            throw Msg.fail("/t outlaw list|add|remove <ник>");
         }
      }
   }

   public TownCommand.Survey surveyAt(World w, int ccx, int ccz, int level) {
      CultureLevels.Level lv = this.ctx.cultureLevels.byNumber(level);
      int r = lv == null ? 0 : lv.radiusChunks();
      BiomeYieldTable.Yield sum = BiomeYieldTable.Yield.ZERO;
      Map<String, Integer> counts = new TreeMap<>();
      int chunks = 0;
      int foreign = 0;

      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            int cx = ccx + dx;
            int cz = ccz + dz;
            if (ChunkGrid.inCultureRadius(ccx, ccz, cx, cz, r)) {
               chunks++;
               if (this.ctx.civ.townAtChunk(w.getName(), cx, cz) != null) {
                  foreign++;
               }

               String b = this.ctx.biomeCache.biomeAt(w, cx, cz);
               if (b != null) {
                  counts.merge(b, 1, Integer::sum);
                  BiomeYieldTable.Yield y = this.ctx.biomes.get(b);
                  if (y != null) {
                     sum = sum.plus(y);
                  }
               }
            }
         }
      }

      return new TownCommand.Survey(level, r, chunks, foreign, sum, counts);
   }

   private void survey(Player p, String[] a) {
      int max = this.ctx.cultureLevels.maxLevel();
      int level = 1;
      if (a.length > 1) {
         try {
            level = Integer.parseInt(a[1]);
         } catch (NumberFormatException e) {
            throw Msg.fail("/t survey [уровень культуры 1–" + max + "]");
         }
      }

      this.surveyWindow(p, Math.max(1, Math.min(max, level)));
   }

   private void surveyWindow(Player p, int level) {
      int max = this.ctx.cultureLevels.maxLevel();
      World w = p.getWorld();
      int ccx = p.getLocation().getBlockX() >> 4;
      int ccz = p.getLocation().getBlockZ() >> 4;
      TownCommand.Survey s = this.surveyAt(w, ccx, ccz, level);
      BiomeYieldTable.Yield y = s.sum();
      Happiness.Params params = this.ctx.effects.params();
      List<Effect> hall = this.ctx.effects.catalog().of("town_hall");
      double hallCulture = 0.0;
      double hallHappy = 0.0;

      for (Effect e : hall) {
         if (!e.deferred() && e.stat() != null) {
            if (e.stat() == Stat.CULTURE) {
               hallCulture += e.add();
            }

            if (e.stat() == Stat.HAPPINESS) {
               hallHappy += e.add();
            }
         }
      }

      Happiness.Result h = Happiness.compute(params, y.happiness(), hallHappy, 0.0, 1, 1, 1.0, 0.0);
      Happiness.State st = h.state();
      double rate = st.rate();
      double sciBase = this.ctx.plugin.getConfig().getDouble("research.base-beakers-per-town-hour", 25.0);
      Screen sc = new Screen("§bОбследование местности · уровень " + level).columns(3).width(420);
      List<String> head = new ArrayList<>();
      head.add("§7Центр: чанк §f" + ccx + " " + ccz + "§7 (блоки " + ccx * 16 + " " + ccz * 16 + ")");
      head.add(
         "§7Культура уровня §f"
            + level
            + "§7: радиус §f"
            + s.radius()
            + "§7 чанков, в границе §f"
            + s.chunks()
            + "§7 чанков"
            + (s.foreign() > 0 ? " §c(" + s.foreign() + " уже заняты другими городами)" : "")
      );
      head.add("");
      head.add(
         "§7Земля даёт в час: §cмолоточки "
            + Msg.num(y.hammers())
            + " §7· §bнаука "
            + Msg.num(y.beakers())
            + " §7· §aрост "
            + Msg.num(y.growth())
            + " §7· §6монеты "
            + Msg.num(y.coins())
            + " §7· §eсчастье +"
            + Msg.num(y.happiness())
            + " очков"
      );
      head.add(
         "§7Новый город здесь (Ратуша, 1 житель): счастье " + st.color() + Math.round(h.percent() * 100.0) + "% «" + st.name() + "»§7 → доходы ×§f" + rate
      );
      head.add(
         "§7Итого в час: §cмолоточки "
            + Msg.num(y.hammers() * rate)
            + " §7· §bнаука "
            + Msg.num(y.beakers() * rate)
            + " §8(+"
            + Msg.num(sciBase)
            + " базовой науки цивилизации)§7 · §dкультура "
            + Msg.num((hallCulture + this.ctx.baseCulturePerHour) * rate)
            + " §7· §6монеты "
            + Msg.num((y.coins() + this.ctx.baseCoinsPerHour) * rate)
      );
      head.add("§8Строй цивилизации и здания изменят эти числа; «Откуда баффы» покажет точный расклад готового города.");
      sc.card(Material.FILLED_MAP, "§bЕсли поставить Ратушу здесь", head);
      List<String> bl = new ArrayList<>();
      s.biomes()
         .entrySet()
         .stream()
         .sorted((p1, p2) -> p2.getValue() - p1.getValue())
         .limit(10L)
         .forEach(
            e -> {
               BiomeYieldTable.Yield by = this.ctx.biomes.get(e.getKey());
               bl.add(
                  "§f"
                     + e.getKey()
                     + " §7×"
                     + e.getValue()
                     + (
                        by == null
                           ? " §8(не описан в culture.yml)"
                           : " §8— на чанк: §c"
                              + Msg.num(by.hammers())
                              + " §b"
                              + Msg.num(by.beakers())
                              + " §a"
                              + Msg.num(by.growth())
                              + " §e"
                              + Msg.num(by.happiness())
                              + " §6"
                              + Msg.num(by.coins())
                     )
               );
            }
         );
      if (s.biomes().size() > 10) {
         bl.add("§8…и ещё " + (s.biomes().size() - 10) + " биомов");
      }

      sc.card(Material.GRASS_BLOCK, "§aБиомы в границе культуры", bl);
      List<String> cmp = new ArrayList<>();

      for (int lv = 1; lv <= Math.min(max, Math.max(level + 2, 5)); lv++) {
         TownCommand.Survey o = lv == level ? s : this.surveyAt(w, ccx, ccz, lv);
         BiomeYieldTable.Yield oy = o.sum();
         cmp.add(
            (lv == level ? "§e▶ " : "§7   ")
               + "Ур. "
               + lv
               + " §8(r"
               + o.radius()
               + ", "
               + o.chunks()
               + " ч.)§7: §c"
               + Msg.num(oy.hammers())
               + " §b"
               + Msg.num(oy.beakers())
               + " §a"
               + Msg.num(oy.growth())
               + " §6"
               + Msg.num(oy.coins())
               + " §e+"
               + Msg.num(oy.happiness())
         );
      }

      cmp.add("§8Порядок: §cмолоточки §bнаука §aрост §6монеты §eсчастье§8 — в час от земли.");
      sc.card(Material.BEACON, "§dСравнение уровней культуры", cmp);
      if (level > 1) {
         sc.button(Material.ARROW, "§7◀ Уровень " + (level - 1), x -> this.surveyWindow(x, level - 1));
      }

      sc.button(Material.COMPASS, "§fОбновить здесь", x -> this.surveyWindow(x, level));
      if (level < max) {
         sc.button(Material.ARROW, "§7Уровень " + (level + 1) + " ▶", x -> this.surveyWindow(x, level + 1));
      }

      this.ctx.wiki.help(sc, "article/biomes");
      sc.show(p);
   }

   private String names(Set<UUID> ids) {
      return ids != null && !ids.isEmpty() ? String.join(", ", ids.stream().map(this.ctx.civ::name).toList()) : "§8нет";
   }

   private void help(Player p) {
      p.sendMessage(
         new String[]{
            "§b=== Команды города (/t или /town) ===",
            "§e/t§r — окно города; §e/t info [upkeep]§r; §e/t show <город>§r; §e/t list§r; §e/t top5§r",
            "§e/t add <ник>§r, §e/t evict <ник>§r, §e/t leave§r, §e/t members§r",
            "§e/t claim§r / §e/t unclaim§r — приват чанка, где стоите",
            "§e/t deposit <сумма>§r, §e/t withdraw <сумма|all>§r — казна",
            "§e/t group info|new|add|remove|delete§r — группы; §e/t leavegroup <город> <группа>",
            "§e/t set taxrate|flattax <значение>§r; §e/t upgrade list|buy|purchased",
            "§e/t outlaw list|add|remove <ник>§r; §e/t survey§r; §e/t location§r; §e/t chammers§r; §e/t happycalc",
            "§e/t disbandtown§r — распустить город (мэр)"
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
            "add",
            "evict",
            "leave",
            "claim",
            "unclaim",
            "deposit",
            "withdraw",
            "group",
            "leavegroup",
            "set",
            "upgrade",
            "outlaw",
            "location",
            "survey",
            "happycalc",
            "chammers",
            "disbandtown",
            "help"
         );
      }

      return switch (sub(a)) {
         case "add", "evict" -> a.length == 2 ? this.onlineNames() : List.of();
         case "show" -> this.ctx.civ.towns().stream().map(Town::name).toList();
         case "group" -> a.length == 2
            ? List.of("info", "new", "delete", "add", "remove")
            : (a.length == 3 ? this.onlineNames() : List.of("mayors", "assistants"));
         case "set" -> a.length == 2 ? List.of("taxrate", "flattax") : List.of();
         case "upgrade" -> {
            List<String> out = new ArrayList<>(List.of("list", "purchased", "buy"));
            Resident me = s instanceof Player pl ? this.ctx.civ.resident(pl) : null;
            for (Town x : this.ctx.civ.towns()) {
               if (this.ctx.civ.canUpgrade(me, x)) {
                  out.add(x.name());
               }
            }

            yield out;
         }
         case "outlaw" -> a.length == 2 ? List.of("list", "add", "remove") : this.onlineNames();
         case "info" -> List.of(
            "upkeep",
            "structures",
            "culture",
            "area",
            "hammers",
            "beakers",
            "growth",
            "happiness",
            "rates",
            "cottage",
            "mine",
            "temple",
            "disabled",
            "control",
            "help"
         );
         default -> List.of();
      };
   }

   public record Survey(int level, int radius, int chunks, int foreign, BiomeYieldTable.Yield sum, Map<String, Integer> biomes) {
   }
}
