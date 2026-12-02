package dev.civnext.paper.wiki;

import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Material;

/**
 * Статьи вики из markdown (ТЗ §4.2): файлы plugins/CivNext/wiki/*.md (при первом запуске — копии docs/mechanics из ресурсов
 * плагина; существующие не перезаписываются, админ правит их и делает /wiki reload). Каждый раздел «## …» — статья.
 * У 01 (постройки) и 09 (технологии) берётся только вступление: сами постройки и технологии — в справочных разделах.
 */
final class WikiArticles {
   static final String[] FILES = {
      "01-buildings.md", "02-nations.md", "03-governments.md", "04-religion.md", "05-culture.md", "06-trade.md", "07-talents.md", "08-events.md",
      "09-techs.md", "10-town.md", "11-armor.md"
   };
   private static final Pattern LINK = Pattern.compile("\\[\\[([^\\]|]+)\\|([^\\]]+)]]");
   private static final int CARD_LINES = 10;
   private final CivContext ctx;
   final List<String> warnings = new ArrayList<>();
   /** Двухколоночные строки таблиц «| Название | Описание |» — для описаний торговых баффов и т. п. */
   final Map<String, String> tableRows = new HashMap<>();

   WikiArticles(CivContext ctx) {
      this.ctx = ctx;
   }

   private File dir() {
      return new File(this.ctx.plugin.getDataFolder(), "wiki");
   }

   /** Скопировать статьи из ресурсов плагина, если их ещё нет на диске. */
   void extract() {
      File d = this.dir();
      d.mkdirs();
      for (String f : FILES) {
         File out = new File(d, f);
         if (!out.isFile()) {
            try (InputStream in = this.ctx.plugin.getResource("wiki/" + f)) {
               if (in != null) {
                  Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
               }
            } catch (IOException e) {
               this.warnings.add(f + ": " + e.getMessage());
            }
         }
      }
   }

   List<WikiPage> load() {
      this.extract();
      this.tableRows.clear();
      List<WikiPage> out = new ArrayList<>();
      for (String f : FILES) {
         File file = new File(this.dir(), f);
         if (!file.isFile()) {
            continue;
         }

         List<String> lines;
         try {
            lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
         } catch (IOException e) {
            this.warnings.add(f + ": " + e.getMessage());
            continue;
         }

         boolean prefaceOnly = f.startsWith("01-") || f.startsWith("09-");
         String slug = f.replace(".md", "");
         String docTitle = slug;
         String title = null;
         List<String> body = new ArrayList<>();
         int n = 0;
         for (String raw : lines) {
            this.collectTable(raw);
            if (raw.startsWith("# ")) {
               docTitle = raw.substring(2).trim();
               continue;
            }

            if (raw.startsWith("## ")) {
               if (title == null && !body.isEmpty()) {
                  out.add(this.article(slug + "-0", docTitle, body));
               } else if (title != null && !prefaceOnly) {
                  out.add(this.article(slug + "-" + n, title, body));
               }

               n++;
               title = raw.substring(3).trim();
               body = new ArrayList<>();
               continue;
            }

            body.add(raw);
         }

         if (title == null && !body.isEmpty()) {
            out.add(this.article(slug + "-0", docTitle, body));
         } else if (title != null && !prefaceOnly) {
            out.add(this.article(slug + "-" + n, title, body));
         }
      }

      return out;
   }

   private void collectTable(String raw) {
      String l = raw.trim();
      if (l.startsWith("|") && !l.matches("\\|[\\s|:-]+\\|?")) {
         String[] cells = l.substring(1, l.endsWith("|") ? l.length() - 1 : l.length()).split("\\|");
         if (cells.length == 2) {
            this.tableRows.putIfAbsent(cells[0].trim().replace("★", "").trim(), cells[1].trim());
         }
      }
   }

   private WikiPage article(String key, String title, List<String> body) {
      WikiPage p = new WikiPage("article/" + key, "mechanics", title, Material.WRITABLE_BOOK);
      List<String> rendered = new ArrayList<>();
      for (String raw : body) {
         String l = this.render(raw, p);
         if (l != null) {
            rendered.add(l);
         }
      }

      // убрать пустые строки по краям
      while (!rendered.isEmpty() && rendered.get(0).isBlank()) {
         rendered.remove(0);
      }

      while (!rendered.isEmpty() && rendered.get(rendered.size() - 1).isBlank()) {
         rendered.remove(rendered.size() - 1);
      }

      int parts = Math.max(1, (rendered.size() + CARD_LINES - 1) / CARD_LINES);
      for (int i = 0; i < parts; i++) {
         List<String> chunk = rendered.subList(i * CARD_LINES, Math.min(rendered.size(), (i + 1) * CARD_LINES));
         p.card(Material.WRITABLE_BOOK, "§e" + title + (parts > 1 ? " §8(" + (i + 1) + "/" + parts + ")" : ""), chunk);
      }

      p.keys(title);
      return p;
   }

   /** Строка markdown → строка окна (цвета §); null — пропустить (разделитель таблицы). */
   private String render(String raw, WikiPage page) {
      String l = raw.replace("\t", "  ");
      String t = l.trim();
      if (t.matches("\\|[\\s|:-]+\\|?")) {
         return null;
      }

      Matcher m = LINK.matcher(l);
      StringBuilder sb = new StringBuilder();
      while (m.find()) {
         page.link(m.group(2), m.group(1));
         m.appendReplacement(sb, Matcher.quoteReplacement("§b" + m.group(2) + "§7"));
      }

      m.appendTail(sb);
      l = sb.toString();
      if (t.startsWith("### ")) {
         return "§e§l" + inline(t.substring(4));
      } else if (t.startsWith("|")) {
         String[] cells = t.substring(1, t.endsWith("|") ? t.length() - 1 : t.length()).split("\\|");
         List<String> c = new ArrayList<>();
         for (String x : cells) {
            c.add(inline(x.trim()));
         }

         return "§7" + String.join(" §8·§7 ", c);
      } else if (t.startsWith("- ")) {
         int indent = l.indexOf('-');
         return "§7" + " ".repeat(Math.max(0, indent)) + "• " + inline(t.substring(2));
      } else {
         return t.isEmpty() ? "" : "§7" + inline(l.stripTrailing());
      }
   }

   private static String inline(String s) {
      return s.replaceAll("\\*\\*([^*]+)\\*\\*", "§f$1§7").replaceAll("`([^`]+)`", "§b$1§7");
   }
}
