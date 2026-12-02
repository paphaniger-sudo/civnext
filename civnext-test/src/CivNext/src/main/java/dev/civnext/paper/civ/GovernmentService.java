package dev.civnext.paper.civ;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.civ.Government;
import dev.civnext.core.civ.Roles;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;

public final class GovernmentService {
   private final CivContext ctx;

   public GovernmentService(CivContext ctx) {
      this.ctx = ctx;
   }

   public Government of(Civilization c) {
      if (c == null) {
         return Government.byId("tribalism");
      }

      if (c.pendingGovernment() != null && this.ctx.clock != null && this.ctx.clock.now() >= c.anarchyEndsAt()) {
         this.finish(c);
      }

      return Government.byId(c.government());
   }

   public String name(String id) {
      return Government.byId(id).name();
   }

   public double upkeepMultiplier(Civilization c) {
      return this.of(c).upkeep() * this.ctx.wars.upkeepMultiplier(c) * this.ctx.events.factor("upkeep");
   }

   public double coinsPerBeaker(Civilization c) {
      double base = this.ctx.plugin.getConfig().getDouble("civ.coins-per-beaker", 17.5);
      if (this.of(c).id().equals("mercantilism")) {
         base += 2.5;
      } else {
         base -= this.ctx.talents.value(c, 5, 1, 2.0);
      }

      return base;
   }

   /** Потолок налога с городов: «Макс. налог» строя + «Жадность» (+1% за каждый ресурс, до +5%). */
   public double taxCap(Civilization c) {
      int greed = 0;
      for (Town t : this.ctx.civ.townsOf(c)) {
         greed += this.ctx.trade.buff(t, "greed");
      }

      return Math.max(0.0, this.of(c).maxTax() + Math.min(0.05, 0.01 * greed));
   }

   /** Налог, который реально берётся: не выше потолка текущего строя (старая ставка прошлого строя не действует). */
   public double effectiveTax(Civilization c) {
      return Math.min(c.taxRate(), this.taxCap(c));
   }

   /** Ставка выше потолка строя (после смены строя) — опускается до потолка. true — была изменена. */
   public boolean clampTax(Civilization c) {
      double cap = this.taxCap(c);
      if (c.taxRate() > cap + 1.0E-9) {
         c.setTaxRate(cap);
         return true;
      }

      return false;
   }

   public void clampAllTaxes() {
      for (Civilization c : this.ctx.civ.civs.values()) {
         this.of(c);
         if (this.clampTax(c)) {
            this.ctx.plugin.getLogger().info("Налог цивилизации " + c.name() + " опущен до потолка строя: " + Math.round(c.taxRate() * 100.0) + "%");
         }
      }
   }

   private void finish(Civilization c) {
      String id = c.pendingGovernment();
      c.setGovernment(id);
      c.setPendingGovernment(null);
      c.setAnarchyEndsAt(0L);
      this.ctx.effects.invalidate();
      this.clampTax(c);
      this.ctx.townSvc.tellCiv(c, "§6§lАнархия закончилась: новый строй — " + Government.byId(id).name() + ". §7Выставьте налоги: /c taxes (не выше "
         + Math.round(this.taxCap(c) * 100.0) + "%).");
   }

   public void change(Player p, Civilization c, Government g) {
      this.ctx.civ.require(this.ctx.civ.resident(p), Roles.Action.CIV_SETTINGS);
      if (g.anarchy()) {
         throw Msg.fail("Анархия — временный строй, выбрать её нельзя.");
      }

      if (c.pendingGovernment() != null) {
         throw Msg.fail("Идёт анархия: новый строй (" + Government.byId(c.pendingGovernment()).name() + ") наступит через " + this.remaining(c) + ".");
      }

      if (g.id().equals(c.government())) {
         throw Msg.fail("Ваш строй уже — " + g.name() + ".");
      }

      if (g.requireTech() != null && !c.hasTech(g.requireTech())) {
         throw Msg.fail(g.name() + ": нужно исследование «" + this.ctx.research.name(g.requireTech()) + "».");
      }

      int players = 0;

      for (Town t : this.ctx.civ.townsOf(c)) {
         players += t.residents().size();
      }

      double hours = Math.min(this.ctx.plugin.getConfig().getDouble("gov.max-anarchy-hours", 10000.0), Math.max(1, players))
         * this.ctx.nations.transitionFactor(c, g.id())
         * this.ctx.events.factor("gov")
         * (this.ctx.structures.values().stream().anyMatch(s -> s.def().id().equals("broadcast_tower") && s.hp() > 0.0 && this.belongs(c, s)) ? 0.5 : 1.0);
      boolean notreDame = this.ctx.structures.values().stream().anyMatch(s -> s.def().id().equals("w_notre_dame") && this.belongs(c, s));
      if (notreDame) {
         hours = 0.0;
      }

      if (hours <= 0.0) {
         c.setGovernment(g.id());
         this.ctx.effects.invalidate();
         this.clampTax(c);
         this.ctx.townSvc.tellCiv(c, "§6Строй сменён без анархии (Нотр-Дам): " + g.name() + ".");
      } else {
         c.setPendingGovernment(g.id());
         c.setAnarchyEndsAt(this.ctx.clock.now() + (long)(hours * 3600000.0));
         c.setGovernment("anarchy");
         // анархия: налоги цивилизации сбрасываются до 0 — после неё игроки выставляют их заново вручную
         c.setTaxRate(0.0);
         c.setSciencePercent(0.0);
         this.ctx.effects.invalidate();
         this.ctx
            .townSvc
            .tellCiv(c, "§c§lАнархия! §7Через §f" + Msg.num(hours) + " ч §7наступит строй «" + g.name() + "». До этого города не собирают прибыль, налоги ×5. §eНалог и доля в науку сброшены до 0.");
      }
   }

   private boolean belongs(Civilization c, StructureInstance s) {
      Town t = this.ctx.civ.town(s.town());
      return t != null && c.key().equals(t.civ());
   }

   public String remaining(Civilization c) {
      if (c.pendingGovernment() == null) {
         return "—";
      }

      long ms = c.anarchyEndsAt() - this.ctx.clock.now();
      return Msg.duration((long)(ms / Math.max(0.001, this.ctx.clock.speed())));
   }

   public List<Government> available(Civilization c) {
      List<Government> out = new ArrayList<>();

      for (Government g : Government.ALL) {
         if (!g.anarchy() && (g.requireTech() == null || c.hasTech(g.requireTech()))) {
            out.add(g);
         }
      }

      return out;
   }

   public void hourly() {
      for (Civilization c : this.ctx.civ.civs.values()) {
         this.of(c);
         this.clampTax(c);
      }
   }
}
