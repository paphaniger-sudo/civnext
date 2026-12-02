package dev.civnext.paper.mob;

import dev.civnext.paper.CivContext;
import dev.civnext.paper.world.LegacySchematic;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.Event.Result;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.InventoryHolder;

/**
 * Мир подземелья «Канализация»: отдельный пустой мир, в который вставляется лабиринт из схемы
 * {@code plugins/CivNext/dungeon/labyrinth.schematic} (по умолчанию — из ресурсов плагина). Вход, область и точки крыс
 * рассчитываются по схеме автоматически. Мир, как и мир боссов, нерушим: ломать/ставить/поджигать/лить нельзя,
 * открыть можно только эндер-сундуки (сундуки схемы при вставке заменяются эндер-сундуками).
 */
public final class SewerWorld implements Listener {
   /** Высота, на которую ставится нижний слой схемы. */
   static final int BASE_Y = 40;
   /** Сколько миллисекунд за тик тратить на вставку блоков. */
   private static final long TICK_BUDGET_NS = 25_000_000L;
   private final CivContext ctx;
   private final DungeonService dungeon;
   private String name;
   private volatile boolean building;

   SewerWorld(CivContext ctx, DungeonService dungeon) {
      this.ctx = ctx;
      this.dungeon = dungeon;
   }

   public String name() {
      return this.name;
   }

   public boolean building() {
      return this.building;
   }

   public boolean isSewer(World w) {
      return w != null && w.getName().equals(this.name);
   }

   private File schematicFile() {
      String f = this.ctx.plugin.getConfig().getString("dungeon.schematic", "labyrinth.schematic");
      return new File(new File(this.ctx.plugin.getDataFolder(), "dungeon"), f);
   }

   /** Подпись схемы: перестраиваем мир, только если схема сменилась (или по команде). */
   private String signature(File f) {
      // v2: вся лава схемы заменена водой — миры, построенные раньше, перестраиваются при запуске
      return f.getName() + ":" + f.length() + ":v2";
   }

