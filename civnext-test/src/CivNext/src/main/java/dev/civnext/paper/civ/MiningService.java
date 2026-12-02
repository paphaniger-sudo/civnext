package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.mining.MiningTables;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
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
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

public final class MiningService {
   private static final MiningService.Up[] QUARRY_UP = new MiningService.Up[]{
      // по древу VimeWorld: 2 ур. — Строительство, 3 — Архитектура, 4 — Металлургия
      new MiningService.Up(10000.0, 1000.0, "tech_masonry"),
      new MiningService.Up(20000.0, 2000.0, "tech_advanced_masonry"),
      new MiningService.Up(40000.0, 4000.0, "tech_alloys")
   };
   private static final MiningService.Up[] TROMMEL_UP = new MiningService.Up[]{
      new MiningService.Up(10000.0, 0.0, "tech_masonry"),
      new MiningService.Up(20000.0, 0.0, "tech_advanced_masonry"),
      new MiningService.Up(50000.0, 0.0, "tech_alloys")
   };
   private static final List<String> MINING_TRADE = List.of("coffee", "guarana", "oil", "whales");
   private final CivContext ctx;
   private final Random rnd = new Random();
   private final Map<String, MiningService.Status> status = new HashMap<>();
   private final Map<String, Double> opCarry = new HashMap<>();
   private final Map<String, Double> wearCarry = new HashMap<>();
   private final Map<String, Map<String, List<int[]>>> chestCache = new HashMap<>();

   public MiningService(CivContext ctx) {
      this.ctx = ctx;
   }

   public Random random() {
      return this.rnd;
   }

   private int level(Town t, String prefix) {
      int lv = 1;

      for (String u : t.upgrades()) {
         if (u.startsWith(prefix)) {
            lv = Math.max(lv, Integer.parseInt(u.substring(prefix.length())));
         }
      }

      return Math.min(4, lv);
   }

   public int quarryLevel(Town t) {
      return this.level(t, "quarry:");
   }

   public int trommelLevel(Town t) {
      return this.level(t, "trommel:");
   }

   public boolean hasTrade(Town t, String res) {
      return t.upgrades().contains("tres:" + res) || this.ctx.trade.townRes(t).stream().anyMatch(r -> r.id().equals(res));
   }

   public int miningTrade(Town t) {
      int n = 0;

      for (String r : MINING_TRADE) {
         if (t.upgrades().contains("tres:" + r)) {
            n++;
         }
      }

      return n + this.ctx.trade.buff(t, "extraction");
   }

   private Government gov(Town t) {
      return this.ctx.gov.of(this.ctx.civ.civOf(t));
   }

   public double oreMult(Town t, boolean quarry) {
      Government g = this.gov(t);
      return (quarry ? MiningTables.quarryLevelMult(this.quarryLevel(t)) : MiningTables.trommelLevelMult(this.trommelLevel(t)))
         * (quarry ? g.quarry() : g.trommel())
         * MiningTables.tradeBoost(this.miningTrade(t))
         * (quarry ? 1.0 : 1.0 + 0.4 * this.ctx.religion.buff(this.ctx.civ.civOf(t), "catholicism"));
   }

   /** Торговый бафф «Возврат»: шанс повторного действия Карьера, Дробилки и Монстр-фермы. */
   public double returnChance(Town t) {
      return t != null && this.ctx.trade.buff(t, "return") > 0 ? 0.2 : 0.0;
   }

   public double opsPerMinute(Town t, boolean quarry) {
      Government g = this.gov(t);
      double base = this.ctx.plugin.getConfig().getDouble(quarry ? "mining.quarry-ops-per-minute" : "mining.trommel-ops-per-minute", quarry ? 10.0 : 12.0);
      return MiningTables.opsPerMinute(base, quarry ? g.quarry() : g.trommel());
   }

   public boolean hasWasher(Town t) {
      return this.ctx.structures.values().stream().anyMatch(s -> s.def().id().equals("ore_washer") && s.town().equalsIgnoreCase(t.name()));
   }

   public MiningService.Status statusOf(String uid) {
      return this.status.computeIfAbsent(uid, k -> new MiningService.Status());
   }

