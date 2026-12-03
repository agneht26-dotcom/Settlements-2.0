/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.city.archetype.Tier;
import java.util.List;
import java.util.Map;

/**
 * What the pillagers' sites are built of since the redesign (docs/PILLAGERS-REDESIGN.md; the user's picks citadel_1 to
 * citadel_4 and pillager_kinds of 2026-11-03): Gemini's 22 building kinds (PB-1 to PB-22 but the water tanks, each in a
 * small and a large template, normal, cold and hot; two watchtowers) in place of the villagers' landmarks, tents in
 * place of their houses, and their walls by site. The footprints are the templates' (merged 2026-11-04 by
 * tools/claude/gemini_import.py, cut by prebuilt_trim; the front is the north side, so a kind's frontage runs along x
 * and its depth along z; PillagerTemplatesTest checks each fits).
 */
public final class PillagerKinds {
   /** A kind's two footprints in blocks: frontage by depth, the small template's and the large one's. */
   public record Kind(String id, int smallFront, int smallDepth, int largeFront, int largeDepth) {
      public int front(boolean large) {
         return large ? this.largeFront : this.smallFront;
      }

      public int depth(boolean large) {
         return large ? this.largeDepth : this.smallDepth;
      }
   }

   /** One building a site wants: its kind, which of its templates, and how many. */
   public record Want(Kind kind, boolean large, int count) {
   }

   /** A site's walls (the user's pick citadel_4). */
   public enum Walls {
      NONE,
      /** 1.0's pillager palisade: dark oak logs (acacia in hot lands), spiked, ominous banners, log watchtowers. */
      PALISADE,
      /** The villagers' town wall, in Gemini's palette. */
      TOWN_WALL,
      /**
       * The town's ring a palisade (the 35th list's 1g.1, the user's pick "palisade + fort": it was the town wall with a
       * palisade as an outer ring), the fort's square in stone.
       */
      TOWN_WALL_AND_PALISADE
   }

   // (The merged templates' sizes after prebuilt_trim, the biggest of a kind's three climates; 2026-11-04.)
   public static final Kind RAVAGER_STABLES = new Kind("ravager_stables", 17, 12, 23, 16);
   public static final Kind ANIMAL_PENS = new Kind("animal_pens", 11, 11, 15, 15);
   /** Part 5's "Great Beacon": a tower with its keeper's room and fuel shack (fortresses and citadels). */
   public static final Kind WATCHTOWER = new Kind("watchtower", 11, 11, 24, 17);
   /**
    * Part 1's "Grand Bastion": a plain tall tower (scout camps and outposts; the user's pick of 2026-11-04, both
    * watchtowers).
    */
   public static final Kind WATCHTOWER_BASTION = new Kind("watchtower_bastion", 9, 9, 13, 13);
   public static final Kind SPIKED_GATEHOUSE = new Kind("spiked_gatehouse", 13, 9, 19, 11);
   public static final Kind EVOKER_TOWER = new Kind("evoker_tower", 11, 11, 13, 14);
   public static final Kind ILLUSIONERS_SANCTUM = new Kind("illusioners_sanctum", 17, 13, 23, 18);
   public static final Kind WARLORDS_FORT = new Kind("warlords_fort", 19, 17, 31, 31); // the large one is the rebuilt 31 x 31 fort (2026-11-16)
   public static final Kind COMMAND_TENT = new Kind("command_tent", 9, 10, 15, 15);
   public static final Kind BARRACKS = new Kind("barracks", 19, 17, 23, 21);
   public static final Kind ARCHERY_RANGE = new Kind("archery_range", 15, 17, 19, 23);
   public static final Kind FORGE_ARMOURY = new Kind("forge_armoury", 15, 13, 21, 21);
   public static final Kind SIEGE_WORKSHOP = new Kind("siege_workshop", 17, 15, 23, 21);
   public static final Kind JAIL = new Kind("jail", 15, 13, 15, 21);
   public static final Kind TOTEM_SHRINE = new Kind("totem_shrine", 13, 13, 23, 17);
   public static final Kind TREASURY = new Kind("treasury", 15, 13, 23, 19);
   public static final Kind FIGHTING_PIT = new Kind("fighting_pit", 15, 15, 23, 23);
   public static final Kind COOKHOUSE = new Kind("cookhouse", 17, 13, 23, 17);
   public static final Kind BANNER_WORKSHOP = new Kind("banner_workshop", 17, 14, 24, 21);
   public static final Kind SUPPLY_DEPOT = new Kind("supply_depot", 20, 15, 25, 17);
   public static final Kind TROPHY_HALL = new Kind("trophy_hall", 15, 14, 25, 18);
   public static final Kind WITCH_HUT = new Kind("witch_hut", 13, 13, 23, 17);
   /** The captain's house and mansion (one template each, so small and large alike). */
   public static final Kind CAPTAIN_HOUSE = new Kind("pillager_captain_house", 17, 16, 17, 16);
   public static final Kind CAPTAIN_MANSION = new Kind("pillager_captain_mansion", 27, 26, 27, 26);
   /**
    * The pillagers' public works (the user's 29th list, 1a.23; tools/claude/pillager_works.py): a rough well, a pit
    * latrine behind a plank screen, a refuse heap, a water trough by the pens. One size each, so small and large alike.
    */
   // (Their rooms at least 5 across and 6 deep, so 7 by 8 with the spare: a landmark's site is never less, LandmarkSite,
   // and a 5 x 4 latrine's room held none, 2026-11-07.)
   public static final Kind WELL = new Kind("well", 5, 6, 5, 6);
   public static final Kind LATRINE_PIT = new Kind("latrine_pit", 5, 6, 5, 6);
   public static final Kind MIDDEN = new Kind("midden", 6, 6, 6, 6);
   public static final Kind TROUGH = new Kind("trough", 5, 6, 5, 6);

