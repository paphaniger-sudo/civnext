package dev.civnext.paper.gui;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.war.ControlService;
import dev.civnext.paper.world.CleanupService;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.bossbar.BossBar.Color;
import net.kyori.adventure.bossbar.BossBar.Overlay;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;

public final class PackHud implements Listener {
   /** Настройки HUD в {@link Resident#toggles()}: ключ есть — элемент скрыт (у compact — включён компактный режим). */
   public static final String COMPACT = "hudcompact";
   public static final String TIMERS = "hudtimers";
   public static final String CLOCK = "hudclock";
   public static final String BORDER = "hudborder";
   public static final String ZONE = "hudzone";
   public static final String WAR = "hudwar";
   private static final int TEXT = 15264493;
   private static final int MUTED = 10133670;
   private static final int GOOD = 9234842;
   private static final int BAD = 16743034;
   private static final int WARN = 16757834;
   private static final int BUILD = 15242586;
   private static final int SCIENCE = 7328767;
   private static final int CULTURE = 14257407;
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
   private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss");
   private static final Set<UUID> PACKED = ConcurrentHashMap.newKeySet();
   private final CivContext ctx;
   private final Set<UUID> loaded = new HashSet<>();
   private final Map<UUID, BossBar> bars = new HashMap<>();
   private final Map<UUID, String> last = new HashMap<>();
   private final Set<UUID> preview = new HashSet<>();
   /** Выбранная игроком цель войны (ключ цивилизации) — «◀ Crown ▶» в военной полосе. */
   private final Map<UUID, String> targets = new HashMap<>();

   public static boolean hasPack(Player p) {
      return PACKED.contains(p.getUniqueId());
   }

   public PackHud(CivContext ctx) {
      this.ctx = ctx;
   }

   public boolean loaded(Player p) {
      return this.loaded.contains(p.getUniqueId());
   }

   public void force(Player p, boolean on) {
      if (on) {
         this.loaded.add(p.getUniqueId());
         this.preview.add(p.getUniqueId());
         PACKED.add(p.getUniqueId());
      } else {
         this.loaded.remove(p.getUniqueId());
         this.preview.remove(p.getUniqueId());
         PACKED.remove(p.getUniqueId());
         this.hide(p);
      }
   }

   public boolean preview(Player p) {
      return this.preview.contains(p.getUniqueId());
   }

