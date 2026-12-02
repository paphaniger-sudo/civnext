package dev.civnext.paper.gui;

import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.Prompts;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.ActionButton.Builder;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.event.ClickCallback.Options;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

public final class Ui {
   private static Plugin plugin;
   private static Prompts prompts;
   /** Окна в клиентском моде (протокол 5); null до запуска плагина. */
   static ModUi mod;
   private static final int DIALOG_PROTOCOL = 771;

   private Ui() {
   }

   public static void init(Plugin pl, Prompts pr) {
      plugin = pl;
      prompts = pr;
   }

   public static Component plain(String legacy) {
      return c(legacy);
   }

   static Component c(String legacy) {
      return LegacyComponentSerializer.legacySection().deserialize(legacy == null ? "" : legacy);
   }

   /** Протокол клиента по ViaVersion; 0 — неизвестен (родной для сервера). */
   private static int protocol(Player p) {
      try {
         Class<?> via = Class.forName("com.viaversion.viaversion.api.Via");
         Object api = via.getMethod("getAPI").invoke(null);
         Method m = api.getClass().getMethod("getPlayerVersion", UUID.class);
         return (Integer)m.invoke(api, p.getUniqueId());
      } catch (ReflectiveOperationException | LinkageError e) {
         return 0;
      }
   }

   public static boolean modern(Player p) {
      int proto = protocol(p);
      return proto <= 0 || proto >= DIALOG_PROTOCOL;
   }

   /** Значки предметов в тексте (компонент «object») — клиенты 1.21.9+ (протокол 773). */
   public static boolean sprites(Player p) {
      int proto = protocol(p);
      return proto <= 0 || proto >= 773;
   }

   /** Заголовок окна: с ресурспаком — плашка в стиле HUD. */
   static Component title(Player p, String title) {
      return PackHud.hasPack(p) ? DialogKit.title(title, null, 0) : c(title);
   }

   /** Подпись кнопки/поля: с ресурспаком — цвета палитры HUD. */
   static Component label(Player p, String legacy) {
      return PackHud.hasPack(p) ? DialogKit.text(legacy) : c(legacy);
   }

   static void runSafe(Runnable r, Player p) {
      run(r, p);
   }

   static void ask(Player p, String question, BiConsumer<Player, String> onAnswer, Runnable onCancel) {
      prompts.ask(p, question, onAnswer, onCancel);
   }

   static DialogAction customAction(BiConsumer<Player, DialogResponseView> action) {
      return DialogAction.customClick((view, audience) -> {
         if (audience instanceof Player p) {
            run(() -> action.accept(p, view), p);
         }
      }, (Options)Options.builder().uses(1).lifetime(Duration.ofMinutes(10L)).build());
   }

   private static DialogAction callback(Consumer<Player> action) {
      return DialogAction.customClick((view, audience) -> {
         if (audience instanceof Player p) {
            run(() -> action.accept(p), p);
         }
      }, (Options)Options.builder().uses(1).lifetime(Duration.ofMinutes(10L)).build());
   }

   private static void run(Runnable r, Player p) {
      Runnable safe = () -> {
         try {
            r.run();
         } catch (Msg.Fail f) {
            Msg.err(p, f.getMessage());
         }
      };
      if (Bukkit.isPrimaryThread()) {
         safe.run();
      } else {
         Bukkit.getScheduler().runTask(plugin, safe);
      }
   }

   private static ActionButton button(Player p, Ui.Button b, int width) {
      return ActionButton.builder(label(p, b.label()))
         .tooltip(b.tooltip() == null ? null : label(p, b.tooltip()))
         .width(width)
         .action(b.action() == null ? null : callback(b.action()))
         .build();
   }

   private static List<DialogBody> body(Player p, List<String> lines, List<ItemStack> items) {
      List<DialogBody> out = new ArrayList<>();
      if (items != null) {
         for (ItemStack st : items) {
            out.add(DialogBody.item(st).showDecorations(true).showTooltip(true).build());
         }
      }

      if (lines != null && !lines.isEmpty()) {
         if (PackHud.hasPack(p)) {
            out.add(new DialogKit.Panel(300).text(String.join("\n", lines)).body());
         } else {
            out.add(DialogBody.plainMessage(c(String.join("\n", lines)), 300));
         }
      }

      return out;
   }

