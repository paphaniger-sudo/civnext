package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TownLevels;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Effect;
import dev.civnext.core.effects.EffectCatalog;
import dev.civnext.core.effects.EffectEngine;
import dev.civnext.core.effects.Happiness;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class TownScreens {
   private static final int PAGE = 6;
   private final CivContext ctx;

   public TownScreens(CivContext ctx) {
      this.ctx = ctx;
   }

   public void open(Player p) {
      Resident me = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.selectedTown(me);
      if (t == null) {
         new Screen("§bГород")
            .text(
               "§7Вы не житель города.",
               "",
               "§fСвой город: скрафтите §6Флаг основания провинции§f (Книга → Рецепты → Особые)",
               "§fи нажмите им ПКМ по ровной земле вдали от других городов.",
               "§fЧужой город: попросите мэра — §e/t add " + p.getName(),
               "",
               "§8Нельзя быть одновременно в лагере и городе: вступив, вы покинете лагерь."
            )
            .show(p);
      } else {
         this.overview(p, t);
      }
   }

   private boolean isMine(Player p, Town t) {
      return this.ctx.civ.ownsOrManages(this.ctx.civ.resident(p), t);
   }

   private List<Roles.Role> rolesIn(Player p, Town t) {
      return this.isMine(p, t) ? this.ctx.civ.roles(this.ctx.civ.resident(p)) : List.of();
   }

   private void later(Runnable r) {
      Bukkit.getScheduler().runTask(this.ctx.plugin, r);
   }

   public void overview(Player p, Town t) {
      Resident me = this.ctx.civ.resident(p);
      boolean mine = this.isMine(p, t);
      List<Roles.Role> roles = this.rolesIn(p, t);
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      Civilization civ = this.ctx.civ.civOf(t);
      TownLevels.Level lv = this.ctx.townSvc.levels.get(t.level());
      Screen s = new Screen("§b§l" + t.name() + (mine ? "" : " §8(просмотр)")).columns(2).width(340);
      List<String> head = new ArrayList<>();
      head.add(
         "§7"
            + (
               civ == null
                  ? "Без цивилизации"
                  : (t.name().equalsIgnoreCase(civ.capital()) ? "Столица · " : "Город · ") + civ.title().toLowerCase() + " §d" + civ.name()
            )
      );
      head.add(
         "§7Уровень §f"
            + t.level()
            + " «"
            + lv.title()
            + "»§7 · жителей §f"
            + t.residents().size()
            + "§7 · участков §f"
            + t.plots().size()
            + "§7/§f"
            + lv.plots()
      );
      head.add("§7Мэры: §f" + names(t.group("mayors")));
      head.add(mine ? "§7Ваши роли: §f" + this.ctx.civ.rolesText(me) : "§8Чужой город: управлять им может только его мэр.");
      s.text(head);
      s.header("Что город приносит в час");
      this.stat(s, sn, Stat.HAMMERS, Material.IRON_PICKAXE, "§c", "Молоточки", "строят здания");
      this.stat(s, sn, Stat.BEAKERS, Material.EXPERIENCE_BOTTLE, "§b", "Наука", "идёт в исследования");
      this.stat(s, sn, Stat.COINS, Material.GOLD_INGOT, "§6", "Монеты", "доход города");
      this.stat(s, sn, Stat.CULTURE, Material.LECTERN, "§d", "Культура", "растит границы");
      this.stat(s, sn, Stat.GROWTH, Material.WHEAT, "§a", "Растительность", "рост посевов");
      this.stat(s, sn, Stat.RELIGION, Material.TOTEM_OF_UNDYING, "§f", "Религия", "храмы и церкви");
      this.happiness(s, sn);
      CultureLevels.Level cl = t.cultureLevel(this.ctx.cultureLevels);
      CultureLevels.Level next = this.ctx.cultureLevels.next(cl);
      s.header("Культура и границы");
      List<String> cul = new ArrayList<>();
      cul.add(
         "§7Накоплено §f"
            + Msg.num(t.get(Town.Resource.CULTURE))
            + "§7 · уровень §f"
            + cl.level()
            + "§7/"
            + this.ctx.cultureLevels.maxLevel()
            + " · радиус §f"
            + cl.radiusChunks()
            + "§7 чанков"
      );
      if (next != null) {
         double f = t.cultureNeedFactor();
         double from = cl.requiredCulture() * f;
         double to = next.requiredCulture() * f;
         double frac = to <= from ? 1.0 : (t.get(Town.Resource.CULTURE) - from) / (to - from);
         double perH = sn.perHour().get(Stat.CULTURE);
         cul.add(UiKit.bar(frac, 14, "§d"));
         cul.add(
            "§7До уровня "
               + next.level()
               + ": §f"
               + Msg.num(Math.max(0.0, to - t.get(Town.Resource.CULTURE)))
               + (
                  perH > 0.0
                     ? "§7 (~"
                        + Msg.duration((long)(Math.max(0.0, to - t.get(Town.Resource.CULTURE)) / perH * 3600000.0 / Math.max(0.001, this.ctx.clock.speed())))
                        + ")"
                     : ""
               )
         );
         if (f < 0.999) {
            cul.add("§aТребования снижены на " + Math.round((1.0 - f) * 100.0) + "% зданиями");
         }
      } else {
         cul.add("§aМаксимальный уровень культуры");
      }

      s.card(Material.ENCHANTED_BOOK, "§dКультурное влияние", cul);
      double upkeep = this.dailyUpkeep(t);
      double perDay = sn.perHour().get(Stat.COINS) * 24.0 + sn.daily() - upkeep;
      s.header("Казна и содержание");
      List<String> tr = new ArrayList<>();
      tr.add("§7В казне §6" + Msg.coins(t.treasury()) + (t.debt() > 0.0 ? " §c(долг " + Msg.coins(t.debt()) + ")" : ""));
      tr.add(
         "§7Доход §a+"
            + Msg.num(sn.perHour().get(Stat.COINS))
            + "§7/час"
            + (sn.daily() > 0.0 ? " · здания §a+" + Msg.num(sn.daily()) + "§7/сутки" : "")
            + " · содержание §c−"
            + Msg.num(upkeep)
            + "§7/сутки"
      );
      tr.add("§7Итого за сутки: " + (perDay >= 0.0 ? "§a" : "§c") + UiKit.signed(perDay));
      s.card(Material.GOLD_BLOCK, "§6Деньги города", tr);
      List<ConstructionService.Job> jobs = this.ctx.construction.jobsOf(t);
      if (!jobs.isEmpty()) {
         s.header("Идёт стройка");

         for (ConstructionService.Job j : jobs) {
            s.card(
               StructureIcons.of(j.def.id(), j.def.category(), j.def.wonder()),
               "§e" + j.def.nameRu(),
               UiKit.bar(j.progress(), 12, "§e") + " §7~" + this.ctx.construction.eta(j),
               j.cleared ? "§7Здание растёт по минутному тику молоточков." : "§7Зона очищается от блоков…"
            );
         }
      }

      List<String> alerts = this.alerts(t, sn, upkeep, perDay);
      s.header("Состояние");
      s.text(alerts.isEmpty() ? List.of("§a✔ Всё в порядке.") : alerts);
      s.button(
         Material.OAK_SAPLING,
         "§a\ud83c\udfd7 Построить здание",
         "§7Каталог построек с ценами и баффами.\n§7Перед стройкой покажется превью.",
         x -> this.ctx.screens.catalog().open(x, t)
      );
      s.button(
         Material.NETHER_STAR,
         "§e✨ Что дают здания",
         "§7Все баффы города по зданиям и чудесам:\n§7что работает сейчас, что ждёт систему.",
         x -> this.effects(x, t, 0)
      );
      s.button(Material.BRICKS, "§6Здания города", "§7Что уже построено и что оно даёт.", x -> this.buildings(x, t, 0));
      s.button(Material.PLAYER_HEAD, "§f\ud83d\udc65 Жители", "§7Список жителей, приглашения.", x -> this.residents(x, t, 0));
      s.button(Material.GOLD_INGOT, "§6\ud83d\udcb0 Казна", "§7Доходы, расходы, взносы.", x -> this.treasury(x, t));
      if (civ != null) {
         s.button(Material.WHITE_BANNER, "§d" + civ.title(), "§7Окно цивилизации.", x -> this.ctx.screens.civ().open(x));
      }

      if (civ != null && this.ctx.civ.townsOf(civ).size() > 1) {
         s.button(
            Material.COMPASS, "§e\ud83e\udded Сменить город", "§7Города цивилизации: " + this.ctx.civ.townsOf(civ).size(), x -> this.ctx.screens.civ().towns(x)
         );
      }

      if (this.ctx.civ.canUpgrade(this.ctx.civ.resident(p), t)) {
         s.button(Material.ANVIL, "§d⬆ Улучшить город", "§7Больше участков и слотов улучшений.", x -> x.performCommand("t upgrade"));
      }

      if (Roles.can(roles, Roles.Action.TOWN_SETTINGS)) {
         s.button(Material.PAPER, "§7\ud83d\udcdc Налог с жителей", "§7Сейчас: " + Msg.coins(t.flatTax()) + " с жителя в сутки.", x -> this.tax(x, t));
      }

      if (Roles.can(roles, Roles.Action.TOWN_CLAIM)) {
         s.button(Material.GRASS_BLOCK, "§aЗаприватить чанк", "§7Чанк, где вы стоите. Цена: " + Msg.coins(lv.plotCost()), x -> x.performCommand("t claim"));
      }

      s.button(Material.MAP, "§7Обследовать местность", "§7Биом и бонусы чанка, где вы стоите.", x -> x.performCommand("t survey"));
      s.button(Material.WRITABLE_BOOK, "§b\ud83d\udcd6 Для новичка", "§7Как устроен город и что делать дальше.", x -> this.guide(x, t));
      if (mine && Roles.can(roles, Roles.Action.TOWN_SETTINGS)) {
         s.button(Material.HOPPER, "§7Молоточки → наука", "§7Накоплено: " + Msg.num(t.get(Town.Resource.HAMMERS)) + "\n§7Курс 16 : 1 (нужно от 16).", x -> {
            x.performCommand("t chammers");
            this.later(() -> this.overview(x, t));
         });
      }

      this.ctx.wiki.help(s, "article/town-levels");
      s.show(p);
   }

   private static String fmtSource(EffectEngine.Source s) {
      boolean pct = s.effect().pct() != 0.0;
      return "§a"
         + UiKit.signed(s.amount())
         + (pct ? "%" : "")
         + " §7"
         + s.title()
         + (s.count() > 1 ? " ×" + s.count() : "")
         + (s.effect().civ() ? " §8(цивилизация)" : "");
   }

   private void stat(Screen s, EffectsService.Snapshot sn, Stat stat, Material m, String color, String title, String hint) {
      double v = sn.perHour().get(stat);
      EffectEngine.Line l = sn.report().line(stat);
      List<String> lines = new ArrayList<>();
      String rate = (stat == Stat.HAMMERS || stat == Stat.BEAKERS || stat == Stat.COINS || stat == Stat.CULTURE) && Math.abs(sn.state().rate() - 1.0) > 1.0E-9
         ? " · счастье ×" + Msg.num(sn.state().rate())
         : "";
      lines.add(
         "§7"
            + hint
            + " · местность §f"
            + Msg.num(l.base)
            + (Math.abs(l.add) > 1.0E-9 ? "§7 · здания §a" + UiKit.signed(l.add) : "")
            + (Math.abs(l.pct) > 1.0E-9 ? "§7 · §a" + UiKit.signed(l.pct) + "%" : "")
            + "§7"
            + rate
      );
      List<EffectEngine.Source> src = new ArrayList<>(l.sources);
      src.sort(Comparator.<EffectEngine.Source>comparingDouble(x -> Math.abs(x.amount())).reversed());
      List<String> top = new ArrayList<>();

      for (int i = 0; i < Math.min(3, src.size()); i++) {
         top.add(fmtSource(src.get(i)));
      }

      if (!top.isEmpty()) {
         lines.add("§8Больше всего дают: " + String.join("§8, ", top));
      }

      s.card(m, color + "§l" + title + "  " + color + UiKit.signed(v), lines);
   }

   private void happiness(Screen s, EffectsService.Snapshot sn) {
      Happiness.Result h = sn.happy();
      Happiness.State st = sn.state();

      Material m = switch (st.level()) {
         case 0, 1 -> Material.RED_DYE;
         case 2 -> Material.ORANGE_DYE;
         case 3 -> Material.YELLOW_DYE;
         case 4 -> Material.LIME_DYE;
         case 5 -> Material.CYAN_DYE;
         default -> Material.MAGENTA_DYE;
      };
      Happiness.State[] all = Happiness.STATES;
      Happiness.State up = st.level() + 1 < all.length ? all[st.level() + 1] : null;
      s.card(
         m,
         st.color() + "§lСчастье  " + Math.round(h.percent() * 100.0) + "% «" + st.name() + "»",
         UiKit.bar(h.percent(), 14, st.color()) + "§7 множитель показателей §f×" + Msg.num(st.rate()),
         "§7Счастья §a"
            + Msg.num(h.happy())
            + "§7 (основа "
            + Msg.num(h.base())
            + ", биомы "
            + Msg.num(h.fromBiomes())
            + ", здания "
            + UiKit.signed(h.fromBuildings())
            + ")",
         "§7Несчастья §c"
            + Msg.num(h.unhappy())
            + "§7 (города "
            + Msg.num(h.civTowns())
            + ", жители "
            + Msg.num(h.residents())
            + ", расстояние "
            + Msg.num(h.distance())
            + ", здания "
            + UiKit.signed(h.fromBuildingsUnhappy())
            + ")",
         up == null
            ? "§aЭкстаз — выше некуда."
            : "§8До «" + up.name() + "» нужно ≥ " + Math.round(up.minPercent() * 100.0) + "%. Поднять: монумент, храм, арена, музей, театр."
      );
   }

   private List<String> alerts(Town t, EffectsService.Snapshot sn, double upkeep, double perDay) {
      List<String> a = new ArrayList<>();
      if (t.debt() > 0.0) {
         a.add("§c✘ Долг города " + Msg.coins(t.debt()) + " — казна не покрыла содержание.");
      }

      if (t.treasury() < upkeep) {
         a.add("§e! В казне меньше суточного содержания (" + Msg.coins(upkeep) + ").");
      }

      if (perDay < 0.0) {
         a.add("§e! Расходы города больше доходов на " + Msg.coins(-perDay) + " в сутки.");
      }

      if (sn.happy().percent() < 0.5) {
         a.add("§e! Счастье ниже 50% — показатели города режутся.");
      }

      if (t.residents().size() == 1) {
         a.add("§7Вы одни в городе: пригласите друзей (/t add <ник>).");
      }

      return a;
   }

   public double dailyUpkeep(Town t) {
      double upkeep = this.ctx.townSvc.levels.get(t.level()).upkeep();

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name())) {
            CivContext.Stats st = this.ctx.stats(s.def().id());
            if (st != null) {
               upkeep += st.upkeep();
            }
         }
      }

      return upkeep * this.ctx.gov.upkeepMultiplier(this.ctx.civ.civOf(t));
   }

   private static String names(Set<UUID> ids) {
      return ids != null && !ids.isEmpty() ? String.join(", ", ids.stream().map(id -> {
         OfflinePlayer op = Bukkit.getOfflinePlayer(id);
         return op.getName() == null ? id.toString().substring(0, 8) : op.getName();
      }).toList()) : "нет";
   }

   public void buildings(Player p, Town t, int page) {
      Map<String, List<StructureInstance>> byType = new LinkedHashMap<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name())) {
            byType.computeIfAbsent(s.def().id(), k -> new ArrayList<>()).add(s);
         }
      }

      List<Entry<String, List<StructureInstance>>> list = new ArrayList<>(byType.entrySet());
      Screen s = new Screen("§6Здания · " + t.name());
      s.text("§7Типов зданий: §f" + list.size() + "§7. Зелёным — что здание даёт сейчас, серое ⏳ ждёт своей системы.");
      if (list.isEmpty() && this.ctx.construction.jobsOf(t).isEmpty()) {
         s.text("", "§7В городе пока нет зданий. Постройте библиотеку, монумент, храм — и баффы появятся здесь.");
      }

      int pages = UiKit.pages(list.size(), 6);
      int pg = Math.min(page, pages - 1);

      for (Entry<String, List<StructureInstance>> e : UiKit.slice(list, pg, 6)) {
         StructureDef d = e.getValue().get(0).def();
         CivContext.Stats st = this.ctx.stats(d.id());
         List<String> lines = new ArrayList<>();
         double hp = e.getValue().stream().mapToDouble(StructureInstance::hp).sum();
         lines.add(
            "§7"
               + StructureIcons.categoryName(d.category())
               + " · построено §f"
               + e.getValue().size()
               + "§7 · прочность §f"
               + Msg.num(hp)
               + "§7/"
               + Msg.num(e.getValue().size() * d.maxHp())
         );
         if (st != null && st.upkeep() > 0.0) {
            lines.add("§7Содержание §c" + Msg.coins(st.upkeep() * e.getValue().size()) + "§7/сутки");
         }

         for (String l : this.ctx.effects.describe(d.id())) {
            lines.add(l);
         }

         if (e.getValue().stream().anyMatch(x -> !x.foundationValid())) {
            lines.add("§cФундамент нарушен у части зданий");
         }

         s.card(StructureIcons.of(d.id(), d.category(), d.wonder()), "§f" + d.nameRu() + (e.getValue().size() > 1 ? " §7×" + e.getValue().size() : ""), lines);
      }

      if (pg == 0) {
         for (ConstructionService.Job j : this.ctx.construction.jobsOf(t)) {
            s.card(
               Material.YELLOW_STAINED_GLASS,
               "§e" + j.def.nameRu() + " §7(строится)",
               UiKit.bar(j.progress(), 12, "§e"),
               "§7Молоточков §f" + Msg.num(j.hammersDone) + "§7/" + Msg.num(j.hammersRequired) + " · осталось ~" + this.ctx.construction.eta(j),
               "§8Зона обведена бедроком до конца стройки."
            );
         }
      }

      UiKit.pager(s, pg, pages, np -> this.buildings(p, t, np));
      s.back("К городу", x -> this.overview(x, t)).show(p);
   }

   public void effects(Player p, Town t, int page) {
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      Civilization civ = this.ctx.civ.civOf(t);

      record Row(Material icon, String title, List<String> lines) {
      }

      List<Row> rows = new ArrayList<>();
      Map<String, Integer> mine = new LinkedHashMap<>();

      for (StructureInstance si : this.ctx.structures.values()) {
         if (si.town().equalsIgnoreCase(t.name())) {
            mine.merge(si.def().id(), 1, Integer::sum);
         }
      }

      for (Entry<String, Integer> e : mine.entrySet()) {
         if (this.ctx.effects.hasEffects(e.getKey())) {
            StructureDef d = this.ctx.catalog.get(e.getKey());
            if (d != null) {
               List<String> lines = new ArrayList<>();
               lines.add("§7Стоит в этом городе" + (e.getValue() > 1 ? " ×" + e.getValue() : ""));
               lines.addAll(this.ctx.effects.describe(d.id()));
               rows.add(new Row(StructureIcons.of(d.id(), d.category(), d.wonder()), "§f" + d.nameRu(), lines));
            }
         }
      }

      if (civ != null) {
         for (Town other : this.ctx.civ.townsOf(civ)) {
            if (other != t) {
               Map<String, Integer> theirs = new LinkedHashMap<>();

               for (StructureInstance si : this.ctx.structures.values()) {
                  if (si.town().equalsIgnoreCase(other.name())) {
                     theirs.merge(si.def().id(), 1, Integer::sum);
                  }
               }

               for (String id : theirs.keySet()) {
                  List<Effect> civFx = this.ctx.effects.catalog().of(id).stream().filter(xx -> !xx.deferred() && xx.civ()).toList();
                  StructureDef d = this.ctx.catalog.get(id);
                  if (!civFx.isEmpty() && d != null) {
                     List<String> lines = new ArrayList<>();
                     lines.add("§7Стоит в городе §b" + other.name() + "§7, действует на всю цивилизацию:");

                     for (Effect x : civFx) {
                        lines.add("§a" + x.describe());
                     }

                     rows.add(new Row(StructureIcons.of(d.id(), d.category(), d.wonder()), "§d" + d.nameRu(), lines));
                  }
               }
            }
         }
      }

      for (EffectCatalog.Ultra u : this.ctx.effects.catalog().ultras()) {
         boolean active = List.of(Stat.BEAKERS, Stat.HAMMERS, Stat.GROWTH, Stat.CULTURE_NEED)
            .stream()
            .anyMatch(st -> sn.report().sources(st).stream().anyMatch(xx -> xx.id().equals(u.id())));
         List<String> lines = new ArrayList<>();
         lines.add(active ? "§aДействует!" : "§8Не действует: нужны оба чуда в одном городе");

         for (Effect x : u.effects()) {
            lines.add(x.shown());
         }

         rows.add(new Row(active ? Material.NETHER_STAR : Material.GRAY_DYE, (active ? "§6" : "§8") + "Ультра-бафф: " + u.title(), lines));
      }

      if (!sn.report().pending.isEmpty()) {
         Map<String, List<String>> by = new LinkedHashMap<>();

         for (EffectEngine.Pending pe : sn.report().pending) {
            by.computeIfAbsent(pe.title(), k -> new ArrayList<>()).add(pe.text());
         }

         List<String> lines = new ArrayList<>();
         lines.add("§7Заработают вместе с системами следующих этапов.");

         for (Entry<String, List<String>> e : by.entrySet()) {
            lines.add("§f" + e.getKey() + ":");

            for (String tx : e.getValue()) {
               lines.add(tx.startsWith("✔") ? " §a" + tx.substring(2) : " §8⏳ " + tx);
            }
         }

         rows.add(new Row(Material.CLOCK, "§7Ждут своей системы", lines));
      }

      Screen s = new Screen("§eБаффы зданий · " + t.name());
      s.text("§7Зелёное действует сейчас, серое ⏳ ждёт своей системы (война, торговые ресурсы, госстрой).");
      List<String> tot = new ArrayList<>();

      for (Stat st : new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.COINS, Stat.CULTURE, Stat.GROWTH, Stat.RELIGION}) {
         EffectEngine.Line l = sn.report().line(st);
         if (Math.abs(l.add) > 1.0E-9 || Math.abs(l.pct) > 1.0E-9) {
            tot.add(
               "§7"
                  + st.nameRu
                  + ": §a"
                  + (Math.abs(l.add) > 1.0E-9 ? UiKit.signed(l.add) : "")
                  + (Math.abs(l.pct) > 1.0E-9 ? " " + UiKit.signed(l.pct) + "%" : "")
            );
         }
      }

      if (!tot.isEmpty()) {
         s.card(Material.BOOK, "§eИтого от зданий", tot);
      }

      if (rows.isEmpty()) {
         s.text("", "§7Здания пока ничего не дают. Постройте библиотеку, монумент, храм.");
      }

      int pages = UiKit.pages(rows.size(), 6);
      int pg = Math.min(page, pages - 1);

      for (Row r : UiKit.slice(rows, pg, 6)) {
         s.card(r.icon(), r.title(), r.lines());
      }

      UiKit.pager(s, pg, pages, np -> this.effects(p, t, np));
      s.back("К городу", xx -> this.overview(xx, t)).show(p);
   }

   public void residents(Player p, Town t, int page) {
      Resident me = this.ctx.civ.resident(p);
      boolean admin = this.isMine(p, t) && Roles.can(this.ctx.civ.roles(me), Roles.Action.TOWN_EVICT);
      List<UUID> ids = new ArrayList<>(t.residents());
      ids.sort(Comparator.<UUID, Boolean>comparing(idx -> !t.isMayor(idx)).thenComparing(idx -> !t.isAdmin(idx)).thenComparing(this.ctx.civ::name));
      Screen s = new Screen("§fЖители · " + t.name()).columns(2);
      s.text("§7Всего: §f" + ids.size() + (admin ? "§7. Нажмите на жителя — действия." : ""));
      int pages = UiKit.pages(ids.size(), 10);
      int pg = Math.min(page, pages - 1);

      for (UUID id : UiKit.slice(ids, pg, 10)) {
         String n = this.ctx.civ.name(id);
         String role = t.isMayor(id) ? "§6★ " : (t.group("assistants").contains(id) ? "§e☆ " : "§f");
         boolean online = Bukkit.getPlayer(id) != null;
         Resident x = this.ctx.civ.resident(id);
         String tip = (t.isMayor(id) ? "§6Мэр" : (t.group("assistants").contains(id) ? "§eПомощник мэра" : "§7Житель"))
            + "\n§7Роли: "
            + (x == null ? "-" : this.ctx.civ.rolesText(x))
            + "\n"
            + (online ? "§aсейчас в сети" : "§8не в сети");
         s.button(Material.PLAYER_HEAD, role + n + (online ? " §a●" : ""), tip, admin && !id.equals(p.getUniqueId()) ? x2 -> this.resident(x2, t, id, n) : null);
      }

      if (Roles.can(this.rolesIn(p, t), Roles.Action.TOWN_INVITE)) {
         s.button(
            Material.LIME_DYE,
            "§a＋ Пригласить игрока",
            "§7Игрок получит приглашение и ответит /accept.",
            xx -> new Screen("§aПриглашение в город")
               .text("§7Игрок получит приглашение и ответит /accept.")
               .field("nick", "Ник игрока", "", 16)
               .submit(Material.LIME_DYE, "§aПригласить", (pl, a) -> {
                  pl.performCommand("t add " + a.text("nick"));
                  this.later(() -> this.residents(pl, t, 0));
               })
               .back("К жителям", y -> this.residents(y, t, 0))
               .show(xx)
         );
      }

      UiKit.pager(s, pg, pages, np -> this.residents(p, t, np));
      s.back("К городу", xx -> this.overview(xx, t)).show(p);
   }

   private void resident(Player p, Town t, UUID id, String name) {
      boolean mayor = this.ctx.civ.manages(this.ctx.civ.resident(p), t);
      Screen s = new Screen("§f" + name).columns(2);
      s.text("§7Роли: §f" + (this.ctx.civ.resident(id) == null ? "-" : this.ctx.civ.rolesText(this.ctx.civ.resident(id))));
      s.button(
         Material.GOLDEN_HELMET,
         "§eНазначить помощником",
         "§7Помощник строит, приватит, приглашает.",
         x -> this.act(x, t, "t group add " + name + " assistants")
      );
      s.button(Material.IRON_HELMET, "§7Снять помощника", null, x -> this.act(x, t, "t group remove " + name + " assistants"));
      if (mayor) {
         s.button(Material.GOLDEN_CHESTPLATE, "§6Сделать мэром", "§7Мэр может всё, включая казну.", x -> this.act(x, t, "t group add " + name + " mayors"));
      }

      s.button(Material.BARRIER, "§cВыселить из города", "§7Житель потеряет все права.", x -> {
         x.performCommand("t evict " + name);
         this.later(() -> this.residents(x, t, 0));
      });
      s.back("К жителям", x -> this.residents(x, t, 0)).show(p);
   }

   private void act(Player p, Town t, String command) {
      p.performCommand(command);
      this.later(() -> this.residents(p, t, 0));
   }

   public void treasury(Player p, Town t) {
      Resident me = this.ctx.civ.resident(p);
      boolean mine = this.isMine(p, t);
      List<Roles.Role> roles = this.rolesIn(p, t);
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      double upkeep = this.dailyUpkeep(t);
      Screen s = new Screen("§6Казна · " + t.name()).columns(2);
      s.card(Material.GOLD_BLOCK, "§6В казне " + Msg.coins(t.treasury()), t.debt() > 0.0 ? "§cДолг: " + Msg.coins(t.debt()) : "§7Долгов нет");
      List<String> inc = new ArrayList<>();
      inc.add("§7Монеты в час: §a+" + Msg.num(sn.perHour().get(Stat.COINS)));
      inc.add("§7Здания за сутки: §a+" + Msg.num(sn.daily()));
      inc.add("§7Налог с жителей: §f" + Msg.coins(t.flatTax()) + "§7 в сутки с каждого");

      for (EffectEngine.Source src : sn.report().sources(Stat.DAILY_COINS)) {
         inc.add(fmtSource(src));
      }

      s.card(Material.EMERALD, "§aДоходы", inc);
      List<String> exp = new ArrayList<>();
      exp.add("§7Уровень «" + this.ctx.townSvc.levels.get(t.level()).title() + "»: §c−" + Msg.num(this.ctx.townSvc.levels.get(t.level()).upkeep()));
      Map<String, Double> by = new LinkedHashMap<>();

      for (StructureInstance si : this.ctx.structures.values()) {
         if (si.town().equalsIgnoreCase(t.name())) {
            CivContext.Stats st = this.ctx.stats(si.def().id());
            if (st != null && st.upkeep() > 0.0) {
               by.merge(si.def().nameRu(), st.upkeep(), Double::sum);
            }
         }
      }

      by.entrySet()
         .stream()
         .sorted(Entry.<String, Double>comparingByValue().reversed())
         .limit(8L)
         .forEach(e -> exp.add(" §7" + e.getKey() + ": §c−" + Msg.num(e.getValue())));
      exp.add(
         "§7Итого в сутки: §c−"
            + Msg.num(upkeep)
            + (
               this.ctx.gov.upkeepMultiplier(this.ctx.civ.civOf(t)) != 1.0
                  ? " §8(строй ×" + Msg.num(this.ctx.gov.upkeepMultiplier(this.ctx.civ.civOf(t))) + ")"
                  : ""
            )
      );
      s.card(Material.REDSTONE, "§cРасходы", exp);
      if (mine) {
         s.header("Ваш взнос");
         s.text("§7У вас: §6" + Msg.coins(me.coins()));

         for (long v : new long[]{100L, 1000L, 10000L}) {
            s.button(Material.GOLD_NUGGET, "§aПоложить " + Msg.num(v), "§7Из ваших денег в казну города.", x -> {
               x.performCommand("t deposit " + v);
               this.later(() -> this.treasury(x, t));
            });
         }

         s.button(
            Material.PAPER,
            "§aПоложить свою сумму",
            "§7Ввести число.",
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
                  pl.performCommand("t deposit " + (long)a.num("v"));
                  this.later(() -> this.treasury(pl, t));
               })
               .back("К казне", y -> this.treasury(y, t))
               .show(x)
         );
         if (Roles.can(roles, Roles.Action.TOWN_WITHDRAW)) {
            s.button(
               Material.HOPPER,
               "§cЗабрать",
               "§7В казне: " + Msg.coins(t.treasury()),
               x -> new Screen("§6Изъять из казны")
                  .slider("v", "Сумма", 0.0, Math.max(100.0, t.treasury()), 100.0, 0.0)
                  .submit(Material.HOPPER, "§cЗабрать сумму", (pl, a) -> {
                     pl.performCommand("t withdraw " + (long)a.num("v"));
                     this.later(() -> this.treasury(pl, t));
                  })
                  .button(Material.CHEST, "§cЗабрать всё", "§7Всё, что в казне.", pl -> {
                     pl.performCommand("t withdraw all");
                     this.later(() -> this.treasury(pl, t));
                  })
                  .back("К казне", y -> this.treasury(y, t))
                  .show(x)
            );
         }
      }

      s.back("К городу", x -> this.overview(x, t)).show(p);
   }

   private void tax(Player p, Town t) {
      new Screen("§7Налог с жителей")
         .text("§7Монет в сутки с каждого жителя города — в казну.")
         .slider("v", "Налог, монет в сутки", 0.0, 500.0, 5.0, Math.min(500.0, t.flatTax()))
         .submit(Material.LIME_DYE, "§aСохранить", (pl, a) -> {
            pl.performCommand("t set flattax " + (long)a.num("v"));
            this.later(() -> this.overview(pl, t));
         })
         .back("К городу", x -> this.overview(x, t))
         .show(p);
   }

   public void structure(Player p, StructureInstance si) {
      StructureDef d = si.def();
      Town t = this.ctx.civ.town(si.town());
      CivContext.Stats st = this.ctx.stats(d.id());
      Screen s = new Screen("§f" + d.nameRu()).columns(2);
      List<String> l = new ArrayList<>();
      l.add("§7" + StructureIcons.categoryName(d.category()) + (t == null ? "" : " · город §b" + t.name()));
      l.add("§7Прочность " + UiKit.bar(d.maxHp() <= 0 ? 1.0 : si.hp() / d.maxHp(), 10, "§a") + " §7" + Msg.num(si.hp()) + "/" + Msg.num(d.maxHp()));
      if (st != null && st.upkeep() > 0.0) {
         l.add("§7Содержание §c" + Msg.coins(st.upkeep()) + "§7 в сутки");
      }

      l.add(si.foundationValid() ? "§7Фундамент: §aв порядке" : "§7Фундамент: §cнарушен");
      s.card(StructureIcons.of(d.id(), d.category(), d.wonder()), "§f§l" + d.nameRu(), l);
      List<String> fx = this.ctx.effects.describe(d.id());
      s.header("Что даёт");
      s.text(fx.isEmpty() ? List.of("§7Это здание не даёт пассивных баффов.", "§8Его функции — в самом здании.") : fx);
      if (t != null) {
         s.button(Material.BEACON, "§bОкно города", null, x -> this.overview(x, t));
         s.button(Material.NETHER_STAR, "§eВсе баффы города", null, x -> this.effects(x, t, 0));
      }

      s.show(p);
   }

   private void guide(Player p, Town t) {
      new Screen("§bКак устроен город")
         .columns(1)
         .card(
            Material.IRON_PICKAXE,
            "§c1. Молоточки",
            "§7Строят здания: чем их больше в час, тем быстрее растёт постройка.",
            "§7Дают: местность, шахты, верфь, кузница…"
         )
         .card(Material.EXPERIENCE_BOTTLE, "§b2. Наука", "§7Изучает технологии цивилизации.", "§7Дают: библиотека, университет, школа.")
         .card(Material.GOLD_INGOT, "§62. Монеты", "§7Платят содержание зданий (раз в сутки) и покупают улучшения.", "§7Нужен положительный баланс в казне.")
         .card(
            Material.LECTERN, "§d3. Культура", "§7Растит границы города. Много культуры — больше чанков под приват.", "§7Дают: ратуша, монумент, музей, храм."
         )
         .card(
            Material.LIME_DYE,
            "§a4. Счастье",
            "§7Множитель ко всем показателям: от «Бунта» ×0.2 до «Экстаза» ×1.5.",
            "§7Монумент, храм, арена — поднимают счастье."
         )
         .card(
            Material.BRICKS,
            "§65. Здания",
            "§7Каждое даёт баффы. Окно «Что дают здания» покажет всё, что работает у вас.",
            "§7Перед стройкой виден призрак здания, а зона обводится бедроком."
         )
         .card(
            Material.OAK_SIGN,
            "§eЧто делать дальше?",
            "§71. Дождитесь ратуши — она строится молоточками.",
            "§72. Заприватьте чанки: «Заприватить чанк».",
            "§73. Постройте библиотеку и монумент.",
            "§74. Копите деньги на содержание."
         )
         .back("К городу", x -> this.overview(x, t))
         .show(p);
   }
}
