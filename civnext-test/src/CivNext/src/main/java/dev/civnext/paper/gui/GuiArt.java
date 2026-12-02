package dev.civnext.paper.gui;

import dev.civnext.paper.map.Png;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipOutputStream;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;

/**
 * Свои окна поверх инвентаря-сундука (приём ItemsAdder, без клиентских модов): заголовок окна рисует картинки шрифта
 * civnext:gui — фон окна 176×222 вместо ванильного сундука, боковые панели, отрезки линий между ячейками, — а текст
 * в любой строке пишется шрифтами civnext:gui_l&lt;k&gt; (ванильные глифы, сдвинутые по высоте). Кнопки и узлы — предметы
 * с моделями civnext:* (item_model), картинки 16×16 тоже генерируются здесь.
 *
 * <p>Координаты — от левого верхнего угла окна сундука: заголовок пишется с (8, 6), поэтому строка начинается сдвигом −8.
 * Верх глифа = 6 + 7 − ascent, отсюда ascent = 13 − y.
 */
public final class GuiArt {
   public static final Key FONT = Key.key("civnext", "gui");
   static final char BG_CHEST = '';
   static final char PANEL_SIDE = '';
   /** Горизонтальные отрезки: ряд r (0..4), ширина 2^b: HLINE + r*8 + b. */
   static final char HLINE = '';
   /** Вертикальные отрезки от ряда r1 до r2 (r1 &lt; r2 ≤ 4): VLINE + r1*5 + r2. */
   static final char VLINE = '';
   public static final int CHEST_W = 176;
   public static final int CHEST_H = 222;
   public static final int SIDE_W = 148;
   /** Строки текста: верх строки k — на y = 5 + 10k. */
   public static final int TEXT_LINES = 22;
   static final int PANEL = 0xF0121418;
   static final int BORDER = 0xFF3A3F47;
   static final int STRIP = 0xFF1B1F25;
   static final int ACCENT = 0xFFF2C14E;
   static final int CELL = 0xFF1E2228;
   static final int CELL_BORDER = 0xFF2C3139;
   static final int CTRL_CELL = 0xFF262B33;
   /** Модели предметов: узлы по статусам (+ _sel — выбранный), кнопки и пустышка. */
   public static final List<String> MODELS = List.of(
      "tech_learned", "tech_current", "tech_available", "tech_locked",
      "tech_learned_sel", "tech_current_sel", "tech_available_sel", "tech_locked_sel",
      "btn_prev", "btn_next", "btn_up", "btn_down", "btn_start", "btn_confirm", "btn_back", "blank"
   );

   private GuiArt() {
   }

   public static Key lineFont(int k) {
      return Key.key("civnext", "gui_l" + k);
   }

   public static int lineY(int k) {
      return 5 + 10 * k;
   }

   /** Верх горизонтальной линии ряда r (через центры ячеек). */
   static int rowLineY(int r) {
      return 25 + 18 * r;
   }

