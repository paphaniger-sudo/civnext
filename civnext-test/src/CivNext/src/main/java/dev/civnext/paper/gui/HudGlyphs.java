package dev.civnext.paper.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.civnext.paper.map.Png;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;

public final class HudGlyphs {
   public static final int TOP_LEFT = 0;
   /** Правый верхний угол экрана: строки растут сверху вниз. */
   public static final int TOP_RIGHT = 1;
   /** Правый нижний угол экрана: строки растут снизу вверх (ряд 0 — самый нижний). */
   public static final int BOTTOM_RIGHT = 2;
   /** Центр верха экрана (военная полоса): строки растут сверху вниз, плашки центрируются по offset. */
   public static final int TOP_CENTER = 3;
   /** Центр низа над хотбаром и actionbar: строки растут снизу вверх. */
   public static final int BOTTOM_CENTER = 4;
   static final int ANCHORS = 5;
   /** Слоты сдвига после HUD: заголовок окна древа (TitleCanvas.Anchor по порядку). */
   static final int TITLE_SLOT0 = 1 + ANCHORS * 8;
   /** Верх плашки ряда 0 у BOTTOM_CENTER — над строкой actionbar (она на ui.y−72…−63). */
   static final int ABOVE_HOTBAR = 88;
   public static final int ROWS = 8;
   public static final Key MENU_FONT = Key.key("civnext", "icons");
   static final int LIFT = 4096;
   static final int ROW_H = 14;
   static final int FALLBACK_ROW_H = 13;
   static final int MARGIN_X = 6;
   static final int MARGIN_Y = 5;
   static final int PAD_L = 4;
   static final int PAD_R = 3;
   static final char SP_POS = '\ue200';
   static final char SP_NEG = '\ue210';
   static final char CAP_L = '\ue300';
   static final char CAP_R = '\ue301';
   static final char MID = '\ue310';
   static final char TRACK = '\ue320';
   static final char FILL = '\ue330';
   static final char ICON = '\ue100';
   static final int SEG_BITS = 8;
   static final int CHIP_ALPHA = 150;
   static final int TRACK_ALPHA = 70;
   private static Assets assets;

   private HudGlyphs() {
   }

   static synchronized Assets assets() {
      if (assets == null) {
         assets = Assets.load();
      }

      return assets;
   }

   public static Key font(int anchor, int row) {
      return Key.key("civnext", "hud_" + anchor + "_" + row);
   }

   static int slot(int anchor, int row) {
      return 1 + anchor * ROWS + row;
   }

   public static boolean hasIcon(String key) {
      return assets().icons.containsKey(key);
   }

   public static Component menuIcon(String key) {
      Assets.Icon ic = assets().icons.get(key);
      return ic == null
         ? Component.empty()
         : Component.text(String.valueOf((char)(ICON + ic.index)), Style.style().font(MENU_FONT).color(TextColor.color(16777215)).build());
   }

   public static HudGlyphs.Line line(int anchor, int row) {
      return new HudGlyphs.Line(anchor, row);
   }

