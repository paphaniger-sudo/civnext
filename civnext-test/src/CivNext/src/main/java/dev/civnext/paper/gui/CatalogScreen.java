package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.BuildRules;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class CatalogScreen {
   private static final int PAGE = 10;
   private final CivContext ctx;

   public CatalogScreen(CivContext ctx) {
      this.ctx = ctx;
   }

   public void open(Player p, Town t) {
      this.open(p, t, "all", 0, null);
   }

   public void open(Player p, Town t, String category, Consumer<Player> back) {
      this.open(p, t, category, 0, back);
   }

   public void open(Player p, Town t, String category, int page, Consumer<Player> back) {
      {
         Resident me = this.ctx.civ.resident(p);
         Civilization c = t == null ? null : this.ctx.civ.civOf(t);
         boolean builder = t != null && this.ctx.civ.ownsOrManages(me, t);
         List<StructureDef> list = new ArrayList<>();

         for (StructureDef d : this.ctx.catalog.values()) {
            if (BuildRules.inCatalog(d.id()) && (category.equals("all") || d.category().equals(category))) {
               list.add(d);
            }
         }

         Screen s = new Screen((builder ? "§aПостроить" : "§6Здания и чудеса") + " §8· §f" + StructureIcons.categoryName(category)).columns(2).width(340);
         s.text(
            builder
               ? "§7Казна города §6"
                  + Msg.coins(t.treasury())
                  + "§7. §aЗелёные§7 можно строить сейчас, §eжёлтые§7 — не хватает денег, §8серые§7 — нельзя (наведите — почему)."
               : "§7Справочник: цена, требования и баффы каждой постройки. Наведите на кнопку."
         );
         int pages = UiKit.pages(list.size(), 10);
         int pg = Math.min(page, pages - 1);

         for (StructureDef d : UiKit.slice(list, pg, 10)) {
            CivContext.Stats st = this.ctx.stats(d.id());
            double cost = st == null ? 0.0 : st.cost();
            String why = builder ? this.ctx.buildRules.blocker(d, t, c, me, false) : null;
            boolean can = builder && why == null;
            boolean rich = builder && t.treasury() >= cost;
            StringBuilder tip = new StringBuilder("§7" + StructureIcons.categoryName(d.category()) + " · размер §f" + d.footprint());
            tip.append("\n§7Цена §6").append(Msg.coins(cost)).append("§7 · §c").append(Msg.num(this.ctx.construction.hammersFor(d))).append(" молоточков");
            if (st != null && st.upkeep() > 0.0) {
               tip.append("\n§7Содержание §c").append(Msg.coins(st.upkeep())).append("§7/сутки");
            }

            if (st != null && !st.tech().isEmpty()) {
               tip.append("\n§7Технология: §f").append(st.tech());
            }

            if (st != null && !st.requires().isEmpty()) {
               tip.append("\n§7Нужно здание: §f").append(st.requires());
            }

            if (st != null && st.limit() > 0) {
               tip.append("\n§7Лимит: §f").append(st.limit()).append(st.limitScope().equals("civ") ? " на цивилизацию" : " на город");
            }

            List<String> fx = this.ctx.effects.describe(d.id());
            if (!fx.isEmpty()) {
               tip.append("\n§eЧто даёт:");

               for (String x : fx) {
                  tip.append("\n ").append(x);
               }
            }

            String color = !builder ? "§f" : (can && rich ? "§a" : (can ? "§e" : "§8"));
            if (builder) {
               tip.append(can && rich ? "\n§aМожно строить — клик покажет превью." : (can ? "\n§eНе хватает денег в казне." : "\n§c" + why));
            }

            Material icon = StructureIcons.of(d.id(), d.category(), d.wonder());
            s.button(icon, color + d.nameRu(), tip.toString(), can ? x -> x.performCommand("build " + d.id()) : x -> this.detail(x, t, d, category, page, back));
         }

         int idx = 0;

         for (int i = 0; i < StructureIcons.CATEGORIES.length; i++) {
            if (StructureIcons.CATEGORIES[i].equals(category)) {
               idx = i;
            }
         }

         String nextCat = StructureIcons.CATEGORIES[(idx + 1) % StructureIcons.CATEGORIES.length];
         String prevCat = StructureIcons.CATEGORIES[(idx + StructureIcons.CATEGORIES.length - 1) % StructureIcons.CATEGORIES.length];
         s.button(Material.HOPPER, "§e◀ " + StructureIcons.categoryName(prevCat), "§7Предыдущая категория", x -> this.open(x, t, prevCat, 0, back));
         s.button(Material.HOPPER, "§e" + StructureIcons.categoryName(nextCat) + " ▶", "§7Следующая категория", x -> this.open(x, t, nextCat, 0, back));
         this.ctx.wiki.help(s, "sec:building:0");
         UiKit.pager(s, pg, pages, np -> this.open(p, t, category, np, back));
         Consumer<Player> b = back != null ? back : (t != null ? x -> this.ctx.screens.town().overview(x, t) : null);
         if (b != null) {
            s.back("Назад", b);
         }

         s.show(p);
      }
   }

   void detailPublic(Player p, Town t, StructureDef d, Consumer<Player> back) {
      this.detail(p, t, d, "all", 0, back);
   }

   private void detail(Player p, Town t, StructureDef d, String category, int page, Consumer<Player> back) {
      CivContext.Stats st = this.ctx.stats(d.id());
      Resident me = this.ctx.civ.resident(p);
      Civilization c = t == null ? null : this.ctx.civ.civOf(t);
      List<String> l = new ArrayList<>();
      l.add("§7" + StructureIcons.categoryName(d.category()) + " · размер §f" + d.footprint());
      if (st != null) {
         l.add(
            "§7Цена §6"
               + Msg.coins(st.cost())
               + "§7 · §c"
               + Msg.num(this.ctx.construction.hammersFor(d))
               + " молоточков"
               + (st.upkeep() > 0.0 ? "§7 · содержание §c" + Msg.coins(st.upkeep()) + "§7/сутки" : "")
         );
         if (!st.tech().isEmpty()) {
            l.add("§7Технология: §f" + st.tech());
         }

         if (!st.requires().isEmpty()) {
            l.add("§7Нужно здание: §f" + st.requires());
         }
      }

      if (t != null && this.ctx.civ.ownsOrManages(me, t)) {
         String why = this.ctx.buildRules.blocker(d, t, c, me, true);
         l.add(why == null ? "§aМожно строить." : "§cСейчас нельзя: " + why);
      }

      Screen s = new Screen("§f" + d.nameRu()).columns(1);
      s.card(StructureIcons.of(d.id(), d.category(), d.wonder()), "§f§l" + d.nameRu(), l);
      List<String> fx = this.ctx.effects.describe(d.id());
      s.header("Что даёт");
      s.text(fx.isEmpty() ? List.of("§7Пассивных баффов нет — здание работает своими функциями.") : fx);
      this.ctx.wiki.help(s, dev.civnext.paper.wiki.WikiService.buildingPage(d.id()));
      s.back("К каталогу", x -> this.open(x, t, category, page, back)).show(p);
   }
}