   List<int[]> chests(StructureInstance s, String id) {
      Map<String, List<int[]>> byId = this.chestCache
         .computeIfAbsent(
            s.uid(),
            k -> {
               Map<String, List<int[]>> m = new HashMap<>();

               try {
                  Template t = this.ctx.construction.template(s.def(), s.templateFile());

                  for (TemplateBlock b : t.blocks()) {
                     if ("chest".equals(b.marker())) {
                        m.computeIfAbsent(ConstructionService.idOf(b), x -> new ArrayList<>())
                           .add(new int[]{s.cornerX() + b.x(), s.cornerY() + b.y(), s.cornerZ() + b.z()});
                     }
                  }
               } catch (IOException e) {
                  this.ctx.plugin.getLogger().warning("Сундуки " + s.uid() + " не найдены: " + e.getMessage());
               }

               return m;
            }
         );
      return byId.getOrDefault(id, List.of());
   }

   public List<Inventory> warehouse(StructureInstance s) {
      return this.ctx.production.warehouseInventories(s);
   }

   public void forget(String uid) {
      this.chestCache.remove(uid);
      this.status.remove(uid);
      this.opCarry.remove(uid);
      this.wearCarry.remove(uid);
   }

   List<Inventory> inventories(StructureInstance s, String id) {
      World w = Bukkit.getWorld(s.world());
      List<Inventory> out = new ArrayList<>();
      if (w == null) {
         return out;
      }

      Set<String> seen = new HashSet<>();

      for (int[] c : this.chests(s, id)) {
         Block b = w.getBlockAt(c[0], c[1], c[2]);
         if (b.getState() instanceof Chest ch) {
            Inventory inv = ch.getInventory();
            Location loc = inv.getLocation();
            String key = loc == null ? c[0] + "," + c[1] + "," + c[2] : loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ() + "," + inv.getSize();
            if (seen.add(key)) {
               out.add(inv);
            }
         }
      }

      return out;
   }

   private boolean loaded(StructureInstance s) {
      World w = Bukkit.getWorld(s.world());
      return w != null && w.isChunkLoaded(s.cornerX() >> 4, s.cornerZ() >> 4);
   }

   public ItemStack stack(MiningTables.Drop d) {
      return switch (d) {
         case DIRT -> new ItemStack(Material.DIRT);
         case COBBLE -> new ItemStack(Material.COBBLESTONE);
         case OTHER_STONE -> {
            yield new ItemStack(switch (this.rnd.nextInt(5)) {
               case 0 -> Material.STONE;
               case 1 -> Material.ANDESITE;
               case 2 -> Material.GRANITE;
               case 3 -> Material.DIORITE;
               default -> Material.SANDSTONE;
            });
         }
         case COAL -> new ItemStack(Material.COAL);
         case IRON -> new ItemStack(Material.IRON_INGOT);
         case GOLD -> new ItemStack(Material.GOLD_INGOT);
         case REDSTONE -> new ItemStack(Material.REDSTONE);
         case DIAMOND -> new ItemStack(Material.DIAMOND);
         case EMERALD -> new ItemStack(Material.EMERALD);
         case OBSIDIAN -> new ItemStack(Material.OBSIDIAN);
         case GRAVEL -> new ItemStack(Material.GRAVEL);
         case TUNGSTEN -> this.custom("mat_tungsten_ore", Material.FIRE_CHARGE);
         case CHROMIUM -> this.custom("mat_chromium_ore", Material.GHAST_TEAR);
      };
   }

   private ItemStack custom(String id, Material fallback) {
      ItemStack st = this.ctx.items.create(id, 1);
      return st != null ? st : new ItemStack(fallback);
   }

