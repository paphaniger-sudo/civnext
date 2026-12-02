package dev.civnext.paper.gui;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Картинка во весь экран из заголовка окна-сундука 9×6, привязанная к краям экрана, — не «плывёт» при любом масштабе
 * интерфейса. Каждый глиф ставится в точку (x, y) от привязки (центр экрана, углы или растяжка на весь экран):
 * шрифт привязки поднимает глиф на свой слот (ascent), а координаты кодируются положением курсора в строке —
 * x + X0 + BAND·(y + Y0). Шейдер текста (HudGlyphs.liftBlock) по слоту и x восстанавливает точку на экране.
 */
public final class TitleCanvas {
   static final int BAND = 4096;
   static final int X0 = 2048;
   static final int Y0 = 1024;
   /** Пробелы ±2^k (k = 0…23) в шрифте civnext:tg_sp. */
   static final char SP_POS = '';
   static final char SP_NEG = '';
   static final int SP_BITS = 24;
   static final Key SPACE = Key.key("civnext", "tg_sp");

   public enum Anchor {
      CENTER,
      TOP_LEFT,
      TOP_RIGHT,
      BOTTOM_LEFT,
      BOTTOM_RIGHT,
      FULL;

      public Key font() {
         return Key.key("civnext", "tg_" + this.ordinal());
      }

      /** Сдвиг ascent шрифта: подъём глифов на слот привязки. */
      int shift() {
         return -HudGlyphs.LIFT * (HudGlyphs.TITLE_SLOT0 + this.ordinal());
      }
   }

   /**
    * Почти прозрачный столбик 1×232 в начале строки, на месте заголовка. Клиент 26.x раскладывает элементы окна по слоям
    * по их рамкам ДО шейдера: без него рамка заголовка (глифы с огромными x/y) не пересекает ячейки, предметы попадают
    * в тот же слой, и текст рисуется поверх них. Со столбиком рамка накрывает окно — предметы уходят слоем выше.
    */
   static final char PROBE = '';
   private final List<Component> parts = new ArrayList<>(List.of(Component.text(String.valueOf(PROBE), Style.style().font(SPACE).build())));
   private final StringBuilder spaces = new StringBuilder();
   private long cursor = 2;

   private void moveTo(long target) {
      long d = target - this.cursor;
      long a = Math.abs(d);
      for (int k = SP_BITS - 1; k >= 0; k--) {
         if ((a >> k & 1L) != 0) {
            this.spaces.append((char)((d > 0 ? SP_POS : SP_NEG) + k));
         }
      }

      this.cursor = target;
   }

   private void flush() {
      if (this.spaces.length() > 0) {
         this.parts.add(Component.text(this.spaces.toString(), Style.style().font(SPACE).build()));
         this.spaces.setLength(0);
      }
   }

   private static long pos(int x, int y) {
      return (long)x + X0 + (long)BAND * (y + Y0);
   }

   /** Глиф c (ширина картинки w) с левым верхним углом в (x, y) от привязки. */
   public TitleCanvas glyph(Anchor a, char c, int w, int x, int y) {
      if (x < -X0 || x + w >= BAND - X0 || y < -Y0) {
         return this;
      }

      this.moveTo(pos(x, y));
      this.flush();
      this.parts.add(Component.text(String.valueOf(c), Style.style().font(a.font()).color(TextColor.color(0xFFFFFF)).build()));
      this.cursor += w + 1;
      return this;
   }

   /** Строка §-текста: верх строки в (x, y) от привязки. Возвращает ширину. */
   public int text(Anchor a, int x, int y, String legacy) {
      return this.runs(a, x, y, DialogKit.parse(legacy, 0xE8E9ED));
   }

   public int runs(Anchor a, int x, int y, List<DialogKit.Run> runs) {
      this.moveTo(pos(x, y));
      int w = 0;
      for (DialogKit.Run r : runs) {
         StringBuilder sb = new StringBuilder();
         int rw = 0;
         for (char ch : r.text().toCharArray()) {
            char c = ch == 'ё' ? 'е' : (ch == 'Ё' ? 'Е' : ch);
            int cw = c == ' ' ? 4 : HudGlyphs.charWidth(c);
            if (cw > 0) {
               sb.append(c);
               rw += c == ' ' ? 4 + (r.bold() ? 1 : 0) : DialogKit.width(c, r.bold());
            }
         }

         if (sb.length() == 0) {
            continue;
         }

         this.flush();
         this.parts.add(Component.text(sb.toString(), Style.style().font(a.font()).color(TextColor.color(r.rgb())).decoration(TextDecoration.BOLD, r.bold()).build()));
         this.cursor += rw;
         w += rw;
      }

      return w;
   }

   /** Ширина §-текста в px. */
   static int width(String legacy) {
      int w = 0;
      for (DialogKit.Run r : DialogKit.parse(legacy, 0xE8E9ED)) {
         for (char ch : r.text().toCharArray()) {
            char c = ch == 'ё' ? 'е' : (ch == 'Ё' ? 'Е' : ch);
            if (c == ' ') {
               w += 4 + (r.bold() ? 1 : 0);
            } else if (HudGlyphs.charWidth(c) > 0) {
               w += DialogKit.width(c, r.bold());
            }
         }
      }

      return w;
   }

   public Component build() {
      return Component.empty().children(this.parts);
   }

   /** Шрифт пробелов. */
   static String spaceFontJson() {
      StringBuilder f = new StringBuilder("{\"providers\":[{\"type\":\"space\",\"advances\":{");
      for (int k = 0; k < SP_BITS; k++) {
         f.append(k > 0 ? "," : "").append('"').append(HudGlyphs.esc((char)(SP_POS + k))).append("\":").append(1L << k);
         f.append(",\"").append(HudGlyphs.esc((char)(SP_NEG + k))).append("\":").append(-(1L << k));
      }

      return f.append("}},{\"type\":\"bitmap\",\"file\":\"civnext:font/tg_probe.png\",\"ascent\":7,\"height\":232,\"chars\":[\"")
         .append(HudGlyphs.esc(PROBE)).append("\"]}]}").toString();
   }
}
