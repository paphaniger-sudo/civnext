package dev.civnext.paper.gui;

import dev.civnext.core.civ.TechTree;
import dev.civnext.paper.map.Png;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * Графика окна древа технологий (TechChest) в ресурспаке. Окно — сундук 9×6, а картинка во весь экран рисуется его
 * заголовком через TitleCanvas (привязка к центру и углам экрана шейдером, поэтому ничего не «плывёт»). Строки древа —
 * направления (военное, производство, экономика, культура, чудеса), столбцы — глубина (через ячейку). Узлы — плитки
 * цвета направления с иконкой предмета Minecraft (из клиентского jar на сервере), по 4 статуса: в «линзе» 9×6 это
 * предметы (кликаются, подсказка при наведении), вокруг — глифы. Связи — пунктир цвета направления по промежуткам
 * между рядами и столбцами (не проходят под плитками). Поле — тёмное в точку, с полосами направлений.
 *
 * <p>Шрифты civnext:tg_&lt;привязка&gt; (TitleCanvas.Anchor): ванильный текст и значки HUD со сдвигом на слот привязки и
 * свои картинки: поле (E000+32r+k, куски 128×128), узлы (F100+4i+статус, 16 px из 48 px), кольцо выбора, рамка линзы,
 * подложка инвентаря, панели, сплошной фон.
 */
public final class TechArt {
   public static volatile Supplier<TechTree> TREE;
   public static volatile File CLIENT_JAR;
   /** Плитка узла в картинках, px (на экране — 16 px GUI). */
   static final int TPX = 48;
   /** Ячейка сундука и поле вокруг древа, px GUI. */
   static final int G = 18;
   static final int GM = 27;
   static final int FT = 128;
   /** Левый верхний угол предмета ячейки (0, 0) окна от центра экрана. */
   static final int LENS_X = -80;
   static final int LENS_Y = -93;
   static final char RING = '';
   static final char LENS = '';
   static final char INV = '';
   /** Панель по углам — из кусков: верх, строка 10 px (повторяется), низ. */
   static final char P_TOP = '\uf0f2';
   static final char P_ROW = '\uf0f3';
   static final char P_BOT = '\uf0f4';
   static final char SOLID = '';
   static final int PANEL_W = 148;
   static final int P_CAP = 6;
   static final int BG = 0x0D1014;

   /** Направление ветки: цвет плитки и подпись полосы. */
   public enum Cat {
      MIL(0xC23A44, "Военное дело"),
      PROD(0x2E9E9E, "Производство"),
      ECON(0x4A9E52, "Экономика"),
      CULT(0xB23C92, "Культура"),
      WONDER(0xD4A230, "Чудеса света");

      public final int rgb;
      public final String title;

      Cat(int rgb, String title) {
         this.rgb = rgb;
         this.title = title;
      }
   }

   /** Раскладка: порядок технологий (индекс глифа), столбец/ряд, направление, полосы направлений (первый и последний ряд). */
   public record Layout(List<String> ids, Map<String, Integer> index, Map<String, int[]> pos, Map<String, Cat> cat, Map<Cat, int[]> lanes, int cols, int rows) {
      /** Ширина сетки в ячейках: столбцы древа через одну. */
      public int gridW() {
         return 2 * (this.cols - 1) + 1;
      }

      public int fieldW() {
         return 2 * GM + G * this.gridW();
      }

      public int fieldH() {
         return 2 * GM + G * this.rows;
      }

      public int tilesX() {
         return (this.fieldW() + FT - 1) / FT;
      }

      public int tilesY() {
         return (this.fieldH() + FT - 1) / FT;
      }
   }

   private static Layout cached;
   private static TechTree cachedFor;

   private TechArt() {
   }

   static char fieldChar(int r, int k) {
      return (char)(0xE000 + r * 32 + k);
   }

   /**
    * Ряды кликабельной области окна: 0–5 — сундук, 6–8 — инвентарь игрока (ниже на 14 px: подпись «Инвентарь»),
    * 9 — хотбар (ещё на 4 px ниже). Сдвиг ряда r от равномерной сетки по 18 px.
    */
   public static final int LENS_ROWS = 10;

   static int rowOffset(int r) {
      return r < 6 ? 0 : (r < 9 ? 14 : 18);
   }

   /** Верх ячейки ряда r (предмет) от центра экрана. */
   static int rowY(int r) {
      return LENS_Y + G * r + rowOffset(r);
   }