   static void addTo(ZipOutputStream z, HudGlyphs.Assets a) throws IOException {
      StringBuilder f = new StringBuilder("{\"providers\":[{\"type\":\"space\",\"advances\":{");
      for (int i = 0; i < 10; i++) {
         f.append(i > 0 ? "," : "").append('"').append(HudGlyphs.esc((char)(HudGlyphs.SP_POS + i))).append("\":").append(1 << i);
         f.append(",\"").append(HudGlyphs.esc((char)(HudGlyphs.SP_NEG + i))).append("\":").append(-(1 << i));
      }

      f.append("}}");
      image(z, f, "gui_bg_chest", chestBackground(), CHEST_W, CHEST_H, 13, BG_CHEST);
      image(z, f, "gui_bg_side", sidePanel(), SIDE_W, CHEST_H, 13, PANEL_SIDE);

      for (int r = 0; r < 5; r++) {
         for (int b = 0; b < 8; b++) {
            int w = 1 << b;
            int[] px = new int[w * 2];
            java.util.Arrays.fill(px, -1);
            image(z, f, "gui_h_" + r + "_" + b, px, w, 2, 13 - rowLineY(r), (char)(HLINE + r * 8 + b));
         }
      }

      for (int r1 = 0; r1 < 5; r1++) {
         for (int r2 = r1 + 1; r2 < 5; r2++) {
            int h = 18 * (r2 - r1) + 2;
            int[] px = new int[2 * h];
            java.util.Arrays.fill(px, -1);
            image(z, f, "gui_v_" + r1 + "_" + r2, px, 2, h, 13 - rowLineY(r1), (char)(VLINE + r1 * 5 + r2));
         }
      }

      // все картинки шрифта ≤ 256 px: клиент складывает глифы в листы 256×256 и иначе отбрасывает весь шрифт
      HudGlyphs.put(z, "assets/civnext/font/gui.json", f.append("]}").toString().getBytes(StandardCharsets.UTF_8));
      TechArt.addTo(z, a);

      for (int k = 0; k < TEXT_LINES; k++) {
         HudGlyphs.put(z, "assets/civnext/font/gui_l" + k + ".json", a.fontJson(-(lineY(k) - 6)).getBytes(StandardCharsets.UTF_8));
      }

      for (String m : MODELS) {
         HudGlyphs.put(z, "assets/civnext/items/" + m + ".json",
            ("{\"model\":{\"type\":\"minecraft:model\",\"model\":\"civnext:item/" + m + "\"}}").getBytes(StandardCharsets.UTF_8));
         HudGlyphs.put(z, "assets/civnext/models/item/" + m + ".json",
            ("{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"civnext:item/" + m + "\"}}").getBytes(StandardCharsets.UTF_8));
         HudGlyphs.put(z, "assets/civnext/textures/item/" + m + ".png", Png.encode(itemTexture(m), 16, 16));
      }
   }

   private static void image(ZipOutputStream z, StringBuilder f, String name, int[] px, int w, int h, int ascent, char c) throws IOException {
      HudGlyphs.put(z, "assets/civnext/textures/font/" + name + ".png", Png.encode(px, w, h));
      HudGlyphs.Assets.bitmap(f, "civnext:font/" + name + ".png", ascent, h, "\"" + HudGlyphs.esc(c) + "\"");
   }

   // ------------------------------------------------------------------ картинки

   private static int[] chestBackground() {
      int w = CHEST_W, h = CHEST_H;
      int[] px = new int[w * h];
      roundRect(px, w, 0, 0, w, h, 4, PANEL, BORDER);
      fill(px, w, 1, 1, w - 2, 15, STRIP);
      fill(px, w, 4, 16, w - 8, 1, 0xFF8A6A1E);
      for (int r = 0; r < 5; r++) {
         for (int c = 0; c < 9; c++) {
            cell(px, w, 7 + 18 * c, 17 + 18 * r, CELL);
         }
      }

      fill(px, w, 4, 125, w - 8, 1, 0xFF2C3139);
      for (int c = 0; c < 9; c++) {
         cell(px, w, 7 + 18 * c, 107, CTRL_CELL);
      }

      for (int r = 0; r < 3; r++) {
         for (int c = 0; c < 9; c++) {
            cell(px, w, 7 + 18 * c, 138 + 18 * r, CELL);
         }
      }

      for (int c = 0; c < 9; c++) {
         cell(px, w, 7 + 18 * c, 196, CELL);
      }

      return px;
   }

   private static int[] sidePanel() {
      int w = SIDE_W, h = CHEST_H;
      int[] px = new int[w * h];
      roundRect(px, w, 0, 0, w, h, 4, PANEL, BORDER);
      fill(px, w, 1, 1, w - 2, 15, STRIP);
      fill(px, w, 4, 16, w - 8, 1, 0xFF8A6A1E);
      return px;
   }

