package dev.civnext.paper.wiki;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.culture.BiomeYieldTable;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.BuildRules;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.NationService;
import dev.civnext.paper.civ.ReligionService;
import dev.civnext.paper.civ.StyleService;
import dev.civnext.paper.civ.TalentService;
import dev.civnext.paper.civ.TradeService;
import dev.civnext.paper.gui.StructureIcons;
import dev.civnext.paper.mob.BossService;
import dev.civnext.paper.mob.MobService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Генераторы справочных разделов вики из живых данных плагина (ТЗ §3.3). Числа берутся из тех же объектов, что и в игре. */
final class WikiPages {
   private final CivContext ctx;
   private final WikiArticles articles;
   private final Map<String, WikiPage> out = new LinkedHashMap<>();

   WikiPages(CivContext ctx, WikiArticles articles) {
      this.ctx = ctx;
      this.articles = articles;
   }

   Map<String, WikiPage> build() {
      this.out.clear();
      this.buildings();
      this.governments();
      this.nations();
      this.talents();
      this.religions();
      this.techs();
      this.biomes();
      this.trade();
      this.mobs();
      return this.out;
   }

   private WikiPage add(WikiPage p) {
      this.out.put(p.id, p);
      return p;
   }

   // ------------------------------------------------------------------ общие помощники

   static String num(double v) {
      return Msg.num(Math.round(v * 100.0) / 100.0);
   }

   static String mult(double v) {
      return "×" + num(v);
   }

   private Resident me(Player p) {
      return this.ctx.civ.resident(p);
   }

   private Town town(Player p) {
      return this.ctx.civ.selectedTown(this.me(p));
   }

   private Civilization civ(Player p) {
      return this.ctx.civ.civOf(this.me(p));
   }

   /** id технологии по названию/id из конфигов (null — не найдена). */
   private String techId(String nameOrId) {
      if (nameOrId == null || nameOrId.isBlank()) {
         return null;
      }

      TechTree.Tech t = this.ctx.research.tree().get(nameOrId);
      if (t == null) {
         t = this.ctx.research.tree().find(nameOrId);
      }

      return t == null ? null : t.id();
   }

   private String buildingByName(String nameRu) {
      for (StructureDef d : this.ctx.catalog.values()) {
         if (d.nameRu().equalsIgnoreCase(nameRu)) {
            return d.id();
         }
      }

      return null;
   }

   static String buildingId(String id) {
      return (id.startsWith("w_") || id.startsWith("nw_") ? "wonder/" : "building/") + id;
   }

   // ------------------------------------------------------------------ постройки и чудеса

