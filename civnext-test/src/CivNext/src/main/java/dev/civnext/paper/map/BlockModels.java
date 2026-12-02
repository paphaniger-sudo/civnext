package dev.civnext.paper.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

/**
 * Вид блока сверху для плиток веб-карты: 4×4 пикселя на блок, как у Dynmap в режиме lowres.
 * Текстуры и модели читаются из клиентского jar Minecraft (в плагин они не входят): для каждого состояния блока
 * берётся вариант из blockstates, модель с родителями, и для каждой из 16 клеток ищется самый высокий элемент
 * с верхней гранью (плиты, ступени, заборы, факелы получаются «как в игре»). Тонкие плоскости без верхней грани
 * (цветы, трава, посевы) проецируются линиями. Без jar — цвета карты Minecraft.
 */
public final class BlockModels {
   static final int SUB = 4;
   static final int TINT_NONE = 0;
   static final int TINT_GRASS = 1;
   static final int TINT_FOLIAGE = 2;
   static final int TINT_WATER = 3;
   static final int TINT_FIXED = 4;

   /** Верх блока: 16 пикселей ARGB без оттенка биома, какие из них красятся, тип оттенка. */
   record Top(int[] argb, boolean[] tinted, int tint, int fixedColor) {
      static final Top EMPTY = new Top(new int[SUB * SUB], new boolean[SUB * SUB], TINT_NONE, 0);
   }

   private record Tex(int size, int[] argb, int avg) {
   }

   private record Model(Map<String, String> textures, JsonArray elements) {
   }

   private record Part(Model model, int rx, int ry) {
   }

   private final ZipFile zip;
   private final String source;
   private final Map<String, JsonObject> jsonCache = new HashMap<>();
   private final Map<String, Model> modelCache = new HashMap<>();
   private final Map<String, Tex> texCache = new HashMap<>();
   private final Map<BlockData, Top> tops = new HashMap<>();
   private final int[] grassMap;
   private final int[] foliageMap;
   private final int[] waterLum;
   private final int[] lavaTop;

   private BlockModels(ZipFile zip, String source) {
      this.zip = zip;
      this.source = source;
      this.grassMap = this.colormap("grass");
      this.foliageMap = this.colormap("foliage");
      Tex water = this.tex("block/water_still");
      this.waterLum = new int[SUB * SUB];

      for (int i = 0; i < this.waterLum.length; i++) {
         int c = water == null ? 0xFFB0B0B0 : cell(water, i % SUB, i / SUB);
         this.waterLum[i] = ((c >> 16 & 0xFF) + (c >> 8 & 0xFF) + (c & 0xFF)) / 3;
      }

      Tex lava = this.tex("block/lava_still");
      this.lavaTop = new int[SUB * SUB];

      for (int i = 0; i < this.lavaTop.length; i++) {
         this.lavaTop[i] = lava == null ? 0xFFD45A12 : 0xFF000000 | cell(lava, i % SUB, i / SUB);
      }
   }

   /** Ищет клиентский jar (или ресурспак с assets/minecraft) и загружает; без него — цвета карты. */
   static BlockModels open(String configured, File dataFolder, String mcVersion, Logger log) {
      for (File f : candidates(configured, dataFolder, mcVersion)) {
         if (f.isFile()) {
            try {
               ZipFile z = new ZipFile(f);
               if (z.getEntry("assets/minecraft/textures/block/stone.png") != null && z.getEntry("assets/minecraft/blockstates/stone.json") != null) {
                  String ver = clientVersion(z);
                  log.info(
                     "Веб-карта: текстуры блоков из " + f.getAbsolutePath() + (ver == null ? "" : " (клиент " + ver + ")")
                        + (ver != null && !ver.equals(mcVersion) ? " — клиента " + mcVersion + " нет, взят ближайший" : "")
                  );
                  return new BlockModels(z, f.getAbsolutePath());
               }

               z.close();
            } catch (IOException e) {
               log.warning("Веб-карта: не открыть " + f + ": " + e.getMessage());
            }
         }
      }

      log.warning(
         "Веб-карта: клиентский jar Minecraft " + mcVersion + " не найден — плитки рисуются цветами карты. Укажите путь в webmap.textures или положите jar в plugins/CivNext/webmap/client.jar."
      );
      return new BlockModels(null, "цвета карты");
   }

