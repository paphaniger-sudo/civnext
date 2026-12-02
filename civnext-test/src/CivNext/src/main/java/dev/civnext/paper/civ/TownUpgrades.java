package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.civ.TownLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Все улучшения города в одном месте (/t upgrade): уровень города, банк и налогообложение, библиотека, карьер,
 * дробилка, бакалея, арсенал, улучшенный амбар, рыбная ферма, торговый корабль. Каждое — карточка с уровнем,
 * ценой (монеты из казны и накопленные молоточки), требованиями и кнопкой покупки; покупка идёт через метод своего
 * сервиса (те же проверки и эффекты, что из меню здания).
 */
public final class TownUpgrades {
   private final CivContext ctx;

   public TownUpgrades(CivContext ctx) {
      this.ctx = ctx;
   }

   /** Следующий уровень улучшения: цена, молоточки, технология (id или русское название), описание. */
   public record Next(int level, int max, String title, double coins, double hammers, String tech) {
   }

   /** Состояние карточки. */
   public enum State { READY, FUNDS, LOCKED, BUSY, MAXED }

   /**
    * Карточка улучшения. building — id здания, без которого улучшать нельзя (null — не нужно).
    * stockHammers — молоточки списываются из накопленных сразу (true) или набираются как стройка (false).
    */
   public record Entry(
      String key,
      String title,
      Material icon,
      int level,
      int max,
      Next next,
      String building,
      boolean stockHammers,
      String busy,
      List<String> info,
      BiConsumer<Player, Town> buy
   ) {
   }

   // ------------------------------------------------------------------ данные

   public List<Entry> entries(Town t) {
      List<Entry> l = new ArrayList<>();
      // город — улучшение как стройка (молоточки набираются со временем)
      TownLevels.Level nl = this.ctx.townSvc.levels.next(t.level());
      UpgradeService.Job job = this.ctx.upgrades.townJob(t);
      l.add(new Entry(
         "town", "Уровень города", Material.BELL, t.level(), 9,
         nl == null ? null : new Next(nl.level(), 9, "«" + nl.title() + "»: участков " + nl.plots() + ", слотов " + nl.tileImprovements(), this.townCost(t, nl), nl.hammers(), nl.requiredTech()),
         null, false,
         job == null ? null : "идёт: " + Math.round(job.progress() * 100.0) + "% (" + Msg.num(job.hammersDone) + " / " + Msg.num(job.hammersRequired) + " молоточков)",
         List.of("Сейчас: «" + this.ctx.townSvc.levels.get(t.level()).title() + "»", "Молоточки набираются как стройка"),
         (p, x) -> p.performCommand("t upgrade buy город")
      ));
      l.add(new Entry(
         "bank", "Банк: курс обмена", Material.GOLD_INGOT, this.ctx.bank.bankLevel(t), 10, this.ctx.bank.nextBank(t), "bank", true, null,
         List.of("Курс сейчас: " + Math.round(this.ctx.bank.rateNoBuffs(t) * 100.0) + "%"), this.ctx.bank::buyBank
      ));
      l.add(new Entry(
         "bankint", "Банк: налогообложение", Material.GOLD_BLOCK, this.ctx.bank.interestLevel(t), 4, this.ctx.bank.nextInterest(t), "bank", true, null,
         List.of("Проценты от казны раз в сутки"), this.ctx.bank::buyInterest
      ));
      l.add(new Entry(
         "library", "Библиотека", Material.BOOKSHELF, this.ctx.enchants.libraryLevel(t), this.ctx.enchants.libraryMax(), this.ctx.enchants.nextLibrary(t), "library", true, null,
         List.of("Новые чары для выставления"), this.ctx.enchants::upgradeLibrary
      ));
      l.add(new Entry(
         "quarry", "Карьер", Material.IRON_PICKAXE, this.ctx.mining.quarryLevel(t), 4, this.ctx.mining.nextUpgrade(t, true), "quarry", true, null,
         List.of("Шансы добычи выше"), (p, x) -> this.ctx.mining.buyUpgrade(p, x, true, null)
      ));
      l.add(new Entry(
         "trommel", "Дробилка", Material.GRAVEL, this.ctx.mining.trommelLevel(t), 4, this.ctx.mining.nextUpgrade(t, false), "trommel", true, null,
         List.of("Шансы добычи выше"), (p, x) -> this.ctx.mining.buyUpgrade(p, x, false, null)
      ));
      l.add(new Entry(
         "grocer", "Бакалея", Material.BREAD, this.ctx.shops.grocerLevel(t), 5, this.ctx.shops.nextGrocer(t), "grocer", true, null,
         List.of("Новые товары у бакалейщика"), this.ctx.shops::upgradeGrocer
      ));
      l.add(new Entry(
         "arsenal", "Арсенал", Material.IRON_CHESTPLATE, this.ctx.shops.arsenalLevel(t), 5, this.ctx.shops.nextArsenal(t), "arsenal", true, null,
         List.of("Новые товары у оружейника"), this.ctx.shops::upgradeArsenal
      ));
      boolean gr = this.ctx.production.granaryUpgraded(t);
      l.add(new Entry(
         "granary", "Улучшенный амбар", Material.HAY_BLOCK, gr ? 2 : 1, 2,
         gr ? null : new Next(2, 2, "ценные ресурсы складываются в блоки", 500000.0, 50000.0, "tech_assembly_line"), "granary", true, null,
         List.of("Все амбары города перерабатывают слитки и камни в блоки"), this.ctx.production::buyGranaryUpgrade
      ));
      l.add(new Entry(
         "fishpools", "Рыбная ферма: бассейны", Material.COD_BUCKET, this.ctx.workshops.pools(t), 4, this.ctx.workshops.nextPool(t), "fish_hatchery", true, null,
         List.of("Каждый бассейн ловит раз в минуту"), this.ctx.workshops::buyPoolNext
      ));
      l.add(new Entry(
         "tradeship", "Торговый корабль", Material.OAK_BOAT, this.ctx.workshops.shipUpgrade(t), 6, this.ctx.workshops.nextShip(t), "trade_ship", true, null,
         List.of("Больше стаков на продажу в час"), this.ctx.workshops::buyShipUpgrade
      ));
      l.add(new Entry(
         "sawmill", "Лесопилка", Material.IRON_AXE, this.ctx.workshops.sawmillLevel(t), 4, this.ctx.workshops.nextSawmill(t), "sawmill", true, null,
         List.of("Шире радиус биомов, лучше топоры"), this.ctx.workshops::buySawmillUpgrade
      ));
      return l;
   }

