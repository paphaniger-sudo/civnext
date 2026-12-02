package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class BankService {
   /** Технология, нужная для уровня банка (2..10), или null. */
   public static String requiredTech(int level) {
      return level >= 1 && level <= LEVELS.length ? LEVELS[level - 1].tech() : null;
   }

   private static final BankService.Level[] LEVELS = new BankService.Level[]{
      new BankService.Level(0.4, 0.0, 0.0, null),
      // технологии уровней — по вики «Дерево улучшений»: 2 — Письменность, 4 — Монархия
      new BankService.Level(0.5, 4000.0, 400.0, "tech_writing"),
      new BankService.Level(0.6, 6000.0, 600.0, "tech_code_of_laws"),
      new BankService.Level(0.7, 12000.0, 1200.0, "tech_monarchy"),
      new BankService.Level(0.8, 14000.0, 1400.0, "tech_currency"),
      new BankService.Level(0.9, 16000.0, 1600.0, "tech_economics"),
      new BankService.Level(1.0, 18000.0, 1800.0, "tech_nationalism"),
      new BankService.Level(1.2, 20000.0, 2000.0, "tech_machinery"),
      new BankService.Level(1.5, 22000.0, 2200.0, "tech_scientific_method"),
      new BankService.Level(2.0, 24000.0, 2400.0, "tech_innovation")
   };
   private static final BankService.Interest[] INTEREST = new BankService.Interest[]{
      new BankService.Interest(0.0075, 2000.0, 200.0, "tech_code_of_laws"),
      new BankService.Interest(0.01, 4000.0, 400.0, "tech_currency"),
      new BankService.Interest(0.015, 8000.0, 800.0, "tech_nationalism"),
      new BankService.Interest(0.025, 16000.0, 1600.0, "tech_innovation")
   };
   private final CivContext ctx;
   private static final Map<Material, String> ORES = new LinkedHashMap<>();

   public BankService(CivContext ctx) {
      this.ctx = ctx;
   }

   private int level(Town t, String prefix, int def) {
      int lv = def;

      for (String u : t.upgrades()) {
         if (u.startsWith(prefix)) {
            lv = Math.max(lv, Integer.parseInt(u.substring(prefix.length())));
         }
      }

      return lv;
   }

   public int bankLevel(Town t) {
      return this.level(t, "bank:", 1);
   }

   public int interestLevel(Town t) {
      return this.level(t, "bankint:", 0);
   }

   public double fee(Town t) {
      for (String u : t.upgrades()) {
         if (u.startsWith("bankfee:")) {
            return Double.parseDouble(u.substring(8));
         }
      }

      return 5.0;
   }

   private void set(Town t, String prefix, int lv) {
      t.upgrades().removeIf(u -> u.startsWith(prefix));
      t.upgrades().add(prefix + lv);
   }

   public double rate(Town t) {
      return LEVELS[Math.min(LEVELS.length, this.bankLevel(t)) - 1].rate()
         * (1.0 + 0.05 * this.ctx.trade.buff(t, "barter"))
         * (1.0 + this.ctx.talents.value(this.ctx.civ.civOf(t), 4, 2, 0.125))
         * this.ctx.events.factor("bank");
   }

   private double base(String key) {
      return this.ctx.plugin.getConfig().getDouble("economy.ore-rates." + key, 0.0);
   }

   private static String ru(String key) {
      return switch (key) {
         case "iron" -> "Железо";
         case "gold" -> "Золото";
         case "diamond" -> "Алмазы";
         default -> "Изумруды";
      };
   }

   private int count(Player p, Material m) {
      int n = 0;

      for (ItemStack st : p.getInventory().getContents()) {
         if (st != null && st.getType() == m && this.ctx.items.defOf(st) == null) {
            n += st.getAmount();
         }
      }

      return n;
   }

   private void take(Player p, Material m, int amount) {
      int left = amount;
      ItemStack[] c = p.getInventory().getContents();

      for (int i = 0; i < c.length && left > 0; i++) {
         ItemStack st = c[i];
         if (st != null && st.getType() == m && this.ctx.items.defOf(st) == null) {
            int t = Math.min(left, st.getAmount());
            st.setAmount(st.getAmount() - t);
            left -= t;
            p.getInventory().setItem(i, st.getAmount() <= 0 ? null : st);
         }
      }
   }

   public double sell(Player p, Town t, Map<Material, Integer> amounts) {
      return this.sellAt(p, t, amounts, this.rate(t), t.isResident(p.getUniqueId()) ? 0.0 : this.fee(t));
   }

   private double sellAt(Player p, Town feeTo, Map<Material, Integer> amounts, double rate, double feePct) {
      Resident r = this.ctx.civ.resident(p);
      double gross = 0.0;

      for (Entry<Material, Integer> e : amounts.entrySet()) {
         int n = Math.min(e.getValue(), this.count(p, e.getKey()));
         if (n > 0) {
            gross += n * this.base(ORES.get(e.getKey())) * rate;
         }
      }

      if (gross <= 0.0) {
         throw Msg.fail("Нечего продавать: выберите количество.");
      }

      Town t = feeTo;
      double feeAmount = feePct <= 0.0 ? 0.0 : Math.floor(gross * feePct / 100.0);

      for (Entry<Material, Integer> e : amounts.entrySet()) {
         int n = Math.min(e.getValue(), this.count(p, e.getKey()));
         if (n > 0) {
            this.take(p, e.getKey(), n);
         }
      }

      double pay = Math.floor(gross - feeAmount);
      r.deposit(pay);
      if (feeAmount > 0.0 && t != null) {
         t.add(Town.Resource.COINS, feeAmount);
      }

      return pay;
   }

   // ------------------------------------------------------------------ Всемирный банк (чудо)

   private static final double[] WORLD_BANK_UPGRADE = new double[]{0.0, 500000.0, 1000000.0, 2000000.0, 4000000.0};

   public int worldBankLevel(StructureInstance si) {
      return Math.max(1, Math.min(5, si.level()));
   }

   /** Курс Всемирного банка: 200% на 1 уровне, +50% за уровень, 400% на 5-м. */
   public double worldBankRate(StructureInstance si) {
      return (2.0 + 0.5 * (this.worldBankLevel(si) - 1)) * this.ctx.events.factor("bank");
   }

   public boolean ownsWorldBank(Player p, StructureInstance si) {
      Town t = this.ctx.civ.town(si.town());
      Civilization owner = t == null ? null : this.ctx.civ.civOf(t);
      return owner != null && owner == this.ctx.civ.civOf(this.ctx.civ.resident(p));
   }

   public void openWorldBank(Player p, StructureInstance si) {
      Resident me = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.town(si.town());
      boolean own = this.ownsWorldBank(p, si);
      double feePct = own ? 0.0 : this.ctx.plugin.getConfig().getDouble("economy.world-bank-fee", 10.0);
      double rate = this.worldBankRate(si);
      int lv = this.worldBankLevel(si);
      Screen s = new Screen("§6Всемирный банк").columns(2).width(360);
      s.card(
         Material.NETHERITE_INGOT,
         "§6§lКурс " + Math.round(rate * 100.0) + "%  §7(уровень " + lv + " из 5)",
         "§7Всемирный банк меняет слитки по курсу " + Math.round(rate * 100.0) + "% от цены — в " + Msg.num(rate / Math.max(0.1, LEVELS[0].rate())) + " раз выгоднее базового банка.",
         own ? "§aВы участник цивилизации-владельца — без пошлины." : "§7Пошлина для гостей §f" + Msg.num(feePct) + "%§7 уходит в казну города " + (t == null ? "" : t.name()) + ".",
         "§7Ваши деньги: §6" + Msg.coins(me.coins())
      );
      boolean any = false;

      for (Entry<Material, String> e : ORES.entrySet()) {
         int have = this.count(p, e.getKey());
         double unit = this.base(e.getValue()) * rate * (1.0 - feePct / 100.0);
         s.text("§f" + ru(e.getValue()) + "§7: у вас §f" + have + "§7, курс §6" + Msg.num(Math.floor(unit)) + "§7 монет за штуку");
         if (have > 0) {
            any = true;
            s.slider("q_" + e.getValue(), "Продать: " + ru(e.getValue()), 0.0, have, 1.0, 0.0);
         }
      }

      if (any) {
         s.submit(Material.EMERALD, "§a\ud83d\udcb1 Продать выбранное", "§7По курсу Всемирного банка.", (x, a) -> {
            Map<Material, Integer> am = new LinkedHashMap<>();

            for (Entry<Material, String> ex : ORES.entrySet()) {
               am.put(ex.getKey(), (int)a.num("q_" + ex.getValue()));
            }

            double pay = this.sellAt(x, t, am, rate, feePct);
            Msg.ok(x, "Обмен выполнен: получено " + Msg.coins(pay) + ".");
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openWorldBank(x, si));
         });
         s.button(Material.CHEST, "§a\ud83d\udcb1 Продать всё", "§7Все слитки, алмазы и изумруды из инвентаря.", x -> {
            Map<Material, Integer> am = new LinkedHashMap<>();

            for (Material m : ORES.keySet()) {
               am.put(m, this.count(x, m));
            }

            double pay = this.sellAt(x, t, am, rate, feePct);
            Msg.ok(x, "Обмен выполнен: получено " + Msg.coins(pay) + ".");
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openWorldBank(x, si));
         });
      } else {
         s.text("", "§7В инвентаре нет ни железных, ни золотых слитков, ни алмазов, ни изумрудов.");
      }

      Civilization civ = t == null ? null : this.ctx.civ.civOf(t);
      if (own && civ != null && civ.canManage(p.getUniqueId())) {
         if (lv < 5) {
            double cost = WORLD_BANK_UPGRADE[lv];
            s.button(
               Material.ANVIL,
               "§d⬆ Уровень " + (lv + 1) + ": курс " + Math.round((2.0 + 0.5 * lv) * 100.0) + "%",
               "§7Из казны цивилизации: §6" + Msg.coins(cost) + "\n§7Казна: §6" + Msg.coins(civ.treasury()),
               x -> {
                  if (!civ.withdraw(cost)) {
                     throw Msg.fail("В казне цивилизации нет " + Msg.coins(cost) + ".");
                  } else {
                     si.setProgress(lv + 1, 0);
                     this.ctx.townSvc.tellCiv(civ, "§6Всемирный банк улучшен до уровня " + (lv + 1) + ": курс " + Math.round(this.worldBankRate(si) * 100.0) + "%.");
                     Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openWorldBank(x, si));
                  }
               }
            );
         } else {
            s.text("§aВсемирный банк максимального уровня (400%).");
         }
      }

      s.show(p);
   }

   public void openBank(Player p, Town t) {
      Resident me = this.ctx.civ.resident(p);
      boolean manage = this.ctx.civ.canUpgrade(me, t);
      boolean resident = t.isResident(p.getUniqueId());
      Screen s = new Screen("§6Банк · " + t.name()).columns(2).width(340);
      s.card(
         Material.GOLD_INGOT,
         "§6Курс обмена " + Math.round(this.rate(t) * 100.0) + "%  (уровень банка " + this.bankLevel(t) + " из 10)",
         "§7Столько процентов от цены слитка вы получаете монетами.",
         resident ? "§aВы житель города — без пошлины." : "§7Пошлина для не-жителей §f" + Msg.num(this.fee(t)) + "%§7 уходит в казну города.",
         "§7Ваши деньги: §6" + Msg.coins(me.coins())
      );
      boolean any = false;

      for (Entry<Material, String> e : ORES.entrySet()) {
         int have = this.count(p, e.getKey());
         double unit = this.base(e.getValue()) * this.rate(t) * (resident ? 1.0 : 1.0 - this.fee(t) / 100.0);
         s.text("§f" + ru(e.getValue()) + "§7: у вас §f" + have + "§7, курс §6" + Msg.num(Math.floor(unit)) + "§7 монет за штуку");
         if (have > 0) {
            any = true;
            s.slider("q_" + e.getValue(), "Продать: " + ru(e.getValue()), 0.0, have, 1.0, 0.0);
         }
      }

      if (any) {
         s.submit(Material.EMERALD, "§a\ud83d\udcb1 Продать выбранное", "§7По курсу банка.", (x, a) -> {
            Map<Material, Integer> am = new LinkedHashMap<>();

            for (Entry<Material, String> ex : ORES.entrySet()) {
               am.put(ex.getKey(), (int)a.num("q_" + ex.getValue()));
            }

            double pay = this.sell(x, t, am);
            Msg.ok(x, "Обмен выполнен: получено " + Msg.coins(pay) + ".");
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openBank(x, t));
         });
         s.button(Material.CHEST, "§a\ud83d\udcb1 Продать всё", "§7Все железо, золото, алмазы и изумруды из инвентаря.", x -> {
            Map<Material, Integer> am = new LinkedHashMap<>();

            for (Material m : ORES.keySet()) {
               am.put(m, this.count(x, m));
            }

            double pay = this.sell(x, t, am);
            Msg.ok(x, "Обмен выполнен: получено " + Msg.coins(pay) + ".");
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openBank(x, t));
         });
      } else {
         s.text("", "§7В инвентаре нет ни железных, ни золотых слитков, ни алмазов, ни изумрудов.");
      }

      if (manage) {
         s.button(Material.WRITABLE_BOOK, "§6⚙ Управление банком", "§7Курс, проценты, пошлина.", x -> this.manage(x, t));
      }

      s.show(p);
   }

   private void manage(Player p, Town t) {
      Civilization civ = this.ctx.civ.civOf(t);
      int lv = this.bankLevel(t);
      int il = this.interestLevel(t);
      Screen s = new Screen("§6Управление банком").columns(1).width(340);
      s.text(
         "§7Казна города: §6" + Msg.coins(t.treasury()) + "§7 · молоточков накоплено: §c" + Msg.num(t.get(Town.Resource.HAMMERS)),
         "§7Проценты (налогообложение): " + (il == 0 ? "§8не куплено" : "§a" + Msg.num(INTEREST[il - 1].rate() * 100.0) + "% от казны в сутки")
      );
      if (lv < LEVELS.length) {
         BankService.Level nx = LEVELS[lv];
         boolean techOk = civ != null && civ.hasTech(nx.tech());
         s.button(
            Material.ANVIL,
            "§d⬆ Курс до " + Math.round(nx.rate() * 100.0) + "% (ур. " + (lv + 1) + ")",
            "§7Цена §6"
               + Msg.coins(nx.cost())
               + "§7 + §c"
               + Msg.num(nx.hammers())
               + " молоточков\n"
               + (techOk ? "§aТехнология изучена" : "§cНужна «" + this.ctx.research.name(nx.tech()) + "»"),
            x -> this.upgrade(x, t, "bank:", lv + 1, nx.cost(), nx.hammers(), nx.tech())
         );
      } else {
         s.text("§aКурс банка максимальный (200%).");
      }

      if (il < INTEREST.length) {
         BankService.Interest nx = INTEREST[il];
         boolean techOk = civ != null && civ.hasTech(nx.tech());
         s.button(
            Material.GOLD_BLOCK,
            "§6⬆ Налогообложение " + (il + 1) + ": " + Msg.num(nx.rate() * 100.0) + "% в сутки",
            "§7Цена §6"
               + Msg.coins(nx.cost())
               + "§7 + §c"
               + Msg.num(nx.hammers())
               + " молоточков\n"
               + (techOk ? "§aТехнология изучена" : "§cНужна «" + this.ctx.research.name(nx.tech()) + "»"),
            x -> this.upgrade(x, t, "bankint:", il + 1, nx.cost(), nx.hammers(), nx.tech())
         );
      }

      s.submit(
         Material.NAME_TAG,
         "§7Пошлина для не-жителей",
         "§7Сейчас " + Msg.num(this.fee(t)) + "% (5–15%)",
         (x, a) -> new Screen("§7Пошлина банка")
            .slider("fee", "Пошлина, %", 5.0, 15.0, 1.0, this.fee(t))
            .submit(Material.LIME_DYE, "§aСохранить", (pl, aa) -> {
               t.upgrades().removeIf(u -> u.startsWith("bankfee:"));
               t.upgrades().add("bankfee:" + (long)aa.num("fee"));
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.manage(pl, t));
            })
            .back("К управлению", pl -> this.manage(pl, t))
            .show(x)
      );
      s.back("К банку", x -> this.openBank(x, t)).show(p);
   }

   // ------------------------------------------------------------------ для каталога улучшений (/t upgrade)

   public TownUpgrades.Next nextBank(Town t) {
      int lv = this.bankLevel(t);
      if (lv >= LEVELS.length) {
         return null;
      }

      BankService.Level nx = LEVELS[lv];
      return new TownUpgrades.Next(lv + 1, LEVELS.length, "курс " + Math.round(nx.rate() * 100.0) + "%", nx.cost(), nx.hammers(), nx.tech());
   }

   public TownUpgrades.Next nextInterest(Town t) {
      int il = this.interestLevel(t);
      if (il >= INTEREST.length) {
         return null;
      }

      BankService.Interest nx = INTEREST[il];
      return new TownUpgrades.Next(il + 1, INTEREST.length, Msg.num(nx.rate() * 100.0) + "% от казны в сутки", nx.cost(), nx.hammers(), nx.tech());
   }

   /** Курс уровня банка без баффов. */
   public double rateNoBuffs(Town t) {
      return LEVELS[Math.min(LEVELS.length, this.bankLevel(t)) - 1].rate();
   }

   public void buyBank(Player p, Town t) {
      TownUpgrades.Next nx = this.nextBank(t);
      if (nx == null) {
         throw Msg.fail("Банк уже максимального уровня.");
      }

      this.doUpgrade(t, "bank:", nx.level(), nx.coins(), nx.hammers(), nx.tech());
   }

   public void buyInterest(Player p, Town t) {
      TownUpgrades.Next nx = this.nextInterest(t);
      if (nx == null) {
         throw Msg.fail("Налогообложение уже максимального уровня.");
      }

      this.doUpgrade(t, "bankint:", nx.level(), nx.coins(), nx.hammers(), nx.tech());
   }

   private void upgrade(Player p, Town t, String prefix, int newLevel, double cost, double hammers, String tech) {
      this.doUpgrade(t, prefix, newLevel, cost, hammers, tech);
      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.manage(p, t));
   }

   private void doUpgrade(Town t, String prefix, int newLevel, double cost, double hammers, String tech) {
      Civilization civ = this.ctx.civ.civOf(t);
      if (civ != null && civ.hasTech(tech)) {
         if (t.get(Town.Resource.HAMMERS) < hammers) {
            throw Msg.fail("Нужно " + Msg.num(hammers) + " накопленных молоточков.");
         }

         if (!t.withdraw(cost)) {
            throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
         }

         t.add(Town.Resource.HAMMERS, -hammers);
         this.set(t, prefix, newLevel);
         this.ctx
            .townSvc
            .tell(
               t,
               "§6Банк улучшен ("
                  + (
                     prefix.equals("bank:")
                        ? "курс " + Math.round(LEVELS[newLevel - 1].rate() * 100.0) + "%"
                        : "проценты " + Msg.num(INTEREST[newLevel - 1].rate() * 100.0) + "%"
                  )
                  + ")."
            );
      } else {
         throw Msg.fail("Нужно исследование «" + this.ctx.research.name(tech) + "».");
      }
   }

   public double dailyInterest(Town t) {
      int il = this.interestLevel(t);
      if (il <= 0) {
         return 0.0;
      }

      boolean hasBank = this.ctx.structures.values().stream().anyMatch(s -> s.town().equalsIgnoreCase(t.name()) && s.def().id().equals("bank"));
      if (hasBank && !(t.treasury() <= 0.0)) {
         boolean market = this.ctx.structures.values().stream().anyMatch(s -> s.town().equalsIgnoreCase(t.name()) && s.def().id().equals("market"));
         double gain = Math.floor(t.treasury() * INTEREST[il - 1].rate() * (market ? 1.05 : 1.0) * this.ctx.wonders.bankMult(this.ctx.civ.civOf(t)));
         if (gain > 0.0) {
            t.add(Town.Resource.COINS, gain);
            this.ctx.townSvc.tell(t, "§6Банк начислил проценты: " + Msg.coins(gain) + ".");
         }

         return gain;
      } else {
         return 0.0;
      }
   }

   static {
      ORES.put(Material.IRON_INGOT, "iron");
      ORES.put(Material.GOLD_INGOT, "gold");
      ORES.put(Material.DIAMOND, "diamond");
      ORES.put(Material.EMERALD, "emerald");
   }

   private record Interest(double rate, double cost, double hammers, String tech) {
   }

   private record Level(double rate, double cost, double hammers, String tech) {
   }
}