   /** Первый найденный клиентский jar (с текстурами предметов) — для иконок окон; null — нет. */
   public static File findClientJar(String configured, File dataFolder, String mcVersion) {
      for (File f : candidates(configured, dataFolder, mcVersion)) {
         if (f.isFile()) {
            try (ZipFile z = new ZipFile(f)) {
               if (z.getEntry("assets/minecraft/textures/item/stick.png") != null) {
                  return f;
               }
            } catch (IOException ignored) {
            }
         }
      }

      return null;
   }

   /** Версия клиента из его version.json (id), null — если не прочитать. */
   private static String clientVersion(ZipFile z) {
      ZipEntry e = z.getEntry("version.json");
      if (e == null) {
         return null;
      }

      try (InputStream in = z.getInputStream(e)) {
         JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         return o.has("id") ? o.get("id").getAsString() : null;
      } catch (IOException | RuntimeException ex) {
         return null;
      }
   }

   private static List<File> candidates(String configured, File dataFolder, String ver) {
      List<File> out = new ArrayList<>();
      if (configured != null && !configured.isBlank()) {
         out.add(new File(configured.trim()));
      }

      out.add(new File(dataFolder, "webmap/client.jar"));
      String appData = System.getenv("APPDATA");
      File mc = appData != null ? new File(appData, ".minecraft") : new File(System.getProperty("user.home"), ".minecraft");
      out.add(new File(mc, "versions/" + ver + "/" + ver + ".jar"));
      File[] versions = new File(mc, "versions").listFiles();
      if (versions != null) {
         for (File dir : versions) {
            if (dir.isDirectory() && dir.getName().endsWith(ver)) {
               out.add(new File(dir, dir.getName() + ".jar"));
            }
         }
      }

      File loom = new File(System.getProperty("user.home"), ".gradle/caches/fabric-loom");
      out.add(new File(loom, ver + "/minecraft-client.jar"));
      // клиента этой версии нет — берём ближайший имеющийся (текстуры меняются между версиями мало), новее — раньше
      List<File> any = new ArrayList<>();
      if (versions != null) {
         for (File dir : versions) {
            File jar = new File(dir, dir.getName() + ".jar");
            if (jar.isFile()) {
               any.add(jar);
            }
         }
      }

      File[] looms = loom.listFiles();
      if (looms != null) {
         for (File dir : looms) {
            File jar = new File(dir, "minecraft-client.jar");
            if (jar.isFile()) {
               any.add(jar);
            }
         }
      }

      any.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
      out.addAll(any);
      return out;
   }

   boolean textured() {
      return this.zip != null;
   }

   String source() {
      return this.source;
   }

   int[] waterLum() {
      return this.waterLum;
   }

   int[] lavaTop() {
      return this.lavaTop;
   }

   /** Цвет травы/листвы по климату биома (как в игре — через colormap). */
   int grassColor(double temp, double downfall) {
      return lookup(this.grassMap, temp, downfall, 0x91BD59);
   }

   int foliageColor(double temp, double downfall) {
      return lookup(this.foliageMap, temp, downfall, 0x77AB2F);
   }

   private static int lookup(int[] map, double temp, double downfall, int def) {
      if (map == null) {
         return def;
      }

      double t = Math.max(0.0, Math.min(1.0, temp));
      double d = Math.max(0.0, Math.min(1.0, downfall)) * t;
      int x = (int)((1.0 - t) * 255.0);
      int y = (int)((1.0 - d) * 255.0);
      return map[y * 256 + x] & 0xFFFFFF;
   }

   synchronized Top top(BlockData data) {
      Top t = this.tops.get(data);
      if (t == null) {
         try {
            t = this.zip == null ? mapColorTop(data) : this.build(data);
         } catch (RuntimeException e) {
            t = mapColorTop(data);
         }

         this.tops.put(data, t);
      }

      return t;
   }

