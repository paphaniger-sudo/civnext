package dev.civnext.paper;

import dev.civnext.paper.civ.ProtectionListener;
import dev.civnext.paper.civ.ResidentListener;
import dev.civnext.paper.civ.StructureInteractListener;
import dev.civnext.paper.command.AuctionCommand;
import dev.civnext.paper.command.BuildCommand;
import dev.civnext.paper.command.CampCommand;
import dev.civnext.paper.command.CivCommand;
import dev.civnext.paper.command.PlotCommand;
import dev.civnext.paper.command.ResidentCommand;
import dev.civnext.paper.command.SimpleCommands;
import dev.civnext.paper.command.TownCommand;
import dev.civnext.paper.debug.DevCommand;
import dev.civnext.paper.gui.Hotkeys;
import dev.civnext.paper.gui.MenuListener;
import dev.civnext.paper.gui.QuickActions;
import dev.civnext.paper.gui.Ui;
import dev.civnext.paper.item.CombatListener;
import dev.civnext.paper.item.CraftListener;
import dev.civnext.paper.item.ItemBehaviorListener;
import dev.civnext.paper.persist.DataStore;
import dev.civnext.paper.world.ChestRepair;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class CivNextPlugin extends JavaPlugin {
   private CivContext ctx;
   private DataStore store;
   private long lastNanos;

   public void onEnable() {
      this.ctx = new CivContext(this);
      this.ctx.load();
      this.store = new DataStore(this.ctx);
      this.store.load();
      this.ctx.saver = this.store::save;
      this.ctx.alignDaily();
      this.ctx.walls.load();
      this.ctx.upgrades.load();
      this.ctx.bindWorld();
      this.ctx.townSvc.cleanupCapitols();
      this.ctx.townSvc.removeObsolete();
      // ставка налога выше потолка текущего строя (осталась от прошлого строя) — опускается до потолка
      this.ctx.gov.clampAllTaxes();
      this.ctx.items.registerRecipes();
      this.ctx.wiki.load();
      Ui.init(this, this.ctx.prompts);
      // графика древа технологий в ресурспаке: раскладка из древа, иконки — из клиентского jar (как у веб-карты)
      dev.civnext.paper.gui.TechArt.TREE = () -> this.ctx.research.tree();
      dev.civnext.paper.gui.TechArt.CLIENT_JAR = dev.civnext.paper.map.BlockModels.findClientJar(
         this.getConfig().getString("webmap.textures", ""), this.getDataFolder(), org.bukkit.Bukkit.getMinecraftVersion()
      );
      CivCommand civ = new CivCommand(this.ctx);
      this.register("cvdev", new DevCommand(this.ctx, this.store));
      this.register("res", new ResidentCommand(this.ctx, civ));
      this.register("camp", new CampCommand(this.ctx));
      this.register("t", new TownCommand(this.ctx));
      this.register("auction", new AuctionCommand(this.ctx));
      this.register("civ", civ);
      this.register("plot", new PlotCommand(this.ctx));
      this.register("here", new PlotCommand.Here2(this.ctx));
      this.register("build", new BuildCommand(this.ctx));
      this.register("wiki", new dev.civnext.paper.command.WikiCommand(this.ctx));
      this.register("money", new SimpleCommands.Money(this.ctx));
      this.register("pay", new SimpleCommands.Pay(this.ctx));
      this.register("dungeon", this.ctx.dungeon);
      this.register("boss", this.ctx.arena);
      this.register(
         "civmap",
         new TabExecutor() {
            public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
               CivNextPlugin.this.ctx.sendMapLink(s);
               return true;
            }

            public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
               return List.of();
            }
         }
      );
      this.register("accept", new SimpleCommands.Answer(this.ctx, true));
      this.register("deny", new SimpleCommands.Answer(this.ctx, false));
      PluginManager pm = this.getServer().getPluginManager();
      pm.registerEvents(new MenuListener(), this);
      pm.registerEvents(this.ctx.wiki, this);
      pm.registerEvents(this.ctx.dungeon.sewer(), this);
      // мир подземелья: лабиринт из схемы (строится при первом запуске или смене схемы)
      this.ctx.dungeon.sewer().init();
      pm.registerEvents(this.ctx.prompts, this);
      pm.registerEvents(new CraftListener(() -> this.ctx.items, this.ctx.techs), this);
      pm.registerEvents(new ItemBehaviorListener(this, () -> this.ctx.items, new ItemBehaviorListener.Founding() {
         @Override
         public void camp(Player p) {
            CivNextPlugin.this.ctx.camps.startFounding(p);
         }

         @Override
         public void province(Player p) {
            CivNextPlugin.this.ctx.townSvc.startProvince(p);
         }

         @Override
         public void book(Player p) {
            CivNextPlugin.this.ctx.screens.hub().open(p);
         }

         @Override
         public void town(Player p) {
            CivNextPlugin.this.ctx.townSvc.startTown(p);
         }

         @Override
         public void warcamp(Player p) {
            CivNextPlugin.this.ctx.warcamps.found(p);
         }
      }), this);
      pm.registerEvents(new CombatListener(this, () -> this.ctx.items, this.ctx.techs), this);
      pm.registerEvents(this.ctx.armorHealth, this);
      pm.registerEvents(this.ctx.walls, this);
      pm.registerEvents(new ProtectionListener(this.ctx), this);
      pm.registerEvents(new StructureInteractListener(this.ctx), this);
      pm.registerEvents(new ResidentListener(this.ctx), this);
      pm.registerEvents(this.ctx.mobs, this);
      pm.registerEvents(this.ctx.enchants, this);
      pm.registerEvents(this.ctx.uiPack, this);
      pm.registerEvents(this.ctx.bosses, this);
      pm.registerEvents(this.ctx.arena, this);
      pm.registerEvents(this.ctx.packHud, this);
      pm.registerEvents(this.ctx.quests, this);
      pm.registerEvents(this.ctx.npcs, this);
      pm.registerEvents(this.ctx.pregen, this);
      pm.registerEvents(this.ctx.towers, this);
      pm.registerEvents(this.ctx.control, this);
      pm.registerEvents(this.ctx.scouts, this);
      pm.registerEvents(this.ctx.trade, this);
      pm.registerEvents(this.ctx.events, this);
      pm.registerEvents(this.ctx.artifacts, this);
      pm.registerEvents(this.ctx.spies, this);
      pm.registerEvents(this.ctx.ruins, this);
      pm.registerEvents(this.ctx.cannons, this);
      // торговый бафф «Отравление»: удар отравляет, жители города с баффом не отравляются
      pm.registerEvents(new dev.civnext.paper.civ.PoisonBuffListener(this.ctx), this);
      pm.registerEvents(new dev.civnext.paper.civ.BoatDrinkListener(), this);
      pm.registerEvents(this.ctx.soulArmor, this);
      this.ctx.soulArmor.start();
      this.lastNanos = System.nanoTime();
      this.getServer().getScheduler().runTaskTimer(this, () -> {
         long now = System.nanoTime();
         long realMs = (now - this.lastNanos) / 1000000L;
         if (realMs > 0L) {
            this.lastNanos += realMs * 1000000L;
            this.ctx.clock.advanceReal(Math.min(realMs, 5000L));
         }
      }, 1L, 1L);
      this.ctx.mobs.start();
      this.ctx.bosses.start();
      // очистка мира раз в 20 минут; она же ведёт таймер волн крыс подземелья
      this.ctx.cleanup.start();
      this.ctx.arena.load();
      this.ctx.arena.start();
      this.ctx.quests.start();
      this.ctx.npcs.start();
      this.ctx.pregen.start();
      this.ctx.towers.start();
      this.ctx.wars.start();
      this.ctx.scouts.start();
      this.ctx.trade.start();
      this.ctx.events.start();
      this.ctx.artifacts.start();
      this.ctx.spies.start();
      this.ctx.workshops.start();
      this.ctx.webmap.start();
      pm.registerEvents(this.ctx.webmap.renderer(), this);
      // меню «Быстрые действия» (G) и кнопка в меню паузы; «Карта мира» открывает адрес веб-карты сразу
      QuickActions.install(this.getLogger(), this.ctx.webmap.running() ? this.ctx.webmap.link() : null);
      pm.registerEvents(new Hotkeys(this.ctx), this);
      this.ctx.techGui.install(this);
      this.ctx.treeMod.install(this);
      this.ctx.talentGui.install(this);
      this.ctx.nationGui.install(this);
      this.ctx.cards.install(this);
      this.ctx.modUi.install(this);
      this.ctx.siege.start();
      pm.registerEvents(this.ctx.talents, this);
      this.ctx.panels.start();
      this.ctx.transport.start();
      this.ctx.perks.start();
      pm.registerEvents(this.ctx.perks, this);
      pm.registerEvents(this.ctx.warcamps, this);
      ChestRepair chestRepair = new ChestRepair(this);
      pm.registerEvents(chestRepair, this);
      this.getServer().getScheduler().runTask(this, chestRepair::repairLoaded);
      // выработка коттеджей и шахт видна сразу, а не только после первого часового тика
      this.getServer().getScheduler().runTaskTimer(this, this.ctx.production::preview, 200L, 6000L);
      this.getServer().getScheduler().runTaskTimer(this, this.ctx.camps::sifterTick, 20L, 20L);
      long hudTicks = Math.max(10, this.getConfig().getInt("hud.refresh-ticks", 20));
      this.getServer().getScheduler().runTaskTimer(this, this.ctx.hud::tick, 40L, hudTicks);
      long saveTicks = 20L * Math.max(30, this.getConfig().getInt("clock.real-save-interval-seconds", 300));
      this.getServer().getScheduler().runTaskTimer(this, this.store::save, saveTicks, saveTicks);
      this.getLogger()
         .info(
            "CivNext включён: построек в каталоге "
               + this.ctx.catalog.size()
               + ", биомов "
               + this.ctx.biomes.size()
               + ", городов "
               + this.ctx.towns.size()
               + ", лагерей "
               + this.ctx.civ.camps.size()
               + ", цивилизаций "
               + this.ctx.civ.civs.size()
               + ", предметов "
               + this.ctx.items.catalog().size()
               + ", технологий "
               + this.ctx.research.tree().all().size()
               + ", скорость времени x"
               + this.ctx.clock.speed()
         );
   }

   private void register(String name, TabExecutor exec) {
      PluginCommand cmd = this.getCommand(name);
      if (cmd != null) {
         cmd.setExecutor(exec);
         cmd.setTabCompleter(exec);
      } else {
         this.getLogger().warning("Команда /" + name + " не объявлена в plugin.yml");
      }
   }

   public void onDisable() {
      if (this.ctx != null) {
         this.ctx.pregen.stop();
      }

      if (this.ctx != null) {
         this.ctx.techGui.uninstall();
         this.ctx.siege.stop();
         this.ctx.webmap.stop();
      }

      if (this.ctx != null) {
         this.ctx.panels.stop();
      }

      if (this.ctx != null) {
         this.ctx.preview.clearAll();
         this.ctx.npcs.stop();
         this.ctx.trade.removeHolograms();
      }

      if (this.ctx != null) {
         this.ctx.trade.save();
      }

      if (this.store != null && this.ctx != null && this.ctx.clock != null) {
         this.store.save();
      }
   }
}
