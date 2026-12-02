package dev.civnext.paper.gui;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.item.Ingredient;
import dev.civnext.core.item.ItemCatalog;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.item.Recipe;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.mob.MobService;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/**
 * Книга рецептов: окно-сундук с настоящими предметами (видны текстуры, названия и подсказки, как в игре), работает у
 * любого клиента без модов и ресурспака. Рецепт нарисован как верстак: сетка 3×3 → результат; ячейки, где «подойдёт любой
 * из…», сменяют предметы по очереди; клик по ингредиенту открывает его рецепт, «Назад» возвращает.
 *
 * <pre>
 *  ряд 1:  .  [ингр][ингр][ингр] .  [исслед.] .  [откуда]
 *  ряд 2:  .  [ингр][ингр][ингр] →  [РЕЗУЛЬТАТ] . [итого]
 *  ряд 3:  .  [ингр][ингр][ингр] .  [вариант]  .  [где используется]
 * </pre>
 */
public final class RecipeBookMenu extends Menu {
   private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
   private static final int ARROW = 22;
   private static final int RESULT = 23;
   private static final int TECH = 14;
   private static final int VARIANT = 32;
   private static final int TOTALS = 25;
   private static final int SOURCES = 16;
   private static final int USAGES = 34;
   private static final int PAGE = 45;
   private final CivContext ctx;
   private final Player viewer;
   private final Deque<View> history = new ArrayDeque<>();
   private final List<Cycle> cycles = new ArrayList<>();
   private View current;
   private BukkitTask animation;

   /** Ячейка с несколькими подходящими предметами: показываем их по очереди. */
   private record Cycle(int slot, List<ItemStack> options) {
   }

   public record View(String kind, String key, int page) {
   }

   public RecipeBookMenu(CivContext ctx, Player viewer) {
      this(ctx, viewer, new View("main", null, 0));
   }

   public RecipeBookMenu(CivContext ctx, Player viewer, View start) {
      super(6, "Книга рецептов CivNext");
      this.ctx = ctx;
      this.viewer = viewer;
      this.show(start, false);
   }

   /** Открыть книгу сразу на рецепте предмета. */
   public static void openRecipe(CivContext ctx, Player p, ItemDef d) {
      new RecipeBookMenu(ctx, p, new View("recipe", d.id(), 0));
   }

   private ItemCatalog cat() {
      return this.ctx.items.catalog();
   }

   private void go(View v) {
      this.show(v, true);
   }

   private void show(View v, boolean remember) {
      if (remember && this.current != null) {
         this.history.push(this.current);
      }

      this.current = v;
      this.clear();
      this.cycles.clear();
      for (int s = 0; s < 54; s++) {
         this.getInventory().setItem(s, dark());
      }

      switch (v.kind()) {
         case "category" -> this.renderList(this.cat().inCategory(v.key()), this.cat().category(v.key()).name(), v);
         case "usages" -> this.renderList(this.cat().usages(v.key()), "Где используется «" + this.cat().get(v.key()).name() + "»", v);
         case "search" -> this.renderList(this.cat().all().stream().filter(d -> matches(d, v.key())).toList(), "Поиск: «" + v.key() + "»", v);
         case "recipe" -> this.renderRecipe(this.cat().get(v.key()), v.page());
         default -> this.renderMain();
      }

      if (this.viewer.getOpenInventory().getTopInventory() != this.getInventory()) {
         this.open(this.viewer);
      }

      this.animate();
   }

   private static boolean matches(ItemDef d, String q) {
      String s = q.toLowerCase(Locale.ROOT);
      return d.name().toLowerCase(Locale.ROOT).contains(s) || d.id().contains(s);
   }

   private void back() {
      if (this.history.isEmpty()) {
         this.show(new View("main", null, 0), false);
      } else {
         this.show(this.history.pop(), false);
      }
   }

   // ------------------------------------------------------------------ анимация ячеек «любой из…»

   private void animate() {
      if (this.animation != null) {
         this.animation.cancel();
         this.animation = null;
      }

      if (this.cycles.isEmpty()) {
         return;
      }

      int[] tick = {0};
      this.animation = Bukkit.getScheduler().runTaskTimer(this.ctx.plugin, () -> {
         if (this.viewer.getOpenInventory().getTopInventory() != this.getInventory()) {
            if (this.animation != null) {
               this.animation.cancel();
            }

            return;
         }

         tick[0]++;
         for (Cycle c : this.cycles) {
            this.getInventory().setItem(c.slot(), c.options().get(tick[0] % c.options().size()));
         }
      }, 20L, 20L);
   }

   // ------------------------------------------------------------------ оформление

   private static ItemStack dark() {
      ItemStack st = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
      st.editMeta(m -> m.setHideTooltip(true));
      return st;
   }