   /** Полосы поля высотой в ячейку: картинка поля сдвинута на FIELD_PAD вниз, чтобы границы полос совпали с рядами. */
   static final int FIELD_PAD = 10;

   static int strips(Layout l) {
      return (FIELD_PAD + l.tilesY() * FT + G - 1) / G;
   }

   static char stripChar(int j, int k) {
      return (char)(0xF400 + j * 16 + k);
   }

   /** Заполнение зазоров между рядами окна (14 px под сундуком, 4 px над хотбаром): нижняя строка полосы j, растянутая вниз. */
   static final int GAP_INV = 14;
   static final int GAP_HOTBAR = 4;

   static char gapChar(int h, int j, int k) {
      return (char)((h == GAP_INV ? 0xE500 : 0xE900) + j * 16 + k);
   }

   /** Глиф узла: индекс технологии × 4 + статус (0 изучено, 1 идёт, 2 доступно, 3 закрыто). */
   static char nodeChar(int techIndex, int status) {
      return (char)(0xF100 + techIndex * 4 + status);
   }

   public static synchronized Layout layout(TechTree tr) {
      if (cached != null && cachedFor == tr) {
         return cached;
      }

      Map<String, Integer> depth = new HashMap<>();
      Map<String, Cat> cat = new HashMap<>();
      for (TechTree.Tech t : tr.all()) {
         depth(tr, t, depth);
         cat(tr, t, cat);
      }

      int cols = depth.values().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
      // высота полосы направления = максимум технологий этого направления на одной глубине
      Map<Cat, Integer> height = new LinkedHashMap<>();
      for (Cat c : Cat.values()) {
         int h = 0;
         for (int d = 0; d < cols; d++) {
            int dd = d;
            h = Math.max(h, (int)tr.all().stream().filter(t -> cat.get(t.id()) == c && depth.get(t.id()) == dd).count());
         }

         height.put(c, h);
      }

      Map<Cat, int[]> lanes = new EnumMap<>(Cat.class);
      int row = 0;
      for (Map.Entry<Cat, Integer> e : height.entrySet()) {
         if (e.getValue() > 0) {
            lanes.put(e.getKey(), new int[]{row, row + e.getValue() - 1});
         }

         row += e.getValue();
      }

      Map<String, int[]> pos = new LinkedHashMap<>();
      for (int d = 0; d < cols; d++) {
         for (Cat c : Cat.values()) {
            int dd = d;
            List<TechTree.Tech> here = new ArrayList<>(tr.all().stream().filter(t -> cat.get(t.id()) == c && depth.get(t.id()) == dd).toList());
            // меньше пересечений: по среднему ряду требований, потом по имени
            here.sort(Comparator.<TechTree.Tech>comparingDouble(t -> avgRow(t, pos)).thenComparing(TechTree.Tech::name));
            for (int i = 0; i < here.size(); i++) {
               pos.put(here.get(i).id(), new int[]{d, lanes.get(c)[0] + i});
            }
         }
      }

      List<String> ids = new ArrayList<>(pos.keySet());
      Map<String, Integer> index = new HashMap<>();
      for (int i = 0; i < ids.size(); i++) {
         index.put(ids.get(i), i);
      }

      cached = new Layout(ids, index, pos, cat, lanes, cols, row);
      cachedFor = tr;
      return cached;
   }

   private static double avgRow(TechTree.Tech t, Map<String, int[]> pos) {
      double s = 0.0;
      int n = 0;
      for (String r : t.requires()) {
         int[] p = pos.get(r);
         if (p != null) {
            s += p[1];
            n++;
         }
      }

      return n == 0 ? 1.0E9 : s / n;
   }

   private static int depth(TechTree tr, TechTree.Tech t, Map<String, Integer> memo) {
      Integer m = memo.get(t.id());
      if (m != null) {
         return m;
      }

      memo.put(t.id(), 0);
      int d = 0;
      for (String r : t.requires()) {
         TechTree.Tech rt = tr.get(r);
         if (rt != null) {
            d = Math.max(d, depth(tr, rt, memo) + 1);
         }
      }

      memo.put(t.id(), d);
      return d;
   }

