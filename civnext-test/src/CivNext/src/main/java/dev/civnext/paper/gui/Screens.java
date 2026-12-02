package dev.civnext.paper.gui;

import dev.civnext.paper.CivContext;

public final class Screens {
   private final TownScreens town;
   private final CivScreens civ;
   private final CatalogScreen catalog;
   private final HubScreen hub;

   public Screens(CivContext ctx) {
      this.town = new TownScreens(ctx);
      this.civ = new CivScreens(ctx);
      this.catalog = new CatalogScreen(ctx);
      this.hub = new HubScreen(ctx);
   }

   public TownScreens town() {
      return this.town;
   }

   public CivScreens civ() {
      return this.civ;
   }

   public CatalogScreen catalog() {
      return this.catalog;
   }

   public HubScreen hub() {
      return this.hub;
   }
}
