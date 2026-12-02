package dev.civnext.paper.war;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public final class TowerService implements Listener {
   private static final Map<String, String> KIND = Map.of(
      "arrow_tower", "arrow", "arrow_ship", "arrow", "cannon_tower", "cannon", "cannon_ship", "cannon", "tesla_tower", "tesla", "tesla_ship", "tesla", "airship", "airship"
   );
   /** Дирижабль (вики): не стреляет по игрокам ниже этой абсолютной высоты; огонь вокруг попадания — радиус 8 блоков. */
   public static final double AIRSHIP_MIN_TARGET_Y = 130.0;
   private static final double AIRSHIP_FIRE_RADIUS = 8.0;
   /** Сколько первых блоков луча/полёта стрелы от ствола не считаются преградой (парапет самой башни). */
   private static final double MUZZLE_CLEARANCE = 1.5;
   private final CivContext ctx;
   private final Map<String, TowerService.Spec> specs = new HashMap<>();
   private final Map<String, Integer> cooldown = new HashMap<>();
   private final Map<String, UUID> target = new HashMap<>();
   private final Map<String, Location> muzzle = new HashMap<>();
   private final java.util.Set<UUID> arrows = new java.util.HashSet<>();
   private final Map<UUID, String[]> lastHit = new HashMap<>();
   private final List<String> journal = new ArrayList<>();
   private final Map<String, List<Location>> capitolGuns = new HashMap<>();

   public TowerService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void load() {
      this.specs.clear();
      ConfigurationSection c = this.ctx.plugin.getConfig().getConfigurationSection("war.towers");
      this.specs.put("arrow", spec(c, "arrow", 5.0, 100.0, 5.0, 30, 0.0, 0.0, 0.0, 0));
      this.specs.put("cannon", spec(c, "cannon", 8.0, 130.0, 9.0, 80, 3.0, 0.5, 0.0, 0));
      this.specs.put("tesla", spec(c, "tesla", 7.0, 150.0, 10.0, 100, 4.0, 1.0, 6.0, 2));
      // Дирижабль — башня пушкарей: дальность 130 (с высотой), мин. 9 блоков, залп раз в 4 с
      this.specs.put("airship", spec(c, "airship", 8.0, 130.0, 9.0, 80, 3.0, 0.5, 0.0, 0));
   }

   private static TowerService.Spec spec(
      ConfigurationSection c, String k, double dmg, double range, double min, int cd, double splash, double factor, double fire, int chain
   ) {
      ConfigurationSection s = c == null ? null : c.getConfigurationSection(k);
      return s == null
         ? new TowerService.Spec(k, dmg, range, min, cd, splash, factor, fire, chain)
         : new TowerService.Spec(
            k,
            s.getDouble("damage", dmg),
            s.getDouble("range", range),
            s.getDouble("min-range", min),
            s.getInt("cooldown-ticks", cd),
            s.getDouble("splash-radius", splash),
            s.getDouble("splash-factor", factor),
            s.getDouble("fire-damage", fire),
            s.getInt("chain", chain)
         );
   }

   public void start() {
      this.load();
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 20L, 1L);
   }

   public TowerService.Spec specOf(String structureId) {
      String k = KIND.get(structureId);
      return k == null ? null : this.specs.get(k);
   }

   public List<String> describe() {
      List<String> out = new ArrayList<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         if (KIND.containsKey(s.def().id())) {
            World w = Bukkit.getWorld(s.world());
            Location m = w == null ? null : this.muzzleOf(s, w);
            UUID t = this.target.get(s.uid());
            out.add(
               s.def().id()
                  + " #"
                  + s.uid()
                  + " "
                  + s.town()
                  + " muzzle "
                  + (m == null ? "?" : String.format(Locale.ROOT, "%.1f %.1f %.1f", m.getX(), m.getY(), m.getZ()))
                  + " hp "
                  + Math.round(s.hp())
                  + " target "
                  + (t == null ? "-" : Bukkit.getOfflinePlayer(t).getName())
            );
            Town town = this.ctx.civ.town(s.town());
            TowerService.Spec sp = this.specOf(s.def().id());
            if (m != null && town != null) {
               for (Player p : m.getWorld().getPlayers()) {
                  double d = m.distance(p.getEyeLocation());
                  if (!(d > 250.0)) {
                     out.add(
                        "    "
                           + p.getName()
                           + ": враг="
                           + this.hostile(town, p)
                           + " дист="
                           + Math.round(d)
                           + " в зоне="
                           + this.inRange(s, sp, m, p)
                           + " видно="
                           + this.visibleAny(s, m, p)
                           + " режим="
                           + p.getGameMode()
                     );
                  }
               }
            }
         }
      }

      return out;
   }

   public List<String> journal() {
      return this.journal;
   }

   private void tick() {
      for (StructureInstance s : List.copyOf(this.ctx.structures.values())) {
         boolean capitol = s.def().id().equals("capitol");
         if ((KIND.containsKey(s.def().id()) || capitol) && !(s.hp() <= 0.0)) {
            World w = Bukkit.getWorld(s.world());
            if (w != null && w.isChunkLoaded(s.cornerX() >> 4, s.cornerZ() >> 4)) {
               TowerService.Spec sp = capitol ? this.specs.get("arrow") : this.specOf(s.def().id());
               Town town = this.ctx.civ.town(s.town());
               if (sp != null && town != null) {
                  List<Location> guns = capitol ? this.capitolGuns(s, w) : List.of(this.muzzleOf(s, w));

                  for (int i = 0; i < guns.size(); i++) {
                     String key = capitol ? s.uid() + "#" + i : s.uid();
                     int cd = this.cooldown.getOrDefault(key, 0);
                     if (cd > 0) {
                        this.cooldown.put(key, cd - 1);
                     } else {
                        Location from = guns.get(i);
                        Player t = this.pickTarget(key, s, sp, town, from);
                        if (t == null) {
                           this.target.remove(key);
                        } else {
                           this.target.put(key, t.getUniqueId());
                           this.fire(s, sp, town, from, t);
                           this.cooldown.put(key, sp.cooldownTicks());
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private List<Location> capitolGuns(StructureInstance s, World w) {
      return this.capitolGuns.computeIfAbsent(s.uid(), k -> {
         List<Location> out = new ArrayList<>();

         try {
            Template t = this.ctx.construction.template(s.def(), s.templateFile());

            for (TemplateBlock b : t.markers()) {
               if ("towerfire".equals(b.marker())) {
                  Location l = new Location(w, s.cornerX() + b.x() + 0.5, s.cornerY() + b.y() + 1.6, s.cornerZ() + b.z() + 0.5);
                  if (out.stream().noneMatch(o -> o.distanceSquared(l) < 36.0)) {
                     out.add(l);
                  }
               }
            }
         } catch (IOException var9) {
         }

         // вики: у Капитолия 4 встроенные Башни лучников — берём метки, ближайшие к углам здания
         int want = Math.max(0, this.ctx.plugin.getConfig().getInt("war.capitol-guns", 4));
         if (out.size() <= want) {
            return out;
         }

         int sx = s.def().footprint().chunksA * 16;
         int sz = s.def().footprint().chunksB * 16;
         double[][] corners = {{s.cornerX(), s.cornerZ()}, {s.cornerX() + sx, s.cornerZ()}, {s.cornerX(), s.cornerZ() + sz}, {s.cornerX() + sx, s.cornerZ() + sz}};
         List<Location> left = new ArrayList<>(out);
         List<Location> picked = new ArrayList<>();

         for (int i = 0; i < want && !left.isEmpty(); i++) {
            double[] c = corners[i % corners.length];
            Location best = left.get(0);

            for (Location l : left) {
               if (Math.hypot(l.getX() - c[0], l.getZ() - c[1]) < Math.hypot(best.getX() - c[0], best.getZ() - c[1])) {
                  best = l;
               }
            }

            picked.add(best);
            left.remove(best);
         }

         return picked;
      });
   }

   /** Сколько пушек у Капитолия сейчас (для /cvdev и проверок). */
   public int capitolGunCount(StructureInstance s) {
      World w = Bukkit.getWorld(s.world());
      return w == null ? 0 : this.capitolGuns(s, w).size();
   }

   private Location muzzleOf(StructureInstance s, World w) {
      return this.muzzle.computeIfAbsent(s.uid(), k -> {
         int sx = s.def().footprint().chunksA * 16;
         int sz = s.def().footprint().chunksB * 16;
         int x = s.cornerX() + sx / 2;
         int z = s.cornerZ() + sz / 2;
         int top = s.cornerY();

         for (int dx = 0; dx < sx; dx++) {
            for (int dz = 0; dz < sz; dz++) {
               top = Math.max(top, w.getHighestBlockYAt(s.cornerX() + dx, s.cornerZ() + dz));
            }
         }

         return new Location(w, x + 0.5, top + 1.6, z + 0.5);
      });
   }

   public boolean hostile(Town town, Player p) {
      if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) {
         return false;
      }

      if (p.isDead()) {
         return false;
      }

      if (town.outlaws().contains(p.getUniqueId())) {
         return true;
      }

      Civilization mine = this.ctx.civ.civOf(town);
      Civilization theirs = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      return this.ctx.wars.hostile(mine, theirs);
   }

   private boolean inRange(StructureInstance s, TowerService.Spec sp, Location from, Player p) {
      if (sp.kind().equals("airship") && p.getLocation().getY() < AIRSHIP_MIN_TARGET_Y) {
         return false;
      }

      if (sp.kind().equals("tesla") && this.roofed(p)) {
         return false;
      }

      // здание не стреляет под себя: игроки в чанках постройки ниже ствола вне досягаемости
      int px = p.getLocation().getBlockX();
      int pz = p.getLocation().getBlockZ();
      if (p.getLocation().getY() < from.getY()
         && px >= s.cornerX()
         && px < s.cornerX() + s.def().footprint().chunksA * 16
         && pz >= s.cornerZ()
         && pz < s.cornerZ() + s.def().footprint().chunksB * 16) {
         return false;
      }

      // дальность лучников — по горизонтали от башни (вики: «5–100 блоков»), высота ствола её не съедает
      double d = sp.kind().equals("arrow") ? Math.hypot(p.getLocation().getX() - from.getX(), p.getLocation().getZ() - from.getZ()) : from.distance(p.getEyeLocation());
      return d >= sp.minRange() && d <= sp.range();
   }

   private boolean visibleAny(StructureInstance s, Location from, Player p) {
      return this.clear(s, from, p.getEyeLocation()) || this.clear(s, from, p.getLocation().add(0.0, 0.3, 0.0));
   }

   private boolean clear(StructureInstance s, Location from, Location to) {
      Vector d = to.toVector().subtract(from.toVector());
      double len = d.length();
      if (len < 0.1) {
         return true;
      }

      Vector dir = d.clone().normalize();
      // блоки самого здания тоже закрывают: пропускаем только первые блоки луча — парапет у ствола
      double skip = MUZZLE_CLEARANCE;
      if (skip >= len) {
         return true;
      }

      Location start = from.clone().add(dir.clone().multiply(skip));
      return from.getWorld().rayTraceBlocks(start, dir, len - skip, FluidCollisionMode.NEVER, true) == null;
   }

   /**
    * Стрела башни лучников летит к игроку и наводится на него каждый тик; блок на пути гасит её без урона,
    * урон — при попадании в игрока. Внутри габарита самой постройки блоки не мешают (как и при проверке видимости).
    */
   private void launchArrow(StructureInstance s, Location from, Player t, double dmg, double range, String name, Town town, boolean fire) {
      World w = from.getWorld();
      double speed = Math.max(0.5, this.ctx.plugin.getConfig().getDouble("war.arrow-speed", 2.0));
      Arrow ar = w.spawn(from, Arrow.class, a -> {
         a.setGravity(false);
         a.setInvulnerable(true);
         a.setSilent(true);
         a.setPersistent(false);
         a.setDamage(0.0);
         a.setCritical(true);
         a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
         if (fire) {
            a.setFireTicks(200);
         }
      });
      this.arrows.add(ar.getUniqueId());
      int[] life = {0};
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, task -> {
         boolean gone = !ar.isValid() || !t.isOnline() || t.isDead() || t.getWorld() != w || life[0]++ > 120 || Math.hypot(t.getLocation().getX() - from.getX(), t.getLocation().getZ() - from.getZ()) > range + 2.0;
         if (gone) {
            this.endArrow(ar, task);
            return;
         }

         Location pos = ar.getLocation();
         Location aim = t.getBoundingBox().getCenter().toLocation(w);
         Vector dir = aim.toVector().subtract(pos.toVector());
         double dist = dir.length();
         if (dist < 0.01) {
            dir = new Vector(0, -1, 0);
         } else {
            dir.multiply(1.0 / dist);
         }

         double step = Math.min(speed, Math.max(dist, 0.3));
         RayTraceResult hitT = t.getBoundingBox().expand(0.3).rayTrace(pos.toVector(), dir, step);
         boolean inside = life[0] * speed < MUZZLE_CLEARANCE;
         RayTraceResult hitB = inside ? null : w.rayTraceBlocks(pos, dir, step, FluidCollisionMode.NEVER, true);
         if (hitB != null && (hitT == null || hitB.getHitPosition().distance(pos.toVector()) < hitT.getHitPosition().distance(pos.toVector()))) {
            w.spawnParticle(Particle.CRIT, hitB.getHitPosition().toLocation(w), 6, 0.1, 0.1, 0.1, 0.05);
            w.playSound(hitB.getHitPosition().toLocation(w), Sound.ENTITY_ARROW_HIT, 0.8F, 1.0F);
            this.endArrow(ar, task);
         } else if (hitT != null) {
            this.hit(t, dmg, name, town);
            if (fire) {
               t.setFireTicks(Math.max(t.getFireTicks(), 60));
            }

            w.playSound(t.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 1.0F, 1.0F);
            this.log(name, town, t, dmg, "");
            this.endArrow(ar, task);
         } else {
            Location next = pos.clone().add(dir.clone().multiply(step));
            next.setDirection(dir);
            ar.teleport(next);
            if (fire) {
               w.spawnParticle(Particle.FLAME, next, 2, 0.05, 0.05, 0.05, 0.0);
            }
         }
      }, 1L, 1L);
   }

   private void endArrow(Arrow ar, org.bukkit.scheduler.BukkitTask task) {
      task.cancel();
      this.arrows.remove(ar.getUniqueId());
      ar.remove();
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onArrowHit(ProjectileHitEvent e) {
      if (this.arrows.contains(e.getEntity().getUniqueId())) {
         e.setCancelled(true);
      }
   }

   /** Над игроком есть блок — молния Теслы не достаёт (башня и корабль Теслы). */
   private boolean roofed(Player p) {
      World w = p.getWorld();
      Location top = p.getEyeLocation().add(0.0, 0.3, 0.0);
      double h = w.getMaxHeight() - top.getY();
      return h > 0.0 && w.rayTraceBlocks(top, new Vector(0, 1, 0), h, FluidCollisionMode.NEVER, true) != null;
   }

   /** Игрока закрывают блоки от точки взрыва/молнии: урон по площади сквозь блоки не проходит. */
   private boolean shielded(Location from, Player o) {
      return this.blocked(from, o.getEyeLocation()) && this.blocked(from, o.getLocation().add(0.0, 0.3, 0.0));
   }

   private boolean blocked(Location from, Location to) {
      Vector d = to.toVector().subtract(from.toVector());
      double len = d.length();
      return len >= 0.1 && from.getWorld().rayTraceBlocks(from, d.normalize(), len, FluidCollisionMode.NEVER, true) != null;
   }

   private Player pickTarget(String key, StructureInstance s, TowerService.Spec sp, Town town, Location from) {
      UUID cur = this.target.get(key);
      if (cur != null) {
         Player p = Bukkit.getPlayer(cur);
         if (p != null && p.getWorld() == from.getWorld() && this.hostile(town, p) && this.inRange(s, sp, from, p) && this.visibleAny(s, from, p)) {
            return p;
         }
      }

      Player best = null;
      double bd = Double.MAX_VALUE;

      for (Player p : from.getWorld().getPlayers()) {
         if (this.hostile(town, p) && this.inRange(s, sp, from, p)) {
            double d = from.distanceSquared(p.getEyeLocation());
            if (d < bd && this.visibleAny(s, from, p)) {
               bd = d;
               best = p;
            }
         }
      }

      return best;
   }

   private void fire(StructureInstance s, TowerService.Spec sp, Town town, Location from, Player t) {
      World w = from.getWorld();
      String name = s.def().nameRu();
      boolean fireBomb = this.ctx.trade.buff(town, "incendiary") > 0 && !sp.kind().equals("tesla");
      if (fireBomb) {
         // «Зажигательная бомба»: башни +50%, Дирижабль («Огненные бомбы») +100%
         sp = new TowerService.Spec(
            sp.kind(), sp.damage() * (sp.kind().equals("airship") ? 2.0 : 1.5), sp.range(), sp.minRange(), sp.cooldownTicks(), sp.splashRadius(), sp.splashFactor(), sp.fireDamage(), sp.chain()
         );
      }

      // Чудеса и здания владельца башни / цели
      double mult = 1.0;
      Civilization owner = this.ctx.civ.civOf(town);
      if (sp.kind().equals("tesla")) {
         if (this.ctx.wonders.civHas(owner, "w_statue_of_zeus")) {
            // Статуя Зевса: Тесла с уроном 11 и радиусом 275
            sp = new TowerService.Spec(sp.kind(), Math.max(sp.damage(), 11.0), Math.max(sp.range(), 275.0), sp.minRange(), sp.cooldownTicks(), sp.splashRadius(), sp.splashFactor(), sp.fireDamage(), sp.chain());
         }

         if (this.ctx.wonders.townHas(town, "nuclear_plant")) {
            mult *= 1.25;
         }
      }

      Civilization victim = this.ctx.civ.civOf(this.ctx.civ.resident(t));
      if (sp.kind().equals("arrow") && this.ctx.wonders.civHas(victim, "w_colossus")) {
         mult *= 0.8;
      }

      if (mult != 1.0) {
         sp = new TowerService.Spec(sp.kind(), sp.damage() * mult, sp.range(), sp.minRange(), sp.cooldownTicks(), sp.splashRadius(), sp.splashFactor(), sp.fireDamage(), sp.chain());
      }

      switch (sp.kind()) {
         case "arrow":
            w.playSound(from, Sound.ENTITY_ARROW_SHOOT, 2.0F, 1.0F);
            this.launchArrow(s, from, t, sp.damage(), sp.range(), name, town, fireBomb);
            break;
         case "cannon":
         case "airship":
            Location impact = t.getLocation().add(0.0, 0.5, 0.0);
            if (sp.kind().equals("airship")) {
               // ядро Дирижабля поджигает всё вокруг места падения — огонь задевает и союзников
               w.spawnParticle(Particle.FLAME, impact, 80, AIRSHIP_FIRE_RADIUS / 2, 1.0, AIRSHIP_FIRE_RADIUS / 2, 0.02);
               for (Player o : w.getPlayers()) {
                  if ((o.getGameMode() == GameMode.SURVIVAL || o.getGameMode() == GameMode.ADVENTURE) && o.getLocation().distance(impact) <= AIRSHIP_FIRE_RADIUS && !this.shielded(impact, o)) {
                     o.setFireTicks(Math.max(o.getFireTicks(), 80));
                  }
               }
            }

            this.trail(from, impact, Particle.SMOKE, 0.8);
            w.playSound(from, Sound.ENTITY_GENERIC_EXPLODE, 2.5F, 0.6F);
            w.spawnParticle(Particle.EXPLOSION_EMITTER, impact, 1);
            w.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 2.0F, 0.9F);
            this.hit(t, sp.damage(), name, town);
            StringBuilder splash = new StringBuilder();

            for (Player o : w.getPlayers()) {
               if (o != t && this.hostile(town, o) && o.getLocation().distance(impact) <= sp.splashRadius() && !this.shielded(impact, o)) {
                  this.hit(o, sp.damage() * sp.splashFactor(), name, town);
                  splash.append(o.getName()).append(" ");
               }
            }

            this.log(name, town, t, sp.damage(), splash.isEmpty() ? "" : "всплеск: " + splash.toString().trim());
            break;
         case "tesla":
            List<Player> hitList = new ArrayList<>();
            hitList.add(t);

            for (Player o : w.getPlayers()) {
               if (hitList.size() > sp.chain()) {
                  break;
               }

               if (o != t && this.hostile(town, o) && o.getLocation().distance(t.getLocation()) <= sp.splashRadius() && !this.shielded(t.getEyeLocation(), o) && !this.roofed(o)) {
                  hitList.add(o);
               }
            }

            w.playSound(from, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 2.0F, 1.4F);
            Location prev = from;

            for (Player o : hitList) {
               this.trail(prev, o.getEyeLocation(), Particle.ELECTRIC_SPARK, 0.4);
               w.strikeLightningEffect(o.getLocation());
               double dmg = o == t ? sp.damage() : sp.damage() * sp.splashFactor();
               this.hit(o, dmg, name, town);
               this.burn(o, sp.fireDamage(), name, town);
               prev = o.getEyeLocation();
            }

            this.log(name, town, t, sp.damage(), hitList.size() > 1 ? "молния перескочила на " + (hitList.size() - 1) : "");
      }
   }

   /** «Пушкари war», «Лучники war», «Тесла war», «Дирижабль war» — для сообщения игроку о полученном уроне. */
   private static String attackerName(String tower, String town) {
      String crew = tower.contains("пушкарей") ? "Пушкари" : tower.contains("лучников") ? "Лучники" : tower.contains("Теслы") ? "Тесла" : tower;
      return crew + " " + town;
   }

   private void hit(Player p, double dmg, String tower, Town town) {
      if (!(dmg <= 0.0) && !p.isDead() && p.isOnline()) {
         if (this.ctx.artifacts.active(p, "nanoplast")) {
            dmg /= 2.0;
         }

         if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
            this.lastHit.put(p.getUniqueId(), new String[]{tower, town.name(), String.valueOf(System.currentTimeMillis())});
            double left = dmg;
            double abs = p.getAbsorptionAmount();
            if (abs > 0.0) {
               double take = Math.min(abs, left);
               p.setAbsorptionAmount(abs - take);
               left -= take;
            }

            p.sendActionBar(Component.text("§c⚠ " + attackerName(tower, town.name()) + " нанес" + (tower.equals("Дирижабль") ? "л" : tower.contains("Теслы") ? "ла" : "ли") + " вам " + Msg.num(dmg) + " урона"));
            p.playHurtAnimation(0.0F);
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT, 1.0F, 1.0F);
            if (!(left <= 0.0)) {
               p.setHealth(Math.max(0.0, p.getHealth() - left));
            }
         }
      }
   }

   private void burn(Player p, double total, String tower, Town town) {
      if (!(total <= 0.0)) {
         p.setVisualFire(true);
         int ticks = (int)Math.ceil(total / 2.0);

         for (int i = 1; i <= ticks; i++) {
            double part = Math.min(2.0, total - (i - 1) * 2.0);
            int last = i;
            Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
               if (p.isOnline() && !p.isDead()) {
                  this.hit(p, part, tower, town);
                  if (last == ticks) {
                     p.setVisualFire(false);
                  }
               }
            }, 20L * i);
         }
      }
   }

   private void trail(Location a, Location b, Particle particle, double step) {
      Vector d = b.toVector().subtract(a.toVector());
      double len = d.length();
      d.normalize();
      double t = 0.0;

      while (t < len) {
         Location l = a.clone().add(d.clone().multiply(t));
         a.getWorld().spawnParticle(particle, l, 1, 0.0, 0.0, 0.0, 0.0);
         t += step;
      }
   }

   private void log(String tower, Town town, Player t, double dmg, String extra) {
      this.journal.add(tower + " (" + town.name() + ") → " + t.getName() + " " + dmg + (extra.isEmpty() ? "" : " " + extra));

      while (this.journal.size() > 50) {
         this.journal.remove(0);
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onDeath(PlayerDeathEvent e) {
      String[] h = this.lastHit.remove(e.getEntity().getUniqueId());
      if (h != null && System.currentTimeMillis() - Long.parseLong(h[2]) <= 5000L) {
         e.deathMessage(Component.text("§c" + e.getEntity().getName() + " §7убит сооружением «" + h[0] + "» города §b" + h[1]));
      }
   }

   public record Spec(
      String kind, double damage, double range, double minRange, int cooldownTicks, double splashRadius, double splashFactor, double fireDamage, int chain
   ) {
   }
}

