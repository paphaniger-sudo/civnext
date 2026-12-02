package dev.civnext.paper.gui;

import dev.civnext.libs.gui.guis.PaginatedGui;
import dev.civnext.paper.civ.Msg;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.ActionButton.Builder;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput.OptionEntry;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class Screen {
   private final String title;
   private final List<Screen.Block> body = new ArrayList<>();
   private final List<Screen.Input> inputs = new ArrayList<>();
   private final List<Screen.Btn> buttons = new ArrayList<>();
   private int columns = 2;
   private int width = 300;
   private String exitLabel = "Закрыть";
   private Screen.Handler exitHandler;
   private String titleGlyph;
   private Material titleIcon;

   public Screen(String title) {
      this.title = title;
   }

   /** Значок в плашке заголовка: значок HUD (coin, town, civ…). */
   public Screen icon(String glyph) {
      this.titleGlyph = glyph;
      return this;
   }

   /** Значок в плашке заголовка: предмет. */
   public Screen icon(Material icon) {
      this.titleIcon = icon;
      return this;
   }

   public Screen header(String text) {
      this.body.add(new Screen.Head(text));
      return this;
   }

   public Screen text(String... lines) {
      this.body.add(new Screen.Text(String.join("\n", lines)));
      return this;
   }

   public Screen text(List<String> lines) {
      this.body.add(new Screen.Text(String.join("\n", lines)));
      return this;
   }

   public Screen gap() {
      this.body.add(new Screen.Gap());
      return this;
   }

   public Screen card(Material icon, String title, String... lines) {
      this.body.add(new Screen.Card(new ItemStack(icon), title, List.of(lines)));
      return this;
   }

   public Screen card(Material icon, String title, List<String> lines) {
      this.body.add(new Screen.Card(new ItemStack(icon), title, lines));
      return this;
   }

   public Screen card(ItemStack icon, String title, List<String> lines) {
      this.body.add(new Screen.Card(icon, title, lines));
      return this;
   }

   public Screen field(String key, String label, String initial, int maxLength) {
      this.inputs.add(new Screen.Input(Screen.Kind.TEXT, key, label, initial == null ? "" : initial, maxLength, 0.0F, 0.0F, 0.0F, List.of()));
      return this;
   }

   public Screen slider(String key, String label, double min, double max, double step, double initial) {
      this.inputs.add(new Screen.Input(Screen.Kind.SLIDER, key, label, String.valueOf(initial), 0, (float)min, (float)max, (float)step, List.of()));
      return this;
   }

   public Screen check(String key, String label, boolean initial) {
      this.inputs.add(new Screen.Input(Screen.Kind.CHECK, key, label, String.valueOf(initial), 0, 0.0F, 0.0F, 0.0F, List.of()));
      return this;
   }

   public Screen choice(String key, String label, List<String[]> options, String initialId) {
      this.inputs.add(new Screen.Input(Screen.Kind.CHOICE, key, label, initialId, 0, 0.0F, 0.0F, 0.0F, options));
      return this;
   }

   public Screen submit(Material icon, String label, String tooltip, Screen.Handler h) {
      this.buttons.add(new Screen.Btn(icon, null, label, tooltip, h));
      return this;
   }

   public Screen tile(String glyph, Material icon, String label, String tooltip, Consumer<Player> h) {
      this.buttons.add(new Screen.Btn(icon, glyph, label, tooltip, h == null ? null : (p, a) -> h.accept(p)));
      return this;
   }

   public Screen submit(Material icon, String label, Screen.Handler h) {
      return this.submit(icon, label, null, h);
   }

   public Screen button(Material icon, String label, String tooltip, Consumer<Player> h) {
      this.buttons.add(new Screen.Btn(icon, null, label, tooltip, h == null ? null : (p, a) -> h.accept(p)));
      return this;
   }

   public Screen button(Material icon, String label, Consumer<Player> h) {
      return this.button(icon, label, null, h);
   }

   public Screen columns(int n) {
      this.columns = Math.max(1, Math.min(4, n));
      return this;
   }

   public Screen width(int w) {
      this.width = Math.max(200, Math.min(600, w));
      return this;
   }

   public Screen back(String label, Consumer<Player> h) {
      this.exitLabel = "← " + label;
      this.exitHandler = (p, a) -> h.accept(p);
      return this;
   }

   /** Кнопка выхода с произвольной подписью (без «←»); h == null — просто закрыть. */
   public Screen exit(String label, Consumer<Player> h) {
      this.exitLabel = label;
      this.exitHandler = h == null ? null : (p, a) -> h.accept(p);
      return this;
   }

   Screen.Handler exitHandler() {
      return this.exitHandler;
   }

   public void show(Player p) {
      // с модом CivNext (протокол 5) — экран мода; иначе нативные диалоги Paper; клиентам старше 1.21.6 — меню в сундуке
      if (Ui.mod != null && Ui.mod.active(p)) {
         Ui.mod.show(p, this);
      } else if (Ui.chestMenus() || !Ui.modern(p)) {
         // без мода окна — настоящие предметы в сундуке (ui.chest-menus: true); диалоги Paper — по настройке false
         this.showChest(p);
      } else {
         this.showDialog(p);
      }
   }

   private static Component c(String s) {
      return Ui.c(s);
   }

   /** Значок заголовка по ключевому слову (если окно не задало свой): первый подходящий. */
   private static final String[][] TITLE_GLYPHS = {
      {"книга", "book"}, {"профиль", "user"}, {"как играть", "help"}, {"проводник", "guide"}, {"управляющ", "steward"},
      {"задани", "quests"}, {"рецепт", "recipes"}, {"бафф", "buffs"}, {"настройк", "settings"}, {"обмен", "exchange"},
      {"технолог", "flask"}, {"исследова", "flask"}, {"наук", "flask"}, {"библиотек", "book"}, {"банк", "treasury"},
      {"казн", "treasury"}, {"рынок", "coin"}, {"аукцион", "coin"}, {"торгов", "coin"}, {"брокер", "coin"},
      {"лагерь", "camp"}, {"постройк", "build"}, {"здани", "build"}, {"строител", "build"}, {"чудес", "star"},
      {"побед", "star"}, {"культур", "culture"}, {"религ", "heart"}, {"храм", "heart"}, {"арен", "sword"},
      {"босс", "sword"}, {"войн", "sword"}, {"осад", "sword"}, {"подземель", "sword"}, {"защит", "shield"},
      {"цивилизац", "civ"}, {"импери", "civ"}, {"провинци", "civ"}, {"капитоли", "civ"}, {"город", "town"},
      {"ратуш", "town"}, {"жител", "users"}, {"мир", "world"}, {"карт", "world"}, {"время", "clock"}
   };

   static String autoGlyph(String title) {
      String s = title == null ? "" : title.replaceAll("§.", "").toLowerCase(java.util.Locale.ROOT);
      for (String[] e : TITLE_GLYPHS) {
         if (s.contains(e[0])) {
            return e[1];
         }
      }
      return null;
   }

   private Material firstCardIcon() {
      for (Screen.Block b : this.body) {
         if (b instanceof Screen.Card cd) {
            return cd.icon().getType();
         }
      }
      return null;
   }

   /** Ширина сетки кнопок окна: по ней выравниваются панели текста. */
   private int buttonWidth() {
      int w = this.columns >= 3 ? (this.width - 20) / this.columns : (this.columns == 2 ? (this.width - 10) / 2 : this.width - 20);
      return Math.max(80, w);
   }

   private int gridWidth() {
      return this.buttons.isEmpty() ? this.width - 20 : this.columns * this.buttonWidth() + (this.columns - 1) * 2;
   }

   /** Значок карточки: голова игрока, спрайт предмета или null. */
   private static Component cardIcon(ItemStack st) {
      if (st.getType() == Material.PLAYER_HEAD && st.getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta sm && sm.getOwningPlayer() != null) {
         String name = sm.getOwningPlayer().getName();
         return Component.object(
            name != null
               ? net.kyori.adventure.text.object.ObjectContents.playerHead(name)
               : net.kyori.adventure.text.object.ObjectContents.playerHead(sm.getOwningPlayer().getUniqueId())
         );
      }

      return Sprites.of(st.getType());
   }

   /** Тело окна в стиле HUD: подряд идущий текст — одна панель, каждая карточка — своя панель. */
   private List<DialogBody> styledBody(boolean sprites) {
      List<DialogBody> out = new ArrayList<>();
      int w = this.gridWidth();
      DialogKit.Panel cur = null;

      for (Screen.Block b : this.body) {
         switch (b) {
            case Screen.Head h:
               cur = cur == null ? new DialogKit.Panel(w) : cur;
               cur.head(h.text());
               break;
            case Screen.Text t:
               cur = cur == null ? new DialogKit.Panel(w) : cur;
               cur.text(t.text());
               break;
            case Screen.Gap g:
               if (cur != null && !cur.isEmpty()) {
                  cur.blank();
               }
               break;
            case Screen.Card cd:
               if (cur != null && !cur.isEmpty()) {
                  out.add(cur.body());
               }
               cur = null;
               Component icon = sprites ? cardIcon(cd.icon()) : null;
               out.add(new DialogKit.Panel(w).card(icon, icon == null ? 0 : Sprites.ADVANCE, cd.title(), cd.lines()).body());
               break;
            default:
               throw new MatchException(null, null);
         }
      }

      if (cur != null && !cur.isEmpty()) {
         out.add(cur.body());
      }

      return out;
   }

   private List<DialogBody> plainBody() {
      List<DialogBody> bodies = new ArrayList<>();

      for (Screen.Block b : this.body) {
         switch (b) {
            case Screen.Head h:
               bodies.add(DialogBody.plainMessage(c("§e§l" + h.text()), this.width));
               break;
            case Screen.Text t:
               bodies.add(DialogBody.plainMessage(c(t.text()), this.width));
               break;
            case Screen.Gap g:
               bodies.add(DialogBody.plainMessage(c(" "), this.width));
               break;
            case Screen.Card cd:
               ItemStack ic = cd.icon().clone();
               ic.editMeta(m -> {
                  m.displayName(c(cd.title()).decoration(TextDecoration.ITALIC, false));
                  m.lore(cd.lines().stream().map(x -> c(x).decoration(TextDecoration.ITALIC, false)).toList());
               });
               List<String> desc = new ArrayList<>();
               desc.add(cd.title());
               int shown = Math.min(2, cd.lines().size());
               desc.addAll(cd.lines().subList(0, shown));
               if (cd.lines().size() > shown) {
                  desc.add("§8наведите на иконку — подробности");
               }

               bodies.add(
                  DialogBody.item(ic)
                     .description(DialogBody.plainMessage(c(String.join("\n", desc)), this.width - 40))
                     .showDecorations(false)
                     .showTooltip(true)
                     .width(16)
                     .height(16)
                     .build()
               );
               break;
            default:
               throw new MatchException(null, null);
         }
      }

      return bodies;
   }

   private void showDialog(Player p) {
      // с ресурспаком — оформление плашками HUD (DialogKit), без него — обычный текст и предметы
      boolean styled = PackHud.hasPack(p);
      boolean sprites = Ui.sprites(p);
      List<DialogBody> bodies = styled ? this.styledBody(sprites) : this.plainBody();
      List<DialogInput> ins = new ArrayList<>();

      for (Screen.Input in : this.inputs) {
         Component label = styled ? DialogKit.text(in.label()) : c(in.label());
         switch (in.kind()) {
            case TEXT:
               ins.add(DialogInput.text(in.key(), label).initial(in.initial()).maxLength(in.max()).width(this.width - 50).build());
               break;
            case SLIDER:
               ins.add(
                  DialogInput.numberRange(in.key(), label, in.min(), in.top())
                     .step(in.step())
                     .initial(Float.parseFloat(in.initial()))
                     .width(this.width - 50)
                     .build()
               );
               break;
            case CHECK:
               ins.add(DialogInput.bool(in.key(), label).initial(Boolean.parseBoolean(in.initial())).build());
               break;
            case CHOICE:
               List<OptionEntry> es = new ArrayList<>();

               for (String[] o : in.options()) {
                  es.add(OptionEntry.create(o[0], styled ? DialogKit.text(o[1]) : c(o[1]), o[0].equals(in.initial())));
               }

               ins.add(DialogInput.singleOption(in.key(), label, es).width(this.width - 50).build());
         }
      }

      List<ActionButton> ab = new ArrayList<>();

      for (Screen.Btn b : this.buttons) {
         Component text = styled ? DialogKit.text(b.label()) : c(b.label());
         Component icon = null;
         if (styled && b.glyph() != null && HudGlyphs.hasIcon(b.glyph())) {
            icon = HudGlyphs.menuIcon(b.glyph());
         } else if (sprites && b.icon() != null) {
            icon = Sprites.of(b.icon());
         }

         Component label = icon == null ? text : Component.empty().append(icon).append(Component.text("  ")).append(text);
         ab.add(
            ActionButton.builder(label)
               .tooltip(b.tooltip() == null ? null : (styled ? DialogKit.text(b.tooltip(), DialogKit.MUTED) : c(b.tooltip())))
               .width(this.buttonWidth())
               .action(b.handler() == null ? null : Ui.customAction((pl, view) -> b.handler().run(pl, new Screen.Answers(view, Map.of()))))
               .build()
         );
      }

      Builder exit = ActionButton.builder(styled ? DialogKit.text("§7" + this.exitLabel) : c("§7" + this.exitLabel)).width(150);
      if (this.exitHandler != null) {
         exit.action(Ui.customAction((pl, view) -> this.exitHandler.run(pl, new Screen.Answers(view, Map.of()))));
      }

      Component titleC = c(this.title);
      if (styled) {
         Component ti = null;
         int adv = 0;
         String glyph = this.titleGlyph != null ? this.titleGlyph : (this.titleIcon == null ? autoGlyph(this.title) : null);
         Material item = this.titleIcon != null ? this.titleIcon : this.firstCardIcon();
         if (glyph != null && DialogKit.hudIcon(glyph) != null) {
            ti = DialogKit.hudIcon(glyph);
            adv = DialogKit.hudIconAdvance(glyph);
         } else if (sprites && item != null && Sprites.has(item)) {
            ti = Sprites.of(item);
            adv = Sprites.ADVANCE;
         }

         titleC = DialogKit.title(this.title, ti, adv);
      }

      // окно только с текстом (без кнопок) — уведомление с одной кнопкой: multiAction с пустым списком Paper не принимает
      ActionButton exitButton = exit.build();
      DialogType type = ab.isEmpty() ? DialogType.notice(exitButton) : DialogType.multiAction(ab).columns(this.columns).exitAction(exitButton).build();
      Component finalTitle = titleC;
      Dialog d = Dialog.create(
         f -> ((io.papermc.paper.registry.data.dialog.DialogRegistryEntry.Builder)f.empty())
            .base(
               DialogBase.builder(finalTitle)
                  .externalTitle(c(this.title))
                  .canCloseWithEscape(true)
                  .pause(false)
                  .body(bodies)
                  .inputs(ins)
                  .afterAction(DialogAfterAction.CLOSE)
                  .build()
            )
            .type(type)
      );
      p.showDialog(d);
   }
   // ------------------------------------------------------------------ окно-сундук (без мода)

   private static Component loreLine(String legacy) {
      return Ui.c(legacy).decoration(TextDecoration.ITALIC, false);
   }

   private static List<Component> loreOf(List<String> lines) {
      List<Component> out = new ArrayList<>();
      for (String l : lines) {
         for (String part : l.split("\n", -1)) {
            if (part.isBlank()) {
               out.add(Component.empty());
            } else {
               for (String w : GuiArt.wrap(part, 230)) {
                  out.add(loreLine(w));
               }
            }
         }
      }

      return out;
   }

   private static ItemStack named(ItemStack base, String name, List<Component> lore) {
      ItemStack st = base.clone();
      st.editMeta(m -> {
         m.displayName(loreLine(name));
         m.lore(lore);
         m.addItemFlags(org.bukkit.inventory.ItemFlag.values());
      });
      return st;
   }

   /** Значок кнопки без своего предмета — по подписи. */
   private static Material guessIcon(String label) {
      String s = label == null ? "" : label.replaceAll("§.", "").toLowerCase(java.util.Locale.ROOT);
      if (s.startsWith("← ") || s.startsWith("назад") || s.contains("назад")) {
         return Material.ARROW;
      } else if (s.startsWith("?") || s.contains("вики")) {
         return Material.KNOWLEDGE_BOOK;
      } else if (s.contains("постро")) {
         return Material.BRICKS;
      } else if (s.contains("город")) {
         return Material.BEACON;
      } else if (s.contains("налог") || s.contains("казн") || s.contains("монет")) {
         return Material.GOLD_INGOT;
      } else if (s.contains("исслед") || s.contains("технолог")) {
         return Material.ENCHANTING_TABLE;
      } else if (s.contains("отмена") || s.contains("закрыть")) {
         return Material.BARRIER;
      } else if (s.contains("подтверд") || s.contains("да") && s.length() < 12 || s.startsWith("✔")) {
         return Material.LIME_DYE;
      }

      return Material.PAPER;
   }

   private void showChest(Player p) {
      Map<String, String> values = new LinkedHashMap<>();
      for (Screen.Input in : this.inputs) {
         values.put(in.key(), in.initial());
      }

      this.showChest(p, values);
   }

   private void showChest(Player p, Map<String, String> values) {
      List<ChestView.Entry> info = new ArrayList<>();
      List<String> cur = new ArrayList<>();
      String[] head = {null};
      Runnable flush = () -> {
         while (!cur.isEmpty() && cur.get(cur.size() - 1).isBlank()) {
            cur.remove(cur.size() - 1);
         }

         while (!cur.isEmpty() && cur.get(0).isBlank()) {
            cur.remove(0);
         }

         if (!cur.isEmpty() || head[0] != null) {
            List<Component> lore = loreOf(cur);
            int part = 0;
            for (int from = 0; from < Math.max(1, lore.size()); from += 22) {
               List<Component> chunk = lore.subList(from, Math.min(lore.size(), from + 22));
               String name = (head[0] == null ? "§eИнформация" : "§e" + head[0]) + (part > 0 ? " §8(продолжение)" : "");
               info.add(new ChestView.Entry(named(new ItemStack(head[0] == null ? Material.PAPER : Material.BOOK), name, chunk), null));
               part++;
            }
         }

         cur.clear();
         head[0] = null;
      };

      for (Screen.Block b : this.body) {
         switch (b) {
            case Screen.Head h -> {
               flush.run();
               head[0] = h.text();
            }
            case Screen.Text t -> cur.addAll(List.of(t.text().split("\n", -1)));
            case Screen.Gap gp -> cur.add("");
            case Screen.Card cd -> {
               flush.run();
               info.add(new ChestView.Entry(named(cd.icon(), cd.title(), loreOf(cd.lines())), null));
            }
         }
      }

      flush.run();
      List<ChestView.Entry> actions = new ArrayList<>();
      for (Screen.Input in : this.inputs) {
         String shown = in.kind() == Screen.Kind.CHECK ? (Boolean.parseBoolean(values.get(in.key())) ? "§aвключено" : "§cвыключено") : "§f" + values.get(in.key());
         ItemStack st = named(
            new ItemStack(in.kind() == Screen.Kind.CHECK ? Material.LEVER : Material.WRITABLE_BOOK),
            in.label(),
            loreOf(List.of("§7Сейчас: " + shown, "", in.kind() == Screen.Kind.CHECK ? "§e▶ Клик — переключить" : "§e▶ Клик — ввести в чат"))
         );
         actions.add(new ChestView.Entry(st, pl -> {
            if (in.kind() == Screen.Kind.CHECK) {
               values.put(in.key(), String.valueOf(!Boolean.parseBoolean(values.get(in.key()))));
               this.showChest(pl, values);
               return;
            }

            pl.closeInventory();
            String q = in.label();
            if (in.kind() == Screen.Kind.CHOICE) {
               StringBuilder sb = new StringBuilder(in.label() + " — варианты:");
               for (String[] o : in.options()) {
                  sb.append(' ').append(o[0]);
               }

               q = sb.toString();
            } else if (in.kind() == Screen.Kind.SLIDER) {
               q = in.label() + " (" + Msg.num(in.min()) + "–" + Msg.num(in.top()) + ")";
            }

            Ui.ask(pl, q, (x, v) -> {
               values.put(in.key(), v);
               this.showChest(x, values);
            }, () -> this.showChest(pl, values));
         }));
      }

      for (Screen.Btn b : this.buttons) {
         List<String> tip = new ArrayList<>();
         if (b.tooltip() != null && !b.tooltip().isBlank()) {
            tip.add(b.tooltip());
            tip.add("");
         }

         tip.add(b.handler() == null ? "§8Сейчас недоступно" : "§e▶ Клик");
         ItemStack st = named(new ItemStack(b.icon() == null ? guessIcon(b.label()) : b.icon()), b.label(), loreOf(tip));
         actions.add(
            new ChestView.Entry(
               st,
               b.handler() == null ? null : pl -> {
                  pl.closeInventory();
                  Ui.runSafe(() -> b.handler().run(pl, new Screen.Answers(null, values)), pl);
               }
            )
         );
      }

      Runnable back = this.exitHandler == null ? null : () -> this.exitHandler.run(p, new Screen.Answers(null, values));
      String label = this.exitLabel.replaceAll("^[←\\s]+", "").replaceAll("§.", "");
      new ChestView(p, Ui.c(this.title), ChestView.layout(info, actions), back, label.isBlank() ? "Назад" : label);
   }
   // ------------------------------------------------------------------ экран мода (протокол 5)

   private static String itemId(Material m) {
      return m == null ? null : "minecraft:" + m.name().toLowerCase(java.util.Locale.ROOT);
   }

   /** Описание окна для мода; обработчики кнопок — в handlers по порядку (номер кнопки в «sact»). */
   com.google.gson.JsonObject modJson(int sid, List<Screen.Handler> handlers) {
      com.google.gson.JsonObject o = new com.google.gson.JsonObject();
      o.addProperty("k", "screen");
      o.addProperty("sid", sid);
      o.addProperty("title", this.title);
      String glyph = this.titleGlyph != null ? this.titleGlyph : (this.titleIcon == null ? autoGlyph(this.title) : null);
      if (glyph != null && HudGlyphs.hasIcon(glyph)) {
         o.addProperty("glyph", glyph);
      }

      Material ti = this.titleIcon != null ? this.titleIcon : this.firstCardIcon();
      o.addProperty("icon", itemId(ti));
      o.addProperty("cols", this.columns);
      o.addProperty("width", this.width);
      o.addProperty("exit", this.exitLabel);
      o.addProperty("back", this.exitHandler != null);
      com.google.gson.JsonArray body = new com.google.gson.JsonArray();
      for (Screen.Block b : this.body) {
         com.google.gson.JsonObject j = new com.google.gson.JsonObject();
         switch (b) {
            case Screen.Head h -> {
               j.addProperty("t", "h");
               j.addProperty("s", h.text());
            }
            case Screen.Text t -> {
               j.addProperty("t", "t");
               j.addProperty("s", t.text());
            }
            case Screen.Gap g -> j.addProperty("t", "g");
            case Screen.Card cd -> {
               j.addProperty("t", "c");
               j.addProperty("icon", itemId(cd.icon().getType()));
               if (cd.icon().getType() == Material.PLAYER_HEAD && cd.icon().getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta sm && sm.getOwningPlayer() != null) {
                  j.addProperty("head", sm.getOwningPlayer().getName());
               }

               j.addProperty("title", cd.title());
               com.google.gson.JsonArray lines = new com.google.gson.JsonArray();
               cd.lines().forEach(lines::add);
               j.add("lines", lines);
            }
         }

         body.add(j);
      }

      o.add("body", body);
      com.google.gson.JsonArray ins = new com.google.gson.JsonArray();
      for (Screen.Input in : this.inputs) {
         com.google.gson.JsonObject j = new com.google.gson.JsonObject();
         j.addProperty("t", in.kind().name().toLowerCase(java.util.Locale.ROOT));
         j.addProperty("key", in.key());
         j.addProperty("label", in.label());
         j.addProperty("init", in.initial());
         switch (in.kind()) {
            case TEXT -> j.addProperty("max", in.max());
            case SLIDER -> {
               j.addProperty("min", in.min());
               j.addProperty("top", in.top());
               j.addProperty("step", in.step());
            }
            case CHOICE -> {
               com.google.gson.JsonArray opts = new com.google.gson.JsonArray();
               for (String[] op : in.options()) {
                  com.google.gson.JsonArray pair = new com.google.gson.JsonArray();
                  pair.add(op[0]);
                  pair.add(op[1]);
                  opts.add(pair);
               }

               j.add("opts", opts);
            }
            default -> {
            }
         }

         ins.add(j);
      }

      o.add("inputs", ins);
      com.google.gson.JsonArray btns = new com.google.gson.JsonArray();
      for (Screen.Btn b : this.buttons) {
         com.google.gson.JsonObject j = new com.google.gson.JsonObject();
         j.addProperty("label", b.label());
         j.addProperty("tip", b.tooltip());
         if (b.glyph() != null && HudGlyphs.hasIcon(b.glyph())) {
            j.addProperty("glyph", b.glyph());
         }

         j.addProperty("icon", itemId(b.icon()));
         j.addProperty("on", b.handler() != null);
         btns.add(j);
         handlers.add(b.handler());
      }

      o.add("buttons", btns);
      return o;
   }

   public static final class Answers {
      private final DialogResponseView view;
      private final Map<String, String> fallback;

      Answers(DialogResponseView view, Map<String, String> fallback) {
         this.view = view;
         this.fallback = fallback;
      }

      public String text(String key) {
         String v = this.view != null ? this.view.getText(key) : this.fallback.get(key);
         return v == null ? "" : v.trim();
      }

      public double num(String key) {
         if (this.view != null) {
            Float f = this.view.getFloat(key);
            if (f != null) {
               return f.floatValue();
            }
         }

         try {
            return Double.parseDouble(this.fallback.getOrDefault(key, "0").replace(',', '.'));
         } catch (NumberFormatException e) {
            return 0.0;
         }
      }

      public boolean bool(String key) {
         if (this.view == null) {
            return Boolean.parseBoolean(this.fallback.get(key));
         }

         Boolean b = this.view.getBoolean(key);
         return b != null && b;
      }

      public String choice(String key) {
         return this.text(key);
      }
   }

   private sealed interface Block permits Screen.Head, Screen.Text, Screen.Card, Screen.Gap {
   }

   private record Btn(Material icon, String glyph, String label, String tooltip, Screen.Handler handler) {
   }

   private record Card(ItemStack icon, String title, List<String> lines) implements Screen.Block {
   }

   private record Gap() implements Screen.Block {
   }

   @FunctionalInterface
   public interface Handler {
      void run(Player var1, Screen.Answers var2);
   }

   private record Head(String text) implements Screen.Block {
   }

   private record Input(Screen.Kind kind, String key, String label, String initial, int max, float min, float top, float step, List<String[]> options) {
   }

   private enum Kind {
      TEXT,
      SLIDER,
      CHECK,
      CHOICE;
   }

   private record Text(String text) implements Screen.Block {
   }
}
