/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.PillagerKinds;
import java.util.ArrayList;
import java.util.List;

/**
 * The things a settlement's plan holds that `/s2 find` names (the user's 0w.60, 2026-10-18: "command for finding all the
 * nearby things like gatehouses, castles, drabridges, bridges of all kinds etc."; their Core Plan pick: gatehouses,
 * castles, drawbridges, bridges, landmarks, docks, wells and fountains, mills, nearest first): each a kind, a name to
 * show and its middle. Animal pens too (the 35th list's 1g.4: "i couldnt find animal pens for villager settlements, so
 * add a command for that in /s2 find section"): the pasture lots, which are built walled.
 */
public final class Finds {
   /** The kinds, as the command takes them. */
   public static final List<String> KINDS = List.of("gatehouse", "castle", "drawbridge", "bridge", "landmark", "dock", "dock_house", "ship", "well", "fountain", "mill", "pen");

   /**
    * The settlement layouts the planner uses (the recipes' ids: "river_split", "harbour", ...), for `/s2 find <layout>` (LIST-38
    * 1j.3, the user, 2026-11-14: "need /s2 find riversplit or harbour etc command.").
    */
   public static final List<String> ARCHETYPES = com.settlements2.core.city.archetype.Recipes.BUILT_IN;

   /**
    * The layout a word names, with or without the underscore or hyphen, one or more ("riversplit", "river-split",
    * "Harbours"); null where it names none.
    */
   public static String archetype(String word) {
      if (word == null) {
         return null;
      }

      String key = word.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
      for (String a : ARCHETYPES) {
         String flat = a.replace("_", "");
         if (key.equals(flat) || key.equals(flat + "s") || "harbour".equals(a) && key.equals("harbor")) {
            return a;
         }
      }

      return null;
   }

   /** A thing found: its kind (one of KINDS), what it is, and its middle (blocks). */
   public record Find(String kind, String name, double x, double z) {
   }

   private Finds() {
   }

   /** Everything of a kind (any kind for null) in a plan. */
   public static List<Find> of(BuildPlan b, String kind) {
      List<Find> out = new ArrayList<>();
      for (WallLayout.Gate g : b.walls.gates) {
         Integer w = b.walls.wallOf(g);
         String wall = w == null ? "?" : b.plan.walls().get(w).kind();
         // (A moat town's outer gates cross it on a drawbridge: ChunkLayout's moat.)
         boolean outer = "outer".equals(wall) || "palisade".equals(wall);
         add(out, kind, "gatehouse", (outer ? "town gate" : wall + " gate") + (g.kind() == WallLayout.Kind.PALISADE ? " (palisade)" : ""), g.x(), g.z());
         if (b.walls.moat && "outer".equals(wall)) {
            add(out, kind, "drawbridge", "drawbridge", g.x(), g.z());
         }
      }

      for (CityPlan.Wall w : b.plan.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            double[] box = Shapes.box(w.line());
            add(out, kind, "castle", "castle " + Math.round(box[2] - box[0]) + " x " + Math.round(box[3] - box[1]), (box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0);
         }
      }

      for (StreetLayout.Bridge br : b.streets.bridges) {
         if (br.line().size() >= 2) {
            double[] a = br.line().get(0);
            double[] e = br.line().get(br.line().size() - 1);
            add(out, kind, "bridge", "bridge " + Math.round(Fast.hypot(e[0] - a[0], e[1] - a[1])) + " long", (a[0] + e[0]) / 2.0, (a[1] + e[1]) / 2.0);
         }
      }

      for (WallLayout.Dock d : b.walls.docks) {
         add(out, kind, "dock", d.main() ? "harbour" : "dock", d.x(), d.z());
      }

      // The finger quay's dock house (LIST-38 1j.14, the user, 2026-11-14: "i couldnt find a single dock structure, add acommand
      // specificaly to find structure docks."), reported at the middle of its box.
      DockSlips.Place quay = b.walls.finger;
      if (quay != null) {
         boolean town = quay.slips().house == DockSlips.House.TOWN;
         add(out, kind, "dock_house", town ? "town dock" : "village dock house", quay.x() + quay.w() / 2.0, quay.z() + quay.d() / 2.0);
      }

      // The ships by the docks (LIST-38 1j.15, the user, 2026-11-14: "i couldnt find a single ship structure, add a command for
      // that."), a cove's too, each at the middle of its box, named by its kind without "pirate_" (sloop, brigantine, galleon).
      for (Ships.Ship s : b.ships) {
         // (The list holds the wharf's pieces too; only the hulls are ships.)
         if (Ships.SLOOP.equals(s.kind()) || Ships.BRIGANTINE.equals(s.kind()) || Ships.GALLEON.equals(s.kind())) {
            add(out, kind, "ship", shipName(s.kind()), s.x() + s.w() / 2.0, s.z() + s.d() / 2.0);
         }
      }

      for (CityPlan.Plot p : b.plan.plots()) {
         String l = p.landmark();
         if (l == null || l.isEmpty() || p.outline().size() < 3) {
            continue;
         }

         double[] c = Shapes.centre(p.outline());
         String name = l.replace('_', ' ');
         if ("well".equals(l)) {
            add(out, kind, "well", name, c[0], c[1]);
         } else if (l.endsWith("mill")) {
            add(out, kind, "mill", name, c[0], c[1]);
         } else if (!"village_green".equals(l) && !"square".equals(l)) {
            add(out, kind, "landmark", name, c[0], c[1]);
         }
      }

      for (CityPlan.Plot p : b.plan.plots()) {
         if ("pasture".equals(p.use()) && p.outline().size() >= 3) {
            double[] box = Shapes.box(p.outline());
            double[] c = Shapes.centre(p.outline());
            add(out, kind, "pen", "animal pen " + Math.round(box[2] - box[0]) + " x " + Math.round(box[3] - box[1]), c[0], c[1]);
         }
      }

      for (Commons.Piece piece : b.commons()) {
         if (piece.kind() == Commons.WELL) {
            add(out, kind, "well", "well on the green", piece.x() + 0.5, piece.z() + 0.5);
         } else if (piece.kind() == Commons.FOUNTAIN || piece.kind() == Commons.FOUNTAIN_SMALL) {
            add(out, kind, "fountain", piece.kind() == Commons.FOUNTAIN ? "fountain" : "small fountain", piece.x() + 0.5, piece.z() + 0.5);
         }
      }

      return out;
   }

