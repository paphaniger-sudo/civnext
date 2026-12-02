package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/**
 * Стили построек (вики «Стили»): наборы моделей из {@code templates/themes/<тема>}. Стандартная тема
 * бесплатна; остальные цивилизация покупает из казны (config {@code styles.cost}), после чего глава
 * города выбирает стиль для своего города — новые постройки берут модели из выбранной темы (если у
 * темы нет модели здания, берётся стандартная).
 */
public final class StyleService {
   private static final Map<String, String> TITLES = Map.ofEntries(
      Map.entry("default", "Стандартный"),
      Map.entry("arctic", "Арктический"),
      Map.entry("atlantean", "Атлантида"),
      Map.entry("aztec", "Ацтекский"),
      Map.entry("cultist", "Культисты"),
      Map.entry("egyptian", "Египетский"),
      Map.entry("elven", "Эльфийский"),
      Map.entry("hell", "Адский"),
      Map.entry("medieval", "Средневековый"),
      Map.entry("roman", "Римский"),
      Map.entry("viking", "Викинги"),
      Map.entry("haunted", "Призрачный"),
      Map.entry("holoska", "Холоска"),
      Map.entry("lightz", "Свет"),
      Map.entry("eureka", "Эврика"),
      Map.entry("coreempire", "Империя")
   );
   private final CivContext ctx;
   private final File file;
   private final Map<String, Set<String>> owned = new HashMap<>();
   private final Map<String, String> selected = new HashMap<>();
   private final Map<UUID, Integer> heightOffset = new HashMap<>();
   /** Стиль, выбранный игроком перед стройкой (/build): держится для его следующих построек. */
   private final Map<UUID, String> picked = new HashMap<>();

