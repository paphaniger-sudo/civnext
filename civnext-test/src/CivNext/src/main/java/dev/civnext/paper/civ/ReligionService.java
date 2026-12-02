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
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

public final class ReligionService {
   public static final Map<String, ReligionService.Religion> ALL = new LinkedHashMap<>();
   private final CivContext ctx;
   private final File file;
   private final Map<String, ReligionService.State> states = new LinkedHashMap<>();

   private static void put(ReligionService.Religion r) {
      ALL.put(r.id(), r);
   }

   public ReligionService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "religion.yml");
   }

   public ReligionService.State state(Civilization c) {
      return this.states.computeIfAbsent(c.key(), k -> new ReligionService.State());
   }

   public ReligionService.Religion religionOf(Civilization c) {
      if (c == null) {
         return null;
      }

      ReligionService.State s = this.states.get(c.key());
      return s != null && s.religion != null ? ALL.get(s.religion) : null;
   }

   public double strength(Civilization c) {
      ReligionService.State s = c == null ? null : this.states.get(c.key());
      if (s == null || s.religion == null || s.place <= 0) {
         return 0.0;
      } else {
         return s.place == 1 ? 1.0 : Math.max(0.0, (100 - (10 + 5 * s.place)) / 100.0);
      }
   }

   public double buff(Civilization c, String religion) {
      ReligionService.Religion r = this.religionOf(c);
      return r != null && r.id().equals(religion) ? this.strength(c) : 0.0;
   }

   public double cost(Civilization c) {
      return this.ctx.plugin.getConfig().getDouble("religion.base-cost", 10000.0) * (1.0 + 0.075 * this.ctx.civ.townsOf(c).size());
   }

   public String blocker(Civilization c, ReligionService.Religion r) {
      List<Town> own = this.ctx.civ.townsOf(c).stream().filter(t -> !t.captured()).toList();

      return switch (r.id()) {
         case "atheism" -> this.ctx.research.beakersPerHour(c) >= 1500.0
            ? null
            : "нужно 1500 науки в час (сейчас " + Msg.num(this.ctx.research.beakersPerHour(c)) + ")";
         case "buddhism" -> own.stream().mapToDouble(t -> t.get(Town.Resource.CULTURE)).sum() >= 100000.0
            ? null
            : "нужно 100 000 культуры в незахваченных городах";
         case "islam" -> this.ctx.civ.townsOf(c).size() >= 6 ? null : "нужно минимум 6 городов";
         case "orthodoxy" -> this.ctx.civ.townsOf(c).size() >= 5 ? null : "нужно минимум 5 городов";
         case "catholicism" -> this.count(own, "trommel") >= 5 ? null : "нужно 5 работающих Дробилок";
         case "protestantism" -> this.count(own, "cottage") >= 5 ? null : "нужно 5 работающих Коттеджей";
         case "paganism" -> "aztec".equals(this.ctx.nations.of(c)) ? null : "нужна нация «Ацтеки»";
         default -> "неизвестная религия";
      };
   }

   private int count(List<Town> towns, String id) {
      int n = 0;

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals(id) && !(s.hp() <= 0.0)) {
            for (Town t : towns) {
               if (t.name().equalsIgnoreCase(s.town())) {
                  n++;
               }
            }
         }
      }

      return n;
   }

   public void command(Player p, Civilization c, String[] a) {
      String op = a.length == 0 ? "info" : a[0].toLowerCase(Locale.ROOT);
      ReligionService.State s = this.state(c);
      switch (op) {
         case "info":
         case "list": {
            List<String> l = new ArrayList<>();
            ReligionService.Religion cur = this.religionOf(c);
            l.add("§7Религия: §f" + (cur == null ? "нет" : cur.name() + " §7(" + cur.buff() + ")"));
            l.add(
               "§7Очки религии: §f"
                  + Msg.num(s.points)
                  + "§7, место: §f"
                  + (s.place > 0 ? s.place : "—")
                  + "§7, сила баффа: §f"
                  + Math.round(this.strength(c) * 100.0)
                  + "%"
            );
            l.add("§7В час: §f" + Msg.num(this.perHour(c)));
            if (s.pending != null) {
               l.add("§eСмена на «" + ALL.get(s.pending).name() + "» через " + Msg.duration(Math.max(0L, s.pendingAt - System.currentTimeMillis())));
            }

            l.add("");
            l.add("§7Цена открытия: §6" + Msg.coins(this.cost(c)) + "§7 (из казны цивилизации)");

            for (ReligionService.Religion r : ALL.values()) {
               String why = this.blocker(c, r);
               l.add((why == null ? "§a" : "§8") + r.name() + " §7— " + r.buff() + (why == null ? "" : " §8(" + why + ")"));
            }

            l.add("§7Открыть: §f/civ religion <название> yes§7, сменить: §f/civ religion change <название> yes");
            Ui.notice(p, "§eРелигия «" + c.name() + "»", l, null);
            break;
         }
         case "change": {
            if (a.length < 3 || !a[2].equalsIgnoreCase("yes")) {
               throw Msg.fail("/civ religion change <название> yes");
            }

            if (s.religion == null) {
               throw Msg.fail("У цивилизации ещё нет религии — откройте: /civ religion <название> yes.");
            }

            ReligionService.Religion r = this.find(a[1]);
            if (r.id().equals(s.religion)) {
               throw Msg.fail("Это ваша религия.");
            }

            this.manager(p, c);
            String why = this.blocker(c, r);
            if (why != null) {
               throw Msg.fail(r.name() + ": " + why + ".");
            }

            if (!c.withdraw(this.cost(c))) {
               throw Msg.fail("В казне цивилизации нет " + Msg.coins(this.cost(c)) + ".");
            }

            long hours = Math.min(24, Math.max(1, this.ctx.civ.townsOf(c).size()));
            s.pending = r.id();
            s.pendingAt = System.currentTimeMillis() + hours * 3600000L;
            this.save();
            this.ctx.townSvc.tellCiv(c, "§eСмена религии на «" + r.name() + "» через " + hours + " ч.");
            break;
         }
         default: {
            if (a.length < 2 || !a[1].equalsIgnoreCase("yes")) {
               throw Msg.fail("/civ religion [info] | <название> yes | change <название> yes");
            }

            ReligionService.Religion r = this.find(a[0]);
            this.manager(p, c);
            if (s.religion != null) {
               throw Msg.fail("Религия уже открыта — сменить: /civ religion change <название> yes.");
            }

            String why = this.blocker(c, r);
            if (why != null) {
               throw Msg.fail(r.name() + ": " + why + ".");
            }

            if (!c.withdraw(this.cost(c))) {
               throw Msg.fail("В казне цивилизации нет " + Msg.coins(this.cost(c)) + ".");
            }

            s.religion = r.id();
            s.place = (int)this.states.values().stream().filter(x -> x.religion != null).count();
            this.save();
            this.ctx.effects.invalidate();
            this.ctx.townSvc.tellCiv(c, "§6§lОткрыта религия «" + r.name() + "»! §7" + r.buff() + " (место " + s.place + ").");
         }
      }
   }

   private void manager(Player p, Civilization c) {
      if (!c.isLeader(p.getUniqueId())) {
         throw Msg.fail("Религией управляют лидеры цивилизации.");
      }
   }

   private ReligionService.Religion find(String q) {
      for (ReligionService.Religion r : ALL.values()) {
         if (r.id().equalsIgnoreCase(q) || r.name().equalsIgnoreCase(q)) {
            return r;
         }
      }

      throw Msg.fail("Нет религии «" + q + "». Есть: " + String.join(", ", ALL.values().stream().map(ReligionService.Religion::name).toList()));
   }

   public double perHour(Civilization c) {
      double sum = 0.0;

      for (Town t : this.ctx.civ.townsOf(c)) {
         sum += Math.max(0.0, t.lastHour(Town.Resource.RELIGION));
      }

      return sum * (1.0 + this.ctx.talents.value(c, 3, 1, 0.2)) * this.ctx.events.religionFactor();
   }

   public void minuteTick() {
      long now = System.currentTimeMillis();

      for (Civilization c : this.ctx.civ.civs.values()) {
         ReligionService.State s = this.states.get(c.key());
         if (s != null || !(this.perHour(c) <= 0.0)) {
            s = this.state(c);
            if (s.pending != null && now >= s.pendingAt) {
               s.religion = s.pending;
               s.pending = null;
               s.pausedUntil = now + 86400000L;
               this.ctx.effects.invalidate();
               this.ctx.townSvc.tellCiv(c, "§6Новая религия: «" + ALL.get(s.religion).name() + "». Сутки цивилизация не получает очков религии.");
            }

            if (now >= s.pausedUntil) {
               s.points = s.points + this.perHour(c) / 60.0;
            }
         }
      }
   }

   public void daily() {
      List<Entry<String, ReligionService.State>> list = new ArrayList<>(this.states.entrySet());
      list.removeIf(ex -> ((ReligionService.State)ex.getValue()).religion == null || !this.ctx.civ.civs.containsKey(ex.getKey()));
      list.sort(Comparator.<Entry<String, ReligionService.State>>comparingDouble(ex -> ((ReligionService.State)ex.getValue()).points).reversed());

      for (int i = 0; i < list.size(); i++) {
         list.get(i).getValue().place = i + 1;
      }

      for (Entry<String, ReligionService.State> e : list) {
         Civilization c = this.ctx.civ.civs.get(e.getKey());
         ReligionService.State s = e.getValue();
         ReligionService.Religion r = ALL.get(s.religion);

         boolean lost = switch (r.id()) {
            case "paganism" -> c.conquered();
            case "islam" -> this.ctx.civ.townsOf(c).size() < 3;
            default -> false;
         };
         if (lost) {
            this.ctx.townSvc.tellCiv(c, "§c§lЦивилизация утратила религию «" + r.name() + "».");
            s.religion = null;
            s.place = 0;
            s.pending = null;
         }
      }

      this.save();
      this.ctx.effects.invalidate();
   }

   public void load() {
      this.states.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            if (s != null) {
               ReligionService.State st = new ReligionService.State();
               st.religion = s.getString("religion");
               st.points = s.getDouble("points");
               st.place = s.getInt("place");
               st.pending = s.getString("pending");
               st.pendingAt = s.getLong("pending-at");
               st.pausedUntil = s.getLong("paused-until");
               this.states.put(k, st);
            }
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, ReligionService.State> e : this.states.entrySet()) {
         ReligionService.State s = e.getValue();
         y.set(e.getKey() + ".religion", s.religion);
         y.set(e.getKey() + ".points", s.points);
         y.set(e.getKey() + ".place", s.place);
         y.set(e.getKey() + ".pending", s.pending);
         y.set(e.getKey() + ".pending-at", s.pendingAt);
         y.set(e.getKey() + ".paused-until", s.pausedUntil);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("religion.yml: " + e.getMessage());
      }
   }

   public double points(Civilization c) {
      ReligionService.State s = this.states.get(c.key());
      return s == null ? 0.0 : s.points;
   }

   static {
      put(new ReligionService.Religion("atheism", "Атеизм", "минимум 1500 науки (в час)", "+160 науки в каждый город"));
      put(new ReligionService.Religion("buddhism", "Буддизм", "минимум 100 000 культуры в незахваченных городах", "+30% культуры в каждый город"));
      put(new ReligionService.Religion("islam", "Ислам", "минимум 6 городов", "коттеджи не потребляют сырую свинину; +50% к срабатыванию панча"));
      put(new ReligionService.Religion("catholicism", "Католицизм", "минимум 5 работающих Дробилок", "+40% к эффективности Дробилок"));
      put(new ReligionService.Religion("orthodoxy", "Православие", "минимум 5 городов", "−2 несчастья в каждый город"));
      put(new ReligionService.Religion("protestantism", "Протестантизм", "минимум 5 работающих Коттеджей", "+60% к доходу коттеджей"));
      put(new ReligionService.Religion("paganism", "Язычество", "нация «Ацтеки»", "нет несчастья за захваченные города и дебаффа их науки"));
   }

   public record Religion(String id, String name, String need, String buff) {
   }

   public static final class State {
      String religion;
      double points;
      int place;
      String pending;
      long pendingAt;
      long pausedUntil;

      public void religion(String id) {
         this.religion = id;
      }

      public void place(int p) {
         this.place = p;
      }

      public void points(double v) {
         this.points = v;
      }
   }
}
