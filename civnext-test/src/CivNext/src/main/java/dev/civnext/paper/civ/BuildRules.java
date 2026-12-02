package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.util.List;
import java.util.Set;

public final class BuildRules {
   /**
    * Убраны из игры (ТЗ вики, 12.10.2026): Госпиталя нет на вики VimeWorld, Конюшня есть только на старой Classic-вики.
    * Определения пока остаются в structures.yml только для одноразовой миграции (TownService.removeObsolete).
    */
   public static final Set<String> REMOVED = Set.of("hospital", "stable");
   public static final Set<String> NOT_BUILDABLE = Set.of("camp", "town_hall", "warcamp", "war_ship", "hospital", "stable");
   private final CivContext ctx;
   private static final Set<String> NAVAL = Set.of(
      "shipyard", "lighthouse", "fishing_boat", "trade_ship", "arrow_ship", "cannon_ship", "tesla_ship", "scout_ship"
   );
   private static final Set<String> TOWERS = Set.of("arrow_tower", "cannon_tower", "tesla_tower");

   public BuildRules(CivContext ctx) {
      this.ctx = ctx;
   }

   /** В каталоге /build: всё, кроме NOT_BUILDABLE, плюс Ратуша (её /build — перенос города). */
   public static boolean inCatalog(String id) {
      return id.equals("town_hall") || !NOT_BUILDABLE.contains(id);
   }

   public static boolean isMain(String id) {
      return id.equals("town_hall") || id.equals("capitol");
   }

   /** Главное здание города: построенный Капитолий, иначе Ратуша; null — ещё не построено. */
   public StructureInstance mainBuilding(Town t) {
      StructureInstance hall = null;
      for (StructureInstance s : this.ctx.structures.values()) {
         if (s.town().equalsIgnoreCase(t.name()) && isMain(s.def().id())) {
            if (s.def().id().equals("capitol")) {
               return s;
            }

            hall = s;
         }
      }

      return hall;
   }

   /**
    * Стройка главного здания того же типа, что уже стоит в городе, — перенос города: по готовности старое здание сносится,
    * а центр культуры переезжает к новому (культура и всё остальное сохраняются).
    */
   public boolean isRelocation(StructureDef d, Town t) {
      StructureInstance main = t == null || !isMain(d.id()) ? null : this.mainBuilding(t);
      return main != null && main.def().id().equals(d.id());
   }

   private String relocationBlocker(StructureDef d, Town t, Resident r, boolean checkMoney) {
      if (d.id().equals("town_hall")) {
         StructureInstance main = this.mainBuilding(t);
         if (main == null) {
            return "Ратуша ставится при основании города; перенести можно уже построенную";
         }

         if (main.def().id().equals("capitol")) {
            return "в городе Капитолий — перенос города стройкой Капитолия на новом месте";
         }
      }

      if (!this.ctx.civ.manages(r, t)) {
         return "перенести город может мэр или лидер цивилизации";
      }

      if (t.captured()) {
         return "захваченный город нельзя перенести";
      }

      if (this.ctx.construction.jobs.values().stream().anyMatch(j -> j.town.equalsIgnoreCase(t.name()) && isMain(j.def.id()))) {
         return "перенос уже строится (/build progress)";
      }

      return checkMoney && t.treasury() < this.cost(d, t) ? "в казне нет " + Msg.coins(this.cost(d, t)) : null;
   }

   public boolean enforceTechs() {
      return this.ctx.plugin.getConfig().getBoolean("items.enforce-techs", true);
   }

   public double cost(StructureDef d, Town t) {
      CivContext.Stats st = this.ctx.stats(d.id());
      double v = st == null ? 0.0 : st.cost();
      Civilization c = this.ctx.civ.civOf(t);
      if (TOWERS.contains(d.id()) && this.ctx.nations.is(c, "aztec")) {
         v *= 0.9;
      }

      if (NAVAL.contains(d.id()) && this.ctx.nations.is(c, "turkish")) {
         v *= 0.9;
      }

      v *= this.ctx.events.factor("build-coin");
      if ("military".equals(d.category()) && this.ctx.events.world("world_wars")) {
         v *= 0.75;
      }

      // Пирамида + торговый ресурс «Золото» в городе: цены построек −15%
      if (this.ctx.wonders.civHas(c, "w_pyramid") && this.ctx.trade.count(t, "gold") > 0) {
         v *= 0.85;
      }

      return Math.round(v);
   }

