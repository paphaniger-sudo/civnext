package dev.civnext.paper.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.TechTree;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import dev.civnext.paper.civ.ResearchActions;
import dev.civnext.paper.civ.TalentService;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

/**
 * Древо технологий в клиентском моде «CivNext Tree» (Fabric 26.2) — см. spec.md. Канал civnext:tree, JSON.
 *
 * <p>Клиент → сервер: hello {proto, mod}; act {a: start|switch|confirm|queue, id}; view {on};
 * с протокола 2 — таланты: tview {on}, tact {level, choice}; сервер → клиент: tdef, tstate, topen, tclose.
 * Сервер → клиент: def (описание древа и раскладка, кэш по hash), state (статусы, цены, казна, исследование —
 * для этого игрока), open {focus, hash}, close.
 *
 * <p>Мод шлёт только намерения: все проверки — здесь и в ResearchActions/ResearchService. Без мода (или с другой версией
 * протокола) древо открывается окном-сундуком TechChest.
 */
public final class TreeModService implements Listener, PluginMessageListener {
   public static final String CHANNEL = "civnext:tree";
   public static final int PROTO = 5;
   /** Младший поддерживаемый протокол: в нём есть древо, но нет экрана талантов (таланты — окном-сундуком). */
   public static final int MIN_PROTO = 1;
   /** Не чаще раза в 30 минут — подсказка «поставьте мод» игроку без мода. */
   private static final long HINT_EVERY_MS = 30 * 60 * 1000L;
   /** Действий от игрока в секунду, не больше. */
   private static final int MAX_ACTS_PER_SEC = 20;
   private final CivContext ctx;
   private final Map<UUID, Client> clients = new ConcurrentHashMap<>();
   private final Map<UUID, Long> hinted = new ConcurrentHashMap<>();
   private String defJson;
   private String defHash;
   private TechTree defFor;

   /** Клиент с модом: версия, отправленное описание, открыт ли экран, режим подтверждения, последнее состояние. */
   private static final class Client {
      int proto;
      String mod = "";
      String sentHash;
      boolean viewing;
      String civ;
      String confirm;
      long confirmAt;
      String lastState;
      /** Открыт экран талантов, для какой цивилизации, отправленное описание и последнее состояние. */
      boolean talents;
      String tciv;
      boolean tdefSent;
      /** Цивилизация, для которой открыт экран наций. */
      String nciv;
      String tLast;
      final Deque<Long> acts = new ArrayDeque<>();
   }

   public TreeModService(CivContext ctx) {
      this.ctx = ctx;
   }

