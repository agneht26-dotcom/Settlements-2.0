/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * M5's vanilla decorations (docs/DECOR.md, the user's picks of 2026-10-15, HANDOFF §3 item 0r): D-5's rugs round the
 * tables, candles on a chest or barrel beside the beds ("Keep tables, candle elsewhere"), flower pots under windows;
 * D-1's paintings; D-2's goods in frames and the armourers' stands; D-3's arms in the towers' guard rooms; D-4's
 * hunters' heads. Each stands where it can: a candle on a chest or barrel, a rug on a floor and nothing else in its
 * block, a painting's or frame's block empty. A town and a city.
 */
class DecorTest {
   @Test
   void roomsDecorated() {
      int rugs = 0;
      int candles = 0;
      int pots = 0;
      int heads = 0;
      int beds = 0;
      int paintings = 0;
      int frames = 0;
      int stands = 0;
      int badCandle = 0;
      int badRug = 0;
      int badThing = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, List<ChunkWork.Block>> at = new HashMap<>();
         List<ChunkWork.Thing> things = new ArrayList<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Block k : work.blocks) {
                  at.computeIfAbsent(GateStepTest.key(k.x(), k.y(), k.z()), q -> new ArrayList<>()).add(k);
               }

               for (ChunkWork.Thing t : work.things) {
                  assertTrue(Math.floorDiv(t.x(), 16) == cx && Math.floorDiv(t.z(), 16) == cz, "a decoration in its own chunk");
               }

               things.addAll(work.things);
            }
         }

         for (List<ChunkWork.Block> here : at.values()) {
            ChunkWork.Block k = here.get(here.size() - 1);
            List<ChunkWork.Block> under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
            Material below = under == null ? null : under.get(under.size() - 1).material();
            switch (k.material()) {
               case CARPET -> {
                  rugs++;
                  // (Or the squares of the solar's chess table, S4e4: black and white carpet on its top; or a castle's great
                  // bed's quilt on its wool mattress, P12 PN-14.)
                  // (Or dust, 0y.38: light grey on an attic's or a cellar's floor, whatever that floor is.)
                  boolean dust = k.facing() == Houses.DUST[0] && below != null && below != Material.AIR;
                  badRug += below == Material.HOUSE_FLOOR && here.size() == 1 || below == Material.TABLE_TOP || below == Material.TENT_CLOTH || dust ? 0 : 1;
               }
               case CANDLE -> {
                  candles++;
                  // (Or on an altar of stone: the castles' chapels; and in a castle's rooms (step D) on a treasury chest, the
                  // throne's dais, the chapel's altar and the library's and council's desks.)
                  badCandle += below == Material.CHEST || below == Material.BARREL || below == Material.WALL || below == Material.LOOT_CHEST
                     || below == Material.STEP || below == Material.MARKER_LANDMARK || below == Material.TABLE ? 0 : 1;
               }
               case FLOWER_POT -> pots++;
               case WALL_HEAD -> heads++;
               case BED_HEAD -> beds++;
               default -> {
               }
            }
         }

         for (ChunkWork.Thing t : things) {
            paintings += t.kind() == ChunkWork.Thing.PAINTING ? 1 : 0;
            frames += t.kind() == ChunkWork.Thing.FRAME ? 1 : 0;
            stands += t.kind() == ChunkWork.Thing.STAND ? 1 : 0;
            // Its own block empty (a stand's and the one over it).
            boolean busy = at.containsKey(GateStepTest.key(t.x(), t.y(), t.z()))
               || t.kind() == ChunkWork.Thing.STAND && at.containsKey(GateStepTest.key(t.x(), t.y() + 1, t.z()));
            badThing += busy ? 1 : 0;
         }
      }

      System.out.println("DecorTest: rugs " + rugs + " (" + badRug + " not on a bare floor), candles " + candles + " for " + beds + " beds (" + badCandle
         + " not on a chest or barrel), flower pots " + pots + ", heads " + heads + "; paintings " + paintings + ", frames " + frames + ", stands " + stands
         + " (" + badThing + " in a filled block)");
      assertTrue(badRug == 0, badRug + " rugs not on a bare floor");
      assertTrue(badCandle == 0, badCandle + " candles not on a chest or barrel");
      assertTrue(badThing == 0, badThing + " paintings, frames or stands in a filled block");
      assertTrue(candles >= beds * 0.5, candles + " candles for " + beds + " beds");
      assertTrue(rugs > 0 && pots > 0 && paintings > 0 && frames > 0 && stands > 0, "every kind of decoration");
   }
}
