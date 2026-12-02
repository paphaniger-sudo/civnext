package dev.civnext.paper.command;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.PackHud;
import dev.civnext.paper.gui.RecipeDialogs;
import dev.civnext.paper.gui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class ResidentCommand extends CivCommandBase {
   private static final Map<String, String> TOGGLES = Map.of(
      "hud",
      "Боковая панель (HUD)",
      "itemdrops",
      "Сообщения о подобранных предметах",
      "info",
      "Биом и параметры чанка при переходе",
      "kills",
      "Сообщения о смертях игроков",
      "combatinfo",
      "Боевая информация"
   );
   /** Элементы HUD (/res hud): у compact «вкл» = ключ есть, у остальных ключ есть = элемент скрыт. */
   private static final List<ResidentCommand.HudOpt> HUD_OPTS = List.of(
      new ResidentCommand.HudOpt(PackHud.COMPACT, "Компактный режим", "по строке на город и цивилизацию", true),
      new ResidentCommand.HudOpt(PackHud.TIMERS, "Таймеры «До крыс» и «До очистки»", "правый нижний угол", false),
      new ResidentCommand.HudOpt(PackHud.CLOCK, "Время МСК", "правый нижний угол", false),
      new ResidentCommand.HudOpt(PackHud.BORDER, "Граница под ногами", "чья культура: город и цивилизация", false),
      new ResidentCommand.HudOpt(PackHud.ZONE, "Зона над хотбаром", "«Пустошь — PvP», «Город — без PvP»", false),
      new ResidentCommand.HudOpt(PackHud.WAR, "Военный HUD", "во Время Войны вместо панелей города: КБ, таймер, цель", false),
      new ResidentCommand.HudOpt("hud", "HUD целиком", "все панели", false)
   );
   private final CivCommand civCommand;
   private static final Map<String, Material> ORES = Map.of(
      "iron", Material.IRON_INGOT, "gold", Material.GOLD_INGOT, "diamond", Material.DIAMOND, "emerald", Material.EMERALD
   );

   public ResidentCommand(CivContext ctx, CivCommand civCommand) {
      super(ctx);
      this.civCommand = civCommand;
   }

   @Override
   protected void run(CommandSender s, String label, String[] a) {
      Player p = player(s);
      Resident r = this.ctx.civ.resident(p);
      switch (sub(a)) {
         case "":
            this.ctx.screens.hub().open(p);
            break;
         case "help":
            this.help(p);
            break;
         case "info":
            this.info(p, r);
            break;
         case "show":
            need(a, 2, "/res show <ник>");
            this.info(p, this.known(a[1]));
            break;
         case "book":
            if (a.length > 1 && a[1].equalsIgnoreCase("item")) {
               p.getInventory().addItem(new ItemStack[]{this.ctx.items.create("mat_tutorial_book", 1)});
               Msg.ok(p, "Справочник выдан: ПКМ — книга рецептов.");
            } else {
               this.ctx.screens.hub().open(p);
            }
            break;
         case "guide":
            this.ctx.dialogs.talk(p, "guide");
            break;
         case "quests":
         case "quest":
            this.ctx.quests.open(p);
            break;
         case "steward":
            this.ctx.steward.open(p);
            break;
         case "buffs":
            this.ctx.buffs.open(p, this.ctx.civ.townOf(r));
            break;
         case "cmat":
            need(a, 2, "/res cmat <название материала>");
            String q = String.join(" ", tail(a, 1)).toLowerCase(Locale.ROOT);
            ItemDef d = this.ctx
               .items
               .catalog()
               .all()
               .stream()
               .filter(x -> x.name().toLowerCase(Locale.ROOT).contains(q) || x.id().contains(q))
               .findFirst()
               .orElseThrow(() -> Msg.fail("Материал «" + q + "» не найден."));
            new RecipeDialogs(this.ctx).recipe(p, d, 0, pl -> new RecipeDialogs(this.ctx).main(pl));
            break;
         case "tech":
            this.civCommand.researchMenu(p);
            break;
         case "structure":
            p.performCommand("build");
            break;
         case "pvptimer":
            if (!r.pvpProtected(System.currentTimeMillis())) {
               throw Msg.fail("Защиты новичка у вас уже нет.");
            }

            Ui.confirm(p, "§cСнять защиту новичка?", List.of("§7Включить её обратно будет невозможно."), "Снять", pl -> {
               this.ctx.civ.resident(pl).setPvpProtectedUntil(0L);
               Msg.ok(pl, "Защита новичка снята.");
            });
            break;
         case "toggle":
            if (a.length < 2) {
               this.toggleMenu(p);
            } else {
               this.toggle(p, a[1]);
            }
            break;
         case "hud":
            if (a.length < 2) {
               this.hudMenu(p);
            } else {
               this.toggle(p, a[1]);
            }
            break;
         case "exchange":
            need(a, 3, "/res exchange <iron|gold|diamond|emerald> <кол-во>");
            this.exchange(p, a[1], Integer.parseInt(a[2]));
            break;
         case "paydebt":
            if (r.debt() <= 0.0) {
               throw Msg.fail("Долгов нет.");
            }

            double pay = Math.min(r.debt(), r.coins());
            r.withdraw(pay);
            r.setDebt(r.debt() - pay);
            Town t = this.ctx.civ.townOf(r);
            if (t != null) {
               t.add(Town.Resource.COINS, pay);
            }

            Msg.ok(p, "Выплачено " + Msg.coins(pay) + ", долг: " + Msg.coins(r.debt()));
            break;
         case "friends":
            this.friends(p, r, tail(a, 1));
            break;
         case "resetspawn":
         case "upgrade":
         case "refresh":
         case "dip":
         case "report":
         case "perks":
         case "outlawed":
         case "outlaws":
            TownCommand.stage3(p, "res " + sub(a));
            break;
         default:
            this.help(p);
      }
   }

   private void menu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      List<Ui.Button> b = new ArrayList<>();
      b.add(Ui.Button.of("§6Книга рецептов", pl -> new RecipeDialogs(this.ctx).open(pl)));
      b.add(Ui.Button.of(this.ctx.civ.campOf(r) != null ? "§eМой лагерь" : "§eЛагерь", pl -> pl.performCommand("camp")));
      b.add(Ui.Button.of(this.ctx.civ.townOf(r) != null ? "§bМой город" : "§bГород", pl -> pl.performCommand("t")));
      b.add(Ui.Button.of("§dЦивилизация", pl -> pl.performCommand("civ")));
      if (this.ctx.civ.civOf(r) != null) {
         b.add(Ui.Button.of("§bИсследования", this.civCommand::researchMenu));
      }

      if (this.ctx.civ.townOf(r) != null) {
         b.add(Ui.Button.of("§aПостройки", pl -> pl.performCommand("build")));
      }

      b.add(Ui.Button.of("§7Настройки", this::toggleMenu));
      b.add(Ui.Button.of("§7Обмен руды", this::exchangeMenu));
      if (r.pvpProtected(System.currentTimeMillis())) {
         b.add(Ui.Button.of("§cСнять защиту новичка", pl -> pl.performCommand("res pvptimer")));
      }

      Ui.menu(p, "§6" + p.getName(), this.summary(r), b);
   }

   private List<String> summary(Resident r) {
      List<String> l = new ArrayList<>();
      l.add("§7Баланс: §6" + Msg.coins(r.coins()) + (r.debt() > 0.0 ? " §c(долг " + Msg.coins(r.debt()) + ")" : ""));
      l.add("§7Роли: §f" + this.ctx.civ.rolesText(r));
      Camp c = this.ctx.civ.campOf(r);
      Town t = this.ctx.civ.townOf(r);
      Civilization civ = this.ctx.civ.civOf(r);
      l.add("§7Лагерь: " + (c == null ? "§8нет" : "§e" + c.name()));
      l.add("§7Город: " + (t == null ? "§8нет" : "§b" + t.name()));
      l.add("§7" + (civ == null ? "Цивилизация" : civ.title()) + ": " + (civ == null ? "§8нет" : "§d" + civ.name()));
      long now = System.currentTimeMillis();
      if (r.pvpProtected(now)) {
         l.add("§aЗащита новичка: ещё " + Msg.duration(r.pvpProtectedUntil() - now));
      }

      if (r.joinCooldownUntil() > now) {
         l.add("§7Вступить в город можно через " + Msg.duration(r.joinCooldownUntil() - now));
      }

      l.add("");
      l.add("§8Правило: одновременно — только один лагерь ИЛИ один город (и его цивилизация).");
      return l;
   }

   private void info(Player p, Resident r) {
      Ui.notice(p, "§6Житель " + r.name(), this.summary(r), null);
   }

   private void toggleMenu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      List<Ui.Button> b = new ArrayList<>();

      for (Entry<String, String> e : TOGGLES.entrySet()) {
         boolean off = r.toggled(e.getKey());
         b.add(new Ui.Button((off ? "§c✘ " : "§a✔ ") + e.getValue(), "§7Нажмите — переключить", pl -> {
            this.toggle(pl, e.getKey());
            this.toggleMenu(pl);
         }));
      }

      b.add(new Ui.Button("§bЭлементы HUD…", "§7Таймеры, время, граница, зона, война", this::hudMenu));
      Ui.menu(p, "§7Настройки жителя", List.of(), null, b, 1);
   }

   private void hudMenu(Player p) {
      Resident r = this.ctx.civ.resident(p);
      List<Ui.Button> b = new ArrayList<>();

      for (ResidentCommand.HudOpt o : HUD_OPTS) {
         b.add(new Ui.Button((o.on(r) ? "§a✔ " : "§c✘ ") + o.label(), "§7" + o.hint(), pl -> {
            this.toggle(pl, o.key());
            this.hudMenu(pl);
         }));
      }

      Ui.menu(p, "§bHUD", List.of("§7Что показывать на экране. Команда: §f/res hud <ключ>"), null, b, 1);
   }

   private void toggle(Player p, String key) {
      String k = key.toLowerCase(Locale.ROOT);
      if (k.equals("all")) {
         k = "hud";
      }

      String kk = k;
      ResidentCommand.HudOpt hud = HUD_OPTS.stream().filter(o -> o.key().equals(kk)).findFirst().orElse(null);
      if (!TOGGLES.containsKey(k) && hud == null) {
         throw Msg.fail("Настройки: " + String.join(", ", TOGGLES.keySet()) + "; HUD: " + String.join(", ", HUD_OPTS.stream().map(ResidentCommand.HudOpt::key).toList()));
      }

      Resident r = this.ctx.civ.resident(p);
      if (!r.toggles().remove(k)) {
         r.toggles().add(k);
      }

      if (hud != null) {
         Msg.ok(p, hud.label() + ": " + (hud.on(r) ? "§aвкл" : "§cвыкл"));
         this.ctx.hud.refresh(p);
      } else {
         Msg.ok(p, TOGGLES.get(k) + ": " + (r.toggled(k) ? "§cвыкл" : "§aвкл"));
         if (k.equals("hud")) {
            this.ctx.hud.refresh(p);
         }
      }
   }

   private record HudOpt(String key, String label, String hint, boolean invert) {
      boolean on(Resident r) {
         return this.invert == r.toggled(this.key);
      }
   }

   private void exchangeMenu(Player p) {
      List<Ui.Button> b = new ArrayList<>();

      for (Entry<String, Material> e : ORES.entrySet()) {
         double price = this.price(e.getKey());
         int have = count(p, e.getValue());
         b.add(
            new Ui.Button(
               "§f" + e.getKey() + " §7(" + have + " шт.)",
               "§6" + Msg.num(price) + " монет за штуку",
               have <= 0 ? null : pl -> this.exchange(pl, e.getKey(), have)
            )
         );
      }

      Ui.menu(p, "§6Обмен ценностей", List.of("§7Без банка — 30% его цены (VimeWorld /res exchange).", "§7Нажмите, чтобы продать всё из инвентаря."), b);
   }

   private double price(String ore) {
      return this.ctx.plugin.getConfig().getDouble("economy.ore-rates." + ore, 0.0) * this.ctx.plugin.getConfig().getDouble("economy.exchange-rate", 0.3);
   }

   private static int count(Player p, Material m) {
      int n = 0;

      for (ItemStack st : p.getInventory().getStorageContents()) {
         if (st != null && st.getType() == m && !st.hasItemMeta()) {
            n += st.getAmount();
         }
      }

      return n;
   }

   private void exchange(Player p, String ore, int n) {
      Material m = ORES.get(ore.toLowerCase(Locale.ROOT));
      if (m == null) {
         throw Msg.fail("Можно: iron, gold, diamond, emerald.");
      }

      if (n <= 0) {
         throw Msg.fail("Количество должно быть больше нуля.");
      }

      if (count(p, m) < n) {
         throw Msg.fail("У вас нет " + n + " шт.");
      }

      p.getInventory().removeItem(new ItemStack[]{new ItemStack(m, n)});
      double v = this.price(ore) * n;
      this.ctx.civ.resident(p).deposit(v);
      Msg.ok(p, "Продано " + n + " × " + ore + " за " + Msg.coins(v) + ".");
   }

   private void friends(Player p, Resident r, String[] a) {
      switch (sub(a)) {
         case "":
         case "list":
            Msg.info(p, "Друзья: " + (r.friends().isEmpty() ? "нет" : String.join(", ", r.friends().stream().map(this.ctx.civ::name).toList())));
            break;
         case "add":
            need(a, 2, "/res friends add <ник>");
            r.friends().add(this.known(a[1]).id());
            Msg.ok(p, "Добавлен в друзья.");
            break;
         case "remove":
            need(a, 2, "/res friends remove <ник>");
            UUID id = this.known(a[1]).id();
            r.friends().remove(id);
            Msg.ok(p, "Удалён из друзей.");
            break;
         default:
            throw Msg.fail("/res friends list|add|remove <ник>");
      }
   }

   private void help(Player p) {
      p.sendMessage(
         new String[]{
            "§6=== Команды жителя (/res) ===",
            "§e/res§r — окно; §e/res info§r; §e/res show <ник>",
            "§e/res book [item]§r — книга рецептов; §e/res cmat <материал>§r — найти рецепт",
            "§e/res tech§r — исследования; §e/res structure§r — постройки",
            "§e/res toggle [hud|itemdrops|info|kills|combatinfo]§r; §e/res hud§r — элементы HUD",
            "§e/res exchange <iron|gold|diamond|emerald> <кол-во>§r — продать за 30%",
            "§e/res pvptimer§r — снять защиту новичка; §e/res paydebt§r; §e/res friends"
         }
      );
   }

   @Override
   protected List<String> complete(CommandSender s, String[] a) {
      if (a.length == 1) {
         return List.of("info", "show", "book", "cmat", "tech", "structure", "pvptimer", "toggle", "hud", "exchange", "paydebt", "friends", "help");
      }

      return switch (sub(a)) {
         case "toggle" -> new ArrayList(TOGGLES.keySet());
         case "hud" -> HUD_OPTS.stream().map(ResidentCommand.HudOpt::key).toList();
         case "exchange" -> a.length == 2 ? List.of("iron", "gold", "diamond", "emerald") : List.of();
         case "show" -> this.onlineNames();
         case "friends" -> a.length == 2 ? List.of("list", "add", "remove") : this.onlineNames();
         case "book" -> List.of("item");
         default -> List.of();
      };
   }
}