   private static void cell(int[] px, int w, int x, int y, int fill) {
      fill(px, w, x, y, 18, 18, CELL_BORDER);
      fill(px, w, x + 1, y + 1, 16, 16, fill);
   }

   static void fill(int[] px, int w, int x, int y, int fw, int fh, int argb) {
      for (int yy = y; yy < y + fh; yy++) {
         for (int xx = x; xx < x + fw; xx++) {
            if (xx >= 0 && yy >= 0 && xx < w && yy * w + xx < px.length) {
               px[yy * w + xx] = argb;
            }
         }
      }
   }

   private static void roundRect(int[] px, int w, int x, int y, int rw, int rh, int r, int fill, int border) {
      for (int yy = 0; yy < rh; yy++) {
         for (int xx = 0; xx < rw; xx++) {
            int dx = xx < r ? r - xx : (xx >= rw - r ? xx - (rw - r - 1) : 0);
            int dy = yy < r ? r - yy : (yy >= rh - r ? yy - (rh - r - 1) : 0);
            double d = Math.sqrt(dx * dx + dy * dy);
            if (d > r + 0.5) {
               continue;
            }

            boolean edge = xx == 0 || yy == 0 || xx == rw - 1 || yy == rh - 1 || d > r - 0.5;
            px[(y + yy) * w + x + xx] = edge ? border : fill;
         }
      }
   }

   // ------------------------------------------------------------------ значки 16×16

   private static final String[] CHECK = {"........", ".......#", "......##", "#....##.", "##..##..", ".####...", "..##....", "........"};
   private static final String[] STAR = {"...##...", "...##...", "########", ".######.", "..####..", ".##..##.", "##....##", "........"};
   private static final String[] HOURGLASS = {"########", ".#....#.", "..#..#..", "...##...", "...##...", "..#..#..", ".#.##.#.", "########"};
   private static final String[] LOCK = {"..####..", ".#....#.", ".#....#.", "########", "###..###", "###..###", "########", "########"};
   private static final String[] LEFT = {"...#....", "..##....", ".#######", "########", ".#######", "..##....", "...#....", "........"};
   private static final String[] RIGHT = {"....#...", "....##..", "#######.", "########", "#######.", "....##..", "....#...", "........"};
   private static final String[] UP = {"...##...", "..####..", ".######.", "########", "...##...", "...##...", "...##...", "........"};
   private static final String[] DOWN = {"...##...", "...##...", "...##...", "########", ".######.", "..####..", "...##...", "........"};
   private static final String[] PLAY ={".#......", ".###....", ".#####..", ".#######", ".#####..", ".###....", ".#......", "........"};
   private static final String[] HOME = {"...##...", "..####..", ".######.", "########", ".##..##.", ".##..##.", ".##..##.", "........"};

