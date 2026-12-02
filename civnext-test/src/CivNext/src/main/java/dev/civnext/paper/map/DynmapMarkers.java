package dev.civnext.paper.map;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Production;
import dev.civnext.core.economy.Town;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.Shape;
import dev.civnext.paper.civ.ShopService;
import dev.civnext.paper.civ.TradeService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;

/**
 * Маркеры веб-карты в формате Dynmap (tiles/_markers_/marker_&lt;мир&gt;.json) — те же наборы, подписи, иконки
 * и описания, что на карте VimeWorld: «Приваты», «Культура», постройки по категориям, «Чудеса света», «Конец мира».
 * {@link #collect()} — в главном потоке (читает города и постройки), {@link #build} — в любом.
 */
final class DynmapMarkers {
   /** Набор маркеров: id как у VimeWorld (structures.marker.&lt;hashCode подписи&gt;). */
   record SetDef(String id, String label, int prio, boolean hide) {
   }

   static final SetDef SPAWN = new SetDef("markers", "Markers", 0, false);
   static final SetDef BORDER = new SetDef("townborder.markerset", "Приваты", 10, false);
   static final SetDef CULTURE = new SetDef("townculture.markerset", "Культура", 15, false);
   static final SetDef MAIN = category("Основное", false);
   static final SetDef CULTURAL = category("Культурное", false);
   static final SetDef ECONOMY = category("Экономическое", false);
   static final SetDef DEFENSE = category("Защитное", false);
   static final SetDef RELIGION = category("Религиозное", false);
   static final SetDef SCIENCE = category("Научное", false);
   static final SetDef NUMEROUS = category("Многочисленное", true);
   static final SetDef TRADE = category("Торговое", false);
   static final SetDef OTHER = category("Другое", true);
   static final SetDef WONDERS = new SetDef("wonders.marker", "Чудеса света", 25, false);
   static final SetDef WORLD_END = new SetDef("gimmeborder.markerset", "Конец мира", 0, false);
   static final List<SetDef> SETS = List.of(MAIN, CULTURAL, WONDERS, ECONOMY, DEFENSE, RELIGION, SCIENCE, WORLD_END, NUMEROUS, TRADE, SPAWN, CULTURE, OTHER, BORDER);
   private static final Set<String> DEFENSE_IDS = Set.of(
      "scout_tower", "arrow_tower", "cannon_tower", "tesla_tower", "scout_ship", "arrow_ship", "cannon_ship", "tesla_ship", "war_ship", "airship", "warcamp"
   );
   private static final Set<String> ECONOMY_IDS = Set.of("cottage", "trade_ship", "quarry");
   private static final Set<String> RELIGION_IDS = Set.of("church", "cathedral", "temple", "altar", "mosque", "tomb", "floating_gardens", "pagoda");
   private static final Set<String> SCIENCE_IDS = Set.of("research_lab", "library", "academy", "school", "university");
   private static final Set<String> CULTURE_IDS = Set.of("stadium", "theatre", "monument", "amphitheatre", "museum", "broadcast_tower", "cinema");
   private static final Set<String> NUMEROUS_IDS = Set.of("wall", "fortified_wall");
   private final CivContext ctx;

   private static SetDef category(String label, boolean hide) {
      return new SetDef("structures.marker." + label.hashCode(), label, 20, hide);
   }

   DynmapMarkers(CivContext ctx) {
      this.ctx = ctx;
   }

   // ------------------------------------------------------------------ снимок (главный поток)

   record TownInfo(String name, int cx, int cz, int radius, double culture, String civ, String color, String mayors, long[] claims) {
   }

   record Point(SetDef set, String id, String label, double x, double y, double z, String icon, String desc, int minzoom) {
   }

   record Snapshot(String world, List<TownInfo> towns, List<Point> points, int spawnX, int spawnY, int spawnZ, double borderX, double borderZ, double borderSize) {
   }

