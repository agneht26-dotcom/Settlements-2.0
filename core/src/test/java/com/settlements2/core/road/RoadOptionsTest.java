/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.10 (the user's picks of 2026-11-13: "Each piece on/off", "Spacing", "Which get roads", "Road
 * widths"): the Roads settings, each passed to the planners as its own (never the world's, which the tests leave as it
 * is): the defaults are the roads as they were; saved and read back they are the same; each piece switched off leaves
 * none of it; lamps and milestones as far apart as set; a kind of settlement switched off gets no road; the widths are
 * the roads' widths; timber trestles off are stone bridges.
 */
class RoadOptionsTest {
   private static RoadOptions with(String text) {
      return RoadOptions.decode(RoadOptions.DEFAULT.encode() + ";" + text);
   }

   @Test
   void theSettingsAreSavedAndReadBackAndTheDefaultsAreTheRoadsAsTheyWere() {
      RoadOptions d = RoadOptions.DEFAULT;
      assertEquals(RoadClass.ROYAL.width, d.width(RoadClass.ROYAL));
      assertEquals(RoadClass.TRADE.width, d.width(RoadClass.TRADE));
      assertEquals(RoadClass.LANE.width, d.width(RoadClass.LANE));
      assertEquals(RoadClass.TRACK.width, d.width(RoadClass.TRACK));
      assertEquals(RoadClass.PILLAGER.width, d.width(RoadClass.PILLAGER));
      assertEquals(RoadFurniture.LAMP_APART, d.lampApart());
      assertEquals(RoadFurniture.ROYAL_MILE, d.royalMile());
      assertEquals(RoadFurniture.TRADE_MILE, d.tradeMile());
      assertEquals(Waystations.INN_APART, d.innApart());
      assertEquals(Waystations.CAMP_APART, d.campApart());
      // (The world's, untouched by any test: the defaults.)
      assertEquals(d, RoadOptions.world());
      assertEquals(RoadClass.ROYAL.width / 2.0, RoadChunk.half(RoadClass.ROYAL));

      RoadOptions o = with("lamps=false;hubs=false;lampApart=64;royalMile=1000;villages=false;pillagers=false;royalWidth=9;trackWidth=1;trestles=false");
      assertFalse(o.lamps());
      assertEquals(64, o.lampApart());
      assertEquals(9, o.width(RoadClass.ROYAL));
      assertEquals(1, o.width(RoadClass.TRACK));
      assertEquals(RoadClass.PILLAGER.width, o.width(RoadClass.PILLAGER), "a pillagers' track keeps its own width (1j.25; a hamlet's track 5 since 1k.18)");
      assertEquals(RoadClass.PILLAGER.width, d.width(RoadClass.PILLAGER));
      assertEquals(o, RoadOptions.decode(o.encode()), "read back as saved");
      // (A world saved before the settings, and settings an older Roads did not have: as the roads were.)
      assertEquals(d, RoadOptions.decode(""));
      assertEquals(d, RoadOptions.decode(null));
      RoadOptions part = RoadOptions.decode("lamps=false;nothing=3;lampApart=many");
      assertFalse(part.lamps());
      assertEquals(d.lampApart(), part.lampApart());
      assertEquals(d.milestones(), part.milestones());
      System.out.println("RoadOptionsTest: the defaults saved as " + d.encode());
   }

