package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class WonderService {
   private final CivContext ctx;
   private final File file;
   private final Map<String, Map<String, Double>> architects = new HashMap<>();

   public WonderService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "wonders.yml");
   }

   public static boolean national(StructureDef d) {
      return d.id().startsWith("nw_");
   }

   public String blocker(StructureDef d, Town t, Civilization c) {
      if (!d.wonder()) {
         return null;
      }

      if (national(d)) {
         for (StructureInstance s : this.ctx.structures.values()) {
            Town o = this.ctx.civ.town(s.town());
            if (s.def().id().equals(d.id()) && o != null && c.key().equals(o.civ())) {
               return "национальное чудо уже есть в цивилизации (" + o.name() + ")";
            }
         }

         for (ConstructionService.Job j : this.ctx.construction.jobs.values()) {
            Town o = this.ctx.civ.town(j.town);
            if (j.def.id().equals(d.id()) && o != null && c.key().equals(o.civ())) {
               return "это чудо уже строится в " + o.name();
            }
         }
      } else {
         for (StructureInstance s : this.ctx.structures.values()) {
            if (s.def().id().equals(d.id()) && s.hp() > 0.0) {
               return "чудо уже построено (" + s.town() + ")";
            }
         }

         for (ConstructionService.Job j : this.ctx.construction.jobs.values()) {
            Town o = this.ctx.civ.town(j.town);
            if (j.def.id().equals(d.id()) && o != null && c.key().equals(o.civ())) {
               return "ваша цивилизация уже строит это чудо (" + o.name() + ")";
            }
         }
      }

      int max = this.ctx.plugin.getConfig().getInt("wonders.per-town", 2);
      long here = this.ctx.structures.values().stream().filter(s -> s.def().wonder() && s.town().equalsIgnoreCase(t.name())).count()
         + this.ctx.construction.jobs.values().stream().filter(j -> j.def.wonder() && j.town.equalsIgnoreCase(t.name())).count();
      return here >= max ? "в городе уже " + here + " чуда (лимит " + max + ")" : null;
   }

   public double hammerFactor(StructureDef d, Civilization c) {
      return c != null && d.wonder() ? 1.0 - this.architects.getOrDefault(c.key(), Map.of()).getOrDefault(d.id(), 0.0) : 1.0;
   }

   public void progress(ConstructionService.Job j, double before) {
      if (j.def.wonder()) {
         int a = (int)Math.floor(before * 20.0);
         int b = (int)Math.floor(j.progress() * 20.0);
         if (b > a && b < 20) {
            Town t = this.ctx.civ.town(j.town);
            Civilization c = t == null ? null : this.ctx.civ.civOf(t);
            Bukkit.broadcast(
               Component.text("§6[Civ] §r§6Чудо света «" + j.def.nameRu() + "» строит " + (c == null ? j.town : "«" + c.name() + "»") + ": §f" + b * 5 + "%")
            );
         }
      }
   }

   public void completed(StructureInstance si) {
      if (si.def().wonder()) {
         Town win = this.ctx.civ.town(si.town());
         Civilization wc = win == null ? null : this.ctx.civ.civOf(win);
         if (wc != null) {
            this.architects.getOrDefault(wc.key(), new HashMap<>()).remove(si.def().id());
            this.save();
         }

         Bukkit.broadcast(
            Component.text(
               "§6[Civ] §r§6§l★ Чудо света «" + si.def().nameRu() + "» построено" + (wc == null ? "" : ": «" + wc.name() + "», город " + si.town()) + "!"
            )
         );
         if (!national(si.def())) {
            for (ConstructionService.Job j : List.copyOf(this.ctx.construction.jobs.values())) {
               if (j.def.id().equals(si.def().id())) {
                  Town t = this.ctx.civ.town(j.town);
                  Civilization c = t == null ? null : this.ctx.civ.civOf(t);
                  double refund = Math.round(this.ctx.buildRules.cost(j.def, t == null ? win : t) * 0.5);
                  double bonus = Math.min(0.5, Math.floor(j.progress() * 100.0 / 2.0) / 100.0);
                  this.ctx.construction.abort(j);
                  if (t != null) {
                     t.add(Town.Resource.COINS, refund);
                     this.ctx
                        .townSvc
                        .tell(
                           t,
                           "§c«"
                              + si.def().nameRu()
                              + "» построили раньше — наша стройка разрушена. Возвращено "
                              + Msg.coins(refund)
                              + ", опыт архитекторов: −"
                              + Math.round(bonus * 100.0)
                              + "% молоточков на следующую попытку."
                        );
                  }

                  if (c != null && bonus > 0.0) {
                     Map<String, Double> m = this.architects.computeIfAbsent(c.key(), k -> new HashMap<>());
                     m.merge(si.def().id(), bonus, Math::max);
                     this.save();
                  }
               }
            }
         }
      }
   }

   public boolean pair(Civilization c, String a, String b) {
      if (c == null) {
         return false;
      }

      for (Town t : this.ctx.civ.townsOf(c)) {
         if (this.pairIn(t, a, b)) {
            return true;
         }
      }

      return false;
   }

   /** Есть ли у цивилизации целое здание (чудо) с данным id. */
   public boolean civHas(Civilization c, String id) {
      if (c == null) {
         return false;
      } else {
         for (StructureInstance s : this.ctx.structures.values()) {
            if (s.def().id().equals(id) && s.hp() > 0.0) {
               Town t = this.ctx.civ.town(s.town());
               if (t != null && c.key().equals(t.civ())) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   /** Есть ли у города целое здание с данным id. */
   public boolean townHas(Town t, String id) {
      if (t == null) {
         return false;
      } else {
         for (StructureInstance s : this.ctx.structures.values()) {
            if (s.def().id().equals(id) && s.hp() > 0.0 && s.town().equalsIgnoreCase(t.name())) {
               return true;
            }
         }

         return false;
      }
   }

   /** Владелец чуда (цивилизация), если оно построено и цело. */
   public Civilization ownerOf(String id) {
      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(id) && s.hp() > 0.0) {
            Town t = this.ctx.civ.town(s.town());
            if (t != null) {
               return this.ctx.civ.civOf(t);
            }
         }
      }

      return null;
   }

   public boolean pairIn(Town t, String a, String b) {
      boolean ha = false;
      boolean hb = false;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name()) && !(s.hp() <= 0.0)) {
            if (s.def().id().equals(a)) {
               ha = true;
            }

            if (s.def().id().equals(b)) {
               hb = true;
            }
         }
      }

      return ha && hb;
   }

   public double civBeakersPct(Civilization c) {
      return this.pair(c, "w_great_library", "w_world_university") ? 0.1 : 0.0;
   }

   public double civHammersPct(Civilization c) {
      return this.pair(c, "w_great_library", "w_notre_dame") ? 0.15 : 0.0;
   }

   public double controlPct(Civilization c) {
      return (this.pair(c, "w_great_library", "w_chichen_itza") ? 0.3 : 0.0) + (this.civHas(c, "w_chichen_itza") ? 0.1 : 0.0);
   }

   /** Дополнительные очки контрольных блоков города (Замок Нойшванштайн: +2 городу, где он стоит). */
   public int controlExtra(Town t) {
      return this.townHas(t, "w_neuschwanstein") ? 2 : 0;
   }

   /** Бонус урона игрока по структурам/контрольным блокам (Замок Химедзи: +1). */
   public int structureDamageBonus(Civilization c) {
      return this.civHas(c, "w_himeji_castle") ? 1 : 0;
   }

   public double growthPct(Town t) {
      return this.pairIn(t, "w_tree_of_life", "w_hanging_gardens") ? 0.35 : 0.0;
   }

   public double cultureNeedFactor(Town t) {
      return this.pairIn(t, "w_tree_of_life", "w_burj_al_arab") ? 0.9 : 1.0;
   }

   public boolean cottagePreservative(Civilization c) {
      return this.pair(c, "w_world_bank", "w_pyramid");
   }

   /** Множитель дохода коттеджей: Висячие сады +100%, Пирамида +20%, Ост-Индская компания +10%. */
   public double cottageMult(Civilization c) {
      return 1.0 + (this.civHas(c, "w_hanging_gardens") ? 1.0 : 0.0) + (this.civHas(c, "w_pyramid") ? 0.2 : 0.0) + (this.civHas(c, "nw_east_india_company") ? 0.1 : 0.0);
   }

   /** Множитель потребления еды коттеджами: Пирамида −15%, ультра «Всемирный банк + Пирамида» −25%. */
   public double cottageFoodFactor(Civilization c) {
      double f = 1.0;
      if (this.civHas(c, "w_pyramid")) {
         f -= 0.15;
      }

      if (this.pair(c, "w_world_bank", "w_pyramid")) {
         f -= 0.1;
      }

      return Math.max(0.5, f);
   }

   /** Множитель молоточков шахт и рыбных ферм: Висячие сады +100%. */
   public double mineMult(Civilization c) {
      return this.civHas(c, "w_hanging_gardens") ? 2.0 : 1.0;
   }

   /** Множитель дохода банка: Ост-Индская компания +10%. */
   public double bankMult(Civilization c) {
      return this.civHas(c, "nw_east_india_company") ? 1.1 : 1.0;
   }

   public List<String> bonuses(Town t) {
      List<String> l = new ArrayList<>();
      Civilization c = this.ctx.civ.civOf(t);
      l.add("§e=== Бонусы при строительстве ===");
      l.add("§7Суета (торговые ресурсы): " + (this.ctx.trade.buff(t, "hustle") > 0 ? "§a−7,5% молоточков" : "§8нет"));
      l.add("§e=== Опыт архитекторов (молоточки) ===");
      Map<String, Double> m = c == null ? Map.of() : this.architects.getOrDefault(c.key(), Map.of());
      if (m.isEmpty()) {
         l.add("§8нет");
      }

      for (Entry<String, Double> e : m.entrySet()) {
         l.add(
            "§7"
               + (this.ctx.catalog.containsKey(e.getKey()) ? this.ctx.catalog.get(e.getKey()).nameRu() : e.getKey())
               + ": §a−"
               + Math.round(e.getValue() * 100.0)
               + "%"
         );
      }

      l.add("§e=== Ультра баффы ===");
      String[][] pairs = new String[][]{
         {"w_great_library", "w_world_university", "наука цивилизации +10%"},
         {"w_great_library", "w_chichen_itza", "прочность КБ +30%"},
         {"w_great_library", "w_notre_dame", "молоточки цивилизации +15%"},
         {"w_tree_of_life", "w_hanging_gardens", "урожайность города +35%"},
         {"w_colossus", "w_chichen_itza", "+1 сердце жителям цивилизации"},
         {"w_tree_of_life", "w_burj_al_arab", "культура для уровня −10%"},
         {"w_world_bank", "w_pyramid", "коттеджи цивилизации едят −25%"}
      };

      for (String[] p : pairs) {
         boolean on = this.pairIn(t, p[0], p[1]);
         l.add((on ? "§a✔ " : "§8") + this.ctx.catalog.get(p[0]).nameRu() + " + " + this.ctx.catalog.get(p[1]).nameRu() + " — " + p[2]);
      }

      return l;
   }

   public void load() {
      this.architects.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String c : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(c);
            if (s != null) {
               Map<String, Double> m = new HashMap<>();

               for (String w : s.getKeys(false)) {
                  m.put(w, s.getDouble(w));
               }

               this.architects.put(c, m);
            }
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, Map<String, Double>> e : this.architects.entrySet()) {
         for (Entry<String, Double> w : e.getValue().entrySet()) {
            y.set(e.getKey() + "." + w.getKey(), w.getValue());
         }
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("wonders.yml: " + e.getMessage());
      }
   }
}