   public static void menu(Player p, String title, List<String> lines, List<ItemStack> items, List<Ui.Button> buttons, int columns) {
      menu(p, title, lines, items, buttons, columns, null, "Закрыть");
   }

   /** У игрока мод с экранами окон: все окна Ui строятся как Screen и уходят в мод. */
   private static boolean viaMod(Player p) {
      return mod != null && mod.active(p);
   }

   /** Окна без мода — настоящие предметы в сундуке (config ui.chest-menus, по умолчанию да), а не диалоги Paper. */
   public static boolean chestMenus() {
      return plugin == null || plugin.getConfig().getBoolean("ui.chest-menus", true);
   }

   /** Окно строится как Screen: в мод, а без него — в сундук (если включено). */
   private static boolean asScreen(Player p) {
      return viaMod(p) || chestMenus();
   }

   /** Текст и предметы тела окна — в Screen (предметы — карточками с названием и описанием). */
   private static Screen screen(String title, List<String> lines, List<ItemStack> items) {
      Screen s = new Screen(title);
      if (items != null) {
         LegacyComponentSerializer ser = LegacyComponentSerializer.legacySection();
         for (ItemStack st : items) {
            org.bukkit.inventory.meta.ItemMeta m = st.getItemMeta();
            String name = m != null && m.hasDisplayName() ? ser.serialize(m.displayName()) : "§f" + st.getType().name().toLowerCase().replace('_', ' ');
            List<String> lore = new ArrayList<>();
            if (m != null && m.lore() != null) {
               m.lore().forEach(l -> lore.add(ser.serialize(l)));
            }

            s.card(st, name, lore);
         }
      }

      if (lines != null && !lines.isEmpty()) {
         s.text(lines);
      }

      return s;
   }

