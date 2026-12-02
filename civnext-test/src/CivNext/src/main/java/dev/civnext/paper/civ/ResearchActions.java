package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.paper.CivContext;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Действия игрока в древе технологий — общие для окна-сундука (TechChest) и экрана клиентского мода (TreeModService):
 * начать, сменить (с подтверждением), очередь. Все проверки — здесь и в ResearchService.
 */
public final class ResearchActions {
   /** 0 изучено, 1 идёт, 2 доступно, 3 закрыто. */
   public static final int LEARNED = 0;
   public static final int CURRENT = 1;
   public static final int AVAILABLE = 2;
   public static final int LOCKED = 3;
   private final CivContext ctx;
   /** Кто-то из цивилизации что-то изменил в исследованиях — обновить открытые экраны. */
   private Consumer<Civilization> changed = c -> {
   };

   public ResearchActions(CivContext ctx) {
      this.ctx = ctx;
   }

   public void onChange(Consumer<Civilization> listener) {
      this.changed = listener;
   }

   public void fireChanged(Civilization c) {
      this.changed.accept(c);
   }

   public boolean canResearch(Player p) {
      Resident me = this.ctx.civ.resident(p);
      return Roles.can(this.ctx.civ.roles(me), Roles.Action.CIV_RESEARCH);
   }

   public int status(Civilization c, TechTree.Tech t) {
      if (c.hasTech(t.id())) {
         return LEARNED;
      }

      if (t.id().equals(c.researching())) {
         return CURRENT;
      }

      return this.ctx.research.blocker(t, c) == null ? AVAILABLE : LOCKED;
   }

   /** Можно начать исследование t (права, не изучено, не идёт, требования выполнены). */
   public boolean startable(Player p, Civilization c, TechTree.Tech t) {
      return this.canResearch(p) && !c.hasTech(t.id()) && !t.id().equals(c.researching()) && this.ctx.research.blocker(t, c) == null;
   }

