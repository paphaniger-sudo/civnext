package dev.civnext.paper.war;

import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

/**
 * Урон по постройкам во время войны (spec-fixes.md, раздел 6): блоки построек не ломаются — удары киркой и пушки
 * снимают HP. Голограмма прочности у точки удара, сообщения городу на 75/50/25%, при нуле постройка превращается
 * в руины (часть блоков — булыжник/треснувшие/обвал), ремонт /build repairnearest восстанавливает шаблон.
 */
public final class SiegeService {
   private static final double[] THRESHOLDS = {0.75, 0.5, 0.25};
   private static final long HOLO_MS = 5000L;
   private final CivContext ctx;
   /** Голограммы прочности у точки удара: uid постройки → сущность и срок. */
   private final Map<String, Object[]> hitHolo = new HashMap<>();
   /** Голограммы «Разрушено» над руинами: uid → сущность. */
   private final Map<String, UUID> ruinHolo = new HashMap<>();

   public SiegeService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 40L, 40L);
   }

   public void stop() {
      for (Object[] h : this.hitHolo.values()) {
         Entity e = Bukkit.getEntity((UUID)h[0]);
         if (e != null) {
            e.remove();
         }
      }

      for (UUID id : this.ruinHolo.values()) {
         Entity e = Bukkit.getEntity(id);
         if (e != null) {
            e.remove();
         }
      }

      this.hitHolo.clear();
      this.ruinHolo.clear();
   }

   public static boolean core(StructureInstance s) {
      String id = s.def().id();
      return id.equals("town_hall") || id.equals("capitol");
   }

   /** Оборонительные постройки (для торгового баффа «Баррикада»): башни, корабли-башни, Дирижабль, стены. */
   private static final java.util.Set<String> DEFENSE = java.util.Set.of(
      "arrow_tower", "cannon_tower", "tesla_tower", "scout_tower", "arrow_ship", "cannon_ship", "tesla_ship", "scout_ship", "war_ship", "airship"
   );

   public static boolean defensive(StructureInstance s) {
      String id = s.def().id();
      return DEFENSE.contains(id) || dev.civnext.paper.civ.WallService.isWall(id);
   }

   /** Множитель урона постройке: торговый бафф «Баррикада» — +25% жизней обороны города = урон ×0,8 (1 / 1,25). */
   public double damageFactor(StructureInstance si) {
      Town owner = this.ctx.civ.town(si.town());
      return defensive(si) && owner != null && this.ctx.trade.buff(owner, "barricade") > 0 ? 0.8 : 1.0;
   }

   /** Постройка превращается в руины при нуле (не чудо, не главное здание, не военный лагерь). */
   public static boolean ruinable(StructureInstance s) {
      return !s.def().wonder() && !core(s) && !WarCampService.isCamp(s);
   }

   /** Разрушена (HP = 0) и в руинах. */
   public static boolean ruined(StructureInstance s) {
      return s.hp() <= 0.0 && ruinable(s);
   }

   /**
    * Урон постройке. attacker — игрок (кирка) или null (пушка), at — точка удара для голограммы.
    * Возвращает true, если урон прошёл (постройка не была уже разрушена).
    */
   public boolean hit(StructureInstance si, double dmg, Player attacker, Location at) {
      if (si.hp() <= 0.0) {
         if (attacker != null) {
            attacker.sendActionBar(Component.text("§8✖ " + si.def().nameRu() + " уже разрушено"));
         }

         return false;
      }

      // стена-линия: HP = HP сегмента × N, а хранится в шкале def.maxHp
      double scale = dev.civnext.paper.civ.WallService.isLine(si) ? this.ctx.walls.damageScale(si) : 1.0;
      double max = Math.max(1.0, si.def().maxHp());
      double before = si.hp() / max;
      // торговый бафф «Баррикада»: +25% жизней обороны города = урон по ней ×0,8 (1 / 1,25)
      si.damage(dmg * scale * this.damageFactor(si));
      double after = si.hp() / max;
      this.ctx.effects.invalidate();
      String bar = "§c⚒ " + si.def().nameRu() + ": " + Math.round(si.hp() / scale) + "/" + Math.round(max / scale) + (si.hp() <= 0.0 ? " — РАЗРУШЕНО" : "");
      if (attacker != null) {
         attacker.sendActionBar(Component.text(bar));
      }

      if (at != null) {
         at.getWorld().spawnParticle(Particle.CRIT, at, 12, 0.3, 0.3, 0.3, 0.1);
         at.getWorld().playSound(at, Sound.BLOCK_STONE_HIT, 0.8F, 0.7F);
         this.holo(si, at, bar);
      }

      Town t = this.ctx.civ.town(si.town());
      for (double q : THRESHOLDS) {
         if (before > q && after <= q && si.hp() > 0.0 && t != null) {
            this.ctx.townSvc.tell(t, "§c§l" + si.def().nameRu() + " атаковано врагом: " + Math.round(after * 100.0) + "% прочности.");
         }
      }

      if (si.hp() <= 0.0) {
         if (t != null) {
            this.ctx.townSvc.tell(t, "§c§l" + si.def().nameRu() + " разрушено врагом!");
         }

         if (WarCampService.isCamp(si)) {
            this.ctx.warcamps.onDestroyed(si);
         } else if (ruinable(si)) {
            this.ruin(si);
         }
      }

      return true;
   }

   private void holo(StructureInstance si, Location at, String text) {
      Location l = at.clone().add(0.0, 1.2, 0.0);
      Object[] h = this.hitHolo.get(si.uid());
      TextDisplay d = h == null ? null : (Bukkit.getEntity((UUID)h[0]) instanceof TextDisplay td ? td : null);
      if (d == null || !d.getWorld().equals(l.getWorld())) {
         d = l.getWorld().spawn(l, TextDisplay.class, e -> {
            e.setBillboard(Billboard.CENTER);
            e.setPersistent(false);
            e.setSeeThrough(true);
         });
      } else {
         d.teleport(l);
      }

      d.text(Component.text(text));
      this.hitHolo.put(si.uid(), new Object[]{d.getUniqueId(), System.currentTimeMillis() + HOLO_MS});
   }

   // ------------------------------------------------------------------ руины

   private double cfg(String key, double def) {
      return this.ctx.plugin.getConfig().getDouble(key, def);
   }

   /** Превратить постройку в руины: часть блоков заменить, верх частично обвалить. Контейнеры, таблички, маркеры не трогаются. */
   public int ruin(StructureInstance si) {
      World w = Bukkit.getWorld(si.world());
      if (w == null) {
         return 0;
      }

      Template t;
      try {
         t = this.ctx.construction.template(si.def(), si.templateFile());
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("Руины " + si.uid() + ": нет шаблона — " + e.getMessage());
         return 0;
      }

      double replace = this.cfg("war.ruin.replace-percent", 35.0) / 100.0;
      double collapse = this.cfg("war.ruin.collapse-percent", 10.0) / 100.0;
      int top = t.sizeY() * 2 / 3;
      Random r = new Random(si.uid().hashCode() * 31L + 7L);
      int changed = 0;
      for (TemplateBlock b : t.blocks()) {
         if (b.marker() != null || b.isAir() || b.spec().startsWith("legacy:")) {
            continue;
         }

         Block blk = w.getBlockAt(si.cornerX() + b.x(), si.cornerY() + b.y(), si.cornerZ() + b.z());
         Material m = blk.getType();
         if (m.isAir() || !keepable(blk)) {
            continue;
         }

         double roll = r.nextDouble();
         Material to = null;
         if (b.y() >= top && roll < collapse) {
            to = Material.AIR;
         } else if (roll < replace) {
            to = rubble(m, r);
         }

         if (to != null && to != m) {
            blk.setType(to, false);
            changed++;
         }
      }

      Location c = this.center(si, t);
      w.spawnParticle(Particle.EXPLOSION, c, 6, 3.0, 2.0, 3.0);
      w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 2.0F, 0.6F);
      return changed;
   }

   /** Блок можно превращать в руины: не контейнер, не табличка, не дверь/кровать/кнопка. */
   private static boolean keepable(Block blk) {
      BlockState st = blk.getState(false);
      if (st instanceof Container || st instanceof Sign) {
         return false;
      }

      Material m = blk.getType();
      return !Tag.DOORS.isTagged(m) && !Tag.BEDS.isTagged(m) && !Tag.BUTTONS.isTagged(m) && !Tag.BANNERS.isTagged(m) && m != Material.LEVER && m != Material.BEDROCK;
   }

   private static Material rubble(Material m, Random r) {
      String n = m.name();
      if (n.contains("GLASS") || n.contains("WOOL") || n.contains("CARPET") || n.contains("TORCH") || n.contains("LANTERN")) {
         return Material.AIR;
      } else if (n.contains("PLANKS") || n.endsWith("_LOG") || n.endsWith("_WOOD") || n.contains("FENCE") || n.contains("OAK") || n.contains("SPRUCE")
         || n.contains("BIRCH") || n.contains("JUNGLE") || n.contains("ACACIA") || n.contains("DARK_OAK") || n.contains("MANGROVE") || n.contains("CHERRY")) {
         return r.nextBoolean() ? Material.MOSSY_COBBLESTONE : Material.AIR;
      } else {
         return switch (r.nextInt(4)) {
            case 0 -> Material.MOSSY_COBBLESTONE;
            case 1 -> Material.CRACKED_STONE_BRICKS;
            case 2 -> Material.MOSSY_STONE_BRICKS;
            default -> Material.COBBLESTONE;
         };
      }
   }

   private Location center(StructureInstance si, Template t) {
      World w = Bukkit.getWorld(si.world());
      return new Location(w, si.cornerX() + t.sizeX() / 2.0, si.cornerY() + t.sizeY() + 1.5, si.cornerZ() + t.sizeZ() / 2.0);
   }

   /** После ремонта руин: заново выложить шаблон и убрать голограмму. */
   public void restore(StructureInstance si, Runnable done) {
      UUID id = this.ruinHolo.remove(si.uid());
      if (id != null && Bukkit.getEntity(id) != null) {
         Bukkit.getEntity(id).remove();
      }

      this.ctx.construction.refreshBlocks(List.of(si), (changed, n) -> {
         if (done != null) {
            done.run();
         }
      });
   }

   // ------------------------------------------------------------------ таймер

   private void tick() {
      long now = System.currentTimeMillis();
      Iterator<Map.Entry<String, Object[]>> it = this.hitHolo.entrySet().iterator();
      while (it.hasNext()) {
         Object[] h = it.next().getValue();
         if (now > (Long)h[1]) {
            Entity e = Bukkit.getEntity((UUID)h[0]);
            if (e != null) {
               e.remove();
            }

            it.remove();
         }
      }

      // руины: голограмма «Разрушено» и дым, если рядом игроки
      for (StructureInstance si : this.ctx.structures.values()) {
         boolean r = ruined(si);
         UUID hid = this.ruinHolo.get(si.uid());
         if (!r) {
            if (hid != null) {
               Entity e = Bukkit.getEntity(hid);
               if (e != null) {
                  e.remove();
               }

               this.ruinHolo.remove(si.uid());
            }

            continue;
         }

         World w = Bukkit.getWorld(si.world());
         if (w == null || !w.isChunkLoaded(si.cornerX() >> 4, si.cornerZ() >> 4)) {
            continue;
         }

         Template t;
         try {
            t = this.ctx.construction.template(si.def(), si.templateFile());
         } catch (IOException e) {
            continue;
         }

         Location c = this.center(si, t);
         boolean near = false;
         for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(c) < 96 * 96) {
               near = true;
               break;
            }
         }

         if (!near) {
            continue;
         }

         w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, c.clone().add(0.0, -2.0, 0.0), 3, 2.0, 1.0, 2.0, 0.01);
         if (hid == null || Bukkit.getEntity(hid) == null) {
            TextDisplay d = w.spawn(c, TextDisplay.class, e -> {
               e.setBillboard(Billboard.CENTER);
               e.setPersistent(false);
               e.setSeeThrough(true);
            });
            d.text(Component.text("§c✖ " + si.def().nameRu() + " разрушено\n§7Ремонт после войны: /build repairnearest"));
            this.ruinHolo.put(si.uid(), d.getUniqueId());
         }
      }
   }
}
