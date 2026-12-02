package dev.civnext.paper.civ;

import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.CivContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World.Environment;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class ArtifactService implements Listener {
   public static final Map<String, ArtifactService.Active> ACTIVE = Map.ofEntries(
      Map.entry("nanoplast", new ArtifactService.Active("Нанопласты", 120, 600, true)),
      Map.entry("invis_hat", new ArtifactService.Active("Шапка-невидимка", 120, 600, true)),
      Map.entry("rabbit_feet", new ArtifactService.Active("Кроличьи лапки", 300, 900, false)),
      Map.entry("travel_boots", new ArtifactService.Active("Сапоги путешествий", 300, 900, false)),
      Map.entry("miner_talisman", new ArtifactService.Active("Талисман шахтёра", 900, 1200, false)),
      Map.entry("witch_trick", new ArtifactService.Active("Уловка ведьмы", 22, 240, true)),
      Map.entry("diver", new ArtifactService.Active("Водолаз", 600, 900, false)),
      Map.entry("archer", new ArtifactService.Active("Лучник", 60, 150, false)),
      Map.entry("dragon_scale", new ArtifactService.Active("Чешуя дракона", 300, 600, true))
   );
   private final CivContext ctx;
   private final Map<UUID, Map<String, Long>> activeUntil = new HashMap<>();
   private final Map<UUID, Map<String, Long>> cooldown = new HashMap<>();
   private final Map<UUID, List<ItemStack>> kept = new HashMap<>();
   private final Map<UUID, Location> lastPos = new HashMap<>();

   public ArtifactService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::glutton, 100L, 100L);
   }

   private String artifactOf(ItemStack st) {
      ItemDef d = st == null ? null : this.ctx.items.defOf(st);
      return d == null ? null : d.str("artifact");
   }

   public boolean carries(Player p, String id) {
      for (ItemStack st : p.getInventory().getContents()) {
         if (id.equals(this.artifactOf(st))) {
            return true;
         }
      }

      return false;
   }

   public boolean active(Player p, String id) {
      return System.currentTimeMillis() < this.activeUntil.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(id, 0L);
   }

   private static boolean isArmor(Material m) {
      String n = m.name();
      return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS") || m == Material.ELYTRA;
   }

   /** Лимит артефактов при себе: 3, со Статуей Свободы у цивилизации — 4. */
   public int limit(Player p) {
      return 3 + (this.ctx.wonders.civHas(this.ctx.civ.civOf(this.ctx.civ.resident(p)), "w_statue_of_liberty") ? 1 : 0);
   }

   private int count(Player p) {
      int n = 0;

      for (ItemStack st : p.getInventory().getContents()) {
         if (this.artifactOf(st) != null) {
            n += st.getAmount();
         }
      }

      return n;
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onUse(PlayerInteractEvent e) {
      if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && e.getHand() == EquipmentSlot.HAND) {
         Player p = e.getPlayer();
         ItemStack st = p.getInventory().getItemInMainHand();
         String id = this.artifactOf(st);
         if (id != null) {
            e.setCancelled(true);
            ArtifactService.Active a = ACTIVE.get(id);
            if (a == null) {
               Msg.info(p, "Этот артефакт действует постоянно, пока лежит в инвентаре.");
            } else if (this.count(p) > this.limit(p)) {
               Msg.err(p, "С собой можно носить не больше " + this.limit(p) + " артефактов" + (this.limit(p) > 3 ? " (Статуя Свободы: +1)." : "."));
            } else {
               long now = System.currentTimeMillis();
               long cd = this.cooldown.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(id, 0L);
               if (now < cd) {
                  Msg.err(p, a.name() + ": перезарядка ещё " + Msg.duration(cd - now) + ".");
               } else {
                  this.activeUntil.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(id, now + a.seconds() * 1000L);
                  this.cooldown.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(id, now + a.cooldown() * 1000L);
                  int ticks = a.seconds() * 20;
                  switch (id) {
                     case "rabbit_feet":
                        p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ticks, 1));
                        break;
                     case "travel_boots":
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 1));
                        break;
                     case "miner_talisman":
                        p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, ticks, 1));
                        break;
                     case "witch_trick":
                        p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, ticks, 1));
                        break;
                     case "diver":
                        p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, ticks, 0));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, ticks, 0));
                        break;
                     case "dragon_scale":
                        p.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST, ticks, 1));
                  }

                  if (a.single()) {
                     st.setAmount(st.getAmount() - 1);
                  }

                  Msg.ok(
                     p,
                     a.name()
                        + " активирован на "
                        + Msg.duration(a.seconds() * 1000L)
                        + (a.single() ? " (одноразовый)." : ", откат " + Msg.duration(a.cooldown() * 1000L) + ".")
                  );
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onHit(EntityDamageByEntityEvent e) {
      if (e.getDamager() instanceof Player p && this.active(p, "archer") && e.getCause() == DamageCause.ENTITY_ATTACK) {
         e.setDamage(0.0);
      }

      if (e.getDamager() instanceof AbstractArrow arrow
         && arrow.getShooter() instanceof Player p
         && this.active(p, "archer")
         && e.getEntity() instanceof LivingEntity le) {
         le.setFireTicks(Math.max(le.getFireTicks(), 80));
         le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
      }
   }

   @EventHandler
   public void onShoot(EntityShootBowEvent e) {
      if (e.getEntity() instanceof Player p && this.active(p, "archer") && e.getProjectile() instanceof AbstractArrow a) {
         a.setFireTicks(200);
      }
   }

   /** Шанс сохранить броню при смерти: Арсенал 7,5% + торговый бафф «Оружейный компонент» 12,5%. */
   public double armorKeepChance(Town home) {
      return home == null ? 0.0 : (this.ctx.wonders.townHas(home, "arsenal") ? 0.075 : 0.0) + (this.ctx.trade.buff(home, "weapon_component") > 0 ? 0.125 : 0.0);
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onDeath(PlayerDeathEvent e) {
      Player dead = e.getPlayer();
      Player killer = dead.getKiller();
      if (killer != null && this.carries(killer, "killer_brand") && killer.getWorld().getEnvironment() == Environment.NORMAL) {
         killer.setHealth(Math.min(killer.getAttribute(Attribute.MAX_HEALTH).getValue(), killer.getHealth() + 4.0));
      }

      List<ItemStack> keep = new ArrayList<>();
      e.getDrops().removeIf(st -> {
         if (this.artifactOf(st) != null) {
            keep.add(st.clone());
            return true;
         } else {
            return false;
         }
      });
      // Арсенал (7,5%) и торговый бафф «Оружейный компонент» (+12,5%): жители города с этим шансом сохраняют броню после смерти.
      Town home = this.ctx.civ.townOf(this.ctx.civ.resident(dead));
      double keepChance = this.armorKeepChance(home);
      if (!e.getKeepInventory() && keepChance > 0.0 && ThreadLocalRandom.current().nextDouble() < keepChance) {
         int n = 0;

         for (ItemStack st : List.copyOf(e.getDrops())) {
            if (st != null && isArmor(st.getType())) {
               e.getDrops().remove(st);
               keep.add(st.clone());
               n++;
            }
         }

         if (n > 0) {
            Msg.info(dead, "§7Ваша броня сохранена (" + n + " предм.) — она вернётся после возрождения.");
         }
      }
      if (!keep.isEmpty()) {
         this.kept.put(dead.getUniqueId(), keep);
      }
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent e) {
      List<ItemStack> keep = this.kept.remove(e.getPlayer().getUniqueId());
      if (keep != null) {
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> e.getPlayer().getInventory().addItem(keep.toArray(new ItemStack[0])));
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onItemDamage(PlayerItemDamageEvent e) {
      Player p = e.getPlayer();
      if (this.carries(p, "fortified_tools")) {
         double chance = this.carries(p, "miner_talisman") ? 0.2 : 0.4;
         if (ThreadLocalRandom.current().nextDouble() < chance) {
            e.setCancelled(true);
         }
      }
   }

   private void glutton() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         if (p.getGameMode() == GameMode.SURVIVAL && this.carries(p, "glutton_cache")) {
            Location was = this.lastPos.put(p.getUniqueId(), p.getLocation());
            if (was != null && was.getWorld() == p.getWorld() && !(was.distanceSquared(p.getLocation()) < 1.0)) {
               p.setFoodLevel(Math.min(20, p.getFoodLevel() + 1));
               p.setSaturation(Math.min(p.getFoodLevel(), p.getSaturation() + 1.0F));
            }
         }
      }
   }

   public double structureBonus(Player p) {
      if (!this.carries(p, "engineer")) {
         return 0.0;
      } else {
         return this.carries(p, "conqueror") && ThreadLocalRandom.current().nextBoolean() ? 0.0 : 1.0;
      }
   }

   public int controlBonus(Player p) {
      if (!this.carries(p, "conqueror")) {
         return 0;
      } else {
         return this.carries(p, "engineer") && ThreadLocalRandom.current().nextBoolean() ? 0 : 1;
      }
   }

   public record Active(String name, int seconds, int cooldown, boolean single) {
   }
}
