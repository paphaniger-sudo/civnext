package dev.civnext.paper.persist;

import dev.civnext.core.civ.Camp;
import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Plot;
import dev.civnext.core.civ.Resident;
import dev.civnext.core.economy.Town;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.CivRegistry;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

final class CivStore {
   private final CivContext ctx;

   CivStore(CivContext ctx) {
      this.ctx = ctx;
   }

   void load(YamlConfiguration y) {
      CivRegistry reg = this.ctx.civ;
      reg.residents.clear();
      reg.camps.clear();
      reg.civs.clear();
      reg.campRuntime.clear();
      ConfigurationSection rs = y.getConfigurationSection("residents");
      if (rs != null) {
         for (String id : rs.getKeys(false)) {
            ConfigurationSection s = rs.getConfigurationSection(id);
            if (s != null) {
               Resident r = new Resident(UUID.fromString(id), s.getString("name", "?"));
               r.setCoins(s.getDouble("coins"));
               r.setCamp(s.getString("camp"));
               r.setTown(s.getString("town"));
               r.setJoinCooldownUntil(s.getLong("join-cooldown"));
               r.setPvpProtectedUntil(s.getLong("pvp-protected-until"));
               r.setLastSeen(s.getLong("last-seen"));
               r.setDebt(s.getDouble("debt"));
               r.toggles().addAll(s.getStringList("toggles"));

               for (String f : s.getStringList("friends")) {
                  r.friends().add(UUID.fromString(f));
               }

               reg.residents.put(r.id(), r);
            }
         }
      }

      ConfigurationSection cs = y.getConfigurationSection("camps");
      if (cs != null) {
         for (String key : cs.getKeys(false)) {
            ConfigurationSection s = cs.getConfigurationSection(key);
            if (s != null) {
               Camp c = new Camp(
                  s.getString("name", key),
                  UUID.fromString(s.getString("owner")),
                  s.getString("world", "world"),
                  s.getInt("x"),
                  s.getInt("y"),
                  s.getInt("z"),
                  s.getString("template-file", "camp_south.def"),
                  s.getLong("created"),
                  s.getInt("firepoints"),
                  s.getInt("control-hp")
               );

               for (String m : s.getStringList("members")) {
                  c.members().add(UUID.fromString(m));
               }

               c.upgrades().addAll(s.getStringList("upgrades"));
               c.setLonghouse(s.getInt("longhouse.level", 1), s.getInt("longhouse.count"));
               reg.camps.put(c.name().toLowerCase(Locale.ROOT), c);
            }
         }
      }

      ConfigurationSection vs = y.getConfigurationSection("civs");
      if (vs != null) {
         for (String key : vs.getKeys(false)) {
            ConfigurationSection s = vs.getConfigurationSection(key);
            if (s != null) {
               Civilization c = new Civilization(s.getString("name", key), UUID.fromString(s.getString("leader")), s.getLong("created"));

               for (String m : s.getStringList("leaders")) {
                  c.leaders().add(UUID.fromString(m));
               }

               for (String m : s.getStringList("advisers")) {
                  c.advisers().add(UUID.fromString(m));
               }

               if (s.getString("founder") != null) {
                  c.setFounder(UUID.fromString(s.getString("founder")));
               }

               c.setProvince(s.getBoolean("province", true));
               c.setCapital(s.getString("capital"));
               c.setTreasury(s.getDouble("treasury"));
               c.setTaxRate(s.getDouble("tax-rate"));
               c.setSciencePercent(s.getDouble("science", 0.5));
               c.setColor(s.getString("color", "FFFFFF"));
               c.setMotd(s.getString("motd", ""));
               c.setTag(s.getString("tag", ""));
               c.techs().addAll(s.getStringList("techs"));
               c.setResearching(s.getString("researching"));
               c.setResearchProgress(s.getDouble("research-progress"));
               c.researchQueue().addAll(s.getStringList("research-queue"));
               c.setDebt(s.getDouble("debt"));
               c.setGovernment(s.getString("government", "tribalism"));
               c.setPendingGovernment(s.getString("pending-government"));
               c.setAnarchyEndsAt(s.getLong("anarchy-ends", 0L));
               c.setConqueredBy(s.getString("conquered-by"));
               c.setConqueredAt(s.getLong("conquered-at"));
               reg.civs.put(c.key(), c);
            }
         }
      }

      ConfigurationSection ts = y.getConfigurationSection("towns");
      if (ts != null) {
         for (String name : ts.getKeys(false)) {
            Town t = this.ctx.towns.get(name.toLowerCase(Locale.ROOT));
            ConfigurationSection s = ts.getConfigurationSection(name + ".civil");
            if (t != null && s != null) {
               t.setCiv(s.getString("civ"));
               t.setLevel(s.getInt("level", 1));
               t.setTaxRate(s.getDouble("tax-rate"));
               t.setFlatTax(s.getDouble("flat-tax"));
               t.setDebt(s.getDouble("debt"));
               t.setCreatedAt(s.getLong("created"));
               t.setMotherCiv(s.getString("mother-civ"));
               t.setCapturedAt(s.getLong("captured-at"));
               t.setAnnexed(s.getBoolean("annexed"));

               for (String m : s.getStringList("residents")) {
                  t.addResident(UUID.fromString(m));
               }

               ConfigurationSection gs = s.getConfigurationSection("groups");
               if (gs != null) {
                  for (String g : gs.getKeys(false)) {
                     Set<UUID> set = t.groups().computeIfAbsent(g, kx -> new LinkedHashSet<>());

                     for (String m : gs.getStringList(g)) {
                        set.add(UUID.fromString(m));
                     }
                  }
               }

               for (String m : s.getStringList("outlaws")) {
                  t.outlaws().add(UUID.fromString(m));
               }

               t.upgrades().addAll(s.getStringList("upgrades"));
               ConfigurationSection ps = s.getConfigurationSection("plots");
               if (ps != null) {
                  for (String k : ps.getKeys(false)) {
                     ConfigurationSection p = ps.getConfigurationSection(k);
                     if (p != null) {
                        String[] xz = k.split("_");
                        Plot plot = new Plot();
                        String owner = p.getString("owner");
                        if (owner != null && !owner.isEmpty()) {
                           plot.setOwner(UUID.fromString(owner));
                        }

                        plot.groups().clear();
                        plot.groups().addAll(p.getStringList("groups"));

                        for (Plot.Circle c : Plot.Circle.values()) {
                           plot.perms(c).clear();

                           for (String perm : p.getStringList("perms." + c.name().toLowerCase(Locale.ROOT))) {
                              plot.perms(c).add(Plot.Perm.valueOf(perm));
                           }
                        }

                        plot.setForSale(p.getDouble("for-sale", -1.0));
                        plot.setMobs(p.getBoolean("mobs"));
                        plot.setFire(p.getBoolean("fire"));
                        t.plots().put(Town.chunkKey(Integer.parseInt(xz[0]), Integer.parseInt(xz[1])), plot);
                     }
                  }
               }
            }
         }
      }

      reg.rebuildClaimIndex();
   }