   private static Cat cat(TechTree tr, TechTree.Tech t, Map<String, Cat> memo) {
      Cat m = memo.get(t.id());
      if (m != null) {
         return m;
      }

      Cat c;
      if (t.wonder()) {
         c = Cat.WONDER;
      } else if (t.requires().isEmpty()) {
         c = switch (t.id()) {
            case "tech_armory" -> Cat.MIL;
            case "tech_mining" -> Cat.PROD;
            case "tech_religion" -> Cat.CULT;
            default -> Cat.ECON;
         };
      } else {
         memo.put(t.id(), Cat.ECON);
         TechTree.Tech first = tr.get(t.requires().get(0));
         c = first == null ? Cat.ECON : cat(tr, first, memo);
         if (c == Cat.WONDER) {
            c = Cat.ECON;
         }
      }

      memo.put(t.id(), c);
      return c;
   }

   // ------------------------------------------------------------------ иконки

   /** Предмет Minecraft на плитке технологии (текстура item/… или block/…); нет в таблице — значок направления. */
   static final Map<String, String> ICONS = Map.ofEntries(
      Map.entry("tech_armory", "iron_chestplate"), Map.entry("tech_archery", "bow"), Map.entry("tech_blacksmithing", "anvil"),
      Map.entry("tech_metal_casting", "iron_ingot"), Map.entry("tech_fletching", "arrow"), Map.entry("tech_leather_refinement", "leather"),
      Map.entry("tech_alloys", "gold_ingot"), Map.entry("tech_sword_smithing", "iron_sword"), Map.entry("tech_tillering", "crossbow_standby"),
      Map.entry("tech_tanning", "leather_chestplate"), Map.entry("tech_chemical_bonding", "brewing_stand"), Map.entry("tech_folded_steel", "diamond_sword"),
      Map.entry("tech_laminates", "turtle_helmet"), Map.entry("tech_composites", "netherite_scrap"), Map.entry("tech_forging", "netherite_ingot"),
      Map.entry("tech_tempering", "netherite_sword"), Map.entry("tech_military_science", "tnt_side"), Map.entry("tech_mining", "iron_pickaxe"),
      Map.entry("tech_productivity", "furnace_front"), Map.entry("tech_masonry", "bricks"), Map.entry("tech_sailing", "oak_boat"),
      Map.entry("tech_advanced_masonry", "stone_bricks"), Map.entry("tech_taxation", "gold_nugget"), Map.entry("tech_artillery", "dispenser_front"),
      Map.entry("tech_exploration", "compass_00"), Map.entry("tech_efficiency", "clock_00"), Map.entry("tech_advanced_artillery", "fire_charge"),
      Map.entry("tech_engineering", "piston_top"), Map.entry("tech_alchemy", "potion"), Map.entry("tech_assembly_line", "hopper"),
      Map.entry("tech_scientific_method", "spyglass"), Map.entry("tech_electricity", "redstone"), Map.entry("tech_innovation", "comparator"),
      Map.entry("tech_fertilizer", "bone_meal"), Map.entry("tech_radio", "note_block"), Map.entry("tech_electrodynamics", "lightning_rod"),
      Map.entry("tech_biology", "spider_eye"), Map.entry("tech_plastics", "slime_ball"), Map.entry("tech_refrigeration", "blue_ice"),
      Map.entry("tech_future", "nether_star"), Map.entry("tech_agriculture", "wheat"), Map.entry("tech_pottery", "flower_pot"),
      Map.entry("tech_hunting", "rabbit_hide"), Map.entry("tech_beekeeping", "honeycomb"), Map.entry("tech_automation", "repeater"),
      Map.entry("tech_trade", "emerald"), Map.entry("tech_advanced_hunting", "lead"), Map.entry("tech_commerce", "bundle"),
      Map.entry("tech_education", "book"), Map.entry("tech_global_trade", "map"), Map.entry("tech_monopoly", "gold_block"),
      Map.entry("tech_economics", "emerald_block"), Map.entry("tech_machinery", "dropper_front"), Map.entry("tech_republic", "white_banner"),
      Map.entry("tech_archaeology", "brush"), Map.entry("tech_art", "painting"), Map.entry("tech_religion", "candle"),
      Map.entry("tech_monarchy", "golden_helmet"), Map.entry("tech_brewing", "sweet_berries"), Map.entry("tech_code_of_laws", "writable_book"),
      Map.entry("tech_priesthood", "bell"), Map.entry("tech_writing", "feather"), Map.entry("tech_fermentation", "fermented_spider_eye"),
      Map.entry("tech_currency", "raw_gold"), Map.entry("tech_malting", "wheat_seeds"), Map.entry("tech_nationalism", "red_banner"),
      Map.entry("tech_parthenon", "quartz_pillar"), Map.entry("tech_great_pyramid", "sandstone"), Map.entry("tech_hanging_gardens", "azalea_leaves"),
      Map.entry("tech_chichen_itza", "chiseled_sandstone"), Map.entry("tech_globe_theatre", "jukebox_side"), Map.entry("tech_eiffel_tower", "iron_bars"),
      Map.entry("tech_burj_al_arab", "glass"), Map.entry("tech_statue_of_liberty", "oxidized_copper"), Map.entry("tech_statue_of_zeus", "trident"),
      Map.entry("tech_colossus", "copper_ingot"), Map.entry("tech_notre_dame", "purple_stained_glass"), Map.entry("tech_space_shuttle", "firework_rocket"),
      Map.entry("tech_world_university", "enchanted_book"), Map.entry("tech_council_of_eight", "lectern_front"), Map.entry("tech_mother_tree", "oak_sapling"),
      Map.entry("tech_angkor_wat", "mossy_stone_bricks"), Map.entry("tech_great_lighthouse", "sea_lantern"), Map.entry("tech_great_library", "bookshelf"),
      Map.entry("tech_himeji", "cherry_sapling"), Map.entry("tech_grand_ship_ingermanland", "oak_chest_boat"), Map.entry("tech_world_bank", "diamond"),
      Map.entry("tech_neuschwanstein", "calcite")
   );

