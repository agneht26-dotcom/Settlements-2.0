/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

/**
 * The villager tiers (PLAN §4.1): patches (wards) and the usual number of wall rings for the walled ones (V3-V6), the
 * fewest buildings a settlement of the tier may have (the planners grow or re-plan one that comes out smaller), and how
 * far its plan may reach from its site, fields and roadside houses included (the atlas keeps sites that far apart, and
 * the plan is cut there).
 */
public enum Tier {
   /** V1: a few farmsteads or houses on a road (village planner, no wards). */
   HAMLET("hamlet", 0, 0, 0, 6, 160.0, 300.0),
   /** V2: a village round a green, along a street or at a crossroads (village planner, no wards). */
   VILLAGE("village", 0, 0, 0, 25, 240.0, 800.0),
   MARKET_TOWN("market_town", 4, 8, 1, 100, 560.0, 2500.0),
   TOWN("town", 8, 14, 1, 200, 720.0, 5000.0),
   CITY("city", 14, 26, 2, 500, 900.0, 10000.0),
   CAPITAL("capital", 26, 50, 3, 1000, 1100.0, 16000.0),
   /*
    * The pillagers' sites reach as far as the villagers' settlement whose plan they reuse (planAs; the redesign,
    * docs/PILLAGERS-REDESIGN.md, the user's picks citadel_2 and citadel_3 of 2026-11-03: "the biggest pillager settlement
    * should be the size of a vilager town and the smallest one should be almost the size of a village settlement").
    */
   /** P1, the pillagers' scout camp (M8; docs/PILLAGERS-REDESIGN.md): a hamlet's row of tents, a tower (PillagerPlanner). */
   SCOUT_CAMP("scout_camp", 0, 0, 0, 3, 160.0, 0.0, true),
   /** P2, an outpost: a village's plan, the vanilla watchtower on its green, tents, a palisade (PillagerPlanner). */
   OUTPOST("outpost", 0, 0, 0, 5, 240.0, 0.0, true),
   /** P3, a war camp: a big village's plan, the chiefs' gers, Gemini's buildings, a palisade (PillagerPlanner). */
   WAR_CAMP("war_camp", 0, 0, 0, 20, 300.0, 0.0, true),
   /** P4, a fortress: a walled market town's plan, Gemini's buildings, its camp outside (PillagerPlanner). */
   FORTRESS("fortress", 0, 0, 0, 10, 560.0, 0.0, true),
   /** P5, a warlord's citadel: a walled town's plan, its stone fort, an outer palisade (PillagerPlanner). */
   CITADEL("citadel", 0, 0, 0, 10, 720.0, 0.0, true),
   /** P-11, a bandits' hideout in the woods: a hamlet's row, tents round a fire, a stash buried near (PillagerPlanner). */
   HIDEOUT("hideout", 0, 0, 0, 3, 160.0, 0.0, true),
   /** P-12, a pirates' cove on a sea coast: a beached hull, shacks on stilts, a stash (CampPlanner's shore, PillagerPlanner). */
   COVE("cove", 0, 0, 0, 2, 160.0, 0.0, true);

   public final String id;
   public final int minPatches;
   public final int maxPatches;
   public final int rings;
   /** The fewest buildings (houses, landmarks, barns and sheds, farmsteads and mills round it). */
   public final int minBuildings;
   /** How far the plan may reach from the site (blocks): nothing is built farther out. */
   public final double reach;
   /** Ponds and lakes up to this many square blocks near the settlement are filled in, not planned round. */
   public final double pondArea;
   /** A pillagers' site (M8), not the villagers' (bandits' hideouts and pirates' coves too: hostile camps). */
   public final boolean pillager;

