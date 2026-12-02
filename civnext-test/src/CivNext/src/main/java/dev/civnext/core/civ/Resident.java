package dev.civnext.core.civ;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class Resident {
   private final UUID id;
   private String name;
   private double coins;
   private String camp;
   private String town;
   private long joinCooldownUntil;
   private long pvpProtectedUntil;
   private long lastSeen;
   private double debt;
   private final Set<String> toggles = new HashSet<>();
   private final Set<UUID> friends = new HashSet<>();
   private String selectedTown;

   public Resident(UUID id, String name) {
      this.id = id;
      this.name = name;
   }

   public UUID id() {
      return this.id;
   }

   public String name() {
      return this.name;
   }

   public void setName(String name) {
      this.name = name;
   }

   public double coins() {
      return this.coins;
   }

   public void setCoins(double v) {
      this.coins = Math.max(0.0, v);
   }

   public boolean has(double amount) {
      return this.coins + 1.0E-9 >= amount;
   }

   public void deposit(double amount) {
      this.coins += amount;
   }

   public boolean withdraw(double amount) {
      if (!this.has(amount)) {
         return false;
      }

      this.coins -= amount;
      return true;
   }

   public String camp() {
      return this.camp;
   }

   public void setCamp(String camp) {
      this.camp = camp;
   }

   public String town() {
      return this.town;
   }

   public void setTown(String town) {
      this.town = town;
   }

   public long joinCooldownUntil() {
      return this.joinCooldownUntil;
   }

   public void setJoinCooldownUntil(long t) {
      this.joinCooldownUntil = t;
   }

   public long pvpProtectedUntil() {
      return this.pvpProtectedUntil;
   }

   public void setPvpProtectedUntil(long t) {
      this.pvpProtectedUntil = t;
   }

   public boolean pvpProtected(long now) {
      return now < this.pvpProtectedUntil;
   }

   public long lastSeen() {
      return this.lastSeen;
   }

   public void setLastSeen(long t) {
      this.lastSeen = t;
   }

   public double debt() {
      return this.debt;
   }

   public void setDebt(double d) {
      this.debt = Math.max(0.0, d);
   }

   public Set<String> toggles() {
      return this.toggles;
   }

   public boolean toggled(String key) {
      return this.toggles.contains(key);
   }

   public Set<UUID> friends() {
      return this.friends;
   }

   public String selectedTown() {
      return this.selectedTown;
   }

   public void setSelectedTown(String town) {
      this.selectedTown = town;
   }
}