   void save(YamlConfiguration y) {
      CivRegistry reg = this.ctx.civ;

      for (Resident r : reg.residents.values()) {
         String p = "residents." + r.id() + ".";
         y.set(p + "name", r.name());
         y.set(p + "coins", r.coins());
         y.set(p + "camp", r.camp());
         y.set(p + "town", r.town());
         y.set(p + "join-cooldown", r.joinCooldownUntil());
         y.set(p + "pvp-protected-until", r.pvpProtectedUntil());
         y.set(p + "last-seen", r.lastSeen());
         y.set(p + "debt", r.debt());
         y.set(p + "toggles", new ArrayList<>(r.toggles()));
         y.set(p + "friends", r.friends().stream().map(UUID::toString).toList());
      }

      for (Camp c : reg.camps.values()) {
         String p = "camps." + c.name().toLowerCase(Locale.ROOT) + ".";
         y.set(p + "name", c.name());
         y.set(p + "owner", c.owner().toString());
         y.set(p + "members", c.members().stream().map(UUID::toString).toList());
         y.set(p + "world", c.world());
         y.set(p + "x", c.x());
         y.set(p + "y", c.y());
         y.set(p + "z", c.z());
         y.set(p + "template-file", c.templateFile());
         y.set(p + "created", c.createdAt());
         y.set(p + "firepoints", c.firepoints());
         y.set(p + "control-hp", c.controlHp());
         y.set(p + "upgrades", new ArrayList<>(c.upgrades()));
         y.set(p + "longhouse.level", c.longhouseLevel());
         y.set(p + "longhouse.count", c.longhouseCount());
      }

      for (Civilization c : reg.civs.values()) {
         String p = "civs." + c.key() + ".";
         y.set(p + "name", c.name());
         y.set(p + "leader", c.leader().toString());
         y.set(p + "founder", c.founder() == null ? null : c.founder().toString());
         y.set(p + "leaders", c.leaders().stream().map(UUID::toString).toList());
         y.set(p + "advisers", c.advisers().stream().map(UUID::toString).toList());
         y.set(p + "province", c.province());
         y.set(p + "capital", c.capital());
         y.set(p + "treasury", c.treasury());
         y.set(p + "tax-rate", c.taxRate());
         y.set(p + "science", c.sciencePercent());
         y.set(p + "color", c.color());
         y.set(p + "motd", c.motd());
         y.set(p + "tag", c.tag());
         y.set(p + "created", c.createdAt());
         y.set(p + "techs", new ArrayList<>(c.techs()));
         y.set(p + "researching", c.researching());
         y.set(p + "research-progress", c.researchProgress());
         y.set(p + "research-queue", new ArrayList<>(c.researchQueue()));
         y.set(p + "debt", c.debt());
         y.set(p + "government", c.government());
         y.set(p + "pending-government", c.pendingGovernment());
         y.set(p + "anarchy-ends", c.anarchyEndsAt());
         y.set(p + "conquered-by", c.conqueredBy());
         y.set(p + "conquered-at", c.conqueredAt());
      }

      for (Town t : this.ctx.towns.values()) {
         String p = "towns." + t.name() + ".civil.";
         y.set(p + "civ", t.civ());
         y.set(p + "level", t.level());
         y.set(p + "tax-rate", t.taxRate());
         y.set(p + "flat-tax", t.flatTax());
         y.set(p + "debt", t.debt());
         y.set(p + "created", t.createdAt());
         y.set(p + "mother-civ", t.motherCiv());
         y.set(p + "captured-at", t.capturedAt());
         y.set(p + "annexed", t.annexed());
         y.set(p + "residents", t.residents().stream().map(UUID::toString).toList());

         for (Entry<String, Set<UUID>> g : t.groups().entrySet()) {
            y.set(p + "groups." + g.getKey(), g.getValue().stream().map(UUID::toString).toList());
         }

         y.set(p + "outlaws", t.outlaws().stream().map(UUID::toString).toList());
         y.set(p + "upgrades", new ArrayList<>(t.upgrades()));

         for (Entry<Long, Plot> e : t.plots().entrySet()) {
            Plot plot = e.getValue();
            String pp = p + "plots." + Town.keyX(e.getKey()) + "_" + Town.keyZ(e.getKey()) + ".";
            y.set(pp + "owner", plot.owner() == null ? "" : plot.owner().toString());
            y.set(pp + "groups", new ArrayList<>(plot.groups()));

            for (Plot.Circle c : Plot.Circle.values()) {
               List<String> perms = plot.perms(c).stream().map(Enum::name).toList();
               y.set(pp + "perms." + c.name().toLowerCase(Locale.ROOT), perms);
            }

            y.set(pp + "for-sale", plot.forSale());
            y.set(pp + "mobs", plot.mobs());
            y.set(pp + "fire", plot.fire());
         }
      }
   }
}