   private void buildings() {
      for (StructureDef d : this.ctx.catalog.values()) {
         if (BuildRules.REMOVED.contains(d.id()) || !BuildRules.inCatalog(d.id())) {
            continue;
         }

         boolean wonder = d.wonder() || d.id().startsWith("nw_");
         WikiPage p = this.add(new WikiPage(buildingId(d.id()), wonder ? "wonder" : "building", d.nameRu(), StructureIcons.of(d.id(), d.category(), d.wonder())));
         p.keys(d.id(), StructureIcons.categoryName(d.category()));
         p.listHint = wonder ? (d.id().startsWith("nw_") ? "национальное чудо" : "чудо света") : StructureIcons.categoryName(d.category());
         CivContext.Stats st = this.ctx.stats(d.id());
         List<String> main = new ArrayList<>();
         main.add("§7Цена §6" + Msg.coins(st == null ? 0.0 : st.cost()) + "§7 · §c" + Msg.num(this.ctx.construction.hammersFor(d)) + " молоточков");
         main.add("§7Содержание §f" + Msg.coins(st == null ? d.upkeep() : st.upkeep()) + "§7/сутки · прочность §f" + Msg.num(st != null && st.hp() > 0 ? st.hp() : d.maxHp()));
         main.add("§7Размер §f" + d.footprint() + "§7 · очки §f" + Msg.num(st == null ? 0.0 : st.points()) + "§7 · категория §f" + StructureIcons.categoryName(d.category()));
         if (st != null && st.limit() > 0) {
            main.add("§7Лимит: §f" + st.limit() + (st.limitScope().equals("civ") ? " на цивилизацию" : " на город"));
         }

         if (wonder) {
            main.add(d.id().startsWith("nw_") ? "§7Национальное чудо: одно на цивилизацию." : "§7Чудо света: одно на весь сервер.");
         }

         p.card(p.icon, "§eХарактеристики", main);
         List<String> req = new ArrayList<>();
         String tid = st == null ? null : this.techId(st.tech());
         if (st != null && !st.tech().isEmpty()) {
            req.add("§7Технология: §b" + (tid == null ? st.tech() : this.ctx.research.name(tid)));
            if (tid != null) {
               p.link("Технология: " + this.ctx.research.name(tid), "tech/" + tid);
            }
         }

         if (st != null && !st.requires().isEmpty()) {
            req.add("§7Нужно здание: §f" + st.requires());
            String bid = this.buildingByName(st.requires().replace(" во всех городах", "").split(" \\(| \\+")[0].trim());
            if (bid != null) {
               p.link("Нужно: " + this.ctx.catalog.get(bid).nameRu(), buildingId(bid));
            }
         }

         if (d.nation() != null && !d.nation().isEmpty()) {
            NationService.Nation n = NationService.ALL.get(d.nation());
            req.add("§7Национальная постройка: §f" + (n == null ? d.nation() : n.name()));
            p.link("Нация: " + (n == null ? d.nation() : n.name()), "nation/" + d.nation());
         }

         String replaced = NationService.REPLACES.get(d.id());
         if (replaced != null && this.ctx.catalog.containsKey(replaced)) {
            req.add("§7Заменяет у своей нации: §f" + this.ctx.catalog.get(replaced).nameRu());
            p.link("Заменяет: " + this.ctx.catalog.get(replaced).nameRu(), buildingId(replaced));
         }

         p.card(Material.PAPER, "§eТребования", req.isEmpty() ? List.of("§7Без особых требований.") : req);
         List<String> fx = new ArrayList<>();
         for (String l : this.ctx.effects.describe(d.id())) {
            fx.add("§7" + l.replaceFirst("^=\\s*", ""));
         }

         p.card(Material.NETHER_STAR, "§eЧто даёт", fx.isEmpty() ? List.of("§7Отдельных баффов нет.") : fx);
         List<String> themes = new ArrayList<>();
         for (String th : this.ctx.styles.themesFor(d.id())) {
            themes.add(StyleService.title(th));
         }

         if (themes.size() > 1) {
            p.card(Material.PAINTING, "§eСтили (" + themes.size() + ")", List.of("§7" + String.join(", ", themes), "§8Стиль выбирается перед стройкой: /build " + d.id()));
         }

         p.action(Material.BRICKS, "§aПостроить", pl -> pl.performCommand("build " + d.id()));
         p.personal = (pl, c) -> {
            List<String> l = new ArrayList<>();
            if (wonder) {
               for (StructureInstance si : c.structures.values()) {
                  if (si.def().id().equals(d.id()) && si.hp() > 0.0) {
                     Town wt = c.civ.town(si.town());
                     Civilization wc = wt == null ? null : c.civ.civOf(wt);
                     l.add("§6Построено: §f" + si.town() + (wc == null ? "" : " §7(" + wc.name() + ")"));
                  }
               }
            }

            Town t = this.town(pl);
            if (t == null) {
               l.add("§7Чтобы строить, нужен город.");
               return l;
            }

            long have = c.structures.values().stream().filter(si -> si.def().id().equals(d.id()) && si.town().equalsIgnoreCase(t.name())).count();
            if (have > 0) {
               l.add("§7В городе " + t.name() + ": §f" + have);
            }

            String why = c.buildRules.blocker(d, t, c.civ.civOf(t), this.me(pl), false);
            l.add(why == null ? "§aМожно строить в " + t.name() + "." : "§cНельзя в " + t.name() + ": " + why);
            return l;
         };
      }
   }

