package dev.civnext.paper.wiki;

import dev.civnext.paper.CivContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Страница внутриигровой вики (ТЗ spec-wiki.md, §4.1). Строится из живых данных плагина при запуске / {@code /wiki reload};
 * личные пометки ({@link #personal}) считаются при показе.
 */
public final class WikiPage {
   /** Карточка страницы: заголовок, значок и строки (в диалоге без ресурспака видны 2 первые строки). */
   public record Card(Material icon, String title, List<String> lines) {
   }

   /** Ссылка на другую страницу (кнопка «→ …»). */
   public record Link(String label, String pageId) {
   }

   /** Обратное действие: «Построить», «Открыть окно строя» и т. п. */
   public record Action(Material icon, String label, Consumer<Player> run) {
   }

   public final String id;
   public final String section;
   public final String title;
   public final Material icon;
   public final List<Card> cards = new ArrayList<>();
   public final List<Link> links = new ArrayList<>();
   public final List<Action> actions = new ArrayList<>();
   public final Set<String> keywords = new LinkedHashSet<>();
   /** Личные пометки для игрока (могут быть null). */
   public BiFunction<Player, CivContext, List<String>> personal;
   /** Подпись в списках раздела (по умолчанию — название). */
   public String listLabel;
   /** Подсказка в списках раздела. */
   public String listHint = "";

   public WikiPage(String id, String section, String title, Material icon) {
      this.id = id;
      this.section = section;
      this.title = title;
      this.icon = icon == null ? Material.BOOK : icon;
   }

   public WikiPage card(Material icon, String title, List<String> lines) {
      if (lines != null && !lines.isEmpty()) {
         this.cards.add(new Card(icon == null ? this.icon : icon, title, List.copyOf(lines)));
      }

      return this;
   }

   public WikiPage link(String label, String pageId) {
      if (pageId != null && this.links.stream().noneMatch(l -> l.pageId().equals(pageId))) {
         this.links.add(new Link(label, pageId));
      }

      return this;
   }

   public WikiPage action(Material icon, String label, Consumer<Player> run) {
      this.actions.add(new Action(icon, label, run));
      return this;
   }

   public WikiPage keys(String... k) {
      for (String s : k) {
         if (s != null && !s.isBlank()) {
            this.keywords.add(s);
         }
      }

      return this;
   }

   /** Нормализация для поиска: без цветов, нижний регистр, «ё» → «е». */
   public static String norm(String s) {
      return s == null ? "" : s.replaceAll("§.", "").toLowerCase(Locale.ROOT).replace('ё', 'е');
   }

   /** Текст страницы для поиска: название, ключи, строки карточек. */
   public String searchText() {
      StringBuilder sb = new StringBuilder(norm(this.title));
      for (String k : this.keywords) {
         sb.append('\n').append(norm(k));
      }

      for (Card c : this.cards) {
         sb.append('\n').append(norm(c.title()));
         for (String l : c.lines()) {
            sb.append('\n').append(norm(l));
         }
      }

      return sb.toString();
   }
}