   List<Snapshot> collect(Set<String> worlds) {
      List<Snapshot> out = new ArrayList<>();

      for (String wn : worlds) {
         World w = Bukkit.getWorld(wn);
         if (w == null) {
            continue;
         }

         List<TownInfo> towns = new ArrayList<>();

         for (Town t : this.ctx.towns.values()) {
            if (t.world().equals(wn)) {
               Civilization c = this.ctx.civ.civOf(t);
               long[] claims = new long[t.plots().size()];
               int i = 0;

               for (Long k : t.plots().keySet()) {
                  claims[i++] = Outline.key(Town.keyX(k), Town.keyZ(k));
               }

               towns.add(
                  new TownInfo(
                     t.name(),
                     t.centerChunkX(),
                     t.centerChunkZ(),
                     t.cultureLevel(this.ctx.cultureLevels).radiusChunks(),
                     t.get(Town.Resource.CULTURE),
                     c == null ? "" : c.name(),
                     c == null ? "AAAAAA" : WebMap.civColor(c),
                     this.mayors(t),
                     claims
                  )
               );
            }
         }

         Map<String, Shape> shapes = new HashMap<>();

         for (Shape s : this.ctx.civ.shapes()) {
            if (s.owner().startsWith("structure:")) {
               shapes.put(s.owner().substring(10), s);
            }
         }

         List<Point> points = new ArrayList<>();

         for (StructureInstance s : this.ctx.structures.values()) {
            if (s.world().equals(wn)) {
               Shape sh = shapes.get(s.uid());
               int sx = sh != null ? sh.sx() : Math.max(16, s.def().footprint().chunksA * 16);
               int sz = sh != null ? sh.sz() : Math.max(16, s.def().footprint().chunksB * 16);
               StructureDef d = s.def();
               SetDef set = setOf(d);
               String desc = set == WONDERS ? d.nameRu() : this.describe(s);
               points.add(
                  new Point(
                     set,
                     "structure-" + s.uid(),
                     d.nameRu(),
                     s.cornerX() + sx / 2,
                     s.cornerY(),
                     s.cornerZ() + sz / 2,
                     set == WONDERS ? "beer" : iconOf(d.id()),
                     desc,
                     set == WONDERS ? -1 : minZoom(set)
                  )
               );
            }
         }

         for (Camp c : this.ctx.civ.camps.values()) {
            if (c.world().equals(wn)) {
               points.add(new Point(TRADE, "camp-" + c.name(), "Лагерь", c.x(), c.y(), c.z(), "scales", "", 2));
            }
         }

         Location sp = w.getSpawnLocation();
         WorldBorder wb = w.getWorldBorder();
         out.add(
            new Snapshot(wn, towns, points, sp.getBlockX(), sp.getBlockY(), sp.getBlockZ(), wb.getCenter().getX(), wb.getCenter().getZ(), wb.getSize())
         );
      }

      return out;
   }

   /** Прямоугольники построек и строек в блоках (мир, x0, z0, x1, z1) — для перерисовки плиток. */
   List<Object[]> footprints() {
      List<Object[]> out = new ArrayList<>();

      for (Shape s : this.ctx.civ.shapes()) {
         out.add(new Object[]{s.owner(), s.world(), s.minX(), s.minZ(), s.minX() + s.sx() - 1, s.minZ() + s.sz() - 1});
      }

      return out;
   }

   /** Идущие стройки (мир, x0, z0, x1, z1) — их участки перерисовываются, пока идёт возведение. */
   List<Object[]> activeJobs() {
      List<Object[]> out = new ArrayList<>();
      Map<String, Shape> shapes = new HashMap<>();

      for (Shape s : this.ctx.civ.shapes()) {
         shapes.put(s.owner(), s);
      }

      for (ConstructionService.Job b : this.ctx.construction.jobs.values()) {
         Shape s = shapes.get("structure:" + b.uid);
         int sx = s == null ? 64 : s.sx();
         int sz = s == null ? 64 : s.sz();
         out.add(new Object[]{b.world, b.x, b.z, b.x + sx - 1, b.z + sz - 1});
      }

      return out;
   }

