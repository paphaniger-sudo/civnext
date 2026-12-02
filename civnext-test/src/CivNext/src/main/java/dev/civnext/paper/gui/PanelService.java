package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.entity.Display.Brightness;
import org.bukkit.entity.TextDisplay.TextAlignment;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PanelService {
   public static final int ROWS = 10;
   private static final double W = 5.0;
   private static final double ROW_H = 0.34;
   private static final double PITCH = 0.4;
   private static final double TITLE_H = 0.55;
   private final CivContext ctx;
   private final File file;
   private final Map<String, PanelService.Def> defs = new LinkedHashMap<>();
   private final Map<String, PanelService.Live> live = new LinkedHashMap<>();
   private BukkitTask task;

   public PanelService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "panels.yml");
   }

   public void start() {
      this.load();
      Bukkit.getScheduler().runTaskLater(this.ctx.plugin, this::rebuildAll, 40L);
      this.task = Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::refreshAll, 200L, 600L);
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.removeAllEntities();
   }

   public Map<String, String> list() {
      Map<String, String> m = new LinkedHashMap<>();
      this.defs.forEach((id, d) -> m.put(id, d.type() + " @ " + d.world() + " " + (int)d.x() + " " + (int)d.y() + " " + (int)d.z()));
      return m;
   }

   public static List<String> types() {
      return List.of("culture", "techs", "towns", "coins");
   }

   public String add(String type, Location at, float facingYaw) {
      if (!types().contains(type)) {
         throw new IllegalArgumentException("тип: " + String.join(", ", types()));
      }

      String id = "p" + (this.defs.size() + 1) + "-" + type;

      while (this.defs.containsKey(id)) {
         id = id + "x";
      }

      this.defs.put(id, new PanelService.Def(id, type, at.getWorld().getName(), at.getX(), at.getY(), at.getZ(), facingYaw));
      this.save();
      this.build(this.defs.get(id));
      return id;
   }

   public boolean flip(String id) {
      PanelService.Def d = this.defs.get(id);
      if (d == null) {
         return false;
      }

      this.defs.put(id, new PanelService.Def(d.id(), d.type(), d.world(), d.x(), d.y(), d.z(), d.yaw() + 180.0F));
      this.save();
      this.build(this.defs.get(id));
      return true;
   }

   public boolean remove(String id) {
      PanelService.Def d = this.defs.remove(id);
      if (d == null) {
         return false;
      }

      this.removeEntities(this.live.remove(id));
      this.save();
      return true;
   }

   private void load() {
      this.defs.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         ConfigurationSection s = y.getConfigurationSection("panels");
         if (s != null) {
            for (String id : s.getKeys(false)) {
               ConfigurationSection c = s.getConfigurationSection(id);
               if (c != null) {
                  this.defs
                     .put(
                        id,
                        new PanelService.Def(
                           id,
                           c.getString("type", "culture"),
                           c.getString("world", "world"),
                           c.getDouble("x"),
                           c.getDouble("y"),
                           c.getDouble("z"),
                           (float)c.getDouble("yaw")
                        )
                     );
               }
            }
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();
      this.defs.forEach((id, d) -> {
         String p = "panels." + id + ".";
         y.set(p + "type", d.type());
         y.set(p + "world", d.world());
         y.set(p + "x", d.x());
         y.set(p + "y", d.y());
         y.set(p + "z", d.z());
         y.set(p + "yaw", d.yaw());
      });

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("panels.yml не сохранён: " + e.getMessage());
      }
   }

   private void rebuildAll() {
      this.removeAllEntities();

      for (PanelService.Def d : this.defs.values()) {
         this.build(d);
      }
   }

   private void removeAllEntities() {
      for (PanelService.Live l : this.live.values()) {
         this.removeEntities(l);
      }

      this.live.clear();
   }

   private void removeEntities(PanelService.Live l) {
      if (l != null) {
         for (UUID id : l.entities) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) {
               e.remove();
            }
         }
      }
   }

   private static Location at(Location origin, float yaw, double u, double v, double f) {
      double rad = Math.toRadians(yaw);
      double fx = -Math.sin(rad);
      double fz = Math.cos(rad);
      double rx = fz;
      double rz = -fx;
      return origin.clone().add(rx * u + fx * f, v, rz * u + fz * f);
   }

   private BlockDisplay bar(PanelService.Live l, Location origin, float yaw, double u0, double v0, double w, double h, Material m) {
      Location loc = at(origin, yaw, u0, v0, 0.0);
      loc.setYaw(yaw);
      loc.setPitch(0.0F);
      BlockDisplay b = (BlockDisplay)origin.getWorld().spawn(loc, BlockDisplay.class, e -> {
         e.setBlock(m.createBlockData());
         e.setPersistent(false);
         e.setBrightness(new Brightness(15, 15));
         e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f((float)w, (float)h, 0.02F), new Quaternionf()));
         e.setViewRange(1.5F);
      });
      l.entities.add(b.getUniqueId());
      return b;
   }

   private TextDisplay label(PanelService.Live l, Location origin, float yaw, double u, double v, float scale, TextAlignment align) {
      Location loc = at(origin, yaw, u, v, 0.02);
      loc.setYaw(yaw);
      loc.setPitch(0.0F);
      TextDisplay t = (TextDisplay)origin.getWorld().spawn(loc, TextDisplay.class, e -> {
         e.setPersistent(false);
         e.setBillboard(Billboard.FIXED);
         e.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
         e.setAlignment(align);
         e.setShadowed(true);
         e.setLineWidth(400);
         e.setBrightness(new Brightness(15, 15));
         e.setViewRange(1.5F);
         e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf()));
         e.text(Ui.c(" "));
      });
      l.entities.add(t.getUniqueId());
      return t;
   }

   private void build(PanelService.Def d) {
      World w = Bukkit.getWorld(d.world());
      if (w != null) {
         this.removeEntities(this.live.remove(d.id()));
         PanelService.Live l = new PanelService.Live();
         Location origin = new Location(w, d.x(), d.y(), d.z());
         float yaw = d.yaw();
         double half = 2.5;
         this.bar(l, origin, yaw, -half, 0.0, 5.0, 0.55, Material.BLACK_CONCRETE);
         l.title = this.label(l, origin, yaw, 0.0, 0.15500000000000003, 1.6F, TextAlignment.CENTER);

         for (int i = 0; i < 10; i++) {
            double top = -0.12 - i * 0.4;
            double mid = top - 0.17 - 0.09;
            this.bar(l, origin, yaw, -half, top - 0.34, 0.8, 0.34, Material.BLACK_CONCRETE);
            this.bar(l, origin, yaw, -half + 0.9, top - 0.34, 3.0, 0.34, Material.BLACK_CONCRETE);
            this.bar(l, origin, yaw, half - 1.0, top - 0.34, 1.0, 0.34, Material.BLACK_CONCRETE);
            l.rank[i] = this.label(l, origin, yaw, -half + 0.4, mid, 1.2F, TextAlignment.CENTER);
            l.name[i] = this.label(l, origin, yaw, -half + 2.4, mid, 1.2F, TextAlignment.CENTER);
            l.value[i] = this.label(l, origin, yaw, half - 0.5, mid, 1.0F, TextAlignment.CENTER);
         }

         this.live.put(d.id(), l);
         this.fill(d, l);
      }
   }

   private List<PanelService.Row> rows(String type) {
      List<PanelService.Row> out = new ArrayList<>();
      switch (type) {
         case "culture":
            for (Civilization c : this.ctx.civ.civs.values()) {
               double sum = 0.0;

               for (Town t : this.ctx.civ.townsOf(c)) {
                  sum += t.get(Town.Resource.CULTURE);
               }

               out.add(new PanelService.Row(c.name(), sum, Msg.num(Math.round(sum))));
            }
            break;
         case "techs":
            for (Civilization c : this.ctx.civ.civs.values()) {
               out.add(new PanelService.Row(c.name(), c.techs().size(), String.valueOf(c.techs().size())));
            }
            break;
         case "towns":
            for (Civilization c : this.ctx.civ.civs.values()) {
               out.add(new PanelService.Row(c.name(), this.ctx.civ.townsOf(c).size(), String.valueOf(this.ctx.civ.townsOf(c).size())));
            }
            break;
         default:
            for (Resident r : this.ctx.civ.residents.values()) {
               out.add(new PanelService.Row(r.name(), r.coins(), Msg.num(Math.round(r.coins()))));
            }
      }

      out.sort(Comparator.comparingDouble(PanelService.Row::value).reversed());
      return out;
   }

   private static String title(String type) {
      return switch (type) {
         case "culture" -> "§b§lКультура цивилизаций";
         case "techs" -> "§b§lТехнологии";
         case "towns" -> "§b§lГорода цивилизаций";
         default -> "§b§lБогатейшие игроки";
      };
   }

   private void fill(PanelService.Def d, PanelService.Live l) {
      List<PanelService.Row> rows = this.rows(d.type());
      l.title.text(Ui.c(title(d.type())));
      String[] medals = new String[]{"§6§l", "§f§l", "§c§l"};

      for (int i = 0; i < 10; i++) {
         boolean has = i < rows.size();
         l.rank[i].text(Ui.c(has ? (i < 3 ? medals[i] : "§7§l") + (i + 1) : " "));
         l.name[i].text(Ui.c(has ? "§f" + rows.get(i).name() : "§8—"));
         l.value[i].text(Ui.c(has ? "§b" + rows.get(i).text() : " "));
      }
   }

   public void refreshAll() {
      for (Entry<String, PanelService.Live> e : this.live.entrySet()) {
         PanelService.Def d = this.defs.get(e.getKey());
         if (d != null) {
            this.fill(d, e.getValue());
         }
      }
   }

   private record Def(String id, String type, String world, double x, double y, double z, float yaw) {
   }

   private static final class Live {
      final List<UUID> entities = new ArrayList<>();
      TextDisplay title;
      final TextDisplay[] rank = new TextDisplay[10];
      final TextDisplay[] name = new TextDisplay[10];
      final TextDisplay[] value = new TextDisplay[10];
   }

   private record Row(String name, double value, String text) {
   }
}
