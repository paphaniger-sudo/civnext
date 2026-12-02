package dev.civnext.paper.persist;

import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.time.GameClock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public final class DataStore {
   private final CivContext ctx;
   private final File file;
   private final CivStore civStore;

   public DataStore(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "data.yml");
      this.civStore = new CivStore(ctx);
   }

   public void load() {
      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      this.ctx.clock = new GameClock(y.getLong("clock.game-time", 0L), this.ctx.plugin.getLogger());
      this.ctx.clock.setMaxCatchUp(cfg.getInt("clock.max-catch-up", 10000));
      double speed = cfg.getBoolean("clock.keep-speed-after-restart", false) ? y.getDouble("clock.speed", 1.0) : cfg.getDouble("clock.start-speed", 1.0);
      this.ctx.clock.setSpeed(speed);
      this.ctx.clock.setPaused(y.getBoolean("clock.paused", false));
      this.ctx.registerTimers();
      ConfigurationSection timers = y.getConfigurationSection("clock.timers");
      if (timers != null) {
         for (String id : timers.getKeys(false)) {
            this.ctx.clock.restoreNextDue(id.replace('_', '.'), timers.getLong(id));
         }
      }

      this.ctx.warActive = y.getBoolean("war.active", false);
      this.ctx.warSinceGameMs = y.getLong("war.since", 0L);
      this.ctx.towns.clear();
      ConfigurationSection ts = y.getConfigurationSection("towns");
      if (ts != null) {
         for (String name : ts.getKeys(false)) {
            ConfigurationSection s = ts.getConfigurationSection(name);
            if (s != null) {
               Town t = new Town(name, s.getString("world", "world"), s.getInt("cx"), s.getInt("cz"));

               for (Town.Resource r : Town.Resource.values()) {
                  t.set(r, s.getDouble("res." + r.name().toLowerCase(), 0.0));
               }

               t.setForcedCultureLevel(s.getInt("forced-culture-level", -1));
               this.ctx.towns.put(name.toLowerCase(), t);
            }
         }
      }

      this.civStore.load(y);
      this.ctx.structures.clear();
      ConfigurationSection ss = y.getConfigurationSection("structures");
      if (ss != null) {
         for (String uid : ss.getKeys(false)) {
            ConfigurationSection s = ss.getConfigurationSection(uid);
            if (s != null) {
               StructureDef def = this.ctx.catalog.get(s.getString("type"));
               if (def == null) {
                  this.ctx.plugin.getLogger().warning("Постройка " + uid + ": тип '" + s.getString("type") + "' отсутствует в structures.yml — пропущена");
               } else {
                  StructureInstance si = new StructureInstance(
                     uid,
                     def,
                     s.getString("town", ""),
                     s.getString("world", "world"),
                     s.getInt("x"),
                     s.getInt("y"),
                     s.getInt("z"),
                     s.getString("template-file", "")
                  );
                  double hp = s.getDouble("hp", def.maxHp());
                  // каталог обновился и максимум HP постройки изменился (HP по вики) — прочность пересчитывается пропорционально
                  Double oldMax = this.ctx.oldMaxHp.get(def.id());
                  if (oldMax != null && oldMax > 0.0 && oldMax != def.maxHp()) {
                     hp = hp / oldMax * def.maxHp();
                  }

                  si.setHp(hp);
                  si.setFoundation(s.getBoolean("foundation-valid", true), s.getLong("foundation-checked", -1L));
                  si.setProgress(s.getInt("level", 1), s.getInt("points", 0));
                  this.ctx.structures.put(uid, si);

                  try {
                     this.ctx.bumpStructureSeq(Integer.parseInt(uid));
                  } catch (NumberFormatException var16) {
                  }
               }
            }
         }
      }

      // пересчёт HP — один раз после обновления каталога
      this.ctx.oldMaxHp.clear();
      this.ctx.construction.jobs.clear();
      ConfigurationSection js = y.getConfigurationSection("construction");
      if (js != null) {
         for (String uid : js.getKeys(false)) {
            ConfigurationSection s = js.getConfigurationSection(uid);
            StructureDef def = s == null ? null : this.ctx.catalog.get(s.getString("type"));
            if (def != null) {
               this.ctx
                  .construction
                  .resume(
                     uid,
                     def,
                     s.getString("town"),
                     s.getString("world", "world"),
                     s.getInt("x"),
                     s.getInt("y"),
                     s.getInt("z"),
                     s.getString("template-file", ""),
                     s.getDouble("hammers-required"),
                     s.getDouble("hammers-done"),
                     s.getInt("placed"),
                     s.getBoolean("cleared", false),
                     s.getStringList("ring")
                  );

               try {
                  this.ctx.bumpStructureSeq(Integer.parseInt(uid));
               } catch (NumberFormatException var15) {
               }
            }
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("clock.game-time", this.ctx.clock.now());
      y.set("clock.speed", this.ctx.clock.speed());
      y.set("clock.paused", this.ctx.clock.paused());

      for (GameClock.GameTimer t : this.ctx.clock.timers()) {
         y.set("clock.timers." + t.id().replace('.', '_'), t.nextDue());
      }

      y.set("war.active", this.ctx.warActive);
      y.set("war.since", this.ctx.warSinceGameMs);

      for (Town t : this.ctx.towns.values()) {
         String p = "towns." + t.name() + ".";
         y.set(p + "world", t.world());
         y.set(p + "cx", t.centerChunkX());
         y.set(p + "cz", t.centerChunkZ());
         y.set(p + "forced-culture-level", t.forcedCultureLevel());

         for (Town.Resource r : Town.Resource.values()) {
            y.set(p + "res." + r.name().toLowerCase(), t.get(r));
         }
      }

      for (StructureInstance s : this.ctx.structures.values()) {
         String p = "structures." + s.uid() + ".";
         y.set(p + "type", s.def().id());
         y.set(p + "town", s.town());
         y.set(p + "world", s.world());
         y.set(p + "x", s.cornerX());
         y.set(p + "y", s.cornerY());
         y.set(p + "z", s.cornerZ());
         y.set(p + "template-file", s.templateFile());
         y.set(p + "hp", s.hp());
         y.set(p + "foundation-valid", s.foundationValid());
         y.set(p + "foundation-checked", s.foundationCheckedAt());
         y.set(p + "level", s.level());
         y.set(p + "points", s.points());
      }

      this.civStore.save(y);

      for (ConstructionService.Job j : this.ctx.construction.jobs.values()) {
         String p = "construction." + j.uid + ".";
         y.set(p + "type", j.def.id());
         y.set(p + "town", j.town);
         y.set(p + "world", j.world);
         y.set(p + "x", j.x);
         y.set(p + "y", j.y);
         y.set(p + "z", j.z);
         y.set(p + "template-file", j.templateFile);
         y.set(p + "hammers-required", j.hammersRequired);
         y.set(p + "hammers-done", j.hammersDone);
         y.set(p + "placed", j.placed);
         y.set(p + "cleared", j.cleared);
         List<String> ring = new ArrayList<>();

         for (Entry<String, String> e : j.ring.entrySet()) {
            ring.add(e.getKey().replace(',', ';') + ";" + e.getValue());
         }

         y.set(p + "ring", ring);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().severe("Не удалось сохранить data.yml: " + e.getMessage());
      }
   }
}