   /** Начать (или сменить на) t. null — начато; иначе текст ошибки (уже отправлен игроку в чат). */
   public String start(Player p, Civilization c, TechTree.Tech t) {
      if (!this.canResearch(p)) {
         Msg.err(p, "Исследованиями управляют лидер и советники.");
         return "Исследованиями управляют лидер и советники.";
      }

      try {
         this.ctx.research.start(c, t);
         c.researchQueue().remove(t.id());
         Msg.ok(p, "Исследование «" + t.name() + "» начато.");
         p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5F, 1.6F);
         this.fireChanged(c);
         return null;
      } catch (Msg.Fail f) {
         Msg.err(p, f.getMessage());
         return f.getMessage();
      }
   }

   /**
    * Shift+клик: поставить в очередь t вместе со всем путём к ней (не изученные требования по цепочке, по порядку)
    * или убрать t из очереди (и то, что без неё не начать). Если сейчас ничего не исследуется — сразу начинается
    * первая доступная из очереди. Возвращает текст ошибки или null.
    */
   public String toggleQueue(Player p, Civilization c, TechTree.Tech t) {
      if (!this.canResearch(p)) {
         Msg.err(p, "Очередью исследований управляют лидер и советники.");
         return "Очередью исследований управляют лидер и советники.";
      }

      if (c.hasTech(t.id()) || t.id().equals(c.researching())) {
         String e = "«" + t.name() + "» уже изучена или исследуется.";
         Msg.err(p, e);
         return e;
      }

      List<String> q = c.researchQueue();
      if (q.contains(t.id())) {
         // убрать t и всё из очереди, что требует её (по цепочке) — без неё это не начать
         List<String> removed = new ArrayList<>();
         removed.add(t.id());
         boolean more = true;
         while (more) {
            more = false;
            for (String id : List.copyOf(q)) {
               TechTree.Tech o = this.ctx.research.tree().get(id);
               if (!removed.contains(id) && o != null && o.requires().stream().anyMatch(removed::contains)) {
                  removed.add(id);
                  more = true;
               }
            }
         }

         q.removeAll(removed);
         Msg.info(p, removed.size() == 1
            ? "«" + t.name() + "» убрана из очереди."
            : "Из очереди убраны: " + String.join(", ", removed.stream().map(this.ctx.research::name).toList()) + ".");
      } else {
         List<TechTree.Tech> path = this.ctx.research.pathTo(t, c);
         for (TechTree.Tech step : path) {
            String hard = this.ctx.research.hardBlocker(step, c);
            if (hard != null) {
               String e = "«" + step.name() + "»: " + hard + ".";
               Msg.err(p, e);
               return e;
            }
         }

         List<String> added = new ArrayList<>();
         for (TechTree.Tech step : path) {
            if (!q.contains(step.id())) {
               q.add(step.id());
               added.add(step.name());
            }
         }

         this.ctx.research.sortQueue(c);
         if (added.size() == 1) {
            Msg.ok(p, "«" + t.name() + "» поставлена в очередь (" + q.size() + ").");
         } else {
            Msg.ok(p, "В очередь — путь к «" + t.name() + "»: " + String.join(" → ", added) + " (в очереди " + q.size() + ").");
         }

         if (c.researching() == null) {
            this.startFromQueue(p, c);
         }
      }

      p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.3F, 1.6F);
      this.fireChanged(c);
      return null;
   }

   /** Ничего не исследуется — начать первую из очереди, которую можно начать (на остальное хватит очереди). */
   private void startFromQueue(Player p, Civilization c) {
      for (String id : List.copyOf(c.researchQueue())) {
         TechTree.Tech next = this.ctx.research.tree().get(id);
         if (next != null && this.ctx.research.blocker(next, c) == null) {
            try {
               this.ctx.research.start(c, next);
               c.researchQueue().remove(id);
               Msg.ok(p, "Исследование «" + next.name() + "» начато (первое в очереди).");
            } catch (Msg.Fail f) {
               Msg.info(p, "Первое в очереди не начато: " + f.getMessage());
            }

            return;
         }
      }
   }

   // ------------------------------------------------------------------ древо только с модом

   /** Окна исследований (древо, список, советы Управляющего) — только с клиентским модом «CivNext Tree»; без него изучения включаются командами. */
   public boolean guiAllowed(Player p) {
      return !this.ctx.plugin.getConfig().getBoolean("research.gui-requires-mod", true) || this.ctx.treeMod.has(p);
   }

   /** Вместо древа игроку без мода: что к чему, команды и текущее исследование. */
   public void blockedWindow(Player p, Civilization c) {
      dev.civnext.paper.gui.Screen s = new dev.civnext.paper.gui.Screen("§bТехнологии · " + c.name()).icon(org.bukkit.Material.ENCHANTING_TABLE);
      String link = this.ctx.treeMod.link();
      s.card(
         org.bukkit.Material.ENCHANTING_TABLE,
         "§bДрево технологий — только с модом",
         java.util.List.of(
            "§7Окно древа доступно с клиентским модом «CivNext Tree».",
            link == null ? "§7Ссылку на мод спросите у администратора." : "§7Мод: §f" + link,
            "§7Без мода изучения включаются командами — они ниже."
         )
      );
      TechTree.Tech cur = this.ctx.research.tree().get(c.researching());
      s.card(
         org.bukkit.Material.CLOCK,
         cur == null ? "§7Сейчас ничего не исследуется" : "§bИдёт: §f" + cur.name(),
         cur == null
            ? java.util.List.of("§7Начать: §f/civ research on <название>")
            : java.util.List.of(
               "§7Науки: §f" + dev.civnext.paper.civ.Msg.num(Math.round(c.researchProgress())) + " / " + dev.civnext.paper.civ.Msg.num(this.ctx.research.beakerCost(cur, c)),
               "§7До конца: §f" + this.ctx.research.eta(c)
            )
      );
      s.card(
         org.bukkit.Material.COMMAND_BLOCK,
         "§eКоманды",
         java.util.List.of(
            "§f/civ research available §7— что можно изучить (цены)",
            "§f/civ research on <название> §7— начать",
            "§f/civ research change <название> §7— сменить (деньги не вернутся)",
            "§f/civ research queue add <название> §7— в очередь",
            "§f/civ research progress §7— прогресс",
            "§f/civ research finished §7— изученное",
            "§7Начинают лидеры и советники цивилизации."
         )
      );
      s.button(org.bukkit.Material.BOOK, "§fЧто можно изучить", "§7Список в чате: название и цена", pl -> this.listAvailable(pl, c));
      s.button(org.bukkit.Material.KNOWLEDGE_BOOK, "§b? Технологии в вики", "§7Описание каждой технологии: что открывает и сколько стоит", pl -> this.ctx.wiki.open(pl, "sec:tech:0"));
      s.back("К цивилизации", pl -> this.ctx.screens.civ().overview(pl, c)).show(p);
   }

   /** В чат: технологии, доступные цивилизации прямо сейчас, с ценой. */
   public void listAvailable(Player p, Civilization c) {
      TechTree tr = this.ctx.research.tree();
      List<TechTree.Tech> list = new ArrayList<>(tr.availableFor(c.techs()));
      list.sort(java.util.Comparator.comparingInt(TechTree.Tech::era).thenComparing(TechTree.Tech::name));
      if (list.isEmpty()) {
         dev.civnext.paper.civ.Msg.info(p, "Сейчас нечего изучать (всё изучено или нужны другие технологии).");
         return;
      }

      p.sendMessage(net.kyori.adventure.text.Component.text("§6[Civ] §rМожно изучить (§f/civ research on <название>§r):"));
      for (TechTree.Tech t : list) {
         p.sendMessage(
            net.kyori.adventure.text.Component.text(
               "§7 • §f" + t.name() + " §8(" + tr.eraName(t.era()) + ") §7— §b" + dev.civnext.paper.civ.Msg.num(this.ctx.research.beakerCost(t, c)) + " науки§7, §6"
                  + dev.civnext.paper.civ.Msg.coins(this.ctx.research.coinCost(t, c))
            )
         );
      }
   }}
