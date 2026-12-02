package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class CivScreens {
   private final CivContext ctx;

   public CivScreens(CivContext ctx) {
      this.ctx = ctx;
   }

   public void open(Player p) {
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (c == null) {
         new Screen("§dЦивилизация")
            .text(
               "§7Вы не состоите в провинции или цивилизации.",
               "",
               "§fПуть по VimeWorld: §6лагерь → жетоны лидерства → Корона → Флаг основания провинции§f.",
               "§fФлаг: ПКМ по ровной земле, нужно §6"
                  + Msg.coins(this.ctx.plugin.getConfig().getDouble("founding.province-coins-on-hand", 25000.0))
                  + "§f на руках.",
               "§fСписок цивилизаций — §e/civ list§f."
            )
            .show(p);
      } else {
         this.overview(p, c);
      }
   }

   private boolean can(Player p, Roles.Action a) {
      return Roles.can(this.ctx.civ.roles(this.ctx.civ.resident(p)), a);
   }

   private Civilization myCiv(Player p) {
      return this.ctx.civ.civOf(this.ctx.civ.resident(p));
   }

   private void later(Runnable r) {
      Bukkit.getScheduler().runTask(this.ctx.plugin, r);
   }

   private double sum(Civilization c, Stat s) {
      double v = 0.0;

      for (Town t : this.ctx.civ.townsOf(c)) {
         v += this.ctx.effects.snapshot(t).perHour().getOrDefault(s, 0.0);
      }

      return v;
   }

   public void overview(Player p, Civilization c) {
      Resident me = this.ctx.civ.resident(p);
      List<Town> towns = this.ctx.civ.townsOf(c);
      Government gv = this.ctx.gov.of(c);
      Screen s = new Screen("§d§l" + c.name() + " §7(" + c.title().toLowerCase() + ")").columns(2).width(340);
      List<String> head = new ArrayList<>();
      head.add("§7Лидер §f" + this.ctx.civ.name(c.leader()) + "§7 · основатель §f" + this.ctx.civ.name(c.founder()));
      head.add(
         "§7Городов §f"
            + towns.size()
            + "§7 · участков §f"
            + this.ctx.townSvc.claimCount(c)
            + "§7 · строй §e"
            + gv.name()
            + (c.pendingGovernment() != null ? " §c(до «" + Government.byId(c.pendingGovernment()).name() + "»: " + this.ctx.gov.remaining(c) + ")" : "")
      );
      head.add("§7Ваши роли: §f" + this.ctx.civ.rolesText(me));
      if (!c.motd().isEmpty()) {
         head.add("§eНовость дня: §f" + c.motd());
      }

      s.text(head);
      s.header("Итого по цивилизации (в час)");
      this.sumCard(s, c, Stat.HAMMERS, Material.IRON_PICKAXE, "§c", "Молоточки");
      s.card(
         Material.EXPERIENCE_BOTTLE,
         "§b§lНаука  §b" + Msg.num(this.ctx.research.beakersPerHour(c)),
         "§8основа города + местность + здания; налог в науку " + Msg.num(c.taxRate() * c.sciencePercent() * 100.0) + "% дохода"
      );
      this.sumCard(s, c, Stat.COINS, Material.GOLD_INGOT, "§6", "Монеты");
      this.sumCard(s, c, Stat.CULTURE, Material.LECTERN, "§d", "Культура");
      double happy = 0.0;
      List<String> hl = new ArrayList<>();

      for (Town t : towns) {
         EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
         happy += sn.happy().percent();
         hl.add(sn.state().color() + t.name() + "§7: " + Math.round(sn.happy().percent() * 100.0) + "% «" + sn.state().name() + "»");
      }

      s.card(Material.LIME_DYE, "§a§lСчастье  среднее " + Math.round(towns.isEmpty() ? 0.0 : happy / towns.size() * 100.0) + "%", hl);
      TechTree.Tech cur = this.ctx.research.tree().get(c.researching());
      s.header("Исследование");
      if (cur == null) {
         s.card(Material.ENCHANTING_TABLE, "§bСейчас ничего не исследуется", "§7Изучено технологий: §f" + c.techs().size());
      } else {
         double need = this.ctx.research.beakerCost(cur, c);
         List<String> rs = new ArrayList<>();
         rs.add(UiKit.bar(need <= 0.0 ? 1.0 : c.researchProgress() / need, 14, "§b"));
         rs.add("§7" + Msg.num(c.researchProgress()) + " / " + Msg.num(need) + " науки · осталось ~" + this.ctx.research.eta(c));
         if (!c.researchQueue().isEmpty()) {
            rs.add("§7Далее: §f" + String.join(" → ", c.researchQueue().stream().map(this.ctx.research::name).toList()));
         }

         s.card(Material.ENCHANTING_TABLE, "§bИсследуется: " + cur.name(), rs);
      }

      List<String> tr = new ArrayList<>();
      tr.add(
         "§7В казне §6"
            + Msg.coins(c.treasury())
            + "§7 · налог с городов §f"
            + Msg.num(c.taxRate() * 100.0)
            + "%§7 · в науку §f"
            + Msg.num(c.sciencePercent() * 100.0)
            + "%"
      );
      tr.add("§7Цена науки: §f" + Msg.num(Math.max(1.0, this.ctx.gov.coinsPerBeaker(c) + this.ctx.effects.civAdd(c, Stat.SCIENCE_COIN_COST))) + " монет");
      s.card(Material.GOLD_BLOCK, "§6Казна цивилизации", tr);
      List<String> era = new ArrayList<>();
      era.add(
         "§7Эра §f"
            + this.ctx.research.tree().eraName(this.ctx.research.era(c))
            + "§7 (лидер мира: "
            + this.ctx.research.tree().eraName(this.ctx.research.leaderEra())
            + ")"
      );
      era.add("§7Изучено §f" + c.techs().size() + "§7 из " + this.ctx.research.tree().all().size());
      double tc = this.ctx.effects.civFactor(c, Stat.TECH_COST);
      double tcc = this.ctx.effects.civFactor(c, Stat.TECH_COIN_COST);
      if (tc < 0.999) {
         era.add("§aСтоимость технологий −" + Math.round((1.0 - tc) * 100.0) + "% (чудеса)");
      }

      if (tcc < 0.999) {
         era.add("§aСтоимость изучения (монеты) −" + Math.round((1.0 - tcc) * 100.0) + "% (лаборатории)");
      }

      s.card(Material.CLOCK, "§eЭра и технологии", era);
      if (c.province()) {
         List<String> ck = new ArrayList<>();
         ck.add("§7Провинция не строит чудеса и не изучает Средневековье. Чтобы стать цивилизацией:");
         ck.addAll(this.ctx.townSvc.civilizationChecklist(c));
         s.card(Material.OAK_SAPLING, "§6Станьте цивилизацией", ck);
      }

      s.button(
         Material.BOOK,
         "§b\ud83d\udcd6 Технологии",
         this.can(p, Roles.Action.CIV_RESEARCH) ? "§7Выбрать исследование." : "§8Начинают лидер и советники.",
         x -> this.techs(x, c, 0)
      );
      s.button(Material.COMPASS, "§b\ud83c\udfd9 Города (" + towns.size() + ")", "§7Показатели каждого города, выбор для просмотра.", x -> this.towns(x));
      s.button(
         Material.GOLDEN_HELMET, "§e\ud83c\udfdb Государственный строй", "§7Сейчас: " + gv.name() + ". Смена — через анархию.", x -> this.government(x, c)
      );
      s.button(Material.EMERALD, "§a\ud83d\udcb0 Финансы", "§7Налоги, наука, взносы в казну.", x -> this.finance(x, c));
      s.button(Material.PLAYER_HEAD, "§f\ud83d\udc65 Люди", "§7Лидеры, советники, жители.", x -> this.people(x, c, 0));
      s.button(Material.END_CRYSTAL, "§d✨ Чудеса света", "§7Построено и доступно; баффы цивилизации.", x -> this.wonders(x, c, 0));
      Town cap = this.ctx.civ.town(c.capital());
      if (cap != null) {
         s.button(Material.BEACON, "§bСтолица: " + cap.name(), "§7Окно города.", x -> this.openTown(x, cap));
      }

      if (this.can(p, Roles.Action.CIV_SETTINGS)) {
         s.button(Material.PAINTING, "§7Оформление и новости", "§7Цвет, тег, новость дня.", x -> this.settings(x, c));
      }

      s.button(Material.FILLED_MAP, "§7Все цивилизации", "§7Сравнить свою с другими.", x -> x.performCommand("civ list"));
      s.show(p);
   }

   private void sumCard(Screen s, Civilization c, Stat st, Material m, String color, String title) {
      List<String> lines = new ArrayList<>();

      for (Town t : this.ctx.civ.townsOf(c)) {
         lines.add("§7" + t.name() + ": " + color + UiKit.signed(this.ctx.effects.snapshot(t).perHour().getOrDefault(st, 0.0)));
      }

      s.card(m, color + "§l" + title + "  " + color + UiKit.signed(this.sum(c, st)), lines);
   }

   private void openTown(Player p, Town t) {
      Resident me = this.ctx.civ.resident(p);
      if (this.ctx.civ.canSelect(me, t)) {
         me.setSelectedTown(t.name().toLowerCase());
      }

      this.ctx.screens.town().overview(p, t);
   }

   public void towns(Player p) {
      Civilization c = this.myCiv(p);
      if (c == null) {
         this.open(p);
      } else {
         Resident me = this.ctx.civ.resident(p);
         Town sel = this.ctx.civ.selectedTown(me);
         Screen s = new Screen("§bГорода · " + c.name()).columns(1).width(340);
         s.text(
            "§7Нажмите на город — откроется его окно"
               + (this.can(p, Roles.Action.CIV_RESEARCH) ? " (вы можете выбрать любой для просмотра)" : "")
               + ". Так же работает /t select <город>."
         );

         for (Town t : this.ctx.civ.townsOf(c)) {
            EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
            String tip = "§7"
               + (t.name().equalsIgnoreCase(c.capital()) ? "Столица" : "Город")
               + ", уровень §f"
               + t.level()
               + "\n§7Культура: уровень §f"
               + t.cultureLevel(this.ctx.cultureLevels).level()
               + "§7, жителей §f"
               + t.residents().size()
               + "\n§7Счастье: "
               + sn.state().color()
               + Math.round(sn.happy().percent() * 100.0)
               + "% «"
               + sn.state().name()
               + "»\n§7В час: §c"
               + Msg.num(sn.perHour().get(Stat.HAMMERS))
               + " §bнаука "
               + Msg.num(sn.perHour().get(Stat.BEAKERS))
               + " §6монеты "
               + Msg.num(sn.perHour().get(Stat.COINS))
               + "\n§7Казна: §6"
               + Msg.coins(t.treasury());
            s.button(
               t.name().equalsIgnoreCase(c.capital()) ? Material.NETHER_STAR : Material.BEACON,
               (t == sel ? "§a★ " : "§b") + t.name() + " §7— " + Math.round(sn.happy().percent() * 100.0) + "% · " + t.residents().size() + " жит.",
               tip,
               x -> this.openTown(x, t)
            );
         }

         s.back("К цивилизации", x -> this.overview(x, c)).show(p);
      }
   }

   public void techs(Player p, Civilization c, int filter) {
      if (!this.ctx.researchActions.guiAllowed(p)) {
         this.ctx.researchActions.blockedWindow(p, c);
         return;
      }

      if (PackHud.hasPack(p)) {
         this.ctx.techGui.open(p, c);
         return;
      }

      boolean canStart = this.can(p, Roles.Action.CIV_RESEARCH);
      TechTree tr = this.ctx.research.tree();
      List<TechTree.Tech> list = new ArrayList<>();

      for (TechTree.Tech t : tr.all()) {
         boolean learned = c.hasTech(t.id());
         boolean avail = tr.available(t, c.techs());
         if ((filter != 0 || avail) && (filter != 1 || learned)) {
            list.add(t);
         }
      }

      list.sort(
         Comparator.<TechTree.Tech, Boolean>comparing(tx -> !tx.id().equals(c.researching()))
            .thenComparingInt(TechTree.Tech::era)
            .thenComparing(TechTree.Tech::name)
      );
      String[] names = new String[]{"доступные", "изученные", "все"};
      Screen s = new Screen("§bТехнологии · " + c.name()).columns(2).width(340);
      s.text(
         "§7Изучено §f"
            + c.techs().size()
            + "§7 из "
            + tr.all().size()
            + " · в казне §6"
            + Msg.coins(c.treasury())
            + "§7 · показаны: §f"
            + names[filter]
            + (canStart ? "" : "\n§8Начинают лидер и советники.")
      );
      int pages = UiKit.pages(list.size(), 12);
      int pg = 0;

      for (TechTree.Tech t : UiKit.slice(list, pg, 12)) {
         boolean learned = c.hasTech(t.id());
         boolean current = t.id().equals(c.researching());
         String why = learned ? null : this.ctx.research.blocker(t, c);
         Material m = learned
            ? Material.ENCHANTED_BOOK
            : (current ? Material.EXPERIENCE_BOTTLE : (why != null ? Material.GRAY_DYE : (t.wonder() ? Material.NETHER_STAR : Material.BOOK)));
         StringBuilder tip = new StringBuilder("§7" + tr.eraName(t.era()) + (t.wonder() ? " §6· открывает чудо света" : ""));
         if (learned) {
            tip.append("\n§aИзучено");
         } else {
            tip.append("\n§7Цена: §6")
               .append(Msg.coins(this.ctx.research.coinCost(t, c)))
               .append("§7 и §b")
               .append(Msg.num(this.ctx.research.beakerCost(t, c)))
               .append(" науки");
            if (current) {
               tip.append("\n")
                  .append(UiKit.bar(c.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(t, c)), 10, "§b"))
                  .append("\n§7Осталось ~")
                  .append(this.ctx.research.eta(c));
            } else if (why != null) {
               tip.append("\n§c").append(why);
            } else if (canStart) {
               tip.append("\n§eКлик — начать");
            }
         }

         if (!t.requires().isEmpty()) {
            tip.append("\n§8Нужно: ").append(String.join(", ", t.requires().stream().map(this.ctx.research::name).toList()));
         }

         String label = (learned ? "§a✔ " : (current ? "§b⏳ " : (why != null ? "§8" : "§f"))) + t.name();
         s.button(
            m,
            label,
            tip.toString(),
            !learned && !current && why == null && canStart
               ? x -> new Screen("§bИсследовать «" + t.name() + "»?")
                  .text(
                     "§7Цена: §6" + Msg.coins(this.ctx.research.coinCost(t, c)) + "§7 из казны, §b" + Msg.num(this.ctx.research.beakerCost(t, c)) + " науки",
                     c.researching() != null ? "§eТекущее исследование будет брошено, деньги за него не вернутся." : ""
                  )
                  .button(Material.LIME_DYE, "§aНачать", pl -> {
                     this.ctx.research.start(c, t);
                     this.later(() -> this.techs(pl, c, 0));
                  })
                  .back("К технологиям", pl -> this.techs(pl, c, filter))
                  .show(x)
               : null
         );
      }

      if (pages > 1) {
         s.text("§8Показаны первые 12 из " + list.size() + ": используйте фильтр.");
      }

      s.button(Material.HOPPER, "§eПоказать: " + names[(filter + 1) % 3], "§7Переключить: доступные / изученные / все", x -> this.techs(x, c, (filter + 1) % 3));
      this.ctx.wiki.help(s, c.researching() != null ? "tech/" + c.researching() : "sec:tech:0");
      s.back("К цивилизации", x -> this.overview(x, c)).show(p);
   }

   public void government(Player p, Civilization c) {
      Government cur = this.ctx.gov.of(c);
      boolean canChange = this.can(p, Roles.Action.CIV_SETTINGS);
      Screen s = new Screen("§eГосударственный строй · " + c.name()).columns(2).width(360);
      s.card(Material.GOLDEN_HELMET, "§e§lСейчас: " + cur.name(), this.govLines(cur));
      if (c.pendingGovernment() != null) {
         s.text("§cИдёт анархия. До строя «" + Government.byId(c.pendingGovernment()).name() + "»: §f" + this.ctx.gov.remaining(c));
      }

      s.text(
         "§7Смена строя проходит через §cанархию§7: она длится по часу на каждого игрока цивилизации (не дольше 24 ч; Нотр-Дам отменяет её).",
         canChange ? "" : "§8Менять строй может лидер."
      );
      s.header("Доступные строи");

      for (Government g : Government.ALL) {
         if (!g.anarchy()) {
            boolean ok = g.requireTech() == null || c.hasTech(g.requireTech());
            String tip = String.join("\n", this.govLines(g)) + (ok ? "" : "\n§cНужно исследование «" + this.ctx.research.name(g.requireTech()) + "»");
            boolean now = g.id().equals(cur.id());
            s.button(
               ok ? Material.GOLDEN_HELMET : Material.GRAY_DYE,
               (now ? "§a✔ " : (ok ? "§f" : "§8")) + g.name(),
               tip,
               ok && !now && canChange && c.pendingGovernment() == null
                  ? x -> new Screen("§eСменить строй на «" + g.name() + "»?")
                     .card(Material.GOLDEN_HELMET, "§e" + g.name(), this.govLines(g))
                     .text("§cНачнётся анархия: города не собирают прибыль, налоги ×5, науки и молоточков вдвое меньше.")
                     .button(Material.LIME_DYE, "§aСменить", pl -> {
                        this.ctx.gov.change(pl, c, g);
                        this.later(() -> this.government(pl, c));
                     })
                     .back("К строям", pl -> this.government(pl, c))
                     .show(x)
                  : null
            );
         }
      }

      this.ctx.wiki.help(s, "gov/" + cur.id());
      s.back("К цивилизации", x -> this.overview(x, c)).show(p);
   }

   private List<String> govLines(Government g) {
      List<String> l = new ArrayList<>();
      l.add("§7Торговля §f" + pct(g.trade()) + "§7 · стратегические здания §f" + pct(g.strategic()) + "§7 · коттеджи §f" + pct(g.cottage()));
      l.add("§7Содержание §f" + pct(g.upkeep()) + "§7 · растительность §f" + pct(g.growth()) + "§7 · макс. налог §f" + pct(g.maxTax()));
      l.add(
         "§7Культура §f" + pct(g.culture()) + "§7 · молоточки §f" + pct(g.hammers()) + "§7 · наука §f" + pct(g.beakers()) + "§7 · корабль §f" + pct(g.ship())
      );
      l.add("§a+ " + g.pros());
      l.add("§c− " + g.cons());
      return l;
   }

   private static String pct(double v) {
      return Math.round(v * 100.0) + "%";
   }

   public void people(Player p, Civilization c, int page) {
      boolean manage = this.can(p, Roles.Action.CIV_GROUPS);
      Map<UUID, Town> all = new LinkedHashMap<>();

      for (Town t : this.ctx.civ.townsOf(c)) {
         for (UUID id : t.residents()) {
            all.put(id, t);
         }
      }

      List<UUID> ids = new ArrayList<>(all.keySet());
      ids.sort(Comparator.<UUID, Boolean>comparing(idx -> !c.isLeader(idx)).thenComparing(idx -> !c.advisers().contains(idx)).thenComparing(this.ctx.civ::name));
      Screen s = new Screen("§fЛюди · " + c.name()).columns(2);
      s.text("§7Всего: §f" + ids.size() + (manage ? "§7. Нажмите на человека — действия." : ""));
      int pages = UiKit.pages(ids.size(), 10);
      int pg = Math.min(page, pages - 1);

      for (UUID id : UiKit.slice(ids, pg, 10)) {
         String n = this.ctx.civ.name(id);
         Resident x = this.ctx.civ.resident(id);
         String role = id.equals(c.leader()) ? "§6★ " : (c.isLeader(id) ? "§6" : (c.advisers().contains(id) ? "§e☆ " : "§f"));
         String tip = (id.equals(c.leader()) ? "§6Главный лидер" : (c.isLeader(id) ? "§6Лидер" : (c.advisers().contains(id) ? "§eСоветник" : "§7Участник")))
            + "\n§7Город: §b"
            + all.get(id).name()
            + "\n"
            + (x == null ? "" : "§7Роли: " + this.ctx.civ.rolesText(x) + "\n")
            + (Bukkit.getPlayer(id) != null ? "§aсейчас в сети" : "§8не в сети");
         s.button(Material.PLAYER_HEAD, role + n, tip, manage && !id.equals(c.leader()) ? y -> this.person(y, c, id, n) : null);
      }

      UiKit.pager(s, pg, pages, np -> this.people(p, c, np));
      s.back("К цивилизации", xx -> this.overview(xx, c)).show(p);
   }

   private void person(Player p, Civilization c, UUID id, String name) {
      Screen s = new Screen("§f" + name).columns(2);
      s.button(Material.GOLDEN_HELMET, "§eСделать советником", "§7Советник изучает технологии.", x -> this.run(x, c, "civ group add " + name + " advisers"));
      s.button(Material.IRON_HELMET, "§7Снять советника", null, x -> this.run(x, c, "civ group remove " + name + " advisers"));
      s.button(
         Material.GOLDEN_CHESTPLATE, "§6Сделать лидером", "§7Лидер управляет казной и настройками.", x -> this.run(x, c, "civ group add " + name + " leaders")
      );
      s.button(Material.IRON_CHESTPLATE, "§7Снять лидера", null, x -> this.run(x, c, "civ group remove " + name + " leaders"));
      if (p.getUniqueId().equals(c.leader())) {
         s.button(Material.NETHER_STAR, "§dПередать главное лидерство", "§7Вы останетесь лидером.", x -> x.performCommand("civ changeowner " + name));
      }

      s.back("К людям", x -> this.people(x, c, 0)).show(p);
   }

   private void run(Player p, Civilization c, String command) {
      p.performCommand(command);
      this.later(() -> this.people(p, c, 0));
   }

   public void finance(Player p, Civilization c) {
      Resident me = this.ctx.civ.resident(p);
      boolean settings = this.can(p, Roles.Action.CIV_SETTINGS);
      Government gv = this.ctx.gov.of(c);
      Screen s = new Screen("§6Финансы · " + c.name()).columns(2).width(340);
      s.card(Material.GOLD_BLOCK, "§6В казне " + Msg.coins(c.treasury()), "§7Ваши деньги: §6" + Msg.coins(me.coins()));
      if (settings) {
         s.text("§7Максимальный налог при строе «" + gv.name() + "»: §f" + Math.round(gv.maxTax() * 100.0) + "%");
         s.slider(
            "tax",
            "Налог с дохода городов, %",
            0.0,
            Math.max(1L, Math.round(gv.maxTax() * 100.0)),
            1.0,
            Math.min(Math.round(c.taxRate() * 100.0), Math.round(gv.maxTax() * 100.0))
         );
         s.slider("sci", "Из налога в науку, %", 0.0, 100.0, 5.0, Math.round(c.sciencePercent() * 100.0));
         s.submit(Material.LIME_DYE, "§aСохранить налоги", "§7Налог — доля часового дохода города в казну;\n§7из неё указанная доля идёт в науку.", (x, a) -> {
            x.performCommand("civ set taxes " + (long)a.num("tax"));
            x.performCommand("civ set science " + (long)a.num("sci"));
            this.later(() -> this.finance(x, c));
         });
      } else {
         s.text("§7Налог §f" + Msg.num(c.taxRate() * 100.0) + "%§7 · в науку §f" + Msg.num(c.sciencePercent() * 100.0) + "%§8 (менять может лидер)");
      }

      s.button(
         Material.GOLD_NUGGET,
         "§aПоложить в казну",
         "§7Из ваших денег.",
         x -> new Screen("§6Взнос в казну")
            .text("§7У вас: §6" + Msg.coins(this.ctx.civ.resident(x).coins()))
            .slider(
               "v",
               "Сумма",
               0.0,
               Math.max(100.0, Math.min(1000000.0, this.ctx.civ.resident(x).coins())),
               100.0,
               Math.min(1000.0, this.ctx.civ.resident(x).coins())
            )
            .submit(Material.GOLD_INGOT, "§aПоложить", (pl, a) -> {
               pl.performCommand("civ deposit " + (long)a.num("v"));
               this.later(() -> this.finance(pl, c));
            })
            .back("К финансам", y -> this.finance(y, c))
            .show(x)
      );
      if (this.can(p, Roles.Action.CIV_WITHDRAW)) {
         s.button(
            Material.HOPPER,
            "§cЗабрать из казны",
            "§7Только лидер.",
            x -> new Screen("§6Изъять из казны")
               .slider("v", "Сумма", 0.0, Math.max(100.0, c.treasury()), 100.0, 0.0)
               .submit(Material.HOPPER, "§cЗабрать", (pl, a) -> {
                  pl.performCommand("civ withdraw " + (long)a.num("v"));
                  this.later(() -> this.finance(pl, c));
               })
               .back("К финансам", y -> this.finance(y, c))
               .show(x)
         );
      }

      s.back("К цивилизации", x -> this.overview(x, c)).show(p);
   }

   private void settings(Player p, Civilization c) {
      new Screen("§dОформление · " + c.name())
         .columns(1)
         .field("color", "Цвет на карте (6 hex-цифр)", c.color(), 6)
         .field("tag", "Тег (до 5 латинских букв)", c.tag(), 5)
         .field("motd", "Новость дня", c.motd(), 100)
         .submit(Material.LIME_DYE, "§aСохранить", (x, a) -> {
            if (!a.text("color").isEmpty()) {
               x.performCommand("civ set color " + a.text("color"));
            }

            if (!a.text("tag").isEmpty()) {
               x.performCommand("civ set tag " + a.text("tag"));
            }

            if (!a.text("motd").isEmpty()) {
               x.performCommand("civ motd " + a.text("motd"));
            }

            this.later(() -> this.overview(x, c));
         })
         .back("К цивилизации", x -> this.overview(x, c))
         .show(p);
   }

   public void wonders(Player p, Civilization c, int page) {
      Map<String, StructureInstance> built = new LinkedHashMap<>();

      for (StructureInstance si : this.ctx.structures.values()) {
         Town t = this.ctx.civ.town(si.town());
         if (si.def().wonder() && t != null && c.key().equals(t.civ())) {
            built.put(si.def().id(), si);
         }
      }

      List<StructureDef> defs = new ArrayList<>();

      for (StructureDef d : this.ctx.catalog.values()) {
         if (d.wonder() || d.category().equals("national_wonder")) {
            defs.add(d);
         }
      }

      defs.sort(Comparator.<StructureDef, Boolean>comparing(dx -> !built.containsKey(dx.id())).thenComparing(StructureDef::nameRu));
      Screen s = new Screen("§dЧудеса света · " + c.name());
      s.text("§7Построено §f" + built.size() + "§7 из " + defs.size() + ". Чудеса дают баффы всей цивилизации.");
      int pages = UiKit.pages(defs.size(), 6);
      int pg = Math.min(page, pages - 1);

      for (StructureDef d : UiKit.slice(defs, pg, 6)) {
         StructureInstance si = built.get(d.id());
         CivContext.Stats st = this.ctx.stats(d.id());
         List<String> l = new ArrayList<>();
         if (si != null) {
            l.add("§aПостроено в городе §b" + si.town());
         } else {
            l.add("§8Не построено");
            if (st != null) {
               l.add("§7Цена §6" + Msg.coins(st.cost()) + "§7, §c" + Msg.num(this.ctx.construction.hammersFor(d)) + " молоточков");
            }

            if (st != null && !st.tech().isEmpty()) {
               l.add("§7Технология: §f" + st.tech());
            }
         }

         l.addAll(this.ctx.effects.describe(d.id()));
         s.card(si != null ? StructureIcons.of(d.id(), d.category(), true) : Material.GRAY_DYE, (si != null ? "§d" : "§8") + d.nameRu(), l);
      }

      UiKit.pager(s, pg, pages, np -> this.wonders(p, c, np));
      s.back("К цивилизации", x -> this.overview(x, c)).show(p);
   }

   // ------------------------------------------------------------------ /c p — прогресс цивилизации

   /** Точная длительность: «2 ч 05 мин 09 с» (дни — если больше суток). */
   static String exact(long ms) {
      long s = Math.max(0L, ms / 1000L);
      long d = s / 86400L;
      long h = s / 3600L % 24L;
      long m = s / 60L % 60L;
      long sec = s % 60L;
      return (d > 0 ? d + " д " : "") + (d > 0 || h > 0 ? h + " ч " : "") + String.format(java.util.Locale.ROOT, "%02d мин %02d с", m, sec);
   }

   /**
    * /civ progress (/c p): исследование (пробирки изучено/нужно, точное время и когда будет готово по МСК), налоги → наука
    * за этот час и все города цивилизации с тем, что они строят/улучшают/тренируют (или «простаивает»). Нажатие на город
    * делает его выбранным (как /t select), окно города не открывается.
    */
   public void progress(Player p) {
      Resident me = this.ctx.civ.resident(p);
      Civilization c = this.myCiv(p);
      if (c == null) {
         this.open(p);
         return;
      }

      Screen s = new Screen("§dПрогресс · " + c.name()).icon("flask").columns(1).width(380);
      TechTree.Tech cur = this.ctx.research.tree().get(c.researching());
      double cityPerHour = this.ctx.research.beakersPerHour(c);
      double taxPerHour = this.ctx.research.taxBeakersPerHour(c);
      if (cur == null) {
         List<String> rs = new ArrayList<>();
         if (c.researchProgress() > 0.0) {
            rs.add("§7Накоплено науки: §b" + Msg.num(c.researchProgress()) + "§7 — зачтётся в следующее исследование");
         }

         rs.add("§7Изучено технологий: §f" + c.techs().size());
         rs.add("§7Скорость науки: §f" + Msg.num(cityPerHour + taxPerHour) + "§7 пробирок в час");
         if (!c.researchQueue().isEmpty()) {
            rs.add("§7В очереди: §f" + String.join(" → ", c.researchQueue().stream().map(this.ctx.research::name).toList()));
         }

         s.card(Material.ENCHANTING_TABLE, "§bСейчас ничего не исследуется", rs);
      } else {
         double need = this.ctx.research.beakerCost(cur, c);
         double have = Math.min(need, c.researchProgress());
         long eta = this.ctx.research.etaMs(c);
         java.time.ZonedDateTime done = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Moscow")).plusNanos(eta * 1_000_000L);
         List<String> rs = new ArrayList<>();
         rs.add(UiKit.bar(need <= 0.0 ? 1.0 : have / need, 20, "§b") + " §f" + Math.round(need <= 0.0 ? 100.0 : have / need * 100.0) + "%");
         rs.add("§7Пробирки: §b" + Msg.num(Math.floor(have)) + "§7 / §b" + Msg.num(need) + "§7 · осталось §f" + Msg.num(Math.ceil(need - have)));
         rs.add("§7Время до конца: §f" + exact(eta));
         rs.add("§7Будет изучено: §f" + done.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm:ss")) + " МСК");
         rs.add("§7Скорость: §f" + Msg.num(cityPerHour + taxPerHour) + "§7 в час (города §f" + Msg.num(cityPerHour) + "§7 + налоги §f" + Msg.num(taxPerHour) + "§7)");
         if (!c.researchQueue().isEmpty()) {
            rs.add("§7Далее: §f" + String.join(" → ", c.researchQueue().stream().map(this.ctx.research::name).toList()));
         }

         s.card(Material.ENCHANTING_TABLE, "§bИсследуется: " + cur.name(), rs);
      }

      // налоги → наука (как /c taxes): последнее часовое начисление и ожидание на следующий час
      double perBeaker = this.ctx.townSvc.coinsPerBeaker(c);
      double nextCoins = 0.0;
      for (Town t : this.ctx.civ.townsOf(c)) {
         nextCoins += this.ctx.townSvc.taxableCoins(t) * this.ctx.gov.effectiveTax(c) * c.sciencePercent();
      }

      // в карточке окна видны две первые строки (остальное — в подсказке): сначала начисление за час, затем следующее
      List<String> tx = new ArrayList<>();
      dev.civnext.paper.civ.TownService.TaxScience ts = this.ctx.townSvc.taxScience(c);
      if (ts != null) {
         tx.add("§7В этот час в науку: §6" + Msg.coins(ts.coins()) + "§7 → §b" + Msg.num(ts.beakers()) + "§7 пробирок §8(" + Msg.duration(System.currentTimeMillis() - ts.at()) + " назад)");
      } else {
         tx.add("§8Часового начисления ещё не было.");
      }

      long toNext = this.ctx.townSvc.msToHourly();
      if (cur == null) {
         tx.add("§eНичего не исследуется: доля «в науку» остаётся в казне" + (toNext >= 0L ? " §7(следующее начисление через " + Msg.duration(toNext) + ")" : ""));
      } else {
         tx.add(
            "§7Следующее" + (toNext >= 0L ? " через §f" + Msg.duration(toNext) + "§7" : "") + ": ≈ §6" + Msg.coins(nextCoins) + "§7 → §b" + Msg.num(nextCoins / perBeaker)
               + "§7 пробирок" + (this.ctx.clock.paused() ? " §c(игровое время на паузе)" : "")
         );
      }
      tx.add("§7Налог с городов §f" + Msg.num(c.taxRate() * 100.0) + "%§7, из него в науку §f" + Msg.num(c.sciencePercent() * 100.0) + "%§7 · 1 пробирка = §6" + Msg.num(perBeaker) + "§7 монет");
      s.card(Material.GOLD_INGOT, "§6Налоги → наука", tx);

      // все города цивилизации — даже простаивающие; нажатие выбирает город
      Town sel = this.ctx.civ.selectedTown(me);
      s.header("Города (" + this.ctx.civ.townsOf(c).size() + ") — нажмите, чтобы выбрать");
      for (Town t : this.ctx.civ.townsOf(c)) {
         List<String> work = new ArrayList<>();
         for (dev.civnext.paper.civ.ConstructionService.Job j : this.ctx.construction.jobsOf(t)) {
            work.add("§fСтроится «" + j.def.nameRu() + "» §e" + Math.round(j.progress() * 100.0) + "%");
         }

         for (dev.civnext.paper.civ.UpgradeService.Job j : this.ctx.upgrades.jobsOf(t)) {
            work.add("§f" + this.ctx.upgrades.label(j) + " §e" + Math.round(j.progress() * 100.0) + "%");
         }

         String bj = this.ctx.barracks.jobLine(t);
         if (bj != null) {
            work.add("§f" + bj);
         }

         boolean capital = t.name().equalsIgnoreCase(c.capital());
         String status = work.isEmpty() ? "§8простаивает" : work.get(0).replace("§f", "§7") + (work.size() > 1 ? " §8+" + (work.size() - 1) : "");
         List<String> tip = new ArrayList<>();
         tip.add("§7" + (capital ? "Столица" : "Город") + ", уровень §f" + t.level() + "§7, жителей §f" + t.residents().size());
         tip.add("§7Молоточков в час: §f" + Msg.num(this.ctx.effects.snapshot(t).perHour().getOrDefault(Stat.HAMMERS, 0.0)));
         tip.addAll(work.isEmpty() ? List.of("§8Ничего не строит и не улучшает") : work);
         boolean can = this.ctx.civ.canSelect(me, t);
         tip.add(t == sel ? "§aВыбран" : (can ? "§eНажмите — выбрать город" : "§8Выбрать чужой город могут лидер, советник и основатель"));
         String label = (t == sel ? "§a▶ " : "") + (capital ? "§6★ " : "§b") + t.name() + " §7— " + status;
         s.tile("town", Material.BEACON, label, String.join("\n", tip), can && t != sel ? x -> {
            Resident rx = this.ctx.civ.resident(x);
            rx.setSelectedTown(t.name().toLowerCase(java.util.Locale.ROOT));
            Msg.ok(x, "Выбран город " + t.name() + (t == this.ctx.civ.townOf(rx) ? " (ваш)" : " — команды /t, /build и окна работают с ним") + ".");
            this.ctx.hud.refresh(x);
            this.progress(x);
         } : null);
      }

      this.ctx.wiki.help(s, "article/taxes-science");
      if (cur != null) {
         this.ctx.wiki.help(s, "tech/" + cur.id());
      }

      s.show(p);
   }
}
