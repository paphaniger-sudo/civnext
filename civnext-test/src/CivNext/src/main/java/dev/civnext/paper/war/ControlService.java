package dev.civnext.paper.war;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

public final class ControlService implements Listener {
   private final CivContext ctx;
   private final Map<String, ControlService.Cb> blocks = new LinkedHashMap<>();
   private final Map<String, List<int[]>> markerCache = new HashMap<>();
   private final Map<UUID, String> roomChoice = new HashMap<>();
   private int knownStructures = -1;

   public ControlService(CivContext ctx) {
      this.ctx = ctx;
   }

   private List<int[]> markers(StructureInstance s) {
      return this.markerCache.computeIfAbsent(s.uid(), k -> {
         List<int[]> out = new ArrayList<>();

         try {
            Template t = this.ctx.construction.template(s.def(), s.templateFile());

            for (TemplateBlock b : t.markers()) {
               int kind = switch (b.marker()) {
                  case "control" -> 0;
                  case "revive" -> 1;
                  default -> -1;
               };
               if (kind >= 0) {
                  out.add(new int[]{kind, s.cornerX() + b.x(), s.cornerY() + b.y(), s.cornerZ() + b.z()});
               }
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Контрольные блоки " + s.uid() + ": " + e.getMessage());
         }

         return out;
      });
   }

   private static boolean core(StructureInstance s) {
      String id = s.def().id();
      return id.equals("town_hall") || id.equals("capitol");
   }

   private void refresh() {
      if (this.knownStructures != this.ctx.structures.size()) {
         this.knownStructures = this.ctx.structures.size();
         Map<String, ControlService.Cb> old = new HashMap<>(this.blocks);
         this.blocks.clear();

         for (StructureInstance s : this.ctx.structures.values()) {
            if (core(s)) {
               for (int[] m : this.markers(s)) {
                  if (m[0] == 0) {
                     ControlService.Cb c = new ControlService.Cb(s.town(), s.uid(), s.world(), m[1], m[2], m[3]);
                     ControlService.Cb was = old.get(c.key());
                     c.max = this.maxHp(s);
                     c.hp = was == null ? c.max : Math.min(was.hp, c.max);
                     c.holo = was == null ? null : was.holo;
                     this.blocks.put(c.key(), c);
                  }
               }
            }
         }
      }
   }

   public int maxHp(StructureInstance s) {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      Town ot = this.ctx.civ.town(s.town());
      Civilization oc = ot == null ? null : this.ctx.civ.civOf(ot);
      int castles = oc == null
         ? 0
         : (int)this.ctx
            .structures
            .values()
            .stream()
            .filter(
               x -> x.def().id().equals("castle") && x.hp() > 0.0 && this.ctx.civ.town(x.town()) != null && oc.key().equals(this.ctx.civ.town(x.town()).civ())
            )
            .count();
      int forts = oc == null
         ? 0
         : (int)this.ctx
            .structures
            .values()
            .stream()
            .filter(
               x -> x.def().id().equals("fortress")
                  && x.hp() > 0.0
                  && this.ctx.civ.town(x.town()) != null
                  && oc.key().equals(this.ctx.civ.town(x.town()).civ())
            )
            .count();
      int extra = Math.min(32, 4 * castles) + Math.min(40, 5 * forts) + this.ctx.wonders.controlExtra(ot);
      double tal = 1.0 + this.ctx.talents.value(oc, 7, 3, 0.15) + this.ctx.talents.value(oc, 10, 1, 0.4) + this.ctx.wonders.controlPct(oc);
      if (!s.def().id().equals("capitol")) {
         return (int)Math.round(cfg.getInt("war.control.town-hall-hp", 20) * tal) + extra;
      }

      Town t = this.ctx.civ.town(s.town());
      Civilization c = t == null ? null : this.ctx.civ.civOf(t);
      int era = c == null ? 0 : this.ctx.research.era(c);
      int base = cfg.getInt("war.control.capitol-hp", 50);
      int per = cfg.getInt("war.control.capitol-hp-per-era", 10);
      return (int)Math.round(Math.min(cfg.getInt("war.control.capitol-hp-max", 100), base + per * Math.max(0, era - 1)) * tal) + extra;
   }

   public List<ControlService.Cb> of(Town t) {
      this.refresh();
      List<ControlService.Cb> out = new ArrayList<>();

      for (ControlService.Cb c : this.blocks.values()) {
         if (c.town.equalsIgnoreCase(t.name())) {
            out.add(c);
         }
      }

      return out;
   }

   public String summary(Town t) {
      List<ControlService.Cb> l = this.of(t);
      long alive = l.stream().filter(c -> c.hp > 0).count();
      return alive + "/" + l.size() + (l.isEmpty() ? "" : " (прочность " + l.get(0).max + ")");
   }

   public void resetAll() {
      this.knownStructures = -1;
      this.refresh();

      for (ControlService.Cb c : this.blocks.values()) {
         StructureInstance s = this.ctx.structures.get(c.uid);
         c.max = s == null ? c.max : this.maxHp(s);
         c.hp = c.max;
         World w = Bukkit.getWorld(c.world);
         if (w != null) {
            w.getBlockAt(c.x, c.y, c.z).setType(Material.OBSIDIAN, false);
         }
      }

      this.tickHolograms();
   }

   public void tickHolograms() {
      this.refresh();

      for (ControlService.Cb c : this.blocks.values()) {
         World w = Bukkit.getWorld(c.world);
         if (w != null && w.isChunkLoaded(c.x >> 4, c.z >> 4)) {
            TextDisplay d = c.holo == null ? null : (Bukkit.getEntity(c.holo) instanceof TextDisplay td ? td : null);
            if (c.hp <= 0) {
               if (d != null) {
                  d.remove();
               }

               c.holo = null;
            } else {
               if (d == null) {
                  d = (TextDisplay)w.spawn(new Location(w, c.x + 0.5, c.y + 1.6, c.z + 0.5), TextDisplay.class, e -> {
                     e.setBillboard(Billboard.CENTER);
                     e.setPersistent(false);
                     e.setSeeThrough(true);
                  });
                  c.holo = d.getUniqueId();
               }

               d.text(Component.text("§c⛨ Контрольный блок\n§f" + c.hp + " / " + c.max));
            }
         }
      }
   }

   public void clearHolograms() {
      for (ControlService.Cb c : this.blocks.values()) {
         if (c.holo != null && Bukkit.getEntity(c.holo) != null) {
            Bukkit.getEntity(c.holo).remove();
         }

         c.holo = null;
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBreak(BlockBreakEvent e) {
      this.refresh();
      Block b = e.getBlock();
      ControlService.Cb c = this.blocks.get(b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ());
      if (c != null) {
         e.setCancelled(true);
         Player p = e.getPlayer();
         Town t = this.ctx.civ.town(c.town);
         if (t != null) {
            Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
            Civilization theirs = this.ctx.civ.civOf(t);
            if (!this.ctx.warActive) {
               Msg.err(p, "Контрольный блок можно ломать только во Время Войны (" + this.ctx.wars.nextWarText() + ").");
            } else if (mine != null && this.ctx.wars.atWar(mine, theirs)) {
               if (c.hp > 0) {
                  int dmg = 1
                     + (this.ctx.talents.has(mine, 9, 1) && !this.ctx.wonders.civHas(theirs, "w_council_of_eight") && ThreadLocalRandom.current().nextDouble() < 0.75 ? 1 : 0)
                     + this.ctx.artifacts.controlBonus(p)
                     + this.ctx.wonders.structureDamageBonus(mine);
                  c.hp = Math.max(0, c.hp - dmg);
                  b.getWorld().spawnParticle(Particle.CRIT, b.getLocation().add(0.5, 1.0, 0.5), 20, 0.3, 0.3, 0.3, 0.1);
                  b.getWorld().playSound(b.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.8F, 1.4F);
                  p.sendActionBar(Component.text("§c⛨ Контрольный блок " + t.name() + ": " + c.hp + " / " + c.max));
                  if (c.hp == c.max - 1 || c.hp % 5 == 0) {
                     this.ctx.townSvc.tell(t, "§c§lКонтрольный блок ратуши атакован! §7(" + c.x + " " + c.y + " " + c.z + ", " + c.hp + "/" + c.max + ")");
                  }

                  this.tickHolograms();
                  if (c.hp <= 0) {
                     b.setType(Material.AIR, false);
                     b.getWorld().spawnParticle(Particle.EXPLOSION, b.getLocation().add(0.5, 0.5, 0.5), 3);
                     long alive = this.of(t).stream().filter(x -> x.hp > 0).count();
                     this.announceDestroyed(t, theirs, mine, alive);
                     if (alive == 0L) {
                        this.ctx.wars.capture(t, mine);
                     }
                  }
               }
            } else {
               Msg.err(p, "Контрольные блоки ломают только цивилизации, воюющие с «" + (theirs == null ? "?" : theirs.name()) + "».");
            }
         }
      }
   }

   private List<Location> revivePoints(Town t) {
      List<Location> out = new ArrayList<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         if (core(s) && s.town().equalsIgnoreCase(t.name())) {
            World w = Bukkit.getWorld(s.world());
            if (w != null) {
               for (int[] m : this.markers(s)) {
                  if (m[0] == 1) {
                     out.add(new Location(w, m[1] + 0.5, m[2], m[3] + 0.5));
                  }
               }
            }
         }
      }

      return out;
   }

   private Location warRoom(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Civilization c = this.ctx.civ.civOf(r);
      if (c == null) {
         return null;
      }

      Location camp = this.ctx.warcamps.respawnFor(p);
      if (camp != null) {
         return camp;
      }

      Town cap = this.ctx.civ.town(c.capital());
      List<Location> pts = cap != null && !cap.captured() && c.key().equals(cap.civ()) ? this.revivePoints(cap) : List.of();
      if (pts.isEmpty()) {
         Town home = this.ctx.civ.townOf(r);
         if (home != null) {
            pts = this.revivePoints(home);
         }
      }

      return pts.isEmpty() ? null : pts.get(ThreadLocalRandom.current().nextInt(pts.size()));
   }

   public int respawnDelay(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Civilization c = this.ctx.civ.civOf(r);
      if (c == null) {
         return 0;
      }

      Town cap = this.ctx.civ.town(c.capital());
      int broken = cap == null ? 0 : (int)this.of(cap).stream().filter(x -> x.hp <= 0).count();
      int online = 0;

      for (Player o : Bukkit.getOnlinePlayers()) {
         if (this.ctx.civ.civOf(this.ctx.civ.resident(o)) == c) {
            online++;
         }
      }

      Town home = this.ctx.civ.townOf(r);
      int towns = (int)this.ctx.civ.townsOf(c).stream().filter(t -> !t.captured()).count();
      double d = 5 + 6 * broken + online + ((home == null ? 0 : home.residents().size()) + towns) / 2.0;
      d -= Math.min(45, 15 * this.ctx.trade.civBuff(c, "medicine"));
      d -= this.ctx.warcamps.respawnBonus(p);
      if (this.ctx.wonders.civHas(c, "w_chichen_itza")) {
         d = Math.min(d, 30.0);
      }

      return (int)Math.max(1L, Math.round(d * this.ctx.plugin.getConfig().getDouble("war.respawn.factor", 1.0)));
   }

   @EventHandler
   public void onDeath(PlayerDeathEvent e) {
      if (this.ctx.warActive && this.ctx.civ.civOf(this.ctx.civ.resident(e.getPlayer())) != null) {
         this.roomChoice.remove(e.getPlayer().getUniqueId());
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onRespawn(PlayerRespawnEvent e) {
      if (this.ctx.warActive) {
         Player p = e.getPlayer();
         Location room = this.warRoom(p);
         if (room != null) {
            e.setRespawnLocation(room);
            int delay = this.respawnDelay(p);
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
               if (p.isOnline()) {
                  GameMode was = p.getGameMode() == GameMode.SPECTATOR ? GameMode.SURVIVAL : p.getGameMode();
                  p.setGameMode(GameMode.SPECTATOR);
                  p.sendTitle("§cВоенная комната", "§7Возрождение через " + delay + " с", 5, delay * 20, 10);
                  Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
                     if (p.isOnline()) {
                        p.teleport(room);
                        p.setGameMode(was);
                        Msg.info(p, "Вы в военной комнате. Табличками «◀ / ▶ / Возродиться» выберите город, куда перенестись.");
                     }
                  }, delay * 20L);
               }
            });
         }
      }
   }