   /** При включении плагина: открыть/создать мир и, если лабиринт ещё не вставлен (или схема новая), построить его. */
   public void init() {
      this.name = this.ctx.plugin.getConfig().getString("dungeon.world", "civnext_sewer");
      File f = this.schematicFile();
      if (!f.isFile()) {
         f.getParentFile().mkdirs();
         try (InputStream in = this.ctx.plugin.getResource("dungeon/labyrinth.schematic")) {
            if (in != null && f.getName().equals("labyrinth.schematic")) {
               Files.copy(in, f.toPath());
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Подземелье: не удалось распаковать схему: " + e.getMessage());
         }
      }

      if (!f.isFile()) {
         this.ctx.plugin.getLogger().warning("Подземелье: нет схемы " + f + " — используется старая настройка dungeon.yml.");
         return;
      }

      World w = this.world();
      if (w == null) {
         return;
      }

      // dungeon.yml читался до загрузки мира подземелья — перечитать, чтобы вход/выход получили мир
      this.dungeon.load();
      if (!this.signature(f).equals(this.dungeon.layout()) || !this.dungeon.configured()) {
         this.build(null, false);
      } else {
         this.ctx.plugin.getLogger().info("Подземелье: мир '" + this.name + "', точек крыс " + this.dungeon.spawnCount());
      }
   }

   /** Загрузить (или создать пустым) мир подземелья и выставить правила. */
   public World world() {
      World w = Bukkit.getWorld(this.name);
      if (w == null) {
         try {
            w = new WorldCreator(this.name).environment(Environment.NORMAL).generator(new VoidGen()).generateStructures(false).createWorld();
         } catch (RuntimeException e) {
            this.ctx.plugin.getLogger().log(Level.WARNING, "Подземелье: мир '" + this.name + "' не создан", e);
            return null;
         }
      }

      if (w != null) {
         w.setGameRule(org.bukkit.GameRules.MOB_GRIEFING, false);
         w.setGameRule(org.bukkit.GameRules.SPAWN_MOBS, false);
         w.setGameRule(org.bukkit.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
         w.setGameRule(org.bukkit.GameRules.ADVANCE_TIME, false);
         w.setGameRule(org.bukkit.GameRules.ADVANCE_WEATHER, false);
         w.setGameRule(org.bukkit.GameRules.SPAWN_PATROLS, false);
         w.setGameRule(org.bukkit.GameRules.SPAWN_WANDERING_TRADERS, false);
         w.setGameRule(org.bukkit.GameRules.SPAWN_WARDENS, false);
         w.setDifficulty(Difficulty.NORMAL);
         // в подземелье возможен PvP (вики «Подземелье»)
         w.setPVP(true);
         w.setTime(18000L);
         w.setStorm(false);
      }

      return w;
   }

   /**
    * Вставить лабиринт: чтение и расчёт входа/точек — в фоне, вставка блоков — частями по тикам в главном потоке.
    * report получает сообщения о ходе (может быть null — тогда только в консоль).
    */
   public void build(Consumer<String> report, boolean force) {
      if (this.building) {
         say(report, "Подземелье уже строится.");
         return;
      }

      World w = this.world();
      File f = this.schematicFile();
      if (w == null || !f.isFile()) {
         say(report, "Нет мира или схемы подземелья: " + f);
         return;
      }

      this.building = true;
      // игроков внутри — наверх, пока мир перестраивается
      for (Player p : w.getPlayers()) {
         this.dungeon.leave(p);
      }

      this.dungeon.clearRats();
      say(report, "Подземелье: читаю схему " + f.getName() + "…");
      Bukkit.getScheduler().runTaskAsynchronously(this.ctx.plugin, () -> {
         try {
            LegacySchematic s = LegacySchematic.read(f);
            lavaToWater(s);
            Layout lay = Layout.compute(s, this.ctx.plugin.getConfig().getInt("dungeon.spawn-points", 40), this.ctx.plugin.getConfig().getInt("dungeon.spawn-spacing", 10));
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.paste(w, s, lay, this.signature(f), report));
         } catch (IOException | RuntimeException e) {
            this.ctx.plugin.getLogger().log(Level.WARNING, "Подземелье: ошибка схемы " + f, e);
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
               this.building = false;
               say(report, "§cСхема подземелья не прочиталась: " + e.getMessage());
            });
         }
      });
   }

   /** В канализации нет лавы: вся лава схемы (текучая 10 и стоячая 11) заменяется водой с тем же уровнем. */
   static int lavaToWater(LegacySchematic s) {
      int n = 0;
      byte[] b = s.blocks();
      for (int i = 0; i < b.length; i++) {
         if (b[i] == 10) {
            b[i] = 8;
            n++;
         } else if (b[i] == 11) {
            b[i] = 9;
            n++;
         }
      }

      return n;
   }

   private void say(Consumer<String> report, String msg) {
      this.ctx.plugin.getLogger().info(msg.replaceAll("§.", ""));
      if (report != null) {
         report.accept(msg);
      }
   }

   private int x0(LegacySchematic s) {
      return -s.width() / 2;
   }

   private int z0(LegacySchematic s) {
      return -s.length() / 2;
   }

   private void paste(World w, LegacySchematic s, Layout lay, String signature, Consumer<String> report) {
      int cols = (s.width() + 15) / 16;
      int rows = (s.length() + 15) / 16;
      int total = cols * rows;
      int[] next = {0};
      long t0 = System.currentTimeMillis();
      int x0 = this.x0(s);
      int z0 = this.z0(s);
      say(report, "Подземелье: вставка " + s.width() + "×" + s.height() + "×" + s.length() + " в мир '" + this.name + "' (" + total + " участков 16×16)…");
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, task -> {
         long start = System.nanoTime();
         try {
            while (next[0] < total && System.nanoTime() - start < TICK_BUDGET_NS) {
               int cx = next[0] % cols;
               int cz = next[0] / cols;
               this.pasteColumn(w, s, x0, z0, cx * 16, cz * 16);
               next[0]++;
            }
         } catch (RuntimeException e) {
            task.cancel();
            this.building = false;
            this.ctx.plugin.getLogger().log(Level.WARNING, "Подземелье: ошибка вставки", e);
            say(report, "§cОшибка вставки подземелья: " + e.getMessage());
            return;
         }

         if (next[0] >= total) {
            task.cancel();
            this.tiles(w, s, x0, z0);
            Location entry = new Location(w, x0 + lay.entry[0] + 0.5, BASE_Y + lay.entry[1], z0 + lay.entry[2] + 0.5, lay.yaw, 0.0F);
            int[] min = {x0, BASE_Y, z0};
            int[] max = {x0 + s.width() - 1, BASE_Y + s.height() - 1, z0 + s.length() - 1};
            List<double[]> spawns = new ArrayList<>();
            for (int[] p : lay.spawns) {
               spawns.add(new double[]{x0 + p[0] + 0.5, BASE_Y + p[1], z0 + p[2] + 0.5});
            }

            w.setSpawnLocation(entry);
            this.dungeon.applyLayout(w, entry, min, max, spawns, this.ctx.plugin.getConfig().getInt("dungeon.rats-per-point", 2), signature);
            this.building = false;
            say(report, "§aПодземелье готово за " + (System.currentTimeMillis() - t0) / 1000L + " с: вход " + entry.getBlockX() + " " + entry.getBlockY() + " " + entry.getBlockZ()
               + ", точек крыс " + spawns.size() + ", проходимых клеток " + lay.reachable + (this.ctx.legacy.unknownCount() > 0 ? ", неизвестных блоков " + this.ctx.legacy.unknownCount() : ""));
         }
      }, 1L, 1L);
   }

   /** Участок 16×16 схемы на всю высоту: блоки (воздух тоже — повторная вставка начисто). */
   private void pasteColumn(World w, LegacySchematic s, int x0, int z0, int sx, int sz) {
      for (int x = sx; x < Math.min(s.width(), sx + 16); x++) {
         for (int z = sz; z < Math.min(s.length(), sz + 16); z++) {
            for (int y = 0; y < s.height(); y++) {
               Block b = w.getBlockAt(x0 + x, BASE_Y + y, z0 + z);
               int id = s.id(x, y, z);
               if (id == 0) {
                  if (!b.getType().isAir()) {
                     b.setType(Material.AIR, false);
                  }
               } else {
                  b.setBlockData(this.blockData(s, x, y, z, id), false);
               }
            }
         }
      }
   }

   private BlockData blockData(LegacySchematic s, int x, int y, int z, int id) {
      int data = s.data(x, y, z);
      if (id == 54 || id == 146) {
         // сундуки схемы — эндер-сундуки: в подземелье открываются только они
         BlockData bd = Material.ENDER_CHEST.createBlockData();
         if (bd instanceof Directional d) {
            d.setFacing(facing(data));
         }

         return bd;
      }

      if (id == 175 && data >= 8 && y > 0) {
         // верхняя половина двойного растения: тип хранится в нижней
         BlockData lower = this.ctx.legacy.map(175, s.data(x, y - 1, z) & 7);
         if (lower instanceof Bisected bi) {
            bi.setHalf(Bisected.Half.TOP);
            return lower;
         }
      }

      return this.ctx.legacy.map(id, data);
   }

   private static BlockFace facing(int data) {
      return switch (data) {
         case 3 -> BlockFace.SOUTH;
         case 4 -> BlockFace.WEST;
         case 5 -> BlockFace.EAST;
         default -> BlockFace.NORTH;
      };
   }

   /** Блок-сущности схемы: черепа (тип и поворот) и таблички (текст). */
   private void tiles(World w, LegacySchematic s, int x0, int z0) {
      for (Map<String, Object> t : s.tiles()) {
         try {
            int x = ((Number)t.get("x")).intValue();
            int y = ((Number)t.get("y")).intValue();
            int z = ((Number)t.get("z")).intValue();
            Block b = w.getBlockAt(x0 + x, BASE_Y + y, z0 + z);
            String id = String.valueOf(t.get("id")).toLowerCase(java.util.Locale.ROOT).replace("minecraft:", "");
            if (id.equals("skull") && s.id(x, y, z) == 144) {
               int type = t.get("SkullType") instanceof Number n ? n.intValue() : 0;
               int data = s.data(x, y, z);
               String[] floor = {"skeleton_skull", "wither_skeleton_skull", "zombie_head", "player_head", "creeper_head", "dragon_head"};
               String[] wall = {"skeleton_wall_skull", "wither_skeleton_wall_skull", "zombie_wall_head", "player_wall_head", "creeper_wall_head", "dragon_wall_head"};
               int k = Math.max(0, Math.min(5, type));
               if (data <= 1) {
                  BlockData bd = Bukkit.createBlockData("minecraft:" + floor[k]);
                  if (bd instanceof Rotatable r) {
                     r.setRotation(ROT[(t.get("Rot") instanceof Number n ? n.intValue() : 0) & 15]);
                  }

                  b.setBlockData(bd, false);
               } else {
                  BlockData bd = Bukkit.createBlockData("minecraft:" + wall[k]);
                  if (bd instanceof Directional d) {
                     d.setFacing(facing(data));
                  }

                  b.setBlockData(bd, false);
               }
            } else if (id.equals("sign") && b.getState() instanceof Sign sign) {
               for (int i = 0; i < 4; i++) {
                  Object line = t.get("Text" + (i + 1));
                  if (line instanceof String js && !js.isBlank()) {
                     Component c;
                     try {
                        c = GsonComponentSerializer.gson().deserialize(js);
                     } catch (RuntimeException e) {
                        c = Component.text(js);
                     }

                     sign.getSide(Side.FRONT).line(i, c);
                  }
               }

               sign.setWaxed(true);
               sign.update(true, false);
            }
         } catch (RuntimeException e) {
            this.ctx.plugin.getLogger().warning("Подземелье: блок-сущность " + t.get("id") + ": " + e.getMessage());
         }
      }
   }

   private static final BlockFace[] ROT = {
      BlockFace.SOUTH, BlockFace.SOUTH_SOUTH_WEST, BlockFace.SOUTH_WEST, BlockFace.WEST_SOUTH_WEST, BlockFace.WEST, BlockFace.WEST_NORTH_WEST,
      BlockFace.NORTH_WEST, BlockFace.NORTH_NORTH_WEST, BlockFace.NORTH, BlockFace.NORTH_NORTH_EAST, BlockFace.NORTH_EAST, BlockFace.EAST_NORTH_EAST,
      BlockFace.EAST, BlockFace.EAST_SOUTH_EAST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_SOUTH_EAST
   };

   // ------------------------------------------------------------------ расчёт входа и точек крыс

   /** Вход (самое просторное место под сводом), проходимая область от него и точки крыс в ней (координаты схемы). */
   static final class Layout {
      /** Крысы не появляются ближе этого ко входу: только что спустившегося не должна сразу окружать стая. */
      static final int SAFE_ENTRY = 24;
      int[] entry;
      float yaw;
      int reachable;
      final List<int[]> spawns = new ArrayList<>();

      /** Через тело можно пройти (трава, цветы, лианы, факелы…). */
      static boolean airlike(int id) {
         return switch (id) {
            case 0, 6, 31, 32, 37, 38, 39, 40, 50, 55, 59, 63, 65, 66, 68, 69, 75, 76, 77, 78, 83, 106, 141, 142, 143, 171, 175 -> true;
            default -> false;
         };
      }

      static boolean hazard(int id) {
         // лавы в схеме уже нет (заменена водой, см. lavaToWater); остались огонь, кактус, паутина, магма
         return id == 51 || id == 81 || id == 30 || id == 213;
      }

      static boolean liquid(int id) {
         return id == 8 || id == 9 || id == 10 || id == 11;
      }

      /** Можно стоять сверху целым блоком (не забор, не стекло-панель, не стена). */
      static boolean floor(int id) {
         return id > 0 && !airlike(id) && !liquid(id) && !hazard(id) && switch (id) {
            case 85, 101, 102, 107, 113, 139, 160, 183, 184, 185, 186, 187, 188, 189, 190, 191, 192, 144, 397 -> false;
            default -> true;
         };
      }

      static Layout compute(LegacySchematic s, int points, int spacing) {
         int W = s.width();
         int H = s.height();
         int L = s.length();
         // «снаружи» — воздух, связанный с краем схемы (крыша диска, пространство над ним): там вход и крысы не ставятся
         BitSet outside = flood(s, edgeCells(s));
         // клетки, где может стоять игрок: 2 блока свободно, опора, внутри лабиринта, лавы/огня рядом нет
         BitSet stand = new BitSet(W * H * L);
         for (int y = 1; y < H - 2; y++) {
            for (int z = 0; z < L; z++) {
               for (int x = 0; x < W; x++) {
                  if (airlike(s.id(x, y, z)) && airlike(s.id(x, y + 1, z)) && floor(s.id(x, y - 1, z)) && !outside.get(s.index(x, y, z)) && !nearHazard(s, x, y, z)) {
                     stand.set(s.index(x, y, z));
                  }
               }
            }
         }

         // главный лабиринт — самая большая замкнутая проходимая область (мелкие карманы и купола не в счёт)
         BitSet main = null;
         BitSet done = new BitSet(W * H * L);
         for (int i = stand.nextSetBit(0); i >= 0; i = stand.nextSetBit(i + 1)) {
            if (!done.get(i)) {
               BitSet comp = flood(s, List.of(i));
               done.or(comp);
               if (main == null || comp.cardinality() > main.cardinality()) {
                  main = comp;
               }
            }
         }

         if (main != null) {
            stand.and(main);
         }

         // вход — самое просторное место главного лабиринта: больше всего стоячих клеток в квадрате 9×9 на той же высоте
         int best = -1;
         int bestScore = -1;
         for (int i = stand.nextSetBit(0); i >= 0; i = stand.nextSetBit(i + 1)) {
            int x = i % W;
            int z = (i / W) % L;
            int y = i / (W * L);
            int score = 0;
            for (int dz = -4; dz <= 4; dz++) {
               for (int dx = -4; dx <= 4; dx++) {
                  int xx = x + dx;
                  int zz = z + dz;
                  if (xx >= 0 && zz >= 0 && xx < W && zz < L && stand.get(s.index(xx, y, zz))) {
                     score++;
                  }
               }
            }

            if (score > bestScore) {
               bestScore = score;
               best = i;
            }
         }

         if (best < 0) {
            throw new IllegalStateException("в схеме нет места, где может стоять игрок");
         }

         Layout lay = new Layout();
         lay.entry = new int[]{best % W, best / (W * L), (best / W) % L};
         // проходимая область от входа (вода проходима, лава и огонь — нет)
         BitSet seen = flood(s, List.of(best));
         lay.reachable = seen.cardinality();
         // взгляд — в сторону, где больше свободного места
         int bx = lay.entry[0];
         int by = lay.entry[1];
         int bz = lay.entry[2];
         int[] free = new int[4];
         int[][] look = {{0, 1}, {-1, 0}, {0, -1}, {1, 0}};
         for (int k = 0; k < 4; k++) {
            for (int step = 1; step <= 12 && stand.get(s.index(clamp(bx + look[k][0] * step, W), by, clamp(bz + look[k][1] * step, L))); step++) {
               free[k]++;
            }
         }

         int dir = 0;
         for (int k = 1; k < 4; k++) {
            if (free[k] > free[dir]) {
               dir = k;
            }
         }

         lay.yaw = dir * 90.0F;
         // точки крыс: стоячие клетки проходимой области, не ближе spacing друг к другу и SAFE_ENTRY — ко входу
         List<Integer> cand = new ArrayList<>();
         for (int i = stand.nextSetBit(0); i >= 0; i = stand.nextSetBit(i + 1)) {
            if (seen.get(i) && !liquid(s.id(i % W, i / (W * L), (i / W) % L))) {
               cand.add(i);
            }
         }

         Collections.shuffle(cand, new Random(20261013L));
         for (int i : cand) {
            if (lay.spawns.size() >= points) {
               break;
            }

            int[] p = {i % W, i / (W * L), (i / W) % L};
            if (dist2(p, lay.entry) < SAFE_ENTRY * SAFE_ENTRY) {
               continue;
            }

            boolean far = true;
            for (int[] q : lay.spawns) {
               if (dist2(p, q) < spacing * spacing) {
                  far = false;
                  break;
               }
            }

            if (far) {
               lay.spawns.add(p);
            }
         }

         return lay;
      }

      static boolean passable(int id) {
         return id >= 0 && (airlike(id) || id == 8 || id == 9 || id == 30);
      }

      /** Проходимые клетки на гранях схемы (кроме дна). */
      private static List<Integer> edgeCells(LegacySchematic s) {
         List<Integer> out = new ArrayList<>();
         int W = s.width();
         int H = s.height();
         int L = s.length();
         for (int y = 0; y < H; y++) {
            for (int z = 0; z < L; z++) {
               for (int x = 0; x < W; x++) {
                  boolean edge = x == 0 || z == 0 || x == W - 1 || z == L - 1 || y == H - 1;
                  if (edge && passable(s.id(x, y, z))) {
                     out.add(s.index(x, y, z));
                  }
               }
            }
         }

         return out;
      }

      /** Заливка по проходимым клеткам (6 соседей) от стартовых. */
      private static BitSet flood(LegacySchematic s, List<Integer> starts) {
         int W = s.width();
         int L = s.length();
         int total = W * s.height() * L;
         BitSet seen = new BitSet(total);
         int[] queue = new int[total];
         int head = 0;
         int tail = 0;
         for (int st : starts) {
            if (!seen.get(st)) {
               seen.set(st);
               queue[tail++] = st;
            }
         }

         int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
         while (head < tail) {
            int i = queue[head++];
            int x = i % W;
            int z = (i / W) % L;
            int y = i / (W * L);
            for (int[] d : dirs) {
               if (passable(s.id(x + d[0], y + d[1], z + d[2]))) {
                  int n = s.index(x + d[0], y + d[1], z + d[2]);
                  if (!seen.get(n)) {
                     seen.set(n);
                     queue[tail++] = n;
                  }
               }
            }
         }

         return seen;
      }

      private static int clamp(int v, int n) {
         return Math.max(0, Math.min(n - 1, v));
      }

      private static int dist2(int[] a, int[] b) {
         int dx = a[0] - b[0];
         int dy = a[1] - b[1];
         int dz = a[2] - b[2];
         return dx * dx + dy * dy + dz * dz;
      }

      private static boolean nearHazard(LegacySchematic s, int x, int y, int z) {
         for (int dy = -1; dy <= 2; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
               for (int dx = -2; dx <= 2; dx++) {
                  if (hazard(s.id(x + dx, y + dy, z + dz))) {
                     return true;
                  }
               }
            }
         }

         // вода по ноги или голову — не место для входа/крыс
         return liquid(s.id(x, y, z)) || liquid(s.id(x, y + 1, z));
      }
   }

   // ------------------------------------------------------------------ нерушимость (как в мире боссов)

   /** Админ в творческом режиме может править мир подземелья руками. */
   private static boolean bypass(Player p) {
      return p != null && p.getGameMode() == GameMode.CREATIVE && p.hasPermission("civnext.dev");
   }

   private boolean in(World w) {
      return this.isSewer(w);
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBreak(BlockBreakEvent e) {
      if (this.in(e.getBlock().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onPlace(BlockPlaceEvent e) {
      if (this.in(e.getBlock().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBucket(PlayerBucketEmptyEvent e) {
      if (this.in(e.getBlock().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBucketFill(PlayerBucketFillEvent e) {
      if (this.in(e.getBlock().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onIgnite(BlockIgniteEvent e) {
      if (this.in(e.getBlock().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBurn(BlockBurnEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onSpread(BlockSpreadEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onFlow(BlockFromToEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onForm(BlockFormEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onFade(BlockFadeEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onFertilize(BlockFertilizeEvent e) {
      if (this.in(e.getBlock().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onLeaves(LeavesDecayEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onExplode(EntityExplodeEvent e) {
      if (this.in(e.getEntity().getWorld())) {
         e.blockList().clear();
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBlockExplode(BlockExplodeEvent e) {
      if (this.in(e.getBlock().getWorld())) {
         e.blockList().clear();
      }
   }

   /** В том числе чешуйницы-крысы не прячутся в камень и эндермены не таскают блоки. */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onChangeBlock(EntityChangeBlockEvent e) {
      if (this.in(e.getBlock().getWorld()) && !(e.getEntity() instanceof Player p && bypass(p))) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onHanging(HangingBreakEvent e) {
      if (this.in(e.getEntity().getWorld())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onHangingPlace(HangingPlaceEvent e) {
      if (this.in(e.getEntity().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   /** Лодки, вагонетки, стойки для брони. */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onEntityPlace(EntityPlaceEvent e) {
      if (this.in(e.getEntity().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onArmorStand(PlayerArmorStandManipulateEvent e) {
      if (this.in(e.getRightClicked().getWorld()) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onInteractEntity(PlayerInteractEntityEvent e) {
      if (this.in(e.getRightClicked().getWorld()) && !(e.getRightClicked() instanceof org.bukkit.entity.LivingEntity) && !bypass(e.getPlayer())) {
         e.setCancelled(true);
      }
   }

   /** Открывать и нажимать можно только эндер-сундуки; нажимные плиты и грядки не срабатывают, огонь не тушится. */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onInteract(PlayerInteractEvent e) {
      Block b = e.getClickedBlock();
      if (b == null || !this.in(b.getWorld()) || bypass(e.getPlayer())) {
         return;
      }

      if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
         if (b.getType() != Material.ENDER_CHEST) {
            e.setUseInteractedBlock(Result.DENY);
         }
      } else if (e.getAction() == Action.PHYSICAL) {
         e.setCancelled(true);
      } else if (e.getAction() == Action.LEFT_CLICK_BLOCK && e.getBlockFace() != null && b.getRelative(e.getBlockFace()).getType() == Material.FIRE) {
         e.setCancelled(true);
      }
   }

   /** Страховка: инвентари блоков (кроме эндер-сундука) не открываются. */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onOpen(InventoryOpenEvent e) {
      if (!(e.getPlayer() instanceof Player p) || !this.in(p.getWorld()) || bypass(p)) {
         return;
      }

      InventoryHolder h = e.getInventory().getHolder(false);
      if (h instanceof org.bukkit.block.BlockState || h instanceof org.bukkit.block.DoubleChest) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onTeleport(PlayerTeleportEvent e) {
      if (this.in(e.getFrom().getWorld()) && (e.getCause() == TeleportCause.ENDER_PEARL || e.getCause() == TeleportCause.CONSUMABLE_EFFECT)) {
         e.setCancelled(true);
      }
   }

   /** Сами мобы не появляются: только крысы волнами (SpawnReason.CUSTOM). */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onSpawn(CreatureSpawnEvent e) {
      if (this.in(e.getLocation().getWorld()) && e.getSpawnReason() != SpawnReason.CUSTOM) {
         e.setCancelled(true);
      }
   }

   /** Зашёл в мир подземелья, пока оно строится или выключено, — наверх. */
   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      if (this.in(p.getWorld()) && (this.building || !this.dungeon.configured())) {
         Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
            if (p.isOnline() && this.in(p.getWorld())) {
               p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            }
         }, 10L);
      }
   }

   private static final class VoidGen extends ChunkGenerator {
   }
}