   static void addTo(ZipOutputStream z, String shiftedDir150, String shiftedDir330, String shiftedDir26) throws IOException {
      Assets a = assets();
      for (int anchor = 0; anchor < ANCHORS; anchor++) {
         for (int row = 0; row < ROWS; row++) {
            String path = "assets/civnext/font/hud_" + anchor + "_" + row + ".json";
            put(z, path, a.fontJson(-row * FALLBACK_ROW_H).getBytes(StandardCharsets.UTF_8));
            byte[] lifted = a.fontJson(-LIFT * slot(anchor, row)).getBytes(StandardCharsets.UTF_8);
            put(z, shiftedDir150 + "/" + path, lifted);
            put(z, shiftedDir330 + "/" + path, lifted);
            put(z, shiftedDir26 + "/" + path, lifted);
         }
      }

      // Minecraft 26.x: шейдер текста один — core/text.vsh (ветка IS_GUI для интерфейса)
      put(z, shiftedDir26 + "/assets/minecraft/shaders/core/text.vsh", shader26().getBytes(StandardCharsets.UTF_8));

      put(z, "assets/civnext/font/icons.json", a.menuFontJson().getBytes(StandardCharsets.UTF_8));
      put(z, "assets/civnext/textures/font/hud_icons.png", a.iconsPng);
      put(z, "assets/civnext/textures/font/hud_caps.png", capsPng());

      for (int i = 0; i < SEG_BITS; i++) {
         put(z, "assets/civnext/textures/font/hud_mid_" + i + ".png", bandPng(1 << i, 12, 0, 12, 0x00FFFFFF | CHIP_ALPHA << 24));
         put(z, "assets/civnext/textures/font/hud_track_" + i + ".png", bandPng(1 << i, 8, 3, 3, 0x00FFFFFF | TRACK_ALPHA << 24));
         put(z, "assets/civnext/textures/font/hud_fill_" + i + ".png", bandPng(1 << i, 8, 3, 3, -1));
      }

      put(z, shiftedDir150 + "/assets/minecraft/shaders/core/rendertype_text.vsh", shader("150").getBytes(StandardCharsets.UTF_8));
      put(z, shiftedDir330 + "/assets/minecraft/shaders/core/rendertype_text.vsh", shader("330").getBytes(StandardCharsets.UTF_8));
      byte[] empty = Png.encode(new int[910], 182, 5);
      put(z, "assets/minecraft/textures/gui/sprites/boss_bar/white_background.png", empty);
      put(z, "assets/minecraft/textures/gui/sprites/boss_bar/white_progress.png", empty);
      put(z, "CIVNEXT-ICONS-LICENSE.txt", a.license);
      DialogKit.addTo(z, a);
      GuiArt.addTo(z, a);
   }

   static String shader(String version) {
      return "#version " + version + "\n\n"
         + "#moj_import <minecraft:fog.glsl>\n"
         + "#moj_import <minecraft:dynamictransforms.glsl>\n"
         + "#moj_import <minecraft:projection.glsl>\n\n"
         + "in vec3 Position;\nin vec4 Color;\nin vec2 UV0;\nin ivec2 UV2;\n\n"
         + "uniform sampler2D Sampler2;\n\n"
         + "out float sphericalVertexDistance;\nout float cylindricalVertexDistance;\nout vec4 vertexColor;\nout vec2 texCoord0;\n\n"
         + "// CivNext HUD: glyphs of civnext:hud_<anchor>_<row> fonts are lifted by slot*" + LIFT + " px through their ascent.\n"
         + "// Bossbar titles start at y=3+19k and are centred with zero net advance, so x is relative to the screen centre.\n"
         + "void main() {\n"
         + "    vec3 pos = Position;\n"
         + liftBlock()
         + "    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);\n\n"
         + "    sphericalVertexDistance = fog_spherical_distance(pos);\n"
         + "    cylindricalVertexDistance = fog_cylindrical_distance(pos);\n"
         + "    vertexColor = Color * texelFetch(Sampler2, UV2 / 16, 0);\n"
         + "    texCoord0 = UV0;\n"
         + "}\n";
   }

