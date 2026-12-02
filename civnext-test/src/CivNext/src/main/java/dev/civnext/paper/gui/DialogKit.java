package dev.civnext.paper.gui;

import dev.civnext.paper.map.Png;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipOutputStream;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Окна (диалоги Paper) в стиле плашек HUD города и цивилизации: заголовок — плашка со значком, текст — тёмные полупрозрачные
 * панели со скруглёнными углами, строки со значками. Всё рисуется глифами шрифта civnext:panel из ресурспака CivNext
 * (без ресурспака окна остаются обычными — см. PackHud.hasPack).
 *
 * <p>Панель — многострочный текст одинаковой ширины: каждая строка сначала рисует полосу фона на всю ширину, возвращается
 * отрицательным пробелом и пишет содержимое, а в конце доходит ровно до правого края. Поэтому центрированный виджет текста
 * выравнивает все строки по левому краю панели. Строка шрифта — 9 px, полоса фона перекрывает её целиком.
 */
public final class DialogKit {
   public static final Key FONT = Key.key("civnext", "panel");
   /** Цвет плашек и панелей — как у HUD. */
   static final int PANEL = 0x101010;
   public static final int TEXT = 0xE8EAED;
   public static final int MUTED = 0x9AA0A6;
   static final int DIM = 0x737980;
   static final int HEAD = 0xF2C14E;
   /** Внутренний отступ панели слева и справа. */
   static final int PAD = 7;
   static final int ICON_GAP = 4;
   static final int SEG_BITS = 8;
   static final int CORNER_W = 4;
   /** Полосы фона: kind*16 + номер бита ширины. */
   static final char BAND = '';
   static final int K_MID = 0;
   static final int K_RULE = 3;
   /**
    * Первая, последняя и единственная строка панели: их фон заходит на 4 px вверх/вниз во внутренние поля виджета текста
    * клиента (FocusableTextWidget, padding 4) — отдельные строки-края не нужны, и между панелями остаётся ~12 px.
    */
   static final int K_FIRST = 4;
   static final int K_LAST = 5;
   static final int K_ONLY = 6;
   /** Полосы первой/последней/единственной строки: (kind−4)*16 + бит. */
   static final char BAND_EDGE = '\ue480';
   /** Скруглённые бока этих строк: 2*(kind−4) + (0 — левый, 1 — правый). */
   static final char SIDE = '\ue4c0';
   /** Верх полосы над строкой и её высота: K_FIRST, K_LAST, K_ONLY (строка текста — y..y+7, шаг 9). */
   static final int[] EDGE_UP = {4, 1, 4};
   static final int[] EDGE_H = {12, 13, 16};
   /** (не используется) прежние углы-строки. */
   static final char CORNER = '';
   static final char ACCENT = '';
   static final int PANEL_ALPHA = 165;
   /** Запас ширины тела над шириной панели: 2×4 px отступа виджета клиента + 1 px выступа полосы фона + 1. */
   public static final int BODY_SLACK = 10;
   static final int RULE_ALPHA = 55;
   private static final Map<Character, String> REPLACE = Map.of(
      '▸', "▶", '⚒', "⛏", '⚙', "☀", '✊', "•", '✨', "★", '➤', "→", '➹', "→", '⟳', "↻", '⬆', "↑", '⬇', "↓"
   );

   private DialogKit() {
   }

   // ------------------------------------------------------------------ ресурсы

