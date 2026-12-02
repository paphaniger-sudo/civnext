package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.PackHud;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/**
 * Нации (вики «Нации»): выбираются один раз после выхода в цивилизацию. У нации — национальный строй (смена −25%
 * времени), эксклюзивные эффекты и постройки. Национальная постройка ЗАМЕНЯЕТ обычную (Академия вместо Университета,
 * Додзё вместо Бараков…): нация не строит заменённое здание, а национальное строит только своя нация.
 * Числа эффектов — в config.yml → nations.<id>.* (ребаланс 07.10: греки без изменений, японцы и ацтеки чуть сильнее,
 * остальные заметно сильнее).
 */
public final class NationService {
   public static final Map<String, NationService.Nation> ALL = new LinkedHashMap<>();
   /** Национальная постройка → обычная, которую она заменяет. */
   public static final Map<String, String> REPLACES = Map.ofEntries(
      Map.entry("academy", "university"),
      Map.entry("amphitheatre", "stadium"),
      Map.entry("dojo", "barracks"),
      Map.entry("pagoda", "cathedral"),
      Map.entry("tomb", "cathedral"),
      Map.entry("mosque", "cathedral"),
      Map.entry("altar", "temple"),
      Map.entry("cafe", "grocer"),
      Map.entry("cinema", "theatre"),
      Map.entry("fortress", "castle"),
      Map.entry("rice_field", "farm")
   );
   private final CivContext ctx;
   private final File file;
   private final Map<String, String> chosen = new HashMap<>();
   private final List<Consumer<Civilization>> listeners = new ArrayList<>();

   private static void put(NationService.Nation n) {
      ALL.put(n.id(), n);
   }