   static boolean fits(Inventory inv, List<ItemStack> items) {
      ItemStack[] copy = new ItemStack[inv.getSize()];
      ItemStack[] cur = inv.getStorageContents();

      for (int i = 0; i < copy.length && i < cur.length; i++) {
         copy[i] = cur[i] == null ? null : cur[i].clone();
      }

      for (ItemStack it : items) {
         int left = it.getAmount();

         for (int i = 0; i < copy.length && left > 0; i++) {
            ItemStack c = copy[i];
            if (c != null && c.isSimilar(it) && c.getAmount() < c.getMaxStackSize()) {
               int add = Math.min(left, c.getMaxStackSize() - c.getAmount());
               c.setAmount(c.getAmount() + add);
               left -= add;
            }
         }

         for (int i = 0; i < copy.length && left > 0; i++) {
            if (copy[i] == null) {
               ItemStack c = it.clone();
               int add = Math.min(left, c.getMaxStackSize());
               c.setAmount(add);
               copy[i] = c;
               left -= add;
            }
         }

         if (left > 0) {
            return false;
         }
      }

      return true;
   }

   public void minuteTick() {
      for (StructureInstance s : List.copyOf(this.ctx.structures.values())) {
         String id = s.def().id();
         if (id.equals("quarry") || id.equals("trommel")) {
            Town pt = this.ctx.civ.town(s.town());
            if (!id.equals("quarry") || pt == null || !SpyService.poisoned(pt, "quarry")) {
               try {
                  this.runFor(s, 1.0);
               } catch (RuntimeException e) {
                  this.ctx.plugin.getLogger().warning("Ошибка " + id + " #" + s.uid() + ": " + e);
               }
            }
         }
      }
   }

   public int runFor(StructureInstance s, double minutes) {
      Town t = this.ctx.civ.town(s.town());
      MiningService.Status st = this.statusOf(s.uid());
      if (t == null) {
         return 0;
      }

      boolean quarry = s.def().id().equals("quarry");
      if (!this.loaded(s)) {
         st.state = "чанк не загружен";
         return 0;
      }

      double perMin = this.opsPerMinute(t, quarry);
      if (perMin <= 0.0) {
         st.state = this.gov(t).anarchy() ? "остановлено: анархия" : "остановлено";
         return 0;
      }

      double carry = this.opCarry.getOrDefault(s.uid(), 0.0) + perMin * minutes;
      int ops = (int)Math.floor(carry);
      this.opCarry.put(s.uid(), carry - ops);
      int done = 0;

      for (int i = 0; i < ops && (quarry ? this.quarryCycle(s, t, st) : this.trommelCycle(s, t, st)); i++) {
         done++;
      }

      return done;
   }

   private void add(MiningService.Status st, List<MiningTables.Drop> drops) {
      st.cycles++;

      for (MiningTables.Drop d : drops) {
         st.produced.merge(d, 1L, Long::sum);
      }
   }

   private static boolean isPick(ItemStack st) {
      return st != null && st.getType().name().endsWith("_PICKAXE") && st.getItemMeta() instanceof Damageable;
   }

   private boolean quarryCycle(StructureInstance s, Town t, MiningService.Status st) {
      List<Inventory> in = this.inventories(s, "0");
      List<Inventory> out = this.inventories(s, "1");
      if (!in.isEmpty() && !out.isEmpty()) {
         Inventory pickInv = null;
         int slot = -1;

         label95:
         for (Inventory inv : in) {
            ItemStack[] c = inv.getStorageContents();
            int i = 0;

            while (true) {
               if (i < c.length) {
                  if (!isPick(c[i])) {
                     i++;
                     continue;
                  }

                  pickInv = inv;
                  slot = i;
               }

               if (pickInv != null) {
                  break label95;
               }
               break;
            }
         }

         if (pickInv == null) {
            st.state = "нет кирок во входящем сундуке";
            return false;
         }

         ItemStack pick = pickInv.getItem(slot);
         boolean fast = this.hasWasher(t) && pick.getEnchantmentLevel(Enchantment.EFFICIENCY) > 0;
         int rolls = fast ? 2 : 1;
         double mult = this.oreMult(t, true);
         boolean guarana = this.hasTrade(t, "guarana");
         List<MiningTables.Drop> drops = new ArrayList<>();

         // торговый бафф «Возврат»: +20% к шансу повторного действия — лишний бросок без лишнего износа кирки
         int extra = this.rnd.nextDouble() < this.returnChance(t) ? 1 : 0;
         for (int i = 0; i < rolls + extra; i++) {
            drops.addAll(MiningTables.quarryRoll(this.rnd, mult, guarana));
         }

         List<ItemStack> items = new ArrayList<>();

         for (MiningTables.Drop d : drops) {
            items.add(this.stack(d));
         }

         Inventory dest = null;

         for (Inventory o : out) {
            if (fits(o, items)) {
               dest = o;
               break;
            }
         }

         if (dest == null) {
            st.state = "хранилище заполнено";
            return false;
         }

         for (ItemStack it : items) {
            dest.addItem(new ItemStack[]{it});
         }

         double wear = this.wearCarry.getOrDefault(s.uid(), 0.0) + rolls * this.gov(t).pickWear();
         int dmg = (int)Math.floor(wear);
         this.wearCarry.put(s.uid(), wear - dmg);
         if (dmg > 0) {
            this.damagePick(pickInv, slot, pick, dmg, s);
         }

         this.add(st, drops);
         st.state = "работает";
         return true;
      } else {
         st.state = "нет сундуков (шаблон без меток /chest)";
         return false;
      }
   }