   /** Сдвиг глифов HUD по углам экрана (общий для всех версий шейдера): меняет pos. */
   private static String liftBlock() {
      return "    if (ProjMat[2][3] == 0.0 && pos.y >= " + LIFT + ".0) {\n"
         + "        int slot = int(pos.y) / " + LIFT + ";\n"
         + "        float local = pos.y - float(slot * " + LIFT + ");\n"
         + "        vec2 ui = vec2(round(2.0 / ProjMat[0][0]), round(-2.0 / ProjMat[1][1]));\n"
         + "        if (slot >= " + TITLE_SLOT0 + ") {\n"
         // заголовок окна-сундука 9×6 (TitleCanvas): x глифа кодирует (x, y) от точки привязки, слот — привязку
         + "            int a = slot - " + TITLE_SLOT0 + ";\n"
         + "            float ty = floor((ui.y - 222.0) * 0.5) + 6.0;\n"
         + "            float lx = pos.x - (floor((ui.x - 176.0) * 0.5) + 8.0);\n"
         + "            float band = floor(lx / " + TitleCanvas.BAND + ".0);\n"
         + "            float gx = lx - band * " + TitleCanvas.BAND + ".0 - " + TitleCanvas.X0 + ".0;\n"
         + "            float iy = local - ty;\n"
         + "            float gy = band - " + TitleCanvas.Y0 + ".0 + iy;\n"
         + "            vec2 base = vec2(floor(ui.x * 0.5), floor(ui.y * 0.5));\n"
         + "            if (a == 1) { base = vec2(0.0, 0.0); }\n"
         + "            if (a == 2) { base = vec2(ui.x, 0.0); }\n"
         + "            if (a == 3) { base = vec2(0.0, ui.y); }\n"
         + "            if (a == 4) { base = ui; }\n"
         + "            if (a == 5) {\n"
         + "                pos.x = gx > 0.5 ? ui.x : 0.0;\n"
         + "                pos.y = iy > 0.5 ? ui.y : 0.0;\n"
         + "            } else {\n"
         + "                pos.x = base.x + gx;\n"
         + "                pos.y = base.y + gy;\n"
         + "            }\n"
         + "        } else {\n"
         + "        float d = local - 3.0 - 19.0 * floor((local + 3.0) / 19.0);\n"
         + "        int anchor = (slot - 1) / " + ROWS + ";\n"
         + "        int row = (slot - 1) - anchor * " + ROWS + ";\n"
         + "        float lx = pos.x - floor(ui.x * 0.5);\n"
         + "        if (anchor == " + TOP_LEFT + ") {\n"
         + "            pos.x = " + MARGIN_X + ".0 + lx;\n"
         + "            pos.y = " + MARGIN_Y + ".0 + float(row * " + ROW_H + ") + d;\n"
         + "        } else if (anchor == " + TOP_RIGHT + ") {\n"
         + "            pos.x = ui.x - " + MARGIN_X + ".0 + lx;\n"
         + "            pos.y = " + MARGIN_Y + ".0 + float(row * " + ROW_H + ") + d;\n"
         + "        } else if (anchor == " + TOP_CENTER + ") {\n"
         + "            pos.x = floor(ui.x * 0.5) + lx;\n"
         + "            pos.y = " + MARGIN_Y + ".0 + float(row * " + ROW_H + ") + d;\n"
         + "        } else if (anchor == " + BOTTOM_CENTER + ") {\n"
         + "            pos.x = floor(ui.x * 0.5) + lx;\n"
         + "            pos.y = ui.y - " + ABOVE_HOTBAR + ".0 - float(row * " + ROW_H + ") + d;\n"
         + "        } else {\n"
         + "            pos.x = ui.x - " + MARGIN_X + ".0 + lx;\n"
         + "            pos.y = ui.y - " + MARGIN_Y + ".0 - float((row + 1) * " + ROW_H + ") + d;\n"
         + "        }\n"
         + "        }\n"
         + "    }\n";
   }

   /** Ванильный core/text.vsh из Minecraft 26.2 + сдвиг глифов HUD. */
   static String shader26() {
      return "#version 330\n\n"
         + "#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)\n#moj_import <minecraft:fog.glsl>\n#moj_import <minecraft:sample_lightmap.glsl>\n#endif\n\n"
         + "#moj_import <minecraft:dynamictransforms.glsl>\n#moj_import <minecraft:projection.glsl>\n\n"
         + "in vec3 Position;\nin vec4 Color;\nin vec2 UV0;\n"
         + "#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)\nin ivec2 UV2;\n#endif\n\n"
         + "#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)\nuniform sampler2D Sampler2;\nout float sphericalVertexDistance;\nout float cylindricalVertexDistance;\n#endif\n\n"
         + "out vec4 vertexColor;\nout vec2 texCoord0;\n\n"
         + "// CivNext HUD: glyphs of civnext:hud_<anchor>_<row> fonts are lifted by slot*" + LIFT + " px through their ascent.\n"
         + "void main() {\n"
         + "    vec3 pos = Position;\n"
         + liftBlock()
         + "    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);\n\n"
         + "#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)\n"
         + "    sphericalVertexDistance = fog_spherical_distance(Position);\n"
         + "    cylindricalVertexDistance = fog_cylindrical_distance(Position);\n"
         + "    vertexColor = Color * sample_lightmap(Sampler2, UV2);\n"
         + "#else\n"
         + "    vertexColor = Color;\n"
         + "#endif\n"
         + "    texCoord0 = UV0;\n"
         + "}\n";
   }

