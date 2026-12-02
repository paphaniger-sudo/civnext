package dev.civnext.paper.civ;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

public final class Invites {
   private final Map<UUID, Invites.Invite> invites = new ConcurrentHashMap<>();

   public void send(Player target, String description, Runnable onAccept, Runnable onDeny) {
      this.invites.put(target.getUniqueId(), new Invites.Invite(description, onAccept, onDeny, System.currentTimeMillis() + 300000L));
      target.sendMessage("§6[Civ] §r§e" + description);
      target.sendMessage(
         ((TextComponent)Component.text("  [Принять]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/accept")))
            .append(Component.text("  [Отказаться]", NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/deny")))
      );
   }

   public Invites.Invite take(UUID player) {
      Invites.Invite i = this.invites.remove(player);
      return i != null && System.currentTimeMillis() <= i.expires() ? i : null;
   }

   public record Invite(String description, Runnable onAccept, Runnable onDeny, long expires) {
   }
}
