package dev.civnext.core.effects;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.ToDoubleFunction;

public final class EffectEngine {
   private final EffectCatalog catalog;

   public EffectEngine(EffectCatalog catalog) {
      this.catalog = catalog;
   }

   public EffectCatalog catalog() {
      return this.catalog;
   }

   public EffectEngine.Report compute(
      List<String> townStructs, List<List<String>> civTownStructs, ToDoubleFunction<String> counter, Map<Stat, Double> base, Map<String, String> titles
   ) {
      EffectEngine.Report r = new EffectEngine.Report();

      for (Entry<Stat, Double> e : base.entrySet()) {
         r.line(e.getKey()).base = e.getValue();
      }

      Map<EffectEngine.Key, EffectEngine.Acc> town = new LinkedHashMap<>();
      Map<EffectEngine.Key, EffectEngine.Acc> civ = new LinkedHashMap<>();

      for (String id : townStructs) {
         this.collect(id, id, this.catalog.of(id), false, town, r, titles);
      }

      for (List<String> ts : civTownStructs) {
         for (String id : ts) {
            this.collect(id, id, this.catalog.of(id), true, civ, r, titles);
         }
      }

      for (EffectCatalog.Ultra u : this.catalog.ultras()) {
         if (townStructs.containsAll(u.wonders())) {
            this.collect(u.id(), u.title(), u.effects(), false, town, r, titles);
         }

         for (List<String> ts : civTownStructs) {
            if (ts.containsAll(u.wonders())) {
               this.collect(u.id(), u.title(), u.effects(), true, civ, r, titles);
            }
         }
      }

      this.apply(town, counter, r);
      this.apply(civ, counter, r);
      return r;
   }

   private void collect(
      String id,
      String title,
      List<Effect> effects,
      boolean civScope,
      Map<EffectEngine.Key, EffectEngine.Acc> into,
      EffectEngine.Report r,
      Map<String, String> titles
   ) {
      for (Effect e : effects) {
         if (e.deferred()) {
            if (!civScope) {
               r.pending.add(new EffectEngine.Pending(id, titles.getOrDefault(id, title), e.deferredText()));
            }
         } else if (e.civ() == civScope) {
            EffectEngine.Acc a = into.computeIfAbsent(new EffectEngine.Key(id, e), k -> new EffectEngine.Acc());
            a.title = titles.getOrDefault(id, title);
            a.count++;
         }
      }
   }

   private void apply(Map<EffectEngine.Key, EffectEngine.Acc> effects, ToDoubleFunction<String> counter, EffectEngine.Report r) {
      for (Entry<EffectEngine.Key, EffectEngine.Acc> en : effects.entrySet()) {
         Effect e = en.getKey().effect();
         EffectEngine.Acc a = en.getValue();
         double mult = 1.0;
         if (e.per() != null) {
            mult = Math.min(counter.applyAsDouble(e.per()), e.perMax());
         }

         double add = e.add() * mult * a.count;
         double pct = e.pct() * mult * a.count;
         if (e.hasCap()) {
            if (e.cap() < 0.0) {
               add = Math.max(add, e.cap());
               pct = Math.max(pct, e.cap());
            } else {
               add = Math.min(add, e.cap());
               pct = Math.min(pct, e.cap());
            }
         }

         EffectEngine.Line l = r.line(e.stat());
         l.add += add;
         l.pct += pct;
         double shown = e.pct() != 0.0 ? pct : add;
         if (Math.abs(shown) > 1.0E-12) {
            l.sources.add(new EffectEngine.Source(en.getKey().id(), a.title, e, a.count, shown));
         }
      }
   }

   private static final class Acc {
      String title;
      int count;
   }

   private record Key(String id, Effect effect) {
   }

   public static final class Line {
      public double base;
      public double add;
      public double pct;
      public final List<EffectEngine.Source> sources = new ArrayList<>();
   }

   public record Pending(String id, String title, String text) {
   }

   public static final class Report {
      private final Map<Stat, EffectEngine.Line> lines = new EnumMap<>(Stat.class);
      public final Set<EffectEngine.Pending> pending = new LinkedHashSet<>();

      public EffectEngine.Line line(Stat s) {
         return this.lines.computeIfAbsent(s, k -> new EffectEngine.Line());
      }

      public double base(Stat s) {
         return this.line(s).base;
      }

      public double add(Stat s) {
         return this.line(s).add;
      }

      public double pct(Stat s) {
         return this.line(s).pct;
      }

      public double factor(Stat s) {
         return Math.max(0.0, 1.0 + this.line(s).pct / 100.0);
      }

      public double total(Stat s) {
         EffectEngine.Line l = this.line(s);
         return (l.base + l.add) * this.factor(s);
      }

      public List<EffectEngine.Source> sources(Stat s) {
         return this.line(s).sources;
      }
   }

   public record Source(String id, String title, Effect effect, int count, double amount) {
   }
}