   private double townCost(Town t, TownLevels.Level next) {
      return Math.round(next.upgradeCost() * (this.ctx.wonders.civHas(this.ctx.civ.civOf(t), "w_tree_of_life") ? 0.8 : 1.0));
   }

   // ------------------------------------------------------------------ проверки

   public TechTree.Tech tech(String idOrName) {
      if (idOrName == null || idOrName.isEmpty()) {
         return null;
      }

      TechTree.Tech t = this.ctx.research.tree().get(idOrName);
      return t != null ? t : this.ctx.research.tree().find(idOrName);
   }

   public boolean hasBuilding(Town t, String id) {
      if (id == null) {
         return true;
      }

      // национальная замена засчитывается (Кафе вместо Бакалеи)
      return this.ctx.structures.values().stream().anyMatch(s -> s.town().equalsIgnoreCase(t.name()) && (s.def().id().equals(id) || id.equals(NationService.REPLACES.get(s.def().id()))));
   }

   /** Почему нельзя купить (null — можно). */
   public String blocker(Player p, Town t, Entry e) {
      if (e.next() == null) {
         return "«" + e.title() + "» уже максимального уровня";
      } else if (e.busy() != null) {
         return "уже идёт улучшение";
      } else if (!this.ctx.civ.canUpgrade(this.ctx.civ.resident(p), t)) {
         return "улучшать могут мэр и помощники, лидеры и основатель цивилизации";
      } else if (!this.hasBuilding(t, e.building())) {
         return "нужно здание «" + this.buildingName(e.building()) + "»";
      } else {
         TechTree.Tech tech = this.tech(e.next().tech());
         Civilization c = this.ctx.civ.civOf(t);
         if (tech != null && (c == null || !c.hasTech(tech.id()))) {
            return "нужна технология «" + tech.name() + "»";
         } else if (t.treasury() < e.next().coins()) {
            return "в казне нет " + Msg.coins(e.next().coins());
         } else {
            return e.stockHammers() && t.get(Town.Resource.HAMMERS) < e.next().hammers()
               ? "нужно " + Msg.num(e.next().hammers()) + " накопленных молоточков (есть " + Msg.num(t.get(Town.Resource.HAMMERS)) + ")"
               : null;
         }
      }
   }

   public State state(Player p, Town t, Entry e) {
      if (e.next() == null) {
         return State.MAXED;
      } else if (e.busy() != null) {
         return State.BUSY;
      }

      String why = this.blocker(p, t, e);
      if (why == null) {
         return State.READY;
      } else {
         return why.startsWith("в казне") || why.startsWith("нужно ") && why.contains("молоточков") ? State.FUNDS : State.LOCKED;
      }
   }

