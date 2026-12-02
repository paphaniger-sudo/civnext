package dev.civnext.core.civ;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Plot {
   private UUID owner;
   private final Set<String> groups = new LinkedHashSet<>(Set.of("residents"));
   private final Map<Plot.Circle, EnumSet<Plot.Perm>> perms = new EnumMap<>(Plot.Circle.class);
   private double forSale = -1.0;
   private boolean mobs = false;
   private boolean fire = false;

   public Plot() {
      this.perms.put(Plot.Circle.OWNER, EnumSet.allOf(Plot.Perm.class));
      this.perms.put(Plot.Circle.GROUP, EnumSet.allOf(Plot.Perm.class));
      this.perms.put(Plot.Circle.OTHERS, EnumSet.noneOf(Plot.Perm.class));
   }

   public UUID owner() {
      return this.owner;
   }

   public void setOwner(UUID owner) {
      this.owner = owner;
   }

   public Set<String> groups() {
      return this.groups;
   }

   public EnumSet<Plot.Perm> perms(Plot.Circle c) {
      return this.perms.get(c);
   }

   public void set(Plot.Circle c, Plot.Perm p, boolean on) {
      if (on) {
         this.perms.get(c).add(p);
      } else {
         this.perms.get(c).remove(p);
      }
   }

   public double forSale() {
      return this.forSale;
   }

   public void setForSale(double price) {
      this.forSale = price;
   }

   public boolean mobs() {
      return this.mobs;
   }

   public void setMobs(boolean v) {
      this.mobs = v;
   }

   public boolean fire() {
      return this.fire;
   }

   public void setFire(boolean v) {
      this.fire = v;
   }

   public boolean allows(Plot.Perm p, UUID player, boolean isTownAdmin, Set<String> playerGroups) {
      if ((this.owner == null && isTownAdmin || player.equals(this.owner)) && this.perms.get(Plot.Circle.OWNER).contains(p)) {
         return true;
      }

      for (String g : this.groups) {
         if (playerGroups.contains(g) && this.perms.get(Plot.Circle.GROUP).contains(p)) {
            return true;
         }
      }

      return this.perms.get(Plot.Circle.OTHERS).contains(p);
   }

   public enum Circle {
      OWNER,
      GROUP,
      OTHERS;
   }

   public enum Perm {
      BUILD,
      DESTROY,
      INTERACT,
      ITEMUSE;
   }
}
