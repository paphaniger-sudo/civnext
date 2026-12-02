package dev.civnext.paper.command;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.foundation.FoundationReport;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.BuildRules;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.Shape;
import dev.civnext.paper.civ.TradeService;
import dev.civnext.paper.civ.WaterSites;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.world.TemplateRepository;
import dev.civnext.paper.world.WorldSampler;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class BuildCommand extends CivCommandBase {
   private static final Set<String> NOT_BUILDABLE = BuildRules.NOT_BUILDABLE;
   /** Высота нижнего слоя из «/build <здание> <y>» — держится, пока игрок обновляет превью этой стройки. */
   private static final java.util.Map<java.util.UUID, Integer> EXACT_Y = new java.util.concurrent.ConcurrentHashMap<>();

   public BuildCommand(CivContext ctx) {
      super(ctx);
   }

   private Town myTown(Resident r) {
      Town t = this.ctx.civ.selectedTown(r);
      if (t == null) {
         throw Msg.fail("Строить может только житель города.");
      } else {
         return t;
      }
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "":
            this.ctx.screens.catalog().open(p, this.myTown(r));
            break;
         case "list":
            if (a.length > 1) {
               this.menu(p, a[1]);
            } else {
               this.ctx.screens.catalog().open(p, this.myTown(r));
            }
            break;
         case "progress":
            this.progress(p, this.myTown(r));
            break;
         case "calc":
            this.progress(p, this.myTown(r));
            break;
         case "nearest":
            this.nearest(p, false);
            break;
         case "validatenearest":
            this.nearest(p, true);
            break;
         case "repairnearest":
         case "repair":
            this.repair(p);
            break;
         case "refreshnearest":
         case "refresh":
            this.refresh(p);
            break;
         case "demolishnearest":
         case "demolish":
            this.demolish(p);
            break;
         case "bonuses":
            Ui.notice(p, "§eБонусы стройки", this.ctx.wonders.bonuses(this.myTown(r)), null);
            break;
         case "style":
         case "styles":
         case "стиль":
            this.ctx.styles.command(p, this.myTown(r), tail(a, 1));
            break;
         case "height":
         case "высота":
            if (a.length < 2) {
               Msg.info(p, "Смещение по высоте сейчас: " + this.ctx.styles.height(p) + ". /build height <−5..5> — поднять/опустить следующую постройку.");
            } else {
               try {
                  this.ctx.styles.setHeight(p, Integer.parseInt(a[1].replace('−', '-')));
               } catch (NumberFormatException e) {
                  throw Msg.fail("/build height <число>");
               }
            }
            break;
         default:
            // /build <здание> [высота]: число в конце — высота нижнего слоя здания
            StructureDef def = this.find(String.join(" ", a));
            Integer exactY = null;
            if (def == null && a.length > 1) {
               try {
                  exactY = Integer.parseInt(a[a.length - 1].replace('−', '-'));
                  def = this.find(String.join(" ", java.util.Arrays.copyOf(a, a.length - 1)));
               } catch (NumberFormatException e) {
                  exactY = null;
               }
            }

            if (def == null) {
               throw Msg.fail("Нет постройки «" + String.join(" ", a) + "» (/build list).");
            }

            if (exactY == null) {
               EXACT_Y.remove(p.getUniqueId());
            } else {
               EXACT_Y.put(p.getUniqueId(), exactY);
            }

            this.chooseStyle(p, def);
      }
   }

   private StructureDef find(String q) {
      StructureDef d = this.ctx.catalog.get(q.toLowerCase(Locale.ROOT));
      if (d != null) {
         return d;
      }

      for (StructureDef x : this.ctx.catalog.values()) {
         if (x.nameRu().equalsIgnoreCase(q)) {
            return x;
         }
      }

      return null;
   }

   private void menu(Player p, String filter) {
      EXACT_Y.remove(p.getUniqueId());
      Resident r = this.ctx.civ.resident(p);
      Town t = this.myTown(r);
      Civilization c = this.ctx.civ.civOf(t);
      List<String> lines = new ArrayList<>();
      lines.add("§7Казна города: §6" + Msg.coins(t.treasury()) + "§7. Постройка встанет перед вами по сетке чанков.");
      lines.add("§7Цвет: §aможно§7, §eне хватает денег§7, §8нельзя (наведите — почему).");
      List<Ui.Button> b = new ArrayList<>();

      for (StructureDef d : this.ctx.catalog.values()) {
         if (BuildRules.inCatalog(d.id())
            && (filter.isEmpty() || d.category().equalsIgnoreCase(filter) || d.nameRu().toLowerCase().contains(filter.toLowerCase()))) {
            String why = this.blocker(d, t, c, r, false);
            CivContext.Stats st = this.ctx.stats(d.id());
            double cost = this.ctx.buildRules.cost(d, t);
            String fx = String.join("\n", this.ctx.effects.describe(d.id()));
            String color = why == null ? (t.treasury() >= cost ? "§a" : "§e") : "§8";
            String tip = "§7"
               + (d.wonder() ? "Чудо света" : d.category())
               + ", "
               + d.footprint()
               + "\n§6"
               + Msg.coins(cost)
               + "  §c"
               + Msg.num(this.ctx.construction.hammersFor(d))
               + " молоточков"
               + (st != null && st.upkeep() > 0.0 ? "\n§7Содержание: " + Msg.coins(st.upkeep()) + "/сутки" : "")
               + (st != null && !st.tech().isEmpty() ? "\n§7Технология: " + st.tech() : "")
               + (st != null && !st.requires().isEmpty() ? "\n§7Нужно здание: " + st.requires() : "")
               + (fx.isEmpty() ? "" : "\n§eДаёт:\n" + fx)
               + (why == null ? "" : "\n§c" + why);
            b.add(new Ui.Button(color + d.nameRu(), tip, why == null ? pl -> this.confirm(pl, d) : null));
         }
      }

      Ui.menu(p, "§aПостройки города " + t.name(), lines, null, b, 3);
   }

   private String blocker(StructureDef d, Town t, Civilization c, Resident r, boolean checkMoney) {
      return this.ctx.buildRules.blocker(d, t, c, r, checkMoney);
   }

   /**
    * Перед стройкой — выбор стиля: темы, в которых есть модель этого здания (стандартная первой). Если модель только
    * стандартная — сразу превью. Клик по стилю — превью в этом стиле; стиль запоминается для следующих построек.
    */
   private void chooseStyle(Player p, StructureDef d) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.myTown(r);
      String why = this.blocker(d, t, this.ctx.civ.civOf(t), r, true);
      if (why != null) {
         throw Msg.fail(d.nameRu() + ": " + why + ".");
      }

      List<String> themes = this.ctx.styles.themesFor(d.id());
      if (themes.size() <= 1 || dev.civnext.paper.civ.WallService.isWall(d.id())) {
         this.confirm(p, d);
         return;
      }

      String cur = this.ctx.styles.titleFor(p, t, d.id());
      List<Ui.Button> buttons = new ArrayList<>();
      for (String th : themes) {
         String title = dev.civnext.paper.civ.StyleService.title(th);
         buttons.add(new Ui.Button((title.equals(cur) ? "§a▶ " : "§f") + title, "§7Показать превью «" + d.nameRu() + "» в стиле «" + title + "»", pl -> {
            this.ctx.styles.pick(pl, th);
            this.confirm(pl, d);
         }));
      }

      buttons.add(new Ui.Button("§b? Вики", "§7Страница «" + d.nameRu() + "» в вики", pl -> this.ctx.wiki.open(pl, dev.civnext.paper.wiki.WikiService.buildingPage(d.id()))));
      List<String> lines = List.of(
         "§7У «" + d.nameRu() + "» есть модели в " + themes.size() + " стилях. Выберите стиль — покажем превью на месте стройки.",
         "§7Сейчас: §f" + cur + "§7. Выбор запомнится для следующих построек."
      );
      Ui.menu(p, "§dСтиль: «" + d.nameRu() + "»", lines, null, buttons, 2);
      Ui.chatButtons(p, buttons);
   }

   private void confirm(Player p, StructureDef d) {
      Resident r = this.ctx.civ.resident(p);
      Town t = this.myTown(r);
      Civilization c = this.ctx.civ.civOf(t);
      String why = this.blocker(d, t, c, r, true);
      if (why != null) {
         throw Msg.fail(d.nameRu() + ": " + why + ".");
      }

      if (dev.civnext.paper.civ.WallService.isWall(d.id())) {
         // стены — линией по двум точкам (удары пустой рукой), а не моделью по сетке чанков
         this.ctx.walls.begin(p, d);
         return;
      }

      BuildCommand.Site site = this.site(p, d, t);
      CivContext.Stats st = this.ctx.stats(d.id());
      double cost = this.ctx.buildRules.cost(d, t);
      int shown = this.ctx.preview.show(p, site.t, site.x, site.y, site.z, site);
      int seconds = this.ctx.plugin.getConfig().getInt("construction.preview-seconds", 60);
      List<String> lines = new ArrayList<>();
      lines.add("§bПревью на месте стройки (" + Msg.num(shown) + " блоков, видит только вы, " + seconds + " с).");
      lines.add("§7Бедрок — граница зоны: он стоит, пока идёт стройка, и исчезнет при её окончании.");
      lines.add("§7Не нравится место или сторона — закройте окно, повернитесь или шагните и нажмите «Обновить».");
      lines.add("§7Стиль: §d" + this.ctx.styles.titleFor(p, t, d.id()));
      lines.add(
         "§7Цена: §6" + Msg.coins(cost) + "§7 из казны, §c" + Msg.num(this.ctx.construction.hammersFor(d)) + " молоточков§7, ~" + this.estimate(d, t) + "."
      );
      if (this.ctx.buildRules.isRelocation(d, t)) {
         lines.add("§6Перенос города: §7когда стройка закончится, старое здание «" + d.nameRu() + "» снесётся,");
         lines.add("§7а центр культуры переедет сюда — баффы биомов считаются по новому месту. Культура, жители,");
         lines.add("§7приваты, постройки и технологии сохраняются; новый город не создаётся.");
      }

      List<String> fx = this.ctx.effects.describe(d.id());
      if (!fx.isEmpty()) {
         lines.add("§eЧто даст городу:");

         for (String l : fx) {
            lines.add(" " + l);
         }
      }

      List<Ui.Button> buttons = new ArrayList<>(List.of(
         new Ui.Button("§a✔ Строить здесь", "§7Здание будет строиться на показанном месте", pl -> this.commit(pl, d)),
         new Ui.Button("§e⟳ Обновить превью", "§7Пересчитать место по вашему положению", pl -> this.confirm(pl, d))
      ));
      if (this.ctx.styles.themesFor(d.id()).size() > 1) {
         buttons.add(new Ui.Button("§d🎨 Другой стиль", "§7Выбрать другой стиль постройки", pl -> this.chooseStyle(pl, d)));
      }

      buttons.add(new Ui.Button("§b? Вики", "§7Страница «" + d.nameRu() + "» в вики (превью останется)", pl -> this.ctx.wiki.open(pl, dev.civnext.paper.wiki.WikiService.buildingPage(d.id()))));
      buttons.add(new Ui.Button("§c✘ Отмена", "§7Убрать превью", pl -> {
         this.ctx.preview.clear(pl);
         Msg.info(pl, "Стройка отменена.");
      }));
      Ui.menu(p, "§aПостроить «" + d.nameRu() + "»?", lines, null, buttons, 1, null, "Закрыть (превью останется)");
      Ui.chatButtons(p, buttons);
   }

   private String estimate(StructureDef d, Town t) {
      double min = this.ctx.plugin.getConfig().getDouble("construction.min-hammers-per-hour", 300.0);
      double perHour = Math.max(min, t.lastHour(Town.Resource.HAMMERS) * this.ctx.construction.hammerRate());
      return Msg.duration((long)(this.ctx.construction.hammersFor(d) / perHour * 3600000.0 / Math.max(0.001, this.ctx.clock.speed())));
   }

   private void commit(Player pl, StructureDef d) {
      if (this.ctx.preview.payload(pl) instanceof BuildCommand.Site s && s.defId.equals(d.id())) {
         Resident r = this.ctx.civ.resident(pl);
         Town t = this.myTown(r);
         Civilization c = this.ctx.civ.civOf(t);
         String why = this.blocker(d, t, c, r, true);
         if (why != null) {
            throw Msg.fail(why + ".");
         }

         if (this.ctx.civ.overlapping(pl.getWorld().getName(), s.x, s.y, s.z, s.t.sizeX(), s.t.sizeY(), s.t.sizeZ()) != null) {
            throw Msg.fail("Место уже занято другой постройкой — вызовите /build ещё раз.");
         }

         CivContext.Stats st = this.ctx.stats(d.id());
         double cost = this.ctx.buildRules.cost(d, t);
         if (!t.withdraw(cost)) {
            throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
         }

         this.ctx.preview.clear(pl);
         int claimed = this.autoClaim(t, pl.getWorld().getName(), s);
         ConstructionService.Job j = this.ctx.construction.start(d, t, pl.getWorld(), s.x, s.y, s.z, s.res);
         if (claimed > 0) {
            Msg.info(pl, "Под здание запривачено чанков: " + claimed + ".");
         }

         this.ctx
            .townSvc
            .tell(
               t,
               "§aНачата стройка «"
                  + d.nameRu()
                  + "» в стиле «"
                  + dev.civnext.paper.civ.StyleService.title(s.res().theme())
                  + "» ("
                  + pl.getName()
                  + "), ~"
                  + this.ctx.construction.eta(j)
                  + ". Здание растёт по минутному тику молоточков, зона обведена бедроком."
            );
      } else {
         throw Msg.fail("Превью уже скрыто — вызовите /build " + d.nameRu() + " ещё раз.");
      }
   }

   public void buildNow(Player pl, StructureDef d) {
      Resident r = this.ctx.civ.resident(pl);
      Town t = this.myTown(r);
      Civilization c = this.ctx.civ.civOf(t);
      String why = this.blocker(d, t, c, r, true);
      if (why != null) {
         throw Msg.fail(d.nameRu() + ": " + why + ".");
      }

      if (dev.civnext.paper.civ.WallService.isWall(d.id())) {
         this.ctx.walls.begin(pl, d);
         return;
      }

      BuildCommand.Site s = this.site(pl, d, t);
      Shape busy = this.ctx.civ.overlapping(pl.getWorld().getName(), s.x, s.y, s.z, s.t.sizeX(), s.t.sizeY(), s.t.sizeZ());
      if (busy != null) {
         throw Msg.fail("Место уже занято другой постройкой (" + busy.owner() + ", " + busy.minX() + " " + busy.minY() + " " + busy.minZ() + ").");
      }

      double cost = this.ctx.buildRules.cost(d, t);
      if (!t.withdraw(cost)) {
         throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
      }

      this.autoClaim(t, pl.getWorld().getName(), s);
      ConstructionService.Job j = this.ctx.construction.start(d, t, pl.getWorld(), s.x, s.y, s.z, s.res);
      this.ctx.townSvc.tell(t, "§aНачата стройка «" + d.nameRu() + "» в стиле «" + dev.civnext.paper.civ.StyleService.title(s.res().theme()) + "» (" + pl.getName() + "), ~" + this.ctx.construction.eta(j) + ".");
   }

   private BuildCommand.Site site(Player p, StructureDef d, Town t) {
      String dir = switch (p.getFacing()) {
         case NORTH -> "north";
         case SOUTH -> "south";
         case WEST -> "west";
         default -> "east";
      };

      TemplateRepository.Resolved res;
      try {
         res = this.ctx.templates.resolve(d, this.ctx.templateFolders.get(d.id()), dir, this.ctx.styles.themeFor(p, t, d.id()));
      } catch (IOException e) {
         throw Msg.fail("Нет модели постройки: " + e.getMessage());
      }

      Template tp = res.template();
      Location l = p.getLocation();
      int[] corner = ChunkGrid.cornerInFront(l.getBlockX(), l.getBlockZ(), dir, tp.chunksX(), tp.chunksZ());
      if (TradeService.tradeBuilding(d.id()) && tp.chunksX() == 1 && tp.chunksZ() == 1) {
         corner = new int[]{l.getBlockX() >> 4 << 4, l.getBlockZ() >> 4 << 4};
      }

      // водные постройки всегда встают на уровень воды — высоту выбирает плагин, /build height на них не действует;
      // остальные — на высоту из /build <здание> <y>, иначе под ноги игроку (со смещением /build height)
      boolean water = WaterSites.water(d.id());
      Integer exact = EXACT_Y.get(p.getUniqueId());
      int y = water ? WaterSites.baseY(p.getWorld(), tp) : (exact != null ? exact : l.getBlockY() - 1 + this.ctx.styles.height(p));
      if (water && exact != null) {
         Msg.info(p, d.nameRu() + " ставится только на уровень воды — указанная высота не используется.");
      }

      if (!water && exact != null && (exact < p.getWorld().getMinHeight() || exact + tp.sizeY() > p.getWorld().getMaxHeight())) {
         throw Msg.fail(
            "Высота " + exact + " вне мира: для «" + d.nameRu() + "» (" + tp.sizeY() + " блоков в высоту) можно от " + p.getWorld().getMinHeight() + " до "
               + (p.getWorld().getMaxHeight() - tp.sizeY()) + "."
         );
      }

      String w = p.getWorld().getName();
      // торговое здание без явной высоты само встаёт так, чтобы охватить бедроковый столб Ресурсной точки
      if (!water && exact == null && TradeService.tradeBuilding(d.id())) {
         Integer fit = this.ctx.trade.fitY(w, corner[0], corner[1], tp.sizeX(), tp.sizeY(), tp.sizeZ(), y);
         if (fit != null) {
            y = fit;
         }
      }

      // Ратушу и Капитолий ставят только из своего привата; остальное — с любого места в культуре (приват не нужен).
      // Сами приватят зону только чудеса (и национальные), Ратуша и Капитолий — и только в культуре своего города,
      // не задевая культуру других городов (иначе приваты одного города оказываются в культуре другого).
      // Дирижабль (вики): не ниже Y = 90 и не ближе 120 блоков (по X/Z) к другому дирижаблю
      if (d.id().equals("airship")) {
         if (y < 90) {
            throw Msg.fail("Дирижабль ставится не ниже высоты 90 (сейчас " + y + "): поднимитесь или укажите высоту — /build дирижабль <y>.");
         }

         double ax = corner[0] + tp.sizeX() / 2.0;
         double az = corner[1] + tp.sizeZ() / 2.0;
         for (StructureInstance o : this.ctx.structures.values()) {
            if (o.def().id().equals("airship") && o.world().equals(w) && Math.hypot(o.cornerX() + 8 - ax, o.cornerZ() + 8 - az) < 120.0) {
               throw Msg.fail("Другой дирижабль ближе 120 блоков (" + o.cornerX() + " " + o.cornerZ() + ").");
            }
         }

         for (ConstructionService.Job j : this.ctx.construction.jobs.values()) {
            if (j.def.id().equals("airship") && j.world.equals(w) && Math.hypot(j.x + 8 - ax, j.z + 8 - az) < 120.0) {
               throw Msg.fail("Строящийся дирижабль ближе 120 блоков (" + j.x + " " + j.z + ").");
            }
         }
      }

      boolean claims = claimsZone(d);
      if (BuildRules.isMain(d.id()) && this.ctx.civ.townAtChunk(w, l.getBlockX() >> 4, l.getBlockZ() >> 4) != t) {
         throw Msg.fail(d.nameRu() + " ставится из привата города: встаньте на заприваченный чанк " + t.name() + " (/t claim).");
      }

      for (int cx = corner[0] >> 4; cx < (corner[0] >> 4) + tp.chunksX(); cx++) {
         for (int cz = corner[1] >> 4; cz < (corner[1] >> 4) + tp.chunksZ(); cz++) {
            Town owner = this.ctx.civ.townAtChunk(w, cx, cz);
            if (owner != null && owner != t) {
               throw Msg.fail("Постройка задевает приват города " + owner.name() + " (чанк " + cx + ", " + cz + ").");
            }

            if (owner == null && claims) {
               String why = this.claimProblem(t, w, cx, cz);
               if (why != null) {
                  throw Msg.fail(d.nameRu() + " приватит свою зону, но чанк " + cx + ", " + cz + " " + why + ".");
               }
            } else if (owner == null && !this.inCivCulture(t, w, cx, cz)) {
               throw Msg.fail("Постройка выходит за границы культуры цивилизации (чанк " + cx + ", " + cz + ").");
            }
         }
      }

      String tradeWhy = this.ctx.trade.siteProblem(d.id(), w, corner[0], corner[1], tp.sizeX(), tp.sizeZ());
      if (tradeWhy == null) {
         tradeWhy = this.ctx.trade.columnProblem(d, w, corner[0], y, corner[1], tp.sizeX(), tp.sizeY(), tp.sizeZ());
      }

      String biomeWhy = WaterSites.needsWaterBiome(d.id()) ? WaterSites.biomeProblem(p.getWorld(), corner[0], corner[1], tp.chunksX(), tp.chunksZ()) : null;
      if (tradeWhy != null) {
         throw Msg.fail(d.nameRu() + ": " + tradeWhy + ".");
      } else if (biomeWhy != null) {
         throw Msg.fail(d.nameRu() + ": " + biomeWhy + ".");
      } else {
         Shape other = this.ctx.civ.overlapping(w, corner[0], y, corner[1], tp.sizeX(), tp.sizeY(), tp.sizeZ());
         if (other != null) {
            throw Msg.fail("Место занято другой постройкой (" + other.owner() + ", " + other.minX() + " " + other.minY() + " " + other.minZ() + ").");
         } else if (water || TradeService.foundationFree(d.id())) {
            return new BuildCommand.Site(d.id(), res, tp, corner[0], y, corner[1]);
         } else {
            FoundationReport rep = this.ctx
               .validator
               .validate(tp.bottomLayer(), corner[0], y, corner[1], new WorldSampler(p.getWorld(), this.ctx.reinforcement));
            if (rep.valid() || p.isOp() && this.ctx.opsMayIgnoreFoundation && p.isSneaking()) {
               return new BuildCommand.Site(d.id(), res, tp, corner[0], y, corner[1]);
            } else {
               throw Msg.fail("Фундамент не держит постройку (слой y=" + rep.firstBadY() + "). Выровняйте место или подложите блоки.");
            }
         }
      }
   }

   /** Чья зона приватится при стройке: чудеса света (и национальные), Ратуша, Капитолий. */
   static boolean claimsZone(StructureDef d) {
      return d.wonder() || d.id().startsWith("nw_") || "national_wonder".equals(d.category()) || BuildRules.isMain(d.id());
   }

   /** Можно ли приватить чанк под чудо/главное здание: только в культуре своего города и не в культуре чужих городов. */
   private String claimProblem(Town t, String w, int cx, int cz) {
      if (!t.world().equals(w) || !ChunkGrid.inCultureRadius(t.centerChunkX(), t.centerChunkZ(), cx, cz, t.cultureLevel(this.ctx.cultureLevels).radiusChunks())) {
         return "вне культуры города " + t.name();
      }

      for (Town o : this.ctx.civ.towns()) {
         if (o != t && o.world().equals(w) && ChunkGrid.inCultureRadius(o.centerChunkX(), o.centerChunkZ(), cx, cz, o.cultureLevel(this.ctx.cultureLevels).radiusChunks())) {
            return "в культуре города " + o.name();
         }
      }

      return null;
   }

   private boolean inCivCulture(Town t, String w, int cx, int cz) {
      Civilization c = this.ctx.civ.civOf(t);

      for (Town o : c == null ? List.of(t) : this.ctx.civ.townsOf(c)) {
         if (o.world().equals(w)) {
            int r = o.cultureLevel(this.ctx.cultureLevels).radiusChunks();
            if (ChunkGrid.inCultureRadius(o.centerChunkX(), o.centerChunkZ(), cx, cz, r)) {
               return true;
            }
         }
      }

      return false;
   }

   private int autoClaim(Town t, String w, BuildCommand.Site s) {
      StructureDef d = this.ctx.catalog.get(s.defId());
      if (d == null || !claimsZone(d)) {
         return 0;
      }

      int n = 0;

      for (int cx = s.x >> 4; cx < (s.x >> 4) + s.t.chunksX(); cx++) {
         for (int cz = s.z >> 4; cz < (s.z >> 4) + s.t.chunksZ(); cz++) {
            if (this.ctx.civ.townAtChunk(w, cx, cz) == null) {
               this.ctx.civ.claim(t, cx, cz);
               n++;
            }
         }
      }

      return n;
   }

   private void progress(Player p, Town t) {
      List<String> l = new ArrayList<>();

      for (ConstructionService.Job j : this.ctx.construction.jobsOf(t)) {
         l.add(
            "§f"
               + j.def.nameRu()
               + " §7— "
               + Math.round(j.progress() * 100.0)
               + "% ("
               + Msg.num(j.hammersDone)
               + " / "
               + Msg.num(j.hammersRequired)
               + "), осталось ~"
               + this.ctx.construction.eta(j)
         );
      }

      Ui.notice(p, "§aСтройки " + t.name(), l.isEmpty() ? List.of("§7Сейчас ничего не строится.") : l, null);
   }

   private StructureInstance nearestOwn(Player p) {
      Town t = this.myTown(this.ctx.civ.resident(p));
      StructureInstance best = null;
      double bd = Double.MAX_VALUE;

      for (StructureInstance si : this.ctx.structures.values()) {
         if (si.town().equalsIgnoreCase(t.name()) && si.world().equals(p.getWorld().getName())) {
            double d = p.getLocation().distanceSquared(new Location(p.getWorld(), si.cornerX(), si.cornerY(), si.cornerZ()));
            if (d < bd) {
               bd = d;
               best = si;
            }
         }
      }

      if (best == null) {
         throw Msg.fail("У города нет построенных зданий.");
      } else {
         return best;
      }
   }

   private void nearest(Player p, boolean validate) {
      StructureInstance si = this.nearestOwn(p);
      List<String> l = new ArrayList<>();
      l.add("§f" + si.def().nameRu() + " #" + si.uid());
      l.add("§7Прочность: §f" + Msg.num(si.hp()) + " / " + si.def().maxHp());
      l.add("§7Угол: §f" + si.cornerX() + " " + si.cornerY() + " " + si.cornerZ());
      if (validate) {
         FoundationReport rep = this.ctx.revalidate(si);
         l.add("§7Фундамент: " + (rep != null && rep.valid() ? "§aв порядке" : "§cнарушен"));
      }

      Ui.notice(p, "§aБлижайшая постройка", l, null);
   }

   private void repair(Player p) {
      Resident r = this.ctx.civ.resident(p);
      this.ctx.civ.require(r, Roles.Action.TOWN_BUILD);
      if (this.ctx.warActive) {
         throw Msg.fail("Во Время Войны постройки не чинятся.");
      }

      StructureInstance si = this.nearestOwn(p);
      if (si.def().wonder()) {
         throw Msg.fail("Чудеса света восстанавливаются сами (регенерация), их не чинят.");
      }

      if (si.hp() >= si.def().maxHp()) {
         throw Msg.fail(si.def().nameRu() + " не повреждена.");
      }

      Town t = this.myTown(r);
      double cost = Math.round(
         (this.ctx.stats(si.def().id()) == null ? 0.0 : this.ctx.stats(si.def().id()).cost())
            * this.ctx.plugin.getConfig().getDouble("war.repair-cost-factor", 0.5)
      );
      Ui.confirm(
         p,
         "§eПочинить «" + si.def().nameRu() + "»?",
         List.of("§7Прочность " + Msg.num(si.hp()) + " / " + Msg.num(si.def().maxHp()), "§7Цена: §6" + Msg.coins(cost) + "§7 из казны (половина стоимости)."),
         "Починить",
         pl -> {
            if (!t.withdraw(cost)) {
               throw Msg.fail("В казне нет " + Msg.coins(cost) + ".");
            }

            boolean ruined = dev.civnext.paper.war.SiegeService.ruined(si);
            si.heal();
            this.ctx.effects.invalidate();
            if (ruined) {
               // руины: заново выложить блоки по шаблону
               this.ctx.siege.restore(si, () -> this.ctx.townSvc.tell(t, "§a" + si.def().nameRu() + ": руины восстановлены."));
            }

            this.ctx.townSvc.tell(t, "§a" + si.def().nameRu() + " отремонтирована за " + Msg.coins(cost) + " (" + pl.getName() + ").");
         }
      );
   }

   private void refresh(Player p) {
      Resident r = this.ctx.civ.resident(p);
      this.ctx.civ.require(r, Roles.Action.TOWN_BUILD);
      if (this.ctx.warActive) {
         throw Msg.fail("Во Время Войны постройки не обновляются.");
      }

      StructureInstance si = this.nearestOwn(p);
      if (!this.ctx.construction.refreshable(si)) {
         throw Msg.fail(si.def().nameRu() + ": обновлять нечего (стройка не закончена или модель чуда изменилась).");
      }

      Msg.info(p, "Перекладываю блоки «" + si.def().nameRu() + "» по шаблону…");
      this.ctx.construction.refreshBlocks(List.of(si), (changed, n) -> Msg.ok(p, "«" + si.def().nameRu() + "» обновлена: исправлено блоков " + changed + "."));
   }

   private void demolish(Player p) {
      Resident r = this.ctx.civ.resident(p);
      this.ctx.civ.require(r, Roles.Action.TOWN_BUILD);
      StructureInstance si = this.nearestOwn(p);
      if (si.def().id().equals("town_hall") || si.def().id().equals("capitol")) {
         throw Msg.fail("Ратушу и Капитолий снести нельзя.");
      }

      if (this.myTown(r).captured() && "military".equals(si.def().category())) {
         throw Msg.fail("Захваченный город не сносит военные сооружения.");
      }

      // постройки со слепком местности (поставлены после 12.10) исчезают, и земля возвращается как была до стройки;
      // у старых слепка нет — их блоки остаются обычными блоками
      boolean terrain = this.ctx.terrain.has(si.uid());
      Ui.confirm(
         p,
         "§4Снести «" + si.def().nameRu() + "»?",
         List.of(
            terrain ? "§7Постройка исчезнет, местность вернётся такой, какой была до стройки." : "§7Постройка перестанет работать, её блоки станут обычными.",
            "§cДеньги не возвращаются."
         ),
         "Снести",
         pl -> {
            if (this.ctx.structures.get(si.uid()) == null) {
               throw Msg.fail(si.def().nameRu() + " уже снесена.");
            }

            if (terrain) {
               this.ctx.construction.demolish(si);
               Msg.ok(pl, si.def().nameRu() + " снесена, местность восстанавливается.");
            } else {
               this.ctx.structures.remove(si.uid());
               this.ctx.civ.removeShape("structure:" + si.uid());
               this.ctx.effects.invalidate();
               Msg.ok(pl, si.def().nameRu() + " снесена.");
            }
         }
      );
   }

   @Override
   protected List<String> complete(CommandSender s, String[] a) {
      if (a.length == 1) {
         List<String> out = new ArrayList<>(List.of("list", "progress", "calc", "nearest", "validatenearest", "demolishnearest", "repair", "refresh", "bonuses", "style", "height"));

         for (StructureDef d : this.ctx.catalog.values()) {
            if (BuildRules.inCatalog(d.id())) {
               out.add(d.id());
            }
         }

         return out;
      } else if (a.length == 2 && a[0].equalsIgnoreCase("style")) {
         List<String> out = new ArrayList<>(List.of("list", "buy", "default"));
         out.addAll(this.ctx.styles.purchasable());
         return out;
      } else if (a.length == 3 && a[0].equalsIgnoreCase("style") && a[1].equalsIgnoreCase("buy")) {
         return this.ctx.styles.purchasable();
      } else if (a.length == 2 && a[0].equalsIgnoreCase("height")) {
         return List.of("-3", "-2", "-1", "0", "1", "2", "3");
      } else {
         return List.of();
      }
   }

   private record Site(String defId, TemplateRepository.Resolved res, Template t, int x, int y, int z) {
   }
}
