package dev.civnext.paper.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.civnext.paper.CivContext;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Окна и HUD в клиентском моде (протокол 5). Любое окно плагина ({@link Screen}, а через него и {@link Ui}.menu/notice/
 * confirm/input/form) уходит в мод одним сообщением «screen»: заголовок, панели текста, карточки, поля ввода, кнопки.
 * Мод рисует его своим экраном и присылает «sact» {sid, b, v}: номер кнопки (−1 — кнопка выхода/«Назад») и значения полей.
 * Обработчик кнопки выполняется здесь так же, как из диалога Paper. Если он не открыл новое окно — мод получает «sclose».
 *
 * <p>HUD: те же плашки, что PackHud рисует шрифтом ресурспака в боссбаре, мод получает списком строк «hud» (угол, ряд,
 * сдвиг, значки/текст/полосы) и рисует сам — без ресурспака и без боссбара.
 */
public final class ModUi implements Listener {
   private final CivContext ctx;
   private final AtomicInteger seq = new AtomicInteger();
   private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
   private final Map<UUID, String> lastHud = new ConcurrentHashMap<>();

   /** Открытое в моде окно: его номер, обработчики кнопок по порядку и кнопки выхода. */
   record Pending(int sid, List<Screen.Handler> buttons, Screen.Handler exit) {
   }

   public ModUi(CivContext ctx) {
      this.ctx = ctx;
   }

   public void install(org.bukkit.plugin.Plugin plugin) {
      Bukkit.getPluginManager().registerEvents(this, plugin);
      Ui.mod = this;
   }

   /** У игрока мод с экранами окон и HUD (протокол 5+). */
   public boolean active(Player p) {
      return this.ctx.treeMod.hasScreens(p);
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.pending.remove(e.getPlayer().getUniqueId());
      this.lastHud.remove(e.getPlayer().getUniqueId());
   }

   private void send(Player p, JsonObject o) {
      p.sendPluginMessage(this.ctx.plugin, TreeModService.CHANNEL, o.toString().getBytes(StandardCharsets.UTF_8));
   }

   // ------------------------------------------------------------------ окна

   /** Показать окно в моде (вызывает Screen.show). */
   void show(Player p, Screen s) {
      int sid = this.seq.incrementAndGet();
      List<Screen.Handler> handlers = new java.util.ArrayList<>();
      JsonObject o = s.modJson(sid, handlers);
      this.pending.put(p.getUniqueId(), new Pending(sid, handlers, s.exitHandler()));
      this.send(p, o);
   }

   /** Нажатие в окне мода: {sid, b, v}. Вызывается из TreeModService (с ограничением частоты). */
   void onAct(Player p, JsonObject o) {
      int sid = num(o, "sid");
      int b = num(o, "b");
      Map<String, String> values = new LinkedHashMap<>();
      if (o.has("v") && o.get("v").isJsonObject()) {
         for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("v").entrySet()) {
            if (e.getValue().isJsonPrimitive()) {
               String v = e.getValue().getAsString();
               values.put(e.getKey(), v.length() > 256 ? v.substring(0, 256) : v);
            }
         }
      }

      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         Pending pd = this.pending.get(p.getUniqueId());
         if (pd == null || pd.sid() != sid) {
            this.close(p, sid);
            return;
         }

         Screen.Handler h = b < 0 ? pd.exit() : (b < pd.buttons().size() ? pd.buttons().get(b) : null);
         this.pending.remove(p.getUniqueId(), pd);
         if (h != null) {
            Ui.runSafe(() -> h.run(p, new Screen.Answers(null, values)), p);
         }

         // обработчик не открыл новое окно мода — закрыть это (если открыл диалог или сундук, клиент сменит экран сам)
         Pending now = this.pending.get(p.getUniqueId());
         if (now == null || now.sid() == sid) {
            this.close(p, sid);
         }
      });
   }

   private void close(Player p, int sid) {
      JsonObject c = new JsonObject();
      c.addProperty("k", "sclose");
      c.addProperty("sid", sid);
      this.send(p, c);
   }

   private static int num(JsonObject o, String key) {
      try {
         return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsInt() : 0;
      } catch (RuntimeException e) {
         return 0;
      }
   }

   /** Значки кнопок «Быстрых действий» по команде. */
   private static final Map<String, String> QUICK_GLYPHS = Map.ofEntries(
      Map.entry("res tech", "flask"), Map.entry("civmap", "world"), Map.entry("t", "town"), Map.entry("civ", "civ"),
      Map.entry("build", "build"), Map.entry("camp", "camp"), Map.entry("dungeon", "sword"), Map.entry("civ time", "clock"),
      Map.entry("civ wartarget next", "right"), Map.entry("civ wartarget prev", "left"), Map.entry("res hud", "settings"),
      Map.entry("res", "book")
   );

   /** Меню «Быстрые действия» (клавиша G) экраном мода — те же кнопки, что в ванильном диалоге датапака. */
   void quick(Player p) {
      Screen s = new Screen("§6CivNext").icon("star").columns(2).width(320);
      for (String[] b : QuickActions.BUTTONS) {
         s.tile(QUICK_GLYPHS.get(b[1]), null, "§f" + b[0], "§7" + b[2], x -> x.performCommand(b[1]));
      }

      s.show(p);
   }

   // ------------------------------------------------------------------ HUD

   /** Отправить плашки HUD (только если что-то поменялось). */
   public void hud(Player p, List<HudGlyphs.Line> lines) {
      JsonArray arr = new JsonArray();
      for (HudGlyphs.Line l : lines) {
         if (!l.isEmpty()) {
            arr.add(l.json());
         }
      }

      JsonObject o = new JsonObject();
      o.addProperty("k", "hud");
      o.add("lines", arr);
      String sig = arr.toString();
      if (!sig.equals(this.lastHud.put(p.getUniqueId(), sig))) {
         this.send(p, o);
      }
   }

   /** Убрать HUD мода (выключен в настройках, арена). */
   public void clearHud(Player p) {
      if (this.lastHud.remove(p.getUniqueId()) != null && this.active(p)) {
         JsonObject o = new JsonObject();
         o.addProperty("k", "hud");
         o.add("lines", new JsonArray());
         this.send(p, o);
      }
   }
}
