package dev.civnext.core.civ;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class TechTree {
   private final Map<String, TechTree.Tech> techs = new LinkedHashMap<>();
   private final List<String> eras = new ArrayList<>();

   public TechTree(Collection<TechTree.Tech> list, List<String> eraNames) {
      for (TechTree.Tech t : list) {
         this.techs.put(t.id(), t);
      }

      this.eras.addAll(eraNames);
   }

   public TechTree.Tech get(String id) {
      return id == null ? null : this.techs.get(id);
   }

   public Collection<TechTree.Tech> all() {
      return this.techs.values();
   }

   public String eraName(int era) {
      return era >= 0 && era < this.eras.size() ? this.eras.get(era) : "Эра " + era;
   }

   public TechTree.Tech find(String query) {
      if (query != null && !query.isBlank()) {
         TechTree.Tech t = this.techs.get(query.toLowerCase(Locale.ROOT));
         if (t != null) {
            return t;
         }

         String q = norm(query);

         for (TechTree.Tech x : this.techs.values()) {
            if (norm(x.name()).equals(q) || x.id().equals("tech_" + q)) {
               return x;
            }
         }

         for (TechTree.Tech x : this.techs.values()) {
            if (norm(x.name()).startsWith(q) || q.startsWith(norm(x.name()))) {
               return x;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   static String norm(String s) {
      return s.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\s*\\(.*\\)", "").replaceAll("[^\\p{L}0-9]", "");
   }

   public int eraOf(Set<String> learned) {
      int era = 0;

      for (String id : learned) {
         TechTree.Tech t = this.techs.get(id);
         if (t != null && !t.wonder()) {
            era = Math.max(era, t.era());
         }
      }

      return era;
   }

   public boolean available(TechTree.Tech t, Set<String> learned) {
      return !learned.contains(t.id()) && learned.containsAll(t.requires());
   }

   public List<TechTree.Tech> availableFor(Set<String> learned) {
      List<TechTree.Tech> out = new ArrayList<>();

      for (TechTree.Tech t : this.techs.values()) {
         if (this.available(t, learned)) {
            out.add(t);
         }
      }

      return out;
   }

   public static double costMultiplier(int techEra, int civEra, int leaderEra) {
      return costMultiplier(techEra, civEra, leaderEra, 1, 0.0);
   }

   /**
    * Формула VimeWorld: 1 + (эра технологии + эра цивилизации / 10) × 0.11 + (городов − 1) × k,
    * k = 0.05 для монет и 0.075 для пробирок; отстающим на 2+ эры — скидка.
    */
   public static double costMultiplier(int techEra, int civEra, int leaderEra, int towns, double perTown) {
      double m = 1.0 + (techEra + civEra / 10.0) * 0.11 + Math.max(0, towns - 1) * perTown;
      int behind = leaderEra - civEra;
      if (behind >= 2) {
         m *= Math.max(0.1, 1.0 - 0.1 * (behind - 1));
      }

      return m;
   }

   public record Tech(String id, String name, int era, double beakers, double coins, int points, List<String> requires, boolean wonder) {
   }
}
