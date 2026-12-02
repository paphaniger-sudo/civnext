package dev.civnext.paper.wiki;

import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Screen;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/**
 * Внутриигровая вики (ТЗ spec-wiki.md, этап 2): индекс страниц, поиск, главная, списки разделов, окно страницы,
 * история «Назад», избранное (plugins/CivNext/wiki-favorites.yml) и «Поделиться».
 */
public final class WikiService implements org.bukkit.event.Listener {
   /** Раздел вики: id, название, значок. */
   public record Section(String id, String name, Material icon) {
   }

   public static final List<Section> SECTIONS = List.of(
      new Section("building", "Постройки", Material.BRICKS),
      new Section("wonder", "Чудеса света", Material.NETHER_STAR),
      new Section("gov", "Госстрои", Material.GOLDEN_HELMET),
      new Section("nation", "Нации", Material.WHITE_BANNER),
      new Section("talent", "Таланты", Material.EXPERIENCE_BOTTLE),
      new Section("religion", "Религии", Material.CANDLE),
      new Section("tech", "Технологии", Material.ENCHANTING_TABLE),
      new Section("biome", "Биомы и культура", Material.GRASS_BLOCK),
      new Section("trade", "Торговля", Material.EMERALD),
      new Section("mob", "Мобы", Material.ZOMBIE_HEAD),
      new Section("mechanics", "Механики", Material.WRITABLE_BOOK)
   );
   /** Постоянные адреса статей (кнопки «?» в окнах): ключ → название раздела «## …» в статьях. */
   static final Map<String, String> ARTICLE_ALIASES = Map.ofEntries(
      Map.entry("start", "Путь развития"),
      Map.entry("taxes-science", "Казна и налоги"),
      Map.entry("town-levels", "Уровни города"),
      Map.entry("town-upgrades", "Все улучшения города (`/t upgrade`)"),
      Map.entry("town-rights", "Права"),
      Map.entry("hammers", "Молоточки и стройка"),
      Map.entry("styles", "Стили построек"),
      Map.entry("relocate", "Перенос города"),
      Map.entry("culture", "Культура"),
      Map.entry("culture-levels", "Уровни культуры"),
      Map.entry("happiness", "Счастье"),
      Map.entry("biomes", "Баффы биомов (на каждый чанк культуры в час)"),
      Map.entry("governments", "Смена строя"),
      Map.entry("nations", "Как работает@02"),
      Map.entry("religion", "Как работает@04"),
      Map.entry("trade", "Как работает@06"),
      Map.entry("talents", "Как работает@07"),
      Map.entry("events", "Мировые события"),
      Map.entry("victory", "Победа")
   );
   private static final int PER_PAGE = 24;
   private static final int MAX_RESULTS = 30;
   private static final int MAX_HISTORY = 20;
   private static final int MAX_FAVS = 10;
   private static final long SHARE_COOLDOWN_MS = 10_000L;
   private final CivContext ctx;
   private final Map<String, WikiPage> pages = new LinkedHashMap<>();
   private final Map<String, String> aliases = new HashMap<>();
   private final Map<String, String> search = new HashMap<>();
   private final Map<UUID, Deque<String>> history = new HashMap<>();
   private final Map<UUID, List<String>> favs = new HashMap<>();
   private final Map<UUID, Long> shared = new HashMap<>();
   private final List<String> warnings = new ArrayList<>();
   private boolean favsLoaded;

   public WikiService(CivContext ctx) {
      this.ctx = ctx;
   }

   // ------------------------------------------------------------------ индекс