   // ------------------------------------------------------------------ сборка вида сверху

   private Top build(BlockData data) {
      Material m = data.getMaterial();
      if (m == Material.BARRIER || m == Material.LIGHT || m == Material.STRUCTURE_VOID || m == Material.MOVING_PISTON) {
         return Top.EMPTY;
      }

      String full = data.getAsString();
      int br = full.indexOf('[');
      String id = br < 0 ? full : full.substring(0, br);
      String name = id.startsWith("minecraft:") ? id.substring(10) : id;
      Map<String, String> props = new HashMap<>();
      if (br >= 0 && full.endsWith("]")) {
         for (String kv : full.substring(br + 1, full.length() - 1).split(",")) {
            int eq = kv.indexOf('=');
            if (eq > 0) {
               props.put(kv.substring(0, eq), kv.substring(eq + 1));
            }
         }
      }

      List<Part> parts = this.parts(name, props);
      if (parts.isEmpty()) {
         return mapColorTop(data);
      }

      int[] argb = new int[SUB * SUB];
      boolean[] tinted = new boolean[SUB * SUB];
      double[] best = new double[SUB * SUB];
      java.util.Arrays.fill(best, Double.NEGATIVE_INFINITY);
      boolean any = false;

      for (Part p : parts) {
         any |= this.paint(p, argb, tinted, best);
      }

      if (!any) {
         Tex particle = this.tex(resolve(parts.get(0).model.textures, "#particle"));
         if (particle == null) {
            return mapColorTop(data);
         }

         for (int i = 0; i < argb.length; i++) {
            argb[i] = cell(particle, i % SUB, i / SUB);
         }
      }

      if (name.endsWith("_leaves")) {
         // листва сверху — плотная крона: дырки закрашиваются затемнённым средним цветом (как «быстрая» графика)
         int avg = averageOpaque(argb);

         for (int i = 0; i < argb.length; i++) {
            if ((argb[i] >>> 24) < 128) {
               argb[i] = 0xFF000000 | scale(avg, 0.72);
               tinted[i] = true;
            } else {
               argb[i] |= 0xFF000000;
            }
         }
      }

      int tint = tintOf(name);
      int fixed = fixedTint(name);
      if (fixed != 0) {
         tint = TINT_FIXED;
      }

      return new Top(argb, tinted, tint, fixed);
   }

   /** Все модели состояния: вариант из variants или подходящие куски multipart. */
   private List<Part> parts(String name, Map<String, String> props) {
      List<Part> out = new ArrayList<>();
      JsonObject bs = this.json("assets/minecraft/blockstates/" + name + ".json");
      if (bs == null) {
         return out;
      }

      if (bs.has("variants")) {
         JsonObject variants = bs.getAsJsonObject("variants");
         JsonElement chosen = null;

         for (Map.Entry<String, JsonElement> e : variants.entrySet()) {
            if (matchesVariant(e.getKey(), props)) {
               chosen = e.getValue();
               break;
            }
         }

         if (chosen == null && !variants.entrySet().isEmpty()) {
            chosen = variants.entrySet().iterator().next().getValue();
         }

         Part p = this.part(chosen);
         if (p != null) {
            out.add(p);
         }
      } else if (bs.has("multipart")) {
         for (JsonElement el : bs.getAsJsonArray("multipart")) {
            JsonObject piece = el.getAsJsonObject();
            if (!piece.has("when") || matchesWhen(piece.getAsJsonObject("when"), props)) {
               Part p = this.part(piece.get("apply"));
               if (p != null) {
                  out.add(p);
               }
            }
         }
      }

      return out;
   }

   private Part part(JsonElement apply) {
      if (apply == null) {
         return null;
      }

      JsonObject o = apply.isJsonArray() ? apply.getAsJsonArray().get(0).getAsJsonObject() : apply.getAsJsonObject();
      Model m = this.model(o.get("model").getAsString());
      if (m == null) {
         return null;
      }

      return new Part(m, o.has("x") ? o.get("x").getAsInt() : 0, o.has("y") ? o.get("y").getAsInt() : 0);
   }

