package dev.civnext.paper.gui;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ServerboundSelectBundleItemPacket;
import net.minecraft.world.item.ItemStack;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/**
 * Обработчик в сетевом канале игрока для окон без клиентского мода (окно древа технологий).
 *
 * <p>Входящее — «курсор ушёл со слота». Клиент 1.21.2+ каждый кадр, когда наведение уходит со слота с мешком (bundle),
 * шлёт ServerboundSelectBundleItemPacket(слот, −1) — независимо от кнопок мыши. Если во всех клетках окна лежат мешки,
 * сервер видит путь курсора по клеткам в реальном времени.
 *
 * <p>Исходящее — подмена нижней части окна. В окне-сундуке клиент всегда рисует инвентарь игрока (слоты 54…89).
 * Пока открыто окно, для которого задана подмена (fakeBottom перед открытием), предметы игрока в пакетах содержимого
 * этого окна заменяются своими (невидимые мешки и плитки древа), а пакеты слотов инвентаря придерживаются. На сервере
 * инвентарь не меняется — потерять предметы нельзя; при закрытии клиенту отправляется настоящий инвентарь.
 */
public final class HoverTap implements Listener {
   private static final String NAME = "civnext_hover";
   private static final int BOTTOM = 54;
   private static final int SLOTS = 90;
   private final Plugin plugin;
   private final BiConsumer<Player, Integer> left;
   private final Map<UUID, Fake> fakes = new ConcurrentHashMap<>();

   /** Подмена нижних слотов: ждёт пакет открытия окна, затем действует для его номера. */
   private static final class Fake {
      volatile List<ItemStack> pending;
      volatile List<ItemStack> items;
      volatile int window = -1;
   }

   public HoverTap(Plugin plugin, BiConsumer<Player, Integer> left) {
      this.plugin = plugin;
      this.left = left;
   }

   public void start() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         this.inject(p);
      }
   }

   public void stop() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         Channel ch = channel(p);
         if (ch != null) {
            ch.eventLoop().execute(() -> {
               if (ch.pipeline().get(NAME) != null) {
                  ch.pipeline().remove(NAME);
               }
            });
         }
      }

      this.fakes.clear();
   }

   /** Следующее открытое окно покажет вместо инвентаря игрока эти 36 предметов (слоты 54…89). Вызывать до openInventory. */
   public void fakeBottom(Player p, List<org.bukkit.inventory.ItemStack> items) {
      List<ItemStack> nms = new ArrayList<>(items.size());
      for (org.bukkit.inventory.ItemStack it : items) {
         nms.add(it == null ? ItemStack.EMPTY : CraftItemStack.asNMSCopy(it));
      }

      this.fakes.computeIfAbsent(p.getUniqueId(), k -> new Fake()).pending = nms;
   }

   /** Снять подмену и отправить клиенту настоящий инвентарь. */
   public void clearFake(Player p) {
      Fake f = this.fakes.remove(p.getUniqueId());
      if (f != null && p.isOnline()) {
         p.updateInventory();
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onJoin(PlayerJoinEvent e) {
      this.inject(e.getPlayer());
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.fakes.remove(e.getPlayer().getUniqueId());
   }

   private static Channel channel(Player p) {
      try {
         return ((CraftPlayer)p).getHandle().connection.connection.channel;
      } catch (RuntimeException | LinkageError e) {
         return null;
      }
   }

   private void inject(Player p) {
      Channel ch = channel(p);
      if (ch == null) {
         this.plugin.getLogger().warning("HoverTap: нет канала игрока " + p.getName() + " — древо технологий не будет двигаться мышью");
         return;
      }

      ch.eventLoop().execute(() -> {
         if (ch.pipeline().get(NAME) == null && ch.pipeline().get("packet_handler") != null) {
            ch.pipeline().addBefore("packet_handler", NAME, new Handler(p));
         }
      });
   }

   private final class Handler extends ChannelDuplexHandler {
      private final Player player;
      private final UUID id;

      Handler(Player player) {
         this.player = player;
         this.id = player.getUniqueId();
      }

      @Override
      public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
         if (msg instanceof ServerboundSelectBundleItemPacket pk && pk.selectedItemIndex() < 0) {
            int slot = pk.slotId();
            Bukkit.getScheduler().runTask(HoverTap.this.plugin, () -> {
               if (this.player.isOnline()) {
                  HoverTap.this.left.accept(this.player, slot);
               }
            });
         }

         super.channelRead(ctx, msg);
      }

      @Override
      public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
         Fake f = HoverTap.this.fakes.get(this.id);
         if (f != null) {
            msg = this.rewrite(f, msg);
            if (msg == null) {
               promise.trySuccess();
               return;
            }
         }

         super.write(ctx, msg, promise);
      }

      /** Подмена/придержка пакета; null — не отправлять. */
      private Object rewrite(Fake f, Object msg) {
         if (msg instanceof ClientboundOpenScreenPacket open) {
            List<ItemStack> p = f.pending;
            f.pending = null;
            f.items = p;
            f.window = p == null ? -1 : open.getContainerId();
         } else if (msg instanceof ClientboundContainerClosePacket close) {
            if (close.getContainerId() == f.window) {
               f.window = -1;
            }
         } else if (f.window >= 0 && f.items != null) {
            if (msg instanceof ClientboundContainerSetContentPacket c && c.containerId() == f.window && c.items().size() >= SLOTS) {
               List<ItemStack> items = new ArrayList<>(c.items());
               for (int i = BOTTOM; i < SLOTS && i - BOTTOM < f.items.size(); i++) {
                  items.set(i, f.items.get(i - BOTTOM).copy());
               }

               return new ClientboundContainerSetContentPacket(c.containerId(), c.stateId(), items, c.carriedItem());
            }

            if (msg instanceof ClientboundContainerSetSlotPacket s && s.getContainerId() == f.window && s.getSlot() >= BOTTOM && s.getSlot() < SLOTS) {
               int i = s.getSlot() - BOTTOM;
               return i < f.items.size() ? new ClientboundContainerSetSlotPacket(s.getContainerId(), s.getStateId(), s.getSlot(), f.items.get(i).copy()) : msg;
            }

            if (msg instanceof ClientboundSetPlayerInventoryPacket) {
               // слот инвентаря игрока виден в окне — придержать; при закрытии клиент получит весь инвентарь заново
               return null;
            }
         }

         return msg;
      }
   }
}
