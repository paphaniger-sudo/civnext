package dev.civnext.paper.npc;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TechTree;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Effect;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.BuildRules;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.gui.Screen;
import dev.civnext.paper.gui.Ui;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class StewardService {
   private final CivContext ctx;

   public StewardService(CivContext ctx) {
      this.ctx = ctx;
   }

   public StewardService.Terrain terrain(List<Town> towns) {
      double forest = 0.0;
      double plains = 0.0;
      double mountain = 0.0;
      double water = 0.0;
      double desert = 0.0;
      int total = 0;

      for (Town t : towns) {
         EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
         if (sn != null) {
            for (Entry<String, Integer> e : sn.scan().chunks().entrySet()) {
               String b = e.getKey();
               int n = e.getValue();
               total += n;
               if (b.contains("forest") || b.contains("taiga") || b.contains("jungle") || b.contains("grove") || b.contains("bamboo")) {
                  forest += n;
               } else if (b.contains("plains") || b.contains("meadow") || b.contains("savanna") || b.contains("sunflower")) {
                  plains += n;
               } else if (b.contains("peak")
                  || b.contains("mountain")
                  || b.contains("hills")
                  || b.contains("windswept")
                  || b.contains("stony")
                  || b.contains("slopes")) {
                  mountain += n;
               } else if (b.contains("ocean") || b.contains("river") || b.contains("beach") || b.contains("swamp") || b.contains("mangrove")) {
                  water += n;
               } else if (b.contains("desert") || b.contains("badlands") || b.contains("mesa")) {
                  desert += n;
               }
            }
         }
      }

      double d = Math.max(1, total);
      return new StewardService.Terrain(forest / d, plains / d, mountain / d, water / d, desert / d, total);
   }

   private double fit(String id, StewardService.Terrain tr) {
      double share = switch (id) {
         case "farm", "cottage", "pasture", "windmill", "granary", "rice_field", "plantation" -> tr.plains() + 0.4 * tr.forest();
         case "sawmill", "apiary", "beehive", "silkworm_farm" -> tr.forest();
         case "mine", "quarry", "stone_quarry", "ore_mine", "ore_washer", "trommel" -> tr.mountain() + 0.2 * tr.desert();
         case "fish_hatchery", "fishing_boat", "lighthouse", "shipyard", "trade_ship", "floating_gardens" -> tr.water();
         case "oil_rig" -> tr.desert() + 0.3 * tr.water();
         default -> -1.0;
      };
      return share < 0.0 ? 1.0 : 0.15 + 3.5 * share;
   }

   private StewardService.Needs needs(Civilization civ, List<Town> towns) {
      double happy = 0.0;
      int n = 0;

      for (Town t : towns) {
         happy += t.get(Town.Resource.HAPPINESS);
         n++;
      }

      happy = n == 0 ? 80.0 : happy / n;
      double mine = this.ctx.research.beakersPerHour(civ);
      double others = 0.0;
      int oc = 0;

      for (Civilization o : this.ctx.civ.civs.values()) {
         if (o != civ) {
            others += this.ctx.research.beakersPerHour(o);
            oc++;
         }
      }

      double avgOther = oc == 0 ? mine : others / oc;
      double sci = Math.max(0.8, Math.min(2.5, 1.0 + (avgOther - mine) / Math.max(50.0, avgOther) * 1.5));
      double hap = happy < 55.0 ? 2.8 : (happy < 70.0 ? 1.8 : (happy < 85.0 ? 1.0 : 0.5));
      double coins = civ.treasury() < 15000.0 ? 1.8 : (civ.treasury() < 60000.0 ? 1.2 : 0.9);
      return new StewardService.Needs(1.0, sci, 1.0, coins, hap, 0.8);
   }

   private double value(StructureDef d, Town t, Civilization civ, StewardService.Needs w, EffectsService.Snapshot sn, int civTowns, List<String> why) {
      double v = 0.0;
      List<String> parts = new ArrayList<>();

      for (Effect e : this.ctx.effects.catalog().of(d.id())) {
         if (!e.deferred() && e.stat() != null) {
            double units = 1.0;
            if (e.per() != null) {
               if (e.per().equals("residents")) {
                  units = Math.min(e.perMax() > 0.0 ? e.perMax() : 20.0, Math.max(1, t.residents().size()));
               } else if (!e.per().startsWith("chunks:")) {
                  if (e.per().equals("civ-towns")) {
                     units = civTowns;
                  } else if (!e.per().startsWith("town:") && !e.per().startsWith("struct:")) {
                     units = 1.0;
                  } else {
                     units = 1.0;
                  }
               } else {
                  units = 0.0;
                  String part = e.per().substring(7).toLowerCase(Locale.ROOT);
                  if (sn != null) {
                     for (Entry<String, Integer> c : sn.scan().chunks().entrySet()) {
                        if (c.getKey().contains(part)) {
                           units += c.getValue().intValue();
                        }
                     }
                  }

                  if (e.perMax() > 0.0) {
                     units = Math.min(units, e.perMax());
                  }
               }
            }
            double scale = switch (e.stat()) {
               case HAMMERS -> 1.0;
               case BEAKERS -> 1.2;
               case CULTURE -> 0.5;
               case COINS -> 0.4;
               case DAILY_COINS -> 0.04;
               case HAPPINESS -> 25.0;
               case UNHAPPINESS -> -25.0;
               case GROWTH -> 0.7;
               case RELIGION -> 0.6;
               case TECH_COST, TECH_COIN_COST -> -20.0;
               case CULTURE_NEED -> -5.0;
               case RESIDENT_UNHAPPINESS -> -3.0;
               case SCIENCE_COIN_COST -> -8.0;
               default -> 1.0;
            };
            double base = e.add() * units;
            if (e.pct() != 0.0) {
               Town.Resource res = switch (e.stat()) {
                  case HAMMERS -> Town.Resource.HAMMERS;
                  case BEAKERS -> Town.Resource.BEAKERS;
                  case CULTURE -> Town.Resource.CULTURE;
                  case COINS -> Town.Resource.COINS;
                  default -> null;
                  case GROWTH -> Town.Resource.GROWTH;
               };
               double hour = res == null ? 100.0 : Math.max(60.0, t.lastHour(res));
               base += e.pct() / 100.0 * hour * (e.stat().kind == Stat.Kind.MODIFIER ? 100 : 1);
               if (e.stat().kind == Stat.Kind.MODIFIER) {
                  base = e.pct();
               }
            }

            double part = base * scale * w.of(e.stat()) * (e.civ() ? Math.max(1, civTowns) : 1);
            v += part;
            if (part > 0.0 && parts.size() < 3) {
               parts.add(e.describe());
            }
         }
      }

      for (String p : parts) {
         why.add("§7" + p.replaceAll("§.", ""));
      }

      return v;
   }

   public List<StewardService.BuildAdvice> buildAdvice(Town t, Civilization civ, Resident viewer, int limit) {
      List<Town> towns = this.ctx.civ.townsOf(civ);
      StewardService.Terrain tr = this.terrain(towns);
      StewardService.Needs w = this.needs(civ, towns);
      EffectsService.Snapshot sn = this.ctx.effects.snapshot(t);
      List<StewardService.BuildAdvice> out = new ArrayList<>();

      for (StructureDef d : this.ctx.catalog.values()) {
         if (!BuildRules.NOT_BUILDABLE.contains(d.id())
            && !d.wonder()
            && !d.category().equals("national_wonder")
            && !d.category().equals("military")
            && !d.category().equals("special")) {
            String why = this.ctx.buildRules.blocker(d, t, civ, viewer, false);
            if (why == null || why.startsWith("строят мэр")) {
               List<String> reasons = new ArrayList<>();
               double v = this.value(d, t, civ, w, sn, towns.size(), reasons);
               if (!(v <= 0.0)) {
                  double f = this.fit(d.id(), tr);
                  CivContext.Stats st = this.ctx.stats(d.id());
                  double cost = st == null ? 5000.0 : st.cost();
                  double score = v * f * 100.0 / (cost / 1000.0 + 20.0);
                  if (f > 1.6) {
                     reasons.add("§aПодходит вашей земле (" + this.terrainWord(d.id(), tr) + ")");
                  } else if (f < 0.5) {
                     reasons.add("§8Мало подходящих биомов в культуре города");
                  }

                  reasons.add("§7Цена: §6" + Msg.coins(cost) + "§7, стройка ~" + Msg.num(st == null ? 0.0 : st.hammers()) + " молоточков");
                  out.add(new StewardService.BuildAdvice(d, score, reasons));
               }
            }
         }
      }

      out.sort(Comparator.comparingDouble(StewardService.BuildAdvice::score).reversed());
      return out.subList(0, Math.min(limit, out.size()));
   }

   private String terrainWord(String id, StewardService.Terrain tr) {
      return switch (id) {
         case "farm", "cottage", "pasture", "windmill", "granary", "rice_field", "plantation" -> "равнины " + Math.round(tr.plains() * 100.0) + "%";
         case "sawmill", "apiary", "beehive", "silkworm_farm" -> "леса " + Math.round(tr.forest() * 100.0) + "%";
         case "mine", "quarry", "stone_quarry", "ore_mine", "ore_washer", "trommel" -> "горы " + Math.round(tr.mountain() * 100.0) + "%";
         case "fish_hatchery", "fishing_boat", "lighthouse", "shipyard", "trade_ship", "floating_gardens" -> "вода " + Math.round(tr.water() * 100.0) + "%";
         default -> "рельеф";
      };
   }

   public List<StewardService.TechAdvice> techAdvice(Civilization civ, int limit) {
      TechTree tree = this.ctx.research.tree();
      List<Town> towns = this.ctx.civ.townsOf(civ);
      StewardService.Terrain tr = this.terrain(towns);
      StewardService.Needs w = this.needs(civ, towns);
      Map<String, List<String>> bld = new HashMap<>();

      for (StructureDef d : this.ctx.catalog.values()) {
         CivContext.Stats st = this.ctx.stats(d.id());
         if (st != null && !st.tech().isEmpty()) {
            TechTree.Tech tt = tree.find(st.tech());
            if (tt != null) {
               bld.computeIfAbsent(tt.id(), k -> new ArrayList<>()).add(d.id());
            }
         }
      }

      Map<String, Integer> leads = new HashMap<>();

      for (TechTree.Tech t : tree.all()) {
         for (String r : t.requires()) {
            leads.merge(r, 1, Integer::sum);
         }
      }

      int myEra = this.ctx.research.era(civ);
      int leader = this.ctx.research.leaderEra();
      List<StewardService.TechAdvice> out = new ArrayList<>();
      Town cap = this.ctx.civ.town(civ.capital());
      if (cap == null && !towns.isEmpty()) {
         cap = towns.get(0);
      }

      for (TechTree.Tech t : tree.availableFor(civ.techs())) {
         if (this.ctx.research.blocker(t, civ) == null) {
            double score = 4.0;
            List<String> why = new ArrayList<>();
            double bv = 0.0;
            List<String> names = new ArrayList<>();

            for (String id : bld.getOrDefault(t.id(), List.of())) {
               StructureDef d = this.ctx.catalog.get(id);
               if (d != null) {
                  boolean has = this.ctx
                     .structures
                     .values()
                     .stream()
                     .anyMatch(s -> s.def().id().equals(id) && towns.stream().anyMatch(x -> x.name().equalsIgnoreCase(s.town())));
                  if (!has || this.ctx.stats(id) == null || this.ctx.stats(id).limit() <= 0) {
                     double val = cap == null ? 10.0 : this.value(d, cap, civ, w, this.ctx.effects.snapshot(cap), towns.size(), new ArrayList<>());
                     double f = this.fit(id, tr);
                     bv += Math.max(0.0, val) * Math.min(f, 2.0) / 10.0;
                     names.add(d.nameRu());
                  }
               }
            }

            if (!names.isEmpty()) {
               why.add("§7Откроет: §e" + String.join(", ", names.subList(0, Math.min(3, names.size()))));
            }

            score += Math.min(60.0, bv);
            int lead = leads.getOrDefault(t.id(), 0);
            if (lead > 0) {
               score += lead * 1.5;
               why.add("§7Ведёт к ещё §f" + lead + "§7 технологиям");
            }

            if (t.wonder()) {
               score *= civ.treasury() > 200000.0 ? 0.9 : 0.35;
               why.add("§6Чудо света — сильный бонус, но дорого");
            }

            if (myEra < leader) {
               score += t.era() <= myEra + 1 ? 4.0 : 0.0;
               if (t.era() <= myEra + 1) {
                  why.add("§aДогоняет лидера: дешевле на «отставании»");
               }
            }

            double cost = this.ctx.research.coinCost(t, civ);
            boolean afford = civ.treasury() >= cost;
            if (!afford) {
               score *= 0.35;
               why.add("§cНе хватает монет: нужно §6" + Msg.coins(cost) + "§c, в казне " + Msg.coins(civ.treasury()));
            }

            out.add(new StewardService.TechAdvice(t, score, why, afford));
         }
      }

      out.sort(Comparator.comparingDouble(StewardService.TechAdvice::score).reversed());
      return out.subList(0, Math.min(limit, out.size()));
   }

   public void open(Player p) {
      Resident r = this.ctx.civ.resident(p);
      Civilization civ = this.ctx.civ.civOf(r);
      if (civ == null) {
         new Screen("§bУправляющий")
            .columns(1)
            .width(340)
            .card(
               Material.VILLAGER_SPAWN_EGG,
               "§bУправляющий Капитолия",
               "§7Я помогаю цивилизациям: разбираю землю, науку и соседей и говорю, что изучать и где строить.",
               "§7Вы пока не состоите в цивилизации — вступите в провинцию или основайте свою."
            )
            .back("К книге", x -> this.ctx.screens.hub().open(x))
            .show(p);
      } else {
         List<Town> towns = this.ctx.civ.townsOf(civ);
         StewardService.Terrain tr = this.terrain(towns);
         StewardService.Needs w = this.needs(civ, towns);
         boolean can = Roles.can(this.ctx.civ.roles(r), Roles.Action.CIV_RESEARCH);
         int era = this.ctx.research.era(civ);
         int leader = this.ctx.research.leaderEra();
         double happy = 0.0;

         for (Town t : towns) {
            happy += t.get(Town.Resource.HAPPINESS);
         }

         happy = towns.isEmpty() ? 0.0 : happy / towns.size();
         double sci = this.ctx.research.beakersPerHour(civ);
         Screen s = new Screen("§bУправляющий · " + civ.name()).columns(1).width(400);
         List<String> pos = new ArrayList<>();
         pos.add(
            "§7Эра: §f"
               + this.ctx.research.tree().eraName(era)
               + " §7(лидер мира: §f"
               + this.ctx.research.tree().eraName(leader)
               + "§7)"
               + (era + 1 < leader ? " §c— вы отстаёте на " + (leader - era) + " эры" : (era < leader ? " §e— чуть позади" : " §a— вы впереди или наравне"))
         );
         pos.add(
            "§7Наука: §b"
               + Msg.num(sci)
               + "/ч§7 · казна: §6"
               + Msg.coins(civ.treasury())
               + "§7 · городов: §f"
               + towns.size()
               + "§7 · счастье в среднем: "
               + (happy < 60.0 ? "§c" : (happy < 80.0 ? "§e" : "§a"))
               + Math.round(happy)
               + "%"
         );
         pos.add(
            "§7Земли: §aлеса "
               + Math.round(tr.forest() * 100.0)
               + "%§7, §aравнины "
               + Math.round(tr.plains() * 100.0)
               + "%§7, §7горы "
               + Math.round(tr.mountain() * 100.0)
               + "%§7, §9вода "
               + Math.round(tr.water() * 100.0)
               + "%§7, §eпустыни "
               + Math.round(tr.desert() * 100.0)
               + "%"
         );
         s.card(Material.VILLAGER_SPAWN_EGG, "§bОбзор положения", pos);
         List<Civilization> others = new ArrayList<>(this.ctx.civ.civs.values());
         others.remove(civ);
         others.sort(Comparator.comparingInt(o -> -o.techs().size()));
         if (!others.isEmpty()) {
            List<String> l = new ArrayList<>();

            for (int i = 0; i < Math.min(3, others.size()); i++) {
               Civilization o = others.get(i);
               l.add(
                  "§d"
                     + o.name()
                     + "§7: технологий §f"
                     + o.techs().size()
                     + "§7 (у вас §f"
                     + civ.techs().size()
                     + "§7), городов §f"
                     + this.ctx.civ.townsOf(o).size()
                     + ", наука §b"
                     + Msg.num(this.ctx.research.beakersPerHour(o))
                     + "/ч"
               );
            }

            s.card(Material.FILLED_MAP, "§dСоседи и соперники", l);
         }

         List<String> plan = new ArrayList<>();
         int n = 1;
         if (happy < 70.0) {
            plan.add(
               "§e" + n++ + ". Счастье " + Math.round(happy) + "% — это главное: оно множит ВСЕ доходы. Стройте Монумент, Храм/Церковь/Собор, Театр, Арену."
            );
         }

         if (sci < 100 * Math.max(1, towns.size()) && !towns.isEmpty()) {
            plan.add("§e" + n++ + ". Мало науки: Библиотека → Школа → Университет в каждом городе — от науки зависят технологии.");
         }

         if (civ.treasury() < 20000.0) {
            plan.add(
               "§e" + n++ + ". Казна пуста: Рынок и Банк, налоги (§f/civ set taxes§7), коттеджи/шахты — и не забывайте вкладывать в казну (§f/civ deposit§7)."
            );
         }

         if (era + 1 < leader) {
            plan.add("§e" + n++ + ". Догоняйте лидера: технологии для отстающих на 2+ эры дешевле на 10% за каждую эру — выбирайте дешёвые из «Что изучить».");
         }

         if (towns.size() < 3) {
            plan.add(
               "§e" + n++ + ". Расширяйтесь: 3 города дают бонус счастья цивилизации (задание «Союз городов»); новый город лучше ставить на другом биоме."
            );
         }

         if (plan.isEmpty()) {
            plan.add("§a" + n++ + ". Экономика стабильна: тянитесь к чудесам света (Пирамида, Библиотека, Колосс…) и новым эрам.");
         }

         plan.add("§7" + n + ". Выполняйте задания — они дают баффы (кнопка ниже).");
         s.card(Material.WRITABLE_BOOK, "§aСтратегия на ближайшие часы", plan);
         s.header("§bЧто изучать");
         List<StewardService.TechAdvice> techs = this.techAdvice(civ, 3);
         if (techs.isEmpty()) {
            s.text("§7Сейчас нечего рекомендовать: доступные технологии заблокированы или всё изучено.");
         }

         for (StewardService.TechAdvice a : techs) {
            List<String> l = new ArrayList<>(a.why());
            l.add(
               "§7Цена: §6"
                  + Msg.coins(this.ctx.research.coinCost(a.tech(), civ))
                  + "§7 + §b"
                  + Msg.num(this.ctx.research.beakerCost(a.tech(), civ))
                  + " науки"
            );
            s.card(a.tech().wonder() ? Material.NETHER_STAR : Material.ENCHANTED_BOOK, (a.affordable() ? "§b" : "§8") + a.tech().name(), l);
            if (can && a.affordable() && this.ctx.researchActions.guiAllowed(p)) {
               s.button(
                  Material.LIME_DYE,
                  "§aИсследовать «" + a.tech().name() + "»",
                  "§7Спишет цену из казны.",
                  x -> Ui.confirm(
                     x,
                     "§bИсследовать «" + a.tech().name() + "»?",
                     List.of("§7Цена: §6" + Msg.coins(this.ctx.research.coinCost(a.tech(), civ))),
                     "Начать",
                     y -> {
                        this.ctx.research.start(civ, a.tech());
                        this.open(y);
                     }
                  )
               );
            }
         }

         s.header("§aГде и что строить");
         int shown = 0;

         for (Town t : towns) {
            if (shown++ >= 4) {
               break;
            }

            List<StewardService.BuildAdvice> adv = this.buildAdvice(t, civ, r, 2);
            List<String> l = new ArrayList<>();
            if (adv.isEmpty()) {
               l.add("§7Пока нечего советовать — постройте базу или изучите новые технологии.");
            }

            for (StewardService.BuildAdvice a : adv) {
               l.add("§e▸ " + a.def().nameRu());

               for (String why : a.why().subList(0, Math.min(2, a.why().size()))) {
                  l.add("   " + why);
               }
            }

            s.card(t.equals(this.ctx.civ.townOf(r)) ? Material.BEACON : Material.BRICKS, "§b" + t.name(), l);
            s.button(
               Material.CRAFTING_TABLE,
               "§aСтроить в «" + t.name() + "»",
               "§7Откроется каталог построек.",
               x -> this.ctx.screens.catalog().open(x, t, "all", y -> this.open(y))
            );
         }

         String tr2 = this.ctx.quests.tracker(p);
         s.header("§6Задания");
         s.text(tr2 == null ? "§7Все доступные задания выполнены — так держать!" : "§7Сейчас: " + tr2);
         s.button(Material.KNOWLEDGE_BOOK, "§6Все задания", "§7Прогресс и награды-баффы.", x -> this.ctx.quests.open(x));
         s.button(
            Material.NETHER_STAR,
            "§eОткуда баффы",
            "§7Из чего складываются доходы вашего города.",
            x -> this.ctx.buffs.open(x, this.ctx.civ.townOf(this.ctx.civ.resident(x)))
         );
         s.button(Material.ENCHANTING_TABLE, "§bДерево технологий", "§7Все технологии по эрам (/civ research).", x -> x.performCommand("civ research"));
         s.back("К Капитолию", x -> this.ctx.screens.civ().open(x));
         s.show(p);
      }
   }

   public record BuildAdvice(StructureDef def, double score, List<String> why) {
   }

   private record Needs(double hammers, double beakers, double culture, double coins, double happiness, double growth) {
      double of(Stat s) {
         return switch (s) {
            case HAMMERS -> this.hammers;
            case BEAKERS -> this.beakers;
            case CULTURE -> this.culture;
            case COINS, DAILY_COINS -> this.coins;
            case HAPPINESS, UNHAPPINESS -> this.happiness;
            case GROWTH -> this.growth;
            case RELIGION -> 0.6;
            default -> 1.0;
         };
      }
   }

   public record TechAdvice(TechTree.Tech tech, double score, List<String> why, boolean affordable) {
   }

   public record Terrain(double forest, double plains, double mountain, double water, double desert, int chunks) {
   }
}