   public boolean roomSign(Player p, StructureInstance cap, Block b) {
      String marker = null;

      try {
         Template t = this.ctx.construction.template(cap.def(), cap.templateFile());

         for (TemplateBlock tb : t.markers()) {
            if (cap.cornerX() + tb.x() == b.getX() && cap.cornerY() + tb.y() == b.getY() && cap.cornerZ() + tb.z() == b.getZ()) {
               marker = tb.marker();
            }
         }
      } catch (IOException ignored) {
         return false;
      }

      if (marker != null && List.of("prev", "next", "respawn", "respawndata").contains(marker)) {
         Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
         Town capTown = this.ctx.civ.town(cap.town());
         if (c != null && capTown != null && c == this.ctx.civ.civOf(capTown)) {
            List<Town> list = this.ctx.civ.townsOf(c).stream().filter(t -> !t.captured()).toList();
            if (list.isEmpty()) {
               return true;
            }

            String cur = this.roomChoice.getOrDefault(p.getUniqueId(), list.get(0).name());
            int i = 0;

            for (int k = 0; k < list.size(); k++) {
               if (list.get(k).name().equalsIgnoreCase(cur)) {
                  i = k;
               }
            }

            switch (marker) {
               case "prev":
                  i = Math.floorMod(i - 1, list.size());
                  break;
               case "next":
                  i = Math.floorMod(i + 1, list.size());
                  break;
               case "respawn":
                  List<Location> pts = this.revivePoints(list.get(i));
                  if (pts.isEmpty()) {
                     Msg.err(p, "У города " + list.get(i).name() + " нет точек возрождения.");
                     return true;
                  }

                  p.teleport(pts.get(ThreadLocalRandom.current().nextInt(pts.size())));
                  Msg.ok(p, "Вы перенеслись в " + list.get(i).name() + ".");
                  return true;
            }

            this.roomChoice.put(p.getUniqueId(), list.get(i).name());
            Msg.info(p, "Военная комната: выбран город §f" + list.get(i).name() + "§7 — табличка «Возродиться» перенесёт туда.");
            return true;
         } else {
            Msg.err(p, "Это военная комната чужой цивилизации.");
            return true;
         }
      } else {
         return false;
      }
   }

