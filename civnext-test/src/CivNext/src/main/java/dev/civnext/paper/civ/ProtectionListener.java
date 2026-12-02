package dev.civnext.paper.civ;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Plot;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockIgniteEvent.IgniteCause;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.InventoryHolder;

public final class ProtectionListener implements Listener {
   private static final Set<Material> CROPS = Set.of(
      Material.WHEAT,
      Material.CARROTS,
      Material.POTATOES,
      Material.BEETROOTS,
      Material.MELON_STEM,
      Material.PUMPKIN_STEM,
      Material.ATTACHED_MELON_STEM,
      Material.ATTACHED_PUMPKIN_STEM,
      Material.MELON,
      Material.PUMPKIN,
      Material.TORCHFLOWER_CROP,
      Material.PITCHER_CROP,
      Material.SWEET_BERRY_BUSH,
      Material.COCOA
   );
   private final CivContext ctx;
   private static final Set<Material> USABLE = Set.of(
      Material.LEVER,
      Material.REPEATER,
      Material.COMPARATOR,
      Material.NOTE_BLOCK,
      Material.JUKEBOX,
      Material.DAYLIGHT_DETECTOR,
      Material.BEACON,
      Material.ANVIL,
      Material.CHIPPED_ANVIL,
      Material.DAMAGED_ANVIL,
      Material.ENCHANTING_TABLE,
      Material.CAKE,
      Material.CAULDRON,
      Material.WATER_CAULDRON,
      Material.LAVA_CAULDRON,
      Material.BELL,
      Material.RESPAWN_ANCHOR,
      Material.LECTERN,
      Material.FLOWER_POT,
      Material.CRAFTER,
      Material.COMPOSTER,
      Material.CHISELED_BOOKSHELF,
      Material.DECORATED_POT
   );

   public ProtectionListener(CivContext ctx) {
      this.ctx = ctx;
   }

   private boolean bypass(Player p) {
      return p.hasPermission("civnext.bypass");
   }

   private Camp campOf(Shape s) {
      return s != null && s.owner().startsWith("camp:") ? this.ctx.civ.camp(s.owner().substring(5)) : null;
   }

