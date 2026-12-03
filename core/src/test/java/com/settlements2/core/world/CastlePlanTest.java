/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Castles v2 B2: the redrawn plans read back as the builder will read them: every room counted as on the page, the
 * world's axes the right way round (the gate south, the keep north), no block in two rooms, the ranges' cross walls square
 * to the world (the user's pick), each door on both its rooms.
 */
class CastlePlanTest {
   @Test
   void capital() {
      CastlePlan p = CastlePlan.load("capital");
      check(p, 96, Set.of("out", "ward", "arcade", "court", "garden", "terrace", "terrace-r", "terrace2", "terrace2-r", "balcony"));
      assertTrue(p.by.get("igate").centre()[1] > 0 && p.by.get("gate").centre()[1] > p.by.get("igate").centre()[1], "the gates lie south (+z)");
      assertTrue(p.by.get("chapel").centre()[1] < 0, "the chapel's range lies north (-z)");
      assertTrue(p.by.get("throne").centre()[0] > p.by.get("hall").centre()[0], "the throne hall lies east of the great hall");
      assertEquals(12, p.by.get("hall").h(), "the state floor is 12 high");
      assertEquals(20, p.by.get("keep-K").y0(), "the keep tower rises from the palace block's roof");
   }

   @Test
   void city() {
      CastlePlan p = CastlePlan.load("city");
      check(p, 85, Set.of("out", "arcade", "court", "garden", "terrace", "terrace-r", "terrace2", "terrace2-r"));
      assertTrue(p.by.get("gate").centre()[1] > 0, "the gate lies south (+z)");
      assertTrue(p.by.get("keep-G").centre()[1] < p.by.get("stairhall").centre()[1], "the keep stands north (-z) of the state stair, in the palace block");
      assertTrue(p.by.get("throne").centre()[0] > p.by.get("hall").centre()[0], "the throne hall lies east of the great hall");
      assertEquals(12, p.by.get("hall").h(), "the state floor is 12 high");
      assertEquals(20, p.by.get("keep-K").y0(), "the keep tower rises from the palace block's roof, the third floor");
   }

   static void check(CastlePlan p, int counted, Set<String> graph) {
      assertEquals(counted, p.counted, p.key + ": rooms as the page counts them");
      assertEquals(counted, p.rooms.stream().filter(CastlePlan.Room::counted).count(), p.key + ": counted rooms");
      Set<String> g = new TreeSet<>();
      for (CastlePlan.Room r : p.rooms) {
         if (r.graph()) {
            g.add(r.id());
         }
      }
      assertEquals(new TreeSet<>(graph), g, p.key + ": the rooms with no shape of their own");

      StringBuilder faults = new StringBuilder();
      // every built room has ground to stand on; no block in two rooms whose heights meet
      Map<String, Map<Long, String>> taken = new HashMap<>();
      for (CastlePlan.Room r : p.rooms) {
         if (!r.built()) {
            continue;
         }
         List<int[]> bl = r.blocks();
         if (bl.size() < 4) {
            faults.append(r.id()).append(" only ").append(bl.size()).append(" blocks; ");
         }
         for (int[] b : bl) {
            for (int y = r.y0(); y < r.y0() + r.h(); y++) {
               long at = ((long)b[0] << 40) ^ ((long)(b[1] & 0xfffff) << 20) ^ (y & 0xfffff);
               String was = taken.computeIfAbsent("", x -> new HashMap<>()).putIfAbsent(at, r.id());
               if (was != null && !was.equals(r.id())) {
                  faults.append(was).append("/").append(r.id()).append(" share ").append(b[0]).append(",").append(y).append(",").append(b[1]).append("; ");
                  break;
               }
            }
         }
      }

      // the ranges' cross walls square to the world: every edge of a range room not along its side runs along x or z
      for (CastlePlan.Room r : p.rooms) {
         if (r.ring() == null || r.poly() == null || r.k() < 0) {
            continue;
         }
         CastlePlan.Ring ring = p.rings.stream().filter(q -> q.tag().equals(r.ring())).findFirst().orElseThrow();
         double[] a = ring.face()[r.k() % ring.n()];
         double[] b = ring.face()[(r.k() + 1) % ring.n()];
         double sx = b[0] - a[0];
         double sz = b[1] - a[1];
         double sl = Math.hypot(sx, sz);
         for (int i = 0; i < r.poly().length; i++) {
            double[] u = r.poly()[i];
            double[] v = r.poly()[(i + 1) % r.poly().length];
            double ex = v[0] - u[0];
            double ez = v[1] - u[1];
            double el = Math.hypot(ex, ez);
            if (el < 1.0e-6 || Math.abs(ex * sz - ez * sx) / (el * sl) < 1.0e-3) {
               continue;
            }
            if (Math.abs(ex) > 0.01 && Math.abs(ez) > 0.01) {
               faults.append(r.id()).append(" a slanted cross wall; ");
               break;
            }
         }
      }

      // each door's spot on the outline (or inside) of both its rooms, where they have a shape
      for (CastlePlan.Door d : p.doors) {
         if (d.pt() == null) {
            continue;
         }
         for (String id : new String[]{d.a(), d.b()}) {
            CastlePlan.Room r = p.by.get(id);
            if (r.graph()) {
               continue;
            }
            double off = distance(r, d.pt());
            if (off > 1.0) {
               faults.append("door ").append(d.a()).append("-").append(d.b()).append(" ").append(Math.round(off)).append(" off ").append(id).append("; ");
            }
         }
      }
      assertTrue(faults.isEmpty(), p.key + ": " + faults);
   }

   /** How far a point lies outside a room (0 inside). */
   static double distance(CastlePlan.Room r, double[] pt) {
      if (r.circle() != null) {
         return Math.max(0.0, Math.hypot(pt[0] - r.circle()[0], pt[1] - r.circle()[1]) - r.circle()[2]);
      }
      if (CastlePlan.inside(r.poly(), pt[0], pt[1])) {
         return 0.0;
      }
      double best = Double.MAX_VALUE;
      for (int i = 0; i < r.poly().length; i++) {
         double[] u = r.poly()[i];
         double[] v = r.poly()[(i + 1) % r.poly().length];
         double ex = v[0] - u[0];
         double ez = v[1] - u[1];
         double t = Math.max(0.0, Math.min(1.0, ((pt[0] - u[0]) * ex + (pt[1] - u[1]) * ez) / (ex * ex + ez * ez)));
         best = Math.min(best, Math.hypot(pt[0] - u[0] - t * ex, pt[1] - u[1] - t * ez));
      }
      return best;
   }
}
