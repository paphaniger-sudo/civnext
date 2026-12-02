package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.NationService;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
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

/**
 * Выбор нации без клиентского мода — окно-сундук 9×10 (как таланты, см. TalentChest/HoverTap).
 * Ряд — нация: в колонке 1 — нация (эффекты в подсказке), в колонках 3–5 — её постройки (что заменяют),
 * в колонке 9 — «Выбрать» (двойной клик: первый — «нажмите ещё раз», второй в течение 3 с — выбрать навсегда).
 */
public final class NationChest implements Listener {
   private static final long CONFIRM_MS = 3000L;
   private static final int PICK_COL = 8;
   private static final int WIKI_COL = 1;
   private final CivContext ctx;

   public NationChest(CivContext ctx) {
      this.ctx = ctx;
   }

   static final class View implements InventoryHolder {
      final String civ;
      final String confirm;
      final long confirmAt = System.currentTimeMillis();
      final List<String> rows = new ArrayList<>();
      Inventory inv;

      View(String civ, String confirm) {
         this.civ = civ;
         this.confirm = confirm;
      }

      public Inventory getInventory() {
         return this.inv;
      }
   }

   public boolean available() {
      return this.ctx.techGui.tap() != null;
   }

   public void install(org.bukkit.plugin.Plugin plugin) {
      Bukkit.getPluginManager().registerEvents(this, plugin);
      this.ctx.nations.onChange(c -> Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof View v && v.civ.equals(c.key())) {
               Ui.runSafe(() -> this.open(p, c, null), p);
            }
         }
      }));
   }

   /** confirm — id нации, ожидающей второго клика, или null. */
   public void open(Player p, Civilization c, String confirm) {
      NationService ns = this.ctx.nations;
      NationService.Nation mine = ns.nation(c);
      boolean canPick = ns.blocker(p, c) == null;
      View v = new View(c.key(), confirm);
      String title = "Нации · " + (mine == null ? "нация не выбрана" : "выбрана: " + mine.name());
      Inventory inv = Bukkit.createInventory(v, 54, Component.text(title));
      v.inv = inv;
      ItemStack[] cells = new ItemStack[90];
      int row = 0;
      for (NationService.Nation n : NationService.ALL.values()) {
         v.rows.add(n.id());
         boolean chosen = mine != null && mine.id().equals(n.id());
         List<String> lore = new ArrayList<>();
         for (String e : ns.effects(n)) {
            lore.add("§7• " + e);
         }

         cells[TechChest.slotAt(0, row)] = TalentChest.item(n.icon(), (chosen ? "§a✔ " : "§6§l") + n.name(), lore, chosen);
         cells[TechChest.slotAt(WIKI_COL, row)] = TalentChest.item(Material.KNOWLEDGE_BOOK, "§b? Вики", List.of("§7«" + n.name() + "» в вики"), false);
         int col = 2;
         for (String b : n.buildings()) {
            StructureDef d = this.ctx.catalog.get(b);
            String base = NationService.REPLACES.get(b);
            StructureDef bd = base == null ? null : this.ctx.catalog.get(base);
            List<String> bl = new ArrayList<>();
            bl.add(bd == null ? "§7Дополнительная постройка нации" : "§7Заменяет: §f" + bd.nameRu());
            bl.addAll(this.ctx.effects.describe(b));
            cells[TechChest.slotAt(col++, row)] = TalentChest.item(StructureIcons.of(b, d == null ? "" : d.category(), false), "§e" + (d == null ? b : d.nameRu()), bl, false);
         }

         Material m;
         String name;
         List<String> pl = new ArrayList<>();
         if (chosen) {
            m = Material.LIME_STAINED_GLASS_PANE;
            name = "§a✔ Нация цивилизации";
         } else if (mine != null || !canPick) {
            m = Material.GRAY_STAINED_GLASS_PANE;
            name = "§8Выбрать нельзя";
            pl.add("§8" + (mine != null ? "Нация уже выбрана — навсегда" : ns.blocker(p, c)));
         } else if (n.id().equals(confirm)) {
            m = Material.ORANGE_STAINED_GLASS_PANE;
            name = "§6Нажмите ещё раз — выбрать «" + n.name() + "»";
            pl.add("§cВыбор окончательный, сменить нацию нельзя");
         } else {
            m = Material.YELLOW_STAINED_GLASS_PANE;
            name = "§eВыбрать «" + n.name() + "»";
            pl.add("§7Нажмите дважды. §cВыбор окончательный.");
         }

         cells[TechChest.slotAt(PICK_COL, row)] = TalentChest.item(m, name, pl, n.id().equals(confirm));
         row++;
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

   @EventHandler
   public void onClick(InventoryClickEvent e) {
      if (!(e.getInventory().getHolder() instanceof View v) || !(e.getWhoClicked() instanceof Player p)) {
         return;
      }

      e.setCancelled(true);
      Civilization c = this.ctx.civ.civs.get(v.civ);
      int slot = e.getRawSlot();
      if (c != null && slot >= 0 && slot < 90 && TechChest.cellX(slot) == WIKI_COL && TechChest.cellY(slot) < v.rows.size()) {
         String nid = v.rows.get(TechChest.cellY(slot));
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> {
            p.closeInventory();
            this.ctx.wiki.open(p, "nation/" + nid);
         }, p));
         return;
      }

      if (c == null || slot < 0 || slot >= 90 || TechChest.cellX(slot) != PICK_COL) {
         return;
      }

      int row = TechChest.cellY(slot);
      if (row >= v.rows.size()) {
         return;
      }

      String id = v.rows.get(row);
      Runnable next;
      String why = this.ctx.nations.blocker(p, c);
      if (why != null) {
         next = () -> Msg.err(p, why);
      } else if (id.equals(v.confirm) && System.currentTimeMillis() - v.confirmAt <= CONFIRM_MS) {
         next = () -> {
            if (this.ctx.nations.choose(p, c, id) == null) {
               p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.0F);
            }

            this.open(p, c, null);
         };
      } else {
         next = () -> {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.4F);
            this.open(p, c, id);
         };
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