   public static void menu(
      Player p, String title, List<String> lines, List<ItemStack> items, List<Ui.Button> buttons, int columns, Consumer<Player> onExit, String exitLabel
   ) {
      if (asScreen(p)) {
         Screen s = screen(title, lines, items).columns(Math.max(1, columns)).width(columns >= 3 ? 330 : 300);
         for (Ui.Button b : buttons) {
            s.button(b.icon(), b.label(), b.tooltip(), b.action());
         }

         s.exit("§7" + exitLabel, onExit).show(p);
      } else if (!modern(p)) {
         chatMenu(p, title, lines, buttons);
      } else {
         List<ActionButton> ab = new ArrayList<>();
         int width = columns >= 3 ? 100 : (columns == 2 ? 150 : 250);

         for (Ui.Button b : buttons) {
            ab.add(button(p, b, width));
         }

         Builder exit = ActionButton.builder(label(p, "§7" + exitLabel)).width(100);
         if (onExit != null) {
            exit.action(callback(onExit));
         }

         Dialog d = Dialog.create(
            f -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)f.empty())
               .base(DialogBase.builder(title(p, title)).externalTitle(c(title)).canCloseWithEscape(true).body(body(p, lines, items)).afterAction(DialogAfterAction.CLOSE).build())
               .type(ab.isEmpty() ? DialogType.notice(exit.build()) : DialogType.multiAction(ab).columns(Math.max(1, columns)).exitAction(exit.build()).build())
         );
         p.showDialog(d);
      }
   }

   public static void chatButtons(Player p, List<Ui.Button> buttons) {
      net.kyori.adventure.text.TextComponent.Builder row = Component.text();

      for (Ui.Button b : buttons) {
         if (b.action() != null) {
            Component btn = ((TextComponent)((TextComponent)((TextComponent)Component.text("[").color(NamedTextColor.DARK_GRAY)).append(c(b.label())))
                  .append(Component.text("] ").color(NamedTextColor.DARK_GRAY)))
               .clickEvent(ClickEvent.callback(a -> {
                  if (a instanceof Player pl) {
                     run(() -> b.action().accept(pl), pl);
                  }
               }, (Options)Options.builder().uses(1).lifetime(Duration.ofMinutes(10L)).build()));
            if (b.tooltip() != null) {
               btn = btn.hoverEvent(HoverEvent.showText(c(b.tooltip())));
            }

            row.append(btn);
         }
      }

      p.sendMessage(row.build());
   }

   public static void menu(Player p, String title, List<String> lines, List<Ui.Button> buttons) {
      menu(p, title, lines, null, buttons, 2);
   }

   public static void notice(Player p, String title, List<String> lines, List<ItemStack> items) {
      if (asScreen(p)) {
         screen(title, lines, items).exit("§aОК", null).show(p);
      } else if (modern(p)) {
         Dialog d = Dialog.create(
            f -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)f.empty())
               .base(DialogBase.builder(title(p, title)).externalTitle(c(title)).body(body(p, lines, items)).build())
               .type(DialogType.notice(ActionButton.builder(label(p, "§aОК")).width(100).build()))
         );
         p.showDialog(d);
      } else {
         p.sendMessage(c("§6=== " + title + " ==="));

         for (String l : lines) {
            p.sendMessage(c(l));
         }
      }
   }

   public static void confirm(Player p, String title, List<String> lines, String yes, Consumer<Player> onYes) {
      if (asScreen(p)) {
         screen(title, lines, null).columns(1).button(null, "§a" + yes, null, onYes).exit("§cОтмена", null).show(p);
      } else if (!modern(p)) {
         chatMenu(p, title, lines, List.of(Ui.Button.of("§a" + yes, onYes), Ui.Button.of("§cОтмена", pl -> Msg.info(pl, "Отменено."))));
      } else {
         Dialog d = Dialog.create(
            f -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)f.empty())
               .base(DialogBase.builder(title(p, title)).externalTitle(c(title)).body(body(p, lines, null)).build())
               .type(DialogType.confirmation(button(p, Ui.Button.of("§a" + yes, onYes), 150), ActionButton.builder(label(p, "§cОтмена")).width(150).build()))
         );
         p.showDialog(d);
      }
   }

   public static void input(Player p, String title, List<String> lines, String label, String initial, int maxLength, BiConsumer<Player, String> onSubmit) {
      if (viaMod(p)) {
         screen(title, lines, null)
            .columns(1)
            .field("value", label, initial, maxLength)
            .submit(null, "§aГотово", (pl, a) -> onSubmit.accept(pl, a.text("value")))
            .exit("§cОтмена", null)
            .show(p);
      } else if (!modern(p)) {
         prompts.ask(p, title + ": " + label, onSubmit, null);
      } else {
         Dialog d = Dialog.create(
            f -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)f.empty())
               .base(
                  DialogBase.builder(title(p, title)).externalTitle(c(title))
                     .body(body(p, lines, null))
                     .inputs(List.of(DialogInput.text("value", label(p, label)).initial(initial == null ? "" : initial).maxLength(maxLength).width(250).build()))
                     .build()
               )
               .type(DialogType.confirmation(ActionButton.builder(label(p, "§aГотово")).width(150).action(DialogAction.customClick((view, aud) -> {
                  if (aud instanceof Player pl) {
                     String v = view.getText("value");
                     run(() -> onSubmit.accept(pl, v == null ? "" : v.trim()), pl);
                  }
               }, (Options)Options.builder().uses(1).lifetime(Duration.ofMinutes(10L)).build())).build(), ActionButton.builder(label(p, "§cОтмена"))
                  .width(150)
                  .build()))
         );
         p.showDialog(d);
      }
   }

   public static void form(Player p, String title, List<String> lines, List<Ui.Field> fields, String submit, BiConsumer<Player, Map<String, String>> onSubmit) {
      if (viaMod(p)) {
         Screen s = screen(title, lines, null).columns(1);
         for (Ui.Field f : fields) {
            s.field(f.key(), f.label(), f.initial(), f.maxLength());
         }

         s.submit(null, "§a" + submit, (pl, a) -> {
            Map<String, String> values = new LinkedHashMap<>();
            for (Ui.Field f : fields) {
               values.put(f.key(), a.text(f.key()));
            }

            onSubmit.accept(pl, values);
         }).exit("§cОтмена", null).show(p);
      } else if (!modern(p)) {
         askChain(p, title, fields, 0, new LinkedHashMap<>(), onSubmit);
      } else {
         List<DialogInput> inputs = new ArrayList<>();

         for (Ui.Field f : fields) {
            inputs.add(DialogInput.text(f.key(), label(p, f.label())).initial(f.initial() == null ? "" : f.initial()).maxLength(f.maxLength()).width(250).build());
         }

         Dialog d = Dialog.create(
            fb -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)fb.empty())
               .base(DialogBase.builder(title(p, title)).externalTitle(c(title)).body(body(p, lines, null)).inputs(inputs).build())
               .type(DialogType.confirmation(ActionButton.builder(label(p, "§a" + submit)).width(150).action(DialogAction.customClick((view, aud) -> {
                  if (aud instanceof Player pl) {
                     LinkedHashMap values = new LinkedHashMap();

                     for (Ui.Field fx : fields) {
                        String v = view.getText(fx.key());
                        values.put(fx.key(), v == null ? "" : v.trim());
                     }

                     run(() -> onSubmit.accept(pl, values), pl);
                  }
               }, (Options)Options.builder().uses(1).lifetime(Duration.ofMinutes(10L)).build())).build(), ActionButton.builder(label(p, "§cОтмена"))
                  .width(150)
                  .build()))
         );
         p.showDialog(d);
      }
   }

   private static void askChain(Player p, String title, List<Ui.Field> fields, int i, Map<String, String> acc, BiConsumer<Player, Map<String, String>> onSubmit) {
      if (i >= fields.size()) {
         onSubmit.accept(p, acc);
      } else {
         Ui.Field f = fields.get(i);
         prompts.ask(p, title + ": " + f.label(), (pl, v) -> {
            acc.put(f.key(), v);
            askChain(pl, title, fields, i + 1, acc, onSubmit);
         }, null);
      }
   }

   private static void chatMenu(Player p, String title, List<String> lines, List<Ui.Button> buttons) {
      p.sendMessage(c("§6=== " + title + " ==="));
      if (lines != null) {
         for (String l : lines) {
            p.sendMessage(c(l));
         }
      }

      net.kyori.adventure.text.TextComponent.Builder row = Component.text();
      int n = 0;

      for (Ui.Button b : buttons) {
         if (b.action() != null) {
            Component btn = ((TextComponent)((TextComponent)((TextComponent)Component.text("[").color(NamedTextColor.DARK_GRAY)).append(c(b.label())))
                  .append(Component.text("] ").color(NamedTextColor.DARK_GRAY)))
               .clickEvent(ClickEvent.callback(a -> {
                  if (a instanceof Player pl) {
                     run(() -> b.action().accept(pl), pl);
                  }
               }, (Options)Options.builder().uses(1).lifetime(Duration.ofMinutes(10L)).build()));
            if (b.tooltip() != null) {
               btn = btn.hoverEvent(HoverEvent.showText(c(b.tooltip())));
            }

            row.append(btn);
            if (++n % 3 == 0) {
               p.sendMessage(row.build());
               row = Component.text();
            }
         }
      }

      if (n % 3 != 0) {
         p.sendMessage(row.build());
      }
   }

   /** icon — значок кнопки в окне-сундуке и в моде (null — подбирается по подписи). */
   public record Button(String label, String tooltip, Consumer<Player> action, org.bukkit.Material icon) {
      public Button(String label, String tooltip, Consumer<Player> action) {
         this(label, tooltip, action, null);
      }

      public static Ui.Button of(String label, Consumer<Player> action) {
         return new Ui.Button(label, null, action, null);
      }

      public static Ui.Button of(org.bukkit.Material icon, String label, String tooltip, Consumer<Player> action) {
         return new Ui.Button(label, tooltip, action, icon);
      }
   }

   public record Field(String key, String label, String initial, int maxLength) {
   }
}
