package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.NamespacedKey;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Игровые (не экономические) эффекты построек и чудес, действующие на игроков:
 * <ul>
 * <li>Колосс: урон +1; регенерация во вражеской культуре; ультра-бафф Колосс+Чичен-Ица — +1 сердце;</li>
 * <li>Висячие сады: регенерация 1 хп / 2 с в своей культуре;</li>
 * <li>Военная база: регенерация в культуре города;</li>
 * <li>Великий маяк: защита брони +0.175 (эффект «Броня» как доп. очки защиты);</li>
 * <li>Эйфелева башня: часть военных баффов врагов (талант-урон, Колосс) не действует на вашей земле;</li>
 * <li>Ингерманланд: урон +1 участникам обороны в культуре своего города.</li>
 * </ul>
 */
public final class StructurePerksService implements Listener {
   private static final String HEART_KEY = "civnext_wonder_heart";
   private static final String ARMOR_KEY = "civnext_lighthouse_armor";
   private final CivContext ctx;
   private final Map<UUID, Integer> regenTick = new HashMap<>();

   public StructurePerksService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 80L, 40L);
   }

   private Civilization civOf(Player p) {
      return this.ctx.civ.civOf(this.ctx.civ.resident(p));
   }

   /** Город, в культуре которого стоит игрок (приват — приоритетно), или null. */
   private Town cultureAt(Location l) {
      return this.ctx.camps.cultureOwner(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
   }

   private boolean inOwnCulture(Player p, Civilization c) {
      Town t = this.cultureAt(p.getLocation());
      return t != null && c != null && c.key().equals(t.civ());
   }

   private boolean inEnemyCulture(Player p, Civilization c) {
      Town t = this.cultureAt(p.getLocation());
      Civilization o = t == null ? null : this.ctx.civ.civOf(t);
      return o != null && c != null && o != c && this.ctx.wars.hostile(c, o);
   }

   /** Эйфелева башня у владельца земли гасит чужие военные баффы. */
   private boolean eiffelShield(Player attacker) {
      Town t = this.cultureAt(attacker.getLocation());
      Civilization land = t == null ? null : this.ctx.civ.civOf(t);
      Civilization mine = this.civOf(attacker);
      return land != null && land != mine && this.ctx.wonders.civHas(land, "w_eiffel_tower");
   }

   private boolean militaryBaseNear(Player p, Civilization c) {
      Town t = this.cultureAt(p.getLocation());
      return t != null && c != null && c.key().equals(t.civ()) && this.ctx.wonders.townHas(t, "military_base");
   }

   private void tick() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         Civilization c = this.civOf(p);
         this.applyHearts(p, c);
         this.applyArmor(p, c);
         this.speedTick(p);
         if (c != null && !p.isDead()) {
            boolean regen = false;
            boolean own = this.inOwnCulture(p, c);
            if (own && (this.ctx.wonders.civHas(c, "w_hanging_gardens") || this.militaryBaseNear(p, c))) {
               regen = true;
            }

            if (!regen && this.ctx.wonders.civHas(c, "w_colossus") && this.inEnemyCulture(p, c)) {
               regen = true;
            }

            if (regen) {
               // 1 хп каждые 2 секунды (тик = 40 тиков)
               AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
               double cap = max == null ? 20.0 : max.getValue();
               if (p.getHealth() < cap) {
                  p.setHealth(Math.min(cap, p.getHealth() + 1.0));
               }
            }
         }
      }
   }

   private static NamespacedKey key(String s) {
      return new NamespacedKey("civnext", s);
   }

   private void setModifier(Player p, Attribute attr, String k, double amount) {
      AttributeInstance inst = p.getAttribute(attr);
      if (inst != null) {
         NamespacedKey nk = key(k);
         AttributeModifier cur = null;

         for (AttributeModifier m : inst.getModifiers()) {
            if (m.getKey().equals(nk)) {
               cur = m;
            }
         }

         if (cur != null && Math.abs(cur.getAmount() - amount) < 1.0E-6) {
            return;
         }

         if (cur != null) {
            inst.removeModifier(cur);
         }

         if (amount != 0.0) {
            inst.addModifier(new AttributeModifier(nk, amount, Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
         }
      }
   }

   private void applyHearts(Player p, Civilization c) {
      double add = c != null && this.ctx.wonders.pair(c, "w_colossus", "w_chichen_itza") ? 2.0 : 0.0;
      this.setModifier(p, Attribute.MAX_HEALTH, HEART_KEY, add);
   }

   private void applyArmor(Player p, Civilization c) {
      // «Защита брони +0.175» — переводим в очки брони (+0.175 × 4 ≈ 0.7 очка защиты)
      double add = c != null && this.ctx.wonders.civHas(c, "w_great_lighthouse") ? 0.7 : 0.0;
      this.setModifier(p, Attribute.ARMOR, ARMOR_KEY, add);
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onHit(EntityDamageByEntityEvent e) {
      if (e.getDamager() instanceof Player a && e.getEntity() instanceof Player) {
         Civilization c = this.civOf(a);
         if (c != null && !this.eiffelShield(a)) {
            double bonus = 0.0;
            if (this.ctx.wonders.civHas(c, "w_colossus")) {
               bonus++;
            }

            if (this.ctx.wonders.civHas(c, "w_ingermanland") && this.inOwnCulture(a, c)) {
               bonus++;
            }

            if (bonus > 0.0) {
               e.setDamage(e.getDamage() + bonus);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onDamaged(EntityDamageEvent e) {
      // Ингерманланд: −10% урона по защитникам в культуре своего города
      if (e.getEntity() instanceof Player v) {
         Civilization c = this.civOf(v);
         if (c != null && this.ctx.wonders.civHas(c, "w_ingermanland") && this.inOwnCulture(v, c)) {
            e.setDamage(e.getDamage() * 0.9);
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.regenTick.remove(e.getPlayer().getUniqueId());
   }

   /** Ускорение от военной базы во Время Войны в культуре города (Скорость I). */
   public void speedTick(Player p) {
      Civilization c = this.civOf(p);
      if (c != null && this.ctx.warActive && this.militaryBaseNear(p, c)) {
         PotionEffect cur = p.getPotionEffect(PotionEffectType.SPEED);
         if (cur == null || cur.getDuration() <= 60) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false, false));
         }
      }
   }
}