   public String buildingName(String id) {
      return this.ctx.catalog.containsKey(id) ? this.ctx.catalog.get(id).nameRu() : id;
   }

   /** Строки описания карточки (без цветов): важное — первым (карточка в моде показывает первые строки). */
   public List<String> lines(Player p, Town t, Entry e) {
      List<String> l = new ArrayList<>();
      if (e.busy() != null) {
         l.add("Улучшение " + e.busy());
      }

      if (e.next() != null) {
         l.add("Дальше: " + e.next().title());
         String ham = e.next().hammers() > 0.0 ? " + " + Msg.num(e.next().hammers()) + " молот." + (e.stockHammers() ? "" : " (как стройка)") : "";
         l.add("Цена: " + Msg.coins(e.next().coins()) + ham);
         TechTree.Tech tech = this.tech(e.next().tech());
         if (tech != null) {
            l.add("Технология: " + tech.name());
         }
      }

      l.addAll(e.info());
      return l;
   }

   // ------------------------------------------------------------------ меню

   /** Меню улучшений города: экран мода / окно-сундук / диалоги (gui.Cards). */
   public void openMenu(Player p, Town t) {
      this.ctx.cards.open(p, "upgrades", pl -> this.page(pl, t), (pl, key) -> this.buy(pl, t, key));
   }

   private dev.civnext.paper.gui.Cards.Page page(Player p, Town t) {
      List<dev.civnext.paper.gui.Cards.Card> cards = new ArrayList<>();
      for (Entry e : this.entries(t)) {
         State st = this.state(p, t, e);
         List<String> lines = this.lines(p, t, e);
         String why = st == State.LOCKED || st == State.FUNDS ? this.blocker(p, t, e) : null;
         if (why != null) {
            lines.add(0, "Сейчас нельзя: " + why);
         }

         String state = switch (st) {
            case READY -> "ready";
            case FUNDS -> "funds";
            case LOCKED -> "locked";
            case BUSY -> "busy";
            case MAXED -> "done";
         };
         String badge = e.next() == null ? "ур. " + e.level() + " · максимум" : "ур. " + e.level() + " / " + e.max();
         String confirm = e.next() == null
            ? null
            : "«" + e.title() + "» до уровня " + e.next().level() + ": " + Msg.coins(e.next().coins()) + " и " + Msg.num(e.next().hammers()) + " молоточков.";
         cards.add(new dev.civnext.paper.gui.Cards.Card(e.key(), e.icon(), e.title(), badge, lines, state, e.next() == null ? null : "Улучшить", confirm));
      }

      cards.add(dev.civnext.paper.gui.Cards.wikiCard("article/town-upgrades", "Улучшения города"));
      return new dev.civnext.paper.gui.Cards.Page(
         "upgrades",
         "Улучшения города " + t.name(),
         "Казна " + Msg.coins(t.treasury()) + " · накоплено молоточков " + Msg.num(t.get(Town.Resource.HAMMERS)),
         cards
      );
   }

   /** Ключ улучшения по русскому/английскому имени из команды (/t upgrade buy банк). */
   public String keyOf(String q) {
      return switch (q.toLowerCase(java.util.Locale.ROOT)) {
         case "", "город", "town" -> "town";
         case "банк", "bank" -> "bank";
         case "налогообложение", "проценты", "bankint", "interest" -> "bankint";
         case "библиотека", "library" -> "library";
         case "карьер", "quarry" -> "quarry";
         case "дробилка", "trommel" -> "trommel";
         case "бакалея", "кафе", "grocer" -> "grocer";
         case "арсенал", "arsenal" -> "arsenal";
         case "амбар", "улучшенный_амбар", "улучшенный", "granary" -> "granary";
         case "рыбная_ферма", "бассейн", "бассейны", "fishpools", "fish_hatchery" -> "fishpools";
         case "торговый_корабль", "торговый", "trade_ship", "tradeship" -> "tradeship";
         case "лесопилка", "sawmill" -> "sawmill";
         default -> null;
      };
   }

   /** Купить улучшение key (проверки — здесь и в сервисе улучшения). Возвращает ошибку или null. */
   public String buy(Player p, Town t, String key) {
      for (Entry e : this.entries(t)) {
         if (e.key().equals(key)) {
            String why = this.blocker(p, t, e);
            if (why != null) {
               Msg.err(p, why.startsWith("«") ? why + "." : why.substring(0, 1).toUpperCase() + why.substring(1) + ".");
               return why;
            }

            try {
               e.buy().accept(p, t);
               return null;
            } catch (Msg.Fail f) {
               Msg.err(p, f.getMessage());
               return f.getMessage();
            }
         }
      }

      return "нет улучшения " + key;
   }
}