   private Boolean townAllows(Player p, Block b, Plot.Perm perm) {
      Town t = this.ctx.civ.townAt(b);
      if (t == null) {
         return null;
      }

      if (t.outlaws().contains(p.getUniqueId())) {
         return false;
      }

      Plot plot = t.plot(b.getX() >> 4, b.getZ() >> 4);
      boolean admin = t.isAdmin(p.getUniqueId()) || this.ctx.civ.manages(this.ctx.civ.resident(p), t);
      return plot.allows(perm, p.getUniqueId(), admin, t.groupsOf(p.getUniqueId()));
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent e) {
      Player p = e.getPlayer();
      Block b = e.getBlock();
      Shape s = this.ctx.civ.shapeAt(b);
      if (s != null) {
         Camp camp = this.campOf(s);
         if (camp != null) {
            CampRuntime rt = this.ctx.camps.runtime(camp);
            if (rt != null && rt.control != null && rt.control.equals(CampRuntime.Pos.of(b))) {
               e.setCancelled(true);
               this.ctx.camps.hitControl(p, camp);
               return;
            }
         }

         if (camp == null && s.owner().startsWith("structure:")) {
            StructureInstance si = this.ctx.structures.get(s.owner().substring("structure:".length()));
            if (si != null && this.ctx.wars.canSiege(p, si.town())) {
               // блоки постройки не ломаются: удар снимает HP (фундамент тоже); главное здание берут контрольными блоками
               e.setCancelled(true);
               if (dev.civnext.paper.war.SiegeService.core(si)) {
                  p.sendActionBar(Component.text("§e⛨ " + si.def().nameRu() + ": ломайте контрольные блоки"));
                  return;
               }

               double dmg = this.ctx.plugin.getConfig().getDouble("war.siege-damage-per-block", 1.0)
                  + this.ctx.talents.value(this.ctx.civ.civOf(this.ctx.civ.resident(p)), 9, 2, 1.0)
                  + this.ctx.artifacts.structureBonus(p);
               this.ctx.siege.hit(si, dmg, p, b.getLocation().add(0.5, 0.5, 0.5));
               return;
            }
         }

         if (!this.bypass(p)) {
            e.setCancelled(true);
            Msg.err(p, camp != null ? "Блоки лагеря «" + camp.name() + "» защищены." : "Это часть постройки — её блоки не ломаются.");
            return;
         }
      }

      if (CROPS.contains(b.getType()) && this.ctx.camps.isGrowthSpot(b)) {
         Shape under = this.ctx.civ.shapeAt(b.getRelative(BlockFace.DOWN));
         Camp camp = this.campOf(under);
         if (camp != null && !camp.isMember(p.getUniqueId()) && !this.bypass(p)) {
            e.setCancelled(true);
            Msg.err(p, "Это сад чужого лагеря.");
            return;
         }
      }

      Boolean war = this.ctx.wars.warBreak(p, b);
      if (war != null && !this.bypass(p)) {
         if (!war) {
            e.setCancelled(true);
            Msg.err(p, "Во Время Войны вне приватов можно копать только землю и песок.");
         }
      } else {
         Boolean ok = this.townAllows(p, b, Plot.Perm.DESTROY);
         if (ok != null && !ok && !this.bypass(p)) {
            e.setCancelled(true);
            Msg.err(p, "Вы не можете ломать блоки на земле города " + this.ctx.civ.townAt(b).name() + ".");
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent e) {
      Player p = e.getPlayer();
      Block b = e.getBlock();
      if (this.ctx.civ.shapeAt(b) != null && !this.bypass(p)) {
         e.setCancelled(true);
         Msg.err(p, "Здесь нельзя строить — это часть постройки.");
      } else if (!this.ctx.wars.warPlace(p, b)) {
         Boolean ok = this.townAllows(p, b, Plot.Perm.BUILD);
         if (ok != null && !ok && !this.bypass(p)) {
            e.setCancelled(true);
            Msg.err(p, "Вы не можете строить на земле города " + this.ctx.civ.townAt(b).name() + ".");
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW)
   public void onInteract(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
         Player p = e.getPlayer();
         if (!this.bypass(p)) {
            Block b = e.getClickedBlock();
            CampRuntime.Pos pos = CampRuntime.Pos.of(b);
            Shape s = this.ctx.civ.shapeAt(b);
            Camp camp = this.campOf(s);
            if (camp == null && Tag.DOORS.isTagged(b.getType())) {
               camp = this.campOf(this.ctx.civ.shapeAt(b.getRelative(BlockFace.DOWN)));
               if (camp != null) {
                  pos = CampRuntime.Pos.of(b.getRelative(BlockFace.DOWN));
               }
            }

            if (camp != null && !camp.isMember(p.getUniqueId())) {
               CampRuntime rt = this.ctx.camps.runtime(camp);
               if (rt != null && (rt.doors.contains(pos) || rt.isStructureContainer(pos))) {
                  e.setCancelled(true);
                  Msg.err(p, "Двери и сундуки лагеря «" + camp.name() + "» открывают только его жители.");
                  return;
               }
            }

            if (interactable(b)) {
               Boolean ok = this.townAllows(p, b, Plot.Perm.INTERACT);
               if (ok != null && !ok) {
                  e.setCancelled(true);
                  Msg.err(p, "Нет права пользоваться этим на земле города " + this.ctx.civ.townAt(b).name() + ".");
               }
            } else if (e.getItem() != null) {
               Boolean ok = this.townAllows(p, b, Plot.Perm.ITEMUSE);
               if (ok != null && !ok) {
                  e.setCancelled(true);
               }
            }
         }
      }
   }

   private static boolean interactable(Block b) {
      Material m = b.getType();
      return b.getState() instanceof InventoryHolder
         || Tag.DOORS.isTagged(m)
         || Tag.TRAPDOORS.isTagged(m)
         || Tag.FENCE_GATES.isTagged(m)
         || Tag.BUTTONS.isTagged(m)
         || Tag.BEDS.isTagged(m)
         || Tag.PRESSURE_PLATES.isTagged(m)
         || USABLE.contains(m);
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onBucket(PlayerBucketEmptyEvent e) {
      if (!this.bypass(e.getPlayer())) {
         Block b = e.getBlockClicked().getRelative(e.getBlockFace());
         Boolean ok = this.townAllows(e.getPlayer(), b, Plot.Perm.ITEMUSE);
         if (ok != null && !ok || this.ctx.civ.shapeAt(b) != null) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onBucketFill(PlayerBucketFillEvent e) {
      if (!this.bypass(e.getPlayer())) {
         Boolean ok = this.townAllows(e.getPlayer(), e.getBlockClicked(), Plot.Perm.ITEMUSE);
         if (ok != null && !ok || this.ctx.civ.shapeAt(e.getBlockClicked()) != null) {
            e.setCancelled(true);
         }
      }
   }

   // ------------------------------------------------------------------ нерушимость построек: мир не меняет их блоки

   /** Блок — часть постройки (не лагеря: у лагерей сады растут и меняются). */
   private boolean structureBlock(Block b) {
      Shape s = this.ctx.civ.shapeAt(b);
      return s != null && s.owner().startsWith("structure:");
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onPistonExtend(org.bukkit.event.block.BlockPistonExtendEvent e) {
      BlockFace dir = e.getDirection();
      if (this.ctx.civ.shapeAt(e.getBlock().getRelative(dir)) != null) {
         e.setCancelled(true);
         return;
      }

      for (Block b : e.getBlocks()) {
         if (this.ctx.civ.shapeAt(b) != null || this.ctx.civ.shapeAt(b.getRelative(dir)) != null) {
            e.setCancelled(true);
            return;
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onPistonRetract(org.bukkit.event.block.BlockPistonRetractEvent e) {
      for (Block b : e.getBlocks()) {
         if (this.ctx.civ.shapeAt(b) != null || this.ctx.civ.shapeAt(b.getRelative(e.getDirection())) != null) {
            e.setCancelled(true);
            return;
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onFlow(org.bukkit.event.block.BlockFromToEvent e) {
      if (this.structureBlock(e.getToBlock())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onEntityChange(org.bukkit.event.entity.EntityChangeBlockEvent e) {
      if (!(e.getEntity() instanceof Player) && this.ctx.civ.shapeAt(e.getBlock()) != null) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onSpread(org.bukkit.event.block.BlockSpreadEvent e) {
      if (this.structureBlock(e.getBlock())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onForm(org.bukkit.event.block.BlockFormEvent e) {
      if (!(e instanceof org.bukkit.event.block.BlockSpreadEvent) && this.structureBlock(e.getBlock())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onFade(org.bukkit.event.block.BlockFadeEvent e) {
      if (this.structureBlock(e.getBlock())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onLeaves(org.bukkit.event.block.LeavesDecayEvent e) {
      if (this.structureBlock(e.getBlock())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onExplode(EntityExplodeEvent e) {
      this.filter(e.blockList());
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onBlockExplode(BlockExplodeEvent e) {
      this.filter(e.blockList());
   }

   private void filter(List<Block> blocks) {
      blocks.removeIf(b -> this.ctx.civ.shapeAt(b) != null || this.ctx.civ.townAt(b) != null && !this.ctx.warActive);
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onBurn(BlockBurnEvent e) {
      Block b = e.getBlock();
      if (this.ctx.civ.shapeAt(b) != null) {
         e.setCancelled(true);
      } else {
         Town t = this.ctx.civ.townAt(b);
         if (t != null && !t.plot(b.getX() >> 4, b.getZ() >> 4).fire()) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onIgnite(BlockIgniteEvent e) {
      if (e.getCause() == IgniteCause.SPREAD || e.getCause() == IgniteCause.LAVA) {
         Block b = e.getBlock();
         Town t = this.ctx.civ.townAt(b);
         if (t != null && !t.plot(b.getX() >> 4, b.getZ() >> 4).fire()) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onSpawn(CreatureSpawnEvent e) {
      if (e.getEntity() instanceof Monster && e.getSpawnReason() == SpawnReason.NATURAL) {
         Block b = e.getLocation().getBlock();
         Town t = this.ctx.civ.townAt(b);
         if (t != null && !t.plot(b.getX() >> 4, b.getZ() >> 4).mobs()) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onPvp(EntityDamageByEntityEvent e) {
      if (e.getEntity() instanceof Player victim) {
         Player attacker = e.getDamager() instanceof Player p
            ? p
            : (e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player p2 ? p2 : null);
         if (attacker != null && attacker != victim) {
            long now = System.currentTimeMillis();
            Resident ra = this.ctx.civ.resident(attacker);
            Resident rv = this.ctx.civ.resident(victim);
            if (rv.pvpProtected(now)) {
               e.setCancelled(true);
               attacker.sendMessage("§6[Civ] §r§c" + victim.getName() + " под защитой новичка.");
            } else if (ra.pvpProtected(now)) {
               e.setCancelled(true);
               attacker.sendMessage("§6[Civ] §r§cУ вас защита новичка: PvP недоступно. Снять — /res pvptimer.");
            } else {
               Town where = this.ctx.civ.townAt(victim.getLocation().getBlock());
               if (where == null) {
                  where = this.ctx.civ.townAt(attacker.getLocation().getBlock());
               }

               if (where != null && !this.ctx.wars.pvpAllowedInTown(attacker, victim, where)) {
                  e.setCancelled(true);
                  attacker.sendMessage("§6[Civ] §r§cНа земле города PvP только между воюющими или враждебными цивилизациями и против преступников.");
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onGrow(BlockGrowEvent e) {
      if (this.cropsRestricted()) {
         Block b = e.getBlock();
         Material m = e.getNewState().getType();
         if (CROPS.contains(m) || CROPS.contains(b.getType())) {
            if (!this.allowedGrowth(b)) {
               e.setCancelled(true);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onFertilize(BlockFertilizeEvent e) {
      if (this.cropsRestricted()) {
         if (CROPS.contains(e.getBlock().getType()) && !this.allowedGrowth(e.getBlock())) {
            e.setCancelled(true);
         }
      }
   }

   private boolean cropsRestricted() {
      return this.ctx.plugin.getConfig().getBoolean("world.crops-grow-only-in-gardens", true);
   }

   private boolean allowedGrowth(Block b) {
      Block crop = b;
      String n = b.getType().name().toLowerCase(Locale.ROOT);
      return !n.equals("melon") && !n.equals("pumpkin")
         ? this.ctx.camps.isGrowthSpot(crop) || this.ctx.civ.townAt(b) != null && this.ctx.plugin.getConfig().getBoolean("world.crops-grow-in-towns", false)
         : true;
   }
}
