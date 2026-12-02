package dev.civnext.paper.war;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Ui;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

public final class CannonService implements Listener {
   private final CivContext ctx;
   private final Map<String, CannonService.Cannon> cannons = new HashMap<>();
   private final Map<String, Double> buffer = new HashMap<>();
   private final NamespacedKey shellKey;

   public CannonService(CivContext ctx) {
      this.ctx = ctx;
      this.shellKey = new NamespacedKey(ctx.plugin, "cannon_shell");
   }

   private static String key(Block b) {
      return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
   }

   private boolean chichen(Civilization c) {
      return c != null
         && this.ctx
            .structures
            .values()
            .stream()
            .anyMatch(
               s -> s.def().id().equals("w_chichen_itza")
                  && s.hp() > 0.0
                  && this.ctx.civ.town(s.town()) != null
                  && c.key().equals(this.ctx.civ.town(s.town()).civ())
            );
   }

   private boolean liberty(Civilization c) {
      return c != null
         && this.ctx
            .structures
            .values()
            .stream()
            .anyMatch(
               s -> s.def().id().equals("w_statue_of_liberty")
                  && s.hp() > 0.0
                  && this.ctx.civ.town(s.town()) != null
                  && c.key().equals(this.ctx.civ.town(s.town()).civ())
            );
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onUse(PlayerInteractEvent e) {
      if (e.getHand() == EquipmentSlot.HAND && e.getClickedBlock() != null && e.getAction() == Action.RIGHT_CLICK_BLOCK) {
         Player p = e.getPlayer();
         Block b = e.getClickedBlock();
         CannonService.Cannon c = this.cannons.get(key(b));

         try {
            if (c != null) {
               e.setCancelled(true);
               this.aim(p, c);
               return;
            }

            ItemStack hand = p.getInventory().getItemInMainHand();
            ItemDef d = this.ctx.items.defOf(hand);
            if (d == null || !d.flag("cannon-unit") && !d.flag("build-cannon")) {
               return;
            }

            e.setCancelled(true);
            this.place(p, b.getRelative(0, 1, 0), hand);
         } catch (Msg.Fail f) {
            Msg.err(p, f.getMessage());
         }
      }
   }

   private void place(Player p, Block base, ItemStack hand) {
      if (!this.ctx.warActive) {
         throw Msg.fail("Пушку ставят только во Время Войны.");
      }

      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (c == null) {
         throw Msg.fail("Пушкой пользуются жители цивилизации.");
      }

      int max = this.liberty(c) ? 145 : 130;
      if (base.getY() > max) {
         throw Msg.fail("Пушку нельзя ставить выше " + max + ".");
      }

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -3; dz <= 2; dz++) {
            if (!base.getRelative(dx, -1, dz).getType().isSolid()) {
               throw Msg.fail("Под пушкой нужна ровная площадка 3×6.");
            }
         }
      }

