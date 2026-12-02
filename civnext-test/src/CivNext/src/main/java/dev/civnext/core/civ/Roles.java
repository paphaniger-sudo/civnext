package dev.civnext.core.civ;

import dev.civnext.core.economy.Town;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class Roles {
   private Roles() {
   }

   public static List<Roles.Role> of(Resident r, Camp camp, Town town, Civilization civ) {
      List<Roles.Role> out = new ArrayList<>();
      UUID id = r.id();
      if (camp != null && camp.isMember(id)) {
         out.add(id.equals(camp.owner()) ? Roles.Role.CAMP_OWNER : Roles.Role.CAMP_MEMBER);
      }

      if (civ != null) {
         if (id.equals(civ.founder())) {
            out.add(Roles.Role.CIV_FOUNDER);
         }

         if (civ.isLeader(id)) {
            out.add(Roles.Role.CIV_LEADER);
         } else if (civ.advisers().contains(id)) {
            out.add(Roles.Role.CIV_ADVISER);
         }
      }

      if (town != null && town.isResident(id)) {
         if (town.isMayor(id)) {
            out.add(Roles.Role.TOWN_MAYOR);
         } else if (town.group("assistants").contains(id)) {
            out.add(Roles.Role.TOWN_ASSISTANT);
         }

         out.add(Roles.Role.TOWN_RESIDENT);
      }

      return out;
   }

   public static boolean can(List<Roles.Role> roles, Roles.Action a) {
      for (Roles.Role r : roles) {
         if (a.allowed.contains(r)) {
            return true;
         }
      }

      return false;
   }

   public static String who(Roles.Action a) {
      List<String> t = new ArrayList<>();

      for (Roles.Role r : a.allowed) {
         t.add(r.title.toLowerCase());
      }

      return String.join(", ", t);
   }

   public static String joinBlocker(Resident r, String target) {
      if (r.camp() != null) {
         return "camp".equals(target) ? "вы уже состоите в лагере «" + r.camp() + "»" : "вы состоите в лагере «" + r.camp() + "» — сначала покиньте его";
      } else if (r.town() != null) {
         return "town".equals(target) ? "вы уже житель города " + r.town() : "житель города не может быть в лагере";
      } else {
         return null;
      }
   }

   public enum Action {
      CAMP_INVITE(Roles.Role.CAMP_OWNER),
      CAMP_KICK(Roles.Role.CAMP_OWNER),
      CAMP_UPGRADE(Roles.Role.CAMP_OWNER),
      CAMP_DISBAND(Roles.Role.CAMP_OWNER),
      CAMP_SET_OWNER(Roles.Role.CAMP_OWNER),
      TOWN_INVITE(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT, Roles.Role.CIV_LEADER, Roles.Role.CIV_ADVISER),
      TOWN_EVICT(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      TOWN_CLAIM(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      TOWN_SETTINGS(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      TOWN_GROUPS(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      TOWN_OUTLAW(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      TOWN_UPGRADE(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      TOWN_WITHDRAW(Roles.Role.TOWN_MAYOR),
      TOWN_DISBAND(Roles.Role.TOWN_MAYOR),
      TOWN_BUILD(Roles.Role.TOWN_MAYOR, Roles.Role.TOWN_ASSISTANT),
      CIV_WITHDRAW(Roles.Role.CIV_LEADER),
      CIV_SETTINGS(Roles.Role.CIV_LEADER),
      CIV_GROUPS(Roles.Role.CIV_LEADER),
      CIV_RESEARCH(Roles.Role.CIV_LEADER, Roles.Role.CIV_ADVISER),
      CIV_CHANGE_OWNER(Roles.Role.CIV_FOUNDER, Roles.Role.CIV_LEADER),
      CIV_DISBAND_TOWN(Roles.Role.CIV_LEADER);

      public final Set<Roles.Role> allowed;

      Action(Roles.Role first, Roles.Role... rest) {
         this.allowed = EnumSet.of(first, rest);
      }
   }

   public enum Role {
      CAMP_OWNER("Основатель лагеря"),
      CAMP_MEMBER("Житель лагеря"),
      CIV_FOUNDER("Основатель цивилизации"),
      CIV_LEADER("Лидер цивилизации"),
      CIV_ADVISER("Советник цивилизации"),
      TOWN_MAYOR("Мэр"),
      TOWN_ASSISTANT("Помощник мэра"),
      TOWN_RESIDENT("Житель города");

      public final String title;

      Role(String title) {
         this.title = title;
      }
   }
}
