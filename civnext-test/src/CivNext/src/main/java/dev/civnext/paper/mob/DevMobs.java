package dev.civnext.paper.mob;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.arena.BossArena;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.npc.StewardService;
import dev.civnext.paper.quest.QuestService;
import dev.civnext.paper.world.CleanupService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;

public final class DevMobs {
   private static final String P = "§6[CivDev] §r";
   private final CivContext ctx;

   public DevMobs(CivContext ctx) {
      this.ctx = ctx;
   }

   private static Player player(CommandSender s) {
      if (s instanceof Player p) {
         return p;
      } else {
         throw new IllegalArgumentException("команда только для игрока");
      }
   }

   /** Источник урона для тестового удара (API 26.x требует DamageSource в событии урона). */
   private static org.bukkit.damage.DamageSource source(org.bukkit.entity.Entity by, boolean projectile) {
      org.bukkit.damage.DamageType type = projectile
         ? org.bukkit.damage.DamageType.ARROW
         : (by instanceof Player ? org.bukkit.damage.DamageType.PLAYER_ATTACK : org.bukkit.damage.DamageType.MOB_ATTACK);
      return org.bukkit.damage.DamageSource.builder(type).withCausingEntity(by).withDirectEntity(by).build();
   }

   private static void need(String[] a, int n, String usage) {
      if (a.length < n) {
         throw new IllegalArgumentException("использование: " + usage);
      }
   }

   public void run(CommandSender s, String[] a) {
      switch (a[0].toLowerCase()) {
         case "mob": {
            this.mob(s, a);
            break;
         }
         case "boss": {
            this.boss(s, a);
            break;
         }
         case "dungeon": {
            this.dungeon(s, a);
            break;
         }
         case "arena": {
            this.arena(s, a);
            break;
         }
         case "npc": {
            this.npc(s, a);
            break;
         }
         case "quest": {
            this.quest(s, a);
            break;
         }
         case "steward": {
            this.steward(s, a);
            break;
         }
         case "fx": {
            this.fx(s, a);
            break;
         }
         case "pregen": {
            need(a, 2, "pregen status|start|stop|size <блоков>");
            switch (a[1].toLowerCase()) {
               case "status":
                  s.sendMessage("§6[CivDev] §rПредгенерация: " + this.ctx.pregen.status());
                  return;
               case "start":
                  this.ctx.pregen.resume();
                  return;
               case "stop":
                  this.ctx.pregen.stop();
                  return;
               case "size":
                  need(a, 3, "pregen size <блоков>");
                  this.ctx.pregen.restart(Integer.parseInt(a[2]));
                  s.sendMessage("§6[CivDev] §rПредгенерация запущена заново: " + this.ctx.pregen.status());
                  return;
               default:
                  throw new IllegalArgumentException("pregen status|start|stop|size");
            }
         }
         case "webmap": {
            need(a, 2, "webmap status|pause|resume|rerender|queue");
            switch (a[1].toLowerCase()) {
               case "status":
                  s.sendMessage("§6[CivDev] §rВеб-карта: " + this.ctx.webmap.status());
                  return;
               case "pause":
               case "resume":
                  this.ctx.webmap.pauseRender(a[1].equalsIgnoreCase("pause"));
                  s.sendMessage("§6[CivDev] §rПервичная отрисовка: " + (a[1].equalsIgnoreCase("pause") ? "на паузе" : "продолжена"));
                  return;
               case "rerender":
                  this.ctx.webmap.restartRender();
                  s.sendMessage("§6[CivDev] §rВеб-карта: весь мир будет нарисован заново.");
                  return;
               case "queue": {
                  // перерисовать чанки вокруг игрока: /cvdev webmap queue [радиус]
                  org.bukkit.entity.Player p = player(s);
                  int r = a.length > 2 ? Integer.parseInt(a[2]) : 2;
                  int cx = p.getLocation().getBlockX() >> 4;
                  int cz = p.getLocation().getBlockZ() >> 4;
                  this.ctx.webmap.renderer().queueArea(p.getWorld().getName(), (cx - r) << 4, (cz - r) << 4, (cx + r) << 4, (cz + r) << 4);
                  s.sendMessage("§6[CivDev] §rВ очередь карты: " + (2 * r + 1) * (2 * r + 1) + " чанков.");
                  return;
               }
               default:
                  throw new IllegalArgumentException("webmap status|pause|resume|rerender|queue");
            }
         }
         case "hudpack": {
            need(a, 2, "hudpack on|off — считать ресурспак принятым (HUD-пилюли в босс-барах)");
            this.ctx.packHud.force(player(s), a[1].equalsIgnoreCase("on"));
            s.sendMessage("§6[CivDev] §rHUD-пак: " + a[1]);
            break;
         }
         default: {
            throw new IllegalArgumentException("mob | boss | dungeon | arena");
         }
      }
   }

