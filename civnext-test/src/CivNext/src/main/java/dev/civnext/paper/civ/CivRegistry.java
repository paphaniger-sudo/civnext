package dev.civnext.paper.civ;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Plot;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public final class CivRegistry {
   private final Map<String, Town> towns;
   public final Map<UUID, Resident> residents = new LinkedHashMap<>();
   public final Map<String, Camp> camps = new LinkedHashMap<>();
   public final Map<String, Civilization> civs = new LinkedHashMap<>();
   public final Map<String, CampRuntime> campRuntime = new HashMap<>();
   private final Map<String, Town> claimIndex = new HashMap<>();
   private final Map<String, List<Shape>> shapeIndex = new HashMap<>();
   private final Map<String, Shape> shapes = new HashMap<>();

   public CivRegistry(Map<String, Town> towns) {
      this.towns = towns;
   }

   public Resident resident(Player p) {
      Resident r = this.residents.computeIfAbsent(p.getUniqueId(), id -> new Resident(id, p.getName()));
      if (!r.name().equals(p.getName())) {
         r.setName(p.getName());
      }

      return r;
   }

   public Resident resident(UUID id) {
      return this.residents.get(id);
   }

   public Resident residentByName(String name) {
      for (Resident r : this.residents.values()) {
         if (r.name().equalsIgnoreCase(name)) {
            return r;
         }
      }

      return null;
   }

   public String name(UUID id) {
      Resident r = this.residents.get(id);
      if (r != null) {
         return r.name();
      }

      OfflinePlayer op = Bukkit.getOfflinePlayer(id);
      return op.getName() == null ? id.toString().substring(0, 8) : op.getName();
   }

   public Collection<Town> towns() {
      return this.towns.values();
   }

   public Town town(String name) {
      return name == null ? null : this.towns.get(name.toLowerCase(Locale.ROOT));
   }

   public Town townOf(Resident r) {
      return r == null ? null : this.town(r.town());
   }

   public Civilization civ(String name) {
      return name == null ? null : this.civs.get(name.toLowerCase(Locale.ROOT));
   }

   public Town selectedTown(Resident r) {
      Town own = this.townOf(r);
      if (r != null && r.selectedTown() != null) {
         Town t = this.town(r.selectedTown());
         return t != null && this.canSelect(r, t) ? t : own;
      } else {
         return own;
      }
   }

   public boolean canSelect(Resident r, Town t) {
      Town own = this.townOf(r);
      if (own == null || t == null) {
         return false;
      }

      if (own == t) {
         return true;
      }

      Civilization c = this.civOf(own);
      return c != null && c.key().equals(t.civ()) && (c.canManage(r.id()) || r.id().equals(c.founder()));
   }

   public Civilization civOf(Town t) {
      return t == null ? null : this.civ(t.civ());
   }

   public Civilization civOf(Resident r) {
      return this.civOf(this.townOf(r));
   }

   public List<Town> townsOf(Civilization c) {
      List<Town> out = new ArrayList<>();

      for (Town t : this.towns.values()) {
         if (c.key().equals(t.civ())) {
            out.add(t);
         }
      }

      return out;
   }

   public Camp camp(String name) {
      return name == null ? null : this.camps.get(name.toLowerCase(Locale.ROOT));
   }

   public Camp campOf(Resident r) {
      return r == null ? null : this.camp(r.camp());
   }

   public List<Roles.Role> roles(Resident r) {
      Town own = this.townOf(r);
      Town sel = this.selectedTown(r);
      List<Roles.Role> out = new ArrayList<>(Roles.of(r, this.campOf(r), sel, this.civOf(own)));
      // лидеры и основатель цивилизации — права мэра в любом её городе, включая свой (все команды /t)
      if (sel != null && this.manages(r, sel) && !out.contains(Roles.Role.TOWN_MAYOR)) {
         out.add(Roles.Role.TOWN_MAYOR);
      }

      return out;
   }

   public boolean ownsOrManages(Resident r, Town t) {
      return t != null && (this.townOf(r) == t || this.manages(r, t));
   }

   public boolean manages(Resident r, Town t) {
      if (r == null || t == null) {
         return false;
      }

      if (t.isMayor(r.id())) {
         return true;
      }

      Civilization c = this.civOf(t);
      return c != null && c == this.civOf(r) && (c.isLeader(r.id()) || r.id().equals(c.founder()));
   }

   /**
    * Улучшать город (/t upgrade, Банк, Библиотека, Карьер, Бакалея и т.п.) могут его мэр и помощники, а также лидеры и
    * основатель цивилизации — в любом её городе, не обязательно выбранном или своём.
    */
   public boolean canUpgrade(Resident r, Town t) {
      return r != null && t != null && (this.manages(r, t) || t.isAdmin(r.id()));
   }

   public void requireUpgrade(Resident r, Town t) {
      if (!this.canUpgrade(r, t)) {
         throw Msg.fail("Улучшать город " + (t == null ? "" : t.name() + " ") + "могут его мэр и помощники, лидеры и основатель цивилизации.");
      }
   }

   public void require(Resident r, Roles.Action a) {
      if (!Roles.can(this.roles(r), a)) {
         throw Msg.fail("Это может только: " + Roles.who(a) + ".");
      }
   }

   public String rolesText(Resident r) {
      List<Roles.Role> roles = this.roles(r);
      if (roles.isEmpty()) {
         return "странник (без лагеря и города)";
      }

      List<String> t = new ArrayList<>();

      for (Roles.Role role : roles) {
         t.add(role.title);
      }

      return String.join(", ", t);
   }

   private static String ck(String world, int cx, int cz) {
      return world + ":" + cx + ":" + cz;
   }

   public void rebuildClaimIndex() {
      this.claimIndex.clear();

      for (Town t : this.towns.values()) {
         for (long k : t.plots().keySet()) {
            this.claimIndex.put(ck(t.world(), Town.keyX(k), Town.keyZ(k)), t);
         }
      }
   }

   public void claim(Town t, int cx, int cz) {
      t.plots().put(Town.chunkKey(cx, cz), new Plot());
      this.claimIndex.put(ck(t.world(), cx, cz), t);
   }

   public void unclaim(Town t, int cx, int cz) {
      t.plots().remove(Town.chunkKey(cx, cz));
      this.claimIndex.remove(ck(t.world(), cx, cz));
   }

   public Town townAtChunk(String world, int cx, int cz) {
      return this.claimIndex.get(ck(world, cx, cz));
   }

   public Town townAt(Block b) {
      return this.townAtChunk(b.getWorld().getName(), b.getX() >> 4, b.getZ() >> 4);
   }

   public void addShape(Shape s) {
      this.removeShape(s.owner());
      this.shapes.put(s.owner(), s);

      for (int cx = s.minChunkX(); cx <= s.maxChunkX(); cx++) {
         for (int cz = s.minChunkZ(); cz <= s.maxChunkZ(); cz++) {
            this.shapeIndex.computeIfAbsent(ck(s.world(), cx, cz), k -> new ArrayList<>()).add(s);
         }
      }
   }

   public void removeShape(String owner) {
      Shape old = this.shapes.remove(owner);
      if (old != null) {
         for (List<Shape> l : this.shapeIndex.values()) {
            l.remove(old);
         }
      }
   }

   public Shape shape(String owner) {
      return this.shapes.get(owner);
   }

   public Shape shapeAt(String world, int x, int y, int z) {
      List<Shape> l = this.shapeIndex.get(ck(world, x >> 4, z >> 4));
      if (l == null) {
         return null;
      }

      for (Shape s : l) {
         if (s.contains(world, x, y, z)) {
            return s;
         }
      }

      return null;
   }

   public Shape shapeAt(Block b) {
      return this.shapeAt(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
   }

   public Shape overlapping(String world, int x, int y, int z, int sx, int sy, int sz) {
      for (Shape s : this.shapes.values()) {
         if (s.overlaps(world, x, y, z, sx, sy, sz)) {
            return s;
         }
      }

      return null;
   }

   public Collection<Shape> shapes() {
      return this.shapes.values();
   }
}
