package dev.civnext.paper.civ;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Plot;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.civ.TownLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.effects.Stat;
import dev.civnext.core.foundation.FoundationReport;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.item.ItemDef;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.world.TemplateRepository;
import dev.civnext.paper.world.WorldSampler;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class TownService {
   private final CivContext ctx;
   private final CivRegistry reg;
   public final TownLevels levels = TownLevels.original();
   public static final List<String> CIV_TECHS = List.of("tech_advanced_masonry", "tech_trade", "tech_code_of_laws");

   public TownService(CivContext ctx) {
      this.ctx = ctx;
      this.reg = ctx.civ;
   }

   private double cfg(String k, double d) {
      return this.ctx.plugin.getConfig().getDouble(k, d);
   }

   public void startProvince(Player p) {
      if (this.ctx.warActive) {
         throw Msg.fail("Во Время Войны нельзя основывать провинции и города.");
      }

      Resident r = this.reg.resident(p);
      if (r.town() != null) {
         throw Msg.fail("Вы уже житель города " + r.town() + ". Провинцию основывает только свободный игрок.");
      }

      TownService.Placement pl = this.placement(p);
      pl.check();
      int shown = this.ctx.preview.show(p, pl.t, pl.x, pl.y, pl.z, pl);
      double need = this.cfg("founding.province-coins-on-hand", 25000.0);
      List<String> lines = new ArrayList<>(
         List.of(
            "§bПревью ратуши показано на месте стройки (" + Msg.num(shown) + " блоков; бедрок — граница зоны, исчезнет после стройки).",
            "§7Столица встанет перед вами: ратуша " + pl.t.sizeX() + "×" + pl.t.sizeZ() + " блоков, строится за молоточки.",
            "§7Нужно иметь на руках §6" + Msg.coins(need) + "§7 (VimeWorld: деньги не списываются).",
            "§7Провинция — один город; чтобы стать цивилизацией: Капитолий, 3 уровень культуры",
            "§7и исследования «Архитектура», «Торговля», «Законодательство».",
            "§7Название города — латиницей, от 3 символов."
         )
      );
      Camp camp = this.reg.campOf(r);
      if (camp != null) {
         lines.add("");
         lines.add("§eВы живёте в лагере «" + camp.name() + "». Нельзя быть в лагере и цивилизации одновременно:");
         lines.add("§e" + (r.id().equals(camp.owner()) && camp.members().size() <= 1 ? "лагерь сгорит (сундуки уцелеют)." : "вы покинете лагерь."));
      }

      Ui.form(
         p,
         "§6Основание провинции",
         lines,
         List.of(new Ui.Field("civ", "Название провинции", "", 24), new Ui.Field("town", "Название столицы (латиница)", "", 24)),
         "Основать",
         this::foundProvince
      );
   }

   private void foundProvince(Player p, Map<String, String> v) {
      String civName = v.get("civ");
      String townName = v.get("town");
      if (!Msg.validName(civName)) {
         throw Msg.fail("Название провинции: 3–24 символа (буквы, цифры, _ и -).");
      }

      if (!Msg.validLatinName(townName)) {
         throw Msg.fail("Название города — латиницей, 3–24 символа.");
      }

      if (this.reg.civ(civName) != null) {
         throw Msg.fail("Цивилизация «" + civName + "» уже существует.");
      }

      if (this.reg.town(townName) != null) {
         throw Msg.fail("Город " + townName + " уже существует.");
      }

      Resident r = this.reg.resident(p);
      if (r.town() != null) {
         throw Msg.fail("Вы уже житель города.");
      }

      double need = this.cfg("founding.province-coins-on-hand", 25000.0);
      if (!r.has(need)) {
         throw Msg.fail("Нужно иметь на руках " + Msg.coins(need) + ", у вас " + Msg.coins(r.coins()) + ".");
      }

      ItemStack hand = p.getInventory().getItemInMainHand();
      ItemDef d = this.ctx.items.defOf(hand);
      if (d != null && d.flag("found-civilization")) {
         TownService.Placement pl = this.placement(p);
         pl.check();
         this.ctx.preview.clear(p);
         if (r.camp() != null) {
            Msg.info(p, this.ctx.camps.leave(r));
         }

         hand.setAmount(hand.getAmount() - 1);
         long now = System.currentTimeMillis();
         World w = p.getWorld();
         int ccx = pl.x + pl.t.sizeX() / 2 >> 4;
         int ccz = pl.z + pl.t.sizeZ() / 2 >> 4;
         Town town = new Town(townName, w.getName(), ccx, ccz);
         town.setCreatedAt(now);
         Civilization civ = new Civilization(civName, p.getUniqueId(), now);
         civ.setCapital(townName.toLowerCase(Locale.ROOT));
         town.setCiv(civ.key());
         town.addResident(p.getUniqueId());
         town.group("mayors").add(p.getUniqueId());
         this.ctx.towns.put(townName.toLowerCase(Locale.ROOT), town);
         this.reg.civs.put(civ.key(), civ);
         r.setTown(town.name());
         int minCx = (pl.x >> 4) - 1;
         int minCz = (pl.z >> 4) - 1;

         for (int cx = minCx; cx < minCx + pl.t.chunksX() + 2; cx++) {
            for (int cz = minCz; cz < minCz + pl.t.chunksZ() + 2; cz++) {
               if (this.reg.townAtChunk(w.getName(), cx, cz) == null) {
                  this.reg.claim(town, cx, cz);
               }
            }
         }

         this.burnCampsNear(town);
         ConstructionService.Job job = this.ctx.construction.start(this.hallDef(), town, w, pl.x, pl.y, pl.z, pl.res);
         p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
         Bukkit.broadcast(Component.text("§6[Civ] §r§eОснована провинция §6" + civName + "§e со столицей §6" + townName + "§e (лидер " + p.getName() + ")."));
         Msg.ok(p, "Провинция основана! Строится ратуша: " + Msg.num(job.hammersRequired) + " молоточков, ~" + this.ctx.construction.eta(job) + ".");
         p.sendMessage("§7  /t — меню города, /civ — меню провинции, /t claim — приват чанка, /t add <ник> — пригласить.");
      } else {
         throw Msg.fail("Держите в руке Флаг основания провинции.");
      }
   }

   private ItemStack settlerOf(Player p, Civilization c, boolean handOnly) {
      List<ItemStack> where = handOnly ? List.of(p.getInventory().getItemInMainHand()) : Arrays.asList(p.getInventory().getContents());
      ItemStack foreign = null;

      for (ItemStack st : where) {
         ItemDef d = st == null ? null : this.ctx.items.defOf(st);
         if (d != null && d.flag("found-town")) {
            String tag = this.ctx.items.tagOf(st);
            if (tag == null || this.reg.civ(tag) == c) {
               return st;
            }

            foreign = st;
         }
      }

      if (foreign != null) {
         throw Msg.fail("Этот Поселенец принадлежит цивилизации «" + this.ctx.items.tagOf(foreign) + "» — основать им город вашей цивилизации нельзя.");
      } else {
         return null;
      }
   }

   public void startTown(Player p) {
      if (this.ctx.warActive) {
         throw Msg.fail("Во Время Войны нельзя основывать провинции и города.");
      }

      Resident r = this.reg.resident(p);
      Civilization c = this.reg.civOf(r);
      if (c == null) {
         throw Msg.fail("Новый город основывает житель цивилизации (вступите в город).");
      }

      if (this.settlerOf(p, c, true) == null && this.settlerOf(p, c, false) == null) {
         throw Msg.fail("Нужен Поселенец вашей цивилизации (тренируется в Бараках).");
      }

      Town home = this.reg.townOf(r);
      if (home == null || !home.group("mayors").contains(r.id()) && !home.group("assistants").contains(r.id())) {
         TownService.Placement pl = this.placement(p, true);
         pl.check();
         int shown = this.ctx.preview.show(p, pl.t, pl.x, pl.y, pl.z, pl);
         List<String> lines = new ArrayList<>(
            List.of(
               "§bПревью ратуши показано (" + Msg.num(shown) + " блоков).",
               "§7Город войдёт в "
                  + c.title().toLowerCase(Locale.ROOT)
                  + " «"
                  + c.name()
                  + "»; вы станете его мэром и покинете "
                  + (home == null ? "лагерь." : "город " + home.name() + "."),
               "§7Основание должен одобрить лидер или советник цивилизации (в сети, /accept).",
               "§7Чем дальше от столицы, тем меньше счастья в новом городе. Характеристики места — /t survey.",
               "§7Название — латиницей, от 3 символов."
            )
         );
         Ui.form(
            p,
            "§6Новый город " + c.title().toLowerCase(Locale.ROOT) + " «" + c.name() + "»",
            lines,
            List.of(new Ui.Field("town", "Название города (латиница)", "", 24)),
            "Попросить одобрения",
            (x, v) -> this.requestTown(x, v.get("town"))
         );
      } else {
         throw Msg.fail("Мэр и помощник мэра не могут основать город — сначала выйдите из группы: /t leavegroup " + home.name() + " mayors.");
      }
   }

   private void requestTown(Player p, String name) {
      if (!Msg.validLatinName(name)) {
         throw Msg.fail("Название города — латиницей, 3–24 символа.");
      }

      if (this.reg.town(name) != null) {
         throw Msg.fail("Город " + name + " уже существует.");
      }

      Resident r = this.reg.resident(p);
      Civilization c = this.reg.civOf(r);
      if (c == null) {
         throw Msg.fail("Вы не в цивилизации.");
      }

      TownService.Placement pl = this.placement(p, true);
      pl.check();
      List<Player> approvers = new ArrayList<>();

      for (Player o : Bukkit.getOnlinePlayers()) {
         if (o != p && (c.isLeader(o.getUniqueId()) || c.leaders().contains(o.getUniqueId()) || c.advisers().contains(o.getUniqueId()))) {
            approvers.add(o);
         }
      }

      if (c.isLeader(p.getUniqueId()) || c.leaders().contains(p.getUniqueId())) {
         this.foundTown(p, name, pl);
      } else {
         if (approvers.isEmpty()) {
            throw Msg.fail("Никого из лидеров и советников цивилизации нет в сети — основание некому одобрить.");
         }

         for (Player a : approvers) {
            this.ctx
               .invites
               .send(
                  a,
                  p.getName() + " хочет основать город " + name + " (" + pl.x + " " + pl.z + ") в вашей цивилизации.",
                  () -> this.foundTown(p, name, pl),
                  () -> Msg.info(p, a.getName() + " не одобрил основание города " + name + ".")
               );
         }

         Msg.ok(p, "Запрос отправлен: " + String.join(", ", approvers.stream().map(Player::getName).toList()) + ".");
      }
   }

   private void foundTown(Player p, String name, TownService.Placement pl) {
      if (!p.isOnline()) {
         throw Msg.fail("Основатель вышел из игры.");
      }

      Resident r = this.reg.resident(p);
      Civilization c = this.reg.civOf(r);
      if (c == null) {
         throw Msg.fail("Основатель больше не в цивилизации.");
      }

      if (this.reg.town(name) != null) {
         throw Msg.fail("Город " + name + " уже существует.");
      }

      ItemStack settler = this.settlerOf(p, c, false);
      if (settler == null) {
         throw Msg.fail(p.getName() + ": нужен Поселенец вашей цивилизации в инвентаре (тренируется в Бараках).");
      }

      TownService.Placement now = this.placementAt(p, pl);
      now.check();
      this.ctx.preview.clear(p);
      settler.setAmount(settler.getAmount() - 1);
      Town old = this.reg.townOf(r);
      if (old != null) {
         old.removeResident(r.id());
         old.group("mayors").remove(r.id());
         old.group("assistants").remove(r.id());
         this.tell(old, "§e" + p.getName() + " уехал основывать город " + name + ".");
      }

      if (r.camp() != null) {
         Msg.info(p, this.ctx.camps.leave(r));
      }

      World w = p.getWorld();
      int ccx = pl.x + pl.t.sizeX() / 2 >> 4;
      int ccz = pl.z + pl.t.sizeZ() / 2 >> 4;
      Town town = new Town(name, w.getName(), ccx, ccz);
      town.setCreatedAt(System.currentTimeMillis());
      town.setCiv(c.key());
      town.addResident(p.getUniqueId());
      town.group("mayors").add(p.getUniqueId());
      this.ctx.towns.put(name.toLowerCase(Locale.ROOT), town);
      r.setTown(town.name());
      int minCx = (pl.x >> 4) - 1;
      int minCz = (pl.z >> 4) - 1;

      for (int cx = minCx; cx < minCx + pl.t.chunksX() + 2; cx++) {
         for (int cz = minCz; cz < minCz + pl.t.chunksZ() + 2; cz++) {
            if (this.reg.townAtChunk(w.getName(), cx, cz) == null) {
               this.reg.claim(town, cx, cz);
            }
         }
      }

      this.burnCampsNear(town);
      ConstructionService.Job job = this.ctx.construction.start(this.hallDef(), town, w, pl.x, pl.y, pl.z, pl.res);
      this.ctx.effects.invalidate();
      this.tellCiv(
         c,
         "§a§lОснован новый город "
            + name
            + "§a (мэр "
            + p.getName()
            + "). Городов в "
            + c.title().toLowerCase(Locale.ROOT)
            + ": "
            + this.reg.townsOf(c).size()
            + "."
      );
      Msg.ok(p, "Город " + name + " основан! Ратуша строится: " + Msg.num(job.hammersRequired) + " молоточков, ~" + this.ctx.construction.eta(job) + ".");
   }

   private TownService.Placement placementAt(Player p, TownService.Placement saved) {
      List<String> problems = new ArrayList<>();
      World w = p.getWorld();
      Shape other = this.reg.overlapping(w.getName(), saved.x, saved.y, saved.z, saved.t.sizeX(), saved.t.sizeY(), saved.t.sizeZ());
      if (other != null) {
         problems.add("мешает постройка " + other.owner());
      }

      String near = this.settlerTooClose(w, saved.x, saved.z, saved.t);
      if (near != null) {
         problems.add(near);
      }

      return new TownService.Placement(saved.res, saved.t, saved.x, saved.y, saved.z, problems);
   }

   private String settlerTooClose(World w, int x, int z, Template t) {
      double min = this.cfg("founding.settler-min-blocks", 150.0);
      double cx = x + t.sizeX() / 2.0;
      double cz = z + t.sizeZ() / 2.0;

      for (StructureInstance s : this.ctx.structures.values()) {
         String id = s.def().id();
         if ((id.equals("town_hall") || id.equals("capitol")) && s.world().equals(w.getName())) {
            double d = Math.hypot(s.cornerX() + 16 - cx, s.cornerZ() + 16 - cz);
            if (d < min) {
               return "слишком близко к "
                  + (id.equals("capitol") ? "Капитолию" : "Ратуше")
                  + " города "
                  + s.town()
                  + " ("
                  + Math.round(d)
                  + " из "
                  + Math.round(min)
                  + " блоков)";
            }
         }
      }

      for (ConstructionService.Job j : this.ctx.construction.jobs.values()) {
         if ((j.def.id().equals("town_hall") || j.def.id().equals("capitol")) && j.world.equals(w.getName())) {
            double d = Math.hypot(j.x + 16 - cx, j.z + 16 - cz);
            if (d < min) {
               return "слишком близко к строящейся ратуше города " + j.town + " (" + Math.round(d) + " из " + Math.round(min) + " блоков)";
            }
         }
      }

      for (int ccx = x >> 4; ccx <= x + t.sizeX() - 1 >> 4; ccx++) {
         for (int ccz = z >> 4; ccz <= z + t.sizeZ() - 1 >> 4; ccz++) {
            Town owner = this.reg.townAtChunk(w.getName(), ccx, ccz);
            if (owner != null) {
               return "место занято приватом города " + owner.name();
            }
         }
      }

      return null;
   }

   private StructureDef hallDef() {
      StructureDef d = this.ctx.catalog.get("town_hall");
      if (d == null) {
         throw Msg.fail("В каталоге нет ратуши.");
      } else {
         return d;
      }
   }

   private TownService.Placement placement(Player p) {
      return this.placement(p, false);
   }

   private TownService.Placement placement(Player p, boolean settler) {
      String dir = CampService.facing(p);

      TemplateRepository.Resolved res;
      try {
         res = this.ctx.templates.resolve(this.hallDef(), this.ctx.templateFolders.get("town_hall"), dir);
      } catch (IOException e) {
         throw Msg.fail("Нет шаблона ратуши: " + e.getMessage());
      }

      Template t = res.template();
      Location l = p.getLocation();
      World w = p.getWorld();
      int[] corner = ChunkGrid.cornerInFront(l.getBlockX(), l.getBlockZ(), dir, t.chunksX(), t.chunksZ());
      int y = l.getBlockY() - 1;
      List<String> problems = new ArrayList<>();
      double minSpawn = this.cfg("founding.min-distance-from-spawn", 1000.0);
      if (!p.isOp() && w.getSpawnLocation().distance(l) < minSpawn) {
         problems.add("слишком близко к спавну (нужно " + (int)minSpawn + " блоков)");
      }

      int minChunks = (int)this.cfg("founding.min-distance-chunks", 15.0);
      int cx = corner[0] + t.sizeX() / 2 >> 4;
      int cz = corner[1] + t.sizeZ() / 2 >> 4;

      for (Town other : settler ? List.<Town>of() : this.reg.towns()) {
         if (other.world().equals(w.getName())) {
            int r = other.cultureLevel(this.ctx.cultureLevels).radiusChunks();
            int dist = (int)ChunkGrid.cultureDistance(other.centerChunkX(), other.centerChunkZ(), cx, cz);
            if (dist < r + minChunks) {
               problems.add("слишком близко к городу " + other.name() + " (нужно " + (r + minChunks) + " чанков от центра, сейчас " + dist + ")");
               break;
            }
         }
      }

      if (settler) {
         String near = this.settlerTooClose(w, corner[0], corner[1], t);
         if (near != null) {
            problems.add(near);
         }
      }

      if (y + t.sizeY() >= w.getMaxHeight()) {
         problems.add("ратуша упрётся в потолок мира");
      }

      Shape other = this.reg.overlapping(w.getName(), corner[0], y, corner[1], t.sizeX(), t.sizeY(), t.sizeZ());
      if (other != null) {
         problems.add("мешает постройка " + other.owner());
      }

      if (problems.isEmpty()) {
         FoundationReport rep = this.ctx.validator.validate(t.bottomLayer(), corner[0], y, corner[1], new WorldSampler(w, this.ctx.reinforcement));
         if (!rep.valid()) {
            problems.add("под ратушей мало прочных блоков (слой y=" + rep.firstBadY() + "), нужно ровное место");
         }
      }

      return new TownService.Placement(res, t, corner[0], y, corner[1], problems);
   }

   /**
    * Готово главное здание (Ратуша или Капитолий): прочие главные здания города сносятся, центр культуры переезжает к новому.
    * Так работают и Капитолий вместо Ратуши, и перенос города — стройка Ратуши/Капитолия на новом месте своего привата.
    */
   public void mainBuilt(StructureInstance si) {
      Town t = this.reg.town(si.town());
      if (t == null) {
         return;
      }

      boolean moved = false;
      for (StructureInstance s : List.copyOf(this.ctx.structures.values())) {
         if (s != si && s.town().equalsIgnoreCase(t.name()) && BuildRules.isMain(s.def().id())) {
            this.ctx.construction.demolish(s);
            this.tell(t, si.def().id().equals(s.def().id()) ? "§eСтарое здание «" + s.def().nameRu() + "» снесено." : "§eРатуша заменена Капитолием.");
            moved = true;
         }
      }

      int cx;
      int cz;
      try {
         Template tp = this.ctx.construction.template(si.def(), si.templateFile());
         cx = si.cornerX() + tp.sizeX() / 2 >> 4;
         cz = si.cornerZ() + tp.sizeZ() / 2 >> 4;
      } catch (IOException e) {
         cx = (si.cornerX() >> 4) + 1;
         cz = (si.cornerZ() >> 4) + 1;
      }

      if (cx != t.centerChunkX() || cz != t.centerChunkZ()) {
         int ox = t.centerChunkX();
         int oz = t.centerChunkZ();
         t.relocate(cx, cz);
         this.ctx.effects.invalidate();
         if (moved) {
            this.burnCampsNear(t);
            this.tell(
               t,
               "§a§lГород перенесён: §aцентр культуры теперь у здания «" + si.def().nameRu() + "» (чанк " + cx + ", " + cz + ", было " + ox + ", " + oz
                  + "). Баффы биомов считаются по новому месту — /t survey."
            );
         }
      }
   }

   private void burnCampsNear(Town town) {
      int r = town.cultureLevel(this.ctx.cultureLevels).radiusChunks();

      for (Camp c : List.copyOf(this.reg.camps.values())) {
         if (c.world().equals(town.world()) && ChunkGrid.inCultureRadius(town.centerChunkX(), town.centerChunkZ(), c.x() >> 4, c.z() >> 4, r)) {
            this.ctx.camps.tell(c, "§c§lРядом основан город " + town.name() + " — лагерь «" + c.name() + "» сгорел.");
            this.ctx.camps.destroy(c, true);
         }
      }
   }

   public void invite(Player from, Town town, Player target) {
      Resident me = this.reg.resident(from);
      this.reg.require(me, Roles.Action.TOWN_INVITE);
      Resident tr = this.reg.resident(target);
      if (tr.town() != null) {
         throw Msg.fail(target.getName() + " уже житель города " + tr.town() + ".");
      }

      if (tr.joinCooldownUntil() > System.currentTimeMillis()) {
         throw Msg.fail(
            target.getName() + " недавно покинул город — вступить сможет через " + Msg.duration(tr.joinCooldownUntil() - System.currentTimeMillis()) + "."
         );
      }

      Civilization civ = this.reg.civOf(town);
      String what = town.name() + (civ == null ? "" : " (" + civ.title().toLowerCase() + " " + civ.name() + ")");
      this.ctx
         .invites
         .send(
            target,
            from.getName()
               + " приглашает вас стать жителем города "
               + what
               + "."
               + (tr.camp() != null ? " Вступив, вы покинете лагерь «" + tr.camp() + "»." : ""),
            () -> this.join(target, town),
            () -> Msg.info(from, target.getName() + " отказался.")
         );
      Msg.ok(from, "Приглашение отправлено: " + target.getName() + ".");
   }

   private void join(Player p, Town town) {
      Resident r = this.reg.resident(p);
      if (this.reg.town(town.name()) == null) {
         throw Msg.fail("Город исчез.");
      }

      if (r.town() != null) {
         throw Msg.fail("Вы уже житель города " + r.town() + ".");
      }

      if (r.camp() != null) {
         Msg.info(p, this.ctx.camps.leave(r));
      }

      town.addResident(p.getUniqueId());
      r.setTown(town.name());
      this.tell(town, "§a" + p.getName() + " теперь житель города.");
   }

   public void leave(Resident r, String reason) {
      Town t = this.reg.townOf(r);
      if (t != null) {
         if (t.isMayor(r.id()) && t.group("mayors").size() <= 1 && t.residents().size() > 1) {
            throw Msg.fail("Вы единственный мэр — сначала назначьте другого: /t group add <ник> mayors.");
         }

         t.removeResident(r.id());
         r.setTown(null);
         r.setJoinCooldownUntil(System.currentTimeMillis() + (long)(this.cfg("civ.join-cooldown-hours", 12.0) * 3600000.0));
         Civilization civ = this.reg.civOf(t);
         if (civ != null) {
            civ.leaders().remove(r.id());
            civ.advisers().remove(r.id());
         }

         this.tell(t, "§e" + r.name() + " " + reason + ".");
         this.emptied(t);
      }
   }

   /**
    * Город без жителей не распускается (12.10, решение владельца): постройки, приваты и культура остаются, управляют им
    * лидеры и основатель цивилизации; распустить можно только вручную (/t disband, /civ disbandtown).
    */
   public void emptied(Town t) {
      if (t.residents().isEmpty()) {
         Civilization civ = this.reg.civOf(t);
         if (civ != null) {
            this.tellCiv(civ, "§eВ городе " + t.name() + " не осталось жителей. Город сохранён: им управляют лидеры цивилизации.");
         }
      }
   }

   public void disband(Town t, String reason) {
      Civilization civ = this.reg.civOf(t);

      for (UUID id : List.copyOf(t.residents())) {
         Resident r = this.reg.resident(id);
         if (r != null) {
            r.setTown(null);
         }
      }

      for (long k : List.copyOf(t.plots().keySet())) {
         this.reg.unclaim(t, Town.keyX(k), Town.keyZ(k));
      }

      for (ConstructionService.Job j : this.ctx.construction.jobsOf(t)) {
         this.ctx.construction.abort(j);
      }

      this.ctx.structures.values().removeIf(s -> {
         boolean mine = s.town().equalsIgnoreCase(t.name());
         if (mine) {
            this.reg.removeShape("structure:" + s.uid());
            this.ctx.terrain.forget(s.uid());
         }

         return mine;
      });
      this.ctx.towns.remove(t.name().toLowerCase(Locale.ROOT));
      this.ctx.effects.invalidate();
      Bukkit.broadcast(Component.text("§6[Civ] §r§7Город " + t.name() + " распущен: " + reason + "."));
      if (civ != null && t.name().equalsIgnoreCase(civ.capital())) {
         for (Town other : this.reg.townsOf(civ)) {
            other.setCiv(null);
         }

         this.reg.civs.remove(civ.key());
         Bukkit.broadcast(Component.text("§6[Civ] §r§7" + civ.title() + " " + civ.name() + " прекратила существование."));
      }
   }

   public void claim(Player p, Town t) {
      Resident r = this.reg.resident(p);
      this.reg.require(r, Roles.Action.TOWN_CLAIM);
      int cx = p.getLocation().getBlockX() >> 4;
      int cz = p.getLocation().getBlockZ() >> 4;
      String w = p.getWorld().getName();
      if (!w.equals(t.world())) {
         throw Msg.fail("Город находится в другом мире.");
      }

      Town owner = this.reg.townAtChunk(w, cx, cz);
      if (owner == t) {
         throw Msg.fail("Этот чанк уже принадлежит городу.");
      }

      if (owner != null) {
         throw Msg.fail("Этот чанк принадлежит городу " + owner.name() + ".");
      }

      if (!t.touches(cx, cz)) {
         throw Msg.fail("Приватить можно только чанк рядом с уже заприваченными.");
      }

      int radius = t.cultureLevel(this.ctx.cultureLevels).radiusChunks();
      if (!ChunkGrid.inCultureRadius(t.centerChunkX(), t.centerChunkZ(), cx, cz, radius)) {
         throw Msg.fail("Чанк вне культуры города (радиус " + radius + " чанков). Повышайте уровень культуры.");
      }

      TownLevels.Level lv = this.levels.get(t.level());
      if (t.plots().size() >= lv.plots()) {
         throw Msg.fail("Лимит участков уровня «" + lv.title() + "»: " + lv.plots() + ". Улучшите город: /t upgrade.");
      }

      if (!t.withdraw(lv.plotCost())) {
         throw Msg.fail("В казне города нет " + Msg.coins(lv.plotCost()) + " (/t deposit <сумма>).");
      }

      this.reg.claim(t, cx, cz);
      Msg.ok(p, "Чанк " + cx + ", " + cz + " заприватен за " + Msg.coins(lv.plotCost()) + " (" + t.plots().size() + "/" + lv.plots() + ").");
   }

   public void unclaim(Player p, Town t) {
      Resident r = this.reg.resident(p);
      this.reg.require(r, Roles.Action.TOWN_CLAIM);
      int cx = p.getLocation().getBlockX() >> 4;
      int cz = p.getLocation().getBlockZ() >> 4;
      if (this.reg.townAtChunk(p.getWorld().getName(), cx, cz) != t) {
         throw Msg.fail("Этот чанк не принадлежит вашему городу.");
      }

      for (Shape s : this.reg.shapes()) {
         if (s.owner().startsWith("structure:") && cx >= s.minChunkX() && cx <= s.maxChunkX() && cz >= s.minChunkZ() && cz <= s.maxChunkZ()) {
            throw Msg.fail("На этом чанке стоит постройка — его нельзя расприватить.");
         }
      }

      this.reg.unclaim(t, cx, cz);
      Msg.ok(p, "Чанк " + cx + ", " + cz + " больше не принадлежит городу (деньги не возвращаются).");
   }

   public void dailyUpkeep() {
      for (Town t : List.copyOf(this.reg.towns())) {
         if (t.civ() != null) {
            if (t.flatTax() > 0.0) {
               for (UUID id : t.residents()) {
                  Resident r = this.reg.resident(id);
                  if (r != null) {
                     if (r.withdraw(t.flatTax())) {
                        t.add(Town.Resource.COINS, t.flatTax());
                     } else {
                        r.setDebt(r.debt() + t.flatTax());
                     }
                  }
               }
            }

            this.ctx.bank.dailyInterest(t);
            this.ctx.effects.snapshot(t);
            if (t.dailyIncome() > 0.0) {
               t.add(Town.Resource.COINS, t.dailyIncome());
               this.tell(t, "§7Здания принесли за сутки: §6" + Msg.coins(t.dailyIncome()) + "§7.");
            }

            double upkeep = this.levels.get(t.level()).upkeep();

            for (StructureInstance s : this.ctx.structures.values()) {
               if (s.town().equalsIgnoreCase(t.name())) {
                  upkeep += WallService.isLine(s) ? this.ctx.walls.upkeep(s) : this.ctx.buildRules.upkeep(s.def().id(), t);
               }
            }

            upkeep *= this.ctx.gov.upkeepMultiplier(this.reg.civOf(t));
            double pay = upkeep + t.debt();
            if (t.withdraw(pay)) {
               t.setDebt(0.0);
               this.tell(t, "§7Содержание города оплачено: " + Msg.coins(upkeep) + ".");
            } else {
               double have = Math.max(0.0, t.treasury());
               t.withdraw(have);
               t.setDebt(pay - have);
               this.tell(t, "§cВ казне не хватило на содержание! Долг города: " + Msg.coins(t.debt()) + ".");
            }
         }
      }
   }

   /** Последнее часовое начисление налогов в науку цивилизации: монет ушло, пробирок получено, когда. */
   public record TaxScience(double coins, double beakers, long at) {
   }

   private final Map<String, TaxScience> taxScience = new java.util.concurrent.ConcurrentHashMap<>();
   private boolean taxScienceLoaded;

   /** Налоги → наука за последний час (null — начислений ещё не было). Хранится в taxscience.yml — переживает рестарт. */
   public TaxScience taxScience(Civilization c) {
      this.loadTaxScience();
      return this.taxScience.get(c.key());
   }

   private File taxScienceFile() {
      return new File(this.ctx.plugin.getDataFolder(), "taxscience.yml");
   }

   private void loadTaxScience() {
      if (this.taxScienceLoaded) {
         return;
      }

      this.taxScienceLoaded = true;
      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.taxScienceFile());
      for (String k : y.getKeys(false)) {
         this.taxScience.put(k, new TaxScience(y.getDouble(k + ".coins"), y.getDouble(k + ".beakers"), y.getLong(k + ".at")));
      }
   }

   private void saveTaxScience() {
      YamlConfiguration y = new YamlConfiguration();
      this.taxScience.forEach((k, v) -> {
         y.set(k + ".coins", v.coins());
         y.set(k + ".beakers", v.beakers());
         y.set(k + ".at", v.at());
      });
      try {
         y.save(this.taxScienceFile());
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("taxscience.yml: " + e.getMessage());
      }
   }

   /** Сколько реального времени до следующего часового начисления (налоги → наука), мс; −1 — неизвестно. */
   public long msToHourly() {
      for (dev.civnext.core.time.GameClock.GameTimer gt : this.ctx.clock.timers()) {
         if (gt.id().equals("economy.hourly")) {
            return (long)(Math.max(0L, gt.nextDue() - this.ctx.clock.now()) / Math.max(0.001, this.ctx.clock.speed()));
         }
      }

      return -1L;
   }

   /** Сколько монет стоит 1 пробирка у цивилизации (строй + эффекты). */
   public double coinsPerBeaker(Civilization civ) {
      return Math.max(1.0, this.ctx.gov.coinsPerBeaker(civ) + this.ctx.effects.civAdd(civ, Stat.SCIENCE_COIN_COST));
   }

   /**
    * Доход города за час, с которого берётся налог цивилизации: часовой доход зданий/коттеджей/торговли (lastHour) плюс
    * продажи Торгового корабля — они зачисляются в казну напрямую и в lastHour не попадают.
    */
   public double taxableCoins(Town t) {
      return Math.max(0.0, t.lastHour(Town.Resource.COINS)) + this.ctx.workshops.shipCoins(t);
   }

   public void hourlyTaxes() {
      this.loadTaxScience();
      long now = System.currentTimeMillis();
      for (Civilization civ : this.reg.civs.values()) {
         double coins = 0.0;
         double beakers = 0.0;
         for (Town t : this.reg.townsOf(civ)) {
            double income = this.taxableCoins(t);
            double tax = income * this.ctx.gov.effectiveTax(civ);
            if (!(tax <= 0.0) && t.withdraw(tax)) {
               // ничего не изучается — доля «в науку» не сгорает, а остаётся в казне цивилизации
               double science = civ.researching() == null ? 0.0 : tax * civ.sciencePercent();
               civ.deposit(tax - science);
               double perBeaker = this.coinsPerBeaker(civ);
               civ.setResearchProgress(civ.researchProgress() + science / perBeaker);
               coins += science;
               beakers += science / perBeaker;
            }
         }

         this.taxScience.put(civ.key(), new TaxScience(coins, beakers, now));
      }

      this.saveTaxScience();
   }

   /** Чего не хватает провинции, чтобы строить Капитолий: технологии CIV_TECHS и 3 уровень культуры столицы. */
   public List<String> capitolPrereqsMissing(Civilization c) {
      List<String> out = new ArrayList<>();

      for (String id : CIV_TECHS) {
         if (!c.hasTech(id)) {
            out.add("изучить «" + this.ctx.research.name(id) + "»");
         }
      }

      Town cap = this.reg.town(c.capital());
      int lvl = cap == null ? 0 : cap.cultureLevel(this.ctx.cultureLevels).level();
      if (lvl < 3) {
         out.add("3 уровень культуры столицы (сейчас " + lvl + ")");
      }

      return out;
   }

   /**
    * Один раз (флаг migrations.yml → capitol-cleanup): Капитолии не в столице своей цивилизации и не в захваченных
    * городах сносятся с возвратом цены в казну города; если у города не осталось Ратуши — она строится заново на том же
    * месте. Незаконченные стройки Капитолия вне столицы отменяются с возвратом.
    */
   /**
    * Один раз (флаг migrations.yml → obsolete-structures): Госпиталь и Конюшня убраны из игры — стоящие сносятся с возвратом
    * цены в казну города (местность восстанавливается, если есть слепок; иначе блоки остаются обычными), стройки отменяются
    * с возвратом. Мэры получают записку.
    */
   public void removeObsolete() {
      File f = new File(this.ctx.plugin.getDataFolder(), "migrations.yml");
      YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
      if ("done".equals(y.getString("obsolete-structures"))) {
         return;
      }

      int removed = 0;
      for (StructureInstance si : List.copyOf(this.ctx.structures.values())) {
         if (!BuildRules.REMOVED.contains(si.def().id())) {
            continue;
         }

         Town t = this.reg.town(si.town());
         double refund = t == null ? 0.0 : this.ctx.buildRules.cost(si.def(), t);
         if (this.ctx.terrain.has(si.uid())) {
            this.ctx.construction.demolish(si);
         } else {
            this.ctx.structures.remove(si.uid());
            this.reg.removeShape("structure:" + si.uid());
         }

         removed++;
         this.ctx.plugin.getLogger().info(si.def().nameRu() + " " + si.uid() + " (город " + si.town() + ") убрана из игры, возврат " + refund);
         if (t != null) {
            t.add(Town.Resource.COINS, refund);
            this.mayorNotes
               .computeIfAbsent(t.name().toLowerCase(java.util.Locale.ROOT), k -> new ArrayList<>())
               .add("§e«" + si.def().nameRu() + "» убрана из игры (её нет на вики VimeWorld). Возвращено " + Msg.coins(refund) + ".");
         }
      }

      for (ConstructionService.Job j : List.copyOf(this.ctx.construction.jobs.values())) {
         if (!BuildRules.REMOVED.contains(j.def.id())) {
            continue;
         }

         Town t = this.reg.town(j.town);
         this.ctx.construction.abort(j);
         removed++;
         if (t != null) {
            double refund = this.ctx.buildRules.cost(j.def, t);
            t.add(Town.Resource.COINS, refund);
            this.mayorNotes
               .computeIfAbsent(t.name().toLowerCase(java.util.Locale.ROOT), k -> new ArrayList<>())
               .add("§eСтройка «" + j.def.nameRu() + "» отменена: постройка убрана из игры. Возвращено " + Msg.coins(refund) + ".");
         }
      }

      this.ctx.effects.invalidate();
      y.set("obsolete-structures", "done");
      try {
         y.save(f);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("migrations.yml: " + e.getMessage());
      }

      if (removed > 0) {
         this.ctx.plugin.getLogger().info("Убрано устаревших построек (Госпиталь, Конюшня): " + removed);
      }
   }

   public void cleanupCapitols() {
      File f = new File(this.ctx.plugin.getDataFolder(), "migrations.yml");
      YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
      if ("done".equals(y.getString("capitol-cleanup"))) {
         return;
      }

      int removed = 0;
      for (StructureInstance si : List.copyOf(this.ctx.structures.values())) {
         if (!si.def().id().equals("capitol")) {
            continue;
         }

         Town t = this.reg.town(si.town());
         Civilization c = t == null ? null : this.reg.civOf(t);
         if (t == null || c == null || t.captured() || t.name().equalsIgnoreCase(c.capital())) {
            continue;
         }

         double refund = this.ctx.buildRules.cost(si.def(), t);
         World w = Bukkit.getWorld(si.world());
         int x = si.cornerX();
         int yy = si.cornerY();
         int z = si.cornerZ();
         this.ctx.construction.demolish(si);
         t.add(Town.Resource.COINS, refund);
         removed++;
         String note = "§eКапитолий в городе " + t.name() + " снесён: Капитолий может стоять только в столице. Возвращено " + Msg.coins(refund) + ".";
         this.ctx.plugin.getLogger().info("Капитолий " + si.uid() + " (город " + t.name() + ", не столица) снесён, возврат " + refund);
         boolean hasHall = this.ctx.structures.values().stream().anyMatch(s -> s.def().id().equals("town_hall") && s.town().equalsIgnoreCase(t.name()))
            || this.ctx.construction.jobs.values().stream().anyMatch(j -> j.def.id().equals("town_hall") && j.town.equalsIgnoreCase(t.name()));
         if (!hasHall && w != null) {
            try {
               TemplateRepository.Resolved res = this.ctx.templates.resolve(this.hallDef(), this.ctx.templateFolders.get("town_hall"), "south");
               this.ctx.construction.start(this.hallDef(), t, w, x, yy, z, res);
               note = note + " Ратуша строится заново на том же месте.";
            } catch (IOException | RuntimeException e) {
               this.ctx.plugin.getLogger().warning("Ратуша для " + t.name() + " не поставлена: " + e.getMessage());
            }
         }

         this.mayorNotes.computeIfAbsent(t.name().toLowerCase(java.util.Locale.ROOT), k -> new ArrayList<>()).add(note);
      }

      for (ConstructionService.Job j : List.copyOf(this.ctx.construction.jobs.values())) {
         if (!j.def.id().equals("capitol")) {
            continue;
         }

         Town t = this.reg.town(j.town);
         Civilization c = t == null ? null : this.reg.civOf(t);
         if (t != null && c != null && !t.name().equalsIgnoreCase(c.capital())) {
            this.ctx.construction.abort(j);
            double refund = this.ctx.buildRules.cost(j.def, t);
            t.add(Town.Resource.COINS, refund);
            removed++;
            this.mayorNotes
               .computeIfAbsent(t.name().toLowerCase(java.util.Locale.ROOT), k -> new ArrayList<>())
               .add("§eСтройка Капитолия в городе " + t.name() + " отменена: Капитолий строится только в столице. Возвращено " + Msg.coins(refund) + ".");
         }
      }

      y.set("capitol-cleanup", "done");
      y.set("capitol-cleanup-removed", removed);
      try {
         y.save(f);
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("migrations.yml: " + e.getMessage());
      }

      this.saveMayorNotes();
   }

   /** Сообщения мэрам, которые надо показать при входе (город → строки). */
   private final Map<String, List<String>> mayorNotes = new java.util.HashMap<>();

   private File notesFile() {
      return new File(this.ctx.plugin.getDataFolder(), "mayor-notes.yml");
   }

   private void saveMayorNotes() {
      YamlConfiguration y = new YamlConfiguration();
      this.mayorNotes.forEach(y::set);
      try {
         y.save(this.notesFile());
      } catch (IOException e) {
         this.ctx.plugin.getLogger().warning("mayor-notes.yml: " + e.getMessage());
      }
   }

   /** Показать мэру отложенные сообщения его города (и забыть их). */
   public void showMayorNotes(Player p) {
      if (this.mayorNotes.isEmpty()) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(this.notesFile());
         for (String k : y.getKeys(false)) {
            this.mayorNotes.put(k, new ArrayList<>(y.getStringList(k)));
         }
      }

      Resident r = this.reg.resident(p);
      Town t = r == null ? null : this.reg.townOf(r);
      if (t != null && t.isAdmin(p.getUniqueId())) {
         List<String> notes = this.mayorNotes.remove(t.name().toLowerCase(java.util.Locale.ROOT));
         if (notes != null) {
            notes.forEach(p::sendMessage);
            this.saveMayorNotes();
         }
      }
   }

   /** Свой Капитолий цивилизации — в её столице (захваченные чужие не считаются). */
   public boolean hasOwnCapitol(Civilization c) {
      return this.ctx
         .structures
         .values()
         .stream()
         .anyMatch(s -> s.def().id().equals("capitol") && s.town().equalsIgnoreCase(c.capital()) && this.reg.town(s.town()) != null && c.key().equals(this.reg.town(s.town()).civ()));
   }

   public List<String> civilizationChecklist(Civilization c) {
      List<String> out = new ArrayList<>();

      for (String id : CIV_TECHS) {
         out.add((c.hasTech(id) ? "§a✔" : "§c✘") + " §fИзучено «" + this.ctx.research.name(id) + "»");
      }

      Town cap = this.reg.town(c.capital());
      int lvl = cap == null ? 0 : cap.cultureLevel(this.ctx.cultureLevels).level();
      out.add((lvl >= 3 ? "§a✔" : "§c✘") + " §f3 уровень культуры в столице §7(сейчас " + lvl + ")");
      boolean capitol = this.hasOwnCapitol(c);
      boolean ready = this.capitolPrereqsMissing(c).isEmpty();
      out.add(
         (capitol ? "§a✔" : "§c✘")
            + " §fКапитолий достроен в столице §7"
            + (capitol || ready ? "(/build capitol, 125 000 монет)" : "(откроется после пунктов выше)")
      );
      return out;
   }

   public void checkCivilizationStatus(Civilization c) {
      if (c.province()) {
         if (this.civilizationChecklist(c).stream().allMatch(l -> l.startsWith("§a"))) {
            c.setProvince(false);
            Bukkit.broadcast(Component.text("§6[Civ] §r§6§lПровинция " + c.name() + " стала цивилизацией!"));
         }
      }
   }

   public void tell(Town t, String text) {
      for (UUID id : t.residents()) {
         Player p = Bukkit.getPlayer(id);
         if (p != null) {
            p.sendMessage("§b[" + t.name() + "] §r" + text);
         }
      }
   }

   public void tellCiv(Civilization c, String text) {
      for (Town t : this.reg.townsOf(c)) {
         for (UUID id : t.residents()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
               p.sendMessage("§d[" + c.name() + "] §r" + text);
            }
         }
      }
   }

   public int claimCount(Civilization c) {
      int n = 0;

      for (Town t : this.reg.townsOf(c)) {
         n += t.plots().size();
      }

      return n;
   }

   public Plot plotHere(Player p) {
      Town t = this.reg.townAt(p.getLocation().getBlock());
      return t == null ? null : t.plot(p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
   }

   private record Placement(TemplateRepository.Resolved res, Template t, int x, int y, int z, List<String> problems) {
      void check() {
         if (!this.problems.isEmpty()) {
            throw Msg.fail(String.join("; ", this.problems));
         }
      }
   }
}