   public double upkeep(String id, Town t) {
      CivContext.Stats st = this.ctx.stats(id);
      double v = st == null ? 0.0 : st.upkeep();
      Civilization c = this.ctx.civ.civOf(t);
      if (TOWERS.contains(id) && this.ctx.nations.is(c, "aztec")) {
         v *= 0.75;
      }

      if (NAVAL.contains(id) && this.ctx.nations.is(c, "turkish")) {
         v *= 0.75;
      }

      return v;
   }

   public double hammerFactor(StructureDef d, Town t) {
      Civilization c = this.ctx.civ.civOf(t);
      if (NAVAL.contains(d.id()) && this.ctx.nations.is(c, "turkish")) {
         return 0.75;
      } else if (d.wonder() && this.ctx.nations.is(c, "egyptian")) {
         // Египтяне: чудеса света требуют меньше молоточков
         return 1.0 - this.ctx.nations.val("egyptian", "wonder-hammers-pct", 20.0) / 100.0;
      } else {
         return 1.0;
      }
   }

   /** Есть ли в городе здание с таким названием (засчитывается и национальная замена: Додзё вместо Бараков). */
   private boolean hasBuilding(Town t, String nameRu) {
      return this.ctx
         .structures
         .values()
         .stream()
         .anyMatch(
            x -> x.town().equalsIgnoreCase(t.name())
               && (
                  x.def().nameRu().equalsIgnoreCase(nameRu)
                     || NationService.REPLACES.containsKey(x.def().id())
                        && this.ctx.catalog.containsKey(NationService.REPLACES.get(x.def().id()))
                        && this.ctx.catalog.get(NationService.REPLACES.get(x.def().id())).nameRu().equalsIgnoreCase(nameRu)
               )
         );
   }

   private static final java.util.regex.Pattern ALL_TOWNS = java.util.regex.Pattern.compile("^(.+?) во всех городах( \\(кроме захваченных\\))?$");
   private static final java.util.regex.Pattern BANK_LEVEL = java.util.regex.Pattern.compile("^(\\d+) уровень банка.*$");

   /**
    * Требование постройки (structure_stats «requires»): «Здание», «Здание во всех городах [(кроме захваченных)]»,
    * части через « + » («… + 10 уровень банка в том городе, где стоит»). null — выполнено.
    */
   private String requiresProblem(String requires, Town t, Civilization c) {
      for (String part : requires.split(" \\+ ")) {
         part = part.trim();
         java.util.regex.Matcher all = ALL_TOWNS.matcher(part);
         java.util.regex.Matcher bank = BANK_LEVEL.matcher(part);
         if (all.matches()) {
            boolean skipCaptured = all.group(2) != null;
            for (Town o : this.ctx.civ.townsOf(c)) {
               if (!(skipCaptured && o.captured()) && !this.hasBuilding(o, all.group(1))) {
                  return "сначала постройте «" + all.group(1) + "» во всех городах (нет в " + o.name() + ")";
               }
            }
         } else if (bank.matches()) {
            int need = Integer.parseInt(bank.group(1));
            if (this.ctx.bank.bankLevel(t) < need) {
               return "нужен " + need + " уровень банка в этом городе (сейчас " + this.ctx.bank.bankLevel(t) + ", /t upgrade)";
            }
         } else if (!this.hasBuilding(t, part)) {
            return "сначала постройте «" + part + "»";
         }
      }

      return null;
   }

   /** Слоты улучшений клеток (категория tile): {занято вместе со стройками, лимит уровня города + нации}. */
   public int[] tileSlots(Town t) {
      int limit = this.ctx.townSvc.levels.get(t.level()).tileImprovements() + this.ctx.nations.extraSlots(t);
      long used = this.ctx.structures.values().stream().filter(x -> x.town().equalsIgnoreCase(t.name()) && "tile".equals(x.def().category())).count()
         + this.ctx.construction.jobs.values().stream().filter(j -> j.town.equalsIgnoreCase(t.name()) && "tile".equals(j.def.category())).count();
      return new int[]{(int)used, limit};
   }

