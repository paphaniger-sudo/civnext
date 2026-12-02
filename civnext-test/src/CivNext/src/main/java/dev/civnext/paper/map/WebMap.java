package dev.civnext.paper.map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.civnext.core.civ.Civilization;
import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/**
 * Веб-карта в браузере — один в один клиент Dynmap 2.5 (как civ-map-alcor.vimeworld.com), который раздаёт
 * встроенный HTTP-сервер CivNext: /up/configuration, /up/world/&lt;мир&gt;/&lt;время&gt; (игроки, погода, обновления
 * плиток и маркеров), /tiles/... (плитки {@link MapRenderer}), /tiles/_markers_/marker_&lt;мир&gt;.json ({@link DynmapMarkers}).
 * Плагин Dynmap не нужен. Файлы веб-клиента — Dynmap (Apache-2.0), см. webmap/LICENSE-dynmap.txt.
 */
public final class WebMap {
   private static final String CLIENT_VERSION = "2.5-CivNext";
   private static final Pattern TILE = Pattern.compile("^[^/]+/[^/]+/-?\\d+_-?\\d+/(z+_)?-?\\d+_-?\\d+\\.png$");
   private static final long EVENT_TTL = 90000L;
   private final CivContext ctx;
   private final MapRenderer renderer;
   private final DynmapMarkers markers;
   private HttpServer server;
   private ExecutorService markerExec;
   private int port;
   private final Map<String, byte[]> resources = new ConcurrentHashMap<>();
   private final ConcurrentLinkedDeque<Event> events = new ConcurrentLinkedDeque<>();
   private final Map<String, String> markerFiles = new ConcurrentHashMap<>();
   private final Map<String, Map<String, DynmapMarkers.Obj>> markerState = new ConcurrentHashMap<>();
   private final Map<String, WorldState> worldState = new ConcurrentHashMap<>();
   private final Map<String, Object[]> footprints = new HashMap<>();
   private volatile String configuration = "{}";
   private volatile int confighash;

   private record Event(String world, long ts, String json) {
   }

   private record WorldState(String players, boolean storm, boolean thunder, long time, int count) {
   }

   public WebMap(CivContext ctx) {
      this.ctx = ctx;
      this.renderer = new MapRenderer(ctx, this);
      this.markers = new DynmapMarkers(ctx);
   }

   public int port() {
      return this.port;
   }

   public boolean running() {
      return this.server != null;
   }

   public MapRenderer renderer() {
      return this.renderer;
   }

   /** Ссылка на карту для чата. */
   public String link() {
      return "http://" + this.ctx.plugin.getConfig().getString("webmap.public-host", "localhost") + ":" + this.port + "/";
   }

   public void start() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      this.port = cfg.getInt("webmap.port", 8123);
      String bind = cfg.getString("webmap.bind", "127.0.0.1");

