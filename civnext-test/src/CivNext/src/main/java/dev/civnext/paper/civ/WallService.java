package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Стены по вики (spec-fixes.md 7.5): «/build Стена» — два удара пустой рукой (начало и конец), линия сегментов
 * 1×6×1 (укреплённая — 3×10×3), каждый сегмент на поверхности своей колонны. Одна команда — одна постройка
 * (StructureInstance с шаблоном «wall-line:uid»), общий HP = HP сегмента × N; при нуле руинами становится вся стена.
 * Цена за сегмент, содержание — за каждый чанк со стеной. Ломать блоки под стеной могут только члены цивилизации.
 */
public final class WallService implements Listener {
   public static final String PREFIX = "wall-line:";
   private static final long PICK_MS = 60_000L;
   private final CivContext ctx;
   private final Map<String, Line> lines = new LinkedHashMap<>();
   private final Map<String, Template> cache = new HashMap<>();
   /** Колонна (мир,x,z) → uid стены и нижний Y сегмента — для правила «под стеной ломают только свои». */
   private final Map<String, Object[]> columns = new HashMap<>();
   private final Map<UUID, Pick> picks = new HashMap<>();

   /** Стена: вид, мир, основания сегментов (x, y, z — центр сегмента, y — нижний блок). */
   public record Line(String kind, String world, List<int[]> segments) {
   }

   private static final class Pick {
      final StructureDef def;
      final long until = System.currentTimeMillis() + PICK_MS;
      Block first;

      Pick(StructureDef def) {
         this.def = def;
      }
   }

   public WallService(CivContext ctx) {
      this.ctx = ctx;
   }

   private File file() {
      return new File(this.ctx.plugin.getDataFolder(), "walls.yml");
   }

   public static boolean isWall(String id) {
      return id.equals("wall") || id.equals("fortified_wall");
   }

   public static boolean isLine(StructureInstance si) {
      return si.templateFile() != null && si.templateFile().startsWith(PREFIX);
   }

   private static int width(String kind) {
      return kind.equals("fortified_wall") ? 3 : 1;
   }

   private static int height(String kind) {
      return kind.equals("fortified_wall") ? 10 : 6;
   }

   private Material material(String kind) {
      return kind.equals("fortified_wall") ? Material.DEEPSLATE_BRICKS : Material.STONE_BRICKS;
   }

   /** HP одного сегмента (вики: 15 / 75). */
   public double hpPerSegment(String kind) {
      return this.ctx.plugin.getConfig().getDouble("walls." + kind + ".hp-per-segment", kind.equals("fortified_wall") ? 75.0 : 15.0);
   }

   public double costPerSegment(String kind) {
      return this.ctx.plugin.getConfig().getDouble("walls." + kind + ".cost-per-segment", kind.equals("fortified_wall") ? 500.0 : 100.0);
   }

   public double upkeepPerChunk(String kind) {
      return this.ctx.plugin.getConfig().getDouble("walls." + kind + ".upkeep-per-chunk", kind.equals("fortified_wall") ? 1000.0 : 300.0);
   }

   public int maxSegments() {
      return this.ctx.plugin.getConfig().getInt("walls.max-segments", 64);
   }

   public Line line(StructureInstance si) {
      return isLine(si) ? this.lines.get(si.templateFile().substring(PREFIX.length())) : null;
   }

   public int segments(StructureInstance si) {
      Line l = this.line(si);
      return l == null ? 1 : l.segments().size();
   }

   /** Полный HP стены (HP сегмента × число сегментов). */
   public double fullHp(StructureInstance si) {
      Line l = this.line(si);
      return l == null ? si.def().maxHp() : this.hpPerSegment(l.kind()) * l.segments().size();
   }

   /** Множитель урона: HP постройки хранится в шкале def.maxHp, стена — в шкале fullHp. */
   public double damageScale(StructureInstance si) {
      return si.def().maxHp() / Math.max(1.0, this.fullHp(si));
   }