   static int[] itemTexture(String m) {
      int[] px = new int[256];
      if (m.equals("blank")) {
         return px;
      }

      boolean sel = m.endsWith("_sel");
      String base = sel ? m.substring(0, m.length() - 4) : m;
      int border;
      int bg;
      int fg;
      String[] sym;
      switch (base) {
         case "tech_learned" -> { border = 0xFF5BC27A; bg = 0xFF1E3A27; fg = 0xFFB9F5C8; sym = CHECK; }
         case "tech_current" -> { border = 0xFF4FA8E8; bg = 0xFF16304A; fg = 0xFFBFE4FF; sym = HOURGLASS; }
         case "tech_available" -> { border = 0xFFF2C14E; bg = 0xFF3A2E12; fg = 0xFFFFE08A; sym = STAR; }
         case "tech_locked" -> { border = 0xFF4A4F57; bg = 0xFF1A1C20; fg = 0xFF6B717A; sym = LOCK; }
         case "btn_prev" -> { border = 0xFF59606B; bg = 0xFF262B33; fg = 0xFFE8EAED; sym = LEFT; }
         case "btn_next" -> { border = 0xFF59606B; bg = 0xFF262B33; fg = 0xFFE8EAED; sym = RIGHT; }
         case "btn_up" -> { border = 0xFF59606B; bg = 0xFF262B33; fg = 0xFFE8EAED; sym = UP; }
         case "btn_down" -> { border = 0xFF59606B; bg = 0xFF262B33; fg = 0xFFE8EAED; sym = DOWN; }
         case "btn_start" -> { border = 0xFF5BC27A; bg = 0xFF2C6B3E; fg = 0xFFFFFFFF; sym = PLAY; }
         case "btn_confirm" -> { border = 0xFFF2C14E; bg = 0xFF6B5216; fg = 0xFFFFFFFF; sym = CHECK; }
         default -> { border = 0xFF59606B; bg = 0xFF262B33; fg = 0xFFE8EAED; sym = HOME; }
      }

      // скруглённая плашка 16×16: углы прозрачные, рамка 1 px (у выбранного — белая 2 px)
      for (int y = 0; y < 16; y++) {
         for (int x = 0; x < 16; x++) {
            boolean corner = (x == 0 || x == 15) && (y == 0 || y == 15);
            if (corner) {
               continue;
            }

            boolean edge = x == 0 || y == 0 || x == 15 || y == 15;
            boolean edge2 = x <= 1 || y <= 1 || x >= 14 || y >= 14;
            px[y * 16 + x] = sel ? (edge2 ? 0xFFFFFFFF : bg) : (edge ? border : bg);
         }
      }

      for (int y = 0; y < 8; y++) {
         for (int x = 0; x < 8; x++) {
            if (sym[y].charAt(x) == '#') {
               px[(y + 4) * 16 + x + 4] = fg;
            }
         }
      }

      return px;
   }

   // ------------------------------------------------------------------ заголовок-холст

   /** Заголовок окна как холст: картинки, линии и текст в координатах окна сундука (x от левого края, строки текста k). */
   public static final class Canvas {
      private final List<Component> parts = new ArrayList<>();
      private final StringBuilder cur = new StringBuilder();
      private Key font;
      private int color = -1;
      int x = 8;

      private void use(Key f, int rgb) {
         if (!f.equals(this.font) || rgb != this.color) {
            this.flush();
            this.font = f;
            this.color = rgb;
         }
      }

      private void flush() {
         if (this.cur.length() > 0) {
            this.parts.add(Component.text(this.cur.toString(), Style.style().font(this.font).color(TextColor.color(this.color)).shadowColor(ShadowColor.none()).build()));
            this.cur.setLength(0);
         }
      }

      public Canvas to(int target) {
         int n = target - this.x;
         if (n == 0) {
            return this;
         }

         this.use(FONT, 0xFFFFFF);
         int m = Math.abs(n);
         char base = n > 0 ? HudGlyphs.SP_POS : HudGlyphs.SP_NEG;
         for (int k = 0; k < m >> 9; k++) {
            this.cur.append((char)(base + 9));
         }

         for (int i = 8; i >= 0; i--) {
            if ((m & 1 << i) != 0) {
               this.cur.append((char)(base + i));
            }
         }

         this.x = target;
         return this;
      }

      private void glyph(Key f, char c, int advance, int rgb) {
         this.use(f, rgb);
         this.cur.append(c);
         this.x += advance;
      }

      public Canvas background() {
         this.to(0);
         this.glyph(FONT, BG_CHEST, CHEST_W + 1, 0xFFFFFF);
         return this;
      }

      /** Произвольный глиф шрифта ресурспака с левым краем в x (advance — ширина картинки + 1). */
      public Canvas put(Key font, char c, int advance, int x) {
         this.to(x);
         this.glyph(font, c, advance, 0xFFFFFF);
         return this;
      }