   @EventHandler
   public void onStatus(PlayerResourcePackStatusEvent e) {
      Player p = e.getPlayer();
      switch (e.getStatus()) {
         case SUCCESSFULLY_LOADED:
            this.loaded.add(p.getUniqueId());
            PACKED.add(p.getUniqueId());
            break;
         case DECLINED:
         case FAILED_DOWNLOAD:
         case FAILED_RELOAD:
         case INVALID_URL:
         case DISCARDED:
            this.loaded.remove(p.getUniqueId());
            PACKED.remove(p.getUniqueId());
            this.hide(p);
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.loaded.remove(e.getPlayer().getUniqueId());
      this.preview.remove(e.getPlayer().getUniqueId());
      PACKED.remove(e.getPlayer().getUniqueId());
      this.bars.remove(e.getPlayer().getUniqueId());
      this.last.remove(e.getPlayer().getUniqueId());
   }

   public void hide(Player p) {
      this.ctx.modUi.clearHud(p);
      this.hideBar(p);
   }

   /** Убрать HUD из боссбара (ресурспака): у игрока с модом HUD рисует мод. */
   private void hideBar(Player p) {
      BossBar b = this.bars.remove(p.getUniqueId());
      this.last.remove(p.getUniqueId());
      if (b != null) {
         p.hideBossBar(b);
      }
   }

   private static String num(long v) {
      String s = Long.toString(Math.abs(v));
      StringBuilder sb = new StringBuilder();

      for (int i = 0; i < s.length(); i++) {
         if (i > 0 && (s.length() - i) % 3 == 0) {
            sb.append(' ');
         }

         sb.append(s.charAt(i));
      }

      return (v < 0L ? "-" : "") + sb;
   }

   static String compact(double v) {
      double a = Math.abs(v);
      String s;
      if (a >= 1.0E7) {
         s = Math.round(a / 1000000.0) + "M";
      } else if (a >= 1000000.0) {
         s = String.format(Locale.ROOT, "%.1fM", a / 1000000.0);
      } else if (a >= 100000.0) {
         s = Math.round(a / 1000.0) + "k";
      } else {
         s = num(Math.round(a));
      }

      return (v < 0.0 ? "-" : "") + s;
   }

   private static String cut(String s, int n) {
      return s.length() <= n ? s : s.substring(0, n - 1).stripTrailing() + "…";
   }

   private static long pct(double fraction) {
      return Math.round(Math.max(0.0, Math.min(1.0, fraction)) * 100.0);
   }

   /** Цвет статуса счастья (Бунт … Экстаз) в палитре HUD. */
   private static int happyColor(int level) {
      return switch (level) {
         case 0, 1 -> BAD;
         case 2 -> WARN;
         case 3 -> TEXT;
         case 4 -> GOOD;
         case 5 -> 8315903;
         default -> CULTURE;
      };
   }

   public void show(Player p, Resident r) {
      Camp camp = this.ctx.civ.campOf(r);
      Town t = this.ctx.civ.selectedTown(r);
      Civilization civ = this.ctx.civ.civOf(r);
      boolean compact = r.toggled(COMPACT);
      long now = System.currentTimeMillis();
      List<HudGlyphs.Line> parts = new ArrayList<>();
      this.bottomRight(p, r, civ, parts);
      if (!r.toggled(ZONE)) {
         this.zone(p, civ, parts);
      }

      // Время Войны — свой набор (КБ, таймер, цель) вместо мирных панелей города и цивилизации
      if (r.toggled(WAR) || !this.warStrip(p, r, civ, parts)) {
         this.peace(p, r, camp, t, civ, compact, now, parts);
      }

      if (this.ctx.modUi.active(p)) {
         this.hideBar(p);
         this.ctx.modUi.hud(p, parts);
         return;
      }

      List<Component> out = new ArrayList<>();
      parts.forEach(l -> out.add(l.build()));
      Component title = Component.empty().children(out);
      BossBar b = this.bars.computeIfAbsent(p.getUniqueId(), k -> {
         BossBar n = BossBar.bossBar(Component.empty(), 1.0F, Color.WHITE, Overlay.PROGRESS);
         p.showBossBar(n);
         return n;
      });
      String sig = title.toString();
      if (!sig.equals(this.last.put(p.getUniqueId(), sig))) {
         b.name(title);
      }
   }

   /** Мирный набор: слева город (или лагерь), справа цивилизация. */
   private void peace(Player p, Resident r, Camp camp, Town t, Civilization civ, boolean compact, long now, List<HudGlyphs.Line> parts) {
      List<HudGlyphs.Line> left = new ArrayList<>();
      if (r.pvpProtected(now)) {
         this.next(left).icon("shield").gap(3).text(Msg.duration(r.pvpProtectedUntil() - now), GOOD);
      }

      if (camp != null && t == null) {
         boolean raid = camp.raidOpen(now, this.ctx.camps.raidLengthMs());
         this.next(left)
            .icon("camp")
            .gap(3)
            .text(cut(camp.name(), 16), TEXT)
            .gap(5)
            .text(Math.max(0, camp.firepoints()) + "/" + this.ctx.camps.maxFirepoints(), raid ? BAD : MUTED)
            .text(raid ? "  рейд" : "", BAD);
      }

      if (t != null) {
         this.town(p, t, compact, left);
      }

      String tip = compact ? null : this.ctx.quests.tracker(p);
      if (tip != null && !tip.isBlank() && left.size() < HudGlyphs.ROWS) {
         this.next(left).icon("quests").gap(3).text(cut(tip.replaceAll("§.", ""), 44), MUTED);
      }

      parts.addAll(left);
      if (civ != null) {
         this.civ(p, civ, compact, parts);
      }
   }

   /** Левая панель города: подробно — доход, культура с прогрессом, счастье со статусом, приваты и слоты; компактно — одна строка. */
   private void town(Player p, Town t, boolean compact, List<HudGlyphs.Line> left) {
      Resident r = this.ctx.civ.resident(p);
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      double happy = sn != null ? sn.happy().percent() * 100.0 : t.get(Town.Resource.HAPPINESS);
      int happyLevel = sn != null ? sn.state().level() : (happy >= 50.0 ? 3 : 1);
      CultureLevels.Level lvl = t.cultureLevel(this.ctx.cultureLevels);
      if (compact) {
         this.next(left)
            .icon("town")
            .gap(3)
            .text(cut(t.name(), 16), TEXT)
            .gap(6)
            .icon("star")
            .gap(2)
            .text(String.valueOf(lvl.level()), TEXT)
            .gap(6)
            .icon(happy >= 50.0 ? "smile" : "frown")
            .gap(2)
            .text(Math.round(happy) + "%", happyColor(happyLevel))
            .gap(6)
            .icon("treasury")
            .gap(2)
            .text(compact(t.treasury()), t.debt() > 0.0 ? BAD : TEXT);
      } else {
         this.next(left)
            .icon("town")
            .gap(3)
            .text(cut(t.name(), 18), TEXT)
            .text(t != this.ctx.civ.townOf(r) ? " (выбран)" : "", MUTED)
            .gap(6)
            .icon("users")
            .gap(2)
            .text(String.valueOf(t.residents().size()), TEXT);
         if (sn != null) {
            Map<Stat, Double> ph = sn.perHour();
            this.next(left)
               .icon("hammer")
               .gap(2)
               .text(compact(ph.getOrDefault(Stat.HAMMERS, 0.0)), TEXT)
               .text("/ч", MUTED)
               .gap(6)
               .icon("flask")
               .gap(2)
               .text(compact(ph.getOrDefault(Stat.BEAKERS, 0.0)), TEXT)
               .text("/ч", MUTED)
               .gap(6)
               .icon("culture")
               .gap(2)
               .text(compact(ph.getOrDefault(Stat.CULTURE, 0.0)), TEXT)
               .text("/ч", MUTED);
         }

         // культура как на VimeWorld: «Уровень 6 (468 093/500 000)»
         CultureLevels.Level nextLvl = this.ctx.cultureLevels.next(lvl);
         HudGlyphs.Line cl = this.next(left).icon("star").gap(2).text("ур. " + lvl.level(), TEXT);
         if (nextLvl == null) {
            cl.gap(5).text("макс.", MUTED);
         } else {
            double f = t.cultureNeedFactor();
            double have = t.get(Town.Resource.CULTURE);
            double span = Math.max(1.0, nextLvl.requiredCulture() - lvl.requiredCulture());
            cl.gap(5).bar((have / f - lvl.requiredCulture()) / span, 36, CULTURE).gap(4).text(compact(have) + "/" + compact(nextLvl.requiredCulture() * f), MUTED);
         }

         String status = sn != null ? sn.state().name() : "";
         this.next(left)
            .icon(happy >= 50.0 ? "smile" : "frown")
            .gap(2)
            .text(Math.round(happy) + "%", happyColor(happyLevel))
            .text(status.isEmpty() ? "" : " " + status, happyColor(happyLevel))
            .gap(6)
            .icon("treasury")
            .gap(2)
            .text(compact(t.treasury()), t.debt() > 0.0 ? BAD : TEXT);
         int plots = t.plots().size();
         int plotLimit = this.ctx.townSvc.levels.get(t.level()).plots();
         int[] slots = this.ctx.buildRules.tileSlots(t);
         this.next(left)
            .icon("flag")
            .gap(2)
            .text("приваты ", MUTED)
            .text(plots + "/" + plotLimit, plots >= plotLimit ? WARN : TEXT)
            .gap(6)
            .icon("build")
            .gap(2)
            .text("слоты ", MUTED)
            .text(slots[0] + "/" + slots[1], slots[0] >= slots[1] ? WARN : TEXT);
      }

      Iterator<ConstructionService.Job> jobs = this.ctx.construction.jobsOf(t).iterator();
      if (jobs.hasNext()) {
         ConstructionService.Job j = jobs.next();
         this.next(left).icon("build").gap(3).text(cut(j.def.nameRu(), 16), TEXT).gap(5).bar(j.progress(), 36, BUILD).gap(4).text(pct(j.progress()) + "%", MUTED);
      }
   }

   /** Правая верхняя панель цивилизации (под значками зелий). */
   private void civ(Player p, Civilization civ, boolean compact, List<HudGlyphs.Line> parts) {
      List<HudGlyphs.Line> right = new ArrayList<>();
      int skip = effectRows(p);
      TechTree.Tech tech = this.ctx.research.tree().get(civ.researching());
      double f = tech == null ? 0.0 : civ.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(tech, civ));
      if (compact) {
         HudGlyphs.Line l = this.nextRight(right, skip).icon("civ").gap(3).text(cut(civ.name(), 14), TEXT).gap(6).icon("treasury").gap(2).text(compact(civ.treasury()), TEXT);
         if (tech != null) {
            l.gap(6).icon("flask").gap(2).bar(f, 24, SCIENCE).gap(3).text(pct(f) + "%", MUTED);
         }
      } else {
         HudGlyphs.Line head = this.nextRight(right, skip).icon("civ").gap(3).text(cut(civ.name(), 18), TEXT).gap(5).text(cut(this.ctx.gov.of(civ).name(), 14), MUTED);
         // лидеру — сколько талантов ждут выбора (/civ talent)
         int talents = civ.isLeader(p.getUniqueId()) ? this.ctx.talents.openLevels(civ).size() : 0;
         if (talents > 0) {
            head.gap(5).text("таланты: " + talents, CULTURE);
         }
         this.nextRight(right, skip)
            .icon("treasury")
            .gap(2)
            .text(compact(civ.treasury()), TEXT)
            .gap(6)
            .icon("city")
            .gap(2)
            .text(String.valueOf(this.ctx.civ.townsOf(civ).size()), TEXT);
         // общая наука цивилизации в час и накопленные очки религии
         this.nextRight(right, skip)
            .icon("flask")
            .gap(2)
            .text(compact(this.ctx.research.beakersPerHour(civ)), TEXT)
            .text("/ч", MUTED)
            .gap(6)
            .icon("heart")
            .gap(2)
            .text(compact(this.ctx.religion.points(civ)), TEXT);
         if (tech != null) {
            this.nextRight(right, skip).icon("flask").gap(3).text(cut(tech.name(), 16), TEXT).gap(5).bar(f, 36, SCIENCE).gap(4).text(pct(f) + "%", MUTED);
         }
      }

      parts.addAll(right);
   }

