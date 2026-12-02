package dev.civnext.paper.war;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.Shape;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.world.TemplateRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Военные лагеря и военные корабли (вики «Военный лагерь»): ставятся предметом «Военный лагерь» вне
 * приватов городов, принадлежат городу основателя, имеют уровни 1–5, служат точкой возрождения во
 * Время Войны, соединены телепортом с военной комнатой Капитолия и друг с другом. Управление — через
 * NPC-интенданта в лагере и {@code /civ war}.
 */
public final class WarCampService implements Listener {
   public static final String CAMP = "warcamp";
   public static final String SHIP = "war_ship";
   private final CivContext ctx;
   private final Map<UUID, Location> lastDeath = new HashMap<>();
   private final Map<UUID, Long> tpCooldown = new HashMap<>();

   public WarCampService(CivContext ctx) {
      this.ctx = ctx;
   }

   public static boolean isCamp(StructureInstance s) {
      String id = s.def().id();
      return id.equals(CAMP) || id.equals(SHIP);
   }

   public List<StructureInstance> campsOf(Civilization c) {
      List<StructureInstance> out = new ArrayList<>();
      if (c == null) {
         return out;
      }

      for (StructureInstance s : this.ctx.structures.values()) {
         if (isCamp(s) && s.hp() > 0.0) {
            Town t = this.ctx.civ.town(s.town());
            if (t != null && c.key().equals(t.civ())) {
               out.add(s);
            }
         }
      }

      return out;
   }

   public int level(StructureInstance s) {
      return Math.max(1, Math.min(5, s.level() <= 0 ? 1 : s.level()));
   }

   public int maxCamps(Civilization c) {
      int base = this.ctx.plugin.getConfig().getInt("war.camp.base-limit", 1);
      int perEra = this.ctx.plugin.getConfig().getInt("war.camp.per-era", 1);
      return Math.min(this.ctx.plugin.getConfig().getInt("war.camp.max-limit", 5), base + perEra * Math.max(0, this.ctx.research.era(c) - 1));
   }

   private boolean manages(Player p, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      if (t == null) {
         return p.isOp();
      } else {
         Civilization c = this.ctx.civ.civOf(t);
         return t.isAdmin(p.getUniqueId()) || c != null && c.canManage(p.getUniqueId()) || p.isOp();
      }
   }

   private boolean member(Player p, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      return t != null && c != null && c.key().equals(t.civ());
   }

   // ---------------------------------------------------------------- основание

   private static String facing(Player p) {
      return switch (p.getFacing()) {
         case NORTH -> "north";
         case SOUTH -> "south";
         case WEST -> "west";
         default -> "east";
      };
   }

