package dev.civnext.core.civ;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class Camp {
   public static final String GARDEN = "garden";
   public static final String SIFTER = "sifter";
   public static final String LONGHOUSE = "longhouse";
   private final String name;
   private UUID owner;
   private final Set<UUID> members = new LinkedHashSet<>();
   private final String world;
   private final int x;
   private final int y;
   private final int z;
   private final String templateFile;
   private final long createdAt;
   private int firepoints;
   private int controlHp;
   private final Set<String> upgrades = new TreeSet<>();
   private int longhouseLevel = 1;
   private int longhouseCount;

   public Camp(String name, UUID owner, String world, int x, int y, int z, String templateFile, long createdAt, int firepoints, int controlHp) {
      this.name = name;
      this.owner = owner;
      this.members.add(owner);
      this.world = world;
      this.x = x;
      this.y = y;
      this.z = z;
      this.templateFile = templateFile;
      this.createdAt = createdAt;
      this.firepoints = firepoints;
      this.controlHp = controlHp;
   }

   public String name() {
      return this.name;
   }

   public UUID owner() {
      return this.owner;
   }

   public void setOwner(UUID owner) {
      this.owner = owner;
      this.members.add(owner);
   }

   public Set<UUID> members() {
      return this.members;
   }

   public boolean isMember(UUID id) {
      return this.members.contains(id);
   }

   public String world() {
      return this.world;
   }

   public int x() {
      return this.x;
   }

   public int y() {
      return this.y;
   }

   public int z() {
      return this.z;
   }

   public String templateFile() {
      return this.templateFile;
   }

   public long createdAt() {
      return this.createdAt;
   }

   public int firepoints() {
      return this.firepoints;
   }

   public void setFirepoints(int f) {
      this.firepoints = f;
   }

   public int controlHp() {
      return this.controlHp;
   }

   public void setControlHp(int hp) {
      this.controlHp = Math.max(0, hp);
   }

   public Set<String> upgrades() {
      return this.upgrades;
   }

   public boolean has(String upgrade) {
      return this.upgrades.contains(upgrade);
   }

   public int longhouseLevel() {
      return this.longhouseLevel;
   }

   public int longhouseCount() {
      return this.longhouseCount;
   }

   public void setLonghouse(int level, int count) {
      this.longhouseLevel = level;
      this.longhouseCount = count;
   }

   public boolean fireTick(boolean coalConsumed, int maxFirepoints) {
      if (coalConsumed) {
         this.firepoints = Math.min(maxFirepoints, this.firepoints + 1);
         return false;
      } else {
         this.firepoints--;
         return this.firepoints < 0;
      }
   }

   public long nextRaidStart(long now, long raidLengthMs) {
      long day = 86400000L;
      long first = this.createdAt + day - raidLengthMs;
      if (now < first) {
         return first;
      }

      long k = (now - first) / day;
      long start = first + k * day;
      return now < start + raidLengthMs ? start : start + day;
   }

   public boolean raidOpen(long now, long raidLengthMs) {
      long start = this.nextRaidStart(now, raidLengthMs);
      return now >= start && now < start + raidLengthMs;
   }
}