   private void mob(CommandSender s, String[] a) {
      need(a, 2, "mob list|spawn <id> [n]|info <id>|hit <моб> <предмет>|bite <моб>|biome [ключ]|count|clear");
      switch (a[1].toLowerCase()) {
         case "list": {
            for (MobService.MobDef d : this.ctx.mobs.all().values()) {
               s.sendMessage("§6[CivDev] §r" + d.id() + " — " + this.ctx.mobs.describe(d));
            }
            break;
         }
         case "info": {
            need(a, 3, "mob info <id>");
            MobService.MobDef d = this.ctx.mobs.def(a[2]);
            if (d == null) {
               throw new IllegalArgumentException("нет моба " + a[2]);
            }

            s.sendMessage("§6[CivDev] §r" + this.ctx.mobs.describe(d));
            s.sendMessage("  биомы: " + (d.biomes().isEmpty() ? "сам не появляется" : d.biomes().toString()) + (d.water() ? " (вода)" : ""));
            s.sendMessage("  вес появления: " + d.weight() + ", опыт " + d.xpMin() + "–" + d.xpMax() + ", дропов: " + d.drops().size());
            break;
         }
         case "spawn": {
            need(a, 3, "mob spawn <id> [сколько]");
            Player p = player(s);
            int n = a.length > 3 ? Integer.parseInt(a[3]) : 1;
            Location at = p.getLocation().add(p.getLocation().getDirection().multiply(3));

            for (int i = 0; i < n; i++) {
               this.ctx.mobs.spawn(a[2], at);
            }

            s.sendMessage("§6[CivDev] §rЗаспавнено: " + a[2] + " ×" + n);
            break;
         }
         case "bite": {
            // mob bite <моб> — моб бьёт вас один раз; сколько ХП потеряно (проверка брони игрока и чистого урона)
            need(a, 3, "mob bite <моб>");
            Player p = player(s);
            LivingEntity attacker = this.ctx.mobs.spawn(a[2], p.getLocation().add(p.getLocation().getDirection().multiply(2)));
            p.setNoDamageTicks(0);
            double before = p.getHealth();
            org.bukkit.attribute.AttributeInstance atk = attacker.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
            p.damage(atk == null ? 1.0 : atk.getValue(), attacker);
            s.sendMessage("§6[CivDev] §r" + a[2] + " укусил: потеряно " + String.format(Locale.ROOT, "%.2f", before - p.getHealth()) + " ХП");
            attacker.remove();
            break;
         }         case "hit": {
            // mob hit <моб> <предмет CivNext> — удар предметом по свежему мобу; сколько ХП снялось (проверка брони)
            need(a, 4, "mob hit <моб> <предмет>");
            Player p = player(s);
            ItemStack weapon = this.ctx.items.create(a[3], 1);
            if (weapon == null) {
               throw new IllegalArgumentException("нет предмета " + a[3]);
            }

            ItemStack held = p.getInventory().getItemInMainHand();
            p.getInventory().setItemInMainHand(weapon);
            try {
               LivingEntity victim = this.ctx.mobs.spawn(a[2], p.getLocation().add(p.getLocation().getDirection().multiply(2)));
               double before = victim.getHealth();
               victim.setNoDamageTicks(0);
               victim.damage(1.0, p);
               double dealt = before - victim.getHealth();
               s.sendMessage("§6[CivDev] §r" + a[3] + " → " + a[2] + ": снято " + String.format(Locale.ROOT, "%.2f", dealt) + " ХП из " + before);
               victim.remove();
            } finally {
               p.getInventory().setItemInMainHand(held);
            }

            break;
         }         case "count": {
            s.sendMessage("§6[CivDev] §rКастомных мобов отслеживается: " + this.ctx.mobs.count() + ", взрывов Ruffian: " + RuffianBlast.BLASTS.get());
            break;
         }
         case "biome": {
            // mob biome [ключ] — кто и с какой вероятностью появляется в биоме (без ключа — биом под ногами)
            String biome = a.length > 2 ? a[2].toLowerCase(Locale.ROOT).replace("minecraft:", "") : player(s).getLocation().getBlock().getBiome().key().value();
            Map<MobService.MobDef, Double> land = this.ctx.mobs.candidates(biome, false);
            Map<MobService.MobDef, Double> water = this.ctx.mobs.candidates(biome, true);
            if (land.isEmpty() && water.isEmpty()) {
               s.sendMessage("§6[CivDev] §rБиом " + biome + ": мобы не появляются");
               break;
            }

            for (Map<MobService.MobDef, Double> c : List.of(land, water)) {
               double total = c.values().stream().mapToDouble(Double::doubleValue).sum();
               List<String> parts = new ArrayList<>();
               c.forEach((d, w) -> parts.add(d.id() + String.format(Locale.ROOT, " %.1f%%", 100.0 * w / total)));
               if (!parts.isEmpty()) {
                  s.sendMessage("§6[CivDev] §rБиом " + biome + (c == water ? " (вода)" : "") + ": " + String.join(", ", parts));
               }
            }
            break;
         }
         case "stats": {
            Player p = player(s);
            int custom = 0;
            int vanilla = 0;
            List<String> kinds = new ArrayList<>();

            for (Entity e : p.getWorld().getEntities()) {
               if (e instanceof LivingEntity && !(e instanceof Player)) {
                  if (this.ctx.mobs.isCustom(e)) {
                     custom++;
                  } else if (e instanceof Enemy) {
                     vanilla++;
                     kinds.add(e.getType() + "@" + e.getLocation().getBlockX() + "," + e.getLocation().getBlockZ());
                  }
               }
            }

            s.sendMessage(
               "§6[CivDev] §rВ мире «"
                  + p.getWorld().getName()
                  + "»: кастомных "
                  + custom
                  + ", ванильных враждебных "
                  + vanilla
                  + (kinds.isEmpty() ? "" : " " + kinds)
            );
            break;
         }
         case "near": {
            Player p = player(s);

            for (Entity e : p.getNearbyEntities(40.0, 40.0, 40.0)) {
               if (e instanceof LivingEntity le && this.ctx.mobs.isCustom(e)) {
                  AttributeInstance mx = le.getAttribute(Attribute.MAX_HEALTH);
                  AttributeInstance dm = le.getAttribute(Attribute.ATTACK_DAMAGE);
                  s.sendMessage(
                     "§6[CivDev] §r"
                        + this.ctx.mobs.idOf(e)
                        + " "
                        + le.getType()
                        + " хп "
                        + Math.round(le.getHealth())
                        + "/"
                        + Math.round(mx == null ? 0.0 : mx.getValue())
                        + " урон "
                        + (dm == null ? "—" : Math.round(dm.getValue() * 10.0) / 10.0)
                        + " биом "
                        + le.getLocation().getBlock().getBiome().key().value()
                        + (this.ctx.mobs.spawnBiome(le) == null ? "" : " появился " + this.ctx.mobs.spawnBiome(le))
                  );
               }
            }
            break;
         }
         case "dropsim": {
            need(a, 4, "mob dropsim <id> <сколько>");
            MobService.MobDef d = this.ctx.mobs.def(a[2]);
            if (d == null) {
               throw new IllegalArgumentException("нет моба " + a[2]);
            }

            int n = Integer.parseInt(a[3]);
            Map<String, Integer> got = new TreeMap<>();

            for (int i = 0; i < n; i++) {
               for (ItemStack st : this.ctx.mobs.rollDrops(d)) {
                  String k = this.ctx.items.defOf(st) != null ? this.ctx.items.defOf(st).id() : st.getType().name();
                  got.merge(k, st.getAmount(), Integer::sum);
               }
            }

            s.sendMessage("§6[CivDev] §r" + a[2] + " ×" + n + ":");

            for (MobService.Drop dr : d.drops()) {
               String k = dr.item() != null ? dr.item() : dr.vanilla().name();
               s.sendMessage(
                  String.format(
                     Locale.ROOT,
                     "  %s выпало %d (%.2f%%), в конфиге %.2f%%",
                     k,
                     got.getOrDefault(k, 0),
                     100.0 * got.getOrDefault(k, 0).intValue() / n,
                     dr.chance() * 100.0
                  )
               );
            }
            break;
         }
         case "clear": {
            Player p = player(s);
            int n = 0;

            for (Entity e : p.getWorld().getEntities()) {
               if (e instanceof LivingEntity && this.ctx.mobs.isCustom(e)) {
                  e.remove();
                  n++;
               }
            }

            s.sendMessage("§6[CivDev] §rУбрано кастомных мобов: " + n);
            break;
         }
         default: {
            throw new IllegalArgumentException("mob list|spawn|info|count|clear");
         }
      }
   }

