package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;

/**
 * Древо технологий без клиентских модов — окно-сундук на весь экран, по образцу экрана древа на видео: тёмное поле
 * в точку, плитки цвета ветки с иконками, пунктирные связи, панели по углам. Картинка — заголовок окна (TitleCanvas,
 * привязка к центру и углам экрана шейдером), поэтому при любом масштабе интерфейса панели остаются в углах.
 *
 * <p>Кликается «линза» 9×6 в центре: там технологии — предметы (подсказка при наведении). Остальное древо видно вокруг.
 * Мышью: ЛКМ по пустому месту — древо «прилипает» к курсору и едет за ним (вести мышь можно с зажатой кнопкой или нет),
 * отпускается следующим кликом или само, когда мышь замрёт. ЛКМ по технологии — начать исследование (или выбрать),
 * ПКМ — сменить (второй ПКМ — подтвердить), Shift+клик — в очередь / убрать. Цифры 1–4 при наведении — сдвиг на шаг.
 *
 * <p>Как сервер видит движение мыши без мода: во всех 54 клетках лежат мешки (у пустых клеток — пустая модель), а клиент,
 * когда курсор уходит со слота с мешком, шлёт пакет «снять выбор в мешке» с номером слота (HoverTap). Отпускание кнопки
 * клиент серверу не сообщает (после нажатия на слот он пропускает следующее отпускание), поэтому перетаскивание
 * заканчивается кликом или паузой.
 */
public final class TechChest implements Listener {
   private static final int TEXT = 0xE8E9ED;
   private static final int PAD = 6;
   /** Перетаскивание само заканчивается, если курсор не двигался столько миллисекунд. */
   private static final long DRAG_IDLE_MS = 1300L;
   private final CivContext ctx;
   private final Map<java.util.UUID, Drag> drags = new HashMap<>();
   private HoverTap tap;

   public TechChest(CivContext ctx) {
      this.ctx = ctx;
   }

   /** Перетаскивание древа мышью: откуда взяли (клетка и вид) и где курсор сейчас. */
   private static final class Drag {
      final int px0;
      final int py0;
      final int ax;
      final int ay;
      int prev;
      int last = -1;
      long moved = System.currentTimeMillis();
      int tx;
      int ty;
      boolean pending;

      Drag(int px0, int py0, int slot) {
         this.px0 = px0;
         this.py0 = py0;
         this.ax = cellX(slot);
         this.ay = cellY(slot);
         this.prev = slot;
         this.tx = px0;
         this.ty = py0;
      }
   }

   /** Подключить перехват наведения (HoverTap) и таймер отпускания; вызывать при включении плагина. */
   public void install(org.bukkit.plugin.Plugin plugin) {
      Bukkit.getPluginManager().registerEvents(this, plugin);
      this.tap = new HoverTap(plugin, this::onLeave);
      Bukkit.getPluginManager().registerEvents(this.tap, plugin);
      this.tap.start();
      Bukkit.getScheduler().runTaskTimer(plugin, () -> {
         long now = System.currentTimeMillis();
         this.drags.values().removeIf(d -> !d.pending && now - d.moved > DRAG_IDLE_MS);
      }, 10L, 5L);
   }

   /** Перехват окна (подмена нижних слотов) — общий с окном талантов; null, пока не установлен. */
   HoverTap tap() {
      return this.tap;
   }

   public void uninstall() {
      if (this.tap != null) {
         this.tap.stop();
      }
   }

   static final class View implements InventoryHolder {
      final String civ;
      final int px;
      final int py;
      final String selected;
      final String confirm;
      final Map<Integer, String> nodes = new HashMap<>();
      Inventory inv;

      View(String civ, int px, int py, String selected, String confirm) {
         this.civ = civ;
         this.px = px;
         this.py = py;
         this.selected = selected;
         this.confirm = confirm;
      }

      public Inventory getInventory() {
         return this.inv;
      }
   }

   /** Открыть на текущем исследовании (или первой доступной технологии) — она в центре линзы. */
   public void open(Player p, Civilization c) {
      if (!this.ctx.researchActions.guiAllowed(p)) {
         this.ctx.researchActions.blockedWindow(p, c);
         return;
      }

      // с клиентским модом «CivNext Tree» — его экран на весь экран; без мода — это окно-сундук (+ подсказка со ссылкой)
      if (this.ctx.treeMod.has(p)) {
         this.ctx.treeMod.open(p, c);
         return;
      }

      this.ctx.treeMod.hint(p);
      TechTree tr = this.ctx.research.tree();
      String sel = c.researching();
      if (sel == null) {
         sel = tr.all().stream().filter(t -> !c.hasTech(t.id()) && this.ctx.research.blocker(t, c) == null).map(TechTree.Tech::id).findFirst().orElse(null);
      }

      TechArt.Layout l = TechArt.layout(tr);
      int[] at = sel == null ? null : l.pos().get(sel);
      this.open(p, c, at == null ? 0 : 2 * at[0] - 4, at == null ? 0 : at[1] - 2, sel, null);
   }

