package dev.civnext.paper.war;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class ScoutService implements Listener {
   private final CivContext ctx;
   private final Map<UUID, String> lastCulture = new HashMap<>();
   private final Map<String, Long> lastAlert = new HashMap<>();
   private final Map<String, Long> lastScout = new HashMap<>();
   private final Map<UUID, Long> lastSpotted = new HashMap<>();

   public ScoutService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::scoutTick, 100L, 20L);
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::roadTick, 100L, 40L);
   }

   private void roadTick() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         Town t = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
         if (t != null) {
            Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
            if (mine != null && mine == this.ctx.civ.civOf(t)) {
               boolean station = this.ctx
                  .structures
                  .values()
                  .stream()
                  .anyMatch(s -> s.def().id().equals("road_station") && s.hp() > 0.0 && s.town().equalsIgnoreCase(t.name()));
               if (station) {
                  boolean claim = this.ctx.civ.townAt(p.getLocation().getBlock()) == t;
                  p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, claim ? 1 : 0, true, false, false));
               }
            }
         }
      }
   }

   public String tag(Town t, Player p) {
      if (t.outlaws().contains(p.getUniqueId())) {
         return "OUTLAW";
      }

      Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      Civilization theirs = this.ctx.civ.civOf(t);

      return switch (this.ctx.wars.relation(theirs, mine)) {
         case WAR -> "WAR";
         case HOSTILE -> "HOSTILE";
         case PEACE -> "PEACE";
         case ALLY -> "ALLY";
         default -> "NEUTRAL";
      };
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onMove(PlayerMoveEvent e) {
      if (e.getFrom().getBlockX() >> 4 != e.getTo().getBlockX() >> 4 || e.getFrom().getBlockZ() >> 4 != e.getTo().getBlockZ() >> 4) {
         Player p = e.getPlayer();
         Town t = this.ctx.townAtChunk(p.getWorld().getName(), e.getTo().getBlockX() >> 4, e.getTo().getBlockZ() >> 4);
         String now = t == null ? null : t.name();
         String was = this.lastCulture.put(p.getUniqueId(), now);
         if (t != null && !t.name().equals(was)) {
            Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
            Civilization theirs = this.ctx.civ.civOf(t);
            if (theirs != null && mine != theirs && !this.ctx.wars.allied(mine, theirs)) {
               String key = p.getUniqueId() + "|" + t.name();
               long ms = System.currentTimeMillis();
               if (ms - this.lastAlert.getOrDefault(key, 0L) >= 60000L) {
                  this.lastAlert.put(key, ms);
                  String tag = this.tag(t, p);
                  p.sendActionBar(Component.text("§7Вы вошли в культуру города §f" + t.name() + " §7(«" + theirs.name() + "», " + color(tag) + tag + "§7)"));

                  for (Player o : Bukkit.getOnlinePlayers()) {
                     if (this.ctx.civ.civOf(this.ctx.civ.resident(o)) == theirs) {
                        o.sendMessage("§6[Civ] §r" + color(tag) + p.getName() + " (" + tag + ")§7 пересёк границу культуры города " + t.name() + ".");
                     }
                  }
               }
            }
         }
      }
   }

   private static String color(String tag) {
      return switch (tag) {
         case "WAR" -> "§c";
         case "HOSTILE", "OUTLAW" -> "§e";
         case "PEACE" -> "§b";
         default -> "§7";
      };
   }

   private int rate(Town t) {
      for (String u : t.upgrades()) {
         if (u.startsWith("scoutrate:")) {
            return Integer.parseInt(u.substring(10));
         }
      }

      return this.ctx.plugin.getConfig().getInt("war.scout.rate-seconds", 30);
   }

   private void scoutTick() {
      long ms = System.currentTimeMillis();
      double half = this.ctx.plugin.getConfig().getDouble("war.scout.square", 400.0) / 2.0;

      for (StructureInstance s : this.ctx.structures.values()) {
         String id = s.def().id();
         if ((id.equals("scout_tower") || id.equals("scout_ship")) && !(s.hp() <= 0.0)) {
            Town t = this.ctx.civ.town(s.town());
            if (t != null) {
               String key = t.name() + "#" + s.uid();
               if (ms - this.lastScout.getOrDefault(key, 0L) >= this.rate(t) * 1000L) {
                  this.lastScout.put(key, ms);
                  World w = Bukkit.getWorld(s.world());
                  if (w != null) {
                     int sx = s.def().footprint().chunksA * 16;
                     int sz = s.def().footprint().chunksB * 16;
                     double cx = s.cornerX() + sx / 2.0;
                     double cz = s.cornerZ() + sz / 2.0;
                     double r = half * (this.hasWonder(t, "w_great_lighthouse") ? 1.5 : 1.0);

                     for (Player p : w.getPlayers()) {
                        Location l = p.getLocation();
                        if (!(Math.abs(l.getX() - cx) > r) && !(Math.abs(l.getZ() - cz) > r) && !this.ctx.artifacts.active(p, "invis_hat")) {
                           String tag = this.tag(t, p);
                           if (tag.equals("WAR") || tag.equals("HOSTILE") || tag.equals("OUTLAW")) {
                              this.report(s, t, p, tag, l, ms);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /**
    * Как на VimeWorld/Cristalix: всей цивилизации — «[Разведка] Башня разведчиков (город) засекла Ник [ТЕГ] (WAR) на x y z»
    * (координаты копируются кликом), а самому засечённому — рамка «== Вас засекла … ==» в чат и actionbar.
    */
   private void report(StructureInstance s, Town t, Player p, String tag, Location l, long ms) {
      String verb = s.def().id().equals("scout_ship") ? " засёк " : " засекла ";
      Civilization owner = this.ctx.civ.civOf(t);
      Civilization theirs = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      String coords = l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
      Component msg = Component.text("§6[Разведка] §e" + s.def().nameRu() + " §7(" + t.name() + ")" + verb + "§f" + p.getName())
         .append(Component.text(theirs == null || theirs.tag() == null || theirs.tag().isBlank() ? "" : " §8[" + theirs.tag() + "]"))
         .append(Component.text(" " + color(tag) + "(" + tag + ")§7 на "))
         .append(
            Component.text("§f§n" + coords)
               .clickEvent(ClickEvent.copyToClipboard(coords))
               .hoverEvent(HoverEvent.showText(Component.text("§7Нажмите — скопировать координаты")))
         );

      for (Player o : Bukkit.getOnlinePlayers()) {
         Resident ro = this.ctx.civ.resident(o);
         if (owner != null && this.ctx.civ.civOf(ro) == owner && !ro.toggles().contains("scouts-off")) {
            o.sendMessage(msg);
         }
      }

      if (ms - this.lastSpotted.getOrDefault(p.getUniqueId(), 0L) >= 15000L) {
         this.lastSpotted.put(p.getUniqueId(), ms);
         String who = s.def().nameRu() + " города " + t.name();
         p.sendMessage("§c== Вас" + verb + who + " ==");
         p.sendActionBar(Component.text("§c⚠ Вас" + verb + who));
         p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.7F, 0.6F);
      }
   }

   private boolean hasWonder(Town t, String id) {
      Civilization c = this.ctx.civ.civOf(t);

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(id)) {
            Town o = this.ctx.civ.town(s.town());
            if (o != null && c != null && c.key().equals(o.civ())) {
               return true;
            }
         }
      }

      return false;
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onLava(PlayerBucketEmptyEvent e) {
      if (e.getBucket() == Material.LAVA_BUCKET && !e.getPlayer().hasPermission("civnext.bypass")) {
         Block b = e.getBlockClicked().getRelative(e.getBlockFace());
         Town t = this.ctx.townAtChunk(b.getWorld().getName(), b.getX() >> 4, b.getZ() >> 4);
         Town home = this.ctx.civ.townOf(this.ctx.civ.resident(e.getPlayer()));
         if (t == null || home == null || t != home) {
            e.setCancelled(true);
            Msg.err(e.getPlayer(), "Лаву можно ставить только в культуре своего города.");
         }
      }
   }
}