   private String mayors(Town t) {
      List<String> names = new ArrayList<>();

      for (UUID u : t.group("mayors")) {
         names.add(this.ctx.civ.name(u));
      }

      return String.join(", ", names);
   }

   static SetDef setOf(StructureDef d) {
      String id = d.id();
      if (id.equals("town_hall") || id.equals("capitol")) {
         return MAIN;
      } else if (d.wonder() || id.startsWith("w_") || id.startsWith("nw_")) {
         return WONDERS;
      } else if (DEFENSE_IDS.contains(id)) {
         return DEFENSE;
      } else if (ECONOMY_IDS.contains(id)) {
         return ECONOMY;
      } else if (RELIGION_IDS.contains(id)) {
         return RELIGION;
      } else if (SCIENCE_IDS.contains(id)) {
         return SCIENCE;
      } else if (CULTURE_IDS.contains(id)) {
         return CULTURAL;
      } else if (NUMEROUS_IDS.contains(id)) {
         return NUMEROUS;
      } else {
         return !TradeService.tradeBuilding(id) && !id.equals("camp") ? OTHER : TRADE;
      }
   }

   private static int minZoom(SetDef set) {
      if (set == MAIN) {
         return 0;
      } else {
         return set == DEFENSE ? 1 : 2;
      }
   }

   /** Иконки как на карте VimeWorld (стандартный набор Dynmap). */
   static String iconOf(String id) {
      return switch (id) {
         case "capitol" -> "king";
         case "town_hall" -> "queen";
         case "theatre", "cinema" -> "theater";
         case "monument" -> "building";
         case "museum", "store" -> "flower";
         case "broadcast_tower", "factory" -> "pirateflag";
         case "cottage" -> "house";
         case "trade_ship", "fishing_boat", "shipyard" -> "anchor";
         case "quarry", "mob_grinder", "trommel" -> "minecart";
         case "arrow_tower", "arrow_ship", "tesla_ship", "warcamp" -> "shield";
         case "cannon_ship", "cannon_tower", "airship", "war_ship" -> "bomb";
         case "scout_tower", "scout_ship" -> "tower";
         case "tesla_tower" -> "tornado";
         case "church", "cathedral", "mosque", "tomb", "floating_gardens", "world_market", "road_station", "sewer", "silkworm_farm", "sawmill" -> "bighouse";
         case "temple", "altar", "pagoda" -> "church";
         case "research_lab", "nuclear_plant" -> "warning";
         case "library" -> "bookshelf";
         case "academy", "university" -> "bronzestar";
         case "school" -> "walk";
         case "camp", "plantation", "ore_mine", "oil_rig", "trade_outpost", "rice_field" -> "scales";
         case "market", "stock_exchange", "shopping_center" -> "coins";
         case "hotel", "castle", "fortress", "chateau" -> "door";
         case "granary" -> "chest";
         case "bank" -> "bank";
         case "portal", "pasture" -> "pin";
         case "lighthouse" -> "lighthouse";
         case "mine" -> "hammer";
         case "blacksmith", "plant" -> "factory";
         case "windmill" -> "lightbulb";
         case "farm", "apiary" -> "basket";
         case "stone_quarry" -> "lock";
         case "gunpowder_workshop" -> "wrench";
         case "fish_hatchery", "cafe", "grocer" -> "cutlery";
         case "ore_washer" -> "offlineuser";
         case "beehive" -> "sign";
         default -> "default";
      };
   }