   public void open(Player p, Civilization c, int px, int py, String selectedId, String confirmId) {
      TechTree tr = this.ctx.research.tree();
      TechArt.Layout l = TechArt.layout(tr);
      int pxc = Math.max(-8, Math.min(l.gridW() - 1, px));
      int pyc = Math.max(-6, Math.min(l.rows() - 2, py));
      TechTree.Tech sel = selectedId == null ? null : tr.get(selectedId);
      View v = new View(c.key(), pxc, pyc, sel == null ? null : sel.id(), confirmId);
      TitleCanvas cv = new TitleCanvas();
      // фон на весь экран, поле древа полосами (ряды окна раздвинуты: подпись «Инвентарь», хотбар), рамка 9×10
      cv.glyph(TitleCanvas.Anchor.FULL, TechArt.SOLID, 2, 0, 0);
      int fx = TechArt.LENS_X - TechArt.GM - TechArt.G * pxc;
      int strips = TechArt.strips(l);
      for (int pass = 0; pass < 2; pass++) {
         for (int j = 0; j < strips; j++) {
            int r = j - pyc - 2;
            int y;
            if (pass == 0) {
               // зазоры между рядами окна (под сундуком и над хотбаром) — продолжение нижнего края ряда над зазором
               if (r != 5 && r != 8) {
                  continue;
               }

               int gh = r == 5 ? TechArt.GAP_INV : TechArt.GAP_HOTBAR;
               y = TechArt.LENS_Y - 1 + TechArt.G * (r + 1) + TechArt.rowOffset(r);
               for (int k = 0; k < l.tilesX(); k++) {
                  cv.glyph(TitleCanvas.Anchor.CENTER, TechArt.gapChar(gh, j, k), TechArt.FT, fx + TechArt.FT * k, y);
               }

               continue;
            } else {
               y = TechArt.LENS_Y - 1 + TechArt.G * r + TechArt.rowOffset(r);
            }

            for (int k = 0; k < l.tilesX(); k++) {
               cv.glyph(TitleCanvas.Anchor.CENTER, TechArt.stripChar(j, k), TechArt.FT, fx + TechArt.FT * k, y);
            }
         }
      }

      cv.glyph(TitleCanvas.Anchor.CENTER, TechArt.LENS, 164, TechArt.LENS_X - 2, TechArt.LENS_Y - 2);
      for (Map.Entry<TechArt.Cat, int[]> e : l.lanes().entrySet()) {
         String name = "§l" + e.getKey().title;
         int w = TitleCanvas.width(name);
         int r = e.getValue()[0] - pyc;
         cv.text(TitleCanvas.Anchor.CENTER, fx - w - 4, TechArt.rowY(r) + 4, hex(TechArt.mix(e.getKey().rgb, 0xFFFFFF, 0.3)) + name);
      }

      // клетки окна 9×10: 0–53 — сундук, 54–89 — место инвентаря игрока (там клиент видит наши предметы, см. HoverTap)
      ItemStack[] cells = new ItemStack[90];
      for (Map.Entry<String, int[]> e : l.pos().entrySet()) {
         TechTree.Tech t = tr.get(e.getKey());
         int gx = 2 * e.getValue()[0] - pxc;
         int gy = e.getValue()[1] - pyc;
         int status = this.status(c, t);
         boolean chosen = sel != null && sel.id().equals(t.id());
         int slot = slotAt(gx, gy);
         if (slot >= 0) {
            cells[slot] = this.node(c, t, l, status, chosen, confirmId);
            v.nodes.put(slot, t.id());
         } else {
            int x = TechArt.LENS_X + TechArt.G * gx;
            int y = TechArt.rowY(gy);
            cv.glyph(TitleCanvas.Anchor.CENTER, TechArt.nodeChar(l.index().get(t.id()), status), 16, x, y);
            if (chosen) {
               cv.glyph(TitleCanvas.Anchor.CENTER, TechArt.RING, 16, x, y);
            }
         }
      }

      this.header(cv, c, tr);
      this.details(cv, c, tr, sel, confirmId);
      this.help(cv);
      Inventory inv = Bukkit.createInventory(v, 54, cv.build());
      v.inv = inv;
      ItemStack blank = blank();
      for (int i = 0; i < 54; i++) {
         inv.setItem(i, cells[i] != null ? cells[i] : blank);
      }

      List<ItemStack> bottom = new ArrayList<>();
      for (int i = 54; i < 90; i++) {
         bottom.add(cells[i] != null ? cells[i] : blank);
      }

      if (this.tap != null) {
         this.tap.fakeBottom(p, bottom);
      }
      p.openInventory(inv);
   }