   public boolean cannonHit(Town t, Civilization by, int dmg) {
      for (ControlService.Cb c : this.of(t)) {
         if (c.hp > 0) {
            c.hp = Math.max(0, c.hp - dmg);
            this.tickHolograms();
            if (c.hp > 0) {
               this.ctx.townSvc.tell(t, "§cПушки бьют по контрольному блоку: " + c.hp + "/" + c.max);
               return false;
            }

            World w = Bukkit.getWorld(c.world);
            if (w != null) {
               w.getBlockAt(c.x, c.y, c.z).setType(Material.AIR, false);
            }

            long alive = this.of(t).stream().filter(x -> x.hp > 0).count();
            this.announceDestroyed(t, this.ctx.civ.civOf(t), by, alive);
            if (alive == 0L) {
               this.ctx.wars.capture(t, by);
            }

            return true;
         }
      }

      return false;
   }

   /** Обеим цивилизациям целиком, как «[Цивилизация] Мы уничтожили один из Контрольных Блоков в Городе …» на Cristalix. */
   private void announceDestroyed(Town t, Civilization owner, Civilization by, long alive) {
      if (by != null) {
         this.ctx.townSvc.tellCiv(by, "§a⚔ Мы уничтожили один из Контрольных блоков в городе §f" + t.name() + "§a! Осталось: §f" + alive + "§a.");
      }

      if (owner != null && owner != by) {
         this.ctx.townSvc.tellCiv(owner, "§c⛨ Враг уничтожил Контрольный блок в городе §f" + t.name() + "§c! Осталось: §f" + alive + "§c.");
      }
   }