   @Test
   void eachPieceSwitchedOffLeavesNoneOfIt() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{200, 0}, {200, 1300}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{800, 150}, {800, 1}});
      RoadLine track = RoadMergeTest.line(RoadClass.PILLAGER, 64.0, new double[][]{{500, -400}, {500, -1}});
      List<RoadLine> roads = List.of(royal, trade, lane, track);

      int[] all = count(RoadFurniture.of(roads, RoadOptions.DEFAULT));
      assertEquals(RoadFurniture.of(roads), RoadFurniture.of(roads, RoadOptions.DEFAULT), "the world's, the defaults");
      assertTrue(all[0] > 0 && all[1] > 0 && all[2] > 0, "lamps, milestones and signposts with the defaults: " + java.util.Arrays.toString(all));
      int[] noLamps = count(RoadFurniture.of(roads, with("lamps=false")));
      int[] noMiles = count(RoadFurniture.of(roads, with("milestones=false")));
      int[] noPosts = count(RoadFurniture.of(roads, with("signposts=false")));
      assertEquals(0, noLamps[0], "no lamps");
      assertEquals(all[1], noLamps[1], "the milestones kept");
      assertEquals(0, noMiles[1], "no milestones");
      assertEquals(all[0], noMiles[0], "the lamps kept");
      assertEquals(0, noPosts[2], "no signposts");
      assertEquals(all[0], noPosts[0], "the lamps kept");
      assertEquals(0, count(RoadFurniture.of(roads, with("welcome=false")))[3], "no welcome boards");

      List<RoadHubs.Hub> hubs = RoadHubs.of(roads, RoadOptions.DEFAULT);
      assertFalse(hubs.isEmpty(), "a hub where the trade road joins the royal road");
      assertTrue(RoadHubs.of(roads, with("hubs=false")).isEmpty(), "no hubs");
      assertFalse(RoadSigns.beware(roads, RoadOptions.DEFAULT).isEmpty(), "a BEWARE sign on the pillagers' track");
      assertTrue(RoadSigns.beware(roads, with("beware=false")).isEmpty(), "no BEWARE signs");

      int edges = 0;
      int noEdges = 0;
      for (int cx = -2; cx <= 76; cx++) {
         for (int cz = -2; cz <= 82; cz++) {
            List<RoadLine> near = RoadChunk.near(roads, cx * 16, cz * 16, cx * 16 + 15, cz * 16 + 15);
            if (!near.isEmpty()) {
               edges += RoadEdges.in(near, cx, cz, RoadOptions.DEFAULT).size();
               noEdges += RoadEdges.in(near, cx, cz, with("edges=false")).size();
            }
         }
      }

      assertTrue(edges > 0, "hedges and fences with the defaults");
      assertEquals(0, noEdges, "no hedges and fences");

      List<Waystations.Site> inns = Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true, RoadOptions.DEFAULT);
      assertTrue(Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true, with("inns=false")).isEmpty(), "no inns");
      List<Waystations.Camp> camps = Waystations.camps(List.of(trade), RoadMergeTest.FLAT, box -> true, List.of(), RoadOptions.DEFAULT);
      assertTrue(Waystations.camps(List.of(trade), RoadMergeTest.FLAT, box -> true, List.of(), with("camps=false")).isEmpty(), "no camps");
      assertTrue(RoadFurniture.roadside(roads, List.of(), inns, camps, with("lamps=false")).isEmpty(), "no inns' and camps' lamps");
      System.out.println("RoadOptionsTest: with the defaults " + all[0] + " lamps, " + all[1] + " milestones, " + all[2] + " signposts, " + hubs.size() + " hubs, "
         + edges + " edge columns, " + inns.size() + " inns, " + camps.size() + " camps; switched off, none of each");
   }

   @Test
   void lampsMilestonesInnsAndCampsAsFarApartAsSet() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {2048, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 600}, {4096, 600}});
      List<RoadLine> roads = List.of(royal, trade);
      int[] near = count(RoadFurniture.of(roads, RoadOptions.DEFAULT));
      int[] far = count(RoadFurniture.of(roads, with("lampApart=64;royalMile=512;tradeMile=1024")));
      int[] close = count(RoadFurniture.of(roads, with("royalMile=128;tradeMile=256")));
      // (The royal road's own lamps, LAMP: the others, at its ends and bridges, stand where they stand.)
      double lamps = far[4] / (double)near[4];
      assertTrue(lamps > 0.15 && lamps < 0.35, "lamps 64 apart, about a quarter of 16 (1k.19): " + far[4] + " of " + near[4] + " (all lamps " + far[0] + " of " + near[0] + ")");
      double miles = far[1] / (double)near[1];
      assertTrue(miles > 0.35 && miles < 0.65, "milestones twice as far apart, about half: " + far[1] + " of " + near[1]);
      assertTrue(close[1] > near[1] * 1.6, "milestones half as far apart, about twice: " + close[1] + " of " + near[1]);

      RoadLine longRoyal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {6000, 0}});
      RoadLine longTrade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 900}, {9000, 900}});
      int inns = Waystations.of(List.of(longRoyal), RoadMergeTest.FLAT, box -> true, RoadOptions.DEFAULT).size();
      int fewInns = Waystations.of(List.of(longRoyal), RoadMergeTest.FLAT, box -> true, with("innApart=2000")).size();
      int camps = Waystations.camps(List.of(longTrade), RoadMergeTest.FLAT, box -> true, List.of(), RoadOptions.DEFAULT).size();
      int fewCamps = Waystations.camps(List.of(longTrade), RoadMergeTest.FLAT, box -> true, List.of(), with("campApart=3000")).size();
      assertTrue(inns >= 4 && fewInns >= 1 && fewInns < inns, "inns 2000 apart fewer than 1000: " + fewInns + " of " + inns);
      assertTrue(camps >= 4 && fewCamps >= 1 && fewCamps < camps, "camps 3000 apart fewer than 1500: " + fewCamps + " of " + camps);
      System.out.println("RoadOptionsTest: spacing: the royal road's lamps " + near[4] + " -> " + far[4] + " (all lamps " + near[0] + " -> " + far[0] + ")" + ", milestones " + near[1] + " -> " + far[1] + " (twice apart) and "
         + close[1] + " (half), inns " + inns + " -> " + fewInns + ", camps " + camps + " -> " + fewCamps);
   }

   @Test
   void theKindsSwitchedOffGetNoRoadsAndTrestlesOffAreStone() {
      SyntheticWorld land = new SyntheticWorld(7L);
      Atlas.Options ao = new Atlas.Options();
      // (2500: the pillagers' sites stand 1000 clear of the towns' lands since 1m.34, none in a 1024 square.)
      ao.half = 2500.0;
      Atlas atlas = Atlas.plan(land, 7L, ao);
      List<Network.Place> all = Network.places(atlas, RoadOptions.DEFAULT);
      assertEquals(Network.places(atlas), all, "the world's, the defaults");
      RoadOptions o = with("villages=false;pillagers=false");
      List<Network.Place> some = Network.places(atlas, o);
      int villages = 0;
      int pillagers = 0;
      for (Network.Place p : all) {
         villages += p.cls() == RoadClass.LANE ? 1 : 0;
         pillagers += p.cls() == RoadClass.PILLAGER ? 1 : 0;
      }

      assertTrue(villages > 0 && pillagers > 0, "villages and pillagers' sites in the atlas: " + villages + ", " + pillagers);
      List<Integer> kept = new ArrayList<>();
      for (Network.Place p : some) {
         assertTrue(p.cls() != RoadClass.LANE && p.cls() != RoadClass.PILLAGER, "no village nor pillagers' site: " + p);
         kept.add(p.site());
      }

      assertEquals(all.size() - villages - pillagers, some.size(), "the others kept");
      for (Network.Place p : all) {
         assertEquals(p.cls() != RoadClass.LANE && p.cls() != RoadClass.PILLAGER, kept.contains(p.site()), "kept as its kind is: " + p);
      }

      // (A lane over water 5 wide, its deck 4 over it: a trestle, or with them off stone.)
      assertTrue(RoadBridge.timber(RoadClass.LANE, 5, 4.0, true));
      assertFalse(RoadBridge.timber(RoadClass.LANE, 5, 4.0, false));
      assertTrue(RoadBridge.timber(RoadClass.LANE, 5, 4.0), "the world's, the defaults: trestles");
      System.out.println("RoadOptionsTest: places " + all.size() + ", with villages (" + villages + ") and pillagers' sites (" + pillagers + ") off " + some.size());
   }

   /** {lamps, milestones, signposts, welcome boards, the royal roads' own lamps}. */
   private static int[] count(List<RoadFurniture.Piece> pieces) {
      int[] n = new int[5];
      for (RoadFurniture.Piece p : pieces) {
         n[0] += p.kind().lamp() ? 1 : 0;
         n[1] += p.kind() == RoadFurniture.Kind.MILESTONE ? 1 : 0;
         n[2] += p.kind() == RoadFurniture.Kind.SIGNPOST ? 1 : 0;
         n[3] += p.kind() == RoadFurniture.Kind.WELCOME ? 1 : 0;
         n[4] += p.kind() == RoadFurniture.Kind.LAMP ? 1 : 0;
      }

      return n;
   }
}