   private void damagePick(Inventory inv, int slot, ItemStack pick, int dmg, StructureInstance s) {
      if (pick.getItemMeta() instanceof Damageable d) {
         short max = pick.getType().getMaxDurability();
         d.setDamage(d.getDamage() + dmg);
         if (d.getDamage() >= max) {
            inv.setItem(slot, null);
            World w = Bukkit.getWorld(s.world());
            if (w != null) {
               w.playSound(new Location(w, s.cornerX(), s.cornerY(), s.cornerZ()), Sound.ENTITY_ITEM_BREAK, 1.0F, 1.0F);
            }
         } else {
            pick.setItemMeta(d);
            inv.setItem(slot, pick);
         }
      }
   }

   static MiningTables.Stone stoneOf(Material m) {
      return switch (m) {
         case SANDSTONE -> MiningTables.Stone.SANDSTONE;
         case TERRACOTTA -> MiningTables.Stone.TERRACOTTA;
         case STONE, COBBLESTONE -> MiningTables.Stone.STONE;
         case ANDESITE, GRANITE, DIORITE -> MiningTables.Stone.MIXED;
         case OBSIDIAN -> MiningTables.Stone.OBSIDIAN;
         default -> null;
      };
   }

   private boolean trommelCycle(StructureInstance s, Town t, MiningService.Status st) {
      List<Inventory> in = this.inventories(s, "1");
      List<Inventory> out = this.inventories(s, "2");
      if (!in.isEmpty() && !out.isEmpty()) {
         Inventory srcInv = null;
         int slot = -1;
         MiningTables.Stone kind = null;

         label78:
         for (Inventory inv : in) {
            ItemStack[] c = inv.getStorageContents();
            int i = 0;

            while (true) {
               if (i < c.length) {
                  if (c[i] == null || stoneOf(c[i].getType()) == null) {
                     i++;
                     continue;
                  }

                  srcInv = inv;
                  slot = i;
                  kind = stoneOf(c[i].getType());
               }

               if (srcInv != null) {
                  break label78;
               }
               break;
            }
         }

         if (srcInv == null) {
            st.state = "нет камня в сундуке «Deposit»";
            return false;
         }

         List<MiningTables.Drop> drops = new ArrayList<>(MiningTables.trommelRoll(this.rnd, kind, this.oreMult(t, false)));
         // торговый бафф «Возврат»: с шансом 20% ещё один цикл без расхода камня
         if (this.rnd.nextDouble() < this.returnChance(t)) {
            drops.addAll(MiningTables.trommelRoll(this.rnd, kind, this.oreMult(t, false)));
         }
         List<ItemStack> items = new ArrayList<>();

         for (MiningTables.Drop d : drops) {
            items.add(this.stack(d));
         }

         Inventory dest = null;

         for (Inventory o : out) {
            if (fits(o, items)) {
               dest = o;
               break;
            }
         }

         if (dest == null) {
            st.state = "сундук «Withdraw» переполнен";
            return false;
         }

         ItemStack src = srcInv.getItem(slot);
         src.setAmount(src.getAmount() - 1);
         srcInv.setItem(slot, src.getAmount() <= 0 ? null : src);

         for (ItemStack it : items) {
            dest.addItem(new ItemStack[]{it});
         }

         this.add(st, drops);
         st.state = "работает";
         return true;
      } else {
         st.state = "нет сундуков (шаблон без меток /chest)";
         return false;
      }
   }