   /** Построить индекс из живых данных и статей; вызывать после загрузки данных. */
   public void load() {
      long t0 = System.nanoTime();
      this.pages.clear();
      this.aliases.clear();
      this.search.clear();
      this.warnings.clear();
      WikiArticles articles = new WikiArticles(this.ctx);
      List<WikiPage> arts = articles.load();
      try {
         this.pages.putAll(new WikiPages(this.ctx, articles).build());
      } catch (RuntimeException e) {
         this.ctx.plugin.getLogger().log(Level.SEVERE, "Вики: ошибка генерации справочных разделов", e);
         this.warnings.add("генерация разделов: " + e);
      }

      for (WikiPage a : arts) {
         this.pages.put(a.id, a);
      }

      for (Map.Entry<String, String> e : ARTICLE_ALIASES.entrySet()) {
         String[] v = e.getValue().split("@");
         for (WikiPage a : arts) {
            if (a.title.equals(v[0]) && (v.length == 1 || a.id.startsWith("article/" + v[1]))) {
               this.aliases.put("article/" + e.getKey(), a.id);
               break;
            }
         }

         if (!this.aliases.containsKey("article/" + e.getKey())) {
            this.warnings.add("нет статьи для article/" + e.getKey() + " («" + v[0] + "»)");
         }
      }

      for (WikiPage p : this.pages.values()) {
         this.search.put(p.id, p.searchText());
      }

      this.warnings.addAll(articles.warnings);
      this.warnings.addAll(this.brokenLinks());
      this.loadFavs();
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      this.ctx.plugin.getLogger().info("Вики: " + this.pages.size() + " страниц за " + ms + " мс" + (this.warnings.isEmpty() ? "" : ", предупреждений: " + this.warnings.size()));
      for (String w : this.warnings) {
         this.ctx.plugin.getLogger().warning("Вики: " + w);
      }
   }

   public int size() {
      return this.pages.size();
   }

   public List<String> warnings() {
      return List.copyOf(this.warnings);
   }

   public WikiPage page(String id) {
      if (id == null) {
         return null;
      }

      WikiPage p = this.pages.get(id);
      return p != null ? p : this.pages.get(this.aliases.get(id));
   }

   public List<WikiPage> section(String sec) {
      List<WikiPage> out = new ArrayList<>();
      for (WikiPage p : this.pages.values()) {
         if (p.section.equals(sec)) {
            out.add(p);
         }
      }

      return out;
   }

   public List<String> ids() {
      List<String> out = new ArrayList<>(this.pages.keySet());
      out.addAll(this.aliases.keySet());
      return out;
   }

   private List<String> brokenLinks() {
      List<String> out = new ArrayList<>();
      for (WikiPage p : this.pages.values()) {
         for (WikiPage.Link l : p.links) {
            if (this.page(l.pageId()) == null) {
               out.add("битая ссылка " + p.id + " → " + l.pageId());
            }
         }
      }

      return out;
   }

   /** Поиск: точное название → начало названия → вхождение в название → вхождение в ключи/текст. */
   public List<WikiPage> search(String query) {
      String q = WikiPage.norm(query).trim();
      if (q.length() < 2) {
         return List.of();
      }

      List<Object[]> hits = new ArrayList<>();
      int order = 0;
      for (WikiPage p : this.pages.values()) {
         String title = WikiPage.norm(p.title);
         int rank;
         if (title.equals(q) || p.id.equalsIgnoreCase(q)) {
            rank = 0;
         } else if (title.startsWith(q)) {
            rank = 1;
         } else if (title.contains(q)) {
            rank = 2;
         } else if (p.keywords.stream().anyMatch(k -> WikiPage.norm(k).contains(q))) {
            rank = 3;
         } else if (this.search.getOrDefault(p.id, "").contains(q)) {
            rank = 4;
         } else {
            continue;
         }

         hits.add(new Object[]{rank, order++, p});
      }

      hits.sort(Comparator.<Object[]>comparingInt(h -> (Integer)h[0]).thenComparingInt(h -> (Integer)h[1]));
      List<WikiPage> out = new ArrayList<>();
      for (Object[] h : hits) {
         out.add((WikiPage)h[2]);
      }

      return out;
   }