   private static boolean matchesVariant(String key, Map<String, String> props) {
      if (key.isEmpty()) {
         return true;
      }

      for (String cond : key.split(",")) {
         int eq = cond.indexOf('=');
         if (eq > 0 && !cond.substring(eq + 1).equals(props.get(cond.substring(0, eq)))) {
            return false;
         }
      }

      return true;
   }

   private static boolean matchesWhen(JsonObject when, Map<String, String> props) {
      if (when.has("OR")) {
         for (JsonElement e : when.getAsJsonArray("OR")) {
            if (matchesWhen(e.getAsJsonObject(), props)) {
               return true;
            }
         }

         return false;
      }

      if (when.has("AND")) {
         for (JsonElement e : when.getAsJsonArray("AND")) {
            if (!matchesWhen(e.getAsJsonObject(), props)) {
               return false;
            }
         }

         return true;
      }

      for (Map.Entry<String, JsonElement> e : when.entrySet()) {
         String have = props.get(e.getKey());
         boolean ok = false;

         for (String v : e.getValue().getAsString().split("\\|")) {
            if (v.equals(have)) {
               ok = true;
               break;
            }
         }

         if (!ok) {
            return false;
         }
      }

      return true;
   }

   /** Модель с учётом родителей: текстуры наследуются (потомок важнее), элементы — от ближайшего, у кого они есть. */
   private Model model(String ref) {
      String key = strip(ref);
      if (this.modelCache.containsKey(key)) {
         return this.modelCache.get(key);
      }

      List<JsonObject> chain = new ArrayList<>();
      String cur = key;

      for (int guard = 0; cur != null && guard < 16; guard++) {
         if (cur.startsWith("builtin/")) {
            break;
         }

         JsonObject o = this.json("assets/minecraft/models/" + cur + ".json");
         if (o == null) {
            break;
         }

         chain.add(o);
         cur = o.has("parent") ? strip(o.get("parent").getAsString()) : null;
      }

      Model m = null;
      if (!chain.isEmpty()) {
         Map<String, String> textures = new LinkedHashMap<>();
         JsonArray elements = null;

         for (int i = chain.size() - 1; i >= 0; i--) {
            JsonObject o = chain.get(i);
            if (o.has("textures")) {
               for (Map.Entry<String, JsonElement> t : o.getAsJsonObject("textures").entrySet()) {
                  if (t.getValue().isJsonPrimitive()) {
                     textures.put(t.getKey(), t.getValue().getAsString());
                  }
               }
            }
         }

         for (JsonObject o : chain) {
            if (o.has("elements")) {
               elements = o.getAsJsonArray("elements");
               break;
            }
         }

         m = new Model(textures, elements);
      }

      this.modelCache.put(key, m);
      return m;
   }

