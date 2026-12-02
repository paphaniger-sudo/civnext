package dev.civnext.paper.npc;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.WorldMarketService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.TradeService;
import dev.civnext.paper.gui.Screen;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager.Profession;

/**
 * NPC у функциональных зданий: банкир, бакалейщик, торговец, брокер, библиотекарь, мудрец чуда,
 * приёмщик торгового поста, кузнец, оружейник, сержант, мастер. Заменяют функциональные таблички:
 * ПКМ по NPC открывает те же меню, что раньше открывала табличка, плюс подсказки по зданию.
 * Живыми жителями стоят только роли из {@link #VILLAGER_ROLES}, остальные показаны голограммой.
 */
public final class StructureNpcs {
   /** Роли, чьи диалоги не зависят от здания (обрабатываются DialogService). */
   public static final Set<String> DIALOG_ROLES = Set.of("guide", "elder", "steward", "keeper");
   /**
    * Роли, которые стоят живым жителем: банки, библиотека, бараки, мировой рынок и чудеса.
    * Остальные здания получают парящую кликабельную голограмму (см. NpcService).
    */
   public static final Set<String> VILLAGER_ROLES = Set.of("guide", "banker", "worldbanker", "librarian", "drillmaster", "broker", "sage", "curator");
   private static final Map<String, String> FIXED = Map.ofEntries(
      Map.entry("town_hall", "elder"),
      Map.entry("capitol", "steward"),
      Map.entry("portal", "keeper"),
      Map.entry("bank", "banker"),
      Map.entry("w_world_bank", "worldbanker"),
      Map.entry("grocer", "grocer"),
      // у американцев Бакалею заменяет Кафе
      Map.entry("cafe", "grocer"),
      Map.entry("market", "merchant"),
      Map.entry(WorldMarketService.STRUCT, "broker"),
      Map.entry("library", "librarian"),
      Map.entry("blacksmith", "smith"),
      Map.entry("military_lab", "smith"),
      Map.entry("arsenal", "armorer"),
      Map.entry("barracks", "drillmaster"),
      Map.entry("dojo", "sensei"),
      Map.entry("shipyard", "harbormaster"),
      Map.entry("road_station", "stationmaster"),
      Map.entry("temple", "foreman"),
      Map.entry("altar", "foreman"),
      Map.entry("fish_hatchery", "foreman"),
      Map.entry("mob_grinder", "foreman"),
      Map.entry("windmill", "foreman"),
      Map.entry("trade_ship", "foreman"),
      Map.entry("apiary", "foreman"),
      Map.entry("beehive", "foreman"),
      Map.entry("sawmill", "foreman"),
      Map.entry("silkworm_farm", "foreman"),
      Map.entry("pasture", "foreman"),
      Map.entry("warcamp", "quartermaster"),
      Map.entry("war_ship", "quartermaster"),
      // у этих зданий нет табличек-команд — меню открывается голограммой
      Map.entry("quarry", "miner"),
      Map.entry("trommel", "miner"),
      Map.entry("cottage", "housekeeper"),
      Map.entry("mine", "housekeeper"),
      Map.entry("granary", "housekeeper"),
      Map.entry("store", "housekeeper"),
      Map.entry("sewer", "sewerkeeper"),
      Map.entry("plant", "engineer")
   );
   /** Здания, у которых табличка теперь тоже ведёт в диалог NPC. */
   public static final Set<String> SIGN_TO_NPC = Set.of(
      "bank", "w_world_bank", "grocer", "cafe", "market", WorldMarketService.STRUCT, "library", "arsenal", "trade_outpost", "plantation", "ore_mine", "oil_rig", "fishing_boat"
   );
   private final CivContext ctx;

   public StructureNpcs(CivContext ctx) {
      this.ctx = ctx;
   }

   public String roleOf(StructureInstance s) {
      String id = s.def().id();
      String r = FIXED.get(id);
      if (r != null) {
         return r;
      } else if (TradeService.tradeBuilding(id)) {
         return "collector";
      } else if (this.ctx.enchants.isEnchantWonder(id)) {
         return "sage";
      } else {
         return s.def().wonder() || id.startsWith("w_") || id.startsWith("nw_") ? "curator" : null;
      }
   }

   /** Живой житель или голограмма. */
   public static boolean villager(String role) {
      return VILLAGER_ROLES.contains(role);
   }