      base.setType(Material.DISPENSER, false);
      base.getRelative(0, 1, 0).setType(Material.POLISHED_BLACKSTONE_WALL, false);
      this.cannons.put(key(base), new CannonService.Cannon(base.getLocation(), p.getUniqueId(), c.key()));
      hand.setAmount(hand.getAmount() - 1);
      Msg.ok(p, "Пушка установлена. ПКМ по ней — наводка и залп (3 TNT).");
   }

   private void aim(Player p, CannonService.Cannon c) {
      List<Ui.Button> b = new ArrayList<>();
      b.add(Ui.Button.of("§e− сила", x -> {
         c.power = Math.max(1, c.power - 1);
         this.aim(x, c);
      }));
      b.add(Ui.Button.of("§e+ сила", x -> {
         c.power = Math.min(10, c.power + 1);
         this.aim(x, c);
      }));
      b.add(Ui.Button.of("§b◀ отклонение", x -> {
         c.deflect = Math.max(-45, c.deflect - 5);
         this.aim(x, c);
      }));
      b.add(Ui.Button.of("§bотклонение ▶", x -> {
         c.deflect = Math.min(45, c.deflect + 5);
         this.aim(x, c);
      }));
      b.add(Ui.Button.of("§c§lОГОНЬ", x -> this.fire(x, c)));
      long left = c.readyAt - System.currentTimeMillis();
      Ui.menu(
         p,
         "§6Пушка",
         List.of(
            "§7Сила: §f" + c.power + "§7 / 10, отклонение: §f" + c.deflect + "°§7 (направление — куда вы смотрите)",
            left > 0L ? "§cПерезарядка: " + Msg.duration(left) : "§aГотова к залпу (3 TNT из инвентаря)"
         ),
         null,
         b,
         2
      );
   }

   private void fire(Player p, CannonService.Cannon c) {
      if (!this.ctx.warActive) {
         throw Msg.fail("Стрелять можно только во Время Войны.");
      }

      long now = System.currentTimeMillis();
      if (now < c.readyAt) {
         throw Msg.fail("Перезарядка ещё " + Msg.duration(c.readyAt - now) + ".");
      }

      if (!p.getInventory().containsAtLeast(new ItemStack(Material.TNT), 3)) {
         throw Msg.fail("Нужно 3 TNT в инвентаре.");
      }

      p.getInventory().removeItem(new ItemStack[]{new ItemStack(Material.TNT, 3)});
      Civilization civ = this.ctx.civ.civs.get(c.civ);
      double cd = 45.0;
      if (this.chichen(civ)) {
         cd *= 0.5;
      }

      if (this.ctx.talents.has(civ, 9, 3)) {
         cd = 0.0;
      }

      c.readyAt = now + (long)(cd * 1000.0);
      float yaw = p.getLocation().getYaw() + c.deflect;
      Vector dir = new Location(c.at.getWorld(), 0.0, 0.0, 0.0, yaw, -35.0F).getDirection().multiply(0.6 + c.power * 0.35);
      Location from = c.at.clone().add(0.5, 2.2, 0.5);
      TNTPrimed tnt = (TNTPrimed)c.at.getWorld().spawn(from, TNTPrimed.class, t -> {
         t.setFuseTicks(200);
         t.setVelocity(dir);
         t.getPersistentDataContainer().set(this.shellKey, PersistentDataType.STRING, c.civ);
      });
      c.at.getWorld().playSound(from, Sound.ENTITY_GENERIC_EXPLODE, 2.0F, 0.5F);
      c.at.getWorld().spawnParticle(Particle.EXPLOSION, from, 2);
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, task -> {
         if (!tnt.isValid()) {
            task.cancel();
         } else {
            if (tnt.isOnGround() || tnt.getLocation().distanceSquared(from) > 65536.0) {
               tnt.setFuseTicks(0);
               task.cancel();
            }
         }
      }, 5L, 1L);
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onBoom(EntityExplodeEvent e) {
      if (e.getEntity() instanceof TNTPrimed t) {
         String civKey = (String)t.getPersistentDataContainer().get(this.shellKey, PersistentDataType.STRING);
         if (civKey != null) {
            e.blockList().clear();
            Civilization shooter = this.ctx.civ.civs.get(civKey);
            Location at = e.getLocation();
            StructureInstance hit = null;
            double best = 6.0;

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.world().equals(at.getWorld().getName()) && !(s.hp() <= 0.0)) {
                  int sx = s.def().footprint().chunksA * 16;
                  int sz = s.def().footprint().chunksB * 16;
                  double dx = Math.max(Math.max(s.cornerX() - at.getX(), 0.0), at.getX() - (s.cornerX() + Math.max(sx, sz)));
                  double dz = Math.max(Math.max(s.cornerZ() - at.getZ(), 0.0), at.getZ() - (s.cornerZ() + Math.max(sx, sz)));
                  double d = Math.hypot(dx, dz);
                  if (d < best) {
                     best = d;
                     hit = s;
                  }
               }
            }

            if (hit != null) {
               Town town = this.ctx.civ.town(hit.town());
               Civilization victim = town == null ? null : this.ctx.civ.civOf(town);
               if (this.ctx.wars.fighting(shooter, victim)) {
                  double dmg = (this.chichen(shooter) ? 75.0 : 50.0) + this.ctx.wonders.structureDamageBonus(shooter);
                  String id = hit.def().id();
                  if (!id.equals("town_hall") && !id.equals("capitol")) {
                     if (id.contains("wall")) {
                        dmg *= 2.0;
                     }

                     // урон по HP (руины при нуле, военный лагерь — снос): блоки не ломаются
                     this.ctx.siege.hit(hit, dmg, null, at);
                     if (hit.hp() <= 0.0) {
                        return;
                     }

                     if (town != null) {
                        this.ctx
                           .townSvc
                           .tell(town, "§cПушка попала в «" + hit.def().nameRu() + "»: " + Math.round(hit.hp()) + "/" + Math.round(hit.def().maxHp()));
                     }
                  } else {
                     boolean cap = id.equals("capitol");
                     double buf = this.buffer.getOrDefault(hit.uid(), cap ? 2000.0 : 1000.0) - dmg;
                     if (buf > 0.0) {
                        this.buffer.put(hit.uid(), buf);
                        this.ctx.townSvc.tell(town, "§cПушки обстреливают " + hit.def().nameRu() + ": буфер " + Math.round(buf));
                     } else {
                        this.buffer.put(hit.uid(), 0.0);
                        if (this.ctx.control.cannonHit(town, shooter, 5)) {
                           this.buffer.put(hit.uid(), cap ? 1000.0 : 500.0);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static final class Cannon {
      final Location at;
      final UUID owner;
      final String civ;
      int power = 5;
      int deflect = 0;
      long readyAt;

      Cannon(Location at, UUID owner, String civ) {
         this.at = at;
         this.owner = owner;
         this.civ = civ;
      }
   }
}
