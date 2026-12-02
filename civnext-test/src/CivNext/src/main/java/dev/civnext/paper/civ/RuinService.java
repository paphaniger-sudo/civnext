package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.CivContext;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public final class RuinService implements Listener {
   private final CivContext ctx;
   private final File file;
   private final Set<String> cells = new HashSet<>();
   private final Map<String, Boolean> lucky = new HashMap<>();
   private final ThreadLocalRandom r = ThreadLocalRandom.current();

   public RuinService(CivContext ctx) {
      this.ctx = ctx;
      this.file = new File(ctx.plugin.getDataFolder(), "ruins.yml");
   }

   public void load() {
      this.cells.clear();
      this.lucky.clear();
      if (this.file.exists()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file);
         this.cells.addAll(y.getStringList("cells"));

         for (String k : y.getStringList("lucky")) {
            this.lucky.put(k, true);
         }
      }
   }

   private void save() {
      YamlConfiguration y = new YamlConfiguration();
      y.set("cells", new ArrayList<>(this.cells));
      y.set("lucky", new ArrayList<>(this.lucky.keySet()));

      try {
         y.save(this.file);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("ruins.yml: " + e.getMessage());
      }
   }

   @EventHandler
   public void onChunk(ChunkLoadEvent e) {
      if (e.isNewChunk() || this.ctx.plugin.getConfig().getBoolean("ruins.on-old-chunks", true)) {
         Chunk c = e.getChunk();
         World w = c.getWorld();
         if (w.getEnvironment() == Environment.NORMAL && w.getName().equals(this.ctx.plugin.getConfig().getString("trade.world", "world"))) {
            int spacing = Math.max(128, this.ctx.plugin.getConfig().getInt("ruins.spacing", 640));
            int bx = c.getX() << 4;
            int bz = c.getZ() << 4;
            int i = Math.floorDiv(bx + 8, spacing);
            int j = Math.floorDiv(bz + 8, spacing);
            String cell = w.getName() + ":" + i + ":" + j;
            if (!this.cells.contains(cell)) {
               Random rnd = new Random(w.getSeed() * 131L + i * 7000003L + j * 104729L);
               int x = i * spacing + 32 + rnd.nextInt(Math.max(1, spacing - 64));
               int z = j * spacing + 32 + rnd.nextInt(Math.max(1, spacing - 64));
               if (x >> 4 == c.getX() && z >> 4 == c.getZ()) {
                  this.cells.add(cell);
                  if (rnd.nextDouble() < this.ctx.plugin.getConfig().getDouble("ruins.chance", 0.6)
                     && Math.hypot(x, z) > 200.0
                     && this.ctx.civ.townAt(w.getBlockAt(x, 64, z)) == null) {
                     Bukkit.getScheduler().runTask(this.ctx.plugin, () -> this.build(w, x, z, rnd));
                  }

                  this.save();
               }
            }
         }
      }
   }

   public Location build(World w, int x0, int z0, Random rnd) {
      Block top = w.getHighestBlockAt(x0, z0, HeightMap.OCEAN_FLOOR);
      int y = top.getY();
      if (top.getType() != Material.WATER && top.getType() != Material.LAVA) {
         Material[] wall = new Material[]{
            Material.MOSSY_STONE_BRICKS, Material.CRACKED_STONE_BRICKS, Material.STONE_BRICKS, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE
         };

         for (int dx = 0; dx < 9; dx++) {
            for (int dz = 0; dz < 9; dz++) {
               w.getBlockAt(x0 + dx, y, z0 + dz).setType(rnd.nextInt(4) == 0 ? Material.GRAVEL : wall[rnd.nextInt(wall.length)], false);
               boolean edge = dx == 0 || dz == 0 || dx == 8 || dz == 8;
               boolean pillar = (dx == 0 || dx == 8) && (dz == 0 || dz == 8);
               int h = pillar ? 3 + rnd.nextInt(3) : (edge ? rnd.nextInt(3) : 0);

               for (int k = 1; k <= h; k++) {
                  w.getBlockAt(x0 + dx, y + k, z0 + dz).setType(wall[rnd.nextInt(wall.length)], false);
               }

               if (!edge && rnd.nextInt(14) == 0) {
                  w.getBlockAt(x0 + dx, y + 1, z0 + dz).setType(Material.COBWEB, false);
               }
            }
         }

         int lx = x0 + 1 + rnd.nextInt(7);
         int lz = z0 + 1 + rnd.nextInt(7);
         Block l = w.getBlockAt(lx, y + 1, lz);
         l.setType(Material.SPONGE, false);
         this.lucky.put(key(l), true);
         this.save();
         return l.getLocation();
      } else {
         return null;
      }
   }

   private static String key(Block b) {
      return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent e) {
      Block b = e.getBlock();
      if (b.getType() == Material.SPONGE && this.lucky.remove(key(b)) != null) {
         e.setDropItems(false);
         this.save();
         Location at = b.getLocation().add(0.5, 0.5, 0.5);
         List<ItemStack> loot = this.roll();

         for (ItemStack st : loot) {
            b.getWorld().dropItemNaturally(at, st);
         }

         e.getPlayer().sendMessage("§6[Civ] §r§6Лаки-блок руин: §f" + loot.size() + " предметов.");
      }
   }

   private ItemStack vanilla(Material m, int max) {
      int n = this.r.nextInt(max + 1);
      return n <= 0 ? null : new ItemStack(m, n);
   }

   private ItemStack randomOf(String category, int max) {
      List<ItemDef> l = new ArrayList<>();

      for (ItemDef d : this.ctx.items.catalog().all()) {
         if (category.equals(d.category())) {
            l.add(d);
         }
      }

      int n = Math.max(1, this.r.nextInt(max + 1));
      return l.isEmpty() ? null : this.ctx.items.create(l.get(this.r.nextInt(l.size())), n, null);
   }

   private ItemStack mat(String id, int n) {
      return this.ctx.items.catalog().get(id) != null && n > 0 ? this.ctx.items.create(id, n) : null;
   }

   private ItemStack enchanted(Material m, Enchantment e, int lvl, String name) {
      ItemStack st = new ItemStack(m);
      st.addUnsafeEnchantment(e, lvl);
      if (name != null) {
         st.editMeta(meta -> meta.itemName(Component.text(name)));
      }

      return st;
   }

   public List<ItemStack> roll() {
      List<ItemStack> out = new ArrayList<>();
      if (this.r.nextDouble() < 0.9) {
         Material[] basic = new Material[]{
            Material.BONE,
            Material.BREAD,
            Material.POTATO,
            Material.CARROT,
            Material.PAPER,
            Material.SUGAR_CANE,
            Material.SLIME_BALL,
            Material.OAK_LOG,
            Material.FEATHER,
            Material.LEATHER
         };
         out.add(this.vanilla(basic[this.r.nextInt(basic.length)], 16));
      }

      if (this.r.nextDouble() < 0.7) {
         switch (this.r.nextInt(5)) {
            case 0:
               out.add(this.randomOf("t1_materials", 5));
               break;
            case 1:
               out.add(this.vanilla(this.r.nextBoolean() ? Material.COAL : Material.IRON_INGOT, 32));
               break;
            case 2:
               out.add(new ItemStack(Material.STONE_SWORD));
               break;
            case 3:
               out.add(this.vanilla(Material.ARROW, 32));
               break;
            default:
               out.add(this.enchanted(Material.IRON_PICKAXE, Enchantment.EFFICIENCY, 2, null));
         }
      }

      if (this.r.nextDouble() < 0.5) {
         switch (this.r.nextInt(4)) {
            case 0:
               out.add(this.vanilla(Material.GOLD_INGOT, 16));
               break;
            case 1:
               out.add(this.vanilla(Material.REDSTONE_BLOCK, 16));
               break;
            case 2:
               out.add(this.mat("mat_mercury", this.r.nextInt(3)));
               break;
            default:
               out.add(this.enchanted(Material.DIAMOND_PICKAXE, Enchantment.EFFICIENCY, 3, null));
         }
      }

      if (this.r.nextDouble() < 0.3) {
         switch (this.r.nextInt(3)) {
            case 0:
               out.add(this.randomOf("t2_materials", 3));
               break;
            case 1:
               out.add(this.vanilla(Material.DIAMOND, 8));
               break;
            default:
               out.add(this.vanilla(Material.EMERALD, 4));
         }
      }

      if (this.r.nextDouble() < 0.0382) {
         switch (this.r.nextInt(4)) {
            case 0:
               out.add(this.enchanted(Material.IRON_SWORD, Enchantment.FIRE_ASPECT, 1, "И без библы могу"));
               break;
            case 1:
               out.add(this.enchanted(Material.IRON_SWORD, Enchantment.SMITE, 3, "Тесак еврея Тмуртника"));
               break;
            case 2:
               out.add(this.randomOf("t3_materials", 2));
               break;
            default:
               out.add(this.enchanted(Material.STONE_PICKAXE, Enchantment.EFFICIENCY, 5, "Дробитель Ремптри"));
         }
      }

      if (this.r.nextDouble() < 0.0215) {
         switch (this.r.nextInt(4)) {
            case 0:
               out.add(this.mat("mat_mercury_3", 1));
               break;
            case 1:
               out.add(this.enchanted(Material.WOODEN_SWORD, Enchantment.KNOCKBACK, 2, "Царапалка Зарнгифма"));
               break;
            case 2:
               out.add(this.enchanted(Material.STONE_SWORD, Enchantment.LOOTING, 10, "Клинок обжоры Тернсхни"));
               break;
            default:
               out.add(this.enchanted(Material.IRON_PICKAXE, Enchantment.FORTUNE, 2, "Кирка на удачу"));
         }
      }

      if (this.r.nextDouble() < 0.0066) {
         out.add(this.mat("mat_art_glutton_cache", 1));
      }

      if (this.r.nextDouble() < 0.03) {
         out.add(this.scroll("mat_scroll_tech", "1"));
      }

      if (this.r.nextDouble() < 0.005) {
         out.add(this.scroll("mat_scroll_tech", "2"));
      }

      if (this.r.nextDouble() < 0.02) {
         out.add(this.scroll("mat_scroll_bank", "2"));
      }

      if (this.r.nextDouble() < 0.003) {
         out.add(this.scroll("mat_scroll_bank", "3"));
      }

      if (this.r.nextDouble() < 0.002) {
         out.add(this.scroll("mat_scroll_settler", null));
      }

      if (this.r.nextDouble() < 0.02) {
         out.add(this.scroll("mat_scroll_town", "2"));
      }

      if (this.r.nextDouble() < 0.003) {
         out.add(this.scroll("mat_scroll_town", "3"));
      }

      if (this.r.nextDouble() < 0.05) {
         out.add(this.scroll("mat_scroll_art", null));
      }

      if (this.r.nextDouble() < 0.03) {
         out.add(this.scroll("mat_scroll_build", null));
      }

      if (this.r.nextDouble() < 0.05) {
         List<ItemDef> arts = new ArrayList<>();

         for (ItemDef d : this.ctx.items.catalog().all()) {
            if (d.id().startsWith("mat_art_")) {
               arts.add(d);
            }
         }

         if (!arts.isEmpty()) {
            out.add(this.ctx.items.create(arts.get(this.r.nextInt(arts.size())), 1, null));
         }
      }

      out.removeIf(Objects::isNull);
      return out;
   }

   private ItemStack scroll(String id, String level) {
      ItemDef d = this.ctx.items.catalog().get(id);
      return d == null ? null : this.ctx.items.create(d, 1, level);
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onScroll(PlayerInteractEvent e) {
      if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && e.getHand() == EquipmentSlot.HAND) {
         Player p = e.getPlayer();
         ItemStack st = p.getInventory().getItemInMainHand();
         ItemDef d = this.ctx.items.defOf(st);
         if (d != null && d.str("scroll") != null) {
            e.setCancelled(true);

            try {
               this.use(p, d.str("scroll"), this.ctx.items.tagOf(st));
               st.setAmount(st.getAmount() - 1);
            } catch (Msg.Fail f) {
               Msg.err(p, f.getMessage());
            }
         }
      }
   }

   private void use(Player p, String kind, String level) {
      Town t = this.ctx.civ.townOf(this.ctx.civ.resident(p));
      if (t == null) {
         throw Msg.fail("Свитки используют жители города.");
      }

      Civilization c = this.ctx.civ.civOf(t);
      int lv = level == null ? 1 : Integer.parseInt(level);
      switch (kind) {
         case "tech":
            if (c == null || c.researching() == null) {
               throw Msg.fail("Сначала начните изучение (/civ research).");
            }

            TechTree.Tech tech = this.ctx.research.tree().get(c.researching());
            if (tech == null || tech.era() > lv) {
               throw Msg.fail("Свиток помогает изучениям до " + lv + " эры.");
            }

            double pct = this.r.nextDouble(0.01, 0.35);
            c.setResearchProgress(c.researchProgress() + this.ctx.research.beakerCost(tech, c) * pct);
            Msg.ok(p, "Свиток Технологии: +" + Math.round(pct * 100.0) + "% к «" + tech.name() + "».");
            break;
         case "bank":
            if (this.ctx.bank.bankLevel(t) >= lv) {
               throw Msg.fail("Банк города уже " + this.ctx.bank.bankLevel(t) + " уровня.");
            }

            t.upgrades().removeIf(u -> u.startsWith("bank:"));
            t.upgrades().add("bank:" + lv);
            Msg.ok(p, "Банк города улучшен до " + lv + " уровня.");
            break;
         case "settler":
            if (!this.ctx.barracks.boostSettler(t, this.r.nextDouble(0.01, 0.35))) {
               throw Msg.fail("В Бараках не готовится Поселенец.");
            }

            Msg.ok(p, "Подготовка Поселенца продвинулась.");
            break;
         case "town":
            if (t.level() >= lv) {
               throw Msg.fail("Город уже " + t.level() + " уровня.");
            }

            this.ctx.upgrades.onInstantLevel(t);
            t.setLevel(lv);
            this.ctx.townSvc.tell(t, "§dСвиток Городского дела: город достиг " + lv + " уровня.");
            break;
         case "art": {
            int v = this.r.nextInt(20, 251);
            t.add(Town.Resource.CULTURE, v);
            Msg.ok(p, "Свиток Шедевров Искусства: +" + v + " культуры.");
            break;
         }
         case "build": {
            int v = this.r.nextInt(50, 251);
            int hours = this.r.nextInt(6, 13);
            t.add(Town.Resource.HAMMERS, (double)v * hours);
            Msg.ok(p, "Свиток Строительного дела: +" + v + " молоточков в час на " + hours + " ч (" + v * hours + ").");
            break;
         }
         default:
            throw Msg.fail("Неизвестный свиток.");
      }
   }

   public Location devBuild(Player p) {
      return this.build(p.getWorld(), p.getLocation().getBlockX() + 2, p.getLocation().getBlockZ() + 2, new Random());
   }
}
