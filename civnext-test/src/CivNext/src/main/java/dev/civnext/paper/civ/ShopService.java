package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;

public final class ShopService {
   public static final List<ShopService.Food> FOODS = List.of(
      new ShopService.Food(Material.APPLE, 5.0, 0.0, 0.0, null),
      new ShopService.Food(Material.COOKED_COD, 10.0, 5000.0, 500.0, "Охота"),
      new ShopService.Food(Material.COOKED_CHICKEN, 15.0, 10000.0, 1000.0, "Торговля"),
      new ShopService.Food(Material.COOKED_PORKCHOP, 30.0, 25000.0, 2500.0, "Коммерция"),
      new ShopService.Food(Material.GOLDEN_CARROT, 50.0, 50000.0, 5000.0, "Мировой рынок")
   );
   private static final double[] ARMOR_REPAIR = new double[]{2500.0, 2500.0, 8002.0, 17096.0, 30451.0};
   private static final Map<Material, Double> TOOL_REPAIR = new LinkedHashMap<>();
   private final CivContext ctx;
   private final NamespacedKey keyEnh;
   private final NamespacedKey keyEnhN;
   private final NamespacedKey keyLuck;
   private final File file;
   private final Map<UUID, Object[]> smelting = new LinkedHashMap<>();

   public ShopService(CivContext ctx) {
      this.ctx = ctx;
      this.keyEnh = new NamespacedKey(ctx.plugin, "enh");
      this.keyEnhN = new NamespacedKey(ctx.plugin, "enh_n");
      this.keyLuck = new NamespacedKey(ctx.plugin, "enh_luck");
      this.file = new File(ctx.plugin.getDataFolder(), "smelting.yml");
   }

   private double fee(Town t, String tag) {
      for (String u : t.upgrades()) {
         if (u.startsWith(tag)) {
            return Double.parseDouble(u.substring(tag.length()));
         }
      }

      return 5.0;
   }

   private double price(Player p, Town t, double base, String feeTag) {
      return t.isResident(p.getUniqueId()) ? base : Math.ceil(base * (1.0 + this.fee(t, feeTag) / 100.0));
   }

   private void pay(Player p, Town t, double amount) {
      Resident r = this.ctx.civ.resident(p);
      if (!r.withdraw(amount)) {
         throw Msg.fail("Нужно " + Msg.coins(amount) + ", у вас " + Msg.coins(r.coins()) + ".");
      }

      t.add(Town.Resource.COINS, amount);
   }

   public int grocerLevel(Town t) {
      int lv = 1;

      for (String u : t.upgrades()) {
         if (u.startsWith("grocer:")) {
            lv = Math.max(lv, Integer.parseInt(u.substring(7)));
         }
      }

      return lv;
   }

   public void openGrocer(Player p, StructureInstance si) {
      Town t = this.ctx.civ.town(si.town());
      if (t != null) {
         int lv = this.grocerLevel(t);
         boolean res = t.isResident(p.getUniqueId());
         List<String> lines = new ArrayList<>(
            List.of(
               "§7Уровень Бакалеи: §f" + lv + " / 5",
               res ? "§aВы житель города — без пошлины." : "§7Пошлина для не-жителей: §f" + Msg.num(this.fee(t, "grocerfee:")) + "%§7 (в казну города)."
            )
         );
         List<Ui.Button> b = new ArrayList<>();

         for (int i = 0; i < FOODS.size(); i++) {
            ShopService.Food f = FOODS.get(i);
            boolean open = i < lv;
            double one = this.price(p, t, f.price(), "grocerfee:");
            String name = itemName(f.item());
            b.add(
               new Ui.Button(
                  (open ? "§a" : "§8") + name + " ×1 — " + Msg.coins(one),
                  open ? "§7Купить 1" : "§cОткрывается на уровне " + (i + 1),
                  open ? pl -> this.buyFood(pl, t, f, 1) : null
               )
            );
            b.add(
               new Ui.Button(
                  (open ? "§a" : "§8") + name + " ×16 — " + Msg.coins(one * 16.0),
                  open ? "§7Купить 16 (оптом)" : null,
                  open ? pl -> this.buyFood(pl, t, f, 16) : null
               )
            );
         }

         if (lv < 5 && this.ctx.civ.canUpgrade(this.ctx.civ.resident(p), t)) {
            ShopService.Food n = FOODS.get(lv);
            b.add(
               new Ui.Button(
                  "§dУлучшить до " + (lv + 1) + " (" + itemName(n.item()) + ")",
                  "§6" + Msg.coins(n.upgradeCoins()) + " §7и §c" + Msg.num(n.upgradeHammers()) + " молоточков§7 из города; технология «" + n.tech() + "»",
                  pl -> this.upgradeGrocer(pl, t)
               )
            );
         }

         Ui.menu(p, "§6Бакалея " + t.name(), lines, null, b, 2);
      }
   }

