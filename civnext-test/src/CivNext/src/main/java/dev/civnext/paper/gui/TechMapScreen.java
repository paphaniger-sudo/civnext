package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.entity.Player;

/**
 * Карта технологий — своё окно без ванильных кнопок-плиток: всё нарисовано плашками шрифта панели (DialogKit) и кликается
 * прямо в тексте. Сверху — текущее исследование, под ним — карточка выбранной технологии с кнопкой «Начать», дальше вкладки
 * эр и сетка узлов эры по ступеням (сначала опирающиеся на прошлые эры, потом на технологии этой эры). Цвет узла — статус:
 * зелёный изучено, синий идёт, золотой доступно, тёмный закрыто. Ванильная кнопка одна — «Закрыть».
 * Ширина 420 px: окно помещается и при GUI 480 px (авто-масштаб на 1080p).
 */
public final class TechMapScreen {
   static final int W = 420;
   static final int GAP = 6;
   static final int COLS = 3;
   static final int LEARNED = 0x3E8E55;
   static final int CURRENT = 0x2F7FB8;
   static final int AVAILABLE = 0x9C7A2A;
   static final int LOCKED = 0x2A2C30;
   static final int SELECTED = 0xF2C14E;
   static final int TAB = 0x3A3F47;
   private static final ClickCallback.Options ONCE_PER_VIEW = ClickCallback.Options.builder()
      .uses(ClickCallback.UNLIMITED_USES)
      .lifetime(Duration.ofMinutes(30))
      .build();
   private final CivContext ctx;

   public TechMapScreen(CivContext ctx) {
      this.ctx = ctx;
   }

   /** Открыть на эре текущего исследования (или эре цивилизации), выбрана текущая или первая доступная технология. */
   public void open(Player p, Civilization c) {
      TechTree.Tech cur = c.researching() == null ? null : this.ctx.research.tree().get(c.researching());
      this.open(p, c, cur != null ? cur.era() : this.ctx.research.era(c), cur == null ? null : cur.id(), false);
   }

