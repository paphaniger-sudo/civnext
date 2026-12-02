package dev.civnext.core.civ;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class Civilization {
   private final String name;
   private UUID leader;
   private final Set<UUID> leaders = new LinkedHashSet<>();
   private final Set<UUID> advisers = new LinkedHashSet<>();
   private boolean province = true;
   private String capital;
   private double treasury;
   private double taxRate = 0.0;
   private double sciencePercent = 0.5;
   private String color = "FFFFFF";
   private String motd = "";
   private String tag = "";
   private final long createdAt;
   private final Set<String> techs = new TreeSet<>();
   private String researching;
   private double researchProgress;
   private final List<String> researchQueue = new ArrayList<>();
   private double debt;
   private String government = "tribalism";
   private String pendingGovernment;
   private long anarchyEndsAt;
   private UUID founder;
   private String conqueredBy;
   private long conqueredAt;

   public Civilization(String name, UUID leader, long createdAt) {
      this.name = name;
      this.leader = leader;
      this.founder = leader;
      this.leaders.add(leader);
      this.createdAt = createdAt;
   }

   public UUID founder() {
      return this.founder;
   }

   public void setFounder(UUID id) {
      this.founder = id;
   }

   public String name() {
      return this.name;
   }

   public String key() {
      return this.name.toLowerCase();
   }

   public UUID leader() {
      return this.leader;
   }

   public void setLeader(UUID id) {
      this.leader = id;
      this.leaders.add(id);
   }

   public Set<UUID> leaders() {
      return this.leaders;
   }

   public Set<UUID> advisers() {
      return this.advisers;
   }

   public boolean isLeader(UUID id) {
      return id.equals(this.leader) || this.leaders.contains(id);
   }

   public boolean canManage(UUID id) {
      return this.isLeader(id) || this.advisers.contains(id);
   }

   public boolean province() {
      return this.province;
   }

   public void setProvince(boolean p) {
      this.province = p;
   }

   public String title() {
      return this.province ? "Провинция" : "Цивилизация";
   }

   public String capital() {
      return this.capital;
   }

   public void setCapital(String town) {
      this.capital = town;
   }

   public double treasury() {
      return this.treasury;
   }

   public void setTreasury(double v) {
      this.treasury = v;
   }

   public void deposit(double v) {
      this.treasury += v;
   }

   public boolean withdraw(double v) {
      if (this.treasury + 1.0E-9 < v) {
         return false;
      }

      this.treasury -= v;
      return true;
   }

   public double taxRate() {
      return this.taxRate;
   }

   public void setTaxRate(double r) {
      this.taxRate = Math.max(0.0, Math.min(1.0, r));
   }

   public double sciencePercent() {
      return this.sciencePercent;
   }

   public void setSciencePercent(double p) {
      this.sciencePercent = Math.max(0.0, Math.min(1.0, p));
   }

   public String color() {
      return this.color;
   }

   public void setColor(String c) {
      this.color = c;
   }

   public String motd() {
      return this.motd;
   }

   public void setMotd(String m) {
      this.motd = m == null ? "" : m;
   }

   public String tag() {
      return this.tag;
   }

   public void setTag(String t) {
      this.tag = t == null ? "" : t;
   }

   public long createdAt() {
      return this.createdAt;
   }

   public Set<String> techs() {
      return this.techs;
   }

   public boolean hasTech(String id) {
      return this.techs.contains(id);
   }

   public String researching() {
      return this.researching;
   }

   public void setResearching(String tech) {
      this.researching = tech;
   }

   public double researchProgress() {
      return this.researchProgress;
   }

   public void setResearchProgress(double p) {
      this.researchProgress = p;
   }

   public List<String> researchQueue() {
      return this.researchQueue;
   }

   public String government() {
      return this.government;
   }

   public void setGovernment(String id) {
      this.government = id;
   }

   public String pendingGovernment() {
      return this.pendingGovernment;
   }

   public void setPendingGovernment(String id) {
      this.pendingGovernment = id;
   }

   public long anarchyEndsAt() {
      return this.anarchyEndsAt;
   }

   public void setAnarchyEndsAt(long gameMs) {
      this.anarchyEndsAt = gameMs;
   }

   public String conqueredBy() {
      return this.conqueredBy;
   }

   public void setConqueredBy(String key) {
      this.conqueredBy = key;
   }

   public long conqueredAt() {
      return this.conqueredAt;
   }

   public void setConqueredAt(long t) {
      this.conqueredAt = t;
   }

   public boolean conquered() {
      return this.conqueredBy != null;
   }

   public double debt() {
      return this.debt;
   }

   public void setDebt(double d) {
      this.debt = Math.max(0.0, d);
   }
}