   public NationService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "nations.yml");
   }

   public String of(Civilization c) {
      return c == null ? null : this.chosen.get(c.key());
   }

   public boolean is(Civilization c, String nation) {
      return nation.equals(this.of(c));
   }

   public NationService.Nation nation(Civilization c) {
      String id = this.of(c);
      return id == null ? null : ALL.get(id);
   }

   /** Число эффекта нации из config.yml (nations.<id>.<key>). */
   public double val(String nation, String key, double def) {
      return this.ctx.plugin.getConfig().getDouble("nations." + nation + "." + key, def);
   }

   /** Национальная постройка, которой нация civ заменяет обычную base, или null. */
   public String replacementOf(Civilization c, String base) {
      NationService.Nation n = this.nation(c);
      if (n != null) {
         for (String b : n.buildings()) {
            if (base.equals(REPLACES.get(b))) {
               return b;
            }
         }
      }

      return null;
   }

   public void onChange(Consumer<Civilization> l) {
      this.listeners.add(l);
   }

   // ------------------------------------------------------------------ описание

   private static String num(double v) {
      return v == Math.rint(v) ? String.valueOf((long)v) : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replace('.', ',');
   }

   private String name(String id) {
      return this.ctx.catalog.containsKey(id) ? this.ctx.catalog.get(id).nameRu() : id;
   }

   /** Эффекты нации (строки без цветов) с текущими числами из конфига. */
   public List<String> effects(NationService.Nation n) {
      List<String> l = new ArrayList<>();
      String id = n.id();
      switch (id) {
         case "aztec" -> {
            l.add("Своя религия — Язычество");
            l.add("Военные башни: цена −10%, содержание −25%");
            l.add("Счастье +" + num(this.val(id, "jungle-town-happiness", 0.5)) + " за каждый город с джунглями");
            l.add("Молоточки +" + num(this.val(id, "jungle-chunk-hammers", 0.5)) + " за каждый чанк джунглей в городе");
            l.add("Рамка в ульях используется дважды");
         }
         case "american" -> {
            l.add("Родные города: +3 слота улучшений");
            l.add("Монеты +" + num(this.val(id, "coins-pct", 10.0)) + "% во всех городах");
            l.add("Культура +" + num(this.val(id, "culture-pct", 10.0)) + "% во всех городах");
         }
         case "greek" -> {
            l.add("Академия вместо Университета и Амфитеатр вместо Арены");
            l.add("Учёная нация: Академия даёт науку за жителей уже с ранних эр");
         }
         case "egyptian" -> {
            l.add("Молоточки +" + num(this.val(id, "desert-chunk-hammers", 1.5)) + " за каждый чанк пустыни в городе");
            l.add("Культура +" + num(this.val(id, "desert-chunk-culture", 0.5)) + " за каждый чанк пустыни в городе");
            l.add("Счастье +" + num(this.val(id, "desert-town-happiness", 0.5)) + " за каждый город с пустыней");
            l.add("Чудеса света требуют на " + num(this.val(id, "wonder-hammers-pct", 20.0)) + "% меньше молоточков");
         }
         case "turkish" -> {
            l.add("Рыболовное судно: +100 молоточков городу");
            l.add("Морские постройки: −10% цены, −25% молоточков и содержания; корабли прочнее");
            l.add("Молоточки +" + num(this.val(id, "hammers-pct", 10.0)) + "% во всех городах");
            l.add("Наука +" + num(this.val(id, "water-chunk-beakers", 0.25)) + " за каждый чанк океана или реки");
         }
         case "french" -> {
            l.add("Культура для уровней столицы −5%; смена строя ещё −25% времени");
            l.add("Культура +" + num(this.val(id, "culture-pct", 15.0)) + "% во всех городах");
            l.add("Счастье +" + num(this.val(id, "town-happiness", 1.0)) + " в каждом городе");
            l.add("Шато: +" + num(this.val(id, "chateau-culture-per-level", 8.0)) + " культуры × уровень каждого коттеджа");
         }
         case "japanese" -> {
            l.add("Молоточки +" + num(this.val(id, "water-chunk-hammers", 0.5)) + " за каждый чанк реки или океана");
            l.add("Культурные постройки: +" + num(this.val(id, "culture-per-era", 10.0)) + " культуры за каждую эру");
         }
         default -> {
         }
      }

      l.add("Национальный строй: " + this.ctx.gov.name(n.gov()) + " (смена на него −25% времени)");
      return l;
   }

   /** Постройки нации: «Академия (вместо Университета)». */
   public List<String> buildings(NationService.Nation n) {
      List<String> l = new ArrayList<>();
      for (String b : n.buildings()) {
         String base = REPLACES.get(b);
         l.add(this.name(b) + (base == null ? " (дополнительная)" : " (вместо: " + this.name(base) + ")"));
      }

      return l;
   }

   // ------------------------------------------------------------------ выбор

   /** Почему игрок не может выбрать нацию; null — можно. */
   public String blocker(Player p, Civilization c) {
      if (c == null) {
         return "Вы не в цивилизации.";
      } else if (!c.isLeader(p.getUniqueId())) {
         return "Нацию выбирает лидер цивилизации.";
      } else if (c.province()) {
         return "Нация выбирается после выхода в цивилизацию (Капитолий, 3 уровень культуры, три изучения).";
      } else {
         return this.of(c) != null ? "Нация уже выбрана (" + this.nation(c).name() + ") — сменить её нельзя." : null;
      }
   }

   public static NationService.Nation find(String q) {
      for (NationService.Nation x : ALL.values()) {
         if (x.id().equalsIgnoreCase(q) || x.name().equalsIgnoreCase(q)) {
            return x;
         }
      }

      return null;
   }

   /** Выбрать нацию (окончательно). Возвращает текст ошибки (и пишет в чат) или null. */
   public String choose(Player p, Civilization c, String id) {
      NationService.Nation n = find(id);
      String why = n == null ? "Нет нации «" + id + "»." : this.blocker(p, c);
      if (why != null) {
         Msg.err(p, why);
         return why;
      }

      this.chosen.put(c.key(), n.id());
      this.save();
      this.ctx.effects.invalidate();
      this.ctx.townSvc.tellCiv(c, "§6§lНация цивилизации: " + n.name() + "!");
      for (Consumer<Civilization> l : this.listeners) {
         l.accept(c);
      }

      return null;
   }

   /** Меню наций: экран мода → окно-сундук (ресурспак) → диалоги. */
   public void openMenu(Player p, Civilization c) {
      if (this.ctx.treeMod.hasNations(p)) {
         this.ctx.treeMod.openNations(p, c);
      } else if (PackHud.hasPack(p) && this.ctx.nationGui.available()) {
         this.ctx.nationGui.open(p, c, null);
      } else {
         this.dialogList(p, c);
      }
   }

   private void dialogList(Player p, Civilization c) {
      NationService.Nation mine = this.nation(c);
      List<String> lines = new ArrayList<>();
      lines.add("§7Нация: §f" + (mine == null ? "не выбрана" : mine.name()) + "§7. Выбирается один раз и навсегда.");
      List<Ui.Button> b = new ArrayList<>();
      for (NationService.Nation n : ALL.values()) {
         String tip = "§7" + String.join("\n§7", this.effects(n)) + "\n§6Постройки:\n§f" + String.join("\n§f", this.buildings(n));
         b.add(new Ui.Button((n == mine ? "§a✔ " : "§e") + n.name(), tip, pl -> this.dialogNation(pl, c, n)));
      }

      b.add(new Ui.Button("§b? Вики", "§7Нации в вики", pl -> this.ctx.wiki.open(pl, mine == null ? "sec:nation:0" : "nation/" + mine.id())));
      Ui.menu(p, "§6Нации", lines, null, b, 2);
   }

   private void dialogNation(Player p, Civilization c, NationService.Nation n) {
      List<String> lines = new ArrayList<>();
      for (String e : this.effects(n)) {
         lines.add("§7• " + e);
      }

      lines.add("§6Постройки:");
      for (String e : this.buildings(n)) {
         lines.add("§f• " + e);
      }

      List<Ui.Button> b = new ArrayList<>();
      if (this.blocker(p, c) == null) {
         b.add(new Ui.Button("§aВыбрать «" + n.name() + "»", "§cНавсегда", pl -> Ui.confirm(
            pl, "§6Нация: " + n.name() + "?", List.of("§cВыбирается один раз и навсегда."), "Выбрать", x -> this.choose(x, c, n.id())
         )));
      }

      b.add(new Ui.Button("§7← Все нации", null, pl -> this.dialogList(pl, c)));
      Ui.menu(p, "§6" + n.name(), lines, null, b, 1);
   }

   public void command(Player p, Civilization c, String[] a) {
      if (a.length >= 2 && a[0].equalsIgnoreCase("choose")) {
         NationService.Nation n = find(a[1]);
         String why = n == null ? "Нет нации «" + a[1] + "»." : this.blocker(p, c);
         if (why != null) {
            throw Msg.fail(why);
         }

         Ui.confirm(p, "§6Нация: " + n.name() + "?", List.of("§7" + String.join("; ", this.effects(n)), "§cВыбирается один раз и навсегда."), "Выбрать", pl -> this.choose(pl, c, n.id()));
      } else {
         this.openMenu(p, c);
      }
   }

   // ------------------------------------------------------------------ эффекты, которые читают другие сервисы

   public double transitionFactor(Civilization c, String gov) {
      double f = 1.0;
      NationService.Nation n = this.nation(c);
      if (n != null && n.gov().equals(gov)) {
         f *= 0.75;
      }

      if (this.is(c, "french")) {
         f *= 0.75;
      }

      return f;
   }

   public int extraSlots(Town t) {
      Civilization c = this.ctx.civ.civOf(t);
      return this.is(c, "american") && t.nativeTown() ? 3 : 0;
   }

   public void load() {
      this.chosen.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String k : y.getKeys(false)) {
            this.chosen.put(k, y.getString(k));
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, String> e : this.chosen.entrySet()) {
         y.set(e.getKey(), e.getValue());
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("nations.yml: " + e.getMessage());
      }
   }

   public void force(Civilization c, String nation) {
      if (nation == null) {
         this.chosen.remove(c.key());
      } else {
         this.chosen.put(c.key(), nation);
      }

      this.save();
      this.ctx.effects.invalidate();
   }

   static {
      put(new NationService.Nation("aztec", "Ацтеки", "monarchy", List.of("altar", "floating_gardens"), Material.JUNGLE_SAPLING));
      put(new NationService.Nation("american", "Американцы", "technocracy", List.of("cafe", "cinema"), Material.FIREWORK_ROCKET));
      put(new NationService.Nation("greek", "Греки", "mercantilism", List.of("academy", "amphitheatre"), Material.BOOKSHELF));
      put(new NationService.Nation("egyptian", "Египтяне", "republic", List.of("tomb"), Material.CHISELED_SANDSTONE));
      put(new NationService.Nation("turkish", "Турки", "communism", List.of("mosque", "fortress"), Material.OAK_BOAT));
      put(new NationService.Nation("french", "Французы", "theocracy", List.of("chateau"), Material.BLUE_BANNER));
      put(new NationService.Nation("japanese", "Японцы", "despotism", List.of("dojo", "pagoda", "rice_field"), Material.CHERRY_SAPLING));
   }

   public record Nation(String id, String name, String gov, List<String> buildings, Material icon) {
   }
}
