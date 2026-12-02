package dev.civnext.core.structure;

import dev.civnext.core.foundation.FoundationPolicy;

public final class StructureInstance {
   private final String uid;
   private final StructureDef def;
   private final String town;
   private final String world;
   private final int cornerX;
   private final int cornerY;
   private final int cornerZ;
   private final String templateFile;
   private double hp;
   private boolean foundationValid = true;
   private long foundationCheckedAt = -1L;
   private int level = 1;
   private int points;

   public StructureInstance(String uid, StructureDef def, String town, String world, int cornerX, int cornerY, int cornerZ, String templateFile) {
      this.uid = uid;
      this.def = def;
      this.town = town;
      this.world = world;
      this.cornerX = cornerX;
      this.cornerY = cornerY;
      this.cornerZ = cornerZ;
      this.templateFile = templateFile;
      this.hp = def.maxHp();
   }

   public double regen(double gameMinutes, boolean warActive) {
      if (this.hp >= this.def.maxHp() || this.def.regenPerMinute() <= 0.0) {
         return 0.0;
      }

      if (!FoundationPolicy.regenAllowed(this.def.wonder(), this.foundationValid, warActive)) {
         return 0.0;
      }

      double before = this.hp;
      this.hp = Math.min(this.def.maxHp(), this.hp + this.def.regenPerMinute() * gameMinutes);
      return this.hp - before;
   }

   public void damage(double amount) {
      this.hp = Math.max(0.0, this.hp - amount);
   }

   public void heal() {
      this.hp = this.def.maxHp();
   }

   public boolean regenBlocked(boolean warActive) {
      return !FoundationPolicy.regenAllowed(this.def.wonder(), this.foundationValid, warActive);
   }

   public int level() {
      return this.level;
   }

   public int points() {
      return this.points;
   }

   public void setProgress(int level, int points) {
      this.level = Math.max(1, level);
      this.points = Math.max(0, points);
   }

   public String uid() {
      return this.uid;
   }

   public StructureDef def() {
      return this.def;
   }

   public String town() {
      return this.town;
   }

   public String world() {
      return this.world;
   }

   public int cornerX() {
      return this.cornerX;
   }

   public int cornerY() {
      return this.cornerY;
   }

   public int cornerZ() {
      return this.cornerZ;
   }

   public String templateFile() {
      return this.templateFile;
   }

   public double hp() {
      return this.hp;
   }

   public void setHp(double hp) {
      this.hp = Math.max(0.0, Math.min(this.def.maxHp(), hp));
   }

   public boolean foundationValid() {
      return this.foundationValid;
   }

   public void setFoundation(boolean valid, long checkedAtGameMs) {
      this.foundationValid = valid;
      this.foundationCheckedAt = checkedAtGameMs;
   }

   public long foundationCheckedAt() {
      return this.foundationCheckedAt;
   }
}
