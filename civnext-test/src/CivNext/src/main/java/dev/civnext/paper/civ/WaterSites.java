package dev.civnext.paper.civ;

import dev.civnext.core.foundation.FoundationReport;
import dev.civnext.core.template.Template;
import dev.civnext.core.template.TemplateBlock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.bukkit.World;
import org.bukkit.block.Biome;

/**
 * Правила водных построек. Корабли, верфь, рыболовное судно, Ингерманланд и Международный порт всегда
 * ставятся на уровень воды: высоту выбирает плагин, а не игрок (/build height не действует), и фундамент под
 * ними не проверяется — они стоят в воде. Хотя бы половина их чанков должна быть в биоме океана, реки или
 * пляжа. Александрийский маяк — прибрежное чудо: высота и фундамент обычные, но тоже нужна половина чанков
 * в водном биоме.
 */
public final class WaterSites {
   public static final Set<String> WATER = Set.of(
      "shipyard", "trade_ship", "scout_ship", "arrow_ship", "cannon_ship", "tesla_ship", "fishing_boat", "w_ingermanland", "nw_international_port"
   );
   public static final Set<String> COASTAL = Set.of("w_great_lighthouse");
   /** Слой считается водой модели, если вода занимает хотя бы четверть его площади. */
   private static final double WATER_SHARE = 0.25;
   private static final Map<Template, Integer> WATER_TOP = new WeakHashMap<>();
   private static final FoundationReport ALWAYS_OK = new FoundationReport(true, List.of(), Integer.MIN_VALUE);

   private WaterSites() {
   }

   public static boolean water(String id) {
      return WATER.contains(id);
   }

   /** Нужна ли постройке половина чанков в водном биоме. */
   public static boolean needsWaterBiome(String id) {
      return WATER.contains(id) || COASTAL.contains(id);
   }

   /** Отчёт «фундамент в порядке» для водных построек: блоки под ними не считаются. */
   public static FoundationReport alwaysOk() {
      return ALWAYS_OK;
   }

   /**
    * Высота нижнего слоя модели. В моделях кораблей нижние слои — вода; модель ставится так, чтобы её верхний
    * слой воды совпал с верхним слоем воды мира (уровень моря − 1), и надводная часть начиналась на уровне моря
    * (63). Модель без воды просто стоит на поверхности воды.
    */
   public static int baseY(World w, Template t) {
      return w.getSeaLevel() - 1 - waterTop(t);
   }

   /** Номер верхнего слоя воды модели (от низа), −1 — воды нет. */
   static int waterTop(Template t) {
      synchronized (WATER_TOP) {
         Integer cached = WATER_TOP.get(t);
         if (cached != null) {
            return cached;
         }
      }

      int[] perLayer = new int[Math.max(1, t.sizeY())];

      for (TemplateBlock b : t.blocks()) {
         if (b.y() >= 0 && b.y() < perLayer.length && isWater(b)) {
            perLayer[b.y()]++;
         }
      }

      double need = WATER_SHARE * t.sizeX() * t.sizeZ();
      int top = -1;

      for (int y = 0; y < perLayer.length; y++) {
         if (perLayer[y] >= need) {
            top = y;
         } else if (top >= 0) {
            break;
         }
      }

      synchronized (WATER_TOP) {
         WATER_TOP.put(t, top);
      }

      return top;
   }

   private static boolean isWater(TemplateBlock b) {
      if (b.marker() != null) {
         return false;
      } else if (b.spec().startsWith("legacy:")) {
         return b.legacyId() == 8 || b.legacyId() == 9;
      } else {
         return b.spec().startsWith("minecraft:water");
      }
   }

   /** null — место подходит; иначе причина. Биом чанка берётся в его центре на уровне воды. */
   public static String biomeProblem(World w, int x0, int z0, int chunksX, int chunksZ) {
      int total = chunksX * chunksZ;
      int wet = 0;
      int y = w.getSeaLevel() - 1;

      for (int cx = 0; cx < chunksX; cx++) {
         for (int cz = 0; cz < chunksZ; cz++) {
            if (waterBiome(w.getBiome(x0 + cx * 16 + 8, y, z0 + cz * 16 + 8))) {
               wet++;
            }
         }
      }

      return wet * 2 >= total
         ? null
         : "хотя бы половина чанков постройки должна быть в биоме океана, реки или пляжа (сейчас " + wet + " из " + total + ")";
   }

   /** Океаны всех видов, реки (в т.ч. замёрзшая), пляжи (в т.ч. снежный) и каменистый берег. */
   public static boolean waterBiome(Biome b) {
      String k = b.getKey().getKey().toLowerCase(Locale.ROOT);
      return k.contains("ocean") || k.contains("river") || k.contains("beach") || k.equals("stony_shore");
   }
}
