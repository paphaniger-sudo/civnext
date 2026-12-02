package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.mining.MiningTables;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

public final class DevMining {
   private static final String P = "§6[CivDev] §r";
   private final CivContext ctx;

   public DevMining(CivContext ctx) {
      this.ctx = ctx;
   }

   private static void need(String[] a, int n, String usage) {
      if (a.length < n) {
         throw new IllegalArgumentException("использование: /cvdev mining " + usage);
      }
   }

   private StructureInstance here(CommandSender s) {
      if (!(s instanceof Player p)) {
         throw new IllegalArgumentException("команда только для игрока");
      } else {
         Location l = p.getLocation();
         StructureInstance si = this.ctx.structureAt(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
         if (si == null || !si.def().id().equals("quarry") && !si.def().id().equals("trommel")) {
            StructureInstance best = null;
            double bd = 6400.0;

            for (StructureInstance o : this.ctx.structures.values()) {
               if (o.world().equals(l.getWorld().getName()) && (o.def().id().equals("quarry") || o.def().id().equals("trommel"))) {
                  double d = Math.pow(o.cornerX() - l.getX(), 2.0) + Math.pow(o.cornerZ() - l.getZ(), 2.0);
                  if (d < bd) {
                     bd = d;
                     best = o;
                  }
               }
            }

            if (best == null) {
               throw new IllegalArgumentException("встаньте рядом с Карьером или Дробилкой (до 80 блоков)");
            } else {
               return best;
            }
         } else {
            return si;
         }
      }
   }

   private Town town(StructureInstance si) {
      return this.ctx.civ.town(si.town());
   }

   public void run(CommandSender s, String[] a) {
      need(a, 2, "status|fill|run|out|clear|gov|level|trade|sim|tick");
      switch (a[1].toLowerCase(Locale.ROOT)) {
         case "status": {
            this.status(s);
            break;
         }
         case "fill": {
            this.fill(s, a);
            break;
         }
         case "run": {
            StructureInstance si = this.here(s);
            double min = a.length > 2 ? Double.parseDouble(a[2]) : 1.0;
            int done = this.ctx.mining.runFor(si, min);
            s.sendMessage("§6[CivDev] §rЦиклов: " + done + " · " + this.ctx.mining.statusOf(si.uid()).state);
            break;
         }
         case "tick": {
            this.ctx.mining.minuteTick();
            s.sendMessage("§6[CivDev] §rИгровая минута для всех карьеров и дробилок выполнена.");
            break;
         }
         case "out": {
            this.out(s);
            break;
         }
         case "clear": {
            StructureInstance si = this.here(s);

            for (String id : List.of("0", "1", "2")) {
               for (Inventory inv : this.ctx.mining.inventories(si, id)) {
                  inv.clear();
               }
            }

            s.sendMessage("§6[CivDev] §rСундуки очищены.");
            break;
         }
         case "gov": {
            need(a, 3, "gov <строй>");
            Government g = Government.find(a[2]);
            if (g == null) {
               throw new IllegalArgumentException("нет такого строя");
            }

            Civilization c = this.ctx.civ.civOf(this.town(this.here(s)));
            c.setPendingGovernment(null);
            c.setAnarchyEndsAt(0L);
            c.setGovernment(g.id());
            this.ctx.effects.invalidate();
            s.sendMessage("§6[CivDev] §rСтрой цивилизации " + c.name() + ": " + g.name());
            break;
         }
         case "level": {
            need(a, 4, "level quarry|trommel 1-4");
            Town t = this.town(this.here(s));
            String prefix = a[2].equalsIgnoreCase("quarry") ? "quarry:" : "trommel:";
            t.upgrades().removeIf(u -> u.startsWith(prefix));
            t.upgrades().add(prefix + Integer.parseInt(a[3]));
            s.sendMessage("§6[CivDev] §r" + prefix + a[3]);
            break;
         }
         case "trade": {
            need(a, 3, "trade coffee|guarana|oil|whales");
            Town t = this.town(this.here(s));
            String key = "tres:" + a[2];
            if (!t.upgrades().remove(key)) {
               t.upgrades().add(key);
            }

            s.sendMessage("§6[CivDev] §r" + key + ": " + (t.upgrades().contains(key) ? "есть" : "нет"));
            break;
         }
         case "sim": {
            this.sim(s, a);
            break;
         }
         case "civ": {
            this.devCiv(s, a);
            break;
         }
         case "prod": {
            this.prod(s, a);
            break;
         }
         case "claim": {
            need(a, 7, "claim <город> <x1> <z1> <x2> <z2>  (блоки)");
            Town t = this.ctx.towns.get(a[2].toLowerCase(Locale.ROOT));
            if (t == null) {
               throw new IllegalArgumentException("нет города");
            }

            int n = 0;

            for (int cx = Math.min(Integer.parseInt(a[3]), Integer.parseInt(a[5])) >> 4;
               cx <= Math.max(Integer.parseInt(a[3]), Integer.parseInt(a[5])) >> 4;
               cx++
            ) {
               for (int cz = Math.min(Integer.parseInt(a[4]), Integer.parseInt(a[6])) >> 4;
                  cz <= Math.max(Integer.parseInt(a[4]), Integer.parseInt(a[6])) >> 4;
                  cz++
               ) {
                  this.ctx.civ.claim(t, cx, cz);
                  n++;
               }
            }

            s.sendMessage("§6[CivDev] §rЗаприватено чанков: " + n);
            break;
         }
         default: {
            throw new IllegalArgumentException("status|fill|run|out|clear|gov|level|trade|sim|tick");
         }
      }
   }

   private void devCiv(CommandSender s, String[] a) {
      need(a, 3, "civ <город> [строй]");
      if (!(s instanceof Player p)) {
         throw new IllegalArgumentException("команда только для игрока");
      } else {
         Town t = this.ctx.towns.get(a[2].toLowerCase(Locale.ROOT));
         if (t == null) {
            throw new IllegalArgumentException("нет города " + a[2] + " (/cvdev town create)");
         }

         String key = "devciv-" + t.name().toLowerCase(Locale.ROOT);
         Civilization c = this.ctx.civ.civs.get(key);
         if (c == null) {
            c = new Civilization("DevCiv-" + t.name(), p.getUniqueId(), this.ctx.clock.now());
            this.ctx.civ.civs.put(c.key(), c);
         }

         c.setCapital(t.name());
         c.setProvince(false);

         for (String tech : List.of(
            "tech_masonry",
            "tech_advanced_masonry",
            "tech_metal_casting",
            "tech_alloys",
            "tech_automation",
            "tech_mining",
            "tech_machinery",
            "tech_monarchy",
            "tech_productivity",
            "tech_global_trade",
            "tech_republic",
            "tech_economics",
            "tech_scientific_method"
         )) {
            c.techs().add(tech);
         }

         t.setCiv(c.key());
         Resident r = this.ctx.civ.resident(p);
         r.setTown(t.name());
         t.addResident(p.getUniqueId());
         t.group("mayors").add(p.getUniqueId());
         t.add(Town.Resource.COINS, 500000.0);
         t.add(Town.Resource.HAMMERS, 50000.0);
         if (a.length > 3) {
            Government g = Government.find(a[3]);
            if (g == null) {
               throw new IllegalArgumentException("нет такого строя");
            }

            c.setGovernment(g.id());
         }

         this.ctx.effects.invalidate();
         s.sendMessage(
            "§6[CivDev] §rЦивилизация " + c.name() + " (" + this.ctx.gov.of(c).name() + "), мэр " + p.getName() + ", казна " + Msg.coins(t.treasury())
         );
      }
   }

   private void prod(CommandSender s, String[] a) {
      need(a, 3, "prod report|fill|out|set …");
      if (!(s instanceof Player p)) {
         throw new IllegalArgumentException("команда только для игрока");
      } else {
         Town t = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
         if (t == null) {
            throw new IllegalArgumentException("встаньте в культуру города");
         }

         switch (a[2].toLowerCase(Locale.ROOT)) {
            case "report": {
               for (StructureInstance si : this.ctx.structures.values()) {
                  String id = si.def().id();
                  if (si.town().equalsIgnoreCase(t.name()) && (id.equals("cottage") || id.equals("mine"))) {
                     ProductionService.Report r = this.ctx.production.report(si.uid());
                     s.sendMessage(
                        "§6[CivDev] §r"
                           + id
                           + " #"
                           + si.uid()
                           + ": уровень "
                           + si.level()
                           + ", очки "
                           + si.points()
                           + ", сыт="
                           + r.fed
                           + ", монет "
                           + (long)r.coins
                           + ", молоточков "
                           + (long)r.hammers
                           + ", инфра "
                           + r.infra
                           + ", счастье ×"
                           + r.rate
                           + " — "
                           + r.note
                     );
                  }
               }

               s.sendMessage(
                  "§6[CivDev] §rГород "
                     + t.name()
                     + ": коттеджи/ч "
                     + (long)this.ctx.production.cottageCoins(t)
                     + ", шахты/ч "
                     + (long)this.ctx.production.mineHammers(t)
                     + ", доход монет/ч "
                     + (long)t.lastHour(Town.Resource.COINS)
                     + ", суточный доход зданий "
                     + (long)t.dailyIncome()
                     + ", казна "
                     + (long)t.treasury()
                     + ", молоточки "
                     + (long)t.get(Town.Resource.HAMMERS)
               );
               break;
            }
            case "fill": {
               need(a, 6, "prod fill <granary|store> <МАТЕРИАЛ> <n>");
               Material m = Material.matchMaterial(a[4]);
               if (m == null) {
                  throw new IllegalArgumentException("нет материала " + a[4]);
               }

               int left = Integer.parseInt(a[5]);
               List<Inventory> invs = this.invsOf(t, a[3]);
               if (invs.isEmpty()) {
                  throw new IllegalArgumentException("нет сундуков " + a[3]);
               }

               for (Inventory inv : invs) {
                  while (left > 0) {
                     HashMap<Integer, ItemStack> rest = inv.addItem(new ItemStack[]{new ItemStack(m, Math.min(left, m.getMaxStackSize()))});
                     if (!rest.isEmpty()) {
                        break;
                     }

                     left -= Math.min(left, m.getMaxStackSize());
                  }

                  if (left <= 0) {
                     break;
                  }
               }

               s.sendMessage("§6[CivDev] §rПоложено, не поместилось: " + left);
               break;
            }
            case "out": {
               need(a, 4, "prod out <granary|store>");
               Map<String, Integer> sum = new TreeMap<>();

               for (Inventory inv : this.invsOf(t, a[3])) {
                  for (ItemStack st : inv.getStorageContents()) {
                     if (st != null) {
                        String key = this.ctx.items.defOf(st) != null ? this.ctx.items.defOf(st).id() : st.getType().name();
                        sum.merge(key, st.getAmount(), Integer::sum);
                     }
                  }
               }

               s.sendMessage("§6[CivDev] §r" + a[3] + ": " + sum);
               break;
            }
            case "clear": {
               need(a, 4, "prod clear <granary|store>");

               for (Inventory inv : this.invsOf(t, a[3])) {
                  inv.clear();
               }

               s.sendMessage("§6[CivDev] §rОчищено.");
               break;
            }
            case "set": {
               need(a, 5, "prod set <uid> <уровень> [очки]");
               StructureInstance si = this.ctx.structures.get(a[3]);
               if (si == null) {
                  throw new IllegalArgumentException("нет постройки " + a[3]);
               }

               si.setProgress(Integer.parseInt(a[4]), a.length > 5 ? Integer.parseInt(a[5]) : 0);
               s.sendMessage("§6[CivDev] §r#" + si.uid() + ": уровень " + si.level() + ", очки " + si.points());
               break;
            }
            case "gov": {
               need(a, 4, "prod gov <строй>");
               Government g = Government.find(a[3]);
               Civilization c = this.ctx.civ.civOf(t);
               if (g == null || c == null) {
                  throw new IllegalArgumentException("нет строя или цивилизации");
               }

               c.setPendingGovernment(null);
               c.setAnarchyEndsAt(0L);
               c.setGovernment(g.id());
               this.ctx.effects.invalidate();
               s.sendMessage("§6[CivDev] §rСтрой: " + g.name());
               break;
            }
            case "hour": {
               this.ctx.clock.forceFire("economy.hourly", 1);
               s.sendMessage("§6[CivDev] §rЧасовой тик экономики выполнен.");
               break;
            }
            case "trade": {
               need(a, 4, "prod trade <ресурс>");
               String key = "tres:" + a[3];
               if (!t.upgrades().remove(key)) {
                  t.upgrades().add(key);
               }

               s.sendMessage("§6[CivDev] §r" + key + ": " + (t.upgrades().contains(key) ? "есть" : "нет"));
               break;
            }
            default: {
               throw new IllegalArgumentException("report|fill|out|clear|set|hour|trade");
            }
         }
      }
   }

   private List<Inventory> invsOf(Town t, String what) {
      List<Inventory> out = new ArrayList<>();

      for (StructureInstance si : this.ctx.structures.values()) {
         if (si.town().equalsIgnoreCase(t.name())) {
            if (what.equalsIgnoreCase("granary") && si.def().id().equals("granary")) {
               out.addAll(this.ctx.mining.inventories(si, "1"));
            }

            if (what.equalsIgnoreCase("store") && si.def().id().equals("store")) {
               out.addAll(this.ctx.mining.warehouse(si));
            }
         }
      }

      return out;
   }

   private void status(CommandSender s) {
      StructureInstance si = this.here(s);
      Town t = this.town(si);
      boolean quarry = si.def().id().equals("quarry");
      MiningService.Status st = this.ctx.mining.statusOf(si.uid());
      Government g = this.ctx.gov.of(this.ctx.civ.civOf(t));
      s.sendMessage(
         "§6[CivDev] §r"
            + si.def().id()
            + " #"
            + si.uid()
            + " город "
            + t.name()
            + ", строй "
            + g.name()
            + ", уровень "
            + (quarry ? this.ctx.mining.quarryLevel(t) : this.ctx.mining.trommelLevel(t))
      );
      s.sendMessage(
         "  множитель шансов ×"
            + String.format(Locale.ROOT, "%.4f", this.ctx.mining.oreMult(t, quarry))
            + ", циклов/мин "
            + String.format(Locale.ROOT, "%.2f", this.ctx.mining.opsPerMinute(t, quarry))
            + ", износ ×"
            + g.pickWear()
            + ", промывочная: "
            + this.ctx.mining.hasWasher(t)
            + ", торг. ресурсов «Добыча»: "
            + this.ctx.mining.miningTrade(t)
      );

      for (String id : List.of("0", "1", "2")) {
         List<int[]> cs = this.ctx.mining.chests(si, id);
         if (!cs.isEmpty()) {
            s.sendMessage("  сундук id " + id + ": клеток " + cs.size() + ", инвентарей " + this.ctx.mining.inventories(si, id).size());
         }
      }

      s.sendMessage("  состояние: " + st.state + ", циклов " + st.cycles + ", выпало " + st.produced);
   }

   private void fill(CommandSender s, String[] a) {
      need(a, 3, "fill pick <МАТЕРИАЛ> [эффективность] [кол-во] | fill stone <МАТЕРИАЛ> <кол-во> | fill out");
      StructureInstance si = this.here(s);
      boolean quarry = si.def().id().equals("quarry");
      Material m = a.length > 3 ? Material.matchMaterial(a[3]) : null;
      switch (a[2].toLowerCase(Locale.ROOT)) {
         case "pick": {
            need(a, 4, "fill pick <МАТЕРИАЛ> [эффективность] [кол-во]");
            int eff = a.length > 4 ? Integer.parseInt(a[4]) : 0;
            int n = a.length > 5 ? Integer.parseInt(a[5]) : 1;
            List<Inventory> in = this.ctx.mining.inventories(si, "0");
            if (!quarry || in.isEmpty() || m == null) {
               throw new IllegalArgumentException("нужен Карьер и материал кирки");
            }

            for (int i = 0; i < n; i++) {
               ItemStack st = new ItemStack(m);
               if (eff > 0) {
                  st.addUnsafeEnchantment(Enchantment.EFFICIENCY, eff);
               }

               in.get(0).addItem(new ItemStack[]{st});
            }

            s.sendMessage("§6[CivDev] §rКирок положено: " + n);
            break;
         }
         case "out": {
            String id = quarry ? "1" : "2";

            for (Inventory inv : this.ctx.mining.inventories(si, id)) {
               for (int i = 0; i < inv.getStorageContents().length; i++) {
                  inv.setItem(i, new ItemStack(Material.BEDROCK, 64));
               }
            }

            s.sendMessage("§6[CivDev] §rСундук результата забит доверху.");
            break;
         }
         case "stone": {
            need(a, 5, "fill stone <МАТЕРИАЛ> <кол-во>");
            List<Inventory> in = this.ctx.mining.inventories(si, "1");
            if (quarry || in.isEmpty() || m == null) {
               throw new IllegalArgumentException("нужна Дробилка и материал камня");
            }

            int left = Integer.parseInt(a[4]);

            while (left > 0) {
               int take = Math.min(left, m.getMaxStackSize());
               in.get(0).addItem(new ItemStack[]{new ItemStack(m, take)});
               left -= take;
            }

            s.sendMessage("§6[CivDev] §rКамня положено: " + a[4]);
            break;
         }
         default: {
            throw new IllegalArgumentException("pick | stone");
         }
      }
   }

   private void out(CommandSender s) {
      StructureInstance si = this.here(s);
      boolean quarry = si.def().id().equals("quarry");
      s.sendMessage("§6[CivDev] §rВХОД: " + this.contents(si, quarry ? "0" : "1"));
      s.sendMessage("§6[CivDev] §rВЫХОД: " + this.contents(si, quarry ? "1" : "2"));
   }

   private Map<String, Integer> contents(StructureInstance si, String id) {
      Map<String, Integer> sum = new TreeMap<>();

      for (Inventory inv : this.ctx.mining.inventories(si, id)) {
         for (ItemStack st : inv.getStorageContents()) {
            if (st != null) {
               String key = this.ctx.items.defOf(st) != null ? this.ctx.items.defOf(st).id() : st.getType().name();
               if (st.getItemMeta() instanceof Damageable d && st.getType().getMaxDurability() > 0) {
                  key = key + "[урон " + d.getDamage() + "]";
               }

               sum.merge(key, st.getAmount(), Integer::sum);
            }
         }
      }

      return sum;
   }

   private void sim(CommandSender s, String[] a) {
      need(a, 4, "sim quarry|trommel <циклов> [камень]");
      StructureInstance si = this.here(s);
      Town t = this.town(si);
      boolean quarry = a[2].equalsIgnoreCase("quarry");
      int n = Integer.parseInt(a[3]);
      double mult = this.ctx.mining.oreMult(t, quarry);
      Map<MiningTables.Drop, Integer> cnt = new EnumMap<>(MiningTables.Drop.class);
      MiningTables.Stone stone = a.length > 4 ? MiningTables.Stone.valueOf(a[4].toUpperCase(Locale.ROOT)) : MiningTables.Stone.STONE;

      for (int i = 0; i < n; i++) {
         for (MiningTables.Drop d : quarry
            ? MiningTables.quarryRoll(this.ctx.mining.random(), mult, this.ctx.mining.hasTrade(t, "guarana"))
            : MiningTables.trommelRoll(this.ctx.mining.random(), stone, mult)) {
            cnt.merge(d, 1, Integer::sum);
         }
      }

      Map<MiningTables.Drop, Double> exp = quarry
         ? MiningTables.quarryChances(mult, this.ctx.mining.hasTrade(t, "guarana"))
         : MiningTables.trommelChances(stone, mult);
      s.sendMessage("§6[CivDev] §r" + (quarry ? "Карьер" : "Дробилка (" + stone + ")") + ", ×" + String.format(Locale.ROOT, "%.4f", mult) + ", циклов " + n);

      for (MiningTables.Drop d : MiningTables.Drop.values()) {
         if (cnt.containsKey(d) || exp.containsKey(d)) {
            s.sendMessage(
               String.format(
                  Locale.ROOT,
                  "  %-12s выпало %7d (%.4f%%), ожидалось %.4f%%",
                  d,
                  cnt.getOrDefault(d, 0),
                  100.0 * cnt.getOrDefault(d, 0).intValue() / n,
                  100.0 * exp.getOrDefault(d, 0.0)
               )
            );
         }
      }
   }
}
