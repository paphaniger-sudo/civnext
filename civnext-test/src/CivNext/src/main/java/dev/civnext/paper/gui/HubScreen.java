package dev.civnext.paper.gui;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

public final class HubScreen {
   private final CivContext ctx;

   public HubScreen(CivContext ctx) {
      this.ctx = ctx;
   }

   public void open(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Camp camp = this.ctx.civ.campOf(r);
      Town t = this.ctx.civ.townOf(r);
      Civilization civ = this.ctx.civ.civOf(r);
      Screen s = new Screen("§6Книга CivNext").columns(3).width(420);
      s.tile("user", Material.PLAYER_HEAD, "§fПрофиль", "§7Баланс, роли, поселение, защита новичка.", this::profile);
      s.tile(
         "town", Material.BEACON, t != null ? "§fМой город" : "§fГород", t != null ? "§7Ратуша: показатели, здания, казна." : "§7Как основать город или вступить.", x -> this.ctx.screens.town().open(x)
      );
      s.tile(
         "civ",
         Material.WHITE_BANNER,
         civ != null ? "§f" + civ.title() : "§fЦивилизация",
         civ != null ? "§7Капитолий: города, наука, строй, казна, люди." : "§7Как основать провинцию.",
         x -> this.ctx.screens.civ().open(x)
      );
      s.tile(
         "build",
         Material.BRICKS,
         "§fПостройки",
         "§7Здания и чудеса: цена, требования, баффы." + (t != null ? "\n§7Отсюда можно строить." : ""),
         x -> this.ctx.screens.catalog().open(x, t, "all", this::open)
      );
      s.tile(
         "flask",
         Material.ENCHANTING_TABLE,
         civ != null ? "§fТехнологии" : "§8Технологии",
         civ != null ? "§7Что изучено, что доступно, что стоит." : "§7Откроются после вступления в провинцию.",
         civ == null ? null : x -> this.ctx.screens.civ().techs(x, civ, 0)
      );
      s.tile("recipes", Material.BOOKSHELF, "§fРецепты", "§7Все предметы CivNext и их крафт.", x -> new RecipeDialogs(this.ctx).open(x));
      s.tile("camp", Material.CAMPFIRE, camp != null ? "§fМой лагерь" : "§fЛагерь", "§7Первый шаг: костёр, сад, дробилка, большой дом.", x -> x.performCommand("camp"));
      s.tile("quests", Material.WRITABLE_BOOK, "§fЗадания", "§7Баффы и награды. Прогресс считается сам.", x -> this.ctx.quests.open(x));
      s.tile(
         "buffs",
         Material.NETHER_STAR,
         t != null ? "§fБаффы" : "§8Баффы",
         t != null ? "§7Из чего складываются доходы и счастье города." : "§7Нужен город.",
         t == null ? null : x -> this.ctx.buffs.open(x, t)
      );
      s.tile(
         "steward",
         Material.ENCHANTED_BOOK,
         civ != null ? "§fУправляющий" : "§8Управляющий",
         civ != null ? "§7План: что изучать и где строить." : "§7Доступен цивилизациям.",
         civ == null ? null : x -> this.ctx.steward.open(x)
      );
      s.tile("guide", Material.VILLAGER_SPAWN_EGG, "§fПроводник", "§7Объяснит правила режима шаг за шагом.", x -> this.ctx.dialogs.talk(x, "guide"));
      s.tile("book", Material.KNOWLEDGE_BOOK, "§fВики", "§7Справочник: постройки, строи, нации, технологии,\n§7биомы, торговля, мобы. Поиск — /wiki <слово>.", x -> this.ctx.wiki.home(x));
      s.tile("help", Material.WRITABLE_BOOK, "§fКак играть", "§7Путь от первого костра до цивилизации.", this::howTo);
      s.tile("exchange", Material.GOLD_INGOT, "§fОбмен руды", "§7Слитки на монеты (без банка — 30%).", x -> x.performCommand("res exchange"));
      s.tile("world", Material.FILLED_MAP, "§fМир", "§7Все цивилизации сервера.", x -> x.performCommand("civ list"));
      s.tile("settings", Material.COMPARATOR, "§fНастройки", "§7Оповещения, HUD, боевая информация.", x -> x.performCommand("res toggle"));
      s.show(p);
   }