   public double upkeep(StructureInstance si) {
      Line l = this.line(si);
      if (l == null) {
         return 0.0;
      }

      Set<Long> chunks = new HashSet<>();
      for (int[] s : l.segments()) {
         chunks.add(((long)(s[0] >> 4) << 32) ^ (s[2] >> 4 & 0xffffffffL));
      }

      return this.upkeepPerChunk(l.kind()) * chunks.size();
   }

   // ------------------------------------------------------------------ шаблон

   /** Шаблон стены uid (блоки сегментов относительно угла). */
   public Template template(String uid) throws IOException {
      Template t = this.cache.get(uid);
      if (t != null) {
         return t;
      }

      Line l = this.lines.get(uid);
      if (l == null) {
         throw new IOException("нет стены " + uid);
      }

      t = this.build(uid, l);
      this.cache.put(uid, t);
      return t;
   }

   /** Угол (минимум) всех блоков линии. */
   private static int[] corner(Line l) {
      int w = width(l.kind()) / 2;
      int x = Integer.MAX_VALUE;
      int y = Integer.MAX_VALUE;
      int z = Integer.MAX_VALUE;
      for (int[] s : l.segments()) {
         x = Math.min(x, s[0] - w);
         y = Math.min(y, s[1]);
         z = Math.min(z, s[2] - w);
      }

      return new int[]{x, y, z};
   }

   private Template build(String uid, Line l) {
      int[] c = corner(l);
      int w = width(l.kind()) / 2;
      int h = height(l.kind());
      String spec = this.material(l.kind()).createBlockData().getAsString();
      Map<Long, TemplateBlock> blocks = new LinkedHashMap<>();
      int mx = 0;
      int my = 0;
      int mz = 0;
      for (int[] s : l.segments()) {
         for (int dx = -w; dx <= w; dx++) {
            for (int dz = -w; dz <= w; dz++) {
               for (int dy = 0; dy < h; dy++) {
                  int x = s[0] + dx - c[0];
                  int y = s[1] + dy - c[1];
                  int z = s[2] + dz - c[2];
                  blocks.put(((long)x << 40) ^ ((long)y << 20) ^ z, new TemplateBlock(x, y, z, spec, null, null));
                  mx = Math.max(mx, x + 1);
                  my = Math.max(my, y + 1);
                  mz = Math.max(mz, z + 1);
               }
            }
         }
      }

      return new Template(PREFIX + uid, mx, my, mz, new ArrayList<>(blocks.values()));
   }

   private void index(String uid, Line l) {
      int w = width(l.kind()) / 2;
      for (int[] s : l.segments()) {
         for (int dx = -w; dx <= w; dx++) {
            for (int dz = -w; dz <= w; dz++) {
               this.columns.put(l.world() + "," + (s[0] + dx) + "," + (s[2] + dz), new Object[]{uid, s[1]});
            }
         }
      }
   }

   // ------------------------------------------------------------------ постройка

   /** /build Стена: ждём два удара пустой рукой. */
   public void begin(Player p, StructureDef def) {
      this.picks.put(p.getUniqueId(), new Pick(def));
      Msg.info(
         p,
         "§e" + def.nameRu() + ": §fс пустой рукой ударьте (ЛКМ) по блоку начала стены, затем по блоку конца. "
            + "§7Сегмент " + width(def.id()) + "×" + height(def.id()) + "×" + width(def.id()) + ", "
            + Msg.coins(this.costPerSegment(def.id())) + " за сегмент, до " + this.maxSegments() + " сегментов. 60 с."
      );
   }

