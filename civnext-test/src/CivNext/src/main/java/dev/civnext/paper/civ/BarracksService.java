package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class BarracksService {
   private static final List<BarracksService.Unit> DEFAULTS = List.of(
      new BarracksService.Unit("settler", "Поселенец", "mat_settler", 25000.0, true, 500.0, true),
      new BarracksService.Unit("spy", "Шпион", "mat_spy", 50000.0, false, 2500.0, false),
      // вики «Вооружение»: «Формы делаются в бараках» (форма + осколок души → слиток души → Броня Души); цена вики не названа
      new BarracksService.Unit("soul_mold", "Форма для слитка души", "mat_soul_mold", 5000.0, false, 500.0, false),
      new BarracksService.Unit("cannon", "Пушка", "mat_cannon", 50000.0, false, 2000.0, false, "Баллистика", null, null, false),
      new BarracksService.Unit("prophet", "Пророк", "mat_prophet", 150000.0, false, 500.0, false, null, null, "w_notre_dame", true),
      new BarracksService.Unit(
         "art_nanoplast", "Нанопласты", "mat_art_nanoplast", 500000.0, false, 25000.0, false, null, "tavern", "w_statue_of_liberty", false
      ),
      new BarracksService.Unit(
         "art_invis_hat", "Шапка-невидимка", "mat_art_invis_hat", 250000.0, false, 2500.0, false, null, "tavern", "w_council_of_eight", false
      ),
      new BarracksService.Unit(
         "art_killer_brand", "Клеймо убийцы", "mat_art_killer_brand", 400000.0, false, 10000.0, false, null, "tavern", "w_himeji_castle", false
      ),
      new BarracksService.Unit(
         "art_rabbit_feet", "Кроличьи лапки", "mat_art_rabbit_feet", 120000.0, false, 1200.0, false, "Научный метод", "tavern", null, false
      ),
      new BarracksService.Unit(
         "art_travel_boots", "Сапоги путешествий", "mat_art_travel_boots", 150000.0, false, 1500.0, false, "Научный метод", "tavern", null, false
      ),
      new BarracksService.Unit(
         "art_miner_talisman", "Талисман шахтёра", "mat_art_miner_talisman", 270000.0, false, 3000.0, false, "Инновации", "tavern", null, false
      ),
      new BarracksService.Unit("art_witch_trick", "Уловка ведьмы", "mat_art_witch_trick", 20000.0, false, 1100.0, false, "Пивоварение", "tavern", null, false),
      new BarracksService.Unit("art_diver", "Водолаз", "mat_art_diver", 80000.0, false, 2000.0, false, "Инженерия", "tavern", null, false),
      new BarracksService.Unit(
         "art_glutton_cache", "Тайник обжоры", "mat_art_glutton_cache", 150000.0, false, 3000.0, false, "Конвейерная сборка", "tavern", null, false
      ),
      new BarracksService.Unit("art_engineer", "Инженер", "mat_art_engineer", 100000.0, false, 2500.0, false, "Машиностроение", "tavern", null, false),
      new BarracksService.Unit("art_conqueror", "Захватчик", "mat_art_conqueror", 175000.0, false, 3500.0, false, "Инновации", "tavern", null, false),
      new BarracksService.Unit(
         "art_fortified_tools", "Укреплённые инструменты", "mat_art_fortified_tools", 75000.0, false, 3000.0, false, "Инженерия", "tavern", null, false
      ),
      new BarracksService.Unit("art_archer", "Лучник", "mat_art_archer", 150000.0, false, 3500.0, false, "Составной лук", "tavern", null, false),
      new BarracksService.Unit("art_dragon_scale", "Чешуя дракона", "mat_art_dragon_scale", 50000.0, false, 2000.0, false, "Археология", "tavern", null, false)
   );
   private final CivContext ctx;
   private final File file;
   private final Map<String, BarracksService.Job> jobs = new LinkedHashMap<>();
   private final Map<String, Integer> selected = new HashMap<>();
   private final Map<String, Map<String, TemplateBlock>> markerCache = new HashMap<>();

   public BarracksService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "barracks.yml");
   }

   public List<BarracksService.Unit> units() {
      List<BarracksService.Unit> out = new ArrayList<>();
      ConfigurationSection s = this.ctx.plugin.getConfig().getConfigurationSection("barracks.units");

      for (BarracksService.Unit d : DEFAULTS) {
         ConfigurationSection u = s == null ? null : s.getConfigurationSection(d.id());
         if (u == null) {
            out.add(d);
         } else if (u.getBoolean("enabled", true)) {
            out.add(
               new BarracksService.Unit(
                  d.id(),
                  u.getString("name", d.name()),
                  u.getString("item", d.item()),
                  u.getDouble("coins", d.coins()),
                  u.getBoolean("scales-with-towns", d.scalesWithTowns()),
                  u.getDouble("hammers", d.hammers()),
                  u.getBoolean("leader-only", d.leaderOnly()),
                  d.tech(),
                  d.building(),
                  d.wonder(),
                  d.religion()
               )
            );
         }
      }

      return out;
   }

   public String requirement(BarracksService.Unit u, Town t) {
      Civilization c = this.ctx.civ.civOf(t);
      if (u.tech() != null) {
         TechTree.Tech tech = this.ctx.research.tree().find(u.tech());
         if (tech != null && (c == null || !c.hasTech(tech.id()))) {
            return "нужно изучение «" + tech.name() + "»";
         }
      }

      if (u.building() != null
         && this.ctx.structures.values().stream().noneMatch(s -> s.town().equalsIgnoreCase(t.name()) && s.def().id().equals(u.building()))) {
         return "нужна постройка «" + (this.ctx.catalog.containsKey(u.building()) ? this.ctx.catalog.get(u.building()).nameRu() : u.building()) + "»";
      } else if (u.wonder() != null
         && this.ctx
            .structures
            .values()
            .stream()
            .noneMatch(
               s -> s.def().id().equals(u.wonder())
                  && s.hp() > 0.0
                  && this.ctx.civ.town(s.town()) != null
                  && c != null
                  && c.key().equals(this.ctx.civ.town(s.town()).civ())
            )) {
         return "нужно построенное чудо «" + (this.ctx.catalog.containsKey(u.wonder()) ? this.ctx.catalog.get(u.wonder()).nameRu() : u.wonder()) + "»";
      } else {
         return u.religion() && this.ctx.religion.religionOf(c) == null ? "нужна религия цивилизации" : null;
      }
   }

   public BarracksService.Unit unit(String id) {
      for (BarracksService.Unit u : this.units()) {
         if (u.id().equalsIgnoreCase(id) || u.name().equalsIgnoreCase(id)) {
            return u;
         }
      }

      return null;
   }

   public double price(BarracksService.Unit u, Town t) {
      Civilization c = this.ctx.civ.civOf(t);
      int towns = c == null ? 1 : Math.max(1, this.ctx.civ.townsOf(c).size());
      return (u.scalesWithTowns() ? u.coins() * towns : u.coins()) * this.ctx.events.factor("unit");
   }

   private static String key(Town t) {
      return t.name().toLowerCase(Locale.ROOT);
   }

   public BarracksService.Unit selectedUnit(Town t) {
      List<BarracksService.Unit> us = this.units();
      int i = Math.floorMod(this.selected.getOrDefault(key(t), 0), us.size());
      return us.get(i);
   }

   public BarracksService.Job job(Town t) {
      return this.jobs.get(key(t));
   }

   public StructureInstance barracksOf(Town t) {
      for (StructureInstance s : this.ctx.structures.values()) {
         // у японцев Бараки заменяет Додзё — оно тренирует тех же юнитов
         if ((s.def().id().equals("barracks") || s.def().id().equals("dojo")) && s.town().equalsIgnoreCase(t.name())) {
            return s;
         }
      }

      return null;
   }

   private Map<String, TemplateBlock> markers(StructureInstance si) {
      return this.markerCache.computeIfAbsent(si.uid(), k -> {
         Map<String, TemplateBlock> m = new HashMap<>();

         try {
            Template t = this.ctx.construction.template(si.def(), si.templateFile());

            for (TemplateBlock b : t.markers()) {
               m.put(b.x() + "," + b.y() + "," + b.z(), b);
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Бараки " + si.uid() + ": нет шаблона — " + e.getMessage());
         }

         return m;
      });
   }

   private TemplateBlock markerAt(StructureInstance si, Block b) {
      return this.markers(si).get(b.getX() - si.cornerX() + "," + (b.getY() - si.cornerY()) + "," + (b.getZ() - si.cornerZ()));
   }

   public void onSign(Player p, StructureInstance si, Block b) {
      Town t = this.ctx.civ.town(si.town());
      if (t != null) {
         Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
         if (mine != null && mine == this.ctx.civ.civOf(t)) {
            TemplateBlock m = this.markerAt(si, b);
            String marker = m != null && m.marker() != null ? m.marker() : "";
            switch (marker) {
               case "prev":
                  this.cycle(p, t, -1);
                  break;
               case "next":
                  this.cycle(p, t, 1);
                  break;
               case "train":
                  this.train(p, t, this.selectedUnit(t));
                  break;
               case "progress":
                  this.progress(p, t);
                  break;
               default:
                  this.open(p, t);
            }
         } else {
            throw Msg.fail("Это Бараки чужого города.");
         }
      }
   }

   private void cycle(Player p, Town t, int dir) {
      List<BarracksService.Unit> us = this.units();
      int i = Math.floorMod(this.selected.getOrDefault(key(t), 0) + dir, us.size());
      this.selected.put(key(t), i);
      this.save();
      BarracksService.Unit u = us.get(i);
      p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6F, 1.2F);
      Msg.info(p, "Выбран юнит: §f" + u.name() + "§7 — " + Msg.coins(this.price(u, t)) + ", " + Msg.num(u.hammers()) + " молоточков.");
      this.updateSigns(t);
   }

   public void updateSigns(Town t) {
      StructureInstance si = this.barracksOf(t);
      if (si != null) {
         World w = Bukkit.getWorld(si.world());
         if (w != null && w.isChunkLoaded(si.cornerX() >> 4, si.cornerZ() >> 4)) {
            BarracksService.Unit u = this.selectedUnit(t);
            BarracksService.Job j = this.job(t);
            BarracksService.Unit ju = j == null ? null : this.unit(j.unit);

            for (Entry<String, TemplateBlock> e : this.markers(si).entrySet()) {
               TemplateBlock tb = e.getValue();

               String[] lines = switch (tb.marker()) {
                  case "prev" -> new String[]{"", "◀", "Предыдущий", ""};
                  case "next" -> new String[]{"", "▶", "Следующий", ""};
                  case "unitname" -> new String[]{"§l" + u.name(), Msg.coins(this.price(u, t)), Msg.num(u.hammers()) + " молот.", "§8◀ ▶ выбор"};
                  case "train" -> new String[]{"", "§2[Тренировать]", "из казны", ""};
                  case "progress" -> progressSign(ConstructionService.idOf(tb), j, ju);
                  default -> null;
               };
               if (lines != null) {
                  Block b = w.getBlockAt(si.cornerX() + tb.x(), si.cornerY() + tb.y(), si.cornerZ() + tb.z());
                  if (b.getState() instanceof Sign s) {
                     for (int i = 0; i < 4; i++) {
                        s.getSide(Side.FRONT).line(i, Component.text(lines[i]));
                     }

                     s.setWaxed(true);
                     s.update(true, false);
                  }
               }
            }
         }
      }
   }

   private static String[] progressSign(String id, BarracksService.Job j, BarracksService.Unit u) {
      int n;
      try {
         n = Integer.parseInt(id);
      } catch (NumberFormatException e) {
         n = 0;
      }

      if (j == null) {
         return n == 0 ? new String[]{"Тренировка", "§8нет", "", ""} : new String[]{"", "§8░░░░", "", ""};
      }

      int pct = (int)Math.floor(j.progress() * 100.0);
      if (n == 0) {
         return new String[]{"Тренировка", "§f" + (u == null ? j.unit : u.name()), j.ready ? "§aготов" : pct + "%", ""};
      }

      boolean filled = j.progress() >= n / 4.0;
      return new String[]{"", filled ? "§a████" : "§8░░░░", "", ""};
   }

   public void train(Player p, Town t, BarracksService.Unit u) {
      if (u == null) {
         throw Msg.fail("Нет такого юнита.");
      }

      if (this.barracksOf(t) == null) {
         throw Msg.fail("В городе " + t.name() + " нет достроенных Бараков.");
      }

      Resident r = this.ctx.civ.resident(p);
      Civilization c = this.ctx.civ.civOf(t);
      if (c != null && c == this.ctx.civ.civOf(r)) {
         boolean leader = c.isLeader(p.getUniqueId()) || c.leaders().contains(p.getUniqueId()) || p.getUniqueId().equals(c.founder());
         if (u.leaderOnly() && !leader) {
            throw Msg.fail(u.name() + ": тренировать могут только лидеры цивилизации.");
         }

         if (!leader && !t.isMayor(p.getUniqueId()) && !t.group("assistants").contains(p.getUniqueId())) {
            throw Msg.fail("Тренировать юнитов могут мэр, помощник мэра и лидеры цивилизации.");
         }

         String req = this.requirement(u, t);
         if (req != null) {
            throw Msg.fail(u.name() + ": " + req + ".");
         }

         BarracksService.Job cur = this.job(t);
         if (cur != null) {
            throw Msg.fail("Бараки заняты: тренируется " + this.name(cur) + " (" + Math.round(cur.progress() * 100.0) + "%). Отмена — /t barracks cancel.");
         }

         double cost = this.price(u, t);
         if (!t.withdraw(cost)) {
            throw Msg.fail(u.name() + " стоит " + Msg.coins(cost) + ", в казне " + Msg.coins(t.treasury()) + " (/t deposit).");
         }

         BarracksService.Job j = new BarracksService.Job();
         j.unit = u.id();
         j.hammersRequired = u.hammers();
         j.paid = cost;
         j.by = p.getUniqueId();
         j.civ = c.name();
         this.jobs.put(key(t), j);
         this.save();
         this.updateSigns(t);
         this.ctx
            .townSvc
            .tell(
               t,
               "§aБараки: начата тренировка «"
                  + u.name()
                  + "» ("
                  + p.getName()
                  + ") за "
                  + Msg.coins(cost)
                  + ", "
                  + Msg.num(u.hammers())
                  + " молоточков, ~"
                  + this.eta(t, j)
                  + "."
            );
      } else {
         throw Msg.fail("Тренировать могут только жители цивилизации города.");
      }
   }

   public void cancel(Player p, Town t) {
      BarracksService.Job j = this.job(t);
      if (j == null) {
         throw Msg.fail("В Бараках ничего не тренируется.");
      }

      Civilization c = this.ctx.civ.civOf(t);
      boolean leader = c != null && (c.isLeader(p.getUniqueId()) || c.leaders().contains(p.getUniqueId()) || p.getUniqueId().equals(c.founder()));
      if (!leader && !t.isMayor(p.getUniqueId()) && !p.getUniqueId().equals(j.by)) {
         throw Msg.fail("Отменить тренировку может мэр, лидер цивилизации или тот, кто её начал.");
      }

      if (j.ready) {
         throw Msg.fail(this.name(j) + " уже готов — освободите место в сундуке Бараков.");
      }

      this.jobs.remove(key(t));
      t.add(Town.Resource.COINS, j.paid);
      this.save();
      this.updateSigns(t);
      this.ctx.townSvc.tell(t, "§eБараки: тренировка «" + this.name(j) + "» отменена (" + p.getName() + "), " + Msg.coins(j.paid) + " вернулись в казну.");
   }

   /** Что тренируют бараки города одной строкой («Тренировка «Поселенец» 45%»); null — ничего. */
   public String jobLine(Town t) {
      BarracksService.Job j = this.job(t);
      if (j == null) {
         return null;
      }

      return "Тренировка «" + this.name(j) + "» " + (j.ready ? "— готов, заберите" : Math.round(j.progress() * 100.0) + "%");
   }

   private String name(BarracksService.Job j) {
      BarracksService.Unit u = this.unit(j.unit);
      return u == null ? j.unit : u.name();
   }

   public boolean boostSettler(Town t, double pct) {
      BarracksService.Job j = this.job(t);
      if (j != null && "settler".equals(j.unit) && !j.ready) {
         j.hammersDone = Math.min(j.hammersRequired, j.hammersDone + j.hammersRequired * pct);
         this.save();
         return true;
      } else {
         return false;
      }
   }

   public String eta(Town t, BarracksService.Job j) {
      double perHour = this.hammersPerHour(t);
      double hours = Math.max(0.0, j.hammersRequired - j.hammersDone) / perHour;
      return Msg.duration((long)(hours * 3600000.0 / Math.max(0.001, this.ctx.clock.speed())));
   }

   private double hammersPerHour(Town t) {
      double min = this.ctx.plugin.getConfig().getDouble("construction.min-hammers-per-hour", 300.0);
      return Math.max(min, t.lastHour(Town.Resource.HAMMERS));
   }

   public void minuteTick() {
      boolean changed = false;

      for (Entry<String, BarracksService.Job> e : List.copyOf(this.jobs.entrySet())) {
         Town t = this.ctx.civ.town(e.getKey());
         BarracksService.Job j = e.getValue();
         if (t == null) {
            this.jobs.remove(e.getKey());
            changed = true;
         } else {
            if (!j.ready) {
               j.hammersDone = Math.min(j.hammersRequired, j.hammersDone + this.hammersPerHour(t) / 60.0);
               if (j.hammersDone >= j.hammersRequired) {
                  j.ready = true;
                  changed = true;
               }
            }

            if (j.ready && this.deliver(t, j)) {
               this.jobs.remove(e.getKey());
               changed = true;
            }

            this.updateSigns(t);
         }
      }

      if (changed) {
         this.save();
      }
   }

   private boolean deliver(Town t, BarracksService.Job j) {
      BarracksService.Unit u = this.unit(j.unit);
      StructureInstance si = this.barracksOf(t);
      if (u != null && si != null) {
         World w = Bukkit.getWorld(si.world());
         if (w == null) {
            return false;
         }

         ItemStack item = this.ctx.items.create(this.ctx.items.catalog().get(u.item()), 1, j.civ);

         for (TemplateBlock tb : this.markers(si).values()) {
            if ("chest".equals(tb.marker())) {
               Block b = w.getBlockAt(si.cornerX() + tb.x(), si.cornerY() + tb.y(), si.cornerZ() + tb.z());
               if (b.getState() instanceof Container box && box.getInventory().addItem(new ItemStack[]{item}).isEmpty()) {
                  w.playSound(b.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0F, 1.0F);
                  this.ctx.townSvc.tell(t, "§a§lБараки: «" + u.name() + "» готов — он в сундуке Бараков (" + b.getX() + " " + b.getY() + " " + b.getZ() + ").");
                  return true;
               }
            }
         }

         // в модели нет меченого сундука (Додзё) — любой сундук или бочка постройки
         try {
            for (TemplateBlock tb : this.ctx.construction.template(si.def(), si.templateFile()).blocks()) {
               Block b = w.getBlockAt(si.cornerX() + tb.x(), si.cornerY() + tb.y(), si.cornerZ() + tb.z());
               if (tb.marker() == null && !tb.isAir() && b.getState() instanceof Container box && box.getInventory().addItem(new ItemStack[]{item}).isEmpty()) {
                  w.playSound(b.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0F, 1.0F);
                  this.ctx.townSvc.tell(t, "§a§l" + si.def().nameRu() + ": «" + u.name() + "» готов — он в хранилище (" + b.getX() + " " + b.getY() + " " + b.getZ() + ").");
                  return true;
               }
            }
         } catch (java.io.IOException e) {
            // нет шаблона — остаётся предупреждение ниже
         }

         if (!j.warned) {
            this.ctx.townSvc.tell(t, "§eБараки: «" + u.name() + "» готов, но сундук Бараков полон или сломан — освободите место.");
            j.warned = true;
         }

         return false;
      } else {
         return false;
      }
   }

   public void command(Player p, Town t, String[] a) {
      String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
      switch (sub) {
         case "":
         case "open":
            this.open(p, t);
            break;
         case "progress":
            this.progress(p, t);
            break;
         case "cancel":
            this.cancel(p, t);
            break;
         case "train":
            this.train(p, t, a.length > 2 ? this.unit(a[2]) : this.selectedUnit(t));
            break;
         case "list":
            for (BarracksService.Unit u : this.units()) {
               Msg.info(
                  p,
                  "§f"
                     + u.name()
                     + "§7 — "
                     + Msg.coins(this.price(u, t))
                     + ", "
                     + Msg.num(u.hammers())
                     + " молоточков"
                     + (u.leaderOnly() ? ", только лидеры" : "")
               );
            }
            break;
         default:
            throw Msg.fail("/t barracks [progress|cancel|train <юнит>|list]");
      }
   }

   public void progress(Player p, Town t) {
      BarracksService.Job j = this.job(t);
      if (j == null) {
         Msg.info(p, "В Бараках города " + t.name() + " ничего не тренируется.");
      } else {
         Msg.info(
            p,
            "Бараки: §f"
               + this.name(j)
               + "§7 — "
               + (
                  j.ready
                     ? "§aготов, ждёт места в сундуке"
                     : Math.round(j.progress() * 100.0)
                        + "% ("
                        + Msg.num(j.hammersDone)
                        + " / "
                        + Msg.num(j.hammersRequired)
                        + " молоточков), осталось ~"
                        + this.eta(t, j)
               )
         );
      }
   }

   public void open(Player p, Town t) {
      List<String> lines = new ArrayList<>();
      lines.add(
         "§7Юнит оплачивается из казны города (§6" + Msg.coins(t.treasury()) + "§7) и копит молоточки города (~" + Msg.num(this.hammersPerHour(t)) + "/ч)."
      );
      lines.add("§7Готовый юнит появится в сундуке Бараков. Не оставляйте Бараки без привата!");
      BarracksService.Job j = this.job(t);
      if (j != null) {
         lines.add("§eСейчас: " + this.name(j) + " — " + (j.ready ? "готов" : Math.round(j.progress() * 100.0) + "%, ~" + this.eta(t, j)));
      }

      if (this.barracksOf(t) == null) {
         lines.add("§cВ городе нет достроенных Бараков (/build Бараки, технология «Арсенал»).");
      }

      List<Ui.Button> b = new ArrayList<>();

      for (BarracksService.Unit u : this.units()) {
         String tip = "§6"
            + Msg.coins(this.price(u, t))
            + "  §c"
            + Msg.num(u.hammers())
            + " молоточков"
            + (u.leaderOnly() ? "\n§7Тренируют лидеры цивилизации" : "")
            + (
               u.id().equals("settler")
                  ? "\n§7ПКМ поселенцем — основать новый город цивилизации.\n§7Каждый следующий на " + Msg.coins(u.coins()) + " дороже."
                  : ""
            );
         String why = this.requirement(u, t);
         if (why != null) {
            tip = tip + "\n§c" + why;
         }

         b.add(new Ui.Button((j == null && why == null ? "§a" : "§8") + u.name(), tip, j == null && why == null ? pl -> this.train(pl, t, u) : null));
      }

      if (j != null && !j.ready) {
         b.add(new Ui.Button("§cОтменить тренировку", "§7Деньги вернутся в казну", pl -> this.cancel(pl, t)));
      }

      Ui.menu(p, "§6Бараки города " + t.name(), lines, null, b, 2);
   }

   public void load() {
      this.jobs.clear();
      this.selected.clear();
      this.markerCache.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         ConfigurationSection js = y.getConfigurationSection("jobs");
         if (js != null) {
            for (String k : js.getKeys(false)) {
               ConfigurationSection s = js.getConfigurationSection(k);
               if (s != null) {
                  BarracksService.Job j = new BarracksService.Job();
                  j.unit = s.getString("unit", "settler");
                  j.hammersDone = s.getDouble("done");
                  j.hammersRequired = s.getDouble("required");
                  j.paid = s.getDouble("paid");
                  j.ready = s.getBoolean("ready");
                  j.civ = s.getString("civ");
                  String by = s.getString("by");
                  j.by = by == null ? null : UUID.fromString(by);
                  this.jobs.put(k, j);
               }
            }
         }

         ConfigurationSection ss = y.getConfigurationSection("selected");
         if (ss != null) {
            for (String k : ss.getKeys(false)) {
               this.selected.put(k, ss.getInt(k));
            }
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, BarracksService.Job> e : this.jobs.entrySet()) {
         BarracksService.Job j = e.getValue();
         String p = "jobs." + e.getKey() + ".";
         y.set(p + "unit", j.unit);
         y.set(p + "done", j.hammersDone);
         y.set(p + "required", j.hammersRequired);
         y.set(p + "paid", j.paid);
         y.set(p + "ready", j.ready);
         y.set(p + "civ", j.civ);
         y.set(p + "by", j.by == null ? null : j.by.toString());
      }

      for (Entry<String, Integer> e : this.selected.entrySet()) {
         y.set("selected." + e.getKey(), e.getValue());
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("barracks.yml: " + e.getMessage());
      }
   }

   public static final class Job {
      String unit;
      double hammersDone;
      double hammersRequired;
      double paid;
      UUID by;
      String civ;
      boolean ready;
      boolean warned;

      double progress() {
         return this.hammersRequired <= 0.0 ? 1.0 : Math.min(1.0, this.hammersDone / this.hammersRequired);
      }
   }

   public record Unit(
      String id,
      String name,
      String item,
      double coins,
      boolean scalesWithTowns,
      double hammers,
      boolean leaderOnly,
      String tech,
      String building,
      String wonder,
      boolean religion
   ) {
      Unit(String id, String name, String item, double coins, boolean scales, double hammers, boolean leaderOnly) {
         this(id, name, item, coins, scales, hammers, leaderOnly, null, null, null, false);
      }
   }
}