   private void profile(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Camp camp = this.ctx.civ.campOf(r);
      Town t = this.ctx.civ.townOf(r);
      Civilization civ = this.ctx.civ.civOf(r);
      Screen s = new Screen("§6Профиль").columns(2).width(380);
      List<String> me = new ArrayList<>();
      me.add("§7Баланс  §f" + Msg.coins(r.coins()) + (r.debt() > 0.0 ? "  §c долг " + Msg.coins(r.debt()) : ""));
      me.add("§7Роли  §f" + this.ctx.civ.rolesText(r));
      me.add("§7Лагерь  " + (camp == null ? "§8—" : "§f" + camp.name()));
      me.add("§7Город  " + (t == null ? "§8—" : "§f" + t.name()));
      me.add("§7" + (civ == null ? "Цивилизация" : civ.title()) + "  " + (civ == null ? "§8—" : "§f" + civ.name()));
      long now = System.currentTimeMillis();
      if (r.pvpProtected(now)) {
         me.add("§aЗащита новичка ещё " + Msg.duration(r.pvpProtectedUntil() - now));
      }

      if (r.joinCooldownUntil() > now) {
         me.add("§7Вступить в город можно через " + Msg.duration(r.joinCooldownUntil() - now));
      }

      ItemStack head = new ItemStack(Material.PLAYER_HEAD);
      head.editMeta(SkullMeta.class, m -> m.setOwningPlayer(p));
      s.card(head, "§f" + p.getName(), me);
      s.text("§8Одновременно можно состоять только в одном лагере или одном городе.");
      s.tile("settings", Material.COMPARATOR, "§fНастройки", "§7Оповещения, HUD, боевая информация.", x -> x.performCommand("res toggle"));
      s.tile("exchange", Material.GOLD_INGOT, "§fОбмен руды", "§7Слитки на монеты (без банка — 30%).", x -> x.performCommand("res exchange"));
      s.back("К книге", this::open);
      s.show(p);
   }

   private void howTo(Player p) {
      new Screen("§bКак играть")
         .columns(1)
         .width(340)
         .card(
            Material.CAMPFIRE,
            "§e1. Лагерь",
            "§7Скрафтите Дверь лагеря и поставьте её. Подкладывайте уголь в костёр (4 в час).",
            "§7Улучшения: Сад, Дробилка, Большой дом."
         )
         .card(Material.IRON_INGOT, "§e2. Снаряжение", "§7Крафты T1–T4 — в «Рецептах». Сильную броню и оружие открывают технологии цивилизации.")
         .card(Material.GOLDEN_HELMET, "§e3. Лидерство", "§7Жетоны лагеря → Знак лидерства → Корона → Флаг основания провинции.")
         .card(
            Material.WHITE_BANNER,
            "§e4. Провинция",
            "§7Флаг: ПКМ по ровной земле, нужно 25 000 монет на руках.",
            "§7Превью ратуши покажется до старта, зона очистится от блоков."
         )
         .card(
            Material.BEACON, "§b5. Ратуша", "§7Растёт по молоточкам города. Зона обведена бедроком до конца стройки.", "§7ПКМ по табличке в ней — окно города."
         )
         .card(Material.BRICKS, "§b6. Здания", "§7«Здания и чудеса» — каталог. Каждое здание даёт баффы: наука, культура, счастье, монеты.")
         .card(Material.ENCHANTING_TABLE, "§b7. Технологии", "§7Лидер выбирает исследование, науку дают города и здания.")
         .card(
            Material.NETHER_STAR,
            "§b8. Цивилизация",
            "§7Капитолий (заменит ратушу столицы) + 3 уровень культуры + технологии → провинция становится цивилизацией.",
            "§7Открываются чудеса света и государственные строи."
         )
         .button(Material.KNOWLEDGE_BOOK, "§b? Подробнее в вики", "§7Статья «Путь развития»", x -> this.ctx.wiki.open(x, "article/start"))
         .back("К книге", this::open)
         .show(p);
   }
}
