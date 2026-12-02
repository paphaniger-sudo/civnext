package dev.civnext.paper.item;

import dev.civnext.core.item.Ingredient;
import dev.civnext.core.item.ItemCatalog;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.item.Slot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.attribute.AttributeModifier.Operation;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.RecipeChoice.MaterialChoice;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class ItemRegistry {
   private final JavaPlugin plugin;
   private final ItemCatalog catalog;
   private final NamespacedKey keyId;
   private final NamespacedKey keyTag;
   private final double speedPerTier;
   /** Броня Души (Т5 по счёту) даёт скорость как лёгкий сет Т4. */
   private static final int SOUL_TIER = 4;
   private final double healthPerTier;
   private final Set<Material> removedVanilla = new HashSet<>();

   public ItemRegistry(JavaPlugin plugin, ItemCatalog catalog) {
      this.plugin = plugin;
      this.catalog = catalog;
      this.keyId = new NamespacedKey(plugin, "item");
      this.keyTag = new NamespacedKey(plugin, "tag");
      FileConfiguration cfg = plugin.getConfig();
      this.speedPerTier = cfg.getDouble("armor.speed-per-tier-percent", 1.25) / 100.0;
      this.healthPerTier = cfg.getDouble("armor.heavy-health-per-tier", 0.5);

      for (String m : catalog.removedVanillaRecipes()) {
         Material mat = Material.matchMaterial(m);
         if (mat != null) {
            this.removedVanilla.add(mat);
         }
      }
   }

   public ItemCatalog catalog() {
      return this.catalog;
   }

   public boolean isRemovedVanilla(Material m) {
      return this.removedVanilla.contains(m);
   }

   public ItemDef defOf(ItemStack st) {
      if (st != null && !st.getType().isAir() && st.hasItemMeta()) {
         String id = (String)st.getItemMeta().getPersistentDataContainer().get(this.keyId, PersistentDataType.STRING);
         return this.catalog.get(id);
      } else {
         return null;
      }
   }

   public String tagOf(ItemStack st) {
      return st != null && st.hasItemMeta() ? (String)st.getItemMeta().getPersistentDataContainer().get(this.keyTag, PersistentDataType.STRING) : null;
   }

   public Slot slotOf(ItemStack st) {
      if (st != null && !st.getType().isAir()) {
         ItemDef d = this.defOf(st);
         return new Slot(d == null ? null : d.id(), st.getType().name(), d == null ? null : this.tagOf(st));
      } else {
         return null;
      }
   }

   public ItemStack create(String id, int amount) {
      ItemDef d = this.catalog.get(id);
      if (d == null) {
         throw new IllegalArgumentException("Нет предмета " + id);
      } else {
         return this.create(d, amount, null);
      }
   }

   public ItemStack create(ItemDef d, int amount, String tag) {
      Material mat = this.material(d);
      if (d.vanillaResult()) {
         return new ItemStack(mat, amount);
      }

      ItemStack st = new ItemStack(mat, amount);
      st.editMeta(meta -> {
         meta.getPersistentDataContainer().set(this.keyId, PersistentDataType.STRING, d.id());
         if (tag != null) {
            meta.getPersistentDataContainer().set(this.keyTag, PersistentDataType.STRING, tag);
         }

         meta.itemName(Component.text(d.name(), color(d)));
         meta.lore(this.lore(d, tag));
         if (d.shiny()) {
            meta.setEnchantmentGlintOverride(true);
         }

         if (meta instanceof LeatherArmorMeta lam && d.str("leather-color") != null) {
            lam.setColor(Color.fromRGB(Integer.parseInt(d.str("leather-color"), 16)));
            meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_DYE});
         }

         if (d.flag("no-durability")) {
            meta.setUnbreakable(true);
         }

         this.applyAttributes(d, mat, meta);
      });
      return st;
   }

   public Material material(ItemDef d) {
      Material m = Material.matchMaterial(d.material());
      return m == null ? Material.PAPER : m;
   }

   private void applyAttributes(ItemDef d, Material mat, ItemMeta meta) {
      boolean weapon = d.has("attack") || d.has("ranged-attack") || d.has("sky-attack") || d.has("sky-ranged-attack");
      String armor = d.armorClass();
      if (weapon || armor != null) {
         meta.setAttributeModifiers(mat.getDefaultAttributeModifiers());
         if ("soul".equals(armor)) {
            // Броня Души: без скорости; здоровье — часть от «+6 сердец» за полный сет (soul-health на часть)
            EquipmentSlotGroup group = armorGroup(mat);
            // текстура незерита, но ванильную защиту, жёсткость и сопротивление отбрасыванию не оставляем (роль брони — вдвое меньший урон)
            meta.removeAttributeModifier(Attribute.ARMOR);
            meta.removeAttributeModifier(Attribute.ARMOR_TOUGHNESS);
            meta.removeAttributeModifier(Attribute.KNOCKBACK_RESISTANCE);
            // скорость как у лёгкой брони Т4: 4 × 1,25% = +5% за часть (+20% за сет)
            meta.addAttributeModifier(
               Attribute.MOVEMENT_SPEED,
               new AttributeModifier(new NamespacedKey(this.plugin, "speed_" + group.toString().toLowerCase(Locale.ROOT)), this.speedPerTier * SOUL_TIER, Operation.MULTIPLY_SCALAR_1, group)
            );
            meta.addAttributeModifier(
               Attribute.MAX_HEALTH,
               new AttributeModifier(new NamespacedKey(this.plugin, "health_" + group.toString().toLowerCase(Locale.ROOT)), d.num("soul-health", 3.0), Operation.ADD_NUMBER, group)
            );
         } else if (armor != null && d.tier() > 0) {
            EquipmentSlotGroup group = armorGroup(mat);
            double speed = this.speedPerTier * d.num("speed-tier", d.tier()) * ("light".equals(armor) ? 1 : -1);
            meta.addAttributeModifier(
               Attribute.MOVEMENT_SPEED,
               new AttributeModifier(
                  new NamespacedKey(this.plugin, "speed_" + group.toString().toLowerCase(Locale.ROOT)), speed, Operation.MULTIPLY_SCALAR_1, group
               )
            );
            if ("heavy".equals(armor)) {
               meta.addAttributeModifier(
                  Attribute.MAX_HEALTH,
                  new AttributeModifier(
                     new NamespacedKey(this.plugin, "health_" + group.toString().toLowerCase(Locale.ROOT)),
                     this.healthPerTier * d.tier(),
                     Operation.ADD_NUMBER,
                     group
                  )
               );
            }
         }

         meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_ATTRIBUTES});
      }
   }

   private static EquipmentSlotGroup armorGroup(Material m) {
      String n = m.name();
      if (n.endsWith("_HELMET")) {
         return EquipmentSlotGroup.HEAD;
      } else if (n.endsWith("_CHESTPLATE")) {
         return EquipmentSlotGroup.CHEST;
      } else {
         return n.endsWith("_LEGGINGS") ? EquipmentSlotGroup.LEGS : EquipmentSlotGroup.FEET;
      }
   }

   public static TextColor color(ItemDef d) {
      if ("special".equals(d.category())) {
         return NamedTextColor.GOLD;
      }

      return switch (d.tier()) {
         case 1 -> NamedTextColor.GREEN;
         case 2 -> NamedTextColor.AQUA;
         case 3 -> NamedTextColor.LIGHT_PURPLE;
         case 4 -> NamedTextColor.GOLD;
         default -> NamedTextColor.WHITE;
      };
   }

   private List<Component> lore(ItemDef d, String tag) {
      List<Component> l = new ArrayList<>();
      ItemCatalog.Category cat = this.catalog.category(d.category());
      if (cat != null) {
         l.add(line(cat.name(), NamedTextColor.DARK_GRAY));
      }

      if (d.has("attack") && d.num("attack", 0.0) > 0.5) {
         l.add(line("⚔ Урон: " + fmt(d.num("attack", 0.0)), NamedTextColor.RED));
      }

      if (d.has("ranged-attack")) {
         l.add(line("➹ Урон стрелы: " + fmt(d.num("ranged-attack", 0.0)), NamedTextColor.RED));
      }

      if (d.has("sky-attack")) {
         l.add(line("⚔ Урон в Мире Боссов: " + fmt(d.num("sky-attack", 0.0)) + " (в обычном мире не работает)", NamedTextColor.AQUA));
      }

      if (d.has("sky-ranged-attack")) {
         l.add(line("➹ Урон стрелы в Мире Боссов: " + fmt(d.num("sky-ranged-attack", 0.0)) + " (в обычном мире не работает)", NamedTextColor.AQUA));
      }

      if (d.has("sky-defense")) {
         l.add(line("\ud83d\udee1 Защита в Мире Боссов: " + fmt(d.num("sky-defense", 0.0)) + " (в обычном мире не работает)", NamedTextColor.AQUA));
      }

      if (d.has("defense")) {
         l.add(line("\ud83d\udee1 Защита: " + fmt(d.num("defense", 0.0)), NamedTextColor.BLUE));
      }

      String armor = d.armorClass();
      if ("soul".equals(armor)) {
         l.add(line("Броня Души: здоровье +" + fmt(d.num("soul-health", 3.0) / 2.0) + " сердца за часть (полный сет +6)", NamedTextColor.LIGHT_PURPLE));
         l.add(line("Лёгкая броня: скорость +" + fmt(this.speedPerTier * 100.0 * SOUL_TIER) + "%", NamedTextColor.GRAY));
         l.add(line("Полный сет: Регенерация I, урон выше 3,5 снижается вдвое", NamedTextColor.GRAY));
      } else if (armor != null && d.tier() > 0) {
         String pct = fmt(this.speedPerTier * 100.0 * d.num("speed-tier", d.tier()));
         l.add(
            line(
               "light".equals(armor)
                  ? "Лёгкая броня: скорость +" + pct + "%"
                  : "Тяжёлая броня: скорость −" + pct + "%, здоровье +" + fmt(this.healthPerTier * d.tier()),
               NamedTextColor.GRAY
            )
         );
      }

      if (d.has("durability-on-death")) {
         l.add(line("При смерти теряет " + fmt(d.num("durability-on-death", 0.0) * 100.0) + "% прочности", NamedTextColor.DARK_GRAY));
      }

      if (d.flag("found-camp")) {
         l.add(line("ПКМ по земле — основать лагерь", NamedTextColor.YELLOW));
      }

      if (d.flag("found-civilization")) {
         l.add(line("ПКМ — основать провинцию", NamedTextColor.YELLOW));
      }

      if (d.flag("found-town")) {
         l.add(line("ПКМ по земле — основать новый город цивилизации (одобряет лидер)", NamedTextColor.YELLOW));
      }

      if (d.flag("found-warcamp")) {
         l.add(line("ПКМ — поставить военный лагерь", NamedTextColor.YELLOW));
      }

      if (d.flag("tutorial-book")) {
         l.add(line("ПКМ — открыть книгу рецептов", NamedTextColor.YELLOW));
      }

      if (!d.techs().isEmpty()) {
         l.add(line("Требуется исследование: " + String.join(", ", d.techs()), NamedTextColor.GRAY));
      }

      if (tag != null) {
         l.add(
            line(
               (d.flag("found-town") ? "Цивилизация: " : (d.id().equals("mat_honey") ? "" : (d.has("scroll") ? "Уровень: " : "Лагерь: "))) + tag,
               NamedTextColor.GRAY
            )
         );
      }

      return l;
   }

   private static Component line(String text, TextColor color) {
      return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
   }

   static String fmt(double v) {
      return v == Math.rint(v) ? String.valueOf((long)v) : String.format(Locale.ROOT, "%.2f", v);
   }

   public int registerRecipes() {
      int removed = 0;
      Iterator<Recipe> it = Bukkit.recipeIterator();

      while (it.hasNext()) {
         Recipe r = it.next();
         if (r instanceof Keyed k) {
            String ns = k.getKey().getNamespace();
            if (ns.equals(this.plugin.getName().toLowerCase(Locale.ROOT)) || ns.equals("minecraft") && this.removedVanilla.contains(r.getResult().getType())) {
               it.remove();
               if (ns.equals("minecraft")) {
                  removed++;
               }
            }
         }
      }

      int added = 0;

      for (ItemDef d : this.catalog.all()) {
         ItemStack result = this.create(d, Math.max(1, d.amount()), null);

         for (int i = 0; i < d.recipes().size(); i++) {
            NamespacedKey key = new NamespacedKey(this.plugin, d.id() + "_" + i);

            try {
               if (d.recipes().get(i) instanceof dev.civnext.core.item.Recipe.Shaped s) {
                  ShapedRecipe sr = new ShapedRecipe(key, result);
                  sr.shape(s.shape().toArray(String[]::new));

                  for (Entry<Character, Ingredient> e : s.keys().entrySet()) {
                     if (s.shape().stream().anyMatch(row -> row.indexOf(e.getKey()) >= 0)) {
                        sr.setIngredient(e.getKey(), this.choice(e.getValue()));
                     }
                  }

                  Bukkit.addRecipe(sr);
               } else if (d.recipes().get(i) instanceof dev.civnext.core.item.Recipe.Shapeless s) {
                  ShapelessRecipe sr = new ShapelessRecipe(key, result);

                  for (Ingredient ing : s.ingredients()) {
                     sr.addIngredient(this.choice(ing));
                  }

                  Bukkit.addRecipe(sr);
               }

               added++;
            } catch (RuntimeException e) {
               this.plugin.getLogger().warning("Рецепт " + key + " не зарегистрирован: " + e.getMessage());
            }
         }
      }

      Bukkit.updateRecipes();
      this.plugin.getLogger().info("Рецептов CivNext: " + added + ", убрано ванильных: " + removed);
      return added;
   }

   private RecipeChoice choice(Ingredient ing) {
      List<Material> mats = new ArrayList<>();
      if (ing.isCustom()) {
         mats.add(this.material(this.catalog.get(ing.customId())));
      } else {
         for (String m : ing.materials()) {
            Material mat = Material.matchMaterial(m);
            if (mat != null) {
               mats.add(mat);
            }
         }
      }

      if (mats.isEmpty()) {
         throw new IllegalArgumentException("нет материалов для " + ing);
      } else {
         return new MaterialChoice(mats);
      }
   }
}