   public static String title(String type) {
      return switch (type) {
         case "guide" -> "§b§lПроводник";
         case "elder" -> "§e§lСтароста";
         case "steward" -> "§d§lУправляющий";
         case "keeper" -> "§5§lСтраж Портала";
         case "banker" -> "§6§lБанкир";
         case "worldbanker" -> "§6§lВсемирный банкир";
         case "grocer" -> "§a§lБакалейщик";
         case "merchant" -> "§6§lТорговец";
         case "broker" -> "§e§lБрокер";
         case "librarian" -> "§b§lБиблиотекарь";
         case "sage" -> "§d§lХранитель знаний";
         case "collector" -> "§6§lПриёмщик";
         case "smith" -> "§7§lКузнец";
         case "armorer" -> "§c§lОружейник";
         case "drillmaster" -> "§c§lСержант";
         case "sensei" -> "§c§lСэнсэй";
         case "harbormaster" -> "§3§lНачальник верфи";
         case "stationmaster" -> "§3§lНачальник станции";
         case "foreman" -> "§a§lМастер";
         case "quartermaster" -> "§4§lКвартирмейстер";
         case "curator" -> "§d§lСмотритель чуда";
         case "miner" -> "§7§lГорный мастер";
         case "housekeeper" -> "§6§lЭконом";
         case "sewerkeeper" -> "§2§lСмотритель канализации";
         case "engineer" -> "§b§lИнженер";
         default -> "§7Житель";
      };
   }

   public static Profession profession(String type) {
      return switch (type) {
         case "guide", "librarian", "sage" -> Profession.LIBRARIAN;
         case "elder", "curator" -> Profession.CLERIC;
         case "steward" -> Profession.MASON;
         case "keeper", "armorer" -> Profession.ARMORER;
         case "banker", "worldbanker", "broker" -> Profession.CARTOGRAPHER;
         case "grocer" -> Profession.BUTCHER;
         case "merchant" -> Profession.SHEPHERD;
         case "collector", "foreman" -> Profession.FARMER;
         case "smith" -> Profession.TOOLSMITH;
         case "drillmaster", "sensei", "quartermaster" -> Profession.WEAPONSMITH;
         case "harbormaster", "stationmaster" -> Profession.FISHERMAN;
         default -> Profession.NONE;
      };
   }

   public static Material icon(String type) {
      return switch (type) {
         case "guide" -> Material.COMPASS;
         case "elder" -> Material.BELL;
         case "steward" -> Material.WRITABLE_BOOK;
         case "keeper" -> Material.ENDER_EYE;
         case "curator" -> Material.NETHER_STAR;
         case "miner" -> Material.IRON_PICKAXE;
         case "housekeeper" -> Material.WHEAT;
         case "sewerkeeper" -> Material.IRON_BARS;
         case "engineer" -> Material.FIREWORK_ROCKET;
         case "banker", "worldbanker" -> Material.GOLD_INGOT;
         case "grocer" -> Material.BREAD;
         case "merchant", "broker" -> Material.EMERALD;
         case "librarian", "sage" -> Material.ENCHANTED_BOOK;
         case "collector" -> Material.BARREL;
         case "smith" -> Material.ANVIL;
         case "armorer" -> Material.IRON_CHESTPLATE;
         case "drillmaster", "sensei" -> Material.IRON_SWORD;
         case "harbormaster" -> Material.OAK_BOAT;
         case "stationmaster" -> Material.MINECART;
         case "foreman" -> Material.CRAFTING_TABLE;
         case "quartermaster" -> Material.TNT;
         default -> Material.VILLAGER_SPAWN_EGG;
      };
   }

   private Screen screen(String type, Player p, StructureInstance si, List<String> intro) {
      Town t = this.ctx.civ.town(si.town());
      Screen s = new Screen(title(type)).columns(1).width(380).icon(icon(type));
      s.card(icon(type), title(type) + " §7· " + si.def().nameRu() + (t == null ? "" : " §8(" + t.name() + ")"), intro.subList(0, Math.min(1, intro.size())));
      if (intro.size() > 1) {
         s.text(intro.subList(1, intro.size()));
      }

      return s;
   }

   private boolean same(Player p, StructureInstance si) {
      Town t = this.ctx.civ.town(si.town());
      Civilization theirs = t == null ? null : this.ctx.civ.civOf(t);
      return theirs != null && theirs == this.ctx.civ.civOf(this.ctx.civ.resident(p));
   }