   public StyleService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "styles.yml");
   }

   public void load() {
      this.owned.clear();
      this.selected.clear();
      if (this.file.isFile()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         if (y.getConfigurationSection("owned") != null) {
            for (String k : y.getConfigurationSection("owned").getKeys(false)) {
               this.owned.put(k, new LinkedHashSet<>(y.getStringList("owned." + k)));
            }
         }

         if (y.getConfigurationSection("selected") != null) {
            for (String k : y.getConfigurationSection("selected").getKeys(false)) {
               this.selected.put(k, y.getString("selected." + k));
            }
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Map.Entry<String, Set<String>> e : this.owned.entrySet()) {
         y.set("owned." + e.getKey(), new ArrayList<>(e.getValue()));
      }

      for (Map.Entry<String, String> e : this.selected.entrySet()) {
         y.set("selected." + e.getKey(), e.getValue());
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("styles.yml: " + e.getMessage());
      }
   }

   public static String title(String theme) {
      return TITLES.getOrDefault(theme, theme);
   }

   /** Полные темы — с достаточным числом моделей (config styles.min-structures, по умолчанию 10). */
   public List<String> purchasable() {
      int min = this.ctx.plugin.getConfig().getInt("styles.min-structures", 10);
      List<String> out = new ArrayList<>();

      for (String th : this.ctx.templates.themes()) {
         if (!th.equals(this.ctx.templates.defaultTheme()) && this.ctx.templates.themeSize(th) >= min) {
            out.add(th);
         }
      }

      return out;
   }

   public double cost(String theme) {
      double base = this.ctx.plugin.getConfig().getDouble("styles.cost", 150000.0);
      int n = this.ctx.templates.themeSize(theme);
      return Math.round(base * Math.max(0.5, Math.min(1.5, n / 25.0)) / 1000.0) * 1000.0;
   }

   /** config styles.free: все стили доступны всем бесплатно (покупка не нужна). */
   public boolean free() {
      return this.ctx.plugin.getConfig().getBoolean("styles.free", true);
   }

   public boolean owns(Civilization c, String theme) {
      return theme == null || this.free() || theme.equals(this.ctx.templates.defaultTheme()) || c != null && this.owned.getOrDefault(c.key(), Set.of()).contains(theme);
   }

   public Set<String> ownedBy(Civilization c) {
      return c == null ? Set.of() : this.owned.getOrDefault(c.key(), Set.of());
   }

   /** Стиль города (null — стандартный). */
   public String selected(Town t) {
      if (t == null) {
         return null;
      } else {
         String th = this.selected.get(t.name().toLowerCase(Locale.ROOT));
         return th != null && this.owns(this.ctx.civ.civOf(t), th) ? th : null;
      }
   }

   /** Тема для новой постройки города: выбранный стиль, если у него есть модель этого здания. */
   public String themeFor(Town t, String structureId) {
      String th = this.selected(t);
      if (th == null) {
         return null;
      } else {
         String folder = this.ctx.templateFolders.getOrDefault(structureId, "structures/" + structureId);
         return this.ctx.templates.themeHas(th, folder) ? th : null;
      }
   }

   private String folder(String structureId) {
      return this.ctx.templateFolders.getOrDefault(structureId, "structures/" + structureId);
   }

   /** Стили, в которых есть модель этого здания: стандартный первым, затем остальные темы (по алфавиту). */
   public List<String> themesFor(String structureId) {
      List<String> out = new ArrayList<>();
      String def = this.ctx.templates.defaultTheme();
      out.add(def);
      for (String th : this.ctx.templates.themes()) {
         if (!th.equals(def) && this.ctx.templates.themeHas(th, this.folder(structureId))) {
            out.add(th);
         }
      }

      return out;
   }

   /** Игрок выбрал стиль перед стройкой (null или стандартный — стандартный). */
   public void pick(Player p, String theme) {
      if (theme != null && !theme.equals(this.ctx.templates.defaultTheme()) && !this.owns(this.ctx.civ.civOf(this.ctx.civ.resident(p)), theme)) {
         throw Msg.fail("Стиль «" + title(theme) + "» не куплен цивилизацией.");
      }

      this.picked.put(p.getUniqueId(), theme == null ? this.ctx.templates.defaultTheme() : theme);
   }

   /**
    * Тема новой постройки игрока: выбранный им перед стройкой стиль (если у него есть модель здания), иначе стиль города.
    * null — стандартная тема.
    */
   public String themeFor(Player p, Town t, String structureId) {
      String th = p == null ? null : this.picked.get(p.getUniqueId());
      if (th != null) {
         if (th.equals(this.ctx.templates.defaultTheme())) {
            return null;
         }

         if (this.ctx.templates.themeHas(th, this.folder(structureId)) && this.owns(this.ctx.civ.civOf(t), th)) {
            return th;
         }
      }

      return this.themeFor(t, structureId);
   }

   /** Название стиля, в котором встанет постройка игрока. */
   public String titleFor(Player p, Town t, String structureId) {
      String th = this.themeFor(p, t, structureId);
      return title(th == null ? this.ctx.templates.defaultTheme() : th);
   }

   public void buy(Player p, Civilization c, String theme) {
      this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.CIV_WITHDRAW);
      if (!this.purchasable().contains(theme)) {
         throw Msg.fail("Стиль «" + theme + "» недоступен для покупки.");
      } else if (this.owns(c, theme)) {
         throw Msg.fail("Стиль уже куплен.");
      } else {
         double cost = this.cost(theme);
         if (!c.withdraw(cost)) {
            throw Msg.fail("В казне цивилизации нет " + Msg.coins(cost) + ".");
         } else {
            this.owned.computeIfAbsent(c.key(), k -> new LinkedHashSet<>()).add(theme);
            this.save();
            this.ctx.townSvc.tellCiv(c, "§dЦивилизация купила стиль «" + title(theme) + "» (" + Msg.coins(cost) + "). Главы городов выбирают его: /build style " + theme);
         }
      }
   }

   public void select(Player p, Town t, String theme) {
      this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.TOWN_SETTINGS);
      Civilization c = this.ctx.civ.civOf(t);
      if (theme == null || theme.equals(this.ctx.templates.defaultTheme())) {
         this.selected.remove(t.name().toLowerCase(Locale.ROOT));
         this.save();
         this.ctx.townSvc.tell(t, "§dСтиль построек города: стандартный.");
      } else if (!this.ctx.templates.themes().contains(theme)) {
         throw Msg.fail("Нет темы «" + theme + "».");
      } else if (!this.owns(c, theme)) {
         throw Msg.fail("Стиль «" + title(theme) + "» не куплен цивилизацией (" + Msg.coins(this.cost(theme)) + ", /build style buy " + theme + ").");
      } else {
         this.selected.put(t.name().toLowerCase(Locale.ROOT), theme);
         this.save();
         this.ctx.townSvc.tell(t, "§dСтиль построек города: «" + title(theme) + "». Новые здания будут в этом стиле (где есть модель).");
      }
   }

   // ---------------------------------------------------------------- высота

   public int height(Player p) {
      return this.heightOffset.getOrDefault(p.getUniqueId(), 0);
   }

   public void setHeight(Player p, int v) {
      int max = this.ctx.plugin.getConfig().getInt("styles.max-height-offset", 5);
      if (v < -max || v > max) {
         throw Msg.fail("Смещение по высоте: от −" + max + " до +" + max + " блоков.");
      } else {
         if (v == 0) {
            this.heightOffset.remove(p.getUniqueId());
         } else {
            this.heightOffset.put(p.getUniqueId(), v);
         }

         Msg.ok(p, "Смещение постройки по высоте: " + (v > 0 ? "+" : "") + v + " (действует на ваши следующие /build).");
      }
   }

   // ---------------------------------------------------------------- GUI / команда

   public void open(Player p, Town t) {
      Civilization c = this.ctx.civ.civOf(t);
      String cur = this.selected(t);
      Screen sc = new Screen("§dСтили построек");
      sc.card(
         Material.PAINTING,
         "§eСтиль города " + t.name(),
         List.of(
            "§7Текущий: §f" + title(cur == null ? this.ctx.templates.defaultTheme() : cur),
            this.free() ? "§aВсе стили доступны бесплатно; стиль выбирается и перед каждой стройкой (/build)." : "§7Куплено цивилизацией: §f" + (this.ownedBy(c).isEmpty() ? "—" : String.join(", ", this.ownedBy(c).stream().map(StyleService::title).toList())),
            "§7Казна цивилизации: §6" + (c == null ? "—" : Msg.coins(c.treasury()))
         )
      );
      sc.button(Material.STONE_BRICKS, "Стандартный", "§7Бесплатно", x -> {
         this.select(x, t, null);
         this.open(x, t);
      });

      for (String th : this.purchasable()) {
         boolean own = this.owns(c, th);
         int n = this.ctx.templates.themeSize(th);
         if (own) {
            sc.button(Material.LIME_DYE, title(th) + (th.equals(cur) ? " §a(выбран)" : ""), "§7Моделей: " + n + " §8| " + th, x -> {
               this.select(x, t, th);
               this.open(x, t);
            });
         } else {
            sc.button(Material.GOLD_INGOT, "Купить «" + title(th) + "»", "§6" + Msg.coins(this.cost(th)) + " §7из казны цивилизации, моделей: " + n, x -> {
               this.buy(x, c, th);
               this.open(x, t);
            });
         }
      }

      sc.show(p);
   }

   public void command(Player p, Town t, String[] a) {
      if (a.length == 0) {
         this.open(p, t);
      } else {
         String sub = a[0].toLowerCase(Locale.ROOT);
         switch (sub) {
            case "list" -> {
               Msg.info(p, "Стили (тема — моделей — цена):");
               p.sendMessage("§7  " + this.ctx.templates.defaultTheme() + " — стандартный, бесплатно");

               for (String th : this.purchasable()) {
                  p.sendMessage("§7  " + th + " — " + title(th) + " — " + this.ctx.templates.themeSize(th) + " — " + (this.owns(this.ctx.civ.civOf(t), th) ? "§aкуплен" : Msg.coins(this.cost(th))));
               }
            }
            case "buy" -> {
               if (a.length < 2) {
                  throw Msg.fail("/build style buy <тема>");
               }

               Civilization c = this.ctx.civ.civOf(t);
               if (c == null) {
                  throw Msg.fail("Город не в цивилизации.");
               }

               this.buy(p, c, a[1].toLowerCase(Locale.ROOT));
            }
            default -> this.select(p, t, sub.equals("default") || sub.equals("reset") ? null : sub);
         }
      }
   }
}