   private static int[] icon(ZipFile z, String name) {
      if (z == null || name == null) {
         return null;
      }

      for (String p : List.of("item/" + name, "block/" + name)) {
         ZipEntry e = z.getEntry("assets/minecraft/textures/" + p + ".png");
         if (e != null) {
            try {
               BufferedImage img = ImageIO.read(new ByteArrayInputStream(z.getInputStream(e).readAllBytes()));
               int w = img.getWidth();
               int[] px = new int[256];
               for (int y = 0; y < 16; y++) {
                  for (int x = 0; x < 16; x++) {
                     px[y * 16 + x] = img.getRGB(x * w / 16, y * w / 16);
                  }
               }

               return px;
            } catch (IOException ignored) {
            }
         }
      }

      return null;
   }

   /** Скруглённый квадрат: true, если пиксель внутри (радиус r). */
   private static boolean inside(int x, int y, int n, double r) {
      double cx = x + 0.5 < r ? r : (x + 0.5 > n - r ? n - r : x + 0.5);
      double cy = y + 0.5 < r ? r : (y + 0.5 > n - r ? n - r : y + 0.5);
      return Math.hypot(x + 0.5 - cx, y + 0.5 - cy) <= r;
   }

   /** Плитка 48×48: скруглённая подложка цвета направления (по статусу), рамка, иконка 32×32, у изученной — галочка. */
   static int[] tile(Cat c, int status, int[] icon) {
      int n = TPX;
      int[] px = new int[n * n];
      int base = c.rgb;
      int fill;
      int border;
      int bw;
      switch (status) {
         case 0 -> { fill = mix(base, 0x000000, 0.12); border = mix(base, 0xFFFFFF, 0.45); bw = 2; }
         case 1 -> { fill = mix(base, 0x000000, 0.12); border = 0xFFD54A; bw = 3; }
         case 2 -> { fill = mix(base, 0x000000, 0.58); border = base; bw = 2; }
         default -> { fill = 0x23272D; border = 0x3A3F48; bw = 2; }
      }

      double r = 9.0;
      for (int y = 0; y < n; y++) {
         for (int x = 0; x < n; x++) {
            if (!inside(x, y, n, r)) {
               continue;
            }

            boolean core = x >= bw && y >= bw && x < n - bw && y < n - bw && insideShrunk(x, y, n, r, bw);
            int col = core ? fill : border;
            // лёгкий блик сверху у цветных плиток
            if (core && status < 3 && y < n / 2) {
               col = mix(col, 0xFFFFFF, 0.06);
            }

            px[y * n + x] = 0xFF000000 | col;
         }
      }

      if (icon != null) {
         for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
               int a = icon[(y / 2) * 16 + x / 2];
               if ((a >>> 24) < 40) {
                  continue;
               }

               int rgb = a & 0xFFFFFF;
               if (status == 3) {
                  int g = ((rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255)) / 3 * 2 / 5 + 20;
                  rgb = g << 16 | g << 8 | g;
               }

               px[(y + 8) * n + x + 8] = 0xFF000000 | rgb;
            }
         }
      } else {
         for (int y = 18; y < 30; y++) {
            for (int x = 18; x < 30; x++) {
               px[y * n + x] = 0xFF000000 | (status == 3 ? 0x6B717A : 0xFFFFFF);
            }
         }
      }

      if (status == 0) {
         // галочка в кружке, правый нижний угол
         int cx = n - 10;
         int cy = n - 10;
         for (int y = cy - 7; y <= cy + 7; y++) {
            for (int x = cx - 7; x <= cx + 7; x++) {
               double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
               if (d <= 7.0 && x < n && y < n) {
                  px[y * n + x] = 0xFF000000 | (d > 5.8 ? 0x1B4D27 : 0x3DBE5A);
               }
            }
         }

         int[][] check = {{-4, 0}, {-3, 1}, {-2, 2}, {-1, 3}, {0, 2}, {1, 1}, {2, 0}, {3, -1}, {4, -2}};
         for (int[] k : check) {
            for (int t = 0; t < 2; t++) {
               int x = cx + k[0];
               int y = cy + k[1] + t - 1;
               px[y * n + x] = 0xFFFFFFFF;
            }
         }
      }

      return px;
   }

   private static boolean insideShrunk(int x, int y, int n, double r, int bw) {
      return inside(x - bw, y - bw, n - 2 * bw, Math.max(1.0, r - bw));
   }

   /** Кольцо выбора: золотая скруглённая рамка поверх плитки. */
   static int[] ring() {
      int n = TPX;
      int[] px = new int[n * n];
      for (int y = 0; y < n; y++) {
         for (int x = 0; x < n; x++) {
            if (inside(x, y, n, 9.0) && !insideShrunk(x, y, n, 9.0, 3)) {
               px[y * n + x] = 0xFFFFE08A;
            }
         }
      }

      return px;
   }

   static int mix(int a, int b, double t) {
      int r = (int)((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
      int g = (int)((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
      int bl = (int)((a & 255) * (1 - t) + (b & 255) * t);
      return r << 16 | g << 8 | bl;
   }


   // ------------------------------------------------------------------ поле

   /** Левый верхний угол предмета ячейки (gx, row) сетки в картинке поля. */
   static int cellX(int gx) {
      return GM + G * gx;
   }

   static int cellY(int row) {
      return GM + G * row;
   }

   /** Картинка поля: фон в точку, полосы направлений, пунктир связей по промежуткам между рядами и столбцами. */
   static int[] field(TechTree tr, Layout l) {
      int w = l.tilesX() * FT;
      int h = l.tilesY() * FT;
      int[] px = new int[w * h];
      int[] band = new int[h];
      java.util.Arrays.fill(band, BG);
      Set<Integer> lines = new HashSet<>();
      for (Map.Entry<Cat, int[]> e : l.lanes().entrySet()) {
         int y0 = cellY(e.getValue()[0]) - 1;
         int y1 = cellY(e.getValue()[1] + 1) - 1;
         for (int y = Math.max(0, y0); y < Math.min(h, y1); y++) {
            band[y] = TechArt.mix(BG, e.getKey().rgb, 0.06);
         }

         lines.add(y0);
      }

      int fw = l.fieldW();
      int fh = l.fieldH();
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            int c = band[y];
            if (lines.contains(y)) {
               c = TechArt.mix(BG, 0x6A7484, 0.25);
            }

            if (Math.floorMod(x - GM + 1, G) == 0 && Math.floorMod(y - GM + 1, G) == 0) {
               c = TechArt.mix(c, 0xFFFFFF, 0.14);
            }

            if (x >= fw || y >= fh) {
               c = BG;
            }

            px[y * w + x] = 0xFF000000 | c;
         }
      }

      Set<Long> occupied = new HashSet<>();
      for (int[] p : l.pos().values()) {
         occupied.add((long)p[0] << 32 | p[1]);
      }

      for (TechTree.Tech t : tr.all()) {
         int[] b = l.pos().get(t.id());
         if (b == null) {
            continue;
         }

         int rgb = TechArt.mix(l.cat().get(t.id()).rgb, BG, 0.1);
         for (String r : t.requires()) {
            int[] a = l.pos().get(r);
            if (a != null) {
               dotted(px, w, h, route(a, b, occupied), rgb);
            }
         }
      }

      return px;
   }

   /**
    * Путь связи от правого края плитки a к левому краю плитки b, px поля: по своему ряду до промежутка за столбцом a,
    * по нему до границы рядов у b, по ней до промежутка перед столбцом b, в ряд b.
    */
   static List<int[]> route(int[] a, int[] b, Set<Long> occupied) {
      int ax = cellX(2 * a[0]) + 16;
      int ay = cellY(a[1]) + 8;
      int bx = cellX(2 * b[0]) - 1;
      int by = cellY(b[1]) + 8;
      List<int[]> p = new ArrayList<>();
      p.add(new int[]{ax, ay});
      boolean clear = a[1] == b[1];
      for (int c = a[0] + 1; clear && c < b[0]; c++) {
         clear = !occupied.contains((long)c << 32 | a[1]);
      }

      if (clear) {
         p.add(new int[]{bx, by});
         return p;
      }

      int g1 = cellX(2 * a[0] + 1) + 8;
      int g2 = cellX(2 * b[0] - 1) + 8;
      if (b[0] == a[0] + 1) {
         p.add(new int[]{g1, ay});
         p.add(new int[]{g1, by});
      } else {
         int ch = b[1] > a[1] ? cellY(b[1]) - 1 : cellY(b[1] + 1) - 1;
         p.add(new int[]{g1, ay});
         p.add(new int[]{g1, ch});
         p.add(new int[]{g2, ch});
         p.add(new int[]{g2, by});
      }

      p.add(new int[]{bx, by});
      return p;
   }

   private static void dotted(int[] px, int w, int h, List<int[]> path, int rgb) {
      int phase = 0;
      for (int i = 1; i < path.size(); i++) {
         int x0 = path.get(i - 1)[0];
         int y0 = path.get(i - 1)[1];
         int x1 = path.get(i)[0];
         int y1 = path.get(i)[1];
         int len = Math.abs(x1 - x0) + Math.abs(y1 - y0);
         int sx = Integer.signum(x1 - x0);
         int sy = Integer.signum(y1 - y0);
         for (int s = 0; s <= len; s++) {
            if ((phase + s) % 3 == 0) {
               int x = x0 + sx * s;
               int y = y0 + sy * s;
               if (x >= 0 && y >= 0 && x < w && y < h) {
                  px[y * w + x] = 0xFF000000 | rgb;
               }
            }
         }

         phase += len;
      }
   }

   // ------------------------------------------------------------------ окно: картинки

   private static int[] panel(int w, int h, int fill, int border) {
      int[] px = new int[w * h];
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            boolean corner = (x == 0 || x == w - 1) && (y == 0 || y == h - 1);
            if (corner) {
               continue;
            }

            boolean edge = x == 0 || y == 0 || x == w - 1 || y == h - 1;
            px[y * w + x] = edge ? border : fill;
         }
      }

      return px;
   }

   /** Высота рамки кликабельной области 9×10 (сундук + инвентарь + хотбар). */
   static final int LENS_H = 2 + G * 9 + 18 + 16 + 2;

   /** Рамка кликабельной области 9×10 (ячейки чуть светлее) — поверх поля, под предметами. */
   private static int[] lens() {
      int w = 164;
      int h = LENS_H;
      int[] px = new int[w * h];
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
               px[y * w + x] = 0x804A5262;
            }
         }
      }

      for (int r = 0; r < LENS_ROWS; r++) {
         for (int c = 0; c < 9; c++) {
            for (int y = 0; y < 16; y++) {
               for (int x = 0; x < 16; x++) {
                  px[(2 + 18 * r + rowOffset(r) + y) * w + 2 + 18 * c + x] = 0x12FFFFFF;
               }
            }
         }
      }

      return px;
   }

   /** Подложка инвентаря игрока (его предметы видны под окном). */
   private static int[] inventory() {
      int w = 164;
      int h = 80;
      int[] px = panel(w, h, 0xF0141820, 0xFF2C3139);
      for (int r = 0; r < 4; r++) {
         int y0 = r < 3 ? 1 + 18 * r : 59;
         for (int c = 0; c < 9; c++) {
            int x0 = 1 + 18 * c;
            for (int y = 0; y < 18; y++) {
               for (int x = 0; x < 18; x++) {
                  boolean e = x == 0 || y == 0 || x == 17 || y == 17;
                  px[(y0 + y) * w + x0 + x] = e ? 0xFF2C3139 : 0xFF1C2026;
               }
            }
         }
      }

      return px;
   }

   // ------------------------------------------------------------------ ресурспак

   static void addTo(ZipOutputStream z, HudGlyphs.Assets a) throws IOException {
      HudGlyphs.put(z, "assets/civnext/font/tg_sp.json", TitleCanvas.spaceFontJson().getBytes(StandardCharsets.UTF_8));
      int[] probe = new int[232];
      java.util.Arrays.fill(probe, 0x01000000);
      HudGlyphs.put(z, "assets/civnext/textures/font/tg_probe.png", Png.encode(probe, 1, 232));
      Supplier<TechTree> sup = TREE;
      TechTree tr = sup == null ? null : sup.get();
      Layout l = tr == null ? null : layout(tr);
      ZipFile client = null;
      try {
         if (CLIENT_JAR != null) {
            client = new ZipFile(CLIENT_JAR);
         }
      } catch (IOException ignored) {
      }

      try {
         // картинки
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_lens.png", Png.encode(lens(), 164, LENS_H));
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_inv.png", Png.encode(inventory(), 164, 80));
         int[] pn = panel(PANEL_W, 2 * P_CAP + 10, 0xFF12151B, 0xFF2E3440);
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_ptop.png", Png.encode(java.util.Arrays.copyOfRange(pn, 0, PANEL_W * P_CAP), PANEL_W, P_CAP));
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_prow.png", Png.encode(java.util.Arrays.copyOfRange(pn, PANEL_W * P_CAP, PANEL_W * (P_CAP + 10)), PANEL_W, 10));
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_pbot.png",
            Png.encode(java.util.Arrays.copyOfRange(pn, PANEL_W * (P_CAP + 10), PANEL_W * (2 * P_CAP + 10)), PANEL_W, P_CAP));
         int[] solid = new int[4];
         java.util.Arrays.fill(solid, 0xF40A0C10);
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_solid.png", Png.encode(solid, 2, 2));
         HudGlyphs.put(z, "assets/civnext/textures/font/tg_ring.png", Png.encode(ring(), TPX, TPX));
         StringBuilder center = new StringBuilder();
         if (l != null) {
            // поле — полосами высотой в ячейку: окно раздвигает ряды (подпись «Инвентарь», хотбар), полосы раздвигаются так же
            int[] field = field(tr, l);
            int fwPx = l.tilesX() * FT;
            int ns = strips(l);
            int[] ext = new int[fwPx * ns * G];
            java.util.Arrays.fill(ext, 0xFF000000 | BG);
            for (int y = 0; y < l.tilesY() * FT && y + FIELD_PAD < ns * G; y++) {
               System.arraycopy(field, y * fwPx, ext, (y + FIELD_PAD) * fwPx, fwPx);
            }

            HudGlyphs.put(z, "assets/civnext/textures/font/tg_field.png", Png.encode(ext, fwPx, ns * G));
            StringBuilder chars = new StringBuilder();
            for (int j = 0; j < ns; j++) {
               chars.append(j > 0 ? "," : "").append('"');
               for (int k = 0; k < l.tilesX(); k++) {
                  chars.append(HudGlyphs.esc(stripChar(j, k)));
               }

               chars.append('"');
            }

            center.append(bitmap("tg_field", G, G, chars.toString(), TitleCanvas.Anchor.CENTER));
            for (int gh : new int[]{GAP_INV, GAP_HOTBAR}) {
               int[] gap = new int[fwPx * ns * gh];
               StringBuilder gc = new StringBuilder();
               for (int j = 0; j < ns; j++) {
                  for (int y = 0; y < gh; y++) {
                     System.arraycopy(ext, (j * G + G - 1) * fwPx, gap, (j * gh + y) * fwPx, fwPx);
                  }

                  gc.append(j > 0 ? "," : "").append('"');
                  for (int k = 0; k < l.tilesX(); k++) {
                     gc.append(HudGlyphs.esc(gapChar(gh, j, k)));
                  }

                  gc.append('"');
               }

               HudGlyphs.put(z, "assets/civnext/textures/font/tg_gap" + gh + ".png", Png.encode(gap, fwPx, ns * gh));
               center.append(bitmap("tg_gap" + gh, gh, gh, gc.toString(), TitleCanvas.Anchor.CENTER));
            }
            // узлы: лист плиток по 16 в ряд, на экране 16 px; и предметы для линзы
            int n = l.ids().size();
            int perRow = 16;
            int sheetRows = (n * 4 + perRow - 1) / perRow;
            int sw = perRow * TPX;
            int[] sheet = new int[sw * sheetRows * TPX];
            for (int i = 0; i < n; i++) {
               String id = l.ids().get(i);
               int[] ic = icon(client, ICONS.get(id));
               for (int s = 0; s < 4; s++) {
                  int[] t = tile(l.cat().get(id), s, ic);
                  int idx = i * 4 + s;
                  for (int y = 0; y < TPX; y++) {
                     System.arraycopy(t, y * TPX, sheet, (idx / perRow * TPX + y) * sw + idx % perRow * TPX, TPX);
                  }

                  String m = "tg_" + i + "_" + s;
                  HudGlyphs.put(z, "assets/civnext/textures/item/" + m + ".png", Png.encode(t, TPX, TPX));
                  HudGlyphs.put(z, "assets/civnext/items/" + m + ".json", ("{\"model\":{\"type\":\"minecraft:model\",\"model\":\"civnext:item/" + m + "\"}}").getBytes(StandardCharsets.UTF_8));
                  HudGlyphs.put(z, "assets/civnext/items/" + m + "_sel.json", ("{\"model\":{\"type\":\"minecraft:model\",\"model\":\"civnext:item/" + m + "_sel\"}}").getBytes(StandardCharsets.UTF_8));
                  HudGlyphs.put(z, "assets/civnext/models/item/" + m + ".json",
                     ("{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"civnext:item/" + m + "\"}}").getBytes(StandardCharsets.UTF_8));
                  HudGlyphs.put(z, "assets/civnext/models/item/" + m + "_sel.json",
                     ("{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"civnext:item/" + m + "\",\"layer1\":\"civnext:item/tg_ring\"}}").getBytes(StandardCharsets.UTF_8));
               }
            }

            HudGlyphs.put(z, "assets/civnext/textures/item/tg_ring.png", Png.encode(ring(), TPX, TPX));
         // пустая клетка линзы — невидимый мешок (TechChest.blank)
         HudGlyphs.put(z, "assets/civnext/items/tg_empty.json", "{\"model\":{\"type\":\"minecraft:empty\"}}".getBytes(StandardCharsets.UTF_8));
            HudGlyphs.put(z, "assets/civnext/textures/font/tg_nodes.png", Png.encode(sheet, sw, sheetRows * TPX));
            StringBuilder nc = new StringBuilder();
            for (int r = 0; r < sheetRows; r++) {
               nc.append(r > 0 ? "," : "").append('"');
               for (int c = 0; c < perRow; c++) {
                  int idx = r * perRow + c;
                  nc.append(idx < n * 4 ? HudGlyphs.esc((char)(0xF100 + idx)) : "\\u0000");
               }

               nc.append('"');
            }

            center.append(bitmap("tg_nodes", 16, 16, nc.toString(), TitleCanvas.Anchor.CENTER));
         }

         center.append(bitmap("tg_ring", 16, 16, "\"" + HudGlyphs.esc(RING) + "\"", TitleCanvas.Anchor.CENTER));
         center.append(bitmap("tg_lens", LENS_H, LENS_H, "\"" + HudGlyphs.esc(LENS) + "\"", TitleCanvas.Anchor.CENTER));
         center.append(bitmap("tg_inv", 80, 80, "\"" + HudGlyphs.esc(INV) + "\"", TitleCanvas.Anchor.CENTER));
         for (TitleCanvas.Anchor an : TitleCanvas.Anchor.values()) {
            String extra = switch (an) {
               case CENTER -> center.toString();
               case FULL -> bitmap("tg_solid", 2, 2, "\"" + HudGlyphs.esc(SOLID) + "\"", an);
               default -> bitmap("tg_ptop", P_CAP, P_CAP, "\"" + HudGlyphs.esc(P_TOP) + "\"", an)
                  + bitmap("tg_prow", 10, 10, "\"" + HudGlyphs.esc(P_ROW) + "\"", an)
                  + bitmap("tg_pbot", P_CAP, P_CAP, "\"" + HudGlyphs.esc(P_BOT) + "\"", an);
            };
            HudGlyphs.put(z, "assets/civnext/font/tg_" + an.ordinal() + ".json", a.fontJson(an.shift(), extra).getBytes(StandardCharsets.UTF_8));
         }
      } finally {
         if (client != null) {
            client.close();
         }
      }
   }

   /** Провайдер картинки шрифта привязки: верх глифа — в точке, высота на экране h. */
   private static String bitmap(String file, int h, int imgH, String chars, TitleCanvas.Anchor an) {
      return ",{\"type\":\"bitmap\",\"file\":\"civnext:font/" + file + ".png\",\"ascent\":" + (7 + an.shift()) + ",\"height\":" + h + ",\"chars\":[" + chars + "]}";
   }
}