   // ------------------------------------------------------------------ строи

   private void governments() {
      for (Government g : Government.ALL) {
         WikiPage p = this.add(new WikiPage("gov/" + g.id(), "gov", g.name(), g.anarchy() ? Material.TNT : Material.GOLDEN_HELMET));
         p.keys(g.id());
         List<String> m = new ArrayList<>();
         m.add("§7Торговля §f" + mult(g.trade()) + "§7 · стратег. ресурсы §f" + mult(g.strategic()) + "§7 · коттеджи §f" + mult(g.cottage()));
         m.add("§7Содержание §f" + mult(g.upkeep()) + "§7 · рост §f" + mult(g.growth()) + "§7 · предел налога §f" + Math.round(g.maxTax() * 100.0) + "%");
         m.add("§7Культура §f" + mult(g.culture()) + "§7 · молоточки §f" + mult(g.hammers()) + "§7 · наука §f" + mult(g.beakers()));
         m.add("§7Торговый корабль §f" + mult(g.ship()) + "§7 · Карьер §f" + mult(g.quarry()) + "§7 · Дробилка §f" + mult(g.trommel()) + "§7 · износ кирок §f" + mult(g.pickWear()));
         p.card(p.icon, "§eМножители", m);
         List<String> pc = new ArrayList<>();
         if (g.pros() != null && !g.pros().isBlank()) {
            pc.add("§a+ " + g.pros());
         }

         if (g.cons() != null && !g.cons().isBlank()) {
            pc.add("§c− " + g.cons());
         }

         p.card(Material.PAPER, "§eОсобенности", pc);
         List<String> how = new ArrayList<>();
         if (g.anarchy()) {
            how.add("§7Временный строй при смене строя: 1 час на каждого жителя цивилизации.");
            how.add("§7С началом анархии налог и доля «в науку» сбрасываются до 0.");
         } else {
            String tid = this.techId(g.requireTech());
            how.add(tid == null ? "§7Доступен сразу." : "§7Нужна технология: §b" + this.ctx.research.name(tid));
            if (tid != null) {
               p.link("Технология: " + this.ctx.research.name(tid), "tech/" + tid);
            }

            how.add("§7Смена строя — через анархию (1 ч на жителя), Нотр-Дам — без анархии.");
         }

         p.card(Material.CLOCK, "§eКак перейти", how);
         p.link("Статья: строи и анархия", "article/governments");
         p.action(Material.GOLDEN_HELMET, "§eОкно строя", pl -> pl.performCommand("c gov"));
         p.personal = (pl, c) -> {
            Civilization civ = this.civ(pl);
            if (civ == null) {
               return List.of("§7Строй выбирает цивилизация — вступите в город.");
            }

            List<String> l = new ArrayList<>();
            if (civ.government().equals(g.id())) {
               l.add("§aЭто ваш строй.");
            } else if (g.id().equals(civ.pendingGovernment())) {
               l.add("§eВаша цивилизация переходит на этот строй: осталось " + c.gov.remaining(civ) + ".");
            }

            String tid = this.techId(g.requireTech());
            if (!g.anarchy() && tid != null && !civ.hasTech(tid)) {
               l.add("§cНужно изучить «" + this.ctx.research.name(tid) + "».");
            }

            return l;
         };
      }
   }

   // ------------------------------------------------------------------ нации, таланты, религии

