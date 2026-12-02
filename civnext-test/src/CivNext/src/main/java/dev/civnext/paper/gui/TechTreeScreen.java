package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Дерево технологий без клиентского мода — окно-диалог по эрам. Внутри эры технологии идут «ступенями»:
 * сначала те, что опираются только на прошлые эры, потом зависящие от них. У каждой — статус, цена,
 * что нужно и что она открывает; клик по доступной — подтверждение исследования.
 */
public final class TechTreeScreen {
   private final CivContext ctx;

   public TechTreeScreen(CivContext ctx) {
      this.ctx = ctx;
   }

   /** Открыть на эре, в которой сейчас цивилизация (или на эре текущего исследования). */
   public void open(Player p, Civilization c) {
      if (!this.ctx.researchActions.guiAllowed(p)) {
         this.ctx.researchActions.blockedWindow(p, c);
         return;
      }

      // с ресурспаком — своё окно древа (TechTreeGui, графика ресурспака), без него — это окно на ванильных кнопках
      // с клиентским модом «CivNext Tree» — экран мода (TechChest.open сам отправит туда)
      if (PackHud.hasPack(p) || this.ctx.treeMod.has(p)) {
         this.ctx.techGui.open(p, c);
         return;
      }

      this.ctx.treeMod.hint(p);

      TechTree.Tech cur = c.researching() == null ? null : this.ctx.research.tree().get(c.researching());
      this.open(p, c, cur != null ? cur.era() : this.ctx.research.era(c));
   }

   public void open(Player p, Civilization c, int era) {
      if (!this.ctx.researchActions.guiAllowed(p)) {
         this.ctx.researchActions.blockedWindow(p, c);
         return;
      }

      TechTree tr = this.ctx.research.tree();
      List<Integer> eras = new ArrayList<>(new TreeSet<>(tr.all().stream().map(TechTree.Tech::era).toList()));
      if (eras.isEmpty()) {
         new Screen("§bТехнологии").text("§7Дерево технологий пусто.").show(p);
         return;
      }

      int idx = Math.max(0, eras.indexOf(era));
      int shown = eras.get(idx);
      Resident me = this.ctx.civ.resident(p);
      boolean canStart = Roles.can(this.ctx.civ.roles(me), Roles.Action.CIV_RESEARCH);
      Map<String, List<String>> opens = new HashMap<>();

      for (TechTree.Tech t : tr.all()) {
         for (String req : t.requires()) {
            opens.computeIfAbsent(req, k -> new ArrayList<>()).add(t.name());
         }
      }

      List<TechTree.Tech> list = new ArrayList<>(tr.all().stream().filter(t -> t.era() == shown).toList());
      Map<String, Integer> depth = new HashMap<>();
      list.sort(Comparator.<TechTree.Tech>comparingInt(t -> this.depth(tr, t, shown, depth)).thenComparing(TechTree.Tech::name));
      int learnedHere = (int)list.stream().filter(t -> c.hasTech(t.id())).count();
      TechTree.Tech cur = c.researching() == null ? null : tr.get(c.researching());
      Screen s = new Screen("§bДерево технологий §8· §f" + tr.eraName(shown) + " §8(" + (idx + 1) + "/" + eras.size() + ")").columns(3).width(420);
      s.text(
         "§7Изучено в эре: §f" + learnedHere + "/" + list.size() + "§7 · всего §f" + c.techs().size() + "/" + tr.all().size(),
         cur == null
            ? "§7Сейчас ничего не исследуется."
            : "§7Исследуется: §b" + cur.name() + " §7" + UiKit.bar(c.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(cur, c)), 10, "§b") + " §7~" + this.ctx.research.eta(c),
         "§7Казна §6" + Msg.coins(c.treasury()) + "§7 · наука §b" + Msg.num(this.ctx.research.beakersPerHour(c)) + "/ч"
            + (canStart ? "" : "\n§8Начинают исследования лидер и советники."),
         "§a✔ изучено  §b⏳ идёт  §fдоступно  §8закрыто"
      );
      for (TechTree.Tech t : list) {
         // ступень дерева внутри эры видна по стрелкам в подписи: › — опирается на технологию этой же эры
         int d = this.depth(tr, t, shown, depth);
         boolean learned = c.hasTech(t.id());
         boolean current = t.id().equals(c.researching());
         String why = learned || current ? null : this.ctx.research.blocker(t, c);
         Material icon = learned
            ? Material.ENCHANTED_BOOK
            : (current ? Material.EXPERIENCE_BOTTLE : (why != null ? Material.GRAY_DYE : (t.wonder() ? Material.NETHER_STAR : Material.BOOK)));
         StringBuilder tip = new StringBuilder("§7" + tr.eraName(t.era()) + (t.wonder() ? " §6· открывает чудо света" : ""));
         if (learned) {
            tip.append("\n§aИзучено");
         } else {
            tip.append("\n§7Цена: §6").append(Msg.coins(this.ctx.research.coinCost(t, c))).append("§7 и §b").append(Msg.num(this.ctx.research.beakerCost(t, c))).append(" науки");
            if (current) {
               tip.append("\n§bИдёт исследование, осталось ~").append(this.ctx.research.eta(c));
            } else if (why != null) {
               tip.append("\n§c").append(why);
            } else if (canStart) {
               tip.append("\n§eКлик — начать исследование");
            }
         }

         if (!t.requires().isEmpty()) {
            tip.append("\n§8Нужно: ");
            List<String> req = new ArrayList<>();

            for (String r : t.requires()) {
               req.add((c.hasTech(r) ? "§a" : "§c") + this.ctx.research.name(r) + "§8");
            }

            tip.append(String.join(", ", req));
         }

         List<String> next = opens.getOrDefault(t.id(), List.of());
         if (!next.isEmpty()) {
            tip.append("\n§8Открывает: §7").append(String.join(", ", next.size() > 6 ? next.subList(0, 6) : next)).append(next.size() > 6 ? "…" : "");
         }

         String arrow = d == 0 ? "" : "§8" + "›".repeat(Math.min(3, d)) + " ";
         String label = arrow + (learned ? "§a✔ " : (current ? "§b⏳ " : (why != null ? "§8" : "§f"))) + t.name();
         boolean clickable = !learned && !current && why == null && canStart;
         s.button(icon, label, tip.toString(), clickable ? x -> this.confirm(x, c, t) : null);
      }

