package dev.civnext.paper.npc;

import dev.civnext.core.civ.Resident;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Ui;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.entity.Villager.Profession;
import org.bukkit.entity.Villager.Type;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * NPC построек. Живые жители стоят только в банках, библиотеке, бараках, на мировом рынке и в чудесах
 * ({@link StructureNpcs#VILLAGER_ROLES}); у остальных зданий вместо жителя висит голограмма-кнопка:
 * вращающаяся иконка, табличка с названием и невидимый хитбокс (Interaction), который ловит ПКМ и ЛКМ.
 * Голограммы не сохраняются в мир (persistent = false) и пересоздаются обходом, когда чанк загружен.
 */
public final class NpcService implements Listener {
   private final CivContext ctx;
   private final NamespacedKey key;
   /** Метка частей голограммы: "role|uid". */
   private final NamespacedKey holoKey;
   private final Set<String> welcomed = new HashSet<>();
   private final Map<String, Location> spots = new HashMap<>();
   /** "role|uid" → [табличка, иконка, хитбокс]. */
   private final Map<String, UUID[]> holos = new HashMap<>();
   private final Map<UUID, Long> lastClick = new HashMap<>();
   private float spin;
   private int sweeps;
   public final StructureNpcs structural;

   public NpcService(CivContext ctx) {
      this.ctx = ctx;
      this.key = new NamespacedKey(ctx.plugin, "npc");
      this.holoKey = new NamespacedKey(ctx.plugin, "npc_holo");
      this.structural = new StructureNpcs(ctx);
   }

   public void start() {
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::sweep, 200L, 100L);
      Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, this::spinIcons, 220L, 20L);
   }

   /** При выключении плагина: убрать голограммы, чтобы после /reload не было дублей. */
   public void stop() {
      for (UUID[] ids : this.holos.values()) {
         removeHolo(ids);
      }

      this.holos.clear();
   }

   private static String title(String type) {
      return StructureNpcs.title(type);
   }

   private static Profession profession(String type) {
      return StructureNpcs.profession(type);
   }

   /** Роль NPC у постройки (null — NPC не нужен). */
   public String roleOf(StructureInstance s) {
      return this.structural.roleOf(s);
   }

   /** Сбросить закэшированную точку стояния (например, после перестройки здания). */
   public void forget(String uid) {
      this.spots.remove(uid);
   }

   public Villager spawn(String type, String id, Location at) {
      return (Villager)at.getWorld().spawn(at, Villager.class, v -> {
         v.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, type + "|" + id);
         v.setAI(false);
         v.setInvulnerable(true);
         v.setSilent(true);
         v.setCollidable(false);
         v.setPersistent(true);
         v.setRemoveWhenFarAway(false);
         v.setCanPickupItems(false);
         v.setProfession(profession(type));
         v.setVillagerType(Type.PLAINS);
         v.setVillagerLevel(5);
         v.setRecipes(List.of());
         v.customName(Ui.plain(title(type)));
         v.setCustomNameVisible(true);
         v.setRestocksToday(0);
      });
   }

   private String tagOf(Entity e) {
      return (String)e.getPersistentDataContainer().get(this.key, PersistentDataType.STRING);
   }

   public boolean isNpc(Entity e) {
      return this.tagOf(e) != null;
   }

   public List<Villager> all() {
      List<Villager> out = new ArrayList<>();

      for (World w : Bukkit.getWorlds()) {
         for (Villager v : w.getEntitiesByClass(Villager.class)) {
            if (this.isNpc(v)) {
               out.add(v);
            }
         }
      }

      return out;
   }

   private void sweep() {
      Set<String> wanted = new HashSet<>();
      Set<String> wantedHolo = new HashSet<>();

      for (StructureInstance s : this.ctx.structures.values()) {
         String role = s.hp() > 0.0 ? this.roleOf(s) : null;
         // у торговых зданий кнопкой служит голограмма ресурсной точки (TradeService)
         if (role == null || role.equals("collector")) {
            continue;
         }

         String id = role + "|" + s.uid();
         boolean live = StructureNpcs.villager(role);
         (live ? wanted : wantedHolo).add(id);
         World wx = Bukkit.getWorld(s.world());
         if (wx == null || !wx.isChunkLoaded(s.cornerX() >> 4, s.cornerZ() >> 4)) {
            continue;
         }

         Location spot = this.spots.get(s.uid());
         if (spot == null) {
            spot = this.spot(s, wx);
            if (spot == null) {
               continue;
            }

            this.spots.put(s.uid(), spot);
         }

         if (wx.isChunkLoaded(spot.getBlockX() >> 4, spot.getBlockZ() >> 4)) {
            if (live) {
               this.ensureVillager(id, role, s, wx, spot);
            } else {
               this.ensureHolo(id, role, s, spot);
            }
         }
      }

      if (this.ctx.plugin.getConfig().getBoolean("npc.guide-at-spawn", true) && !Bukkit.getWorlds().isEmpty()) {
         World w = (World)Bukkit.getWorlds().get(0);
         Location sp = w.getSpawnLocation();
         wanted.add("guide|spawn");
         if (w.isChunkLoaded(sp.getBlockX() >> 4, sp.getBlockZ() >> 4)) {
            boolean has = false;

            for (Entity e : w.getNearbyEntities(sp, 12.0, 12.0, 12.0)) {
               if (e instanceof Villager v && "guide|spawn".equals(this.tagOf(v))) {
                  has = true;
               }
            }

            if (!has) {
               Location at = this.ground(w, sp.getBlockX() + 3, sp.getBlockZ() + 3, sp.getBlockY() + 8);
               if (at != null) {
                  this.spawn("guide", "spawn", at);
               }
            }
         }
      }

      // лишние жители (в т.ч. старые — у зданий, где теперь голограмма) удаляются, как только их чанк загружен
      for (Villager v : this.all()) {
         String tag = this.tagOf(v);
         if (tag != null && !tag.contains("|manual") && !tag.endsWith("|spawn") && !wanted.contains(tag)) {
            v.remove();
         }
      }

      Iterator<Entry<String, UUID[]>> it = this.holos.entrySet().iterator();

      while (it.hasNext()) {
         Entry<String, UUID[]> e = it.next();
         if (!wantedHolo.contains(e.getKey())) {
            removeHolo(e.getValue());
            it.remove();
         }
      }

      if (this.sweeps++ % 6 == 0) {
         this.purgeStrayHolos();
      }
   }

   private void ensureVillager(String id, String role, StructureInstance s, World wx, Location spot) {
      List<Villager> have = new ArrayList<>();

      for (Entity e : wx.getNearbyEntities(spot, 64.0, 48.0, 64.0)) {
         if (e instanceof Villager v && id.equals(this.tagOf(v))) {
            have.add(v);
         }
      }

      if (have.isEmpty()) {
         this.spawn(role, s.uid(), spot);
         return;
      }

      for (int i = 1; i < have.size(); i++) {
         have.get(i).remove();
      }

      Villager v = have.get(0);
      if (v.getLocation().distanceSquared(spot) > 4.0) {
         v.teleport(spot);
      }

      // жители, заспавненные старой сборкой, носят имя с «кракозябрами» — переименовываем на лету
      Component name = Ui.plain(title(role));
      if (!name.equals(v.customName())) {
         v.customName(name);
      }
   }

   // ---------------------------------------------------------------- голограммы

   private void ensureHolo(String id, String role, StructureInstance s, Location spot) {
      UUID[] ids = this.holos.get(id);
      if (ids != null) {
         Entity hit = Bukkit.getEntity(ids[2]);
         boolean whole = hit != null && hit.isValid() && valid(ids[0]) && valid(ids[1]);
         if (whole && hit.getLocation().distanceSquared(spot) <= 1.0) {
            return;
         }

         removeHolo(ids);
      }

      this.holos.put(id, this.spawnHolo(role, s, spot));
   }

   private UUID[] spawnHolo(String role, StructureInstance s, Location spot) {
      World w = spot.getWorld();
      String tag = role + "|" + s.uid();
      Location base = spot.clone();
      base.setYaw(0.0F);
      base.setPitch(0.0F);
      // раскладка по высоте свободного места над точкой: иконка сверху, табличка под ней
      double top = Math.min(headroom(spot) - 0.1, 2.6);
      double iconY = top - 0.3;
      double textY = top - 1.5;
      TextDisplay text = (TextDisplay)w.spawn(base.clone().add(0.0, textY, 0.0), TextDisplay.class, e -> {
         e.setPersistent(false);
         e.setBillboard(Billboard.CENTER);
         e.text(Ui.plain(title(role) + "\n§f" + s.def().nameRu() + "\n§a▶ ПКМ — открыть"));
         e.setAlignment(TextDisplay.TextAlignment.CENTER);
         e.setBackgroundColor(Color.fromARGB(150, 12, 12, 20));
         e.setShadowed(true);
         e.setLineWidth(220);
         e.setViewRange(0.5F);
         e.setBrightness(new Display.Brightness(15, 15));
         e.getPersistentDataContainer().set(this.holoKey, PersistentDataType.STRING, tag);
      });
      ItemDisplay icon = (ItemDisplay)w.spawn(base.clone().add(0.0, iconY, 0.0), ItemDisplay.class, e -> {
         e.setPersistent(false);
         e.setItemStack(new ItemStack(StructureNpcs.icon(role)));
         e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
         e.setBillboard(Billboard.FIXED);
         e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.55F), new Quaternionf()));
         e.setViewRange(0.5F);
         e.setBrightness(new Display.Brightness(15, 15));
         e.getPersistentDataContainer().set(this.holoKey, PersistentDataType.STRING, tag);
      });
      Interaction hit = (Interaction)w.spawn(base, Interaction.class, e -> {
         e.setPersistent(false);
         e.setInteractionWidth(1.2F);
         e.setInteractionHeight((float)Math.max(1.0, top));
         e.setResponsive(true);
         e.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, tag);
         e.getPersistentDataContainer().set(this.holoKey, PersistentDataType.STRING, tag);
      });
      return new UUID[]{text.getUniqueId(), icon.getUniqueId(), hit.getUniqueId()};
   }

   /** Сколько блоков воздуха над точкой (до 4): под низкий потолок голограмма сжимается. */
   private static double headroom(Location spot) {
      Block feet = spot.getBlock();

      for (int dy = 1; dy <= 4; dy++) {
         if (feet.getRelative(0, dy, 0).getType().isSolid()) {
            return dy;
         }
      }

      return 4.0;
   }

   private static boolean valid(UUID id) {
      Entity e = Bukkit.getEntity(id);
      return e != null && e.isValid();
   }

   private static void removeHolo(UUID[] ids) {
      for (UUID id : ids) {
         Entity e = Bukkit.getEntity(id);
         if (e != null) {
            e.remove();
         }
      }
   }

   /** Части голограмм, которые не числятся в карте (остались после /reload), — убрать. */
   private void purgeStrayHolos() {
      Set<UUID> known = new HashSet<>();

      for (UUID[] ids : this.holos.values()) {
         known.addAll(List.of(ids));
      }

      for (World w : Bukkit.getWorlds()) {
         for (Entity e : w.getEntitiesByClasses(Interaction.class, TextDisplay.class, ItemDisplay.class)) {
            if (e.getPersistentDataContainer().has(this.holoKey, PersistentDataType.STRING) && !known.contains(e.getUniqueId())) {
               e.remove();
            }
         }
      }
   }

   /** Медленное вращение иконок; интерполяция клиента делает его плавным. */
   private void spinIcons() {
      if (!this.holos.isEmpty()) {
         this.spin = (this.spin + 90.0F) % 360.0F;
         Quaternionf q = new Quaternionf().rotateY((float)Math.toRadians(this.spin));

         for (UUID[] ids : this.holos.values()) {
            if (Bukkit.getEntity(ids[1]) instanceof ItemDisplay d) {
               Transformation t = d.getTransformation();
               d.setInterpolationDelay(0);
               d.setInterpolationDuration(20);
               d.setTransformation(new Transformation(t.getTranslation(), q, t.getScale(), t.getRightRotation()));
            }
         }
      }
   }

   // ---------------------------------------------------------------- точка стояния

   private Location spot(StructureInstance s, World w) {
      int sx = s.def().footprint().chunksA * 16;
      int sz = s.def().footprint().chunksB * 16;
      int cx = s.cornerX();
      int cz = s.cornerZ();

      for (int x = cx; x < cx + sx; x += 16) {
         for (int z = cz; z < cz + sz; z += 16) {
            if (!w.isChunkLoaded(x >> 4, z >> 4)) {
               return null;
            }
         }
      }

      double mx = cx + sx / 2.0;
      double mz = cz + sz / 2.0;
      Block best = null;
      double bestScore = Double.MAX_VALUE;

      for (int y = s.cornerY(); y < s.cornerY() + 40; y++) {
         for (int x = cx; x < cx + sx; x++) {
            for (int z = cz; z < cz + sz; z++) {
               Block b = w.getBlockAt(x, y, z);
               if (Tag.ALL_SIGNS.isTagged(b.getType())) {
                  double score = (y - s.cornerY()) * 100 + Math.hypot(x - mx, z - mz);
                  if (score < bestScore) {
                     bestScore = score;
                     best = b;
                  }
               }
            }
         }
      }

      if (best != null) {
         Location pick = null;
         double pd = Double.MAX_VALUE;

         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               for (int dy = 1; dy >= -3; dy--) {
                  Block feet = best.getRelative(dx, dy, dz);
                  if (insideStanding(feet, cx, cz, sx, sz)) {
                     double d = dx * dx + dz * dz + Math.abs(dy) * 0.5;
                     if (d < pd) {
                        pd = d;
                        pick = feet.getLocation().add(0.5, 0.0, 0.5);
                     }
                  }
               }
            }
         }

         if (pick != null) {
            pick.setDirection(best.getLocation().add(0.5, 0.0, 0.5).toVector().subtract(pick.toVector()).setY(0));
            return pick;
         }
      }

      for (int rr = 0; rr < Math.max(sx, sz) / 2; rr++) {
         for (int dx = -rr; dx <= rr; dx++) {
            for (int dz = -rr; dz <= rr; dz++) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) == rr) {
                  int x = (int)mx + dx;
                  int z = (int)mz + dz;

                  for (int y = s.cornerY() + 1; y < s.cornerY() + 12; y++) {
                     Block feet = w.getBlockAt(x, y, z);
                     if (insideStanding(feet, cx, cz, sx, sz)) {
                        return feet.getLocation().add(0.5, 0.0, 0.5);
                     }
                  }
               }
            }
         }
      }

      return this.outsideSpot(s, w, sx, sz, cx, cz);
   }

   private static boolean insideStanding(Block feet, int cx, int cz, int sx, int sz) {
      int x = feet.getX();
      int z = feet.getZ();
      if (x >= cx + 1 && z >= cz + 1 && x <= cx + sx - 2 && z <= cz + sz - 2) {
         if (feet.getType().isAir()
            && feet.getRelative(0, 1, 0).getType().isAir()
            && feet.getRelative(0, -1, 0).isCollidable()
            && !Tag.ALL_SIGNS.isTagged(feet.getRelative(0, -1, 0).getType())) {
            for (int up = 2; up <= 16; up++) {
               if (feet.getRelative(0, up, 0).getType().isSolid()) {
                  return true;
               }
            }

            return false;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private Location outsideSpot(StructureInstance s, World w, int sx, int sz, int cx, int cz) {
      int[][] cands = new int[][]{
         {cx - 2, cz + sz / 2}, {cx + sx + 1, cz + sz / 2}, {cx + sx / 2, cz - 2}, {cx + sx / 2, cz + sz + 1}, {cx - 3, cz - 3}, {cx + sx + 2, cz + sz + 2}
      };

      for (int[] c : cands) {
         Location l = this.ground(w, c[0], c[1], s.cornerY() + 6);
         if (l != null) {
            return l;
         }
      }

      return null;
   }

   private Location ground(World w, int x, int z, int fromY) {
      if (!w.isChunkLoaded(x >> 4, z >> 4)) {
         return null;
      }

      for (int y = fromY; y > fromY - 14; y--) {
         Block b = w.getBlockAt(x, y, z);
         if (b.getType().isSolid() && !b.isLiquid() && w.getBlockAt(x, y + 1, z).isPassable() && w.getBlockAt(x, y + 2, z).isPassable()) {
            return new Location(w, x + 0.5, y + 1, z + 0.5);
         }
      }

      return null;
   }

   // ---------------------------------------------------------------- клики

   @EventHandler(priority = EventPriority.HIGH)
   public void onInteract(PlayerInteractEntityEvent e) {
      Entity ent = e.getRightClicked();
      String tag = !(ent instanceof Villager) && !(ent instanceof Interaction) ? null : this.tagOf(ent);
      if (tag != null) {
         e.setCancelled(true);
         if (e.getHand() == EquipmentSlot.HAND) {
            this.use(e.getPlayer(), ent, tag);
         }
      }
   }

   /** ЛКМ по голограмме тоже открывает меню — как по кнопке. */
   @EventHandler(priority = EventPriority.HIGH)
   public void onAttack(PrePlayerAttackEntityEvent e) {
      if (e.getAttacked() instanceof Interaction hit) {
         String tag = this.tagOf(hit);
         if (tag != null) {
            e.setCancelled(true);
            this.use(e.getPlayer(), hit, tag);
         }
      }
   }

   private void use(Player p, Entity ent, String tag) {
      long now = System.currentTimeMillis();
      Long last = this.lastClick.put(p.getUniqueId(), now);
      if (last == null || now - last >= 350L) {
         int bar = tag.indexOf(124);
         String type = tag.substring(0, bar);
         String id = tag.substring(bar + 1);
         if (ent instanceof Villager v) {
            Location l = v.getLocation();
            l.setDirection(p.getLocation().toVector().subtract(l.toVector()));
            v.teleport(l);
         } else {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4F, 1.3F);
         }

         try {
            StructureInstance si = this.ctx.structures.get(id);
            if (si != null && !StructureNpcs.DIALOG_ROLES.contains(type)) {
               this.structural.interact(p, type, si);
            } else {
               this.ctx.dialogs.talk(p, type);
            }
         } catch (Msg.Fail f) {
            Msg.err(p, f.getMessage());
         }
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onDamage(EntityDamageEvent e) {
      if (this.isNpc(e.getEntity())) {
         e.setCancelled(true);
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      Resident r = this.ctx.civ.resident(p);
      if (!r.toggled("guide-seen")) {
         r.toggles().add("guide-seen");
         Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
            if (p.isOnline()) {
               Msg.info(p, "§bПроводник§r: добро пожаловать! Я расскажу, как устроен мир. Нажмите §f/res guide§r или найдите меня у спавна.");
               this.ctx.dialogs.talk(p, "guide");
            }
         }, 80L);
      }
   }

   public int clearAll() {
      int n = 0;

      for (Villager v : this.all()) {
         v.remove();
         n++;
      }

      n += this.holos.size();
      this.stop();
      this.purgeStrayHolos();
      return n;
   }

   /** Счётчик по ролям: жители — как есть, голограммы — с пометкой «(голограмма)». */
   public Map<String, Integer> counts() {
      Map<String, Integer> m = new HashMap<>();

      for (Villager v : this.all()) {
         String tag = this.tagOf(v);
         m.merge(tag.substring(0, tag.indexOf(124)), 1, Integer::sum);
      }

      for (Entry<String, UUID[]> e : this.holos.entrySet()) {
         if (valid(e.getValue()[2])) {
            m.merge(e.getKey().substring(0, e.getKey().indexOf(124)) + " (голограмма)", 1, Integer::sum);
         }
      }

      return m;
   }
}