   /**
    * Панель у угла: верх, строки по 10 px, низ. y — верх панели (у нижних привязок отрицательный), сверху вниз.
    * Возвращает высоту.
    */
   private static int panel(TitleCanvas cv, TitleCanvas.Anchor a, int x, int y, List<String> lines) {
      cv.glyph(a, TechArt.P_TOP, TechArt.PANEL_W, x, y);
      for (int i = 0; i < lines.size(); i++) {
         cv.glyph(a, TechArt.P_ROW, TechArt.PANEL_W, x, y + TechArt.P_CAP + 10 * i);
      }

      cv.glyph(a, TechArt.P_BOT, TechArt.PANEL_W, x, y + TechArt.P_CAP + 10 * lines.size());
      for (int i = 0; i < lines.size(); i++) {
         cv.text(a, x + PAD, y + TechArt.P_CAP + 10 * i + 1, lines.get(i));
      }

      return 2 * TechArt.P_CAP + 10 * lines.size();
   }

   private static int height(List<String> lines) {
      return 2 * TechArt.P_CAP + 10 * lines.size();
   }

   /** Строка о Shift+клике: место в очереди или сколько шагов пути встанет в очередь. */
   private String queueHint(Civilization c, TechTree.Tech t) {
      List<String> q = c.researchQueue();
      if (q.contains(t.id())) {
         return "§dВ очереди: " + (q.indexOf(t.id()) + 1) + " §8(Shift+клик — убрать)";
      }

      long steps = this.ctx.research.pathTo(t, c).stream().filter(x -> !q.contains(x.id())).count();
      return steps > 1 ? "§dShift+клик — в очередь с путём (" + steps + " шаг.)" : "§8Shift+клик — в очередь";
   }

   private static String hex(int rgb) {
      StringBuilder sb = new StringBuilder("§x");
      for (char ch : String.format("%06x", rgb).toCharArray()) {
         sb.append('§').append(ch);
      }

      return sb.toString();
   }

   private boolean canResearch(Player p) {
      return this.ctx.researchActions.canResearch(p);
   }

   private boolean startable(Player p, Civilization c, TechTree.Tech t) {
      return this.ctx.researchActions.startable(p, c, t);
   }

   /** 0 изучено, 1 идёт, 2 доступно, 3 закрыто. */
   private int status(Civilization c, TechTree.Tech t) {
      return this.ctx.researchActions.status(c, t);
   }

   // ------------------------------------------------------------------ панели по углам

   /** Строки панели с переносом; не больше max. */
   private static List<String> wrap(List<String> lines, int max) {
      List<String> out = new ArrayList<>();
      for (String l : lines) {
         if (l.isEmpty()) {
            out.add("");
         } else {
            out.addAll(GuiArt.wrap(l, TechArt.PANEL_W - 2 * PAD));
         }
      }

      return out.size() > max ? out.subList(0, max) : out;
   }

   /** Слева сверху: древо, открыто, текущее исследование, казна. */
   private void header(TitleCanvas cv, Civilization c, TechTree tr) {
      List<String> lines = new ArrayList<>();
      lines.add("§b§lДрево технологий");
      lines.add("§7Открыто §f" + c.techs().size() + " §7из §f" + tr.all().size());
      TechTree.Tech cur = c.researching() == null ? null : tr.get(c.researching());
      if (cur != null) {
         double f = c.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(cur, c));
         lines.add("§7Идёт: §b" + cur.name());
         lines.add("§b" + Math.round(f * 100.0) + "% §7· осталось ~" + this.ctx.research.eta(c));
      } else {
         lines.add("§6Сейчас ничего не исследуется");
      }

