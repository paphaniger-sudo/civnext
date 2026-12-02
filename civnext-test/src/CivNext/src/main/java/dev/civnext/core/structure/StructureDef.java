package dev.civnext.core.structure;

import dev.civnext.core.grid.Footprint;

public record StructureDef(
   String id,
   String nameRu,
   String category,
   String era,
   Footprint footprint,
   boolean wonder,
   int maxHp,
   double regenPerMinute,
   double hammerCost,
   double upkeep,
   String nation,
   String templateStatus
) {
}
