package dev.civnext.paper.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

public abstract class Menu implements InventoryHolder {
   private final Inventory inv;
   private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

   protected Menu(int rows, String title) {
      this.inv = Bukkit.createInventory(this, rows * 9, Component.text(title));
   }

   protected Menu(int rows, Component title) {
      this.inv = Bukkit.createInventory(this, rows * 9, title);
   }

   public Inventory getInventory() {
      return this.inv;
   }

   public void open(Player p) {
      p.openInventory(this.inv);
   }

   protected void set(int slot, ItemStack item) {
      this.set(slot, item, null);
   }

   protected void set(int slot, ItemStack item, Consumer<InventoryClickEvent> action) {
      this.inv.setItem(slot, item);
      if (action != null) {
         this.actions.put(slot, action);
      } else {
         this.actions.remove(slot);
      }
   }

   protected void clear() {
      this.inv.clear();
      this.actions.clear();
   }

   void click(InventoryClickEvent e) {
      Consumer<InventoryClickEvent> a = this.actions.get(e.getRawSlot());
      if (a != null) {
         a.accept(e);
      }
   }

   public static ItemStack icon(Material m, String name, String... lore) {
      ItemStack st = new ItemStack(m);
      st.editMeta(meta -> {
         meta.itemName(Component.text(name, NamedTextColor.YELLOW));
         List<Component> l = new ArrayList<>();

         for (String s : lore) {
            l.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
         }

         meta.lore(l);
         meta.addItemFlags(ItemFlag.values());
      });
      return st;
   }

   public static ItemStack withLore(ItemStack base, String... extra) {
      ItemStack st = base.clone();
      st.editMeta(meta -> {
         List<Component> l = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());

         for (String s : extra) {
            l.add(Component.text(s, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
         }

         meta.lore(l);
      });
      return st;
   }

   public static ItemStack filler() {
      ItemStack st = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
      st.editMeta(meta -> meta.setHideTooltip(true));
      return st;
   }
}
