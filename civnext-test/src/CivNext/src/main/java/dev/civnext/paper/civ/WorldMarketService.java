package dev.civnext.paper.civ;

import dev.civnext.core.civ.Resident;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Мировой рынок (вики VimeWorld «Мировой рынок»): серверный магазин, общий для всех игроков. Торговля стаками
 * по 64 шт.; цена покупки вдвое выше цены продажи; каждая 8-я покупка товара на сервере поднимает цену на 128,
 * каждая 8-я продажа опускает на 128, продажа не дешевле 64. Цвет цены: зелёный — последний раз выросла,
 * красный — упала, белый — стабильна. Ассортимент: строительные блоки, сырьё для крафта T1–T4, улов-мусор с
 * рыбных ферм. Базовые цены привязаны к курсу банка, чтобы рынок и банк не давали перепродажу с выгодой.
 * Аукцион игроков (лоты за свою цену) — отдельно, {@link MarketService}.
 */
public final class WorldMarketService {
   public static final String STRUCT = "world_market";
   static final int STACK = 64;
   static final int EVERY = 8;
   static final double STEP = 128.0;
   static final double MIN_SELL = 64.0;
   private static final int PAGE = 8;
   private static final Map<String, String> CATS = new LinkedHashMap<>();
   private static final Map<String, WorldMarketService.Good> GOODS = new LinkedHashMap<>();
   private final CivContext ctx;
   private final File file;
   private final Map<String, WorldMarketService.State> states = new LinkedHashMap<>();

