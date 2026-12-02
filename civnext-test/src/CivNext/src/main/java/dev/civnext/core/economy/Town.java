package dev.civnext.core.economy;

import dev.civnext.core.civ.Plot;
import dev.civnext.core.culture.CultureLevels;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.Map.Entry;

public final class Town {
   private final String name;
   private final String world;
   private int centerChunkX;
   private int centerChunkZ;
   private final Map<Town.Resource, Double> totals = new EnumMap<>(Town.Resource.class);
   private final Map<Town.Resource, Double> lastHour = new EnumMap<>(Town.Resource.class);
   private int forcedCultureLevel = -1;
   private double cultureNeedFactor = 1.0;
   private double dailyIncome;
   public static final Set<String> BUILTIN_GROUPS = Set.of("mayors", "assistants", "residents");
   private String civ;
   private final Set<UUID> residents = new LinkedHashSet<>();
   private final Map<String, Set<UUID>> groups = new LinkedHashMap<>();
   private final Map<Long, Plot> plots = new LinkedHashMap<>();
   private final Set<UUID> outlaws = new LinkedHashSet<>();
   private final Set<String> upgrades = new TreeSet<>();
   private int level = 1;
   private double taxRate;
   private double flatTax;
   private double debt;
   private long createdAt;
   private String motherCiv;
   private long capturedAt;
   private boolean annexed;

   public Town(String name, String world, int centerChunkX, int centerChunkZ) {
      for (String g : BUILTIN_GROUPS) {
         this.groups.put(g, new LinkedHashSet<>());
      }

      this.name = name;
      this.world = world;
      this.centerChunkX = centerChunkX;
      this.centerChunkZ = centerChunkZ;

      for (Town.Resource r : Town.Resource.values()) {
         this.totals.put(r, 0.0);
         this.lastHour.put(r, 0.0);
      }
   }

   public String name() {
      return this.name;
   }

   public String world() {
      return this.world;
   }

   public int centerChunkX() {
      return this.centerChunkX;
   }

   public int centerChunkZ() {
      return this.centerChunkZ;
   }

   /** Перенос города: центр культуры (и её радиус) теперь вокруг нового главного здания. */
   public void relocate(int centerChunkX, int centerChunkZ) {
      this.centerChunkX = centerChunkX;
      this.centerChunkZ = centerChunkZ;
   }

   public double get(Town.Resource r) {
      return this.totals.get(r);
   }

   public void add(Town.Resource r, double amount) {
      this.totals.merge(r, amount, Double::sum);
   }

   public void set(Town.Resource r, double amount) {
      this.totals.put(r, amount);
   }

   public double lastHour(Town.Resource r) {
      return this.lastHour.get(r);
   }

   public void setLastHour(Town.Resource r, double v) {
      this.lastHour.put(r, v);
   }

   public int forcedCultureLevel() {
      return this.forcedCultureLevel;
   }

   public void setForcedCultureLevel(int level) {
      this.forcedCultureLevel = level;
   }

   public CultureLevels.Level cultureLevel(CultureLevels table) {
      return this.forcedCultureLevel > 0 ? table.byNumber(this.forcedCultureLevel) : table.forCulture(this.get(Town.Resource.CULTURE) / this.cultureNeedFactor);
   }

   public double cultureNeedFactor() {
      return this.cultureNeedFactor;
   }

   public void setCultureNeedFactor(double f) {
      this.cultureNeedFactor = Math.max(0.05, f);
   }

   public double dailyIncome() {
      return this.dailyIncome;
   }

   public void setDailyIncome(double v) {
      this.dailyIncome = v;
   }

   public String civ() {
      return this.civ;
   }

   public void setCiv(String civ) {
      this.civ = civ;
   }

   public Set<UUID> residents() {
      return this.residents;
   }

   public boolean isResident(UUID id) {
      return this.residents.contains(id);
   }

   public void addResident(UUID id) {
      this.residents.add(id);
      this.groups.get("residents").add(id);
   }

   public void removeResident(UUID id) {
      this.residents.remove(id);

      for (Set<UUID> g : this.groups.values()) {
         g.remove(id);
      }
   }

   public Map<String, Set<UUID>> groups() {
      return this.groups;
   }

   public Set<UUID> group(String name) {
      return this.groups.get(name.toLowerCase());
   }

   public boolean isMayor(UUID id) {
      return this.groups.get("mayors").contains(id);
   }

   public boolean isAdmin(UUID id) {
      return this.isMayor(id) || this.groups.get("assistants").contains(id);
   }

   public Set<String> groupsOf(UUID id) {
      Set<String> out = new LinkedHashSet<>();

      for (Entry<String, Set<UUID>> e : this.groups.entrySet()) {
         if (e.getValue().contains(id)) {
            out.add(e.getKey());
         }
      }

      return out;
   }

   public static long chunkKey(int cx, int cz) {
      return (long)cx << 32 ^ cz & 4294967295L;
   }

   public static int keyX(long key) {
      return (int)(key >> 32);
   }

   public static int keyZ(long key) {
      return (int)key;
   }

   public Map<Long, Plot> plots() {
      return this.plots;
   }

   public Plot plot(int cx, int cz) {
      return this.plots.get(chunkKey(cx, cz));
   }

   public boolean owns(int cx, int cz) {
      return this.plots.containsKey(chunkKey(cx, cz));
   }

   public boolean touches(int cx, int cz) {
      return this.plots.isEmpty() ? true : this.owns(cx + 1, cz) || this.owns(cx - 1, cz) || this.owns(cx, cz + 1) || this.owns(cx, cz - 1);
   }

   public Set<UUID> outlaws() {
      return this.outlaws;
   }

   public Set<String> upgrades() {
      return this.upgrades;
   }

   public int level() {
      return this.level;
   }

   public void setLevel(int level) {
      this.level = level;
   }

   public double taxRate() {
      return this.taxRate;
   }

   public void setTaxRate(double r) {
      this.taxRate = Math.max(0.0, Math.min(1.0, r));
   }

   public double flatTax() {
      return this.flatTax;
   }

   public void setFlatTax(double v) {
      this.flatTax = Math.max(0.0, v);
   }

   public double debt() {
      return this.debt;
   }

   public void setDebt(double d) {
      this.debt = Math.max(0.0, d);
   }

   public long createdAt() {
      return this.createdAt;
   }

   public void setCreatedAt(long t) {
      this.createdAt = t;
   }

   public boolean captured() {
      return this.motherCiv != null;
   }

   public String motherCiv() {
      return this.motherCiv;
   }

   public void setMotherCiv(String key) {
      this.motherCiv = key;
   }

   public long capturedAt() {
      return this.capturedAt;
   }

   public void setCapturedAt(long t) {
      this.capturedAt = t;
   }

   public boolean annexed() {
      return this.annexed;
   }

   public void setAnnexed(boolean a) {
      this.annexed = a;
   }

   public boolean nativeTown() {
      return this.motherCiv == null && !this.annexed;
   }

   public double treasury() {
      return this.get(Town.Resource.COINS);
   }

   public boolean withdraw(double amount) {
      if (this.get(Town.Resource.COINS) + 1.0E-9 < amount) {
         return false;
      }

      this.add(Town.Resource.COINS, -amount);
      return true;
   }

   public enum Resource {
      HAMMERS,
      BEAKERS,
      CULTURE,
      COINS,
      GROWTH,
      HAPPINESS,
      RELIGION;
   }
}
