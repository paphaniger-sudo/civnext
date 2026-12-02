package dev.civnext.paper.debug;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.culture.BiomeYieldTable;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.foundation.FoundationReport;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import dev.civnext.core.time.Durations;
import dev.civnext.core.time.GameClock;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.DevMining;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.ReligionService;
import dev.civnext.paper.civ.Shape;
import dev.civnext.paper.civ.TradeService;
import dev.civnext.paper.civ.WaterSites;
import dev.civnext.paper.command.BuildCommand;
import dev.civnext.paper.mob.DevMobs;
import dev.civnext.paper.persist.DataStore;
import dev.civnext.paper.war.WarService;
import dev.civnext.paper.world.TemplateRepository;
import dev.civnext.paper.world.WorldSampler;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class DevCommand implements TabExecutor {
   private static final String P = "§6[CivDev] §r";
   private final CivContext ctx;
   private final DataStore store;

   public DevCommand(CivContext ctx, DataStore store) {
      this.ctx = ctx;
      this.store = store;
   }

   public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
      if (!s.hasPermission("civnext.dev")) {
         s.sendMessage("§6[CivDev] §r§cНет права civnext.dev");
         return true;
      }

      if (a.length != 0 && !a[0].equalsIgnoreCase("help")) {
         try {
            switch (a[0].toLowerCase(Locale.ROOT)) {
               case "time": {
                  this.time(s, a);
                  break;
               }
               case "tick": {
                  this.tick(s, a);
                  break;
               }
               case "town": {
                  this.town(s, a);
                  break;
               }
               case "give": {
                  this.give(s, a, false);
                  break;
               }
               case "set": {
                  this.set(s, a);
                  break;
               }
               case "survey": {
                  this.survey(s);
                  break;
               }
               case "templates": {
                  this.templates(s, a);
                  break;
               }
               case "place": {
                  this.place(s, a);
                  break;
               }
               case "mining": {
                  new DevMining(this.ctx).run(s, a);
                  break;
               }
               case "bank":
               case "ench": {
                  new DevEcon(this.ctx).run(s, a);
                  break;
               }
               case "panel": {
                  need(a, 2, "panel add <culture|techs|towns|coins> | list | remove <id> | refresh");
                  switch (a[1].toLowerCase()) {
                     case "add":
                        need(a, 3, "panel add <culture|techs|towns|coins>");
                        Player p = player(s);
                        Location at = p.getEyeLocation().add(p.getLocation().getDirection().multiply(4)).subtract(0.0, 2.6, 0.0);
                        String id = this.ctx.panels.add(a[2].toLowerCase(), at, p.getLocation().getYaw() + 180.0F);
                        s.sendMessage("§6[CivDev] §rПанель " + id + " поставлена. Уберёте: /cvdev panel remove " + id);
                        return true;
                     case "list":
                        this.ctx.panels.list().forEach((idx, v) -> s.sendMessage("§6[CivDev] §r" + idx + " — " + v));
                        return true;
                     case "remove":
                        need(a, 3, "panel remove <id>");
                        s.sendMessage("§6[CivDev] §r" + (this.ctx.panels.remove(a[2]) ? "Убрана." : "Нет такой панели."));
                        return true;
                     case "flip":
                        need(a, 3, "panel flip <id>");
                        s.sendMessage("§6[CivDev] §r" + (this.ctx.panels.flip(a[2]) ? "Повёрнута." : "Нет такой панели."));
                        return true;
                     case "refresh":
                        this.ctx.panels.refreshAll();
                        s.sendMessage("§6[CivDev] §rОбновлено.");
                        return true;
                     default:
                        throw new IllegalArgumentException("add|list|remove|refresh");
                  }
               }
               case "qbuild": {
                  need(a, 2, "qbuild <id>");
                  StructureDef d = this.ctx.catalog.get(a[1].toLowerCase());
                  if (d == null) {
                     throw new IllegalArgumentException("нет постройки " + a[1]);
                  }

                  try {
                     new BuildCommand(this.ctx).buildNow(player(s), d);
                  } catch (Msg.Fail f) {
                     s.sendMessage("§6[CivDev] §r§c" + f.getMessage());
                  }
                  break;
               }
               case "mob":
               case "boss":
               case "dungeon":
               case "arena":
               case "hudpack":
               case "npc":
               case "quest":
               case "steward":
               case "fx":
               case "webmap":
               case "pregen": {
                  new DevMobs(this.ctx).run(s, a);
                  break;
               }
               case "validate": {
                  this.validate(s);
                  break;
               }
               case "structure": {
                  this.structure(s, a);
                  break;
               }
               case "as": {
                  // выполнить команду от имени игрока (проверка окон на настоящем клиенте)
                  need(a, 3, "as <игрок> <команда без />");
                  Player target = Bukkit.getPlayerExact(a[1]);
                  if (target == null) {
                     throw new IllegalArgumentException("игрок не в сети: " + a[1]);
                  }

                  target.performCommand(String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length)));
                  break;
               }
               case "war": {
                  this.war(s, a);
                  break;
               }
               case "ruins": {
                  Location l = this.ctx.ruins.devBuild(player(s));
                  s.sendMessage(
                     "§6[CivDev] §r" + (l == null ? "Здесь нельзя (вода)" : "Руины: лаки-блок " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ())
                  );
                  break;
               }
               case "event": {
                  need(a, 3, "event town <город> <id> | world <id> | phase <дней назад>");
                  switch (a[1].toLowerCase(Locale.ROOT)) {
                     case "town":
                        need(a, 4, "event town <город> <id>");
                        Town t = this.ctx.civ.town(a[2]);
                        if (t == null) {
                           throw new IllegalArgumentException("нет города " + a[2]);
                        }

                        this.ctx.events.startTown(t, a[3].toLowerCase(Locale.ROOT));
                        break;
                     case "world":
                        this.ctx.events.startWorld(a[2].toLowerCase(Locale.ROOT), System.currentTimeMillis());
                        break;
                     case "phase":
                        this.ctx.events.setPhaseStart(System.currentTimeMillis() - (long)(Double.parseDouble(a[2]) * 8.64E7));
                        break;
                     default:
                        throw new IllegalArgumentException("town|world|phase");
                  }

                  s.sendMessage("§6[CivDev] §rМировое событие: " + this.ctx.events.worldEvent());
                  break;
               }
               case "civset": {
                  need(a, 4, "civset <цивилизация> nation <нация|none> | talent <уровень> <1-3> | religion <id> <место> <очки> | province <true|false>");
                  Civilization c = this.civArg(a[1]);
                  switch (a[2].toLowerCase(Locale.ROOT)) {
                     case "nation":
                        this.ctx.nations.force(c, a[3].equalsIgnoreCase("none") ? null : a[3].toLowerCase(Locale.ROOT));
                        break;
                     case "talent":
                        need(a, 5, "civset <цив> talent <уровень> <1-3>");
                        this.ctx.talents.of(c)[Integer.parseInt(a[3])] = Integer.parseInt(a[4]);
                        this.ctx.talents.save();
                        break;
                     case "religion":
                        ReligionService.State st = this.ctx.religion.state(c);
                        st.religion(a[3].equalsIgnoreCase("none") ? null : a[3].toLowerCase(Locale.ROOT));
                        if (a.length > 4) {
                           st.place(Integer.parseInt(a[4]));
                        }

                        if (a.length > 5) {
                           st.points(Double.parseDouble(a[5]));
                        }

                        this.ctx.religion.save();
                        break;
                     case "province":
                        c.setProvince(Boolean.parseBoolean(a[3]));
                        break;
                     default:
                        throw new IllegalArgumentException("nation|talent|religion|province");
                  }

                  this.ctx.effects.invalidate();
                  s.sendMessage(
                     "§6[CivDev] §r"
                        + c.name()
                        + ": нация "
                        + this.ctx.nations.of(c)
                        + ", религия "
                        + (this.ctx.religion.religionOf(c) == null ? "-" : this.ctx.religion.religionOf(c).name())
                        + " ("
                        + Math.round(this.ctx.religion.strength(c) * 100.0)
                        + "%), талантов "
                        + this.ctx.talents.count(c)
                        + ", провинция "
                        + c.province()
                  );
                  break;
               }
               case "ws": {
                  // мастерская: ws <uid> [open] — состояние и сундуки; open — окно здания (кнопки как у игрока)
                  need(a, 2, "ws <uid> [open]");
                  StructureInstance ws = this.ctx.structures.get(a[1]);
                  if (ws == null) {
                     throw new IllegalArgumentException("нет постройки " + a[1]);
                  }

                  if (a.length > 2 && a[2].equalsIgnoreCase("open")) {
                     this.ctx.workshops.open(player(s), ws);
                  } else {
                     for (String line : this.ctx.workshops.devReport(ws)) {
                        s.sendMessage("§6[CivDev] §r" + line);
                     }
                  }

                  break;
               }
               case "soul": {
                  // soul <урон> [human 0|1] [dungeon 0|1] — что сделает Броня Души с уроном (правила без реального удара)
                  need(a, 2, "soul <урон> [human 0|1] [dungeon 0|1]");
                  double out = this.ctx.soulArmor.reduce(Double.parseDouble(a[1]), a.length > 2 && a[2].equals("1"), a.length > 3 && a[3].equals("1"));
                  s.sendMessage("§6[CivDev] §rБроня Души: " + a[1] + " → " + fmt(out));
                  break;
               }               case "ui": {
                  // ui chest|dialog — вид окон без мода; ui research block|open — древо технологий без мода (для проверок ботами)
                  need(a, 2, "ui chest|dialog | ui research block|open");
                  if (a[1].equalsIgnoreCase("research")) {
                     need(a, 3, "ui research block|open");
                     this.ctx.plugin.getConfig().set("research.gui-requires-mod", a[2].equalsIgnoreCase("block"));
                  } else {
                     this.ctx.plugin.getConfig().set("ui.chest-menus", a[1].equalsIgnoreCase("chest"));
                  }

                  s.sendMessage("§6[CivDev] §rui.chest-menus=" + this.ctx.plugin.getConfig().getBoolean("ui.chest-menus", true) + ", research.gui-requires-mod=" + this.ctx.plugin.getConfig().getBoolean("research.gui-requires-mod", true) + " (до перезагрузки конфига)");
                  break;
               }               case "wiki": {
                  // автотест полноты вики (ТЗ spec-wiki.md §6): страницы всех сущностей, целые ссылки, числа из конфига
                  if (a.length > 1 && a[1].equalsIgnoreCase("reload")) {
                     this.ctx.wiki.load();
                  }

                  java.util.List<String> bad = this.ctx.wiki.check();
                  s.sendMessage("§6[CivDev] §rВики: " + this.ctx.wiki.size() + " страниц, ошибок " + bad.size() + ", предупреждений " + this.ctx.wiki.warnings().size());
                  bad.stream().limit(30).forEach(x -> s.sendMessage("  §c" + x));
                  for (String sec : java.util.List.of("building", "wonder", "gov", "nation", "talent", "religion", "tech", "biome", "trade", "mob", "mechanics")) {
                     s.sendMessage("  " + sec + "=" + this.ctx.wiki.section(sec).size());
                  }

                  break;
               }
               case "buffs": {
                  // торговые баффы города и их действующие значения (для проверки ботами)
                  need(a, 2, "buffs <город>");
                  Town bt = this.townArg(a[1]);
                  java.util.function.Function<String, String> on = id -> this.ctx.trade.buff(bt, id) > 0 ? "§aесть" : "§8нет";
                  s.sendMessage("§6[CivDev] §rТорговые баффы " + bt.name() + ":");
                  s.sendMessage("  return " + on.apply("return") + "§r шанс повтора " + fmt(this.ctx.mining.returnChance(bt)));
                  s.sendMessage("  weapon_component " + on.apply("weapon_component") + "§r сохранение брони " + fmt(this.ctx.artifacts.armorKeepChance(bt)));
                  s.sendMessage("  poison " + on.apply("poison"));
                  s.sendMessage("  extended_search " + on.apply("extended_search"));
                  s.sendMessage("  farm " + on.apply("farm") + "§r мельница в минуту " + this.ctx.workshops.windmillPerMinute(bt));
                  StringBuilder pots = new StringBuilder();
                  for (dev.civnext.paper.civ.ShopService.Good g : dev.civnext.paper.civ.ShopService.ARSENAL) {
                     if (g.potion() != null) {
                        pots.append(" ").append(g.potion().name()).append("=").append(fmt(this.ctx.shops.arsenalBase(bt, g)));
                     }
                  }
                  s.sendMessage("  alcohol " + on.apply("alcohol") + "§r зелья:" + pots);
                  s.sendMessage("  barricade " + on.apply("barricade"));
                  break;
               }
               case "trade": {
                  need(a, 2, "trade point <ресурс> | give <город> <ресурс> | list | reset | count");
                  switch (a[1].toLowerCase(Locale.ROOT)) {
                     case "point":
                        need(a, 3, "trade point <ресурс>");
                        TradeService.Point pt = this.ctx.trade.devPoint(player(s), a[2].toLowerCase(Locale.ROOT));
                        s.sendMessage("§6[CivDev] §rРесурсная точка " + a[2] + " поставлена (id " + pt + ").");
                        return true;
                     case "give":
                        need(a, 4, "trade give <город> <ресурс>");
                        TradeService.Point gp = this.ctx.trade.devGive(player(s), a[3].toLowerCase(Locale.ROOT), this.townArg(a[2]));
                        s.sendMessage("§6[CivDev] §rРесурс " + a[3] + " отдан городу " + a[2] + " (точка " + gp + ").");
                        return true;
                     case "list":
                        this.ctx.trade.describe().forEach(l -> s.sendMessage("  " + l));
                        return true;
                     case "reset":
                        this.ctx.trade.returnAll();
                        s.sendMessage("§6[CivDev] §rВсе ресурсы возвращены на точки.");
                        return true;
                     case "count":
                        s.sendMessage("§6[CivDev] §rРесурсных точек: " + this.ctx.trade.count());
                        return true;
                     default:
                        throw new IllegalArgumentException("trade point|list|reset|count");
                  }
               }
               case "money": {
                  need(a, 3, "money <игрок> <сумма>");
                  Resident r = this.ctx.civ.residentByName(a[1]);
                  if (r == null) {
                     throw new IllegalArgumentException("Игрок " + a[1] + " ещё не заходил");
                  }

                  r.deposit(Double.parseDouble(a[2]));
                  s.sendMessage("§6[CivDev] §r" + a[1] + ": баланс " + fmt(r.coins()));
                  break;
               }
               case "release": {
                  need(a, 2, "release <игрок> — вывести из лагеря и города (пустой город распускается)");
                  Resident r = this.ctx.civ.residentByName(a[1]);
                  if (r == null) {
                     throw new IllegalArgumentException("Игрок " + a[1] + " ещё не заходил");
                  }

                  if (r.camp() != null) {
                     s.sendMessage("§6[CivDev] §r" + this.ctx.camps.leave(r));
                  }

                  Town t = this.ctx.civ.townOf(r);
                  if (t != null) {
                     t.removeResident(r.id());
                     r.setTown(null);
                     if (t.residents().isEmpty()) {
                        this.ctx.townSvc.disband(t, "тестовый сброс");
                     }
                  }

                  r.setJoinCooldownUntil(0L);
                  s.sendMessage("§6[CivDev] §r" + a[1] + " свободен: без лагеря и города.");
                  break;
               }
               case "build": {
                  for (ConstructionService.Job j : List.copyOf(this.ctx.construction.jobs.values())) {
                     this.ctx.construction.finishNow(j);
                  }

                  s.sendMessage("§6[CivDev] §rВсе стройки завершены.");
                  break;
               }
               case "tech": {
                  need(a, 3, "tech <цивилизация> <технология|all>");
                  Civilization c = this.ctx.civ.civ(a[1]);
                  if (c == null) {
                     throw new IllegalArgumentException("Нет цивилизации " + a[1]);
                  }

                  if (a[2].equalsIgnoreCase("all")) {
                     this.ctx.research.tree().all().forEach(tx -> c.techs().add(tx.id()));
                  } else {
                     TechTree.Tech t = this.ctx.research.tree().find(a[2]);
                     if (t == null) {
                        throw new IllegalArgumentException("Нет технологии " + a[2]);
                     }

                     c.techs().add(t.id());
                  }

                  this.ctx.townSvc.checkCivilizationStatus(c);
                  s.sendMessage("§6[CivDev] §r" + c.name() + ": изучено " + c.techs().size());
                  break;
               }
               case "item": {
                  this.item(s, a);
                  break;
               }
               case "sharpen": {
                  // заточка предмета в руке без кузницы: sharpen [lab]
                  try {
                     this.ctx.shops.devSharpen(player(s), a.length > 1 && a[1].equalsIgnoreCase("lab"));
                  } catch (RuntimeException e) {
                     s.sendMessage("§6[CivDev] §rsharpen: " + e.getMessage());
                  }
                  break;
               }
               case "recipe": {
                  this.recipeCheck(s, a);
                  break;
               }
               case "wall": {
                  // стена-линия без ударов: wall <wall|fortified_wall> <x0> <z0> <x1> <z1>
                  need(a, 6, "wall <wall|fortified_wall> <x0> <z0> <x1> <z1>");
                  s.sendMessage("§6[CivDev] §rwall: " + this.ctx.walls.devCreate(player(s), a[1], Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5])));
                  break;
               }
               case "sinfo": {
                  // ближайшая постройка: uid, id, HP (у стены — в шкале сегментов), совпадение блоков с шаблоном
                  Player p = player(s);
                  StructureInstance best = null;
                  double bd = Double.MAX_VALUE;
                  for (StructureInstance x : this.ctx.structures.values()) {
                     if (!x.world().equals(p.getWorld().getName())) {
                        continue;
                     }

                     org.bukkit.Location c = dev.civnext.paper.civ.WallService.isLine(x) ? this.ctx.walls.centerOf(x) : new org.bukkit.Location(p.getWorld(), x.cornerX() + 8, x.cornerY(), x.cornerZ() + 8);
                     double d = c == null ? Double.MAX_VALUE : c.distanceSquared(p.getLocation());
                     if (a.length > 1 && !x.def().id().equalsIgnoreCase(a[1])) {
                        continue;
                     }

                     if (d < bd) {
                        bd = d;
                        best = x;
                     }
                  }

                  if (best == null) {
                     throw new IllegalArgumentException("построек нет");
                  }

                  double scale = dev.civnext.paper.civ.WallService.isLine(best) ? this.ctx.walls.damageScale(best) : 1.0;
                  int match = 0;
                  int total = 0;
                  String size = "?";
                  try {
                     dev.civnext.core.template.Template tpl = this.ctx.construction.template(best.def(), best.templateFile());
                     size = tpl.chunksX() + "x" + tpl.chunksZ();
                     for (dev.civnext.core.template.TemplateBlock tb : tpl.blocks()) {
                        if (tb.marker() != null || tb.isAir() || tb.spec().startsWith("legacy:")) {
                           continue;
                        }

                        total++;
                        org.bukkit.block.Block blk = p.getWorld().getBlockAt(best.cornerX() + tb.x(), best.cornerY() + tb.y(), best.cornerZ() + tb.z());
                        if (blk.getBlockData().getMaterial() == dev.civnext.paper.civ.ConstructionService.safeData(tb.spec()).getMaterial()) {
                           match++;
                        }
                     }
                  } catch (java.io.IOException e) {
                     total = -1;
                  }

                  s.sendMessage(
                     "§6[CivDev] §rsinfo uid="
                        + best.uid()
                        + " id="
                        + best.def().id()
                        + " hp="
                        + Math.round(best.hp() / scale)
                        + "/"
                        + Math.round(best.def().maxHp() / scale)
                        + " match="
                        + match
                        + "/"
                        + total
                        + " corner="
                        + best.cornerX()
                        + ","
                        + best.cornerY()
                        + ","
                        + best.cornerZ()
                        + " chunks="
                        + size
                  );
                  break;
               }
               case "siege": {
                  // урон постройке как от кирки/пушки: siege <uid> <урон>
                  need(a, 3, "siege <uid> <урон>");
                  StructureInstance si = this.ctx.structures.get(a[1]);
                  if (si == null) {
                     throw new IllegalArgumentException("нет постройки " + a[1]);
                  }

                  boolean hit = this.ctx.siege.hit(si, Double.parseDouble(a[2]), player(s), player(s).getLocation());
                  s.sendMessage("§6[CivDev] §rsiege " + (hit ? "ok" : "already") + " hp=" + Math.round(si.hp()));
                  break;
               }
               case "upgrades": {
                  // upgrades finish — завершить все улучшения (город, военные лагеря)
                  this.ctx.upgrades.finishAll();
                  s.sendMessage("§6[CivDev] §rupgrades finished");
                  break;
               }
               case "banktech": {
                  need(a, 2, "banktech <уровень 2-10>");
                  s.sendMessage("§6[CivDev] §rbanktech " + a[1] + " = " + dev.civnext.paper.civ.BankService.requiredTech(Integer.parseInt(a[1])));
                  break;
               }
               case "travel": {
                  // travel <uid откуда> <uid куда> — поездка как из меню смотрителя станции/верфи
                  if (a.length > 1 && a[1].equalsIgnoreCase("reset")) {
                     this.ctx.transport.resetCooldown(player(s).getUniqueId());
                     s.sendMessage("§6[CivDev] §rtravel cooldown reset");
                     break;
                  }

                  need(a, 3, "travel <from> <to> | travel reset");
                  StructureInstance from = this.ctx.structures.get(a[1]);
                  StructureInstance to = this.ctx.structures.get(a[2]);
                  if (from == null || to == null) {
                     throw new IllegalArgumentException("нет постройки");
                  }

                  try {
                     this.ctx.transport.travel(player(s), from, to);
                     s.sendMessage("§6[CivDev] §rtravel ok");
                  } catch (RuntimeException e) {
                     Town ft = this.ctx.civ.town(from.town());
                     Town tt = this.ctx.civ.town(to.town());
                     s.sendMessage(
                        "§6[CivDev] §rtravel: " + e.getMessage() + " §8(from " + from.def().id() + "@" + from.town() + "/" + (ft == null ? "-" : ft.civ())
                           + ", to " + to.def().id() + "@" + to.town() + "/" + (tt == null ? "-" : tt.civ()) + ", " + this.ctx.wars.list() + ")"
                     );
                  }

                  break;
               }
               case "srepair": {
                  // ремонт без диалога и проверки войны: srepair <uid>
                  need(a, 2, "srepair <uid>");
                  StructureInstance si = this.ctx.structures.get(a[1]);
                  if (si == null) {
                     throw new IllegalArgumentException("нет постройки " + a[1]);
                  }

                  boolean ruined = dev.civnext.paper.war.SiegeService.ruined(si);
                  si.heal();
                  this.ctx.effects.invalidate();
                  if (ruined) {
                     this.ctx.siege.restore(si, () -> s.sendMessage("§6[CivDev] §rsrepair restored " + si.uid()));
                  } else {
                     s.sendMessage("§6[CivDev] §rsrepair healed " + si.uid());
                  }

                  break;
               }
               case "invcount": {
                  need(a, 2, "invcount <id>");
                  int n = 0;
                  for (ItemStack st : player(s).getInventory().getContents()) {
                     dev.civnext.core.item.ItemDef d = this.ctx.items.defOf(st);
                     if (d != null && d.id().equalsIgnoreCase(a[1])) {
                        n += st.getAmount();
                     }
                  }

                  s.sendMessage("§6[CivDev] §rinvcount " + a[1] + " = " + n);
                  break;
               }
               case "armorhp": {
                  Player p = player(s);
                  this.ctx.armorHealth.apply(p);
                  s.sendMessage("§6[CivDev] §rmaxhp " + fmt(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()));
                  break;
               }
               case "enhset": {
                  // старый формат заточки у предмета в руке: enhset <число заточек> <enh> [версия]
                  need(a, 3, "enhset <n> <enh> [v]");
                  ItemStack hand = player(s).getInventory().getItemInMainHand();
                  hand.editMeta(m -> {
                     m.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("civnext", "enh_n"), org.bukkit.persistence.PersistentDataType.INTEGER, Integer.parseInt(a[1]));
                     m.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("civnext", "enh"), org.bukkit.persistence.PersistentDataType.DOUBLE, Double.parseDouble(a[2]));
                     if (a.length > 3) {
                        m.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("civnext", "enh_v"), org.bukkit.persistence.PersistentDataType.INTEGER, Integer.parseInt(a[3]));
                     } else {
                        m.getPersistentDataContainer().remove(new org.bukkit.NamespacedKey("civnext", "enh_v"));
                     }
                  });
                  s.sendMessage("§6[CivDev] §renhset ok");
                  break;
               }
               case "enhinfo": {
                  ItemStack hand = player(s).getInventory().getItemInMainHand();
                  var pdc = hand.hasItemMeta() ? hand.getItemMeta().getPersistentDataContainer() : null;
                  s.sendMessage(
                     "§6[CivDev] §renhinfo n="
                        + (pdc == null ? 0 : pdc.getOrDefault(new org.bukkit.NamespacedKey("civnext", "enh_n"), org.bukkit.persistence.PersistentDataType.INTEGER, 0))
                        + " enh="
                        + (pdc == null ? 0 : pdc.getOrDefault(new org.bukkit.NamespacedKey("civnext", "enh"), org.bukkit.persistence.PersistentDataType.DOUBLE, 0.0))
                        + " v="
                        + (pdc == null ? 0 : pdc.getOrDefault(new org.bukkit.NamespacedKey("civnext", "enh_v"), org.bukkit.persistence.PersistentDataType.INTEGER, 0))
                  );
                  break;
               }
               case "buildcheck": {
                  // почему нельзя строить: buildcheck <город> <постройка>
                  need(a, 3, "buildcheck <город> <постройка>");
                  Town t = this.townArg(a[1]);
                  dev.civnext.core.structure.StructureDef d = this.ctx.catalog.get(a[2].toLowerCase(Locale.ROOT));
                  if (d == null) {
                     throw new IllegalArgumentException("Нет постройки " + a[2]);
                  }

                  String why = this.ctx.buildRules.blocker(d, t, this.ctx.civ.civOf(t), this.ctx.civ.resident(player(s)), false);
                  s.sendMessage("§6[CivDev] §rbuildcheck " + d.id() + " @ " + t.name() + ": " + (why == null ? "OK" : why));
                  break;
               }
               case "items": {
                  this.items(s, a);
                  break;
               }
               case "save": {
                  this.store.save();
                  s.sendMessage("§6[CivDev] §rСохранено.");
                  break;
               }
               case "reload": {
                  this.store.save();
                  this.ctx.load();
                  this.ctx.templates.clearCache();
                  this.ctx.items.registerRecipes();
                  this.store.load();
                  this.ctx.bindWorld();
                  this.ctx.wiki.load();
                  s.sendMessage("§6[CivDev] §rКонфиги и данные перезагружены (вики: " + this.ctx.wiki.size() + " страниц).");
                  break;
               }
               default: {
                  s.sendMessage("§6[CivDev] §r§cНеизвестная подкоманда. /cvdev help");
               }
            }
         } catch (IllegalArgumentException e) {
            s.sendMessage("§6[CivDev] §r§c" + e.getMessage());
         }

         return true;
      } else {
         return this.help(s);
      }
   }

   private boolean help(CommandSender s) {
      s.sendMessage(
         new String[]{
            "§6=== CivDev: инструменты тестирования ===",
            "§eВремя:§r time | time speed <x> | time pause | time resume | time skip <1d2h30m>",
            "§eТаймеры без промотки:§r tick economy|regen|foundation [раз]",
            "§eГорода:§r town create <имя> | town info [имя] | town list | town delete <имя>",
            "§eРесурсы:§r give <город> <hammers|beakers|culture|coins|growth|religion> <кол-во>",
            "§eУстановить:§r set <город> <ресурс> <значение> | set <город> culturelevel <1-11|auto>",
            "§eМир:§r survey — биом и бафы чанка",
            "§eПостройки:§r templates [фильтр] | place <id> [force] | validate",
            "§eПрочность:§r structure info | structure damage <n> | structure heal | structure remove",
            "§eВойна:§r war start | war stop | war status",
            "§eПредметы:§r item <id> [кол-во] [игрок] | items [фильтр] | книга рецептов — /res book",
            "§eИгроки:§r money <игрок> <сумма> | tech <цивилизация> <технология|all> | build — достроить все стройки",
            "§eПрочее:§r save | reload"
         }
      );
      return true;
   }

   private void time(CommandSender s, String[] a) {
      GameClock c = this.ctx.clock;
      if (a.length != 1 && !a[1].equalsIgnoreCase("status")) {
         switch (a[1].toLowerCase(Locale.ROOT)) {
            case "speed": {
               need(a, 3, "time speed <множитель>, например 60 (1 мин = 1 час) или 1440 (1 мин = 1 сутки)");
               c.setSpeed(Double.parseDouble(a[2]));
               s.sendMessage("§6[CivDev] §rСкорость времени: §ex" + c.speed());
               break;
            }
            case "pause": {
               c.setPaused(true);
               s.sendMessage("§6[CivDev] §rИгровое время на паузе (skip и tick продолжают работать).");
               break;
            }
            case "resume": {
               c.setPaused(false);
               s.sendMessage("§6[CivDev] §rИгровое время идёт.");
               break;
            }
            case "skip": {
               need(a, 3, "time skip <длительность>, например 1d, 6h, 1h30m");
               long ms = Durations.parse(a[2]);
               int fired = c.skip(ms);
               s.sendMessage("§6[CivDev] §rПромотано " + Durations.format(ms) + ", сработало таймеров: §e" + fired);
               break;
            }
            default: {
               throw new IllegalArgumentException("time status|speed|pause|resume|skip");
            }
         }
      } else {
         s.sendMessage("§6[CivDev] §rИгровое время: §e" + Durations.format(c.now()) + "§r, скорость §ex" + c.speed() + (c.paused() ? " §c(ПАУЗА)" : ""));
         s.sendMessage("  1 реальная минута = " + Durations.format((long)(60000.0 * c.speed())) + " игрового");

         for (GameClock.GameTimer t : c.timers()) {
            long left = t.nextDue() - c.now();
            long realLeft = c.paused() ? -1L : (long)(left / c.speed());
            s.sendMessage(
               "  §7" + t.id() + "§r: через " + Durations.format(left) + " игр." + (realLeft >= 0L ? " (~" + Durations.format(realLeft) + " реал.)" : "")
            );
         }
      }
   }

   private void tick(CommandSender s, String[] a) {
      need(a, 2, "tick economy|regen|foundation|research [раз] (research — игровая минута науки)");
      int n = a.length > 2 ? Integer.parseInt(a[2]) : 1;

      String id = switch (a[1].toLowerCase(Locale.ROOT)) {
         case "economy" -> "economy.hourly";
         case "regen" -> "structures.regen";
         case "foundation" -> "structures.foundation";
         case "research" -> "research.minute";
         case "barracks" -> "barracks.minute";
         default -> throw new IllegalArgumentException("tick economy|regen|foundation|research|barracks [раз]");
      };
      this.ctx.clock.forceFire(id, n);
      s.sendMessage("§6[CivDev] §rТаймер " + id + " запущен " + n + " раз (часы не сдвигались).");
      if (this.ctx.biomeCache.pendingCount() > 0) {
         s.sendMessage("  §7Чанков в загрузке: " + this.ctx.biomeCache.pendingCount() + " — они учтутся в следующих тиках.");
      }
   }

   private void town(CommandSender s, String[] a) {
      need(a, 2, "town create|info|list|delete");
      switch (a[1].toLowerCase(Locale.ROOT)) {
         case "create": {
            need(a, 3, "town create <имя>");
            Player p = player(s);
            String name = a[2];
            if (this.ctx.towns.containsKey(name.toLowerCase())) {
               throw new IllegalArgumentException("Город уже есть");
            }

            Location l = p.getLocation();
            Town t = new Town(name, l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
            this.ctx.towns.put(name.toLowerCase(), t);
            s.sendMessage(
               "§6[CivDev] §rТестовый город §e"
                  + name
                  + "§r создан в чанке "
                  + t.centerChunkX()
                  + ","
                  + t.centerChunkZ()
                  + " (без ратуши — только для проверки экономики и культуры)."
            );
            break;
         }
         case "setciv": {
            need(a, 4, "town setciv <город> <цивилизация>");
            Town t = this.townArg(a[2]);
            t.setCiv(this.civArg(a[3]).key());
            this.ctx.effects.invalidate();
            s.sendMessage("§6[CivDev] §r" + t.name() + " теперь в цивилизации " + a[3]);
            break;
         }
         case "list": {
            if (this.ctx.towns.isEmpty()) {
               s.sendMessage("§6[CivDev] §rГородов нет.");
            }

            for (Town t : this.ctx.towns.values()) {
               s.sendMessage(
                  "  §e"
                     + t.name()
                     + "§r ур. культуры "
                     + t.cultureLevel(this.ctx.cultureLevels).level()
                     + ", мир "
                     + t.world()
                     + ", чанк "
                     + t.centerChunkX()
                     + ","
                     + t.centerChunkZ()
               );
            }
            break;
         }
         case "delete": {
            need(a, 3, "town delete <имя>");
            Town gone = this.ctx.towns.remove(a[2].toLowerCase());
            // жители удалённого города снова свободны (иначе «уже житель города …» навсегда) — по всем жителям,
            // а не только по списку города: ссылка могла остаться от прежних удалений
            int freed = 0;
            for (dev.civnext.core.civ.Resident r : this.ctx.civ.residents.values()) {
               if (r.town() != null && r.town().equalsIgnoreCase(a[2])) {
                  r.setTown(null);
                  freed++;
               }
            }

            s.sendMessage("§6[CivDev] §r" + (gone != null ? "Удалён." : "§cНе найден.") + (freed > 0 ? " Освобождено жителей: " + freed : ""));
            break;
         }
         case "info": {
            Town t = a.length > 2 ? this.townArg(a[2]) : this.townHere(s);
            CultureLevels.Level lv = t.cultureLevel(this.ctx.cultureLevels);
            CultureLevels.Level next = this.ctx.cultureLevels.next(lv);
            s.sendMessage("§6[CivDev] §rГород §e" + t.name());
            s.sendMessage(
               "  Культура: §e"
                  + fmt(t.get(Town.Resource.CULTURE))
                  + "§r (ур. "
                  + lv.level()
                  + ", радиус "
                  + lv.radiusChunks()
                  + " чанков"
                  + (t.forcedCultureLevel() > 0 ? ", §cзафиксирован вручную§r" : "")
                  + (next != null ? ", до след. " + fmt(next.requiredCulture() - t.get(Town.Resource.CULTURE)) : "")
                  + ")"
            );

            for (Town.Resource r : Town.Resource.values()) {
               if (r != Town.Resource.CULTURE) {
                  s.sendMessage("  " + r.name().toLowerCase() + ": §e" + fmt(t.get(r)) + "§7 (последний час +" + fmt(t.lastHour(r)) + ")");
               }
            }

            long count = this.ctx.structures.values().stream().filter(x -> x.town().equalsIgnoreCase(t.name())).count();
            s.sendMessage("  Построек: " + count);
            break;
         }
         default: {
            throw new IllegalArgumentException("town create|info|list|delete");
         }
      }
   }

   private void give(CommandSender s, String[] a, boolean absolute) {
      need(a, 4, "give <город> <ресурс> <кол-во>");
      Town t = this.townArg(a[1]);
      Town.Resource r = resource(a[2]);
      double v = Double.parseDouble(a[3]);
      if (r == Town.Resource.BEAKERS) {
         // пробирки идут не на склад города, а в исследование цивилизации (склад BEAKERS ни на что не влияет)
         Civilization civ = this.ctx.civ.civOf(t);
         if (civ == null) {
            throw new IllegalArgumentException("У города " + t.name() + " нет цивилизации/провинции — пробирки некуда зачесть");
         }

         if (absolute) {
            civ.setResearchProgress(Math.max(0.0, v));
            this.ctx.research.addBeakers(civ, 0.0);
         } else {
            this.ctx.research.addBeakers(civ, v);
         }

         s.sendMessage("§6[CivDev] §r" + civ.name() + ": прогресс исследования = §e" + fmt(civ.researchProgress()) + "§r" + (civ.researching() == null ? " (ничего не изучается — зачтётся в следующее)" : " (идёт: " + this.ctx.research.name(civ.researching()) + ")"));
         return;
      }

      if (absolute) {
         t.set(r, v);
      } else {
         t.add(r, v);
      }

      if (r == Town.Resource.HAMMERS && !absolute) {
         // стройка берёт молотки не со склада, а по скорости (молотков в час): добавленные молотки засчитываем в идущие стройки города
         double left = v;
         int jobs = 0;
         for (ConstructionService.Job j : this.ctx.construction.jobsOf(t)) {
            double add = Math.min(left, Math.max(0.0, j.hammersRequired - j.hammersDone));
            j.hammersDone += add;
            left -= add;
            jobs++;
         }

         if (jobs > 0) {
            s.sendMessage("  стройки города (" + jobs + "): молотки засчитаны, остаток " + fmt(left) + " (достройка — в ближайшую минуту)");
         }
      }

      s.sendMessage("§6[CivDev] §r" + t.name() + ": " + r.name().toLowerCase() + " = §e" + fmt(t.get(r)));
      if (r == Town.Resource.CULTURE) {
         s.sendMessage("  Уровень культуры теперь: " + t.cultureLevel(this.ctx.cultureLevels).level());
      }
   }

   private void set(CommandSender s, String[] a) {
      need(a, 4, "set <город> <ресурс|culturelevel> <значение>");
      if (a[2].equalsIgnoreCase("culturelevel")) {
         Town t = this.townArg(a[1]);
         if (a[3].equalsIgnoreCase("auto")) {
            t.setForcedCultureLevel(-1);
         } else {
            int lv = Integer.parseInt(a[3]);
            this.ctx.cultureLevels.byNumber(lv);
            t.setForcedCultureLevel(lv);
         }

         s.sendMessage(
            "§6[CivDev] §r"
               + t.name()
               + ": уровень культуры "
               + t.cultureLevel(this.ctx.cultureLevels).level()
               + " (радиус "
               + t.cultureLevel(this.ctx.cultureLevels).radiusChunks()
               + ")"
         );
      } else {
         this.give(s, a, true);
      }
   }

   private void survey(CommandSender s) {
      Player p = player(s);
      int cx = p.getLocation().getBlockX() >> 4;
      int cz = p.getLocation().getBlockZ() >> 4;
      String biome = this.ctx.biomeCache.biomeAt(p.getWorld(), cx, cz);
      BiomeYieldTable.Yield y = biome == null ? BiomeYieldTable.Yield.ZERO : this.ctx.biomes.get(biome);
      s.sendMessage(
         "§6[CivDev] §rЧанк " + cx + "," + cz + ", биом §e" + biome + (biome != null && !this.ctx.biomes.has(biome) ? " §c(нет в culture.yml — нули)" : "")
      );
      s.sendMessage(
         "  молотки §e"
            + y.hammers()
            + "§r, урожай §e"
            + y.growth()
            + "§r, счастье §e"
            + y.happiness()
            + "§r, наука §e"
            + y.beakers()
            + "§r, монеты §e"
            + y.coins()
      );
      Town t = this.ctx.townAtChunk(p.getWorld().getName(), cx, cz);
      s.sendMessage("  Культура города: " + (t == null ? "§7нет" : "§e" + t.name()));
   }

   private void templates(CommandSender s, String[] a) {
      if (a.length > 1 && a[1].equalsIgnoreCase("check")) {
         this.checkTemplates(s);
      } else if (a.length > 1 && a[1].equalsIgnoreCase("refresh")) {
         this.refreshStructures(s, a.length > 2 ? a[2] : "150");
      } else {
         String f = a.length > 1 ? a[1].toLowerCase() : "";
         List<StructureDef> list = this.ctx
            .catalog
            .values()
            .stream()
            .filter(dx -> dx.id().contains(f) || dx.nameRu().toLowerCase().contains(f) || dx.category().contains(f) || dx.templateStatus().contains(f))
            .collect(Collectors.toList());
         long gen = list.stream().filter(dx -> dx.templateStatus().equals("generated")).count();
         s.sendMessage("§6[CivDev] §rПостроек: " + list.size() + " (процедурных моделей " + gen + ", проверка: /cvdev templates check)");

         for (StructureDef d : list) {
            String mark = d.templateStatus().equals("original") ? "§a●" : (d.templateStatus().equals("generated") ? "§b◆" : "§7○");
            s.sendMessage(" " + mark + " §e" + d.id() + "§r " + d.nameRu() + " §7[" + d.footprint() + ", " + d.era() + (d.wonder() ? ", чудо" : "") + "]");
         }
      }
   }

   private void refreshStructures(CommandSender s, String arg) {
      if (this.ctx.warActive) {
         throw new IllegalArgumentException("Во Время Войны нельзя — постройки могут быть повреждены штурмом.");
      }

      boolean all = arg.equalsIgnoreCase("all");
      int radius = all ? Integer.MAX_VALUE : Integer.parseInt(arg);
      Location at = s instanceof Player p ? p.getLocation() : null;
      if (!all && at == null) {
         throw new IllegalArgumentException("Из консоли: /cvdev templates refresh all");
      }

      List<StructureInstance> list = new ArrayList<>();

      for (StructureInstance si : this.ctx.structures.values()) {
         if (this.ctx.construction.refreshable(si)
            && (all || si.world().equals(at.getWorld().getName()) && !(Math.hypot(si.cornerX() - at.getX(), si.cornerZ() - at.getZ()) > radius))) {
            list.add(si);
         }
      }

      s.sendMessage("§6[CivDev] §rПерекладываю блоки у " + list.size() + " построек…");
      this.ctx
         .construction
         .refreshBlocks(list, (changed, n) -> s.sendMessage("§6[CivDev] §r§aГотово: исправлено блоков " + changed + " в " + n + " постройках."));
   }

   private void checkTemplates(CommandSender s) {
      int ok = 0;
      Set<String> bad = new TreeSet<>();
      List<String> problems = new ArrayList<>();

      for (StructureDef d : this.ctx.catalog.values()) {
         for (String dir : List.of("north", "south", "east", "west")) {
            try {
               Template t = this.ctx.templates.resolve(d, this.ctx.templateFolders.get(d.id()), dir).template();
               if (!d.footprint().fits(t.sizeX(), t.sizeZ()) && !d.templateStatus().equals("original")) {
                  problems.add(d.id() + "_" + dir + ": " + t.sizeX() + "x" + t.sizeZ());
               }

               Set<String> seen = new HashSet<>();

               for (TemplateBlock b : t.blocks()) {
                  if (!b.spec().startsWith("legacy:") && seen.add(b.spec())) {
                     try {
                        Bukkit.createBlockData(b.spec());
                     } catch (IllegalArgumentException e) {
                        bad.add(b.spec());
                     }
                  }
               }

               ok++;
            } catch (IOException e) {
               problems.add(d.id() + "_" + dir + ": " + e.getMessage());
            }
         }
      }

      s.sendMessage("§6[CivDev] §rПроверено моделей: " + ok + ", проблем: " + problems.size() + ", неизвестных блоков: " + bad.size());
      problems.stream().limit(15L).forEach(x -> s.sendMessage(" §c" + x));
      bad.stream().limit(25L).forEach(x -> s.sendMessage(" §e" + x));
      Map<String, Integer> unk = this.ctx.templates.unknownLegacy;
      s.sendMessage(
         "§6[CivDev] §rЛегаси-блоков, ставших камнем при переводе оригиналов: "
            + unk.size()
            + (
               unk.isEmpty()
                  ? ""
                  : " → " + unk.entrySet().stream().limit(40L).map(ex -> (String)ex.getKey() + "×" + ex.getValue()).collect(Collectors.joining(", "))
            )
      );
   }

   private void place(CommandSender s, String[] a) {
      need(a, 2, "place <id> [force] [город]");
      Player p = player(s);
      StructureDef def = this.ctx.catalog.get(a[1].toLowerCase());
      if (def == null) {
         throw new IllegalArgumentException("Нет постройки '" + a[1] + "'. См. /cvdev templates");
      }

      boolean force = a.length > 2 && a[2].equalsIgnoreCase("force");
      String dir = facing(p);

      TemplateRepository.Resolved res;
      try {
         res = this.ctx.templates.resolve(def, this.ctx.templateFolders.get(def.id()), dir);
      } catch (IOException e) {
         throw new IllegalArgumentException(e.getMessage());
      }

      Template t = res.template();
      if (!def.footprint().fits(t.sizeX(), t.sizeZ())) {
         s.sendMessage(
            "§6[CivDev] §r§eВнимание: модель "
               + t.sizeX()
               + "x"
               + t.sizeZ()
               + " не совпадает с классом "
               + def.footprint()
               + " — нужна подгонка под сетку чанков."
         );
      }

      int[] corner = ChunkGrid.cornerInFront(p.getLocation().getBlockX(), p.getLocation().getBlockZ(), dir, t.chunksX(), t.chunksZ());
      boolean water = WaterSites.water(def.id());
      int y = water ? WaterSites.baseY(p.getWorld(), t) : p.getLocation().getBlockY() - 1;
      FoundationReport rep = water || dev.civnext.paper.civ.TradeService.foundationFree(def.id())
         ? WaterSites.alwaysOk()
         : this.ctx.validator.validate(t.bottomLayer(), corner[0], y, corner[1], new WorldSampler(p.getWorld(), this.ctx.reinforcement));
      if (WaterSites.needsWaterBiome(def.id())) {
         String why = WaterSites.biomeProblem(p.getWorld(), corner[0], corner[1], t.chunksX(), t.chunksZ());
         if (why != null) {
            s.sendMessage("§6[CivDev] §r§eВнимание (в /build это запрещено): " + why + ".");
         }
      }
      if (!rep.valid()) {
         this.printReport(s, rep, 8);
         if (!force || !p.isOp() || !this.ctx.opsMayIgnoreFoundation) {
            s.sendMessage(
               "§6[CivDev] §r§cФундамент не держит постройку. Выровняйте/подложите блоки или используйте '/cvdev place " + def.id() + " force' (только OP)."
            );
            return;
         }

         s.sendMessage("§6[CivDev] §r§eСтавлю принудительно (force).");
      }

      Town town = a.length > 3 && this.ctx.civ.town(a[3]) != null
         ? this.ctx.civ.town(a[3])
         : this.ctx.townAtChunk(p.getWorld().getName(), corner[0] >> 4, corner[1] >> 4);
      String uid = this.ctx.nextStructureId();
      String worldName = p.getWorld().getName();
      this.ctx.terrain.capture(uid, p.getWorld(), corner[0], y, corner[1], t.chunksX() * 16, t.chunksZ() * 16, this.ctx.construction.clearHeight(t));
      s.sendMessage(
         "§6[CivDev] §rСтавлю §e"
            + def.nameRu()
            + "§r ("
            + res.source()
            + ", "
            + t.sizeX()
            + "x"
            + t.sizeY()
            + "x"
            + t.sizeZ()
            + ", "
            + t.blocks().size()
            + " блоков) в "
            + corner[0]
            + " "
            + y
            + " "
            + corner[1]
      );
      this.ctx
         .paster
         .paste(
            t,
            p.getWorld(),
            corner[0],
            y,
            corner[1],
            markers -> {
               StructureInstance si = new StructureInstance(uid, def, town == null ? "" : town.name(), worldName, corner[0], y, corner[1], res.stored());
               si.setFoundation(rep.valid(), this.ctx.clock.now());
               this.ctx.structures.put(uid, si);
               this.ctx.civ.addShape(Shape.of("structure:" + uid, worldName, corner[0], y, corner[1], t));
               this.ctx.effects.invalidate();
               ConstructionService.placeChests(p.getWorld(), corner[0], y, corner[1], t);
               long controls = markers.stream().filter(m -> m.marker().equals("control")).count();
               s.sendMessage(
                  "§6[CivDev] §r§aГотово: #"
                     + uid
                     + " "
                     + def.nameRu()
                     + "§r, город: "
                     + (town == null ? "§7нет" : town.name())
                     + "§r, меток: "
                     + markers.size()
                     + " (контрольных блоков: "
                     + controls
                     + ")"
               );
            }
         );
   }

   private void validate(CommandSender s) {
      StructureInstance si = this.structureHere(s);
      FoundationReport r = this.ctx.revalidate(si);
      if (r == null) {
         throw new IllegalArgumentException("Не удалось проверить (мир/модель недоступны)");
      }

      s.sendMessage(
         "§6[CivDev] §r"
            + si.def().nameRu()
            + " #"
            + si.uid()
            + ": фундамент "
            + (r.valid() ? "§aвалиден" : "§cНЕвалиден")
            + "§r, средняя прочность 3 верхних слоёв §e"
            + String.format(Locale.ROOT, "%.2f", r.averageTop(3))
      );
      this.printReport(s, r, 12);
      s.sendMessage(
         "  Последствия: " + (si.def().wonder() ? (r.valid() ? "нет" : "§eчудо не регенерирует во время войны") : "нет (обычное здание не получает дебаффов)")
      );
   }

   private void printReport(CommandSender s, FoundationReport r, int maxLines) {
      int shown = 0;

      for (FoundationReport.Layer l : r.layers()) {
         boolean interesting = !l.ok() || l.depth() <= 3 || l.depth() == 10 || l.depth() == 11;
         if (interesting) {
            if (shown++ >= maxLines) {
               s.sendMessage("  §7…");
               break;
            }

            s.sendMessage(
               String.format(
                  Locale.ROOT,
                  "  %s слой %d (y=%d): %.0f%% из нужных %.0f%%",
                  l.ok() ? "§a✔" : "§c✘",
                  l.depth(),
                  l.y(),
                  l.ratio() * 100.0,
                  l.required() * 100.0
               )
            );
         }
      }
   }

   private void structure(CommandSender s, String[] a) {
      need(a, 2, "structure info|damage <n>|heal|remove");
      StructureInstance si = this.structureHere(s);
      switch (a[1].toLowerCase(Locale.ROOT)) {
         case "info": {
            s.sendMessage("§6[CivDev] §r" + si.def().nameRu() + " #" + si.uid() + " §7(" + si.def().id() + ")");
            s.sendMessage(
               "  HP: §e"
                  + fmt(si.hp())
                  + "/"
                  + si.def().maxHp()
                  + "§r, реген/мин: "
                  + si.def().regenPerMinute()
                  + (si.regenBlocked(this.ctx.warActive) ? " §c(ЗАБЛОКИРОВАН)" : "")
            );
            s.sendMessage(
               "  Фундамент: " + (si.foundationValid() ? "§aвалиден" : "§cневалиден") + "§r, чудо: " + si.def().wonder() + ", война: " + this.ctx.warActive
            );
            s.sendMessage("  Город: " + (si.town().isEmpty() ? "§7нет" : si.town()) + ", модель: " + si.templateFile());
            s.sendMessage("  Угол: " + si.cornerX() + " " + si.cornerY() + " " + si.cornerZ());
            if (si.def().id().equals("capitol")) {
               s.sendMessage("  Встроенных башен (пушек): " + this.ctx.towers.capitolGunCount(si));
            }
            break;
         }
         case "damage": {
            need(a, 3, "structure damage <n>");
            si.damage(Double.parseDouble(a[2]));
            s.sendMessage("§6[CivDev] §rHP: " + fmt(si.hp()) + "/" + si.def().maxHp());
            break;
         }
         case "heal": {
            si.heal();
            s.sendMessage("§6[CivDev] §rHP восстановлены.");
            break;
         }
         case "remove": {
            this.ctx.structures.remove(si.uid());
            s.sendMessage("§6[CivDev] §rПостройка снята с учёта (блоки остались в мире).");
            break;
         }
         default: {
            throw new IllegalArgumentException("structure info|damage <n>|heal|remove");
         }
      }
   }

   private void war(CommandSender s, String[] a) {
      need(a, 2, "war start|stop|auto|status|declare|peace|relation|control|capture|towers|clearlog");
      switch (a[1].toLowerCase(Locale.ROOT)) {
         case "start": {
            this.ctx.wars.setManual(true);
            long blocked = this.ctx.structures.values().stream().filter(x -> x.regenBlocked(true)).count();
            s.sendMessage("§6[CivDev] §r§cВремя Войны включено вручную.§r Чудес без регенерации (плохой фундамент): " + blocked);
            break;
         }
         case "stop": {
            this.ctx.wars.setManual(false);
            s.sendMessage("§6[CivDev] §rВремя Войны выключено вручную (/cvdev war auto — снова по расписанию).");
            break;
         }
         case "auto": {
            this.ctx.wars.setManual(null);
            s.sendMessage("§6[CivDev] §rВремя Войны — по расписанию: " + this.ctx.wars.nextWarText());
            break;
         }
         case "declare":
         case "peace": {
            need(a, 4, "war declare|peace <цивилизация1> <цивилизация2>");
            Civilization c1 = this.civArg(a[2]);
            Civilization c2 = this.civArg(a[3]);
            this.ctx.wars.force(c1, c2, a[1].equalsIgnoreCase("declare") ? WarService.Relation.WAR : WarService.Relation.NEUTRAL);
            s.sendMessage("§6[CivDev] §rОтношения: " + this.ctx.wars.list());
            break;
         }
         case "relation": {
            need(a, 5, "war relation <цив1> <цив2> war|hostile|neutral|peace|ally");
            WarService.Relation r = WarService.Relation.parse(a[4]);
            if (r == null) {
               throw new IllegalArgumentException("war|hostile|neutral|peace|ally");
            }

            this.ctx.wars.force(this.civArg(a[2]), this.civArg(a[3]), r);
            s.sendMessage("§6[CivDev] §rОтношения: " + this.ctx.wars.list());
            break;
         }
         case "control": {
            need(a, 3, "war control <город> [удар <цивилизация> <раз>]");
            Town t = this.ctx.civ.town(a[2]);
            if (t == null) {
               throw new IllegalArgumentException("нет города " + a[2]);
            }

            if (a.length > 5 && a[3].equalsIgnoreCase("hit")) {
               int n = this.ctx.control.devHit(t, this.civArg(a[4]), Integer.parseInt(a[5]));
               s.sendMessage("§6[CivDev] §rУничтожено блоков: " + n);
            }

            for (String l : this.ctx.control.describe(t)) {
               s.sendMessage("  " + l);
            }

            s.sendMessage(
               "§6[CivDev] §r"
                  + t.name()
                  + ": контрольные блоки "
                  + this.ctx.control.summary(t)
                  + (t.captured() ? " §c(захвачен, родина " + t.motherCiv() + ")" : "")
            );
            break;
         }
         case "capture": {
            need(a, 4, "war capture <город> <цивилизация>");
            Town t = this.ctx.civ.town(a[2]);
            if (t == null) {
               throw new IllegalArgumentException("нет города " + a[2]);
            }

            this.ctx.wars.capture(t, this.civArg(a[3]));
            s.sendMessage("§6[CivDev] §rЗахвачен: " + t.name());
            break;
         }
         case "revtest": {
            need(a, 3, "war revtest <цивилизация> — открыть окно революции и «состарить» захват на 4 дня (для проверок)");
            Civilization c = this.civArg(a[2]);
            this.ctx.plugin.getConfig().set("revolution.always", true);
            if (c.conquered()) {
               c.setConqueredAt(c.conqueredAt() - 345600000L);
            }

            s.sendMessage("§6[CivDev] §rОкно революции открыто; цена для «" + c.name() + "»: " + fmt(this.ctx.wars.revolutionCost(c)));
            break;
         }
         case "towers": {
            for (String d : this.ctx.towers.describe()) {
               s.sendMessage("  §7" + d);
            }

            s.sendMessage("§6[CivDev] §rВыстрелы башен (последние): " + this.ctx.towers.journal().size());
            List<String> j = this.ctx.towers.journal();

            for (int i = Math.max(0, j.size() - 12); i < j.size(); i++) {
               s.sendMessage("  " + j.get(i));
            }
            break;
         }
         case "clearlog": {
            this.ctx.towers.journal().clear();
            s.sendMessage("§6[CivDev] §rЖурнал башен очищен.");
            break;
         }
         case "status": {
            s.sendMessage(
               "§6[CivDev] §r"
                  + (
                     this.ctx.warActive
                        ? "Идёт Время Войны " + Durations.format(this.ctx.clock.now() - this.ctx.warSinceGameMs)
                        : "Мир. Следующее Время Войны: " + this.ctx.wars.nextWarText()
                  )
                  + " §7(ручной режим: "
                  + this.ctx.wars.manual()
                  + ")"
            );
            break;
         }
         default: {
            throw new IllegalArgumentException("war start|stop|auto|status|declare|peace|relation|control|capture|towers|clearlog");
         }
      }
   }

   private Civilization civArg(String name) {
      Civilization c = this.ctx.civ.civ(name);
      if (c == null) {
         throw new IllegalArgumentException("нет цивилизации " + name);
      } else {
         return c;
      }
   }

   private void item(CommandSender s, String[] a) {
      need(a, 2, "item <id> [кол-во] [игрок]");
      ItemDef d = this.ctx.items.catalog().get(a[1].toLowerCase(Locale.ROOT));
      if (d == null) {
         throw new IllegalArgumentException("Нет предмета " + a[1] + " (/cvdev items)");
      }

      int n = a.length > 2 ? Integer.parseInt(a[2]) : 1;
      Player target = a.length > 3 ? Bukkit.getPlayerExact(a[3]) : player(s);
      if (target == null) {
         throw new IllegalArgumentException("Игрок " + a[3] + " не в сети");
      }

      target.getInventory()
         .addItem(new ItemStack[]{this.ctx.items.create(d, n, null)})
         .values()
         .forEach(rest -> target.getWorld().dropItem(target.getLocation(), rest));
      s.sendMessage("§6[CivDev] §rВыдано: §e" + d.name() + "§r x" + n + " → " + target.getName());
   }

   /** recipe <id>: каждый рецепт предмета раскладывается в сетку и ищется каталогом — должен найтись сам предмет. */
   private void recipeCheck(CommandSender s, String[] a) {
      need(a, 2, "recipe <id>");
      ItemDef d = this.ctx.items.catalog().get(a[1].toLowerCase(Locale.ROOT));
      if (d == null) {
         throw new IllegalArgumentException("Нет предмета " + a[1]);
      }

      if (d.recipes().isEmpty()) {
         s.sendMessage("§6[CivDev] §rrecipe " + d.id() + ": нет рецептов");
         return;
      }

      for (int i = 0; i < d.recipes().size(); i++) {
         dev.civnext.core.item.Slot[] grid = new dev.civnext.core.item.Slot[9];
         List<String> parts = new ArrayList<>();
         if (d.recipes().get(i) instanceof dev.civnext.core.item.Recipe.Shaped sh) {
            for (int r = 0; r < sh.shape().size(); r++) {
               String row = sh.shape().get(r);
               for (int c = 0; c < row.length(); c++) {
                  dev.civnext.core.item.Ingredient ing = sh.keys().get(row.charAt(c));
                  if (ing != null) {
                     grid[r * 3 + c] = this.slotFor(ing);
                     parts.add(this.ingName(ing));
                  }
               }
            }
         } else if (d.recipes().get(i) instanceof dev.civnext.core.item.Recipe.Shapeless sl) {
            int k = 0;
            for (dev.civnext.core.item.Ingredient ing : sl.ingredients()) {
               grid[k++] = this.slotFor(ing);
               parts.add(this.ingName(ing));
            }
         }

         dev.civnext.core.item.ItemCatalog.Match m = this.ctx.items.catalog().find(grid, 3);
         java.util.Map<String, Long> cnt = parts.stream().collect(java.util.stream.Collectors.groupingBy(x -> x, java.util.TreeMap::new, java.util.stream.Collectors.counting()));
         s.sendMessage("§6[CivDev] §rrecipe " + d.id() + " #" + i + " -> " + (m == null ? "none" : m.item().id()) + " " + cnt);
      }
   }

   private dev.civnext.core.item.Slot slotFor(dev.civnext.core.item.Ingredient ing) {
      if (ing.isCustom()) {
         ItemDef c = this.ctx.items.catalog().get(ing.customId());
         return new dev.civnext.core.item.Slot(ing.customId(), this.ctx.items.material(c).name(), null);
      } else {
         return new dev.civnext.core.item.Slot(null, ing.materials().iterator().next(), null);
      }
   }

   private String ingName(dev.civnext.core.item.Ingredient ing) {
      return ing.isCustom() ? ing.customId() : ing.materials().iterator().next();
   }

   private void items(CommandSender s, String[] a) {
      String f = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
      List<ItemDef> list = this.ctx.items.catalog().all().stream().filter(d -> d.id().contains(f) || d.name().toLowerCase(Locale.ROOT).contains(f)).toList();
      s.sendMessage("§6[CivDev] §rПредметов: " + list.size() + (f.isEmpty() ? "" : " (фильтр «" + f + "»)"));
      list.stream().limit(40L).forEach(d -> s.sendMessage("  §7" + d.id() + "§r — " + d.name() + (d.craftable() ? "" : " §8(не крафтится)")));
      if (list.size() > 40) {
         s.sendMessage("  §8…ещё " + (list.size() - 40) + ", уточните фильтр");
      }
   }

   private static void need(String[] a, int n, String usage) {
      if (a.length < n) {
         throw new IllegalArgumentException("Использование: /cvdev " + usage);
      }
   }

   private static Player player(CommandSender s) {
      if (s instanceof Player p) {
         return p;
      } else {
         throw new IllegalArgumentException("Команда только для игрока");
      }
   }

   private Town townArg(String name) {
      Town t = this.ctx.towns.get(name.toLowerCase());
      if (t == null) {
         throw new IllegalArgumentException("Город '" + name + "' не найден (/cvdev town list)");
      } else {
         return t;
      }
   }

   private Town townHere(CommandSender s) {
      Player p = player(s);
      Town t = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
      if (t == null) {
         throw new IllegalArgumentException("Вы не в культуре города; укажите имя");
      } else {
         return t;
      }
   }

   private StructureInstance structureHere(CommandSender s) {
      Player p = player(s);
      Location l = p.getLocation();
      StructureInstance si = this.ctx.structureAt(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
      if (si == null) {
         throw new IllegalArgumentException("Встаньте внутрь постройки");
      } else {
         return si;
      }
   }

   private static Town.Resource resource(String s) {
      try {
         return Town.Resource.valueOf(s.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
         throw new IllegalArgumentException(
            "Ресурс: " + Arrays.stream(Town.Resource.values()).map(r -> r.name().toLowerCase()).collect(Collectors.joining(", "))
         );
      }
   }

   private static String facing(Player p) {
      BlockFace f = p.getFacing();

      return switch (f) {
         case NORTH -> "north";
         case SOUTH -> "south";
         case WEST -> "west";
         default -> "east";
      };
   }

   private static String fmt(double v) {
      return v == Math.rint(v) ? String.valueOf((long)v) : String.format(Locale.ROOT, "%.2f", v);
   }

   public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
      List<String> opts = new ArrayList<>();
      if (a.length == 1) {
         opts.addAll(
            List.of(
               "help", "time", "tick", "town", "give", "set", "survey", "templates", "place", "validate", "structure", "war", "item", "items", "save", "reload"
            )
         );
      } else if (a.length == 2) {
         switch (a[0].toLowerCase()) {
            case "time": {
               opts.addAll(List.of("status", "speed", "pause", "resume", "skip"));
               break;
            }
            case "tick": {
               opts.addAll(List.of("economy", "regen", "foundation"));
               break;
            }
            case "town": {
               opts.addAll(List.of("create", "info", "list", "delete"));
               break;
            }
            case "give":
            case "set": {
               this.ctx.towns.values().forEach(t -> opts.add(t.name()));
               break;
            }
            case "place":
            case "templates": {
               opts.addAll(this.ctx.catalog.keySet());
               break;
            }
            case "structure": {
               opts.addAll(List.of("info", "damage", "heal", "remove"));
               break;
            }
            case "panel": {
               opts.addAll(List.of("add", "list", "remove", "flip", "refresh"));
               break;
            }
            case "bank": {
               opts.addAll(List.of("info", "sell", "give", "level", "interest", "fee", "daily", "leave"));
               break;
            }
            case "ench": {
               opts.addAll(List.of("held", "list", "activate", "library", "give", "buy", "wonder"));
               break;
            }
            case "mining": {
               opts.addAll(List.of("status", "fill", "run", "out", "clear", "gov", "level", "trade", "sim", "tick"));
               break;
            }
            case "war": {
               opts.addAll(List.of("start", "stop", "status"));
               break;
            }
            case "item": {
               this.ctx.items.catalog().all().forEach(d -> opts.add(d.id()));
            }
         }
      } else if (a.length == 3) {
         switch (a[0].toLowerCase()) {
            case "give": {
               Arrays.stream(Town.Resource.values()).forEach(r -> opts.add(r.name().toLowerCase()));
               break;
            }
            case "set": {
               opts.add("culturelevel");
               Arrays.stream(Town.Resource.values()).forEach(r -> opts.add(r.name().toLowerCase()));
               break;
            }
            case "time": {
               if (a[1].equalsIgnoreCase("speed")) {
                  opts.addAll(List.of("1", "60", "360", "1440"));
               }

               if (a[1].equalsIgnoreCase("skip")) {
                  opts.addAll(List.of("1h", "6h", "1d", "7d"));
               }
               break;
            }
            case "place": {
               opts.add("force");
               break;
            }
            case "town": {
               if (!a[1].equalsIgnoreCase("create")) {
                  this.ctx.towns.values().forEach(t -> opts.add(t.name()));
               }
            }
         }
      }

      String last = a[a.length - 1].toLowerCase();
      return opts.stream().filter(o -> o.toLowerCase().startsWith(last)).collect(Collectors.toList());
   }
}