   public WorldMarketService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "worldmarket.yml");
   }

   private static void g(String cat, Material m, String name, double sell) {
      GOODS.put(m.name().toLowerCase(), new WorldMarketService.Good(m.name().toLowerCase(), cat, m, null, name, sell));
   }

   private static void c(String id, Material icon, String name, double sell) {
      GOODS.put(id, new WorldMarketService.Good(id, "junk", icon, id, name, sell));
   }

   // ------------------------------------------------------------------ состояние

   public void load() {
      this.states.clear();
      YamlConfiguration y = this.file.exists() ? YamlConfiguration.loadConfiguration(this.file) : new YamlConfiguration();
      ConfigurationSection s = y.getConfigurationSection("goods");

      for (WorldMarketService.Good gd : GOODS.values()) {
         ConfigurationSection e = s == null ? null : s.getConfigurationSection(gd.key);
         WorldMarketService.State st = new WorldMarketService.State();
         st.sell = e == null ? gd.baseSell : Math.max(MIN_SELL, e.getDouble("sell", gd.baseSell));
         st.buys = e == null ? 0 : e.getInt("buys");
         st.sells = e == null ? 0 : e.getInt("sells");
         st.trend = e == null ? 0 : e.getInt("trend");
         this.states.put(gd.key, st);
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Map.Entry<String, WorldMarketService.State> e : this.states.entrySet()) {
         String k = "goods." + e.getKey() + ".";
         y.set(k + "sell", e.getValue().sell);
         y.set(k + "buys", e.getValue().buys);
         y.set(k + "sells", e.getValue().sells);
         y.set(k + "trend", e.getValue().trend);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("worldmarket.yml: " + e.getMessage());
      }
   }

   private WorldMarketService.State state(WorldMarketService.Good gd) {
      return this.states.computeIfAbsent(gd.key, k -> {
         WorldMarketService.State st = new WorldMarketService.State();
         st.sell = gd.baseSell;
         return st;
      });
   }

   public double sellPrice(String key) {
      WorldMarketService.Good gd = GOODS.get(key);
      return gd == null ? 0.0 : this.state(gd).sell;
   }

   public double buyPrice(String key) {
      return this.sellPrice(key) * 2.0;
   }

   // ------------------------------------------------------------------ сделки

   private ItemStack stack(WorldMarketService.Good gd) {
      if (gd.customId != null) {
         ItemDef d = this.ctx.items.catalog().get(gd.customId);
         if (d != null) {
            return this.ctx.items.create(d, STACK, null);
         }
      }

      return new ItemStack(gd.icon, STACK);
   }

   private boolean matches(WorldMarketService.Good gd, ItemStack st) {
      if (st == null || st.getType().isAir()) {
         return false;
      }

      ItemDef d = this.ctx.items.defOf(st);
      if (gd.customId != null) {
         return d != null && d.id().equals(gd.customId);
      }

      // обычный ванильный предмет: без кастомного id, названия и зачарований
      return d == null && st.getType() == gd.icon && (!st.hasItemMeta() || !st.getItemMeta().hasDisplayName() && !st.getItemMeta().hasEnchants());
   }

   private int count(Player p, WorldMarketService.Good gd) {
      int n = 0;

      for (ItemStack st : p.getInventory().getStorageContents()) {
         if (this.matches(gd, st)) {
            n += st.getAmount();
         }
      }

      return n;
   }

   public void buy(Player p, String key) {
      WorldMarketService.Good gd = GOODS.get(key);
      if (gd == null) {
         throw Msg.fail("Нет такого товара.");
      }

      WorldMarketService.State st = this.state(gd);
      double price = st.sell * 2.0;
      Resident r = this.ctx.civ.resident(p);
      if (!r.has(price)) {
         throw Msg.fail("Не хватает монет: нужно " + Msg.coins(price) + ", у вас " + Msg.coins(r.coins()) + ".");
      }

      r.withdraw(price);
      for (ItemStack left : p.getInventory().addItem(this.stack(gd)).values()) {
         p.getWorld().dropItemNaturally(p.getLocation(), left);
      }

      st.buys++;
      if (st.buys % EVERY == 0) {
         st.sell += STEP;
         st.trend = 1;
      }

      this.save();
      Msg.ok(p, "Мировой рынок: куплено «" + gd.name + "» ×" + STACK + " за " + Msg.coins(price) + ".");
   }

   public void sell(Player p, String key) {
      WorldMarketService.Good gd = GOODS.get(key);
      if (gd == null) {
         throw Msg.fail("Нет такого товара.");
      }

      if (this.count(p, gd) < STACK) {
         throw Msg.fail("Для продажи нужен целый стак: " + STACK + " × «" + gd.name + "» (у вас " + this.count(p, gd) + ").");
      }

      int need = STACK;
      ItemStack[] inv = p.getInventory().getStorageContents();

      for (int i = 0; i < inv.length && need > 0; i++) {
         if (this.matches(gd, inv[i])) {
            int take = Math.min(need, inv[i].getAmount());
            need -= take;
            if (take == inv[i].getAmount()) {
               inv[i] = null;
            } else {
               inv[i].setAmount(inv[i].getAmount() - take);
            }
         }
      }

      p.getInventory().setStorageContents(inv);
      WorldMarketService.State st = this.state(gd);
      double price = st.sell;
      this.ctx.civ.resident(p).deposit(price);
      st.sells++;
      if (st.sells % EVERY == 0) {
         st.sell = Math.max(MIN_SELL, st.sell - STEP);
         st.trend = -1;
      }

      this.save();
      Msg.ok(p, "Мировой рынок: продано «" + gd.name + "» ×" + STACK + " за " + Msg.coins(price) + ".");
   }

   // ------------------------------------------------------------------ окна

   public void open(Player p, StructureInstance via) {
      Resident r = this.ctx.civ.resident(p);
      Screen s = new Screen("§6Мировой рынок").columns(1).width(380);
      s.card(
         Material.EMERALD,
         "§6§lМировой рынок",
         List.of(
            "§7Серверный магазин: цены общие для всех игроков.",
            "§7Торговля стаками по §f" + STACK + "§7 шт. Покупка вдвое дороже продажи.",
            "§7Каждые §f" + EVERY + "§7 покупок товара цена растёт на §f" + Msg.num(STEP) + "§7, каждые " + EVERY + " продаж — падает (не ниже " + Msg.num(MIN_SELL) + ").",
            "§aзелёная§7 цена — выросла, §cкрасная§7 — упала, §fбелая§7 — стабильна.",
            "§7Ваши монеты: §6" + Msg.coins(r.coins())
         )
      );

      for (Map.Entry<String, String> e : CATS.entrySet()) {
         String cat = e.getKey();
         Material icon = GOODS.values().stream().filter(x -> x.cat.equals(cat)).findFirst().map(x -> x.icon).orElse(Material.CHEST);
         s.button(icon, e.getValue(), "§7Товаров: " + GOODS.values().stream().filter(x -> x.cat.equals(cat)).count(), x -> this.openCat(x, via, cat, 0));
      }

      s.button(Material.GOLD_INGOT, "Аукцион игроков", "§7Лоты игроков за их собственную цену (/auction)", x -> this.ctx.market.open(x));
      s.show(p);
   }

   private static String color(WorldMarketService.State st) {
      return st.trend > 0 ? "§a" : (st.trend < 0 ? "§c" : "§f");
   }

   private void openCat(Player p, StructureInstance via, String cat, int page) {
      List<WorldMarketService.Good> list = new ArrayList<>();

      for (WorldMarketService.Good gd : GOODS.values()) {
         if (gd.cat.equals(cat)) {
            list.add(gd);
         }
      }

      int pages = Math.max(1, (list.size() + PAGE - 1) / PAGE);
      int pg = Math.max(0, Math.min(page, pages - 1));
      Resident r = this.ctx.civ.resident(p);
      Screen s = new Screen("§6Мировой рынок · " + CATS.get(cat)).columns(2).width(460);
      s.text("§7Страница §f" + (pg + 1) + "/" + pages + "§7 · ваши монеты: §6" + Msg.coins(r.coins()) + "§7 · сделки стаками по " + STACK);

      for (int i = pg * PAGE; i < Math.min(list.size(), (pg + 1) * PAGE); i++) {
         WorldMarketService.Good gd = list.get(i);
         WorldMarketService.State st = this.state(gd);
         String col = color(st);
         String stats = "§8куплено " + st.buys + " · продано " + st.sells + " стаков; до изменения цены: "
            + (EVERY - st.buys % EVERY) + " покупок / " + (EVERY - st.sells % EVERY) + " продаж";
         s.button(gd.icon, "§aКупить §f" + gd.name + " " + col + Msg.coins(st.sell * 2.0), "§7" + STACK + " шт. за " + Msg.coins(st.sell * 2.0) + "\n" + stats, x -> {
            this.buy(x, gd.key);
            this.openCat(x, via, cat, pg);
         });
         s.button(gd.icon, "§eПродать §f" + gd.name + " " + col + Msg.coins(st.sell), "§7" + STACK + " шт. за " + Msg.coins(st.sell) + " (у вас " + this.count(p, gd) + ")\n" + stats, x -> {
            this.sell(x, gd.key);
            this.openCat(x, via, cat, pg);
         });
      }

      if (pg > 0) {
         s.button(Material.ARROW, "◀ Страница " + pg, x -> this.openCat(x, via, cat, pg - 1));
      }

      if (pg < pages - 1) {
         s.button(Material.ARROW, "Страница " + (pg + 2) + " ▶", x -> this.openCat(x, via, cat, pg + 1));
      }

      s.back("Мировой рынок", x -> this.open(x, via));
      s.show(p);
   }

   /** Ближайшее здание Мирового рынка (любой цивилизации) в радиусе 48 блоков. */
   public StructureInstance nearby(Player p) {
      StructureInstance best = null;
      double bd = Double.MAX_VALUE;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(STRUCT) && s.hp() > 0.0 && s.world().equals(p.getWorld().getName())) {
            double d = Math.hypot(s.cornerX() + 8.0 - p.getLocation().getX(), s.cornerZ() + 8.0 - p.getLocation().getZ());
            if (d < 48.0 && d < bd) {
               bd = d;
               best = s;
            }
         }
      }

      return best;
   }

   /** /civ market: открыть рынок, стоя у здания Мирового рынка. */
   public void command(Player p) {
      StructureInstance si = this.nearby(p);
      if (si == null) {
         throw Msg.fail("Мировой рынок открывается у здания «Мировой рынок» (брокер). Аукцион игроков — /auction.");
      }

      this.open(p, si);
   }

   static {
      CATS.put("build", "Строительные блоки");
      CATS.put("raw", "Сырьё для крафта T1–T4");
      CATS.put("junk", "Улов-мусор с рыбных ферм");
      // строительные блоки (цена продажи за стак)
      g("build", Material.COBBLESTONE, "Булыжник", 64);
      g("build", Material.STONE, "Камень", 96);
      g("build", Material.STONE_BRICKS, "Каменные кирпичи", 128);
      g("build", Material.SMOOTH_STONE, "Гладкий камень", 128);
      g("build", Material.ANDESITE, "Андезит", 64);
      g("build", Material.DIORITE, "Диорит", 64);
      g("build", Material.GRANITE, "Гранит", 64);
      g("build", Material.DEEPSLATE, "Сланец", 96);
      g("build", Material.SAND, "Песок", 64);
      g("build", Material.RED_SAND, "Красный песок", 64);
      g("build", Material.GRAVEL, "Гравий", 64);
      g("build", Material.CLAY, "Глина (блок)", 128);
      g("build", Material.TERRACOTTA, "Терракота", 160);
      g("build", Material.BRICKS, "Кирпичи", 192);
      g("build", Material.GLASS, "Стекло", 128);
      g("build", Material.SANDSTONE, "Песчаник", 96);
      g("build", Material.OAK_LOG, "Дубовое бревно", 128);
      g("build", Material.SPRUCE_LOG, "Еловое бревно", 128);
      g("build", Material.BIRCH_LOG, "Берёзовое бревно", 128);
      g("build", Material.JUNGLE_LOG, "Тропическое бревно", 128);
      g("build", Material.ACACIA_LOG, "Акациевое бревно", 128);
      g("build", Material.DARK_OAK_LOG, "Бревно тёмного дуба", 128);
      g("build", Material.OAK_PLANKS, "Дубовые доски", 64);
      g("build", Material.WHITE_WOOL, "Белая шерсть", 128);
      g("build", Material.WHITE_CONCRETE, "Белый бетон", 192);
      g("build", Material.QUARTZ_BLOCK, "Кварцевый блок", 640);
      g("build", Material.NETHERRACK, "Незерак", 64);
      g("build", Material.NETHER_BRICKS, "Незерские кирпичи", 192);
      g("build", Material.BLACKSTONE, "Чернокамень", 96);
      g("build", Material.MUD_BRICKS, "Кирпичи из грязи", 128);
      g("build", Material.PRISMARINE, "Призмарин", 256);
      g("build", Material.END_STONE, "Эндерняк", 256);
      g("build", Material.GLOWSTONE, "Светокамень", 512);
      g("build", Material.OBSIDIAN, "Обсидиан", 1024);
      // сырьё для материалов T1–T4 (ингредиенты рецептов items.yml); железо, золото и алмазы на рынке не продаются
      g("raw", Material.LEATHER, "Кожа", 320);
      g("raw", Material.FEATHER, "Перо", 128);
      g("raw", Material.STRING, "Нить", 128);
      g("raw", Material.BONE, "Кость", 128);
      g("raw", Material.STICK, "Палка", 64);
      g("raw", Material.CLAY_BALL, "Комок глины", 64);
      g("raw", Material.GUNPOWDER, "Порох", 256);
      g("raw", Material.SUGAR, "Сахар", 64);
      g("raw", Material.SUGAR_CANE, "Тростник", 64);
      g("raw", Material.NETHER_WART, "Адский нарост", 192);
      g("raw", Material.BOWL, "Миска", 64);
      g("raw", Material.COAL_BLOCK, "Угольный блок", 1152);
      // улов-мусор рыбных ферм (категория fishing_junk в items.yml)
      c("mat_pond_scum", Material.GREEN_DYE, "Тина", 64);
      c("mat_tangled_string", Material.COBWEB, "Спутанная леска", 64);
      c("mat_seaweed", Material.SHORT_GRASS, "Водоросли", 64);
      c("mat_minnows", Material.MELON_SEEDS, "Мальки", 64);
      c("mat_tadpole", Material.SPIDER_EYE, "Головастик", 64);
   }

   record Good(String key, String cat, Material icon, String customId, String name, double baseSell) {
   }

   static final class State {
      double sell;
      int buys;
      int sells;
      int trend;
   }
}