      if (idx > 0) {
         int prev = eras.get(idx - 1);
         s.button(Material.ARROW, "§e◀ " + tr.eraName(prev), "§7Предыдущая эра", x -> this.open(x, c, prev));
      }

      if (idx + 1 < eras.size()) {
         int next = eras.get(idx + 1);
         s.button(Material.ARROW, "§e" + tr.eraName(next) + " ▶", "§7Следующая эра", x -> this.open(x, c, next));
      }

      s.button(Material.HOPPER, "§7Списком", "§7Все технологии списком с фильтром", x -> this.ctx.screens.civ().techs(x, c, 0));
      this.ctx.wiki.help(s, "sec:tech:0");
      s.back("К цивилизации", x -> this.ctx.screens.civ().overview(x, c)).show(p);
   }

   private void confirm(Player p, Civilization c, TechTree.Tech t) {
      new Screen("§bИсследовать «" + t.name() + "»?")
         .text(
            "§7Цена: §6" + Msg.coins(this.ctx.research.coinCost(t, c)) + "§7 из казны, §b" + Msg.num(this.ctx.research.beakerCost(t, c)) + " науки",
            c.researching() != null ? "§eТекущее исследование будет брошено, деньги за него не вернутся." : ""
         )
         .button(Material.LIME_DYE, "§aНачать", pl -> {
            this.ctx.research.start(c, t);
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.open(pl, c, t.era()));
         })
         .back("К дереву", pl -> this.open(pl, c, t.era()))
         .show(p);
   }

   /** Глубина технологии внутри своей эры: 0 — зависит только от прошлых эр. */
   private int depth(TechTree tr, TechTree.Tech t, int era, Map<String, Integer> memo) {
      Integer m = memo.get(t.id());
      if (m != null) {
         return m;
      }

      memo.put(t.id(), 0);
      int d = 0;

      for (String r : t.requires()) {
         TechTree.Tech rt = tr.get(r);
         if (rt != null && rt.era() == era) {
            d = Math.max(d, this.depth(tr, rt, era, memo) + 1);
         }
      }

      memo.put(t.id(), d);
      return d;
   }
}