   private void nations() {
      for (NationService.Nation n : NationService.ALL.values()) {
         WikiPage p = this.add(new WikiPage("nation/" + n.id(), "nation", n.name(), n.icon()));
         p.keys(n.id());
         List<String> fx = new ArrayList<>();
         for (String l : this.ctx.nations.effects(n)) {
            fx.add("§7• " + l);
         }

         p.card(n.icon(), "§eБонусы", fx);
         List<String> b = new ArrayList<>();
         for (String l : this.ctx.nations.buildings(n)) {
            b.add("§7• " + l);
         }

         p.card(Material.BRICKS, "§eНациональные постройки", b);
         for (String bid : n.buildings()) {
            if (this.ctx.catalog.containsKey(bid)) {
               p.link(this.ctx.catalog.get(bid).nameRu(), buildingId(bid));
            }
         }

         if (n.gov() != null) {
            p.link("Строй: " + this.ctx.gov.name(n.gov()), "gov/" + n.gov());
         }

         p.action(Material.WHITE_BANNER, "§eОкно нации", pl -> pl.performCommand("civ nation"));
         p.personal = (pl, c) -> {
            Civilization civ = this.civ(pl);
            if (civ == null) {
               return List.of("§7Нацию выбирает цивилизация.");
            }

            return n.id().equals(c.nations.of(civ)) ? List.of("§aЭто ваша нация.") : List.of();
         };
      }
   }

   private void talents() {
      for (int lv = 1; lv <= TalentService.LEVELS; lv++) {
         int level = lv;
         WikiPage p = this.add(new WikiPage("talent/" + lv, "talent", "Таланты " + lv + ": " + TalentService.LEVEL[lv - 1], Material.EXPERIENCE_BOTTLE));
         p.listLabel = lv + ". " + TalentService.LEVEL[lv - 1];
         List<String> l = new ArrayList<>();
         for (int ch = 1; ch <= TalentService.TEXT[lv - 1].length; ch++) {
            l.add("§f" + ch + ") §7" + TalentService.TEXT[lv - 1][ch - 1]);
         }

         p.card(Material.EXPERIENCE_BOTTLE, "§eВарианты (выбирается один)", l);
         p.link("Статья: таланты", "article/talents");
         p.action(Material.EXPERIENCE_BOTTLE, "§eОкно талантов", pl -> pl.performCommand("civ talent"));
         p.personal = (pl, c) -> {
            Civilization civ = this.civ(pl);
            if (civ == null) {
               return List.of();
            }

            for (int ch = 1; ch <= 3; ch++) {
               if (c.talents.has(civ, level, ch)) {
                  return List.of("§aВыбран вариант " + ch + ": §f" + TalentService.TEXT[level - 1][ch - 1]);
               }
            }

            return List.of("§7Этот уровень талантов ещё не выбран.");
         };
      }
   }

   private void religions() {
      for (ReligionService.Religion r : ReligionService.ALL.values()) {
         WikiPage p = this.add(new WikiPage("religion/" + r.id(), "religion", r.name(), Material.CANDLE));
         p.keys(r.id());
         p.card(Material.CANDLE, "§e" + r.name(), List.of("§7Условие: §f" + r.need(), "§7Даёт: §a" + r.buff()));
         p.link("Статья: религия", "article/religion");
         p.personal = (pl, c) -> {
            Civilization civ = this.civ(pl);
            ReligionService.Religion mine = civ == null ? null : c.religion.religionOf(civ);
            return mine != null && mine.id().equals(r.id()) ? List.of("§aРелигия вашей цивилизации.") : List.of();
         };
      }
   }

   // ------------------------------------------------------------------ технологии