      /** Боковая панель с левым краем в x (−SIDE_W−4 — слева от окна, CHEST_W+4 — справа). */
      public Canvas side(int x) {
         this.to(x);
         this.glyph(FONT, PANEL_SIDE, SIDE_W + 1, 0xFFFFFF);
         return this;
      }

      /** Горизонтальная линия по ряду r от x0 до x1. */
      public Canvas hline(int r, int x0, int x1, int rgb) {
         this.to(Math.min(x0, x1));
         int left = Math.abs(x1 - x0);
         for (int b = 7; b >= 0 && left > 0; b--) {
            while (left >= 1 << b) {
               this.glyph(FONT, (char)(HLINE + r * 8 + b), (1 << b) + 1, rgb);
               this.to(this.x - 1);
               left -= 1 << b;
            }
         }

         return this;
      }

      /** Вертикальная линия в x между рядами r1 и r2. */
      public Canvas vline(int x, int r1, int r2, int rgb) {
         if (r1 == r2) {
            return this;
         }

         this.to(x);
         this.glyph(FONT, (char)(VLINE + Math.min(r1, r2) * 5 + Math.max(r1, r2)), 3, rgb);
         return this;
      }

      /** Текст (§-цвета) в строке k с x; возвращает ширину. */
      public int text(int k, int x, String legacy) {
         this.to(x);
         int w0 = this.x;
         for (DialogKit.Run r : DialogKit.parse(legacy, DialogKit.TEXT)) {
            for (char c : r.text().toCharArray()) {
               // проверено на клиенте 26.2: в заголовке окна жирный не шире обычного — без +1
               int cw = DialogKit.width(c, false);
               this.glyph(lineFont(k), c, cw, r.rgb());
            }
         }

         return this.x - w0;
      }

      /** Значок HUD (civnext:icons-набор) в строке k. */
      public Canvas icon(int k, int x, String key) {
         HudGlyphs.Assets.Icon ic = HudGlyphs.assets().icons.get(key);
         if (ic != null) {
            this.to(x);
            this.glyph(lineFont(k), (char)(HudGlyphs.ICON + ic.index()), ic.advance(), 0xFFFFFF);
         }

         return this;
      }

      /** Полоса прогресса в строке k (глифы полос HUD). */
      public Canvas bar(int k, int x, int w, double f, int rgb) {
         this.to(x);
         int left = w;
         for (int i = HudGlyphs.SEG_BITS - 1; i >= 0 && left > 0; i--) {
            while (left >= 1 << i) {
               this.glyph(lineFont(k), (char)(HudGlyphs.TRACK + i), (1 << i) + 1, 0xFFFFFF);
               this.to(this.x - 1);
               left -= 1 << i;
            }
         }

         this.to(x);
         int fill = (int)Math.round(Math.max(0.0, Math.min(1.0, f)) * w);
         left = fill;
         for (int i = HudGlyphs.SEG_BITS - 1; i >= 0 && left > 0; i--) {
            while (left >= 1 << i) {
               this.glyph(lineFont(k), (char)(HudGlyphs.FILL + i), (1 << i) + 1, rgb);
               this.to(this.x - 1);
               left -= 1 << i;
            }
         }

         this.to(x + w);
         return this;
      }

      public Component build() {
         this.flush();
         return Component.empty().children(this.parts);
      }
   }

   /** Перенос §-строки по словам в строки шириной max. */
   public static List<String> wrap(String legacy, int max) {
      List<String> out = new ArrayList<>();
      for (List<DialogKit.Run> line : DialogKit.wrap(DialogKit.parse(legacy, DialogKit.TEXT), max, max)) {
         StringBuilder sb = new StringBuilder();
         for (DialogKit.Run r : line) {
            sb.append("§x");
            for (char c : String.format("%06x", r.rgb()).toCharArray()) {
               sb.append('§').append(c);
            }

            if (r.bold()) {
               sb.append("§l");
            }

            sb.append(r.text());
         }

         out.add(sb.toString());
      }

      return out;
   }
}