   /**
    * Рисует модель сверху: для каждой клетки 4×4 — самый высокий элемент, накрывающий её центр.
    * Поворот варианта по X выбирает, какая грань смотрит вверх; поворот по Y поворачивает картинку.
    */
   private boolean paint(Part p, int[] argb, boolean[] tinted, double[] best) {
      JsonArray elements = p.model.elements;
      if (elements == null) {
         return false;
      }

      String upFace = switch (Math.floorMod(p.rx, 360)) {
         case 90 -> "north";
         case 180 -> "down";
         case 270 -> "south";
         default -> "up";
      };
      boolean any = false;

      for (int j = 0; j < SUB; j++) {
         for (int i = 0; i < SUB; i++) {
            // точка клетки в координатах модели до поворота варианта по Y
            int[] src = rotateCell(i, j, p.ry);
            double px = src[0] * 4 + 2;
            double pz = src[1] * 4 + 2;
            int k = j * SUB + i;

            for (JsonElement ee : elements) {
               JsonObject e = ee.getAsJsonObject();
               double[] from = vec(e.getAsJsonArray("from"));
               double[] to = vec(e.getAsJsonArray("to"));
               // габарит элемента в «плоскости взгляда» и его высота в ней
               double x0 = from[0];
               double x1 = to[0];
               double z0;
               double z1;
               double height;
               switch (upFace) {
                  case "north":
                     z0 = from[1];
                     z1 = to[1];
                     height = 16.0 - from[2];
                     break;
                  case "south":
                     z0 = 16.0 - to[1];
                     z1 = 16.0 - from[1];
                     height = to[2];
                     break;
                  case "down":
                     z0 = 16.0 - to[2];
                     z1 = 16.0 - from[2];
                     height = 16.0 - from[1];
                     break;
                  default:
                     z0 = from[2];
                     z1 = to[2];
                     height = to[1];
               }

               double qx = px;
               double qz = pz;
               if (upFace.equals("up") && e.has("rotation")) {
                  JsonObject r = e.getAsJsonObject("rotation");
                  if ("y".equals(r.get("axis").getAsString())) {
                     double[] o = vec(r.getAsJsonArray("origin"));
                     double a = Math.toRadians(r.get("angle").getAsDouble());
                     double dx = px - o[0];
                     double dz = pz - o[2];
                     qx = o[0] + dx * Math.cos(a) - dz * Math.sin(a);
                     qz = o[2] + dx * Math.sin(a) + dz * Math.cos(a);
                  }
               }

               JsonObject faces = e.has("faces") ? e.getAsJsonObject("faces") : null;
               if (faces == null) {
                  continue;
               }

               JsonObject face = faces.has(upFace) ? faces.getAsJsonObject(upFace) : null;
               int color;
               boolean tint;
               if (face != null) {
                  if (qx < x0 || qx > x1 || qz < z0 || qz > z1 || height <= best[k]) {
                     continue;
                  }

                  Tex tex = this.tex(resolve(p.model.textures, face.get("texture").getAsString()));
                  if (tex == null) {
                     continue;
                  }

                  double[] uv = face.has("uv") ? vec(face.getAsJsonArray("uv")) : new double[]{x0, z0, x1, z1};
                  double fu = x1 > x0 ? (qx - x0) / (x1 - x0) : 0.5;
                  double fv = z1 > z0 ? (qz - z0) / (z1 - z0) : 0.5;
                  double half = 2.0;
                  double hu = x1 > x0 ? half / (x1 - x0) : 0.5;
                  double hv = z1 > z0 ? half / (z1 - z0) : 0.5;
                  int rot = face.has("rotation") ? face.get("rotation").getAsInt() : 0;
                  double[] f = rotateUv(fu, fv, rot);
                  double[] h = Math.floorMod(rot, 180) == 90 ? new double[]{hv, hu} : new double[]{hu, hv};
                  color = sample(
                     tex,
                     lerp(uv[0], uv[2], f[0] - h[0]),
                     lerp(uv[1], uv[3], f[1] - h[1]),
                     lerp(uv[0], uv[2], f[0] + h[0]),
                     lerp(uv[1], uv[3], f[1] + h[1])
                  );
                  if ((color >>> 24) == 0) {
                     continue;
                  }

                  tint = face.has("tintindex");
               } else {
                  // тонкая вертикальная плоскость (цветок, трава, посевы): сверху видна линией среднего цвета
                  if (!upFace.equals("up") || height <= best[k]) {
                     continue;
                  }

                  double ddx = Math.max(Math.max(x0 - qx, 0.0), qx - x1);
                  double ddz = Math.max(Math.max(z0 - qz, 0.0), qz - z1);
                  if (ddx * ddx + ddz * ddz > 4.0) {
                     continue;
                  }

                  JsonObject side = null;

                  for (String s : new String[]{"north", "south", "east", "west"}) {
                     if (faces.has(s)) {
                        side = faces.getAsJsonObject(s);
                        break;
                     }
                  }

                  if (side == null) {
                     continue;
                  }

                  Tex tex = this.tex(resolve(p.model.textures, side.get("texture").getAsString()));
                  if (tex == null) {
                     continue;
                  }

                  color = 0xFF000000 | tex.avg;
                  tint = side.has("tintindex");
               }

               best[k] = height;
               argb[k] = color;
               tinted[k] = tint;
               any = true;
            }
         }
      }

      return any;
   }