   private void boss(CommandSender s, String[] a) {
      need(a, 2, "boss list|info <id>|spawn <id>|addspawn <id>|clearspawns <id>|kill <id>|loot <id>");
      switch (a[1].toLowerCase()) {
         case "list": {
            for (BossService.Def d : this.ctx.bosses.all().values()) {
               s.sendMessage(
                  "§6[CivDev] §r"
                     + d.id()
                     + " — "
                     + d.mob().name()
                     + "§r: "
                     + this.ctx.bosses.status(d.id())
                     + "§r, точек: "
                     + this.ctx.bosses.pointsOf(d.id()).size()
               );
            }
            break;
         }
         case "info": {
            need(a, 3, "boss info <id>");
            s.sendMessage("§6[CivDev] §r" + a[2] + ": " + this.ctx.bosses.status(a[2]));
            break;
         }
         case "spawn": {
            need(a, 3, "boss spawn <id> (у вас под ногами)");
            Player p = player(s);
            this.ctx.bosses.spawn(a[2], p.getLocation());
            break;
         }
         case "addspawn": {
            need(a, 3, "boss addspawn <id>");
            this.ctx.bosses.addPoint(a[2], player(s).getLocation());
            s.sendMessage("§6[CivDev] §rТочка появления добавлена (" + this.ctx.bosses.pointsOf(a[2]).size() + ").");
            break;
         }
         case "clearspawns": {
            need(a, 3, "boss clearspawns <id>");
            this.ctx.bosses.clearPoints(a[2]);
            s.sendMessage("§6[CivDev] §rТочки очищены.");
            break;
         }
         case "bite": {
            // mob bite <моб> — моб бьёт вас один раз; сколько ХП потеряно (проверка брони игрока и чистого урона)
            need(a, 3, "mob bite <моб>");
            Player p = player(s);
            LivingEntity attacker = this.ctx.mobs.spawn(a[2], p.getLocation().add(p.getLocation().getDirection().multiply(2)));
            p.setNoDamageTicks(0);
            double before = p.getHealth();
            org.bukkit.attribute.AttributeInstance atk = attacker.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
            p.damage(atk == null ? 1.0 : atk.getValue(), attacker);
            s.sendMessage("§6[CivDev] §r" + a[2] + " укусил: потеряно " + String.format(Locale.ROOT, "%.2f", before - p.getHealth()) + " ХП");
            attacker.remove();
            break;
         }         case "hit": {
            need(a, 5, "boss hit <id> <игрок> <урон>");
            LivingEntity e = this.ctx.bosses.entity(a[2]);
            Player by = Bukkit.getPlayerExact(a[3]);
            if (e == null || by == null) {
               throw new IllegalArgumentException("нет живого босса или игрока");
            }

            double dmg = Double.parseDouble(a[4]);
            EntityDamageByEntityEvent ev = new EntityDamageByEntityEvent(by, e, DamageCause.ENTITY_ATTACK, source(by, false), dmg);
            Bukkit.getPluginManager().callEvent(ev);
            if (e.getHealth() - dmg <= 0.0) {
               e.setHealth(0.0);
            } else {
               e.setHealth(e.getHealth() - dmg);
            }

            s.sendMessage("§6[CivDev] §rУдар нанесён, у босса " + Math.round(e.getHealth()) + " ХП.");
            break;
         }
         case "kill": {
            need(a, 3, "boss kill <id>");
            BossService.Def d = this.ctx.bosses.all().get(a[2]);
            if (d == null) {
               throw new IllegalArgumentException("нет босса " + a[2]);
            }

            this.ctx.bosses.despawn(d, "убран администратором");
            break;
         }
         case "loot": {
            need(a, 3, "boss loot <id> — выдать себе пробный лут");
            BossService.Def d = this.ctx.bosses.all().get(a[2]);
            if (d == null) {
               throw new IllegalArgumentException("нет босса " + a[2]);
            }

            Player p = player(s);

            for (ItemStack st : this.ctx.bosses.rollLoot(d)) {
               p.getInventory().addItem(new ItemStack[]{st});
            }

            s.sendMessage("§6[CivDev] §rПробный лут выдан.");
            break;
         }
         default: {
            throw new IllegalArgumentException("boss list|info|spawn|addspawn|clearspawns|kill|loot");
         }
      }
   }

