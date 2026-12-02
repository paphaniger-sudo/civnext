package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

public final class WorkshopService {
   private final CivContext ctx;
   private final Map<String, Boolean> fed = new HashMap<>();
   private final Map<String, int[]> bees = new HashMap<>();
   private final Map<String, Double> shipCulture = new HashMap<>();
   /** Монеты, которые Торговый корабль принёс городу в последний часовой тик (идут в казну мимо часового дохода зданий). */
   private final Map<String, Double> shipCoins = new HashMap<>();
   private static final int[] TEMPLE_HOURS = new int[]{24, 48, 96, 120, 144};
   private static final int[] SHIP_STACKS = new int[]{2, 2, 4, 4, 6, 6, 8, 8, 10, 10};
   private static final int[] SHIP_NEXT = new int[]{1024, 2048, 4096, 8192, 12288, 24576, 32768, 65536, 81920, 163840};
   private static final double[] FISH_PRICE = new double[]{0.2, 5.0, 10.0, 175.0, 1750.0};
   public static final Map<String, Double> HONEY = Map.of(
      "Зимний мёд",
      60.0,
      "Горный мёд",
      130.0,
      "Лесной мёд",
      170.0,
      "Полевой мёд",
      200.0,
      "Таёжный мёд",
      70.0,
      "Болотистый мёд",
      90.0,
      "Тропический мёд",
      235.0,
      "Грибной мёд",
      270.0,
      "Пустынный мёд",
      90.0,
      "Акациевый мёд",
      110.0
   );

