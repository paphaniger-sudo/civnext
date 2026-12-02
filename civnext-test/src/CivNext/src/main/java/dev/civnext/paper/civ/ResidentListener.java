package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.paper.CivContext;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class ResidentListener implements Listener {
   private final CivContext ctx;

   public ResidentListener(CivContext ctx) {
      this.ctx = ctx;
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      boolean fresh = this.ctx.civ.resident(p.getUniqueId()) == null;
      Resident r = this.ctx.civ.resident(p);
      r.setLastSeen(System.currentTimeMillis());
      if (fresh) {
         FileConfiguration cfg = this.ctx.plugin.getConfig();
         r.setCoins(cfg.getDouble("economy.starting-coins", 200.0));
         r.setPvpProtectedUntil(System.currentTimeMillis() + cfg.getLong("economy.pvp-timer-minutes", 120L) * 60000L);
         Msg.info(
            p,
            "Добро пожаловать! На счёте §6"
               + Msg.coins(r.coins())
               + "§r, защита новичка от PvP на "
               + cfg.getLong("economy.pvp-timer-minutes", 120L)
               + " мин (/res pvptimer — снять)."
         );
         Msg.info(p, "§7Начните с книги рецептов §f/res book§7 и лагеря §f/camp§7. Всё о себе — §f/res§7.");
      }

      this.joinlog(p, "§a+ ");
      Civilization civ = this.ctx.civ.civOf(r);
      if (civ != null && !civ.motd().isEmpty()) {
         Msg.info(p, "§eНовость дня: §f" + civ.motd());
      }
   }

   private void joinlog(Player p, String mark) {
      Civilization civ = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (civ != null) {
         for (Player o : Bukkit.getOnlinePlayers()) {
            if (o != p && this.ctx.civ.civOf(this.ctx.civ.resident(o)) == civ && this.ctx.civ.resident(o).toggles().contains("joinlog")) {
               o.sendMessage("§6[Civ] §r" + mark + p.getName() + (mark.contains("+") ? " §7зашёл на сервер" : " §7вышел"));
            }
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      Resident r = this.ctx.civ.resident(e.getPlayer().getUniqueId());
      if (r != null) {
         r.setLastSeen(System.currentTimeMillis());
      }

      if (r != null) {
         this.joinlog(e.getPlayer(), "§c- ");
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onKill(EntityDeathEvent e) {
      Player killer = e.getEntity().getKiller();
      if (killer != null && e.getEntityType() != EntityType.PLAYER) {
         double v = this.ctx.plugin.getConfig().getDouble("economy.mob-coins." + e.getEntityType().name().toLowerCase(Locale.ROOT), 0.0);
         if (!(v <= 0.0)) {
            this.ctx.civ.resident(killer).deposit(v);
            killer.sendActionBar(Component.text("+" + Msg.num(v) + " монет", NamedTextColor.GOLD));
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onMine(BlockBreakEvent e) {
      Material m = e.getBlock().getType();
      String key = m.name().toLowerCase(Locale.ROOT).replace("deepslate_", "");
      double v = this.ctx.plugin.getConfig().getDouble("economy.ore-coins." + key, 0.0);
      if (!(v <= 0.0) && !e.getPlayer().getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH)) {
         this.ctx.civ.resident(e.getPlayer()).deposit(v);
      }
   }
}
