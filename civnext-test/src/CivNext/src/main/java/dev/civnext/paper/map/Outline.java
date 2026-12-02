package dev.civnext.paper.map;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Контур набора чанков для областей Dynmap: по одному многоугольнику на связную (по сторонам) группу,
 * вершины — углы чанков в блоках, лишние точки на прямых отрезках выброшены. У Dynmap нет дыр в областях,
 * поэтому в местах касания углами обход поворачивает «налево» — внутренняя дыра, связанная с краем через угол,
 * остаётся частью того же контура (заливка even-odd в Leaflet рисует её пустой).
 */
final class Outline {
   private static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

   private Outline() {
   }

   static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }

   static int kx(long k) {
      return (int)(k >> 32);
   }

   static int kz(long k) {
      return (int)k;
   }

   /** Многоугольники в координатах блоков: {xs, zs}. */
   static List<int[][]> polygons(Set<Long> cells) {
      List<int[][]> out = new ArrayList<>();
      Set<Long> left = new HashSet<>(cells);

      while (!left.isEmpty()) {
         long seed = left.iterator().next();
         Set<Long> comp = new HashSet<>();
         ArrayDeque<Long> q = new ArrayDeque<>();
         q.add(seed);
         left.remove(seed);

         while (!q.isEmpty()) {
            long c = q.poll();
            comp.add(c);

            for (int[] d : DIRS) {
               long n = key(kx(c) + d[0], kz(c) + d[1]);
               if (left.remove(n)) {
                  q.add(n);
               }
            }
         }

         int[][] poly = trace(comp);
         if (poly != null) {
            out.add(poly);
         }
      }

      return out;
   }

   /** Обход границы по часовой (x вправо, z вниз): у каждого ребра внутренность справа. */
   private static int[][] trace(Set<Long> comp) {
      // ребро: из вершины -> направление (0 E, 1 S, 2 W, 3 N)
      Map<Long, List<Integer>> out = new HashMap<>();
      long start = 0L;
      int startDir = 0;
      boolean have = false;

      for (long c : comp) {
         int x = kx(c);
         int z = kz(c);
         if (!comp.contains(key(x, z - 1))) {
            add(out, key(x, z), 0);
            if (!have || z < kz(start) || z == kz(start) && x < kx(start)) {
               start = key(x, z);
               startDir = 0;
               have = true;
            }
         }

         if (!comp.contains(key(x + 1, z))) {
            add(out, key(x + 1, z), 1);
         }

         if (!comp.contains(key(x, z + 1))) {
            add(out, key(x + 1, z + 1), 2);
         }

         if (!comp.contains(key(x - 1, z))) {
            add(out, key(x, z + 1), 3);
         }
      }

      if (!have) {
         return null;
      }

      List<int[]> pts = new ArrayList<>();
      long v = start;
      int dir = startDir;
      take(out, v, dir);
      pts.add(new int[]{kx(v), kz(v)});
      int guard = comp.size() * 4 + 8;

      while (guard-- > 0) {
         v = key(kx(v) + DIRS[dir][0], kz(v) + DIRS[dir][1]);
         if (v == start) {
            List<Integer> rest = out.get(v);
            if (rest == null || rest.isEmpty()) {
               break;
            }
         }

         List<Integer> options = out.get(v);
         if (options == null || options.isEmpty()) {
            break;
         }

         int next = -1;

         for (int turn : new int[]{3, 0, 1}) {
            int cand = (dir + turn) % 4;
            if (options.contains(cand)) {
               next = cand;
               break;
            }
         }

         if (next < 0) {
            break;
         }

         take(out, v, next);
         if (next != dir) {
            pts.add(new int[]{kx(v), kz(v)});
         }

         dir = next;
         if (v == start && out.getOrDefault(start, List.of()).isEmpty()) {
            break;
         }
      }

      int[][] poly = new int[2][pts.size()];

      for (int i = 0; i < pts.size(); i++) {
         poly[0][i] = pts.get(i)[0] * 16;
         poly[1][i] = pts.get(i)[1] * 16;
      }

      return poly;
   }

   private static void add(Map<Long, List<Integer>> out, long v, int dir) {
      out.computeIfAbsent(v, k -> new ArrayList<>(2)).add(dir);
   }

   private static void take(Map<Long, List<Integer>> out, long v, int dir) {
      List<Integer> l = out.get(v);
      if (l != null) {
         l.remove(Integer.valueOf(dir));
      }
   }
}