   /** Для каталога улучшений (/t upgrade): следующий уровень карьера/дробилки или null. */
   public TownUpgrades.Next nextUpgrade(Town t, boolean quarry) {
      int cur = quarry ? this.quarryLevel(t) : this.trommelLevel(t);
      if (cur >= 4) {
         return null;
      }

      MiningService.Up up = (quarry ? QUARRY_UP : TROMMEL_UP)[cur - 1];
      return new TownUpgrades.Next(
         cur + 1, 4, "уровень " + roman(cur + 1) + ", шансы ×" + Msg.num(quarry ? MiningTables.quarryLevelMult(cur + 1) : MiningTables.trommelLevelMult(cur + 1)), up.cost(), up.hammers(), up.tech()
      );
   }

   public String upgradeName(boolean quarry) {
      return quarry ? "Карьер" : "Дробилка";
   }

   public void buyUpgrade(Player p, Town t, boolean quarry, Integer wanted) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      int cur = quarry ? this.quarryLevel(t) : this.trommelLevel(t);
      if (cur >= 4) {
         throw Msg.fail(this.upgradeName(quarry) + " уже максимального уровня.");
      }

      int next = cur + 1;
      if (wanted != null && wanted != next) {
         throw Msg.fail("Сейчас доступен только уровень " + roman(next) + ".");
      }