   public String blocker(StructureDef d, Town t, Civilization c, Resident r, boolean checkMoney) {
      if (!Roles.can(this.ctx.civ.roles(r), Roles.Action.TOWN_BUILD)) {
         return "строят мэр и помощники";
      }

      if (c == null) {
         return "город без цивилизации";
      }

      if (d.wonder() && c.province()) {
         return "провинции не строят чудеса";
      }

      if (this.ctx.warActive) {
         return "во Время Войны /build отключён";
      }

      if (REMOVED.contains(d.id())) {
         return "постройка убрана из игры";
      }

      if (d.id().equals("town_hall") || this.isRelocation(d, t)) {
         return this.relocationBlocker(d, t, r, checkMoney);
      }

      if (d.nation() != null && !d.nation().isEmpty() && !d.nation().equals(this.ctx.nations.of(c))) {
         NationService.Nation n = NationService.ALL.get(d.nation());
         return "национальная постройка нации «" + (n == null ? d.nation() : n.name()) + "» (/civ nation)";
      }

      // национальная постройка заменяет обычную: у греков вместо Университета — Академия и т.п.
      String replacement = this.ctx.nations.replacementOf(c, d.id());
      if (replacement != null) {
         StructureDef rd = this.ctx.catalog.get(replacement);
         return "у нации «" + this.ctx.nations.nation(c).name() + "» вместо неё — «" + (rd == null ? replacement : rd.nameRu()) + "»";
      }

      if ("tile".equals(d.category())) {
         int[] slots = this.tileSlots(t);
         int used = slots[0];
         int limit = slots[1];
         if (used >= limit) {
            return "нет свободных слотов улучшений (" + used + "/" + limit + ", /t upgrade)";
         }
      }

      if (d.id().equals("capitol")) {
         // один Капитолий на цивилизацию — в столице; провинция строит его последним шагом перед цивилизацией
         if (!t.name().equalsIgnoreCase(c.capital())) {
            return "Капитолий строится только в столице (" + c.capital() + ")";
         }

         if (c.province()) {
            List<String> missing = this.ctx.townSvc.capitolPrereqsMissing(c);
            if (!missing.isEmpty()) {
               return "сначала: " + String.join(", ", missing);
            }
         }
      }

      String wonderWhy = this.ctx.wonders.blocker(d, t, c);
      if (wonderWhy != null) {
         return wonderWhy;
      }

      if (!t.captured() || !d.wonder() && !d.id().equals("capitol") && !d.id().equals("town_hall")) {
         CivContext.Stats st = this.ctx.stats(d.id());
         if (st != null && !st.tech().isEmpty() && this.enforceTechs()) {
            TechTree.Tech tech = this.ctx.research.tree().find(st.tech());
            if (tech != null && !c.hasTech(tech.id())) {
               return "нужно исследование «" + tech.name() + "»";
            }
         }

         if (st != null && !st.requires().isEmpty()) {
            String why = this.requiresProblem(st.requires(), t, c);
            if (why != null) {
               return why;
            }
         }

         if (st != null && st.limit() > 0) {
            long count = this.ctx
                  .structures
                  .values()
                  .stream()
                  .filter(
                     x -> x.def().id().equals(d.id())
                        && (
                           st.limitScope().equals("civ")
                              ? c.key().equals(this.ctx.civ.town(x.town()) == null ? null : this.ctx.civ.town(x.town()).civ())
                              : x.town().equalsIgnoreCase(t.name())
                        )
                  )
                  .count()
               + this.ctx.construction.jobs.values().stream().filter(j -> j.def.id().equals(d.id()) && j.town.equalsIgnoreCase(t.name())).count();
            int limit = st.limit();
            if (d.id().equals("cannon_ship") && this.ctx.wonders.civHas(c, "w_great_lighthouse")) {
               limit++;
            }

            if (count >= limit) {
               return "лимит: " + limit + (st.limitScope().equals("civ") ? " на цивилизацию" : " на город");
            }
         }

         return checkMoney && st != null && t.treasury() < this.cost(d, t) ? "в казне нет " + Msg.coins(this.cost(d, t)) : null;
      } else {
         return "захваченный город не строит чудеса света и главное здание";
      }
   }
}
