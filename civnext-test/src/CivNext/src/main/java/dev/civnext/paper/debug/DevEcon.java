package dev.civnext.paper.debug;

import dev.civnext.core.civ.Civilization;
import dev.civnext.core.economy.Town;
import dev.civnext.core.structure.StructureInstance;
import dev.civnext.paper.CivContext;
import dev.civnext.paper.civ.Msg;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class DevEcon {
   private static final String P = "§6[CivDev] §r";
   private final CivContext ctx;

   public DevEcon(CivContext ctx) {
      this.ctx = ctx;
   }

   private static void need(String[] a, int n, String usage) {
      if (a.length < n) {
         throw new IllegalArgumentException("использование: /cvdev " + usage);
      }
   }

   private static Player player(CommandSender s) {
      if (s instanceof Player p) {
         return p;
      } else {
         throw new IllegalArgumentException("команда только для игрока");
      }
   }

   private Town townOf(Player p) {
      Town t = this.ctx.townAtChunk(p.getWorld().getName(), p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4);
      if (t == null) {
         t = this.ctx.civ.townOf(this.ctx.civ.resident(p));
      }

      if (t == null) {
         throw new IllegalArgumentException("нет города рядом");
      } else {
         return t;
      }
   }

   public void run(CommandSender s, String[] a) {
      try {
         if (a[0].equalsIgnoreCase("bank")) {
            this.bank(s, a);
         } else {
            this.ench(s, a);
         }
      } catch (Msg.Fail f) {
         s.sendMessage("§6[CivDev] §r§c" + f.getMessage());
      }
   }

   private void bank(CommandSender s, String[] a) {
      need(a, 2, "bank info|sell <МАТЕРИАЛ> <n>|level <1-10>|interest <0-4>|fee <5-15>|give <МАТЕРИАЛ> <n>");
      Player p = player(s);
      Town t = this.townOf(p);
      switch (a[1].toLowerCase(Locale.ROOT)) {
         case "info":
            s.sendMessage(
               "§6[CivDev] §rБанк "
                  + t.name()
                  + ": уровень "
                  + this.ctx.bank.bankLevel(t)
                  + ", курс "
                  + Math.round(this.ctx.bank.rate(t) * 100.0)
                  + "%, проценты "
                  + this.ctx.bank.interestLevel(t)
                  + ", пошлина "
                  + this.ctx.bank.fee(t)
                  + "%, казна "
                  + (long)t.treasury()
                  + ", монеты игрока "
                  + (long)this.ctx.civ.resident(p).coins()
                  + ", житель: "
                  + t.isResident(p.getUniqueId())
            );
            break;
         case "sell":
            need(a, 4, "bank sell <МАТЕРИАЛ> <n>");
            Material m = Material.matchMaterial(a[2]);
            Map<Material, Integer> am = new LinkedHashMap<>();
            am.put(m, Integer.parseInt(a[3]));
            double before = this.ctx.civ.resident(p).coins();
            double treasury = t.treasury();
            double pay = this.ctx.bank.sell(p, t, am);
            s.sendMessage(
               "§6[CivDev] §rПродано, получено "
                  + (long)pay
                  + " (баланс "
                  + (long)before
                  + " → "
                  + (long)this.ctx.civ.resident(p).coins()
                  + "), казна города +"
                  + (long)(t.treasury() - treasury)
            );
            break;
         case "give":
            need(a, 4, "bank give <МАТЕРИАЛ> <n>");
            p.getInventory().addItem(new ItemStack[]{new ItemStack(Material.matchMaterial(a[2]), Integer.parseInt(a[3]))});
            s.sendMessage("§6[CivDev] §rВыдано.");
            break;
         case "level":
            need(a, 3, "bank level <1-10>");
            t.upgrades().removeIf(u -> u.startsWith("bank:"));
            t.upgrades().add("bank:" + Integer.parseInt(a[2]));
            s.sendMessage("§6[CivDev] §rУровень банка " + a[2] + ", курс " + Math.round(this.ctx.bank.rate(t) * 100.0) + "%");
            break;
         case "interest":
            need(a, 3, "bank interest <0-4>");
            t.upgrades().removeIf(u -> u.startsWith("bankint:"));
            if (!a[2].equals("0")) {
               t.upgrades().add("bankint:" + Integer.parseInt(a[2]));
            }

            s.sendMessage("§6[CivDev] §rПроценты: " + this.ctx.bank.interestLevel(t));
            break;
         case "fee":
            need(a, 3, "bank fee <5-15>");
            t.upgrades().removeIf(u -> u.startsWith("bankfee:"));
            t.upgrades().add("bankfee:" + Integer.parseInt(a[2]));
            s.sendMessage("§6[CivDev] §rПошлина: " + this.ctx.bank.fee(t) + "%");
            break;
         case "daily":
            s.sendMessage("§6[CivDev] §rПроценты начислены: " + (long)this.ctx.bank.dailyInterest(t));
            break;
         case "leave":
            this.ctx.civ.resident(p).setTown(null);
            t.removeResident(p.getUniqueId());
            s.sendMessage("§6[CivDev] §rВы больше не житель города.");
            break;
         default:
            throw new IllegalArgumentException("info|sell|give|level|interest|fee|daily|leave");
      }
   }

   private static String tags(ItemStack st) {
      if (st == null) {
         return "—";
      }

      StringBuilder sb = new StringBuilder(st.getType().name());
      st.getEnchantments().forEach((e, l) -> sb.append(' ').append(e.getKey().getKey()).append('=').append(l));
      return sb.toString();
   }

   private void ench(CommandSender s, String[] a) {
      need(a, 2, "ench held|activate <id…>|library <1-4>|buy <id>|wonder <uid> <id>|list|give <МАТЕРИАЛ>");
      Player p = player(s);
      switch (a[1].toLowerCase(Locale.ROOT)) {
         case "held":
            ItemStack h = p.getInventory().getItemInMainHand();
            s.sendMessage("§6[CivDev] §rВ руке: " + tags(h) + " · метки CivNext: " + this.ctx.enchants.tagsOf(h));
            break;
         case "list": {
            Town t = this.townOf(p);
            s.sendMessage(
               "§6[CivDev] §rБиблиотека "
                  + t.name()
                  + ": уровень "
                  + this.ctx.enchants.libraryLevel(t)
                  + ", выставлено "
                  + this.ctx.enchants.active(t)
                  + ", пошлина "
                  + this.ctx.enchants.fee(t)
                  + "%, чары: "
                  + this.ctx.enchants.libraryEnchants().keySet()
            );
            break;
         }
         case "activate": {
            Town t = this.townOf(p);
            this.ctx.enchants.forceActive(t, List.of(a).subList(2, a.length));
            s.sendMessage("§6[CivDev] §rВыставлено: " + this.ctx.enchants.active(t));
            break;
         }
         case "library": {
            need(a, 3, "ench library <1-4>");
            Town t = this.townOf(p);
            t.upgrades().removeIf(u -> u.startsWith("library:"));
            t.upgrades().add("library:" + Integer.parseInt(a[2]));
            s.sendMessage("§6[CivDev] §rУровень библиотеки: " + this.ctx.enchants.libraryLevel(t));
            break;
         }
         case "give":
            need(a, 3, "ench give <МАТЕРИАЛ>");
            p.getInventory().setItemInMainHand(new ItemStack(Material.matchMaterial(a[2])));
            s.sendMessage("§6[CivDev] §rВыдано и взято в руку.");
            break;
         case "buy": {
            need(a, 3, "ench buy <id>");
            Town t = this.townOf(p);
            double coins = this.ctx.civ.resident(p).coins();
            double treasury = t.treasury();
            this.ctx.enchants.buyLibrary(p, t, a[2]);
            s.sendMessage(
               "§6[CivDev] §rКуплено «"
                  + a[2]
                  + "»: цена "
                  + (long)(coins - this.ctx.civ.resident(p).coins())
                  + ", казна города +"
                  + (long)(t.treasury() - treasury)
                  + " · "
                  + tags(p.getInventory().getItemInMainHand())
            );
            break;
         }
         case "wonder": {
            need(a, 4, "ench wonder <uid> <id>");
            StructureInstance si = this.ctx.structures.get(a[2]);
            if (si == null) {
               throw new IllegalArgumentException("нет постройки " + a[2]);
            }

            Civilization civ = this.ctx.civ.civOf(this.ctx.civ.town(si.town()));
            double coins = this.ctx.civ.resident(p).coins();
            double civBefore = civ == null ? 0.0 : civ.treasury();
            this.ctx.enchants.buyWonder(p, si, a[3]);
            s.sendMessage(
               "§6[CivDev] §rКуплено «"
                  + a[3]
                  + "»: цена "
                  + (long)(coins - this.ctx.civ.resident(p).coins())
                  + ", казна цивилизации +"
                  + (long)(civ.treasury() - civBefore)
                  + " · "
                  + tags(p.getInventory().getItemInMainHand())
                  + " · метки "
                  + this.ctx.enchants.tagsOf(p.getInventory().getItemInMainHand())
            );
            break;
         }
         default:
            throw new IllegalArgumentException("held|list|activate|library|give|buy|wonder");
      }
   }
}