   private void buyFood(Player p, Town t, ShopService.Food f, int n) {
      this.pay(p, t, this.price(p, t, f.price(), "grocerfee:") * n);
      HashMap<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack[]{new ItemStack(f.item(), n)});

      for (ItemStack st : left.values()) {
         p.getWorld().dropItemNaturally(p.getLocation(), st);
      }

      p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.6F, 1.2F);
   }

   /** Для каталога улучшений (/t upgrade). */
   public TownUpgrades.Next nextGrocer(Town t) {
      int lv = this.grocerLevel(t);
      if (lv >= 5) {
         return null;
      }

      ShopService.Food n = FOODS.get(lv);
      return new TownUpgrades.Next(lv + 1, 5, "новый товар: " + itemName(n.item()), n.upgradeCoins(), n.upgradeHammers(), n.tech());
   }

   public TownUpgrades.Next nextArsenal(Town t) {
      int lv = this.arsenalLevel(t);
      if (lv >= 5) {
         return null;
      }

      Object[] up = ARSENAL_UP[lv];
      return new TownUpgrades.Next(lv + 1, 5, "новые товары у оружейника", (Double)up[0], (Double)up[1], (String)up[2]);
   }

   public void upgradeGrocer(Player p, Town t) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      int lv = this.grocerLevel(t);
      if (lv >= 5) {
         throw Msg.fail("Бакалея уже 5 уровня.");
      }

      ShopService.Food n = FOODS.get(lv);
      Civilization c = this.ctx.civ.civOf(t);
      TechTree.Tech tech = this.ctx.research.tree().find(n.tech());
      if (tech == null || c != null && c.hasTech(tech.id())) {
         if (t.get(Town.Resource.HAMMERS) < n.upgradeHammers()) {
            throw Msg.fail("Нужно " + Msg.num(n.upgradeHammers()) + " молоточков в городе (накоплено " + Msg.num(t.get(Town.Resource.HAMMERS)) + ").");
         }

         if (!t.withdraw(n.upgradeCoins())) {
            throw Msg.fail("В казне нет " + Msg.coins(n.upgradeCoins()) + ".");
         }

         t.add(Town.Resource.HAMMERS, -n.upgradeHammers());
         t.upgrades().removeIf(u -> u.startsWith("grocer:"));
         t.upgrades().add("grocer:" + (lv + 1));
         this.ctx.townSvc.tell(t, "§aБакалея улучшена до " + (lv + 1) + " уровня: " + itemName(n.item()) + ".");
      } else {
         throw Msg.fail("Нужно исследование «" + tech.name() + "».");
      }
   }

   public static String itemName(Material m) {
      return switch (m) {
         case APPLE -> "Яблоко";
         case COOKED_COD -> "Жареная рыба";
         case COOKED_CHICKEN -> "Жареная курица";
         case COOKED_PORKCHOP -> "Жареная свинина";
         case GOLDEN_CARROT -> "Золотая морковь";
         case ARROW -> "Стрелы";
         case SHIELD -> "Щит";
         case STONE_SWORD -> "Каменный меч";
         case LEATHER_HELMET -> "Кожаный шлем";
         case LEATHER_CHESTPLATE -> "Кожаная куртка";
         case LEATHER_LEGGINGS -> "Кожаные штаны";
         case LEATHER_BOOTS -> "Кожаные ботинки";
         case BOW -> "Лук";
         case IRON_SWORD -> "Железный меч";
         case IRON_HELMET -> "Железный шлем";
         case IRON_CHESTPLATE -> "Железный нагрудник";
         case IRON_LEGGINGS -> "Железные поножи";
         case IRON_BOOTS -> "Железные ботинки";
         case CROSSBOW -> "Арбалет";
         case GOLDEN_APPLE -> "Золотое яблоко";
         case SPECTRAL_ARROW -> "Спектральные стрелы";
         case DIAMOND_SWORD -> "Алмазный меч";
         case DIAMOND_HELMET -> "Алмазный шлем";
         case DIAMOND_CHESTPLATE -> "Алмазный нагрудник";
         case DIAMOND_LEGGINGS -> "Алмазные поножи";
         case DIAMOND_BOOTS -> "Алмазные ботинки";
         case ENDER_PEARL -> "Жемчуг Края";
         case ENCHANTED_GOLDEN_APPLE -> "Зачарованное золотое яблоко";
         case TOTEM_OF_UNDYING -> "Тотем бессмертия";
         case NAME_TAG -> "Именная бирка";
         case BEEF -> "Сырая говядина";
         case PORKCHOP -> "Сырая свинина";
         case CHICKEN -> "Сырая курица";
         case MUTTON -> "Сырая баранина";
         default -> m.name();
      };
   }

   // ------------------------------------------------------------------ Арсенал

   public static final List<ShopService.Good> ARSENAL = List.of(
      new ShopService.Good(1, Material.ARROW, 16, 60.0),
      new ShopService.Good(1, Material.STONE_SWORD, 1, 200.0),
      new ShopService.Good(1, Material.SHIELD, 1, 350.0),
      new ShopService.Good(1, Material.LEATHER_HELMET, 1, 150.0),
      new ShopService.Good(1, Material.LEATHER_CHESTPLATE, 1, 300.0),
      new ShopService.Good(1, Material.LEATHER_LEGGINGS, 1, 250.0),
      new ShopService.Good(1, Material.LEATHER_BOOTS, 1, 120.0),
      new ShopService.Good(2, Material.BOW, 1, 900.0),
      new ShopService.Good(2, Material.IRON_SWORD, 1, 1500.0),
      new ShopService.Good(2, Material.IRON_HELMET, 1, 1200.0),
      new ShopService.Good(2, Material.IRON_CHESTPLATE, 1, 2600.0),
      new ShopService.Good(2, Material.IRON_LEGGINGS, 1, 2200.0),
      new ShopService.Good(2, Material.IRON_BOOTS, 1, 1000.0),
      new ShopService.Good(3, Material.CROSSBOW, 1, 2500.0),
      new ShopService.Good(3, Material.SPECTRAL_ARROW, 16, 400.0),
      new ShopService.Good(3, Material.GOLDEN_APPLE, 1, 600.0),
      new ShopService.Good(3, Material.NAME_TAG, 1, 500.0),
      new ShopService.Good(4, Material.DIAMOND_SWORD, 1, 12000.0),
      new ShopService.Good(4, Material.DIAMOND_HELMET, 1, 9000.0),
      new ShopService.Good(4, Material.DIAMOND_CHESTPLATE, 1, 18000.0),
      new ShopService.Good(4, Material.DIAMOND_LEGGINGS, 1, 15000.0),
      new ShopService.Good(4, Material.DIAMOND_BOOTS, 1, 8000.0),
      new ShopService.Good(5, Material.ENDER_PEARL, 4, 2500.0),
      new ShopService.Good(5, Material.ENCHANTED_GOLDEN_APPLE, 1, 30000.0),
      new ShopService.Good(5, Material.TOTEM_OF_UNDYING, 1, 75000.0),
      // зелья по вики VimeWorld («Арсенал»: покупка зелий) — цена за 1 шт; торговый бафф «Алкоголь» −25%
      new ShopService.Good(2, Material.POTION, 1, 450.0, org.bukkit.potion.PotionType.SWIFTNESS),
      new ShopService.Good(3, Material.POTION, 1, 600.0, org.bukkit.potion.PotionType.HEALING),
      new ShopService.Good(4, Material.POTION, 1, 750.0, org.bukkit.potion.PotionType.FIRE_RESISTANCE),
      new ShopService.Good(5, Material.POTION, 1, 1200.0, org.bukkit.potion.PotionType.STRONG_HEALING)
   );
   /** Улучшения арсенала: [уровень] → монеты, молоточки, технология. */
   private static final Object[][] ARSENAL_UP = new Object[][]{
      {0.0, 0.0, null},
      // по древу VimeWorld: арсенал 2 ур. — Алхимия, 3 — Научный метод, 4 — Электричество, 5 — Биология
      {15000.0, 1500.0, "Алхимия"},
      {35000.0, 3500.0, "Научный метод"},
      {70000.0, 7000.0, "Электричество"},
      {150000.0, 15000.0, "Биология"}
   };

   /** Цена товара Арсенала до пошлины: зелья −25% с торговым баффом «Алкоголь». */
   public double arsenalBase(Town t, ShopService.Good g) {
      return g.potion() != null && this.ctx.trade.buff(t, "alcohol") > 0 ? Math.round(g.price() * 0.75) : g.price();
   }

   /** Пастбище (вики VimeWorld, новая): продаёт сырое мясо по 756 монет за стак. */
   public static final double PASTURE_PRICE = 756.0;
   public static final List<Material> PASTURE_MEAT = List.of(Material.BEEF, Material.PORKCHOP, Material.CHICKEN, Material.MUTTON);

   public void buyPastureMeat(Player p, Town t, Material meat) {
      if (!PASTURE_MEAT.contains(meat)) {
         throw Msg.fail("Пастбище этим не торгует.");
      }

      double cost = this.price(p, t, PASTURE_PRICE, "pastfee:");
      this.pay(p, t, cost);
      HashMap<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack[]{new ItemStack(meat, 64)});
      for (ItemStack st : left.values()) {
         p.getWorld().dropItemNaturally(p.getLocation(), st);
      }

      Msg.ok(p, "Куплено: " + itemName(meat) + " ×64 за " + Msg.coins(cost) + ".");
   }

   public int arsenalLevel(Town t) {
      int lv = 1;

      for (String u : t.upgrades()) {
         if (u.startsWith("arsenal:")) {
            lv = Math.max(lv, Integer.parseInt(u.substring(8)));
         }
      }

      return lv;
   }

   public void openArsenal(Player p, StructureInstance si) {
      Town t = this.ctx.civ.town(si.town());
      if (t != null) {
         int lv = this.arsenalLevel(t);
         boolean res = t.isResident(p.getUniqueId());
         Resident me = this.ctx.civ.resident(p);
         List<String> lines = new ArrayList<>(
            List.of(
               "§7Уровень Арсенала: §f" + lv + " / 5§7 · ваши монеты: §6" + Msg.coins(me.coins()),
               res ? "§aВы житель города — без пошлины." : "§7Пошлина для не-жителей: §f" + Msg.num(this.fee(t, "arsfee:")) + "%§7 (в казну города)."
            )
         );
         List<Ui.Button> b = new ArrayList<>();

         for (ShopService.Good g : ARSENAL) {
            boolean open = g.level() <= lv;
            double base = this.arsenalBase(t, g);
            double one = this.price(p, t, base, "arsfee:");
            String name = g.title() + (g.amount() > 1 ? " ×" + g.amount() : "");
            b.add(
               new Ui.Button(
                  (open ? "§a" : "§8") + name + " — " + Msg.coins(one),
                  open ? "§7Купить" : "§cОткрывается на уровне " + g.level(),
                  open ? pl -> {
                     this.pay(pl, t, one);
                     HashMap<Integer, ItemStack> left = pl.getInventory().addItem(new ItemStack[]{g.stack()});

                     for (ItemStack st : left.values()) {
                        pl.getWorld().dropItemNaturally(pl.getLocation(), st);
                     }

                     pl.playSound(pl.getLocation(), Sound.BLOCK_ANVIL_USE, 0.5F, 1.4F);
                  } : null
               )
            );
         }

         if (lv < 5 && this.ctx.civ.canUpgrade(me, t)) {
            Object[] up = ARSENAL_UP[lv];
            b.add(
               new Ui.Button(
                  "§dУлучшить арсенал до " + (lv + 1),
                  "§6" + Msg.coins((Double)up[0]) + " §7и §c" + Msg.num((Double)up[1]) + " молоточков§7 из города; технология «" + up[2] + "»",
                  pl -> this.upgradeArsenal(pl, t)
               )
            );
         }

         Ui.menu(p, "§cАрсенал " + t.name(), lines, null, b, 2);
      }
   }

   public void upgradeArsenal(Player p, Town t) {
      this.ctx.civ.requireUpgrade(this.ctx.civ.resident(p), t);
      int lv = this.arsenalLevel(t);
      if (lv >= 5) {
         throw Msg.fail("Арсенал уже 5 уровня.");
      } else {
         Object[] up = ARSENAL_UP[lv];
         double coins = (Double)up[0];
         double hammers = (Double)up[1];
         Civilization c = this.ctx.civ.civOf(t);
         TechTree.Tech tech = this.ctx.research.tree().find((String)up[2]);
         if (tech != null && (c == null || !c.hasTech(tech.id()))) {
            throw Msg.fail("Нужно исследование «" + tech.name() + "».");
         } else if (t.get(Town.Resource.HAMMERS) < hammers) {
            throw Msg.fail("Нужно " + Msg.num(hammers) + " молоточков в городе (накоплено " + Msg.num(t.get(Town.Resource.HAMMERS)) + ").");
         } else if (!t.withdraw(coins)) {
            throw Msg.fail("В казне нет " + Msg.coins(coins) + ".");
         } else {
            t.add(Town.Resource.HAMMERS, -hammers);
            t.upgrades().removeIf(u -> u.startsWith("arsenal:"));
            t.upgrades().add("arsenal:" + (lv + 1));
            this.ctx.townSvc.tell(t, "§aАрсенал улучшен до " + (lv + 1) + " уровня — новые товары у оружейника.");
         }
      }
   }

   public record Good(int level, Material item, int amount, double price, org.bukkit.potion.PotionType potion) {
      public Good(int level, Material item, int amount, double price) {
         this(level, item, amount, price, null);
      }

      /** Предмет товара; зелья — с типом зелья (ванильная длительность). */
      public ItemStack stack() {
         ItemStack st = new ItemStack(this.item, this.amount);
         if (this.potion != null) {
            st.editMeta(org.bukkit.inventory.meta.PotionMeta.class, m -> m.setBasePotionType(this.potion));
         }

         return st;
      }

      public String title() {
         if (this.potion == null) {
            return ShopService.itemName(this.item);
         }

         return switch (this.potion) {
            case SWIFTNESS -> "Зелье скорости I";
            case HEALING -> "Зелье исцеления I";
            case FIRE_RESISTANCE -> "Зелье огнестойкости";
            case STRONG_HEALING -> "Зелье исцеления II";
            default -> "Зелье";
         };
      }
   }

   public void openBlacksmith(Player p, StructureInstance si) {
      Town t = this.ctx.civ.town(si.town());
      if (t != null) {
         boolean lab = si.def().id().equals("military_lab");
         ItemStack hand = p.getInventory().getItemInMainHand();
         List<String> lines = new ArrayList<>();
         lines.add(t.isResident(p.getUniqueId()) ? "§aВы житель города — без пошлины." : "§7Пошлина для не-жителей: §f" + Msg.num(this.fee(t, "bsfee:")) + "%");
         double rc = this.repairCost(hand);
         lines.add(rc > 0.0 ? "§7Починка предмета в руке: §6" + Msg.coins(this.price(p, t, rc, "bsfee:")) : "§8В руке нечего чинить.");
         int n = this.enhCount(hand);
         if (n > 0) {
            lines.add("§7Заточек на предмете: §f+" + n + "§7 (бонус " + Msg.num(this.enhBonus(hand)) + ")");
         }

         ItemDef handDef = this.ctx.items.defOf(hand);
         ItemStack cat = handDef == null ? null : this.pickCatalyst(p, handDef);
         if (cat != null) {
            ItemDef cd = this.ctx.items.defOf(cat);
            boolean myth = mythic(this.catalystSpec(cat, handDef));
            lines.add("§7Будет потрачен: " + (myth ? "§6" : "§f") + cd.name() + (myth ? " §7(100%)" : ""));
         }

         Object[] job = this.smelting.get(p.getUniqueId());
         if (job != null) {
            lines.add(
               "§7Профплавка: §f"
                  + job[0]
                  + " жел. и "
                  + job[1]
                  + " зол. руды, "
                  + (
                     this.ctx.clock.now() >= (Long)job[2]
                        ? "§aготово"
                        : "ещё ~" + Msg.duration((long)(((Long)job[2] - this.ctx.clock.now()) / Math.max(0.001, this.ctx.clock.speed())))
                  )
            );
         }

         List<Ui.Button> b = new ArrayList<>();
         if (!lab) {
            b.add(new Ui.Button("§aПочинить предмет в руке", "§7Цена по таблице вики", rc > 0.0 ? pl -> this.repair(pl, t) : null));
            b.add(new Ui.Button("§6Профессиональная плавка", "§7Сдать всю руду из инвентаря: через 1,5 ч — 1,75 слитка с руды", pl -> this.smelt(pl, t)));
         }

         b.add(
            new Ui.Button(
               "§dЗаточить (катализатор из инвентаря)",
               lab ? "§7Военная лаборатория: атака выше +2, защита Т4" : "§7Кузница: атака до +2. При неудаче вещь ломается!",
               pl -> this.sharpen(pl, lab)
            )
         );
         Ui.menu(p, (lab ? "§5Военная лаборатория " : "§6Кузница ") + t.name(), lines, null, b, 1);
      }
   }

   public double repairCost(ItemStack st) {
      if (st != null && !st.getType().isAir() && st.getItemMeta() instanceof Damageable dm && dm.hasDamage()) {
         ItemDef d = this.ctx.items.defOf(st);
         if (d != null && d.armorClass() != null) {
            int tier = Math.max(1, Math.min(4, d.tier()));
            if (d.id().contains("sky")) {
               tier = 2;
            }

            if (d.id().contains("soul")) {
               tier = 4;
            }

            return ARMOR_REPAIR[tier];
         } else if (d != null && d.id().contains("dragon")) {
            return 25000.0;
         } else if (d != null && d.id().contains("remptri")) {
            return 12500.0;
         } else {
            Double v = TOOL_REPAIR.get(st.getType());
            if (v != null) {
               return v;
            } else {
               return d != null ? ARMOR_REPAIR[Math.max(1, Math.min(4, d.tier()))] / 4.0 : 500.0;
            }
         }
      } else {
         return 0.0;
      }
   }

   private void repair(Player p, Town t) {
      ItemStack hand = p.getInventory().getItemInMainHand();
      double cost = this.repairCost(hand);
      if (cost <= 0.0) {
         throw Msg.fail("Предмет в руке не повреждён.");
      }

      this.pay(p, t, this.price(p, t, cost, "bsfee:"));
      hand.editMeta(Damageable.class, dm -> dm.setDamage(0));
      p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0F, 1.0F);
      Msg.ok(p, "Предмет починен.");
   }

   private void smelt(Player p, Town t) {
      if (this.smelting.containsKey(p.getUniqueId())) {
         Object[] job = this.smelting.get(p.getUniqueId());
         if (this.ctx.clock.now() < (Long)job[2]) {
            throw Msg.fail("Прошлая плавка ещё идёт.");
         }

         this.collect(p);
      } else {
         int iron = this.take(p, Material.IRON_ORE) + this.take(p, Material.DEEPSLATE_IRON_ORE) + this.take(p, Material.RAW_IRON);
         int gold = this.take(p, Material.GOLD_ORE) + this.take(p, Material.DEEPSLATE_GOLD_ORE) + this.take(p, Material.RAW_GOLD);
         if (iron + gold == 0) {
            throw Msg.fail("В инвентаре нет железной или золотой руды.");
         }

         long ready = this.ctx.clock.now() + (long)(this.ctx.plugin.getConfig().getDouble("blacksmith.smelt-hours", 1.5) * 3600000.0);
         this.smelting.put(p.getUniqueId(), new Object[]{iron, gold, ready, t.name()});
         this.save();
         Msg.ok(
            p,
            "Руда сдана в кузницу: "
               + iron
               + " жел., "
               + gold
               + " зол. Готово через ~"
               + Msg.duration((long)((ready - this.ctx.clock.now()) / Math.max(0.001, this.ctx.clock.speed())))
               + " — заберите в кузнице."
         );
      }
   }

   private int take(Player p, Material m) {
      int n = 0;

      for (ItemStack st : p.getInventory().getContents()) {
         if (st != null && st.getType() == m && this.ctx.items.defOf(st) == null) {
            n += st.getAmount();
            st.setAmount(0);
         }
      }

      return n;
   }

   private void collect(Player p) {
      Object[] job = this.smelting.remove(p.getUniqueId());
      this.save();
      double k = this.ctx.plugin.getConfig().getDouble("blacksmith.smelt-yield", 1.75);
      int iron = (int)Math.floor(((Integer)job[0]).intValue() * k);
      int gold = (int)Math.floor(((Integer)job[1]).intValue() * k);
      HashMap<Integer, ItemStack> left = p.getInventory()
         .addItem(new ItemStack[]{new ItemStack(Material.IRON_INGOT, Math.max(0, iron)), new ItemStack(Material.GOLD_INGOT, Math.max(0, gold))});

      for (ItemStack st : left.values()) {
         p.getWorld().dropItemNaturally(p.getLocation(), st);
      }

      Msg.ok(p, "Профплавка: получено " + iron + " жел. и " + gold + " зол. слитков.");
   }

   public void minuteTick() {
      for (Entry<UUID, Object[]> e : this.smelting.entrySet()) {
         Object[] job = e.getValue();
         if (job.length <= 4 && this.ctx.clock.now() >= (Long)job[2]) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) {
               Msg.info(p, "§aПереплавка в кузнице готова — заберите слитки (ПКМ по табличке кузницы).");
            }

            e.setValue(new Object[]{job[0], job[1], job[2], job[3], true});
         }
      }
   }

   public int enhCount(ItemStack st) {
      return st != null && st.hasItemMeta()
         ? (Integer)st.getItemMeta().getPersistentDataContainer().getOrDefault(this.keyEnhN, PersistentDataType.INTEGER, 0)
         : 0;
   }

   public double enhBonus(ItemStack st) {
      return st != null && st.hasItemMeta()
         ? (Double)st.getItemMeta().getPersistentDataContainer().getOrDefault(this.keyEnh, PersistentDataType.DOUBLE, 0.0)
         : 0.0;
   }

   /** Строка лора «Заточка +N (урон/здоровье +X)» — заменяет прежнюю. */
   public static void setEnhLore(org.bukkit.inventory.meta.ItemMeta meta, boolean attack, int count, double bonus) {
      List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
      lore.removeIf(c -> PlainTextComponentSerializer.plainText().serialize(c).startsWith("Заточка +"));
      lore.add(
         Component.text("Заточка +" + count + " (" + (attack ? "урон" : "здоровье") + " +" + Msg.num(bonus) + ")", NamedTextColor.LIGHT_PURPLE)
            .decoration(TextDecoration.ITALIC, false)
      );
      meta.lore(lore);
   }

   /** Спецификация катализатора (компонент catalyst), если предмет — катализатор для target. */
   private Map<String, Object> catalystSpec(ItemStack st, ItemDef target) {
      ItemDef d = st == null ? null : this.ctx.items.defOf(st);
      if (d != null && d.components().get("catalyst") instanceof Map<?, ?> m && m.get("items") instanceof List<?> l && l.contains(target.id())) {
         Map<String, Object> mm = (Map<String, Object>)m;
         return mm;
      } else {
         return null;
      }
   }

   private static boolean mythic(Map<String, Object> spec) {
      return spec != null && Boolean.TRUE.equals(spec.get("mythic"));
   }

   /**
    * Катализатор, который потратит заточка: мифический во второй руке — он; иначе обычный из инвентаря,
    * а мифический — только если обычного нет.
    */
   public ItemStack pickCatalyst(Player p, ItemDef target) {
      ItemStack off = p.getInventory().getItemInOffHand();
      if (this.catalystSpec(off, target) != null) {
         return off;
      }

      ItemStack mythicSt = null;

      for (ItemStack st : p.getInventory().getStorageContents()) {
         Map<String, Object> spec = this.catalystSpec(st, target);
         if (spec != null) {
            if (!mythic(spec)) {
               return st;
            }

            if (mythicSt == null) {
               mythicSt = st;
            }
         }
      }

      return mythicSt;
   }

   /** Для тестов (/cvdev sharpen): заточка без кузницы с теми же правилами. */
   public void devSharpen(Player p, boolean lab) {
      this.sharpen(p, lab);
   }

   private void sharpen(Player p, boolean lab) {
      ItemStack hand = p.getInventory().getItemInMainHand();
      ItemDef target = this.ctx.items.defOf(hand);
      if (target == null) {
         throw Msg.fail("Возьмите в руку оружие или броню CivNext.");
      }

      ItemStack cat = this.pickCatalyst(p, target);
      Map<String, Object> spec = this.catalystSpec(cat, target);
      if (cat == null || spec == null) {
         throw Msg.fail("В инвентаре нет катализатора для «" + target.name() + "».");
      }

      boolean attack = "attack".equals(spec.get("type"));
      int n = this.enhCount(hand);
      // вики: заточек не больше +8 на предмет (катализатор при отказе не тратится)
      int maxSharpen = this.ctx.plugin.getConfig().getInt("blacksmith.max-sharpen", 8);
      if (n >= maxSharpen) {
         throw Msg.fail("«" + target.name() + "» уже заточен до +" + n + " — больше +" + maxSharpen + " на предмет нельзя.");
      }

      if (lab || attack && n < 2) {
         if (lab) {
            Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
            TechTree.Tech tech = this.ctx.research.tree().find("Технология будущего");
            if (tech != null && (c == null || !c.hasTech(tech.id()))) {
               throw Msg.fail("Без технологии «" + tech.name() + "» лаборатория не точит.");
            }

            if (!attack && target.tier() < 4) {
               throw Msg.fail("В лаборатории на защиту точится только броня Т4.");
            }
         }

         int tier = Math.max(1, Math.min(4, target.tier()));
         double luck = (Double)p.getPersistentDataContainer().getOrDefault(this.keyLuck, PersistentDataType.DOUBLE, 0.0);
         boolean mystic = mythic(spec);
         Town home = this.ctx.civ.townOf(this.ctx.civ.resident(p));
         double fortified = home == null
            ? 0.0
            : this.ctx.plugin.getConfig().getDouble("blacksmith.fortified-ammo-bonus", 5.0) * this.ctx.trade.buff(home, "fortified_ammo");
         double chance = mystic ? 100.0 : (attack ? 40 : 50) + fortified + luck - n / 3.0 * 21.428;
         cat.setAmount(cat.getAmount() - 1);
         double roll = ThreadLocalRandom.current().nextDouble() * 100.0;
         boolean ok = chance > 0.0 ? roll < chance : ThreadLocalRandom.current().nextInt(1000000) == 0;
         if (!ok) {
            hand.setAmount(0);
            p.getPersistentDataContainer().set(this.keyLuck, PersistentDataType.DOUBLE, Math.min(10.0, luck + tier * 0.1875));
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0F, 0.8F);
            Msg.err(p, "Заточка не удалась (шанс был " + Msg.num(Math.max(0.0, chance)) + "%) — предмет сломан.");
         } else {
            int count = n + 1;
            // атака: +amount урона за заточку; защита: +1 единица здоровья за каждую заточку (enh = число заточек)
            double amount = spec.get("amount") instanceof Number num ? num.doubleValue() : 1.0;
            double bonus = attack ? this.enhBonus(hand) + amount : count;
            hand.editMeta(meta -> {
               meta.getPersistentDataContainer().set(this.keyEnh, PersistentDataType.DOUBLE, bonus);
               meta.getPersistentDataContainer().set(this.keyEnhN, PersistentDataType.INTEGER, count);
               if (!attack) {
                  meta.getPersistentDataContainer().set(this.ctx.armorHealth.keyVersion(), PersistentDataType.INTEGER, ArmorHealthService.VERSION);
               }

               setEnhLore(meta, attack, count, bonus);
            });
            if (!mystic) {
               p.getPersistentDataContainer().set(this.keyLuck, PersistentDataType.DOUBLE, 0.0);
            }

            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0F, 1.4F);
            Msg.ok(p, "Заточка удалась: +" + count + (mystic ? " (мифическая заточка)." : " (шанс был " + Msg.num(Math.min(100.0, chance)) + "%)."));
         }
      } else {
         throw Msg.fail(attack ? "В Кузнице атаку точат до +2 — дальше в Военной лаборатории." : "Защиту точат в Военной лаборатории.");
      }
   }

   public void load() {
      this.smelting.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String k : y.getKeys(false)) {
            this.smelting
               .put(UUID.fromString(k), new Object[]{y.getInt(k + ".iron"), y.getInt(k + ".gold"), y.getLong(k + ".ready"), y.getString(k + ".town")});
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<UUID, Object[]> e : this.smelting.entrySet()) {
         y.set(e.getKey() + ".iron", e.getValue()[0]);
         y.set(e.getKey() + ".gold", e.getValue()[1]);
         y.set(e.getKey() + ".ready", e.getValue()[2]);
         y.set(e.getKey() + ".town", e.getValue()[3]);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("smelting.yml: " + e.getMessage());
      }
   }

   static {
      TOOL_REPAIR.put(Material.STONE_PICKAXE, 125.0);
      TOOL_REPAIR.put(Material.GOLDEN_PICKAXE, 750.0);
      TOOL_REPAIR.put(Material.IRON_PICKAXE, 1500.0);
      TOOL_REPAIR.put(Material.DIAMOND_PICKAXE, 4000.0);
      TOOL_REPAIR.put(Material.GOLDEN_AXE, 300.0);
      TOOL_REPAIR.put(Material.IRON_AXE, 600.0);
      TOOL_REPAIR.put(Material.DIAMOND_AXE, 1000.0);
      TOOL_REPAIR.put(Material.GOLDEN_SHOVEL, 150.0);
      TOOL_REPAIR.put(Material.IRON_SHOVEL, 300.0);
      TOOL_REPAIR.put(Material.DIAMOND_SHOVEL, 1000.0);
      TOOL_REPAIR.put(Material.GOLDEN_HOE, 300.0);
      TOOL_REPAIR.put(Material.IRON_HOE, 600.0);
      TOOL_REPAIR.put(Material.DIAMOND_HOE, 1000.0);
   }

   public record Food(Material item, double price, double upgradeCoins, double upgradeHammers, String tech) {
   }
}