   private static byte[] capsPng() {
      int w = 6;
      int h = 12;
      int[] px = new int[w * h];
      int c = 0x00FFFFFF | CHIP_ALPHA << 24;

      for (int y = 0; y < h; y++) {
         boolean inner = y >= 1 && y <= 10;
         boolean core = y >= 2 && y <= 9;
         if (core) {
            px[y * w] = c;
            px[y * w + 5] = c;
         }

         if (inner) {
            px[y * w + 1] = c;
            px[y * w + 4] = c;
         }

         px[y * w + 2] = c;
         px[y * w + 3] = c;
      }

      return Png.encode(px, w, h);
   }

   private static byte[] bandPng(int w, int h, int top, int rows, int argb) {
      int[] px = new int[w * h];

      for (int y = top; y < top + rows; y++) {
         for (int x = 0; x < w; x++) {
            px[y * w + x] = argb;
         }
      }

      return Png.encode(px, w, h);
   }

   static void put(ZipOutputStream z, String name, byte[] data) throws IOException {
      ZipEntry e = new ZipEntry(name);
      e.setTime(0L);
      z.putNextEntry(e);
      z.write(data);
      z.closeEntry();
   }

   /** Ширина символа шрифта по умолчанию (−1 — нет в таблице ванильных битмапов). */
   static int charWidth(char c) {
      return assets().width(c);
   }

   static String esc(char c) {
      return String.format("\\u%04x", Integer.valueOf(c));
   }

   static final class Assets {
      final Map<String, Icon> icons = new HashMap<>();
      final Map<Character, Integer> widths = new HashMap<>();
      final List<JsonObject> vanilla = new ArrayList<>();
      byte[] iconsPng;
      byte[] license;
      int cell;
      int cols;
      int iconRows;

      record Icon(int index, int advance) {
      }

      static Assets load() {
         Assets a = new Assets();
         try {
            a.iconsPng = bytes("ui/icons.png");
            a.license = bytes("ui/ICONS-LICENSE.txt");
            JsonObject meta = json("ui/icons.json");
            a.cell = meta.get("cell").getAsInt();
            a.cols = meta.get("cols").getAsInt();
            int max = 0;

            for (Map.Entry<String, JsonElement> e : meta.getAsJsonObject("icons").entrySet()) {
               JsonObject o = e.getValue().getAsJsonObject();
               int idx = o.get("index").getAsInt();
               a.icons.put(e.getKey(), new Icon(idx, o.get("advance").getAsInt()));
               max = Math.max(max, idx);
            }

            a.iconRows = max / a.cols + 1;
            JsonObject vf = json("ui/vanilla_font.json");

            for (Map.Entry<String, JsonElement> e : vf.getAsJsonObject("widths").entrySet()) {
               int cp = Integer.parseInt(e.getKey());
               if (cp <= 65535) {
                  a.widths.put((char)cp, e.getValue().getAsInt());
               }
            }

            for (JsonElement p : vf.getAsJsonArray("providers")) {
               a.vanilla.add(p.getAsJsonObject());
            }
         } catch (IOException e) {
            throw new IllegalStateException("CivNext HUD assets missing from jar", e);
         }

         return a;
      }

