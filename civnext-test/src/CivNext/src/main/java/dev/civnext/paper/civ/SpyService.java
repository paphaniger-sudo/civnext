package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

public final class SpyService implements Listener {
   public static final Map<String, SpyService.Mission> MISSIONS = new LinkedHashMap<>();
   private final CivContext ctx;
   private final Map<UUID, SpyService.Run> runs = new HashMap<>();
   private final Map<UUID, Long> joined = new HashMap<>();
   private final Map<String, Long> prophetCooldown = new HashMap<>();
   private final Map<String, Long> townCooldown = new HashMap<>();

   private static void m(SpyService.Mission x) {
      MISSIONS.put(x.id(), x);
   }

   public SpyService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 20L, 20L);

      for (Player p : Bukkit.getOnlinePlayers()) {
         this.joined.put(p.getUniqueId(), System.currentTimeMillis());
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      this.joined.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
   }

   private boolean flag(ItemStack st, String f) {
      ItemDef d = st == null ? null : this.ctx.items.defOf(st);
      return d != null && d.flag(f);
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onUse(PlayerInteractEvent e) {
      if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && e.getHand() == EquipmentSlot.HAND) {
         Player p = e.getPlayer();
         ItemStack st = p.getInventory().getItemInMainHand();

         try {
            if (this.flag(st, "spy-unit")) {
               e.setCancelled(true);
               this.menu(p);
            } else if (this.flag(st, "prophet-unit")) {
               e.setCancelled(true);
               this.prophet(p, st);
            }
         } catch (Msg.Fail f) {
            Msg.err(p, f.getMessage());
         }
      }
   }

   private void prophet(Player p, ItemStack st) {
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      if (c == null) {
         throw Msg.fail("Пророк служит жителям цивилизации.");
      }

      if (this.ctx.religion.religionOf(c) == null) {
         throw Msg.fail("Нужна религия цивилизации (/civ religion).");
      }

      boolean notre = this.ctx
         .structures
         .values()
         .stream()
         .anyMatch(
            sx -> sx.def().id().equals("w_notre_dame")
               && sx.hp() > 0.0
               && this.ctx.civ.town(sx.town()) != null
               && c.key().equals(this.ctx.civ.town(sx.town()).civ())
         );
      if (!notre) {
         throw Msg.fail("Пророк действует только при построенном Нотр-Даме.");
      }

      long now = System.currentTimeMillis();
      long cd = this.prophetCooldown.getOrDefault(c.key(), 0L);
      if (now < cd) {
         throw Msg.fail("Пророк цивилизации отдыхает ещё " + Msg.duration(cd - now) + ".");
      }

      ReligionService.State s = this.ctx.religion.state(c);
      s.points(this.ctx.religion.points(c) + 300.0);
      this.ctx.religion.save();
      this.prophetCooldown.put(c.key(), now + 3600000L);
      st.setAmount(st.getAmount() - 1);
      this.ctx.townSvc.tellCiv(c, "§6Пророк " + p.getName() + " укрепил веру: +300 очков религии.");
   }

   private void menu(Player p) {
      if (this.runs.containsKey(p.getUniqueId())) {
         throw Msg.fail("Миссия уже идёт.");
      }

      long online = System.currentTimeMillis() - this.joined.getOrDefault(p.getUniqueId(), System.currentTimeMillis());
      if (online < this.ctx.plugin.getConfig().getLong("spy.min-online-minutes", 10L) * 60000L) {
         throw Msg.fail("Шпионом можно пользоваться после 10 минут в сети (ещё " + Msg.duration(600000L - online) + ").");
      }

      Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      Town target = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
      List<String> lines = new ArrayList<>();
      lines.add(
         target == null
            ? "§7Вы не в культуре чужого города — доступны только миссии «вне культуры»."
            : "§7Цель: город §f" + target.name() + "§7 («" + (this.ctx.civ.civOf(target) == null ? "?" : this.ctx.civ.civOf(target).name()) + "»)"
      );
      List<Ui.Button> b = new ArrayList<>();

      for (SpyService.Mission x : MISSIONS.values()) {
         String why = this.blocker(p, mine, target, x);
         b.add(
            new Ui.Button(
               (why == null ? "§a" : "§8") + x.name() + " §7— " + Msg.coins(x.cost()),
               "§7" + x.text() + "\n§7Длится " + x.seconds() + " с" + (why == null ? "" : "\n§c" + why),
               why == null ? pl -> this.begin(pl, x, target) : null
            )
         );
      }

      Ui.menu(p, "§8Миссии шпиона", lines, null, b, 1);
   }

   private String blocker(Player p, Civilization mine, Town target, SpyService.Mission x) {
      if (mine == null) {
         return "шпионят жители цивилизации";
      } else {
         TechTree.Tech tech = this.ctx.research.tree().find(x.tech());
         if (tech != null && !mine.hasTech(tech.id())) {
            return "нужно изучение «" + tech.name() + "»";
         } else if (target == null) {
            return "встаньте в культуре вражеского города";
         } else {
            Civilization theirs = this.ctx.civ.civOf(target);
            if (theirs == null || theirs == mine) {
               return "это ваш город";
            } else if (this.ctx.wars.allied(mine, theirs)) {
               return "нельзя шпионить у союзника";
            } else if (!x.outside() && this.ctx.civ.townAt(p.getLocation().getBlock()) != target) {
               return "нужно быть в привате этого города";
            } else if (x.id().equals("inquisition") && target.captured()) {
               return "город захвачен";
            } else {
               long cd = this.townCooldown.getOrDefault(target.name().toLowerCase(Locale.ROOT) + "|" + x.id(), 0L);
               if (System.currentTimeMillis() < cd) {
                  return "повторить можно через " + Msg.duration(cd - System.currentTimeMillis());
               } else {
                  return this.ctx.civ.resident(p).coins() < x.cost() ? "нужно " + Msg.coins(x.cost()) + " на счету" : null;
               }
            }
         }
      }
   }

   private void begin(Player p, SpyService.Mission x, Town target) {
      SpyService.Run r = new SpyService.Run();
      r.m = x;
      r.target = target;
      r.left = (int)Math.round(x.seconds() * this.ctx.plugin.getConfig().getDouble("spy.duration-factor", 1.0));
      this.runs.put(p.getUniqueId(), r);
      Msg.info(p, "§8Миссия «" + x.name() + "» началась: " + r.left + " с. Оставайтесь в культуре " + target.name() + " и выживите.");
   }

   private void tick() {
      for (Entry<UUID, SpyService.Run> e : List.copyOf(this.runs.entrySet())) {
         Player p = Bukkit.getPlayer(e.getKey());
         SpyService.Run r = e.getValue();
         if (p == null) {
            this.runs.remove(e.getKey());
         } else {
            Town here = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
            if (here != r.target) {
               this.runs.remove(e.getKey());
               this.report(p, r, false, "шпион покинул культуру города");
            } else {
               double w = 0.1;

               for (Player o : p.getWorld().getPlayers()) {
                  if (o != p && o.getLocation().distanceSquared(p.getLocation()) < 4096.0) {
                     w += 0.2;
                     break;
                  }
               }

               Iterator var10 = this.ctx.structures.values().iterator();

               while (true) {
                  if (var10.hasNext()) {
                     StructureInstance s = (StructureInstance)var10.next();
                     if (!s.def().id().startsWith("scout_") || s.hp() <= 0.0 || !s.world().equals(p.getWorld().getName())) {
                        continue;
                     }

                     if (!this.ctx.artifacts.active(p, "invis_hat")) {
                        if (Math.abs(p.getLocation().getX() - s.cornerX() - 8.0) <= 200.0 && Math.abs(p.getLocation().getZ() - s.cornerZ() - 8.0) <= 200.0) {
                           w += 0.5;
                        }
                        continue;
                     }
                  }

                  r.wanted = Math.min(100.0, r.wanted + w);
                  p.setExp((float)Math.min(0.999, r.wanted / 100.0));
                  Civilization victim = this.ctx.civ.civOf(r.target);
                  if (!r.told40 && r.wanted >= 40.0) {
                     r.told40 = true;
                     this.tellCiv(victim, "§eВ городе " + r.target.name() + " замечен шпион!");
                  }

                  if (!r.told80 && r.wanted >= 80.0) {
                     r.told80 = true;
                     Location l = p.getLocation();
                     this.tellCiv(victim, "§cШпион в " + r.target.name() + " на координатах " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ() + "!");
                  }

                  if (!r.told90 && r.wanted >= 90.0) {
                     r.told90 = true;
                     this.tellCiv(victim, "§4Шпион опознан: " + p.getName() + "!");
                  }

                  if (--r.left <= 0) {
                     this.runs.remove(e.getKey());
                     this.finish(p, r);
                  }
                  break;
               }
            }
         }
      }
   }

   private void tellCiv(Civilization c, String msg) {
      if (c != null) {
         this.ctx.townSvc.tellCiv(c, msg);
      }
   }

   @EventHandler
   public void onDeath(PlayerDeathEvent e) {
      SpyService.Run r = this.runs.remove(e.getPlayer().getUniqueId());
      if (r != null) {
         e.getDrops().add(this.book(e.getPlayer(), r, "Шпион погиб во время миссии."));
      }
   }

   private void finish(Player p, SpyService.Run r) {
      Civilization victim = this.ctx.civ.civOf(r.target);
      Resident res = this.ctx.civ.resident(p);
      if (!res.withdraw(r.m.cost())) {
         this.report(p, r, false, "не хватило монет на миссию");
      } else {
         double chance = this.ctx.plugin.getConfig().getDouble("spy.base-chance." + r.m.id(), r.m.id().equals("investigate") ? 0.95 : 0.75);
         if (r.m.online() > 0 && victim != null) {
            int total = 0;
            int on = 0;

            for (Town t : this.ctx.civ.townsOf(victim)) {
               if (!t.captured()) {
                  total += t.residents().size();

                  for (UUID id : t.residents()) {
                     if (Bukkit.getPlayer(id) != null) {
                        on++;
                     }
                  }
               }
            }

            if (total > 0) {
               chance *= 1.0 - (double)on / total * 0.5;
            }
         }

         if (r.wanted >= 90.0) {
            chance /= 2.0;
         }

         if (victim != null
            && this.ctx
               .structures
               .values()
               .stream()
               .anyMatch(
                  s -> s.def().id().equals("w_council_of_eight")
                     && s.hp() > 0.0
                     && this.ctx.civ.town(s.town()) != null
                     && victim.key().equals(this.ctx.civ.town(s.town()).civ())
               )) {
            chance *= 0.8;
         }

         if (r.m.id().equals("steal_treasury")
            && this.ctx.trade.buff(this.ctx.civ.townOf(res) == null ? r.target : this.ctx.civ.townOf(res), "dirty_money") > 0) {
            chance *= 1.5;
         }

         if (r.m.id().equals("poison_granary")
            && this.ctx.trade.buff(this.ctx.civ.townOf(res) == null ? r.target : this.ctx.civ.townOf(res), "granary_poison") > 0) {
            chance *= 1.5;
         }

         if (r.m.id().equals("sabotage") && this.ctx.trade.buff(this.ctx.civ.townOf(res) == null ? r.target : this.ctx.civ.townOf(res), "sabotage") > 0) {
            chance *= 1.5;
         }

         boolean ok = ThreadLocalRandom.current().nextDouble() < Math.min(1.0, chance);
         String result = ok ? this.apply(p, r) : "миссия провалена";
         if (ok && result == null) {
            result = "миссия выполнена";
         }

         this.report(p, r, ok, result);
      }
   }

   private String apply(Player p, SpyService.Run r) {
      Town t = r.target;
      Civilization victim = this.ctx.civ.civOf(t);
      long now = System.currentTimeMillis();
      ThreadLocalRandom rnd = ThreadLocalRandom.current();
      if (r.m.cooldownHours() > 0) {
         this.townCooldown.put(t.name().toLowerCase(Locale.ROOT) + "|" + r.m.id(), now + r.m.cooldownHours() * 3600000L);
      }

      switch (r.m.id()) {
         case "investigate":
            return "Город "
               + t.name()
               + ": жителей "
               + t.residents().size()
               + ", казна "
               + Msg.coins(t.treasury())
               + ", культура "
               + Msg.num(t.get(Town.Resource.CULTURE))
               + ", молоточки/ч "
               + Msg.num(t.lastHour(Town.Resource.HAMMERS))
               + ", наука цивилизации/ч "
               + (victim == null ? "?" : Msg.num(this.ctx.research.beakersPerHour(victim)))
               + ", изучается: "
               + (victim != null && victim.researching() != null ? this.ctx.research.name(victim.researching()) : "ничего")
               + ", религия: "
               + (
                  this.ctx.religion.religionOf(victim) == null
                     ? "нет"
                     : this.ctx.religion.religionOf(victim).name() + " (" + Msg.num(this.ctx.religion.points(victim)) + ")"
               );
         case "steal_treasury":
            StructureInstance hall = this.nearestCore(t, p.getLocation());
            if (hall != null && (!hall.world().equals(p.getWorld().getName()) || !(dist(hall, p.getLocation()) > 50.0))) {
               double v = Math.floor(t.treasury() * 0.2);
               t.withdraw(v);
               this.ctx.civ.resident(p).deposit(v);
               this.tellCiv(victim, "§cИз казны " + t.name() + " похищено " + Msg.coins(v) + "!");
               return "похищено " + Msg.coins(v);
            }

            return "слишком далеко от главного здания — казна не тронута";
         case "poison_quarry":
         case "poison_granary":
         case "poison_hive":
            int hours = switch (r.m.id()) {
               case "poison_quarry" -> rnd.nextInt(3, 25);
               case "poison_granary" -> rnd.nextInt(2, 25);
               default -> rnd.nextInt(1, 4);
            };
            String key = r.m.id().substring(7);
            t.upgrades().removeIf(u -> u.startsWith("poison:" + key + ":"));
            t.upgrades().add("poison:" + key + ":" + (now + hours * 3600000L));
            if (r.m.id().equals("poison_granary") && rnd.nextDouble() < 0.05) {
               for (StructureInstance s : this.ctx.structures.values()) {
                  if (s.def().id().equals("cottage") && s.town().equalsIgnoreCase(t.name())) {
                     s.setProgress(Math.max(1, s.level() - 1), 0);
                  }
               }
            }

            this.tellCiv(
               victim,
               "§cШпион отравил " + (key.equals("quarry") ? "карьер" : (key.equals("granary") ? "амбары" : "улей")) + " в " + t.name() + " на " + hours + " ч!"
            );
            return "отравлено на " + hours + " ч";
         case "sabotage":
            StructureInstance best = null;
            double bd = 51.0;

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.town().equalsIgnoreCase(t.name()) && !s.def().wonder() && !(s.hp() <= 0.0) && s.world().equals(p.getWorld().getName())) {
                  String id = s.def().id();
                  if (!id.equals("town_hall") && !id.equals("capitol")) {
                     double d = dist(s, p.getLocation());
                     if (d < bd) {
                        bd = d;
                        best = s;
                     }
                  }
               }
            }

            if (best == null) {
               return "рядом (50 блоков) нет построек";
            }

            best.setHp(0.0);
            this.ctx.effects.invalidate();
            this.tellCiv(victim, "§4Саботаж! В " + t.name() + " разрушено: " + best.def().nameRu());
            return "разрушено: " + best.def().nameRu();
         case "piracy":
            String got = this.ctx.trade.steal(p, t);
            if (got == null) {
               return "рядом (50 блоков) нет торгового здания с ресурсом";
            }

            this.tellCiv(victim, "§cПираты увели торговый ресурс «" + got + "» у " + t.name() + "!");
            return "получен ресурс «" + got + "»";
         case "inquisition":
            if (victim == null) {
               return "у города нет цивилизации";
            }

            ReligionService.State s = this.ctx.religion.state(victim);
            s.points(Math.max(0.0, this.ctx.religion.points(victim) - 200.0));
            this.ctx.religion.save();
            this.tellCiv(victim, "§cИнквизиция: цивилизация потеряла 200 очков религии!");
            return "−200 очков религии у «" + victim.name() + "»";
         default:
            return null;
      }
   }

   private StructureInstance nearestCore(Town t, Location l) {
      StructureInstance best = null;
      double bd = Double.MAX_VALUE;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name()) && s.world().equals(l.getWorld().getName())) {
            double d = dist(s, l);
            if (d < bd) {
               bd = d;
               best = s;
            }
         }
      }

      return best == null || !best.def().id().equals("town_hall") && !best.def().id().equals("capitol") ? (best == null ? null : best) : best;
   }

   private static double dist(StructureInstance s, Location l) {
      int sx = s.def().footprint().chunksA * 16;
      int sz = s.def().footprint().chunksB * 16;
      return Math.hypot(s.cornerX() + sx / 2.0 - l.getX(), s.cornerZ() + sz / 2.0 - l.getZ());
   }

   private void report(Player p, SpyService.Run r, boolean ok, String text) {
      p.setExp(0.0F);
      p.getInventory().addItem(new ItemStack[]{this.book(p, r, (ok ? "Успех. " : "Неудача. ") + text)});
      if (ok) {
         Msg.ok(p, "Миссия «" + r.m.name() + "»: " + text);
      } else {
         Msg.err(p, "Миссия «" + r.m.name() + "»: " + text);
      }
   }

   private ItemStack book(Player p, SpyService.Run r, String text) {
      ItemStack b = new ItemStack(Material.WRITTEN_BOOK);
      b.editMeta(
         BookMeta.class,
         m -> {
            m.setTitle("Отчёт шпиона");
            m.setAuthor(p.getName());
            m.addPages(
               new Component[]{
                  Component.text(
                     LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
                        + "\nМиссия: "
                        + r.m.name()
                        + "\nШпион: "
                        + p.getName()
                        + "\nЦель: "
                        + r.target.name()
                        + "\nРозыск: "
                        + Math.round(r.wanted)
                        + "%\n\n"
                        + text
                  )
               }
            );
         }
      );
      return b;
   }

   public static boolean poisoned(Town t, String key) {
      long now = System.currentTimeMillis();

      for (String u : t.upgrades()) {
         if (u.startsWith("poison:" + key + ":") && now < Long.parseLong(u.substring(("poison:" + key + ":").length()))) {
            return true;
         }
      }

      return false;
   }

   public void devStart(Player p, String mission) {
      SpyService.Mission x = MISSIONS.get(mission);
      if (x == null) {
         throw Msg.fail("Нет миссии " + mission);
      }

      Town target = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
      if (target == null) {
         throw Msg.fail("Встаньте в культуре чужого города.");
      }

      this.begin(p, x, target);
      this.runs.get(p.getUniqueId()).left = 2;
   }

   public boolean running(Player p) {
      return this.runs.containsKey(p.getUniqueId());
   }

   static {
      m(new SpyService.Mission("poison_quarry", "Отравление карьеров", "карьер города стоит 3–24 ч", 45000.0, 120, 1, "Конвейерная сборка", true, 36));
      m(new SpyService.Mission("investigate", "Расследовать город", "отчёт о городе, науке и религии цивилизации", 10000.0, 30, 0, "Научный метод", false, 0));
      m(
         new SpyService.Mission(
            "steal_treasury", "Воровство казны", "похищает 20% казны (в 50 блоках от главного здания)", 20000.0, 140, 0, "Национализм", false, 0
         )
      );
      m(
         new SpyService.Mission(
            "poison_granary", "Отравление амбаров", "коттеджи города стоят 2–24 ч, 5% — уровень коттеджей −1", 20000.0, 60, 1, "Национализм", true, 36
         )
      );
      m(new SpyService.Mission("poison_hive", "Отравление улья", "улей стоит 1–3 ч", 17500.0, 60, 0, "Национализм", true, 24));
      m(new SpyService.Mission("sabotage", "Саботаж", "разрушает ближайшую постройку (не чудо) в 50 блоках", 250000.0, 300, 1, "Научный метод", true, 0));
      m(
         new SpyService.Mission(
            "piracy", "Пиратство", "забирает торговый ресурс с вражеского торгового здания в 50 блоках", 5000.0, 60, 0, "Конвейерная сборка", true, 0
         )
      );
      m(
         new SpyService.Mission(
            "inquisition", "Инквизиция", "−200 очков религии цивилизации (в привате незахваченного города)", 100000.0, 120, 1, "Национализм", false, 0
         )
      );
   }

   public record Mission(String id, String name, String text, double cost, int seconds, int online, String tech, boolean outside, int cooldownHours) {
   }

   private static final class Run {
      SpyService.Mission m;
      Town target;
      double wanted;
      int left;
      boolean told40;
      boolean told80;
      boolean told90;
   }
}