   /** Какая клетка исходной модели попадает в клетку (i, j) после поворота варианта по Y (по часовой, вид сверху). */
   private static int[] rotateCell(int i, int j, int ry) {
      int n = SUB - 1;
      return switch (Math.floorMod(ry, 360)) {
         case 90 -> new int[]{j, n - i};
         case 180 -> new int[]{n - i, n - j};
         case 270 -> new int[]{n - j, i};
         default -> new int[]{i, j};
      };
   }

   private static double[] rotateUv(double u, double v, int rot) {
      return switch (Math.floorMod(rot, 360)) {
         case 90 -> new double[]{v, 1.0 - u};
         case 180 -> new double[]{1.0 - u, 1.0 - v};
         case 270 -> new double[]{1.0 - v, u};
         default -> new double[]{u, v};
      };
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }

   /** Среднее по прямоугольнику текстуры (uv в 0..16), альфа — средняя, цвет — взвешенный по альфе. */
   private static int sample(Tex t, double u0, double v0, double u1, double v1) {
      double k = t.size / 16.0;
      int x0 = clamp((int)Math.floor(Math.min(u0, u1) * k), t.size);
      int x1 = clamp((int)Math.ceil(Math.max(u0, u1) * k) - 1, t.size);
      int y0 = clamp((int)Math.floor(Math.min(v0, v1) * k), t.size);
      int y1 = clamp((int)Math.ceil(Math.max(v0, v1) * k) - 1, t.size);
      long r = 0L;
      long g = 0L;
      long b = 0L;
      long a = 0L;
      int n = 0;

      for (int y = y0; y <= y1; y++) {
         for (int x = x0; x <= x1; x++) {
            int c = t.argb[y * t.size + x];
            int ca = c >>> 24;
            r += (long)(c >> 16 & 0xFF) * ca;
            g += (long)(c >> 8 & 0xFF) * ca;
            b += (long)(c & 0xFF) * ca;
            a += ca;
            n++;
         }
      }

      if (a == 0L || n == 0) {
         return 0;
      }

      int alpha = (int)(a / n);
      return alpha << 24 | (int)(r / a) << 16 | (int)(g / a) << 8 | (int)(b / a);
   }

   private static int clamp(int v, int size) {
      return Math.max(0, Math.min(size - 1, v));
   }

   /** Клетка (i, j) из 4×4 целой текстуры. */
   private static int cell(Tex t, int i, int j) {
      return sample(t, i * 4, j * 4, i * 4 + 4, j * 4 + 4);
   }

   private static String resolve(Map<String, String> textures, String ref) {
      String cur = ref;

      for (int guard = 0; cur != null && cur.startsWith("#") && guard < 12; guard++) {
         cur = textures.get(cur.substring(1));
      }

      return cur == null || cur.startsWith("#") ? null : strip(cur);
   }

   private static String strip(String ref) {
      int c = ref.indexOf(':');
      return c >= 0 ? ref.substring(c + 1) : ref;
   }

   private static double[] vec(JsonArray a) {
      double[] v = new double[a.size()];

      for (int i = 0; i < v.length; i++) {
         v[i] = a.get(i).getAsDouble();
      }

      return v;
   }

   // ------------------------------------------------------------------ чтение jar

   private JsonObject json(String path) {
      if (this.jsonCache.containsKey(path)) {
         return this.jsonCache.get(path);
      }

      JsonObject o = null;
      ZipEntry e = this.zip == null ? null : this.zip.getEntry(path);
      if (e != null) {
         try (InputStream in = this.zip.getInputStream(e)) {
            o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         } catch (IOException | RuntimeException ex) {
            o = null;
         }
      }

      this.jsonCache.put(path, o);
      return o;
   }