      private static byte[] bytes(String res) throws IOException {
         try (InputStream in = HudGlyphs.class.getClassLoader().getResourceAsStream(res)) {
            if (in == null) {
               throw new IOException(res);
            }

            return in.readAllBytes();
         }
      }

      private static JsonObject json(String res) throws IOException {
         try (InputStream in = HudGlyphs.class.getClassLoader().getResourceAsStream(res)) {
            if (in == null) {
               throw new IOException(res);
            }

            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         }
      }

      int width(char c) {
         Integer w = this.widths.get(c);
         return w == null ? -1 : w;
      }

      private String iconChars() {
         StringBuilder sb = new StringBuilder();

         for (int r = 0; r < this.iconRows; r++) {
            sb.append(r > 0 ? "," : "").append('"');

            for (int c = 0; c < this.cols; c++) {
               int idx = r * this.cols + c;
               sb.append(idx < this.icons.size() ? esc((char)(ICON + idx)) : "\\u0000");
            }

            sb.append('"');
         }

         return sb.toString();
      }

      static void bitmap(StringBuilder f, String file, int ascent, int height, String chars) {
         // клиент отбрасывает весь шрифт целиком, если у провайдера ascent > height (все глифы шрифта — квадраты)
         if (ascent > height) {
            throw new IllegalStateException("шрифт: ascent " + ascent + " > height " + height + " у " + file);
         }

         f.append(",{\"type\":\"bitmap\",\"file\":\"").append(file).append("\",\"ascent\":").append(ascent);
         f.append(",\"height\":").append(height).append(",\"chars\":[").append(chars).append("]}");
      }

      String fontJson(int shift) {
         return this.fontJson(shift, true, "");
      }

      /** Шрифт со сдвигом и ванильным текстом плюс свои провайдеры (extra начинается с запятой). */
      String fontJson(int shift, String extra) {
         return this.fontJson(shift, true, extra);
      }

      /** Шрифт окон (без сдвига шейдером): пробелы, плашки, полосы, значки HUD и extra-провайдеры; текст — шрифтом по умолчанию. */
      String panelFontJson(String extra) {
         return this.fontJson(0, false, extra);
      }

      private String fontJson(int shift, boolean vanillaText, String extra) {
         StringBuilder f = new StringBuilder("{\"providers\":[{\"type\":\"space\",\"advances\":{\" \":4,");

         for (int i = 0; i < 10; i++) {
            f.append(i > 0 ? "," : "").append('"').append(esc((char)(SP_POS + i))).append("\":").append(1 << i);
            f.append(",\"").append(esc((char)(SP_NEG + i))).append("\":").append(-(1 << i));
         }

         f.append("}}");
         bitmap(f, "civnext:font/hud_caps.png", 9 + shift, 12, "\"" + esc(CAP_L) + esc(CAP_R) + "\"");

         for (int i = 0; i < SEG_BITS; i++) {
            bitmap(f, "civnext:font/hud_mid_" + i + ".png", 9 + shift, 12, "\"" + esc((char)(MID + i)) + "\"");
            bitmap(f, "civnext:font/hud_track_" + i + ".png", 7 + shift, 8, "\"" + esc((char)(TRACK + i)) + "\"");
            bitmap(f, "civnext:font/hud_fill_" + i + ".png", 7 + shift, 8, "\"" + esc((char)(FILL + i)) + "\"");
         }

         bitmap(f, "civnext:font/hud_icons.png", 8 + shift, 9, this.iconChars());
         f.append(extra);

         for (JsonObject p : vanillaText ? this.vanilla : List.<JsonObject>of()) {
            JsonArray chars = p.getAsJsonArray("chars");
            StringBuilder cs = new StringBuilder();

            for (int i = 0; i < chars.size(); i++) {
               cs.append(i > 0 ? "," : "").append('"');

               for (char ch : chars.get(i).getAsString().toCharArray()) {
                  cs.append(esc(ch));
               }

               cs.append('"');
            }

            bitmap(f, p.get("file").getAsString(), p.get("ascent").getAsInt() + shift, p.get("height").getAsInt(), cs.toString());
         }

         return f.append("]}").toString();
      }

