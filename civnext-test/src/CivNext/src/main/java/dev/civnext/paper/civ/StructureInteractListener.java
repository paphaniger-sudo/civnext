package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.npc.StructureNpcs;
import java.util.List;
import java.util.Set;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Таблички в постройках. Интерфейс открывают только таблички-команды из оригинальных моделей CivCraft
 * (в шаблоне у них метка: /sign, /prev, /next, /train, /techbar, /buy…); остальные — вывески и подписи
 * («Deposit», «Store», названия зданий), по ним ничего не открывается, они лишь защищены от правки.
 * Здания без таких табличек открываются через NPC или голограмму (см. NpcService).
 */
public final class StructureInteractListener implements Listener {
   /** Метки табличек, которые открывают интерфейс здания. */
   static final Set<String> FUNCTIONAL = Set.of(
      "sign",
      "prev",
      "next",
      "train",
      "progress",
      "unitname",
      "repair",
      "techbar",
      "techname",
      "techdata",
      "respawn",
      "respawndata",
      "buy",
      "sell",
      "buybig",
      "sellbig",
      "inSign",
      "outSign",
      "netherportal",
      "netherportald",
      "civ",
      "item"
   );
   private static final Set<String> TECH = Set.of("techbar", "techname", "techdata");
   private final CivContext ctx;

   public StructureInteractListener(CivContext ctx) {
      this.ctx = ctx;
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onInteract(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND) {
         Block b = e.getClickedBlock();
         if (b != null && b.getState() instanceof Sign) {
            Shape shape = this.ctx.civ.shapeAt(b);
            if (shape != null && shape.owner().startsWith("structure:")) {
               String uid = shape.owner().substring("structure:".length());
               Player p = e.getPlayer();
               e.setCancelled(true);

               try {
                  StructureInstance si = this.ctx.structures.get(uid);
                  if (si == null) {
                     ConstructionService.Job job = this.ctx.construction.jobs.get(uid);
                     if (job != null) {
                        this.ctx.construction.notifyNearby(p, job);
                     }

                     return;
                  }

                  String marker = this.ctx.construction.signMarker(si, b);
                  if (marker == null || !FUNCTIONAL.contains(marker)) {
                     return;
                  }

                  Town t = this.ctx.civ.town(si.town());
                  Civilization mine = this.ctx.civ.civOf(this.ctx.civ.resident(p));
                  Civilization theirs = t == null ? null : this.ctx.civ.civOf(t);
                  boolean same = mine != null && mine == theirs;
                  if (StructureNpcs.SIGN_TO_NPC.contains(si.def().id()) || this.ctx.enchants.isEnchantWonder(si.def().id())) {
                     String role = this.ctx.npcs.roleOf(si);
                     if (role != null) {
                        this.ctx.npcs.structural.interact(p, role, si);
                        return;
                     }
                  }

                  switch (si.def().id()) {
                     case "town_hall":
                     case "capitol":
                        // военная комната Капитолия: выбор города возрождения
                        if (si.def().id().equals("capitol") && this.ctx.control.roomSign(p, si, b)) {
                           return;
                        }

                        if (!same) {
                           this.publicCard(p, t, theirs);
                        } else if (TECH.contains(marker)) {
                           this.ctx.screens.civ().techs(p, mine, 0);
                        } else if (si.def().id().equals("capitol")) {
                           this.ctx.screens.civ().overview(p, mine);
                        } else if (t != null) {
                           this.ctx.screens.town().overview(p, t);
                        }
                        break;
                     case "sewer":
                        this.ctx.dungeon.openMenu(p);
                        break;
                     case "portal":
                        if (same) {
                           this.ctx.arena.openPortal(p, si);
                        } else {
                           this.publicCard(p, t, theirs);
                        }
                        break;
                     case "bank":
                        if (t != null) {
                           this.ctx.bank.openBank(p, t);
                        }
                        break;
                     case "barracks":
                        this.ctx.barracks.onSign(p, si, b);
                        break;
                     case "grocer":
                     case "cafe":
                        this.ctx.shops.openGrocer(p, si);
                        break;
                     case "plant":
                        this.ctx.space.openPlant(p, si);
                        break;
                     case "temple":
                     case "altar":
                     case "fish_hatchery":
                     case "mob_grinder":
                     case "windmill":
                     case "trade_ship":
                     case "apiary":
                     case "beehive":
                     case "sawmill":
                     case "silkworm_farm":
                     case "pasture":
                        this.ctx.workshops.open(p, si);
                        break;
                     case "w_space_shuttle":
                        if (same) {
                           this.ctx.space.command(p, mine, new String[]{"progress"});
                        } else {
                           this.ctx.screens.town().structure(p, si);
                        }
                        break;
                     case "blacksmith":
                     case "military_lab":
                        this.ctx.shops.openBlacksmith(p, si);
                        break;
                     case "quarry":
                     case "trommel":
                        this.ctx.mining.open(p, si);
                        break;
                     case "cottage":
                     case "mine":
                     case "granary":
                     case "store":
                        this.ctx.production.open(p, si);
                        break;
                     case "library":
                        if (t != null) {
                           this.ctx.enchants.openLibrary(p, t);
                        }
                        break;
                     default:
                        if (this.ctx.enchants.isEnchantWonder(si.def().id())) {
                           this.ctx.enchants.openWonder(p, si);
                        } else {
                           this.ctx.screens.town().structure(p, si);
                        }
                  }
               } catch (Msg.Fail f) {
                  Msg.err(p, f.getMessage());
               }
            }
         }
      }
   }

   private void publicCard(Player p, Town t, Civilization c) {
      if (t != null) {
         Ui.notice(
            p,
            "§bГород " + t.name(),
            List.of(
               "§7" + (c == null ? "Без цивилизации" : c.title() + " §d" + c.name()),
               "§7Мэр: §f" + String.join(", ", t.group("mayors").stream().map(this.ctx.civ::name).toList()),
               "§7Жителей: §f" + t.residents().size(),
               "§7Уровень культуры: §f" + t.cultureLevel(this.ctx.cultureLevels).level(),
               "",
               "§8Подробности видят только участники цивилизации."
            ),
            null
         );
      }
   }
}