   private void techs() {
      List<TechTree.Tech> all = new ArrayList<>(this.ctx.research.tree().all());
      for (TechTree.Tech t : all) {
         WikiPage p = this.add(new WikiPage("tech/" + t.id(), "tech", t.name(), t.wonder() ? Material.NETHER_STAR : Material.ENCHANTING_TABLE));
         p.keys(t.id());
         p.listHint = "эра " + t.era();
         p.listLabel = t.name() + " §8(эра " + t.era() + ")";
         p.card(p.icon, "§eСтоимость", List.of(
            "§7Эра §f" + t.era() + "§7 · пробирок §b" + Msg.num(t.beakers()) + "§7 · монет §6" + Msg.num(t.coins()),
            "§7Очки победы §f" + t.points(),
            "§8Цена растёт с числом городов цивилизации (+5%/+7,5% за город)."
         ));
         List<String> req = new ArrayList<>();
         for (String r : t.requires()) {
            req.add("§7• " + this.ctx.research.name(r));
            p.link("← " + this.ctx.research.name(r), "tech/" + r);
         }

         p.card(Material.PAPER, "§eТребования", req.isEmpty() ? List.of("§7Без требований.") : req);
         List<String> opens = new ArrayList<>();
         for (StructureDef d : this.ctx.catalog.values()) {
            CivContext.Stats st = this.ctx.stats(d.id());
            if (st != null && !BuildRules.REMOVED.contains(d.id()) && t.id().equals(this.techId(st.tech()))) {
               opens.add("§7• " + d.nameRu());
               p.link("Открывает: " + d.nameRu(), buildingId(d.id()));
            }
         }

         for (Government g : Government.ALL) {
            if (t.id().equals(this.techId(g.requireTech()))) {
               opens.add("§7• строй " + g.name());
               p.link("Строй: " + g.name(), "gov/" + g.id());
            }
         }

         for (TechTree.Tech next : all) {
            if (next.requires().contains(t.id())) {
               p.link("→ " + next.name(), "tech/" + next.id());
            }
         }

         p.card(Material.NETHER_STAR, "§eОткрывает", opens.isEmpty() ? List.of("§7Ведёт к следующим технологиям (кнопки ниже).") : opens);
         p.action(Material.ENCHANTING_TABLE, "§eДрево технологий", pl -> pl.performCommand("res tech"));
         p.personal = (pl, c) -> {
            Civilization civ = this.civ(pl);
            if (civ == null) {
               return List.of("§7Исследования ведёт цивилизация.");
            }

            if (civ.hasTech(t.id())) {
               return List.of("§aИзучено.");
            }

            List<String> l = new ArrayList<>();
            if (t.id().equals(civ.researching())) {
               l.add("§eИзучается: " + Msg.num(Math.round(civ.researchProgress())) + " / " + Msg.num(c.research.beakerCost(t, civ)) + " пробирок.");
            }

            l.add("§7Цена для вас: §b" + Msg.num(c.research.beakerCost(t, civ)) + "§7 пробирок, §6" + Msg.coins(c.research.coinCost(t, civ)));
            String why = c.research.blocker(t, civ);
            l.add(why == null ? "§aМожно начать." : "§c" + why);
            return l;
         };
      }
   }

   // ------------------------------------------------------------------ биомы и культура

   private void biomes() {
      WikiPage lv = this.add(new WikiPage("biome/levels", "biome", "Уровни культуры", Material.LECTERN));
      List<String> rows = new ArrayList<>();
      for (CultureLevels.Level l : this.ctx.cultureLevels.all()) {
         rows.add("§f" + l.level() + "§7 — от §d" + Msg.num(l.requiredCulture()) + "§7 культуры, радиус §f" + l.radiusChunks() + "§7 чанков");
      }

      lv.card(Material.LECTERN, "§eУровень → радиус культуры", rows);
      lv.link("Статья: культура и счастье", "article/culture-levels");
      lv.keys("культура", "радиус");
      for (String key : new java.util.TreeSet<>(this.ctx.biomes.biomes())) {
         BiomeYieldTable.Yield y = this.ctx.biomes.get(key);
         WikiPage p = this.add(new WikiPage("biome/" + key, "biome", biomeTitle(key), Material.GRASS_BLOCK));
         p.keys(key);
         p.card(Material.GRASS_BLOCK, "§eБаффы за чанк культуры в час", List.of(
            "§7Молоточки §c" + num(y.hammers()) + "§7 · рост §a" + num(y.growth()) + "§7 · наука §b" + num(y.beakers()),
            "§7Счастье §e" + num(y.happiness()) + "§7 · монеты §6" + num(y.coins())
         ));
         List<String> mobs = new ArrayList<>();
         Map<MobService.MobDef, Double> c = this.ctx.mobs.candidates(key, false);
         double total = c.values().stream().mapToDouble(Double::doubleValue).sum();
         c.forEach((d, w) -> {
            mobs.add("§7• " + d.name() + " §8" + num(100.0 * w / total) + "%");
            p.link("Моб: " + d.name().replaceAll("§.", ""), "mob/" + d.id());
         });
         p.card(Material.ZOMBIE_HEAD, "§eМобы", mobs.isEmpty() ? List.of("§7Кастомные мобы здесь не появляются.") : mobs);
         p.link("Уровни культуры", "biome/levels");
      }
   }