   private void dungeon(CommandSender s, String[] a) {
      need(a, 2, "dungeon entry|exit|pos1|pos2|addspawn [n]|autofill <точек> [крыс]|clearspawns|fill|clearrats|status|enter|wave|cleanup|rebuild|liquids");
      switch (a[1].toLowerCase()) {
         case "entry": {
            this.ctx.dungeon.setEntry(player(s).getLocation());
            s.sendMessage("§6[CivDev] §rВход в подземелье задан.");
            break;
         }
         case "exit": {
            this.ctx.dungeon.setExit(player(s).getLocation());
            s.sendMessage("§6[CivDev] §rТочка выхода задана.");
            break;
         }
         case "pos1": {
            this.ctx.dungeon.setCorner(true, player(s).getLocation());
            s.sendMessage("§6[CivDev] §rУгол 1 области подземелья задан.");
            break;
         }
         case "pos2": {
            this.ctx.dungeon.setCorner(false, player(s).getLocation());
            s.sendMessage("§6[CivDev] §rУгол 2 области подземелья задан.");
            break;
         }
         case "addspawn": {
            this.ctx.dungeon.addSpawn(player(s).getLocation(), a.length > 2 ? Integer.parseInt(a[2]) : 3);
            s.sendMessage("§6[CivDev] §rТочка крыс добавлена (" + this.ctx.dungeon.spawnCount() + ").");
            break;
         }
         case "autofill": {
            need(a, 3, "dungeon autofill <точек> [крыс на точку]");
            int n = this.ctx.dungeon.autofill(Integer.parseInt(a[2]), a.length > 3 ? Integer.parseInt(a[3]) : 3);
            s.sendMessage("§6[CivDev] §rРасставлено точек: " + n);
            break;
         }
         case "clearspawns": {
            this.ctx.dungeon.clearSpawns();
            s.sendMessage("§6[CivDev] §rТочки крыс очищены.");
            break;
         }
         case "fill": {
            Player p = player(s);
            s.sendMessage("§6[CivDev] §rПоявилось крыс: " + this.ctx.dungeon.fill(p.getWorld()));
            break;
         }
         case "clearrats": {
            this.ctx.dungeon.clearRats();
            s.sendMessage("§6[CivDev] §rКрысы убраны.");
            break;
         }
         case "status": {
            s.sendMessage(
               "§6[CivDev] §rПодземелье: "
                  + (this.ctx.dungeon.configured() ? "настроено" : "не настроено")
                  + (this.ctx.dungeon.sewer().building() ? " (строится)" : "")
                  + ", мир " + this.ctx.dungeon.sewer().name()
                  + ", область "
                  + this.ctx.dungeon.regionText()
                  + ", точек "
                  + this.ctx.dungeon.spawnCount()
                  + ", крыс живых "
                  + this.ctx.dungeon.ratsAlive()
                  + ", до крыс "
                  + CleanupService.mmss(this.ctx.dungeon.msToRats())
                  + ", до очистки "
                  + CleanupService.mmss(this.ctx.cleanup.msToNext())
            );
            break;
         }
         case "wave": {
            this.ctx.dungeon.forceWave();
            s.sendMessage("§6[CivDev] §rВолна крыс запущена (появятся, когда в подземелье есть игрок).");
            break;
         }
         case "cleanup": {
            int[] n = this.ctx.cleanup.run();
            s.sendMessage("§6[CivDev] §rОчистка: предметов " + n[0] + ", мобов " + n[1] + ".");
            break;
         }
         case "liquids": {
            // сколько блоков лавы и воды в области подземелья (лавы быть не должно)
            int[] r = this.ctx.dungeon.region();
            org.bukkit.World w = org.bukkit.Bukkit.getWorld(this.ctx.dungeon.sewer().name());
            if (r == null || w == null) {
               throw new IllegalArgumentException("подземелье не настроено");
            }

            long lava = 0;
            long water = 0;
            for (int cx = r[0] >> 4; cx <= r[3] >> 4; cx++) {
               for (int cz = r[2] >> 4; cz <= r[5] >> 4; cz++) {
                  org.bukkit.ChunkSnapshot snap = w.getChunkAt(cx, cz).getChunkSnapshot();
                  for (int x = 0; x < 16; x++) {
                     for (int z = 0; z < 16; z++) {
                        for (int y = r[1]; y <= r[4]; y++) {
                           org.bukkit.Material m = snap.getBlockType(x, y, z);
                           if (m == org.bukkit.Material.LAVA) {
                              lava++;
                           } else if (m == org.bukkit.Material.WATER) {
                              water++;
                           }
                        }
                     }
                  }
               }
            }

            s.sendMessage("§6[CivDev] §rЖидкости подземелья: лавы " + lava + ", воды " + water);
            break;
         }         case "rebuild": {
            // заново вставить лабиринт из схемы и пересчитать вход и точки крыс
            this.ctx.dungeon.sewer().build(m -> s.sendMessage("§6[CivDev] §r" + m), true);
            break;
         }
         case "enter": {
            this.ctx.dungeon.enter(player(s));
            break;
         }
         default: {
            throw new IllegalArgumentException("dungeon entry|exit|pos1|pos2|addspawn|autofill|clearspawns|fill|clearrats|status|enter|wave|cleanup|rebuild|liquids");
         }
      }
   }

