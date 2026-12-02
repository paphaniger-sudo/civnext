package dev.civnext.paper.civ;

import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.world.TemplateRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

public final class ConstructionService {
   private final CivContext ctx;
   public final Map<String, ConstructionService.Job> jobs = new LinkedHashMap<>();
   public final Map<String, Consumer<StructureInstance>> onComplete = new LinkedHashMap<>();
   private static final Set<String> POSITIONAL = Set.of(
      "towerfire",
      "arrowfire",
      "cannonfire",
      "itemframe",
      "growth",
      "firepit",
      "fire",
      "door",
      "horsespawn",
      "mulespawn",
      "power",
      "angle",
      "bigbig",
      "in",
      "tradeoutpost"
   );

   private final Map<String, Map<Long, String>> signMarkers = new HashMap<>();

   public ConstructionService(CivContext ctx) {
      this.ctx = ctx;
   }

   public double hammersFor(StructureDef def) {
      CivContext.Stats st = this.ctx.stats(def.id());
      return st != null && st.hammers() > 0.0 ? st.hammers() : def.hammerCost();
   }

   static String dirOf(String file) {
      String d = file.replaceAll(".*_(north|south|east|west)\\..*", "$1");
      return d.equals(file) ? "south" : d;
   }

   public Template template(StructureDef def, String file) throws IOException {
      if (file != null && file.startsWith(WallService.PREFIX)) {
         return this.ctx.walls.template(file.substring(WallService.PREFIX.length()));
      }

      TemplateRepository.Resolved r = this.ctx.templates.resolve(def, this.ctx.templateFolders.get(def.id()), dirOf(file), TemplateRepository.themeOf(file));
      return r.template();
   }

   /**
    * Метка таблички постройки (sign, prev, techbar…) или null, если это обычная вывеска. Берётся из шаблона,
    * по которому здание построено; кэш по uid постройки.
    */
   public String signMarker(StructureInstance si, Block b) {
      Map<Long, String> m = this.signMarkers.computeIfAbsent(si.uid(), k -> {
         Map<Long, String> out = new HashMap<>();

         try {
            for (TemplateBlock tb : this.template(si.def(), si.templateFile()).markers()) {
               String mk = tb.marker().trim();
               if (!isChest(mk) && !positional(mk) && !"control".equals(mk)) {
                  out.put(pack(tb.x(), tb.y(), tb.z()), mk);
               }
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Таблички " + si.def().id() + " #" + si.uid() + ": нет шаблона — " + e.getMessage());
         }

         return out;
      });
      return m.get(pack(b.getX() - si.cornerX(), b.getY() - si.cornerY(), b.getZ() - si.cornerZ()));
   }

   public int clearHeight(Template t) {
      return t.sizeY() + this.ctx.plugin.getConfig().getInt("construction.clear-extra-height", 10);
   }

   private static long pack(int x, int y, int z) {
      return (long)(x & 67108863) << 38 | (long)(z & 67108863) << 12 | y + 2048 & 4095;
   }

   /**
    * Каркас зоны стройки (как в buildingzone.schem): сплошной пол из бедрока на высоте постройки по всей зоне,
    * четыре угловые колонны и кольцо по периметру на верхнем уровне здания. Каркас стоит ровно на той высоте,
    * где будет здание, и охватывает его по длине, ширине и высоте.
    */
   public static List<int[]> ringCells(int x0, int y0, int z0, int width, int depth, int height) {
      List<int[]> out = new ArrayList<>();
      int top = y0 + Math.max(1, height) - 1;

      for (int x = 0; x < width; x++) {
         for (int z = 0; z < depth; z++) {
            out.add(new int[]{x0 + x, y0, z0 + z});
         }
      }

      for (int y = y0 + 1; y < top; y++) {
         for (int[] c : new int[][]{{0, 0}, {width - 1, 0}, {0, depth - 1}, {width - 1, depth - 1}}) {
            out.add(new int[]{x0 + c[0], y, z0 + c[1]});
         }
      }

      if (top > y0) {
         for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
               if (x == 0 || z == 0 || x == width - 1 || z == depth - 1) {
                  out.add(new int[]{x0 + x, top, z0 + z});
               }
            }
         }
      }

