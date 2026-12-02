package dev.civnext.paper.gui;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Универсальное меню «карточек» (улучшения города и любые другие списки с действием):
 * экран клиентского мода (протокол 4) → окно-сундук 9×10 (ресурспак) → диалоги.
 * Страница строится заново после каждого действия, так что меню всегда показывает актуальное состояние.
 */
public final class Cards implements Listener {
   private static final long CONFIRM_MS = 3000L;
   private final CivContext ctx;
   private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

   public Cards(CivContext ctx) {
      this.ctx = ctx;
   }

   /** Состояние карточки: ready — можно; funds — не хватает денег/молоточков; locked — закрыто; busy — идёт; done — максимум; info — без действия. */
   public record Card(String key, Material icon, String title, String badge, List<String> lines, String state, String action, String confirm) {
   }

   public record Page(String id, String title, String subtitle, List<Card> cards) {
   }

   /** Префикс ключа карточки-ссылки на вики: «wiki:&lt;адрес&gt;» открывает страницу вместо действия меню. */
   public static final String WIKI = "wiki:";

   /** Карточка «? Вики» (кнопка «?» в меню карточек, ТЗ вики §3.1). */
   public static Card wikiCard(String route, String what) {
      return new Card(WIKI + route, Material.KNOWLEDGE_BOOK, "? Вики", null, List.of("Открыть в вики: " + what), "ready", "Открыть", null);
   }

   /** Открытое меню игрока: как построить страницу и что делать по нажатию (ошибка или null). */
   public record Session(String id, Function<Player, Page> build, BiFunction<Player, String, String> act) {
   }

   public void install(org.bukkit.plugin.Plugin plugin) {
      Bukkit.getPluginManager().registerEvents(this, plugin);
   }

   public Session session(Player p) {
      return this.sessions.get(p.getUniqueId());
   }

   /** Открыть меню: мод → сундук → диалоги. */
   public void open(Player p, String id, Function<Player, Page> build, BiFunction<Player, String, String> act) {
      Session s = new Session(id, build, act);
      this.sessions.put(p.getUniqueId(), s);
      if (this.ctx.treeMod.hasCards(p)) {
         this.ctx.treeMod.sendCards(p, build.apply(p), null, true);
      } else if (PackHud.hasPack(p) && this.ctx.techGui.tap() != null) {
         this.openChest(p, s, null);
      } else {
         this.openDialog(p, s);
      }
   }

   /** Выполнить действие карточки key (из мода, сундука или диалога). Возвращает ошибку или null. */
   public String act(Player p, String key) {
      Session s = this.sessions.get(p.getUniqueId());
      if (s == null) {
         return "меню закрыто";
      }

      if (key.startsWith(WIKI)) {
         this.ctx.wiki.open(p, key.substring(WIKI.length()));
         return null;
      }

      String err;
      try {
         err = s.act().apply(p, key);
      } catch (Msg.Fail f) {
         Msg.err(p, f.getMessage());
         err = f.getMessage();
      }

      p.playSound(p.getLocation(), err == null ? Sound.BLOCK_ANVIL_USE : Sound.ENTITY_VILLAGER_NO, 0.6F, err == null ? 1.3F : 1.0F);
      return err;
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.sessions.remove(e.getPlayer().getUniqueId());
   }

   // ------------------------------------------------------------------ окно-сундук

   private static final int[][] CELLS = cells();

   /** Клетки под карточки: через одну по ширине (5 в ряд) и по высоте (5 рядов) — 25 карточек. */
   private static int[][] cells() {
      List<int[]> l = new ArrayList<>();
      for (int y = 0; y < 10; y += 2) {
         for (int x = 0; x < 9; x += 2) {
            l.add(new int[]{x, y});
         }
      }

      return l.toArray(new int[0][]);
   }

   static final class View implements InventoryHolder {
      final String confirm;
      final long confirmAt = System.currentTimeMillis();
      final Map<Integer, String> keys = new java.util.HashMap<>();
      Inventory inv;