   @EventHandler(priority = EventPriority.LOW)
   public void onHit(PlayerInteractEvent e) {
      Pick pick = this.picks.get(e.getPlayer().getUniqueId());
      if (pick == null || e.getAction() != Action.LEFT_CLICK_BLOCK || e.getClickedBlock() == null) {
         return;
      }

      Player p = e.getPlayer();
      if (System.currentTimeMillis() > pick.until) {
         this.picks.remove(p.getUniqueId());
         Msg.info(p, "Выбор стены отменён (прошло 60 с). /build Стена — заново.");
         return;
      }

      if (!p.getInventory().getItemInMainHand().getType().isAir()) {
         return;
      }

      e.setCancelled(true);
      Block b = e.getClickedBlock();
      if (pick.first == null) {
         pick.first = b;
         p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5F, 1.4F);
         Msg.info(p, "Начало стены: " + b.getX() + " " + b.getY() + " " + b.getZ() + ". Теперь ударьте по блоку конца.");
         return;
      }

      this.picks.remove(p.getUniqueId());
      Block a = pick.first;
      try {
         this.propose(p, pick.def, a, b);
      } catch (Msg.Fail ex) {
         Msg.err(p, ex.getMessage());
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.picks.remove(e.getPlayer().getUniqueId());
   }

   /** Точки линии по XZ с шагом step (сегменты встык). */
   static List<int[]> points(int x0, int z0, int x1, int z1, int step) {
      List<int[]> out = new ArrayList<>();
      int dx = x1 - x0;
      int dz = z1 - z0;
      int len = Math.max(Math.abs(dx), Math.abs(dz));
      int n = len / step;
      if (n == 0) {
         out.add(new int[]{x0, z0});
         return out;
      }

      for (int i = 0; i <= n; i++) {
         double t = (double)(i * step) / len;
         out.add(new int[]{(int)Math.round(x0 + dx * t), (int)Math.round(z0 + dz * t)});
      }

      return out;
   }

   /** Сегменты на поверхности: {x, нижний y, z}. */
   private List<int[]> segments(World w, String kind, Block a, Block b) {
      int step = width(kind);
      List<int[]> out = new ArrayList<>();
      for (int[] pt : points(a.getX(), a.getZ(), b.getX(), b.getZ(), step)) {
         int y = w.getHighestBlockYAt(pt[0], pt[1], HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
         out.add(new int[]{pt[0], y, pt[1]});
      }

      return out;
   }

   /** Почему стена в этих сегментах нельзя; null — можно. */
   private String problem(World w, Town t, String kind, List<int[]> segs) {
      if (segs.size() > this.maxSegments()) {
         return "слишком длинная стена: " + segs.size() + " сегментов (не больше " + this.maxSegments() + ")";
      }

      int wd = width(kind) / 2;
      int h = height(kind);
      for (int[] s : segs) {
         for (int dx = -wd; dx <= wd; dx++) {
            for (int dz = -wd; dz <= wd; dz++) {
               int x = s[0] + dx;
               int z = s[2] + dz;
               Town at = this.ctx.civ.townAtChunk(w.getName(), x >> 4, z >> 4);
               if (at != t) {
                  return "сегмент " + x + " " + z + " вне привата города " + t.name();
               }

               // dy = −1: сегмент не может стоять на другой постройке (например, поверх стены)
               for (int dy = -1; dy < h; dy++) {
                  if (this.ctx.civ.shapeAt(w.getName(), x, s[1] + dy, z) != null) {
                     return "сегмент " + x + " " + (s[1] + dy) + " " + z + " задевает другую постройку";
                  }
               }
            }
         }
      }

      return null;
   }

   private void propose(Player p, StructureDef def, Block a, Block b) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.townOf(r);
      if (t == null) {
         throw Msg.fail("Вы не состоите в городе.");
      }

      Civilization c = this.ctx.civ.civOf(t);
      String why = this.ctx.buildRules.blocker(def, t, c, r, false);
      if (why != null) {
         throw Msg.fail(def.nameRu() + ": " + why + ".");
      }

      World w = a.getWorld();
      if (!w.equals(b.getWorld())) {
         throw Msg.fail("Начало и конец стены — в разных мирах.");
      }

      List<int[]> segs = this.segments(w, def.id(), a, b);
      String bad = this.problem(w, t, def.id(), segs);
      this.preview(p, def.id(), segs, bad != null);
      if (bad != null) {
         throw Msg.fail(def.nameRu() + ": " + bad + ".");
      }

      double cost = this.costPerSegment(def.id()) * segs.size();
      Line probe = new Line(def.id(), w.getName(), segs);
      Set<Long> chunks = new HashSet<>();
      for (int[] s : segs) {
         chunks.add(((long)(s[0] >> 4) << 32) ^ (s[2] >> 4 & 0xffffffffL));
      }

      Ui.confirm(
         p,
         "§6" + def.nameRu(),
         List.of(
            "§7Сегментов: §f" + segs.size() + "§7 (" + width(def.id()) + "×" + height(def.id()) + "×" + width(def.id()) + ")",
            "§7Цена: §6" + Msg.coins(cost) + "§7 из казны города",
            "§7Содержание: §6" + Msg.coins(this.upkeepPerChunk(def.id()) * chunks.size()) + "§7/сутки (" + chunks.size() + " чанк.)",
            "§7Прочность: §c" + Msg.num(this.hpPerSegment(def.id()) * segs.size()) + "§7 — сломают один участок до нуля, рухнет вся стена.",
            "§7Частицы показывают линию стены."
         ),
         "Строить",
         pl -> this.create(pl, t, def, probe, cost)
      );
   }

