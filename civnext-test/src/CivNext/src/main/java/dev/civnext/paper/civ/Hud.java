package dev.civnext.paper.civ;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.PackHud;
import dev.civnext.paper.world.CleanupService;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

public final class Hud {
   private static final String[] KEYS = new String[]{"§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7", "§8", "§9", "§a", "§b", "§c", "§d", "§e"};
   private final CivContext ctx;

   public Hud(CivContext ctx) {
      this.ctx = ctx;
   }

   public void tick() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         this.refresh(p);
      }
   }

   /**
    * HUD без клиентского мода: с ресурспаком — плашки PackHud (город слева сверху, цивилизация справа сверху, баланс справа внизу),
    * без ресурспака — боковая таблица (scoreboard).
    */
   public void refresh(Player p) {
      Resident r = this.ctx.civ.resident(p);
      if (!r.toggled("hud") && this.ctx.plugin.getConfig().getBoolean("hud.enabled", true)) {
         // с модом (протокол 5) плашки рисует мод — ресурспак для HUD не нужен
         if (this.ctx.packHud.loaded(p) || this.ctx.modUi.active(p)) {
            if (p.getScoreboard().getObjective("civnext") != null) {
               p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }

            if (this.ctx.arena != null && this.ctx.arena.isArena(p.getWorld())) {
               this.ctx.packHud.hide(p);
            } else {
               this.ctx.packHud.show(p, r);
            }
         } else {
            Scoreboard sb = p.getScoreboard();
            if (sb == Bukkit.getScoreboardManager().getMainScoreboard()) {
               sb = Bukkit.getScoreboardManager().getNewScoreboard();
               p.setScoreboard(sb);
            }

            Objective o = sb.getObjective("civnext");
            if (o == null) {
               o = sb.registerNewObjective("civnext", Criteria.DUMMY, LegacyComponentSerializer.legacySection().deserialize("§b§lCivNext"));
               o.setDisplaySlot(DisplaySlot.SIDEBAR);
               o.numberFormat(NumberFormat.blank());
            }

            List<String[]> lines = this.lines(p, r);
            LegacyComponentSerializer ser = LegacyComponentSerializer.legacySection();

            for (int i = 0; i < KEYS.length; i++) {
               if (i < lines.size()) {
                  Score score = o.getScore(KEYS[i]);
                  score.setScore(KEYS.length - i);
                  String[] ln = lines.get(i);
                  score.customName(ser.deserialize(ln[0]));
                  score.numberFormat((NumberFormat)(ln[1].isEmpty() ? NumberFormat.blank() : NumberFormat.fixed(ser.deserialize(ln[1]))));
               } else {
                  sb.resetScores(KEYS[i]);
               }
            }
         }
      } else {
         if (p.getScoreboard().getObjective("civnext") != null) {
            p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
         }

         this.ctx.packHud.hide(p);
      }
   }

   private static String[] row(String label, String value) {
      return new String[]{"§f" + label, "§b" + value};
   }

   private List<String[]> lines(Player p, Resident r) {
      List<String[]> l = new ArrayList<>();
      long now = System.currentTimeMillis();
      l.add(row("Монеты", Msg.num(r.coins())));
      l.add(row("Роль", this.shortRole(r)));
      Civilization myCiv = this.ctx.civ.civOf(r);
      if (myCiv != null) {
         l.add(row("Наука/ч", Msg.num(Math.round(this.ctx.research.beakersPerHour(myCiv)))));
         l.add(row("Религия", Msg.num(Math.round(this.ctx.religion.points(myCiv)))));
      }
      Camp c = this.ctx.civ.campOf(r);
      if (c != null) {
         l.add(row("Лагерь", trim(c.name(), 12)));
         l.add(
            row(
               "Огонь",
               Math.max(0, c.firepoints()) + "/" + this.ctx.camps.maxFirepoints() + (c.raidOpen(now, this.ctx.camps.raidLengthMs()) ? " §c§lРЕЙД" : "")
            )
         );
      }

      Town t = this.ctx.civ.selectedTown(r);
      if (t != null) {
         l.add(row("Город", trim(t.name(), 12)));
         l.add(row("Казна", Msg.num(t.treasury()) + (t.debt() > 0.0 ? " §c(долг)" : "")));
         Iterator civ = this.ctx.construction.jobsOf(t).iterator();
         if (civ.hasNext()) {
            ConstructionService.Job j = (ConstructionService.Job)civ.next();
            l.add(row("Стройка", trim(j.def.nameRu(), 9) + " " + Math.round(j.progress() * 100.0) + "%"));
         }
      }

      Civilization civ = this.ctx.civ.civOf(r);
      if (civ != null) {
         l.add(row(civ.title(), trim(civ.name(), 12)));
         TechTree.Tech tech = this.ctx.research.tree().get(civ.researching());
         if (tech != null) {
            double pct = civ.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(tech, civ)) * 100.0;
            l.add(row("Наука", trim(tech.name(), 9) + " " + Math.round(pct) + "%"));
         }
      }

      if (r.pvpProtected(now)) {
         l.add(row("Защита", Msg.duration(r.pvpProtectedUntil() - now)));
      }

      Town here = this.ctx.civ.townAt(p.getLocation().getBlock());
      l.add(row("Здесь", here == null ? "§7дикая земля" : trim(here.name(), 12)));
      if (!r.toggled(PackHud.TIMERS)) {
         l.add(row("До крыс", CleanupService.mmss(this.ctx.dungeon.msToRats())));
         long clean = this.ctx.cleanup.msToNext();
         if (clean >= 0L) {
            l.add(row("До очистки", CleanupService.mmss(clean)));
         }
      }

      return l;
   }

   private String shortRole(Resident r) {
      List<Roles.Role> roles = this.ctx.civ.roles(r);
      return roles.isEmpty() ? "странник" : roles.get(0).title;
   }

   private static String trim(String s, int n) {
      return s.length() <= n ? s : s.substring(0, n - 1) + "…";
   }

}
