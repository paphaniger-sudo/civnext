package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Транспорт: телепорт между верфями и дорожными станциями цивилизации (через NPC), ускорение от
 * Дорожной станции (+35% в привате города, +15% в культуре — участникам цивилизации).
 */
public final class TransportService {
   private final CivContext ctx;
   private final Map<UUID, Long> cooldown = new HashMap<>();
   private final Map<UUID, Long> townCooldown = new HashMap<>();

   public TransportService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::speedTick, 60L, 40L);
   }

   /** Для тестов: снять перезарядку поездок игрока. */
   public void resetCooldown(UUID id) {
      this.cooldown.remove(id);
      this.townCooldown.remove(id);
   }

   private static boolean station(StructureInstance s) {
      return s.def().id().equals("road_station");
   }

   private long cooldownMs(Civilization c, StructureInstance from) {
      if (from.def().id().equals("shipyard") && this.ctx.wonders.civHas(c, "nw_east_india_company")) {
         return 0L;
      } else if (station(from)) {
         // вики «Дорожная станция»: раз в 5 минут
         return this.ctx.plugin.getConfig().getLong("transport.station-cooldown-seconds", 300L) * 1000L;
      } else {
         return this.ctx.plugin.getConfig().getLong("transport.cooldown-seconds", 180L) * 1000L;
      }
   }

   /** Цена поездки с игрока: дорожная станция — 5 000 (вики), верфь — бесплатно. */
   public double cost(StructureInstance from) {
      return station(from) ? this.ctx.plugin.getConfig().getDouble("transport.station-cost", 5000.0) : 0.0;
   }

   /** Куда можно уехать: здания того же типа своей цивилизации; со станции — ещё и станции союзников. */
   public boolean reachable(Civilization c, StructureInstance from, StructureInstance to) {
      Town tt = this.ctx.civ.town(to.town());
      if (c == null || tt == null || tt.civ() == null || to == from || !to.def().id().equals(from.def().id())) {
         return false;
      }

      Civilization dst = this.ctx.civ.civs.get(tt.civ());
      return c.key().equals(tt.civ()) || station(from) && dst != null && this.ctx.wars.allied(c, dst);
   }

   public void travel(Player p, StructureInstance from, StructureInstance to) {
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      Town ft = this.ctx.civ.town(from.town());
      Town tt = this.ctx.civ.town(to.town());
      if (c == null || ft == null || tt == null || !c.key().equals(ft.civ()) || !this.reachable(c, from, to)) {
         throw Msg.fail(station(from) ? "Со станции можно уехать на станции своей цивилизации и союзников." : "Телепорт доступен только между зданиями вашей цивилизации.");
      } else if (to.hp() <= 0.0) {
         throw Msg.fail("Пункт назначения разрушен.");
      } else if (this.ctx.warActive && this.ctx.plugin.getConfig().getBoolean("transport.blocked-in-war", true) && !this.ctx.wars.enemiesOf(c).isEmpty()) {
         throw Msg.fail("Во Время Войны, пока у вас есть враги, телепорт закрыт.");
      } else {
         long now = System.currentTimeMillis();
         long until = this.cooldown.getOrDefault(p.getUniqueId(), 0L);
         if (now < until) {
            throw Msg.fail("Перезарядка телепорта: ещё " + Msg.duration(until - now) + ".");
         } else {
            Location dst = this.arrival(to);
            if (dst == null) {
               throw Msg.fail("Пункт назначения не загружен — попробуйте позже.");
            } else {
               double cost = this.cost(from);
               Resident r = this.ctx.civ.resident(p);
               if (cost > 0.0 && !r.withdraw(cost)) {
                  throw Msg.fail("Поездка стоит " + Msg.coins(cost) + ", у вас " + Msg.coins(r.coins()) + ".");
               }

               long cd = this.cooldownMs(c, from);
               if (cd > 0L) {
                  this.cooldown.put(p.getUniqueId(), now + cd);
               }

               p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.0F);
               p.teleport(dst);
               p.playSound(dst, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.0F);
               Msg.ok(
                  p,
                  "Вы прибыли: " + to.def().nameRu() + ", город " + tt.name()
                     + (cost > 0.0 ? " §7(−" + Msg.coins(cost) + ")" : "")
                     + (cd > 0L ? " §7(перезарядка " + Msg.duration(cd) + ")" : " §7(Ост-Индская компания: без перезарядки)")
               );
            }
         }
      }
   }

   /**
    * /t tp <город>: телепорт в другой город своей цивилизации — к Ратуше/Капитолию. Стоит transport.town-tp-cost
    * монет (5 000) с игрока, перезарядка transport.town-tp-cooldown-seconds (5 минут), во Время Войны с врагами закрыт.
    */
   public void townTeleport(Player p, Town target) {
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (c == null || target == null || !c.key().equals(target.civ())) {
         throw Msg.fail("Телепорт доступен только в города вашей цивилизации.");
      } else if (this.ctx.warActive && this.ctx.plugin.getConfig().getBoolean("transport.blocked-in-war", true) && !this.ctx.wars.enemiesOf(c).isEmpty()) {
         throw Msg.fail("Во Время Войны, пока у вас есть враги, телепорт закрыт.");
      }

      long now = System.currentTimeMillis();
      long until = this.townCooldown.getOrDefault(p.getUniqueId(), 0L);
      if (now < until) {
         throw Msg.fail("Перезарядка телепорта между городами: ещё " + Msg.duration(until - now) + ".");
      }

      double cost = this.ctx.plugin.getConfig().getDouble("transport.town-tp-cost", 5000.0);
      Resident r = this.ctx.civ.resident(p);
      if (!r.has(cost)) {
         throw Msg.fail("Телепорт стоит " + Msg.coins(cost) + ", у вас " + Msg.coins(r.coins()) + ".");
      }

      StructureInstance hall = null;
      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(target.name()) && s.hp() > 0.0 && (s.def().id().equals("capitol") || s.def().id().equals("town_hall"))) {
            hall = s;
            if (s.def().id().equals("capitol")) {
               break;
            }
         }
      }

      Location dst = hall != null ? this.arrival(hall) : null;
      if (dst == null) {
         World w = Bukkit.getWorld(target.world());
         if (w != null) {
            int x = target.centerChunkX() * 16 + 8;
            int z = target.centerChunkZ() * 16 + 8;
            dst = new Location(w, x + 0.5, w.getHighestBlockYAt(x, z) + 1, z + 0.5);
         }
      }

      if (dst == null) {
         throw Msg.fail("Не удалось найти место прибытия в городе " + target.name() + ".");
      }

      r.withdraw(cost);
      this.townCooldown.put(p.getUniqueId(), now + this.ctx.plugin.getConfig().getLong("transport.town-tp-cooldown-seconds", 300L) * 1000L);
      p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.0F);
      p.teleport(dst);
      p.playSound(dst, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.0F);
      Msg.ok(p, "Вы в городе " + target.name() + " (−" + Msg.coins(cost) + ", следующий телепорт через "
         + Msg.duration(this.ctx.plugin.getConfig().getLong("transport.town-tp-cooldown-seconds", 300L) * 1000L) + ").");
   }

   public Location arrival(StructureInstance s) {
      World w = Bukkit.getWorld(s.world());
      if (w == null) {
         return null;
      } else {
         int sx = s.def().footprint().chunksA * 16;
         int sz = s.def().footprint().chunksB * 16;
         int cx = s.cornerX() + sx / 2;
         int cz = s.cornerZ() + sz / 2;
         if (!w.isChunkLoaded(cx >> 4, cz >> 4)) {
            w.getChunkAt(cx >> 4, cz >> 4).load();
         }

         int[][] cands = new int[][]{{cx, cz + sz / 2 + 1}, {cx, cz - 2}, {cx - sx / 2 - 2, cz}, {cx + sx / 2 + 1, cz}, {cx, cz}};

         for (int[] c : cands) {
            for (int y = s.cornerY() + 12; y >= s.cornerY() - 4; y--) {
               Block b = w.getBlockAt(c[0], y, c[1]);
               if (b.getType().isSolid() && !b.isLiquid() && w.getBlockAt(c[0], y + 1, c[1]).isPassable() && w.getBlockAt(c[0], y + 2, c[1]).isPassable()) {
                  return new Location(w, c[0] + 0.5, y + 1, c[1] + 0.5);
               }
            }
         }

         return null;
      }
   }

   private void speedTick() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
         if (c != null) {
            int cx = p.getLocation().getBlockX() >> 4;
            int cz = p.getLocation().getBlockZ() >> 4;
            String world = p.getWorld().getName();
            int level = -1;

            for (Town t : this.ctx.civ.townsOf(c)) {
               if (t.world().equals(world) && this.ctx.wonders.townHas(t, "road_station")) {
                  if (t.owns(cx, cz)) {
                     level = 1;
                     break;
                  }

                  int r = t.cultureLevel(this.ctx.cultureLevels).radiusChunks();
                  if (ChunkGrid.inCultureRadius(t.centerChunkX(), t.centerChunkZ(), cx, cz, r)) {
                     level = Math.max(level, 0);
                  }
               }
            }

            if (level >= 0) {
               PotionEffect cur = p.getPotionEffect(PotionEffectType.SPEED);
               if (cur == null || cur.getDuration() <= 60 || cur.getAmplifier() < level) {
                  p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, level, true, false, false));
               }
            }
         }
      }
   }
}