   /** ПКМ предметом «Военный лагерь»: на воде ставится военный корабль, на суше — лагерь. */
   public void found(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Town home = this.ctx.civ.townOf(r);
      Civilization c = this.ctx.civ.civOf(home);
      if (home == null || c == null) {
         throw Msg.fail("Военный лагерь может поставить только житель города цивилизации.");
      }

      this.ctx.civ.require(r, Roles.Action.TOWN_BUILD);
      ItemStack hand = p.getInventory().getItemInMainHand();
      ItemDef d = this.ctx.items.defOf(hand);
      if (d == null || !d.flag("found-warcamp")) {
         throw Msg.fail("Держите в руке предмет «Военный лагерь».");
      }

      List<StructureInstance> have = this.campsOf(c);
      int max = this.maxCamps(c);
      if (have.size() >= max) {
         throw Msg.fail("У цивилизации уже " + have.size() + " военных лагерей (лимит " + max + ", растёт с эпохой).");
      }

      World w = p.getWorld();
      Location l = p.getLocation();
      boolean water = w.getBlockAt(l.getBlockX(), l.getBlockY() - 1, l.getBlockZ()).isLiquid() || l.getBlock().isLiquid();
      String id = water ? SHIP : CAMP;
      StructureDef def = this.ctx.catalog.get(id);
      if (def == null) {
         throw Msg.fail("В каталоге нет постройки «" + id + "».");
      }

      String dir = facing(p);

      TemplateRepository.Resolved res;
      try {
         res = this.ctx.templates.resolve(def, this.ctx.templateFolders.get(id), dir);
      } catch (IOException e) {
         throw Msg.fail("Нет шаблона: " + e.getMessage());
      }

      Template t = res.template();
      int[] corner = ChunkGrid.cornerInFront(l.getBlockX(), l.getBlockZ(), dir, t.chunksX(), t.chunksZ());
      int y = water ? l.getBlockY() - 2 : l.getBlockY() - 1;
      if (y + t.sizeY() >= w.getMaxHeight()) {
         throw Msg.fail("Слишком высоко — постройка упрётся в потолок мира.");
      }

      for (int cx = corner[0] >> 4; cx < (corner[0] >> 4) + t.chunksX(); cx++) {
         for (int cz = corner[1] >> 4; cz < (corner[1] >> 4) + t.chunksZ(); cz++) {
            Town owner = this.ctx.townAtChunk(w.getName(), cx, cz);
            if (owner != null) {
               throw Msg.fail("Здесь приват города " + owner.name() + " — лагерь ставят только вне городских земель.");
            }
         }
      }

      Shape other = this.ctx.civ.overlapping(w.getName(), corner[0], y, corner[1], t.sizeX(), t.sizeY(), t.sizeZ());
      if (other != null) {
         throw Msg.fail("Мешает другая постройка (" + other.owner() + ").");
      }

      double minDist = this.ctx.plugin.getConfig().getDouble("war.camp.min-distance-from-town-hall", 100.0);

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.world().equals(w.getName()) && (s.def().id().equals("town_hall") || s.def().id().equals("capitol") || isCamp(s))) {
            double dist = Math.hypot(s.cornerX() - corner[0], s.cornerZ() - corner[1]);
            if (dist < minDist) {
               throw Msg.fail("Слишком близко к «" + s.def().nameRu() + "» (" + (int)dist + " бл., нужно " + (int)minDist + ").");
            }
         }
      }

      double cost = this.ctx.plugin.getConfig().getDouble("war.camp.cost", 5000.0);
      Ui.confirm(
         p,
         "§6" + def.nameRu(),
         List.of(
            "§7Место: " + t.sizeX() + "×" + t.sizeZ() + " блоков перед вами (" + dir + ").",
            "§7Владелец: город §f" + home.name() + "§7, лагерей: " + have.size() + "/" + max + ".",
            "§7Стоимость: §e" + Msg.coins(cost) + "§7 из казны города + предмет.",
            "§7Лагерь — точка возрождения на войне, телепорт из военной комнаты.",
            "§cЛагерь можно разрушить пушками; во Время Войны он не восстанавливается."
         ),
         "Поставить",
         x -> this.place(x, home, def, res, t, w, corner[0], y, corner[1], cost)
      );
   }

   private void place(Player p, Town home, StructureDef def, TemplateRepository.Resolved res, Template t, World w, int x, int y, int z, double cost) {
      ItemStack hand = p.getInventory().getItemInMainHand();
      ItemDef d = this.ctx.items.defOf(hand);
      if (d == null || !d.flag("found-warcamp")) {
         throw Msg.fail("Держите в руке предмет «Военный лагерь».");
      } else if (!home.withdraw(cost)) {
         throw Msg.fail("В казне города нет " + Msg.coins(cost) + ".");
      } else {
         hand.setAmount(hand.getAmount() - 1);
         String uid = this.ctx.nextStructureId();

         try {
            this.ctx.undo.save("warcamp_" + uid, w, x, y, z, t.sizeX(), t.sizeY(), t.sizeZ());
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Снимок местности лагеря не сохранён: " + e.getMessage());
         }

         Msg.info(p, "Строю «" + def.nameRu() + "»…");
         this.ctx.paster.paste(t, w, x, y, z, markers -> {
            StructureInstance si = new StructureInstance(uid, def, home.name(), w.getName(), x, y, z, res.stored());
            si.setFoundation(true, this.ctx.clock.now());
            // уровень лагеря — уровень военных лагерей цивилизации (улучшается в столице до войны)
            si.setProgress(this.ctx.upgrades.campLevel(this.ctx.civ.civOf(home)), 0);
            this.ctx.structures.put(uid, si);
            this.ctx.civ.addShape(Shape.of("structure:" + uid, w.getName(), x, y, z, t));
            this.ctx.effects.invalidate();
            this.ctx.townSvc.tell(home, "§e" + p.getName() + " поставил «" + def.nameRu() + "» #" + uid + " (" + x + " " + y + " " + z + ").");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
            Msg.ok(p, def.nameRu() + " #" + uid + " готов. Интендант внутри откроет меню; /civ war — список и команды.");
         });
      }
   }

   // ---------------------------------------------------------------- уровни

   /**
    * Улучшить военные лагеря цивилизации (вики: 5M/10M/20M/50M монет и 500k/1M/2M/5M молоточков столицы).
    * Только лидер или советник, только в мирное время; уже стоящие лагеря не меняются, новые ставятся нового уровня.
    */
   public void upgrade(Player p, Civilization c) {
      if (c == null || !dev.civnext.core.civ.Roles.can(this.ctx.civ.roles(this.ctx.civ.resident(p)), dev.civnext.core.civ.Roles.Action.CIV_RESEARCH)) {
         throw Msg.fail("Улучшать военные лагеря могут лидер и советники цивилизации.");
      }

      this.ctx.upgrades.startCamp(c);
   }

   private String upgradeText(Civilization c) {
      int lv = this.ctx.upgrades.campLevel(c);
      dev.civnext.paper.civ.UpgradeService.Job j = this.ctx.upgrades.campJob(c);
      if (j != null) {
         return "§d⏳ " + this.ctx.upgrades.label(j) + ": " + Math.round(j.progress() * 100.0) + "%";
      }

      return lv >= 5
         ? "§aУровень военных лагерей: 5 (максимум)"
         : "§7Уровень военных лагерей: §f" + lv + "§7. До " + (lv + 1) + ": §6" + Msg.coins(dev.civnext.paper.civ.UpgradeService.CAMP_COST[lv + 1])
            + "§7 из казны цивилизации и §c" + Msg.num(dev.civnext.paper.civ.UpgradeService.CAMP_HAMMERS[lv + 1]) + "§7 молоточков столицы";
   }

   public void destroy(Player p, StructureInstance s, boolean byForce) {
      if (!byForce && !this.manages(p, s)) {
         throw Msg.fail("Снести лагерь могут глава города или лидеры цивилизации.");
      } else {
         Town t = this.ctx.civ.town(s.town());
         this.ctx.construction.demolish(s);
         this.ctx.npcs.forget(s.uid());
         if (t != null) {
            this.ctx.townSvc.tell(t, "§c" + s.def().nameRu() + " #" + s.uid() + " снесён.");
         }

         Msg.ok(p, s.def().nameRu() + " #" + s.uid() + " снесён.");
      }
   }

   /** Разрушение пушками: лагерь исчезает, ставить новый можно сразу (Чичен-Ица — не требуется ожидание). */
   public void onDestroyed(StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      this.ctx.construction.demolish(s);
      this.ctx.npcs.forget(s.uid());
      if (t != null) {
         this.ctx.townSvc.tell(t, "§c§l" + s.def().nameRu() + " #" + s.uid() + " разрушен врагом!");
      }
   }

   // ---------------------------------------------------------------- телепорт / возрождение

   public Location arrival(StructureInstance s) {
      World w = Bukkit.getWorld(s.world());
      if (w == null) {
         return null;
      } else {
         List<Location> pts = new ArrayList<>();

         try {
            Template t = this.ctx.construction.template(s.def(), s.templateFile());

            for (TemplateBlock b : t.markers()) {
               if (b.marker().equals("respawn") || b.marker().equals("revive") || b.marker().equals("spawn")) {
                  pts.add(new Location(w, s.cornerX() + b.x() + 0.5, s.cornerY() + b.y(), s.cornerZ() + b.z() + 0.5));
               }
            }
         } catch (IOException ignored) {
         }

         if (!pts.isEmpty()) {
            return pts.get(ThreadLocalRandom.current().nextInt(pts.size()));
         } else {
            return this.ctx.transport.arrival(s);
         }
      }
   }

   public void teleport(Player p, StructureInstance to) {
      if (!this.member(p, to)) {
         throw Msg.fail("Это лагерь чужой цивилизации.");
      } else if (to.hp() <= 0.0) {
         throw Msg.fail("Лагерь разрушен.");
      } else {
         long now = System.currentTimeMillis();
         long until = this.tpCooldown.getOrDefault(p.getUniqueId(), 0L);
         if (now < until) {
            throw Msg.fail("Перезарядка телепорта: ещё " + Msg.duration(until - now) + ".");
         } else {
            Location dst = this.arrival(to);
            if (dst == null) {
               throw Msg.fail("Лагерь не загружен — попробуйте позже.");
            } else {
               long cd = Math.max(0L, this.ctx.plugin.getConfig().getLong("war.camp.teleport-cooldown-seconds", 120L) - 15L * (this.level(to) - 1)) * 1000L;
               this.tpCooldown.put(p.getUniqueId(), now + cd);
               p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.0F);
               p.teleport(dst);
               Msg.ok(p, "Вы в «" + to.def().nameRu() + "» #" + to.uid() + " (уровень " + this.level(to) + ").");
            }
         }
      }
   }

   @EventHandler
   public void onDeath(PlayerDeathEvent e) {
      this.lastDeath.put(e.getPlayer().getUniqueId(), e.getPlayer().getLocation());
   }

   /** Точка возрождения в лагере: если игрок погиб рядом с лагерем своей цивилизации (радиус растёт с уровнем). */
   public Location respawnFor(Player p) {
      Location d = this.lastDeath.remove(p.getUniqueId());
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (d == null || c == null) {
         return null;
      } else {
         StructureInstance best = null;
         double bd = Double.MAX_VALUE;

         for (StructureInstance s : this.campsOf(c)) {
            if (s.world().equals(d.getWorld().getName())) {
               double radius = this.ctx.plugin.getConfig().getDouble("war.camp.respawn-radius", 150.0) + 50.0 * (this.level(s) - 1);
               double dist = Math.hypot(s.cornerX() + 16 - d.getX(), s.cornerZ() + 16 - d.getZ());
               if (dist <= radius && dist < bd) {
                  bd = dist;
                  best = s;
               }
            }
         }

         return best == null ? null : this.arrival(best);
      }
   }

   /** Сокращение задержки возрождения (секунды) за уровень ближайшего лагеря. */
   public int respawnBonus(Player p) {
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      int best = 0;

      for (StructureInstance s : this.campsOf(c)) {
         best = Math.max(best, this.level(s) - 1);
      }

      return 2 * best;
   }

   // ---------------------------------------------------------------- GUI и команды

   public void openCamp(Player p, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      Civilization c = this.ctx.civ.civOf(t);
      int lv = this.level(s);
      Screen sc = new Screen("§6" + s.def().nameRu() + " #" + s.uid());
      sc.card(
         Material.RED_BANNER,
         "§eИнтендант",
         List.of(
            "§7Город: §f" + (t == null ? "—" : t.name()) + "§7, цивилизация: §f" + (c == null ? "—" : c.name()),
            "§7Уровень: §f" + lv + "§7/5, прочность: §f" + Math.round(s.hp()) + "/" + Math.round(s.def().maxHp()),
            "§7Возрождение в лагере, если погибли в радиусе " + (int)(this.ctx.plugin.getConfig().getDouble("war.camp.respawn-radius", 150.0) + 50.0 * (lv - 1)) + " бл.",
            "§7Перезарядка телепорта: " + Math.max(0L, this.ctx.plugin.getConfig().getLong("war.camp.teleport-cooldown-seconds", 120L) - 15L * (lv - 1)) + " с"
         )
      );
      if (this.member(p, s)) {
         List<StructureInstance> camps = this.campsOf(c);

         for (StructureInstance o : camps) {
            if (!o.uid().equals(s.uid())) {
               sc.button(o.def().id().equals(SHIP) ? Material.OAK_BOAT : Material.RED_BANNER, "→ " + o.def().nameRu() + " #" + o.uid(), "§7Уровень " + this.level(o), x -> this.teleport(x, o));
            }
         }

         Town cap = c == null ? null : this.ctx.civ.town(c.capital());
         if (cap != null) {
            sc.button(Material.BEACON, "→ Военная комната столицы", "§7" + cap.name(), x -> this.toWarRoom(x, cap));
         }
      }

      if (this.manages(p, s)) {
         if (this.ctx.upgrades.campLevel(c) < 5 && this.ctx.upgrades.campJob(c) == null) {
            sc.button(Material.ANVIL, "Улучшить военные лагеря цивилизации", this.upgradeText(c) + "\n§7Только в мирное время; новые лагеря — нового уровня", x -> {
               this.upgrade(x, c);
               this.openCamp(x, s);
            });
         }

         sc.button(Material.TNT, "Снести лагерь", "§cБез возврата стоимости", x -> Ui.confirm(x, "§cСнести " + s.def().nameRu() + " #" + s.uid() + "?", List.of("§7Постройка исчезнет, предмет не вернётся."), "Снести", y -> this.destroy(y, s, false)));
      }

      sc.show(p);
   }

   private void toWarRoom(Player p, Town cap) {
      Location room = null;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals("capitol") && s.town().equalsIgnoreCase(cap.name()) && s.hp() > 0.0) {
            room = this.arrival(s);
         }
      }

      if (room == null) {
         throw Msg.fail("Капитолий не найден или не загружен.");
      } else {
         p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.0F);
         p.teleport(room);
         Msg.ok(p, "Вы в Капитолии города " + cap.name() + ".");
      }
   }

   private StructureInstance byArg(Civilization c, String arg) {
      for (StructureInstance s : this.campsOf(c)) {
         if (s.uid().equals(arg)) {
            return s;
         }
      }

      throw Msg.fail("Нет лагеря #" + arg + " (см. /civ war list).");
   }

   private StructureInstance here(Player p, Civilization c) {
      Block b = p.getLocation().getBlock();
      StructureInstance s = this.ctx.structureAt(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
      if (s != null && isCamp(s)) {
         return s;
      } else {
         List<StructureInstance> l = this.campsOf(c);
         StructureInstance best = null;
         double bd = 64.0;

         for (StructureInstance o : l) {
            if (o.world().equals(p.getWorld().getName())) {
               double d = Math.hypot(o.cornerX() + 16 - p.getX(), o.cornerZ() + 16 - p.getZ());
               if (d < bd) {
                  bd = d;
                  best = o;
               }
            }
         }

         if (best == null) {
            throw Msg.fail("Встаньте в лагерь или укажите его номер: /civ war upgrade <id>.");
         } else {
            return best;
         }
      }
   }

   public void command(Player p, String[] a) {
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (c == null) {
         throw Msg.fail("Вы не состоите в цивилизации.");
      } else {
         String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
         switch (sub) {
            case "list", "список" -> {
               List<StructureInstance> l = this.campsOf(c);
               Msg.info(p, "Военные лагеря (" + l.size() + "/" + this.maxCamps(c) + "):");
               if (l.isEmpty()) {
                  p.sendMessage("§7  Нет. Скрафтите предмет «Военный лагерь» и поставьте его вне городских земель (на воде — корабль).");
               }

               for (StructureInstance s : l) {
                  p.sendMessage(
                     "§7  #" + s.uid() + " §f" + s.def().nameRu() + " §7ур. " + this.level(s) + ", город " + s.town() + ", " + s.cornerX() + " " + s.cornerY() + " " + s.cornerZ() + " §8(" + Math.round(s.hp()) + " хп)"
                  );
               }
            }
            case "upgrade", "улучшить" -> {
               if (a.length > 1 && a[1].equalsIgnoreCase("info")) {
                  Msg.info(p, this.upgradeText(c));
               } else {
                  this.upgrade(p, c);
               }
            }
            case "destroy", "снести" -> {
               StructureInstance s = a.length > 1 ? this.byArg(c, a[1]) : this.here(p, c);
               Ui.confirm(p, "§cСнести " + s.def().nameRu() + " #" + s.uid() + "?", List.of("§7Постройка исчезнет, предмет не вернётся."), "Снести", y -> this.destroy(y, s, false));
            }
            case "tp", "тп" -> {
               if (a.length < 2) {
                  throw Msg.fail("/civ war tp <id> — телепорт в лагерь (из другого лагеря или военной комнаты).");
               }

               StructureInstance from = this.ctx.structureAt(p.getWorld().getName(), p.getLocation().getBlockX(), p.getLocation().getBlockY(), p.getLocation().getBlockZ());
               if (!p.isOp() && (from == null || !isCamp(from) && !from.def().id().equals("capitol"))) {
                  throw Msg.fail("Телепорт в лагерь доступен из военной комнаты Капитолия или другого лагеря.");
               }

               this.teleport(p, this.byArg(c, a[1]));
            }
            case "menu", "меню" -> this.openCamp(p, this.here(p, c));
            default -> {
               Msg.info(p, "/civ war list — лагеря; upgrade — улучшить лагеря цивилизации (до войны; upgrade info — статус); destroy [id] — снести; tp <id> — телепорт; menu — меню интенданта.");
               p.sendMessage("§7  Лагерь ставится предметом «Военный лагерь» (ПКМ) вне приватов; на воде получается Военный корабль.");
            }
         }
      }
   }
}