   /**
    * Правый нижний угол, снизу вверх: баланс; «До крыс»; «До очистки» (канализация и очистка мира); время МСК;
    * «Граница: город (цивилизация)» — чья культура под ногами. При GUI 480 px (авто-масштаб на 1080p) справа от хотбара
    * всего ~140 px, а ряды 1–2 стоят на высоте полоски голода, — поэтому они узкие, а широкие строки (время, граница)
    * не опускаются ниже ряда 3 (над полосками здоровья и голода).
    */
   private void bottomRight(Player p, Resident r, Civilization civ, List<HudGlyphs.Line> parts) {
      int row = 0;
      HudGlyphs.Line money = HudGlyphs.line(HudGlyphs.BOTTOM_RIGHT, row++).icon("coin").gap(3).text(num(Math.round(r.coins())), TEXT);
      if (r.debt() > 0.0) {
         money.gap(5).text("долг " + compact(r.debt()), BAD);
      }

      parts.add(money);
      if (!r.toggled(TIMERS)) {
         parts.add(HudGlyphs.line(HudGlyphs.BOTTOM_RIGHT, row++).icon("rat").gap(2).text("До крыс ", MUTED).text(CleanupService.mmss(this.ctx.dungeon.msToRats()), TEXT));
         long clean = this.ctx.cleanup.msToNext();
         if (clean >= 0L) {
            parts.add(
               HudGlyphs.line(HudGlyphs.BOTTOM_RIGHT, row++)
                  .icon("broom")
                  .gap(2)
                  .text("До очистки ", MUTED)
                  .text(CleanupService.mmss(clean), clean <= 60000L ? WARN : TEXT)
            );
         }
      }

      row = Math.max(row, 3);
      if (!r.toggled(CLOCK)) {
         ZonedDateTime now = ZonedDateTime.now(this.zone());
         parts.add(HudGlyphs.line(HudGlyphs.BOTTOM_RIGHT, row++).icon("clock").gap(2).text((r.toggled(COMPACT) ? TIME : DATE_TIME).format(now), TEXT).text(" МСК", MUTED));
      }

      if (!r.toggled(BORDER)) {
         Location l = p.getLocation();
         // без слова «Граница:» — иначе при GUI 480 px строка наезжает на actionbar
         HudGlyphs.Line bl = HudGlyphs.line(HudGlyphs.BOTTOM_RIGHT, row).icon("flag").gap(2);
         parts.add(bl);
         Town here = this.ctx.townAtChunk(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
         if (this.ctx.dungeon.inside(l)) {
            bl.text("Подземелье", WARN);
         } else if (here == null) {
            bl.text("Пустошь", MUTED);
         } else {
            Civilization owner = this.ctx.civ.civOf(here);
            int c = owner == null ? TEXT : (owner == civ ? GOOD : (this.ctx.wars.hostile(owner, civ) ? BAD : TEXT));
            bl.text(cut(here.name(), 16), c).text(owner == null ? "" : " (" + cut(owner.name(), 14) + ")", MUTED);
         }
      }
   }

   /** Плашка над хотбаром: где стоишь и можно ли тут PvP («Пустошь — PvP», «Podolsk — без PvP», «… — ВОЙНА»). */
   private void zone(Player p, Civilization civ, List<HudGlyphs.Line> parts) {
      Location l = p.getLocation();
      HudGlyphs.Line z = HudGlyphs.line(HudGlyphs.BOTTOM_CENTER, 0);
      Town claim = this.ctx.civ.townAt(l.getBlock());
      Town culture = claim != null ? claim : this.ctx.townAtChunk(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
      if (this.ctx.dungeon.inside(l)) {
         z.icon("sword").gap(3).text("Подземелье", TEXT).text(" — PvP", BAD);
      } else if (claim != null) {
         Civilization owner = this.ctx.civ.civOf(claim);
         if (this.ctx.warActive) {
            z.icon("sword").gap(3).text(cut(claim.name(), 18), TEXT).text(" — ВОЙНА", BAD);
         } else if (owner != null && civ != null && this.ctx.wars.hostile(owner, civ)) {
            z.icon("sword").gap(3).text(cut(claim.name(), 18), TEXT).text(" — PvP с врагами", WARN);
         } else {
            z.icon("peace").gap(3).text(cut(claim.name(), 18), TEXT).text(" — без PvP", GOOD);
         }
      } else if (culture != null) {
         z.icon("flag").gap(3).text("Земли " + cut(culture.name(), 16), TEXT).text(" — PvP", WARN);
      } else {
         z.icon("sword").gap(3).text("Пустошь", TEXT).text(" — PvP", BAD);
      }

      parts.add(z);
   }

   /**
    * Военная полоса по центру сверху (Cristalix): слева прочность контрольных блоков своего города, по центру таймер
    * до конца войны, справа — блоки города цели; ниже «◀ Цель: Цивилизация · Город ▶» (сменить — /civ wartarget или клавиша G).
    */
   private boolean warStrip(Player p, Resident r, Civilization civ, List<HudGlyphs.Line> parts) {
      if (!this.ctx.warActive || civ == null) {
         return false;
      }

      List<Civilization> enemies = this.enemies(civ);
      if (enemies.isEmpty()) {
         return false;
      }

      Location l = p.getLocation();
      Town here = this.ctx.townAtChunk(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
      Civilization hereCiv = here == null ? null : this.ctx.civ.civOf(here);
      Town ours = hereCiv == civ ? here : this.ctx.civ.town(civ.capital());
      if (ours == null || this.ctx.civ.civOf(ours) != civ) {
         ours = this.ctx.civ.townOf(r);
      }

      Civilization target;
      Town theirs;
      if (hereCiv != null && enemies.contains(hereCiv)) {
         target = hereCiv;
         theirs = here;
      } else {
         target = this.target(p, enemies);
         theirs = this.ctx.civ.town(target.capital());
         if (theirs == null || this.ctx.civ.civOf(theirs) != target) {
            List<Town> ts = this.ctx.civ.townsOf(target);
            theirs = ts.isEmpty() ? null : ts.get(0);
         }
      }

      long left = this.ctx.wars.warLeftMs();
      HudGlyphs.Line timer = HudGlyphs.line(HudGlyphs.TOP_CENTER, 0).icon("hourglass").gap(3).text(left < 0L ? "война" : CleanupService.mmss(left), left >= 0L && left <= 600000L ? WARN : TEXT);
      parts.add(timer);
      int half = timer.width() / 2 + 3;
      this.cbPills(ours, -1, -half, parts);
      this.cbPills(theirs, 1, half, parts);
      HudGlyphs.Line names = HudGlyphs.line(HudGlyphs.TOP_CENTER, 1)
         .icon("crown")
         .gap(2)
         .text(ours == null ? "—" : cut(ours.name(), 14), GOOD)
         .gap(8)
         .icon("left")
         .gap(1)
         .icon("target")
         .gap(2)
         .text(cut(target.name(), 14), BAD)
         .text(theirs == null ? "" : " · " + cut(theirs.name(), 14), MUTED)
         .gap(1)
         .icon("right");
      if (enemies.size() > 1) {
         names.gap(4).text(enemies.indexOf(target) + 1 + "/" + enemies.size(), MUTED);
      }

      parts.add(names);
      return true;
   }

   /**
    * До 3 плашек «щит hp/max» контрольных блоков, от края таймера наружу (dir −1 влево, +1 вправо): так полоса
    * умещается в 480 px GUI (авто-масштаб на 1080p). Если блоков больше, третья — «+N · целых».
    */
   private void cbPills(Town t, int dir, int from, List<HudGlyphs.Line> parts) {
      List<HudGlyphs.Line> pills = new ArrayList<>();
      List<ControlService.Cb> cbs = t == null ? List.of() : this.ctx.control.of(t);
      if (cbs.isEmpty()) {
         pills.add(HudGlyphs.line(HudGlyphs.TOP_CENTER, 0).icon("shield").gap(2).text("нет КБ", MUTED));
      }

      for (int i = 0; i < cbs.size() && i < 3; i++) {
         HudGlyphs.Line pill = HudGlyphs.line(HudGlyphs.TOP_CENTER, 0);
         if (i == 2 && cbs.size() > 3) {
            long alive = cbs.stream().skip(2).filter(c -> c.hp() > 0).count();
            pill.icon("shield").gap(2).text("+" + (cbs.size() - 2), MUTED).gap(3).text(alive + " цел.", alive > 0 ? TEXT : MUTED);
         } else {
            ControlService.Cb c = cbs.get(i);
            double f = c.hp() / (double)Math.max(1, c.max());
            pill.icon("shield").gap(2).text(c.hp() + "/" + c.max(), c.hp() <= 0 ? MUTED : (f > 0.5 ? GOOD : (f > 0.25 ? WARN : BAD)));
         }

         pills.add(pill);
      }

      int x = from;
      for (HudGlyphs.Line pill : pills) {
         int w = pill.width();
         parts.add(pill.offset(x + dir * w / 2));
         x += dir * (w + 3);
      }
   }

   private List<Civilization> enemies(Civilization civ) {
      List<Civilization> l = new ArrayList<>(this.ctx.wars.enemiesOf(civ));
      l.sort(Comparator.comparing(Civilization::name, String.CASE_INSENSITIVE_ORDER));
      return l;
   }

   private Civilization target(Player p, List<Civilization> enemies) {
      String key = this.targets.get(p.getUniqueId());
      for (Civilization c : enemies) {
         if (c.key().equals(key)) {
            return c;
         }
      }

      return enemies.get(0);
   }

   /** /civ wartarget next|prev — листать цель в военной полосе. */
   public void cycleTarget(Player p, int dir) {
      Civilization civ = this.ctx.civ.civOf(this.ctx.civ.resident(p));
      List<Civilization> enemies = civ == null ? List.of() : this.enemies(civ);
      if (enemies.isEmpty()) {
         throw Msg.fail("Ваша цивилизация ни с кем не воюет.");
      }

      int i = enemies.indexOf(this.target(p, enemies));
      Civilization next = enemies.get(Math.floorMod(i + dir, enemies.size()));
      this.targets.put(p.getUniqueId(), next.key());
      Msg.info(p, "Цель войны в HUD: §f" + next.name() + " §7(" + (enemies.indexOf(next) + 1) + "/" + enemies.size() + ")");
      this.ctx.hud.refresh(p);
   }

   private ZoneId zone() {
      try {
         return ZoneId.of(this.ctx.plugin.getConfig().getString("war.time.zone", "Europe/Moscow"));
      } catch (RuntimeException e) {
         return ZoneId.of("Europe/Moscow");
      }
   }

   private HudGlyphs.Line next(List<HudGlyphs.Line> rows) {
      HudGlyphs.Line l = HudGlyphs.line(HudGlyphs.TOP_LEFT, Math.min(rows.size(), HudGlyphs.ROWS - 1));
      if (rows.size() < HudGlyphs.ROWS) {
         rows.add(l);
      }

      return l;
   }

   /**
    * Значки эффектов зелий клиент рисует в правом верхнем углу: полезные — рядом сверху (y 1–25), остальные — вторым рядом (y 27–51).
    * Панель цивилизации там же, поэтому при эффектах она опускается под них (строка HUD — 14 px).
    */
   private static int effectRows(Player p) {
      boolean good = false;
      boolean other = false;

      for (PotionEffect e : p.getActivePotionEffects()) {
         if (e.hasIcon()) {
            if (e.getType().getCategory() == PotionEffectTypeCategory.BENEFICIAL) {
               good = true;
            } else {
               other = true;
            }
         }
      }

      return other ? 4 : (good ? 2 : 0);
   }

   private HudGlyphs.Line nextRight(List<HudGlyphs.Line> rows, int skip) {
      HudGlyphs.Line l = HudGlyphs.line(HudGlyphs.TOP_RIGHT, Math.min(skip + rows.size(), HudGlyphs.ROWS - 1));
      if (skip + rows.size() < HudGlyphs.ROWS) {
         rows.add(l);
      }

      return l;
   }
}
