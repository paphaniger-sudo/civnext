package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.TalentService;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;

/**
 * Таланты без клиентского мода — окно-сундук 9×10 (как древо TechChest: нижние 4 ряда — подменённый инвентарь
 * игрока, см. HoverTap). Ряд = уровень 1–10: в колонке 1 — уровень, в колонках 3, 5, 7 — три таланта.
 * Выбор — двойной клик по таланту (первый — «нажмите ещё раз», второй в течение 3 с — выбрать).
 */
public final class TalentChest implements Listener {
   private static final long CONFIRM_MS = 3000L;
   private static final int[] COLS = {2, 4, 6};
   private static final int WIKI_COL = 8;
   private static final Material[] LEVEL_ICONS = {
      Material.BELL, Material.CAKE, Material.BOOKSHELF, Material.GOLD_INGOT, Material.BREWING_STAND,
      Material.PAINTING, Material.SHIELD, Material.MILK_BUCKET, Material.IRON_SWORD, Material.NETHER_STAR
   };
   private final CivContext ctx;

   public TalentChest(CivContext ctx) {
      this.ctx = ctx;
   }

   static final class View implements InventoryHolder {
      final String civ;
      /** Ожидает подтверждения: уровень*10 + выбор, или 0. */
      final int confirm;
      final long confirmAt = System.currentTimeMillis();
      Inventory inv;

      View(String civ, int confirm) {
         this.civ = civ;
         this.confirm = confirm;
      }

      public Inventory getInventory() {
         return this.inv;
      }
   }

   /** Окно-сундук доступно: перехват окна установлен (подмена инвентаря игрока). */
   public boolean available() {
      return this.ctx.techGui.tap() != null;
   }