   private void preview(Player p, String kind, List<int[]> segs, boolean bad) {
      Particle.DustOptions dust = new Particle.DustOptions(bad ? org.bukkit.Color.RED : org.bukkit.Color.LIME, 1.4F);
      int h = height(kind);
      new org.bukkit.scheduler.BukkitRunnable() {
         int left = 10;

         public void run() {
            if (!p.isOnline() || this.left-- <= 0) {
               this.cancel();
               return;
            }

            for (int[] s : segs) {
               for (int dy = 0; dy < h; dy += 2) {
                  p.spawnParticle(Particle.DUST, s[0] + 0.5, s[1] + dy + 0.5, s[2] + 0.5, 1, dust);
               }
            }
         }
      }.runTaskTimer(this.ctx.plugin, 0L, 20L);
   }

   private void create(Player p, Town t, StructureDef def, Line l, double cost) {
      World w = Bukkit.getWorld(l.world());
      String bad = this.problem(w, t, def.id(), l.segments());
      if (bad != null) {
         throw Msg.fail(def.nameRu() + ": " + bad + ".");
      }

      if (!t.withdraw(cost)) {
         throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
      }

      String uid = this.ctx.nextStructureId();
      this.lines.put(uid, l);
      Template tpl = this.build(uid, l);
      this.cache.put(uid, tpl);
      int[] c = corner(l);
      Material m = this.material(def.id());
      for (TemplateBlock b : tpl.blocks()) {
         w.getBlockAt(c[0] + b.x(), c[1] + b.y(), c[2] + b.z()).setType(m, false);
      }

      StructureInstance si = new StructureInstance(uid, def, t.name(), w.getName(), c[0], c[1], c[2], PREFIX + uid);
      si.setFoundation(true, this.ctx.clock.now());
      this.ctx.structures.put(uid, si);
      this.ctx.civ.addShape(Shape.of("structure:" + uid, w.getName(), c[0], c[1], c[2], tpl));
      this.index(uid, l);
      this.save();
      this.ctx.effects.invalidate();
      p.playSound(p.getLocation(), Sound.BLOCK_STONE_PLACE, 1.0F, 0.8F);
      this.ctx.townSvc.tell(t, "§a" + p.getName() + " построил «" + def.nameRu() + "» #" + uid + ": " + l.segments().size() + " сегм., " + Msg.coins(cost) + ".");
   }

