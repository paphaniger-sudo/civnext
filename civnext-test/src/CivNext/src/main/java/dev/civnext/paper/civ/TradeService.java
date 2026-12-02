package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class TradeService implements Listener {
   public static final Map<String, String> BUFFS = new LinkedHashMap<>();
   public static final Map<String, TradeService.Res> RES = new LinkedHashMap<>();
   private final CivContext ctx;
   private final File file;
   private final Map<String, TradeService.Point> points = new LinkedHashMap<>();
   private final Map<String, Boolean> checkedCells = new HashMap<>();
   private long lastReset;

   private static void b(String id, String name) {
      BUFFS.put(id, name);
   }

   private static void r(String id, String name, String terr, double income, String building, boolean strat, String... buffs) {
      RES.put(id, new TradeService.Res(id, name, List.of(buffs), terr, income, building, strat));
   }

   /** Метка хитбокса голограммы ресурсной точки: id точки. */
   private final NamespacedKey hitKey;
   private final Map<UUID, Long> lastHoloClick = new HashMap<>();

   public TradeService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "trade.yml");
      this.hitKey = new NamespacedKey(ctx.plugin, "trade_point");
   }

   public void load() {
      this.points.clear();
      this.checkedCells.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         this.lastReset = y.getLong("last-reset");

         for (String c : y.getStringList("cells")) {
            this.checkedCells.put(c, true);
         }

         ConfigurationSection ps = y.getConfigurationSection("points");
         if (ps != null) {
            for (String id : ps.getKeys(false)) {
               ConfigurationSection s = ps.getConfigurationSection(id);
               if (s != null) {
                  TradeService.Point p = new TradeService.Point(
                     id, s.getString("world", "world"), s.getInt("x"), s.getInt("y"), s.getInt("z"), s.getString("res")
                  );
                  p.holder = s.getString("holder", "post");
                  this.points.put(id, p);
               }
            }
         }
      }
   }

   public void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("last-reset", this.lastReset);
      y.set("cells", new ArrayList<>(this.checkedCells.keySet()));

      for (TradeService.Point p : this.points.values()) {
         String k = "points." + p.id + ".";
         y.set(k + "world", p.world);
         y.set(k + "x", p.x);
         y.set(k + "y", p.y);
         y.set(k + "z", p.z);
         y.set(k + "res", p.res);
         y.set(k + "holder", p.holder);
      }

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("trade.yml: " + e.getMessage());
      }
   }

   public void start() {
      for (World w : Bukkit.getWorlds()) {
         for (Chunk c : w.getLoadedChunks()) {
            this.materialize(c);
         }
      }

      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::tick, 200L, 1200L);
   }

   private boolean enabledWorld(World w) {
      return w.getEnvironment() == Environment.NORMAL && w.getName().equals(this.ctx.plugin.getConfig().getString("trade.world", "world"));
   }

   @EventHandler
   public void onChunkLoad(ChunkLoadEvent e) {
      this.materialize(e.getChunk());
   }

   private void materialize(Chunk c) {
      World w = c.getWorld();
      if (this.enabledWorld(w)) {
         int spacing = Math.max(64, this.ctx.plugin.getConfig().getInt("trade.spacing", 320));
         int bx = c.getX() << 4;
         int bz = c.getZ() << 4;
         int i = Math.floorDiv(bx + 8, spacing);
         int j = Math.floorDiv(bz + 8, spacing);
         String cell = w.getName() + ":" + i + ":" + j;
         if (!this.checkedCells.containsKey(cell)) {
            Random rnd = new Random(w.getSeed() * 31L + i * 1000003L + j * 7919L);
            int margin = 24;
            int px = i * spacing + margin + rnd.nextInt(Math.max(1, spacing - 2 * margin));
            int pz = j * spacing + margin + rnd.nextInt(Math.max(1, spacing - 2 * margin));
            if (px >> 4 == c.getX() && pz >> 4 == c.getZ()) {
               this.checkedCells.put(cell, true);
               double chance = this.ctx.plugin.getConfig().getDouble("trade.chance", 0.85);
               if (rnd.nextDouble() < chance && Math.hypot(px, pz) > this.ctx.plugin.getConfig().getDouble("trade.spawn-safe", 150.0)) {
                  this.createPoint(w, px, pz, rnd);
               }

               this.save();
            }
         }

         for (TradeService.Point p : this.points.values()) {
            if (p.world.equals(w.getName()) && p.x >> 4 == c.getX() && p.z >> 4 == c.getZ()) {
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.hologram(p));
            }
         }
      }
   }

   private void createPoint(World w, int x, int z, Random rnd) {
      Block top = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
      boolean water = top.getType() == Material.WATER || top.getType() == Material.KELP || top.getType() == Material.SEAGRASS;
      List<TradeService.Res> pool = new ArrayList<>();

      for (TradeService.Res r : RES.values()) {
         if (!r.wonder() && (water ? r.water() : r.land())) {
            pool.add(r);
         }
      }

      TradeService.Res r = pool.get(rnd.nextInt(pool.size()));
      int y = top.getY() + 1;
      TradeService.Point p = new TradeService.Point("p" + (this.points.size() + 1) + "_" + x + "_" + z, w.getName(), x, y, z, r.id());
      this.points.put(p.id, p);
      this.column(p);
   }

   private void column(TradeService.Point p) {
      World w = Bukkit.getWorld(p.world);
      if (w != null) {
         for (int dy = 0; dy < 3; dy++) {
            w.getBlockAt(p.x, p.y + dy, p.z).setType(Material.BEDROCK, false);
         }
      }
   }

   private void hologram(TradeService.Point p) {
      World w = Bukkit.getWorld(p.world);
      if (w != null && w.isChunkLoaded(p.x >> 4, p.z >> 4)) {
         TradeService.Res r = RES.get(p.res);
         if (r != null) {
            TextDisplay d = p.holo == null ? null : (Bukkit.getEntity(p.holo) instanceof TextDisplay td ? td : null);
            if (d == null) {
               d = (TextDisplay)w.spawn(new Location(w, p.x + 0.5, p.y + 3.8, p.z + 0.5), TextDisplay.class, e -> {
                  e.setBillboard(Billboard.CENTER);
                  e.setPersistent(false);
               });
               p.holo = d.getUniqueId();
            }

            StringBuilder sb = new StringBuilder("§6§l" + r.name() + "\n§7");

            for (String b : r.buffs()) {
               sb.append(BUFFS.getOrDefault(b, b)).append(" · ");
            }

            sb.setLength(sb.length() - 3);
            sb.append("\n§e").append(Msg.coins(r.income())).append(" в час");
            StructureInstance post = this.postOf(p);
            sb.append("\n")
               .append(
                  p.holder.equals("post")
                     ? (
                        post == null
                           ? "§8стройте здание: " + this.ctx.catalog.getOrDefault(r.building(), this.ctx.catalog.get("trade_outpost")).nameRu()
                           : "§a▶ ПКМ — открыть"
                     )
                     : "§8ресурс забран"
               );
            d.text(Component.text(sb.toString()));
            if (p.hit == null || !(Bukkit.getEntity(p.hit) instanceof Interaction old) || !old.isValid()) {
               Interaction hit = (Interaction)w.spawn(new Location(w, p.x + 0.5, p.y + 3.0, p.z + 0.5), Interaction.class, e -> {
                  e.setPersistent(false);
                  e.setInteractionWidth(1.6F);
                  e.setInteractionHeight(2.2F);
                  e.setResponsive(true);
                  e.getPersistentDataContainer().set(this.hitKey, PersistentDataType.STRING, p.id);
               });
               p.hit = hit.getUniqueId();
            }
         }
      }
   }

   /** Убрать голограммы и их хитбоксы (при выключении плагина — чтобы после /reload не было дублей). */
   public void removeHolograms() {
      for (TradeService.Point p : this.points.values()) {
         if (p.hit != null && Bukkit.getEntity(p.hit) instanceof Interaction i) {
            i.remove();
         }

         if (p.holo != null && Bukkit.getEntity(p.holo) instanceof TextDisplay td) {
            td.remove();
         }

         p.hit = null;
         p.holo = null;
      }
   }

   private TradeService.Point pointOfHit(Entity e) {
      String id = e instanceof Interaction ? (String)e.getPersistentDataContainer().get(this.hitKey, PersistentDataType.STRING) : null;
      return id == null ? null : this.points.get(id);
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onHoloClick(PlayerInteractEntityEvent e) {
      TradeService.Point p = this.pointOfHit(e.getRightClicked());
      if (p != null) {
         e.setCancelled(true);
         if (e.getHand() == EquipmentSlot.HAND) {
            this.openPoint(e.getPlayer(), p);
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onHoloHit(PrePlayerAttackEntityEvent e) {
      TradeService.Point p = this.pointOfHit(e.getAttacked());
      if (p != null) {
         e.setCancelled(true);
         this.openPoint(e.getPlayer(), p);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onHoloDamage(EntityDamageEvent e) {
      if (this.pointOfHit(e.getEntity()) != null) {
         e.setCancelled(true);
      }
   }

   /** Клик по голограмме ресурсной точки: меню приёмщика, если здание стоит, иначе — подсказка. */
   private void openPoint(Player pl, TradeService.Point p) {
      Long last = this.lastHoloClick.put(pl.getUniqueId(), System.currentTimeMillis());
      if (last != null && System.currentTimeMillis() - last < 350L) {
         return;
      }

      pl.playSound(pl.getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.3F);
      TradeService.Res r = RES.get(p.res);
      StructureInstance post = this.postOf(p);

      try {
         if (post != null) {
            this.ctx.npcs.structural.interact(pl, "collector", post);
         } else if (r != null) {
            StringBuilder sb = new StringBuilder();

            for (String b : r.buffs()) {
               sb.append(BUFFS.getOrDefault(b, b)).append(", ");
            }

            if (sb.length() > 0) {
               sb.setLength(sb.length() - 2);
            }

            Msg.info(pl, "§6" + r.name() + "§7: " + sb + "; доход §e" + Msg.coins(r.income()) + "§7 в час.");
            Msg.info(
               pl,
               "§7Чтобы добывать ресурс, постройте здесь «§f"
                  + this.ctx.catalog.getOrDefault(r.building(), this.ctx.catalog.get("trade_outpost")).nameRu()
                  + "§7» — встаньте в чанке точки и выберите здание в /build."
            );
         }
      } catch (Msg.Fail f) {
         Msg.err(pl, f.getMessage());
      }
   }

   public static boolean tradeBuilding(String id) {
      return id.equals("trade_outpost") || id.equals("plantation") || id.equals("ore_mine") || id.equals("oil_rig") || id.equals("fishing_boat");
   }

   /**
    * Торговым зданиям слой фундамента не нужен (правило пользователя): они стоят на Ресурсной точке,
    * рельеф под ними не проверяется ни при постройке, ни потом.
    * Дирижабль (вики) — парящее здание: под ним ничего нет, фундамент не нужен.
    */
   public static boolean foundationFree(String id) {
      return tradeBuilding(id) || id.equals("airship");
   }

   /**
    * Высота низа здания, при которой каркас охватывает бедроковый столб точки, — ближайшая к желаемой.
    * null — точки в участке нет или здание ниже столба.
    */
   public Integer fitY(String world, int x0, int z0, int sx, int sy, int sz, int wanted) {
      TradeService.Point p = this.pointIn(world, x0, z0, sx, sz);
      if (p == null || sy < 3) {
         return null;
      }

      return Math.max(p.y + 3 - sy, Math.min(p.y, wanted));
   }

   public TradeService.Point pointIn(String world, int x0, int z0, int sx, int sz) {
      for (TradeService.Point p : this.points.values()) {
         if (p.world.equals(world) && p.x >= x0 && p.x < x0 + sx && p.z >= z0 && p.z < z0 + sz) {
            return p;
         }
      }

      return null;
   }

   public String siteProblem(String defId, String world, int x0, int z0, int sx, int sz) {
      if (!tradeBuilding(defId)) {
         return null;
      } else {
         TradeService.Point p = this.pointIn(world, x0, z0, sx, sz);
         if (p == null) {
            return "торговое здание ставится на Ресурсной точке (столб из бедрока) — встаньте в её чанке";
         } else {
            TradeService.Res r = RES.get(p.res);
            boolean fits = defId.equals(r.building()) || defId.equals("trade_outpost") && r.land() && !r.building().equals("fishing_boat");
            if (!fits) {
               return "для ресурса «" + r.name() + "» нужно здание «" + this.ctx.catalog.get(r.building()).nameRu() + "»";
            } else {
               return this.postOf(p) != null ? "на этой точке уже стоит торговое здание" : null;
            }
         }
      }
   }

   /**
    * Торговое здание должно целиком охватывать бедроковый столб точки (3 блока) по высоте. null — всё в порядке
    * (или точки нет — об этом сообщает {@link #siteProblem}).
    */
   public String columnProblem(StructureDef def, String world, int x0, int y0, int z0, int sx, int sy, int sz) {
      if (!tradeBuilding(def.id())) {
         return null;
      }

      TradeService.Point p = this.pointIn(world, x0, z0, sx, sz);
      if (p == null || p.y >= y0 && p.y + 2 <= y0 + sy - 1) {
         return null;
      }

      int lo = p.y + 3 - sy;
      int hi = p.y;
      return "каркас здания должен целиком охватывать столб из бедрока (y "
         + p.y
         + "–"
         + (p.y + 2)
         + "), а здание займёт y "
         + y0
         + "–"
         + (y0 + sy - 1)
         + ". Укажите высоту низа от "
         + lo
         + " до "
         + hi
         + ", например: /b "
         + def.nameRu()
         + " "
         + Math.max(lo, hi - 1);
   }

   public StructureInstance postOf(TradeService.Point p) {
      for (StructureInstance s : this.ctx.structures.values()) {
         if (tradeBuilding(s.def().id()) && s.world().equals(p.world)) {
            int sx = s.def().footprint().chunksA * 16;
            int sz = s.def().footprint().chunksB * 16;
            if (p.x >= s.cornerX() && p.x < s.cornerX() + Math.max(sx, sz) && p.z >= s.cornerZ() && p.z < s.cornerZ() + Math.max(sx, sz)) {
               return s;
            }
         }
      }

      return null;
   }

   public void restoreColumns() {
      for (TradeService.Point p : this.points.values()) {
         World w = Bukkit.getWorld(p.world);
         if (w != null && w.isChunkLoaded(p.x >> 4, p.z >> 4)) {
            this.column(p);
            this.hologram(p);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onBreak(BlockBreakEvent e) {
      Block b = e.getBlock();
      if (b.getType() == Material.BEDROCK) {
         for (TradeService.Point p : this.points.values()) {
            if (p.world.equals(b.getWorld().getName()) && p.x == b.getX() && p.z == b.getZ() && b.getY() >= p.y && b.getY() < p.y + 3) {
               e.setCancelled(true);
               return;
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onClick(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND && e.getClickedBlock() != null) {
         Block b = e.getClickedBlock();
         if (b.getType() == Material.BEDROCK) {
            TradeService.Point p = null;

            for (TradeService.Point x : this.points.values()) {
               if (x.world.equals(b.getWorld().getName()) && x.x == b.getX() && x.z == b.getZ() && b.getY() >= x.y && b.getY() < x.y + 3) {
                  p = x;
               }
            }

            if (p != null) {
               e.setCancelled(true);
               Player pl = e.getPlayer();

               try {
                  this.collect(pl, p);
               } catch (Msg.Fail f) {
                  Msg.err(pl, f.getMessage());
               }
            }
         }
      }
   }

   public void collect(Player pl, TradeService.Point p) {
      TradeService.Res r = this.collectSilently(pl, p);
      Msg.ok(pl, "«" + r.name() + "» на складе цивилизации. Назначьте его городу: /civ trade.");
      Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(pl));
      if (c != null) {
         this.openWarehouse(pl, c);
      }
   }

   private boolean inCulture(Town t, TradeService.Point p) {
      int r = t.cultureLevel(this.ctx.cultureLevels).radiusChunks();
      return ChunkGrid.inCultureRadius(t.centerChunkX(), t.centerChunkZ(), p.x >> 4, p.z >> 4, r);
   }

   public List<TradeService.Point> heldBy(String holder) {
      List<TradeService.Point> out = new ArrayList<>();

      for (TradeService.Point p : this.points.values()) {
         if (p.holder.equals(holder)) {
            out.add(p);
         }
      }

      return out;
   }

   public List<TradeService.Res> townRes(Town t) {
      List<TradeService.Res> out = new ArrayList<>();

      for (TradeService.Point p : this.heldBy("town:" + t.name().toLowerCase(Locale.ROOT))) {
         out.add(RES.get(p.res));
      }

      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name()) && s.def().wonder() && !(s.hp() <= 0.0)) {
            for (TradeService.Res r : RES.values()) {
               if (r.wonder() && r.building().equals(s.def().id())) {
                  out.add(r);
               }
            }
         }
      }

      return out;
   }

   public int count(Town t, String res) {
      int n = 0;

      for (TradeService.Res r : this.townRes(t)) {
         if (r.id().equals(res)) {
            n++;
         }
      }

      return n;
   }

   /** Кэш buff() в пределах одного серверного тика: баффы вызываются на каждой операции карьеров/мастерских. */
   private final Map<String, Integer> buffCache = new HashMap<>();
   private int buffCacheTick = Integer.MIN_VALUE;

   public int buff(Town t, String buff) {
      int tick = Bukkit.getCurrentTick();
      if (tick != this.buffCacheTick) {
         this.buffCache.clear();
         this.buffCacheTick = tick;
      }

      return this.buffCache.computeIfAbsent(t.name().toLowerCase(Locale.ROOT) + ":" + buff, k -> {
         int n = 0;
         for (TradeService.Res r : this.townRes(t)) {
            if (r.buffs().contains(buff)) {
               n++;
            }
         }

         return n;
      });
   }

   public int civBuff(Civilization c, String buff) {
      int n = 0;
      if (c == null) {
         return 0;
      }

      for (Town t : this.ctx.civ.townsOf(c)) {
         n += this.buff(t, buff);
      }

      return n;
   }

   public double incomePerHour(Town t, double happinessRate, Government gv) {
      List<TradeService.Res> rs = this.townRes(t);
      if (rs.isEmpty()) {
         return 0.0;
      }

      Map<String, Integer> n = new HashMap<>();

      for (TradeService.Res r : rs) {
         n.merge(r.id(), 1, Integer::sum);
      }

      double sum = 0.0;

      for (TradeService.Res r : rs) {
         sum += r.income() * (1.0 + (Math.min(4, n.get(r.id())) - 1) * 0.5);
      }

      double mult = gv.trade() + 0.25 * this.buff(t, "monopoly");

      for (String b : List.of("market", "cafe", "stock_exchange")) {
         if (this.ctx.structures.values().stream().anyMatch(s -> s.def().id().equals(b) && s.town().equalsIgnoreCase(t.name()) && s.hp() > 0.0)) {
            mult += 0.05;
         }
      }

      return sum * mult * happinessRate * (1.0 + this.ctx.talents.value(this.ctx.civ.civOf(t), 4, 3, 0.25)) * this.ctx.events.factor("trade");
   }

   public double happiness(Town t) {
      return this.townRes(t).size() * 0.5 + 3 * this.buff(t, "pleasure_week");
   }

   // ------------------------------------------------------------------ склад (GUI)

   /** Может ли игрок распоряжаться складом цивилизации (назначать/возвращать/собирать). */
   public boolean canManageWarehouse(Player p, Civilization c) {
      if (c.canManage(p.getUniqueId())) {
         return true;
      } else {
         Town t = this.ctx.civ.townOf(this.ctx.civ.resident(p));
         return t != null && c.key().equals(t.civ()) && t.isAdmin(p.getUniqueId());
      }
   }

   /** Точки с построенным торговым зданием этой цивилизации, ресурс которых ещё не забран. */
   public List<TradeService.Point> collectable(Civilization c) {
      List<TradeService.Point> out = new ArrayList<>();

      for (TradeService.Point x : this.points.values()) {
         if (x.holder.equals("post")) {
            StructureInstance post = this.postOf(x);
            if (post != null) {
               Town t = this.ctx.civ.town(post.town());
               if (t != null && c.key().equals(t.civ())) {
                  out.add(x);
               }
            }
         }
      }

      return out;
   }

   /** Сбор ресурса конкретной точки на склад цивилизации (без сообщений; бросает Msg.Fail). */
   public TradeService.Res collectSilently(Player pl, TradeService.Point p) {
      TradeService.Res r = RES.get(p.res);
      StructureInstance post = this.postOf(p);
      if (!p.holder.equals("post")) {
         throw Msg.fail("«" + r.name() + "» уже забран. Вернётся на точку в воскресенье в 17:00 МСК.");
      } else if (post == null) {
         throw Msg.fail("Сначала постройте здесь «" + this.ctx.catalog.get(r.building()).nameRu() + "» (/build).");
      } else {
         Town t = this.ctx.civ.town(post.town());
         Civilization c = t == null ? null : this.ctx.civ.civOf(t);
         Resident me = this.ctx.civ.resident(pl);
         if (c == null || this.ctx.civ.civOf(me) != c) {
            throw Msg.fail("Это торговое здание чужой цивилизации.");
         } else if (!t.isAdmin(pl.getUniqueId()) && !c.canManage(pl.getUniqueId())) {
            throw Msg.fail("Забирают ресурс мэр, помощник мэра, лидеры и советники.");
         } else if (this.ctx.townAtChunk(p.world, p.x >> 4, p.z >> 4) != t && !this.inCulture(t, p)) {
            throw Msg.fail("Точка вне культуры города — ресурс забрать нельзя.");
         } else {
            p.holder = "civ:" + c.key();
            this.save();
            this.hologram(p);
            this.ctx.effects.invalidate();
            return r;
         }
      }
   }

   /** Собрать все доступные ресурсы цивилизации на склад. Возвращает число собранных. */
   public int collectAll(Player pl, Civilization c) {
      int n = 0;
      String lastFail = null;

      for (TradeService.Point x : this.collectable(c)) {
         try {
            this.collectSilently(pl, x);
            n++;
         } catch (Msg.Fail f) {
            lastFail = f.getMessage();
         }
      }

      if (n == 0 && lastFail != null) {
         throw Msg.fail(lastFail);
      } else {
         return n;
      }
   }

   /** Сбор через торговое здание (NPC-приёмщик): точка этого здания. */
   public TradeService.Point pointOfPost(StructureInstance post) {
      for (TradeService.Point p : this.points.values()) {
         if (this.postOf(p) == post) {
            return p;
         }
      }

      return null;
   }

   private double townIncome(Town t, Civilization c) {
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      return sn == null ? 0.0 : this.incomePerHour(t, sn.state().rate(), this.ctx.gov.of(c));
   }

   private static String resIcon(TradeService.Res r) {
      return r.wonder() ? "§d" : (r.strategic() ? "§c" : "§6");
   }

   /** Главный экран склада торговых ресурсов цивилизации. */
   public void openWarehouse(Player p, Civilization c) {
      boolean manager = this.canManageWarehouse(p, c);
      List<TradeService.Point> stock = this.heldBy("civ:" + c.key());
      List<TradeService.Point> avail = this.collectable(c);
      Screen s = new Screen("§6Склад торговых ресурсов").columns(2).width(420);
      double total = 0.0;

      for (Town t : this.ctx.civ.townsOf(c)) {
         total += this.townIncome(t, c);
      }

      s.card(
         Material.CHEST,
         "§6§lСклад «" + c.name() + "»",
         List.of(
            "§7На складе: §f" + stock.size() + "§7 · в городах: §f" + (this.ctx.civ.townsOf(c).stream().mapToInt(t -> this.heldBy("town:" + t.name().toLowerCase(Locale.ROOT)).size()).sum()),
            "§7Готово к сбору с постов: §f" + avail.size(),
            "§7Доход от ресурсов: §e" + Msg.coins(total) + "/ч",
            "§8Ресурсы хранятся на складе цивилизации — из склада их назначают городам, где они дают доход и баффы."
         )
      );
      if (stock.isEmpty()) {
         s.text("§7Склад пуст. Соберите ресурсы с торговых зданий (кнопка ниже, ПКМ по столбу или через приёмщика у здания).");
      } else {
         s.header("§eНа складе");

         for (TradeService.Point x : stock) {
            TradeService.Res r = RES.get(x.res);
            s.card(Material.BARREL, resIcon(r) + r.name(), List.of("§7" + buffs(r), manager ? "§8Нажмите «Назначить», чтобы отдать городу." : ""));
            if (manager) {
               s.button(Material.ARROW, "Назначить: " + r.name(), "§7Выбрать город для «" + r.name() + "»", pl -> this.openAssign(pl, c, x));
            }
         }
      }

      s.header("§bГорода");

      for (Town t : this.ctx.civ.townsOf(c)) {
         List<TradeService.Res> rs = this.townRes(t);
         List<String> lines = new ArrayList<>();
         lines.add("§7Доход: §e" + Msg.coins(this.townIncome(t, c)) + "/ч §7· ресурсов: §f" + rs.size());
         StringBuilder sb = new StringBuilder();

         for (TradeService.Res r : rs) {
            if (sb.length() > 0) {
               sb.append("§7, ");
            }

            sb.append(resIcon(r)).append(r.name());
         }

         lines.add(sb.length() == 0 ? "§8нет ресурсов" : sb.toString());
         s.card(Material.BELL, "§b" + t.name(), lines);
         s.button(Material.BOOK, "Город " + t.name(), "§7Ресурсы города и возврат на склад", pl -> this.openTown(pl, c, t));
      }

      if (manager) {
         if (!avail.isEmpty()) {
            s.button(Material.HOPPER, "Собрать с постов (" + avail.size() + ")", "§7Забрать все готовые ресурсы на склад", pl -> {
               int n = this.collectAll(pl, c);
               Msg.ok(pl, "Собрано ресурсов: " + n + ".");
               this.openWarehouse(pl, c);
            });
         }

         if (!stock.isEmpty() && c.canManage(p.getUniqueId())) {
            s.button(Material.PAPER, "Подарить цивилизации", "§7Передать ресурс со склада другой цивилизации", pl -> this.openGift(pl, c));
         }
      }

      s.button(Material.MAP, "Список текстом", pl -> this.command(pl, c, new String[]{"listciv"}));
      s.button(Material.COMPASS, "Точки на карте", "§7Ресурсные точки рядом и их состояние", pl -> this.openPoints(pl, c));
      s.show(p);
   }

   private void openAssign(Player p, Civilization c, TradeService.Point x) {
      TradeService.Res r = RES.get(x.res);
      if (!x.holder.equals("civ:" + c.key())) {
         Msg.err(p, "«" + r.name() + "» уже не на складе.");
         this.openWarehouse(p, c);
      } else {
         Screen s = new Screen("§6Назначить: " + r.name()).columns(2).width(380);
         s.card(Material.BARREL, resIcon(r) + r.name(), List.of("§7" + buffs(r), "§8Каждый следующий такой же ресурс в городе даёт +50% (до 4)."));

         for (Town t : this.ctx.civ.townsOf(c)) {
            int same = this.count(t, r.id());
            s.button(
               Material.BELL,
               t.name() + (same > 0 ? " §7(уже ×" + same + ")" : ""),
               "§7Доход сейчас: §e" + Msg.coins(this.townIncome(t, c)) + "/ч",
               pl -> {
                  this.move(x, "town:" + t.name().toLowerCase(Locale.ROOT));
                  Msg.ok(pl, "«" + r.name() + "» назначен городу " + t.name() + ".");
                  this.ctx.townSvc.tell(t, "§6Город получил торговый ресурс «" + r.name() + "» (" + buffs(r) + ").");
                  this.openWarehouse(pl, c);
               }
            );
         }

         s.back("Склад", pl -> this.openWarehouse(pl, c));
         s.show(p);
      }
   }

   private void openTown(Player p, Civilization c, Town t) {
      boolean manager = c.canManage(p.getUniqueId()) || t.isAdmin(p.getUniqueId());
      Screen s = new Screen("§bРесурсы города " + t.name()).columns(2).width(400);
      s.text(this.townInfo(t));
      List<TradeService.Point> list = this.heldBy("town:" + t.name().toLowerCase(Locale.ROOT));

      for (TradeService.Point x : list) {
         TradeService.Res r = RES.get(x.res);
         s.card(Material.BARREL, resIcon(r) + r.name(), List.of("§7" + buffs(r)));
         if (manager) {
            s.button(Material.CHEST, "На склад: " + r.name(), "§7Вернуть на склад цивилизации", pl -> {
               this.move(x, "civ:" + c.key());
               Msg.ok(pl, "«" + r.name() + "» возвращён на склад.");
               this.openTown(pl, c, t);
            });
         }
      }

      for (TradeService.Res r : this.townRes(t)) {
         if (r.wonder()) {
            s.card(Material.NETHER_STAR, "§d" + r.name(), List.of("§7Ресурс чуда света — даётся зданием, пока оно стоит.", "§7" + buffs(r)));
         }
      }

      s.back("Склад", pl -> this.openWarehouse(pl, c));
      s.show(p);
   }

   private void openGift(Player p, Civilization c) {
      Screen s = new Screen("§6Подарить ресурс").columns(2).width(380);
      s.text("§7Выберите цивилизацию-получателя. Ресурс уйдёт на её склад.");

      for (Civilization o : this.ctx.civ.civs.values()) {
         if (o != c) {
            s.button(Material.WHITE_BANNER, o.name(), pl -> {
               Screen s2 = new Screen("§6Подарить «" + o.name() + "»").columns(2).width(380);

               for (TradeService.Point x : this.heldBy("civ:" + c.key())) {
                  TradeService.Res r = RES.get(x.res);
                  s2.button(Material.BARREL, r.name(), "§7" + buffs(r), q -> {
                     Ui.confirm(q, "§6Подарить «" + r.name() + "»?", List.of("§7Получатель: §f" + o.name(), "§cВернуть подарок нельзя."), "Подарить", z -> {
                        this.command(z, c, new String[]{"gift", o.name(), r.id()});
                        this.openWarehouse(z, c);
                     });
                  });
               }

               s2.back("Склад", q -> this.openWarehouse(q, c));
               s2.show(pl);
            });
         }
      }

      s.back("Склад", pl -> this.openWarehouse(pl, c));
      s.show(p);
   }

   private void openPoints(Player p, Civilization c) {
      Screen s = new Screen("§6Ресурсные точки").columns(1).width(440);
      List<TradeService.Point> near = new ArrayList<>(this.points.values());
      Location here = p.getLocation();
      near.removeIf(x -> !x.world.equals(here.getWorld().getName()));
      near.sort((a, b) -> Double.compare(Math.hypot(a.x - here.getX(), a.z - here.getZ()), Math.hypot(b.x - here.getX(), b.z - here.getZ())));
      int shown = 0;

      for (TradeService.Point x : near) {
         if (shown++ >= 12) {
            break;
         }

         TradeService.Res r = RES.get(x.res);
         StructureInstance post = this.postOf(x);
         String state;
         if (!x.holder.equals("post")) {
            state = x.holder.equals("civ:" + c.key()) ? "§aна нашем складе" : (x.holder.startsWith("town:") ? "§aв городе " + x.holder.substring(5) : "§cзабран другой цивилизацией");
         } else if (post == null) {
            state = "§7свободна — нужно здание «" + this.ctx.catalog.getOrDefault(r.building(), this.ctx.catalog.get("trade_outpost")).nameRu() + "»";
         } else {
            Town t = this.ctx.civ.town(post.town());
            state = t != null && c.key().equals(t.civ()) ? "§eготов к сбору (наш пост)" : "§cпост чужой цивилизации";
         }

         s.card(
            Material.LODESTONE,
            resIcon(r) + r.name() + " §7(" + x.x + ", " + x.z + ", ~" + Math.round(Math.hypot(x.x - here.getX(), x.z - here.getZ())) + " бл.)",
            List.of("§7" + buffs(r), state)
         );
      }

      if (shown == 0) {
         s.text("§7В этом мире нет ресурсных точек.");
      }

      s.back("Склад", pl -> this.openWarehouse(pl, c));
      s.show(p);
   }

   private Town townArg(Civilization c, Resident r, String[] a, int idx) {
      if (a.length > idx) {
         Town t = this.ctx.civ.town(a[idx]);
         if (t == null || !c.key().equals(t.civ())) {
            throw Msg.fail("Нет города «" + a[idx] + "» в вашей цивилизации.");
         } else {
            return t;
         }
      } else {
         return this.selected(r);
      }
   }

   public void command(Player p, Civilization c, String[] a) {
      String op = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT);
      Resident r = this.ctx.civ.resident(p);
      switch (op) {
         case "menu":
         case "store":
         case "warehouse":
         case "склад": {
            this.openWarehouse(p, c);
            break;
         }
         case "collect":
         case "take": {
            if (!this.canManageWarehouse(p, c)) {
               throw Msg.fail("Собирают ресурсы лидеры, советники и мэры.");
            }

            int n = this.collectAll(p, c);
            Msg.ok(p, n == 0 ? "Нет готовых к сбору ресурсов." : "Собрано на склад: " + n + ".");
            break;
         }
         case "list":
         case "listciv": {
            List<String> l = new ArrayList<>();
            l.add("§eНа счету цивилизации:");

            for (TradeService.Point x : this.heldBy("civ:" + c.key())) {
               l.add("  §6" + RES.get(x.res).name() + " §7— " + buffs(RES.get(x.res)));
            }

            for (Town t : this.ctx.civ.townsOf(c)) {
               List<TradeService.Res> rs = this.townRes(t);
               if (!rs.isEmpty()) {
                  l.add(
                     "§bГород "
                        + t.name()
                        + "§7 (доход ~"
                        + Msg.coins(
                           this.ctx.effects.snapshot(t) == null ? 0.0 : this.incomePerHour(t, this.ctx.effects.snapshot(t).state().rate(), this.ctx.gov.of(c))
                        )
                        + "/ч):"
                  );

                  for (TradeService.Res x : rs) {
                     l.add("  §6" + x.name() + " §7— " + buffs(x));
                  }
               }
            }

            l.add(
               "§7Точки с постами без сбора: "
                  + this.points
                     .values()
                     .stream()
                     .filter(
                        xx -> xx.holder.equals("post")
                           && this.postOf(xx) != null
                           && this.ctx.civ.town(this.postOf(xx).town()) != null
                           && c.key().equals(this.ctx.civ.town(this.postOf(xx).town()).civ())
                     )
                     .count()
            );
            Ui.notice(p, "§6Торговые ресурсы «" + c.name() + "»", l, null);
            break;
         }
         case "deposit": {
            if (!c.canManage(p.getUniqueId()) && (this.ctx.civ.townOf(r) == null || !this.ctx.civ.townOf(r).isMayor(p.getUniqueId()))) {
               throw Msg.fail("Распоряжаются ресурсами лидеры, советники и мэры.");
            }

            Town t = this.townArg(c, r, a, 2);
            if (t == null || !c.key().equals(t.civ())) {
               throw Msg.fail("Укажите город: /civ trade deposit <ресурс> <город> (или /t select <город>).");
            }

            List<TradeService.Point> list = this.heldBy("civ:" + c.key());
            if (list.isEmpty()) {
               throw Msg.fail("Склад цивилизации пуст.");
            }

            if (a.length > 1) {
               TradeService.Point x = this.find(list, a[1]);
               this.move(x, "town:" + t.name().toLowerCase(Locale.ROOT));
               Msg.ok(p, "«" + RES.get(x.res).name() + "» назначен городу " + t.name() + ".");
               return;
            }

            this.openWarehouse(p, c);
            break;
         }
         case "withdraw": {
            Town t = this.townArg(c, r, a, 2);
            if (t == null || !c.key().equals(t.civ())) {
               throw Msg.fail("Укажите город: /civ trade withdraw <ресурс> <город> (или /t select <город>).");
            }

            if (!c.canManage(p.getUniqueId()) && !t.isAdmin(p.getUniqueId())) {
               throw Msg.fail("Вернуть на склад может мэр города, его помощник или лидер.");
            }

            List<TradeService.Point> list = this.heldBy("town:" + t.name().toLowerCase(Locale.ROOT));
            if (list.isEmpty()) {
               throw Msg.fail("В городе " + t.name() + " нет торговых ресурсов.");
            }

            if (a.length > 1) {
               TradeService.Point x = this.find(list, a[1]);
               this.move(x, "civ:" + c.key());
               Msg.ok(p, "«" + RES.get(x.res).name() + "» возвращён на склад цивилизации.");
               return;
            }

            this.openTown(p, c, t);
            break;
         }
         case "gift": {
            if (a.length < 2) {
               throw Msg.fail("/civ trade gift <цивилизация> [ресурс]");
            }

            if (!c.canManage(p.getUniqueId())) {
               throw Msg.fail("Дарить ресурсы могут лидеры и советники.");
            }

            Civilization o = this.ctx.civ.civ(a[1]);
            if (o == null || o == c) {
               throw Msg.fail("Нет такой цивилизации.");
            }

            List<TradeService.Point> list = this.heldBy("civ:" + c.key());
            if (list.isEmpty()) {
               throw Msg.fail("На счету цивилизации нет торговых ресурсов.");
            }

            TradeService.Point x = a.length > 2 ? this.find(list, a[2]) : list.get(0);
            this.move(x, "civ:" + o.key());
            this.ctx.townSvc.tellCiv(o, "§6«" + c.name() + "» дарит вам торговый ресурс «" + RES.get(x.res).name() + "».");
            Msg.ok(p, "Подарено.");
            break;
         }
         case "help": {
            Ui.notice(
               p,
               "§6Торговые ресурсы",
               List.of(
                  "§f/civ trade§7 — склад цивилизации (GUI): сбор, назначение городам, возврат, подарки.",
                  "§f/civ trade collect§7 — собрать все готовые ресурсы с ваших торговых зданий на склад.",
                  "§f/civ trade deposit <ресурс> [город]§7 — назначить ресурс со склада городу.",
                  "§f/civ trade withdraw <ресурс> [город]§7 — вернуть ресурс города на склад.",
                  "§f/civ trade gift <цивилизация> [ресурс]§7 — подарить ресурс.",
                  "§f/civ trade list§7 — список текстом.",
                  "§8Ресурсы возвращаются на точки каждое воскресенье в 17:00 МСК — соберите их снова."
               ),
               null
            );
            break;
         }
         default: {
            throw Msg.fail("/civ trade [menu | collect | list | deposit <ресурс> [город] | withdraw <ресурс> [город] | gift <цивилизация> [ресурс] | help]");
         }
      }
   }

   private Town selected(Resident r) {
      String s = r.selectedTown();
      Town t = s == null ? null : this.ctx.civ.town(s);
      return t != null ? t : this.ctx.civ.townOf(r);
   }

   private TradeService.Point find(List<TradeService.Point> list, String q) {
      for (TradeService.Point x : list) {
         TradeService.Res r = RES.get(x.res);
         if (r.id().equalsIgnoreCase(q) || r.name().equalsIgnoreCase(q.replace('_', ' '))) {
            return x;
         }
      }

      throw Msg.fail("Нет ресурса «" + q + "» на этом счету.");
   }

   private void move(TradeService.Point x, String holder) {
      x.holder = holder;
      this.save();
      this.ctx.effects.invalidate();
   }

   private static String buffs(TradeService.Res r) {
      List<String> l = new ArrayList<>();

      for (String b : r.buffs()) {
         l.add(BUFFS.getOrDefault(b, b));
      }

      return String.join(", ", l) + " §8(" + Msg.num(r.income()) + "/ч)";
   }

   public List<String> townInfo(Town t) {
      List<String> l = new ArrayList<>();
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      Government gv = this.ctx.gov.of(this.ctx.civ.civOf(t));
      double rate = sn == null ? 1.0 : sn.state().rate();
      l.add("§7Множитель: (торговля строя " + Msg.num(gv.trade()) + " + монополия " + Msg.num(0.25 * this.buff(t, "monopoly")) + ") × счастье " + Msg.num(rate));
      Map<String, Integer> n = new HashMap<>();

      for (TradeService.Res r : this.townRes(t)) {
         n.merge(r.id(), 1, Integer::sum);
      }

      for (Entry<String, Integer> e : n.entrySet()) {
         TradeService.Res r = RES.get(e.getKey());
         l.add("§6" + r.name() + " ×" + e.getValue() + " §7— " + Msg.coins(r.income() * (1.0 + (Math.min(4, e.getValue()) - 1) * 0.5)) + "/ч каждый");
      }

      if (n.isEmpty()) {
         l.add("§7В городе нет торговых ресурсов (/civ trade deposit).");
      }

      l.add("§eИтого: " + Msg.coins(this.incomePerHour(t, rate, gv)) + " в час");
      return l;
   }

   private void tick() {
      FileConfiguration cfg = this.ctx.plugin.getConfig();
      ZoneId zone = ZoneId.of(cfg.getString("war.time.zone", "Europe/Moscow"));
      ZonedDateTime now = ZonedDateTime.now(zone);
      ZonedDateTime reset = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.valueOf(cfg.getString("trade.reset-day", "SUNDAY"))))
         .with(LocalTime.parse(cfg.getString("trade.reset-time", "17:00")))
         .withSecond(0)
         .withNano(0);
      if (reset.isAfter(now)) {
         reset = reset.minusWeeks(1L);
      }

      long at = reset.toInstant().toEpochMilli();
      if (this.lastReset < at) {
         boolean first = this.lastReset == 0L;
         this.lastReset = at;
         if (!first) {
            this.returnAll();
         }

         this.save();
      }
   }

   public void returnAll() {
      for (TradeService.Point p : this.points.values()) {
         p.holder = "post";
      }

      this.save();
      this.restoreColumns();
      this.ctx.effects.invalidate();
      Bukkit.broadcast(Component.text("§6[Civ] §r§6Торговые ресурсы вернулись на свои точки — соберите их снова: /civ trade collect, приёмщик у торгового здания или ПКМ по столбу."));
   }

   public String steal(Player spy, Town t) {
      Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(spy));
      if (mine == null) {
         return null;
      }

      if (this.ctx.wonders.civHas(this.ctx.civ.civOf(t), "w_hanging_gardens")) {
         throw Msg.fail("Висячие сады защищают торговые ресурсы этой цивилизации от кражи.");
      }

      for (TradeService.Point p : this.points.values()) {
         StructureInstance post = this.postOf(p);
         if (post != null
            && post.town().equalsIgnoreCase(t.name())
            && p.holder.equals("post")
            && p.world.equals(spy.getWorld().getName())
            && !(Math.hypot(p.x - spy.getLocation().getX(), p.z - spy.getLocation().getZ()) > 50.0)) {
            p.holder = "civ:" + mine.key();
            this.save();
            this.hologram(p);
            this.ctx.effects.invalidate();
            return RES.get(p.res).name();
         }
      }

      return null;
   }

   public TradeService.Point devPoint(Player p, String res) {
      TradeService.Res r = RES.get(res);
      if (r != null && !r.wonder()) {
         Location l = p.getLocation();
         TradeService.Point pt = new TradeService.Point(
            "dev" + System.currentTimeMillis() % 100000L + "_" + l.getBlockX() + "_" + l.getBlockZ(),
            l.getWorld().getName(),
            l.getBlockX(),
            l.getBlockY(),
            l.getBlockZ(),
            r.id()
         );
         this.points.put(pt.id, pt);
         this.column(pt);
         this.hologram(pt);
         this.save();
         return pt;
      } else {
         throw Msg.fail("Нет ресурса " + res + ". Есть: " + String.join(", ", RES.keySet()));
      }
   }

   /** Для тестов: точка ресурса у игрока, сразу в городе t (как будто её добыли и отдали городу). */
   public TradeService.Point devGive(Player p, String res, Town t) {
      TradeService.Point pt = this.devPoint(p, res);
      pt.holder = "town:" + t.name().toLowerCase(Locale.ROOT);
      this.save();
      this.ctx.effects.invalidate();
      return pt;
   }

   public List<String> describe() {
      List<String> l = new ArrayList<>();

      for (TradeService.Point p : this.points.values()) {
         StructureInstance post = this.postOf(p);
         l.add(
            p.id
               + " "
               + p.res
               + " "
               + p.x
               + " "
               + p.y
               + " "
               + p.z
               + " holder="
               + p.holder
               + " post="
               + (post == null ? "-" : post.def().id() + "#" + post.uid())
         );
      }

      return l;
   }

   public int count() {
      return this.points.size();
   }

   static {
      b("alcohol", "Алкоголь");
      b("barter", "Бартер");
      b("barricade", "Баррикада");
      b("return", "Возврат");
      b("abundance", "Год изобилия");
      b("dirty_money", "Грязные деньги");
      b("greed", "Жадность");
      b("incendiary", "Зажигательная бомба");
      b("fine_art", "Изобразительное искусство");
      b("innovation", "Инновации");
      b("preservative", "Консервант");
      b("medicine", "Медицина");
      b("monopoly", "Монополия");
      b("pleasure_week", "Неделя удовольствия");
      b("granary_poison", "Отравление амбаров");
      b("weapon_component", "Оружейный компонент");
      b("poison", "Отравление");
      b("growth", "Прирост");
      b("science_growth", "Прирост науки");
      b("beekeeping", "Пчеловодство");
      b("extended_search", "Расширенный поиск");
      b("fishing", "Рыбалка");
      b("construction", "Строительство");
      b("hustle", "Суета");
      b("sabotage", "Саботаж");
      b("demand", "Спрос");
      b("fortified_ammo", "Укреплённая амуниция");
      b("improved_tools", "Улучшенные инструменты");
      b("fortified_hives", "Укреплённые ульи");
      b("farm", "Ферма");
      b("export", "Экспорт");
      b("extraction", "Экстракция");
      b("wonder", "Бафф чуда");
      r("silk", "Шёлк", "land", 375.0, "plantation", false, "fortified_ammo", "fine_art");
      r("whales", "Киты", "water", 500.0, "fishing_boat", false, "innovation", "improved_tools", "extraction");
      r("salmon", "Лосось", "water", 250.0, "fishing_boat", false, "fishing", "monopoly", "export");
      r("marble", "Мрамор", "land", 250.0, "ore_mine", false, "fine_art", "construction");
      r("titanium", "Титаниум", "land", 500.0, "ore_mine", false, "fortified_ammo", "return", "weapon_component");
      r("rice", "Рис", "land", 250.0, "plantation", false, "innovation");
      r("tea", "Чай", "land", 250.0, "plantation", false, "monopoly", "innovation");
      r("cocoa", "Какао", "land", 500.0, "plantation", false, "extended_search", "abundance", "preservative");
      r("incense", "Благовония", "land", 250.0, "plantation", false, "medicine", "innovation");
      r("royal_jelly", "Маточное молочко", "land", 500.0, "plantation", false, "medicine", "export", "fortified_hives");
      r("leather", "Кожа", "land", 250.0, "trade_outpost", false, "monopoly", "fine_art");
      r("wax", "Воск", "land", 250.0, "plantation", false, "abundance", "beekeeping", "export");
      r("frankincense", "Ладан", "land", 250.0, "plantation", false, "fine_art", "innovation");
      r("saltpeter", "Селитра", "land", 250.0, "ore_mine", false, "improved_tools", "weapon_component");
      r("tuna", "Тунец", "water", 250.0, "fishing_boat", false, "abundance", "fishing", "export");
      r("coffee", "Кофе", "land", 375.0, "plantation", false, "innovation", "extraction", "hustle");
      r("shrimp", "Креветки", "water", 250.0, "fishing_boat", false, "innovation", "extended_search");
      r("crabs", "Крабы", "water", 250.0, "fishing_boat", false, "greed", "export");
      r("jade", "Нефрит", "land", 250.0, "ore_mine", false, "extended_search", "fine_art", "hustle");
      r("truffles", "Трюфели", "land", 375.0, "trade_outpost", false, "medicine", "pleasure_week");
      r("porcelain", "Фарфор", "land", 500.0, "ore_mine", false, "barter", "monopoly", "pleasure_week");
      r("oranges", "Апельсин", "land", 100.0, "plantation", false, "abundance", "pleasure_week");
      r("cotton", "Хлопок", "land", 125.0, "plantation", false, "fine_art");
      r("diamond", "Алмаз", "land", 500.0, "ore_mine", false, "barter", "science_growth");
      r("olives", "Оливки", "land", 125.0, "plantation", false, "pleasure_week", "demand", "growth");
      r("ivory", "Слоновая кость", "land", 250.0, "trade_outpost", false, "fine_art", "monopoly", "hustle");
      r("buckwheat", "Гречка", "land", 125.0, "trade_outpost", false, "pleasure_week", "greed");
      r("sugar", "Сахар", "land", 250.0, "plantation", false, "preservative", "pleasure_week", "abundance");
      r("tobacco", "Табак", "land", 375.0, "plantation", false, "fine_art", "greed", "monopoly");
      r("poison_ivy", "Ядовитый плющ", "land", 400.0, "plantation", false, "return", "farm");
      r("guarana", "Гуарана", "land", 375.0, "plantation", false, "extraction", "hustle", "medicine");
      r("crystal", "Кристалл", "land", 375.0, "ore_mine", false, "barter", "greed", "monopoly");
      r("horses", "Лошади", "land", 250.0, "trade_outpost", true, "improved_tools", "abundance", "return");
      r("peat", "Торф", "land", 125.0, "plantation", true, "science_growth", "abundance", "growth");
      r("oil", "Нефть", "land", 375.0, "oil_rig", false, "improved_tools", "extraction", "incendiary");
      r("natural_gas", "Природный газ", "land,water", 375.0, "oil_rig", false, "improved_tools", "extraction", "incendiary");
      r("coal", "Уголь", "land", 250.0, "ore_mine", true, "improved_tools", "construction");
      r("limestone", "Известняк", "land", 250.0, "ore_mine", false, "construction", "barricade");
      r("aluminum", "Алюминий", "land", 250.0, "ore_mine", false, "weapon_component", "hustle", "improved_tools");
      r("hemlock", "Болиголов", "land", 375.0, "plantation", false, "granary_poison", "sabotage", "dirty_money", "poison");
      r("spice", "Пряность", "land", 125.0, "plantation", false, "preservative", "demand");
      r("corn", "Кукуруза", "land", 125.0, "plantation", false, "abundance", "preservative");
      r("pearls", "Жемчуг", "water", 375.0, "fishing_boat", false, "monopoly", "greed", "barter");
      r("uranium", "Уран", "land", 500.0, "ore_mine", true, "poison", "hustle");
      r("silver", "Серебро", "land", 125.0, "ore_mine", true, "barter", "pleasure_week");
      r("dyes", "Красители", "land", 250.0, "plantation", false, "demand", "return");
      r("herbs", "Травы", "land", 250.0, "plantation", false, "medicine", "abundance");
      r("grapes", "Виноград", "land", 125.0, "plantation", false, "abundance", "pleasure_week", "demand");
      r("sea_oil", "Морская нефть", "water", 250.0, "oil_rig", false, "incendiary", "science_growth");
      r("copper", "Медь", "land", 125.0, "ore_mine", true, "improved_tools");
      r("sea_salt", "Морская соль", "water", 250.0, "fishing_boat", false, "extended_search", "fine_art");
      r("wine", "Вино", "land", 125.0, "plantation", false, "abundance", "alcohol");
      r("berries", "Ягоды", "land", 250.0, "plantation", false, "pleasure_week", "preservative");
      r("cloves", "Гвоздика", "land", 125.0, "plantation", false, "extended_search", "demand");
      r("papyrus", "Папирус", "land", 125.0, "plantation", false, "innovation", "medicine");
      r("tomes", "Фолианты", "wonder", 500.0, "w_great_library", false, "wonder");
      r("souvenirs", "Сувениры", "wonder", 500.0, "w_globe_theatre", false, "wonder");
      r("gold", "Золото", "wonder", 500.0, "w_pyramid", false, "wonder");
      r("meteorite", "Осколок метеорита", "wonder", 500.0, "w_space_shuttle", false, "wonder");
      r("sea_devil", "Морской дьявол", "wonder", 500.0, "w_ingermanland", false, "wonder");
      r("scriptures", "Религиозные писания", "wonder", 500.0, "w_parthenon", false, "wonder");
      r("world_tree_roots", "Корни мирового древа", "wonder", 500.0, "w_tree_of_life", false, "wonder");
      r("sacrificial_knife", "Нож для жертвоприношений", "wonder", 500.0, "w_chichen_itza", false, "wonder");
      r("black_pearl", "Чёрная жемчужина", "wonder", 500.0, "w_great_lighthouse", false, "wonder");
      r("forbidden_fruit", "Запретный плод", "wonder", 500.0, "w_hanging_gardens", false, "wonder");
      r("ceramic_tiles", "Керамические плиты", "wonder", 500.0, "w_himeji_castle", false, "wonder");
      r("olive_wreath", "Оливковый венок", "wonder", 500.0, "w_statue_of_zeus", false, "wonder");
      r("electronics", "Электроника", "wonder", 500.0, "w_council_of_eight", false, "wonder");
   }

   public static final class Point {
      final String id;
      final String world;
      final int x;
      final int y;
      final int z;
      final String res;
      String holder = "post";
      UUID holo;
      /** Невидимый хитбокс голограммы: клик по ней открывает меню точки. */
      UUID hit;

      Point(String id, String world, int x, int y, int z, String res) {
         this.id = id;
         this.world = world;
         this.x = x;
         this.y = y;
         this.z = z;
         this.res = res;
      }

      public String id() {
         return this.id;
      }

      public String res() {
         return this.res;
      }

      public String holder() {
         return this.holder;
      }

      public String world() {
         return this.world;
      }

      public int x() {
         return this.x;
      }

      public int z() {
         return this.z;
      }
   }

   public record Res(String id, String name, List<String> buffs, String territory, double income, String building, boolean strategic) {
      boolean water() {
         return this.territory.contains("water");
      }

      boolean land() {
         return this.territory.contains("land");
      }

      boolean wonder() {
         return this.territory.equals("wonder");
      }
   }
}
