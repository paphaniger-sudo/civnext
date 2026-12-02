package dev.civnext.core.civ;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntPredicate;

public final class ConsumeLevel {
   private final TreeMap<Integer, ConsumeLevel.Level> levels = new TreeMap<>();
   private int level = 1;
   private int count;

   public ConsumeLevel(Map<Integer, ConsumeLevel.Level> table) {
      this.levels.putAll(table);
   }

   public int level() {
      return this.level;
   }

   public int count() {
      return this.count;
   }

   public void restore(int level, int count) {
      this.level = this.levels.containsKey(level) ? level : 1;
      this.count = Math.max(0, count);
   }

   public ConsumeLevel.Level current() {
      return this.levels.get(this.level);
   }

   public int needed() {
      ConsumeLevel.Level l = this.current();
      return l == null ? 0 : l.consume();
   }

   public String countString() {
      ConsumeLevel.Level l = this.current();
      return "(" + this.count + "/" + (l == null ? "?" : l.count()) + ")";
   }

   public ConsumeLevel.Result tick(int available, IntPredicate afterLevelUp) {
      ConsumeLevel.Level cur = this.current();
      if (cur == null) {
         return ConsumeLevel.Result.STAGNATE;
      }

      if (available >= cur.consume()) {
         if (this.count + 1 >= cur.count()) {
            ConsumeLevel.Level next = this.levels.get(this.level + 1);
            if (next == null) {
               return ConsumeLevel.Result.MAXED;
            } else {
               this.count = 0;
               if (afterLevelUp.test(next.consume())) {
                  this.level++;
                  return ConsumeLevel.Result.LEVELUP;
               } else {
                  this.count = cur.count();
                  return ConsumeLevel.Result.MAXED;
               }
            }
         } else {
            this.count++;
            return ConsumeLevel.Result.GROW;
         }
      } else if (this.count - 1 < 0) {
         ConsumeLevel.Level prev = this.levels.get(this.level - 1);
         if (prev == null) {
            return ConsumeLevel.Result.STAGNATE;
         }

         this.level--;
         this.count = prev.count();
         return ConsumeLevel.Result.LEVELDOWN;
      } else {
         this.count--;
         return ConsumeLevel.Result.STARVE;
      }
   }

   public static boolean pays(ConsumeLevel.Result r) {
      return r == ConsumeLevel.Result.GROW || r == ConsumeLevel.Result.LEVELUP || r == ConsumeLevel.Result.MAXED;
   }

   public record Level(int level, int consume, int count, double coins) {
   }

   public enum Result {
      GROW,
      LEVELUP,
      MAXED,
      STARVE,
      LEVELDOWN,
      STAGNATE;
   }
}