      return out;
   }

   private void buildRing(ConstructionService.Job j) {
      World w = Bukkit.getWorld(j.world);
      if (w != null) {
         BlockData bedrock = Material.BEDROCK.createBlockData();

         for (int[] c : ringCells(j.x, j.y, j.z, j.zw, j.zd, j.sy)) {
            Block b = w.getBlockAt(c[0], c[1], c[2]);
            j.ring.put(c[0] + "," + c[1] + "," + c[2], b.getBlockData().getAsString());
            b.setBlockData(bedrock, false);
         }

         this.indexRing(j);
      }
   }

   private void indexRing(ConstructionService.Job j) {
      j.ringSet = new HashSet<>();

      for (String k : j.ring.keySet()) {
         String[] p = k.split(",");
         j.ringSet.add(pack(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
      }
   }

   private void dissolveRing(ConstructionService.Job j, boolean finished) {
      if (!j.ring.isEmpty()) {
         World w = Bukkit.getWorld(j.world);
         if (w != null) {
            Map<Integer, TemplateBlock> wanted = new HashMap<>();
            if (finished) {
               Set<Integer> idx = new HashSet<>();

               for (String k : j.ring.keySet()) {
                  String[] p = k.split(",");
                  int rx = Integer.parseInt(p[0]) - j.x;
                  int ry = Integer.parseInt(p[1]) - j.y;
                  int rz = Integer.parseInt(p[2]) - j.z;
                  if (inBox(j, rx, ry, rz)) {
                     idx.add(cellIndex(j, rx, ry, rz));
                  }
               }

               for (TemplateBlock b : j.order) {
                  if (inBox(j, b.x(), b.y(), b.z())) {
                     int i = cellIndex(j, b.x(), b.y(), b.z());
                     if (idx.contains(i)) {
                        wanted.put(i, b);
                     }
                  }
               }
            }

            for (Entry<String, String> e : j.ring.entrySet()) {
               String[] p = e.getKey().split(",");
               int x = Integer.parseInt(p[0]);
               int y = Integer.parseInt(p[1]);
               int z = Integer.parseInt(p[2]);
               Block block = w.getBlockAt(x, y, z);
               int rx = x - j.x;
               int ry = y - j.y;
               int rz = z - j.z;
               if (finished && inBox(j, rx, ry, rz)) {
                  TemplateBlock b = wanted.get(cellIndex(j, rx, ry, rz));
                  if (b != null) {
                     this.applyBlock(j, w, b);
                  } else {
                     block.setType(Material.AIR, false);
                  }
               } else if (finished && ry == 0) {
                  // пол каркаса за пределами модели (зона шире здания) — возвращаем землю, чтобы не было дыр
                  block.setBlockData(safeData(e.getValue()), false);
               } else if (finished) {
                  block.setType(Material.AIR, false);
               } else {
                  block.setBlockData(safeData(e.getValue()), false);
               }
            }

            j.ring.clear();
            j.ringSet = Set.of();
         }
      }
   }

   private static boolean inBox(ConstructionService.Job j, int rx, int ry, int rz) {
      return rx >= 0 && ry >= 0 && rz >= 0 && rx < j.sx && ry < j.sy && rz < j.sz;
   }

   private static int cellIndex(ConstructionService.Job j, int rx, int ry, int rz) {
      return (ry * j.sz + rz) * j.sx + rx;
   }

   public ConstructionService.Job start(StructureDef def, Town town, World w, int x, int y, int z, TemplateRepository.Resolved res) {
      String uid = this.ctx.nextStructureId();
      double need = this.hammersFor(def)
         * (this.ctx.trade.buff(town, "hustle") > 0 ? 0.925 : 1.0)
         * this.ctx.buildRules.hammerFactor(def, town)
         * this.ctx.wonders.hammerFactor(def, this.ctx.civ.civOf(town));
      ConstructionService.Job j = new ConstructionService.Job(uid, def, town.name(), w.getName(), x, y, z, res.stored(), need);
      this.prepare(j, res.template());
      // слепок местности до расчистки: при сносе постройки земля вернётся как была (стены-линии — без слепка)
      if (res.stored() == null || !res.stored().startsWith(WallService.PREFIX)) {
         this.ctx.terrain.capture(uid, w, x, y, z, j.zw, j.zd, this.clearHeight(res.template()));
      }

      this.buildRing(j);
      this.jobs.put(uid, j);
      this.startClearing(j, res.template());
      return j;
   }

   public void resume(
      String uid,
      StructureDef def,
      String town,
      String world,
      int x,
      int y,
      int z,
      String file,
      double required,
      double done,
      int placed,
      boolean cleared,
      List<String> ring
   ) {
      ConstructionService.Job j = new ConstructionService.Job(uid, def, town, world, x, y, z, file, required);
      j.hammersDone = done;
      j.placed = placed;
      j.cleared = cleared || placed > 0;

      for (String r : ring) {
         String[] p = r.split(";", 4);
         if (p.length == 4) {
            j.ring.put(p[0] + "," + p[1] + "," + p[2], p[3]);
         }
      }

      try {
         Template t = this.template(def, file);
         this.prepare(j, t);
         this.indexRing(j);
         this.jobs.put(uid, j);
         if (!j.cleared) {
            this.startClearing(j, t);
         }
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("Стройка " + uid + " не восстановлена: " + e.getMessage());
      }
   }

   private void prepare(ConstructionService.Job j, Template t) {
      List<TemplateBlock> order = new ArrayList<>();
      j.sx = t.sizeX();
      j.sy = t.sizeY();
      j.sz = t.sizeZ();
      j.zw = t.chunksX() * 16;
      j.zd = t.chunksZ() * 16;
      Map<Long, String> chests = new HashMap<>();

      for (TemplateBlock b : t.blocks()) {
         if (!b.isAir() || b.marker() != null) {
            order.add(b);
            if (isChest(b.marker())) {
               chests.put(pack(b.x(), b.y(), b.z()), b.marker() + ":" + idOf(b));
            }
         }
      }

      j.chests = chests;
      order.sort(Comparator.comparingInt(TemplateBlock::y).thenComparingInt(TemplateBlock::z).thenComparingInt(TemplateBlock::x));
      j.order = order;
      j.ringSet = Set.of();
      this.ctx.civ.addShape(Shape.of("structure:" + j.uid, j.world, j.x, j.y, j.z, t));
   }

   private void startClearing(final ConstructionService.Job j, Template t) {
      if (!j.cleared && !j.clearing) {
         final World w = Bukkit.getWorld(j.world);
         if (w != null) {
            j.clearing = true;
            int height = this.clearHeight(t);
            final long volume = (long)j.zw * j.zd * height;
            final int perTick = Math.max(2000, this.ctx.plugin.getConfig().getInt("construction.clear-blocks-per-tick", 20000));
            (new BukkitRunnable() {
               long index = 0L;

               public void run() {
                  if (!ConstructionService.this.jobs.containsKey(j.uid)) {
                     this.cancel();
                  } else {
                     int budget = perTick;

                     while (budget-- > 0 && this.index < volume) {
                        long i = this.index++;
                        int rx = (int)(i % j.zw);
                        int rz = (int)(i / j.zw % j.zd);
                        int ry = (int)(i / ((long)j.zw * j.zd));
                        int x = j.x + rx;
                        int y = j.y + ry;
                        int z = j.z + rz;
                        if (!j.ringSet.contains(ConstructionService.pack(x, y, z))) {
                           Block b = w.getBlockAt(x, y, z);
                           if (!b.getType().isAir()) {
                              b.setType(Material.AIR, false);
                           }
                        }
                     }

                     if (this.index >= volume) {
                        j.cleared = true;
                        j.clearing = false;
                        this.cancel();
                     }
                  }
               }
            }).runTaskTimer(this.ctx.plugin, 1L, 1L);
         }
      }
   }

   /**
    * Вики VimeWorld («Молоточки»): молоточки города полностью расходуются за полчаса — стройка идёт вдвое
    * быстрее часового прироста (1000 молотков при 100 в час — 5 часов). construction.hammer-rate, по умолчанию 2.
    */
   public double hammerRate() {
      return this.ctx.plugin.getConfig().getDouble("construction.hammer-rate", 2.0);
   }

   public void minuteTick() {
      double min = this.ctx.plugin.getConfig().getDouble("construction.min-hammers-per-hour", 300.0);

      for (ConstructionService.Job j : List.copyOf(this.jobs.values())) {
         Town t = this.ctx.civ.town(j.town);
         double perHour = Math.max(min, (t == null ? 0.0 : t.lastHour(Town.Resource.HAMMERS)) * this.hammerRate());
         double wasProgress = j.progress();
         j.hammersDone = Math.min(j.hammersRequired, j.hammersDone + perHour / 60.0);
         this.ctx.wonders.progress(j, wasProgress);
         if (j.cleared) {
            int target = (int)Math.floor(j.order.size() * j.progress());
            int before = j.placed;
            this.place(j, target, 20000);
            if (j.placed > before) {
               this.soundAt(j);
            }

            if (j.progress() >= 1.0 && j.placed >= j.order.size()) {
               this.finish(j);
            }
         }
      }

      // улучшения города и военных лагерей набирают молоточки так же
      this.ctx.upgrades.minuteTick();
   }

   private void soundAt(ConstructionService.Job j) {
      World w = Bukkit.getWorld(j.world);
      if (w != null) {
         Location c = new Location(w, j.x + j.sx / 2.0, j.y + 1, j.z + j.sz / 2.0);
         w.playSound(c, Sound.BLOCK_STONE_PLACE, 1.5F, 0.8F);
      }
   }

   private void place(ConstructionService.Job j, int target, int budget) {
      World w = Bukkit.getWorld(j.world);
      if (w != null) {
         while (j.placed < target && budget-- > 0) {
            TemplateBlock b = j.order.get(j.placed++);
            if (!j.ringSet.contains(pack(j.x + b.x(), j.y + b.y(), j.z + b.z()))) {
               this.applyBlock(j, w, b);
            }
         }
      }
   }

   private void applyBlock(ConstructionService.Job j, World w, TemplateBlock b) {
      applyBlock(w, j.x, j.y, j.z, b, this.ctx, j.chests);
   }

   static void applyBlock(World w, int ox, int oy, int oz, TemplateBlock b, CivContext ctx, Map<Long, String> chests) {
      Block block = w.getBlockAt(ox + b.x(), oy + b.y(), oz + b.z());
      if ("control".equals(b.marker())) {
         block.setType(Material.OBSIDIAN, false);
      } else if (isChest(b.marker())) {
         block.setBlockData(chestData(b, chests), false);
      } else if (positional(b.marker())) {
         block.setType(Material.AIR, false);
      } else {
         BlockData data = b.spec().startsWith("legacy:") ? ctx.legacy.map(b.legacyId(), b.legacyData()) : safeData(b.spec());
         block.setBlockData(data, false);
         if (b.signLines() != null && block.getState() instanceof Sign s) {
            String[] lines = b.marker() != null ? markerText(b.marker(), b.signLines()) : b.signLines();

            for (int i = 0; i < 4 && i < lines.length; i++) {
               s.getSide(Side.FRONT).line(i, Component.text(lines[i]));
            }

            s.setWaxed(true);
            s.update(true, false);
         }
      }
   }

   public static void placeChests(World w, int ox, int oy, int oz, Template t) {
      Map<Long, String> chests = new HashMap<>();

      for (TemplateBlock b : t.blocks()) {
         if (isChest(b.marker())) {
            chests.put(pack(b.x(), b.y(), b.z()), b.marker() + ":" + idOf(b));
         }
      }

      for (TemplateBlock b : t.blocks()) {
         if (isChest(b.marker())) {
            w.getBlockAt(ox + b.x(), oy + b.y(), oz + b.z()).setBlockData(chestData(b, chests), false);
         }
      }
   }

   private static BlockData chestData(TemplateBlock b, Map<Long, String> chests) {
      Chest c = (Chest)Material.CHEST.createBlockData();
      BlockFace face = faceOf(b);
      c.setFacing(face);
      // как в ванили: type=left — вторая половина по часовой стрелке от facing, right — против
      BlockFace cw = clockwise(face);
      String id = b.marker() + ":" + idOf(b);
      boolean partnerCw = id.equals(chests.get(pack(b.x() + cw.getModX(), b.y(), b.z() + cw.getModZ())));
      boolean partnerCcw = id.equals(chests.get(pack(b.x() - cw.getModX(), b.y(), b.z() - cw.getModZ())));
      if (partnerCw) {
         c.setType(Type.LEFT);
      } else if (partnerCcw) {
         c.setType(Type.RIGHT);
      } else {
         c.setType(Type.SINGLE);
      }

      return c;
   }

   public static boolean positional(String marker) {
      return marker != null && POSITIONAL.contains(marker);
   }

   public boolean refreshable(StructureInstance si) {
      if (!this.jobs.containsKey(si.uid()) && Bukkit.getWorld(si.world()) != null) {
         String st = si.def().templateStatus();
         return st.equals("original") || st.equals("generated") && !si.def().wonder();
      } else {
         return false;
      }
   }

   public void refreshBlocks(List<StructureInstance> list, final BiConsumer<Integer, Integer> done) {
      final List<Object[]> work = new ArrayList<>();

      for (StructureInstance si : list) {
         try {
            work.add(new Object[]{si, Bukkit.getWorld(si.world()), this.template(si.def(), si.templateFile())});
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("refresh " + si.def().id() + " #" + si.uid() + ": " + e.getMessage());
         }
      }

      final int perTick = this.ctx.plugin.getConfig().getInt("paste.blocks-per-tick", 20000);
      (new BukkitRunnable() {
         int i;
         int k;
         int changed;

         public void run() {
            int budget = perTick;

            while (budget > 0 && this.i < work.size()) {
               StructureInstance si = (StructureInstance)work.get(this.i)[0];
               World w = (World)work.get(this.i)[1];
               List<TemplateBlock> blocks = ((Template)work.get(this.i)[2]).blocks();

               while (budget-- > 0 && this.k < blocks.size()) {
                  TemplateBlock b = blocks.get(this.k++);
                  if (b.marker() == null && !b.isAir() && !b.spec().startsWith("legacy:")) {
                     Block blk = w.getBlockAt(si.cornerX() + b.x(), si.cornerY() + b.y(), si.cornerZ() + b.z());
                     BlockState st = blk.getState(false);
                     if (!(st instanceof Container) && !(st instanceof Sign)) {
                        BlockData want = ConstructionService.safeData(b.spec());
                        if (want.getMaterial() != Material.CHEST && want.getMaterial() != Material.TRAPPED_CHEST && !blk.getBlockData().equals(want)) {
                           blk.setBlockData(want, false);
                           this.changed++;
                        }
                     }
                  }
               }

               if (this.k >= blocks.size()) {
                  this.i++;
                  this.k = 0;
               }
            }

            if (this.i >= work.size()) {
               this.cancel();
               done.accept(this.changed, work.size());
            }
         }
      }).runTaskTimer(this.ctx.plugin, 1L, 1L);
   }

   public static boolean isChest(String marker) {
      return "chest".equals(marker) || "outgoing".equals(marker) || "incoming".equals(marker);
   }

   static String idOf(TemplateBlock b) {
      if (b.signLines() == null) {
         return "";
      }

      for (String l : b.signLines()) {
         if (l != null && l.startsWith("id:")) {
            return l.substring(3).trim();
         }
      }

      return "";
   }

   private static BlockFace faceOf(TemplateBlock b) {
      if (!b.spec().startsWith("legacy:")) {
         Matcher m = Pattern.compile("facing=(north|south|east|west)").matcher(b.spec());
         return m.find() ? BlockFace.valueOf(m.group(1).toUpperCase(Locale.ROOT)) : BlockFace.SOUTH;
      }

      int d = b.legacyData();
      if (b.legacyId() == 63) {
         return switch (d / 4 % 4) {
            case 0 -> BlockFace.SOUTH;
            case 1 -> BlockFace.WEST;
            case 2 -> BlockFace.NORTH;
            default -> BlockFace.EAST;
         };
      } else {
         return switch (d) {
            case 2 -> BlockFace.NORTH;
            case 3 -> BlockFace.SOUTH;
            case 4 -> BlockFace.WEST;
            default -> BlockFace.EAST;
         };
      }
   }

   private static BlockFace clockwise(BlockFace f) {
      return switch (f) {
         case NORTH -> BlockFace.EAST;
         case EAST -> BlockFace.SOUTH;
         case SOUTH -> BlockFace.WEST;
         default -> BlockFace.NORTH;
      };
   }

   private static String[] markerText(String marker, String[] raw) {
      return switch (marker) {
         case "techbar" -> new String[]{"", "Исследование", "", ""};
         case "revive" -> new String[]{"", "Точка", "возрождения", ""};
         case "netherportal", "netherportald" -> new String[]{"§5Портал", "в Мир Боссов", "", "ПКМ"};
         case "sign" -> signText(raw);
         default -> new String[]{"", "", "", ""};
      };
   }

   private static String[] signText(String[] raw) {
      for (String l : raw) {
         if (l != null) {
            if (l.startsWith("sell:")) {
               String r = l.substring(5).trim();

               String ru = switch (r) {
                  case "iron" -> "Железо";
                  case "gold" -> "Золото";
                  case "diamond" -> "Алмазы";
                  case "emerald" -> "Изумруды";
                  default -> r;
               };
               return new String[]{"§1Обмен", ru, "", "ПКМ"};
            }

            if (l.startsWith("slot:")) {
               return new String[]{"§1Чары", "слот " + (Integer.parseInt(l.substring(5).trim()) + 1), "", "ПКМ"};
            }
         }
      }

      return new String[]{"", "", "", ""};
   }

   public static BlockData safeData(String spec) {
      try {
         return Bukkit.createBlockData(spec);
      } catch (IllegalArgumentException e) {
         return Material.STONE.createBlockData();
      }
   }

   private void finish(ConstructionService.Job j) {
      this.jobs.remove(j.uid);
      World w = Bukkit.getWorld(j.world);
      if (w != null) {
         this.dissolveRing(j, true);
      }

      StructureInstance si = new StructureInstance(j.uid, j.def, j.town, j.world, j.x, j.y, j.z, j.templateFile);
      si.setFoundation(true, this.ctx.clock.now());
      this.ctx.structures.put(j.uid, si);
      this.ctx.effects.invalidate();
      Town t = this.ctx.civ.town(j.town);
      if (t != null) {
         this.ctx.townSvc.tell(t, "§aПостроено: §f" + j.def.nameRu() + "§a!");
      }

      this.ctx.wonders.completed(si);
      Consumer<StructureInstance> cb = this.onComplete.get(j.def.id());
      if (cb != null) {
         cb.accept(si);
      }
   }

   public void finishNow(ConstructionService.Job j) {
      j.hammersDone = j.hammersRequired;
      if (!j.cleared) {
         j.clearing = true;
         this.clearNow(j);
      }

      this.place(j, j.order.size(), Integer.MAX_VALUE);
      this.finish(j);
   }

   private void clearNow(ConstructionService.Job j) {
      World w = Bukkit.getWorld(j.world);
      if (w != null) {
         try {
            int height = this.clearHeight(this.template(j.def, j.templateFile));

            for (int ry = 0; ry < height; ry++) {
               for (int rz = 0; rz < j.zd; rz++) {
                  for (int rx = 0; rx < j.zw; rx++) {
                     int x = j.x + rx;
                     int y = j.y + ry;
                     int z = j.z + rz;
                     if (!j.ringSet.contains(pack(x, y, z))) {
                        Block b = w.getBlockAt(x, y, z);
                        if (!b.getType().isAir()) {
                           b.setType(Material.AIR, false);
                        }
                     }
                  }
               }
            }
         } catch (IOException var11) {
         }
      }

      j.cleared = true;
      j.clearing = false;
   }

   public void abort(ConstructionService.Job j) {
      this.jobs.remove(j.uid);
      this.dissolveRing(j, false);
      this.ctx.civ.removeShape("structure:" + j.uid);
      // недостроенное здание исчезает — местность как до стройки
      this.ctx.terrain.restore(j.uid, null);
   }

   public void demolish(StructureInstance si) {
      World w = Bukkit.getWorld(si.world());
      if (WallService.isLine(si)) {
         // стена-линия: только блоки сегментов, а не вся коробка вокруг
         this.ctx.walls.demolish(si);
         w = null;
      } else if (this.ctx.terrain.restore(si.uid(), null)) {
         // есть слепок местности до стройки — возвращаем землю как была (партиями по тикам)
         w = null;
      }

      if (w != null) {
         try {
            Template t = this.template(si.def(), si.templateFile());
            int zw = t.chunksX() * 16;
            int zd = t.chunksZ() * 16;
            int h = t.sizeY() + 2;

            for (int y = 0; y < h; y++) {
               for (int z = 0; z < zd; z++) {
                  for (int x = 0; x < zw; x++) {
                     Block b = w.getBlockAt(si.cornerX() + x, si.cornerY() + y, si.cornerZ() + z);
                     if (!b.getType().isAir()) {
                        b.setType(Material.AIR, false);
                     }
                  }
               }
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Снос " + si.uid() + ": нет шаблона — блоки останутся: " + e.getMessage());
         }
      }

      this.ctx.structures.remove(si.uid());
      this.ctx.mining.forget(si.uid());
      this.ctx.civ.removeShape("structure:" + si.uid());
      this.ctx.effects.invalidate();
   }

   public List<ConstructionService.Job> jobsOf(Town t) {
      List<ConstructionService.Job> out = new ArrayList<>();

      for (ConstructionService.Job j : this.jobs.values()) {
         if (j.town.equalsIgnoreCase(t.name())) {
            out.add(j);
         }
      }

      return out;
   }

   public String eta(ConstructionService.Job j) {
      double min = this.ctx.plugin.getConfig().getDouble("construction.min-hammers-per-hour", 300.0);
      Town t = this.ctx.civ.town(j.town);
      double perHour = Math.max(min, (t == null ? 0.0 : t.lastHour(Town.Resource.HAMMERS)) * this.hammerRate());
      double hours = (j.hammersRequired - j.hammersDone) / perHour;
      return Msg.duration((long)(hours * 3600000.0 / Math.max(0.001, this.ctx.clock.speed())));
   }

   public void notifyNearby(Player p, ConstructionService.Job j) {
      p.sendMessage(
         "§6[Civ] §r§7Стройка §f"
            + j.def.nameRu()
            + "§7: "
            + Math.round(j.progress() * 100.0)
            + "% ("
            + Msg.num(j.hammersDone)
            + " / "
            + Msg.num(j.hammersRequired)
            + " молоточков), осталось ~"
            + this.eta(j)
            + (j.cleared ? "" : " §8(зона ещё очищается)")
      );
   }

   public static final class Job {
      public final String uid;
      public final StructureDef def;
      public final String town;
      public final String world;
      public final int x;
      public final int y;
      public final int z;
      public final String templateFile;
      public final double hammersRequired;
      public double hammersDone;
      public int placed;
      public boolean cleared;
      public final Map<String, String> ring = new LinkedHashMap<>();
      transient List<TemplateBlock> order;
      transient int sx;
      transient int sy;
      transient int sz;
      transient int zw;
      transient int zd;
      transient Set<Long> ringSet;
      transient boolean clearing;
      transient Map<Long, String> chests = Map.of();
      transient Consumer<StructureInstance> onDone;

      Job(String uid, StructureDef def, String town, String world, int x, int y, int z, String templateFile, double hammersRequired) {
         this.uid = uid;
         this.def = def;
         this.town = town;
         this.world = world;
         this.x = x;
         this.y = y;
         this.z = z;
         this.templateFile = templateFile;
         this.hammersRequired = hammersRequired;
      }

      public double progress() {
         return this.hammersRequired <= 0.0 ? 1.0 : Math.min(1.0, this.hammersDone / this.hammersRequired);
      }
   }
}