      try {
         this.server = HttpServer.create(new InetSocketAddress(bind, this.port), 0);
         this.server.createContext("/", this::handle);
         this.server.setExecutor(Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "CivNext-WebMap");
            t.setDaemon(true);
            return t;
         }));
         this.server.start();
      } catch (IOException | RuntimeException e) {
         this.ctx.plugin.getLogger().warning("Веб-карта не запущена (порт " + this.port + "): " + e.getMessage());
         this.server = null;
      }

      // ресурспак интерфейса раздаётся этим же сервером — даже если сама карта выключена
      if (!cfg.getBoolean("webmap.enabled", true)) {
         return;
      }

      this.markerExec = Executors.newSingleThreadExecutor(r -> {
         Thread t = new Thread(r, "CivNext-WebMap-Markers");
         t.setDaemon(true);
         return t;
      });
      this.renderer.start();
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::refreshWorlds, 20L, 20L);
      long markerTicks = 20L * Math.max(2, cfg.getInt("webmap.markers-refresh-seconds", 10));
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::refreshMarkers, 40L, markerTicks);
      this.buildConfiguration();
      if (this.server != null) {
         this.ctx.plugin.getLogger().info("Веб-карта: http://" + (bind.equals("0.0.0.0") ? "localhost" : bind) + ":" + this.port + "/");
      }
   }

   public void stop() {
      if (this.server != null) {
         this.server.stop(0);
      }

      this.server = null;
      if (this.markerExec != null) {
         this.markerExec.shutdownNow();
      }

      if (this.ctx.plugin.getConfig().getBoolean("webmap.enabled", true)) {
         this.renderer.stop();
      }
   }

   private boolean mapEnabled() {
      return this.markerExec != null;
   }

   // ------------------------------------------------------------------ состояние для клиента

   /** Поток рендера: плитка записана — клиенты подтянут её по событию «tile». */
   void tileWritten(String world, String name) {
      StringBuilder sb = new StringBuilder(96);
      long ts = System.currentTimeMillis();
      sb.append("{\"type\":\"tile\",\"name\":");
      Json.quote(sb, name);
      sb.append(",\"timestamp\":").append(ts).append('}');
      this.events.add(new Event(world, ts, sb.toString()));
      this.trimEvents();
   }

   private void trimEvents() {
      long cut = System.currentTimeMillis() - EVENT_TTL;

      while (true) {
         Event e = this.events.peekFirst();
         if (e == null || e.ts >= cut && this.events.size() < 20000) {
            return;
         }

         this.events.pollFirst();
      }
   }

   /** Раз в секунду (главный поток): игроки, погода, время суток. */
   private void refreshWorlds() {
      boolean show = this.ctx.plugin.getConfig().getBoolean("webmap.show-players", false);
      int online = Bukkit.getOnlinePlayers().size();

      for (String wn : this.renderer.worlds()) {
         World w = Bukkit.getWorld(wn);
         if (w == null) {
            continue;
         }

         Json j = new Json(512);
         j.arr();
         if (show) {
            for (Player p : Bukkit.getOnlinePlayers()) {
               if (p.getGameMode() != GameMode.SPECTATOR && p.getWorld() == w) {
                  Location l = p.getLocation();
                  var max = p.getAttribute(Attribute.MAX_HEALTH);
                  j.obj()
                     .key("world").str(wn)
                     .key("armor").num(p.getAttribute(Attribute.ARMOR) == null ? 0 : Math.round(p.getAttribute(Attribute.ARMOR).getValue()))
                     .key("name").str(p.getName())
                     .key("x").num(l.getX())
                     .key("y").num(l.getY())
                     .key("z").num(l.getZ())
                     .key("health").num(Math.round(p.getHealth() * 20.0 / (max == null ? 20.0 : max.getValue())))
                     .key("sort").num(0)
                     .key("type").str("player")
                     .key("account").str(p.getName())
                     .end();
               }
            }
         }

         j.end();
         this.worldState.put(wn, new WorldState(j.toString(), w.hasStorm(), w.isThundering(), w.getTime(), online));
      }

      this.trimEvents();
   }

   /** Главный поток собирает города и постройки; JSON и разница — в фоне. */
   private void refreshMarkers() {
      List<DynmapMarkers.Snapshot> snaps = this.markers.collect(this.renderer.worlds());
      this.queueChangedFootprints();
      this.buildConfiguration();
      this.markerExec.execute(() -> {
         for (DynmapMarkers.Snapshot s : snaps) {
            try {
               long ts = System.currentTimeMillis();
               DynmapMarkers.Built b = this.markers.build(s, ts);
               Map<String, DynmapMarkers.Obj> before = this.markerState.get(s.world());
               if (before != null) {
                  for (String json : DynmapMarkers.diff(before, b.objects(), ts)) {
                     this.events.add(new Event(s.world(), ts, json));
                  }
               }

               this.markerState.put(s.world(), b.objects());
               this.markerFiles.put(s.world(), b.file());
            } catch (RuntimeException e) {
               this.ctx.plugin.getLogger().warning("Веб-карта: маркеры " + s.world() + ": " + e);
            }
         }
      });
   }

   /** Появилась/исчезла постройка или идёт стройка — перерисовать её участок. */
   private void queueChangedFootprints() {
      Map<String, Object[]> now = new HashMap<>();

      for (Object[] f : this.markers.footprints()) {
         now.put((String)f[0], f);
      }

      for (Map.Entry<String, Object[]> e : now.entrySet()) {
         Object[] was = this.footprints.get(e.getKey());
         if (was == null || !java.util.Arrays.equals(was, e.getValue())) {
            this.queueArea(e.getValue(), 1);
            if (was != null) {
               this.queueArea(was, 1);
            }
         }
      }

      for (Map.Entry<String, Object[]> e : this.footprints.entrySet()) {
         if (!now.containsKey(e.getKey())) {
            this.queueArea(e.getValue(), 1);
         }
      }

      this.footprints.clear();
      this.footprints.putAll(now);

      for (Object[] j : this.markers.activeJobs()) {
         this.queueArea(j, 0);
      }
   }

   private void queueArea(Object[] f, int from) {
      this.renderer.queueArea((String)f[from], (Integer)f[from + 1], (Integer)f[from + 2], (Integer)f[from + 3], (Integer)f[from + 4]);
   }

   private void buildConfiguration() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      String map = this.renderer.mapName();
      Json j = new Json(4096);
      j.obj();
      j.key("updaterate").num(cfg.getInt("webmap.update-rate-ms", 2000));
      j.key("chatlengthlimit").num(256);
      j.key("components").arr();
      j.obj()
         .key("type").str("markers")
         .key("showlabel").bool(false)
         .key("enablesigns").bool(false)
         .key("default-sign-set").str("markers")
         .key("showspawn").bool(true)
         .key("spawnicon").str("world")
         .key("spawnlabel").str("Спавн")
         .key("showworldborder").bool(true)
         .key("showofflineplayers").bool(false)
         .key("offlinelabel").str("Оффлайн")
         .key("offlineicon").str("offlineuser")
         .key("offlinehidebydefault").bool(true)
         .key("offlineminzoom").num(0)
         .key("maxofflinetime").num(30)
         .key("showspawnbeds").bool(false)
         .key("spawnbedlabel").str("Spawn Beds")
         .key("spawnbedicon").str("bed")
         .key("spawnbedhidebydefault").bool(true)
         .key("spawnbedminzoom").num(0)
         .key("spawnbedformat").str("%name%'s bed")
         .end();
      j.obj().key("type").str("link").end();
      j.obj().key("type").str("coord").key("label").str("Координаты").key("hidey").bool(true).key("show-mcr").bool(false).end();
      String logo = cfg.getString("webmap.logo.text", "");
      String logoImg = cfg.getString("webmap.logo.image", "");
      if (!logo.isEmpty() || !logoImg.isEmpty()) {
         j.obj()
            .key("type").str("logo")
            .key("text").str(logo)
            .key("linkurl").str(cfg.getString("webmap.logo.link", ""))
            .key("position").str("bottom-right")
            .key("logourl").str(logoImg)
            .end();
      }

      j.end();
      j.key("worlds").arr();

      for (String wn : this.renderer.worlds()) {
         World w = Bukkit.getWorld(wn);
         if (w == null) {
            continue;
         }

         Location sp = w.getSpawnLocation();
         j.obj()
            .key("sealevel").num(w.getSeaLevel())
            .key("protected").bool(false)
            .key("extrazoomout").num(2)
            .key("center").obj().key("x").num(sp.getBlockX()).key("y").num(sp.getBlockY()).key("z").num(sp.getBlockZ()).end()
            .key("name").str(wn)
            .key("title").str(cfg.getString("webmap.world-title", "Основной мир"))
            .key("worldheight").num(w.getMaxHeight());
         j.key("maps").arr().obj()
            .key("inclination").num(90)
            .key("nightandday").bool(false)
            .key("image-format").str("png")
            .key("shader").str("stdtexture")
            .key("compassview").str("S")
            .key("prefix").str(map)
            .key("icon").nul()
            .key("scale").num(4)
            .key("azimuth").num(270)
            .key("type").str("HDMapType")
            .key("title").str(map)
            .key("lighting").str("shadows")
            .key("backgroundday").nul()
            .key("bigmap").bool(true)
            .key("maptoworld").arr().num(0.25).raw("-1.5308084989341915E-17").num(0).num(0).num(0).num(1).raw("-1.5308084989341915E-17").num(-0.25).num(0).end()
            .key("protected").bool(false)
            .key("background").nul()
            .key("mapzoomout").num(TileStore.ZOOMOUT)
            .key("boostzoom").num(0)
            .key("name").str(map)
            .key("backgroundnight").nul()
            .key("perspective").str("iso_S_90_lowres")
            .key("mapzoomin").num(1)
            .key("worldtomap").arr().num(4).num(0).raw("-2.4492935982947064E-16").raw("-2.4492935982947064E-16").num(0).num(-4).num(0).num(1).num(0).end()
            .end().end();
         j.end();
      }

      j.end();
      String first = this.renderer.worlds().isEmpty() ? "world" : this.renderer.worlds().iterator().next();
      String body = j.toString();
      int hash = (body + cfg.getString("webmap.title", "CivNext")).hashCode();
      j.key("confighash").num(hash);
      j.key("spammessage").str("You may only chat once every %interval% seconds.");
      j.key("defaultmap").str(map);
      j.key("msg-chatrequireslogin").str("Для чата необходимо авторизироваться");
      j.key("msg-hiddennamejoin").str("Player joined");
      j.key("title").str(cfg.getString("webmap.title", "CivNext"));
      j.key("grayplayerswhenhidden").bool(true);
      j.key("quitmessage").str("%playername% вышел");
      j.key("defaultzoom").num(cfg.getInt("webmap.default-zoom", 0));
      j.key("allowwebchat").bool(false);
      j.key("sidebaropened").str("false");
      j.key("webchat-interval").num(5);
      j.key("msg-chatnotallowed").str("Вы не можете посылать сообщения");
      j.key("loggedin").bool(false);
      j.key("coreversion").str(CLIENT_VERSION);
      j.key("joinmessage").str("%playername% подключился");
      j.key("webchat-requires-login").bool(false);
      j.key("showlayercontrol").str("true");
      j.key("login-enabled").bool(false);
      j.key("maxcount").num(Bukkit.getMaxPlayers());
      j.key("dynmapversion").str(CLIENT_VERSION);
      j.key("msg-maptypes").str("Типы карт");
      j.key("cyrillic").bool(true);
      j.key("msg-hiddennamequit").str("Player quit");
      j.key("msg-players").str("Игроки");
      j.key("webprefix").str("[WEB] ");
      j.key("showplayerfacesinmenu").bool(true);
      j.key("defaultworld").str(first);
      j.end();
      this.confighash = hash;
      this.configuration = j.toString();
   }

   private String update(String world, long since) {
      long now = System.currentTimeMillis();
      WorldState st = this.worldState.getOrDefault(world, new WorldState("[]", false, false, 6000L, Bukkit.getOnlinePlayers().size()));
      StringBuilder sb = new StringBuilder(1024);
      sb.append("{\"currentcount\":").append(st.count);
      sb.append(",\"hasStorm\":").append(st.storm);
      sb.append(",\"players\":").append(st.players);
      sb.append(",\"isThundering\":").append(st.thunder);
      sb.append(",\"confighash\":").append(this.confighash);
      sb.append(",\"servertime\":").append(st.time);
      sb.append(",\"updates\":[");
      boolean first = true;
      if (since > 0L) {
         for (Event e : this.events) {
            if (e.ts >= since && e.world.equals(world)) {
               if (!first) {
                  sb.append(',');
               }

               first = false;
               sb.append(e.json);
            }
         }
      }

      sb.append("],\"timestamp\":").append(now).append('}');
      return sb.toString();
   }

   // ------------------------------------------------------------------ HTTP

   private void handle(HttpExchange ex) throws IOException {
      try {
         String path = ex.getRequestURI().getPath();
         if (path.equals("/civnext-ui.zip")) {
            send(ex, 200, "application/zip", this.ctx.uiPack.zip(), 60);
         } else if (path.equals("/mod") || path.startsWith("/mod/")) {
            // мод древа технологий: страница с инструкцией и jar-файлы из plugins/CivNext/mod
            dev.civnext.paper.gui.TreeModService.WebFile f = this.ctx.treeMod.web(path);
            send(ex, 200, f == null ? "text/plain" : f.type(), f == null ? null : f.body(), 0);
         } else if (!this.mapEnabled()) {
            send(ex, 404, "text/plain; charset=utf-8", "Веб-карта выключена (webmap.enabled)".getBytes(StandardCharsets.UTF_8), 0);
         } else if (path.equals("/") || path.equals("/index.html")) {
            byte[] page = this.resource("web/index.html");
            String html = new String(page == null ? new byte[0] : page, StandardCharsets.UTF_8).replace("${project.version}-${BUILD_NUMBER}", CLIENT_VERSION);
            send(ex, 200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8), 0);
         } else if (path.equals("/version.js")) {
            send(ex, 200, "application/javascript; charset=utf-8", ("var dynmapversion = \"" + CLIENT_VERSION + "\";\n").getBytes(StandardCharsets.UTF_8), 0);
         } else if (path.equals("/standalone/config.js")) {
            String js = "var config = {\n url : {\n  configuration: 'up/configuration',\n  update: 'up/world/{world}/{timestamp}',\n  sendmessage: 'up/sendmessage',\n  login: 'up/login',\n  register: 'up/register',\n  tiles: 'tiles/',\n  markers: 'tiles/'\n }\n};\n";
            send(ex, 200, "application/javascript; charset=utf-8", js.getBytes(StandardCharsets.UTF_8), 0);
         } else if (path.equals("/up/configuration")) {
            send(ex, 200, "application/json; charset=utf-8", this.configuration.getBytes(StandardCharsets.UTF_8), 0);
         } else if (path.startsWith("/up/world/")) {
            String[] p = path.substring(10).split("/");
            long since = 0L;
            if (p.length > 1) {
               try {
                  since = Long.parseLong(p[1]);
               } catch (NumberFormatException ignored) {
               }
            }

            send(ex, 200, "application/json; charset=utf-8", this.update(p[0], since).getBytes(StandardCharsets.UTF_8), 0);
         } else if (path.startsWith("/tiles/_markers_/")) {
            this.markerFile(ex, path.substring(17));
         } else if (path.startsWith("/tiles/faces/")) {
            send(ex, 200, "image/png", this.resource("web/images/player.png"), 300);
         } else if (path.startsWith("/tiles/")) {
            this.tile(ex, path.substring(7));
         } else if (path.startsWith("/images/block_")) {
            send(ex, 200, "image/png", this.resource("web/images/block_surface.png"), 3600);
         } else if (path.startsWith("/js/") || path.startsWith("/css/") || path.startsWith("/images/")) {
            byte[] data = path.contains("..") ? null : this.resource("web" + path);
            if (data == null) {
               send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), 0);
            } else {
               send(ex, 200, contentType(path), data, 3600);
            }
         } else if (path.startsWith("/up/")) {
            send(ex, 200, "application/json", "{\"error\":\"not-allowed\"}".getBytes(StandardCharsets.UTF_8), 0);
         } else {
            send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), 0);
         }
      } catch (RuntimeException e) {
         send(ex, 500, "text/plain; charset=utf-8", String.valueOf(e).getBytes(StandardCharsets.UTF_8), 0);
      } finally {
         ex.close();
      }
   }

   private void markerFile(HttpExchange ex, String name) throws IOException {
      if (name.startsWith("marker_") && name.endsWith(".json")) {
         String world = name.substring(7, name.length() - 5);
         String file = this.markerFiles.get(world);
         if (file == null) {
            file = "{\"timestamp\":" + System.currentTimeMillis() + ",\"sets\":{}}";
         }

         send(ex, 200, "application/json; charset=utf-8", file.getBytes(StandardCharsets.UTF_8), 0);
      } else if (name.endsWith(".png") && !name.contains("/") && !name.contains("..")) {
         byte[] icon = this.resource("markers/" + name);
         if (icon == null) {
            icon = this.resource("markers/default.png");
         }

         send(ex, 200, "image/png", icon, 3600);
      } else {
         send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), 0);
      }
   }

   private void tile(HttpExchange ex, String rest) throws IOException {
      int slash = rest.indexOf('/');
      if (!TILE.matcher(rest).matches() || slash < 0 || !this.renderer.worlds().contains(rest.substring(0, slash))) {
         send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), 0);
         return;
      }

      File f = new File(this.renderer.tilesRoot(), rest.replace('/', File.separatorChar));
      byte[] data = null;
      if (f.isFile()) {
         try {
            data = Files.readAllBytes(f.toPath());
         } catch (IOException ignored) {
            // файл как раз перезаписывается — клиент получит его по следующему событию
         }
      }

      if (data == null) {
         send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), 0);
      } else {
         ex.getResponseHeaders().set("Last-Modified", java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(java.time.ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(f.lastModified()), java.time.ZoneOffset.UTC)));
         send(ex, 200, "image/png", data, 0);
      }
   }

   private byte[] resource(String path) {
      byte[] cached = this.resources.get(path);
      if (cached != null) {
         return cached;
      }

      try (InputStream in = this.ctx.plugin.getResource("webmap/" + path)) {
         if (in == null) {
            return null;
         }

         byte[] data = in.readAllBytes();
         this.resources.put(path, data);
         return data;
      } catch (IOException e) {
         return null;
      }
   }

   private static String contentType(String path) {
      String p = path.toLowerCase(Locale.ROOT);
      if (p.endsWith(".js")) {
         return "application/javascript; charset=utf-8";
      } else if (p.endsWith(".css")) {
         return "text/css; charset=utf-8";
      } else if (p.endsWith(".png")) {
         return "image/png";
      } else if (p.endsWith(".gif")) {
         return "image/gif";
      } else if (p.endsWith(".ico")) {
         return "image/x-icon";
      } else {
         return p.endsWith(".json") ? "application/json; charset=utf-8" : "application/octet-stream";
      }
   }

   private static void send(HttpExchange ex, int code, String type, byte[] body, int cacheSeconds) throws IOException {
      if (body == null) {
         code = 404;
         type = "text/plain";
         body = "not found".getBytes(StandardCharsets.UTF_8);
      }

      ex.getResponseHeaders().set("Content-Type", type);
      ex.getResponseHeaders().set("Cache-Control", cacheSeconds > 0 ? "public, max-age=" + cacheSeconds : "no-cache");
      ex.sendResponseHeaders(code, body.length);
      ex.getResponseBody().write(body);
   }

   // ------------------------------------------------------------------ цвета цивилизаций

   public static String civColor(Civilization c) {
      String v = c.color();
      if (v != null && v.matches("(?i)[0-9a-f]{6}") && !v.equalsIgnoreCase("FFFFFF")) {
         return v.toUpperCase(Locale.ROOT);
      }

      int h = Math.abs(c.key().hashCode());
      int rgb = hsv(h % 360 / 60.0, 0.65, 0.95);
      return String.format(Locale.ROOT, "%06X", rgb);
   }

   private static int hsv(double h, double s, double v) {
      double c = v * s;
      double x = c * (1.0 - Math.abs(h % 2.0 - 1.0));
      double m = v - c;
      double r;
      double g;
      double b;
      switch ((int)h) {
         case 0:
            r = c;
            g = x;
            b = 0.0;
            break;
         case 1:
            r = x;
            g = c;
            b = 0.0;
            break;
         case 2:
            r = 0.0;
            g = c;
            b = x;
            break;
         case 3:
            r = 0.0;
            g = x;
            b = c;
            break;
         case 4:
            r = x;
            g = 0.0;
            b = c;
            break;
         default:
            r = c;
            g = 0.0;
            b = x;
      }

      return (int)((r + m) * 255.0) << 16 | (int)((g + m) * 255.0) << 8 | (int)((b + m) * 255.0);
   }

   // ------------------------------------------------------------------ для команд

   public String status() {
      return (this.running() ? "веб-сервер " + this.link() : "веб-сервер не запущен") + "; " + (this.mapEnabled() ? this.renderer.status() : "карта выключена");
   }

   public void pauseRender(boolean pause) {
      if (this.mapEnabled()) {
         this.renderer.pauseFull(pause);
      }
   }

   public void restartRender() {
      if (this.mapEnabled()) {
         this.renderer.restartFull();
      }
   }
}