   public void open(Player p, Civilization c, int era, String selectedId, boolean confirm) {
      TechTree tr = this.ctx.research.tree();
      List<Integer> eras = new ArrayList<>(new TreeSet<>(tr.all().stream().map(TechTree.Tech::era).toList()));
      if (eras.isEmpty()) {
         Ui.notice(p, "§bТехнологии", List.of("§7Дерево технологий пусто."), null);
         return;
      }

      int shown = eras.contains(era) ? era : eras.get(0);
      Resident me = this.ctx.civ.resident(p);
      boolean canStart = Roles.can(this.ctx.civ.roles(me), Roles.Action.CIV_RESEARCH);
      List<TechTree.Tech> list = new ArrayList<>(tr.all().stream().filter(t -> t.era() == shown).toList());
      Map<String, Integer> memo = new HashMap<>();
      list.sort(Comparator.<TechTree.Tech>comparingInt(t -> depth(tr, t, shown, memo)).thenComparing(TechTree.Tech::name));
      TechTree.Tech sel = selectedId == null ? null : tr.get(selectedId);
      if (sel == null || sel.era() != shown) {
         sel = list.stream().filter(t -> !c.hasTech(t.id()) && this.ctx.research.blocker(t, c) == null).findFirst().orElse(list.isEmpty() ? null : list.get(0));
      }

      List<DialogBody> bodies = new ArrayList<>();
      bodies.add(this.header(c).body());
      if (sel != null) {
         bodies.add(this.details(c, sel, canStart, confirm).body());
      }

      bodies.add(this.tabs(c, tr, eras, shown, sel).body());
      bodies.add(this.map(c, tr, list, shown, sel, memo).body());
      Component title = DialogKit.title("§bТехнологии §8· §f" + c.name(), DialogKit.hudIcon("flask"), DialogKit.hudIconAdvance("flask"));
      ActionButton close = ActionButton.builder(DialogKit.text("§7Закрыть")).width(150).build();
      Dialog d = Dialog.create(
         f -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)f.empty())
            .base(
               DialogBase.builder(title)
                  .externalTitle(Component.text("Технологии"))
                  .canCloseWithEscape(true)
                  .pause(false)
                  .body(bodies)
                  .afterAction(DialogAfterAction.CLOSE)
                  .build()
            )
            .type(DialogType.notice(close))
      );
      p.showDialog(d);
   }

   // ------------------------------------------------------------------ панели

   /** Шапка: что исследуется (полоса, процент, время), казна, наука в час, сколько изучено; «← К цивилизации». */
   private DialogKit.Panel header(Civilization c) {
      TechTree tr = this.ctx.research.tree();
      DialogKit.Panel p = new DialogKit.Panel(W);
      TechTree.Tech cur = c.researching() == null ? null : tr.get(c.researching());
      if (cur == null) {
         p.raw(o -> {
            o.component(DialogKit.hudIcon("flask"), DialogKit.hudIconAdvance("flask"));
            o.move(4);
            text(o, "§7Сейчас ничего не исследуется — выберите технологию на карте ниже.");
         });
      } else {
         double f = c.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(cur, c));
         p.raw(o -> {
            o.component(DialogKit.hudIcon("flask"), DialogKit.hudIconAdvance("flask"));
            o.move(4);
            text(o, "§b" + cur.name());
            o.move(6);
            int bw = 110;
            int bx = o.x;
            o.segments(HudGlyphs.TRACK, bw, 0xFFFFFF);
            o.to(bx);
            int fill = (int)Math.round(Math.max(0.0, Math.min(1.0, f)) * bw);
            if (fill > 0) {
               o.segments(HudGlyphs.FILL, fill, 0x6FD3FF);
            }

            o.to(bx + bw + 5);
            text(o, "§f" + Math.round(f * 100.0) + "% §7~" + this.ctx.research.eta(c));
         });
      }

      p.raw(o -> {
         text(o, "§7Казна §6" + Msg.coins(c.treasury()) + " §7· наука §b" + Msg.num(this.ctx.research.beakersPerHour(c)) + "/ч §7· изучено §f" + c.techs().size() + "/" + tr.all().size());
      });
      p.raw(o -> pill(o, o.x, 130, TAB, "§f← К цивилизации", click(x -> this.ctx.screens.civ().overview(x, c)), hover("§7Окно цивилизации")));
      return p;
   }

   /** Карточка выбранной технологии: статус, цена, что нужно и что открывает, кнопка «Начать» (с подтверждением, если что-то уже идёт). */
   private DialogKit.Panel details(Civilization c, TechTree.Tech t, boolean canStart, boolean confirm) {
      TechTree tr = this.ctx.research.tree();
      boolean learned = c.hasTech(t.id());
      boolean current = t.id().equals(c.researching());
      String why = learned || current ? null : this.ctx.research.blocker(t, c);
      DialogKit.Panel p = new DialogKit.Panel(W);
      int color = learned ? LEARNED : (current ? CURRENT : (why == null ? AVAILABLE : LOCKED));
      p.raw(o -> {
         pill(o, o.x, Math.min(W - 2 * DialogKit.PAD, Math.max(150, DialogKit.width(DialogKit.parse(t.name(), DialogKit.TEXT)) + 30)), color, "§f" + mark(learned, current, why) + t.name(), null, null);
      });
      p.blank();
      p.text(
         "§7" + tr.eraName(t.era())
            + (t.wonder() ? " §6· открывает чудо света" : "")
            + " §8· §7"
            + (learned ? "§aизучено" : (current ? "§bисследуется, осталось ~" + this.ctx.research.eta(c) : (why == null ? "§eдоступно" : "§8закрыто")))
      );
      if (!learned) {
         p.text("§7Цена: §6" + Msg.coins(this.ctx.research.coinCost(t, c)) + " §7и §b" + Msg.num(this.ctx.research.beakerCost(t, c)) + " науки");
      }

      if (!t.requires().isEmpty()) {
         List<String> req = new ArrayList<>();
         for (String r : t.requires()) {
            req.add((c.hasTech(r) ? "§a✔ " : "§c● ") + this.ctx.research.name(r));
         }

         p.text("§7Нужно: " + String.join("§7, ", req));
      }

      List<String> opens = new ArrayList<>();
      for (TechTree.Tech o : tr.all()) {
         if (o.requires().contains(t.id())) {
            opens.add(o.name());
         }
      }

      if (!opens.isEmpty()) {
         p.text("§7Открывает: §f" + String.join("§7, §f", opens.size() > 6 ? opens.subList(0, 6) : opens) + (opens.size() > 6 ? "§7…" : ""));
      }

      if (!learned && !current) {
         p.blank();
         if (why != null) {
            p.text("§c" + why);
         } else if (!canStart) {
            p.text("§8Начинают исследования лидер и советники.");
         } else if (confirm) {
            TechTree.Tech cur = tr.get(c.researching());
            p.text("§eСейчас идёт «" + (cur == null ? c.researching() : cur.name()) + "» — оно будет брошено, деньги не вернутся.");
            p.raw(o -> {
               int x0 = o.x;
               pill(o, x0, 150, LEARNED, "§f✔ Да, начать", click(x -> this.start(x, c, t)), hover("§7Начать «" + t.name() + "»"));
               pill(o, x0 + 150 + GAP, 110, TAB, "§7Отмена", click(x -> this.open(x, c, t.era(), t.id(), false)), null);
            });
         } else {
            p.raw(o -> pill(o, o.x, 190, SELECTED, "§0▶ Начать исследование", click(x -> {
               if (c.researching() != null && !c.researching().equals(t.id())) {
                  this.open(x, c, t.era(), t.id(), true);
               } else {
                  this.start(x, c, t);
               }
            }), hover("§7Цена спишется из казны цивилизации")));
         }
      }

      return p;
   }

   /** Вкладки эр: «Название изучено/всего»; текущая — золотая, полностью изученная — зелёная. */
   private DialogKit.Panel tabs(Civilization c, TechTree tr, List<Integer> eras, int shown, TechTree.Tech sel) {
      DialogKit.Panel p = new DialogKit.Panel(W);
      int inner = W - 2 * DialogKit.PAD;
      List<int[]> row = new ArrayList<>();
      List<List<int[]>> rows = new ArrayList<>();
      int used = 0;

      for (int e : eras) {
         int w = DialogKit.width(DialogKit.parse(this.tabLabel(c, tr, e), DialogKit.TEXT)) + 14;
         if (used + w > inner && !row.isEmpty()) {
            rows.add(row);
            row = new ArrayList<>();
            used = 0;
         }

         row.add(new int[]{e, w});
         used += w + GAP;
      }

      rows.add(row);

      for (int i = 0; i < rows.size(); i++) {
         List<int[]> r = rows.get(i);
         if (i > 0) {
            p.blank();
         }

         p.raw(o -> {
            int x = o.x;
            for (int[] e : r) {
               int era = e[0];
               long done = tr.all().stream().filter(t -> t.era() == era && c.hasTech(t.id())).count();
               long all = tr.all().stream().filter(t -> t.era() == era).count();
               int color = era == shown ? SELECTED : (done == all ? LEARNED : TAB);
               String label = (era == shown ? "§0" : "§f") + this.tabLabel(c, tr, era);
               pill(o, x, e[1], color, label, era == shown ? null : click(pl -> this.open(pl, c, era, null, false)), hover("§7Открыть эру «" + tr.eraName(era) + "»"));
               x += e[1] + GAP;
            }
         });
      }

      return p;
   }

   private String tabLabel(Civilization c, TechTree tr, int era) {
      long done = tr.all().stream().filter(t -> t.era() == era && c.hasTech(t.id())).count();
      long all = tr.all().stream().filter(t -> t.era() == era).count();
      return tr.eraName(era) + " " + done + "/" + all;
   }

   /** Сетка узлов эры по ступеням: по 3 в ряд, между рядами — просвет; клик — выбрать технологию (карточка сверху). */
   private DialogKit.Panel map(Civilization c, TechTree tr, List<TechTree.Tech> list, int era, TechTree.Tech sel, Map<String, Integer> memo) {
      DialogKit.Panel p = new DialogKit.Panel(W);
      int inner = W - 2 * DialogKit.PAD;
      int nodeW = (inner - (COLS - 1) * GAP) / COLS;
      p.head(tr.eraName(era));
      int lastDepth = -1;
      List<TechTree.Tech> stage = new ArrayList<>();

      for (int i = 0; i <= list.size(); i++) {
         TechTree.Tech t = i < list.size() ? list.get(i) : null;
         int d = t == null ? -2 : depth(tr, t, era, memo);
         if (d != lastDepth && !stage.isEmpty()) {
            p.text("§8" + (lastDepth == 0 ? "Ступень 1 — опирается на прошлые эры" : "Ступень " + (lastDepth + 1) + " — после технологий ступени " + lastDepth));
            for (int k = 0; k < stage.size(); k += COLS) {
               List<TechTree.Tech> chunk = stage.subList(k, Math.min(stage.size(), k + COLS));
               p.blank();
               p.raw(o -> {
                  int x = o.x;
                  for (TechTree.Tech n : chunk) {
                     this.node(o, x, nodeW, c, n, sel);
                     x += nodeW + GAP;
                  }
               });
            }

            p.blank();
            stage.clear();
         }

         if (t != null) {
            stage.add(t);
            lastDepth = d;
         }
      }

      p.text("§a● §7изучено  §b● §7идёт  §6● §7доступно  §8● §7закрыто  §8· клик — подробности");
      return p;
   }

   private void node(DialogKit.Emit o, int x, int w, Civilization c, TechTree.Tech t, TechTree.Tech sel) {
      boolean learned = c.hasTech(t.id());
      boolean current = t.id().equals(c.researching());
      String why = learned || current ? null : this.ctx.research.blocker(t, c);
      boolean selected = sel != null && sel.id().equals(t.id());
      int color = selected ? SELECTED : (learned ? LEARNED : (current ? CURRENT : (why == null ? AVAILABLE : LOCKED)));
      String text = (selected ? "§0" : (why != null && !learned && !current ? "§7" : "§f")) + mark(learned, current, why) + t.name();
      StringBuilder tip = new StringBuilder("§f" + t.name() + "\n§7" + (learned ? "изучено" : (current ? "исследуется" : (why == null ? "доступно" : why))));
      if (!learned) {
         tip.append("\n§7Цена: §6").append(Msg.coins(this.ctx.research.coinCost(t, c))).append(" §7и §b").append(Msg.num(this.ctx.research.beakerCost(t, c)));
      }

      tip.append("\n§eКлик — подробности");
      pill(o, x, w, color, text, click(pl -> this.open(pl, c, t.era(), t.id(), false)), hover(tip.toString()));
   }

   private void start(Player p, Civilization c, TechTree.Tech t) {
      try {
         this.ctx.research.start(c, t);
         Msg.ok(p, "Исследование «" + t.name() + "» начато.");
      } catch (Msg.Fail f) {
         Msg.err(p, f.getMessage());
      }

      this.open(p, c, t.era(), t.id(), false);
   }

   // ------------------------------------------------------------------ рисование

   private static String mark(boolean learned, boolean current, String why) {
      return learned ? "✔ " : (current ? "⏳ " : (why == null ? "★ " : ""));
   }

   /** Плашка HUD шириной w от x с текстом по центру (обрезанным по ширине); click/hover — на всю плашку. */
   static void pill(DialogKit.Emit o, int x, int w, int rgb, String legacy, ClickEvent click, HoverEvent<?> hover) {
      o.to(x);
      o.link(click, hover);
      o.glyph(HudGlyphs.CAP_L, 4, rgb);
      o.move(-1);
      o.segments(HudGlyphs.MID, w - 6, rgb);
      o.glyph(HudGlyphs.CAP_R, 4, rgb);
      o.move(-1);
      List<DialogKit.Run> runs = fit(DialogKit.parse(legacy, DialogKit.TEXT), w - 10);
      int tw = DialogKit.width(runs);
      o.to(x + (w - tw) / 2);
      for (DialogKit.Run r : runs) {
         o.run(r, null);
      }

      o.to(x + w);
      o.link(null, null);
   }

   /** Обрезать отрезки до ширины max (с «…»). */
   static List<DialogKit.Run> fit(List<DialogKit.Run> runs, int max) {
      if (DialogKit.width(runs) <= max) {
         return runs;
      }

      int ell = DialogKit.width('…', false);
      List<DialogKit.Run> out = new ArrayList<>();
      int w = 0;
      for (DialogKit.Run r : runs) {
         StringBuilder sb = new StringBuilder();
         for (char ch : r.text().toCharArray()) {
            int cw = DialogKit.width(ch, r.bold());
            if (w + cw + ell > max) {
               out.add(new DialogKit.Run(sb.toString().stripTrailing() + "…", r.rgb(), r.bold(), r.italic()));
               return out;
            }

            sb.append(ch);
            w += cw;
         }

         out.add(new DialogKit.Run(sb.toString(), r.rgb(), r.bold(), r.italic()));
      }

      return out;
   }

   private static void text(DialogKit.Emit o, String legacy) {
      for (DialogKit.Run r : DialogKit.parse(legacy, DialogKit.TEXT)) {
         o.run(r, null);
      }
   }

   private static ClickEvent click(Consumer<Player> action) {
      return ClickEvent.callback(a -> {
         if (a instanceof Player pl) {
            Ui.runSafe(() -> action.accept(pl), pl);
         }
      }, ONCE_PER_VIEW);
   }

   private static HoverEvent<Component> hover(String legacy) {
      return HoverEvent.showText(DialogKit.text(legacy, DialogKit.MUTED));
   }

   /** Ступень технологии внутри эры: 0 — опирается только на прошлые эры. */
   static int depth(TechTree tr, TechTree.Tech t, int era, Map<String, Integer> memo) {
      Integer m = memo.get(t.id());
      if (m != null) {
         return m;
      }

      memo.put(t.id(), 0);
      int d = 0;
      for (String r : t.requires()) {
         TechTree.Tech rt = tr.get(r);
         if (rt != null && rt.era() == era) {
            d = Math.max(d, depth(tr, rt, era, memo) + 1);
         }
      }

      memo.put(t.id(), d);
      return d;
   }
}