   /** Точка входа: ПКМ по NPC здания (или по его табличке). */
   public void interact(Player p, String type, StructureInstance si) {
      Town t = this.ctx.civ.town(si.town());
      boolean same = this.same(p, si);
      switch (type) {
         case "banker": {
            if (t == null) {
               return;
            }

            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fДобро пожаловать в банк города §b" + t.name() + "§f! Меняю железо, золото, алмазы и изумруды на монеты.",
                  "§7Курс: §f" + Math.round(this.ctx.bank.rate(t) * 100.0) + "%§7 (уровень банка " + this.ctx.bank.bankLevel(t) + "/10). "
                     + (t.isResident(p.getUniqueId()) ? "§aЖителям — без пошлины." : "§7Пошлина для гостей: §f" + Msg.num(this.ctx.bank.fee(t)) + "%§7.")
               )
            );
            s.button(Material.GOLD_INGOT, "Обменять слитки", x -> this.ctx.bank.openBank(x, t));
            s.button(Material.KNOWLEDGE_BOOK, "О банке", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "worldbanker": {
            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fВы стоите в §6Всемирном банке§f — сердце мировой экономики. Курс здесь " + Math.round(this.ctx.bank.worldBankRate(si) * 100.0) + "%.",
                  this.ctx.bank.ownsWorldBank(p, si) ? "§aДля своей цивилизации — без пошлины. Лидеры могут повысить уровень банка." : "§7Гости обмениваются с пошлиной 10% в пользу города-владельца."
               )
            );
            s.button(Material.NETHERITE_INGOT, "Обменять по курсу " + Math.round(this.ctx.bank.worldBankRate(si) * 100.0) + "%", x -> this.ctx.bank.openWorldBank(x, si));
            s.button(Material.KNOWLEDGE_BOOK, "О чуде", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "grocer": {
            if (t == null) {
               return;
            }

            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fСвежая еда для жителей и путников! Уровень бакалеи: §f" + this.ctx.shops.grocerLevel(t) + "/5§f.",
                  t.isResident(p.getUniqueId()) ? "§aЖителям — без пошлины." : "§7Гости платят пошлину в казну города."
               )
            );
            s.button(Material.BREAD, "Купить еду", x -> this.ctx.shops.openGrocer(x, si));
            if (same && (t.isAdmin(p.getUniqueId()) || this.ctx.civ.manages(this.ctx.civ.resident(p), t))) {
               s.button(Material.ANVIL, "Улучшить бакалею", "§7Открывает новые товары", x -> this.ctx.shops.upgradeGrocer(x, t));
            }

            s.show(p);
            break;
         }
         case "merchant": {
            if (t == null) {
               return;
            }

            Civilization c = this.ctx.civ.civOf(t);
            List<String> lines = new ArrayList<>();
            lines.add("§fРынок города §b" + t.name() + "§f: +5% к доходу коттеджей, торговых кораблей и торговых ресурсов, +5% к процентам банка.");
            List<TradeService.Res> rs = this.ctx.trade.townRes(t);
            lines.add(rs.isEmpty() ? "§7Торговых ресурсов у города пока нет — их назначают со склада цивилизации (/civ trade)." : "§7Торговые ресурсы города: §6" + String.join("§7, §6", rs.stream().map(TradeService.Res::name).toList()));
            Screen s = this.screen(type, p, si, lines);
            StructureInstance wm = this.ctx.worldMarket.nearby(p);
            if (wm != null) {
               s.button(Material.EMERALD, "Мировой рынок", "§7Серверный магазин: блоки, сырьё T1–T4, улов", x -> this.ctx.worldMarket.open(x, wm));
            } else {
               s.button(Material.GRAY_DYE, "Мировой рынок — нет здания рядом", "§7Изучите «Коммерцию» и постройте здание «Мировой рынок»", null);
            }

            s.button(Material.GOLD_INGOT, "Аукцион игроков", "§7Лоты игроков за их цену (/auction)", x -> this.ctx.market.open(x));

            if (same && c != null) {
               s.button(Material.CHEST, "Склад торговых ресурсов", x -> this.ctx.trade.openWarehouse(x, c));
            }

            s.button(Material.KNOWLEDGE_BOOK, "О рынке", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "broker": {
            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fМировой рынок — серверный магазин для всех цивилизаций: строительные блоки, сырьё для T1–T4, улов-мусор.",
                  "§7Цены общие на весь сервер: растут от покупок и падают от продаж. Лоты игроков — на аукционе (/auction)."
               )
            );
            s.button(Material.EMERALD, "Открыть Мировой рынок", x -> this.ctx.worldMarket.open(x, si));
            s.button(Material.GOLD_INGOT, "Аукцион игроков", x -> this.ctx.market.open(x));
            s.show(p);
            break;
         }
         case "librarian": {
            if (t == null) {
               return;
            }

            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fТише, здесь читают. Могу зачаровать инструменты, оружие и броню за монеты — возьмите вещь в руку.",
                  "§7Уровень библиотеки: §f" + this.ctx.enchants.libraryLevel(t) + "§7. Доступных чар: §f" + this.ctx.enchants.active(t).size()
               )
            );
            s.button(Material.ENCHANTED_BOOK, "Зачаровать вещь в руке", x -> this.ctx.enchants.openLibrary(x, t));
            s.button(Material.KNOWLEDGE_BOOK, "О библиотеке", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "sage": {
            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fЯ храню тайные знания чуда «§d" + si.def().nameRu() + "§f». Эксклюзивные чары — только для цивилизации-владельца.",
                  same ? "§aВозьмите вещь в руку и выберите чар — оплата в казну цивилизации." : "§7Вы гость: посмотреть список можно, купить — нет."
               )
            );
            s.button(Material.ENCHANTED_BOOK, "Чары чуда", x -> this.ctx.enchants.openWonder(x, si));
            s.button(Material.KNOWLEDGE_BOOK, "О чуде", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "collector": {
            TradeService.Point pt = this.ctx.trade.pointOfPost(si);
            TradeService.Res r = pt == null ? null : TradeService.RES.get(pt.res());
            Civilization c = t == null ? null : this.ctx.civ.civOf(t);
            List<String> lines = new ArrayList<>();
            if (r == null) {
               lines.add("§fЭто торговое здание стоит не на ресурсной точке — забирать нечего.");
            } else {
               lines.add("§fЗдесь добывают §6" + r.name() + "§f (" + Msg.coins(r.income()) + "/ч). " + (pt.holder().equals("post") ? "§aРесурс готов — можно забрать на склад цивилизации." : "§7Ресурс уже забран, вернётся в воскресенье 17:00 МСК."));
               lines.add("§7Баффы: §f" + String.join(", ", r.buffs().stream().map(b -> TradeService.BUFFS.getOrDefault(b, b)).toList()));
            }

            Screen s = this.screen(type, p, si, lines);
            if (r != null && same && pt.holder().equals("post")) {
               s.button(Material.HOPPER, "Забрать «" + r.name() + "» на склад", x -> {
                  this.ctx.trade.collectSilently(x, pt);
                  Msg.ok(x, "«" + r.name() + "» на складе цивилизации. Назначьте его городу: /civ trade.");
                  if (c != null) {
                     this.ctx.trade.openWarehouse(x, c);
                  }
               });
            }

            if (same && c != null) {
               s.button(Material.CHEST, "Склад торговых ресурсов", x -> this.ctx.trade.openWarehouse(x, c));
            }

            s.button(Material.KNOWLEDGE_BOOK, "О здании", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "smith": {
            Screen s = this.screen(type, p, si, List.of("§fЧиню и улучшаю снаряжение. Возьмите вещь в руку.", "§7Ремонт и улучшения оплачиваются монетами игрока."));
            s.button(Material.ANVIL, "Кузница", x -> this.ctx.shops.openBlacksmith(x, si));
            s.show(p);
            break;
         }
         case "armorer": {
            if (t == null) {
               return;
            }

            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fАрсенал города §b" + t.name() + "§f: оружие, броня, стрелы и зелья по уровням арсенала (" + this.ctx.shops.arsenalLevel(t) + "/5).",
                  "§7Пока стоит арсенал, жители с шансом 7,5% сохраняют прочность брони после смерти; налог войны −10%."
               )
            );
            s.button(Material.IRON_CHESTPLATE, "Товары арсенала", x -> this.ctx.shops.openArsenal(x, si));
            if (same && (t.isAdmin(p.getUniqueId()) || this.ctx.civ.manages(this.ctx.civ.resident(p), t))) {
               s.button(Material.ANVIL, "Улучшить арсенал", x -> this.ctx.shops.upgradeArsenal(x, t));
            }

            s.show(p);
            break;
         }
         case "drillmaster": {
            if (t == null) {
               return;
            }

            if (!same) {
               throw Msg.fail("Это Бараки чужого города.");
            }

            Screen s = this.screen(type, p, si, List.of("§fТренирую юнитов для города за монеты и молоточки из казны.", "§7Налог при объявлении войны −25%, пока стоят Бараки."));
            s.button(Material.IRON_SWORD, "Тренировка юнитов", x -> this.ctx.barracks.open(x, t));
            s.button(Material.CLOCK, "Ход тренировки", x -> this.ctx.barracks.progress(x, t));
            s.show(p);
            break;
         }
         case "sensei": {
            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fДодзё вместо Бараков: тренирует юнитов за монеты и молоточки из казны.",
                  "§7Пока стоит: налог при объявлении войны −25%, артефакты дешевле на 10%."
               )
            );
            if (same && t != null) {
               s.button(Material.IRON_SWORD, "Тренировка юнитов", x -> this.ctx.barracks.open(x, t));
               s.button(Material.CLOCK, "Ход тренировки", x -> this.ctx.barracks.progress(x, t));
            }

            s.button(Material.KNOWLEDGE_BOOK, "О додзё", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "harbormaster":
         case "stationmaster": {
            boolean ship = type.equals("harbormaster");
            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  ship
                     ? "§fВерфь. Отсюда можно отправиться на любую другую верфь вашей цивилизации."
                     : "§fДорожная станция. Отсюда можно уехать на станцию вашей цивилизации или союзников: " + Msg.coins(this.ctx.transport.cost(si)) + ", раз в 5 минут.",
                  same ? "§aВыберите пункт назначения." : "§7Телепорт доступен только участникам цивилизации-владельца."
               )
            );
            if (same && t != null) {
               Civilization mine = this.ctx.civ.civs.get(t.civ());
               for (StructureInstance dst : this.ctx.structures.values()) {
                  if (dst.hp() > 0.0 && this.ctx.transport.reachable(mine, si, dst)) {
                     Town dt = this.ctx.civ.town(dst.town());
                     boolean ally = dt.civ() != null && !dt.civ().equals(t.civ());
                     s.button(
                        ship ? Material.OAK_BOAT : Material.MINECART,
                        "→ " + dt.name() + (ally ? " §b(союзник)" : ""),
                        "§7" + dst.def().nameRu() + " #" + dst.uid(),
                        x -> this.ctx.transport.travel(x, si, dst)
                     );
                  }
               }
            }

            s.button(Material.KNOWLEDGE_BOOK, "О здании", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "foreman": {
            Screen s = this.screen(type, p, si, List.of("§fЗдесь работают. Загляните в мастерскую — покажу, что производим и что нужно докладывать."));
            s.button(Material.CRAFTING_TABLE, "Мастерская", x -> this.ctx.workshops.open(x, si));
            s.button(Material.KNOWLEDGE_BOOK, "О здании", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "quartermaster": {
            this.ctx.warcamps.openCamp(p, si);
            break;
         }
         case "curator": {
            Civilization c = t == null ? null : this.ctx.civ.civOf(t);
            boolean national = si.def().id().startsWith("nw_");
            Screen s = this.screen(
               type,
               p,
               si,
               List.of(
                  "§fПеред вами " + (national ? "национальное чудо" : "чудо света") + " «§d" + si.def().nameRu() + "§f»"
                     + (c == null ? "." : " цивилизации §b" + c.name() + "§f."),
                  same
                     ? "§aЕго бонусы действуют для всей вашей цивилизации, пока чудо цело (прочность §f" + Math.round(si.hp()) + "§a)."
                     : "§7Бонусы получает только цивилизация-владелец. Разрушить чудо можно во время войны."
               )
            );
            if (si.def().id().equals("w_space_shuttle") && same && c != null) {
               s.button(Material.FIREWORK_ROCKET, "Космическая программа", x -> this.ctx.space.command(x, c, new String[]{"progress"}));
            }

            s.button(Material.KNOWLEDGE_BOOK, "О чуде", x -> this.ctx.screens.town().structure(x, si));
            s.show(p);
            break;
         }
         case "miner": {
            this.ctx.mining.open(p, si);
            break;
         }
         case "housekeeper": {
            this.ctx.production.open(p, si);
            break;
         }
         case "sewerkeeper": {
            this.ctx.dungeon.openMenu(p);
            break;
         }
         case "engineer": {
            this.ctx.space.openPlant(p, si);
            break;
         }
         default: {
            this.ctx.screens.town().structure(p, si);
         }
      }
   }
}