   /**
    * The citadel's fort (the user's pick "B: walled fort ~150"; 1.5 times that since the 29th list, 1a.36, "atleast 1.5
    * times bigger", the pick "Bigger town wall"): about so many blocks square inside its wall.
    */
   public static final int CITADEL_FORT = 225;

   /**
    * The buildings each site wants besides its centre and its tents (the user's pick pillager_kinds); the public works
    * (1a.23) last: on house lots in village-planned sites (PillagerPlanner.works), else as buildings. The troughs by the
    * stables in the walled sites' camps (campOutside), a war camp's by its fighting pit (1a.3; a walled site's pit gets
    * one more, PillagerPlanner.walled); elsewhere the pens' and stables' own cauldrons hold the water. A war camp's
    * fighting pit before its supply depot, which is cut beside it (VillagePlanner.landmarks).
    */
   private static final Map<Tier, List<Want>> WANTS = Map.of(
      // (The watchtowers: the bastion in scout camps and outposts, the beacon in fortresses and citadels; the user's pick
      // of 2026-11-04.)
      Tier.SCOUT_CAMP, List.of(new Want(WATCHTOWER_BASTION, false, 1), new Want(COMMAND_TENT, false, 1),
         new Want(LATRINE_PIT, false, 1)),
      // (A bandits' hideout's roadside row, the user's 34th list, 1f.12, their pick "Mostly buildings": Gemini's small
      // buildings along most of it, a watchtower at each end (first, VillagePlanner.landmarks), the tents on the lots left.)
      Tier.HIDEOUT, List.of(new Want(WATCHTOWER_BASTION, false, 2), new Want(COMMAND_TENT, false, 1), new Want(COOKHOUSE, false, 1),
         new Want(WITCH_HUT, false, 1), new Want(SUPPLY_DEPOT, false, 1), new Want(LATRINE_PIT, false, 1)),
      // (About three times the buildings it had, the 39th list's 1k.7, the user 2026-11-14 "atleast 3 times of currrent
      // (barracks, archery range, ravager stables, etc." and 2026-11-15 "use [Gemini's], it doesnt have to be barracks
      // exactly": 9 before, all the small forms.)
      Tier.OUTPOST, List.of(new Want(BARRACKS, false, 3), new Want(JAIL, false, 1), new Want(ARCHERY_RANGE, false, 2),
         new Want(COOKHOUSE, false, 2), new Want(FORGE_ARMOURY, false, 2), new Want(RAVAGER_STABLES, false, 1),
         new Want(ANIMAL_PENS, false, 2), new Want(SUPPLY_DEPOT, false, 2), new Want(BANNER_WORKSHOP, false, 1),
         new Want(TOTEM_SHRINE, false, 1), new Want(FIGHTING_PIT, false, 1), new Want(SIEGE_WORKSHOP, false, 1),
         new Want(COMMAND_TENT, false, 1), new Want(WATCHTOWER_BASTION, false, 2), new Want(WELL, false, 2),
         new Want(LATRINE_PIT, false, 2), new Want(MIDDEN, false, 1), new Want(TROUGH, false, 1)),
      Tier.WAR_CAMP, List.of(new Want(BARRACKS, false, 1), new Want(FORGE_ARMOURY, false, 1), new Want(SIEGE_WORKSHOP, true, 1),
         new Want(ARCHERY_RANGE, true, 1), new Want(RAVAGER_STABLES, false, 1), new Want(ANIMAL_PENS, true, 1),
         new Want(COOKHOUSE, true, 1), new Want(FIGHTING_PIT, false, 1), new Want(SUPPLY_DEPOT, true, 1),
         new Want(BANNER_WORKSHOP, false, 1), new Want(TOTEM_SHRINE, false, 1), new Want(JAIL, false, 1),
         new Want(WELL, false, 1), new Want(LATRINE_PIT, false, 1), new Want(MIDDEN, false, 1), new Want(TROUGH, false, 1)),
      // (One barracks more in a fortress and in a citadel outside its fort since the 2026-11-19 list's 1m.35, the user's pick
      // "Half; houses + 1 barracks": in place of tents.)
      Tier.FORTRESS, List.of(new Want(BARRACKS, true, 1), new Want(BARRACKS, false, 1), new Want(FORGE_ARMOURY, true, 1), new Want(JAIL, true, 1),
         new Want(TREASURY, false, 1), new Want(EVOKER_TOWER, false, 1), new Want(RAVAGER_STABLES, true, 1),
         new Want(SIEGE_WORKSHOP, false, 1), new Want(ARCHERY_RANGE, false, 1), new Want(COOKHOUSE, false, 1),
         new Want(SUPPLY_DEPOT, false, 1), new Want(TROPHY_HALL, false, 1), new Want(BANNER_WORKSHOP, false, 1),
         new Want(FIGHTING_PIT, false, 1), new Want(TOTEM_SHRINE, false, 1), new Want(WITCH_HUT, false, 1),
         new Want(CAPTAIN_HOUSE, false, 2), new Want(WATCHTOWER, false, 1),
         new Want(WELL, false, 1), new Want(LATRINE_PIT, false, 1), new Want(MIDDEN, false, 1), new Want(TROUGH, false, 2)),
      // (The citadel's barracks, jail, treasury and forge stand inside its fort: citadelFort.)
      // (Half the buildings since the 39th list's 1k.4, the user's "citadels half the size", "half the amount of structure
      // or half the area": 25 wanted round the fort before, the doubles single and the small yards (banner workshop,
      // fighting pit, totem shrine, witch hut, watchtower, latrine, midden, well, trough) and the supply depot left to the fortresses and camps.)
      Tier.CITADEL, List.of(new Want(EVOKER_TOWER, true, 1), new Want(ILLUSIONERS_SANCTUM, true, 1), new Want(TROPHY_HALL, true, 1),
         new Want(RAVAGER_STABLES, true, 1), new Want(SIEGE_WORKSHOP, true, 1), new Want(ARCHERY_RANGE, true, 1),
         new Want(COOKHOUSE, true, 1), new Want(CAPTAIN_MANSION, true, 1), new Want(CAPTAIN_HOUSE, true, 1), new Want(BARRACKS, false, 1)));

