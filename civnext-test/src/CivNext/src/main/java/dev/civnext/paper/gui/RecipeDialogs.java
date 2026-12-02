package dev.civnext.paper.gui;

import dev.civnext.core.item.ItemDef;
import dev.civnext.paper.CivContext;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/**
 * Вход в книгу рецептов. С 20.10 книга — окно-сундук с настоящими предметами и схемой верстака ({@link RecipeBookMenu});
 * прежние диалоги-списки без картинок убраны.
 */
public final class RecipeDialogs {
   private final CivContext ctx;

   public RecipeDialogs(CivContext ctx) {
      this.ctx = ctx;
   }

   public void open(Player p) {
      new RecipeBookMenu(this.ctx, p);
   }

   public void main(Player p) {
      this.open(p);
   }

   /** Рецепт предмета (back не нужен: «Назад» в книге ведёт по её истории). */
   public void recipe(Player p, ItemDef d, int index, Consumer<Player> back) {
      RecipeBookMenu.openRecipe(this.ctx, p, d);
   }
}