package dev.civnext.paper.item;

import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.civ.Msg;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.Event.Result;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;

public final class ItemBehaviorListener implements Listener {
   private static final String P = "§6[CivNext] §r";
   private final JavaPlugin plugin;
   private final Supplier<ItemRegistry> items;
   private final ItemBehaviorListener.Founding founding;

   public ItemBehaviorListener(JavaPlugin plugin, Supplier<ItemRegistry> items, ItemBehaviorListener.Founding founding) {
      this.plugin = plugin;
      this.items = items;
      this.founding = founding;
   }

   private void safely(Player p, Consumer<Player> action) {
      try {
         action.accept(p);
      } catch (Msg.Fail f) {
         Msg.err(p, f.getMessage());
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      if (!e.getPlayer().hasPlayedBefore() && this.plugin.getConfig().getBoolean("items.starter-book", true)) {
         e.getPlayer().getInventory().addItem(new ItemStack[]{this.items.get().create("mat_tutorial_book", 1)});
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent e) {
      ItemDef d = this.items.get().defOf(e.getItemInHand());
      if (d != null && !d.flag("allow-block-place")) {
         e.setCancelled(true);
         if (d.flag("found-camp")) {
            this.safely(e.getPlayer(), this.founding::camp);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW)
   public void onInteract(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
         ItemStack st = e.getItem();
         ItemDef d = this.items.get().defOf(st);
         if (d != null) {
            Player p = e.getPlayer();
            if (d.flag("tutorial-book")) {
               e.setUseItemInHand(Result.DENY);
               this.founding.book(p);
            } else if (d.flag("found-civilization")) {
               e.setUseItemInHand(Result.DENY);
               e.setUseInteractedBlock(Result.DENY);
               this.safely(p, this.founding::province);
            } else if (d.flag("found-town")) {
               e.setUseItemInHand(Result.DENY);
               e.setUseInteractedBlock(Result.DENY);
               this.safely(p, this.founding::town);
            } else if (d.flag("found-warcamp")) {
               e.setUseItemInHand(Result.DENY);
               e.setUseInteractedBlock(Result.DENY);
               this.safely(p, this.founding::warcamp);
            } else if (d.flag("no-right-click") || st.getType().name().endsWith("_SPAWN_EGG") || isFood(st.getType())) {
               // «Военная пушка» (build-cannon) ставится в CannonService; здесь лишь запрещаем поставить блок
               e.setUseItemInHand(Result.DENY);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onInteractEntity(PlayerInteractEntityEvent e) {
      ItemStack st = e.getHand() == EquipmentSlot.OFF_HAND ? e.getPlayer().getInventory().getItemInOffHand() : e.getPlayer().getInventory().getItemInMainHand();
      ItemDef d = this.items.get().defOf(st);
      if (d != null && (d.flag("no-right-click") || st.getType().name().endsWith("_SPAWN_EGG"))) {
         e.setCancelled(true);
      }
   }

   private static boolean isFood(Material m) {
      return m.isEdible();
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onItemDamage(PlayerItemDamageEvent e) {
      ItemDef d = this.items.get().defOf(e.getItem());
      if (d != null && (d.flag("no-vanilla-durability") || d.flag("no-durability"))) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW)
   public void onDeath(PlayerDeathEvent e) {
      if (e.getKeepInventory()) {
         this.wear(e.getItemsToKeep());
      } else {
         this.wear(e.getDrops());
      }
   }

   private void wear(List<ItemStack> stacks) {
      ListIterator<ItemStack> it = stacks.listIterator();

      while (it.hasNext()) {
         ItemStack st = it.next();
         ItemDef d = this.items.get().defOf(st);
         if (d != null && d.has("durability-on-death")) {
            int max = st.getType().getMaxDurability();
            if (max > 0 && st.getItemMeta() instanceof Damageable dmg) {
               int reduction = (int)(max * d.num("durability-on-death", 0.0));
               int left = max - dmg.getDamage();
               if (left > reduction) {
                  st.editMeta(Damageable.class, m -> m.setDamage(m.getDamage() + reduction));
               } else {
                  it.remove();
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent e) {
      Block b = e.getBlock();
      if (b.getType() == Material.LAPIS_ORE || b.getType() == Material.DEEPSLATE_LAPIS_ORE) {
         ItemStack tool = e.getPlayer().getInventory().getItemInMainHand();
         if (!tool.containsEnchantment(Enchantment.SILK_TOUCH)) {
            Map<String, Object> ore = (Map<String, Object>)this.items.get().catalog().settings().getOrDefault("tungsten-ore", Map.of());
            int min = ((Number)ore.getOrDefault("min", 0)).intValue();
            int max = ((Number)(tool.containsEnchantment(Enchantment.FORTUNE) ? ore.getOrDefault("max-fortune", 3) : ore.getOrDefault("max", 1))).intValue();
            int amount = ThreadLocalRandom.current().nextInt(Math.max(1, min + max)) - min;
            e.setDropItems(false);
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), this.items.get().create("mat_tungsten_ore", Math.max(1, amount)));
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW)
   public void onMobDeath(EntityDeathEvent e) {
      if (!(e.getEntity() instanceof Player)) {
         e.getDrops().removeIf(st -> this.items.get().isRemovedVanilla(st.getType()) && this.items.get().defOf(st) == null);
      }
   }

   public interface Founding {
      void camp(Player var1);

      void province(Player var1);

      void book(Player var1);

      default void town(Player p) {
      }

      default void warcamp(Player p) {
      }
   }
}
