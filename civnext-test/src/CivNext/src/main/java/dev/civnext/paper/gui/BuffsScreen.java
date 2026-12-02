package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.EffectEngine;
import dev.civnext.core.effects.Happiness;
import dev.civnext.core.effects.Stat;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.quest.QuestService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class BuffsScreen {
   private final CivContext ctx;
   private static final Stat[] SHOWN = new Stat[]{Stat.HAMMERS, Stat.BEAKERS, Stat.CULTURE, Stat.COINS, Stat.GROWTH};

   public BuffsScreen(CivContext ctx) {
      this.ctx = ctx;
   }

   private static Material icon(Stat s) {
      return switch (s) {
         case HAMMERS -> Material.ANVIL;
         case BEAKERS -> Material.BOOK;
         case CULTURE -> Material.PAINTING;
         case COINS -> Material.GOLD_NUGGET;
         case GROWTH -> Material.WHEAT;
         default -> Material.PAPER;
      };
   }

   public List<String> statLines(Town t, Stat st) {
      List<String> l = new ArrayList<>();
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      if (sn == null) {
         l.add("§7Показатели города ещё считаются — попробуйте через несколько секунд.");
         return l;
      }

      Civilization civ = this.ctx.civ.civOf(t);
      EffectEngine.Report rep = sn.report();
      double base = rep.base(st);
      if (base != 0.0) {
         l.add("§7Земли и база: §f" + Msg.num(base));
      }

      for (EffectEngine.Source src : rep.sources(st)) {
         boolean pct = src.effect() != null && src.effect().pct() != 0.0;
         l.add(
            "§a"
               + (src.amount() >= 0.0 ? "+" : "")
               + Msg.num(src.amount())
               + (pct ? "%" : "")
               + " §7— "
               + src.title()
               + (src.count() > 1 ? " ×" + src.count() : "")
         );
      }

      // выработка шахт и коттеджей считается отдельно от эффектов зданий — показываем её явно
      if (st == Stat.HAMMERS) {
         double mh = this.ctx.production.mineHammers(t);
         long mines = this.ctx.structures.values().stream().filter(s -> s.town().equalsIgnoreCase(t.name()) && s.def().id().equals("mine")).count();
         if (mines > 0) {
            l.add((mh > 0.0 ? "§a+" + Msg.num(mh) : "§c+0") + " §7— Шахты ×" + mines + (mh > 0.0 ? " (после счастья и строя)" : " — нет Склада с редстоуном, см. /t info mine"));
         }
      } else if (st == Stat.COINS) {
         double cc = this.ctx.production.cottageCoins(t);
         if (cc > 0.0) {
            l.add("§a+" + Msg.num(cc) + " §7— Коттеджи");
         }
      }

      for (QuestService.Active a : this.ctx.quests.activeBuffs(t, civ)) {
         if (a.buff().stat() == st) {
            l.add(
               "§b"
                  + (a.buff().pct() != 0.0 ? "+" + trim(a.buff().pct()) + "%" : "+" + trim(a.buff().add()))
                  + " §7— задание «"
                  + this.ctx.quests.all().get(a.quest()).name()
                  + "»"
            );
         }
      }

      if (st == Stat.HAPPINESS) {
         // несчастье: здания (шахты, лагерь и т.д.), число городов, жители, удалённость от столицы
         Happiness.Result h = sn.happy();
         l.add("§cНесчастье:");

         for (EffectEngine.Source src : rep.sources(Stat.UNHAPPINESS)) {
            l.add("§c+" + Msg.num(src.amount()) + " §7— " + src.title() + (src.count() > 1 ? " ×" + src.count() : ""));
         }

         if (h.civTowns() > 0.0) {
            l.add("§c+" + Msg.num(h.civTowns()) + " §7— города цивилизации");
         }

         if (h.residents() > 0.0) {
            l.add("§c+" + Msg.num(h.residents()) + " §7— жители города");
         }

         if (h.distance() > 0.0) {
            l.add("§c+" + Msg.num(h.distance()) + " §7— удалённость от столицы");
         }

         l.add("§7Итого: счастье §a" + Msg.num(h.happy()) + "§7, несчастье §c" + Msg.num(h.unhappy()));
         l.add("§6Счастье: " + Math.round(sn.happy().percent() * 100.0) + "% «" + sn.state().name() + "» → доходы ×" + trim(sn.state().rate()));
      } else {
         l.add("§7Счастье ×" + trim(sn.state().rate()) + ", строй «" + this.ctx.gov.of(civ).name() + "»");
         l.add("§6Итого: " + Msg.num(sn.perHour().getOrDefault(st, 0.0)) + " в час");
      }

      return l;
   }

   public void open(Player p, Town t) {
      if (t == null) {
         Ui.notice(p, "§eОткуда баффы", List.of("§7Нужен город: вступите в него или основайте свой."), null);
      } else {
         Civilization civ = this.ctx.civ.civOf(t);
         EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
         if (sn == null) {
            Ui.notice(p, "§eОткуда баффы", List.of("§7Показатели города ещё считаются — попробуйте через несколько секунд."), null);
         } else {
            EffectEngine.Report rep = sn.report();
            Government gv = this.ctx.gov.of(civ);
            Screen s = new Screen("§eОткуда баффы · " + t.name()).columns(1).width(420);
            CultureLevels.Level cl = t.cultureLevel(this.ctx.cultureLevels);
            List<String> head = new ArrayList<>();
            head.add(
               "§7Уровень культуры: §f"
                  + cl.level()
                  + "§7 · радиус границы: §f"
                  + cl.radiusChunks()
                  + " чанков§7 · чанков биомов учтено: §f"
                  + sn.scan().chunks().values().stream().mapToInt(Integer::intValue).sum()
            );
            if (!sn.scan().complete()) {
               head.add("§eКарта ещё подгружается: неизвестно чанков — " + sn.scan().missing() + " (доходы уточнятся сами).");
            }

            head.add("§7Счастье: §f" + Math.round(sn.happy().percent() * 100.0) + "% «" + sn.state().name() + "» §7→ доходы ×§f" + trim(sn.state().rate()));
            head.add(
               "§7Государственный строй: §f"
                  + gv.name()
                  + " §7(молотки ×"
                  + trim(gv.hammers())
                  + ", наука ×"
                  + trim(gv.beakers())
                  + ", культура ×"
                  + trim(gv.culture())
                  + ")"
            );
            s.card(Material.NETHER_STAR, "§eКак это работает", head);
            s.text("§8Итог в час = (земли + здания + задания) × счастье × строй. Рост культуры расширяет границу — больше биомов, больше дохода.");

            for (Stat st : SHOWN) {
               List<String> l = new ArrayList<>();
               double base = rep.base(st);
               if (base != 0.0) {
                  l.add("§7Земли и база: §f" + Msg.num(base));
               }

               for (EffectEngine.Source src : rep.sources(st)) {
                  boolean pct = src.effect() != null && src.effect().pct() != 0.0;
                  String amount = (src.amount() >= 0.0 ? "+" : "") + Msg.num(src.amount()) + (pct ? "%" : "");
                  l.add("§a" + amount + " §7— " + src.title() + (src.count() > 1 ? " ×" + src.count() : ""));
               }

               for (QuestService.Active a : this.ctx.quests.activeBuffs(t, civ)) {
                  if (a.buff().stat() == st) {
                     l.add(
                        "§b"
                           + (a.buff().pct() != 0.0 ? "+" + trim(a.buff().pct()) + "%" : "+" + trim(a.buff().add()))
                           + " §7— задание «"
                           + this.ctx.quests.all().get(a.quest()).name()
                           + "» ("
                           + this.ctx.quests.remaining(a)
                           + ")"
                     );
                  }
               }

               if (l.isEmpty()) {
                  l.add("§8Пока ничего не даёт — стройте здания с такими эффектами (совет — у Управляющего).");
               }

               double per = sn.perHour().getOrDefault(st, 0.0);
               l.add("§6Итого: " + Msg.num(per) + " в час");
               s.card(icon(st), "§f" + st.nameRu, l);
            }

            List<String> hl = new ArrayList<>();

            for (EffectEngine.Source src : rep.sources(Stat.HAPPINESS)) {
               hl.add("§a+" + Msg.num(src.amount()) + " §7— " + src.title() + (src.count() > 1 ? " ×" + src.count() : ""));
            }

            for (QuestService.Active a : this.ctx.quests.activeBuffs(t, civ)) {
               if (a.buff().stat() == Stat.HAPPINESS) {
                  hl.add("§b+" + trim(a.buff().add()) + " §7— задание «" + this.ctx.quests.all().get(a.quest()).name() + "»");
               }
            }

            if (hl.isEmpty()) {
               hl.add("§8Здания счастья: Монумент, Храм, Церковь, Собор, Арена, Театр.");
            }

            hl.add("§6Итого: " + Math.round(sn.happy().percent() * 100.0) + "%");
            s.card(Material.CAKE, "§fСчастье", hl);
            s.button(Material.KNOWLEDGE_BOOK, "§6Задания", "§7Баффы за задания.", x -> this.ctx.quests.open(x));
            this.ctx.wiki.help(s, "article/culture");
            s.back("К городу", x -> this.ctx.screens.town().open(x));
            s.show(p);
         }
      }
   }

   private static String trim(double d) {
      return d == Math.floor(d) ? String.valueOf((long)d) : String.format(Locale.ROOT, "%.2f", d);
   }
}