      String menuFontJson() {
         StringBuilder f = new StringBuilder("{\"providers\":[{\"type\":\"space\",\"advances\":{\"\\u200c\":0}}");
         bitmap(f, "civnext:font/hud_icons.png", 7, 8, this.iconChars());
         return f.append("]}").toString();
      }
   }

   public static final class Line {
      private final int anchor;
      private final int row;
      private final Key font;
      private final List<Object[]> items = new ArrayList<>();
      private int chipColor = 1052688;
      private int offset;

      Line(int anchor, int row) {
         this.anchor = anchor;
         this.row = row;
         this.font = HudGlyphs.font(anchor, row);
      }

      /** Плашка для HUD клиентского мода: угол, ряд, сдвиг, цвет фона и элементы [i значок] [t текст цвет] [g отступ] [b ширина заполнено цвет]. */
      public com.google.gson.JsonObject json() {
         com.google.gson.JsonObject o = new com.google.gson.JsonObject();
         o.addProperty("a", this.anchor);
         o.addProperty("r", this.row);
         o.addProperty("o", this.offset);
         o.addProperty("bg", this.chipColor);
         com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
         for (Object[] it : this.items) {
            com.google.gson.JsonArray e = new com.google.gson.JsonArray();
            e.add((String)it[0]);
            switch ((String)it[0]) {
               case "i" -> e.add((String)it[2]);
               case "t" -> {
                  e.add((String)it[1]);
                  e.add((Integer)it[2]);
               }
               case "g" -> e.add((Integer)it[1]);
               case "b" -> {
                  e.add((Integer)it[1]);
                  e.add((Integer)it[2]);
                  e.add((Integer)it[3]);
               }
               default -> {
               }
            }

            arr.add(e);
         }

         o.add("items", arr);
         return o;
      }

      public HudGlyphs.Line chip(int rgb) {
         this.chipColor = rgb;
         return this;
      }

      /** Сдвиг плашки по x от точки привязки (у центральных углов — сдвиг её центра), px GUI. */
      public HudGlyphs.Line offset(int px) {
         this.offset = px;
         return this;
      }

      /** Полная ширина плашки с закруглениями, px GUI. */
      public int width() {
         return PAD_L + this.contentWidth() + PAD_R;
      }

      public HudGlyphs.Line icon(String key) {
         Assets.Icon ic = HudGlyphs.assets().icons.get(key);
         if (ic != null) {
            this.items.add(new Object[]{"i", ic, key});
         }

         return this;
      }

      public HudGlyphs.Line text(String s, int rgb) {
         StringBuilder sb = new StringBuilder();
         Assets a = HudGlyphs.assets();

         for (char c : s.toCharArray()) {
            if (a.width(c) > 0) {
               sb.append(c);
            } else if (c == 'ё' || c == 'Ё') {
               sb.append(c == 'ё' ? 'е' : 'Е');
            }
         }

         if (sb.length() > 0) {
            this.items.add(new Object[]{"t", sb.toString(), rgb});
         }

         return this;
      }

      public HudGlyphs.Line gap(int px) {
         this.items.add(new Object[]{"g", px});
         return this;
      }

      public HudGlyphs.Line bar(double fraction, int width, int rgb) {
         int w = Math.max(4, Math.min(255, width));
         int fill = (int)Math.round(Math.max(0.0, Math.min(1.0, fraction)) * w);
         this.items.add(new Object[]{"b", w, fill, rgb});
         return this;
      }

      public boolean isEmpty() {
         return this.items.isEmpty();
      }

