package dev.civnext.paper.civ;

import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.CivContext;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Броня Души (вики «Вооружение»). Полный сет из четырёх частей (предметы mat_soul_*, armor-class «soul»):
 * постоянная Регенерация I; весь урон выше 3,5 снижается вдвое (8 → 4); урон от игроков не больше потолка
 * (в подземелье и в обычном мире он разный). Здоровье (+6 сердец) даёт сам предмет атрибутом.
 * В Мире Боссов работает небесная броня, поэтому здесь эффекты душ выключены.
 */
public final class SoulArmorListener implements Listener {
   private final CivContext ctx;
   /** Кому регенерацию выдали мы (чтобы при снятии сета убрать именно её, а не чужую). */
   private final java.util.Set<java.util.UUID> granted = new java.util.HashSet<>();

   public SoulArmorListener(CivContext ctx) {
      this.ctx = ctx;
   }

   /** Раз в 2 секунды обновляет Регенерацию I у владельцев полного сета (снял сет — эффект кончается сам за пять секунд). */
   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, () -> {
         for (Player p : Bukkit.getOnlinePlayers()) {
            if (this.active(p)) {
               p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 0, true, false, true));
               this.granted.add(p.getUniqueId());
            }
         }
      }, 40L, 40L);
   }

   /** На игроке полный сет Брони Души (все четыре части). */
   public boolean fullSet(Player p) {
      ItemStack[] armor = p.getInventory().getArmorContents();
      if (armor.length < 4) {
         return false;
      }

      for (ItemStack st : armor) {
         ItemDef d = st == null || st.getType().isAir() ? null : this.ctx.items.defOf(st);
         if (d == null || !"soul".equals(d.armorClass())) {
            return false;
         }
      }

      return true;
   }

   private boolean active(Player p) {
      return !this.ctx.arena.isArena(p.getWorld()) && this.fullSet(p);
   }

   /** Урон по владельцу сета после правил Души: делится вдвое, если больше порога; от игроков — не выше потолка. */
   public double reduce(double damage, boolean fromHuman, boolean dungeon) {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      double out = damage;
      if (out > cfg.getDouble("soul.halve-above", 3.5)) {
         out /= 2.0;
      }

      if (fromHuman) {
         double cap = cfg.getDouble(dungeon ? "soul.max-human-damage-dungeon" : "soul.max-human-damage-world", dungeon ? 5.0 : 6.0);
         if (cap > 0.0) {
            out = Math.min(out, cap);
         }
      }

      return out;
   }

   @SuppressWarnings("deprecation")
   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onDamage(EntityDamageEvent e) {
      if (e.getEntity() instanceof Player p && this.active(p) && !(e instanceof EntityDamageByEntityEvent pe && dev.civnext.paper.mob.MobService.pureHit(pe))) {
         Entity by = e instanceof EntityDamageByEntityEvent ee ? ee.getDamager() : null;
         if (by instanceof Projectile pr && pr.getShooter() instanceof Entity sh) {
            by = sh;
         }

         e.setDamage(this.reduce(e.getDamage(), by instanceof Player, this.ctx.dungeon.inside(p.getLocation())));
         // у Брони Души своей защиты нет, а удар моба считает ванильную броню (набор «незерит») — её снимаем, чтобы осталось ровно «вдвое»
         if (e.isApplicable(EntityDamageEvent.DamageModifier.ARMOR)) {
            e.setDamage(EntityDamageEvent.DamageModifier.ARMOR, 0.0);
         }
      }
   }

   /** Сняли часть сета — наша Регенерация сразу пропадает (а не через пять секунд). */
   @EventHandler(priority = EventPriority.MONITOR)
   public void onArmor(PlayerArmorChangeEvent e) {
      Player p = e.getPlayer();
      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         if (p.isOnline() && this.granted.contains(p.getUniqueId()) && !this.active(p)) {
            this.granted.remove(p.getUniqueId());
            p.removePotionEffect(PotionEffectType.REGENERATION);
         }
      });
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.granted.remove(e.getPlayer().getUniqueId());
   }
}