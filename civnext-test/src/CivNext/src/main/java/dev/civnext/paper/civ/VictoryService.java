package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

public final class VictoryService {
   public static final List<VictoryService.Kind> KINDS = List.of(
      new VictoryService.Kind("religious", "Религиозная", 21, true),
      new VictoryService.Kind("economic", "Экономическая", 21, true),
      new VictoryService.Kind("diplomatic", "Дипломатическая", 21, true),
      new VictoryService.Kind("cultural", "Культурная", 21, true),
      new VictoryService.Kind("scientific", "Научная", 21, true),
      new VictoryService.Kind("domination", "Доминационная", 14, false)
   );
   private final CivContext ctx;
   private final File file;
   private final Map<String, Long> started = new LinkedHashMap<>();
   private String winner;

   public VictoryService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "victory.yml");
   }

   private boolean wonderIn(Civilization c, String id, boolean capitalOnly) {
      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(id) && !(s.hp() <= 0.0)) {
            Town t = this.ctx.civ.town(s.town());
            if (t != null && c.key().equals(t.civ()) && !t.captured() && (!capitalOnly || t.name().equalsIgnoreCase(c.capital()))) {
               return true;
            }
         }
      }

      return false;
   }

   public String unmet(Civilization c, VictoryService.Kind k) {
      return switch (k.id()) {
         case "religious" -> this.ctx.religion.religionOf(c) == null
            ? "нет религии"
            : (
               !this.wonderIn(c, "w_notre_dame", false)
                  ? "нужен Нотр-Дам в незахваченном городе"
                  : (
                     this.ctx.religion.points(c) < 45000.0
                        ? "очков религии " + Msg.num(this.ctx.religion.points(c)) + " из 45 000"
                        : (this.ctx.religion.state(c).place != 1 ? "нужно 1-е место в религии" : null)
                  )
            );
         case "economic" -> !this.wonderIn(c, "w_world_bank", false)
            ? "нужен Всемирный банк в незахваченном городе"
            : (
               this.ctx
                     .civ
                     .townsOf(c)
                     .stream()
                     .anyMatch(t -> !t.captured() && this.ctx.wonders.pairIn(t, "w_world_bank", "w_world_bank") && this.ctx.bank.bankLevel(t) >= 10)
                  ? null
                  : "улучшите банк города со Всемирным банком до максимума (10)"
            );
         case "diplomatic" -> this.wonderIn(c, "w_council_of_eight", false) ? null : "нужен Совет Восьми в незахваченном городе";
         case "cultural" -> {
            if (!this.wonderIn(c, "w_burj_al_arab", false)) {
               yield "нужен Бурдж Аль Араб в незахваченном городе";
            } else {
               double culture = this.ctx.civ.townsOf(c).stream().filter(Town::nativeTown).mapToDouble(t -> t.get(Town.Resource.CULTURE)).sum();
               yield culture >= 1.3E7 ? null : "культура родных городов " + Msg.num(culture) + " из 13 000 000";
            }
         }
         case "scientific" -> {
            if (!this.ctx.space.hasShuttle(c, true)) {
               yield "нужен Космический Шаттл в столице";
            } else if (this.ctx.space.completed(c) < SpaceService.MISSIONS.size()) {
               yield "нужна последняя космическая миссия (" + this.ctx.space.completed(c) + "/7)";
            } else {
               double b = 0.0;

               for (Town t : this.ctx.civ.townsOf(c)) {
                  b += Math.max(0.0, t.lastHour(Town.Resource.BEAKERS)) * (t.nativeTown() ? 1.0 : 0.3);
               }

               yield b >= 20000.0 ? null : "науки " + Msg.num(b) + " из 20 000";
            }
         }
         case "domination" -> {
            java.util.Map<String, Double> pts = this.points();
            List<Civilization> all = new ArrayList<>(this.ctx.civ.civs.values());
            all.removeIf(Civilization::conquered);
            all.sort(Comparator.<Civilization>comparingDouble(x -> pts.getOrDefault(x.key(), 0.0)).reversed());
            if (!all.isEmpty() && all.get(0) == c) {
               double second = all.size() > 1 ? pts.getOrDefault(all.get(1).key(), 0.0) : 0.0;
               long wonders = this.ctx
                  .structures
                  .values()
                  .stream()
                  .filter(s -> s.def().wonder() && s.hp() > 0.0 && this.ctx.civ.town(s.town()) != null && c.key().equals(this.ctx.civ.town(s.town()).civ()))
                  .count();
               yield !(pts.getOrDefault(c.key(), 0.0) < second * 9.0) && (second != 0.0 || all.size() <= 1)
                  ? (wonders >= 6L ? null : "чудес света " + wonders + " из 6")
                  : "очков нужно в 9 раз больше, чем у второй";
            } else {
               yield "нужно 1-е место по очкам";
            }
         }
         default -> "?";
      };
   }

   public boolean available(VictoryService.Kind k) {
      long days = (long)this.ctx.plugin.getConfig().getDouble("victory.start-after-days", 21.0);
      return !k.delayed() || System.currentTimeMillis() - this.ctx.events.phaseStart() >= days * 86400000L;
   }

   public boolean anyCountdown() {
      return !this.started.isEmpty();
   }

   /** Очки цивилизаций: на время одной проверки/показа — посчитаны один раз (иначе сортировка пересчитывает их N² раз). */
   private java.util.Map<String, Double> pointsCache;

   private java.util.Map<String, Double> points() {
      return this.pointsCache != null ? this.pointsCache : this.ctx.research.allPoints();
   }

   public void check() {
      this.pointsCache = this.ctx.research.allPoints();

      try {
         this.checkNow();
      } finally {
         this.pointsCache = null;
      }
   }

   private void checkNow() {
      if (this.winner == null) {
         long now = System.currentTimeMillis();

         for (Civilization c : List.copyOf(this.ctx.civ.civs.values())) {
            if (!c.conquered() && !c.province()) {
               for (VictoryService.Kind k : KINDS) {
                  String key = c.key() + "|" + k.id();
                  boolean ok = this.available(k) && this.unmet(c, k) == null;
                  Long st = this.started.get(key);
                  if (ok && st == null) {
                     this.started.put(key, now);
                     Bukkit.broadcast(
                        Component.text(
                           "§6[Civ] §r§6§l\ud83c\udfc6 «" + c.name() + "» начинает отсчёт к " + k.name().toLowerCase() + " победе: " + k.days() + " дней!"
                        )
                     );
                  } else if (!ok && st != null) {
                     this.started.remove(key);
                     Bukkit.broadcast(Component.text("§6[Civ] §r§7Отсчёт «" + c.name() + "» к " + k.name().toLowerCase() + " победе прерван."));
                  } else if (ok && now - st >= k.days() * 86400000L) {
                     this.winner = c.name() + " (" + k.name() + ")";
                     Bukkit.broadcast(
                        Component.text(
                           "§6[Civ] §r§6§l\ud83c\udfc6\ud83c\udfc6\ud83c\udfc6 ПОБЕДА! «"
                              + c.name()
                              + "» одерживает "
                              + k.name().toLowerCase()
                              + " победу! Сессия окончена."
                        )
                     );
                  }
               }
            }
         }

         this.save();
      }
   }

   public void show(Player p) {
      List<String> l = new ArrayList<>();
      if (this.winner != null) {
         l.add("§6§lПобедитель: " + this.winner);
      }

      long now = System.currentTimeMillis();
      this.pointsCache = this.ctx.research.allPoints();

      for (Civilization c : this.ctx.civ.civs.values()) {
         if (!c.province() && !c.conquered()) {
            l.add("§d" + c.name() + ":");

            for (VictoryService.Kind k : KINDS) {
               Long st = this.started.get(c.key() + "|" + k.id());
               String why = this.unmet(c, k);
               String state = st != null
                  ? "§aотсчёт: осталось " + Msg.duration(k.days() * 86400000L - (now - st))
                  : (
                     !this.available(k)
                        ? "§8откроется через " + Msg.duration(1814400000L - (now - this.ctx.events.phaseStart()))
                        : (why == null ? "§eусловия выполнены" : "§8" + why)
                  );
               l.add("  §7" + k.name() + ": " + state);
            }
         }
      }

      this.pointsCache = null;
      if (l.isEmpty()) {
         l.add("§7Цивилизаций пока нет.");
      }

      Ui.notice(p, "§6Победы", l, null);
   }

   public void load() {
      this.started.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         this.winner = y.getString("winner");
         ConfigurationSection s = y.getConfigurationSection("started");
         if (s != null) {
            for (String k : s.getKeys(false)) {
               this.started.put(k.replace('+', '|'), s.getLong(k));
            }
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("winner", this.winner);

      for (Entry<String, Long> e : this.started.entrySet()) {
         y.set("started." + e.getKey().replace('|', '+'), e.getValue());
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("victory.yml: " + e.getMessage());
      }
   }

   public record Kind(String id, String name, int days, boolean delayed) {
   }
}