   private Tex tex(String path) {
      if (path == null) {
         return null;
      }

      if (this.texCache.containsKey(path)) {
         return this.texCache.get(path);
      }

      Tex t = null;
      ZipEntry e = this.zip == null ? null : this.zip.getEntry("assets/minecraft/textures/" + path + ".png");
      if (e != null) {
         try (InputStream in = this.zip.getInputStream(e)) {
            BufferedImage img = ImageIO.read(in);
            if (img != null) {
               int size = img.getWidth();
               int[] px = img.getRGB(0, 0, size, Math.min(size, img.getHeight()), null, 0, size);
               if (img.getHeight() < size) {
                  px = java.util.Arrays.copyOf(px, size * size);
               }

               t = new Tex(size, px, averageOpaque(px));
            }
         } catch (IOException | RuntimeException ex) {
            t = null;
         }
      }

      this.texCache.put(path, t);
      return t;
   }

   private int[] colormap(String name) {
      if (this.zip == null) {
         return null;
      }

      ZipEntry e = this.zip.getEntry("assets/minecraft/textures/colormap/" + name + ".png");
      if (e == null) {
         return null;
      }

      try (InputStream in = this.zip.getInputStream(e)) {
         BufferedImage img = ImageIO.read(in);
         return img != null && img.getWidth() == 256 && img.getHeight() == 256 ? img.getRGB(0, 0, 256, 256, null, 0, 256) : null;
      } catch (IOException ex) {
         return null;
      }
   }

   // ------------------------------------------------------------------ оттенки и запасной режим

   private static int tintOf(String name) {
      if (name.equals("water") || name.equals("bubble_column") || name.equals("water_cauldron")) {
         return TINT_WATER;
      }

      if (name.endsWith("_leaves") || name.equals("vine")) {
         return TINT_FOLIAGE;
      }

      return TINT_GRASS;
   }

   private static int fixedTint(String name) {
      return switch (name) {
         case "birch_leaves" -> 0x80A755;
         case "spruce_leaves" -> 0x619961;
         case "lily_pad" -> 0x208030;
         case "melon_stem", "pumpkin_stem", "attached_melon_stem", "attached_pumpkin_stem" -> 0xC6B92B;
         case "redstone_wire" -> 0xA00000;
         default -> 0;
      };
   }

   private static Top mapColorTop(BlockData data) {
      int c = data.getMapColor().asRGB();
      if (c == 0) {
         return Top.EMPTY;
      }

      int[] argb = new int[SUB * SUB];
      // та же картинка на каждом блоке, лёгкая «фактура» вместо текстуры
      int[] pattern = {0, -6, 4, -2, 5, -3, -7, 3, -4, 6, 1, -5, 2, -1, -6, 4};

      for (int i = 0; i < argb.length; i++) {
         argb[i] = 0xFF000000 | shade(c, pattern[i]);
      }

      return new Top(argb, new boolean[SUB * SUB], TINT_NONE, 0);
   }

   static int averageOpaque(int[] px) {
      long r = 0L;
      long g = 0L;
      long b = 0L;
      long n = 0L;

      for (int c : px) {
         int a = c >>> 24;
         if (a > 0) {
            r += (long)(c >> 16 & 0xFF) * a;
            g += (long)(c >> 8 & 0xFF) * a;
            b += (long)(c & 0xFF) * a;
            n += a;
         }
      }

      return n == 0L ? 0 : (int)(r / n) << 16 | (int)(g / n) << 8 | (int)(b / n);
   }

   static int scale(int rgb, double k) {
      int r = Math.min(255, (int)((rgb >> 16 & 0xFF) * k));
      int g = Math.min(255, (int)((rgb >> 8 & 0xFF) * k));
      int b = Math.min(255, (int)((rgb & 0xFF) * k));
      return r << 16 | g << 8 | b;
   }

   static int shade(int c, int d) {
      int r = Math.max(0, Math.min(255, (c >> 16 & 0xFF) + d));
      int g = Math.max(0, Math.min(255, (c >> 8 & 0xFF) + d));
      int b = Math.max(0, Math.min(255, (c & 0xFF) + d));
      return r << 16 | g << 8 | b;
   }

   void close() {
      if (this.zip != null) {
         try {
            this.zip.close();
         } catch (IOException ignored) {
         }
      }
   }
}