   private void npc(CommandSender s, String[] a) {
      need(a, 2, "npc spawn <guide|elder|steward|keeper>|talk <тип>|list|clear");
      switch (a[1].toLowerCase()) {
         case "spawn": {
            need(a, 3, "npc spawn <тип>");
            Player p = player(s);
            this.ctx.npcs.spawn(a[2], "manual", p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(2)));
            s.sendMessage("§6[CivDev] §rNPC создан: " + a[2]);
            break;
         }
         case "talk": {
            need(a, 3, "npc talk <тип>");
            this.ctx.dialogs.talk(player(s), a[2]);
            break;
         }
         case "list": {
            s.sendMessage("§6[CivDev] §rNPC: " + this.ctx.npcs.counts());
            break;
         }
         case "clear": {
            s.sendMessage("§6[CivDev] §rУбрано NPC: " + this.ctx.npcs.clearAll());
            break;
         }
         default: {
            throw new IllegalArgumentException("npc spawn|talk|list|clear");
         }
      }
   }

   private void quest(CommandSender s, String[] a) {
      need(a, 2, "quest check|status|open");
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.townOf(r);
      Civilization c = this.ctx.civ.civOf(r);
      switch (a[1].toLowerCase()) {
         case "check": {
            this.ctx.quests.checkNow();
            s.sendMessage("§6[CivDev] §rЗадания проверены.");
            break;
         }
         case "open": {
            this.ctx.quests.open(p);
            break;
         }
         case "status": {
            s.sendMessage(
               "§6[CivDev] §rВыполнено: город "
                  + (t == null ? "-" : this.ctx.quests.doneCount(this.ctx.quests.scopeKeyTown(t)))
                  + ", цивилизация "
                  + (c == null ? "-" : this.ctx.quests.doneCount(this.ctx.quests.scopeKeyCiv(c)))
            );

            for (QuestService.View v : this.ctx.quests.views("town", t, c, r)) {
               s.sendMessage("§6[CivDev] §r [город] " + v.q().id() + " " + v.state() + " " + Math.round(v.fraction() * 100.0) + "%");
            }

            for (QuestService.View v : this.ctx.quests.views("civ", t, c, r)) {
               s.sendMessage("§6[CivDev] §r [цив] " + v.q().id() + " " + v.state() + " " + Math.round(v.fraction() * 100.0) + "%");
            }

            for (QuestService.Active b : this.ctx.quests.activeBuffs(t, c)) {
               s.sendMessage(
                  "§6[CivDev] §r бафф "
                     + b.quest()
                     + ": "
                     + b.buff().stat()
                     + " +"
                     + b.buff().pct()
                     + "% +"
                     + b.buff().add()
                     + " ("
                     + this.ctx.quests.remaining(b)
                     + ")"
               );
            }

            s.sendMessage("§6[CivDev] §r подсказка: " + this.ctx.quests.tracker(p));
            break;
         }
         default: {
            throw new IllegalArgumentException("quest check|status|open");
         }
      }
   }

   private void steward(CommandSender s, String[] a) {
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      Civilization c = this.ctx.civ.civOf(r);
      if (c == null) {
         throw new IllegalArgumentException("вы не в цивилизации");
      }

      if (a.length > 1 && a[1].equalsIgnoreCase("open")) {
         this.ctx.steward.open(p);
      } else {
         for (StewardService.TechAdvice t : this.ctx.steward.techAdvice(c, 3)) {
            s.sendMessage("§6[CivDev] §rизучить: " + t.tech().name() + " (" + Math.round(t.score()) + ") " + String.join(" | ", t.why()).replaceAll("§.", ""));
         }

         for (Town town : this.ctx.civ.townsOf(c)) {
            for (StewardService.BuildAdvice b : this.ctx.steward.buildAdvice(town, c, r, 3)) {
               s.sendMessage(
                  "§6[CivDev] §r"
                     + town.name()
                     + ": строить "
                     + b.def().nameRu()
                     + " ("
                     + Math.round(b.score())
                     + ") "
                     + String.join(" | ", b.why()).replaceAll("§.", "")
               );
            }
         }

         StewardService.Terrain tr = this.ctx.steward.terrain(this.ctx.civ.townsOf(c));
         s.sendMessage(
            "§6[CivDev] §r"
               + String.format(
                  Locale.ROOT,
                  "земли: лес %.0f%% равнины %.0f%% горы %.0f%% вода %.0f%% (чанков %d)",
                  tr.forest() * 100.0,
                  tr.plains() * 100.0,
                  tr.mountain() * 100.0,
                  tr.water() * 100.0,
                  tr.desert() * 100.0 > 0.0 ? tr.chunks() : tr.chunks()
               )
         );
      }
   }

   private void fx(CommandSender s, String[] a) {
      Player p = player(s);
      Town t = this.ctx.civ.townOf(this.ctx.civ.resident(p));
      if (t == null) {
         throw new IllegalArgumentException("вы не в городе");
      }

      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      s.sendMessage(
         "§6[CivDev] §rскан: "
            + (sn.scan().complete() ? "полный" : "НЕПОЛНЫЙ, не хватает " + sn.scan().missing())
            + ", чанков биомов "
            + sn.scan().chunks().values().stream().mapToInt(Integer::intValue).sum()
      );
      s.sendMessage(
         "§6[CivDev] §rв час: молотки "
            + Math.round(sn.perHour().get(Stat.HAMMERS))
            + " наука "
            + Math.round(sn.perHour().get(Stat.BEAKERS))
            + " культура "
            + Math.round(sn.perHour().get(Stat.CULTURE))
            + " монеты "
            + Math.round(sn.perHour().get(Stat.COINS))
            + ", счастье "
            + Math.round(sn.happy().percent() * 100.0)
            + "%"
      );
   }

   private void arena(CommandSender s, String[] a) {
      need(a, 2, "arena status|enter|leave|spawn <id>|stun|hit <урон>|kill|reset|stop|anchors|info");
      BossArena ar = this.ctx.arena;
      switch (a[1].toLowerCase()) {
         case "status":
         case "info": {
            s.sendMessage(
               "§6[CivDev] §rАрена: "
                  + ar.status()
                  + (ar.fighting() ? " (состояние " + ar.stateName() + ", ×" + ar.multiplierNow() + ", якорей " + ar.anchorCount() + ")" : "")
            );
            break;
         }
         case "portal": {
            ar.openPortal(player(s), null);
            break;
         }
         case "tryenter": {
            try {
               ar.enter(player(s));
            } catch (Msg.Fail f) {
               s.sendMessage("§6[CivDev] §r§c" + f.getMessage());
            }
            break;
         }
         case "enter": {
            try {
               ar.forceEnter(player(s));
            } catch (Msg.Fail f) {
               s.sendMessage("§6[CivDev] §r§c" + f.getMessage());
            }
            break;
         }
         case "leave": {
            ar.leave(player(s));
            break;
         }
         case "spawn": {
            need(a, 3, "arena spawn <ender_dragon|wither_king>");
            ar.startFight(a[2]);
            s.sendMessage("§6[CivDev] §rБой запущен: " + a[2]);
            break;
         }
         case "stun": {
            ar.stunNow();
            s.sendMessage("§6[CivDev] §rВсе якоря убраны — босс будет оглушён на ближайшем шаге.");
            break;
         }
         case "bite": {
            // mob bite <моб> — моб бьёт вас один раз; сколько ХП потеряно (проверка брони игрока и чистого урона)
            need(a, 3, "mob bite <моб>");
            Player p = player(s);
            LivingEntity attacker = this.ctx.mobs.spawn(a[2], p.getLocation().add(p.getLocation().getDirection().multiply(2)));
            p.setNoDamageTicks(0);
            double before = p.getHealth();
            org.bukkit.attribute.AttributeInstance atk = attacker.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
            p.damage(atk == null ? 1.0 : atk.getValue(), attacker);
            s.sendMessage("§6[CivDev] §r" + a[2] + " укусил: потеряно " + String.format(Locale.ROOT, "%.2f", before - p.getHealth()) + " ХП");
            attacker.remove();
            break;
         }         case "hit": {
            need(a, 3, "arena hit <урон>");
            LivingEntity e = ar.bossEntity();
            if (e == null) {
               throw new IllegalArgumentException("боя нет");
            }

            Player by = player(s);
            double dmg = Double.parseDouble(a[2]);
            double before = e.getHealth();
            double sc = ar.hpScale();
            EntityDamageByEntityEvent ev = new EntityDamageByEntityEvent(by, e, DamageCause.PROJECTILE, source(by, true), dmg);
            Bukkit.getPluginManager().callEvent(ev);
            if (!ev.isCancelled()) {
               double d = ev.getDamage();
               if (e.getHealth() - d <= 0.0) {
                  e.setHealth(0.0);
               } else {
                  e.setHealth(e.getHealth() - d);
               }
            }

            s.sendMessage(
               "§6[CivDev] §rУдар "
                  + dmg
                  + " → снято "
                  + Math.round((before - e.getHealth()) * sc)
                  + " ХП (состояние "
                  + ar.stateName()
                  + ", ×"
                  + ar.multiplierNow()
                  + "), осталось "
                  + Math.round(e.getHealth() * sc)
            );
            break;
         }
         case "breakanchor": {
            s.sendMessage("§6[CivDev] §r" + (ar.breakOneAnchor(player(s)) ? "Якорь разбит, осталось " + ar.anchorCount() : "нет якорей"));
            break;
         }
         case "kit": {
            Player p = player(s);
            boolean off = a.length > 2 && a[2].equalsIgnoreCase("off");
            if (off) {
               p.getInventory().setArmorContents(new ItemStack[4]);
               s.sendMessage("§6[CivDev] §rНебесная броня снята.");
            } else {
               p.getInventory().setHelmet(this.ctx.items.create("mat_sky_helmet", 1));
               p.getInventory().setChestplate(this.ctx.items.create("mat_sky_chestplate", 1));
               p.getInventory().setLeggings(this.ctx.items.create("mat_sky_leggings", 1));
               p.getInventory().setBoots(this.ctx.items.create("mat_sky_boots", 1));
               p.getInventory()
                  .addItem(
                     new ItemStack[]{this.ctx.items.create("mat_sky_sword", 1), this.ctx.items.create("mat_sky_bow", 1), new ItemStack(Material.ARROW, 64)}
                  );
               s.sendMessage("§6[CivDev] §rНебесный комплект надет, меч и лук в инвентаре.");
            }
            break;
         }
         case "hurt": {
            need(a, 3, "arena hurt <урон> — босс бьёт вас (проверка небесной брони)");
            Player p = player(s);
            LivingEntity boss = ar.bossEntity();
            p.setNoDamageTicks(0);
            p.setLastDamage(0.0);
            double before = p.getHealth();
            p.damage(Double.parseDouble(a[2]), boss);
            s.sendMessage(
               "§6[CivDev] §rУрон "
                  + a[2]
                  + " → потеряно "
                  + String.format(Locale.ROOT, "%.1f", before - p.getHealth())
                  + " ХП, сет "
                  + (ar.hasSkySet(p) ? "небесный" : "не небесный")
            );
            break;
         }
         case "melee": {
            LivingEntity e = ar.bossEntity();
            if (e == null) {
               throw new IllegalArgumentException("боя нет");
            }

            Player by = player(s);
            double before = e.getHealth();
            double sc = ar.hpScale();
            EntityDamageByEntityEvent ev = new EntityDamageByEntityEvent(by, e, DamageCause.ENTITY_ATTACK, source(by, false), 1.0);
            Bukkit.getPluginManager().callEvent(ev);
            if (ev.isCancelled()) {
               s.sendMessage("§6[CivDev] §rУдар отменён (оружие не небесное)");
            } else {
               e.setHealth(Math.max(0.0, e.getHealth() - ev.getDamage()));
               s.sendMessage(
                  "§6[CivDev] §rУдар оружием в руке → снято "
                     + String.format(Locale.ROOT, "%.1f", (before - e.getHealth()) * sc)
                     + " ХП (состояние "
                     + ar.stateName()
                     + ", ×"
                     + ar.multiplierNow()
                     + ")"
               );
            }
            break;
         }
         case "kill": {
            LivingEntity e = ar.bossEntity();
            if (e == null) {
               throw new IllegalArgumentException("боя нет");
            }

            e.setHealth(0.0);
            break;
         }
         case "reset": {
            ar.resetTimers();
            s.sendMessage("§6[CivDev] §rТаймеры боссов арены сброшены — можно вызывать сразу.");
            break;
         }
         case "stop": {
            ar.stopFight();
            break;
         }
         case "anchors": {
            int i = 0;

            for (Location l : ar.anchorList()) {
               s.sendMessage("§6[CivDev] §r" + i++ + ": " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
            }
            break;
         }
         case "boss": {
            LivingEntity e = ar.bossEntity();
            if (e == null) {
               throw new IllegalArgumentException("боя нет");
            }

            Location l = e.getLocation();
            s.sendMessage(
               "§6[CivDev] §rБосс: "
                  + String.format(Locale.ROOT, "%.1f %.1f %.1f", l.getX(), l.getY(), l.getZ())
                  + " "
                  + (e instanceof EnderDragon d ? "фаза " + d.getPhase() : e.getType())
                  + ", состояние "
                  + ar.stateName()
                  + ", якорей "
                  + ar.anchorCount()
                  + ", волна "
                  + ar.waveNow()
                  + ", ХП "
                  + Math.round(e.getHealth() * ar.hpScale())
            );
            break;
         }
         default: {
            throw new IllegalArgumentException("arena status|enter|leave|spawn|stun|hit|kill|reset|stop|anchors|boss");
         }
      }
   }

   public List<String> complete(String[] a) {
      if (a.length == 2) {
         return switch (a[0].toLowerCase()) {
            case "mob" -> List.of("list", "spawn", "info", "biome", "count", "clear");
            case "boss" -> List.of("list", "info", "spawn", "addspawn", "clearspawns", "kill", "loot");
            case "arena" -> List.of(
               "status",
               "portal",
               "tryenter",
               "breakanchor",
               "kit",
               "hurt",
               "melee",
               "enter",
               "leave",
               "spawn",
               "stun",
               "hit",
               "kill",
               "reset",
               "stop",
               "anchors",
               "boss"
            );
            default -> List.of("entry", "exit", "pos1", "pos2", "addspawn", "autofill", "clearspawns", "fill", "clearrats", "status", "enter");
         };
      } else if (a.length == 3 && a[0].equalsIgnoreCase("mob")) {
         return this.ctx.mobs.ids();
      } else if (a.length == 3 && a[0].equalsIgnoreCase("arena") && a[1].equalsIgnoreCase("spawn")) {
         return this.ctx.arena.bossIds();
      } else {
         return a.length == 3 && a[0].equalsIgnoreCase("boss") ? List.copyOf(this.ctx.bosses.all().keySet()) : List.of();
      }
   }
}
