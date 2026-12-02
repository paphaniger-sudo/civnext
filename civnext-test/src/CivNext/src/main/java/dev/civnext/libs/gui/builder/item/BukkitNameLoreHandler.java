package dev.civnext.libs.gui.builder.item;

import dev.civnext.libs.gui.components.exception.GuiException;
import dev.civnext.libs.gui.components.util.Legacy;
import dev.civnext.libs.gui.components.util.VersionHelper;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.kyori.adventure.platform.bukkit.MinecraftComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class BukkitNameLoreHandler implements NameLoreHandler {
   private static final Field DISPLAY_NAME_FIELD;
   private static final Field LORE_FIELD;
   private static final BukkitNameLoreHandler INSTANCE = new BukkitNameLoreHandler();

   @NotNull
   public static BukkitNameLoreHandler getInstance() {
      return INSTANCE;
   }

   @Override
   public void name(@NotNull ItemMeta itemMeta, @NotNull Component name) {
      if (VersionHelper.IS_COMPONENT_LEGACY) {
         itemMeta.setDisplayName(Legacy.SERIALIZER.serialize(name));
      } else {
         try {
            DISPLAY_NAME_FIELD.set(itemMeta, this.serializeComponent(name));
         } catch (IllegalAccessException exception) {
            throw new GuiException("Could not set display name for ItemBuilder.", exception);
         }
      }
   }

   @Override
   public void lore(@NotNull ItemMeta itemMeta, @NotNull List<Component> lore) {
      if (VersionHelper.IS_COMPONENT_LEGACY) {
         itemMeta.setLore(lore.stream().filter(Objects::nonNull).map(Legacy.SERIALIZER::serialize).collect(Collectors.toList()));
      } else {
         List<Object> jsonLore = lore.stream().filter(Objects::nonNull).map(this::serializeComponent).collect(Collectors.toList());

         try {
            LORE_FIELD.set(itemMeta, jsonLore);
         } catch (IllegalAccessException exception) {
            throw new GuiException("Could not set lore for ItemBuilder.", exception);
         }
      }
   }

   @Override
   public void lore(@NotNull ItemMeta itemMeta, @NotNull Consumer<List<@Nullable Component>> lore) {
      List<Component> components;
      if (VersionHelper.IS_COMPONENT_LEGACY) {
         List<String> stringLore = itemMeta.getLore();
         components = stringLore == null ? new ArrayList<>() : stringLore.stream().<Component>map(Legacy.SERIALIZER::deserialize).collect(Collectors.toList());
      } else {
         try {
            List<Object> jsonLore = (List<Object>)LORE_FIELD.get(itemMeta);
            components = jsonLore == null ? new ArrayList<>() : jsonLore.stream().map(this::deserializeComponent).collect(Collectors.toList());
         } catch (IllegalAccessException exception) {
            throw new GuiException("Could not get lore for ItemBuilder.", exception);
         }
      }

      lore.accept(components);
      this.lore(itemMeta, components);
   }

   @NotNull
   private Object serializeComponent(@NotNull Component component) {
      return VersionHelper.IS_ITEM_NAME_COMPONENT
         ? MinecraftComponentSerializer.get().serialize(component)
         : GsonComponentSerializer.gson().serialize(component);
   }

   @NotNull
   private Component deserializeComponent(@NotNull Object obj) {
      return VersionHelper.IS_ITEM_NAME_COMPONENT
         ? MinecraftComponentSerializer.get().deserialize(obj)
         : GsonComponentSerializer.gson().deserialize((String)obj);
   }

   static {
      try {
         Class<?> metaClass = VersionHelper.craftClass("inventory.CraftMetaItem");
         DISPLAY_NAME_FIELD = metaClass.getDeclaredField("displayName");
         DISPLAY_NAME_FIELD.setAccessible(true);
         LORE_FIELD = metaClass.getDeclaredField("lore");
         LORE_FIELD.setAccessible(true);
      } catch (NoSuchFieldException | ClassNotFoundException exception) {
         throw new GuiException("Could not retrieve displayName nor lore field for ItemBuilder.", exception);
      }
   }
}
