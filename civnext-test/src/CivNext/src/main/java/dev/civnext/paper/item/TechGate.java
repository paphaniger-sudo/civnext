package dev.civnext.paper.item;

import dev.civnext.core.item.ItemDef;
import java.util.function.BiPredicate;
import org.bukkit.entity.Player;

public final class TechGate {
   private boolean enforce;
   private BiPredicate<Player, String> lookup = (p, t) -> false;

   public void setEnforce(boolean enforce) {
      this.enforce = enforce;
   }

   public void setLookup(BiPredicate<Player, String> lookup) {
      this.lookup = lookup;
   }

   public boolean has(Player p, String tech) {
      return !this.enforce || p.hasPermission("civnext.bypass") || this.lookup.test(p, tech);
   }

   public boolean hasAll(Player p, ItemDef d) {
      for (String t : d.techs()) {
         if (!this.has(p, t)) {
            return false;
         }
      }

      return true;
   }

   public double multiplier(Player p, ItemDef d) {
      return this.hasAll(p, d) ? 1.0 : d.noTechMultiplier();
   }
}
