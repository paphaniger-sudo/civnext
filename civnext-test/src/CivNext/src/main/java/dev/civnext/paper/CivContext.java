package dev.civnext.paper;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.culture.BiomeYieldTable;
import dev.civnext.core.culture.CultureLevels;
import dev.civnext.core.economy.Town;
import dev.civnext.core.foundation.FoundationReport;
import dev.civnext.core.foundation.FoundationValidator;
import dev.civnext.core.foundation.ReinforcementTable;
import dev.civnext.core.grid.ChunkGrid;
import dev.civnext.core.grid.Footprint;
import dev.civnext.core.item.ItemCatalog;
import dev.civnext.core.structure.StructureDef;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.core.template.Template;
import dev.civnext.core.time.GameClock;
import dev.civnext.paper.arena.BossArena;
import dev.civnext.paper.civ.ArtifactService;
import dev.civnext.paper.civ.BankService;
import dev.civnext.paper.civ.BarracksService;
import dev.civnext.paper.civ.BuildPreview;
import dev.civnext.paper.civ.BuildRules;
import dev.civnext.paper.civ.CampService;
import dev.civnext.paper.civ.CivBonuses;
import dev.civnext.paper.civ.CivRegistry;
import dev.civnext.paper.civ.ConstructionService;
import dev.civnext.paper.civ.EffectsService;
import dev.civnext.paper.civ.EventService;
import dev.civnext.paper.civ.GovernmentService;
import dev.civnext.paper.civ.Hud;
import dev.civnext.paper.civ.Invites;
import dev.civnext.paper.civ.MarketService;
import dev.civnext.paper.civ.WorldMarketService;
import dev.civnext.paper.civ.MiningService;
import dev.civnext.paper.civ.NationService;
import dev.civnext.paper.civ.ProductionService;
import dev.civnext.paper.civ.Prompts;
import dev.civnext.paper.civ.ReligionService;
import dev.civnext.paper.civ.ResearchService;
import dev.civnext.paper.civ.RuinService;
import dev.civnext.paper.civ.Shape;
import dev.civnext.paper.civ.ShopService;
import dev.civnext.paper.civ.SpaceService;
import dev.civnext.paper.civ.SpyService;
import dev.civnext.paper.civ.StructurePerksService;
import dev.civnext.paper.civ.StyleService;
import dev.civnext.paper.civ.TalentService;
import dev.civnext.paper.civ.TownService;
import dev.civnext.paper.civ.TradeService;
import dev.civnext.paper.civ.TransportService;
import dev.civnext.paper.civ.UndoStore;
import dev.civnext.paper.civ.VictoryService;
import dev.civnext.paper.civ.WaterSites;
import dev.civnext.paper.civ.WonderService;
import dev.civnext.paper.civ.WorkshopService;
import dev.civnext.paper.ench.EnchantService;
import dev.civnext.paper.gui.BuffsScreen;
import dev.civnext.paper.gui.PackHud;
import dev.civnext.paper.gui.PanelService;
import dev.civnext.paper.gui.Screens;
import dev.civnext.paper.gui.UiPack;
import dev.civnext.paper.item.ItemRegistry;
import dev.civnext.paper.item.TechGate;
import dev.civnext.paper.map.WebMap;
import dev.civnext.paper.map.WorldPregen;
import dev.civnext.paper.mob.BossService;
import dev.civnext.paper.mob.DungeonService;
import dev.civnext.paper.world.CleanupService;
import dev.civnext.paper.mob.MobService;
import dev.civnext.paper.npc.DialogService;
import dev.civnext.paper.npc.NpcService;
import dev.civnext.paper.npc.StewardService;
import dev.civnext.paper.quest.QuestService;
import dev.civnext.paper.war.CannonService;
import dev.civnext.paper.war.ControlService;
import dev.civnext.paper.war.ScoutService;
import dev.civnext.paper.war.TowerService;
import dev.civnext.paper.war.WarCampService;
import dev.civnext.paper.war.WarService;
import dev.civnext.paper.world.BiomeCache;
import dev.civnext.paper.world.LegacyBlockMapper;
import dev.civnext.paper.world.TemplatePaster;
import dev.civnext.paper.world.TemplateRepository;
import dev.civnext.paper.world.WorldSampler;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class CivContext {
   public static final String T_ECONOMY = "economy.hourly";
   public static final String T_REGEN = "structures.regen";
   public static final String T_FOUNDATION = "structures.foundation";
   private static final long HOUR = 3600000L;
   private static final long MINUTE = 60000L;
   public final JavaPlugin plugin;
   public GameClock clock;
   public CultureLevels cultureLevels;
   public final BiomeYieldTable biomes = new BiomeYieldTable();
   public ReinforcementTable reinforcement;
   public FoundationValidator validator;
   public TemplateRepository templates;
   public TemplatePaster paster;
   public LegacyBlockMapper legacy;
   public final BiomeCache biomeCache = new BiomeCache(2048);
   public ItemRegistry items;
   public final TechGate techs = new TechGate();
   public final CivRegistry civ;
   public final Prompts prompts;
   public final Invites invites = new Invites();
   public final UndoStore undo;
   public final CampService camps;
   public final ConstructionService construction;
   public final dev.civnext.paper.world.TerrainSnapshots terrain;
   public final TownService townSvc;
   private final Map<String, CivContext.Stats> stats = new LinkedHashMap<>();
   public final Map<String, StructureDef> catalog = new LinkedHashMap<>();
   public final Map<String, String> templateFolders = new LinkedHashMap<>();
   public final Map<String, Town> towns = new LinkedHashMap<>();
   public final Map<String, StructureInstance> structures = new LinkedHashMap<>();
   public Runnable saver = () -> {};
   public boolean warActive;
   public long warSinceGameMs;
   public double baseCulturePerHour;
   public double baseCoinsPerHour;
   public boolean opsMayIgnoreFoundation;
   private int structureSeq;
   public final UiPack uiPack;
   public final PanelService panels;
   public final WebMap webmap;
   public final ProductionService production;
   public final MiningService mining;
   public final BankService bank;
   public final EnchantService enchants;
   public final MobService mobs;
   public final BossService bosses;
   public final DungeonService dungeon;
   public final CleanupService cleanup;
   /** Окно древа технологий поверх сундука (с ресурспаком); слушатель регистрирует плагин. */
   public final dev.civnext.paper.gui.TechChest techGui = new dev.civnext.paper.gui.TechChest(this);
   /** Действия в древе технологий — общие для окна-сундука и клиентского мода. */
   public final dev.civnext.paper.civ.ResearchActions researchActions = new dev.civnext.paper.civ.ResearchActions(this);
   /** Древо технологий в клиентском моде (канал civnext:tree); без мода — окно-сундук techGui. */
   public final dev.civnext.paper.gui.TreeModService treeMod = new dev.civnext.paper.gui.TreeModService(this);
   /** Улучшения «как стройка»: уровень города, уровень военных лагерей цивилизации. */
   public final dev.civnext.paper.civ.UpgradeService upgrades = new dev.civnext.paper.civ.UpgradeService(this);
   /** Стены-линии из сегментов (вики «Стена»). */
   public final dev.civnext.paper.civ.WallService walls = new dev.civnext.paper.civ.WallService(this);
   /** Урон по постройкам в войну (кирка, пушки), руины и их ремонт. */
   public final dev.civnext.paper.war.SiegeService siege = new dev.civnext.paper.war.SiegeService(this);
   /** Максимумы HP построек из прежней копии каталога (заполняются только при обновлении catalog-version). */
   public final Map<String, Double> oldMaxHp = new java.util.HashMap<>();
   /** Универсальное меню карточек: мод → сундук → диалоги (улучшения города и др.). */
   public final dev.civnext.paper.gui.Cards cards = new dev.civnext.paper.gui.Cards(this);
   /** Окна и HUD в клиентском моде (протокол 5). */
   public final dev.civnext.paper.gui.ModUi modUi = new dev.civnext.paper.gui.ModUi(this);
   /** Все улучшения города (/t upgrade). */
   public final dev.civnext.paper.civ.TownUpgrades townUpgrades = new dev.civnext.paper.civ.TownUpgrades(this);
   /** Выбор нации окном-сундуком (без мода, с ресурспаком). */
   public final dev.civnext.paper.gui.NationChest nationGui = new dev.civnext.paper.gui.NationChest(this);
   /** Таланты окном-сундуком (без мода, с ресурспаком). */
   public final dev.civnext.paper.gui.TalentChest talentGui = new dev.civnext.paper.gui.TalentChest(this);
   /** Здоровье от заточки брони + приведение предметов к каталогу (имена, формат заточки). */
   public final dev.civnext.paper.civ.ArmorHealthService armorHealth = new dev.civnext.paper.civ.ArmorHealthService(this);
   /** Внутриигровая вики (/wiki). */
   public final dev.civnext.paper.wiki.WikiService wiki = new dev.civnext.paper.wiki.WikiService(this);
   /** Броня Души: Регенерация I, вдвое меньший урон, потолок урона от игроков. */
   public final dev.civnext.paper.civ.SoulArmorListener soulArmor = new dev.civnext.paper.civ.SoulArmorListener(this);
   public final BossArena arena;
   public final PackHud packHud;
   public final QuestService quests;
   public final BuffsScreen buffs;
   public final StewardService steward;
   public final DialogService dialogs;
   public final NpcService npcs;
   public final WorldPregen pregen;
   public final WarService wars;
   public final TowerService towers;
   public final BarracksService barracks;
   public final ControlService control;
   public final ScoutService scouts;
   public final ShopService shops;
   public final TradeService trade;
   public final MarketService market;
   public final WorldMarketService worldMarket;
   public final ReligionService religion;
   public final TalentService talents;
   public final NationService nations;
   public final CivBonuses bonuses;
   public final EventService events;
   public final WonderService wonders;
   public final ArtifactService artifacts;
   public final SpyService spies;
   public final SpaceService space;
   public final VictoryService victory;
   public final WorkshopService workshops;
   public final RuinService ruins;
   public final CannonService cannons;
   public final WarCampService warcamps;
   public final TransportService transport;
   public final StructurePerksService perks;
   public final StyleService styles;
   public final GovernmentService gov;
   public final BuildRules buildRules;
   public final Screens screens;
   public final ResearchService research;
   public final EffectsService effects;
   public final BuildPreview preview = new BuildPreview(this);
   public final Hud hud = new Hud(this);
   public static final String T_CAMP = "camp.hourly";
   public static final String T_BUILD = "construction.minute";
   public static final String T_DAILY = "civ.daily";
   public static final String T_MINING = "mining.minute";
   public static final String T_RESEARCH = "research.minute";
   public static final String T_BARRACKS = "barracks.minute";

   public CivContext.Stats stats(String id) {
      return this.stats.get(id);
   }

   private void loadStats() {
      this.stats.clear();
      InputStream res = this.plugin.getResource("structure_stats.yml");
      if (res != null) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
         ConfigurationSection root = y.getConfigurationSection("stats");
         if (root != null) {
            for (String id : root.getKeys(false)) {
               ConfigurationSection s = root.getConfigurationSection(id);
               if (s != null) {
                  this.stats
                     .put(
                        id,
                        new CivContext.Stats(
                           s.getDouble("cost"),
                           s.getDouble("upkeep"),
                           s.getDouble("hammers"),
                           s.getDouble("hp"),
                           s.getDouble("points"),
                           s.getInt("limit"),
                           s.getString("limit-scope", "town"),
                           s.getString("tech", ""),
                           s.getString("requires", "")
                        )
                     );
               }
            }
         }
      }
   }

   public void save() {
      this.saver.run();
   }

   public CivContext(JavaPlugin plugin) {
      this.plugin = plugin;
      this.civ = new CivRegistry(this.towns);
      this.prompts = new Prompts(plugin);
      this.undo = new UndoStore(plugin.getDataFolder());
      this.camps = new CampService(this);
      this.construction = new ConstructionService(this);
      this.terrain = new dev.civnext.paper.world.TerrainSnapshots(this);
      this.townSvc = new TownService(this);
      this.research = new ResearchService(this);
      this.effects = new EffectsService(this);
      this.buildRules = new BuildRules(this);
      this.gov = new GovernmentService(this);
      this.mobs = new MobService(this);
      this.enchants = new EnchantService(this);
      this.bank = new BankService(this);
      this.mining = new MiningService(this);
      this.production = new ProductionService(this);
      this.webmap = new WebMap(this);
      this.uiPack = new UiPack(this);
      this.panels = new PanelService(this);
      this.bosses = new BossService(this);
      this.dungeon = new DungeonService(this);
      this.cleanup = new CleanupService(this);
      this.arena = new BossArena(this);
      this.packHud = new PackHud(this);
      this.quests = new QuestService(this);
      this.buffs = new BuffsScreen(this);
      this.steward = new StewardService(this);
      this.dialogs = new DialogService(this);
      this.npcs = new NpcService(this);
      this.pregen = new WorldPregen(this);
      this.wars = new WarService(this);
      this.towers = new TowerService(this);
      this.barracks = new BarracksService(this);
      this.control = new ControlService(this);
      this.scouts = new ScoutService(this);
      this.shops = new ShopService(this);
      this.trade = new TradeService(this);
      this.market = new MarketService(this);
      this.worldMarket = new WorldMarketService(this);
      this.religion = new ReligionService(this);
      this.talents = new TalentService(this);
      this.nations = new NationService(this);
      this.bonuses = new CivBonuses(this);
      this.events = new EventService(this);
      this.wonders = new WonderService(this);
      this.artifacts = new ArtifactService(this);
      this.spies = new SpyService(this);
      this.space = new SpaceService(this);
      this.victory = new VictoryService(this);
      this.workshops = new WorkshopService(this);
      this.ruins = new RuinService(this);
      this.cannons = new CannonService(this);
      this.warcamps = new WarCampService(this);
      this.transport = new TransportService(this);
      this.perks = new StructurePerksService(this);
      this.styles = new StyleService(this);
      this.screens = new Screens(this);
   }

   public void bindWorld() {
      this.civ.rebuildClaimIndex();
      this.effects.invalidate();

      for (StructureInstance s : this.structures.values()) {
         try {
            Template t = this.construction.template(s.def(), s.templateFile());
            this.civ.addShape(Shape.of("structure:" + s.uid(), s.world(), s.cornerX(), s.cornerY(), s.cornerZ(), t));
         } catch (IOException e) {
            this.plugin.getLogger().warning("Постройка " + s.uid() + ": нет шаблона для защиты — " + e.getMessage());
         }
      }

      for (Camp c : List.copyOf(this.civ.camps.values())) {
         try {
            this.camps.bind(c, false);
         } catch (RuntimeException e) {
            this.plugin.getLogger().warning("Лагерь " + c.name() + " не привязан: " + e.getMessage());
         }
      }
   }

   private void refreshCatalogCopy() {
      File f = new File(this.plugin.getDataFolder(), "structures.yml");

      try (InputStream in = this.plugin.getResource("structures.yml")) {
         if (in != null) {
            YamlConfiguration jar = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            int have = YamlConfiguration.loadConfiguration(f).getInt("catalog-version", 0);
            int want = jar.getInt("catalog-version", 0);
            if (want > have) {
               // прежние максимумы HP — чтобы DataStore пересчитал прочность построек пропорционально
               this.oldMaxHp.clear();
               org.bukkit.configuration.ConfigurationSection old = YamlConfiguration.loadConfiguration(f).getConfigurationSection("structures");
               if (old != null) {
                  for (String id : old.getKeys(false)) {
                     this.oldMaxHp.put(id, old.getDouble(id + ".max-hp", 0.0));
                  }
               }

               Files.copy(f.toPath(), new File(this.plugin.getDataFolder(), "structures.yml.bak").toPath(), StandardCopyOption.REPLACE_EXISTING);
               this.plugin.saveResource("structures.yml", true);
               this.plugin.getLogger().info("structures.yml обновлён до версии каталога " + want + " (старая копия — structures.yml.bak)");
            }
         }
      } catch (IOException e) {
         this.plugin.getLogger().warning("Не удалось обновить structures.yml: " + e.getMessage());
      }
   }

   public void load() {
      this.plugin.saveDefaultConfig();

      for (String res : new String[]{"culture.yml", "foundation.yml", "structures.yml"}) {
         if (!new File(this.plugin.getDataFolder(), res).exists()) {
            this.plugin.saveResource(res, false);
         }
      }

      this.refreshCatalogCopy();
      this.plugin.reloadConfig();
      FileConfiguration cfg = this.plugin.getConfig();
      this.baseCulturePerHour = cfg.getDouble("economy.base-culture-per-hour", 10.0);
      this.baseCoinsPerHour = cfg.getDouble("economy.base-coins-per-hour", 0.0);
      this.opsMayIgnoreFoundation = cfg.getBoolean("foundation.ops-may-ignore", true);
      YamlConfiguration found = this.yaml("foundation.yml");
      this.validator = new FoundationValidator(
         found.getInt("shallow-depth", 10),
         found.getDouble("shallow-requirement", 0.8),
         found.getDouble("deep-requirement", 0.24),
         found.getInt("max-depth", 64)
      );
      this.reinforcement = ReinforcementTable.defaults();
      this.reinforcement.setDefaultSolid(found.getDouble("default-solid", 1.0));
      this.reinforcement.setDefaultNonSolid(found.getDouble("default-non-solid", 0.0));
      ConfigurationSection vals = found.getConfigurationSection("values");
      if (vals != null) {
         for (String k : vals.getKeys(false)) {
            this.reinforcement.put(k, vals.getDouble(k));
         }
      }

      this.loadCulture(this.yaml("culture.yml"));
      this.loadCatalog(this.yaml("structures.yml"));
      this.loadStats();
      this.loadItems();
      this.research.load();
      this.effects.load();
      this.mobs.load();
      this.enchants.load();
      this.bosses.load();
      this.dungeon.load();
      this.quests.load();
      this.wars.load();
      this.barracks.load();
      this.shops.load();
      this.trade.load();
      this.market.load();
      this.worldMarket.load();
      this.styles.load();
      this.religion.load();
      this.talents.load();
      this.nations.load();
      this.events.load();
      this.wonders.load();
      this.space.load();
      this.victory.load();
      this.ruins.load();
      this.techs.setEnforce(cfg.getBoolean("items.enforce-techs", true));
      this.techs.setLookup((p, tech) -> {
         Civilization c = this.civ.civOf(this.civ.resident(p));
         return c != null && c.hasTech(tech);
      });
      // главное здание готово: старое (Ратуша под Капитолий или прежнее при переносе города) сносится, центр культуры переезжает
      this.construction.onComplete.put("town_hall", si -> this.townSvc.mainBuilt(si));
      this.construction.onComplete.put("capitol", si -> {
         this.townSvc.mainBuilt(si);
         Civilization c = this.civ.civOf(this.civ.town(si.town()));
         if (c != null) {
            this.townSvc.checkCivilizationStatus(c);
         }
      });

      for (String tb : List.of("trade_outpost", "plantation", "ore_mine", "oil_rig", "fishing_boat")) {
         this.construction.onComplete.put(tb, si -> this.trade.restoreColumns());
      }

      this.construction.onComplete.put("barracks", si -> {
         Town t = this.civ.town(si.town());
         if (t != null) {
            this.barracks.updateSigns(t);
         }
      });
      this.legacy = new LegacyBlockMapper(this.plugin.getLogger());
      this.templates = new TemplateRepository(this.plugin.getDataFolder(), cfg.getString("templates.theme", "default"), this.plugin.getLogger(), this.legacy);
      this.paster = new TemplatePaster(this.plugin, this.legacy, cfg.getInt("paste.blocks-per-tick", 20000));
   }

   private void loadCulture(YamlConfiguration y) {
      List<CultureLevels.Level> lv = new ArrayList<>();

      for (Map<?, ?> m : y.getMapList("levels")) {
         lv.add(new CultureLevels.Level(((Number)m.get("level")).intValue(), ((Number)m.get("culture")).doubleValue(), ((Number)m.get("radius")).intValue()));
      }

      this.cultureLevels = lv.isEmpty() ? CultureLevels.vimeworld() : new CultureLevels(lv);
      ConfigurationSection b = y.getConfigurationSection("biomes");
      if (b != null) {
         for (String id : b.getKeys(false)) {
            ConfigurationSection s = b.getConfigurationSection(id);
            if (s != null) {
               this.biomes
                  .put(
                     id,
                     new BiomeYieldTable.Yield(
                        s.getDouble("hammers"), s.getDouble("growth"), s.getDouble("happiness"), s.getDouble("beakers"), s.getDouble("coins")
                     )
                  );
            }
         }
      }
   }

   private void loadCatalog(YamlConfiguration y) {
      this.catalog.clear();
      this.templateFolders.clear();
      ConfigurationSection root = y.getConfigurationSection("structures");
      if (root != null) {
         for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s != null) {
               StructureDef d = new StructureDef(
                  id,
                  s.getString("name", id),
                  s.getString("category", ""),
                  s.getString("era", ""),
                  Footprint.parse(s.getString("footprint", "CUSTOM")),
                  s.getBoolean("wonder"),
                  s.getInt("max-hp", 1000),
                  s.getDouble("regen-per-minute"),
                  s.getDouble("hammer-cost"),
                  s.getDouble("upkeep"),
                  s.getString("nation", ""),
                  s.getString("template", "missing")
               );
               this.catalog.put(id, d);
               this.templateFolders.put(id, s.getString("template-folder", "structures/" + id));
            }
         }
      }
   }

   private void loadItems() {
      File own = new File(this.plugin.getDataFolder(), "items.yml");
      YamlConfiguration y;
      if (own.exists()) {
         y = YamlConfiguration.loadConfiguration(own);
         this.plugin.getLogger().info("items.yml: используется файл сервера " + own);
      } else {
         InputStream res = this.plugin.getResource("items.yml");
         y = res == null ? new YamlConfiguration() : YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
      }

      Map<String, Object> all = toMap(y);
      File ownExtra = new File(this.plugin.getDataFolder(), "items_extra.yml");
      YamlConfiguration ex = null;
      if (ownExtra.exists()) {
         ex = YamlConfiguration.loadConfiguration(ownExtra);
      } else {
         InputStream res = this.plugin.getResource("items_extra.yml");
         if (res != null) {
            ex = YamlConfiguration.loadConfiguration(new InputStreamReader(res, StandardCharsets.UTF_8));
         }
      }

      if (ex != null && ex.getConfigurationSection("items") != null && all.get("items") instanceof Map<?, ?> m) {
         Map<String, Object> itemsMap = (Map<String, Object>)m;
         itemsMap.putAll(toMap(ex.getConfigurationSection("items")));
      }

      this.items = new ItemRegistry(this.plugin, ItemCatalog.fromMap(all));
   }

   private static Map<String, Object> toMap(ConfigurationSection s) {
      Map<String, Object> out = new LinkedHashMap<>();

      for (String k : s.getKeys(false)) {
         Object v = s.get(k);
         out.put(k, v instanceof ConfigurationSection cs ? toMap(cs) : v);
      }

      return out;
   }

   private YamlConfiguration yaml(String name) {
      File f = new File(this.plugin.getDataFolder(), name);
      YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
      InputStream def = this.plugin.getResource(name);
      if (def != null) {
         y.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(def, StandardCharsets.UTF_8)));
      }

      return y;
   }

   public void alignDaily() {
      String at = this.plugin.getConfig().getString("economy.daily-time", "20:00");
      if (at != null && !at.isBlank()) {
         try {
            ZoneId zone = ZoneId.of(this.plugin.getConfig().getString("war.time.zone", "Europe/Moscow"));
            ZonedDateTime now = ZonedDateTime.now(zone);
            ZonedDateTime next = now.with(LocalTime.parse(at)).withSecond(0).withNano(0);
            if (!next.isAfter(now)) {
               next = next.plusDays(1L);
            }

            long ms = Duration.between(now, next).toMillis();
            this.clock.restoreNextDue("civ.daily", this.clock.now() + (long)(ms * this.clock.speed()));
         } catch (RuntimeException e) {
            this.plugin.getLogger().warning("economy.daily-time: " + e.getMessage());
         }
      }
   }

   public void registerTimers() {
      this.clock.every("camp.hourly", 3600000L, t -> this.camps.hourly());
      this.clock.every("construction.minute", 60000L, t -> this.construction.minuteTick());
      this.clock.every("mining.minute", 60000L, t -> this.mining.minuteTick());
      this.clock.every("research.minute", 60000L, t -> this.research.minuteTick());
      this.clock.every("barracks.minute", 60000L, t -> {
         this.barracks.minuteTick();
         this.shops.minuteTick();
         this.religion.minuteTick();
         this.space.minuteTick();
         this.workshops.minuteTick();
      });
      this.clock.every("civ.daily", 86400000L, t -> {
         this.townSvc.dailyUpkeep();
         this.religion.daily();
         this.victory.check();
      });
      this.clock.every("economy.hourly", 3600000L, this::economyTick);
      this.clock.every("structures.regen", 60000L, t -> this.regenTick(1.0));
      this.clock.every("structures.foundation", 3600000L, t -> this.foundationSweep());
   }

   public void economyTick(long gameTime) {
      this.gov.hourly();
      this.wars.hourly();
      this.talents.hourly();
      this.workshops.hourly();
      this.victory.check();
      this.production.hourly();
      this.effects.hourly();
      this.townSvc.hourlyTaxes();
      this.research.hourly();
   }

   public void regenTick(double minutes) {
      for (StructureInstance s : this.structures.values()) {
         s.regen(minutes, this.warActive);
      }
   }

   public void foundationSweep() {
      for (StructureInstance s : this.structures.values()) {
         World w = Bukkit.getWorld(s.world());
         if (w != null && w.isChunkLoaded(s.cornerX() >> 4, s.cornerZ() >> 4)) {
            this.revalidate(s);
         }
      }
   }

   public FoundationReport revalidate(StructureInstance s) {
      World w = Bukkit.getWorld(s.world());
      if (w == null) {
         return null;
      }

      if (WaterSites.water(s.def().id()) || dev.civnext.paper.civ.TradeService.foundationFree(s.def().id())) {
         s.setFoundation(true, this.clock.now());
         return WaterSites.alwaysOk();
      }

      try {
         Template t = this.construction.template(s.def(), s.templateFile());
         FoundationReport r = this.validator.validate(t.bottomLayer(), s.cornerX(), s.cornerY(), s.cornerZ(), new WorldSampler(w, this.reinforcement));
         boolean wasValid = s.foundationValid();
         s.setFoundation(r.valid(), this.clock.now());
         if (wasValid && !r.valid()) {
            String effect = s.def().wonder() ? "чудо не будет регенерировать во время войны" : "без последствий для обычного здания";
            this.plugin.getLogger().info("[Фундамент] " + s.def().nameRu() + " #" + s.uid() + " стал невалидным (слой y=" + r.firstBadY() + "): " + effect);
         }

         return r;
      } catch (IOException e) {
         this.plugin.getLogger().warning("Не удалось перепроверить " + s.uid() + ": " + e.getMessage());
         return null;
      }
   }

   public String nextStructureId() {
      return Integer.toString(++this.structureSeq);
   }

   public void bumpStructureSeq(int seen) {
      this.structureSeq = Math.max(this.structureSeq, seen);
   }

   /** Карта мира теперь только в браузере: кликабельная ссылка в чат (/civmap). */
   public void sendMapLink(org.bukkit.command.CommandSender s) {
      if (!this.webmap.running() || !this.plugin.getConfig().getBoolean("webmap.enabled", true)) {
         s.sendMessage("§6[Civ] §r§cВеб-карта выключена (webmap.enabled в config.yml).");
         return;
      }

      String url = this.webmap.link();
      s.sendMessage(
         net.kyori.adventure.text.Component.text("[Civ] ", net.kyori.adventure.text.format.NamedTextColor.GOLD)
            .append(net.kyori.adventure.text.Component.text("Карта мира: ", net.kyori.adventure.text.format.NamedTextColor.GRAY))
            .append(
               net.kyori.adventure.text.Component.text(url, net.kyori.adventure.text.format.NamedTextColor.AQUA)
                  .decorate(net.kyori.adventure.text.format.TextDecoration.UNDERLINED)
                  .clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl(url))
                  .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.Component.text("Открыть в браузере")))
            )
      );
   }

   /**
    * Чей это чанк по культуре: заприваченный — города-владельца; иначе ближайшего (по ромбу) города, чья культура
    * его накрывает, при равенстве — с большей культурой. Так же культура делится между соседями на веб-карте.
    */
   public Town townAtChunk(String world, int cx, int cz) {
      Town claim = this.civ.townAtChunk(world, cx, cz);
      if (claim != null) {
         return claim;
      }

      Town best = null;
      long bestDist = Long.MAX_VALUE;
      double bestCulture = -1.0;

      for (Town t : this.towns.values()) {
         if (t.world().equals(world)) {
            int r = t.cultureLevel(this.cultureLevels).radiusChunks();
            long d = ChunkGrid.cultureDistance(t.centerChunkX(), t.centerChunkZ(), cx, cz);
            double culture = t.get(Town.Resource.CULTURE);
            if (d < r && (d < bestDist || d == bestDist && culture > bestCulture)) {
               best = t;
               bestDist = d;
               bestCulture = culture;
            }
         }
      }

      return best;
   }

   public StructureInstance structureAt(String world, int x, int y, int z) {
      for (StructureInstance s : this.structures.values()) {
         if (s.world().equals(world)) {
            int sx = s.def().footprint().chunksA * 16;
            int sz = s.def().footprint().chunksB * 16;
            int size = Math.max(sx, sz);
            if (size == 0) {
               size = 96;
            }

            if (x >= s.cornerX() && x < s.cornerX() + size && z >= s.cornerZ() && z < s.cornerZ() + size && y >= s.cornerY() - 64 && y < s.cornerY() + 128) {
               return s;
            }
         }
      }

      return null;
   }

   public record Stats(double cost, double upkeep, double hammers, double hp, double points, int limit, String limitScope, String tech, String requires) {
   }
}
