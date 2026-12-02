package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Аукцион игроков — отдельная площадка: игроки выставляют предметы за свою цену, покупатель платит продавцу
 * напрямую. Открывается командой /auction в любом месте (и кнопкой из окна Мирового рынка). Пошлина с продажи
 * сгорает (вывод монет из экономики). Серверный магазин с плавающими ценами — {@link WorldMarketService}.
 */
public final class MarketService {
   private static final int MAX_PER_PLAYER = 12;
   private static final int PAGE = 10;
   private final CivContext ctx;
   private final File file;
   private final Map<String, MarketService.Lot> lots = new LinkedHashMap<>();
   private long seq = 1L;

   public MarketService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "market.yml");
   }

   public void load() {
      this.lots.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         this.seq = Math.max(1L, y.getLong("seq", 1L));
         ConfigurationSection ls = y.getConfigurationSection("lots");
         if (ls != null) {
            for (String id : ls.getKeys(false)) {
               ConfigurationSection s = ls.getConfigurationSection(id);
               if (s != null) {
                  try {
                     ItemStack st = ItemStack.deserializeBytes(Base64.getDecoder().decode(s.getString("item", "")));
                     this.lots
                        .put(
                           id,
                           new MarketService.Lot(
                              id, UUID.fromString(s.getString("seller")), s.getString("seller-name", "?"), st, s.getDouble("price"), s.getLong("created")
                           )
                        );
                  } catch (RuntimeException e) {
                     this.ctx.plugin.getLogger().warning("market.yml: лот " + id + " пропущен — " + e.getMessage());
                  }
               }
            }
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("seq", this.seq);

      for (MarketService.Lot l : this.lots.values()) {
         String k = "lots." + l.id + ".";
         y.set(k + "seller", l.seller.toString());
         y.set(k + "seller-name", l.sellerName);
         y.set(k + "item", Base64.getEncoder().encodeToString(l.item.serializeAsBytes()));
         y.set(k + "price", l.price);
         y.set(k + "created", l.created);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("market.yml: " + e.getMessage());
      }
   }

   // ------------------------------------------------------------------ доступ

   /** Аукцион доступен везде; «via» — старое здание-посредник, больше не нужно (null). */
   public StructureInstance access(Player p) {
      return null;
   }

   /** Пошлина: у продавца с торговым ресурсом «Бартер» в городе — на 1% меньше. */
   private double feePct(StructureInstance si) {
      return this.ctx.plugin.getConfig().getDouble("market.fee-percent", 5.0);
   }

   private double feePct(UUID seller) {
      double base = this.feePct((StructureInstance)null);
      Town t = this.ctx.civ.townOf(this.ctx.civ.resident(seller));
      if (t != null && this.ctx.trade.buff(t, "barter") > 0) {
         base = Math.max(0.0, base - 1.0);
      }

      return base;
   }

   // ------------------------------------------------------------------ операции

   public MarketService.Lot sell(Player p, double price) {
      ItemStack hand = p.getInventory().getItemInMainHand();
      if (hand.getType().isAir()) {
         throw Msg.fail("Возьмите в руку предмет, который хотите выставить.");
      } else if (price < 1.0 || price > 1.0E9) {
         throw Msg.fail("Цена — от 1 до 1 000 000 000 монет.");
      } else if (this.countOf(p.getUniqueId()) >= MAX_PER_PLAYER) {
         throw Msg.fail("У вас уже " + MAX_PER_PLAYER + " лотов — снимите или дождитесь продажи.");
      } else {
         ItemStack st = hand.clone();
         p.getInventory().setItemInMainHand(null);
         MarketService.Lot l = new MarketService.Lot("l" + this.seq++, p.getUniqueId(), p.getName(), st, Math.floor(price), System.currentTimeMillis());
         this.lots.put(l.id, l);
         this.save();
         return l;
      }
   }

   public void buy(Player p, StructureInstance via, String lotId) {
      MarketService.Lot l = this.lots.get(lotId);
      if (l == null) {
         throw Msg.fail("Лот уже продан или снят.");
      } else if (l.seller.equals(p.getUniqueId())) {
         throw Msg.fail("Это ваш собственный лот — снимите его через «Мои лоты».");
      } else {
         Resident buyer = this.ctx.civ.resident(p);
         if (!buyer.has(l.price)) {
            throw Msg.fail("Не хватает монет: нужно " + Msg.coins(l.price) + ", у вас " + Msg.coins(buyer.coins()) + ".");
         } else if (p.getInventory().firstEmpty() < 0) {
            throw Msg.fail("В инвентаре нет места.");
         } else {
            buyer.withdraw(l.price);
            // пошлина сгорает — аукцион выводит монеты из экономики
            double fee = Math.floor(l.price * this.feePct(l.seller) / 100.0);
            Resident seller = this.ctx.civ.resident(l.seller);
            seller.deposit(l.price - fee);

            this.lots.remove(l.id);
            this.save();
            p.getInventory().addItem(l.item.clone());
            Player sp = Bukkit.getPlayer(l.seller);
            if (sp != null) {
               Msg.ok(sp, "Аукцион: ваш лот «" + name(l.item) + "» купил " + p.getName() + " за " + Msg.coins(l.price) + " (пошлина " + Msg.coins(fee) + ").");
            }

            Msg.ok(p, "Куплено: «" + name(l.item) + "» за " + Msg.coins(l.price) + ".");
         }
      }
   }

   public void cancel(Player p, String lotId) {
      MarketService.Lot l = this.lots.get(lotId);
      if (l == null) {
         throw Msg.fail("Лот уже продан или снят.");
      } else if (!l.seller.equals(p.getUniqueId()) && !p.hasPermission("civnext.bypass")) {
         throw Msg.fail("Это не ваш лот.");
      } else if (p.getInventory().firstEmpty() < 0) {
         throw Msg.fail("В инвентаре нет места, чтобы вернуть предмет.");
      } else {
         this.lots.remove(l.id);
         this.save();
         p.getInventory().addItem(l.item.clone());
         Msg.ok(p, "Лот «" + name(l.item) + "» снят, предмет возвращён.");
      }
   }

   private int countOf(UUID id) {
      int n = 0;

      for (MarketService.Lot l : this.lots.values()) {
         if (l.seller.equals(id)) {
            n++;
         }
      }

      return n;
   }

   public static String name(ItemStack st) {
      ItemMeta m = st.getItemMeta();
      String base;
      if (m != null && m.hasDisplayName()) {
         base = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().serialize(m.displayName());
      } else {
         String[] parts = st.getType().name().toLowerCase(Locale.ROOT).split("_");
         StringBuilder sb = new StringBuilder();

         for (String x : parts) {
            if (sb.length() > 0) {
               sb.append(' ');
            }

            sb.append(Character.toUpperCase(x.charAt(0))).append(x.substring(1));
         }

         base = sb.toString();
      }

      return st.getAmount() > 1 ? base + " ×" + st.getAmount() : base;
   }

   // ------------------------------------------------------------------ GUI

   public void open(Player p) {
      this.open(p, null, 0, "");
   }

   public void open(Player p, StructureInstance via) {
      this.open(p, via, 0, "");
   }

   public void open(Player p, StructureInstance via, int page, String filter) {
      Resident me = this.ctx.civ.resident(p);
      List<MarketService.Lot> all = new ArrayList<>(this.lots.values());
      String f = filter == null ? "" : filter.toLowerCase(Locale.ROOT).trim();
      if (!f.isEmpty()) {
         all.removeIf(l -> !name(l.item).toLowerCase(Locale.ROOT).contains(f) && !l.item.getType().name().toLowerCase(Locale.ROOT).contains(f));
      }

      all.sort(Comparator.comparingLong((MarketService.Lot l) -> l.created).reversed());
      int pages = Math.max(1, (all.size() + PAGE - 1) / PAGE);
      int pg = Math.max(0, Math.min(page, pages - 1));
      Screen s = new Screen("§6Аукцион").columns(2).width(440);
      s.card(
         Material.GOLD_INGOT,
         "§6§lАукцион игроков",
         List.of(
            "§7Лотов: §f" + all.size() + "§7 · страница §f" + (pg + 1) + "/" + pages,
            "§7Пошлина с продажи: §f" + Msg.num(this.feePct(via)) + "%§7 (сгорает)",
            "§7Ваши монеты: §6" + Msg.coins(me.coins()),
            f.isEmpty() ? "§8Купленное попадает в инвентарь; продавец получает деньги сразу, даже офлайн." : "§7Фильтр: §f" + f
         )
      );
      if (all.isEmpty()) {
         s.text("§7Пока никто ничего не выставил. Возьмите предмет в руку и нажмите «Выставить».");
      }

      for (int i = pg * PAGE; i < Math.min(all.size(), (pg + 1) * PAGE); i++) {
         MarketService.Lot l = all.get(i);
         boolean mine = l.seller.equals(p.getUniqueId());
         s.card(l.item.clone(), (mine ? "§e" : "§f") + name(l.item), List.of("§6" + Msg.coins(l.price) + " §7· продавец §f" + l.sellerName, mine ? "§8ваш лот" : "§aКупить — кнопка ниже"));
         if (mine) {
            s.button(Material.BARRIER, "Снять: " + name(l.item), "§7Вернуть предмет себе", x -> {
               this.cancel(x, l.id);
               this.open(x, via, pg, f);
            });
         } else {
            s.button(
               Material.EMERALD,
               "Купить за " + Msg.coins(l.price),
               "§7" + name(l.item) + " §8(" + l.sellerName + ")",
               x -> Ui.confirm(x, "§6Купить «" + name(l.item) + "»?", List.of("§7Цена: §6" + Msg.coins(l.price), "§7Продавец: §f" + l.sellerName), "Купить", z -> {
                  this.buy(z, via, l.id);
                  this.open(z, via, pg, f);
               })
            );
         }
      }

      if (pg > 0) {
         s.button(Material.ARROW, "◀ Страница " + pg, x -> this.open(x, via, pg - 1, f));
      }

      if (pg < pages - 1) {
         s.button(Material.ARROW, "Страница " + (pg + 2) + " ▶", x -> this.open(x, via, pg + 1, f));
      }

      s.button(Material.CHEST, "Выставить предмет из руки", "§7Указать цену и выставить то, что в главной руке", x -> this.openSell(x, via));
      s.button(Material.WRITABLE_BOOK, "Мои лоты (" + this.countOf(p.getUniqueId()) + ")", x -> this.openMine(x, via));
      s.button(Material.SPYGLASS, "Поиск", "§7Фильтр по названию предмета", x -> Ui.input(x, "§6Поиск по аукциону", List.of("§7Введите часть названия предмета (пусто — сброс)."), "Название", f, 32, (z, v) -> this.open(z, via, 0, v)));
      s.show(p);
   }

   private void openSell(Player p, StructureInstance via) {
      ItemStack hand = p.getInventory().getItemInMainHand();
      if (hand.getType().isAir()) {
         Msg.err(p, "Возьмите в руку предмет, который хотите выставить.");
         this.open(p, via);
      } else {
         Screen s = new Screen("§6Выставить на аукцион").columns(1).width(360);
         s.card(hand.clone(), "§f" + name(hand), List.of("§7Предмет заберётся из руки и вернётся при снятии лота.", "§7Пошлина при продаже: §f" + Msg.num(this.feePct(via)) + "%"));
         s.field("price", "Цена за лот (монет)", "1000", 10);
         s.submit(Material.EMERALD, "Выставить", (x, a) -> {
            double price;
            try {
               price = Double.parseDouble(a.text("price").replace(" ", "").replace(",", "."));
            } catch (RuntimeException e) {
               throw Msg.fail("Цена — число.");
            }

            MarketService.Lot l = this.sell(x, price);
            Msg.ok(x, "Лот «" + name(l.item) + "» выставлен за " + Msg.coins(l.price) + ".");
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.open(x, via));
         });
         s.back("Аукцион", x -> this.open(x, via));
         s.show(p);
      }
   }

   private void openMine(Player p, StructureInstance via) {
      Screen s = new Screen("§6Мои лоты").columns(2).width(400);
      int n = 0;

      for (MarketService.Lot l : this.lots.values()) {
         if (l.seller.equals(p.getUniqueId())) {
            n++;
            s.card(l.item.clone(), "§f" + name(l.item), List.of("§6" + Msg.coins(l.price)));
            s.button(Material.BARRIER, "Снять: " + name(l.item), x -> {
               this.cancel(x, l.id);
               this.openMine(x, via);
            });
         }
      }

      if (n == 0) {
         s.text("§7У вас нет лотов. Возьмите предмет в руку и нажмите «Выставить» на аукционе.");
      }

      s.back("Аукцион", x -> this.open(x, via));
      s.show(p);
   }

   // ------------------------------------------------------------------ команда

   public void command(Player p, String[] a) {
      String op = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT);
      switch (op) {
         case "menu":
         case "open":
         case "list": {
            this.open(p, this.access(p));
            break;
         }
         case "sell": {
            if (a.length < 2) {
               throw Msg.fail("/auction sell <цена> — выставить предмет из руки");
            }

            this.access(p);
            MarketService.Lot l = this.sell(p, Double.parseDouble(a[1].replace(",", ".")));
            Msg.ok(p, "Лот «" + name(l.item) + "» выставлен за " + Msg.coins(l.price) + ".");
            break;
         }
         case "buy": {
            if (a.length < 2) {
               throw Msg.fail("/auction buy <id лота>");
            }

            this.buy(p, this.access(p), a[1]);
            break;
         }
         case "my": {
            this.openMine(p, this.access(p));
            break;
         }
         case "cancel": {
            if (a.length < 2) {
               throw Msg.fail("/auction cancel <id лота>");
            }

            this.cancel(p, a[1]);
            break;
         }
         case "help":
         default: {
            Ui.notice(
               p,
               "§6Аукцион игроков",
               List.of(
                  "§f/auction§7 — открыть аукцион (в любом месте).",
                  "§f/auction sell <цена>§7 — выставить предмет из руки.",
                  "§f/auction my§7 — мои лоты; §f/auction cancel <id>§7 — снять лот.",
                  "§7Пошлина §f" + Msg.num(this.ctx.plugin.getConfig().getDouble("market.fee-percent", 5.0)) + "%§7 сгорает (−1% продавцам с ресурсом «Бартер»)."
               ),
               null
            );
         }
      }
   }

   public int count() {
      return this.lots.size();
   }

   public static final class Lot {
      final String id;
      final UUID seller;
      final String sellerName;
      final ItemStack item;
      final double price;
      final long created;

      Lot(String id, UUID seller, String sellerName, ItemStack item, double price, long created) {
         this.id = id;
         this.seller = seller;
         this.sellerName = sellerName;
         this.item = item;
         this.price = price;
         this.created = created;
      }

      public String id() {
         return this.id;
      }
   }
}
