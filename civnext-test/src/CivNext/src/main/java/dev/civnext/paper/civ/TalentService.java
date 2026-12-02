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
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Таланты цивилизации: на каждом уровне культуры столицы 1..N — один талант из трёх. Открыты все уровни до текущего
 * (пропущенные не теряются), порядок любой, выбор окончательный. Выбирают лидеры.
 * Меню: экран клиентского мода (TreeModService, протокол 2+), окно-сундук TalentChest (с ресурспаком) или диалоги.
 */
public final class TalentService implements Listener {
   public static final String[][] TEXT = new String[][]{
      {"Молоточки столицы +10%", "Наука столицы +15%", "Культура столицы +10%, цивилизации +5%"},
      {"Счастье столицы +4", "Счастье цивилизации +2", "Счастье цивилизации +1 и +1 за каждые 3 чуда света в мире"},
      {"Религия с религиозных зданий +20%", "Наука с научных зданий +20", "Культура с культурных зданий +20, счастье +0,5"},
      {"Монеты с коттеджей +12,5%", "Продажа ресурсов в банке +12,5%", "Монеты с торговых ресурсов +25%, с торговых кораблей +12,5%"},
      {"Конвертация монет в науку −2 (не в Меркантилизме)", "Требования космических миссий −15%", "Наука цивилизации +5%"},
      {"Культура столицы +30%", "Культура цивилизации +10%", "+100 культуры за каждый торговый ресурс"},
      {"Прочность защитных сооружений +17,5%", "Прочность чудес света +30%", "Прочность контрольных блоков +15%"},
      {"Нет несчастья за захваченные города", "−2 несчастья за каждые 6 городов", "Налоги за войну −65%"},
      {"Урон по контрольным блокам +1 (шанс 75%)", "Урон по строениям и чудесам +1", "Интервал военных лагерей и пушек — 0"},
      {"Прочность строений и КБ +40%, чудес +10%", "Здоровье и урон игроков +1 (от 5 талантов)", "Захваченные вами цивилизации не могут восстать"}
   };
   public static final String[] LEVEL = new String[]{
      "Столица", "Счастье", "Показатели", "Доход", "Наука", "Культура", "Защита", "Анти-кризис", "Атака", "Финал"
   };
   public static final int LEVELS = 10;
   private final CivContext ctx;
   private final File file;
   private final Map<String, int[]> chosen = new HashMap<>();
   private final Map<String, Integer> seenLevel = new HashMap<>();
   private final List<Consumer<Civilization>> listeners = new ArrayList<>();

