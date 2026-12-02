package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Production;
import dev.civnext.core.economy.Town;
import dev.civnext.core.mining.MiningTables;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class ProductionService {
   private static final Map<Material, String> FOOD = new LinkedHashMap<>();
   private static final List<String> DEMAND = List.of("olives", "grapes", "spices");
   private static final double GRANARY_UP_COST = 500000.0;
   private static final double GRANARY_UP_HAMMERS = 50000.0;
   private static final String GRANARY_UP_TECH = "tech_assembly_line";
   private final CivContext ctx;
   private final Random rnd = new Random();
   private final Map<String, ProductionService.Report> reports = new HashMap<>();
   private final Map<String, double[]> townOut = new HashMap<>();

   public ProductionService(CivContext ctx) {
      this.ctx = ctx;
   }

   public ProductionService.Report report(String uid) {
      return this.reports.computeIfAbsent(uid, k -> new ProductionService.Report());
   }

   public double cottageCoins(Town t) {
      double[] v = this.townOut.get(t.name().toLowerCase(Locale.ROOT));
      Civilization c = this.ctx.civ.civOf(t);
      return v == null
         ? 0.0
         : v[0]
            * (1.0 + this.ctx.talents.value(c, 4, 1, 0.125) + 0.6 * this.ctx.religion.buff(c, "protestantism"))
            * this.ctx.events.factor("cottage")
            * (this.has(t, "hotel") ? 1.25 : 1.0);
   }

   public double mineHammers(Town t) {
      double[] v = this.townOut.get(t.name().toLowerCase(Locale.ROOT));
      return v == null ? 0.0 : v[1] * (this.ctx.trade.buff(t, "improved_tools") > 0 ? 1.25 : 1.0);
   }

   public boolean granaryUpgraded(Town t) {
      return t.upgrades().contains("granary:2");
   }

   private boolean has(Town t, String id) {
      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(id) && s.town().equalsIgnoreCase(t.name())) {
            return true;
         }
      }

      return false;
   }

   private boolean trade(Town t, String res) {
      return t.upgrades().contains("tres:" + res) || this.ctx.trade.townRes(t).stream().anyMatch(r -> r.id().equals(res));
   }

   private List<StructureInstance> of(Town t, String id) {
      List<StructureInstance> out = new ArrayList<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(id) && s.town().equalsIgnoreCase(t.name())) {
            out.add(s);
         }
      }

      return out;
   }

   private Shape shapeOf(StructureInstance s) {
      Shape sh = this.ctx.civ.shape("structure:" + s.uid());
      if (sh != null) {
         return sh;
      }

      try {
         Template t = this.ctx.construction.template(s.def(), s.templateFile());
         sh = Shape.of("structure:" + s.uid(), s.world(), s.cornerX(), s.cornerY(), s.cornerZ(), t);
         this.ctx.civ.addShape(sh);
         return sh;
      } catch (IOException e) {
         return null;
      }
   }

   private Map<String, Shape> shapes() {
      Map<String, Shape> m = new HashMap<>();

      for (Shape s : this.ctx.civ.shapes()) {
         if (s.owner().startsWith("structure:")) {
            m.put(s.owner().substring(10), s);
         }
      }

      return m;
   }

   private static double[] center(StructureInstance s, Shape sh) {
      return sh == null ? new double[]{s.cornerX() + 8, s.cornerZ() + 8} : new double[]{sh.minX() + sh.sx() / 2.0, sh.minZ() + sh.sz() / 2.0};
   }

   public int infra(Town t, StructureInstance s, Set<String> types) {
      double[] c = center(s, this.shapeOf(s));
      List<Production.Site> sites = new ArrayList<>();

      for (StructureInstance o : this.ctx.structures.values()) {
         if (o.town().equalsIgnoreCase(t.name()) && o != s && o.hp() > 0.0) {
            double[] oc = center(o, this.shapeOf(o));
            sites.add(new Production.Site(o.def().id(), oc[0], oc[1]));
         }
      }

      return Production.infraCount(types, c[0], c[1], sites);
   }

   List<Inventory> warehouseInventories(StructureInstance s) {
      World w = Bukkit.getWorld(s.world());
      List<Inventory> out = new ArrayList<>();
      Shape sh = this.shapeOf(s);
      if (w != null && sh != null) {
         Set<String> seen = new HashSet<>();

         for (int cx = sh.minChunkX(); cx <= sh.maxChunkX(); cx++) {
            for (int cz = sh.minChunkZ(); cz <= sh.maxChunkZ(); cz++) {
               for (BlockState st : w.getChunkAt(cx, cz).getTileEntities()) {
                  if (st instanceof Chest ch && sh.inBox(s.world(), st.getX(), st.getY(), st.getZ())) {
                     Inventory inv = ch.getInventory();
                     Location l = inv.getLocation();
                     String key = l == null
                        ? st.getX() + "," + st.getY() + "," + st.getZ()
                        : l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ() + "," + inv.getSize();
                     if (seen.add(key)) {
                        out.add(inv);
                     }
                  }
               }
            }
         }

         return out;
      } else {
         return out;
      }
   }

   private static int count(List<Inventory> invs, Material m) {
      int n = 0;

      for (Inventory inv : invs) {
         for (ItemStack st : inv.getStorageContents()) {
            if (st != null && st.getType() == m && !st.hasItemMeta()) {
               n += st.getAmount();
            }
         }
      }

      return n;
   }

   private static void take(List<Inventory> invs, Material m, int amount) {
      int left = amount;

      for (Inventory inv : invs) {
         ItemStack[] c = inv.getStorageContents();

         for (int i = 0; i < c.length && left > 0; i++) {
            if (c[i] != null && c[i].getType() == m && !c[i].hasItemMeta()) {
               int t = Math.min(left, c[i].getAmount());
               c[i].setAmount(c[i].getAmount() - t);
               left -= t;
               inv.setItem(i, c[i].getAmount() <= 0 ? null : c[i]);
            }
         }

         if (left <= 0) {
            return;
         }
      }
   }

   private static void give(List<Inventory> invs, ItemStack st) {
      ItemStack rest = st;

      for (Inventory inv : invs) {
         HashMap<Integer, ItemStack> left = inv.addItem(new ItemStack[]{rest});
         if (left.isEmpty()) {
            return;
         }

         rest = left.values().iterator().next();
      }
   }

   public void hourly() {
      this.run(false);
   }

   /**
    * Пересчёт выработки без расхода еды/редстоуна и без роста уровней — чтобы доход коттеджей и молотки шахт
    * были видны сразу (после перезапуска, постройки Склада и т.п.), а не только после часового тика.
    */
   public void preview() {
      this.run(true);
      this.ctx.effects.invalidate();
   }

   private void run(boolean dry) {
      this.townOut.clear();

      for (Town t : this.ctx.towns.values()) {
         Civilization civ = this.ctx.civ.civOf(t);
         if (civ != null) {
            Government gv = this.ctx.gov.of(civ);
            double coins = 0.0;
            double hammers = 0.0;
            List<StructureInstance> cottages = this.of(t, "cottage");
            List<StructureInstance> mines = this.of(t, "mine");
            if (SpyService.poisoned(t, "granary")) {
               for (StructureInstance s : cottages) {
                  this.report(s.uid()).note = "остановлено: амбары отравлены шпионом";
               }

               cottages = List.of();
            }

            if (gv.anarchy()) {
               for (StructureInstance s : cottages) {
                  this.report(s.uid()).note = "остановлено: анархия";
               }

               for (StructureInstance s : mines) {
                  this.report(s.uid()).note = "остановлено: анархия";
               }
            } else {
               if (!cottages.isEmpty()) {
                  coins = this.cottages(t, gv, cottages, dry);
               }

               if (!mines.isEmpty()) {
                  hammers = this.mines(t, gv, mines, dry);
               }

               if (coins > 0.0 || hammers > 0.0) {
                  this.townOut.put(t.name().toLowerCase(Locale.ROOT), new double[]{coins, hammers});
               }
            }
         }
      }
   }

   private double cottages(Town t, Government gv, List<StructureInstance> cottages, boolean dry) {
      List<Inventory> granaries = new ArrayList<>();

      for (StructureInstance g : this.of(t, "granary")) {
         granaries.addAll(this.ctx.mining.inventories(g, "1"));
      }

      boolean market = this.has(t, "market");
      boolean demand = DEMAND.stream().anyMatch(rx -> this.trade(t, rx)) || this.ctx.trade.buff(t, "demand") > 0;
      boolean preservative = this.trade(t, "preservative")
         || this.ctx.trade.buff(t, "preservative") > 0
         || this.ctx.wonders.cottagePreservative(this.ctx.civ.civOf(t));
      double rate = this.ctx.effects.snapshot(t).state().rate();
      double total = 0.0;
      Civilization wc = this.ctx.civ.civOf(t);
      double wonderMult = this.ctx.wonders.cottageMult(wc);
      double foodFactor = this.ctx.wonders.cottageFoodFactor(wc);

      for (StructureInstance s : cottages) {
         ProductionService.Report r = this.report(s.uid());
         int[] need = Production.cottageFood(s.level(), preservative);
         if (foodFactor < 1.0) {
            for (int i = 0; i < need.length; i++) {
               need[i] = need[i] <= 0 ? need[i] : Math.max(1, (int)Math.ceil(need[i] * foodFactor));
            }
         }
         Material[] mats = FOOD.keySet().toArray(new Material[0]);
         boolean fed = !granaries.isEmpty();
         String missing = granaries.isEmpty() ? "нет Амбара" : "";

         for (int i = 0; i < need.length && fed; i++) {
            if (need[i] > 0 && count(granaries, mats[i]) < need[i]) {
               fed = false;
               missing = "не хватает: " + FOOD.get(mats[i]) + " (" + need[i] + " в час)";
            }
         }

         r.fed = fed;
         r.coins = 0.0;
         r.rate = rate;
         if (!fed) {
            r.note = missing;
         } else {
            for (int i = 0; i < need.length && !dry; i++) {
               if (need[i] > 0) {
                  take(granaries, mats[i], need[i]);
               }
            }

            r.infra = this.infra(t, s, Production.COTTAGE_INFRA);
            r.coins = Math.floor(
               Production.cottageIncome(s.level(), rate, gv.cottage(), Production.infraBonus(r.infra), market ? 0.05 : 0.0, demand ? 0.1 : 0.0) * wonderMult
            );
            total += r.coins;
            double[] res = Production.cottageResources(s.level());
            MiningTables.Drop[] drops = new MiningTables.Drop[]{
               MiningTables.Drop.IRON,
               MiningTables.Drop.GOLD,
               MiningTables.Drop.DIAMOND,
               MiningTables.Drop.EMERALD,
               MiningTables.Drop.TUNGSTEN,
               MiningTables.Drop.CHROMIUM
            };

            for (int i = 0; i < res.length && !dry; i++) {
               int n = (int)Math.floor(res[i]) + (this.rnd.nextDouble() < res[i] - Math.floor(res[i]) ? 1 : 0);

               for (int k = 0; k < n; k++) {
                  give(granaries, this.ctx.mining.stack(drops[i]));
               }
            }

            r.note = "работает: +" + Msg.num(r.coins) + " монет/ч";
         }

         if (dry) {
            continue;
         }

         Production.Progress p = Production.advance(s.level(), s.points(), fed, 6);
         if (p.level() != s.level()) {
            this.ctx
               .townSvc
               .tell(
                  t, (p.level() > s.level() ? "§aКоттедж #" + s.uid() + " вырос до уровня " : "§cКоттедж #" + s.uid() + " упал до уровня ") + p.level() + "."
               );
         }

         s.setProgress(p.level(), p.points());
      }

      if (!dry && this.granaryUpgraded(t)) {
         this.compress(granaries);
      }

      return total;
   }

   private void compress(List<Inventory> invs) {
      Material[][] pairs = new Material[][]{
         {Material.IRON_INGOT, Material.IRON_BLOCK},
         {Material.GOLD_INGOT, Material.GOLD_BLOCK},
         {Material.DIAMOND, Material.DIAMOND_BLOCK},
         {Material.EMERALD, Material.EMERALD_BLOCK}
      };

      for (Material[] p : pairs) {
         int n = count(invs, p[0]) / 9;
         if (n > 0) {
            take(invs, p[0], n * 9);
            give(invs, new ItemStack(p[1], n));
         }
      }
   }

   private double mines(Town t, Government gv, List<StructureInstance> mines, boolean dry) {
      List<Inventory> store = new ArrayList<>();

      for (StructureInstance w : this.of(t, "store")) {
         store.addAll(this.warehouseInventories(w));
      }

      double total = 0.0;
      double rate = this.ctx.effects.snapshot(t).state().rate();

      for (StructureInstance s : mines) {
         ProductionService.Report r = this.report(s.uid());
         int need = Production.mineRedstone(s.level());
         boolean fed = !store.isEmpty() && count(store, Material.REDSTONE) >= need;
         r.fed = fed;
         r.hammers = 0.0;
         r.rate = rate;
         if (fed) {
            if (!dry) {
               take(store, Material.REDSTONE, need);
            }

            r.infra = this.infra(t, s, Production.MINE_INFRA);
            r.hammers = Math.floor(Production.mineHammersOut(s.level(), Production.infraBonus(r.infra), gv.hammers()) * rate * this.ctx.wonders.mineMult(this.ctx.civ.civOf(t)));
            total += r.hammers;
            r.note = "работает: +" + Msg.num(r.hammers) + " молоточков/ч";
         } else {
            r.note = store.isEmpty() ? "нет Склада" : "не хватает редстоуна (" + need + " в час)";
         }

         if (dry) {
            continue;
         }

         Production.Progress p = Production.advance(s.level(), s.points(), fed, 5);
         if (p.level() != s.level()) {
            this.ctx
               .townSvc
               .tell(t, (p.level() > s.level() ? "§aШахта #" + s.uid() + " выросла до уровня " : "§cШахта #" + s.uid() + " упала до уровня ") + p.level() + ".");
         }

         s.setProgress(p.level(), p.points());
      }

      return total;
   }

   public void buyGranaryUpgrade(Player p, Town t) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      if (this.granaryUpgraded(t)) {
         throw Msg.fail("Улучшенный амбар уже куплен.");
      }

      Civilization civ = this.ctx.civ.civOf(t);
      if (civ != null && civ.hasTech("tech_assembly_line")) {
         if (t.get(Town.Resource.HAMMERS) < 50000.0) {
            throw Msg.fail("Нужно " + Msg.num(50000.0) + " накопленных молоточков.");
         }

         if (!t.withdraw(500000.0)) {
            throw Msg.fail("В казне нет " + Msg.coins(500000.0) + ".");
         }

         t.add(Town.Resource.HAMMERS, -50000.0);
         t.upgrades().add("granary:2");
         this.ctx.townSvc.tell(t, "§dУлучшенный амбар: ценные ресурсы теперь складываются в блоки.");
      } else {
         throw Msg.fail("Нужно исследование «" + this.ctx.research.name("tech_assembly_line") + "».");
      }
   }

   public void open(Player p, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      if (t != null) {
         String id = s.def().id();
         ProductionService.Report r = this.report(s.uid());
         Screen sc = new Screen("§6" + s.def().nameRu() + " · " + t.name()).columns(1).width(360);
         switch (id) {
            case "cottage": {
               int lv = s.level();
               int[] need = Production.cottageFood(lv, this.trade(t, "preservative") || this.ctx.trade.buff(t, "preservative") > 0);
               sc.card(
                  Material.WHEAT,
                  "§6Коттедж, уровень " + lv + " из 6",
                  "§7Состояние: §f" + r.note,
                  "§7Очки уровня: §f" + s.points() + " / " + (lv >= 6 ? "—" : Production.hoursToNext(lv)),
                  "§7Еда в час: §f" + need[0] + " хлеба, " + need[1] + " моркови, " + need[2] + " картофеля" + (need[3] > 0 ? ", " + need[3] + " свинины" : ""),
                  "§7Монеты в час (база): §6" + Production.cottageCoins(lv) + "§7 × счастье × строй",
                  "§7Инфраструктура рядом: §f"
                     + this.infra(t, s, Production.COTTAGE_INFRA)
                     + " из 12 (+"
                     + Msg.num(Production.infraBonus(this.infra(t, s, Production.COTTAGE_INFRA)) * 100.0)
                     + "%)"
               );
               sc.text("§8Еду кладите в двойной сундук Амбара. Ценные ресурсы за уровень появляются там же.");
               break;
            }
            case "mine": {
               int lv = s.level();
               sc.card(
                  Material.REDSTONE,
                  "§6Шахта, уровень " + lv + " из 5",
                  "§7Состояние: §f" + r.note,
                  "§7Очки уровня: §f" + s.points() + " / " + (lv >= 5 ? "—" : Production.hoursToNext(lv)),
                  "§7Редстоун в час: §f" + Production.mineRedstone(lv) + "§7 → молоточков: §c" + Production.mineHammers(lv),
                  "§7Инфраструктура рядом: §f" + this.infra(t, s, Production.MINE_INFRA) + " из 7"
               );
               sc.text("§8Редстоун кладите в сундуки Склада.");
               break;
            }
            case "granary":
               sc.card(
                  Material.HAY_BLOCK,
                  "§6Амбар",
                  "§7Двойной сундук: еда для коттеджей и их ценные ресурсы.",
                  "§7Коттеджей в городе: §f" + this.of(t, "cottage").size(),
                  this.granaryUpgraded(t)
                     ? "§aУлучшенный амбар: ресурсы складываются в блоки"
                     : "§7Улучшенный амбар: §6" + Msg.coins(500000.0) + "§7 + §c" + Msg.num(50000.0) + " молоточков"
               );
               if (!this.granaryUpgraded(t)) {
                  sc.button(Material.ANVIL, "§d⬆ Улучшенный амбар", "§7Нужна «" + this.ctx.research.name("tech_assembly_line") + "»", x -> {
                     this.buyGranaryUpgrade(x, t);
                     Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.open(x, s));
                  });
               }
               break;
            default:
               sc.card(
                  Material.CHEST, "§6Склад", "§7Восемь двойных сундуков: кладите редстоун для шахт города.", "§7Шахт в городе: §f" + this.of(t, "mine").size()
               );
         }

         sc.show(p);
      }
   }

   static {
      FOOD.put(Material.BREAD, "хлеб");
      FOOD.put(Material.CARROT, "морковь");
      FOOD.put(Material.POTATO, "картофель");
      FOOD.put(Material.PORKCHOP, "сырая свинина");
   }

   public static final class Report {
      public boolean fed;
      public double coins;
      public double hammers;
      public String note = "ещё не работал";
      public int infra;
      public double rate;
   }
}