   public void install(org.bukkit.plugin.Plugin plugin) {
      Bukkit.getPluginManager().registerEvents(this, plugin);
      // живые обновления: выбор другого лидера, рост культуры столицы
      this.ctx.talents.onChange(c -> Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof View v && v.civ.equals(c.key())) {
               Ui.runSafe(() -> this.open(p, c, null), p);
            }
         }
      }));
   }

   /** confirm — «уровень*10+выбор», ожидающий второго клика, или null. */
   public void open(Player p, Civilization c, Integer confirm) {
      TalentService ts = this.ctx.talents;
      View v = new View(c.key(), confirm == null ? 0 : confirm);
      int n = ts.capitalLevel(c);
      boolean leader = ts.canChoose(p, c);
      String title = "Таланты «" + c.name() + "» · культура столицы " + n + " · к выбору: " + ts.openLevels(c).size();
      Inventory inv = Bukkit.createInventory(v, 54, Component.text(title));
      v.inv = inv;
      ItemStack[] cells = new ItemStack[90];

      for (int lv = 1; lv <= TalentService.LEVELS; lv++) {
         int row = lv - 1;
         int ch = ts.of(c)[lv];
         List<String> lore = new ArrayList<>();
         lore.add(ts.status(c, lv));
         cells[TechChest.slotAt(0, row)] = item(LEVEL_ICONS[row], "§f§l" + lv + " · " + TalentService.LEVEL[row], lore, ch > 0);

         for (int i = 1; i <= 3; i++) {
            String text = TalentService.TEXT[row][i - 1];
            List<String> l = new ArrayList<>();
            l.add("§7" + text);
            l.add("");
            Material m;
            String name;
            boolean glint = false;
            if (ch == i) {
               m = Material.LIME_STAINED_GLASS_PANE;
               name = "§a✔ " + brief(text);
               l.add("§aВыбран");
               glint = true;
            } else if (ch > 0) {
               m = Material.GRAY_STAINED_GLASS_PANE;
               name = "§8" + brief(text);
               l.add("§8На этом уровне выбран другой талант");
            } else if (lv > n) {
               m = Material.GRAY_STAINED_GLASS_PANE;
               name = "§8🔒 " + brief(text);
               l.add("§8Нужен " + lv + " уровень культуры столицы (сейчас " + n + ")");
            } else if (lv * 10 + i == v.confirm) {
               m = Material.ORANGE_STAINED_GLASS_PANE;
               name = "§6Нажмите ещё раз, чтобы выбрать";
               l.add("§cВыбор окончательный");
               glint = true;
            } else {
               m = Material.YELLOW_STAINED_GLASS_PANE;
               name = "§e" + brief(text);
               l.add(leader ? "§eНажмите — выбрать (дважды, выбор окончательный)" : "§8Таланты выбирает лидер цивилизации");
            }

            cells[TechChest.slotAt(COLS[i - 1], row)] = item(m, name, l, glint);
         }

         cells[TechChest.slotAt(WIKI_COL, row)] = item(Material.KNOWLEDGE_BOOK, "§b? Вики", List.of("§7Уровень " + lv + " в вики"), false);
      }

      for (int i = 0; i < 54; i++) {
         inv.setItem(i, cells[i]);
      }

      List<ItemStack> bottom = new ArrayList<>();
      for (int i = 54; i < 90; i++) {
         bottom.add(cells[i]);
      }

      this.ctx.techGui.tap().fakeBottom(p, bottom);
      p.openInventory(inv);
   }

   private static String brief(String text) {
      return text.length() > 34 ? text.substring(0, 33) + "…" : text;
   }

   static ItemStack item(Material m, String name, List<String> lore, boolean glint) {
      ItemStack st = new ItemStack(m);
      st.setData(DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay().build());
      ItemMeta meta = st.getItemMeta();
      meta.displayName(DialogKit.text(name).decoration(TextDecoration.ITALIC, false));
      List<Component> lc = new ArrayList<>();
      for (String s : lore) {
         lc.addAll(GuiArt.wrap(s, 220).stream().map(x -> DialogKit.text(x, DialogKit.MUTED).decoration(TextDecoration.ITALIC, false)).toList());
      }

      meta.lore(lc);
      if (glint) {
         meta.setEnchantmentGlintOverride(true);
      }

      st.setItemMeta(meta);
      return st;
   }

   @EventHandler
   public void onClick(InventoryClickEvent e) {
      if (!(e.getInventory().getHolder() instanceof View v) || !(e.getWhoClicked() instanceof Player p)) {
         return;
      }

      e.setCancelled(true);
      Civilization c = this.ctx.civ.civs.get(v.civ);
      int slot = e.getRawSlot();
      if (c == null || slot < 0 || slot >= 90) {
         return;
      }

      int row = TechChest.cellY(slot);
      int col = TechChest.cellX(slot);
      int choice = col == COLS[0] ? 1 : (col == COLS[1] ? 2 : (col == COLS[2] ? 3 : 0));
      int level = row + 1;
      if (col == WIKI_COL && level <= TalentService.LEVELS) {
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> {
            p.closeInventory();
            this.ctx.wiki.open(p, "talent/" + level);
         }, p));
         return;
      }

      if (choice == 0 || level > TalentService.LEVELS) {
         return;
      }

      int key = level * 10 + choice;
      Runnable next;
      if (v.confirm == key && System.currentTimeMillis() - v.confirmAt <= CONFIRM_MS) {
         next = () -> {
            if (this.ctx.talents.choose(p, c, level, choice) == null) {
               p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.2F);
            }

            this.open(p, c, null);
         };
      } else {
         String why = this.ctx.talents.blocker(p, c, level, choice);
         if (why != null) {
            next = () -> {
               dev.civnext.paper.civ.Msg.err(p, why);
               this.open(p, c, null);
            };
         } else {
            next = () -> {
               p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.4F);
               this.open(p, c, key);
            };
         }
      }

      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(next, p));
   }

   @EventHandler
   public void onClose(InventoryCloseEvent e) {
      if (e.getInventory().getHolder() instanceof View && e.getPlayer() instanceof Player p) {
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
            if (!(p.getOpenInventory().getTopInventory().getHolder() instanceof View) && this.ctx.techGui.tap() != null) {
               this.ctx.techGui.tap().clearFake(p);
            }
         });
      }
   }

   @EventHandler
   public void onDrag(InventoryDragEvent e) {
      if (e.getInventory().getHolder() instanceof View) {
         e.setCancelled(true);
      }
   }
}