   // ------------------------------------------------------------------ навигация

   /** Переход по адресу: home, sec:&lt;раздел&gt;:&lt;страница&gt;, q:&lt;запрос&gt;, fav или id страницы. */
   public void go(Player p, String route) {
      Deque<String> h = this.history.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
      if (!route.equals(h.peekLast())) {
         h.addLast(route);
         while (h.size() > MAX_HISTORY) {
            h.removeFirst();
         }
      }

      this.render(p, route);
   }

   public void back(Player p) {
      Deque<String> h = this.history.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
      if (!h.isEmpty()) {
         h.removeLast();
      }

      String prev = h.peekLast();
      if (prev == null) {
         this.go(p, "home");
      } else {
         this.render(p, prev);
      }
   }

   /** История «Назад» живёт только до выхода игрока (ТЗ §4.4). */
   @org.bukkit.event.EventHandler
   public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
      this.history.remove(e.getPlayer().getUniqueId());
      this.shared.remove(e.getPlayer().getUniqueId());
   }

   private boolean canGoBack(Player p) {
      Deque<String> h = this.history.get(p.getUniqueId());
      return h != null && h.size() > 1;
   }

   private void render(Player p, String route) {
      if (route.equals("home")) {
         this.showHome(p);
      } else if (route.equals("fav")) {
         this.showFavs(p);
      } else if (route.startsWith("sec:")) {
         String[] a = route.split(":");
         this.showSection(p, a[1], a.length > 2 ? Integer.parseInt(a[2]) : 0);
      } else if (route.startsWith("q:")) {
         this.showSearch(p, route.substring(2));
      } else {
         this.showPage(p, route);
      }
   }

   /** Открыть страницу из «?», ссылки чата или команды. */
   public void open(Player p, String id) {
      this.go(p, id);
   }

   public void home(Player p) {
      this.go(p, "home");
   }

   /** /wiki &lt;запрос&gt;: одно совпадение по названию — сразу страница, иначе список. */
   public void query(Player p, String q) {
      List<WikiPage> r = this.search(q);
      String nq = WikiPage.norm(q).trim();
      List<WikiPage> exact = r.stream().filter(x -> WikiPage.norm(x.title).equals(nq)).toList();
      if (exact.size() == 1 || r.size() == 1) {
         this.go(p, (exact.size() == 1 ? exact.get(0) : r.get(0)).id);
      } else {
         this.go(p, "q:" + q.trim());
      }
   }

   private void nav(Screen s, Player p, boolean homeButton) {
      if (homeButton) {
         s.button(Material.KNOWLEDGE_BOOK, "§fГлавная", "§7Главная вики", this::home);
      }

      if (this.canGoBack(p)) {
         s.back("Назад", this::back);
      } else {
         s.exit("Закрыть", null);
      }
   }

   /** id страницы постройки или чуда. */
   public static String buildingPage(String structureId) {
      return WikiPages.buildingId(structureId);
   }

   /** Кнопка «? Вики» в рабочем окне (ТЗ §3.1): страница, статья или раздел (sec:&lt;раздел&gt;:0). Нет страницы — нет кнопки. */
   public Screen help(Screen s, String route) {
      String title;
      if (route.startsWith("sec:")) {
         title = this.sectionName(route.split(":")[1]);
      } else {
         WikiPage pg = this.page(route);
         if (pg == null) {
            return s;
         }

         title = pg.title.replaceAll("§.", "");
      }

      return s.button(Material.KNOWLEDGE_BOOK, "§b? Вики", "§7Открыть в вики: §f" + title, p -> this.open(p, route));
   }
   // ------------------------------------------------------------------ окна

   private void showHome(Player p) {
      Screen s = new Screen("§6Вики CivNext").icon(Material.KNOWLEDGE_BOOK).columns(3).width(420);
      s.text("§7Справочник по всем постройкам, строям, нациям, технологиям, биомам, торговле и мобам.", "§7Числа — из текущих настроек сервера.");
      List<String> near = this.nearby(p);
      if (!near.isEmpty()) {
         s.card(Material.COMPASS, "§eРядом с вами", near);
      }

      List<String> f = this.favs(p);
      List<String> fl = new ArrayList<>();
      for (String id : f) {
         WikiPage pg = this.page(id);
         if (pg != null) {
            fl.add("§f★ " + pg.title);
         }
      }

      s.card(Material.NETHER_STAR, "§eИзбранное", fl.isEmpty() ? List.of("§7Отмечайте страницы ★ — они появятся здесь.") : fl);
      s.field("q", "Поиск (от 2 букв)", "", 40);
      s.submit(Material.SPYGLASS, "§aНайти", "§7Название, id или слово из текста", (pl, a) -> {
         String q = a.text("q");
         if (q.length() < 2) {
            Msg.err(pl, "Запрос — от 2 символов.");
            this.render(pl, "home");
         } else {
            this.query(pl, q);
         }
      });
      for (Section sec : SECTIONS) {
         int n = this.section(sec.id()).size();
         s.button(sec.icon(), "§f" + sec.name() + " §8(" + n + ")", null, pl -> this.go(pl, "sec:" + sec.id() + ":0"));
      }

      if (!f.isEmpty()) {
         s.button(Material.NETHER_STAR, "§eИзбранное §8(" + f.size() + ")", null, pl -> this.go(pl, "fav"));
      }

      String biome = this.biomeUnder(p);
      if (biome != null && this.page("biome/" + biome) != null) {
         s.button(Material.GRASS_BLOCK, "§fБиом: " + WikiPages.biomeTitle(biome), "§7Биом под ногами", pl -> this.go(pl, "biome/" + biome));
      }

      this.nav(s, p, false);
      s.show(p);
   }

   private String biomeUnder(Player p) {
      try {
         org.bukkit.Location l = p.getLocation();
         return this.ctx.biomeCache.biomeAt(l.getWorld(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
      } catch (RuntimeException e) {
         return null;
      }
   }

   private List<String> nearby(Player p) {
      List<String> out = new ArrayList<>();
      String b = this.biomeUnder(p);
      if (b != null) {
         out.add("§7Биом: §f" + WikiPages.biomeTitle(b));
         List<String> mobs = new ArrayList<>();
         this.ctx.mobs.candidates(b, false).keySet().forEach(m -> mobs.add(m.name().replaceAll("§.", "")));
         if (!mobs.isEmpty()) {
            out.add("§7Мобы: §f" + String.join(", ", mobs));
         }
      }

      Town t = this.ctx.civ.townAt(p.getLocation().getBlock());
      if (t != null) {
         out.add("§7Земля города §f" + t.name());
      }

      return out;
   }

   private void showSection(Player p, String sec, int pageNo) {
      Section info = SECTIONS.stream().filter(x -> x.id().equals(sec)).findFirst().orElse(null);
      if (info == null) {
         this.showHome(p);
         return;
      }

      List<WikiPage> all = this.section(sec);
      int pagesTotal = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
      int n = Math.max(0, Math.min(pageNo, pagesTotal - 1));
      Screen s = new Screen("§6Вики: " + info.name() + (pagesTotal > 1 ? " §8(" + (n + 1) + "/" + pagesTotal + ")" : "")).icon(info.icon()).columns(3).width(420);
      for (WikiPage pg : all.subList(n * PER_PAGE, Math.min(all.size(), (n + 1) * PER_PAGE))) {
         String label = pg.listLabel != null ? pg.listLabel : pg.title;
         s.button(pg.icon, "§f" + label, pg.listHint.isEmpty() ? null : "§7" + pg.listHint, pl -> this.go(pl, pg.id));
      }

      if (n > 0) {
         s.button(Material.ARROW, "§e← Предыдущая", null, pl -> this.go(pl, "sec:" + sec + ":" + (n - 1)));
      }

      if (n + 1 < pagesTotal) {
         s.button(Material.ARROW, "§eСледующая →", null, pl -> this.go(pl, "sec:" + sec + ":" + (n + 1)));
      }

      this.nav(s, p, true);
      s.show(p);
   }

   private void showSearch(Player p, String q) {
      List<WikiPage> r = this.search(q);
      Screen s = new Screen("§6Вики: поиск «" + q + "»").icon(Material.SPYGLASS).columns(2).width(400);
      if (r.isEmpty()) {
         s.text(WikiPage.norm(q).trim().length() < 2 ? "§cЗапрос — от 2 символов." : "§7Ничего не найдено. Попробуйте другое слово.");
      } else if (r.size() > MAX_RESULTS) {
         s.text("§7Найдено " + r.size() + " — показаны первые " + MAX_RESULTS + ". Уточните запрос.");
      } else {
         s.text("§7Найдено: §f" + r.size());
      }

      s.field("q", "Новый поиск", q, 40);
      s.submit(Material.SPYGLASS, "§aНайти", null, (pl, a) -> {
         if (a.text("q").length() >= 2) {
            this.query(pl, a.text("q"));
         } else {
            this.render(pl, "q:" + q);
         }
      });
      for (WikiPage pg : r.subList(0, Math.min(MAX_RESULTS, r.size()))) {
         s.button(pg.icon, "§f" + pg.title, "§7" + this.sectionName(pg.section), pl -> this.go(pl, pg.id));
      }

      this.nav(s, p, true);
      s.show(p);
   }

   String sectionName(String id) {
      return SECTIONS.stream().filter(x -> x.id().equals(id)).map(Section::name).findFirst().orElse(id);
   }

   private void showFavs(Player p) {
      Screen s = new Screen("§6Вики: избранное").icon(Material.NETHER_STAR).columns(2).width(400);
      List<String> f = this.favs(p);
      if (f.isEmpty()) {
         s.text("§7Пусто. Отмечайте страницы кнопкой ★.");
      }

      for (String id : List.copyOf(f)) {
         WikiPage pg = this.page(id);
         if (pg != null) {
            s.button(pg.icon, "§f★ " + pg.title, "§7" + this.sectionName(pg.section), pl -> this.go(pl, pg.id));
         }
      }

      this.nav(s, p, true);
      s.show(p);
   }

   private void showPage(Player p, String id) {
      WikiPage pg = this.page(id);
      if (pg == null) {
         // устаревшая ссылка или избранное после удаления сущности
         if (this.favs(p).remove(id)) {
            this.saveFavs();
         }

         Msg.err(p, "Страница больше не существует: " + id);
         String q = id.contains("/") ? id.substring(id.lastIndexOf('/') + 1) : id;
         this.render(p, "q:" + q);
         return;
      }

      Screen s = new Screen("§6" + pg.title).icon(pg.icon).columns(2).width(400);
      if (pg.personal != null) {
         List<String> mine;
         try {
            mine = pg.personal.apply(p, this.ctx);
         } catch (RuntimeException e) {
            this.ctx.plugin.getLogger().log(Level.WARNING, "Вики: личные пометки " + pg.id, e);
            mine = List.of("§8Личные пометки недоступны.");
         }

         if (mine != null && !mine.isEmpty()) {
            s.card(Material.PLAYER_HEAD, "§aДля вас", mine);
         }
      }

      for (WikiPage.Card c : pg.cards) {
         s.card(c.icon(), c.title(), c.lines());
      }

      s.text("§8" + this.sectionName(pg.section) + " · " + pg.id);
      for (WikiPage.Action a : pg.actions) {
         s.button(a.icon(), a.label(), null, pl -> {
            try {
               a.run().accept(pl);
            } catch (Msg.Fail f) {
               Msg.err(pl, f.getMessage());
            }
         });
      }

      for (WikiPage.Link l : pg.links) {
         WikiPage to = this.page(l.pageId());
         if (to != null) {
            s.button(to.icon, "§b→ §f" + l.label(), "§7" + this.sectionName(to.section), pl -> this.go(pl, to.id));
         }
      }

      boolean fav = this.favs(p).contains(pg.id);
      s.button(Material.NETHER_STAR, fav ? "§e★ Убрать из избранного" : "§7☆ В избранное", null, pl -> {
         this.toggleFav(pl, pg.id);
         this.render(pl, pg.id);
      });
      s.button(Material.PAPER, "§fПоделиться", "§7Ссылка в чат — себе (можно переслать)", pl -> this.share(pl, pg, false));
      s.button(Material.BELL, "§fВ общий чат", "§7Ссылка для всех (раз в 10 с)", pl -> this.share(pl, pg, true));
      this.nav(s, p, true);
      s.show(p);
   }

   // ------------------------------------------------------------------ поделиться

   public Component linkComponent(WikiPage pg) {
      return Component.text("[Вики: " + pg.title.replaceAll("§.", "") + "]", net.kyori.adventure.text.format.NamedTextColor.AQUA)
         .clickEvent(ClickEvent.runCommand("/wiki page " + pg.id))
         .hoverEvent(HoverEvent.showText(Component.text("Открыть страницу вики")));
   }

   private void share(Player p, WikiPage pg, boolean global) {
      if (!global) {
         p.sendMessage(Component.text("Вики: ", net.kyori.adventure.text.format.NamedTextColor.GRAY).append(this.linkComponent(pg)));
         return;
      }

      long now = System.currentTimeMillis();
      Long last = this.shared.get(p.getUniqueId());
      if (last != null && now - last < SHARE_COOLDOWN_MS) {
         Msg.err(p, "Подождите " + Msg.duration(SHARE_COOLDOWN_MS - (now - last)) + " перед следующей ссылкой в общий чат.");
         return;
      }

      this.shared.put(p.getUniqueId(), now);
      Bukkit.broadcast(LegacyComponentSerializer.legacySection().deserialize("§7" + p.getName() + ": ").append(this.linkComponent(pg)));
   }

   // ------------------------------------------------------------------ избранное

   private File favFile() {
      return new File(this.ctx.plugin.getDataFolder(), "wiki-favorites.yml");
   }

   private void loadFavs() {
      if (this.favsLoaded) {
         return;
      }

      this.favsLoaded = true;
      File f = this.favFile();
      if (!f.isFile()) {
         return;
      }

      YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
      for (String k : y.getKeys(false)) {
         try {
            this.favs.put(UUID.fromString(k), new ArrayList<>(y.getStringList(k)));
         } catch (IllegalArgumentException e) {
            this.ctx.plugin.getLogger().warning("Вики: неверный UUID в wiki-favorites.yml: " + k);
         }
      }
   }

   private void saveFavs() {
      YamlConfiguration y = new YamlConfiguration();
      this.favs.forEach((u, l) -> {
         if (!l.isEmpty()) {
            y.set(u.toString(), l);
         }
      });
      try {
         y.save(this.favFile());
      } catch (IOException e) {
         this.ctx.plugin.getLogger().log(Level.WARNING, "Вики: не удалось сохранить избранное", e);
      }
   }

   public List<String> favs(Player p) {
      return this.favs.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
   }

   public void toggleFav(Player p, String id) {
      List<String> f = this.favs(p);
      if (f.remove(id)) {
         Msg.info(p, "Убрано из избранного.");
      } else if (f.size() >= MAX_FAVS) {
         Msg.err(p, "В избранном уже " + MAX_FAVS + " страниц — уберите что-нибудь.");
         return;
      } else {
         f.add(id);
         Msg.info(p, "Добавлено в избранное ★");
      }

      this.saveFavs();
   }

   // ------------------------------------------------------------------ автотест полноты

   /** /cvdev wiki check: у каждой сущности есть страница, ссылки целы, числа совпадают с конфигом. */
   public List<String> check() {
      List<String> bad = new ArrayList<>(this.brokenLinks());
      for (var d : this.ctx.catalog.values()) {
         if (!dev.civnext.paper.civ.BuildRules.REMOVED.contains(d.id()) && dev.civnext.paper.civ.BuildRules.inCatalog(d.id())
            && this.page(WikiPages.buildingId(d.id())) == null) {
            bad.add("нет страницы постройки " + d.id());
         }
      }

      for (String id : dev.civnext.paper.civ.BuildRules.REMOVED) {
         if (this.page(WikiPages.buildingId(id)) != null) {
            bad.add("убранная постройка в вики: " + id);
         }
      }

      for (var g : dev.civnext.core.civ.Government.ALL) {
         if (this.page("gov/" + g.id()) == null) {
            bad.add("нет страницы строя " + g.id());
         }
      }

      for (String id : dev.civnext.paper.civ.NationService.ALL.keySet()) {
         if (this.page("nation/" + id) == null) {
            bad.add("нет страницы нации " + id);
         }
      }

      for (int lv = 1; lv <= dev.civnext.paper.civ.TalentService.LEVELS; lv++) {
         if (this.page("talent/" + lv) == null) {
            bad.add("нет страницы талантов " + lv);
         }
      }

      for (String id : dev.civnext.paper.civ.ReligionService.ALL.keySet()) {
         if (this.page("religion/" + id) == null) {
            bad.add("нет страницы религии " + id);
         }
      }

      for (var t : this.ctx.research.tree().all()) {
         if (this.page("tech/" + t.id()) == null) {
            bad.add("нет страницы технологии " + t.id());
         }
      }

      for (String b : this.ctx.biomes.biomes()) {
         if (this.page("biome/" + b) == null) {
            bad.add("нет страницы биома " + b);
         }
      }

      for (String r : dev.civnext.paper.civ.TradeService.RES.keySet()) {
         if (this.page("trade/res/" + r) == null) {
            bad.add("нет страницы ресурса " + r);
         }
      }

      for (String b : dev.civnext.paper.civ.TradeService.BUFFS.keySet()) {
         if (this.page("trade/buff/" + b) == null) {
            bad.add("нет страницы баффа " + b);
         }
      }

      for (String m : this.ctx.mobs.all().keySet()) {
         if (this.page("mob/" + m) == null) {
            bad.add("нет страницы моба " + m);
         }
      }

      for (String k : ARTICLE_ALIASES.keySet()) {
         if (this.page("article/" + k) == null) {
            bad.add("нет статьи article/" + k);
         }
      }

      // сверка чисел: цена и содержание построек, предел налога строя
      for (var d : this.ctx.catalog.values()) {
         WikiPage pg = this.page(WikiPages.buildingId(d.id()));
         var st = this.ctx.stats(d.id());
         if (pg != null && st != null && !this.search.getOrDefault(pg.id, "").contains(WikiPage.norm(Msg.coins(st.cost())))) {
            bad.add("цена " + d.id() + " не совпадает с конфигом (" + Msg.coins(st.cost()) + ")");
         }
      }

      for (var g : dev.civnext.core.civ.Government.ALL) {
         WikiPage pg = this.page("gov/" + g.id());
         if (pg != null && !this.search.getOrDefault(pg.id, "").contains("предел налога " + Math.round(g.maxTax() * 100.0) + "%")) {
            bad.add("предел налога строя " + g.id() + " не совпадает с конфигом");
         }
      }

      for (WikiPage pg : this.pages.values()) {
         if (pg.cards.isEmpty()) {
            bad.add("пустая страница " + pg.id);
         }
      }

      return bad;
   }
}
