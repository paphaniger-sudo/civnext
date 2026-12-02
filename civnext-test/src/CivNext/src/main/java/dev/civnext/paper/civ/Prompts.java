package dev.civnext.paper.civ;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

public final class Prompts implements Listener {
   private final Plugin plugin;
   private final Map<UUID, Prompts.Pending> pending = new ConcurrentHashMap<>();

   public Prompts(Plugin plugin) {
      this.plugin = plugin;
   }

   public void ask(Player p, String question, BiConsumer<Player, String> handler, Runnable onCancel) {
      this.pending.put(p.getUniqueId(), new Prompts.Pending(handler, onCancel, System.currentTimeMillis() + 120000L));
      p.sendMessage("§6[Civ] §r§e" + question);
      p.sendMessage("§6[Civ] §r§7Напишите ответ в чат (его увидите только вы). «отмена» — отказаться.");
   }

   public boolean waiting(Player p) {
      return this.pending.containsKey(p.getUniqueId());
   }

   public void cancel(Player p) {
      Prompts.Pending pd = this.pending.remove(p.getUniqueId());
      if (pd != null && pd.onCancel() != null) {
         pd.onCancel().run();
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onChat(AsyncChatEvent e) {
      Prompts.Pending pd = this.pending.get(e.getPlayer().getUniqueId());
      if (pd != null) {
         e.setCancelled(true);
         String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
         this.pending.remove(e.getPlayer().getUniqueId());
         Bukkit.getScheduler().runTask(this.plugin, () -> {
            Player p = e.getPlayer();
            if (System.currentTimeMillis() > pd.expires()) {
               Msg.err(p, "Время ввода истекло.");
               if (pd.onCancel() != null) {
                  pd.onCancel().run();
               }
            } else if (!text.equalsIgnoreCase("cancel") && !text.equalsIgnoreCase("отмена")) {
               try {
                  pd.handler().accept(p, text);
               } catch (Msg.Fail f) {
                  Msg.err(p, f.getMessage());
                  if (pd.onCancel() != null) {
                     pd.onCancel().run();
                  }
               }
            } else {
               Msg.info(p, "Отменено.");
               if (pd.onCancel() != null) {
                  pd.onCancel().run();
               }
            }
         });
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      Prompts.Pending pd = this.pending.remove(e.getPlayer().getUniqueId());
      if (pd != null && pd.onCancel() != null) {
         pd.onCancel().run();
      }
   }

   private record Pending(BiConsumer<Player, String> handler, Runnable onCancel, long expires) {
   }
}