   /**
    * The kind's name as players read it: "pillager" before each pillagers' kind (the user, 2026-10-29, 0y.5: "add pillager
    * before any pillager settlement name, example, hideout should be called pillager hideout"); the id stays the command's word.
    */
   public String label() {
      // (The fortress and the citadel renamed as players read them, the user's pick of 2026-10-31, "Stronghold /
      // warlord's keep"; their ids, the command words and saved data, stay.)
      String name = this == FORTRESS ? "stronghold" : this == CITADEL ? "warlord's keep" : this.id.replace('_', ' ');
      return (this.pillager ? "pillager " : "") + name;
   }

   Tier(String id, int minPatches, int maxPatches, int rings, int minBuildings, double reach, double pondArea) {
      this(id, minPatches, maxPatches, rings, minBuildings, reach, pondArea, false);
   }

   Tier(String id, int minPatches, int maxPatches, int rings, int minBuildings, double reach, double pondArea, boolean pillager) {
      this.id = id;
      this.minPatches = minPatches;
      this.maxPatches = maxPatches;
      this.rings = rings;
      this.minBuildings = minBuildings;
      this.reach = reach;
      this.pondArea = pondArea;
      this.pillager = pillager;
   }

   /**
    * How far its land (its fields) reaches from its middle, as a share of `reach`: villages and hamlets 30% further (the
    * user's 0y.35, "even more farms in villages and hamlets", the pick "Wider farm ring"); `reach` still spaces the sites.
    */
   public double landFactor() {
      return this == VILLAGE || this == HAMLET ? 1.3 : 1.0;
   }

   /** How far the planner may move the middle from the site (blocks): a fifth of the reach. */
   public double maxMove() {
      return this.reach * 0.2;
   }

   /**
    * The villagers' settlement whose plan a pillagers' site reuses (the user's pick "5 steps", citadel_3): scout camps,
    * hideouts and coves a hamlet's, outposts and war camps a village's (a war camp a big one), fortresses a market town's,
    * citadels a town's; a villagers' settlement its own.
    */
   public Tier planAs() {
      return switch (this) {
         case SCOUT_CAMP, HIDEOUT, COVE -> HAMLET;
         case OUTPOST, WAR_CAMP -> VILLAGE;
         case FORTRESS -> MARKET_TOWN;
         case CITADEL -> TOWN;
         default -> this;
      };
   }

   /** Planned as a walled city of wards (V3-V6), not by the village planner. */
   public boolean walled() {
      return this.minPatches > 0;
   }

   /**
    * The share of its reach a walled settlement's walls may stand from its site (1m.69, the user's pick of 2026-11-20
    * "Middle", `docs/picks/settlement-collisions-2026-11-20.json`): a market town's 347 blocks, a town's 446. 0.75 since
    * the user's pick of 2026-11-21, "Looser cap (75%)" (docs/picks/wall-cap-2026-11-21.json: at 0.62 cities on rivers and
    * scarps were squeezed onto them, core1120d's WallSpanTest, RoughLandTest, StreetClimbTest).
    */
   public static final double WALL_SHARE = 0.75;

   /**
    * How far a walled settlement's walls (its wards, their lots) may stand from its site (1m.69, the user's screenshot of
    * 2026-11-20, "missing walls and structures on a settlement": a market town grown 420 blocks long, past the land it
    * shared with a village, lost its ward's lots there and its east wall): WALL_SHARE of its reach, never less than the
    * land it always owns (its territory's core less the plan's margin). The planner grows its wards only inside it
    * (Model.Options.townKeep); the atlas keeps every lower settlement's land off it (Atlas.collide). 0 for a settlement
    * of the village planner.
    */
   public double wallReach() {
      if (!this.walled()) {
         return 0.0;
      }

      return Math.max(this.reach * WALL_SHARE, this.reach * this.landFactor() * com.settlements2.core.city.Territory.CORE
         - com.settlements2.core.city.CityPlan.CLIP_MARGIN);
   }

   public static Tier byId(String id) {
      for (Tier t : values()) {
         if (t.id.equals(id)) {
            return t;
         }
      }

      throw new IllegalArgumentException("Unknown tier " + id);
   }
}
