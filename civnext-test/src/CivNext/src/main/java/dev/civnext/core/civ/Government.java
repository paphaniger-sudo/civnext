package dev.civnext.core.civ;

import java.util.List;

public record Government(
   String id,
   String name,
   String requireTech,
   double trade,
   double strategic,
   double cottage,
   double upkeep,
   double growth,
   double maxTax,
   double culture,
   double hammers,
   double beakers,
   double ship,
   double quarry,
   double trommel,
   double pickWear,
   String pros,
   String cons
) {
   public static final String ANARCHY = "anarchy";
   public static final String DEFAULT = "tribalism";
   public static final List<Government> ALL = List.of(
      new Government(
         "anarchy",
         "Анархия",
         null,
         0.0,
         0.0,
         0.0,
         5.0,
         0.6,
         0.0,
         0.0,
         0.5,
         0.5,
         1.0,
         0.0,
         0.0,
         1.0,
         "Временный строй после смены.",
         "Нет дохода от построек, налоги ×5, науки и молоточков вдвое меньше."
      ),
      new Government(
         "tribalism",
         "Трибализм",
         null,
         0.95,
         0.0,
         1.0,
         1.0,
         0.85,
         0.05,
         1.0,
         1.0,
         0.95,
         1.0,
         1.0,
         1.0,
         1.0,
         "Монстроферма на 150% эффективнее.",
         "Низкая налоговая ставка."
      ),
      new Government(
         "despotism",
         "Деспотизм",
         "tech_productivity",
         0.75,
         0.4,
         0.9,
         1.0,
         0.75,
         0.1,
         0.95,
         1.2,
         0.95,
         0.95,
         2.0,
         2.0,
         0.5,
         "Дробилка и Карьер на 200% эффективнее, кирки служат вдвое дольше, больше молоточков.",
         "Небольшой дебафф культуры."
      ),
      new Government(
         "monarchy",
         "Монархия",
         "tech_monarchy",
         0.8,
         0.5,
         2.5,
         1.3,
         1.15,
         0.2,
         1.15,
         1.05,
         0.95,
         1.0,
         0.8,
         0.8,
         1.0,
         "Большой бонус коттеджей, быстрый рост фермы, прирост культуры.",
         "Дробилка слабее на 20%, дорогое содержание."
      ),
      new Government(
         "theocracy",
         "Теократия",
         "tech_global_trade",
         1.15,
         0.7,
         0.8,
         1.1,
         0.75,
         0.25,
         1.4,
         0.9,
         0.95,
         1.4,
         0.8,
         0.8,
         1.0,
         "Высокий прирост культуры, прибыль корабля, торговли; улучшения дешевле на 10%.",
         "Дробилка слабее на 20%, дебафф молоточков."
      ),
      new Government(
         "communism",
         "Коммунизм",
         "tech_machinery",
         0.7,
         1.5,
         0.75,
         0.9,
         0.8,
         0.2,
         0.9,
         1.65,
         1.05,
         0.8,
         1.0,
         2.0,
         1.0,
         "Дробилка на 100% эффективнее, много молоточков, дешёвое содержание.",
         "Низкий доход структур."
      ),
      new Government(
         "republic",
         "Республика",
         "tech_republic",
         1.35,
         1.15,
         1.5,
         1.3,
         1.2,
         0.15,
         1.15,
         1.05,
         1.15,
         1.25,
         1.0,
         1.0,
         1.0,
         "Сбалансированный строй, заметный прирост науки.",
         "Нет конкретной специализации."
      ),
      new Government(
         "mercantilism",
         "Меркантилизм",
         "tech_monopoly",
         1.9,
         1.15,
         1.0,
         1.15,
         0.7,
         0.25,
         1.0,
         0.95,
         1.05,
         1.45,
         1.0,
         1.0,
         1.0,
         "Высокий прирост торговли, прибыль торгового корабля.",
         "Цена науки за монеты 20 (у других 17.5), мало молоточков."
      ),
      new Government(
         "technocracy",
         "Технократия",
         "tech_assembly_line",
         0.9,
         0.8,
         0.75,
         1.5,
         1.0,
         0.1,
         0.9,
         1.0,
         1.3,
         0.95,
         1.0,
         1.0,
         1.0,
         "Высокий прирост науки.",
         "Дебафф культуры, торговли и коттеджей, дорогое содержание."
      )
   );

   public static Government byId(String id) {
      if (id != null) {
         for (Government g : ALL) {
            if (g.id().equalsIgnoreCase(id)) {
               return g;
            }
         }
      }

      return ALL.get(1);
   }

   public static Government find(String q) {
      if (q == null) {
         return null;
      }

      for (Government g : ALL) {
         if (g.id().equalsIgnoreCase(q) || g.name().equalsIgnoreCase(q)) {
            return g;
         }
      }

      return null;
   }

   public boolean anarchy() {
      return "anarchy".equals(this.id);
   }
}
