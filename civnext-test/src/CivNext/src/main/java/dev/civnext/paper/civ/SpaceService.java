package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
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
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class SpaceService {
   public static final List<SpaceService.Mission> MISSIONS = List.of(
      new SpaceService.Mission("Запуск орбитального спутника", "V-2", 75000.0, parts("satellite", 1, "fuel_tanks", 1, "engines", 1), "16 × T1 меркурий"),
      new SpaceService.Mission("Полёт на Луну", "Сатурн-5", 150000.0, parts("fuel_tanks", 1, "engines", 1, "lander", 1, "station", 1), "32 × T1 меркурий"),
      new SpaceService.Mission(
         "Полёт на Марс", "Polaris A-1", 225000.0, parts("fuel_tanks", 1, "engines", 1, "lander", 1, "station", 1, "habitat", 1), "16 × T2 меркурий"
      ),
      new SpaceService.Mission(
         "Запуск спутника к Солнцу",
         "Р-7",
         300000.0,
         parts("satellite", 1, "fuel_tanks", 2, "engines", 1, "reflector", 1, "equipment", 1),
         "24 × T2 + 8 × T1 меркурий"
      ),
      new SpaceService.Mission(
         "Полёт к границам Солнечной системы",
         "MX Peacekeeper",
         375000.0,
         parts("satellite", 1, "fuel_tanks", 2, "engines", 1, "equipment", 2, "sail", 1),
         "32 × T2 меркурий"
      ),
      new SpaceService.Mission(
         "Warp-прыжок к звезде Betelgeuse",
         "Minuteman LGM-3G",
         750000.0,
         parts("station", 1, "habitat", 1, "reflector", 1, "equipment", 1, "provisions", 1, "warp_core", 1, "warp_engine", 1, "gondolas", 1),
         "10 × T3 меркурий"
      ),
      new SpaceService.Mission(
         "Warp-прыжок к планете Trestellar",
         "Trident II D5",
         1125000.0,
         parts("lander", 1, "station", 1, "habitat", 2, "equipment", 1, "provisions", 1, "warp_core", 1, "warp_engine", 1, "gondolas", 1),
         "18 × T3 + 4 × T2 меркурий"
      )
   );
   public static final Map<String, Map<String, Integer>> RECIPES = new LinkedHashMap<>();
   private final CivContext ctx;
   private final File file;
   private final Map<String, SpaceService.State> states = new HashMap<>();

   private static Map<String, Integer> parts(Object... kv) {
      Map<String, Integer> m = new LinkedHashMap<>();

      for (int i = 0; i < kv.length; i += 2) {
         m.put((String)kv[i], (Integer)kv[i + 1]);
      }

      return m;
   }

   public SpaceService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "space.yml");
   }

   public SpaceService.State state(Civilization c) {
      return this.states.computeIfAbsent(c.key(), k -> new SpaceService.State());
   }

   public int completed(Civilization c) {
      SpaceService.State s = this.states.get(c.key());
      return s == null ? 0 : s.completed;
   }

   public boolean hasShuttle(Civilization c, boolean capitalOnly) {
      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.def().id().equals("w_space_shuttle") && !(s.hp() <= 0.0)) {
            Town t = this.ctx.civ.town(s.town());
            if (t != null && c.key().equals(t.civ()) && !t.captured() && (!capitalOnly || t.name().equalsIgnoreCase(c.capital()))) {
               return true;
            }
         }
      }

      return false;
   }

   public double need(Civilization c, SpaceService.Mission m) {
      return m.cost() * (1.0 - this.ctx.talents.value(c, 5, 2, 0.15));
   }

   public void command(Player p, Civilization c, String[] a) {
      String op = a.length == 0 ? "progress" : a[0].toLowerCase();
      SpaceService.State s = this.state(c);
      switch (op) {
         case "progress":
         case "info":
            List<String> l = new ArrayList<>();
            l.add("§7Завершено миссий: §f" + s.completed + " / " + MISSIONS.size() + (this.hasShuttle(c, false) ? "" : " §c(нет Космического Шаттла)"));
            if (s.completed >= MISSIONS.size()) {
               l.add("§a§lВсе миссии выполнены — доступна научная победа (Шаттл в столице, 20 000 науки).");
            } else {
               SpaceService.Mission m = MISSIONS.get(s.completed);
               l.add("§eСледующая: " + m.name() + " §7(ракета " + m.rocket() + ")");
               l.add("§7Требуется: §c" + Msg.num(this.need(c, m)) + " молоточков§7 и §b" + Msg.num(this.need(c, m)) + " науки");
               if (s.running) {
                  l.add("§aИдёт: молоточки " + Msg.num(s.hammers) + ", наука " + Msg.num(s.beakers));
               } else {
                  List<String> parts = new ArrayList<>();

                  for (Entry<String, Integer> e : m.parts().entrySet()) {
                     parts.add(e.getValue() + " × " + this.itemName("mat_rocket_" + e.getKey()));
                  }

                  l.add("§7Компоненты: §f" + String.join(", ", parts));
               }

               l.add("§7Награда: §f" + m.reward());
            }

            Ui.notice(p, "§bРакетостроение «" + c.name() + "»", l, null);
            break;
         case "launch":
         case "start":
            this.launch(p, c);
            break;
         default:
            throw Msg.fail("/civ space progress | launch");
      }
   }

   private String itemName(String id) {
      ItemDef d = this.ctx.items.catalog().get(id);
      return d == null ? id : d.name();
   }

   public void launch(Player p, Civilization c) {
      if (!c.canManage(p.getUniqueId())) {
         throw Msg.fail("Запускают миссии лидеры и советники.");
      }

      if (!this.hasShuttle(c, false)) {
         throw Msg.fail("Нужен построенный Космический Шаттл в незахваченном городе.");
      }

      SpaceService.State s = this.state(c);
      if (s.running) {
         throw Msg.fail("Миссия уже идёт.");
      }

      if (s.completed >= MISSIONS.size()) {
         throw Msg.fail("Все миссии выполнены.");
      }

      SpaceService.Mission m = MISSIONS.get(s.completed);
      List<String> missing = new ArrayList<>();

      for (Entry<String, Integer> e : m.parts().entrySet()) {
         int have = this.count(p, "mat_rocket_" + e.getKey());
         if (have < e.getValue()) {
            missing.add(e.getValue() - have + " × " + this.itemName("mat_rocket_" + e.getKey()));
         }
      }

      if (!missing.isEmpty()) {
         throw Msg.fail("Не хватает компонентов: " + String.join(", ", missing) + ".");
      }

      for (Entry<String, Integer> e : m.parts().entrySet()) {
         this.take(p, "mat_rocket_" + e.getKey(), e.getValue());
      }

      s.running = true;
      s.hammers = 0.0;
      s.beakers = 0.0;
      this.save();
      Bukkit.broadcast(Component.text("§6[Civ] §r§b\ud83d\ude80 «" + c.name() + "» запускает ракету " + m.rocket() + ": " + m.name() + "!"));
   }

   private int count(Player p, String id) {
      int n = 0;

      for (ItemStack st : p.getInventory().getContents()) {
         ItemDef d = st == null ? null : this.ctx.items.defOf(st);
         if (d != null && d.id().equals(id)) {
            n += st.getAmount();
         }
      }

      return n;
   }

   private void take(Player p, String id, int n) {
      for (ItemStack st : p.getInventory().getContents()) {
         if (n <= 0) {
            return;
         }

         ItemDef d = st == null ? null : this.ctx.items.defOf(st);
         if (d != null && d.id().equals(id)) {
            int k = Math.min(n, st.getAmount());
            st.setAmount(st.getAmount() - k);
            n -= k;
         }
      }
   }

   public void minuteTick() {
      for (Civilization c : this.ctx.civ.civs.values()) {
         SpaceService.State s = this.states.get(c.key());
         if (s != null && s.running && this.hasShuttle(c, false)) {
            double h = 0.0;

            for (Town t : this.ctx.civ.townsOf(c)) {
               if (t.nativeTown()) {
                  h += Math.max(0.0, t.lastHour(Town.Resource.HAMMERS));
               }
            }

            s.hammers += h / 60.0;
            s.beakers = s.beakers + this.ctx.research.beakersPerHour(c) / 60.0;
            SpaceService.Mission m = MISSIONS.get(s.completed);
            double need = this.need(c, m);
            if (!(s.hammers < need) && !(s.beakers < need)) {
               s.running = false;
               s.completed++;
               if (s.completed > s.rewarded) {
                  s.rewarded = s.completed;
                  this.reward(c, s.completed - 1);
               }

               this.save();
               Bukkit.broadcast(Component.text("§6[Civ] §r§b§l\ud83d\ude80 «" + c.name() + "» выполнила миссию «" + m.name() + "»!"));
            }
         }
      }
   }

   private void reward(Civilization c, int idx) {
      int[][] r = new int[][]{{16, 0, 0}, {32, 0, 0}, {0, 16, 0}, {8, 24, 0}, {0, 32, 0}, {0, 0, 10}, {0, 4, 18}};
      String[] ids = new String[]{"mat_mercury", "mat_mercury_bath", "mat_mercury_3"};
      Player leader = Bukkit.getPlayer(c.leader());

      for (int i = 0; i < 3; i++) {
         if (r[idx][i] > 0 && this.ctx.items.catalog().get(ids[i]) != null) {
            ItemStack st = this.ctx.items.create(ids[i], r[idx][i]);
            if (leader != null) {
               leader.getInventory().addItem(new ItemStack[]{st}).values().forEach(x -> leader.getWorld().dropItemNaturally(leader.getLocation(), x));
            }
         }
      }

      this.ctx.townSvc.tellCiv(c, "§bНаграда за миссию: " + MISSIONS.get(idx).reward() + (leader == null ? " (получит лидер при входе)" : " — у лидера."));
   }

   public void onConquered(Civilization c) {
      SpaceService.State s = this.states.get(c.key());
      if (s != null) {
         s.completed = Math.max(0, s.completed - 1);
         s.running = false;
         s.hammers = 0.0;
         s.beakers = 0.0;
         this.save();
      }
   }

   public void openPlant(Player p, StructureInstance si) {
      List<String> lines = new ArrayList<>(
         List.of("§7Компоненты ракет делаются из предметов вашего инвентаря.", "§8Электроника: 8 редстоуна, 2 золота, 4 кварца (допущение).")
      );
      List<Ui.Button> b = new ArrayList<>();

      for (Entry<String, Map<String, Integer>> e : RECIPES.entrySet()) {
         List<String> tip = new ArrayList<>();
         boolean ok = true;

         for (Entry<String, Integer> in : e.getValue().entrySet()) {
            int have = this.has(p, in.getKey());
            ok &= have >= in.getValue();
            tip.add((have >= in.getValue() ? "§a" : "§c") + in.getValue() + " × " + this.ingName(in.getKey()) + " §8(" + have + ")");
         }

         boolean can = ok;
         b.add(new Ui.Button((can ? "§a" : "§8") + this.itemName(e.getKey()), String.join("\n", tip), can ? pl -> this.craft(pl, e.getKey()) : null));
      }

      Ui.menu(p, "§6Завод", lines, null, b, 2);
   }

   private String ingName(String k) {
      return k.startsWith("mat_") ? this.itemName(k) : k.toLowerCase().replace('_', ' ');
   }

   private int has(Player p, String k) {
      if (k.startsWith("mat_")) {
         return this.count(p, k);
      }

      Material m = Material.matchMaterial(k);
      int n = 0;

      for (ItemStack st : p.getInventory().getContents()) {
         if (st != null && st.getType() == m && this.ctx.items.defOf(st) == null) {
            n += st.getAmount();
         }
      }

      return n;
   }

   private void craft(Player p, String id) {
      Map<String, Integer> rec = RECIPES.get(id);

      for (Entry<String, Integer> in : rec.entrySet()) {
         if (this.has(p, in.getKey()) < in.getValue()) {
            throw Msg.fail("Не хватает: " + this.ingName(in.getKey()));
         }
      }

      for (Entry<String, Integer> in : rec.entrySet()) {
         if (in.getKey().startsWith("mat_")) {
            this.take(p, in.getKey(), in.getValue());
         } else {
            p.getInventory().removeItem(new ItemStack[]{new ItemStack(Material.matchMaterial(in.getKey()), in.getValue())});
         }
      }

      p.getInventory().addItem(new ItemStack[]{this.ctx.items.create(id, 1)}).values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
      Msg.ok(p, "Сделано: " + this.itemName(id));
   }

   public void load() {
      this.states.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);

         for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            if (s != null) {
               SpaceService.State st = new SpaceService.State();
               st.completed = s.getInt("completed");
               st.running = s.getBoolean("running");
               st.hammers = s.getDouble("hammers");
               st.beakers = s.getDouble("beakers");
               st.rewarded = s.getInt("rewarded");
               this.states.put(k, st);
            }
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();

      for (Entry<String, SpaceService.State> e : this.states.entrySet()) {
         SpaceService.State s = e.getValue();
         y.set(e.getKey() + ".completed", s.completed);
         y.set(e.getKey() + ".running", s.running);
         y.set(e.getKey() + ".hammers", s.hammers);
         y.set(e.getKey() + ".beakers", s.beakers);
         y.set(e.getKey() + ".rewarded", s.rewarded);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("space.yml: " + e.getMessage());
      }
   }

   public void force(Civilization c, int completed) {
      SpaceService.State s = this.state(c);
      s.completed = Math.max(0, Math.min(MISSIONS.size(), completed));
      s.running = false;
      this.save();
   }

   static {
      RECIPES.put("mat_electronics", parts("REDSTONE", 8, "GOLD_INGOT", 2, "QUARTZ", 4));
      RECIPES.put("mat_rocket_satellite", parts("mat_electronics", 20, "mat_steel_plate", 4));
      RECIPES.put("mat_rocket_fuel_tanks", parts("mat_steel_plate", 10, "MAGMA_CREAM", 250));
      RECIPES.put("mat_rocket_engines", parts("mat_electronics", 10, "mat_tungsten_plate", 4));
      RECIPES.put("mat_rocket_lander", parts("mat_leather_straps", 8, "mat_compacted_stone", 8, "mat_masonry_mortar", 5, "mat_electronics", 16));
      RECIPES.put("mat_rocket_station", parts("mat_electronics", 50, "mat_tungsten_plate", 4, "mat_masonry_mortar", 20, "COOKED_PORKCHOP", 256, "CARROT", 512));
      RECIPES.put(
         "mat_rocket_habitat",
         parts(
            "mat_electronics",
            24,
            "mat_tungsten_plate",
            8,
            "mat_masonry_mortar",
            10,
            "COOKED_PORKCHOP",
            256,
            "GLASS_BOTTLE",
            512,
            "WATER_BUCKET",
            3,
            "CARROT",
            320,
            "BROWN_MUSHROOM",
            64,
            "POTATO",
            256,
            "RED_MUSHROOM",
            128,
            "BAKED_POTATO",
            64,
            "BOWL",
            128,
            "COOKED_RABBIT",
            64
         )
      );
      RECIPES.put("mat_rocket_reflector", parts("mat_electronics", 32, "mat_tungsten_plate", 8, "GOLD_INGOT", 1024));
      RECIPES.put("mat_rocket_equipment", parts("mat_electronics", 50, "REPEATER", 32, "COMPARATOR", 32, "DAYLIGHT_DETECTOR", 64));
      RECIPES.put("mat_rocket_sail", parts("mat_steel_plate", 16, "mat_leather_straps", 16));
      RECIPES.put(
         "mat_rocket_provisions",
         parts(
            "COOKED_PORKCHOP",
            1024,
            "GLASS_BOTTLE",
            2048,
            "WATER_BUCKET",
            15,
            "CARROT",
            2048,
            "BROWN_MUSHROOM",
            512,
            "POTATO",
            2048,
            "RED_MUSHROOM",
            1536,
            "BAKED_POTATO",
            512,
            "BOWL",
            1024,
            "COOKED_RABBIT",
            512
         )
      );
      RECIPES.put("mat_rocket_warp_core", parts("mat_metallic_crystal_4", 4, "mat_ionic_crystal_4", 4, "mat_mercury_3", 2));
      RECIPES.put("mat_rocket_warp_engine", parts("mat_tungsten_ingot", 10, "mat_carbide_steel_ingot", 16, "mat_tungsten_plate", 8));
      RECIPES.put("mat_rocket_gondolas", parts("mat_carbide_molding", 32, "mat_tungsten_ingot", 18, "mat_masonry_mortar", 8));
   }

   public record Mission(String name, String rocket, double cost, Map<String, Integer> parts, String reward) {
   }

   public static final class State {
      int completed;
      boolean running;
      double hammers;
      double beakers;
      int rewarded;
   }
}