   /** What stands inside the citadel's fort round its keep, the warlord's fort (large). */
   public static final List<Want> CITADEL_FORT_INSIDE = List.of(new Want(BARRACKS, true, 1), new Want(JAIL, true, 1),
      new Want(TREASURY, true, 1), new Want(FORGE_ARMOURY, true, 1));

   private PillagerKinds() {
   }

   /** The buildings a pillagers' site wants (none for coves: pirates keep their own pieces, and Gemini's pirate buildings). */
   public static List<Want> wants(Tier tier) {
      return WANTS.getOrDefault(tier, List.of());
   }

   /**
    * The kinds the planner places somewhere, each once (`/s2 pillagers` names them): every site's wants and centre, the
    * citadel's warlord's fort and what its fort holds.
    */
   public static List<Kind> placed() {
      java.util.Set<Kind> out = new java.util.LinkedHashSet<>();
      for (Tier tier : Tier.values()) {
         for (Want w : wants(tier)) {
            out.add(w.kind());
         }

         if (centre(tier) != null) {
            out.add(centre(tier).kind());
         }
      }

      out.add(WARLORDS_FORT);
      for (Want w : CITADEL_FORT_INSIDE) {
         out.add(w.kind());
      }

      return List.copyOf(out);
   }

   /**
    * A pillagers' site's walls (citadel_4): the citadel a palisade on the town wall's line round a stone fort (1g.1), the
    * fortress the town wall,
    * war camps and outposts the palisade, the rest none.
    */
   public static Walls walls(Tier tier) {
      return switch (tier) {
         case CITADEL -> Walls.TOWN_WALL_AND_PALISADE;
         case FORTRESS -> Walls.TOWN_WALL;
         case WAR_CAMP, OUTPOST -> Walls.PALISADE;
         default -> Walls.NONE;
      };
   }