      View(String confirm) {
         this.confirm = confirm;
      }

      public Inventory getInventory() {
         return this.inv;
      }
   }

   private static String color(String state) {
      return switch (state) {
         case "ready" -> "§a";
         case "funds" -> "§e";
         case "busy" -> "§d";
         case "done" -> "§b";
         case "info" -> "§f";
         default -> "§8";
      };
   }

   private void openChest(Player p, Session s, String confirm) {
      Page page = s.build().apply(p);
      View v = new View(confirm);
      Inventory inv = Bukkit.createInventory(v, 54, Component.text(page.title() + (page.subtitle() == null ? "" : " · " + page.subtitle())));
      v.inv = inv;
      ItemStack[] cells = new ItemStack[90];
      for (int i = 0; i < page.cards().size() && i < CELLS.length; i++) {
         Card c = page.cards().get(i);
         int slot = TechChest.slotAt(CELLS[i][0], CELLS[i][1]);
         List<String> lore = new ArrayList<>();
         for (String l : c.lines()) {
            lore.add("§7" + l);
         }

         lore.add("");
         boolean pending = c.key().equals(confirm);
         if (c.action() != null && c.state().equals("ready")) {
            lore.add(pending ? "§6Нажмите ещё раз — " + c.action().toLowerCase() : "§eНажмите — " + c.action().toLowerCase() + (c.confirm() != null ? " (дважды)" : ""));
         }

         String name = (pending ? "§6" : color(c.state())) + c.title() + (c.badge() == null ? "" : " §7" + c.badge());
         cells[slot] = TalentChest.item(c.icon(), name, lore, pending || c.state().equals("done"));
         v.keys.put(slot, c.key());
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
      String key = v.keys.get(e.getRawSlot());
      Session s = this.sessions.get(p.getUniqueId());
      if (key == null || s == null) {
         return;
      }

      Card card = s.build().apply(p).cards().stream().filter(c -> c.key().equals(key)).findFirst().orElse(null);
      if (card == null || card.action() == null) {
         return;
      }

      if (key.startsWith(WIKI)) {
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> {
            p.closeInventory();
            this.ctx.wiki.open(p, key.substring(WIKI.length()));
         }, p));
         return;
      }

      Runnable next;
      if (card.confirm() == null || key.equals(v.confirm) && System.currentTimeMillis() - v.confirmAt <= CONFIRM_MS) {
         next = () -> {
            this.act(p, key);
            this.openChest(p, s, null);
         };
      } else {
         next = () -> {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.4F);
            this.openChest(p, s, key);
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

   // ------------------------------------------------------------------ диалоги (без ресурспака)

   private void openDialog(Player p, Session s) {
      Page page = s.build().apply(p);
      List<Ui.Button> b = new ArrayList<>();
      for (Card c : page.cards()) {
         String tip = "§7" + String.join("\n§7", c.lines());
         boolean ready = c.action() != null && c.state().equals("ready");
         if (c.key().startsWith(WIKI)) {
            b.add(new Ui.Button("§b" + c.title(), tip, pl -> this.ctx.wiki.open(pl, c.key().substring(WIKI.length()))));
            continue;
         }

         b.add(new Ui.Button(color(c.state()) + c.title() + (c.badge() == null ? "" : " §7" + c.badge()), tip, ready ? pl -> {
            if (c.confirm() != null) {
               Ui.confirm(pl, "§6" + c.title(), List.of("§7" + c.confirm()), c.action(), x -> {
                  this.act(x, c.key());
                  this.openDialog(x, s);
               });
            } else {
               this.act(pl, c.key());
               this.openDialog(pl, s);
            }
         } : null, c.icon()));
      }

      Ui.menu(p, "§6" + page.title(), page.subtitle() == null ? List.of() : List.of("§7" + page.subtitle()), null, b, 2);
   }
}