   static void addTo(ZipOutputStream z, HudGlyphs.Assets a) throws IOException {
      StringBuilder extra = new StringBuilder();
      int fill = 0x00FFFFFF | PANEL_ALPHA << 24;

      for (int i = 0; i < SEG_BITS; i++) {
         int w = 1 << i;
         // ascent: верх глифа = y + 7 - ascent (строка текста — y..y+7, шаг строк 9). Minecraft отбрасывает ВЕСЬ шрифт,
         // если ascent > height, поэтому глифы выше базовой линии дополняются прозрачным низом (top(h, rows, argb)).
         band(z, extra, K_MID, i, Png.encode(solid(w, 9, fill), w, 9), 8, 9);
         band(z, extra, K_RULE, i, Png.encode(top(w, 4, 1, 0x00FFFFFF | RULE_ALPHA << 24), w, 4), 4, 4);
         for (int k = K_FIRST; k <= K_ONLY; k++) {
            int h = EDGE_H[k - K_FIRST];
            String name = "panel_e" + k + "_" + i + ".png";
            HudGlyphs.put(z, "assets/civnext/textures/font/" + name, Png.encode(solid(w, h, fill), w, h));
            HudGlyphs.Assets.bitmap(extra, "civnext:font/" + name, 7 + EDGE_UP[k - K_FIRST], h, "\"" + HudGlyphs.esc(edgeBand(k, i)) + "\"");
         }
      }

      // скруглённые бока первой/последней/единственной строки: 4 px, углы радиусом ~3 сверху и/или снизу
      for (int k = K_FIRST; k <= K_ONLY; k++) {
         int h = EDGE_H[k - K_FIRST];
         for (int side = 0; side < 2; side++) {
            int[] px = solid(CORNER_W, h, fill);
            if (k != K_LAST) {
               System.arraycopy(corner(side, fill), 0, px, 0, CORNER_W * 3);
            }
            if (k != K_FIRST) {
               System.arraycopy(corner(2 + side, fill), 0, px, CORNER_W * (h - 3), CORNER_W * 3);
            }
            String name = "panel_s" + k + "_" + side + ".png";
            HudGlyphs.put(z, "assets/civnext/textures/font/" + name, Png.encode(px, CORNER_W, h));
            HudGlyphs.Assets.bitmap(extra, "civnext:font/" + name, 7 + EDGE_UP[k - K_FIRST], h, "\"" + HudGlyphs.esc(side(k, side)) + "\"");
         }
      }

      // маркер заголовка раздела — ромбик 5×5 по центру строки (y+1..y+5)
      int[] dia = new int[30];
      for (int y = 0; y < 5; y++) {
         for (int x = 0; x < 5; x++) {
            dia[y * 5 + x] = Math.abs(x - 2) + Math.abs(y - 2) <= 2 ? -1 : 0;
         }
      }
      HudGlyphs.put(z, "assets/civnext/textures/font/panel_accent.png", Png.encode(dia, 5, 6));
      HudGlyphs.Assets.bitmap(extra, "civnext:font/panel_accent.png", 6, 6, "\"" + HudGlyphs.esc(ACCENT) + "\"");
      HudGlyphs.put(z, "assets/civnext/font/panel.json", a.panelFontJson(extra.toString()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
   }

   private static void band(ZipOutputStream z, StringBuilder extra, int kind, int bit, byte[] png, int ascent, int height) throws IOException {
      String name = "panel_" + kind + "_" + bit + ".png";
      HudGlyphs.put(z, "assets/civnext/textures/font/" + name, png);
      HudGlyphs.Assets.bitmap(extra, "civnext:font/" + name, ascent, height, "\"" + HudGlyphs.esc((char)(BAND + kind * 16 + bit)) + "\"");
   }

   static char edgeBand(int kind, int bit) {
      return (char)(BAND_EDGE + (kind - K_FIRST) * 16 + bit);
   }

   static char side(int kind, int side) {
      return (char)(SIDE + 2 * (kind - K_FIRST) + side);
   }

   /** Картинка w×h, у которой закрашены только верхние rows строк. */
   private static int[] top(int w, int h, int rows, int argb) {
      int[] px = new int[w * h];
      java.util.Arrays.fill(px, 0, w * rows, argb);
      return px;
   }

   private static int[] solid(int w, int h, int argb) {
      int[] px = new int[w * h];
      java.util.Arrays.fill(px, argb);
      return px;
   }

   /** Скруглённый угол 4×3: радиус ~3 px со сглаживанием по краю. */
   private static int[] corner(int c, int argb) {
      int[] cov = {0, 90, 230, 255, 120, 255, 255, 255, 255, 255, 255, 255};
      int[] px = new int[CORNER_W * 3];
      int alpha = argb >>> 24;

      for (int y = 0; y < 3; y++) {
         for (int x = 0; x < CORNER_W; x++) {
            int sy = c < 2 ? y : 2 - y;
            int sx = c % 2 == 0 ? x : CORNER_W - 1 - x;
            px[y * CORNER_W + x] = (argb & 0xFFFFFF) | (alpha * cov[sy * CORNER_W + sx] / 255) << 24;
         }
      }

      return px;
   }

   // ------------------------------------------------------------------ текст

   /** Отрезок текста одного стиля. */
   record Run(String text, int rgb, boolean bold, boolean italic) {
   }

   /** §-цвета — в палитру HUD: серые мягче, чтобы читались на тёмной панели. */
   static int color(char code) {
      return switch (code) {
         case '0' -> 0x2A2A2A;
         case '1' -> 0x4D6BD8;
         case '2' -> 0x3FAE55;
         case '3' -> 0x3AAFB9;
         case '4' -> 0xD9534F;
         case '5' -> 0xB27ADB;
         case '6' -> 0xF2B84B;
         case '7' -> MUTED;
         case '8' -> DIM;
         case '9' -> 0x6F95FF;
         case 'a' -> 0x8CE99A;
         case 'b' -> 0x6FD3FF;
         case 'c' -> 0xFF7A7A;
         case 'd' -> 0xE59AF5;
         case 'e' -> 0xFFE08A;
         default -> TEXT;
      };
   }

   static String clean(String s) {
      StringBuilder sb = new StringBuilder(s.length());

      for (int i = 0; i < s.length(); i++) {
         char ch = s.charAt(i);
         if (!Character.isSurrogate(ch) && ch != '️') {
            String r = REPLACE.get(ch);
            sb.append(r != null ? r : String.valueOf(ch));
         }
      }

      return sb.toString();
   }

   /** Разбор §-строки в отрезки. */
   static List<Run> parse(String legacy, int base) {
      List<Run> out = new ArrayList<>();
      StringBuilder cur = new StringBuilder();
      int rgb = base;
      boolean bold = false;
      boolean italic = false;
      String s = clean(legacy == null ? "" : legacy);

      for (int i = 0; i < s.length(); i++) {
         char ch = s.charAt(i);
         if (ch == '§' && i + 1 < s.length()) {
            char code = Character.toLowerCase(s.charAt(++i));
            int nrgb = rgb;
            boolean nb = bold;
            boolean ni = italic;
            if (code == 'x' && i + 12 < s.length()) {
               StringBuilder hex = new StringBuilder();
               for (int k = 0; k < 6; k++) {
                  hex.append(s.charAt(i + 2 + k * 2));
               }
               i += 12;
               try {
                  nrgb = Integer.parseInt(hex.toString(), 16);
               } catch (NumberFormatException ignored) {
               }
               nb = false;
               ni = false;
            } else if ("0123456789abcdef".indexOf(code) >= 0) {
               nrgb = color(code);
               nb = false;
               ni = false;
            } else if (code == 'l') {
               nb = true;
            } else if (code == 'o') {
               ni = true;
            } else if (code == 'r') {
               nrgb = base;
               nb = false;
               ni = false;
            }

            if (nrgb != rgb || nb != bold || ni != italic) {
               if (cur.length() > 0) {
                  out.add(new Run(cur.toString(), rgb, bold, italic));
                  cur.setLength(0);
               }
               rgb = nrgb;
               bold = nb;
               italic = ni;
            }
         } else {
            cur.append(ch);
         }
      }

      if (cur.length() > 0) {
         out.add(new Run(cur.toString(), rgb, bold, italic));
      }

      return out;
   }

   static int width(char c, boolean bold) {
      int w = HudGlyphs.charWidth(c);
      return (w < 0 ? 6 : w) + (bold ? 1 : 0);
   }

   static int width(Run r) {
      int w = 0;
      for (int i = 0; i < r.text().length(); i++) {
         w += width(r.text().charAt(i), r.bold());
      }
      return w;
   }

   static int width(List<Run> runs) {
      int w = 0;
      for (Run r : runs) {
         w += width(r);
      }
      return w;
   }

   /** Перенос отрезков по словам в строки шириной не больше max (первая строка — не больше first). */
   static List<List<Run>> wrap(List<Run> runs, int first, int max) {
      record Ch(char c, Run r) {
      }

      List<Ch> chars = new ArrayList<>();
      for (Run r : runs) {
         for (int i = 0; i < r.text().length(); i++) {
            chars.add(new Ch(r.text().charAt(i), r));
         }
      }

      List<List<Run>> lines = new ArrayList<>();
      int start = 0;
      int n = chars.size();

      while (start < n || lines.isEmpty()) {
         int limit = lines.isEmpty() ? first : max;
         int w = 0;
         int i = start;
         int lastSpace = -1;

         while (i < n) {
            int cw = width(chars.get(i).c(), chars.get(i).r().bold());
            if (w + cw > limit && i > start) {
               break;
            }
            if (chars.get(i).c() == ' ') {
               lastSpace = i;
            }
            w += cw;
            i++;
         }

         int end = i;
         int next = i;
         if (i < n && lastSpace > start) {
            end = lastSpace;
            next = lastSpace + 1;
         }

         while (end > start && chars.get(end - 1).c() == ' ') {
            end--;
         }

         List<Run> line = new ArrayList<>();
         StringBuilder sb = new StringBuilder();
         Run style = null;

         for (int k = start; k < end; k++) {
            Ch ch = chars.get(k);
            if (style != null && !ch.r().equals(style) && !sameStyle(ch.r(), style)) {
               line.add(new Run(sb.toString(), style.rgb(), style.bold(), style.italic()));
               sb.setLength(0);
            }
            style = ch.r();
            sb.append(ch.c());
         }

         if (style != null && sb.length() > 0) {
            line.add(new Run(sb.toString(), style.rgb(), style.bold(), style.italic()));
         }

         lines.add(line);
         start = next;
         while (start < n && chars.get(start).c() == ' ') {
            start++;
         }

         if (n == 0) {
            break;
         }
      }

      return lines;
   }

   private static boolean sameStyle(Run a, Run b) {
      return a.rgb() == b.rgb() && a.bold() == b.bold() && a.italic() == b.italic();
   }

   /** §-строка → компонент с цветами палитры HUD (для кнопок и подсказок). */
   public static Component text(String legacy) {
      return text(legacy, TEXT);
   }

   public static Component text(String legacy, int base) {
      List<Component> parts = new ArrayList<>();
      String[] lines = (legacy == null ? "" : legacy).split("\n", -1);

      for (int l = 0; l < lines.length; l++) {
         if (l > 0) {
            parts.add(Component.newline());
         }
         for (Run r : parse(lines[l], base)) {
            parts.add(Component.text(r.text(), runStyle(r, null)));
         }
      }

      return Component.empty().children(parts);
   }

   static Style runStyle(Run r, HoverEvent<?> hover) {
      Style.Builder b = Style.style().color(TextColor.color(r.rgb()));
      b.decoration(TextDecoration.BOLD, r.bold()).decoration(TextDecoration.ITALIC, r.italic());
      if (hover != null) {
         b.hoverEvent(hover);
      }
      return b.build();
   }

   // ------------------------------------------------------------------ вывод глифов

   /** Сборщик строки: глифы шрифта панели, отступы, текст и значки с учётом позиции x. */
   static final class Emit {
      private final List<Component> parts = new ArrayList<>();
      private final StringBuilder cur = new StringBuilder();
      private Style style;
      private ClickEvent click;
      private HoverEvent<?> hover;
      int x;
      /** Вид полосы фона строки панели (для Panel). */
      int rowKind;

      /** Всё, что выводится дальше (глифы, пробелы, текст), — кликабельная ссылка с подсказкой; null, null — снять. */
      void link(ClickEvent click, HoverEvent<?> hover) {
         this.click = click;
         this.hover = hover;
      }

      private Style linked(Style st) {
         if (this.click == null && this.hover == null) {
            return st;
         }

         Style.Builder b = st.toBuilder();
         if (this.click != null) {
            b.clickEvent(this.click);
         }

         if (this.hover != null && st.hoverEvent() == null) {
            b.hoverEvent(this.hover);
         }

         return b.build();
      }

      private void use(Style st) {
         st = this.linked(st);
         if (!st.equals(this.style)) {
            this.flush();
            this.style = st;
         }
      }

      private void flush() {
         if (this.cur.length() > 0) {
            this.parts.add(Component.text(this.cur.toString(), this.style));
            this.cur.setLength(0);
         }
      }

      private static Style glyphStyle(int rgb) {
         return Style.style().font(FONT).color(TextColor.color(rgb)).shadowColor(ShadowColor.none()).build();
      }

      void glyph(char c, int advance, int rgb) {
         this.use(glyphStyle(rgb));
         this.cur.append(c);
         this.x += advance;
      }

      void move(int n) {
         if (n == 0) {
            return;
         }

         if (this.style == null || !FONT.equals(this.style.font()) || !java.util.Objects.equals(this.style.clickEvent(), this.click)) {
            this.use(glyphStyle(0xFFFFFF));
         }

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

         this.x += n;
      }

      void to(int target) {
         this.move(target - this.x);
      }

      void segments(char base, int width, int rgb) {
         int left = width;

         for (int i = SEG_BITS - 1; i >= 0 && left > 0; i--) {
            while (left >= 1 << i) {
               this.glyph((char)(base + i), (1 << i) + 1, rgb);
               this.move(-1);
               left -= 1 << i;
            }
         }
      }

      void run(Run r, HoverEvent<?> hover) {
         this.use(runStyle(r, hover));
         this.cur.append(r.text());
         this.x += width(r);
      }

      void component(Component c, int advance) {
         this.flush();
         this.style = null;
         this.parts.add(c);
         this.x += advance;
      }

      Component build() {
         this.flush();
         return Component.empty().children(this.parts);
      }
   }

   /** Полоса фона строки панели шириной w от текущей позиции; позиция не меняется. */
   static void band(Emit o, int kind, int w) {
      int x0 = o.x;
      if (kind >= K_FIRST) {
         o.glyph(side(kind, 0), CORNER_W + 1, PANEL);
         o.move(-1);
         o.segments(edgeBand(kind, 0), w - 2 * CORNER_W, PANEL);
         o.glyph(side(kind, 1), CORNER_W + 1, PANEL);
         o.move(-1);
      } else {
         o.segments((char)(BAND + K_MID * 16), w, PANEL);
         if (kind == K_RULE) {
            o.to(x0 + PAD);
            o.segments((char)(BAND + K_RULE * 16), w - 2 * PAD, 0xFFFFFF);
         }
      }

      o.to(x0);
   }

   // ------------------------------------------------------------------ заголовок

   /** Заголовок окна — плашка HUD: [значок] текст. icon — спрайт предмета или значок HUD (может быть null). */
   public static Component title(String legacy, Component icon, int iconAdvance) {
      List<Run> runs = parse(legacy, TEXT);
      Emit o = new Emit();
      int content = width(runs) + (icon != null ? iconAdvance + ICON_GAP : 0);
      int total = 5 + content + 5;
      o.glyph(HudGlyphs.CAP_L, 4, PANEL);
      o.move(-1);
      o.segments(HudGlyphs.MID, total - 6, PANEL);
      o.glyph(HudGlyphs.CAP_R, 4, PANEL);
      o.move(-1);
      o.to(5);
      if (icon != null) {
         o.component(icon, iconAdvance);
         o.move(ICON_GAP);
      }

      for (Run r : runs) {
         o.run(r, null);
      }

      o.to(total);
      return o.build();
   }

   /** Значок HUD (civnext:panel) для строки панели или заголовка; null — нет такого. */
   public static Component hudIcon(String key) {
      HudGlyphs.Assets.Icon ic = key == null ? null : HudGlyphs.assets().icons.get(key);
      return ic == null
         ? null
         : Component.text(String.valueOf((char)(HudGlyphs.ICON + ic.index())), Style.style().font(FONT).color(TextColor.color(0xFFFFFF)).shadowColor(ShadowColor.none()).build());
   }

   public static int hudIconAdvance(String key) {
      HudGlyphs.Assets.Icon ic = key == null ? null : HudGlyphs.assets().icons.get(key);
      return ic == null ? 0 : ic.advance();
   }

   // ------------------------------------------------------------------ панель

   /** Панель строк фиксированной ширины (включая отступы). */
   public static final class Panel {
      private final int width;
      private final List<Row> rows = new ArrayList<>();

      /** Строка панели: вид полосы фона (K_MID / K_RULE) и содержимое от левого края до lineWidth(). */
      private record Row(int kind, Component content) {
      }

      public Panel(int width) {
         this.width = Math.max(60, Math.min(1000, width));
      }

      int inner() {
         return this.width - 2 * PAD;
      }

      public boolean isEmpty() {
         return this.rows.isEmpty();
      }

      /** Строка панели без фона: фон (верхняя/средняя/нижняя полоса) подставляет build() по месту строки. */
      private Emit row(int kind) {
         Emit o = new Emit();
         o.rowKind = kind;
         return o;
      }

      /**
       * Ширина строки панели в шрифте: на 1 больше фона. Клиент считает высоту виджета, перенося текст по ширине самой
       * длинной строки, а полоса фона по ходу строки на миг доходит до width+1 (глиф w+1, затем −1). Если строка кончается
       * на width, каждая строка при подсчёте высоты рвётся надвое — под панелью остаётся пустое место на её высоту.
       */
      int lineWidth() {
         return this.width + 1;
      }

      private void finish(Emit o) {
         o.to(this.lineWidth());
         this.rows.add(new Row(o.rowKind, o.build()));
      }

      /** Своя строка панели: фон уже нарисован, перо стоит на внутреннем отступе; draw рисует содержимое (не шире inner()). */
      Panel raw(java.util.function.Consumer<Emit> draw) {
         Emit o = this.row(K_MID);
         o.to(PAD);
         draw.accept(o);
         o.link(null, null);
         this.finish(o);
         return this;
      }

      /** Строки текста (§-цвета, \n — новая строка), с переносом по ширине. */
      public Panel text(String legacy) {
         for (String line : (legacy == null ? "" : legacy).split("\n", -1)) {
            this.line(null, 0, parse(line, TEXT), null);
         }
         return this;
      }

      /** Строка со значком слева; перенесённые строки — с отступом под значок. */
      public Panel line(Component icon, int iconAdvance, List<Run> runs, HoverEvent<?> hover) {
         return this.lineAt(icon, iconAdvance, icon != null ? iconAdvance + ICON_GAP : 0, runs, hover);
      }

      /** Строка с отступом текста indent (под значок строки выше). */
      public Panel indented(int indent, String legacy, HoverEvent<?> hover) {
         for (String line : (legacy == null ? "" : legacy).split("\n", -1)) {
            this.lineAt(null, 0, indent, parse(line, MUTED), hover);
         }
         return this;
      }

      private Panel lineAt(Component icon, int iconAdvance, int indent, List<Run> runs, HoverEvent<?> hover) {
         List<List<Run>> lines = wrap(runs, this.inner() - indent, this.inner() - indent);

         for (int i = 0; i < lines.size(); i++) {
            Emit o = this.row(K_MID);
            o.to(PAD);
            if (icon != null && i == 0) {
               o.component(icon, iconAdvance);
            }
            o.to(PAD + indent);
            for (Run r : lines.get(i)) {
               o.run(r, hover);
            }
            this.finish(o);
         }

         return this;
      }

      public Panel line(Component icon, int iconAdvance, String legacy, HoverEvent<?> hover) {
         return this.line(icon, iconAdvance, parse(legacy, TEXT), hover);
      }

      /** Карточка: значок, заголовок и строки описания под ним (длинное описание — в подсказке к заголовку). */
      public Panel card(Component icon, int iconAdvance, String title, List<String> lines) {
         int max = 8;
         HoverEvent<?> hover = lines.size() > max ? HoverEvent.showText(DialogKit.text(title + "\n" + String.join("\n", lines), MUTED)) : null;
         this.line(icon, iconAdvance, title, hover);
         int indent = icon != null ? iconAdvance + ICON_GAP : 0;
         int shown = lines.size() > max ? max - 1 : lines.size();

         for (int i = 0; i < shown; i++) {
            this.indented(indent, lines.get(i), null);
         }

         if (shown < lines.size()) {
            this.indented(indent, "§8… ещё " + (lines.size() - shown) + " — наведите на заголовок", null);
         }

         return this;
      }

      /** Заголовок раздела: золотая черта слева и жирный текст; перед ним — разделитель, если панель не пуста. */
      public Panel head(String legacy) {
         if (!this.rows.isEmpty()) {
            this.rule();
         }

         List<Run> runs = new ArrayList<>();
         for (Run r : parse(legacy, HEAD)) {
            runs.add(new Run(r.text(), r.rgb() == TEXT ? HEAD : r.rgb(), true, r.italic()));
         }

         List<List<Run>> lines = wrap(runs, this.inner() - 9, this.inner() - 9);
         for (int i = 0; i < lines.size(); i++) {
            Emit o = this.row(K_MID);
            o.to(PAD);
            if (i == 0) {
               o.glyph(ACCENT, 6, HEAD);
            }
            o.to(PAD + 9);
            for (Run r : lines.get(i)) {
               o.run(r, null);
            }
            this.finish(o);
         }

         return this;
      }

      public Panel blank() {
         this.finish(this.row(K_MID));
         return this;
      }

      public Panel rule() {
         this.finish(this.row(K_RULE));
         return this;
      }

      /** Полоса прогресса как в HUD: подпись, полоса и процент. */
      public Panel bar(String label, double fraction, int rgb) {
         Emit o = this.row(K_MID);
         o.to(PAD);
         List<Run> runs = parse(label, TEXT);
         for (Run r : runs) {
            o.run(r, null);
         }
         int pct = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * 100.0);
         String p = " " + pct + "%";
         int pw = width(new Run(p, MUTED, false, false));
         int bw = Math.max(10, this.width - PAD - pw - (o.x + 4));
         o.move(4);
         int bx = o.x;
         o.segments(HudGlyphs.TRACK, bw, 0xFFFFFF);
         o.to(bx);
         int fill = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * bw);
         if (fill > 0) {
            o.segments(HudGlyphs.FILL, fill, rgb);
         }
         o.to(bx + bw);
         o.run(new Run(p, MUTED, false, false), null);
         this.finish(o);
         return this;
      }

      /** Готовый текст панели: верхний край, строки, нижний край. */
      public Component build() {
         List<Component> all = new ArrayList<>();
         int n = this.rows.size();

         for (int i = 0; i < n; i++) {
            Row r = this.rows.get(i);
            int kind = n == 1 ? K_ONLY : (i == 0 ? K_FIRST : (i == n - 1 ? K_LAST : r.kind()));
            Emit bg = new Emit();
            band(bg, kind, this.width);
            all.add(Component.empty().append(bg.build()).append(r.content()));
         }

         return Component.join(net.kyori.adventure.text.JoinConfiguration.newlines(), all);
      }

      /**
       * Клиент (FocusableTextWidget, 26.x) переносит текст по ширине тела минус 2×4 px внутреннего отступа, а полоса фона
       * на миг доходит до width+1 — без запаса строка рвётся: фон отдельно, текст съезжает влево. Поэтому +10.
       */
      public DialogBody body() {
         return DialogBody.plainMessage(this.build(), this.width + BODY_SLACK);
      }
   }
}