   public void install(Plugin plugin) {
      Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
      Bukkit.getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
      Bukkit.getPluginManager().registerEvents(this, plugin);
      this.ctx.researchActions.onChange(this::civChanged);
      this.ctx.talents.onChange(this::talentsChanged);
      this.ctx.nations.onChange(c -> Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         for (Map.Entry<UUID, Client> e : this.clients.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && c.key().equals(e.getValue().nciv)) {
               this.sendRaw(p, this.nationState(p, c, null).toString());
            }
         }
      }));
      // живые обновления: раз в 5 с всем, у кого открыт экран (и сразу — по событиям через civChanged)
      Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 100L);
   }

   // ------------------------------------------------------------------ состояние клиентов

   /** У игрока мод подходящей версии. */
   public boolean has(Player p) {
      Client c = this.clients.get(p.getUniqueId());
      return c != null && c.proto >= MIN_PROTO && c.proto <= PROTO;
   }

   /** У игрока мод с экраном талантов (протокол 2+). */
   public boolean hasTalents(Player p) {
      Client c = this.clients.get(p.getUniqueId());
      return c != null && c.proto >= 2 && c.proto <= PROTO;
   }

   public String modVersion(Player p) {
      Client c = this.clients.get(p.getUniqueId());
      return c == null ? null : c.mod;
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.clients.remove(e.getPlayer().getUniqueId());
   }

   @Override
   public void onPluginMessageReceived(String channel, Player p, byte[] data) {
      if (!CHANNEL.equals(channel)) {
         return;
      }

      JsonObject o;
      try {
         o = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
      } catch (RuntimeException e) {
         return;
      }

      String k = str(o, "k");
      switch (k) {
         case "hello" -> {
            Client c = this.clients.computeIfAbsent(p.getUniqueId(), u -> new Client());
            c.proto = o.has("proto") ? o.get("proto").getAsInt() : 0;
            c.mod = str(o, "mod");
            c.sentHash = null;
            c.tdefSent = false;
            if (c.proto < MIN_PROTO || c.proto > PROTO) {
               Msg.info(p, "Мод древа технологий устарел (протокол " + c.proto + ", нужен " + PROTO + "). Обновите: " + this.link());
            } else if (c.proto < PROTO) {
               Msg.info(p, "Вышла новая версия мода CivNext Tree (новые экраны меню). Обновите: " + this.link());
            }

            if (c.proto >= 5) {
               // мод узнаёт протокол сервера: окна, HUD и меню клавиши G — его экранами
               // с задержкой: hello приходит раньше, чем Paper примет регистрацию канала клиентом, и ответ сразу теряется
               JsonObject w = new JsonObject();
               w.addProperty("k", "welcome");
               w.addProperty("proto", PROTO);
               Bukkit.getScheduler().runTaskLater(this.ctx.plugin, () -> {
                  if (p.isOnline()) {
                     this.send(p, w);
                     this.ctx.hud.refresh(p);
                  }
               }, 20L);
            }
         }
         case "view" -> {
            Client c = this.clients.get(p.getUniqueId());
            if (c != null) {
               c.viewing = o.has("on") && o.get("on").getAsBoolean();
               if (!c.viewing) {
                  c.confirm = null;
               }
            }
         }
         case "act" -> this.act(p, str(o, "a"), str(o, "id"));
         case "tview" -> {
            Client c = this.clients.get(p.getUniqueId());
            if (c != null) {
               c.talents = o.has("on") && o.get("on").getAsBoolean();
            }
         }
         case "tact" -> this.talentAct(p, num(o, "level"), num(o, "choice"));
         case "nact" -> this.nationAct(p, str(o, "id"));
         case "cact" -> this.cardAct(p, str(o, "key"));
         case "menu" -> {
            Client cl = this.clients.get(p.getUniqueId());
            if (cl != null && this.hasScreens(p) && allowAct(cl)) {
               Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> this.ctx.modUi.quick(p), p));
            }
         }
         case "sact" -> {
            Client cl = this.clients.get(p.getUniqueId());
            if (cl != null && this.hasScreens(p) && allowAct(cl)) {
               this.ctx.modUi.onAct(p, o);
            }
         }
         default -> {
         }
      }
   }

   private static String str(JsonObject o, String key) {
      return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
   }

   private static int num(JsonObject o, String key) {
      try {
         return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsInt() : 0;
      } catch (RuntimeException e) {
         return 0;
      }
   }

   private void send(Player p, JsonObject o) {
      p.sendPluginMessage(this.ctx.plugin, CHANNEL, o.toString().getBytes(StandardCharsets.UTF_8));
   }

   private void sendRaw(Player p, String json) {
      p.sendPluginMessage(this.ctx.plugin, CHANNEL, json.getBytes(StandardCharsets.UTF_8));
   }

   // ------------------------------------------------------------------ открытие

   /** Открыть экран мода с фокусом на исследуемой (или первой доступной) технологии. */
   public void open(Player p, Civilization civ) {
      Client c = this.clients.get(p.getUniqueId());
      if (c == null || !this.has(p)) {
         return;
      }

      TechTree tr = this.ctx.research.tree();
      this.ensureDef(tr);
      if (!this.defHash.equals(c.sentHash)) {
         this.sendRaw(p, this.defJson);
         c.sentHash = this.defHash;
      }

      c.civ = civ.key();
      c.confirm = null;
      c.viewing = true;
      c.lastState = null;
      this.sendState(p, c, civ, null);
      String focus = civ.researching();
      if (focus == null) {
         focus = tr.all().stream().filter(t -> !civ.hasTech(t.id()) && this.ctx.research.blocker(t, civ) == null).map(TechTree.Tech::id).findFirst().orElse(null);
      }

      JsonObject o = new JsonObject();
      o.addProperty("k", "open");
      o.addProperty("focus", focus);
      o.addProperty("hash", this.defHash);
      this.send(p, o);
   }

   /** Подсказка игроку без мода (окно-сундук): ссылка на мод, не чаще раза в 30 минут; только клиентам 26.2. */
   public void hint(Player p) {
      if (!Ui.sprites(p) || this.link() == null) {
         return;
      }

      long now = System.currentTimeMillis();
      Long last = this.hinted.get(p.getUniqueId());
      if (last != null && now - last < HINT_EVERY_MS) {
         return;
      }

      this.hinted.put(p.getUniqueId(), now);
      Msg.info(p, "Для удобного древа технологий (тянуть мышью, подсказки по всему экрану) поставьте мод: " + this.link());
   }

   // ------------------------------------------------------------------ описание древа

   private synchronized void ensureDef(TechTree tr) {
      if (this.defJson != null && this.defFor == tr) {
         return;
      }

      TechArt.Layout l = TechArt.layout(tr);
      JsonObject o = new JsonObject();
      o.addProperty("k", "def");
      o.addProperty("proto", PROTO);
      JsonArray eras = new JsonArray();
      int maxEra = tr.all().stream().mapToInt(TechTree.Tech::era).max().orElse(0);
      for (int e = 0; e <= maxEra; e++) {
         eras.add(tr.eraName(e));
      }

      o.add("eras", eras);
      JsonArray cats = new JsonArray();
      for (Map.Entry<TechArt.Cat, int[]> e : l.lanes().entrySet()) {
         JsonObject cat = new JsonObject();
         cat.addProperty("id", e.getKey().name());
         cat.addProperty("name", e.getKey().title);
         cat.addProperty("rgb", String.format("%06X", e.getKey().rgb));
         cat.addProperty("row0", e.getValue()[0]);
         cat.addProperty("row1", e.getValue()[1]);
         cats.add(cat);
      }

      o.add("cats", cats);
      // столбцы эпох: первый столбец сетки каждой эпохи (подписи над полем)
      JsonArray eraCols = new JsonArray();
      for (int e = 0; e <= maxEra; e++) {
         int era = e;
         eraCols.add(l.pos().entrySet().stream().filter(x -> tr.get(x.getKey()).era() == era).mapToInt(x -> x.getValue()[0]).min().orElse(-1));
      }

      o.add("eraCols", eraCols);
      JsonArray techs = new JsonArray();
      List<TechTree.Tech> all = new ArrayList<>(tr.all());
      all.sort(Comparator.comparing(TechTree.Tech::id));
      for (TechTree.Tech t : all) {
         int[] pos = l.pos().get(t.id());
         if (pos == null) {
            continue;
         }

         JsonObject j = new JsonObject();
         j.addProperty("id", t.id());
         j.addProperty("name", t.name());
         j.addProperty("era", t.era());
         j.addProperty("cat", l.cat().get(t.id()).name());
         j.addProperty("col", pos[0]);
         j.addProperty("row", pos[1]);
         j.addProperty("icon", iconItem(TechArt.ICONS.get(t.id())));
         j.addProperty("wonder", t.wonder());
         JsonArray req = new JsonArray();
         t.requires().forEach(req::add);
         j.add("requires", req);
         techs.add(j);
      }

      o.add("techs", techs);
      o.addProperty("cols", l.cols());
      o.addProperty("rows", l.rows());
      String body = o.toString();
      this.defHash = sha1(body).substring(0, 16);
      o.addProperty("hash", this.defHash);
      this.defJson = o.toString();
      this.defFor = tr;
   }

   /** Имя текстуры из TechArt.ICONS → id предмета для клиента (tnt_side → tnt, compass_00 → compass…). */
   static String iconItem(String tex) {
      if (tex == null) {
         return "minecraft:paper";
      }

      String s = tex.replaceAll("_(side|front|top|standby|\\d\\d)$", "");
      return "minecraft:" + s;
   }

   private static String sha1(String s) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8)));
      } catch (NoSuchAlgorithmException e) {
         return Integer.toHexString(s.hashCode());
      }
   }

   // ------------------------------------------------------------------ состояние

   private JsonObject state(Player p, Client cl, Civilization c, String msg) {
      TechTree tr = this.ctx.research.tree();
      ResearchActions ra = this.ctx.researchActions;
      JsonObject o = new JsonObject();
      o.addProperty("k", "state");
      o.addProperty("civ", c.name());
      o.addProperty("canResearch", ra.canResearch(p));
      o.addProperty("treasury", Math.round(c.treasury()));
      o.addProperty("beakersPerHour", Math.round(this.ctx.research.beakersPerHour(c) * 100.0) / 100.0);
      TechTree.Tech cur = c.researching() == null ? null : tr.get(c.researching());
      o.addProperty("researching", cur == null ? null : cur.id());
      o.addProperty("progress", cur == null ? 0.0 : Math.min(1.0, c.researchProgress() / Math.max(1.0, this.ctx.research.beakerCost(cur, c))));
      o.addProperty("eta", cur == null ? "" : this.ctx.research.eta(c));
      JsonArray q = new JsonArray();
      c.researchQueue().forEach(q::add);
      o.add("queue", q);
      o.addProperty("open", c.techs().size());
      o.addProperty("total", tr.all().size());
      JsonObject nodes = new JsonObject();
      for (TechTree.Tech t : tr.all()) {
         JsonObject n = new JsonObject();
         int s = ra.status(c, t);
         n.addProperty("s", s);
         if (s != ResearchActions.LEARNED) {
            n.addProperty("coins", Math.round(this.ctx.research.coinCost(t, c)));
            n.addProperty("beakers", Math.round(this.ctx.research.beakerCost(t, c)));
         }

         if (s == ResearchActions.LOCKED) {
            n.addProperty("block", this.ctx.research.blocker(t, c));
         }

         nodes.add(t.id(), n);
      }

      o.add("nodes", nodes);
      o.addProperty("confirm", cl.confirm);
      o.addProperty("msg", msg);
      return o;
   }

   private void sendState(Player p, Client cl, Civilization c, String msg) {
      JsonObject o = this.state(p, cl, c, msg);
      String sig = o.toString();
      if (msg == null && sig.equals(cl.lastState)) {
         return;
      }

      cl.lastState = msg == null ? sig : null;
      this.sendRaw(p, sig);
   }

   /** Исследования цивилизации изменились — обновить открытые экраны её жителей. */
   public void civChanged(Civilization c) {
      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         for (Map.Entry<UUID, Client> e : this.clients.entrySet()) {
            Client cl = e.getValue();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && cl.viewing && c.key().equals(cl.civ)) {
               this.sendState(p, cl, c, null);
            }
         }
      });
   }

   private void tick() {
      long now = System.currentTimeMillis();
      for (Map.Entry<UUID, Client> e : this.clients.entrySet()) {
         Client cl = e.getValue();
         Player p = Bukkit.getPlayer(e.getKey());
         if (p != null && cl.talents) {
            // экран талантов: уровень культуры столицы и выбор других лидеров
            Civilization tc = this.civOf(p);
            if (tc == null || !tc.key().equals(cl.tciv)) {
               cl.talents = false;
               JsonObject o = new JsonObject();
               o.addProperty("k", "tclose");
               this.send(p, o);
            } else {
               this.sendTalentState(p, cl, tc, null);
            }
         }

         if (p == null || !cl.viewing) {
            continue;
         }

         Civilization c = this.civOf(p);
         if (c == null || !c.key().equals(cl.civ)) {
            this.close(p, cl, "Древо закрыто: вы больше не в этой цивилизации.");
            continue;
         }

         if (cl.confirm != null && now - cl.confirmAt > 10_000L) {
            cl.confirm = null;
         }

         this.sendState(p, cl, c, null);
      }
   }

   private void close(Player p, Client cl, String why) {
      cl.viewing = false;
      cl.confirm = null;
      JsonObject o = new JsonObject();
      o.addProperty("k", "close");
      this.send(p, o);
      if (why != null) {
         Msg.info(p, why);
      }
   }

   private Civilization civOf(Player p) {
      Resident r = this.ctx.civ.resident(p);
      return r == null ? null : this.ctx.civ.civOf(r);
   }

   // ------------------------------------------------------------------ действия

   private void act(Player p, String a, String id) {
      Client cl = this.clients.get(p.getUniqueId());
      if (cl == null || !this.has(p) || !allowAct(cl)) {
         return;
      }

      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> this.doAct(p, cl, a, id), p));
   }

   /** Не больше MAX_ACTS_PER_SEC действий в секунду. */
   private static boolean allowAct(Client cl) {
      long now = System.currentTimeMillis();
      while (!cl.acts.isEmpty() && now - cl.acts.peekFirst() > 1000L) {
         cl.acts.pollFirst();
      }

      if (cl.acts.size() >= MAX_ACTS_PER_SEC) {
         return false;
      }

      cl.acts.addLast(now);
      return true;
   }

   // ------------------------------------------------------------------ таланты (протокол 2)

   private String talentDef() {
      JsonObject o = new JsonObject();
      o.addProperty("k", "tdef");
      JsonArray levels = new JsonArray();
      for (int lv = 1; lv <= TalentService.LEVELS; lv++) {
         JsonObject l = new JsonObject();
         l.addProperty("n", lv);
         l.addProperty("name", TalentService.LEVEL[lv - 1]);
         JsonArray texts = new JsonArray();
         for (String s : TalentService.TEXT[lv - 1]) {
            texts.add(s);
         }

         l.add("texts", texts);
         levels.add(l);
      }

      o.add("levels", levels);
      return o.toString();
   }

   private JsonObject talentState(Player p, Civilization c, String msg) {
      TalentService ts = this.ctx.talents;
      JsonObject o = new JsonObject();
      o.addProperty("k", "tstate");
      o.addProperty("civ", c.name());
      o.addProperty("level", ts.capitalLevel(c));
      o.addProperty("leader", ts.canChoose(p, c));
      o.addProperty("avail", ts.openLevels(c).size());
      JsonArray chosen = new JsonArray();
      int[] ch = ts.of(c);
      for (int lv = 1; lv <= TalentService.LEVELS; lv++) {
         chosen.add(ch[lv]);
      }

      o.add("chosen", chosen);
      o.addProperty("msg", msg);
      return o;
   }

   private void sendTalentState(Player p, Client cl, Civilization c, String msg) {
      String sig = this.talentState(p, c, msg).toString();
      if (msg == null && sig.equals(cl.tLast)) {
         return;
      }

      cl.tLast = msg == null ? sig : null;
      this.sendRaw(p, sig);
   }

   /** Открыть экран талантов в моде. */
   public void openTalents(Player p, Civilization civ) {
      Client c = this.clients.get(p.getUniqueId());
      if (c == null || !this.hasTalents(p)) {
         return;
      }

      if (!c.tdefSent) {
         this.sendRaw(p, this.talentDef());
         c.tdefSent = true;
      }

      c.tciv = civ.key();
      c.talents = true;
      c.tLast = null;
      this.sendTalentState(p, c, civ, null);
      JsonObject o = new JsonObject();
      o.addProperty("k", "topen");
      this.send(p, o);
   }

   /** Таланты цивилизации изменились — обновить открытые экраны. */
   public void talentsChanged(Civilization c) {
      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> {
         for (Map.Entry<UUID, Client> e : this.clients.entrySet()) {
            Client cl = e.getValue();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && cl.talents && c.key().equals(cl.tciv)) {
               this.sendTalentState(p, cl, c, null);
            }
         }
      });
   }

   private void talentAct(Player p, int level, int choice) {
      Client cl = this.clients.get(p.getUniqueId());
      if (cl == null || !this.hasTalents(p) || !allowAct(cl)) {
         return;
      }

      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> {
         Civilization c = this.civOf(p);
         if (c == null || !c.key().equals(cl.tciv)) {
            cl.talents = false;
            JsonObject o = new JsonObject();
            o.addProperty("k", "tclose");
            this.send(p, o);
            Msg.info(p, "Вы не состоите в этой цивилизации.");
            return;
         }

         String err = this.ctx.talents.choose(p, c, level, choice);
         if (err == null) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.2F);
         }

         this.sendTalentState(p, cl, c, err);
      }, p));
   }

   // ------------------------------------------------------------------ карточки (протокол 4)

   /** У игрока мод с экранами всех окон и HUD (протокол 5+). */
   public boolean hasScreens(Player p) {
      Client c = this.clients.get(p.getUniqueId());
      return c != null && c.proto >= 5 && c.proto <= PROTO;
   }

   /** У игрока мод с универсальным экраном карточек (протокол 4+). */
   public boolean hasCards(Player p) {
      Client c = this.clients.get(p.getUniqueId());
      return c != null && c.proto >= 4 && c.proto <= PROTO;
   }

   /** Отправить страницу карточек; open — открыть экран (иначе только обновить открытый). */
   public void sendCards(Player p, Cards.Page page, String msg, boolean open) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "cards");
      o.addProperty("id", page.id());
      o.addProperty("title", page.title());
      o.addProperty("subtitle", page.subtitle());
      o.addProperty("open", open);
      o.addProperty("msg", msg);
      JsonArray arr = new JsonArray();
      for (Cards.Card c : page.cards()) {
         JsonObject j = new JsonObject();
         j.addProperty("key", c.key());
         j.addProperty("icon", "minecraft:" + c.icon().name().toLowerCase(Locale.ROOT));
         j.addProperty("title", c.title());
         j.addProperty("badge", c.badge());
         JsonArray lines = new JsonArray();
         c.lines().forEach(lines::add);
         j.add("lines", lines);
         j.addProperty("state", c.state());
         j.addProperty("action", c.action());
         j.addProperty("confirm", c.confirm());
         arr.add(j);
      }

      o.add("cards", arr);
      this.send(p, o);
   }

   private void cardAct(Player p, String key) {
      Client cl = this.clients.get(p.getUniqueId());
      if (cl == null || !this.hasCards(p) || !allowAct(cl)) {
         return;
      }

      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> {
         Cards.Session s = this.ctx.cards.session(p);
         if (s == null) {
            return;
         }

         String err = this.ctx.cards.act(p, key);
         if (key.startsWith(Cards.WIKI)) {
            return;
         }

         this.sendCards(p, s.build().apply(p), err, false);
      }, p));
   }

   // ------------------------------------------------------------------ нации (протокол 3)

   /** У игрока мод с экраном наций (протокол 3+). */
   public boolean hasNations(Player p) {
      Client c = this.clients.get(p.getUniqueId());
      return c != null && c.proto >= 3 && c.proto <= PROTO;
   }

   private String nationDef() {
      dev.civnext.paper.civ.NationService ns = this.ctx.nations;
      JsonObject o = new JsonObject();
      o.addProperty("k", "ndef");
      JsonArray arr = new JsonArray();
      for (dev.civnext.paper.civ.NationService.Nation n : dev.civnext.paper.civ.NationService.ALL.values()) {
         JsonObject j = new JsonObject();
         j.addProperty("id", n.id());
         j.addProperty("name", n.name());
         j.addProperty("icon", "minecraft:" + n.icon().name().toLowerCase(Locale.ROOT));
         JsonArray eff = new JsonArray();
         ns.effects(n).forEach(eff::add);
         j.add("effects", eff);
         JsonArray bs = new JsonArray();
         for (String b : n.buildings()) {
            JsonObject bj = new JsonObject();
            dev.civnext.core.structure.StructureDef d = this.ctx.catalog.get(b);
            String base = dev.civnext.paper.civ.NationService.REPLACES.get(b);
            dev.civnext.core.structure.StructureDef bd = base == null ? null : this.ctx.catalog.get(base);
            bj.addProperty("name", d == null ? b : d.nameRu());
            bj.addProperty("replaces", bd == null ? null : bd.nameRu());
            bj.addProperty("icon", "minecraft:" + StructureIcons.of(b, d == null ? "" : d.category(), false).name().toLowerCase(Locale.ROOT));
            JsonArray fx = new JsonArray();
            this.ctx.effects.describe(b).forEach(s -> fx.add(s.replaceAll("§.", "")));
            bj.add("effects", fx);
            bs.add(bj);
         }

         j.add("buildings", bs);
         arr.add(j);
      }

      o.add("nations", arr);
      return o.toString();
   }

   private JsonObject nationState(Player p, Civilization c, String msg) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "nstate");
      o.addProperty("civ", c.name());
      o.addProperty("chosen", this.ctx.nations.of(c));
      String why = this.ctx.nations.blocker(p, c);
      o.addProperty("canPick", why == null);
      o.addProperty("why", why);
      o.addProperty("msg", msg);
      return o;
   }

   /** Открыть экран наций в моде (описание шлётся каждый раз — числа берутся из конфига). */
   public void openNations(Player p, Civilization civ) {
      Client c = this.clients.get(p.getUniqueId());
      if (c == null || !this.hasNations(p)) {
         return;
      }

      this.sendRaw(p, this.nationDef());
      c.nciv = civ.key();
      this.sendRaw(p, this.nationState(p, civ, null).toString());
      JsonObject o = new JsonObject();
      o.addProperty("k", "nopen");
      this.send(p, o);
   }

   private void nationAct(Player p, String id) {
      Client cl = this.clients.get(p.getUniqueId());
      if (cl == null || !this.hasNations(p) || !allowAct(cl)) {
         return;
      }

      Bukkit.getScheduler().runTask(this.ctx.plugin, () -> Ui.runSafe(() -> {
         Civilization c = this.civOf(p);
         if (c == null || !c.key().equals(cl.nciv)) {
            JsonObject o = new JsonObject();
            o.addProperty("k", "nclose");
            this.send(p, o);
            return;
         }

         String err = this.ctx.nations.choose(p, c, id);
         if (err == null) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.0F);
         }

         this.sendRaw(p, this.nationState(p, c, err).toString());
      }, p));
   }

   private void doAct(Player p, Client cl, String a, String id) {
      Civilization c = this.civOf(p);
      if (c == null || !c.key().equals(cl.civ)) {
         this.close(p, cl, "Вы не состоите в этой цивилизации.");
         return;
      }

      TechTree.Tech t = this.ctx.research.tree().get(id);
      if (t == null) {
         return;
      }

      ResearchActions ra = this.ctx.researchActions;
      // ResearchActions сам пишет ошибки в чат; свои проверки — через fail (чат + красная строка в моде)
      String err = null;
      String noRights = "Исследованиями управляют лидер и советники.";
      switch (a) {
         case "start" -> {
            if (!ra.canResearch(p)) {
               err = fail(p, noRights);
            } else if (c.researching() != null && !t.id().equals(c.researching())) {
               err = fail(p, "Сейчас идёт «" + this.ctx.research.name(c.researching()) + "». Чтобы сменить — ПКМ по технологии.");
            } else if (!ra.startable(p, c, t)) {
               err = fail(p, this.why(c, t));
            } else {
               err = ra.start(p, c, t);
            }
         }
         case "switch" -> {
            if (!ra.startable(p, c, t)) {
               err = fail(p, ra.canResearch(p) ? this.why(c, t) : noRights);
            } else if (c.researching() == null) {
               err = ra.start(p, c, t);
            } else {
               cl.confirm = t.id();
               cl.confirmAt = System.currentTimeMillis();
               p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.3F, 1.2F);
            }
         }
         case "confirm" -> {
            if (!ra.canResearch(p)) {
               err = fail(p, noRights);
            } else if (!t.id().equals(cl.confirm)) {
               err = fail(p, "Сначала ПКМ по технологии, затем ещё раз ПКМ — подтвердить.");
            } else if (!ra.startable(p, c, t)) {
               err = fail(p, this.why(c, t));
            } else {
               err = ra.start(p, c, t);
            }
         }
         case "queue" -> err = ra.toggleQueue(p, c, t);
         default -> {
            return;
         }
      }

      // любое действие, кроме «сменить», снимает режим подтверждения
      if (!"switch".equals(a)) {
         cl.confirm = null;
      }

      this.sendState(p, cl, c, err);
   }

   private static String fail(Player p, String text) {
      Msg.err(p, text);
      return text;
   }

   private String why(Civilization c, TechTree.Tech t) {
      if (c.hasTech(t.id())) {
         return "«" + t.name() + "» уже изучена.";
      }

      if (t.id().equals(c.researching())) {
         return "«" + t.name() + "» уже исследуется.";
      }

      String b = this.ctx.research.blocker(t, c);
      return b == null ? "Нельзя начать «" + t.name() + "»." : t.name() + ": " + b + ".";
   }

   // ------------------------------------------------------------------ раздача мода

   /** Ссылка на страницу мода на веб-сервере плагина или null, если веб-сервер выключен. */
   public String link() {
      if (!this.ctx.webmap.running()) {
         return null;
      }

      return "http://" + this.ctx.plugin.getConfig().getString("webmap.public-host", "localhost") + ":" + this.ctx.webmap.port() + "/mod/";
   }

   public record WebFile(String type, byte[] body) {
   }

   private File modDir() {
      File d = new File(this.ctx.plugin.getDataFolder(), "mod");
      d.mkdirs();
      return d;
   }

   /** /mod/ — страница с инструкцией; /mod/<файл>.jar — файлы из plugins/CivNext/mod. */
   public WebFile web(String path) {
      File[] jars = this.modDir().listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".jar"));
      if (jars == null) {
         jars = new File[0];
      }

      Arrays.sort(jars, Comparator.comparing(File::getName));
      if (path.equals("/mod") || path.equals("/mod/") || path.equals("/mod/index.html")) {
         return new WebFile("text/html; charset=utf-8", this.page(jars).getBytes(StandardCharsets.UTF_8));
      }

      String name = path.substring(path.lastIndexOf('/') + 1);
      for (File f : jars) {
         if (f.getName().equals(name)) {
            try {
               return new WebFile("application/java-archive", Files.readAllBytes(f.toPath()));
            } catch (IOException e) {
               return null;
            }
         }
      }

      return null;
   }

   private String page(File[] jars) {
      StringBuilder links = new StringBuilder();
      for (File f : jars) {
         String n = f.getName();
         String what = n.startsWith("fabric-api") ? "Fabric API (нужен моду)" : (n.startsWith("civnext-tree") ? "мод «CivNext Tree»" : n);
         links.append("<li><a href=\"").append(n).append("\">").append(n).append("</a> — ").append(what).append("</li>");
      }

      if (links.length() == 0) {
         links.append("<li>Файлы мода ещё не выложены на сервер.</li>");
      }

      return "<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
         + "<title>CivNext — мод древа технологий</title><style>"
         + "body{font-family:system-ui,sans-serif;background:#0d1014;color:#e8eaed;margin:0;padding:24px;line-height:1.5}"
         + "main{max-width:760px;margin:0 auto}a{color:#6fd3ff}h1{font-size:26px}code{background:#1c2026;padding:1px 6px;border-radius:4px}"
         + "li{margin:4px 0}.box{background:#151a20;border:1px solid #2c3139;border-radius:8px;padding:12px 18px;margin:14px 0}</style></head><body><main>"
         + "<h1>Древо технологий CivNext — мод</h1>"
         + "<p>Мод необязательный. С ним древо технологий открывается на весь экран: его можно тянуть мышью с зажатой ЛКМ, "
         + "подсказки и клики работают по всему экрану. Без мода древо открывается обычным окном.</p>"
         + "<div class=\"box\"><b>Файлы</b><ul>" + links + "</ul></div>"
         + "<div class=\"box\"><b>Установка в TLauncher</b><ol>"
         + "<li>В списке версий выберите <b>Fabric 26.2</b> и один раз запустите её (TLauncher создаст папку модов).</li>"
         + "<li>Скачайте оба файла выше.</li>"
         + "<li>Положите их в папку <code>%APPDATA%\\.minecraft\\mods</code> (в TLauncher: кнопка «Открыть папку» → <code>mods</code>).</li>"
         + "<li>Запустите <b>Fabric 26.2</b> и зайдите на сервер. Древо: <code>/res tech</code> или книга → «Технологии».</li>"
         + "</ol></div><p style=\"color:#9aa0a6\">Протокол мода: " + PROTO + ". Если сервер пишет, что мод устарел, скачайте файлы заново.</p>"
         + "</main></body></html>";
   }
}