   static String biomeTitle(String key) {
      String s = key.replace('_', ' ');
      return s.isEmpty() ? key : Character.toUpperCase(s.charAt(0)) + s.substring(1);
   }

   // ------------------------------------------------------------------ торговля

   private void trade() {
      for (TradeService.Res r : TradeService.RES.values()) {
         WikiPage p = this.add(new WikiPage("trade/res/" + r.id(), "trade", r.name() + (r.strategic() ? " ★" : ""), Material.EMERALD));
         p.keys(r.id(), "торговый ресурс");
         p.listHint = "ресурс";
         List<String> l = new ArrayList<>();
         l.add("§7Доход §6" + Msg.coins(r.income()) + "§7/ч · территория §f" + (r.territory().contains("water") ? "вода" : "суша") + (r.strategic() ? "§7 · §eстратегический" : ""));
         String b = this.ctx.catalog.containsKey(r.building()) ? this.ctx.catalog.get(r.building()).nameRu() : r.building();
         l.add("§7Добывает: §f" + b);
         if (this.ctx.catalog.containsKey(r.building())) {
            p.link("Здание: " + b, buildingId(r.building()));
         }

         List<String> names = new ArrayList<>();
         for (String bf : r.buffs()) {
            String n = TradeService.BUFFS.getOrDefault(bf, bf);
            names.add(n);
            p.link("Бафф: " + n, "trade/buff/" + bf);
         }

         l.add("§7Баффы: §a" + String.join(", ", names));
         p.card(Material.EMERALD, "§e" + r.name(), l);
         p.link("Статья: торговля", "article/trade");
         p.personal = (pl, c) -> {
            Town t = this.town(pl);
            return t != null && c.trade.count(t, r.id()) > 0 ? List.of("§aЕсть у города " + t.name() + ".") : List.of();
         };
      }

      for (Map.Entry<String, String> e : TradeService.BUFFS.entrySet()) {
         WikiPage p = this.add(new WikiPage("trade/buff/" + e.getKey(), "trade", e.getValue(), Material.GLOWSTONE_DUST));
         p.keys(e.getKey(), "торговый бафф");
         p.listHint = "бафф";
         String desc = this.articles.tableRows.get(e.getValue());
         List<String> from = new ArrayList<>();
         for (TradeService.Res r : TradeService.RES.values()) {
            if (r.buffs().contains(e.getKey())) {
               from.add(r.name());
               p.link("Ресурс: " + r.name(), "trade/res/" + r.id());
            }
         }

         p.card(Material.GLOWSTONE_DUST, "§e" + e.getValue(), List.of(
            "§7" + (desc == null ? "Описание — в статье «Торговля»." : desc.replaceAll("\\*\\*", "")),
            "§7Дают: §f" + (from.isEmpty() ? "—" : String.join(", ", from))
         ));
         p.link("Статья: торговля", "article/trade");
         p.personal = (pl, c) -> {
            Town t = this.town(pl);
            return t != null && c.trade.buff(t, e.getKey()) > 0 ? List.of("§aДействует в городе " + t.name() + ".") : List.of();
         };
      }
   }