   public WorkshopService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::grinderTick, 400L, 400L);
   }

   private Map<String, List<Inventory>> chests(StructureInstance s) {
      Map<String, List<Inventory>> out = new HashMap<>();
      World w = Bukkit.getWorld(s.world());
      if (w == null) {
         return out;
      }

      try {
         Template t = this.ctx.construction.template(s.def(), s.templateFile());

         for (TemplateBlock b : t.markers()) {
            if (ConstructionService.isChest(b.marker())) {
               int x = s.cornerX() + b.x();
               int y = s.cornerY() + b.y();
               int z = s.cornerZ() + b.z();
               if (w.isChunkLoaded(x >> 4, z >> 4)) {
                  Block bl = w.getBlockAt(x, y, z);
                  if (bl.getState() instanceof Container c) {
                     String key = b.marker() + ":" + ConstructionService.idOf(b);
                     List<Inventory> l = out.computeIfAbsent(key, k -> new ArrayList<>());
                     if (l.stream().noneMatch(i -> i.equals(c.getInventory()))) {
                        l.add(c.getInventory());
                     }
                  }
               }
            }
         }
      } catch (IOException var14) {
      }

      return out;
   }

   private List<Inventory> all(Map<String, List<Inventory>> m, String prefix) {
      List<Inventory> l = new ArrayList<>();

      for (Entry<String, List<Inventory>> e : m.entrySet()) {
         if (e.getKey().startsWith(prefix)) {
            l.addAll(e.getValue());
         }
      }

      return l;
   }

   private List<StructureInstance> built(String id) {
      List<StructureInstance> l = new ArrayList<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         // у японцев Ферму заменяет Рисовое поле
         if ((s.def().id().equals(id) || id.equals("farm") && s.def().id().equals("rice_field")) && s.hp() > 0.0) {
            l.add(s);
         }
      }

      return l;
   }

   private static int count(List<Inventory> invs, Predicate<ItemStack> f) {
      int n = 0;

      for (Inventory i : invs) {
         for (ItemStack st : i.getStorageContents()) {
            if (st != null && f.test(st)) {
               n += st.getAmount();
            }
         }
      }

      return n;
   }

   private static void take(List<Inventory> invs, Predicate<ItemStack> f, int n) {
      for (Inventory i : invs) {
         ItemStack[] c = i.getStorageContents();

         for (int k = 0; k < c.length && n > 0; k++) {
            if (c[k] != null && f.test(c[k])) {
               int t = Math.min(n, c[k].getAmount());
               c[k].setAmount(c[k].getAmount() - t);
               n -= t;
            }
         }

         i.setStorageContents(c);
      }
   }

   private static boolean put(List<Inventory> invs, ItemStack st) {
      for (Inventory i : invs) {
         HashMap<Integer, ItemStack> left = i.addItem(new ItemStack[]{st});
         if (left.isEmpty()) {
            return true;
         }

         st = left.values().iterator().next();
      }

      return false;
   }

   public void hourly() {
      for (String id : List.of("temple", "altar")) {
         for (StructureInstance s : this.built(id)) {
            List<Inventory> ch = this.all(this.chests(s), "chest");
            int lv = Math.max(1, s.level());
            int need = 2 * lv;
            Predicate<ItemStack> food = id.equals("temple")
               ? st -> st.getType() == Material.MUTTON && !st.hasItemMeta()
               : st -> !st.hasItemMeta()
                  && (
                     st.getType() == Material.BEEF
                        || st.getType() == Material.PORKCHOP
                        || st.getType() == Material.CHICKEN
                        || st.getType() == Material.MUTTON
                        || st.getType() == Material.RABBIT
                  );
            if (count(ch, food) >= need) {
               take(ch, food, need);
               int pts = s.points() + 1;
               if (lv < 5 && pts >= TEMPLE_HOURS[lv - 1]) {
                  lv++;
                  pts = 0;
                  Town t = this.ctx.civ.town(s.town());
                  if (t != null) {
                     this.ctx.townSvc.tell(t, "§a" + s.def().nameRu() + " достиг " + lv + " уровня!");
                  }
               }

               s.setProgress(lv, pts);
               this.fed.put(s.uid(), true);
            } else {
               int pts = s.points() - 1;
               if (pts < 0 && lv > 1) {
                  lv--;
                  pts = TEMPLE_HOURS[lv - 1] / 2;
               }

               s.setProgress(lv, Math.max(0, pts));
               this.fed.put(s.uid(), false);
            }
         }
      }

      this.tradeShips();
      this.beekeeping();
      this.ctx.effects.invalidate();
   }

   public double culture(Town t) {
      double v = 0.0;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name()) && !(s.hp() <= 0.0) && this.fed.getOrDefault(s.uid(), false)) {
            if (s.def().id().equals("temple")) {
               v += 40 * Math.max(1, s.level());
            }

            if (s.def().id().equals("altar")) {
               v += 70 * Math.max(1, s.level());
            }
         }
      }

      return v + this.shipCulture.getOrDefault(t.name().toLowerCase(Locale.ROOT), 0.0);
   }

   /** Монеты Торгового корабля города за последний часовой тик (0 — не продавал). */
   public double shipCoins(Town t) {
      return this.shipCoins.getOrDefault(t.name().toLowerCase(Locale.ROOT), 0.0);
   }

   public int pools(Town t) {
      int n = 1;

      for (String u : t.upgrades()) {
         if (u.startsWith("fishpools:")) {
            n = Math.max(n, Integer.parseInt(u.substring(10)));
         }
      }

      return Math.min(4, n);
   }

   // ------------------------------------------------------------------ Лесопилка (вики VimeWorld «Лесопилка»)

   /** Коэффициент биома для Лесопилки: Зимний лес 1, Лес 1, Поле 0,2, Тайга 1,5, Болота 0,7, Джунгли 1,5, Грибной 0,3, Саванна 0,9. */
   static double sawmillBiome(String key) {
      return switch (key == null ? "" : key) {
         case "snowy_taiga", "grove" -> 1.0;
         case "forest", "birch_forest", "old_growth_birch_forest", "dark_forest", "flower_forest", "pale_garden", "cherry_grove" -> 1.0;
         case "plains", "sunflower_plains", "meadow" -> 0.2;
         case "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga" -> 1.5;
         case "swamp", "mangrove_swamp" -> 0.7;
         case "jungle", "bamboo_jungle", "sparse_jungle" -> 1.5;
         case "mushroom_fields" -> 0.3;
         case "savanna", "savanna_plateau", "windswept_savanna" -> 0.9;
         default -> 0.0;
      };
   }

   /** Порода брёвен по биому чанка Лесопилки. */
   static Material sawmillLog(String key) {
      String k = key == null ? "" : key;
      if (k.contains("taiga") || k.equals("grove") || k.contains("snowy")) {
         return Material.SPRUCE_LOG;
      } else if (k.contains("jungle")) {
         return Material.JUNGLE_LOG;
      } else if (k.contains("savanna")) {
         return Material.ACACIA_LOG;
      } else if (k.equals("dark_forest") || k.equals("pale_garden")) {
         return Material.DARK_OAK_LOG;
      } else if (k.contains("birch")) {
         return Material.BIRCH_LOG;
      } else if (k.equals("cherry_grove")) {
         return Material.CHERRY_LOG;
      } else {
         return k.equals("mangrove_swamp") ? Material.MANGROVE_LOG : Material.OAK_LOG;
      }
   }

   /** Ранг топора: 1 — деревянный/золотой, 2 — каменный, 3 — железный, 4 — алмазный/незеритовый; 0 — не топор. */
   static int axeRank(Material m) {
      return switch (m) {
         case WOODEN_AXE, GOLDEN_AXE -> 1;
         case STONE_AXE -> 2;
         case IRON_AXE -> 3;
         case DIAMOND_AXE, NETHERITE_AXE -> 4;
         default -> 0;
      };
   }

   private static final String[] SAWMILL_TECH = {"", "Загонная охота", "Налоги", "Эффективность", "Инженерия"};
   private static final double[] SAWMILL_COST = {0.0, 0.0, 20000.0, 30000.0, 40000.0};
   private static final double[] SAWMILL_HAM = {0.0, 0.0, 2000.0, 3000.0, 4000.0};
   private static final String[] SAWMILL_AXE = {"", "золотой", "каменный", "железный", "алмазный"};
   private final Map<String, Double> sawCarry = new HashMap<>();
   private final Map<String, String> sawState = new HashMap<>();
   private final Map<String, Double> sawCoef = new HashMap<>();

   public int sawmillLevel(Town t) {
      int n = 1;
      for (String u : t.upgrades()) {
         if (u.startsWith("sawmill:")) {
            n = Math.max(n, Integer.parseInt(u.substring(8)));
         }
      }

      return Math.min(4, n);
   }

   /** Общий коэффициент биомов вокруг Лесопилки: (k1+…+kn)/n + n/500, n — чанки в радиусе (3–6 по уровню). */
   public double sawmillCoefficient(StructureInstance s, Town t) {
      World w = Bukkit.getWorld(s.world());
      if (w == null) {
         return 0.0;
      }

      int r = 2 + this.sawmillLevel(t);
      int cx = s.cornerX() >> 4;
      int cz = s.cornerZ() >> 4;
      double sum = 0.0;
      int n = 0;
      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            String b = this.ctx.biomeCache.biomeAt(w, cx + dx, cz + dz);
            if (b != null) {
               sum += sawmillBiome(b.toLowerCase(Locale.ROOT));
               n++;
            }
         }
      }

      return n == 0 ? 0.0 : sum / n + n / 500.0;
   }

   /** Лут за тик по коэффициенту: {дерево, т1, т2}. */
   static int[] sawmillLoot(double k) {
      if (k < 0.25) {
         return new int[]{1, 0, 0};
      } else if (k < 0.5) {
         return new int[]{2, 0, 0};
      } else if (k < 0.75) {
         return new int[]{2, 1, 0};
      } else if (k < 1.0) {
         return new int[]{3, 1, 0};
      } else {
         return k < 1.25 ? new int[]{3, 2, 1} : new int[]{4, 2, 1};
      }
   }

   private void sawmills() {
      for (StructureInstance s : this.built("sawmill")) {
         Town t = this.ctx.civ.town(s.town());
         World w = Bukkit.getWorld(s.world());
         // без города и в незагруженных чанках лесопилка стоит (и не тратит время на разбор модели)
         if (t == null || w == null || !w.isChunkLoaded(s.cornerX() >> 4, s.cornerZ() >> 4)) {
            continue;
         }

         Map<String, List<Inventory>> m = this.chests(s);
         List<Inventory> axes = m.getOrDefault("chest:1", List.of());
         List<Inventory> out = m.getOrDefault("chest:2", List.of());
         if (axes.isEmpty() || out.isEmpty()) {
            this.sawState.put(s.uid(), "нет сундуков (модель без меток /chest)");
            continue;
         }

         double k = this.sawmillCoefficient(s, t);
         this.sawCoef.put(s.uid(), k);
         int[] loot = sawmillLoot(k);
         String here = this.ctx.biomeCache.biomeAt(w, s.cornerX() >> 4, s.cornerZ() >> 4);
         Material log = sawmillLog(here == null ? "" : here.toLowerCase(Locale.ROOT));
         int level = this.sawmillLevel(t);
         // тик раз в 8 с: 7,5 тика в игровую минуту
         double carry = this.sawCarry.getOrDefault(s.uid(), 0.0) + 7.5;
         int ops = (int)Math.floor(carry);
         this.sawCarry.put(s.uid(), carry - ops);
         String state = "работает";
         for (int i = 0; i < ops; i++) {
            Inventory axeInv = null;
            int slot = -1;
            for (Inventory inv : axes) {
               ItemStack[] c = inv.getStorageContents();
               for (int j = 0; j < c.length && axeInv == null; j++) {
                  int rank = c[j] == null ? 0 : axeRank(c[j].getType());
                  if (rank > 0 && rank <= level) {
                     axeInv = inv;
                     slot = j;
                  }
               }
            }

            if (axeInv == null) {
               state = "нет подходящего топора (до уровня «" + SAWMILL_AXE[level] + "»)";
               break;
            }

            ThreadLocalRandom r = ThreadLocalRandom.current();
            List<ItemStack> got = new ArrayList<>();
            if (loot[0] > 0 && r.nextDouble() < 0.2) {
               got.add(new ItemStack(log, loot[0]));
            }

            if (loot[1] > 0 && r.nextDouble() < 0.05 && this.ctx.items.catalog().get("mat_crafted_sticks") != null) {
               got.add(this.ctx.items.create("mat_crafted_sticks", loot[1]));
            }

            if (loot[2] > 0 && r.nextDouble() < 0.01 && this.ctx.items.catalog().get("mat_aged_wood_stave") != null) {
               got.add(this.ctx.items.create("mat_aged_wood_stave", loot[2]));
            }

            boolean full = false;
            for (ItemStack g : got) {
               if (!put(out, g)) {
                  full = true;
               }
            }

            if (full) {
               state = "сундук выхода заполнен";
               break;
            }

            // каждый тик тратит 1 прочность топора
            ItemStack axe = axeInv.getItem(slot);
            if (axe != null && axe.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable d) {
               d.setDamage(d.getDamage() + 1);
               if (d.getDamage() >= axe.getType().getMaxDurability()) {
                  axeInv.setItem(slot, null);
               } else {
                  axe.setItemMeta(d);
                  axeInv.setItem(slot, axe);
               }
            }
         }

         this.sawState.put(s.uid(), state);
      }
   }

   public TownUpgrades.Next nextSawmill(Town t) {
      int n = this.sawmillLevel(t) + 1;
      return n > 4 ? null : new TownUpgrades.Next(n, 4, "радиус биомов " + (2 + n) + " чанков, топор до «" + SAWMILL_AXE[n] + "»", SAWMILL_COST[n], SAWMILL_HAM[n], SAWMILL_TECH[n]);
   }

   public void buySawmillUpgrade(Player p, Town t) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      TownUpgrades.Next nx = this.nextSawmill(t);
      if (nx == null) {
         throw Msg.fail("Лесопилка уже 4 уровня.");
      }

      TechTree.Tech tt = this.ctx.research.tree().find(nx.tech());
      Civilization c = this.ctx.civ.civOf(t);
      if (tt != null && (c == null || !c.hasTech(tt.id()))) {
         throw Msg.fail("Нужно изучение «" + tt.name() + "».");
      }

      if (t.get(Town.Resource.HAMMERS) < nx.hammers()) {
         throw Msg.fail("Нужно " + Msg.num(nx.hammers()) + " молоточков в городе.");
      }

      if (!t.withdraw(nx.coins())) {
         throw Msg.fail("В казне нет " + Msg.coins(nx.coins()) + ".");
      }

      t.add(Town.Resource.HAMMERS, -nx.hammers());
      t.upgrades().removeIf(u -> u.startsWith("sawmill:"));
      t.upgrades().add("sawmill:" + nx.level());
      this.ctx.townSvc.tell(t, "§aЛесопилка улучшена до " + nx.level() + " уровня.");
   }

   /** Для проверок: состояние и коэффициент Лесопилки. */
   public String sawmillStatus(StructureInstance s) {
      return this.sawState.getOrDefault(s.uid(), "ещё не работала") + ", коэффициент " + Msg.num(Math.round(this.sawCoef.getOrDefault(s.uid(), 0.0) * 1000.0) / 1000.0);
   }

   // ------------------------------------------------------------------ Ферма шелкопрядов (вики «Ферма шелкопрядов»)

   /** Картофель, уже забранный из сундука и ещё не «съеденный» (по вики — используется виртуально). */
   private final Map<String, Integer> silkFeed = new HashMap<>();
   private final Map<String, String> silkState = new HashMap<>();

   private void silkworms() {
      for (StructureInstance s : this.built("silkworm_farm")) {
         World w = Bukkit.getWorld(s.world());
         if (this.ctx.civ.town(s.town()) == null || w == null || !w.isChunkLoaded(s.cornerX() >> 4, s.cornerZ() >> 4)) {
            continue;
         }

         Map<String, List<Inventory>> m = this.chests(s);
         List<Inventory> in = m.getOrDefault("chest:1", List.of());
         List<Inventory> out = m.getOrDefault("chest:2", List.of());
         if (in.isEmpty() || out.isEmpty()) {
            this.silkState.put(s.uid(), "нет сундуков (модель без меток /chest)");
            continue;
         }

         int feed = this.silkFeed.getOrDefault(s.uid(), 0);
         String state = "работает";
         // каждые 2 с: 8 картофелин → 1 нить (30 раз в игровую минуту)
         for (int i = 0; i < 30; i++) {
            if (feed < 8) {
               int have = count(in, st -> st.getType() == Material.POTATO);
               int takeN = Math.min(64, have);
               if (feed + takeN < 8) {
                  state = "нет картофеля";
                  break;
               }

               take(in, st -> st.getType() == Material.POTATO, takeN);
               feed += takeN;
            }

            if (!put(out, new ItemStack(Material.STRING, 1))) {
               state = "сундук для нитей заполнен";
               break;
            }

            feed -= 8;
         }

         this.silkFeed.put(s.uid(), feed);
         this.silkState.put(s.uid(), state);
      }
   }

   /** Для проверок (/cvdev ws): состояние мастерской и содержимое её сундуков по меткам. */
   public List<String> devReport(StructureInstance s) {
      List<String> out = new ArrayList<>();
      switch (s.def().id()) {
         case "sawmill" -> out.add("состояние: " + this.sawmillStatus(s));
         case "silkworm_farm" -> out.add("состояние: " + this.silkwormStatus(s));
         default -> out.add("мастерская " + s.def().id());
      }

      for (Entry<String, List<Inventory>> e : new java.util.TreeMap<>(this.chests(s)).entrySet()) {
         Map<String, Integer> items = new java.util.TreeMap<>();
         for (Inventory i : e.getValue()) {
            for (ItemStack st : i.getStorageContents()) {
               if (st != null) {
                  ItemDef d = this.ctx.items.defOf(st);
                  String k = d != null ? d.id() : st.getType().name();
                  if (st.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dm && st.getType().getMaxDurability() > 0) {
                     k = k + "(износ " + dm.getDamage() + ")";
                  }

                  items.merge(k, st.getAmount(), Integer::sum);
               }
            }
         }

         out.add(e.getKey() + ": " + items);
      }

      return out;
   }

   public String silkwormStatus(StructureInstance s) {
      return this.silkState.getOrDefault(s.uid(), "ещё не работала") + ", в запасе картофеля " + this.silkFeed.getOrDefault(s.uid(), 0);
   }

   public void minuteTick() {
      this.sawmills();
      this.silkworms();      for (StructureInstance s : this.built("fish_hatchery")) {
         Town t = this.ctx.civ.town(s.town());
         if (t != null) {
            Map<String, List<Inventory>> m = this.chests(s);
            List<Inventory> dst = m.getOrDefault("chest:4", List.of());
            if (!dst.isEmpty()) {
               int bonusRods = this.ctx.trade.buff(t, "fishing") > 0 ? 3 : 0;

               for (int pool = 0; pool < this.pools(t); pool++) {
                  for (Inventory src : m.getOrDefault("chest:" + pool, List.of())) {
                     ItemStack[] c = src.getStorageContents();

                     for (int k = 0; k < c.length; k++) {
                        if (c[k] != null && c[k].getType() == Material.FISHING_ROD) {
                           int lure = c[k].getEnchantmentLevel(Enchantment.LURE);
                           int catches = 1 + lure;
                           int kk = k;
                           c[k].editMeta(Damageable.class, d -> d.setDamage(d.getDamage() + Math.max(1, (int)Math.round(catches * 64.0 / (64 + bonusRods)))));
                           if (c[kk].getItemMeta() instanceof Damageable d && d.getDamage() >= 64) {
                              c[kk] = null;
                           }

                           for (int i = 0; i < catches; i++) {
                              put(dst, this.fish());
                           }
                           break;
                        }
                     }

                     src.setStorageContents(c);
                  }
               }
            }
         }
      }

      this.windmills();
   }

   private ItemStack fish() {
      double r = ThreadLocalRandom.current().nextDouble();
      int tier = r < 0.001 ? 4 : (r < 0.01 ? 3 : (r < 0.05 ? 2 : (r < 0.5 ? 1 : 0)));
      if (tier == 0) {
         return new ItemStack(Material.COD);
      }

      List<ItemDef> list = new ArrayList<>();

      for (ItemDef d : this.ctx.items.catalog().all()) {
         if (("fish_t" + tier).equals(d.category())) {
            list.add(d);
         }
      }

      return list.isEmpty() ? new ItemStack(Material.COD) : this.ctx.items.create(list.get(ThreadLocalRandom.current().nextInt(list.size())), 1, null);
   }

   private int fishTier(ItemStack st) {
      ItemDef d = this.ctx.items.defOf(st);
      if (d != null && d.category() != null && d.category().startsWith("fish_t")) {
         return Integer.parseInt(d.category().substring(6));
      } else {
         return st.getType() == Material.COD && d == null ? 0 : -1;
      }
   }

   /** Сколько семян в минуту берёт (и засевает) Мельница: 16, с «Инженерией» 32; торговый бафф «Ферма» — ×2. */
   public int windmillPerMinute(Town t) {
      Civilization c = t == null ? null : this.ctx.civ.civOf(t);
      TechTree.Tech eng = this.ctx.research.tree().find("Инженерия");
      int perMinute = c != null && eng != null && c.hasTech(eng.id()) ? 32 : 16;
      return t != null && this.ctx.trade.buff(t, "farm") > 0 ? perMinute * 2 : perMinute;
   }

   private void windmills() {
      for (StructureInstance s : this.built("windmill")) {
         Town t = this.ctx.civ.town(s.town());
         int perMinute = this.windmillPerMinute(t);

         List<Inventory> seeds = this.all(this.chests(s), "chest");
         if (!seeds.isEmpty()) {
            World w = Bukkit.getWorld(s.world());
            if (w != null) {
               int planted = 0;
               int wcx = s.cornerX() >> 4;
               int wcz = s.cornerZ() >> 4;

               for (StructureInstance farm : this.built("farm")) {
                  if (planted < perMinute
                     && farm.world().equals(s.world())
                     && Math.abs((farm.cornerX() >> 4) - wcx) <= 1
                     && Math.abs((farm.cornerZ() >> 4) - wcz) <= 1) {
                     int fx = farm.cornerX();
                     int fz = farm.cornerZ();

                     for (int x = fx; x < fx + 16 && planted < perMinute; x++) {
                        for (int z = fz; z < fz + 16 && planted < perMinute; z++) {
                           for (int y = farm.cornerY(); y < farm.cornerY() + 24 && planted < perMinute; y++) {
                              Block b = w.getBlockAt(x, y, z);
                              if (b.getType() == Material.FARMLAND && b.getRelative(0, 1, 0).getType().isAir()) {
                                 Material crop = null;
                                 if (count(seeds, st -> st.getType() == Material.WHEAT_SEEDS) > 0) {
                                    crop = Material.WHEAT_SEEDS;
                                 } else if (count(seeds, st -> st.getType() == Material.CARROT) > 0) {
                                    crop = Material.CARROT;
                                 } else if (count(seeds, st -> st.getType() == Material.POTATO) > 0) {
                                    crop = Material.POTATO;
                                 }

                                 if (crop == null) {
                                    break;
                                 }

                                 Material cc = crop;
                                 take(seeds, st -> st.getType() == cc, 1);
                                 Block up = b.getRelative(0, 1, 0);
                                 up.setType(
                                    crop == Material.WHEAT_SEEDS ? Material.WHEAT : (crop == Material.CARROT ? Material.CARROTS : Material.POTATOES), false
                                 );
                                 if (up.getBlockData() instanceof Ageable a) {
                                    a.setAge(0);
                                    up.setBlockData(a, false);
                                 }

                                 planted++;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void grinderTick() {
      for (StructureInstance s : this.built("mob_grinder")) {
         Town t = this.ctx.civ.town(s.town());
         if (t != null) {
            Government g = this.ctx.gov.of(this.ctx.civ.civOf(t));
            double rate = g.id().equals("tribalism") ? 1.5 : (!g.id().equals("theocracy") && !g.id().equals("monarchy") ? 1.0 : 0.8);
            Map<String, List<Inventory>> m = this.chests(s);
            List<Inventory> in = m.getOrDefault("chest:1", List.of());
            List<Inventory> out = m.getOrDefault("chest:2", List.of());
            if (!in.isEmpty() && !out.isEmpty()) {
               for (Inventory i : in) {
                  ItemStack[] c = i.getStorageContents();

                  for (int k = 0; k < c.length; k++) {
                     ItemDef d = c[k] == null ? null : this.ctx.items.defOf(c[k]);
                     if (d != null && d.id().contains("_egg")) {
                        int tier = d.id().endsWith("_4") ? 4 : (d.id().endsWith("_3") ? 3 : (d.id().endsWith("_2") ? 2 : 1));
                        c[k].setAmount(c[k].getAmount() - 1);

                        for (ItemStack r : this.grind(tier, rate)) {
                           put(out, r);
                        }

                        // торговый бафф «Возврат»: +20% к шансу повторного действия (ещё один помол без расхода яйца)
                        if (ThreadLocalRandom.current().nextDouble() < this.ctx.mining.returnChance(t)) {
                           for (ItemStack r : this.grind(tier, rate)) {
                              put(out, r);
                           }
                        }
                        break;
                     }
                  }

                  i.setStorageContents(c);
               }
            }
         }
      }
   }

   private List<ItemStack> grind(int tier, double rate) {
      List<ItemStack> l = new ArrayList<>();
      double r = ThreadLocalRandom.current().nextDouble();
      String frag = "_crystal_fragment_" + tier;
      String crys = "_crystal_" + tier;
      BiConsumer<String, Integer> add = (id, n) -> {
         if (this.ctx.items.catalog().get(id) != null) {
            l.add(this.ctx.items.create(id, n));
         }
      };
      if (r < 5.0E-4 * rate) {
         for (int k = 1; k <= Math.min(4, tier + 1); k++) {
            add.accept("mat_metallic_crystal_" + k, 2);
            add.accept("mat_ionic_crystal_" + k, 2);
         }
      } else if (r < 0.001 * rate) {
         add.accept("mat_metallic" + crys, 1);
         add.accept("mat_ionic" + crys, 1);
      } else if (r < 0.005 * rate) {
         add.accept("mat_metallic" + crys, 3);
         add.accept("mat_ionic" + crys, 3);
      } else if (r < 0.01 * rate) {
         add.accept("mat_metallic" + crys, 2);
         add.accept("mat_ionic" + crys, 2);
      } else if (r < 0.05 * rate) {
         add.accept("mat_ionic" + crys, 1);
      } else if (r < 0.1 * rate) {
         add.accept("mat_metallic" + frag, 5);
         add.accept("mat_ionic" + frag, 5);
      } else if (r < 0.5 * rate) {
         add.accept("mat_metallic" + frag, 3);
         add.accept("mat_ionic" + frag, 3);
      } else {
         add.accept("mat_metallic" + frag, 2);
         add.accept("mat_ionic" + frag, 2);
      }

      return l;
   }

   public int shipUpgrade(Town t) {
      int n = 1;

      for (String u : t.upgrades()) {
         if (u.startsWith("tradeship:")) {
            n = Math.max(n, Integer.parseInt(u.substring(10)));
         }
      }

      return n;
   }

   private void tradeShips() {
      this.shipCulture.clear();
      this.shipCoins.clear();

      for (StructureInstance s : this.built("trade_ship")) {
         Town t = this.ctx.civ.town(s.town());
         if (t != null) {
            Civilization c = this.ctx.civ.civOf(t);
            Map<String, List<Inventory>> m = this.chests(s);
            List<Inventory> out = this.all(m, "outgoing");
            List<Inventory> in = this.all(m, "incoming");
            int lv = Math.max(1, Math.min(10, s.level()));
            int up = this.shipUpgrade(t);
            int limit = (SHIP_STACKS[lv - 1] + 2 * (up - 1)) * 64;
            double coins = 0.0;
            int sold = 0;

            for (Inventory i : out) {
               ItemStack[] cc = i.getStorageContents();

               for (int k = 0; k < cc.length && sold < limit; k++) {
                  if (cc[k] != null) {
                     double price = this.price(cc[k], s);
                     if (!(price <= 0.0)) {
                        int n = Math.min(cc[k].getAmount(), limit - sold);
                        coins += price * n;
                        sold += n;
                        cc[k].setAmount(cc[k].getAmount() - n);
                     }
                  }
               }

               i.setStorageContents(cc);
            }

            int pts = s.points();
            if (sold == 0) {
               pts = Math.max(0, pts - 128);
               s.setProgress(lv, pts);
            } else {
               pts += sold;
               if (lv < 10 && pts >= SHIP_NEXT[lv - 1]) {
                  lv++;
                  pts = 0;
                  this.ctx.townSvc.tell(t, "§aТорговый корабль достиг " + lv + " уровня!");
               }

               s.setProgress(lv, pts);
               double mult = this.ctx.gov.of(c).ship()
                  * (
                     1.0
                        + 0.05 * this.ctx.trade.buff(t, "export")
                        + this.ctx.talents.value(c, 4, 3, 0.125)
                        + (this.has(t, "lighthouse") ? 0.2 : 0.0)
                        + (this.civHas(c, "w_great_lighthouse") ? 0.2 : 0.0)
                        + (this.civHas(c, "w_ingermanland") ? 0.3 : 0.0)
                        + (this.civHas(c, "nw_international_port") ? 0.3 : 0.0)
                        + (this.civHas(c, "nw_east_india_company") ? 0.1 : 0.0)
                        + (this.has(t, "market") ? 0.05 : 0.0)
                  );
               coins *= mult;
               t.add(Town.Resource.COINS, coins);
               this.shipCoins.merge(t.name().toLowerCase(Locale.ROOT), coins, Double::sum);
               double cult = sold * (0.1 * lv + 0.2 * (up - 1)) * (1.0 + 0.05 * this.ctx.trade.buff(t, "export"));
               this.shipCulture.put(t.name().toLowerCase(Locale.ROOT), cult);

               for (int k = 0; k < sold / 64; k++) {
                  if (ThreadLocalRandom.current().nextDouble() < 0.3) {
                     int tier = Math.max(1, Math.min(4, (lv + 2) / 3));
                     String id = (ThreadLocalRandom.current().nextBoolean() ? "mat_metallic" : "mat_ionic") + "_crystal_fragment_" + tier;
                     if (this.ctx.items.catalog().get(id) != null) {
                        put(in, this.ctx.items.create(id, 1));
                     }
                  }
               }

               this.ctx.townSvc.tell(t, "§7Торговый корабль продал " + sold + " товаров: +" + Msg.coins(coins) + ", культура +" + Msg.num(cult) + ".");
            }
         }
      }
   }

   private double price(ItemStack st, StructureInstance ship) {
      int tier = this.fishTier(st);
      if (tier >= 0) {
         return FISH_PRICE[tier];
      }

      ItemDef d = this.ctx.items.defOf(st);
      if (d == null) {
         return 0.0;
      }

      return switch (d.id()) {
         case "mat_wax" -> 100.0;
         case "mat_propolis" -> 120.0;
         case "mat_pollen" -> 160.0;
         case "mat_honey" -> {
            String kind = this.ctx.items.tagOf(st);
            yield HONEY.getOrDefault(kind == null ? "" : kind, 150.0);
         }
         default -> 0.0;
      };
   }

   private boolean has(Town t, String id) {
      return this.ctx.structures.values().stream().anyMatch(s -> s.def().id().equals(id) && s.hp() > 0.0 && s.town().equalsIgnoreCase(t.name()));
   }

   private boolean civHas(Civilization c, String id) {
      return c != null
         && this.ctx
            .structures
            .values()
            .stream()
            .anyMatch(s -> s.def().id().equals(id) && s.hp() > 0.0 && this.ctx.civ.town(s.town()) != null && c.key().equals(this.ctx.civ.town(s.town()).civ()));
   }

   private String honeyKind(World w, int x, int z) {
      String b = w.getBiome(x, 64, z).getKey().getKey();
      if (b.contains("snow") || b.contains("frozen") || b.contains("ice")) {
         return "Зимний мёд";
      } else if (b.contains("old_growth")) {
         return "Таёжный мёд";
      } else if (b.contains("peak") || b.contains("hill") || b.contains("windswept") || b.contains("mountain")) {
         return "Горный мёд";
      } else if (b.contains("jungle")) {
         return "Тропический мёд";
      } else if (b.contains("mushroom")) {
         return "Грибной мёд";
      } else if (b.contains("desert") || b.contains("badlands")) {
         return "Пустынный мёд";
      } else if (b.contains("savanna")) {
         return "Акациевый мёд";
      } else if (b.contains("swamp")) {
         return "Болотистый мёд";
      } else {
         return !b.contains("forest") && !b.contains("taiga") && !b.contains("grove") ? "Полевой мёд" : "Лесной мёд";
      }
   }

   public int apiaryLevel(Civilization c) {
      int lv = 0;

      for (String tech : new String[]{"Пчеловодство", "Торговля", "Коммерция", "Мировой рынок"}) {
         TechTree.Tech t = this.ctx.research.tree().find(tech);
         if (t != null && (c == null || !c.hasTech(t.id()))) {
            break;
         }

         lv++;
      }

      return Math.max(1, lv);
   }

   private void beekeeping() {
      ThreadLocalRandom rnd = ThreadLocalRandom.current();

      for (StructureInstance apiary : this.built("apiary")) {
         Town t = this.ctx.civ.town(apiary.town());
         if (t != null) {
            Civilization c = this.ctx.civ.civOf(t);
            int lv = this.apiaryLevel(c);
            List<Inventory> store = this.all(this.chests(apiary), "chest");
            int capacity = 2 * lv;
            int used = 0;
            World w = Bukkit.getWorld(apiary.world());
            if (w != null) {
               for (StructureInstance hive : this.built("beehive")) {
                  if (used < capacity
                     && hive.town().equalsIgnoreCase(t.name())
                     && Math.abs((hive.cornerX() >> 4) - (apiary.cornerX() >> 4)) <= 1
                     && Math.abs((hive.cornerZ() >> 4) - (apiary.cornerZ() >> 4)) <= 1) {
                     used++;
                     int[] st = this.bees.computeIfAbsent(hive.uid(), k -> new int[]{100, 0, 0});
                     List<Inventory> frames = this.all(this.chests(hive), "chest");
                     boolean hasFrame = count(frames, x -> "mat_hive_frame".equals(this.ctx.items.defOf(x) == null ? null : this.ctx.items.defOf(x).id())) > 0;
                     if (!SpyService.poisoned(t, "hive")) {
                        if (!hasFrame) {
                           if (++st[1] >= 2) {
                              st[0] = 0;
                           }
                        } else {
                           st[1] = 0;
                           boolean aztec = this.ctx.nations.is(c, "aztec");
                           if (!aztec || rnd.nextBoolean()) {
                              take(frames, x -> this.ctx.items.defOf(x) != null && "mat_hive_frame".equals(this.ctx.items.defOf(x).id()), 1);
                           }

                           if (st[0] <= 0) {
                              st[2]++;
                              if (rnd.nextDouble() < Math.min(1.0, st[2] * 0.2)) {
                                 st[0] = 40;
                                 st[2] = 0;
                              }
                           } else {
                              double growth = 1.5 + 0.1 * Math.min(4, this.ctx.trade.buff(t, "fortified_hives"));
                              st[0] = Math.min(100, (int)Math.round(st[0] * growth));
                              double r = rnd.nextDouble();
                              int die = r < 0.01
                                 ? 50
                                 : (
                                    r < 0.04
                                       ? 45
                                       : (
                                          r < 0.08
                                             ? 40
                                             : (r < 0.13 ? 35 : (r < 0.19 ? 30 : (r < 0.26 ? 25 : (r < 0.36 ? 20 : (r < 0.51 ? 15 : (r < 0.71 ? 10 : 0))))))
                                       )
                                 );
                              st[0] = Math.max(0, st[0] - die);
                              if (st[0] >= 100 && this.ctx.trade.buff(t, "beekeeping") == 0 && rnd.nextDouble() < 0.3) {
                                 st[0] = 50;
                              }

                              if (st[0] > 0) {
                                 int honey = (st[0] - 1) / 25 + 1;
                                 String kind = this.honeyKind(w, hive.cornerX() + 8, hive.cornerZ() + 8);
                                 ItemDef hd = this.ctx.items.catalog().get("mat_honey");
                                 if (hd != null) {
                                    put(store, this.ctx.items.create(hd, honey, kind));
                                 }

                                 if (lv >= 2) {
                                    put(store, this.ctx.items.create("mat_wax", 2));
                                 }

                                 if (lv >= 3 && rnd.nextInt(100) < st[0]) {
                                    put(store, this.ctx.items.create("mat_propolis", 1));
                                 }

                                 if (lv >= 4 && rnd.nextInt(100) < st[0] - 10) {
                                    put(store, this.ctx.items.create("mat_pollen", 1));
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public double farmGrowth(Town t) {
      int n = 0;

      for (StructureInstance farm : this.built("farm")) {
         if (farm.town().equalsIgnoreCase(t.name())) {
            for (StructureInstance hive : this.built("beehive")) {
               int dx = (hive.cornerX() >> 4) - (farm.cornerX() >> 4);
               int dz = (hive.cornerZ() >> 4) - (farm.cornerZ() >> 4);
               if (dx * dx + dz * dz <= 25 && hive.town().equalsIgnoreCase(t.name())) {
                  n++;
               }
            }
         }
      }

      return Math.min(200, 25 * n);
   }

   public void open(Player p, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      if (t != null) {
         List<String> l = new ArrayList<>();
         List<Ui.Button> b = new ArrayList<>();
         switch (s.def().id()) {
            case "temple":
            case "altar": {
               int lv = Math.max(1, s.level());
               l.add("§7Уровень: §f" + lv + " / 5§7, часов сытости: §f" + s.points() + (lv < 5 ? " / " + TEMPLE_HOURS[lv - 1] : ""));
               l.add("§7В час ест: §f" + 2 * lv + " " + (s.def().id().equals("temple") ? "сырой баранины" : "сырого мяса") + "§7 (сундук внутри)");
               l.add(
                  "§7Культура: §a+"
                     + (s.def().id().equals("temple") ? 40 : 70) * lv
                     + "§7 в час, пока сыт"
                     + (this.fed.getOrDefault(s.uid(), false) ? " §a(сыт)" : " §c(голоден)")
               );
               break;
            }
            case "fish_hatchery":
               l.add("§7Бассейнов открыто: §f" + this.pools(t) + " / 4§7. Удочки кладите в одинарные сундуки бассейнов, улов — в двойном.");
               l.add("§7Каждый бассейн ловит раз в минуту; «Приманка» даёт больше улова и тратит удочку быстрее.");
               if (this.pools(t) < 4) {
                  int next = this.pools(t) + 1;
                  double[] cost = new double[]{0.0, 0.0, 25000.0, 50000.0, 100000.0};
                  double[] ham = new double[]{0.0, 0.0, 5000.0, 7500.0, 15000.0};
                  String[] tech = new String[]{"", "", "Коммерция", "Монополия", "Машиностроение"};
                  b.add(
                     new Ui.Button(
                        "§dОткрыть бассейн " + next,
                        "§6" + Msg.coins(cost[next]) + " §7и §c" + Msg.num(ham[next]) + " молоточков§7, изучение «" + tech[next] + "»",
                        pl -> this.buyPool(pl, t, next, cost[next], ham[next], tech[next])
                     )
                  );
               }
               break;
            case "mob_grinder":
               l.add("§7Кладите созданные яйца спавна (T1–T4) во входной сундук: раз в 20 с яйцо превращается во фрагменты и кристаллы.");
               break;
            case "windmill":
               l.add("§7Кладите семена пшеницы, морковь и картофель в сундук — мельница сажает их на фермах в радиусе чанка (16/мин, 32 с «Инженерией»).");
               break;
            case "trade_ship": {
               int lv = Math.max(1, s.level());
               l.add("§7Уровень: §f" + lv + " / 10§7, прогресс §f" + s.points() + (lv < 10 ? " / " + SHIP_NEXT[lv - 1] : ""));
               l.add(
                  "§7Продаёт в час до §f" + (SHIP_STACKS[lv - 1] + 2 * (this.shipUpgrade(t) - 1)) + " стаков§7 рыбы и продуктов пасеки из сундуков «Outgoing»."
               );
               l.add("§7Улучшение корабля: §f" + this.shipUpgrade(t) + " / 6 §7(/t upgrade buy Торговый_корабль)");
               break;
            }
            case "apiary": {
               int lv = this.apiaryLevel(this.ctx.civ.civOf(t));
               l.add("§7Уровень пасеки: §f" + lv + " / 4 §7(ульев до " + 2 * lv + "). Ульи — вплотную (в соседних чанках).");
               l.add("§7Продукты ульев копятся в сундуке пасеки; продавайте их через Торговый корабль.");
               break;
            }
            case "sawmill": {
               int lv = this.sawmillLevel(t);
               l.add("§7Уровень: §f" + lv + " / 4§7 · радиус биомов §f" + (2 + lv) + "§7 чанков · топоры до «" + SAWMILL_AXE[lv] + "»");
               l.add("§7Топоры — в левый сундук, дерево — в правом. Раз в 8 с тратится 1 прочность топора.");
               l.add("§7Состояние: §f" + this.sawmillStatus(s) + "§7 (/t upgrade buy Лесопилка)");
               break;
            }
            case "silkworm_farm":
               l.add("§7Кладите картофель в левый сундук: каждые 2 с шелкопряды съедают 8 картофелин и дают 1 нить (в правый сундук).");
               l.add("§7Состояние: §f" + this.silkwormStatus(s));
               break;
            case "pasture":
               l.add("§7Пастбище продаёт сырое мясо по §6" + Msg.coins(ShopService.PASTURE_PRICE) + "§7 за стак — еда для Храма.");
               l.add(t.isResident(p.getUniqueId()) ? "§aЖителям — без пошлины." : "§7Гости платят пошлину 5% в казну города.");
               for (Material meat : ShopService.PASTURE_MEAT) {
                  b.add(new Ui.Button("§a" + ShopService.itemName(meat) + " ×64", "§7Купить стак", pl -> this.ctx.shops.buyPastureMeat(pl, t, meat)));
               }
               break;
            case "beehive":
               int[] st = this.bees.getOrDefault(s.uid(), new int[]{100, 0, 0});
               l.add("§7Пчёл: §f" + st[0] + "§7. Кладите Рамки в сундук улья: без рамок улей гибнет через 2 часа.");
               break;
            default:
               return;
         }

         Ui.menu(p, "§6" + s.def().nameRu(), l, null, b, 1);
      }
   }

   private void buyPool(Player p, Town t, int next, double cost, double hammers, String tech) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      TechTree.Tech tt = this.ctx.research.tree().find(tech);
      Civilization c = this.ctx.civ.civOf(t);
      if (tt == null || c != null && c.hasTech(tt.id())) {
         if (t.get(Town.Resource.HAMMERS) < hammers) {
            throw Msg.fail("Нужно " + Msg.num(hammers) + " молоточков в городе.");
         }

         if (!t.withdraw(cost)) {
            throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
         }

         t.add(Town.Resource.HAMMERS, -hammers);
         t.upgrades().removeIf(u -> u.startsWith("fishpools:"));
         t.upgrades().add("fishpools:" + next);
         Msg.ok(p, "Открыт бассейн " + next + " рыбной фермы.");
      } else {
         throw Msg.fail("Нужно изучение «" + tt.name() + "».");
      }
   }

   // ------------------------------------------------------------------ для каталога улучшений (/t upgrade)

   private static final double[] POOL_COST = {0.0, 0.0, 25000.0, 50000.0, 100000.0};
   private static final double[] POOL_HAM = {0.0, 0.0, 5000.0, 7500.0, 15000.0};
   private static final String[] POOL_TECH = {"", "", "Коммерция", "Монополия", "Машиностроение"};
   private static final double[] SHIP_COST = {0.0, 0.0, 50000.0, 100000.0, 250000.0, 500000.0, 1000000.0};
   private static final double[] SHIP_HAM = {0.0, 0.0, 5000.0, 10000.0, 20000.0, 30000.0, 50000.0};
   private static final String[] SHIP_TECH = {"", "", "Коммерция", "Мировой рынок", "Национализм", "Научный метод", "Инновации"};

   public TownUpgrades.Next nextPool(Town t) {
      int n = this.pools(t) + 1;
      return n > 4 ? null : new TownUpgrades.Next(n, 4, "бассейн " + n, POOL_COST[n], POOL_HAM[n], POOL_TECH[n]);
   }

   public void buyPoolNext(Player p, Town t) {
      TownUpgrades.Next nx = this.nextPool(t);
      if (nx == null) {
         throw Msg.fail("Все бассейны рыбной фермы уже открыты.");
      }

      this.buyPool(p, t, nx.level(), nx.coins(), nx.hammers(), nx.tech());
   }

   public TownUpgrades.Next nextShip(Town t) {
      int n = this.shipUpgrade(t) + 1;
      return n > 6 ? null : new TownUpgrades.Next(n, 6, "ещё +2 стака в час на продажу", SHIP_COST[n], SHIP_HAM[n], SHIP_TECH[n]);
   }

   public void buyShipUpgrade(Player p, Town t) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      int cur = this.shipUpgrade(t);
      if (cur >= 6) {
         throw Msg.fail("Торговый корабль уже улучшен до 6.");
      }

      double[] cost = new double[]{0.0, 0.0, 50000.0, 100000.0, 250000.0, 500000.0, 1000000.0};
      double[] ham = new double[]{0.0, 0.0, 5000.0, 10000.0, 20000.0, 30000.0, 50000.0};
      String[] tech = new String[]{"", "", "Коммерция", "Мировой рынок", "Национализм", "Научный метод", "Инновации"};
      int n = cur + 1;
      TechTree.Tech tt = this.ctx.research.tree().find(tech[n]);
      Civilization c = this.ctx.civ.civOf(t);
      if (tt == null || c != null && c.hasTech(tt.id())) {
         if (t.get(Town.Resource.HAMMERS) < ham[n]) {
            throw Msg.fail("Нужно " + Msg.num(ham[n]) + " молоточков в городе.");
         }

         if (!t.withdraw(cost[n])) {
            throw Msg.fail("В казне нет " + Msg.coins(cost[n]) + ".");
         }

         t.add(Town.Resource.HAMMERS, -ham[n]);
         t.upgrades().removeIf(u -> u.startsWith("tradeship:"));
         t.upgrades().add("tradeship:" + n);
         this.ctx.townSvc.tell(t, "§aТорговый корабль улучшен до " + n + ".");
      } else {
         throw Msg.fail("Нужно изучение «" + tt.name() + "».");
      }
   }
}