      MiningService.Up up = (quarry ? QUARRY_UP : TROMMEL_UP)[cur - 1];
      Civilization civ = this.ctx.civ.civOf(t);
      if (civ != null && civ.hasTech(up.tech())) {
         if (up.hammers() > 0.0 && t.get(Town.Resource.HAMMERS) < up.hammers()) {
            throw Msg.fail("Нужно " + Msg.num(up.hammers()) + " накопленных молоточков.");
         }

         if (!t.withdraw(up.cost())) {
            throw Msg.fail("В казне нет " + Msg.coins(up.cost()) + ".");
         }

         if (up.hammers() > 0.0) {
            t.add(Town.Resource.HAMMERS, -up.hammers());
         }

         String prefix = quarry ? "quarry:" : "trommel:";
         t.upgrades().removeIf(u -> u.startsWith(prefix));
         t.upgrades().add(prefix + next);
         this.ctx
            .townSvc
            .tell(
               t,
               "§d"
                  + this.upgradeName(quarry)
                  + " улучшен до уровня "
                  + roman(next)
                  + " (шансы ×"
                  + Msg.num(quarry ? MiningTables.quarryLevelMult(next) : MiningTables.trommelLevelMult(next))
                  + ")."
            );
      } else {
         throw Msg.fail("Нужно исследование «" + this.ctx.research.name(up.tech()) + "».");
      }
   }

   static String roman(int n) {
      return switch (n) {
         case 1 -> "I";
         case 2 -> "II";
         case 3 -> "III";
         default -> "IV";
      };
   }

   public static Integer parseLevel(String s) {
      if (s == null) {
         return null;
      }

      return switch (s.toUpperCase(Locale.ROOT)) {
         case "I", "1" -> 1;
         case "II", "2" -> 2;
         case "III", "3" -> 3;
         case "IV", "4" -> 4;
         default -> null;
      };
   }

   private static String pct(double v) {
      return v >= 0.01 ? Msg.num(Math.round(v * 10000.0) / 100.0) + "%" : String.format(Locale.ROOT, "%.4f%%", v * 100.0);
   }

   public void open(Player p, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      if (t != null) {
         boolean quarry = s.def().id().equals("quarry");
         MiningService.Status st = this.statusOf(s.uid());
         Government g = this.gov(t);
         boolean manage = this.ctx.civ.canUpgrade(this.ctx.civ.resident(p), t);
         int lv = quarry ? this.quarryLevel(t) : this.trommelLevel(t);
         Screen sc = new Screen((quarry ? "§7Карьер" : "§7Дробилка") + " · " + t.name()).columns(1).width(360);
         sc.card(
            quarry ? Material.STONE_PICKAXE : Material.HOPPER,
            "§6Уровень " + roman(lv) + " · " + g.name(),
            "§7Состояние: §f" + st.state,
            "§7Циклов в минуту: §f" + Msg.num(Math.round(this.opsPerMinute(t, quarry) * 100.0) / 100.0),
            "§7Множитель шансов: §f×" + Msg.num(Math.round(this.oreMult(t, quarry) * 1000.0) / 1000.0),
            quarry
               ? "§7Кирки: §f" + (this.hasWasher(t) ? "Эффективность I учитывается (2 ресурса за цикл)" : "нужна Рудопромывочная машина для Эффективности")
               : "§7Кладите камень в сундук «Deposit», забирайте из «Withdraw».",
            quarry ? "§7Износ кирок: §f×" + Msg.num(g.pickWear()) : "§7Торговые ресурсы «Добыча»: §f" + this.miningTrade(t)
         );
         if (quarry) {
            Map<MiningTables.Drop, Double> ch = MiningTables.quarryChances(this.oreMult(t, true), this.hasTrade(t, "guarana"));
            sc.text(
               "§7Шансы за цикл:",
               "§f"
                  + pct(ch.get(MiningTables.Drop.COAL))
                  + " уголь · "
                  + pct(ch.get(MiningTables.Drop.IRON))
                  + " железо · "
                  + pct(ch.get(MiningTables.Drop.REDSTONE))
                  + " редстоун",
               "§f"
                  + pct(ch.get(MiningTables.Drop.GOLD))
                  + " золото · "
                  + pct(ch.get(MiningTables.Drop.DIAMOND))
                  + " алмаз · "
                  + pct(ch.get(MiningTables.Drop.EMERALD))
                  + " изумруд · "
                  + pct(ch.get(MiningTables.Drop.TUNGSTEN))
                  + " вольфрам"
            );
         } else {
            Map<MiningTables.Drop, Double> ch = MiningTables.trommelChances(MiningTables.Stone.STONE, this.oreMult(t, false));
            sc.text(
               "§7Шансы на булыжник:",
               "§f"
                  + pct(ch.get(MiningTables.Drop.IRON))
                  + " железо · "
                  + pct(ch.get(MiningTables.Drop.GOLD))
                  + " золото · "
                  + pct(ch.get(MiningTables.Drop.REDSTONE))
                  + " красная пыль",
               "§f"
                  + pct(ch.get(MiningTables.Drop.CHROMIUM))
                  + " хром · "
                  + pct(ch.get(MiningTables.Drop.DIAMOND))
                  + " алмаз · "
                  + pct(ch.get(MiningTables.Drop.EMERALD))
                  + " изумруд"
            );
         }

         StringBuilder sb = new StringBuilder();
         st.produced.forEach((d, n) -> sb.append(d.name().toLowerCase(Locale.ROOT)).append(" ").append(n).append("  "));
         sc.text("§7Выработано с запуска: §f" + st.cycles + " циклов", sb.length() == 0 ? "§8пока ничего" : "§8" + sb);
         if (manage && lv < 4) {
            MiningService.Up up = (quarry ? QUARRY_UP : TROMMEL_UP)[lv - 1];
            sc.button(
               Material.ANVIL,
               "§d⬆ Улучшить до " + roman(lv + 1),
               "§7Цена §6"
                  + Msg.coins(up.cost())
                  + (up.hammers() > 0.0 ? "§7 + §c" + Msg.num(up.hammers()) + " молоточков" : "")
                  + "\n§7Нужна «"
                  + this.ctx.research.name(up.tech())
                  + "»",
               x -> {
                  this.buyUpgrade(x, t, quarry, null);
                  Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.open(x, s));
               }
            );
         }

         sc.show(p);
      }
   }

   public static final class Status {
      public String state = "ожидает";
      public long cycles;
      public final Map<MiningTables.Drop, Long> produced = new LinkedHashMap<>();
   }

   private record Up(double cost, double hammers, String tech) {
   }
}