   private static ItemStack cell() {
      ItemStack st = new ItemStack(Material.LIGHT_GRAY_STAINED_GLASS_PANE);
      st.editMeta(m -> m.setHideTooltip(true));
      return st;
   }

   private static ItemStack named(Material m, String name, String... lore) {
      return Icons.of(m, name, lore);
   }

   private static String tierColor(ItemDef d) {
      if ("special".equals(d.category())) {
         return "§6";
      }

      return switch (d.tier()) {
         case 1 -> "§a";
         case 2 -> "§b";
         case 3 -> "§d";
         case 4 -> "§6";
         default -> "§f";
      };
   }

   private void navigation(boolean withBack) {
      if (withBack) {
         this.set(45, named(Material.ARROW, "§e← Назад", "§7К предыдущему экрану"), e -> this.back());
      }

      this.set(49, named(Material.BOOKSHELF, "§eК категориям", "§7Все предметы CivNext по разделам"), e -> this.go(new View("main", null, 0)));
      this.set(53, named(Material.BARRIER, "§cЗакрыть"), e -> this.viewer.closeInventory());
   }

   // ------------------------------------------------------------------ главная

   private void renderMain() {
      this.set(
         4,
         named(
            Material.KNOWLEDGE_BOOK,
            "§6Книга рецептов CivNext",
            "§7Предметы CivNext крафтятся в обычном верстаке.",
            "",
            "§eКак пользоваться:",
            "§f• выберите раздел → предмет;",
            "§f• клик по предмету — его рецепт;",
            "§f• клик по ингредиенту — как его сделать;",
            "§f• «Назад» возвращает по цепочке.",
            "",
            "§7Снаряжение Т2–Т4 требует исследований цивилизации."
         )
      );
      int i = 0;
      for (ItemCatalog.Category c : this.cat().categories()) {
         List<ItemDef> list = this.cat().inCategory(c.key());
         if (list.isEmpty() || i >= 28) {
            continue;
         }

         long craftable = list.stream().filter(ItemDef::craftable).count();
         Material icon = Material.matchMaterial(c.icon());
         int slot = 10 + (i / 7) * 9 + i % 7;
         this.set(
            slot,
            named(icon == null ? Material.BOOK : icon, "§e" + c.name(), "§7Предметов: §f" + list.size(), "§7Можно сделать: §f" + craftable, "", "§e▶ Клик — открыть"),
            e -> this.go(new View("category", c.key(), 0))
         );
         i++;
      }

      this.set(
         47,
         named(Material.COMPASS, "§bПоиск по названию", "§7Введите часть названия — покажем подходящие предметы", "", "§e▶ Клик — искать"),
         e -> {
            this.viewer.closeInventory();
            Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.input(this.viewer, "§6Поиск рецепта", List.of(), "Часть названия", "", 30, (pl, q) -> {
               if (q.isBlank()) {
                  new RecipeBookMenu(this.ctx, pl);
               } else {
                  new RecipeBookMenu(this.ctx, pl, new View("search", q.trim(), 0));
               }
            }));
         }
      );
      this.set(45, named(Material.ARROW, "§e← К книге CivNext", "§7Профиль, город, постройки, вики"), e -> this.viewer.performCommand("res"));
      this.set(53, named(Material.BARRIER, "§cЗакрыть"), e -> this.viewer.closeInventory());
   }

   // ------------------------------------------------------------------ списки

   private void renderList(List<ItemDef> list, String title, View v) {
      int pages = Math.max(1, (list.size() + PAGE - 1) / PAGE);
      int page = Math.min(v.page(), pages - 1);
      for (int i = 0; i < PAGE && page * PAGE + i < list.size(); i++) {
         ItemDef d = list.get(page * PAGE + i);
         this.set(i, this.listItem(d), e -> this.go(new View("recipe", d.id(), 0)));
      }

      if (list.isEmpty()) {
         this.set(22, named(Material.BARRIER, "§7Ничего не найдено", "§7Попробуйте другое слово"));
      }

      for (int s = 45; s < 54; s++) {
         this.getInventory().setItem(s, dark());
      }

      this.navigation(true);
      this.set(49, named(Material.PAPER, "§f" + title, "§7Страница §f" + (page + 1) + "§7 из §f" + pages, "§7Предметов: §f" + list.size(), "", "§e▶ Клик — к категориям"), e -> this.go(new View("main", null, 0)));
      if (page > 0) {
         this.set(47, named(Material.SPECTRAL_ARROW, "§f← Предыдущая страница"), e -> this.show(new View(v.kind(), v.key(), v.page() - 1), false));
      }

      if (page + 1 < pages) {
         this.set(51, named(Material.SPECTRAL_ARROW, "§fСледующая страница →"), e -> this.show(new View(v.kind(), v.key(), v.page() + 1), false));
      }
   }

   private ItemStack listItem(ItemDef d) {
      List<Component> extra = new ArrayList<>();
      extra.add(Component.empty());
      if (d.craftable()) {
         Recipe r = d.recipes().get(0);
         extra.add(line("§7Нужно:"));
         int shown = 0;
         for (Map.Entry<Ingredient, Integer> e : counts(r).entrySet()) {
            if (shown++ >= 4) {
               extra.add(line("§8  …и другое"));
               break;
            }

            extra.add(line("§f  " + e.getValue() + " × ").append(this.label(e.getKey())));
         }

         extra.add(Component.empty());
         extra.add(line("§e▶ Клик — рецепт на верстаке"));
      } else {
         extra.add(line("§8Не крафтится — добывается в игре"));
         extra.add(Component.empty());
         extra.add(line("§e▶ Клик — откуда взять"));
      }

      return addLore(this.ctx.items.create(d, Math.max(1, d.amount()), null), extra);
   }

   private static Component line(String legacy) {
      return Ui.c(legacy).decoration(TextDecoration.ITALIC, false);
   }

   private static ItemStack addLore(ItemStack base, List<Component> extra) {
      ItemStack st = base.clone();
      st.editMeta(meta -> {
         List<Component> l = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
         l.addAll(extra);
         meta.lore(l);
      });
      return st;
   }

   // ------------------------------------------------------------------ рецепт

   private static Map<Ingredient, Integer> counts(Recipe r) {
      Map<Ingredient, Integer> out = new LinkedHashMap<>();
      for (Ingredient i : r.ingredients()) {
         out.merge(i, 1, Integer::sum);
      }

      return out;
   }

   private void renderRecipe(ItemDef d, int index) {
      for (int s : GRID) {
         this.getInventory().setItem(s, cell());
      }

      this.set(RESULT, Menu.withLore(this.ctx.items.create(d, Math.max(1, d.amount()), null), "", "§7← Это получится"));
      this.set(ARROW, named(Material.ARROW, "§a→ Верстак", "§7Выложите ингредиенты в обычный верстак", "§7так, как показано слева."));
      this.set(4, named(Material.KNOWLEDGE_BOOK, tierColor(d) + d.name(), "§7" + this.cat().category(d.category()).name()), e -> this.go(new View("main", null, 0)));
      List<String> sources = this.sources(d);
      if (!sources.isEmpty()) {
         List<String> lore = new ArrayList<>(sources);
         this.set(SOURCES, named(Material.ZOMBIE_HEAD, "§cПадает с мобов", lore.toArray(String[]::new)));
      }

      if (!this.cat().usages(d.id()).isEmpty()) {
         this.set(
            USAGES,
            named(Material.HOPPER, "§dГде используется", "§7Предметы, в рецептах которых он есть: §f" + this.cat().usages(d.id()).size(), "", "§e▶ Клик — показать"),
            e -> this.go(new View("usages", d.id(), 0))
         );
      }

      if (!d.craftable()) {
         this.set(
            20,
            named(Material.BARRIER, "§cНе крафтится", "§7Этот предмет добывается в игре:", "§7лагерь, рыбалка, руда, мобы, боссы…", sources.isEmpty() ? "" : "§7Мобы — справа вверху.")
         );
         this.navigation(true);
         return;
      }

      int at = Math.min(index, d.recipes().size() - 1);
      Recipe r = d.recipes().get(at);
      boolean shaped = r instanceof Recipe.Shaped;
      if (r instanceof Recipe.Shaped s) {
         for (int y = 0; y < s.height(); y++) {
            for (int x = 0; x < s.width(); x++) {
               Ingredient ing = s.at(x, y);
               if (ing != null) {
                  this.placeIngredient(GRID[y * 3 + x], ing, d, at);
               }
            }
         }
      } else {
         List<Ingredient> ings = r.ingredients();
         for (int i = 0; i < ings.size() && i < 9; i++) {
            this.placeIngredient(GRID[i], ings.get(i), d, at);
         }
      }

      this.set(
         ARROW,
         named(
            Material.ARROW,
            "§a→ Верстак",
            shaped ? "§7Фигурный рецепт: ячейки строго как слева" : "§7Бесформенный рецепт: порядок ячеек любой",
            shaped ? "§7(можно зеркально)" : ""
         )
      );
      // итого
      List<Component> total = new ArrayList<>();
      for (Map.Entry<Ingredient, Integer> e : counts(r).entrySet()) {
         total.add(line("§f" + e.getValue() + " × ").append(this.label(e.getKey())));
      }

      this.set(TOTALS, addLore(named(Material.PAPER, "§eВсего нужно"), total));
      // исследования
      if (!d.techs().isEmpty()) {
         Civilization civ = this.ctx.civ.civOf(this.ctx.civ.resident(this.viewer));
         List<String> lore = new ArrayList<>();
         boolean all = civ != null;
         for (String t : d.techs()) {
            boolean has = civ != null && civ.hasTech(t);
            all &= has;
            lore.add((has ? "§a✔ " : "§c✘ ") + "§f" + this.ctx.research.name(t));
         }

         lore.add("");
         lore.add(civ == null ? "§7Исследования ведёт цивилизация." : (all ? "§aВаша цивилизация уже изучила — можно делать." : (d.craftWithoutTech() ? "§eБез исследования крафтится, но слабее." : "§cБез исследования не скрафтить.")));
         this.set(TECH, named(Material.ENCHANTING_TABLE, "§bНужно исследование", lore.toArray(String[]::new)));
      }

      if (d.recipes().size() > 1) {
         int next = (at + 1) % d.recipes().size();
         this.set(
            VARIANT,
            named(Material.COMPARATOR, "§bРецепт " + (at + 1) + " из " + d.recipes().size(), "§7Есть и другие способы сделать этот предмет", "", "§e▶ Клик — следующий"),
            e -> this.show(new View("recipe", d.id(), next), false)
         );
      }

      this.navigation(true);
   }

   private void placeIngredient(int slot, Ingredient ing, ItemDef parent, int index) {
      if (ing.isCustom()) {
         ItemDef sub = this.cat().get(ing.customId());
         ItemStack st = Menu.withLore(
            this.ctx.items.create(sub, 1, null),
            "",
            sub.craftable() ? "§e▶ Клик — как это сделать" : "§e▶ Клик — откуда взять"
         );
         this.set(slot, st, e -> this.go(new View("recipe", sub.id(), 0)));
         return;
      }

      List<Material> mats = new ArrayList<>();
      for (String m : ing.materialList()) {
         Material mat = Material.matchMaterial(m);
         if (mat != null && mat.isItem()) {
            mats.add(mat);
         }
      }

      if (mats.isEmpty()) {
         return;
      }

      List<ItemStack> options = new ArrayList<>();
      for (Material mat : mats) {
         ItemStack st = new ItemStack(mat);
         if (mats.size() > 1) {
            st.editMeta(meta -> {
               List<Component> lore = new ArrayList<>();
               lore.add(Component.text("Подойдёт любой из " + mats.size() + ":", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
               for (Material mx : mats) {
                  lore.add(Component.text("• ", NamedTextColor.GRAY).append(Component.translatable(mx.translationKey())).decoration(TextDecoration.ITALIC, false));
               }

               meta.lore(lore);
               meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            });
         }

         options.add(st);
      }

      this.set(slot, options.get(0));
      if (options.size() > 1) {
         this.cycles.add(new Cycle(slot, options));
      }
   }

   /** Мобы, с которых падает предмет (из mobs.yml): «Rat 4,5%». */
   private List<String> sources(ItemDef d) {
      List<String> out = new ArrayList<>();
      int more = 0;
      for (MobService.MobDef m : this.ctx.mobs.all().values()) {
         for (MobService.Drop dr : m.drops()) {
            if (d.id().equals(dr.item())) {
               if (out.size() < 8) {
                  out.add("§f" + m.name().replaceAll("§.", "") + " §8" + Msg.num(Math.round(dr.chance() * 1000.0) / 10.0) + "%");
               } else {
                  more++;
               }
            }
         }
      }

      if (more > 0) {
         out.add("§8…и ещё " + more);
      }

      return out;
   }

   /** Название ингредиента: предмет CivNext — цветным именем, ванильный — на языке клиента (translatable). */
   private Component label(Ingredient ing) {
      if (ing.isCustom()) {
         ItemDef d = this.cat().get(ing.customId());
         return line(tierColor(d) + d.name());
      }

      List<Material> mats = new ArrayList<>();
      for (String m : ing.materialList()) {
         Material mat = Material.matchMaterial(m);
         if (mat != null) {
            mats.add(mat);
         }
      }

      if (mats.size() == 1) {
         return Component.translatable(mats.get(0).translationKey()).decoration(TextDecoration.ITALIC, false);
      }

      Component out = line("§fлюбой: ");
      for (int i = 0; i < mats.size(); i++) {
         out = out.append(Component.translatable(mats.get(i).translationKey()).decoration(TextDecoration.ITALIC, false));
         if (i + 1 < mats.size()) {
            out = out.append(line("§7 / "));
         }
      }

      return out;
   }
}