   // ------------------------------------------------------------------ мобы и боссы

   private String itemName(MobService.Drop d) {
      if (d.item() != null) {
         ItemDef def = this.ctx.items.catalog().get(d.item());
         return def == null ? d.item() : def.name();
      }

      return d.vanilla() == null ? "?" : d.vanilla().name().toLowerCase(Locale.ROOT).replace('_', ' ');
   }

   private void mobs() {
      for (MobService.MobDef m : this.ctx.mobs.all().values()) {
         WikiPage p = this.add(new WikiPage("mob/" + m.id(), "mob", m.name().replaceAll("§.", ""), Material.ZOMBIE_HEAD));
         p.keys(m.id(), m.family(), m.tier());
         p.listHint = m.family();
         p.card(Material.ZOMBIE_HEAD, "§eХарактеристики", List.of(
            "§7Модель §f" + m.type().name().toLowerCase(Locale.ROOT) + "§7 · уровень §f" + m.tier(),
            "§7Здоровье §c" + num(m.health()) + "§7 · урон §c" + (m.damage() < 0 ? "—" : num(m.damage())) + "§7 · броня §f" + num(m.armor()) + "§7 · скорость §f" + num(m.speed()),
            "§7Опыт §a" + m.xpMin() + "–" + m.xpMax()
         ));
         List<String> where = new ArrayList<>();
         if (m.biomes().isEmpty()) {
            where.add(m.id().equals("rat") ? "§7Только в подземелье (Канализация)." : "§7Сам не появляется (рождается от других мобов или в подземелье).");
         } else {
            m.biomes().forEach((b, w) -> {
               double total = this.ctx.mobs.candidates(b, m.water()).values().stream().mapToDouble(Double::doubleValue).sum();
               where.add("§7• " + biomeTitle(b) + " §8" + (total > 0 ? num(100.0 * w / total) + "%" : ""));
               p.link("Биом: " + biomeTitle(b), "biome/" + b);
            });
         }

         p.card(Material.GRASS_BLOCK, "§eГде появляется", where);
         List<String> drops = new ArrayList<>();
         for (MobService.Drop d : m.drops()) {
            drops.add("§7• " + this.itemName(d) + " §8" + num(d.chance() * 100.0) + "%");
         }

         p.card(Material.CHEST, "§eЛут (каждая строка бросается отдельно)", drops.isEmpty() ? List.of("§7Нет.") : drops);
         if (m.split() != null && this.ctx.mobs.def(m.split()) != null) {
            p.link("Рождает при ударе: " + this.ctx.mobs.def(m.split()).name().replaceAll("§.", ""), "mob/" + m.split());
         }

         p.personal = (pl, c) -> {
            String b = pl.getLocation().getBlock().getBiome().key().value();
            return m.biomes().containsKey(b) ? List.of("§aВстречается в биоме под вами.") : List.of();
         };
      }

      for (BossService.Def b : this.ctx.bosses.all().values()) {
         WikiPage p = this.add(new WikiPage("mob/boss/" + b.id(), "mob", b.mob().name().replaceAll("§.", ""), Material.WITHER_SKELETON_SKULL));
         p.keys(b.id(), "босс");
         p.listHint = "мировой босс";
         p.card(Material.WITHER_SKELETON_SKULL, "§eМировой босс", List.of(
            "§7Здоровье §c" + num(b.mob().health()) + "§7 · урон §c" + (b.mob().damage() < 0 ? "—" : num(b.mob().damage())),
            b.arena() ? "§7Сражение на арене (вход через Портал)." : "§7Появляется раз в §f" + Msg.duration(b.intervalMs()) + "§7, живёт §f" + Msg.duration(b.lifetimeMs()),
            "§7Награда: §6" + Msg.coins(b.coinsBase()) + "§7 + §6" + Msg.coins(b.coinsPerEra()) + "§7 за эру"
         ));
      }
   }
}
