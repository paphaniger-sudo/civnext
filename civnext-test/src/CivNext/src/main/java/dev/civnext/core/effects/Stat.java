package dev.civnext.core.effects;

import java.util.Locale;

public enum Stat {
   HAMMERS("hammers", "Молоточки", Stat.Kind.RESOURCE),
   BEAKERS("beakers", "Наука", Stat.Kind.RESOURCE),
   CULTURE("culture", "Культура", Stat.Kind.RESOURCE),
   COINS("coins", "Монеты в час", Stat.Kind.RESOURCE),
   GROWTH("growth", "Растительность", Stat.Kind.RESOURCE),
   RELIGION("religion", "Религия", Stat.Kind.RESOURCE),
   DAILY_COINS("daily-coins", "Монеты в сутки", Stat.Kind.DAILY),
   HAPPINESS("happiness", "Счастье", Stat.Kind.POINTS),
   UNHAPPINESS("unhappiness", "Несчастье", Stat.Kind.POINTS),
   RESIDENT_UNHAPPINESS("resident-unhappiness", "Несчастье от жителей", Stat.Kind.MODIFIER),
   TECH_COST("tech-cost", "Стоимость технологий", Stat.Kind.MODIFIER),
   TECH_COIN_COST("tech-coin-cost", "Стоимость изучения (монеты)", Stat.Kind.MODIFIER),
   CULTURE_NEED("culture-need", "Культура на уровень", Stat.Kind.MODIFIER),
   SCIENCE_COIN_COST("science-coin-cost", "Цена науки в монетах", Stat.Kind.ADDITIVE);

   public final String key;
   public final String nameRu;
   public final Stat.Kind kind;

   Stat(String key, String nameRu, Stat.Kind kind) {
      this.key = key;
      this.nameRu = nameRu;
      this.kind = kind;
   }

   public static Stat byKey(String key) {
      String k = key.toLowerCase(Locale.ROOT);

      for (Stat s : values()) {
         if (s.key.equals(k)) {
            return s;
         }
      }

      throw new IllegalArgumentException("неизвестный показатель: " + key);
   }

   public enum Kind {
      RESOURCE,
      DAILY,
      POINTS,
      MODIFIER,
      ADDITIVE;
   }
}
