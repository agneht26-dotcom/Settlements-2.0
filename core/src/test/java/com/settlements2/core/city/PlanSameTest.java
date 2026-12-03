/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.world.PlanCache;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The CPU planning pass (the user's pick of 2026-11-25: "Faster site search" Geo.QUICK, "Faster citadel room"
 * Model.ROOM_FAST): every settlement is planned exactly as before. Each one planned twice, quick tests off and on (its
 * own plans, PlanCache.OWN), every number of its plan compared bit for bit; the planning time of each way summed.
 */
class PlanSameTest {
   @Test
   void samePlans() {
      String[][] towns = {{"village", "PLAINS", "1"}, {"market_town", "HILLS", "2"}, {"town", "PLAINS", "1"}, {"town", "HILLS", "3"},
         {"city", "PLAINS", "2"}, {"city", "HILLS", "1"}, {"capital", "PLAINS", "1"}};
      long[] nanos = new long[2];
      List<String> lines = new ArrayList<>();
      PlanCache.OWN.set(true);
      try {
         int k = 0;
         for (String[] t : towns) {
            long[] print = new long[2];
            // (The order alternates, so neither way always runs on a warmer JIT.)
            for (int pass = 0; pass < 2; pass++) {
               boolean quick = (pass + k) % 2 == 1;
               Geo.QUICK.set(quick);
               Model.ROOM_FAST.set(quick);
               SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(t[1]), Integer.parseInt(t[2]), 1000.0);
               long t0 = System.nanoTime();
               CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(t[0]), Integer.parseInt(t[2])).blocks();
               nanos[quick ? 1 : 0] += System.nanoTime() - t0;
               print[quick ? 1 : 0] = fingerprint(plan);
            }

            lines.add(t[0] + " " + t[1] + " " + t[2] + ": " + (print[0] == print[1] ? "same" : "DIFFERENT"));
            assertEquals(print[0], print[1], t[0] + " " + t[1] + " seed " + t[2] + " planned differently with the quick tests");
            k++;
         }
      } finally {
         Geo.QUICK.remove();
         Model.ROOM_FAST.remove();
         PlanCache.OWN.remove();
      }

      System.out.println("PlanSameTest: " + lines + "; planning " + nanos[0] / 1_000_000 + " ms the old way, " + nanos[1] / 1_000_000 + " ms quick");
   }

   /** Every number, string and flag of a plan, in order, hashed (doubles by their bits). */
   static long fingerprint(Object o) {
      long[] h = {0xcbf29ce484222325L};
      walk(o, h);
      return h[0];
   }

   private static void mix(long[] h, long v) {
      h[0] = (h[0] ^ v) * 0x100000001b3L;
   }

   private static void walk(Object o, long[] h) {
      if (o == null) {
         mix(h, 7L);
      } else if (o instanceof double[] a) {
         mix(h, a.length);
         for (double d : a) {
            mix(h, Double.doubleToLongBits(d));
         }
      } else if (o instanceof List<?> list) {
         mix(h, list.size());
         for (Object e : list) {
            walk(e, h);
         }
      } else if (o instanceof Double d) {
         mix(h, Double.doubleToLongBits(d));
      } else if (o.getClass().isRecord()) {
         try {
            for (RecordComponent c : o.getClass().getRecordComponents()) {
               walk(c.getAccessor().invoke(o), h);
            }
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      } else {
         mix(h, o.toString().hashCode());
      }
   }
}