   /** Описание во всплывающем окне — в том же виде, что на VimeWorld. */
   private String describe(StructureInstance si) {
      StructureDef d = si.def();
      String id = d.id();
      Town t = this.ctx.civ.town(si.town());
      if (id.equals("capitol") || id.equals("town_hall")) {
         if (t == null) {
            return "";
         }

         CultureLevels.Level lv = t.cultureLevel(this.ctx.cultureLevels);
         CultureLevels.Level next = this.ctx.cultureLevels.next(lv);
         double need = next == null ? lv.requiredCulture() : next.requiredCulture();
         String s = d.nameRu() + " <b>" + esc(t.name()) + "</b><br/>Уровень культуры: <b>" + lv.level() + " (" + (long)Math.floor(t.get(Town.Resource.CULTURE)) + "/" + (long)need + ")</b>";
         if (id.equals("capitol") || si.hp() < d.maxHp()) {
            s = s + "<br/>Прочность: <b>" + Math.round(si.hp()) + "</b>";
         }

         return s;
      }

      String head = "<u><b>" + esc(d.nameRu()) + "</u></b><br/>";
      switch (id) {
         case "cottage":
            return "Уровень: " + si.level() + " (" + si.points() + "/" + (si.level() >= 6 ? si.points() : Production.hoursToNext(si.level())) + ")";
         case "mine":
            return "Уровень: " + si.level() + " (" + si.points() + "/" + (si.level() >= 5 ? si.points() : Production.hoursToNext(si.level())) + ")";
         case "temple":
         case "altar":
            return "Уровень: " + Math.max(1, si.level()) + " (" + si.points() + "/24)";
         default:
            if (t == null) {
               return "";
            }

            switch (id) {
               case "quarry":
                  return head + "Уровень: " + this.ctx.mining.quarryLevel(t);
               case "trommel":
                  return head + "Уровень: " + this.ctx.mining.trommelLevel(t);
               case "fish_hatchery":
                  return head + "Уровень: " + this.ctx.workshops.pools(t);
               case "trade_ship":
                  return head + "Уровень: " + this.ctx.workshops.shipUpgrade(t);
               case "bank":
                  return head + "<b>Уровень</b> " + this.ctx.bank.bankLevel(t) + "<br/><b>Пошлина</b> " + pct(this.ctx.bank.fee(t)) + "%<br/>";
               case "library":
                  return head + "<b>Пошлина</b> " + pct(fee(t, "libfee:")) + "%<br/>";
               case "blacksmith":
               case "military_lab":
                  return head + "<b>Пошлина</b> " + pct(fee(t, "bsfee:")) + "%<br/>";
               case "grocer":
               case "cafe": {
                  StringBuilder sb = new StringBuilder(head);
                  int lv = this.ctx.shops.grocerLevel(t);

                  for (int i = 0; i < ShopService.FOODS.size() && i < lv; i++) {
                     ShopService.Food f = ShopService.FOODS.get(i);
                     sb.append("<b>").append(ShopService.itemName(f.item())).append("</b> Цена: ").append(coins(f.price())).append(" монет<br/>");
                  }

                  return sb.append("<b>Пошлина</b> ").append(pct(fee(t, "grocerfee:"))).append("%<br/>").toString();
               }
               case "arsenal": {
                  StringBuilder sb = new StringBuilder(head);
                  int lv = this.ctx.shops.arsenalLevel(t);

                  for (ShopService.Good g : ShopService.ARSENAL) {
                     if (g.level() <= lv) {
                        sb.append("<b>").append(ShopService.itemName(g.item())).append("</b> Цена: ").append(coins(g.price())).append(" монет<br/>");
                     }
                  }

                  return sb.append("<b>Пошлина</b> ").append(pct(fee(t, "arsfee:"))).append("%<br/>").toString();
               }
               default:
                  return "";
            }
      }
   }

   private static double fee(Town t, String tag) {
      for (String u : t.upgrades()) {
         if (u.startsWith(tag)) {
            try {
               return Double.parseDouble(u.substring(tag.length()));
            } catch (NumberFormatException ignored) {
            }
         }
      }

      return 5.0;
   }

   private static String pct(double v) {
      return v == Math.rint(v) ? Long.toString((long)v) : String.format(Locale.US, "%.1f", v);
   }

   private static String coins(double v) {
      return String.format(Locale.US, "%,d", (long)Math.round(v));
   }

   static String esc(String s) {
      return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
   }

   // ------------------------------------------------------------------ сборка JSON (любой поток)

