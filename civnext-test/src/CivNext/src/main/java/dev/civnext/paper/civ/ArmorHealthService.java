package dev.civnext.paper.civ;

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.item.ItemRegistry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Заточка брони на защиту: каждый +1 на надетой части — +1 единица максимального здоровья (½ сердца),
 * части суммируются (модификатор MAX_HEALTH civnext:enh_health на игроке).
 * Заодно приводит предметы CivNext в инвентаре к текущему каталогу: имя предмета (переименования вроде
 * «Ртуть» → «T1 Меркурий») и старый формат заточки брони (enh = 0.25 × N → enh = N, enh_v = 2).
 */
public final class ArmorHealthService implements Listener {
   public static final int VERSION = 2;
   private static final String NS = "civnext";
   private final CivContext ctx;
   private final NamespacedKey keyEnh = new NamespacedKey(NS, "enh");
   private final NamespacedKey keyEnhN = new NamespacedKey(NS, "enh_n");
   private final NamespacedKey keyVersion = new NamespacedKey(NS, "enh_v");
   private final NamespacedKey keyModifier = new NamespacedKey(NS, "enh_health");

   public ArmorHealthService(CivContext ctx) {
      this.ctx = ctx;
   }

   public NamespacedKey keyVersion() {
      return this.keyVersion;
   }

   private boolean isArmor(ItemDef d) {
      return d != null && (d.has("defense") || d.armorClass() != null);
   }

   /** Здоровье от заточки одной части брони (после миграции enh = числу заточек). */
   public double bonusOf(ItemStack st) {
      ItemDef d = this.ctx.items.defOf(st);
      if (!this.isArmor(d)) {
         return 0.0;
      }

      PersistentDataContainer pdc = st.getItemMeta().getPersistentDataContainer();
      return pdc.getOrDefault(this.keyEnhN, PersistentDataType.INTEGER, 0);
   }

   /** Привести предмет к текущему каталогу. true — предмет изменён. */
   public boolean refresh(ItemStack st) {
      ItemDef d = this.ctx.items.defOf(st);
      if (d == null) {
         return false;
      }

      boolean[] changed = new boolean[1];
      st.editMeta(meta -> {
         Component name = meta.hasItemName() ? meta.itemName() : null;
         String plain = name == null ? null : PlainTextComponentSerializer.plainText().serialize(name);
         if (plain != null && !plain.equals(d.name())) {
            meta.itemName(Component.text(d.name(), ItemRegistry.color(d)));
            changed[0] = true;
         }

         PersistentDataContainer pdc = meta.getPersistentDataContainer();
         int n = pdc.getOrDefault(this.keyEnhN, PersistentDataType.INTEGER, 0);
         if (this.isArmor(d) && n > 0 && pdc.getOrDefault(this.keyVersion, PersistentDataType.INTEGER, 0) < VERSION) {
            pdc.set(this.keyEnh, PersistentDataType.DOUBLE, (double)n);
            pdc.set(this.keyVersion, PersistentDataType.INTEGER, VERSION);
            ShopService.setEnhLore(meta, false, n, n);
            changed[0] = true;
         }
      });
      return changed[0];
   }

   public void refresh(Inventory inv) {
      if (inv != null) {
         ItemStack[] items = inv.getContents();

         for (int i = 0; i < items.length; i++) {
            ItemStack st = items[i];
            if (st != null && !st.getType().isAir() && this.refresh(st)) {
               inv.setItem(i, st);
            }
         }
      }
   }

   /** Пересчитать бонус здоровья игрока по надетой броне. */
   public void apply(Player p) {
      AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
      if (attr == null) {
         return;
      }

      double bonus = 0.0;
      ItemStack[] armor = p.getInventory().getArmorContents();
      boolean changed = false;

      for (ItemStack st : armor) {
         if (st != null && !st.getType().isAir()) {
            changed |= this.refresh(st);
            bonus += this.bonusOf(st);
         }
      }

      if (changed) {
         p.getInventory().setArmorContents(armor);
      }

      AttributeModifier old = attr.getModifier(this.keyModifier);
      if (old != null && old.getAmount() == bonus) {
         return;
      }

      if (old != null) {
         attr.removeModifier(this.keyModifier);
      }

      if (bonus > 0.0) {
         attr.addTransientModifier(new AttributeModifier(this.keyModifier, bonus, Operation.ADD_NUMBER));
      }

      if (p.getHealth() > attr.getValue()) {
         p.setHealth(attr.getValue());
      }
   }

   private void later(Player p) {
      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         if (p.isOnline()) {
            this.apply(p);
         }
      });
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      this.refresh(p.getInventory());
      this.refresh(p.getEnderChest());
      this.later(p);
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onArmor(PlayerArmorChangeEvent e) {
      this.later(e.getPlayer());
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onRespawn(PlayerRespawnEvent e) {
      this.later(e.getPlayer());
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onWorld(PlayerChangedWorldEvent e) {
      this.later(e.getPlayer());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onOpen(InventoryOpenEvent e) {
      this.refresh(e.getInventory());
   }
}