   public TalentService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "talents.yml");
   }

   public int[] of(Civilization c) {
      return this.chosen.computeIfAbsent(c.key(), k -> new int[LEVELS + 1]);
   }

   public boolean has(Civilization c, int level, int choice) {
      return c != null && level >= 1 && level <= LEVELS && this.of(c)[level] == choice;
   }

   public double value(Civilization c, int level, int choice, double amount) {
      return this.has(c, level, choice) ? amount : 0.0;
   }

   public int count(Civilization c) {
      int n = 0;

      for (int i = 1; i <= LEVELS; i++) {
         if (this.of(c)[i] > 0) {
            n++;
         }
      }

      return n;
   }

   /** Уровень культуры столицы (0…10) — до него открыты таланты. */
   public int capitalLevel(Civilization c) {
      Town cap = this.ctx.civ.town(c.capital());
      return cap == null ? 0 : Math.min(LEVELS, cap.cultureLevel(this.ctx.cultureLevels).level());
   }

   /** Открытые и ещё не выбранные уровни (по возрастанию). */
   public List<Integer> openLevels(Civilization c) {
      List<Integer> out = new ArrayList<>();
      int n = this.capitalLevel(c);

      for (int lv = 1; lv <= n; lv++) {
         if (this.of(c)[lv] == 0) {
            out.add(lv);
         }
      }

      return out;
   }

   /** Самый низкий невыбранный открытый уровень или 0. */
   public int open(Civilization c) {
      List<Integer> l = this.openLevels(c);
      return l.isEmpty() ? 0 : l.get(0);
   }

   /** Может ли игрок выбирать таланты (лидер цивилизации). */
   public boolean canChoose(Player p, Civilization c) {
      return c != null && c.isLeader(p.getUniqueId());
   }

   /** Подписка на изменение талантов цивилизации (живые обновления экранов). */
   public void onChange(Consumer<Civilization> l) {
      this.listeners.add(l);
   }

   private void fireChanged(Civilization c) {
      for (Consumer<Civilization> l : this.listeners) {
         l.accept(c);
      }
   }

   /** Почему нельзя выбрать (level, choice); null — можно. */
   public String blocker(Player p, Civilization c, int level, int choice) {
      if (c == null) {
         return "Вы не в цивилизации.";
      } else if (!this.canChoose(p, c)) {
         return "Таланты выбирает лидер цивилизации.";
      } else if (level < 1 || level > LEVELS || choice < 1 || choice > 3) {
         return "/civ talent choose <уровень 1-10> <1-3>";
      } else if (this.of(c)[level] > 0) {
         return "Талант уровня " + level + " уже выбран: " + TEXT[level - 1][this.of(c)[level] - 1];
      } else {
         int n = this.capitalLevel(c);
         return level > n ? "Талант уровня " + level + " откроется на " + level + " уровне культуры столицы (сейчас " + n + ")." : null;
      }
   }

   /** Выбрать талант. Возвращает текст ошибки (и пишет его в чат) или null. */
   public String choose(Player p, Civilization c, int level, int choice) {
      String why = this.blocker(p, c, level, choice);
      if (why != null) {
         Msg.err(p, why);
         return why;
      }

      this.of(c)[level] = choice;
      this.save();
      this.ctx.effects.invalidate();
      this.ctx.townSvc.tellCiv(c, "§d§lТалант уровня " + level + " «" + LEVEL[level - 1] + "»: §f" + TEXT[level - 1][choice - 1]);
      this.fireChanged(c);
      return null;
   }

   /** Строка статуса уровня для меню. */
   public String status(Civilization c, int lv) {
      int ch = this.of(c)[lv];
      int n = this.capitalLevel(c);
      if (ch > 0) {
         return "§a✔ " + TEXT[lv - 1][ch - 1];
      } else {
         return lv <= n ? "§eдоступен к выбору" : "§8уровень культуры столицы " + lv;
      }
   }

   // ------------------------------------------------------------------ меню

   /** Открыть меню талантов: мод → окно-сундук (ресурспак) → диалоги. */
   public void openMenu(Player p, Civilization c) {
      if (this.ctx.treeMod.hasTalents(p)) {
         this.ctx.treeMod.openTalents(p, c);
      } else if (PackHud.hasPack(p) && this.ctx.talentGui.available()) {
         this.ctx.talentGui.open(p, c, null);
      } else {
         this.dialogLevels(p, c);
      }
   }

   private void dialogLevels(Player p, Civilization c) {
      List<String> lines = new ArrayList<>();
      lines.add("§7Столица: §f" + this.capitalLevel(c) + "§7 уровень культуры · доступно к выбору: §e" + this.openLevels(c).size());
      List<Ui.Button> b = new ArrayList<>();

      for (int lv = 1; lv <= LEVELS; lv++) {
         int level = lv;
         boolean pickable = this.of(c)[lv] == 0 && lv <= this.capitalLevel(c) && this.canChoose(p, c);
         b.add(new Ui.Button((pickable ? "§e" : "§f") + lv + ". " + LEVEL[lv - 1], this.status(c, lv), pickable ? pl -> this.dialogChoices(pl, c, level) : null));
      }

      b.add(new Ui.Button("§b? Вики", "§7Таланты в вики", pl -> this.ctx.wiki.open(pl, "sec:talent:0")));
      Ui.menu(p, "§dТаланты «" + c.name() + "»", lines, null, b, 2);
   }

   private void dialogChoices(Player p, Civilization c, int level) {
      List<Ui.Button> b = new ArrayList<>();

      for (int i = 1; i <= 3; i++) {
         int choice = i;
         b.add(new Ui.Button("§e" + i + "§7 — " + TEXT[level - 1][i - 1], "§7Выбор окончательный", pl -> this.dialogConfirm(pl, c, level, choice)));
      }

      b.add(new Ui.Button("§7← Назад", null, pl -> this.dialogLevels(pl, c)));
      Ui.menu(p, "§dТалант уровня " + level + " «" + LEVEL[level - 1] + "»", List.of("§7Выберите один из трёх талантов."), null, b, 1);
   }

   private void dialogConfirm(Player p, Civilization c, int level, int choice) {
      List<Ui.Button> b = List.of(new Ui.Button("§aВыбрать", null, pl -> {
         if (this.choose(pl, c, level, choice) == null) {
            this.dialogLevels(pl, c);
         }
      }), new Ui.Button("§7Отмена", null, pl -> this.dialogChoices(pl, c, level)));
      Ui.menu(p, "§dПодтверждение", List.of("§fВыбрать «" + TEXT[level - 1][choice - 1] + "» для уровня " + level + "?", "§cВыбор окончательный."), null, b, 2);
   }

   // ------------------------------------------------------------------ команда

   public void command(Player p, Civilization c, String[] a) {
      String op = a.length == 0 ? "" : a[0].toLowerCase();
      if (op.equals("list")) {
         List<String> l = new ArrayList<>();

         for (int lv = 1; lv <= LEVELS; lv++) {
            l.add("§f" + lv + ". " + LEVEL[lv - 1] + " §7— " + this.status(c, lv));
         }

         Ui.notice(p, "§dТаланты «" + c.name() + "»", l, null);
      } else if (op.equals("choose")) {
         if (a.length >= 3) {
            this.choose(p, c, parse(a[1]), parse(a[2]));
         } else if (a.length == 2) {
            // старая форма: /civ talent choose <1-3> — на самом низком невыбранном открытом уровне
            int lv = this.open(c);
            if (lv == 0) {
               throw Msg.fail("Сейчас выбирать нечего: все открытые таланты выбраны.");
            }

            this.choose(p, c, lv, parse(a[1]));
         } else {
            this.openMenu(p, c);
         }
      } else {
         this.openMenu(p, c);
      }
   }

   private static int parse(String s) {
      try {
         return Integer.parseInt(s);
      } catch (NumberFormatException e) {
         return -1;
      }
   }

   // ------------------------------------------------------------------ напоминания

   private void remind(Civilization c) {
      int k = this.openLevels(c).size();
      if (k > 0) {
         for (java.util.UUID id : c.leaders()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
               Msg.info(p, "§dДоступно талантов к выбору: " + k + " — /civ talent");
            }
         }
      }
   }

   public void hourly() {
      for (Civilization c : this.ctx.civ.civs.values()) {
         int lv = this.capitalLevel(c);
         Integer was = this.seenLevel.put(c.key(), lv);
         if (was != null && lv > was) {
            this.ctx.townSvc.tellCiv(c, "§d§lСтолица достигла " + lv + " уровня культуры — открыт новый талант: /civ talent");
            this.fireChanged(c);
         }

         this.remind(c);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
         if (p.isOnline()) {
            this.ctx.townSvc.showMayorNotes(p);
            Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
            if (c != null && c.isLeader(p.getUniqueId()) && !this.openLevels(c).isEmpty()) {
               Msg.info(p, "§dДоступно талантов к выбору: " + this.openLevels(c).size() + " — /civ talent");
            }
         }
      }, 100L);
   }

   // ------------------------------------------------------------------ хранение

   public void load() {
      this.chosen.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String k : y.getKeys(false)) {
            int[] v = new int[LEVELS + 1];
            List<Integer> l = y.getIntegerList(k);

            for (int i = 0; i < Math.min(LEVELS + 1, l.size()); i++) {
               v[i] = l.get(i);
            }

            this.chosen.put(k, v);
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, int[]> e : this.chosen.entrySet()) {
         List<Integer> l = new ArrayList<>();

         for (int v : e.getValue()) {
            l.add(v);
         }

         y.set(e.getKey(), l);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("talents.yml: " + e.getMessage());
      }
   }
}
