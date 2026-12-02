package dev.civnext.libs.gui.builder.item;

import dev.civnext.libs.gui.components.exception.GuiException;
import dev.civnext.libs.gui.components.util.SkullUtil;
import dev.civnext.libs.gui.components.util.VersionHelper;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

public final class SkullBuilder extends BaseItemBuilder<SkullBuilder> {
   SkullBuilder(@NotNull NameLoreHandler nameLoreHandler) {
      super(SkullUtil.skull(), nameLoreHandler);
   }

   SkullBuilder(@NotNull ItemStack itemStack, @NotNull NameLoreHandler nameLoreHandler) {
      super(itemStack, nameLoreHandler);
      if (!SkullUtil.isPlayerSkull(itemStack)) {
         throw new GuiException("SkullBuilder requires the material to be a PLAYER_HEAD/SKULL_ITEM!");
      }
   }

   @NotNull
   @Contract("_, _ -> this")
   public SkullBuilder texture(@NotNull String texture, @NotNull UUID profileId) {
      if (!SkullUtil.isPlayerSkull(this.getItemStack())) {
         return this;
      }

      if (VersionHelper.IS_PLAYER_PROFILE_API) {
         String textureUrl = SkullUtil.getSkinUrl(texture);
         if (textureUrl == null) {
            return this;
         }

         SkullMeta skullMeta = (SkullMeta)this.getMeta();
         PlayerProfile profile = Bukkit.createPlayerProfile(profileId, "");
         PlayerTextures textures = profile.getTextures();

         try {
            textures.setSkin(new URL(textureUrl));
         } catch (MalformedURLException exception) {
            throw new GuiException("Failed to set texture url!", exception);
         }

         profile.setTextures(textures);
         skullMeta.setOwnerProfile(profile);
         this.setMeta(skullMeta);
         return this;
      } else {
         // Paper 1.21: без рефлексии по authlib — через PlayerProfile API Paper.
         SkullMeta skullMeta = (SkullMeta)this.getMeta();
         com.destroystokyo.paper.profile.PlayerProfile profile = Bukkit.createProfile(profileId);
         profile.setProperty(new com.destroystokyo.paper.profile.ProfileProperty("textures", texture));
         skullMeta.setPlayerProfile(profile);
         this.setMeta(skullMeta);
         return this;
      }
   }

   @NotNull
   @Contract("_ -> this")
   public SkullBuilder texture(@NotNull String texture) {
      return this.texture(texture, UUID.randomUUID());
   }

   @NotNull
   @Contract("_ -> this")
   public SkullBuilder owner(@NotNull OfflinePlayer player) {
      if (!SkullUtil.isPlayerSkull(this.getItemStack())) {
         return this;
      }

      SkullMeta skullMeta = (SkullMeta)this.getMeta();
      if (VersionHelper.IS_SKULL_OWNER_LEGACY) {
         skullMeta.setOwner(player.getName());
      } else {
         skullMeta.setOwningPlayer(player);
      }

      this.setMeta(skullMeta);
      return this;
   }

}