   /** Один объект набора: вид (marker/area), набор, id и тело JSON без id/set. */
   record Obj(String kind, String set, String id, String body) {
      String key() {
         return this.set + "/" + this.kind + "/" + this.id;
      }
   }

   record Built(String file, Map<String, Obj> objects) {
   }

   Built build(Snapshot s, long timestamp) {
      Map<String, Obj> objs = new LinkedHashMap<>();
      // спавн
      this.marker(objs, SPAWN, "_spawn_" + s.world, "Спавн", s.spawnX, s.spawnY, s.spawnZ, "world", "", -1);
      // граница мира
      if (s.borderSize > 0.0 && s.borderSize < 1.0E6) {
         double half = s.borderSize / 2.0;
         Json a = new Json(256);
         a.obj()
            .key("fillcolor").str("#000000")
            .key("ytop").num(64)
            .key("color").str("#FFFF00")
            .key("markup").bool(false)
            .key("x").arr().num(Math.round(s.borderX - half)).num(Math.round(s.borderX + half)).end()
            .key("weight").num(3)
            .key("z").arr().num(Math.round(s.borderZ - half)).num(Math.round(s.borderZ + half)).end()
            .key("ybottom").num(64)
            .key("label").str("Конец мира")
            .key("opacity").num(1)
            .key("fillopacity").num(0)
            .key("desc").str("")
            .end();
         objs.put(WORLD_END.id + "/area/gimmeborder_" + s.world, new Obj("area", WORLD_END.id, "gimmeborder_" + s.world, a.toString()));
      }

      // культура: чей чанк — приват, иначе ближайший (по ромбу) город, при равенстве — с большей культурой
      Map<Long, Integer> owner = new HashMap<>();
      Map<Long, Long> ownerDist = new HashMap<>();
      List<TownInfo> towns = s.towns;

      for (int i = 0; i < towns.size(); i++) {
         for (long k : towns.get(i).claims) {
            owner.put(k, i);
            ownerDist.put(k, -1L);
         }
      }

      for (int i = 0; i < towns.size(); i++) {
         TownInfo t = towns.get(i);
         int r = t.radius;

         for (int dx = -r + 1; dx < r; dx++) {
            int span = r - 1 - Math.abs(dx);

            for (int dz = -span; dz <= span; dz++) {
               long k = Outline.key(t.cx + dx, t.cz + dz);
               long d = ChunkGrid.cultureDistance(t.cx, t.cz, t.cx + dx, t.cz + dz);
               Long was = ownerDist.get(k);
               if (was == null || was >= 0L && (d < was || d == was && t.culture > towns.get(owner.get(k)).culture)) {
                  owner.put(k, i);
                  ownerDist.put(k, d);
               }
            }
         }
      }

      List<Set<Long>> cultureCells = new ArrayList<>();

      for (int i = 0; i < towns.size(); i++) {
         cultureCells.add(new HashSet<>());
      }

      for (Map.Entry<Long, Integer> e : owner.entrySet()) {
         cultureCells.get(e.getValue()).add(e.getKey());
      }

      for (int i = 0; i < towns.size(); i++) {
         TownInfo t = towns.get(i);
         String desc = "<h3><b>" + esc(t.name) + "</b> (<i>" + esc(t.civ) + "</i>)</h3><b>Мэры: " + esc(t.mayors) + "</b>";
         int n = 0;

         for (int[][] poly : Outline.polygons(cultureCells.get(i))) {
            this.area(objs, CULTURE, "culture_" + t.name + (n++ == 0 ? "" : "_" + n), t.name, poly, "#FFFFFF", "#" + t.color, desc, -1);
         }

         Set<Long> claims = new HashSet<>();

         for (long k : t.claims) {
            claims.add(k);
         }

         n = 0;

         for (int[][] poly : Outline.polygons(claims)) {
            this.area(objs, BORDER, "border_" + t.name + "_" + n++, t.name, poly, "#FF0000", "#FF0000", desc, 1);
         }
      }

      for (Point p : s.points) {
         this.marker(objs, p.set, p.id, p.label, p.x, p.y, p.z, p.icon, p.desc, p.minzoom);
      }

      // файл маркеров: все наборы, даже пустые (иначе слой не появится в списке)
      StringBuilder sb = new StringBuilder(64 * 1024);
      sb.append("{\"timestamp\":").append(timestamp).append(",\"sets\":{");
      boolean firstSet = true;

      for (SetDef set : SETS) {
         if (!firstSet) {
            sb.append(',');
         }

         firstSet = false;
         Json.quote(sb, set.id);
         sb.append(":{\"hide\":").append(set.hide).append(",\"label\":");
         Json.quote(sb, set.label);
         sb.append(",\"layerprio\":").append(set.prio);

         for (String kind : new String[]{"marker", "area", "line", "circle"}) {
            sb.append(",\"").append(kind).append("s\":{");
            boolean first = true;

            for (Obj o : objs.values()) {
               if (o.set.equals(set.id) && o.kind.equals(kind)) {
                  if (!first) {
                     sb.append(',');
                  }

                  first = false;
                  Json.quote(sb, o.id);
                  sb.append(':').append(o.body);
               }
            }

            sb.append('}');
         }

         sb.append('}');
      }

      sb.append("}}");
      return new Built(sb.toString(), objs);
   }

