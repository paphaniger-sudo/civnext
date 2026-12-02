package dev.civnext.paper.civ;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.ConsumeLevel;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.foundation.FoundationReport;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.world.TemplateRepository;
import dev.civnext.paper.world.WorldSampler;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.Bisected.Half;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class CampService {
   private static final BlockFace[] ROT16 = new BlockFace[]{
      BlockFace.SOUTH,
      BlockFace.SOUTH_SOUTH_WEST,
      BlockFace.SOUTH_WEST,
      BlockFace.WEST_SOUTH_WEST,
      BlockFace.WEST,
      BlockFace.WEST_NORTH_WEST,
      BlockFace.NORTH_WEST,
      BlockFace.NORTH_NORTH_WEST,
      BlockFace.NORTH,
      BlockFace.NORTH_NORTH_EAST,
      BlockFace.NORTH_EAST,
      BlockFace.EAST_NORTH_EAST,
      BlockFace.EAST,
      BlockFace.EAST_SOUTH_EAST,
      BlockFace.SOUTH_EAST,
      BlockFace.SOUTH_SOUTH_EAST
   };
   private static final BlockFace[] ROT4 = new BlockFace[]{BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH, BlockFace.EAST};
   private final CivContext ctx;
   private final CivRegistry reg;

   public CampService(CivContext ctx) {
      this.ctx = ctx;
      this.reg = ctx.civ;
   }

   private int cfgInt(String k, int d) {
      return this.ctx.plugin.getConfig().getInt("camp." + k, d);
   }

   private double cfgD(String k, double d) {
      return this.ctx.plugin.getConfig().getDouble("camp." + k, d);
   }

   public int maxFirepoints() {
      return this.cfgInt("firepoints", 24);
   }

   public int controlHp() {
      return this.cfgInt("control-hp", 70);
   }

   public long raidLengthMs() {
      return (long)(this.cfgD("raid-length-hours", 2.0) * 3600000.0);
   }

   public double upgradeCost(String up) {
      return this.cfgD("upgrades." + up, 500.0);
   }

   public ConsumeLevel longhouse(Camp c) {
      Map<Integer, ConsumeLevel.Level> t = new HashMap<>();
      List<Map<?, ?>> list = this.ctx.plugin.getConfig().getMapList("camp.longhouse-levels");
      if (list.isEmpty()) {
         t.put(1, new ConsumeLevel.Level(1, 1, 5, 15.0));
         t.put(2, new ConsumeLevel.Level(2, 2, 10, 40.0));
         t.put(3, new ConsumeLevel.Level(3, 4, 15, 80.0));
         t.put(4, new ConsumeLevel.Level(4, 7, 24, 150.0));
      } else {
         for (Map<?, ?> m : list) {
            int lv = ((Number)m.get("level")).intValue();
            t.put(
               lv, new ConsumeLevel.Level(lv, ((Number)m.get("bread")).intValue(), ((Number)m.get("count")).intValue(), ((Number)m.get("coins")).doubleValue())
            );
         }
      }

      ConsumeLevel cl = new ConsumeLevel(t);
      cl.restore(c.longhouseLevel(), c.longhouseCount());
      return cl;
   }

   private StructureDef campDef() {
      StructureDef d = this.ctx.catalog.get("camp");
      if (d == null) {
         throw Msg.fail("В каталоге построек нет лагеря (structures.yml).");
      } else {
         return d;
      }
   }

   private Template template(String dir) {
      try {
         return this.ctx.templates.resolve(this.campDef(), this.ctx.templateFolders.get("camp"), dir).template();
      } catch (IOException e) {
         throw Msg.fail("Нет шаблона лагеря: " + e.getMessage());
      }
   }

   private static String dirOf(String file) {
      String d = file.replaceAll(".*_(north|south|east|west)\\..*", "$1");
      return d.equals(file) ? "south" : d;
   }

   public void startFounding(Player p) {
      Resident r = this.reg.resident(p);
      String block = Roles.joinBlocker(r, "camp");
      if (block != null) {
         throw Msg.fail("Нельзя основать лагерь: " + block + ".");
      }

      CampService.Placement pl = this.placement(p);
      pl.check(p);
      Ui.input(
         p,
         "§6Основание лагеря",
         List.of(
            "§7Место подходит: " + pl.t.sizeX() + "×" + pl.t.sizeZ() + " блоков перед вами.",
            "§7Лагерь нужно топить: §f4 угля в час§7 в печи у костра.",
            "§7Рейд: ежедневно 2 часа до времени постройки, первые 22 часа — защита."
         ),
         "Название лагеря",
         "",
         24,
         this::found
      );
   }

   private void found(Player p, String name) {
      if (!Msg.validName(name)) {
         throw Msg.fail("Название: 3–24 символа, буквы, цифры, _ и -.");
      }

      if (this.reg.camp(name) != null) {
         throw Msg.fail("Лагерь «" + name + "» уже есть.");
      }

      Resident r = this.reg.resident(p);
      String block = Roles.joinBlocker(r, "camp");
      if (block != null) {
         throw Msg.fail("Нельзя основать лагерь: " + block + ".");
      }

      ItemStack hand = p.getInventory().getItemInMainHand();
      ItemDef d = this.ctx.items.defOf(hand);
      if (d != null && d.flag("found-camp")) {
         CampService.Placement pl = this.placement(p);
         pl.check(p);
         hand.setAmount(hand.getAmount() - 1);
         World w = p.getWorld();
         String key = "camp_" + name.toLowerCase(Locale.ROOT);

         try {
            this.ctx.undo.save(key, w, pl.x, pl.y, pl.z, pl.t.sizeX(), pl.t.sizeY(), pl.t.sizeZ());
         } catch (IOException e) {
            this.ctx.plugin.getLogger().warning("Снимок местности лагеря не сохранён: " + e.getMessage());
         }

         long now = System.currentTimeMillis();
         Camp c = new Camp(name, p.getUniqueId(), w.getName(), pl.x, pl.y, pl.z, pl.file, now, this.maxFirepoints(), this.controlHp());
         this.reg.camps.put(name.toLowerCase(Locale.ROOT), c);
         r.setCamp(c.name());
         this.reg.addShape(Shape.of("camp:" + c.name().toLowerCase(Locale.ROOT), w.getName(), pl.x, pl.y, pl.z, pl.t));
         Msg.info(p, "Строю лагерь «" + name + "»…");
         this.ctx.paster.paste(pl.t, w, pl.x, pl.y, pl.z, markers -> {
            this.bind(c, true);
            Msg.ok(p, "Лагерь «" + name + "» основан! Положите уголь в печи у костра (4 угля в час).");
            p.sendMessage("§7  /camp — команды лагеря, /camp info — состояние, /camp undo — отменить в течение " + this.cfgInt("undo-minutes", 10) + " мин.");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
         });
      } else {
         throw Msg.fail("Держите в руке Дверь лагеря.");
      }
   }

   private CampService.Placement placement(Player p) {
      String dir = facing(p);

      TemplateRepository.Resolved res;
      try {
         res = this.ctx.templates.resolve(this.campDef(), this.ctx.templateFolders.get("camp"), dir);
      } catch (IOException e) {
         throw Msg.fail("Нет шаблона лагеря: " + e.getMessage());
      }

      Template t = res.template();
      Location l = p.getLocation();
      int[] corner = ChunkGrid.cornerInFront(l.getBlockX(), l.getBlockZ(), dir, t.chunksX(), t.chunksZ());
      int y = l.getBlockY() - 1;
      World w = p.getWorld();
      List<String> problems = new ArrayList<>();
      if (l.getY() >= 200.0) {
         problems.add("слишком высоко");
      }

      if (y + t.sizeY() >= w.getMaxHeight()) {
         problems.add("постройка упрётся в потолок мира");
      }

      if (y < w.getMinHeight() + 5) {
         problems.add("слишком глубоко");
      }

      double minSpawn = this.cfgD("min-distance-from-spawn", 1000.0);
      if (!p.isOp() && w.getSpawnLocation().distance(l) < minSpawn) {
         problems.add("слишком близко к спавну (нужно " + (int)minSpawn + " блоков)");
      }

      label99:
      for (int cx = corner[0] >> 4; cx < (corner[0] >> 4) + t.chunksX(); cx++) {
         for (int cz = corner[1] >> 4; cz < (corner[1] >> 4) + t.chunksZ(); cz++) {
            Town town = this.cultureOwner(w.getName(), cx, cz);
            if (town != null) {
               problems.add("здесь культура города " + town.name() + " — лагерь можно ставить только в дикой местности");
               break label99;
            }
         }
      }

      Shape other = this.reg.overlapping(w.getName(), corner[0], y, corner[1], t.sizeX(), t.sizeY(), t.sizeZ());
      if (other != null) {
         problems.add("мешает другая постройка (" + other.owner() + ")");
      }

      if (problems.isEmpty()) {
         label83:
         for (int dx = 0; dx < t.sizeX(); dx++) {
            for (int dz = 0; dz < t.sizeZ(); dz++) {
               for (int dy = 0; dy < t.sizeY(); dy++) {
                  Material m = w.getBlockAt(corner[0] + dx, y + dy, corner[1] + dz).getType();
                  if (m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL || m.name().endsWith("SHULKER_BOX")) {
                     problems.add("на месте лагеря стоит сундук — уберите его");
                     break label83;
                  }
               }
            }
         }

         FoundationReport rep = this.ctx.validator.validate(t.bottomLayer(), corner[0], y, corner[1], new WorldSampler(w, this.ctx.reinforcement));
         if (!rep.valid()) {
            problems.add(
               "под лагерем мало прочных блоков (нужно 80% на уровне ваших ног; слой y=" + rep.firstBadY() + ") — выберите ровное место без пещер и воды"
            );
         }
      }

      return new CampService.Placement(t, res.file().getName(), corner[0], y, corner[1], problems);
   }

   public Town cultureOwner(String world, int cx, int cz) {
      return this.ctx.townAtChunk(world, cx, cz);
   }

   static String facing(Player p) {
      return switch (p.getFacing()) {
         case NORTH -> "north";
         case SOUTH -> "south";
         case WEST -> "west";
         default -> "east";
      };
   }

   public void bind(Camp c, boolean applyBlocks) {
      Template t = this.template(dirOf(c.templateFile()));
      this.reg.addShape(Shape.of("camp:" + c.name().toLowerCase(Locale.ROOT), c.world(), c.x(), c.y(), c.z(), t));
      CampRuntime rt = new CampRuntime();
      Map<CampRuntime.Pos, TemplateBlock> signs = new HashMap<>();

      for (TemplateBlock b : t.markers()) {
         CampRuntime.Pos pos = new CampRuntime.Pos(c.world(), c.x() + b.x(), c.y() + b.y(), c.z() + b.z());
         signs.put(pos, b);
         String id = keyOf(b, "id");
         switch (b.marker()) {
            case "firepit":
               rt.firepit.put(id == null ? rt.firepit.size() : Integer.parseInt(id), pos);
               break;
            case "firefurnace":
               rt.furnaces.add(pos);
               break;
            case "foodinput":
               rt.foodChests.add(pos);
               break;
            case "door":
               rt.doors.add(pos);
               break;
            case "growth":
               rt.growth.add(pos);
               break;
            case "gardensign":
               rt.gardenSigns.add(pos);
               break;
            case "fire":
               rt.fires.add(pos);
               break;
            case "control":
               rt.control = pos;
               break;
            case "sifter":
               if ("1".equals(id)) {
                  rt.sifterOut = pos;
               } else {
                  rt.sifterIn = pos;
               }
         }
      }

      this.reg.campRuntime.put(c.name().toLowerCase(Locale.ROOT), rt);
      if (applyBlocks) {
         this.applyMarkers(c, rt, signs);
      }

      this.updateFirepit(c);
      this.updateHologram(c);
   }

   private static String keyOf(TemplateBlock b, String k) {
      if (b.signLines() == null) {
         return null;
      }

      for (String l : b.signLines()) {
         if (l != null && l.startsWith(k + ":")) {
            return l.substring(k.length() + 1).trim();
         }
      }

      return null;
   }

   public CampRuntime runtime(Camp c) {
      return this.reg.campRuntime.get(c.name().toLowerCase(Locale.ROOT));
   }

   public void refresh(Camp c) {
      Template t = this.template(dirOf(c.templateFile()));
      CampRuntime rt = this.runtime(c);
      Map<CampRuntime.Pos, TemplateBlock> signs = new HashMap<>();

      for (TemplateBlock b : t.markers()) {
         signs.put(new CampRuntime.Pos(c.world(), c.x() + b.x(), c.y() + b.y(), c.z() + b.z()), b);
      }

      this.applyMarkers(c, rt, signs);
      this.updateFirepit(c);
      this.updateHologram(c);
   }

   private void applyMarkers(Camp c, CampRuntime rt, Map<CampRuntime.Pos, TemplateBlock> signs) {
      for (Entry<CampRuntime.Pos, TemplateBlock> e : signs.entrySet()) {
         Block b = e.getKey().block();
         if (b != null) {
            TemplateBlock tb = e.getValue();
            int rot = tb.legacyData() & 15;
            switch (tb.marker()) {
               case "door":
                  placeDoor(b, ROT4[Math.round(rot / 4.0F) % 4]);
                  break;
               case "firefurnace":
                  directional(b, Material.FURNACE, ROT4[Math.round(rot / 4.0F) % 4]);
                  break;
               case "foodinput":
                  if (c.has("longhouse")) {
                     directional(b, Material.CHEST, ROT4[Math.round(rot / 4.0F) % 4]);
                  } else {
                     sign(b, rot, "Большой дом", "отключён", "улучшите:", "/camp upgrade");
                  }
                  break;
               case "sifter":
                  if (c.has("sifter")) {
                     directional(b, Material.CHEST, ROT4[Math.round(rot / 4.0F) % 4]);
                  } else {
                     sign(b, rot, "Дробилка", "отключена", "улучшите:", "/camp upgrade");
                  }
                  break;
               case "gardensign":
                  if (c.has("garden")) {
                     b.setType(Material.AIR, false);
                  } else {
                     sign(b, rot, "Сад отключён", "улучшите:", "/camp upgrade", "");
                  }
                  break;
               case "growth":
                  b.setType(c.has("garden") ? Material.FARMLAND : Material.COARSE_DIRT, false);
                  break;
               case "fire":
                  b.setType(Material.FIRE, false);
                  break;
               case "control":
                  b.setType(Material.OBSIDIAN, false);
               case "firepit":
                  break;
               default:
                  if (tb.signLines() != null) {
                     sign(b, rot, tb.signLines()[0].replace("/", ""), tb.signLines()[1], tb.signLines()[2], tb.signLines()[3]);
                  }
            }
         }
      }
   }

   private static void placeDoor(Block bottom, BlockFace face) {
      Block top = bottom.getRelative(BlockFace.UP);
      Door lower = (Door)Material.OAK_DOOR.createBlockData();
      lower.setFacing(face);
      lower.setHalf(Half.BOTTOM);
      Door upper = (Door)lower.clone();
      upper.setHalf(Half.TOP);
      bottom.setBlockData(lower, false);
      top.setBlockData(upper, false);
   }

   private static void directional(Block b, Material m, BlockFace face) {
      if (b.getType() != m) {
         BlockData d = m.createBlockData();
         if (d instanceof Directional dir && dir.getFaces().contains(face)) {
            dir.setFacing(face);
         }

         b.setBlockData(d, false);
      }
   }

   private static void sign(Block b, int rot, String... lines) {
      BlockData d = Material.OAK_SIGN.createBlockData();
      if (d instanceof Rotatable r) {
         r.setRotation(ROT16[rot & 15]);
      }

      b.setBlockData(d, false);
      if (b.getState() instanceof Sign s) {
         for (int i = 0; i < 4 && i < lines.length; i++) {
            s.getSide(Side.FRONT).line(i, Component.text(lines[i] == null ? "" : lines[i]));
         }

         s.setWaxed(true);
         s.update(true, false);
      }
   }

   public void updateFirepit(Camp c) {
      CampRuntime rt = this.runtime(c);
      if (rt != null && !rt.firepit.isEmpty()) {
         int lit = (int)((double)Math.max(0, c.firepoints()) / this.maxFirepoints() * rt.firepit.size());
         int i = 0;

         for (CampRuntime.Pos pos : rt.firepit.values()) {
            Block b = pos.block();
            if (b != null) {
               Material want = i++ < lit ? Material.FIRE : Material.AIR;
               if (b.getType() != want) {
                  b.setType(want, false);
               }
            }
         }
      }
   }

   public void updateHologram(Camp c) {
      CampRuntime rt = this.runtime(c);
      if (rt != null && rt.control != null) {
         Location loc = rt.control.center();
         if (loc != null && loc.isChunkLoaded()) {
            TextDisplay td = (rt.hologram == null ? null : Bukkit.getEntity(rt.hologram)) instanceof TextDisplay t
               ? t
               : (TextDisplay)loc.getWorld().spawn(loc.clone().add(0.0, 1.2, 0.0), TextDisplay.class, tx -> {
                  tx.setBillboard(Billboard.CENTER);
                  tx.setPersistent(false);
                  tx.setSeeThrough(true);
               });
            rt.hologram = td.getUniqueId();
            td.text(
               ((TextComponent)((TextComponent)((TextComponent)Component.text("Лагерь «" + c.name() + "»", NamedTextColor.GOLD).append(Component.newline()))
                        .append(Component.text("Контрольный блок: " + c.controlHp() + " / " + this.controlHp(), NamedTextColor.RED)))
                     .append(Component.newline()))
                  .append(Component.text("Огонь: " + Math.max(0, c.firepoints()) + " / " + this.maxFirepoints(), NamedTextColor.YELLOW))
            );
         }
      }
   }

   public void hourly() {
      for (Camp c : List.copyOf(this.reg.camps.values())) {
         try {
            this.fire(c);
            if (this.reg.camp(c.name()) != null && c.has("longhouse")) {
               this.longhouseTick(c);
            }
         } catch (RuntimeException e) {
            this.ctx.plugin.getLogger().warning("Лагерь " + c.name() + ": " + e);
         }
      }
   }

   private void fire(Camp c) {
      CampRuntime rt = this.runtime(c);
      if (rt != null) {
         int need = this.cfgInt("coal-per-hour", 4);
         int have = 0;

         for (CampRuntime.Pos pos : rt.furnaces) {
            have += count(inventory(pos), Material.COAL, Material.CHARCOAL);
         }

         boolean burned = have >= need;
         if (burned) {
            int left = need;

            for (CampRuntime.Pos pos : rt.furnaces) {
               left = take(inventory(pos), left, Material.COAL, Material.CHARCOAL);
            }
         }

         boolean dies = c.fireTick(burned, this.maxFirepoints());
         if (!burned) {
            this.tell(
               c,
               "§eВ печах нет угля! Огонь лагеря слабеет: "
                  + Math.max(0, c.firepoints())
                  + " / "
                  + this.maxFirepoints()
                  + (c.firepoints() < this.maxFirepoints() * 0.3 ? " §c§lЛагерь скоро сгорит!" : "")
            );
         }

         if (dies) {
            this.tell(c, "§c§lОгонь погас — лагерь «" + c.name() + "» сгорел.");
            this.destroy(c, true);
         } else {
            this.updateFirepit(c);
            this.updateHologram(c);
         }
      }
   }

   private void longhouseTick(Camp c) {
      CampRuntime rt = this.runtime(c);
      if (rt != null && !rt.foodChests.isEmpty()) {
         ConsumeLevel cl = this.longhouse(c);
         int bread = 0;

         for (CampRuntime.Pos pos : rt.foodChests) {
            bread += count(inventory(pos), Material.BREAD);
         }

         int available = bread;
         ConsumeLevel.Level before = cl.current();
         int need = cl.needed();
         ConsumeLevel.Result res = cl.tick(available, n -> available - need >= n);
         if (res != ConsumeLevel.Result.STARVE && res != ConsumeLevel.Result.LEVELDOWN && res != ConsumeLevel.Result.STAGNATE) {
            int left = need;

            for (CampRuntime.Pos pos : rt.foodChests) {
               left = take(inventory(pos), left, Material.BREAD);
            }
         }

         c.setLonghouse(cl.level(), cl.count());
         if (!ConsumeLevel.pays(res)) {
            this.tell(c, "§eБольшой дом голодает " + cl.countString() + ": положите хлеб в сундук Большого дома.");
         } else {
            ConsumeLevel.Level paid = res == ConsumeLevel.Result.LEVELUP ? before : cl.current();
            Resident owner = this.reg.resident(c.owner());
            if (owner != null) {
               owner.deposit(paid.coins());
            }

            ItemStack token = this.ctx.items.create(this.ctx.items.catalog().get("mat_token_of_leadership"), 1, c.name());
            Inventory inv = inventory(rt.foodChests.get(0));
            if (inv != null) {
               inv.addItem(new ItemStack[]{token})
                  .values()
                  .forEach(rest -> rt.foodChests.get(0).block().getWorld().dropItemNaturally(rt.foodChests.get(0).center(), rest));
            }
            String state = switch (res) {
               case LEVELUP -> "§aповысил уровень до " + cl.level();
               case MAXED -> "§aна максимуме " + cl.countString();
               default -> "§aрастёт " + cl.countString();
            };
            this.tell(c, "§aБольшой дом " + state + "§a: +" + Msg.coins(paid.coins()) + " владельцу и жетон лидерства в сундуке.");
         }
      }
   }

   public void sifterTick() {
      double gold = this.cfgD("sifter.gold-nugget-chance", 0.1);
      double iron = this.cfgD("sifter.iron-ingot-chance", 0.025);

      for (Camp c : this.reg.camps.values()) {
         if (c.has("sifter")) {
            CampRuntime rt = this.runtime(c);
            if (rt != null && rt.sifterIn != null && rt.sifterOut != null && loaded(rt.sifterIn) && loaded(rt.sifterOut)) {
               Inventory in = inventory(rt.sifterIn);
               Inventory out = inventory(rt.sifterOut);
               if (in != null && out != null && out.firstEmpty() >= 0 && in.containsAtLeast(new ItemStack(Material.COBBLESTONE), 1)) {
                  in.removeItem(new ItemStack[]{new ItemStack(Material.COBBLESTONE, 1)});
                  double roll = ThreadLocalRandom.current().nextDouble();
                  Material m = roll < gold ? Material.GOLD_NUGGET : (ThreadLocalRandom.current().nextDouble() < iron ? Material.IRON_INGOT : Material.GRAVEL);
                  out.addItem(new ItemStack[]{new ItemStack(m)});
               }
            }
         }
      }
   }

   private static boolean loaded(CampRuntime.Pos p) {
      World w = Bukkit.getWorld(p.world());
      return w != null && w.isChunkLoaded(p.x() >> 4, p.z() >> 4);
   }

   private static Inventory inventory(CampRuntime.Pos pos) {
      Block b = pos.block();
      if (b == null || !b.getWorld().isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
         if (b == null) {
            return null;
         }

         b.getWorld().getChunkAt(pos.x() >> 4, pos.z() >> 4);
      }

      return b.getState() instanceof Container ct ? ct.getInventory() : null;
   }

   private static int count(Inventory inv, Material... mats) {
      if (inv == null) {
         return 0;
      }

      int n = 0;

      for (ItemStack st : inv.getContents()) {
         if (st != null) {
            for (Material m : mats) {
               if (st.getType() == m) {
                  n += st.getAmount();
               }
            }
         }
      }

      return n;
   }

   private static int take(Inventory inv, int left, Material... mats) {
      if (inv != null && left > 0) {
         ItemStack[] c = inv.getContents();

         for (int i = 0; i < c.length && left > 0; i++) {
            ItemStack st = c[i];
            if (st != null) {
               for (Material m : mats) {
                  if (st.getType() == m) {
                     int t = Math.min(left, st.getAmount());
                     st.setAmount(st.getAmount() - t);
                     inv.setItem(i, st.getAmount() <= 0 ? null : st);
                     left -= t;
                     break;
                  }
               }
            }
         }

         return left;
      } else {
         return left;
      }
   }

   public void hitControl(Player p, Camp c) {
      Resident r = this.reg.resident(p);
      if (c.isMember(p.getUniqueId())) {
         Msg.err(p, "Это контрольный блок вашего лагеря.");
      } else if (r.pvpProtected(System.currentTimeMillis())) {
         Msg.err(p, "У вас защита новичка — нападать на лагеря нельзя (/res pvptimer — снять).");
      } else {
         long now = System.currentTimeMillis();
         if (!c.raidOpen(now, this.raidLengthMs())) {
            long start = c.nextRaidStart(now, this.raidLengthMs());
            Msg.err(p, "Лагерь защищён. Рейд откроется через " + Msg.duration(start - now) + ".");
         } else {
            c.setControlHp(c.controlHp() - 1);
            CampRuntime rt = this.runtime(c);
            Location loc = rt.control.center();
            loc.getWorld().playSound(loc, Sound.BLOCK_ANVIL_USE, 0.3F, 1.0F);
            loc.getWorld().spawnParticle(Particle.FLAME, loc, 10, 0.3, 0.3, 0.3, 0.01);
            p.sendMessage("§7Контрольный блок лагеря «" + c.name() + "»: " + c.controlHp() + " / " + this.controlHp());
            this.tell(c, "§e§lНа контрольный блок лагеря напали! Прочность " + c.controlHp() + " / " + this.controlHp());
            if (c.controlHp() <= 0) {
               loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0F, 1.0F);
               this.tell(c, "§c§lКонтрольный блок разрушен — лагерь «" + c.name() + "» уничтожен.");
               Bukkit.broadcast(Component.text("§6[Civ] §r§7Лагерь «" + c.name() + "» разрушен игроком " + p.getName()));
               this.destroy(c, true);
            } else {
               this.updateHologram(c);
            }
         }
      }
   }

   public void destroy(Camp c, boolean fancy) {
      String key = c.name().toLowerCase(Locale.ROOT);
      Shape s = this.reg.shape("camp:" + key);
      CampRuntime rt = this.runtime(c);
      if (rt != null && rt.hologram != null) {
         Entity e = Bukkit.getEntity(rt.hologram);
         if (e != null) {
            e.remove();
         }
      }

      if (fancy && s != null) {
         World w = Bukkit.getWorld(s.world());
         ThreadLocalRandom rnd = ThreadLocalRandom.current();
         if (w != null) {
            for (int y = 0; y < s.sy(); y++) {
               for (int z = 0; z < s.sz(); z++) {
                  for (int x = 0; x < s.sx(); x++) {
                     if (s.contains(s.world(), s.minX() + x, s.minY() + y, s.minZ() + z)) {
                        Block b = w.getBlockAt(s.minX() + x, s.minY() + y, s.minZ() + z);
                        if (!(b.getState() instanceof Container) && !b.getType().name().endsWith("SIGN")) {
                           int roll = rnd.nextInt(100);
                           if (roll <= 10) {
                              b.setType(Material.GRAVEL, false);
                           } else if (roll <= 50 && b.getRelative(BlockFace.UP).getType().isAir()) {
                              b.getRelative(BlockFace.UP).setType(Material.FIRE, false);
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      this.remove(c);
      this.ctx.undo.delete("camp_" + key);
   }

   public boolean restore(Camp c) {
      String key = c.name().toLowerCase(Locale.ROOT);
      CampRuntime rt = this.runtime(c);
      if (rt != null && rt.hologram != null) {
         Entity e = Bukkit.getEntity(rt.hologram);
         if (e != null) {
            e.remove();
         }
      }

      boolean ok;
      try {
         ok = this.ctx.undo.restore("camp_" + key);
      } catch (IOException e) {
         ok = false;
      }

      this.remove(c);
      return ok;
   }

   private void remove(Camp c) {
      String key = c.name().toLowerCase(Locale.ROOT);

      for (UUID m : c.members()) {
         Resident r = this.reg.resident(m);
         if (r != null && key.equalsIgnoreCase(r.camp())) {
            r.setCamp(null);
         }
      }

      this.reg.removeShape("camp:" + key);
      this.reg.campRuntime.remove(key);
      this.reg.camps.remove(key);
   }

   public String leave(Resident r) {
      Camp c = this.reg.campOf(r);
      if (c == null) {
         return null;
      } else {
         c.members().remove(r.id());
         r.setCamp(null);
         if (!r.id().equals(c.owner())) {
            this.tell(c, "§e" + r.name() + " покинул лагерь.");
            return "Вы покинули лагерь «" + c.name() + "».";
         } else if (c.members().isEmpty()) {
            this.destroy(c, true);
            return "Вы покинули лагерь «" + c.name() + "» последним — он сгорел (сундуки уцелели).";
         } else {
            UUID next = c.members().iterator().next();
            c.setOwner(next);
            this.tell(c, "§eВладелец " + r.name() + " ушёл. Новый основатель лагеря: " + this.reg.name(next) + ".");
            return "Вы покинули лагерь «" + c.name() + "», он передан " + this.reg.name(next) + ".";
         }
      }
   }

   public boolean undoAllowed(Camp c) {
      return System.currentTimeMillis() - c.createdAt() < this.cfgInt("undo-minutes", 10) * 60000L;
   }

   public static String upgradeId(String arg) {
      String a = arg.toLowerCase(Locale.ROOT);

      return switch (a) {
         case "сад", "garden", "camp_upgrade_garden" -> "garden";
         case "дробилка", "дробитель", "sifter", "camp_upgrade_sifter" -> "sifter";
         case "большой", "большойдом", "большой_дом", "дом", "longhouse", "camp_upgrade_longhouse" -> "longhouse";
         default -> null;
      };
   }

   public static String upgradeName(String id) {
      return switch (id) {
         case "garden" -> "Сад";
         case "sifter" -> "Дробилка";
         case "longhouse" -> "Большой дом";
         default -> id;
      };
   }

   public void buyUpgrade(Player p, Camp c, String id) {
      if (c.has(id)) {
         throw Msg.fail("Улучшение «" + upgradeName(id) + "» уже куплено.");
      }

      double cost = this.upgradeCost(id);
      Resident owner = this.reg.resident(c.owner());
      if (owner != null && owner.withdraw(cost)) {
         c.upgrades().add(id);
         this.refresh(c);
         this.tell(c, "§aКуплено улучшение «" + upgradeName(id) + "» за " + Msg.coins(cost) + ".");
      } else {
         throw Msg.fail("У владельца лагеря нет " + Msg.coins(cost) + ".");
      }
   }

   public void tell(Camp c, String text) {
      for (UUID m : c.members()) {
         Player p = Bukkit.getPlayer(m);
         if (p != null) {
            p.sendMessage("§6[Лагерь] §r" + text);
         }
      }
   }

   public boolean isGrowthSpot(Block b) {
      CampRuntime.Pos pos = CampRuntime.Pos.of(b.getRelative(BlockFace.DOWN));

      for (Camp c : this.reg.camps.values()) {
         if (c.has("garden")) {
            CampRuntime rt = this.runtime(c);
            if (rt != null && rt.growth.contains(pos)) {
               return true;
            }
         }
      }

      return false;
   }

   private record Placement(Template t, String file, int x, int y, int z, List<String> problems) {
      void check(Player p) {
         if (!this.problems.isEmpty()) {
            throw Msg.fail(String.join("; ", this.problems));
         }
      }
   }
}
