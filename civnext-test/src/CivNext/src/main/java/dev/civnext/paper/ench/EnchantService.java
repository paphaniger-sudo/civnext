package dev.civnext.paper.ench;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class EnchantService implements Listener {
   private final CivContext ctx;
   private final NamespacedKey tagKey;
   private final Map<String, EnchantService.Ench> library = new LinkedHashMap<>();
   private final Map<String, List<EnchantService.Ench>> wonders = new LinkedHashMap<>();
   private final List<EnchantService.LevelUp> levels = new ArrayList<>();
   private int maxActive = 4;
   private double discount = 0.5;
   private double defaultFee = 5.0;
   private final Map<UUID, Long> rootCooldown = new HashMap<>();

   public EnchantService(CivContext ctx) {
      this.ctx = ctx;
      this.tagKey = new NamespacedKey(ctx.plugin, "ench");
   }

   public void load() {
      this.library.clear();
      this.wonders.clear();
      this.levels.clear();
      InputStream res = this.ctx.plugin.getResource("enchants.yml");
      if (res != null) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
         ConfigurationSection lib = y.getConfigurationSection("library");
         this.maxActive = lib.getInt("max-active", 4);
         this.discount = lib.getDouble("shopping-center-discount", 0.5);
         this.defaultFee = lib.getDouble("default-fee", 5.0);

         for (Map<?, ?> m : lib.getMapList("levels")) {
            this.levels
               .add(
                  new EnchantService.LevelUp(
                     ((Number)m.get("level")).intValue(),
                     ((Number)m.get("cost")).doubleValue(),
                     ((Number)m.get("hammers")).doubleValue(),
                     String.valueOf(m.get("tech"))
                  )
               );
         }

         ConfigurationSection en = lib.getConfigurationSection("enchants");

         for (String id : en.getKeys(false)) {
            this.library.put(id, parse(id, en.getConfigurationSection(id)));
         }

         ConfigurationSection w = y.getConfigurationSection("wonders");
         if (w != null) {
            for (String wid : w.getKeys(false)) {
               List<EnchantService.Ench> list = new ArrayList<>();

               for (Map<?, ?> m : w.getMapList(wid)) {
                  list.add(
                     new EnchantService.Ench(
                        String.valueOf(m.get("id")),
                        String.valueOf(m.get("name")),
                        String.valueOf(m.get("kind")),
                        String.valueOf(m.get("enchant")),
                        ((Number)m.get("level")).intValue(),
                        (List<String>)m.get("applies"),
                        0,
                        0.0,
                        ((Number)m.get("price")).doubleValue()
                     )
                  );
               }

               this.wonders.put(wid, list);
            }
         }
      }
   }

   private static EnchantService.Ench parse(String id, ConfigurationSection s) {
      return new EnchantService.Ench(
         id,
         s.getString("name", id),
         s.getString("kind", "vanilla"),
         s.getString("enchant"),
         s.getInt("level", 1),
         s.getStringList("applies"),
         s.getInt("lib-level", 1),
         s.getDouble("setup"),
         s.getDouble("price")
      );
   }

   public Map<String, EnchantService.Ench> libraryEnchants() {
      return this.library;
   }

   public List<EnchantService.Ench> wonderEnchants(String wonderId) {
      return this.wonders.getOrDefault(wonderId, List.of());
   }

   public boolean isEnchantWonder(String id) {
      return this.wonders.containsKey(id);
   }

   public int libraryLevel(Town t) {
      int lv = 1;

      for (String u : t.upgrades()) {
         if (u.startsWith("library:")) {
            lv = Math.max(lv, Integer.parseInt(u.substring(8)));
         }
      }

      return lv;
   }

   public List<String> active(Town t) {
      List<String> out = new ArrayList<>();

      for (String u : t.upgrades()) {
         if (u.startsWith("libench:")) {
            out.add(u.substring(8));
         }
      }

      return out;
   }

   private void setActive(Town t, List<String> ids) {
      t.upgrades().removeIf(u -> u.startsWith("libench:"));

      for (String id : ids) {
         t.upgrades().add("libench:" + id);
      }
   }

   public double fee(Town t) {
      for (String u : t.upgrades()) {
         if (u.startsWith("libfee:")) {
            return Double.parseDouble(u.substring(7));
         }
      }

      return this.defaultFee;
   }

   private boolean hasShoppingCenter(Town t) {
      return this.ctx.structures.values().stream().anyMatch(s -> s.town().equalsIgnoreCase(t.name()) && s.def().id().equals("shopping_center"));
   }

   public double priceFor(Town t, EnchantService.Ench e, Player p) {
      double v = e.price();
      if (this.hasShoppingCenter(t)) {
         v *= 1.0 - this.discount;
      }

      if (!t.isResident(p.getUniqueId())) {
         v *= 1.0 + this.fee(t) / 100.0;
      }

      return Math.round(v);
   }

   public Map<String, Integer> tagsOf(ItemStack st) {
      Map<String, Integer> out = new LinkedHashMap<>();
      if (st != null && st.hasItemMeta()) {
         String v = (String)st.getItemMeta().getPersistentDataContainer().get(this.tagKey, PersistentDataType.STRING);
         if (v != null && !v.isEmpty()) {
            for (String p : v.split(",")) {
               String[] kv = p.split(":");
               out.put(kv[0], kv.length > 1 ? Integer.parseInt(kv[1]) : 1);
            }

            return out;
         } else {
            return out;
         }
      } else {
         return out;
      }
   }

   public boolean has(ItemStack st, String custom) {
      return this.tagsOf(st).containsKey(custom);
   }

   private static boolean matches(ItemStack st, List<String> applies) {
      String n = st.getType().name();

      for (String a : applies) {
         boolean ok = switch (a) {
            case "any" -> true;
            case "sword" -> n.endsWith("_SWORD");
            case "tool" -> n.endsWith("_PICKAXE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE");
            case "bow" -> n.equals("BOW") || n.equals("CROSSBOW");
            case "armor" -> n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
            case "boots" -> n.endsWith("_BOOTS");
            case "rod" -> n.equals("FISHING_ROD");
            default -> false;
         };
         if (ok) {
            return true;
         }
      }

      return false;
   }

   private static String appliesText(List<String> a) {
      List<String> ru = new ArrayList<>();

      for (String x : a) {
         ru.add(switch (x) {
            case "any" -> "любая вещь";
            case "sword" -> "мечи";
            case "tool" -> "инструменты";
            case "bow" -> "луки";
            case "armor" -> "броня";
            case "boots" -> "ботинки";
            case "rod" -> "удочки";
            default -> x;
         });
      }

      return String.join(", ", ru);
   }

   private void enchantItem(ItemStack hand, EnchantService.Ench e) {
      if ("vanilla".equals(e.kind())) {
         Enchantment en = (Enchantment)Registry.ENCHANTMENT.get(NamespacedKey.minecraft(e.key()));
         if (en == null) {
            throw Msg.fail("Зачарование «" + e.name() + "» недоступно на этой версии.");
         }

         if (hand.getEnchantmentLevel(en) >= e.level()) {
            throw Msg.fail("На предмете уже есть «" + e.name() + "» или выше.");
         }

         hand.addUnsafeEnchantment(en, e.level());
      } else {
         Map<String, Integer> tags = this.tagsOf(hand);
         if (tags.containsKey(e.key())) {
            throw Msg.fail("На предмете уже есть «" + e.name() + "».");
         }

         tags.put(e.key(), e.level());
         StringBuilder sb = new StringBuilder();

         for (Entry<String, Integer> t : tags.entrySet()) {
            sb.append(sb.length() > 0 ? "," : "").append(t.getKey()).append(':').append(t.getValue());
         }

         hand.editMeta(meta -> {
            meta.getPersistentDataContainer().set(this.tagKey, PersistentDataType.STRING, sb.toString());
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(Ui.plain("§d" + e.name()).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
         });
      }
   }

   private ItemStack handFor(Player p, EnchantService.Ench e) {
      ItemStack hand = p.getInventory().getItemInMainHand();
      if (hand == null || hand.getType().isAir()) {
         throw Msg.fail("Возьмите в руку вещь, которую хотите зачаровать.");
      } else if (!matches(hand, e.applies())) {
         throw Msg.fail("«" + e.name() + "» подходит только для: " + appliesText(e.applies()) + ".");
      } else {
         return hand;
      }
   }

   public void buyLibrary(Player x, Town t, String enchId) {
      EnchantService.Ench e = this.library.get(enchId);
      if (e == null) {
         throw Msg.fail("Нет такого чара: " + enchId);
      }

      if (!this.active(t).contains(e.id())) {
         throw Msg.fail("Мэр не выставил «" + e.name() + "» в этой библиотеке.");
      }

      double price = this.priceFor(t, e, x);
      Resident r = this.ctx.civ.resident(x);
      ItemStack hand = this.handFor(x, e);
      if (!r.withdraw(price)) {
         throw Msg.fail("Нужно " + Msg.coins(price) + ", у вас " + Msg.coins(r.coins()) + ".");
      }

      try {
         this.enchantItem(hand, e);
      } catch (Msg.Fail f) {
         r.deposit(price);
         throw f;
      }

      t.add(Town.Resource.COINS, price);
      Msg.ok(x, "«" + e.name() + "» наложено за " + Msg.coins(price) + ".");
   }

   public void buyWonder(Player x, StructureInstance si, String enchId) {
      Town owner = this.ctx.civ.town(si.town());
      Civilization civ = owner == null ? null : this.ctx.civ.civOf(owner);
      Resident r = this.ctx.civ.resident(x);
      if (civ != null && this.ctx.civ.civOf(r) == civ) {
         EnchantService.Ench e = this.wonderEnchants(si.def().id()).stream().filter(z -> z.id().equals(enchId)).findFirst().orElse(null);
         if (e == null) {
            throw Msg.fail("У этого чуда нет чара " + enchId);
         }

         ItemStack hand = this.handFor(x, e);
         if (!r.withdraw(e.price())) {
            throw Msg.fail("Нужно " + Msg.coins(e.price()) + ", у вас " + Msg.coins(r.coins()) + ".");
         }

         try {
            this.enchantItem(hand, e);
         } catch (Msg.Fail f) {
            r.deposit(e.price());
            throw f;
         }

         civ.deposit(e.price());
         Msg.ok(x, "«" + e.name() + "» наложено за " + Msg.coins(e.price()) + ".");
      } else {
         throw Msg.fail("Эти чары покупают только участники цивилизации-владельца.");
      }
   }

   public void forceActive(Town t, List<String> ids) {
      this.setActive(t, ids);
   }

   public void openLibrary(Player p, Town t) {
      Resident me = this.ctx.civ.resident(p);
      boolean manage = this.ctx.civ.canUpgrade(me, t);
      int lv = this.libraryLevel(t);
      List<String> act = this.active(t);
      Screen s = new Screen("§bБиблиотека · " + t.name()).columns(1).width(340);
      s.card(
         Material.BOOKSHELF,
         "§bУровень библиотеки " + lv + " из " + (this.levels.size() + 1),
         "§7Мэр выставляет до §f" + this.maxActive + "§7 зачарований. Возьмите вещь в руку и выберите чар.",
         "§7Ваши деньги: §6" + Msg.coins(me.coins()),
         t.isResident(p.getUniqueId()) ? "§7Вы житель города — без пошлины." : "§7Пошлина для не-жителей: §f" + Msg.num(this.fee(t)) + "%",
         this.hasShoppingCenter(t)
            ? "§aТорговый центр: цены −" + Math.round(this.discount * 100.0) + "%"
            : "§8Торговый центр снижает цены на " + Math.round(this.discount * 100.0) + "%"
      );
      if (act.isEmpty()) {
         s.text("", "§7Мэр пока не выставил ни одного зачарования.");
      }

      for (String id : act) {
         EnchantService.Ench e = this.library.get(id);
         if (e != null) {
            double price = this.priceFor(t, e, p);
            s.button(
               Material.ENCHANTED_BOOK,
               "§d" + e.name() + " §7— §6" + Msg.num(price) + " монет",
               "§7Подходит: " + appliesText(e.applies()) + "\n§eКлик — наложить на вещь в руке",
               x -> {
                  this.buyLibrary(x, t, e.id());
                  Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openLibrary(x, t));
               }
            );
         }
      }

      if (manage) {
         s.button(Material.WRITABLE_BOOK, "§6⚙ Управление библиотекой", "§7Выбрать чары, улучшить библиотеку.", x -> this.manage(x, t));
      }

      s.show(p);
   }

   private void manage(Player p, Town t) {
      int lv = this.libraryLevel(t);
      List<String> act = this.active(t);
      Screen s = new Screen("§6Управление библиотекой").columns(1).width(340);
      s.text(
         "§7Отметьте до §f" + this.maxActive + "§7 зачарований. За каждое новое город платит «выставление» из казны (§6" + Msg.coins(t.treasury()) + "§7).",
         "§8Доступны чары до уровня библиотеки " + lv + ". Уже выставленные бесплатно остаются."
      );

      for (EnchantService.Ench e : this.library.values()) {
         if (e.libLevel() <= lv) {
            s.check("e_" + e.id(), e.name() + " (выставить " + Msg.num(e.setup()) + ", цена " + Msg.num(e.price()) + ")", act.contains(e.id()));
         }
      }

      s.submit(Material.LIME_DYE, "§aСохранить выбор", "§7Спишет плату за новые чары из казны.", (x, a) -> {
         List<String> chosen = new ArrayList<>();
         double pay = 0.0;

         for (EnchantService.Ench e : this.library.values()) {
            if (e.libLevel() <= lv && a.bool("e_" + e.id())) {
               chosen.add(e.id());
               if (!act.contains(e.id())) {
                  pay += e.setup();
               }
            }
         }

         if (chosen.size() > this.maxActive) {
            throw Msg.fail("Можно выставить не больше " + this.maxActive + " чар.");
         }

         if (pay > 0.0 && !t.withdraw(pay)) {
            throw Msg.fail("В казне города нет " + Msg.coins(pay) + " на выставление.");
         }

         this.setActive(t, chosen);
         Msg.ok(x, "Библиотека обновлена" + (pay > 0.0 ? ": списано " + Msg.coins(pay) + " из казны" : "") + ".");
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openLibrary(x, t));
      });
      s.button(Material.BARRIER, "§cСбросить все чары", "§7Очистить список (деньги не возвращаются).", x -> {
         this.setActive(t, List.of());
         Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.manage(x, t));
      });
      EnchantService.LevelUp next = this.levels.stream().filter(l -> l.level() == lv + 1).findFirst().orElse(null);
      if (next != null) {
         Civilization civ = this.ctx.civ.civOf(t);
         boolean techOk = civ != null && civ.hasTech(next.tech());
         s.button(
            Material.ANVIL,
            "§d⬆ Улучшить до уровня " + next.level(),
            "§7Цена §6"
               + Msg.coins(next.cost())
               + "§7 + §c"
               + Msg.num(next.hammers())
               + " молоточков\n"
               + (techOk ? "§aТехнология изучена" : "§cНужна «" + this.ctx.research.name(next.tech()) + "»"),
            x -> {
               if (!techOk) {
                  throw Msg.fail("Нужно исследование «" + this.ctx.research.name(next.tech()) + "».");
               }

               if (t.get(Town.Resource.HAMMERS) < next.hammers()) {
                  throw Msg.fail("Нужно " + Msg.num(next.hammers()) + " накопленных молоточков.");
               }

               if (!t.withdraw(next.cost())) {
                  throw Msg.fail("В казне нет " + Msg.coins(next.cost()) + ".");
               }

               t.add(Town.Resource.HAMMERS, -next.hammers());
               t.upgrades().removeIf(u -> u.startsWith("library:"));
               t.upgrades().add("library:" + next.level());
               this.ctx.townSvc.tell(t, "§dБиблиотека улучшена до уровня " + next.level() + "!");
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.manage(x, t));
            }
         );
      }

      s.submit(
         Material.NAME_TAG,
         "§7Пошлина для не-жителей",
         "§7Сейчас " + Msg.num(this.fee(t)) + "% (5–15%)",
         (x, a) -> new Screen("§7Пошлина библиотеки")
            .slider("fee", "Пошлина, %", 5.0, 15.0, 1.0, this.fee(t))
            .submit(Material.LIME_DYE, "§aСохранить", (pl, aa) -> {
               t.upgrades().removeIf(u -> u.startsWith("libfee:"));
               t.upgrades().add("libfee:" + (long)aa.num("fee"));
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.manage(pl, t));
            })
            .back("К управлению", pl -> this.manage(pl, t))
            .show(x)
      );
      s.back("К библиотеке", x -> this.openLibrary(x, t)).show(p);
   }

   public void openWonder(Player p, StructureInstance si) {
      Town owner = this.ctx.civ.town(si.town());
      Civilization civ = owner == null ? null : this.ctx.civ.civOf(owner);
      Resident me = this.ctx.civ.resident(p);
      List<EnchantService.Ench> list = this.wonderEnchants(si.def().id());
      Screen s = new Screen("§d" + si.def().nameRu() + " · чары").columns(1).width(340);
      if (civ != null && this.ctx.civ.civOf(me) == civ) {
         s.text("§7Возьмите вещь в руку и выберите чар. Деньги идут в казну цивилизации. Ваши деньги: §6" + Msg.coins(me.coins()));
      } else {
         s.text("§7Эксклюзивные зачарования этого чуда покупают только участники цивилизации-владельца.");
      }

      for (EnchantService.Ench e : list) {
         boolean can = civ != null && this.ctx.civ.civOf(me) == civ;
         s.button(
            can ? Material.ENCHANTED_BOOK : Material.GRAY_DYE,
            (can ? "§d" : "§8") + e.name() + " §7— §6" + Msg.num(e.price()) + " монет",
            "§7Подходит: " + appliesText(e.applies()) + (can ? "\n§eКлик — наложить на вещь в руке" : ""),
            can ? x -> {
               this.buyWonder(x, si, e.id());
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.openWonder(x, si));
            } : null
         );
      }

      s.show(p);
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onDeath(PlayerDeathEvent e) {
      if (!e.getKeepInventory()) {
         Iterator<ItemStack> it = e.getDrops().iterator();

         while (it.hasNext()) {
            ItemStack st = it.next();
            if (this.has(st, "soulbound")) {
               it.remove();
               e.getItemsToKeep().add(st);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onHit(EntityDamageByEntityEvent e) {
      if (e.getDamager() instanceof Player p) {
         ItemStack weapon = p.getInventory().getItemInMainHand();
         Map<String, Integer> tags = this.tagsOf(weapon);
         if (!tags.isEmpty()) {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            if (tags.containsKey("crit") && r.nextDouble() < 0.15) {
               e.setDamage(e.getDamage() + 3.0);
               p.sendActionBar(Ui.plain("§cКритическая атака! +3"));
            }

            if (tags.containsKey("smite-boss") && this.ctx.bosses.isBoss(e.getEntity())) {
               e.setDamage(e.getDamage() + 1.0);
            }

            if (tags.containsKey("root") && e.getEntity() instanceof LivingEntity le && r.nextDouble() < 0.15) {
               long now = System.currentTimeMillis();
               if (this.rootCooldown.getOrDefault(le.getUniqueId(), 0L) <= now) {
                  this.rootCooldown.put(le.getUniqueId(), now + 5500L);
                  le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 110, 0, false, true));
                  p.sendActionBar(Ui.plain("§2Корни замедлили цель"));
               }
            }
         }
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onMove(PlayerMoveEvent e) {
      Player p = e.getPlayer();
      ItemStack boots = p.getInventory().getBoots();
      if (boots != null && this.has(boots, "water-walk") && !p.isSneaking()) {
         Block feet = p.getLocation().getBlock();
         if (feet.getType() == Material.WATER && feet.getRelative(0, 1, 0).getType().isAir()) {
            Vector v = p.getVelocity();
            p.setVelocity(v.setY(Math.max(v.getY(), 0.14)));
            p.setFallDistance(0.0F);
         }
      }
   }

   public record Ench(String id, String name, String kind, String key, int level, List<String> applies, int libLevel, double setup, double price) {
   }

   // ------------------------------------------------------------------ для каталога улучшений (/t upgrade)

   public int libraryMax() {
      return this.levels.stream().mapToInt(EnchantService.LevelUp::level).max().orElse(1);
   }

   public dev.civnext.paper.civ.TownUpgrades.Next nextLibrary(Town t) {
      int lv = this.libraryLevel(t);
      EnchantService.LevelUp next = this.levels.stream().filter(l -> l.level() == lv + 1).findFirst().orElse(null);
      return next == null ? null : new dev.civnext.paper.civ.TownUpgrades.Next(next.level(), this.libraryMax(), "уровень " + next.level() + ": новые чары", next.cost(), next.hammers(), next.tech());
   }

   public void upgradeLibrary(Player p, Town t) {
      dev.civnext.paper.civ.TownUpgrades.Next next = this.nextLibrary(t);
      if (next == null) {
         throw Msg.fail("Библиотека уже максимального уровня.");
      }

      Civilization civ = this.ctx.civ.civOf(t);
      if (civ == null || !civ.hasTech(next.tech())) {
         throw Msg.fail("Нужно исследование «" + this.ctx.research.name(next.tech()) + "».");
      } else if (t.get(Town.Resource.HAMMERS) < next.hammers()) {
         throw Msg.fail("Нужно " + Msg.num(next.hammers()) + " накопленных молоточков.");
      } else if (!t.withdraw(next.coins())) {
         throw Msg.fail("В казне нет " + Msg.coins(next.coins()) + ".");
      }

      t.add(Town.Resource.HAMMERS, -next.hammers());
      t.upgrades().removeIf(u -> u.startsWith("library:"));
      t.upgrades().add("library:" + next.level());
      this.ctx.townSvc.tell(t, "§dБиблиотека улучшена до уровня " + next.level() + "!");
   }

   public record LevelUp(int level, double cost, double hammers, String tech) {
   }
}
