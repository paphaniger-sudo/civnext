package dev.civnext.paper.npc;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Screen;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class DialogService {
   private final CivContext ctx;
   private final Map<String, DialogService.Node> nodes = new LinkedHashMap<>();

   public DialogService(CivContext ctx) {
      this.ctx = ctx;
      this.build();
   }

   public void talk(Player p, String type) {
      this.show(p, type + ".root");
   }

   public void show(Player p, String id) {
      DialogService.Node n = this.nodes.get(id);
      if (n == null) {
         this.show(p, "guide.root");
      } else {
         Screen s = new Screen(n.speaker()).columns(1).width(380);
         List<String> text = n.text().apply(p);
         s.card(n.icon(), n.speaker(), text.subList(0, Math.min(1, text.size())));
         if (text.size() > 1) {
            s.text(text.subList(1, text.size()));
         }

         String prefix = id.substring(0, id.indexOf(46));

         for (DialogService.Opt o : n.opts()) {
            if (o.go() != null) {
               s.button(o.icon(), o.label(), x -> this.show(x, o.go()));
            } else {
               s.button(o.icon(), o.label(), o.action());
            }
         }

         if (!id.endsWith(".root")) {
            s.back("Назад", x -> this.show(x, prefix + ".root"));
         }

         s.show(p);
      }
   }

   private static Function<Player, List<String>> t(String... lines) {
      return p -> List.of(lines);
   }

   private static DialogService.Opt go(String label, Material icon, String to) {
      return new DialogService.Opt(label, icon, to, null);
   }

   private static DialogService.Opt act(String label, Material icon, Consumer<Player> a) {
      return new DialogService.Opt(label, icon, null, a);
   }

   private void put(String id, String speaker, Material icon, Function<Player, List<String>> text, DialogService.Opt... opts) {
      this.nodes.put(id, new DialogService.Node(speaker, icon, text, List.of(opts)));
   }

   private void build() {
      String G = "§b§lПроводник";
      this.put(
         "guide.root",
         G,
         Material.VILLAGER_SPAWN_EGG,
         p -> List.of(
            "§fЗдравствуй, §e" + p.getName() + "§f! Я Проводник. Расскажу, как устроен мир CivNext.",
            "§7Правила взяты с VimeWorld: лагерь → город → цивилизация, культура, баффы зданий, технологии, боссы. О чём поговорим?"
         ),
         go("Что это за режим?", Material.KNOWLEDGE_BOOK, "guide.what"),
         go("Первые шаги", Material.CAMPFIRE, "guide.start"),
         go("Город, границы и культура", Material.BEACON, "guide.town"),
         go("Здания и их баффы", Material.BRICKS, "guide.build"),
         go("Технологии", Material.ENCHANTING_TABLE, "guide.tech"),
         go("Цивилизация и Капитолий", Material.WHITE_BANNER, "guide.civ"),
         go("Монеты и экономика", Material.GOLD_INGOT, "guide.econ"),
         go("Мобы, подземелье, боссы", Material.WITHER_SKELETON_SKULL, "guide.danger"),
         go("Управление: команды и меню", Material.COMPARATOR, "guide.keys"),
         act("Мои задания", Material.WRITABLE_BOOK, x -> this.ctx.quests.open(x)),
         act("Совет Управляющего", Material.NETHER_STAR, x -> this.ctx.steward.open(x))
      );
      this.put(
         "guide.what",
         G,
         Material.KNOWLEDGE_BOOK,
         t(
            "§fCivNext — режим цивилизаций.",
            "§71. Вы начинаете с §eлагеря§7: костёр, сад, дробилка. Там собираются первые люди.",
            "§72. Из лагеря вырастает §bгород§7: у него есть Ратуша, граница (культура) и казна. Мэр строит здания — каждое даёт баффы.",
            "§73. Города объединяются в §dцивилизацию§7: общая казна, технологии, строй (Тирания, Республика…) и чудеса света.",
            "§74. Мир опасен: §cмобы§7, §8крысы в канализации§7 и Мировые §5боссы§7. Всё это даёт ресурсы и редкие вещи.",
            "§8Совет: следите за заданиями — они подсказывают следующий шаг и дают баффы."
         ),
         act("Открыть задания", Material.WRITABLE_BOOK, x -> this.ctx.quests.open(x))
      );
      this.put(
         "guide.start",
         G,
         Material.CAMPFIRE,
         t(
            "§fС чего начать:",
            "§71. Откройте §f/res§7 → «Книга рецептов»: там весь крафт CivNext (предметы отличаются от ванильных).",
            "§72. Скрафтите §eДверь лагеря§7 и поставьте её — появится лагерь. Подкладывайте уголь в костёр (4 в час).",
            "§73. Соберите людей, получите жетоны → Знак лидерства → Корона → §eФлаг основания провинции§7.",
            "§74. Флаг ставят на ровную землю; нужно §625 000 монет§7 на руках. Ратуша покажется превью, зона очистится.",
            "§8Монеты дают за руду (обмен), мобов и задания."
         ),
         act("Показать «Как играть»", Material.KNOWLEDGE_BOOK, x -> x.performCommand("res book"))
      );
      this.put(
         "guide.town",
         G,
         Material.BEACON,
         t(
            "§fГород и культура:",
            "§7• §bРатуша§7 — центр города; ПКМ по табличке в ней — окно города (команда §f/t§7).",
            "§7• §eКультура§7 копится каждый час (Ратуша, Монумент, храмы). Её уровни §aрасширяют границу§7: больше чанков — больше биомов.",
            "§7• Каждый биом вокруг города даёт молотки, науку, монеты, растительность и счастье — поэтому земля важна.",
            "§7• §aСчастье§7 множит ВСЕ доходы города: плохое — доходы падают, хорошее — растут.",
            "§7• Окно §e«Откуда баффы»§7 показывает, из чего складывается каждый показатель."
         ),
         act("Откуда баффы моего города", Material.NETHER_STAR, x -> this.ctx.buffs.open(x, this.ctx.civ.townOf(this.ctx.civ.resident(x))))
      );
      this.put(
         "guide.build",
         G,
         Material.BRICKS,
         t(
            "§fЗдания:",
            "§7• Каталог — §f/build§7 (или книга → «Здания и чудеса»). Там цена, требования и баффы каждой постройки.",
            "§7• Стройка идёт от §cмолоточков§7 города; зона очищается, контур обводится бедроком до конца стройки.",
            "§7• Категории: наука (Библиотека, Школа, Университет), культура (Монумент, Музей), религия (Церковь, Храм, Собор), экономика (Рынок, Банк), хозяйство (Ферма, Шахта, Лесопилка…).",
            "§7• Здания местности выгодны там, где подходит земля: лес — Лесопилка, равнины — Ферма/Коттедж, горы — Шахта/Карьер.",
            "§8Что и где строить лучше всего, подскажет Управляющий Капитолия."
         ),
         act(
            "Открыть каталог зданий",
            Material.CRAFTING_TABLE,
            x -> this.ctx.screens.catalog().open(x, this.ctx.civ.townOf(this.ctx.civ.resident(x)), "all", y -> this.talk(y, "guide"))
         )
      );
      this.put(
         "guide.tech",
         G,
         Material.ENCHANTING_TABLE,
         t(
            "§fТехнологии:",
            "§7• Изучает §dцивилизация§7 (лидер и советники): цена — монеты из казны + наука городов.",
            "§7• Наука идёт от Библиотеки, Школы, Университета и биомов; налог цивилизации делит доход между казной и наукой.",
            "§7• Технологии открывают здания, чудеса и крафты (оружие, броня). Дерево по эрам — команда §f/civ research§7.",
            "§7• Отстаёте от лидера на 2+ эры — технологии дешевле на 10% за каждую эру."
         ),
         act("Открыть дерево технологий", Material.ENCHANTING_TABLE, x -> x.performCommand("civ research"))
      );
      this.put(
         "guide.civ",
         G,
         Material.WHITE_BANNER,
         t(
            "§fЦивилизация:",
            "§7• Сначала вы §eпровинция§7. Постройте §dКапитолий§7 (заменит Ратушу столицы), доведите культуру до 3 и изучите технологии — станете цивилизацией.",
            "§7• В Капитолии сидит §dУправляющий§7: разбирает ваши земли и соседей и говорит, что изучать и где строить.",
            "§7• Строй (Тирания, Монархия, Республика…) меняет множители доходов; смена — анархия на время.",
            "§7• Команда §f/civ§7 — меню цивилизации."
         ),
         act("Совет Управляющего", Material.NETHER_STAR, x -> this.ctx.steward.open(x))
      );
      this.put(
         "guide.econ",
         G,
         Material.GOLD_INGOT,
         t(
            "§fМонеты:",
            "§7• §6Монеты игрока§7: убийства мобов, обмен руды (в банке выгоднее), задания.",
            "§7• §6Казна города§7: налоги, коттеджи, рынки, суточный доход зданий. Казна цивилизации: взносы и налоги городов.",
            "§7• Коттеджи и шахты работают от сундуков внутри (еда/руда) — не забывайте пополнять.",
            "§7• Счастье и строй умножают доход; анархия обнуляет прибыль."
         ),
         act("Обмен руды", Material.GOLD_INGOT, x -> x.performCommand("res exchange"))
      );
      this.put(
         "guide.danger",
         G,
         Material.WITHER_SKELETON_SKULL,
         t(
            "§fОпасности и добыча:",
            "§7• Кастомные §cмобы§7 появляются вне городов: у каждого своё здоровье, урон и дроп.",
            "§7• §8Канализация§7 (здание) ведёт в подземелье с крысами: с них падает §fМеркурий§7 (T1 и T2) для катализаторов.",
            "§7• §5Мировые боссы§7: Повелитель Воздушной долины в мире, а Дракон и Иссушающий Король — в Мире Боссов (через Портал).",
            "§7• Лут боссов получает нанёсший последний удар, монеты делятся по урону."
         ),
         go("Как убить босса", Material.NETHER_STAR, "guide.boss")
      );
      this.put(
         "guide.boss",
         G,
         Material.NETHER_STAR,
         t(
            "§fМир Боссов:",
            "§71. Постройте §5Портал§7 в городе. Войти можно только в §bполном небесном комплекте§7 (шлем, нагрудник, поножи, ботинки).",
            "§72. Там работает ТОЛЬКО небесное оружие (клинок и лук) и ТОЛЬКО небесная броня. Обычные вещи бесполезны.",
            "§73. У босса броня: пока живы §fякоря§7 (кристаллы дракона / стражи душ), он получает лишь 10% урона.",
            "§74. Разбили все якоря — босс §cоглушён на 20 с§7 и садится на землю: урон по нему §c×10§7. Потом новая волна якорей.",
            "§75. Красные круги на земле — удары умений: прыгайте и уходите."
         ),
         act("Открыть Портал", Material.END_PORTAL_FRAME, x -> this.ctx.arena.openPortal(x, null))
      );
      this.put(
         "guide.keys",
         G,
         Material.COMPARATOR,
         t(
            "§fУправление — только команды и окна сервера, никаких модов не нужно:",
            "§7• §f/t§7 — меню города, §f/civ§7 — меню цивилизации, §f/civ research§7 — дерево технологий, §f/civmap§7 — ссылка на карту мира.",
            "§7• §f/res§7 — книга: рецепты, здания, технологии, задания. §f/build§7 — каталог. §f/civmap§7 — карта мира в браузере.",
            "§7• Слева сверху — город, справа — цивилизация; ниже — подсказка с ближайшим заданием (нужен ресурспак сервера — примите его при входе).",
            "§7• Без ресурспака те же сведения показывает таблица справа."
         )
      );
      String E = "§e§lСтароста";
      this.put(
         "elder.root",
         E,
         Material.VILLAGER_SPAWN_EGG,
         p -> {
            Town t = this.ctx.civ.townOf(this.ctx.civ.resident(p));
            return t == null
               ? List.of("§fЯ староста этого города. Вы здесь гость: чтобы жить и строить, вступите в город (§f/t join§f).")
               : List.of(
                  "§fДобро пожаловать в §b" + t.name() + "§f, §e" + p.getName() + "§f! Я слежу за порядком и подсказываю, как развивать город.",
                  "§7Жителей: §f"
                     + t.residents().size()
                     + "§7 · уровень культуры: §f"
                     + t.cultureLevel(this.ctx.cultureLevels).level()
                     + "§7 · счастье: §f"
                     + Math.round(t.get(Town.Resource.HAPPINESS))
                     + "%"
               );
         },
         act("Задания города", Material.WRITABLE_BOOK, x -> this.ctx.quests.open(x)),
         act("Откуда баффы", Material.NETHER_STAR, x -> this.ctx.buffs.open(x, this.ctx.civ.townOf(this.ctx.civ.resident(x)))),
         go("Как растить город", Material.BEACON, "elder.grow"),
         act("Совет Управляющего", Material.ENCHANTED_BOOK, x -> this.ctx.steward.open(x)),
         act("Спросить Проводника", Material.KNOWLEDGE_BOOK, x -> this.talk(x, "guide"))
      );
      this.put(
         "elder.grow",
         E,
         Material.BEACON,
         t(
            "§fКак растить город:",
            "§71. §aСчастье§7: Монумент, Церковь/Храм/Собор, Театр — пока оно высокое, доходы полные.",
            "§72. §eКультура§7: Ратуша, Монумент, Музей, храмы — уровень культуры расширяет границу.",
            "§73. §bНаука§7: Библиотека → Школа → Университет; от неё зависят технологии цивилизации.",
            "§74. §6Монеты§7: Рынок, Банк, коттеджи. §cМолотки§7: Шахта, Карьер, Лесопилка.",
            "§75. Не забывайте про жителей: каждый даёт науку и культуру в некоторых зданиях."
         )
      );
      String S = "§d§lУправляющий Капитолия";
      this.put(
         "steward.root",
         S,
         Material.VILLAGER_SPAWN_EGG,
         p -> {
            Civilization c = this.ctx.civ.civOf(this.ctx.civ.resident(p));
            if (c == null) {
               return List.of("§fЯ Управляющий этого Капитолия. Вы не в этой цивилизации — но я рад гостям. Вступите к нам, и я составлю план развития.");
            }

            List<StewardService.TechAdvice> tech = this.ctx.steward.techAdvice(c, 1);
            String top = tech.isEmpty() ? "§7сейчас изучать нечего" : "§b" + tech.get(0).tech().name();
            return List.of(
               "§fПриветствую, §e" + p.getName() + "§f! Я Управляющий цивилизации §d" + c.name() + "§f.",
               "§7Я изучил ваши земли и соседей. Ближайшее исследование, которое я рекомендую: " + top + "§7. Полный план — ниже."
            );
         },
         act("Полный план развития", Material.NETHER_STAR, x -> this.ctx.steward.open(x)),
         act("Задания цивилизации", Material.WRITABLE_BOOK, x -> this.ctx.quests.open(x)),
         act("Дерево технологий", Material.ENCHANTING_TABLE, x -> x.performCommand("civ research")),
         act("Откуда баффы", Material.BOOK, x -> this.ctx.buffs.open(x, this.ctx.civ.townOf(this.ctx.civ.resident(x)))),
         go("Как я составляю план?", Material.KNOWLEDGE_BOOK, "steward.how")
      );
      this.put(
         "steward.how",
         S,
         Material.KNOWLEDGE_BOOK,
         t(
            "§fКак работает мой план:",
            "§71. Смотрю на §aземли§7: доли лесов, равнин, гор и воды в границах ваших городов — здания местности выгодны там, где подходят.",
            "§72. Сравниваю с §dсоседями§7: эра, число технологий и наука. Если вы отстаёте — советую дешёвые и быстрые технологии.",
            "§73. Считаю §eпотребности§7: низкое счастье → храмы и театры, мало науки → библиотеки, пустая казна → рынок и банк.",
            "§74. Для каждого здания складываю его реальные эффекты (как в игре) и делю на цену — получается польза на монету.",
            "§75. План пересчитывается при каждом обращении: растёт город — меняются советы."
         )
      );
      String K = "§5§lСтраж Портала";
      this.put(
         "keeper.root",
         K,
         Material.VILLAGER_SPAWN_EGG,
         t(
            "§fЭтот Портал ведёт в §5Мир Боссов§f — арену, где сражаются за Древнего Дракона Края и Иссушающего Короля.",
            "§7Путь открыт только тем, кто носит §bполный небесный комплект§7. Обычное оружие и броня там не работают."
         ),
         act("Открыть Портал", Material.END_PORTAL_FRAME, x -> this.ctx.arena.openPortal(x, null)),
         go("Как убить босса", Material.NETHER_STAR, "guide.boss"),
         go("Где взять небесный комплект", Material.NETHERITE_CHESTPLATE, "keeper.gear"),
         act("Спросить Проводника", Material.KNOWLEDGE_BOOK, x -> this.talk(x, "guide"))
      );
      this.put(
         "keeper.gear",
         K,
         Material.NETHERITE_CHESTPLATE,
         p -> List.of(
            "§fНебесный комплект:",
            "§7• Шлем, нагрудник, поножи, ботинки, §bНебесный клинок§7 и §bНебесный лук§7.",
            "§7• Крафт из §6T4-пластин§7 (вольфрам), §fтехнического алмаза§7 и §fT2 Меркурия§7. Броня требует технологию «"
               + this.ctx.research.name("tech_forging")
               + "», клинок — «"
               + this.ctx.research.name("tech_tempering")
               + "», лук — «"
               + this.ctx.research.name("tech_laminates")
               + "».",
            "§7• T2 Меркурий падает с крыс канализации (или 9 × T1 Меркурий, а T1 — из 9 блоков изумруда); T4-материалы делает кузница цивилизации.",
            "§7• В обычном мире небесные предметы «пустые» — они нужны только для арены."
         )
      );
   }

   private record Node(String speaker, Material icon, Function<Player, List<String>> text, List<DialogService.Opt> opts) {
   }

   private record Opt(String label, Material icon, String go, Consumer<Player> action) {
   }
}