   /** Снос стены: убрать только блоки сегментов. */
   public void demolish(StructureInstance si) {
      Line l = this.line(si);
      World w = Bukkit.getWorld(si.world());
      if (l != null && w != null) {
         try {
            Template t = this.template(si.templateFile().substring(PREFIX.length()));
            for (TemplateBlock b : t.blocks()) {
               w.getBlockAt(si.cornerX() + b.x(), si.cornerY() + b.y(), si.cornerZ() + b.z()).setType(Material.AIR, false);
            }
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Снос стены " + si.uid() + ": " + e.getMessage());
         }
      }

      String uid = si.templateFile().substring(PREFIX.length());
      this.lines.remove(uid);
      this.cache.remove(uid);
      this.columns.values().removeIf(v -> uid.equals(v[0]));
      this.save();
   }

   // ------------------------------------------------------------------ под стеной

   @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
   public void onBreakUnder(BlockBreakEvent e) {
      Block b = e.getBlock();
      Object[] col = this.columns.get(b.getWorld().getName() + "," + b.getX() + "," + b.getZ());
      if (col == null || b.getY() >= (Integer)col[1]) {
         return;
      }

      StructureInstance si = this.ctx.structures.get((String)col[0]);
      if (si == null || e.getPlayer().hasPermission("civnext.bypass")) {
         return;
      }

      Town wt = this.ctx.civ.town(si.town());
      Civilization owner = wt == null ? null : this.ctx.civ.civOf(wt);
      Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(e.getPlayer()));
      if (owner != null && owner != mine) {
         e.setCancelled(true);
         Msg.err(e.getPlayer(), "Под стеной копать могут только члены цивилизации «" + owner.name() + "».");
      }
   }

   // ------------------------------------------------------------------ хранение

   public void load() {
      this.lines.clear();
      this.cache.clear();
      this.columns.clear();
      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file());
      for (String uid : y.getKeys(false)) {
         ConfigurationSection s = y.getConfigurationSection(uid);
         if (s == null) {
            continue;
         }

         List<int[]> segs = new ArrayList<>();
         for (String v : s.getStringList("segments")) {
            String[] p = v.split(",");
            segs.add(new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())});
         }

         Line l = new Line(s.getString("kind", "wall"), s.getString("world", "world"), segs);
         this.lines.put(uid, l);
         this.index(uid, l);
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      for (Map.Entry<String, Line> e : this.lines.entrySet()) {
         ConfigurationSection s = y.createSection(e.getKey());
         s.set("kind", e.getValue().kind());
         s.set("world", e.getValue().world());
         List<String> segs = new ArrayList<>();
         for (int[] p : e.getValue().segments()) {
            segs.add(p[0] + "," + p[1] + "," + p[2]);
         }

         s.set("segments", segs);
      }

      try {
         y.save(this.file());
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("walls.yml: " + e.getMessage());
      }
   }

   /** Для тестов: построить стену без ударов и диалога. Возвращает uid или текст ошибки. */
   public String devCreate(Player p, String kind, int x0, int z0, int x1, int z1) {
      StructureDef def = this.ctx.catalog.get(kind);
      Resident r = this.ctx.civ.resident(p);
      Town t = this.ctx.civ.townOf(r);
      if (def == null || t == null) {
         return "нет постройки или города";
      }

      World w = p.getWorld();
      List<int[]> segs = this.segments(w, kind, w.getBlockAt(x0, 64, z0), w.getBlockAt(x1, 64, z1));
      String bad = this.problem(w, t, kind, segs);
      if (bad != null) {
         return bad;
      }

      double cost = this.costPerSegment(kind) * segs.size();
      this.create(p, t, def, new Line(kind, w.getName(), segs), cost);
      return "ok " + segs.size() + " " + cost;
   }

   public Location centerOf(StructureInstance si) {
      Line l = this.line(si);
      if (l == null || l.segments().isEmpty()) {
         return null;
      }

      int[] s = l.segments().get(l.segments().size() / 2);
      return new Location(Bukkit.getWorld(l.world()), s[0] + 0.5, s[1] + height(l.kind()) + 1.0, s[2] + 0.5);
   }
}