      private int contentWidth() {
         Assets a = HudGlyphs.assets();
         int w = 0;

         for (Object[] it : this.items) {
            switch ((String)it[0]) {
               case "i":
                  w += ((Assets.Icon)it[1]).advance();
                  break;
               case "t":
                  for (char c : ((String)it[1]).toCharArray()) {
                     w += a.width(c);
                  }
                  break;
               case "g":
                  w += (Integer)it[1];
                  break;
               case "b":
                  w += (Integer)it[1] + 1;
            }
         }

         return w;
      }

      public Component build() {
         if (this.items.isEmpty()) {
            return Component.empty();
         }

         HudGlyphs.Out o = new HudGlyphs.Out(this.font);
         int total = this.width();
         int align = switch (this.anchor) {
            case TOP_RIGHT, BOTTOM_RIGHT -> -total;
            case TOP_CENTER, BOTTOM_CENTER -> -total / 2;
            default -> 0;
         };
         o.move(align + this.offset);

         int start = o.x;
         o.style(this.chipColor, true);
         o.glyph(CAP_L, 4);
         o.move(-1);
         o.segments(MID, total - 6);
         o.glyph(CAP_R, 4);
         o.move(-1);
         o.move(start + PAD_L - o.x);

         for (Object[] it : this.items) {
            switch ((String)it[0]) {
               case "i":
                  o.style(16777215, true);
                  o.glyph((char)(ICON + ((Assets.Icon)it[1]).index()), ((Assets.Icon)it[1]).advance());
                  break;
               case "t": {
                  o.style((Integer)it[2], false);
                  Assets a = HudGlyphs.assets();

                  for (char c : ((String)it[1]).toCharArray()) {
                     o.glyph(c, a.width(c));
                  }
                  break;
               }
               case "g":
                  o.move((Integer)it[1]);
                  break;
               case "b": {
                  int w = (Integer)it[1];
                  int fill = (Integer)it[2];
                  int bx = o.x;
                  o.style(16777215, true);
                  o.segments(TRACK, w);
                  o.move(bx - o.x);
                  if (fill > 0) {
                     o.style((Integer)it[3], true);
                     o.segments(FILL, fill);
                  }

                  o.move(bx + w + 1 - o.x);
               }
            }
         }

         o.move(-o.x);
         return o.build();
      }
   }

   static final class Out {
      private final Key font;
      private final List<Component> parts = new ArrayList<>();
      private StringBuilder cur = new StringBuilder();
      private int color = -1;
      private boolean flat;
      int x;

      Out(Key font) {
         this.font = font;
      }

      void style(int rgb, boolean flat) {
         if (rgb != this.color || flat != this.flat) {
            this.flush();
            this.color = rgb;
            this.flat = flat;
         }
      }

      private void flush() {
         if (this.cur.length() > 0) {
            Style.Builder st = Style.style().font(this.font).color(TextColor.color(this.color < 0 ? 16777215 : this.color));
            if (this.flat) {
               st.shadowColor(ShadowColor.none());
            }

            this.parts.add(Component.text(this.cur.toString(), st.build()));
            this.cur = new StringBuilder();
         }
      }

      void glyph(char c, int advance) {
         this.cur.append(c);
         this.x += advance;
      }

      void move(int n) {
         if (n == 0) {
            return;
         }

         int m = Math.abs(n);

         for (int i = 9; i >= 0; i--) {
            if ((m & 1 << i) != 0) {
               this.cur.append((char)((n > 0 ? SP_POS : SP_NEG) + i));
            }
         }

         if (m >= 1024) {
            for (int k = 0; k < m >> 10; k++) {
               this.cur.append((char)((n > 0 ? SP_POS : SP_NEG) + 9)).append((char)((n > 0 ? SP_POS : SP_NEG) + 9));
            }
         }

         this.x += n;
      }

      void segments(char base, int width) {
         int left = width;

         for (int i = SEG_BITS - 1; i >= 0 && left > 0; i--) {
            while (left >= 1 << i) {
               this.glyph((char)(base + i), (1 << i) + 1);
               this.move(-1);
               left -= 1 << i;
            }
         }
      }

      Component build() {
         this.flush();
         return Component.empty().children(this.parts);
      }
   }
}