   /**
    * The pillagers' buildings as `/s2 pillagers` names them (the user, 2026-11-04: "add a command to find pillager
    * structures specificaly"): Gemini's kinds the planner places, without "pillager_" ("evoker_tower", "captain_house").
    */
   public static final List<String> PILLAGER_BUILDINGS = PillagerKinds.placed().stream().map(k -> k.id().replaceFirst("^pillager_", "")).toList();

   /**
    * A pillagers' site's buildings, its lots of Gemini's templates (landmarks "pillager_jail_small", "pillager_captain_house"):
    * every one (null) or one of PILLAGER_BUILDINGS; each found as its kind, named with its size ("jail (small)").
    */
   public static List<Find> pillagerBuildings(BuildPlan b, String building) {
      List<Find> out = new ArrayList<>();
      for (CityPlan.Plot p : b.plan.plots()) {
         String l = p.landmark();
         if (l == null || !l.startsWith("pillager_") || p.outline().size() < 3) {
            continue;
         }

         String id = l.substring("pillager_".length());
         String size = "";
         if (id.endsWith("_small") || id.endsWith("_large")) {
            size = " (" + id.substring(id.length() - 5) + ")";
            id = id.substring(0, id.length() - 6);
         }

         double[] c = Shapes.centre(p.outline());
         add(out, building, id, pillagerName(id) + size, c[0], c[1]);
      }

      return out;
   }

   /** A ship template's name as players read it ("pirate_brigantine" is a brigantine). */
   public static String shipName(String template) {
      return template.replaceFirst("^pirate_", "").replace('_', ' ');
   }

   /** A pillagers' building's name as players read it. */
   public static String pillagerName(String id) {
      return switch (id) {
         case "captain_house" -> "captain's house";
         case "captain_mansion" -> "captain's mansion";
         case "warlords_fort" -> "warlord's fort";
         case "witch_hut" -> "witch's hut";
         case "illusioners_sanctum" -> "illusioners' sanctum";
         case "forge_armoury" -> "forge and armoury";
         default -> id.replace('_', ' ');
      };
   }

   /**
    * A kind's word to compare: letters only, a leading "pillager" or "pillagers" word dropped ("Warlord's_Keep",
    * "warlords_keep" and "pillager warlord's keep" alike). (LIST-39 1k.8: it dropped "pillagers" from "pillagerstronghold"
    * once the letters were run together, so "pillager stronghold" read "tronghold" and /s2 pillager stronghold found none.)
    */
   public static String squash(String word) {
      return word.toLowerCase(java.util.Locale.ROOT).replaceFirst("^pillagers?[^a-z]+", "").replaceAll("[^a-z]", "");
   }

   /** Whether `word` names `name`, one or more ("strongholds", "warlords_keeps", "scout camps", "pillager_cities"). */
   public static boolean names(String word, String name) {
      String key = squash(word);
      String one = squash(name);
      return key.equals(one) || key.equals(one + "s") || one.endsWith("y") && key.equals(one.substring(0, one.length() - 1) + "ies");
   }

   /**
    * The pillagers' site kind a word names, by its id or the name players read (fortress or stronghold, citadel or
    * warlord's keep), one or more; null where it names none (LIST-39 1k.8 and 1k.10).
    */
   public static com.settlements2.core.city.archetype.Tier pillagerSite(String word) {
      for (com.settlements2.core.city.archetype.Tier t : com.settlements2.core.city.archetype.Tier.values()) {
         if (t.pillager && (names(word, t.id) || names(word, t.label()))) {
            return t;
         }
      }

      return null;
   }

   private static void add(List<Find> out, String want, String kind, String name, double x, double z) {
      if (want == null || want.equals(kind)) {
         out.add(new Find(kind, name, x, z));
      }
   }
}
