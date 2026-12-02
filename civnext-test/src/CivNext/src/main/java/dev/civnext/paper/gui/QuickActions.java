package dev.civnext.paper.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.civnext.paper.world.WorldFolders;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Окно «Быстрые действия» (клавиша G, Minecraft 1.21.6+) вместо иконок-кнопок в HUD Cristalix: без клиентского мода
 * кликать по HUD нельзя, а это окно — ванильное. Диалог и тег {@code #minecraft:quick_actions} кладутся датапаком
 * в {@code <мир>/datapacks/civnext}; реестр диалогов читается только при запуске, поэтому после первой установки
 * или изменения нужен перезапуск сервера.
 */
public final class QuickActions {
   /** Кнопки: подпись → команда (без «/»). */
   static final List<String[]> BUTTONS = List.of(
      new String[]{"Древо технологий", "res tech", "Карта технологий цивилизации (было — клавиша K)"},
      new String[]{"Карта мира", "civmap", "Веб-карта в браузере (было — клавиша M)"},
      new String[]{"Мой город", "t", "Окно города"},
      new String[]{"Цивилизация", "civ", "Окно цивилизации"},
      new String[]{"Постройки", "build", "Каталог и стройка"},
      new String[]{"Лагерь", "camp", "Окно лагеря"},
      new String[]{"Подземелье", "dungeon", "Канализация: крысы и меркурий"},
      new String[]{"Время и таймеры", "civ time", "Война, очистка, крысы"},
      new String[]{"Цель войны ▶", "civ wartarget next", "Следующий противник в военной полосе"},
      new String[]{"Цель войны ◀", "civ wartarget prev", "Предыдущий противник"},
      new String[]{"Настройки HUD", "res hud", "Что показывать на экране"},
      new String[]{"Справочник", "res", "Главное меню жителя"}
   );

   private QuickActions() {
   }

   /**
    * Записать датапак, если его нет или он устарел. true — файлы изменились (нужен перезапуск). mapUrl — адрес веб-карты:
    * кнопка «Карта мира» открывает его сразу (open_url), без ссылки в чате; null — команда /civmap.
    * Меню есть и в окне быстрых действий (G), и кнопкой в меню паузы (Esc).
    */
   public static boolean install(Logger log, String mapUrl) {
      File root = new File(WorldFolders.mainWorld(), "datapacks/civnext");
      Map<String, String> files = new LinkedHashMap<>();
      files.put("pack.mcmeta", "{\"pack\":{\"description\":\"CivNext: быстрые действия (клавиша G)\",\"min_format\":[107,0],\"max_format\":[107,99]}}");
      files.put("data/civnext/dialog/menu.json", dialog(mapUrl));
      files.put("data/minecraft/tags/dialog/quick_actions.json", "{\"replace\":false,\"values\":[\"civnext:menu\"]}");
      files.put("data/minecraft/tags/dialog/pause_screen_additions.json", "{\"replace\":false,\"values\":[\"civnext:menu\"]}");
      boolean changed = false;

      try {
         for (Map.Entry<String, String> e : files.entrySet()) {
            File f = new File(root, e.getKey());
            byte[] data = e.getValue().getBytes(StandardCharsets.UTF_8);
            if (!f.isFile() || !java.util.Arrays.equals(Files.readAllBytes(f.toPath()), data)) {
               f.getParentFile().mkdirs();
               Files.write(f.toPath(), data);
               changed = true;
            }
         }
      } catch (IOException ex) {
         log.warning("Быстрые действия: не удалось записать датапак " + root + ": " + ex.getMessage());
         return false;
      }

      if (changed) {
         log.info("Быстрые действия (клавиша G): датапак записан в " + root + " — появится после перезапуска сервера.");
      }

      return changed;
   }

   static String dialog(String mapUrl) {
      JsonObject d = new JsonObject();
      d.addProperty("type", "minecraft:multi_action");
      d.add("title", text("CivNext", "#F2C14E"));
      d.add("external_title", text("CivNext — меню", null));
      d.addProperty("columns", 2);
      d.addProperty("can_close_with_escape", true);
      d.addProperty("pause", false);
      d.addProperty("after_action", "close");
      JsonArray actions = new JsonArray();

      for (String[] b : BUTTONS) {
         JsonObject a = new JsonObject();
         a.add("label", text(b[0], null));
         a.add("tooltip", text(b[2], "gray"));
         a.addProperty("width", 150);
         JsonObject act = new JsonObject();
         if (b[1].equals("civmap") && mapUrl != null && mapUrl.matches("https?://.+")) {
            act.addProperty("type", "minecraft:open_url");
            act.addProperty("url", mapUrl);
         } else {
            act.addProperty("type", "minecraft:run_command");
            act.addProperty("command", b[1]);
         }
         a.add("action", act);
         actions.add(a);
      }

      d.add("actions", actions);
      JsonObject exit = new JsonObject();
      exit.add("label", text("Закрыть", null));
      exit.addProperty("width", 150);
      d.add("exit_action", exit);
      return d.toString();
   }

   private static JsonObject text(String s, String color) {
      JsonObject o = new JsonObject();
      o.addProperty("text", s);
      if (color != null) {
         o.addProperty("color", color);
      }

      return o;
   }
}
