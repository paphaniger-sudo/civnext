package dev.civnext.paper.mob;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.world.CleanupService;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

public final class DungeonService implements TabExecutor {
   private final CivContext ctx;
   private final File file;
   private String world;
   private Location entry;
   private Location exit;
   private int[] min;
   private int[] max;
   private final List<DungeonService.Spawn> spawns = new ArrayList<>();
   private final Set<UUID> rats = new HashSet<>();
   private final Map<UUID, Location> returnTo = new HashMap<>();
   private long ratSlot = -1L;
   private boolean wavePending;
   /** Подпись схемы, по которой расставлены вход и точки (пусто — настроено вручную). */
   private String layout;
   private final SewerWorld sewer;

   public DungeonService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "dungeon.yml");
      this.sewer = new SewerWorld(ctx, this);
   }

   /** Мир подземелья из схемы-лабиринта (создание, вставка, нерушимость). */
   public SewerWorld sewer() {
      return this.sewer;
   }

   String layout() {
      return this.layout;
   }

   /** Раскладка, рассчитанная по схеме: вход, область, точки крыс. Выход — туда, откуда игрок спустился. */
   void applyLayout(World w, Location entry, int[] min, int[] max, List<double[]> points, int perPoint, String signature) {
      this.world = w.getName();
      this.entry = entry.clone();
      this.exit = null;
      this.min = min.clone();
      this.max = max.clone();
      this.spawns.clear();
      for (double[] p : points) {
         this.spawns.add(new DungeonService.Spawn(p[0], p[1], p[2], Math.max(1, perPoint)));
      }

      this.layout = signature;
      this.wavePending = true;
      this.save();
   }

   public void load() {
      this.spawns.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         this.world = y.getString("world");
         this.layout = y.getString("layout");
         this.entry = this.readLoc(y, "entry");
         this.exit = this.readLoc(y, "exit");
         if (y.contains("region.min")) {
            this.min = new int[]{y.getInt("region.min.x"), y.getInt("region.min.y"), y.getInt("region.min.z")};
            this.max = new int[]{y.getInt("region.max.x"), y.getInt("region.max.y"), y.getInt("region.max.z")};
         }

         for (Map<?, ?> m : y.getMapList("spawns")) {
            this.spawns
               .add(
                  new DungeonService.Spawn(
                     ((Number)m.get("x")).doubleValue(),
                     ((Number)m.get("y")).doubleValue(),
                     ((Number)m.get("z")).doubleValue(),
                     ((Number)m.get("count")).intValue()
                  )
               );
         }
      }
   }

   private Location readLoc(YamlConfiguration y, String p) {
      if (y.contains(p) && this.world != null) {
         World w = Bukkit.getWorld(y.getString(p + ".world", this.world));
         return w == null
            ? null
            : new Location(
               w, y.getDouble(p + ".x"), y.getDouble(p + ".y"), y.getDouble(p + ".z"), (float)y.getDouble(p + ".yaw"), (float)y.getDouble(p + ".pitch")
            );
      } else {
         return null;
      }
   }

   private static void writeLoc(YamlConfiguration y, String p, Location l) {
      if (l != null) {
         y.set(p + ".world", l.getWorld().getName());
         y.set(p + ".x", l.getX());
         y.set(p + ".y", l.getY());
         y.set(p + ".z", l.getZ());
         y.set(p + ".yaw", l.getYaw());
         y.set(p + ".pitch", l.getPitch());
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("world", this.world);
      y.set("layout", this.layout);
      writeLoc(y, "entry", this.entry);
      writeLoc(y, "exit", this.exit);
      if (this.min != null && this.max != null) {
         y.set("region.min.x", this.min[0]);
         y.set("region.min.y", this.min[1]);
         y.set("region.min.z", this.min[2]);
         y.set("region.max.x", this.max[0]);
         y.set("region.max.y", this.max[1]);
         y.set("region.max.z", this.max[2]);
      }

      List<Map<String, Object>> list = new ArrayList<>();

      for (DungeonService.Spawn s : this.spawns) {
         list.add(Map.of("x", s.x(), "y", s.y(), "z", s.z(), "count", s.count()));
      }

      y.set("spawns", list);

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("dungeon.yml: " + e.getMessage());
      }
   }

   public boolean configured() {
      return this.entry != null && !this.sewer.building();
   }

   public boolean inside(Location l) {
      return this.min != null
         && this.max != null
         && l.getWorld().getName().equals(this.world)
         && l.getBlockX() >= this.min[0]
         && l.getBlockX() <= this.max[0]
         && l.getBlockY() >= this.min[1]
         && l.getBlockY() <= this.max[1]
         && l.getBlockZ() >= this.min[2]
         && l.getBlockZ() <= this.max[2];
   }

   public void setEntry(Location l) {
      this.world = l.getWorld().getName();
      this.entry = l.clone();
      this.save();
   }

   public void setExit(Location l) {
      this.exit = l.clone();
      this.save();
   }

   public void setCorner(boolean first, Location l) {
      this.world = l.getWorld().getName();
      int[] p = new int[]{l.getBlockX(), l.getBlockY(), l.getBlockZ()};
      if (first) {
         this.min = p;
      } else {
         this.max = p;
      }

      if (this.min != null && this.max != null) {
         int[] a = this.min;
         int[] b = this.max;
         this.min = new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])};
         this.max = new int[]{Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
      }

      this.save();
   }

   public void addSpawn(Location l, int count) {
      this.spawns.add(new DungeonService.Spawn(l.getX(), l.getY(), l.getZ(), Math.max(1, count)));
      this.save();
   }

   public void clearSpawns() {
      this.spawns.clear();
      this.save();
   }

   public int autofill(int points, int perPoint) {
      if (this.min != null && this.max != null) {
         World w = Bukkit.getWorld(this.world);
         if (w == null) {
            throw new IllegalStateException("мир подземелья не загружен");
         }

         ThreadLocalRandom r = ThreadLocalRandom.current();
         int added = 0;

         for (int i = 0; i < points * 40 && added < points; i++) {
            int x = r.nextInt(this.min[0], this.max[0] + 1);
            int z = r.nextInt(this.min[2], this.max[2] + 1);
            int y = r.nextInt(this.min[1], this.max[1] + 1);
            if (w.isChunkLoaded(x >> 4, z >> 4)) {
               Block b = w.getBlockAt(x, y, z);
               if (!b.getType().isSolid() && b.getRelative(0, 1, 0).getType().isAir() && b.getRelative(0, -1, 0).getType().isSolid()) {
                  this.spawns.add(new DungeonService.Spawn(x + 0.5, y, z + 0.5, perPoint));
                  added++;
               }
            }
         }

         this.save();
         return added;
      } else {
         throw new IllegalStateException("сначала задайте область: /cvdev dungeon pos1 и pos2");
      }
   }

   /** Область подземелья {minX, minY, minZ, maxX, maxY, maxZ} или null. */
   public int[] region() {
      return this.min == null || this.max == null ? null : new int[]{this.min[0], this.min[1], this.min[2], this.max[0], this.max[1], this.max[2]};
   }

   public String regionText() {
      return this.min != null && this.max != null ? this.world + " " + Arrays.toString(this.min) + " … " + Arrays.toString(this.max) : "не задана";
   }

   public int spawnCount() {
      return this.spawns.size();
   }

   public int ratsAlive() {
      this.rats.removeIf(id -> {
         Entity e = Bukkit.getEntity(id);
         return e == null || !e.isValid();
      });
      return this.rats.size();
   }

   public long ratIntervalMs() {
      return Math.max(1L, this.ctx.plugin.getConfig().getLong("dungeon.rat-interval-minutes", 10L)) * 60000L;
   }

   /** Сколько осталось до следующей волны крыс, мс. */
   public long msToRats() {
      return CleanupService.untilBoundary(System.currentTimeMillis(), this.ratIntervalMs());
   }

   /** Внеочередная волна (для отладки): как наступление времени волны. */
   public void forceWave() {
      this.clearRats();
      this.wavePending = true;
   }

   /** Мобы уже убраны очисткой мира — просто забыть их id. */
   public void forgetRats() {
      this.rats.clear();
   }

   /**
    * Раз в секунду от {@link CleanupService} (после очистки, чтобы она не убрала свежую волну). Волна — по часам,
    * каждые {@code dungeon.rat-interval-minutes}: старые крысы убираются, новые появляются, как только в подземелье
    * кто-то есть (без игроков чанки не загружены — волна ждёт первого спустившегося).
    */
   public void clock(long now) {
      long s = now / this.ratIntervalMs();
      if (s != this.ratSlot) {
         if (this.ratSlot >= 0L) {
            this.clearRats();
         }

         this.ratSlot = s;
         this.wavePending = true;
      }

      if (this.wavePending && this.configured() && !this.spawns.isEmpty()) {
         World w = Bukkit.getWorld(this.world);
         if (w != null && w.getPlayers().stream().anyMatch(p -> this.inside(p.getLocation())) && this.fill(w) > 0) {
            this.wavePending = false;
         }
      }
   }

   public int fill(World w) {
      int n = 0;

      for (DungeonService.Spawn s : this.spawns) {
         for (int i = 0; i < s.count(); i++) {
            Location l = new Location(
               w, s.x() + ThreadLocalRandom.current().nextDouble(-1.0, 1.0), s.y(), s.z() + ThreadLocalRandom.current().nextDouble(-1.0, 1.0)
            );
            if (w.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4) && MobService.canSpawn(w, org.bukkit.entity.Silverfish.class)) {
               this.rats.add(this.ctx.mobs.spawn("rat", l).getUniqueId());
               n++;
            }
         }
      }

      return n;
   }

   public void clearRats() {
      for (UUID id : new ArrayList<>(this.rats)) {
         Entity e = Bukkit.getEntity(id);
         if (e != null) {
            e.remove();
         }
      }

      this.rats.clear();
   }

   public void openMenu(Player p) {
      Screen s = new Screen("§8Канализация").columns(1).width(320);
      s.card(
         Material.SKELETON_SKULL,
         "§7Подземелье",
         "§7Жуткое место под городом: здесь живут §fкрысы§7, а с них падает §fМеркурий§7 (Т1 и Т2)",
         "§7— главный источник Меркурия для катализаторов.",
         "§cПри спуске все эффекты будут сняты.",
         "§7Крысы появляются волной каждые " + this.ratIntervalMs() / 60000L + " мин и сразу после очистки мира. Вне безопасных зон возможен PvP.",
         "§7До следующих крыс: §f" + CleanupService.mmss(this.msToRats())
      );
      if (!this.configured()) {
         s.text("§eПодземелье ещё не настроено администратором (/cvdev dungeon …).");
      } else {
         s.button(Material.IRON_TRAPDOOR, "§a⬇ Спуститься в подземелье", "§7Вы окажетесь у входа в лабиринт.\n§7Мир нерушим: открываются только эндер-сундуки.", x -> this.enter(x));
      }

      if (this.inside(p.getLocation())) {
         s.button(Material.OAK_DOOR, "§e⬆ Вернуться наверх", "§7Телепорт на место, откуда вы спустились.", x -> this.leave(x));
      }

      s.show(p);
   }

   public void enter(Player p) {
      if (!this.configured()) {
         throw Msg.fail("Подземелье ещё не настроено.");
      }

      for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) {
         p.removePotionEffect(e.getType());
      }

      this.returnTo.put(p.getUniqueId(), p.getLocation().clone());
      p.teleport(this.entry);
      Msg.info(p, "§7Вы спустились в подземелье. Эффекты сняты. Осторожно: крысы, а возможно и игроки.");
   }

   public void leave(Player p) {
      // без запомненного места (например, после рестарта) — на спавн основного мира, а не мира подземелья
      Location to = this.exit != null ? this.exit : this.returnTo.getOrDefault(p.getUniqueId(), Bukkit.getWorlds().get(0).getSpawnLocation());
      p.teleport(to);
      this.returnTo.remove(p.getUniqueId());
      Msg.info(p, "§7Вы поднялись из подземелья.");
   }

   public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
      if (s instanceof Player p) {
         try {
            if (a.length > 0 && a[0].equalsIgnoreCase("exit")) {
               if (!this.inside(p.getLocation())) {
                  throw Msg.fail("Вы не в подземелье.");
               }

               this.leave(p);
            } else {
               this.openMenu(p);
            }
         } catch (Msg.Fail f) {
            Msg.err(p, f.getMessage());
         }

         return true;
      } else {
         return true;
      }
   }

   public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
      return a.length == 1 ? List.of("exit") : List.of();
   }

   private record Spawn(double x, double y, double z, int count) {
   }
}