   /**
    * The site's centre (pillager_kinds): a war camp's big command tent, a fortress's captain's mansion; null for the
    * others (their own: a scout camp's fire, an outpost's vanilla watchtower, the citadel's fort).
    */
   public static Want centre(Tier tier) {
      return switch (tier) {
         case WAR_CAMP -> new Want(COMMAND_TENT, true, 1);
         case FORTRESS -> new Want(CAPTAIN_MANSION, true, 1);
         default -> null;
      };
   }

   /** Whether a kind is one of the public works (1a.23), placed where room is left: never a reason to plan a site anew. */
   public static boolean work(Kind kind) {
      return kind == WELL || kind == LATRINE_PIT || kind == MIDDEN || kind == TROUGH;
   }

   /**
    * Whether a lot's building stands by the fighting pit (the user's picks for 1a.3, "Supply depot or cookhouse", "A
    * well and trough": the supply depot, the well and a trough beside it, as the tents and campfires round it).
    */
   public static boolean byPit(String landmark) {
      return landmark != null && (landmark.startsWith("pillager_" + SUPPLY_DEPOT.id() + "_") || landmark.startsWith("pillager_" + WELL.id() + "_")
         || landmark.startsWith("pillager_" + TROUGH.id() + "_"));
   }

   /** Whether a lot's landmark name is one of the public works' ("pillager_well_small"). */
   public static boolean work(String landmark) {
      return landmark != null && (landmark.startsWith("pillager_" + WELL.id() + "_") || landmark.startsWith("pillager_" + LATRINE_PIT.id() + "_")
         || landmark.startsWith("pillager_" + MIDDEN.id() + "_") || landmark.startsWith("pillager_" + TROUGH.id() + "_"));
   }

   /**
    * The landmark name a wanted building's lot carries ("pillager_jail_small"); the captain's house and mansion by
    * their ids.
    */
   public static String landmark(Want w) {
      return w.kind() == CAPTAIN_HOUSE || w.kind() == CAPTAIN_MANSION ? w.kind().id() : "pillager_" + w.kind().id() + (w.large() ? "_large" : "_small");
   }

   /** Whether a site has gers for its chiefs among its tents (war camps and up). */
   public static boolean gers(Tier tier) {
      return tier == Tier.WAR_CAMP || tier == Tier.FORTRESS || tier == Tier.CITADEL;
   }
}