   public List<String> describe(Town t) {
      List<String> out = new ArrayList<>();

      for (ControlService.Cb c : this.of(t)) {
         out.add("cb " + c.x + " " + c.y + " " + c.z + " hp " + c.hp + "/" + c.max);
      }

      return out;
   }

   public int devHit(Town t, Civilization by, int times) {
      int destroyed = 0;

      for (ControlService.Cb c : this.of(t)) {
         if (c.hp > 0) {
            c.hp = Math.max(0, c.hp - times);
            if (c.hp == 0) {
               destroyed++;
               World w = Bukkit.getWorld(c.world);
               if (w != null) {
                  w.getBlockAt(c.x, c.y, c.z).setType(Material.AIR, false);
               }
            }
         }
      }

      if (this.of(t).stream().allMatch(x -> x.hp <= 0) && !this.of(t).isEmpty()) {
         this.ctx.wars.capture(t, by);
      }

      return destroyed;
   }

   public static final class Cb {
      final String town;
      final String uid;
      final String world;
      final int x;
      final int y;
      final int z;
      int hp;
      int max;
      UUID holo;

      Cb(String town, String uid, String world, int x, int y, int z) {
         this.town = town;
         this.uid = uid;
         this.world = world;
         this.x = x;
         this.y = y;
         this.z = z;
      }

      String key() {
         return this.world + "," + this.x + "," + this.y + "," + this.z;
      }

      public int hp() {
         return this.hp;
      }

      public int max() {
         return this.max;
      }
   }
}
