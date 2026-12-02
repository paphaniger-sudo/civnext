package dev.civnext.core.effects;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class EffectCatalog {
   private final Map<String, List<Effect>> byStructure = new LinkedHashMap<>();
   private final List<EffectCatalog.Ultra> ultras = new ArrayList<>();

   public List<Effect> of(String structureId) {
      return this.byStructure.getOrDefault(structureId, List.of());
   }

   public Map<String, List<Effect>> all() {
      return this.byStructure;
   }

   public List<EffectCatalog.Ultra> ultras() {
      return this.ultras;
   }

   public boolean hasActive(String structureId) {
      return this.of(structureId).stream().anyMatch(e -> !e.deferred());
   }

   public static EffectCatalog fromMap(Map<String, Object> root) {
      EffectCatalog c = new EffectCatalog();
      if (root.get("effects") instanceof Map<?, ?> m) {
         for (Entry<?, ?> e : m.entrySet()) {
            List<Effect> list = new ArrayList<>();

            for (Object line : (List)e.getValue()) {
               list.add(parseLine(e.getKey() + ": " + line, String.valueOf(line)));
            }

            c.byStructure.put(String.valueOf(e.getKey()), List.copyOf(list));
         }
      }

      Object ul = root.get("ultra");
      if (ul instanceof List) {
         for (Object o : (List)ul) {
            Map<String, Object> m = (Map<String, Object>)o;
            List<String> wonders = new ArrayList<>();

            for (Object w : (List)m.get("wonders")) {
               wonders.add(String.valueOf(w));
            }

            List<Effect> list = new ArrayList<>();

            for (Object line : (List)m.get("effects")) {
               list.add(parseLine("ultra " + wonders, String.valueOf(line)));
            }

            c.ultras.add(new EffectCatalog.Ultra(List.copyOf(wonders), String.valueOf(m.getOrDefault("title", "Ультра-бафф")), List.copyOf(list)));
         }
      }

      return c;
   }

   private static Effect parseLine(String where, String line) {
      try {
         return Effect.parse(line);
      } catch (IllegalArgumentException ex) {
         throw new IllegalArgumentException(where + " → " + ex.getMessage(), ex);
      }
   }

   public record Ultra(List<String> wonders, String title, List<Effect> effects) {
      public String id() {
         return "ultra:" + String.join("+", this.wonders);
      }
   }
}
