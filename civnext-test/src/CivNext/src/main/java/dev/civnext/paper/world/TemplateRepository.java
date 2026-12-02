package dev.civnext.paper.world;

import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.template.DefTemplateParser;
import dev.civnext.core.template.DefTemplateWriter;
import dev.civnext.core.template.Template;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.Map.Entry;
import java.util.logging.Logger;
import org.bukkit.Bukkit;

public final class TemplateRepository {
   /** Кэш переведённых оригиналов; номер меняется при каждой правке TemplateModernizer (v3 — пары сундуков). */
   static final String MODERN_DIR = "templates/modern-v3/";
   private final File root;
   private final String theme;
   private final Logger log;
   private final LegacyBlockMapper legacy;
   public final Map<String, Integer> unknownLegacy = new TreeMap<>();
   private final Map<String, TemplateRepository.Resolved> lru = new LinkedHashMap<String, TemplateRepository.Resolved>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Entry<String, TemplateRepository.Resolved> e) {
         return this.size() > 24;
      }
   };

   public TemplateRepository(File pluginFolder, String theme, Logger log, LegacyBlockMapper legacy) {
      this.root = pluginFolder;
      this.theme = theme;
      this.log = log;
      this.legacy = legacy;
   }

   /** Тема по умолчанию (config: templates.theme). */
   public String defaultTheme() {
      return this.theme;
   }

   /** Все папки тем в templates/themes. */
   public List<String> themes() {
      List<String> out = new ArrayList<>();
      File[] dirs = new File(this.root, "templates/themes").listFiles(File::isDirectory);
      if (dirs != null) {
         for (File d : dirs) {
            out.add(d.getName());
         }
      }

      out.sort(String::compareTo);
      return out;
   }

   /** Есть ли у темы модель для указанной папки постройки. */
   public boolean themeHas(String theme, String folder) {
      return pickDef(new File(this.root, "templates/themes/" + theme + "/" + folder), "north") != null
         || pickDef(new File(this.root, "templates/themes/" + theme + "/" + folder), "south") != null;
   }

   /** Сколько папок построек есть у темы. */
   public int themeSize(String theme) {
      File[] dirs = new File(this.root, "templates/themes/" + theme + "/structures").listFiles(File::isDirectory);
      int n = 0;
      if (dirs != null) {
         for (File d : dirs) {
            File[] defs = d.listFiles((x, name) -> name.endsWith(".def"));
            if (defs != null && defs.length > 0) {
               n++;
            }
         }
      }

      return n;
   }

   public TemplateRepository.Resolved resolve(StructureDef def, String folder, String direction) throws IOException {
      return this.resolve(def, folder, direction, null);
   }

   /**
    * @param theme тема (стиль); null или пусто — тема по умолчанию. Если у темы нет модели, берётся тема
    *              по умолчанию, затем сгенерированный шаблон.
    */
   public TemplateRepository.Resolved resolve(StructureDef def, String folder, String direction, String theme) throws IOException {
      String th = theme == null || theme.isBlank() ? this.theme : theme.toLowerCase(Locale.ROOT);
      String key = def.id() + "/" + direction + "/" + th;
      TemplateRepository.Resolved r = this.lru.get(key);
      if (r != null) {
         return r;
      }

      File schemDir = new File(this.root, "schematics");

      for (String name : new String[]{def.id() + "_" + direction + ".schem", def.id() + ".schem"}) {
         File f = new File(schemDir, name);
         if (f.isFile() && worldEditPresent()) {
            Template t = TemplateModernizer.pairChests(WorldEditSchematics.load(def.id(), f));
            r = new TemplateRepository.Resolved(t, f, "schematic", this.theme, false);
            this.lru.put(key, r);
            return r;
         }
      }

      File origDir = new File(this.root, "templates/themes/" + th + "/" + folder);
      File orig = pickDef(origDir, direction);
      if (orig != null) {
         r = new TemplateRepository.Resolved(this.original(def.id(), folder, orig, th), orig, "original", th, !th.equals(this.theme));
         this.lru.put(key, r);
         return r;
      }

      if (!th.equals(this.theme)) {
         File defDir = new File(this.root, "templates/themes/" + this.theme + "/" + folder);
         File d = pickDef(defDir, direction);
         if (d != null) {
            r = new TemplateRepository.Resolved(this.original(def.id(), folder, d, this.theme), d, "original", this.theme, false);
            this.lru.put(key, r);
            return r;
         }
      }

      File phDir = new File(this.root, "templates/placeholders/" + folder);
      File ph = pickDef(phDir, direction);
      if (ph != null) {
         r = new TemplateRepository.Resolved(TemplateModernizer.pairChests(this.parse(def.id(), ph, StandardCharsets.UTF_8)), ph, "generated", this.theme, false);
         this.lru.put(key, r);
         return r;
      } else {
         throw new IOException("Нет модели для '" + def.id() + "' (искал " + origDir + ", " + phDir + ", " + schemDir + ")");
      }
   }

   public void clearCache() {
      this.lru.clear();
   }

   private Template original(String id, String folder, File orig, String theme) throws IOException {
      File modern = new File(this.root, MODERN_DIR + theme + "/" + folder + "/" + orig.getName());
      if (modern.isFile() && modern.lastModified() >= orig.lastModified()) {
         return this.parse(id, modern, StandardCharsets.UTF_8);
      }

      Template raw = this.parse(id, orig, charsetOf(orig));
      if (this.legacy == null) {
         return raw;
      }

      Template t;
      try {
         t = TemplateModernizer.modernize(raw, this.legacy, this.unknownLegacy);
      } catch (RuntimeException e) {
         this.log.warning("Не удалось перевести " + orig + " в современные блоки: " + e);
         return raw;
      }

      try {
         modern.getParentFile().mkdirs();

         try (BufferedWriter w = Files.newBufferedWriter(modern.toPath(), StandardCharsets.UTF_8)) {
            DefTemplateWriter.write(t, w);
         }
      } catch (IOException e) {
         this.log.warning("Не удалось сохранить " + modern + ": " + e.getMessage());
      }

      return t;
   }

   /**
    * Кодировка оригинального .def: старые модели CivCraft — Latin-1, новые (сгенерированные нашими
    * инструментами, с русским текстом табличек) — UTF-8. Файл считается UTF-8, если целиком
    * декодируется без ошибок; для чисто ASCII-файлов обе кодировки совпадают.
    */
   static Charset charsetOf(File f) {
      try {
         byte[] bytes = Files.readAllBytes(f.toPath());
         StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes));
         return StandardCharsets.UTF_8;
      } catch (CharacterCodingException e) {
         return StandardCharsets.ISO_8859_1;
      } catch (IOException e) {
         return StandardCharsets.ISO_8859_1;
      }
   }

   private static File pickDef(File dir, String direction) {
      if (!dir.isDirectory()) {
         return null;
      }

      String suffix = "_" + direction + ".def";
      File preferred = new File(dir, dir.getName() + suffix);
      if (preferred.isFile()) {
         return preferred;
      }

      File[] list = dir.listFiles((d, n) -> n.endsWith(suffix));
      return list != null && list.length > 0 ? list[0] : null;
   }

   private Template parse(String id, File f, Charset cs) throws IOException {
      long t0 = System.nanoTime();

      try (Reader in = Files.newBufferedReader(f.toPath(), cs)) {
         Template t = DefTemplateParser.parse(id, in);
         this.log.fine(() -> "Parsed " + f + " in " + (System.nanoTime() - t0) / 1000000L + " ms");
         return t;
      }
   }

   private static boolean worldEditPresent() {
      return Bukkit.getPluginManager().getPlugin("WorldEdit") != null || Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit") != null;
   }

   /** Тема из сохранённого имени модели вида {@code roman@bank_north.def} (null — тема по умолчанию). */
   public static String themeOf(String storedName) {
      int at = storedName == null ? -1 : storedName.indexOf('@');
      return at > 0 ? storedName.substring(0, at) : null;
   }

   /**
    * @param theme  тема, из которой реально взята модель
    * @param custom модель взята из НЕ стандартной темы — имя для сохранения получает префикс «тема@»
    */
   public record Resolved(Template template, File file, String source, String theme, boolean custom) {
      /** Имя модели для хранения в постройке: с префиксом темы, если стиль не стандартный. */
      public String stored() {
         return this.custom ? this.theme + "@" + this.file.getName() : this.file.getName();
      }
   }
}