      lines.add("§7Казна: §6" + Msg.coins(c.treasury()));
      lines.add("§7Наука: §b" + Msg.num(this.ctx.research.beakersPerHour(c)) + "/ч");
      if (!c.researchQueue().isEmpty()) {
         List<String> q = c.researchQueue().stream().map(this.ctx.research::name).toList();
         lines.add("§7Очередь: §d" + String.join("§7, §d", q));
      }

      panel(cv, TitleCanvas.Anchor.TOP_LEFT, 4, 4, wrap(lines, 12));
   }

   /** Слева снизу: выбранная технология (как подсказка на видео). */
   private void details(TitleCanvas cv, Civilization c, TechTree tr, TechTree.Tech t, String confirmId) {
      List<String> lines = new ArrayList<>();
      if (t == null) {
         lines.add("§7Наведите мышь на технологию — подсказка, нажмите — подробности здесь.");
      } else {
         TechArt.Cat cat = TechArt.layout(tr).cat().get(t.id());
         boolean learned = c.hasTech(t.id());
         boolean current = t.id().equals(c.researching());
         String why = learned || current ? null : this.ctx.research.blocker(t, c);
         lines.add(hex(TechArt.mix(cat.rgb, 0xFFFFFF, 0.35)) + "§l" + t.name());
         lines.add("§8" + tr.eraName(t.era()) + " · " + cat.title);
         if (learned) {
            lines.add("§a✔ Изучено");
         } else {
            lines.add("§7Цена: §6" + Msg.num(this.ctx.research.coinCost(t, c)) + " §7монет, §b" + Msg.num(this.ctx.research.beakerCost(t, c)) + " §7науки");
         }

         if (!t.requires().isEmpty()) {
            List<String> req = new ArrayList<>();
            for (String r : t.requires()) {
               req.add((c.hasTech(r) ? "§a" : "§c") + this.ctx.research.name(r));
            }

            lines.add("§7Нужно: " + String.join("§7, ", req));
         }

         List<String> opens = tr.all().stream().filter(o -> o.requires().contains(t.id())).map(TechTree.Tech::name).toList();
         if (!opens.isEmpty()) {
            lines.add("§7Откроет: §f" + String.join("§7, §f", opens.size() > 4 ? opens.subList(0, 4) : opens) + (opens.size() > 4 ? "§7…" : ""));
         }

         if (why != null) {
            lines.add("§c" + why);
         } else if (t.id().equals(confirmId)) {
            lines.add("§6ПКМ ещё раз — подтвердить смену");
         } else if (c.researchQueue().contains(t.id())) {
            lines.add("§dВ очереди: " + (c.researchQueue().indexOf(t.id()) + 1));
         }
      }

      List<String> w = wrap(lines, 12);
      panel(cv, TitleCanvas.Anchor.BOTTOM_LEFT, 4, -4 - height(w), w);
   }

   /** Справа снизу: справка как на видео. */
   private void help(TitleCanvas cv) {
      List<String> lines = new ArrayList<>();
      lines.add("§b§lУправление");
      lines.add("§eЛКМ §7по пустому месту — взять древо, вести мышью");
      lines.add("§7отпустить — клик или просто остановите мышь");
      lines.add("§eЛКМ §7по технологии — начать");
      lines.add("§eПКМ §7— сменить, ещё раз — подтвердить");
      lines.add("§eShift+клик §7— в очередь");
      lines.add("§eЦифры 1–4 §7— сдвиг ◀ ▶ ▲ ▼");
      List<String> w = wrap(lines, 12);
      panel(cv, TitleCanvas.Anchor.BOTTOM_RIGHT, -4 - TechArt.PANEL_W, -4 - height(w), w);
   }

   // ------------------------------------------------------------------ предметы линзы

   private ItemStack node(Civilization c, TechTree.Tech t, TechArt.Layout l, int status, boolean selected, String confirmId) {
      List<String> lore = new ArrayList<>();
      lore.add("§8" + this.ctx.research.tree().eraName(t.era()) + " · " + l.cat().get(t.id()).title);
      if (status == 0) {
         lore.add("§a✔ Изучено");
      } else if (status == 1) {
         double f = c.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(t, c));
         lore.add("§b⏳ Исследуется: " + Math.round(f * 100.0) + "% · ~" + this.ctx.research.eta(c));
      } else {
         lore.add("§7Цена: §6" + Msg.num(this.ctx.research.coinCost(t, c)) + " §7монет, §b" + Msg.num(this.ctx.research.beakerCost(t, c)) + " §7науки");
      }

      if (!t.requires().isEmpty()) {
         lore.add("");
         lore.add("§7Требуются:");
         for (String r : t.requires()) {
            lore.add((c.hasTech(r) ? "§a• " : "§c• ") + this.ctx.research.name(r));
         }
      }

      List<String> opens = this.ctx.research.tree().all().stream().filter(o -> o.requires().contains(t.id())).map(TechTree.Tech::name).toList();
      if (!opens.isEmpty()) {
         lore.add("");
         lore.add("§7Откроет:");
         for (String o : opens.size() > 5 ? opens.subList(0, 5) : opens) {
            lore.add("§f• " + o);
         }
      }

      if (status == 3) {
         lore.add("");
         lore.add("§c" + this.ctx.research.blocker(t, c));
         lore.add(this.queueHint(c, t));
      } else if (status == 2) {
         lore.add("");
         if (t.id().equals(confirmId)) {
            lore.add("§6ПКМ ещё раз — подтвердить смену");
         } else {
            lore.add(c.researching() == null ? "§eЛКМ — начать исследование" : "§eПКМ — сменить исследование");
         }

         lore.add(this.queueHint(c, t));
      }

      String model = "tg_" + l.index().get(t.id()) + "_" + status + (selected ? "_sel" : "");
      String title = hex(TechArt.mix(l.cat().get(t.id()).rgb, 0xFFFFFF, 0.35)) + "§l" + t.name();
      // мешок: клиент сообщает серверу, когда курсор уходит с него (HoverTap); содержимое мешка в подсказке скрыто
      ItemStack st = new ItemStack(Material.BUNDLE);
      st.setData(DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay().addHiddenComponents(DataComponentTypes.BUNDLE_CONTENTS).build());
      ItemMeta m = st.getItemMeta();
      m.setItemModel(new NamespacedKey("civnext", model));
      m.displayName(DialogKit.text(title).decoration(TextDecoration.ITALIC, false));
      List<Component> lc = new ArrayList<>();
      for (String s : lore) {
         lc.add(DialogKit.text(s, DialogKit.MUTED).decoration(TextDecoration.ITALIC, false));
      }

      m.lore(lc);
      st.setItemMeta(m);
      return st;
   }

   /** Номер слота окна (raw) для клетки (x, y) области 9×10 или −1: ряды 6–8 — инвентарь (54…80), ряд 9 — хотбар (81…89). */
   static int slotAt(int x, int y) {
      if (x < 0 || x >= 9 || y < 0 || y >= TechArt.LENS_ROWS) {
         return -1;
      }

      return y < 6 ? y * 9 + x : (y < 9 ? 54 + (y - 6) * 9 + x : 81 + x);
   }

   /** Клетка (x, y) области 9×10 для слота окна. */
   static int cellX(int slot) {
      return slot < 54 ? slot % 9 : (slot < 81 ? (slot - 54) % 9 : slot - 81);
   }

   static int cellY(int slot) {
      return slot < 54 ? slot / 9 : (slot < 81 ? 6 + (slot - 54) / 9 : 9);
   }

   /** Пустая клетка линзы: невидимый мешок без подсказки (нужен, чтобы клиент сообщал о движении курсора). */
   private static ItemStack blank() {
      ItemStack st = new ItemStack(Material.BUNDLE);
      st.setData(DataComponentTypes.ITEM_MODEL, net.kyori.adventure.key.Key.key("civnext", "tg_empty"));
      st.setData(DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay().hideTooltip(true).build());
      return st;
   }

   // ------------------------------------------------------------------ перетаскивание

   /** Курсор ушёл со слота slot (пакет мешка). Во время перетаскивания древо едет за курсором. */
   private void onLeave(Player p, int slot) {
      Drag d = this.drags.get(p.getUniqueId());
      if (d == null || slot < 0 || slot >= 90 || !(p.getOpenInventory().getTopInventory().getHolder() instanceof View v)) {
         return;
      }

      d.moved = System.currentTimeMillis();
      if (slot == d.last) {
         return;
      }

      // курсор был в slot и ушёл в соседнюю клетку: продолжаем направление прошлого шага (клиент не говорит, куда именно)
      int lx = cellX(slot);
      int ly = cellY(slot);
      int from = d.last >= 0 ? d.last : d.prev;
      int dx = Integer.signum(lx - cellX(from));
      int dy = Integer.signum(ly - cellY(from));
      if (Math.abs(lx - cellX(from)) > 1 || Math.abs(ly - cellY(from)) > 1) {
         dx = 0;
         dy = 0;
      }

      d.last = slot;
      int cx = Math.max(0, Math.min(8, lx + dx));
      int cy = Math.max(0, Math.min(TechArt.LENS_ROWS - 1, ly + dy));
      d.tx = d.px0 - (cx - d.ax);
      d.ty = d.py0 - (cy - d.ay);
      if (!d.pending) {
         d.pending = true;
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
            d.pending = false;
            if (this.drags.get(p.getUniqueId()) == d && p.getOpenInventory().getTopInventory().getHolder() instanceof View cur) {
               Civilization c = this.ctx.civ.civs.get(cur.civ);
               if (c != null && (cur.px != d.tx || cur.py != d.ty)) {
                  Ui.runSafe(() -> this.open(p, c, d.tx, d.ty, cur.selected, null), p);
               }
            }
         });
      }
   }

   @EventHandler
   public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
      if (e.getInventory().getHolder() instanceof View && e.getPlayer() instanceof Player p) {
         // при перерисовке окно переоткрывается — перетаскивание сбрасываем, только если древо действительно закрыли
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
            if (!(p.getOpenInventory().getTopInventory().getHolder() instanceof View)) {
               this.drags.remove(p.getUniqueId());
               if (this.tap != null) {
                  this.tap.clearFake(p);
               }
            }
         });
      }
   }

   // ------------------------------------------------------------------ клики

   @EventHandler
   public void onClick(InventoryClickEvent e) {
      if (!(e.getInventory().getHolder() instanceof View v) || !(e.getWhoClicked() instanceof Player p)) {
         return;
      }

      e.setCancelled(true);
      Civilization c = this.ctx.civ.civs.get(v.civ);
      if (c == null) {
         p.closeInventory();
         return;
      }

      TechTree tr = this.ctx.research.tree();
      Runnable next = null;
      if (e.getClick() == ClickType.NUMBER_KEY) {
         switch (e.getHotbarButton()) {
            case 0 -> next = () -> this.open(p, c, v.px - 2, v.py, v.selected, null);
            case 1 -> next = () -> this.open(p, c, v.px + 2, v.py, v.selected, null);
            case 2 -> next = () -> this.open(p, c, v.px, v.py - 1, v.selected, null);
            case 3 -> next = () -> this.open(p, c, v.px, v.py + 1, v.selected, null);
            default -> {
            }
         }
      } else if (e.getRawSlot() >= 0 && e.getRawSlot() < 90) {
         int slot = e.getRawSlot();
         Drag d = this.drags.remove(p.getUniqueId());
         if (d != null) {
            // второй клик — отпустить древо: эта клетка точно под курсором
            int tx = d.px0 - (cellX(slot) - d.ax);
            int ty = d.py0 - (cellY(slot) - d.ay);
            next = () -> {
               p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.3F, 1.4F);
               if (v.px != tx || v.py != ty) {
                  this.open(p, c, tx, ty, v.selected, null);
               }
            };
         } else if (v.nodes.containsKey(slot)) {
            next = this.nodeClick(p, c, v, tr.get(v.nodes.get(slot)), e.getClick());
         } else if (e.getClick() == ClickType.LEFT) {
            // ЛКМ по пустому месту — взять древо: дальше оно едет за курсором
            this.drags.put(p.getUniqueId(), new Drag(v.px, v.py, slot));
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.3F, 1.8F);
         }
      }

      if (next != null) {
         Runnable r = next;
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(r, p));
      }
   }

   private Runnable nodeClick(Player p, Civilization c, View v, TechTree.Tech t, ClickType click) {
      boolean startable = this.startable(p, c, t);
      if (click.isShiftClick()) {
         return () -> {
            this.ctx.researchActions.toggleQueue(p, c, t);
            this.open(p, c, v.px, v.py, t.id(), null);
         };
      }

      if (click.isRightClick()) {
         if (startable && (c.researching() == null || t.id().equals(v.confirm))) {
            return () -> this.start(p, c, v, t);
         }

         return () -> this.open(p, c, v.px, v.py, t.id(), startable ? t.id() : null);
      }

      if (startable && c.researching() == null) {
         return () -> this.start(p, c, v, t);
      }

      return () -> this.open(p, c, v.px, v.py, t.id(), null);
   }

   private void start(Player p, Civilization c, View v, TechTree.Tech t) {
      this.ctx.researchActions.start(p, c, t);
      this.open(p, c, v.px, v.py, t.id(), null);
   }

   @EventHandler
   public void onDrag(InventoryDragEvent e) {
      if (e.getInventory().getHolder() instanceof View) {
         e.setCancelled(true);
      }
   }
}
