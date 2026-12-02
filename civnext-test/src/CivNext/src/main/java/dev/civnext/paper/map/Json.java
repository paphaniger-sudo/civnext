package dev.civnext.paper.map;

import java.util.ArrayList;
import java.util.List;

/** Минимальный построитель JSON (без зависимостей) для ответов веб-карты. */
final class Json {
   private final StringBuilder sb;
   private final List<Boolean> needComma = new ArrayList<>();
   private final List<Character> closers = new ArrayList<>();
   private boolean afterKey;

   Json() {
      this(4096);
   }

   Json(int capacity) {
      this.sb = new StringBuilder(capacity);
   }

   private void beforeValue() {
      if (this.afterKey) {
         this.afterKey = false;
      } else if (!this.needComma.isEmpty()) {
         int last = this.needComma.size() - 1;
         if (this.needComma.get(last)) {
            this.sb.append(',');
         }

         this.needComma.set(last, true);
      }
   }

   Json obj() {
      this.beforeValue();
      this.sb.append('{');
      this.needComma.add(false);
      this.closers.add('}');
      return this;
   }

   Json arr() {
      this.beforeValue();
      this.sb.append('[');
      this.needComma.add(false);
      this.closers.add(']');
      return this;
   }

   Json end() {
      this.needComma.remove(this.needComma.size() - 1);
      this.sb.append(this.closers.remove(this.closers.size() - 1));
      return this;
   }

   Json key(String k) {
      int last = this.needComma.size() - 1;
      if (this.needComma.get(last)) {
         this.sb.append(',');
      }

      this.needComma.set(last, true);
      quote(this.sb, k);
      this.sb.append(':');
      this.afterKey = true;
      return this;
   }

   Json num(double v) {
      this.beforeValue();
      this.sb.append(v == Math.rint(v) && Math.abs(v) < 1.0E15 ? Long.toString((long)v) : Double.toString(v));
      return this;
   }

   Json bool(boolean v) {
      this.beforeValue();
      this.sb.append(v);
      return this;
   }

   Json str(String v) {
      this.beforeValue();
      if (v == null) {
         this.sb.append("null");
      } else {
         quote(this.sb, v);
      }

      return this;
   }

   Json nul() {
      this.beforeValue();
      this.sb.append("null");
      return this;
   }

   /** Вставляет готовый JSON-фрагмент как значение. */
   Json raw(String json) {
      this.beforeValue();
      this.sb.append(json);
      return this;
   }

   static void quote(StringBuilder sb, String v) {
      sb.append('"');

      for (int i = 0; i < v.length(); i++) {
         char c = v.charAt(i);
         switch (c) {
            case '\t':
               sb.append("\\t");
               break;
            case '\n':
               sb.append("\\n");
               break;
            case '\r':
               sb.append("\\r");
               break;
            case '"':
               sb.append("\\\"");
               break;
            case '\\':
               sb.append("\\\\");
               break;
            default:
               if (c < ' ') {
                  sb.append(String.format("\\u%04x", Integer.valueOf(c)));
               } else {
                  sb.append(c);
               }
         }
      }

      sb.append('"');
   }

   @Override
   public String toString() {
      return this.sb.toString();
   }
}