   private void marker(Map<String, Obj> objs, SetDef set, String id, String label, double x, double y, double z, String icon, String desc, int minzoom) {
      Json j = new Json(256);
      j.obj().key("markup").bool(false).key("x").num(x).key("icon").str(icon).key("y").num(y).key("dim").str("16x16").key("z").num(z).key("label").str(label);
      if (minzoom >= 0) {
         j.key("minzoom").num(minzoom);
      }

      if (desc != null && !desc.isEmpty()) {
         j.key("desc").str(desc);
      }

      j.end();
      objs.put(set.id + "/marker/" + id, new Obj("marker", set.id, id, j.toString()));
   }

   private void area(Map<String, Obj> objs, SetDef set, String id, String label, int[][] poly, String color, String fill, String desc, int minzoom) {
      Json j = new Json(1024);
      j.obj().key("fillcolor").str(fill).key("ytop").num(65).key("color").str(color).key("markup").bool(false);
      j.key("x").arr();

      for (int v : poly[0]) {
         j.num(v);
      }

      j.end().key("weight").num(0).key("z").arr();

      for (int v : poly[1]) {
         j.num(v);
      }

      j.end().key("ybottom").num(65).key("label").str(label).key("opacity").num(0).key("fillopacity").num(0.4);
      if (minzoom >= 0) {
         j.key("minzoom").num(minzoom);
      }

      j.key("desc").str(desc).end();
      objs.put(set.id + "/area/" + id, new Obj("area", set.id, id, j.toString()));
   }

   /** Сообщения для клиента о разнице между прошлым и новым состоянием (markerupdated/areadeleted...). */
   static List<String> diff(Map<String, Obj> before, Map<String, Obj> after, long timestamp) {
      List<String> out = new ArrayList<>();

      for (Obj o : after.values()) {
         Obj was = before.get(o.key());
         if (was == null || !was.body.equals(o.body)) {
            out.add(event(o, o.kind + "updated", timestamp, o.body));
         }
      }

      for (Obj o : before.values()) {
         if (!after.containsKey(o.key())) {
            out.add(event(o, o.kind + "deleted", timestamp, null));
         }
      }

      return out;
   }

   private static String event(Obj o, String msg, long ts, String body) {
      StringBuilder sb = new StringBuilder(body == null ? 160 : body.length() + 160);
      sb.append("{\"type\":\"component\",\"ctype\":\"markers\",\"msg\":\"").append(msg).append("\",\"id\":");
      Json.quote(sb, o.id);
      sb.append(",\"set\":");
      Json.quote(sb, o.set);
      sb.append(",\"timestamp\":").append(ts);
      if (body != null && body.length() > 2) {
         sb.append(',').append(body, 1, body.length());
      } else {
         sb.append('}');
      }

      return sb.toString();
   }
}
