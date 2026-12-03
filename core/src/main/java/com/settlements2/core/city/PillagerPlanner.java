/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.Fast;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.StageRandom;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.village.VillagePlan;
import com.settlements2.core.city.village.VillagePlanner;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.world.Shapes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pillagers' sites since the redesign (docs/PILLAGERS-REDESIGN.md; the user's picks of 2026-11-03): laid out as the
 * villagers' settlement each reuses the plan of (the pick "5 steps", Tier.planAs), with tents in place of the houses
 * and Gemini's buildings in place of the landmarks (the pick "Tents + Gemini", PillagerKinds). Its plots are a camp's
 * (ward "camp": Camps builds the tents and the outpost's tower); its buildings keep their landmark lots. So far the
 * scout camp (a hamlet's row), the outpost (a village's plan round a green, the vanilla watchtower on it, P-4), the war
 * camp (a big village's), the fortress (a market town's, walled, the captain's mansion in its middle) and the citadel
 * (a town's, walled, its stone fort by the market square); the hideout and the cove follow.
 */
public final class PillagerPlanner {
   private PillagerPlanner() {
   }

   /** How many of a war camp's or bigger site's tents nearest its middle are its chiefs' gers. */
   static final int CHIEFS = 3;

   /** An outline with its first point again at its end, its edges a polyline. */
   private static List<double[]> closed(List<double[]> outline) {
      List<double[]> c = new ArrayList<>(outline);
      c.add(outline.get(0));
      return c;
   }

   /** Whether two boxes {x0, z0, x1, z1} overlap (more than touch). */
   private static boolean overlap(double[] a, double[] b) {
      return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
   }

   private static double distance(double[] box, double[] p) {
      return Fast.hypot((box[0] + box[2]) / 2.0 - p[0], (box[1] + box[3]) / 2.0 - p[1]);
   }

   /**
    * How wide (blocks across its walls) a fortress may grow for room for its buildings (docs/PILLAGERS-REDESIGN.md: a
    * fortress 250-350 across, a citadel about 400: its 150 fort by the market square fits from about 400, in lumpy walls
    * 450 or more; its 225 fort since 1a.36 from about 600, so up to 750).
    */
   static final double FORTRESS_WIDE = 350.0;
   static final double CITADEL_WIDE = 750.0;

   /**
    * How far out of its town wall's line the citadel's outer palisade runs (citadel_4: "citadel get town wall and
    * palisades as outer ring"): round the camp between them (campOutside; the user's pick of 2026-11-04, "About 40
    * blocks"; it was 12, inside the 14 a road runs straight out of a town gate).
    */
   static final double OUTER_PALISADE = 40.0;

   /**
    * The camp outside a fortress's or citadel's town wall (campOutside): every piece CAMP_OFF_WALL clear of the wall's
    * line (its towers), all of it
    * within CAMP_BAND (inside the citadel's outer palisade, where outerPalisade needs no lobe), its ground rising at most
    * CAMP_RISE, its lot CAMP_GAP clear of the others; the tents tried on rings CAMP_RINGS apart, a spot every CAMP_STEP.
    */
   static final double CAMP_RINGS = 2.0;
   static final double CAMP_STEP = 3.0;
   static final double CAMP_OFF_WALL = 8.0;
   static final double CAMP_BAND = OUTER_PALISADE - 3.0;
   static final double CAMP_RISE = 4.0;
   static final double CAMP_GAP = 0.25;

   /**
    * The buildings that stand in the camp outside the town wall, not inside (the user's pick of 2026-11-04); the latrine
    * pits, middens and troughs with them (1a.23: the troughs by the stables, the filth outside the walls).
    */
   static final Set<PillagerKinds.Kind> CAMP_KINDS = Set.of(PillagerKinds.COOKHOUSE, PillagerKinds.RAVAGER_STABLES, PillagerKinds.LATRINE_PIT,
      PillagerKinds.MIDDEN, PillagerKinds.TROUGH);
   /** The outer palisade straight along the world's axes this far either side of each gate (as a village's). */
   static final double OUTER_GATE_STRAIGHT = 12.0;

   /**
    * A pillagers' site of the tier: a fortress or a citadel on a villagers' town's plan (`cities`), the smaller ones on a
    * village's.
    */
   public static CityPlan plan(TerrainSource land, double x, double z, Tier tier, long seed, CityPlanner cities) {
      return cornerTowers(tier == Tier.FORTRESS || tier == Tier.CITADEL ? walled(land, x, z, tier, seed, cities) : plan(land, x, z, tier, seed));
   }

   /**
    * A wall's corner turning at least this much (degrees) gets a tower inside it (1a.40, the user's pick "45 degrees or
    * more"; 55 since LIST-34's 1f.30, the user: "i want less towers basicaly").
    */
   static final double CORNER_TURN = 55.0;
   /** How far in along its corner's bisector a corner tower's middle is looked for, from and to (blocks). */
   static final int CORNER_NEAR = 8;
   static final int CORNER_FAR = 30;
   /** A corner tower's lot keeps so far off every street, lane and road (blocks either side of its line). */
   static final double CORNER_WAY = 3.0;

   /**
    * The user's 29th list, 1a.40: "put pillager tower structures inside the walls everytime theres a sharp corner in the
    * wall", picked "Turns of 45 degrees or more": at each corner of the site's town wall or palisade turning CORNER_TURN
    * or more, Gemini's plain tower (the watchtower bastion, small) on the nearest spot in along the corner's bisector
    * whose lot stands inside the wall, PIT_OFF_WALL off it, clear of every way and of every plot but open yards and
    * plain tents (those it takes the place of, the rest of their lots left open yard: the sites fill their corners with
    * them; a spot needing none taken first);
    * its front toward the site's middle. A corner with no such spot gets none. (The citadel's fort ring is left alone:
    * its square's corners are its own.)
    */
   static CityPlan cornerTowers(CityPlan plan) {
      PillagerKinds.Want tower = new PillagerKinds.Want(PillagerKinds.WATCHTOWER_BASTION, false, 1);
      int wide = tower.kind().front(false) + (int)com.settlements2.core.world.Prebuilt.SPARE;
      int deep = tower.kind().depth(false) + (int)com.settlements2.core.world.Prebuilt.SPARE;
      List<CityPlan.Plot> plots = new ArrayList<>(plan.plots());
      List<List<double[]>> ways = new ArrayList<>(plan.streets());
      ways.addAll(plan.roads());
      ways.addAll(plan.lanes());
      int added = 0;
      for (CityPlan.Wall w : plan.walls()) {
         if (!"outer".equals(w.kind()) && !"palisade".equals(w.kind()) || w.line() == null || w.line().size() < 3) {
            continue;
         }

         List<double[]> ring = new ArrayList<>(w.line());
         if (ring.size() > 3 && Fast.hypot(ring.get(0)[0] - ring.get(ring.size() - 1)[0], ring.get(0)[1] - ring.get(ring.size() - 1)[1]) < 1e-6) {
            ring.remove(ring.size() - 1);
         }

         int n = ring.size();
         for (int i = 0; i < n; i++) {
            double[] v = ring.get(i);
            double[] a = ring.get((i + n - 1) % n);
            double[] b = ring.get((i + 1) % n);
            double ax = a[0] - v[0];
            double az = a[1] - v[1];
            double bx = b[0] - v[0];
            double bz = b[1] - v[1];
            double la = Fast.hypot(ax, az);
            double lb = Fast.hypot(bx, bz);
            if (la < 1e-6 || lb < 1e-6) {
               continue;
            }

            // (The turn: 180 less the angle between the two runs from the corner.)
            double inner = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, (ax * bx + az * bz) / (la * lb)))));
            if (180.0 - inner < CORNER_TURN) {
               continue;
            }

            double ux = ax / la + bx / lb;
            double uz = az / la + bz / lb;
            double lu = Fast.hypot(ux, uz);
            if (lu < 1e-6) {
               continue;
            }

            ux /= lu;
            uz /= lu;
            if (!Shapes.inside(ring, v[0] + ux * 4.0, v[1] + uz * 4.0)) {
               ux = -ux;
               uz = -uz;
            }

            boolean placed = false;
            for (int pass = 0; pass < 2 && !placed; pass++) {
               placed = cornerTower(plan, ring, v, ux, uz, wide, deep, tower, plots, ways, pass == 1);
            }

            added += placed ? 1 : 0;
         }
      }

      return added == 0 ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /**
    * Lays one corner tower in along the corner `v`'s inward bisector {ux, uz} (see cornerTowers), on the nearest spot
    * from CORNER_NEAR out; `take` lets it take the place of yards and plain tents. Whether it found a spot.
    */
   private static boolean cornerTower(CityPlan plan, List<double[]> ring, double[] v, double ux, double uz, int wide, int deep, PillagerKinds.Want tower,
      List<CityPlan.Plot> plots, List<List<double[]>> ways, boolean take) {
      for (int d = CORNER_NEAR; d <= CORNER_FAR; d++) {
         int px = (int)Math.floor(v[0] + ux * d);
         int pz = (int)Math.floor(v[1] + uz * d);
         List<CityPlan.Plot> one = new ArrayList<>();
         CampPlanner.faced(one, "landmark", wide, deep, (int)Math.floor(plan.centreX()), (int)Math.floor(plan.centreZ()), px, pz);
         CityPlan.Plot t = one.get(0);
         boolean in = true;
         for (double[] c : t.outline()) {
            in &= Shapes.inside(ring, c[0], c[1]);
         }

         boolean off = in && offWalls(t.outline(), plan.walls());
         List<CityPlan.Plot> taken = off ? cornerTaken(t.outline(), plots, take) : null;
         boolean clear = taken != null;
         for (int k = 0; clear && k < ways.size(); k++) {
            clear = ways.get(k).size() < 2 || !crosses(t.outline(), ways.get(k), CORNER_WAY);
         }

         if (clear) {
            plots.removeAll(taken);
            plots.addAll(yardsLeft(taken, t.outline()));
            plots.add(new CityPlan.Plot("landmark", PillagerKinds.landmark(tower), null, 1, "camp", t.outline(), t.front(), "none", t.footprint(), List.of()));
            return true;
         }
      }

      return false;
   }

   /**
    * The plots a corner tower's lot would stand on, all to give way to it: open yards and plain tents when `take` (never
    * the first tent, the leader's: ChunkLayout.houses), none else; null when another plot is in the way.
    */
   private static List<CityPlan.Plot> cornerTaken(List<double[]> outline, List<CityPlan.Plot> plots, boolean take) {
      List<CityPlan.Plot> taken = new ArrayList<>();
      CityPlan.Plot first = null;
      for (CityPlan.Plot p : plots) {
         if ("tent".equals(p.use()) && first == null) {
            first = p;
         }

         if (p.outline() == null || p.outline().size() < 3 || free(outline, List.of(p))) {
            continue;
         }

         boolean plain = "yard".equals(p.use()) || "tent".equals(p.use()) && p.landmark() == null && p != first;
         if (!take || !plain) {
            return null;
         }

         taken.add(p);
      }

      return taken;
   }

   /** What is left of the lots a corner tower took (its lot cut out), as the camp's open yards (none under 4 blocks). */
   private static List<CityPlan.Plot> yardsLeft(List<CityPlan.Plot> taken, List<double[]> tower) {
      List<CityPlan.Plot> out = new ArrayList<>();
      org.locationtech.jts.geom.Geometry cut = jtsShape(tower).buffer(0);
      for (CityPlan.Plot p : taken) {
         org.locationtech.jts.geom.Geometry rest = jtsShape(p.outline()).buffer(0).difference(cut);
         List<org.locationtech.jts.geom.Polygon> pieces = new ArrayList<>();
         unholed(rest, pieces);
         for (org.locationtech.jts.geom.Polygon piece : pieces) {
            if (piece.getArea() >= 4.0) {
               org.locationtech.jts.geom.Coordinate[] c = piece.getExteriorRing().getCoordinates();
               List<double[]> line = new ArrayList<>();
               for (int k = 0; k < c.length - 1; k++) {
                  line.add(new double[]{c[k].x, c[k].y});
               }

               out.add(new CityPlan.Plot("yard", null, null, 1, "camp", line, null, null, null, List.of()));
            }
         }
      }

      return out;
   }

   /**
    * The polygons of `g`, each with a hole in it cut in two through the hole (a lot is its outer ring only): a tower
    * standing wholly inside a yard left the yard round it whole, its lot over the tower's, so no template fitted it,
    * PillagerClimateSweepTest's CITADEL HILLS 4 bastion at 64,238, 2026-11-29 (the user's pick "Fix both").
    */
   static void unholed(org.locationtech.jts.geom.Geometry g, List<org.locationtech.jts.geom.Polygon> out) {
      for (int i = 0; i < g.getNumGeometries(); i++) {
         if (!(g.getGeometryN(i) instanceof org.locationtech.jts.geom.Polygon piece) || piece.isEmpty()) {
            continue;
         }

         if (piece.getNumInteriorRing() == 0) {
            out.add(piece);
            continue;
         }

         org.locationtech.jts.geom.Envelope e = piece.getEnvelopeInternal();
         double x = piece.getInteriorRingN(0).getEnvelopeInternal().centre().x;
         org.locationtech.jts.geom.GeometryFactory f = piece.getFactory();
         unholed(piece.intersection(f.toGeometry(new org.locationtech.jts.geom.Envelope(e.getMinX() - 1.0, x, e.getMinY() - 1.0, e.getMaxY() + 1.0))), out);
         unholed(piece.intersection(f.toGeometry(new org.locationtech.jts.geom.Envelope(x, e.getMaxX() + 1.0, e.getMinY() - 1.0, e.getMaxY() + 1.0))), out);
      }
   }

   /** A wanted building's landmark name in `kinds`, as many times as it stands, and its room (Prebuilt.SPARE round it). */
   private static void want(List<String> kinds, Map<String, double[]> rooms, PillagerKinds.Want w) {
      String name = PillagerKinds.landmark(w);
      rooms.put(name, new double[]{w.kind().front(w.large()) + com.settlements2.core.world.Prebuilt.SPARE,
         w.kind().depth(w.large()) + com.settlements2.core.world.Prebuilt.SPARE});
      for (int i = 0; i < w.count(); i++) {
         kinds.add(name);
      }
   }

   /**
    * How far (blocks) the fort's gate may stand off its side's middle: so far its inside stays round the way in from it
    * (fortInside; at a corner, the way ran by the jail's wall, 2026-11-04).
    */
   private static int fortSlack(double wide) {
      // (1k.3: no more than FORT_GATE_OFF off the pentagon's axis, its keep standing on the gate's line: farther, a building
      // came under 14 blocks of its slanted sides.)
      return Math.max(0, Math.min(FORT_GATE_OFF, (int)Math.floor(wide / 2.0 - FORT_IN - FORT_SPREAD - 12)));
   }

   /**
    * How far (blocks) the way out of the fort's gate runs straight out before it turns for the town's nearest street,
    * and how far that may be at most.
    */
   static final int FORT_STRAIGHT = 6;
   static final int FORT_APPROACH = 60;

   /**
    * The way out from the fort's gate (`out` the way out) to the town's streets or squares (`streets` taken off at the
    * fort, outside), where the gate stands on neither: straight out to the first within FORT_STRAIGHT, else that far and
    * on to the nearest street's nearest point; null where it stands on one or none is in reach.
    */
   private static List<double[]> approach(double[] gate, double[] out, List<List<double[]>> streets, List<List<double[]>> squares) {
      for (int t = 2; t <= FORT_STRAIGHT; t++) {
         double x = gate[0] + out[0] * t;
         double z = gate[1] + out[1] * t;
         boolean reached = false;
         for (List<double[]> sq : squares) {
            reached |= Shapes.inside(sq, x, z);
         }

         for (List<double[]> st : streets) {
            reached |= st.size() >= 2 && Shapes.polyline(x, z, st) <= 2.5;
         }

         if (reached) {
            return t <= 3 ? null : List.of(new double[]{gate[0], gate[1]}, new double[]{x, z});
         }
      }

      double[] from = {gate[0] + out[0] * FORT_STRAIGHT, gate[1] + out[1] * FORT_STRAIGHT};
      double[] best = null;
      double near = FORT_APPROACH;
      for (List<double[]> st : streets) {
         for (int i = 0; i + 1 < st.size(); i++) {
            double[] a = st.get(i);
            double[] b = st.get(i + 1);
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double len = dx * dx + dz * dz;
            double t = len == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((from[0] - a[0]) * dx + (from[1] - a[1]) * dz) / len));
            double[] q = {a[0] + dx * t, a[1] + dz * t};
            double d = Fast.hypot(q[0] - from[0], q[1] - from[1]);
            // (Not back toward the fort: on its own side of the gate's line out.)
            if (d < near && (q[0] - gate[0]) * out[0] + (q[1] - gate[1]) * out[1] >= 2.0) {
               near = d;
               best = q;
            }
         }
      }

      return best == null ? null : List.of(new double[]{gate[0], gate[1]}, from, best);
   }

   /** Whether a way (with `half` blocks either side) runs over a lot's outline. */
   private static boolean crosses(List<double[]> outline, List<double[]> way, double half) {
      for (int i = 0; i + 1 < way.size(); i++) {
         double[] a = way.get(i);
         double[] b = way.get(i + 1);
         double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         double nx = len == 0.0 ? 0.0 : -(b[1] - a[1]) / len;
         double nz = len == 0.0 ? 0.0 : (b[0] - a[0]) / len;
         for (double t = 0.0; t <= len; t += 1.0) {
            for (double o = -half; o <= half; o += 1.0) {
               double x = a[0] + (b[0] - a[0]) * t / Math.max(len, 1e-9) + nx * o;
               double z = a[1] + (b[1] - a[1]) * t / Math.max(len, 1e-9) + nz * o;
               if (Shapes.inside(outline, x, z)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /**
    * The fighting pit's lot on the market square: in its middle, else as near it as keeps the pit off the way out of the
    * fort's gate (`way`, null for none) and clear of the fort (`fort`, null for none, grown `band`), inside the square's
    * box; null where it fits nowhere.
    */
   private static CityPlan.Plot pitLot(PillagerKinds.Want pit, CityPlan.Plot market, double[] middle, List<double[]> way, double[] fort,
      double band, List<CityPlan.Wall> walls, List<CityPlan.Plot> others) {
      // (With the spare round it every cut lot has, else without; off the walls and the other lots; a square with room for
      // neither has no pit: a ramp's edge took a row of the citadel's large pit, one lay over the lots beside a square
      // that was no rectangle, one against the town wall on its ramps, each standing empty, 2026-11-04.)
      int spare = (int)com.settlements2.core.world.Prebuilt.SPARE;
      for (int s : new int[]{spare, 0}) {
         CityPlan.Plot lot = pitLot(pit, market, middle, way, fort, band, walls, others, s);
         if (lot != null) {
            return lot;
         }
      }

      return null;
   }

   private static CityPlan.Plot pitLot(PillagerKinds.Want pit, CityPlan.Plot market, double[] middle, List<double[]> way, double[] fort,
      double band, List<CityPlan.Wall> walls, List<CityPlan.Plot> others, int spare) {
      double[] box = Shapes.box(market.outline());
      int w = pit.kind().front(pit.large()) + spare;
      int d = pit.kind().depth(pit.large()) + spare;
      if (box[2] - box[0] < w + 4 || box[3] - box[1] < d + 4) {
         return null;
      }

      int cx = (int)Math.floor(middle[0]) - w / 2;
      int cz = (int)Math.floor(middle[1]) - d / 2;
      int lowX = (int)Math.ceil(box[0]) + 2;
      int highX = (int)Math.floor(box[2]) - 2 - w;
      int lowZ = (int)Math.ceil(box[1]) + 2;
      int highZ = (int)Math.floor(box[3]) - 2 - d;
      List<int[]> tries = new ArrayList<>();
      tries.add(new int[]{cx, cz});
      for (int x0 = lowX; x0 <= highX; x0++) {
         for (int z0 = lowZ; z0 <= highZ; z0++) {
            if (x0 != cx || z0 != cz) {
               tries.add(new int[]{x0, z0});
            }
         }
      }

      // (The middle first, then the nearest.)
      tries.subList(1, tries.size()).sort(java.util.Comparator.comparingInt(t -> Math.abs(t[0] - cx) + Math.abs(t[1] - cz)));
      for (int[] t : tries) {
         List<double[]> outline = CampPlanner.rect(t[0] - 1, t[1] - 1, t[0] + w, t[1] + d);
         if (offWalls(outline, walls) && free(outline, others) && (way == null || !crosses(outline, way, 3.0)) && (fort == null || clear(outline, fort, band))) {
            return new CityPlan.Plot("landmark", PillagerKinds.landmark(pit), null, 1, "camp", outline,
               List.of(new double[]{t[0], t[1]}, new double[]{t[0] + w, t[1]}), "square", CampPlanner.rect(t[0], t[1], t[0] + w - 1, t[1] + d - 1),
               List.of());
         }
      }

      return null;
   }

   /**
    * The fighting pit's ring (the user's picks for 1a.3, "A ring of tents", "Campfires with seats"): tents on the open
    * ground round the pit's footprint `pit` {x0, z0, x1, z1}, their open ends toward it, every other one a campfire with
    * its seats while it has fewer than PIT_FIRES (those already standing round it counted), PIT_PIECES in all with them.
    * Each stands PIT_CLEAR clear of every way and wall, PLOT_CLEAR of every plot (a campfire FIRE_CLEAR of both) and
    * inside the walls, so no building's ground or way in changes. The spots, every PIT_STEP within PIT_REACH of the
    * pit's edge, are tried nearest first, a spot's direction from the pit breaking ties: a war camp's pit stands between
    * its big buildings, so what is left round it is seldom a whole ring.
    */
   static void pitRing(List<CityPlan.Plot> plots, CityPlan base, double[] pit, List<List<double[]>> ways) {
      List<org.locationtech.jts.geom.Geometry> taken = new ArrayList<>();
      int pieces = 0;
      int fires = 0;
      double[] middle = {(pit[0] + pit[2]) / 2.0, (pit[1] + pit[3]) / 2.0};
      for (CityPlan.Plot q : plots) {
         if (q.outline() != null && q.outline().size() >= 3) {
            taken.add(jtsShape(q.outline()).buffer(0));
            double[] b = Shapes.box(q.outline());
            boolean near = edge(pit, (b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0) <= PIT_REACH + CampPlanner.TENT_LONG;
            pieces += near && ("tent".equals(q.use()) || "campfire".equals(q.use())) ? 1 : 0;
            fires += near && "campfire".equals(q.use()) ? 1 : 0;
         }
      }

      List<org.locationtech.jts.geom.Geometry> lines = new ArrayList<>();
      List<List<double[]>> all = new ArrayList<>(ways);
      for (CityPlan.Wall w : base.walls()) {
         if (w.line() != null && w.line().size() >= 2) {
            List<double[]> closed = new ArrayList<>(w.line());
            closed.add(w.line().get(0));
            all.add(closed);
         }
      }

      for (List<double[]> l : all) {
         if (l.size() >= 2) {
            org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[l.size()];
            for (int i = 0; i < l.size(); i++) {
               c[i] = new org.locationtech.jts.geom.Coordinate(l.get(i)[0], l.get(i)[1]);
            }

            lines.add(com.settlements2.core.city.fabric.Geo.F.createLineString(c));
         }
      }

      List<int[]> spots = new ArrayList<>();
      for (int x = (int)Math.floor(pit[0] - PIT_REACH); x <= pit[2] + PIT_REACH; x += PIT_STEP) {
         for (int z = (int)Math.floor(pit[1] - PIT_REACH); z <= pit[3] + PIT_REACH; z += PIT_STEP) {
            double d = edge(pit, x + 0.5, z + 0.5);
            if (d > 0.0 && d <= PIT_REACH) {
               spots.add(new int[]{x, z});
            }
         }
      }

      spots.sort(java.util.Comparator.<int[]>comparingDouble(c -> Math.floor(edge(pit, c[0] + 0.5, c[1] + 0.5)))
         .thenComparingDouble(c -> Math.atan2(c[1] + 0.5 - middle[1], c[0] + 0.5 - middle[0])));
      for (int[] c : spots) {
         if (pieces >= PIT_PIECES && fires >= PIT_FIRES) {
            break;
         }

         int px = c[0];
         int pz = c[1];
         if (!walledIn(base, px + 0.5, pz + 0.5)) {
            continue;
         }

         // (Every other piece a campfire while it has fewer than PIT_FIRES, its campfires even where enough tents stand;
         // and a fire where a tent finds no room: a war camp's pit has a strip of ground before the wall, too narrow for
         // a tent.)
         boolean first = fires < PIT_FIRES && (pieces % 2 == 1 || pieces >= PIT_PIECES);
         for (boolean fire : first ? new boolean[]{true} : new boolean[]{false, true}) {
            if (fire && fires >= PIT_FIRES || !fire && pieces >= PIT_PIECES) {
               continue;
            }

            CityPlan.Plot p;
            if (fire) {
               p = new CityPlan.Plot("campfire", null, null, 1, "camp", CampPlanner.rect(px - 3, pz - 3, px + 3, pz + 3), null, null,
                  CampPlanner.rect(px, pz, px, pz), List.of());
            } else {
               List<CityPlan.Plot> one = new ArrayList<>();
               CampPlanner.faced(one, "tent", CampPlanner.TENT_WIDE, CampPlanner.TENT_LONG, (int)Math.floor(middle[0]), (int)Math.floor(middle[1]), px, pz);
               p = one.get(0);
            }

            org.locationtech.jts.geom.Geometry g = jtsShape(p.outline()).buffer(0);
            // (PIT_CLEAR off the ways and walls, PLOT_CLEAR off the plots, whose outlines keep their own margins; a
            // campfire, a block and its seats, FIRE_CLEAR off both.)
            org.locationtech.jts.geom.Geometry near = g.buffer(fire ? FIRE_CLEAR : PLOT_CLEAR, 2);
            org.locationtech.jts.geom.Geometry room = g.buffer(fire ? FIRE_CLEAR : PIT_CLEAR, 2);
            if (taken.stream().anyMatch(t -> t.intersects(near)) || lines.stream().anyMatch(l -> l.intersects(room))) {
               continue;
            }

            plots.add(p);
            taken.add(g);
            pieces++;
            fires += fire ? 1 : 0;
            break;
         }
      }
   }

   /** How far (blocks) the point (x, z) is outside the box {x0, z0, x1, z1}: 0 inside it. */
   private static double edge(double[] box, double x, double z) {
      return Fast.hypot(Math.max(0.0, Math.max(box[0] - x, x - box[2])), Math.max(0.0, Math.max(box[1] - z, z - box[3])));
   }

   /**
    * The pit's ring (pitRing): pieces in all, how far (blocks) from the pit's footprint they may stand, spots apart,
    * clearances (off ways and walls, a campfire's, off plots).
    */
   static final int PIT_PIECES = 8;
   static final double PIT_REACH = 26.0;
   static final int PIT_STEP = 2;
   static final double PIT_CLEAR = 3.0;
   static final double FIRE_CLEAR = 1.0;
   static final double PLOT_CLEAR = 1.0;

   /** How far (blocks) from the fighting pit's square the tents kept inside the walls are those of its ring (1a.3). */
   static final double PIT_RING = 48.0;
   /** How many of the pit's ring's tents are campfires with their seats instead (1a.3). */
   static final int PIT_FIRES = 3;

   /** Blocks a fighting pit keeps off the town's walls: a square against the wall had its ramps and the wall's foot. */
   private static final double PIT_OFF_WALL = 6.0;

   /** Whether a lot's outline keeps PIT_OFF_WALL off every wall's line. */
   private static boolean offWalls(List<double[]> outline, List<CityPlan.Wall> walls) {
      org.locationtech.jts.geom.Geometry lot = jtsShape(outline);
      for (CityPlan.Wall w : walls) {
         if (w.line() == null || w.line().size() < 2) {
            continue;
         }

         org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[w.line().size()];
         for (int i = 0; i < c.length; i++) {
            c[i] = new org.locationtech.jts.geom.Coordinate(w.line().get(i)[0], w.line().get(i)[1]);
         }

         if (lot.distance(com.settlements2.core.city.fabric.Geo.F.createLineString(c)) < PIT_OFF_WALL) {
            return false;
         }
      }

      return true;
   }

   /** Whether a lot's outline overlaps none of the other lots' (by more than half a block). */
   private static boolean free(List<double[]> outline, List<CityPlan.Plot> others) {
      org.locationtech.jts.geom.Geometry lot = jtsShape(outline);
      for (CityPlan.Plot p : others) {
         if (p.outline() != null && p.outline().size() >= 3) {
            org.locationtech.jts.geom.Geometry o = jtsShape(p.outline()).buffer(0);
            if (lot.intersects(o) && com.settlements2.core.city.fabric.Geo.intersection(lot, o).getArea() > 0.5) {
               return false;
            }
         }
      }

      return true;
   }

   /** Whether a lot's outline lies wholly outside the box {x0, z0, x1, z1} grown `pad` blocks. */
   private static boolean clear(List<double[]> outline, double[] box, double pad) {
      boolean out = true;
      for (double[] v : outline) {
         out &= v[0] < box[0] - pad || v[0] > box[2] + pad || v[1] < box[1] - pad || v[1] > box[3] + pad;
      }

      for (double[] c : new double[][]{{box[0] - pad, box[1] - pad}, {box[2] + pad, box[1] - pad}, {box[2] + pad, box[3] + pad},
         {box[0] - pad, box[3] + pad}}) {
         out &= !Shapes.inside(outline, c[0], c[1]);
      }

      return out;
   }

   /** The lines' parts outside the box {x0, z0, x1, z1} grown `pad` blocks (Liang-Barsky, segment by segment). */
   private static List<List<double[]>> outside(List<List<double[]>> lines, double[] box, double pad) {
      double x0 = box[0] - pad;
      double z0 = box[1] - pad;
      double x1 = box[2] + pad;
      double z1 = box[3] + pad;
      List<List<double[]>> out = new ArrayList<>();
      for (List<double[]> line : lines) {
         List<double[]> piece = new ArrayList<>();
         for (int i = 0; i + 1 < line.size(); i++) {
            double[] a = line.get(i);
            double[] b = line.get(i + 1);
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double lo = 0.0;
            double hi = 1.0;
            double[][] edges = {{-dx, a[0] - x0}, {dx, x1 - a[0]}, {-dz, a[1] - z0}, {dz, z1 - a[1]}};
            boolean meets = true;
            for (double[] e : edges) {
               if (e[0] == 0.0) {
                  meets &= e[1] >= 0.0;
                  continue;
               }

               double t = e[1] / e[0];
               if (e[0] < 0.0) {
                  lo = Math.max(lo, t);
               } else {
                  hi = Math.min(hi, t);
               }
            }

            meets &= lo < hi;
            if (piece.isEmpty()) {
               piece.add(a);
            }

            if (!meets) {
               piece.add(b);
               continue;
            }

            // (Into the box at lo, out at hi: the piece ends there, the next begins.)
            if (lo > 0.0) {
               piece.add(new double[]{a[0] + dx * lo, a[1] + dz * lo});
            }

            if (piece.size() >= 2) {
               out.add(piece);
            }

            piece = new ArrayList<>();
            if (hi < 1.0) {
               piece.add(new double[]{a[0] + dx * hi, a[1] + dz * hi});
               piece.add(b);
            }
         }

         if (piece.size() >= 2) {
            out.add(piece);
         }
      }

      return out;
   }

   /** The fort's buildings round its keep stand so far (blocks) out from it each way (40 in the 150 fort, 1a.36), its ring road so far round it. */
   static final int FORT_SPREAD = 60;
   static final int FORT_RING = 22;
   /**
    * The pentagon wall (1k.3): the fort's buildings stand so far out from the keep, at most, as this part of the
    * pentagon's side (0.28 of 140 is 39 blocks in the 225 fort), so each keeps 14 or more blocks off its slanted sides.
    */
   static final double FORT_SPREAD_OF_SIDE = 0.28;
   /** How far (blocks) the pentagon fort's gate, and the keep on its line, may stand off the pentagon's axis (1k.3). */
   static final int FORT_GATE_OFF = 12;
   /** How far (blocks) the fort's buildings keep from its wall's line at least. */
   static final int FORT_IN = 14;

   /** A plot for the wanted building across `u0..u1` (along the gate's side) and `v0..v1` (inward), in the fort's frame. */
   private static CityPlan.Plot fortPlot(PillagerKinds.Want w, double[] o, double[] along, double[] in, int u0, int u1, int v0, int v1, int fu, int fv) {
      // (Its blocks' box from the frame's corners; its front the side at u fu (fv 0) or at v fv (fu 0), in block corners.)
      double[] a = {o[0] + along[0] * u0 + in[0] * v0, o[1] + along[1] * u0 + in[1] * v0};
      double[] b = {o[0] + along[0] * u1 + in[0] * v1, o[1] + along[1] * u1 + in[1] * v1};
      int x0 = (int)Math.round(Math.min(a[0], b[0]));
      int z0 = (int)Math.round(Math.min(a[1], b[1]));
      int x1 = (int)Math.round(Math.max(a[0], b[0])) - 1;
      int z1 = (int)Math.round(Math.max(a[1], b[1])) - 1;
      double[] f0 = fu != 0 ? new double[]{o[0] + along[0] * fu + in[0] * v0, o[1] + along[1] * fu + in[1] * v0}
         : new double[]{o[0] + along[0] * u0 + in[0] * fv, o[1] + along[1] * u0 + in[1] * fv};
      double[] f1 = fu != 0 ? new double[]{o[0] + along[0] * fu + in[0] * v1, o[1] + along[1] * fu + in[1] * v1}
         : new double[]{o[0] + along[0] * u1 + in[0] * fv, o[1] + along[1] * u1 + in[1] * fv};
      return new CityPlan.Plot("landmark", PillagerKinds.landmark(w), null, 1, "camp", CampPlanner.rect(x0 - 1, z0 - 1, x1 + 1, z1 + 1),
         List.of(new double[]{Math.round(f0[0]), Math.round(f0[1])}, new double[]{Math.round(f1[0]), Math.round(f1[1])}), "street",
         CampPlanner.rect(x0, z0, x1, z1), List.of());
   }

   /**
    * The citadel's fort's inside (the user's pick "B: walled fort ~150"; docs/PILLAGERS-REDESIGN.md: the warlord's fort as
    * its keep, the barracks, jail, treasury and forge inside its wall), laid out from its gate: the keep in the middle
    * of the court on the gate's line (fortWall keeps the gate within fortSlack of its side's middle), its front toward
    * the gate; the others FORT_SPREAD out from it each way, their fronts toward that line; a way from the gate to a ring
    * road round the keep. Its ground grass (ChunkLayout.paving).
    */
   private static void fortInside(double[] box, double[] gate, List<CityPlan.Plot> plots, List<List<double[]>> streets) {
      // (The frame: u along the gate's side, v in from it, the origin at the gate.)
      double[] in = gate[1] == box[1] ? new double[]{0, 1} : gate[1] == box[3] ? new double[]{0, -1} : gate[0] == box[0] ? new double[]{1, 0}
         : new double[]{-1, 0};
      double[] along = {-in[1], in[0]};
      double[] o = {Math.round(gate[0]), Math.round(gate[1])};
      double wide = Math.abs((box[2] - box[0]) * along[0]) + Math.abs((box[3] - box[1]) * along[1]);
      // (1k.3: the wall a pentagon whose flat side is the box's gate side, so the keep stands in its middle, `pent[1]` in
      // from the gate, and the others its spread out, kept to the pentagon's size.)
      double[] pent = pentagon(wide);
      int spread = Math.min(FORT_SPREAD, (int)Math.floor(pent[0] * FORT_SPREAD_OF_SIDE));
      // (Where along u the side's middle stands from the gate.)
      double mid = ((box[0] + box[2]) / 2.0 - o[0]) * along[0] + ((box[1] + box[3]) / 2.0 - o[1]) * along[1];
      PillagerKinds.Want keep = new PillagerKinds.Want(PillagerKinds.WARLORDS_FORT, true, 1);
      int kw = keep.kind().front(true);
      int kd = keep.kind().depth(true);
      int slack = fortSlack(wide);
      int ku = (int)Math.round(Math.max(mid - slack, Math.min(mid + slack, 0.0)));
      int kv = (int)Math.round(pent[1]);
      plots.add(fortPlot(keep, o, along, in, ku - kw / 2, ku - kw / 2 + kw, kv - kd / 2, kv - kd / 2 + kd, 0, kv - kd / 2));
      // (The others two each side of the gate's line, before the keep and behind it, their fronts toward the line.)
      int i = 0;
      for (PillagerKinds.Want w : PillagerKinds.CITADEL_FORT_INSIDE) {
         int su = i % 2 == 0 ? -1 : 1;
         int sv = i < 2 ? -1 : 1;
         int fw = w.kind().front(w.large());
         int fd = w.kind().depth(w.large());
         int cu = ku + su * spread;
         int cv = kv + sv * spread;
         // (Its front along v, facing the line: its depth along u, away from it.)
         int u0 = cu - fd / 2;
         int near = su < 0 ? u0 + fd : u0;
         plots.add(fortPlot(w, o, along, in, u0, u0 + fd, cv - fw / 2, cv - fw / 2 + fw, near, 0));
         i++;
      }

      // The way in, from just outside the gate to the ring road, and the ring round the keep.
      int r = FORT_RING;
      List<double[]> way = new ArrayList<>();
      way.add(new double[]{o[0] - in[0] * 3.0 + 0.5, o[1] - in[1] * 3.0 + 0.5});
      double[] edge = {o[0] + in[0] * (kv - r) + 0.5, o[1] + in[1] * (kv - r) + 0.5};
      way.add(edge);
      if (Math.abs(ku) > r) {
         int cu = ku + (ku > 0 ? -r : r);
         way.add(new double[]{o[0] + along[0] * cu + in[0] * (kv - r) + 0.5, o[1] + along[1] * cu + in[1] * (kv - r) + 0.5});
      }

      streets.add(way);
      List<double[]> ring = new ArrayList<>();
      for (int[] c : new int[][]{{-r, -r}, {r, -r}, {r, r}, {-r, r}, {-r, -r}}) {
         ring.add(new double[]{o[0] + along[0] * (ku + c[0]) + in[0] * (kv + c[1]) + 0.5, o[1] + along[1] * (ku + c[0]) + in[1] * (kv + c[1]) + 0.5});
      }

      streets.add(ring);
   }

   /**
    * The citadel's fort's wall (the user's pick "B: walled fort ~150"; docs/PILLAGERS-REDESIGN.md): an inner ring of
    * stone round `box` ({x0, z0, x1, z1}, its line; since 1k.3 a pentagon in it, see below), a tower at each corner, one gate on the side toward the market
    * square's middle `m`, no farther than fortSlack off the side's middle: as near across from m as that lets where
    * that is on the square (`squares`), else where a street of the town's crosses the side nearest it, else there (its
    * way out, approach). (Gemini's corner watchtowers and spiked gatehouse in place of ours come with his templates.)
    */
   private static CityPlan.Wall fortWall(double[] box, double[] m, List<List<double[]>> streets, List<List<double[]>> squares) {
      // The side toward m: {ax, az, bx, bz}.
      double dx = m[0] < box[0] ? box[0] - m[0] : m[0] > box[2] ? m[0] - box[2] : 0.0;
      double dz = m[1] < box[1] ? box[1] - m[1] : m[1] > box[3] ? m[1] - box[3] : 0.0;
      double[] side = dx >= dz ? new double[]{m[0] < box[0] ? box[0] : box[2], box[1], m[0] < box[0] ? box[0] : box[2], box[3]}
         : new double[]{box[0], m[1] < box[1] ? box[1] : box[3], box[2], m[1] < box[1] ? box[1] : box[3]};
      boolean alongX = side[1] == side[3];
      double centre = alongX ? (side[0] + side[2]) / 2.0 : (side[1] + side[3]) / 2.0;
      int slack = fortSlack(alongX ? side[2] - side[0] : side[3] - side[1]);
      double lo = centre - slack;
      double hi = centre + slack;
      double want = Math.max(lo, Math.min(hi, alongX ? m[0] : m[1]));
      double at = want;
      double near = Double.MAX_VALUE;
      double line = alongX ? side[1] : side[0];
      for (List<double[]> sq : squares) {
         near = Shapes.inside(sq, alongX ? want : line, alongX ? line : want) ? 0.0 : near;
      }

      for (List<double[]> st : near == 0.0 ? List.<List<double[]>>of() : streets) {
         for (int i = 0; i + 1 < st.size(); i++) {
            double[] a = st.get(i);
            double[] b = st.get(i + 1);
            double a1 = alongX ? a[1] : a[0];
            double b1 = alongX ? b[1] : b[0];
            if ((a1 - line) * (b1 - line) > 0.0 || a1 == b1) {
               continue;
            }

            double t = (line - a1) / (b1 - a1);
            double c = alongX ? a[0] + (b[0] - a[0]) * t : a[1] + (b[1] - a[1]) * t;
            if (c >= lo && c <= hi && Math.abs(c - want) < near) {
               near = Math.abs(c - want);
               at = c;
            }
         }
      }

      double[] gate = alongX ? new double[]{at, line} : new double[]{line, at};
      // (1k.3, the user's 39th-list words "change the shape of the inner most wall from square to pentagon for pillager
      // citadel settlements": a regular pentagon, its flat side on the square's gate side line (so the gate, its way out
      // and the lots kept off the fort's box stay as they were), its middle in from that side's middle, the widest of it
      // the box's width: it lies inside the box, its five corners get the towers the four of the square had.)
      double[] in = !alongX ? new double[]{line == box[0] ? 1 : -1, 0} : new double[]{0, line == box[1] ? 1 : -1};
      double[] along = {-in[1], in[0]};
      double[] mid = {(side[0] + side[2]) / 2.0, (side[1] + side[3]) / 2.0};
      double[] pent = pentagon(alongX ? side[2] - side[0] : side[3] - side[1]);
      double a = pent[1];
      double r = a / Math.cos(Math.PI / 5.0);
      List<double[]> corners = new ArrayList<>();
      for (int k = 0; k < 5; k++) {
         double th = Math.PI / 5.0 + k * 2.0 * Math.PI / 5.0;
         double u = r * Math.sin(th);
         double d = a - r * Math.cos(th);
         corners.add(new double[]{mid[0] + along[0] * u + in[0] * d, mid[1] + along[1] * u + in[1] * d});
      }

      return new CityPlan.Wall("ring", corners, List.of(true, true, true, true, true), corners, List.of(gate));
   }

   /**
    * The fort's pentagon wall (1k.3) for a box side `wide` long: {its side, its middle's depth from the flat side}: the
    * widest of a regular pentagon is its side times 1.618, which is the box's width.
    */
   static double[] pentagon(double wide) {
      double side = Math.floor(wide / (1.0 + 2.0 * Math.cos(2.0 * Math.PI / 5.0)));
      return new double[]{side, side / (2.0 * Math.tan(Math.PI / 5.0))};
   }

   /**
    * The lots of a villagers' town that take a tent or a chief's ger in a pillagers' one: the built ones and their
    * gardens, yards and empty lots (dropped, the fortress's inside stood bare, 2026-11-03).
    */
   private static final Set<String> TENTED = Set.of("house", "shop", "workshop", "warehouse", "barracks", "garden", "courtyard", "vacant");

   /** Whether the blocks px-h..px+h, pz-h..pz+h lie inside the outline (its corners, a little in). */
   private static boolean holds(List<double[]> outline, int px, int pz, int h) {
      double lo = -h + 0.05;
      double hi = h + 1 - 0.05;
      return Shapes.inside(outline, px + lo, pz + lo) && Shapes.inside(outline, px + hi, pz + lo) && Shapes.inside(outline, px + hi, pz + hi)
         && Shapes.inside(outline, px + lo, pz + hi);
   }

   /** How an open lot inside a stronghold's walls is looked over for tents (blocks): the step, the gap between two. */
   // (FILL_GAP wider since the 2026-11-19 list's 1m.35, the user: "larger pillager settlements have way more tents, so reduce
   // their number and replace them with the procedural houses, and other pillager structures like barracks", their pick
   // "Half; houses + 1 barracks"; 8 since: 3 before, a citadel's inside packed with 1000 to 1500 tents.)
   static final int FILL_SCAN = 2;
   static final int FILL_GAP = 8;
   /**
    * A lot inside a stronghold's walls this big (blocks) or more, with its house's footprint and front, gets a dark house
    * (120 since 1m.35, more of the town's house lots built; 200 before).
    */
   static final double FILL_HOUSE_LOT = 120.0;
   /** A lot inside a stronghold's walls kept for a tent this big (blocks) or more is filled as an open one (1a.39). */
   static final double FILL_SPLIT = 200.0;

   /**
    * An open lot inside a stronghold's town wall filled (the user's 29th list, 1a.39, "if theres any empty spaces inside
    * pillager settlements, just fill them with tents and other basic pillager structures. you can also reuse our
    * procedural house structure we made for villagers, just change the block pallete"; the pick "Tents + works +
    * houses"): a big lot with its house's footprint and a front on the street (FILL_HOUSE_LOT) the house, in the
    * pillagers' dark stone (ward PILLAGER: Houses' dark palette), at most two storeys; any other the camp's open
    * ground (a yard), filled with tents by fillYards with the yards round it; no house where `house` is false (a lot
    * kept for a tent). (The outside camp keeps its tents:
    * "put most tents outside" stands.)
    */
   private static List<CityPlan.Plot> fill(CityPlan.Plot p, double[] middle, boolean house) {
      List<CityPlan.Plot> out = new ArrayList<>();
      org.locationtech.jts.geom.Geometry lot = jtsShape(p.outline()).buffer(0);
      boolean fronted = p.front() != null && p.front().size() >= 2;
      if (house && fronted && p.footprint() != null && p.footprint().size() >= 3 && lot.getArea() >= FILL_HOUSE_LOT) {
         double[] f = Shapes.box(p.footprint());
         double w = f[2] - f[0];
         double d = f[3] - f[1];
         if (Math.min(w, d) >= 6.0 && Math.max(w, d) >= 7.0) {
            out.add(new CityPlan.Plot("house", null, null, Math.max(1, Math.min(2, p.storeys())), com.settlements2.core.world.Houses.PILLAGER, p.outline(),
               p.front(), p.faces(), p.footprint(), List.of()));
            return out;
         }
      }

      // (Else the lot the camp's open ground, filled with the yards round it: fillYards.)
      out.add(new CityPlan.Plot("yard", null, null, 1, "camp", p.outline(), null, null, null, List.of()));
      return out;
   }

   /** How far (blocks) the open ground's tents keep off a street's middle, a lane's, a wall's line; off other lots. */
   /**
    * Tents on the camp's yards inside a stronghold's town wall (1a.39: a town lot too small or too narrow for a tent on
    * its own, left green): the yards there taken out of `plots` and joined, one ground to a block of lots; greedy over
    * it every FILL_SCAN blocks, a tent where it and a block round it lie wholly on that ground, FILL_GAP apart, open
    * toward `middle`. Each tent's lot its box and the block round it; the rest yards (grass). (The ground between the
    * blocks no lot holds stays the camp's dirt paths: the town's streets.)
    */
   private static List<CityPlan.Plot> fillYards(CityPlan base, List<CityPlan.Plot> plots, double[] middle) {
      List<CityPlan.Plot> out = new ArrayList<>();
      org.locationtech.jts.geom.GeometryFactory g = com.settlements2.core.city.fabric.Geo.F;
      org.locationtech.jts.geom.Geometry inside = null;
      for (CityPlan.Wall w : base.walls()) {
         if (w.line() != null && w.line().size() >= 3) {
            org.locationtech.jts.geom.Geometry in = jtsShape(w.line()).buffer(0);
            inside = inside == null ? in : com.settlements2.core.city.fabric.Geo.union(inside, in);
         }
      }

      if (inside == null || inside.isEmpty()) {
         return out;
      }

      List<CityPlan.Plot> yards = new ArrayList<>();
      List<org.locationtech.jts.geom.Geometry> parts = new ArrayList<>();
      org.locationtech.jts.geom.prep.PreparedGeometry within = org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(inside);
      for (CityPlan.Plot p : plots) {
         if ("yard".equals(p.use()) && "camp".equals(p.ward()) && p.landmark() == null && p.outline() != null && p.outline().size() >= 3) {
            org.locationtech.jts.geom.Geometry lot = jtsShape(p.outline()).buffer(0);
            if (!lot.isEmpty() && within.contains(lot.getInteriorPoint())) {
               yards.add(p);
               parts.add(lot);
            }
         }
      }

      if (yards.isEmpty()) {
         return out;
      }

      org.locationtech.jts.geom.Geometry free = org.locationtech.jts.operation.overlayng.OverlayNGRobust.union(g.buildGeometry(parts));
      plots.removeAll(yards);
      out.addAll(tents(free, middle, 0));
      // (The rest the camp's open ground, grass: its yards, none under 4 blocks.)
      org.locationtech.jts.geom.Geometry rest = free;
      if (!out.isEmpty()) {
         List<org.locationtech.jts.geom.Geometry> lots = new ArrayList<>();
         for (CityPlan.Plot t : out) {
            lots.add(jtsShape(t.outline()));
         }

         rest = com.settlements2.core.city.fabric.Geo.difference(free, org.locationtech.jts.operation.overlayng.OverlayNGRobust.union(g.buildGeometry(lots)));
      }

      for (int i = 0; i < rest.getNumGeometries(); i++) {
         if (rest.getGeometryN(i) instanceof org.locationtech.jts.geom.Polygon piece && piece.getArea() >= 4.0) {
            out.add(new CityPlan.Plot("yard", null, null, 1, "camp", ring(piece), null, null, null, List.of()));
         }
      }

      return out;
   }

   /** Wide open ground inside a stronghold's town wall no lot holds: at least twice this across (1a.39). */
   static final double OPEN_WIDE = 5.0;
   static final double OPEN_STREET = 6.0;
   static final double OPEN_LANE = 3.0;
   static final double OPEN_WALL = 5.0;
   static final double OPEN_LOT = 2.0;

   /**
    * Tents on the wide open ground inside a stronghold's town wall that no lot holds (1a.39: a lot-less stretch of the
    * town left bare, such as where its lots were cleared): the walls' inside less every lot (OPEN_LOT round it), the
    * streets and roads (OPEN_STREET), the lanes (OPEN_LANE), the squares and `plaza` (null for none), the walls' lines (OPEN_WALL), the fort (`fort`
    * grown `band`, null for none) and the way out of its gate (`way`, OPEN_STREET; null for none); of that only what is
    * OPEN_WIDE round (the narrow ground between the town's blocks stays its dirt paths). A tent where it and a block
    * round it lie wholly on it, FILL_GAP apart, open toward `middle`; the ground between them stays the camp's dirt.
    */
   private static List<CityPlan.Plot> fillOpen(CityPlan base, List<CityPlan.Plot> plots, List<CityPlan.Wall> walls, double[] fort, double band,
      List<double[]> way, List<double[]> plaza, double[] middle) {
      org.locationtech.jts.geom.GeometryFactory g = com.settlements2.core.city.fabric.Geo.F;
      org.locationtech.jts.geom.Geometry inside = null;
      for (CityPlan.Wall w : base.walls()) {
         if (w.line() != null && w.line().size() >= 3) {
            org.locationtech.jts.geom.Geometry in = jtsShape(w.line()).buffer(0);
            inside = inside == null ? in : com.settlements2.core.city.fabric.Geo.union(inside, in);
         }
      }

      if (inside == null || inside.isEmpty()) {
         return List.of();
      }

      List<org.locationtech.jts.geom.Geometry> block = new ArrayList<>();
      for (CityPlan.Plot p : plots) {
         if (p.outline() != null && p.outline().size() >= 3) {
            block.add(jtsShape(p.outline()).buffer(OPEN_LOT));
         }
      }

      List<List<double[]>> wide = new ArrayList<>(base.streets());
      wide.addAll(base.roads());
      if (way != null) {
         wide.add(way);
      }

      for (List<double[]> l : wide) {
         if (l.size() >= 2) {
            block.add(line(l).buffer(OPEN_STREET));
         }
      }

      for (List<double[]> l : base.lanes()) {
         if (l.size() >= 2) {
            block.add(line(l).buffer(OPEN_LANE));
         }
      }

      List<List<double[]>> squares = new ArrayList<>(base.squares());
      if (plaza != null && plaza.size() >= 3) {
         squares.add(plaza);
      }

      for (List<double[]> q : squares) {
         if (q.size() >= 3) {
            block.add(jtsShape(q).buffer(OPEN_LOT));
         }
      }

      for (CityPlan.Wall w : walls) {
         if (w.line() != null && w.line().size() >= 2) {
            block.add(line(w.line()).buffer(OPEN_WALL));
         }
      }

      if (fort != null) {
         block.add(jtsShape(CampPlanner.rect((int)Math.floor(fort[0] - band), (int)Math.floor(fort[1] - band), (int)Math.ceil(fort[2] + band),
            (int)Math.ceil(fort[3] + band))));
      }

      org.locationtech.jts.geom.Geometry blocked = org.locationtech.jts.operation.overlayng.OverlayNGRobust.union(g.buildGeometry(block));
      org.locationtech.jts.geom.Geometry free = com.settlements2.core.city.fabric.Geo.difference(inside, blocked);
      org.locationtech.jts.geom.Geometry open = free.buffer(-OPEN_WIDE).buffer(OPEN_WIDE);
      if (open.isEmpty()) {
         return List.of();
      }

      return tents(com.settlements2.core.city.fabric.Geo.intersection(open, free), middle, 1);
   }

   /**
    * Tents greedy over `ground` every FILL_SCAN blocks (1a.39): the big one (7 x 7) where it and `margin` blocks round
    * it lie wholly on the ground, else the narrow one (TENT_NARROW); FILL_GAP apart, square to the world, open toward
    * `middle`. Each tent's lot its box and the block round it, cut to the ground.
    */
   private static List<CityPlan.Plot> tents(org.locationtech.jts.geom.Geometry ground, double[] middle, int margin) {
      List<CityPlan.Plot> out = new ArrayList<>();
      if (ground.isEmpty()) {
         return out;
      }

      org.locationtech.jts.geom.prep.PreparedGeometry room = org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(ground);
      int fx = (int)Math.floor(middle[0]);
      int fz = (int)Math.floor(middle[1]);
      org.locationtech.jts.geom.Envelope e = ground.getEnvelopeInternal();
      List<int[]> placed = new ArrayList<>();
      for (int pz = (int)Math.floor(e.getMinY()); pz <= Math.ceil(e.getMaxY()); pz += FILL_SCAN) {
         for (int px = (int)Math.floor(e.getMinX()); px <= Math.ceil(e.getMaxX()); px += FILL_SCAN) {
            int[] t = null;
            int across = 0;
            for (int w : new int[]{CampPlanner.TENT_WIDE, TENT_NARROW}) {
               int[] c = tentBox(w, fx, fz, px, pz);
               if (!room.covers(jtsShape(CampPlanner.rect(c[0] - margin, c[1] - margin, c[2] + margin, c[3] + margin)))) {
                  continue;
               }

               boolean clear = true;
               for (int k = 0; clear && k < placed.size(); k++) {
                  int[] q = placed.get(k);
                  clear = c[2] + FILL_GAP < q[0] || q[2] + FILL_GAP < c[0] || c[3] + FILL_GAP < q[1] || q[3] + FILL_GAP < c[1];
               }

               if (clear) {
                  t = c;
                  across = w;
                  break;
               }
            }

            if (t == null) {
               continue;
            }

            org.locationtech.jts.geom.Geometry cell = com.settlements2.core.city.fabric.Geo.intersection(jtsShape(CampPlanner.rect(t[0] - 1, t[1] - 1, t[2] + 1, t[3] + 1)), ground);
            org.locationtech.jts.geom.Polygon piece = null;
            for (int i = 0; i < cell.getNumGeometries(); i++) {
               if (cell.getGeometryN(i) instanceof org.locationtech.jts.geom.Polygon q && (piece == null || q.getArea() > piece.getArea())) {
                  piece = q;
               }
            }

            if (piece == null || piece.isEmpty()) {
               continue;
            }

            placed.add(t);
            List<CityPlan.Plot> one = new ArrayList<>();
            CampPlanner.faced(one, "tent", across, CampPlanner.TENT_LONG, fx, fz, px, pz);
            CityPlan.Plot tent = one.get(0);
            out.add(new CityPlan.Plot(tent.use(), null, null, tent.storeys(), tent.ward(), ring(piece), tent.front(), tent.faces(), tent.footprint(), List.of()));
         }
      }

      return out;
   }

   /** A polyline as a JTS line. */
   private static org.locationtech.jts.geom.Geometry line(List<double[]> l) {
      org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[l.size()];
      for (int i = 0; i < c.length; i++) {
         c[i] = new org.locationtech.jts.geom.Coordinate(l.get(i)[0], l.get(i)[1]);
      }

      return com.settlements2.core.city.fabric.Geo.F.createLineString(c);
   }

   /** A polygon's outer ring as an outline. */
   private static List<double[]> ring(org.locationtech.jts.geom.Polygon piece) {
      org.locationtech.jts.geom.Coordinate[] c = piece.getExteriorRing().getCoordinates();
      List<double[]> line = new ArrayList<>();
      for (int k = 0; k < c.length - 1; k++) {
         line.add(new double[]{c[k].x, c[k].y});
      }

      return line;
   }

   /** A narrow lot's tent: so many blocks across (its front on the street), TENT_LONG deep (half the town's lots are 6 wide). */
   static final int TENT_NARROW = 5;

   /** The blocks {x0, z0, x1, z1} of a tent `wide` across at px, pz, open toward cx, cz, as CampPlanner.faced lays them. */
   private static int[] tentBox(int wide, int cx, int cz, int px, int pz) {
      boolean alongX = Math.abs(cx - px) >= Math.abs(cz - pz);
      int w = alongX ? CampPlanner.TENT_LONG : wide;
      int l = alongX ? wide : CampPlanner.TENT_LONG;
      int x0 = px - w / 2;
      int z0 = pz - l / 2;
      return new int[]{x0, z0, x0 + w - 1, z0 + l - 1};
   }

   /** Whether the blocks of `box` ({x0, z0, x1, z1}) lie inside the outline (its corners, a little in). */
   private static boolean fits(List<double[]> outline, int[] box) {
      double lo = 0.05;
      double hi = 1 - 0.05;
      return Shapes.inside(outline, box[0] + lo, box[1] + lo) && Shapes.inside(outline, box[2] + hi, box[1] + lo)
         && Shapes.inside(outline, box[2] + hi, box[3] + hi) && Shapes.inside(outline, box[0] + lo, box[3] + hi);
   }

   /**
    * The citadel's outer palisade (citadel_4): its town wall's line grown OUTER_PALISADE out, round any lot of theirs
    * standing outside that wall too; a gate where each road (as BuildPlan.frontRoads lays it) crosses, the line straight
    * along the world's axes either side of each gate (no diagonal gates, the user's rule of 2026-10-13), and no stakes
    * over water. Null without a town wall.
    */
   static CityPlan.Wall outerPalisade(CityPlan base, List<CityPlan.Plot> plots, TerrainSource land) {
      List<double[]> town = null;
      for (CityPlan.Wall w : base.walls()) {
         if ("outer".equals(w.kind()) && w.line() != null && w.line().size() >= 3) {
            town = w.line();
         }
      }

      if (town == null) {
         return null;
      }

      org.locationtech.jts.geom.Geometry in = jtsShape(town).buffer(0);
      // (The camp's band inside the palisade: what stands in it needs no lobe.)
      org.locationtech.jts.geom.Geometry band = in.buffer(OUTER_PALISADE - 3.0, 4);
      for (CityPlan.Plot p : plots) {
         // (Any lot or building reaching out past the camp's band, all of it, 3 blocks clear.)
         for (List<double[]> shape : java.util.Arrays.asList(p.outline(), p.footprint())) {
            if (shape != null && shape.size() >= 3) {
               if (shape.stream().anyMatch(q -> !band.covers(com.settlements2.core.city.fabric.Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(q[0],
                  q[1]))))) {
                  // (One standing off the wall (a big one put just outside, as the villagers'): a lobe out to it, the
                  // hull of it and the town's ground nearest it.)
                  org.locationtech.jts.geom.Geometry piece = jtsShape(shape).buffer(3.0, 2);
                  org.locationtech.jts.geom.Geometry wall = jtsShape(town).buffer(0);
                  org.locationtech.jts.geom.Coordinate near = org.locationtech.jts.operation.distance.DistanceOp.nearestPoints(wall, piece)[0];
                  double size = Math.sqrt(piece.getArea());
                  org.locationtech.jts.geom.Geometry foot = wall.intersection(com.settlements2.core.city.fabric.Geo.F.createPoint(near).buffer(size / 2.0 + 6.0, 4));
                  in = in.union(piece.union(foot).convexHull());
               }
            }
         }
      }

      // (Its corners in four pieces each, as the camp's band: in two their chords cut 3 blocks in, over the band's tents.)
      com.settlements2.core.watabou.geom.Polygon grown = com.settlements2.core.city.fabric.Geo.outline(in.buffer(OUTER_PALISADE, 4));
      if (grown == null || grown.size() < 6) {
         return null;
      }

      // The gates: where the roads, run straight out of the town gates as the build plan will, cross the ring.
      List<com.settlements2.core.watabou.geom.Point> pts = new ArrayList<>(grown);
      org.locationtech.jts.geom.Geometry edge = jtsShape(toBlocks(pts)).getExteriorRing();
      List<com.settlements2.core.watabou.geom.Point> gates = new ArrayList<>();
      for (List<double[]> road : com.settlements2.core.world.BuildPlan.frontRoads(base).roads()) {
         if (road.size() < 2) {
            continue;
         }

         org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[road.size()];
         for (int i = 0; i < road.size(); i++) {
            c[i] = new org.locationtech.jts.geom.Coordinate(road.get(i)[0], road.get(i)[1]);
         }

         for (org.locationtech.jts.geom.Coordinate k : edge.intersection(com.settlements2.core.city.fabric.Geo.F.createLineString(c)).getCoordinates()) {
            if (gates.stream().noneMatch(g -> Fast.hypot(g.x - k.x, g.y - k.y) < 6.0)) {
               gates.add(new com.settlements2.core.watabou.geom.Point(k.x, k.y));
            }
         }
      }

      for (com.settlements2.core.watabou.geom.Point g : gates) {
         int best = -1;
         double bestD = 1e-3;
         for (int i = 0; i < pts.size(); i++) {
            double d = toSegment(g, pts.get(i), pts.get((i + 1) % pts.size()));
            if (d < bestD) {
               bestD = d;
               best = i;
            }
         }

         if (best >= 0) {
            pts.add(best + 1, g);
         }
      }

      // (The straightened stretches clear of the camp between the walls, as a village's palisade of its buildings: one cut
      // in over a tent, 2026-11-04.)
      List<org.locationtech.jts.geom.Geometry> pieces = new ArrayList<>();
      org.locationtech.jts.geom.Geometry inside = jtsShape(town).buffer(0);
      for (CityPlan.Plot p : plots) {
         if (p.outline() != null && p.outline().size() >= 3) {
            org.locationtech.jts.geom.Geometry o = jtsShape(p.outline()).buffer(0);
            if (!inside.covers(o)) {
               pieces.add(o.buffer(2.0, 2));
            }
         }
      }

      org.locationtech.jts.geom.prep.PreparedGeometry camp = org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(
         org.locationtech.jts.operation.union.UnaryUnionOp.union(pieces.isEmpty() ? List.of(com.settlements2.core.city.fabric.Geo.F.createPolygon()) : pieces));
      List<Boolean> flags = new ArrayList<>(java.util.Collections.nCopies(pts.size(), true));
      for (com.settlements2.core.watabou.geom.Point g : gates) {
         int i = pts.indexOf(g);
         List<com.settlements2.core.watabou.geom.Point> others = new ArrayList<>(gates);
         others.remove(g);
         if (i >= 0) {
            com.settlements2.core.watabou.building.CurtainWall.straighten(pts, flags, i, OUTER_GATE_STRAIGHT, p -> !land.water(p.x, p.y)
               && !camp.contains(com.settlements2.core.city.fabric.Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(p.x, p.y))), others,
               new java.util.HashSet<>());
         }
      }

      // (No stakes over water: a river through the town runs out through a gap, as through its wall.)
      List<double[]> line = toBlocks(pts);
      List<Boolean> sections = new ArrayList<>();
      for (int i = 0; i < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % line.size());
         boolean dry = true;
         for (double t = 0.25; t < 1.0; t += 0.25) {
            dry &= !land.water(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t);
         }

         sections.add(dry);
      }

      List<double[]> doors = new ArrayList<>();
      for (com.settlements2.core.watabou.geom.Point g : gates) {
         doors.add(new double[]{g.x, g.y});
      }

      return new CityPlan.Wall("palisade", line, sections, List.of(), doors);
   }

   /** The distance from a point to the nearest of some boxes ({x0, z0, x1, z1}; 0 inside one), far without any. */
   private static double toBoxes(List<double[]> boxes, double x, double z) {
      double near = 1e9;
      for (double[] b : boxes) {
         near = Math.min(near, Fast.hypot(Math.max(0.0, Math.max(b[0] - x, x - b[2])), Math.max(0.0, Math.max(b[1] - z, z - b[3]))));
      }

      return near;
   }

   /**
    * The camp outside a fortress's or citadel's town wall (the user's picks of 2026-11-04: "put most tents outside", "move
    * alot tents and some basic structures outside the walls, so theres some structures between the walls and
    * pallisides"; about two in three tents, the cookhouses and the ravager stables; the fortress's open, the citadel's
    * inside its outer palisade): the buildings first, each from a turn of its own round the wall, then `tents` tents
    * packed ring by ring out from its line and thinned evenly to the share wanted; every piece facing the wall, on dry
    * ground rising at most CAMP_RISE, clear of the wall, the roads and streets, the lots there and each other, within
    * CAMP_BAND. None without a town wall.
    */
   private static List<CityPlan.Plot> campOutside(CityPlan base, List<CityPlan.Plot> plots, TerrainSource land, int tents,
      List<PillagerKinds.Want> buildings, long seed) {
      List<CityPlan.Plot> out = new ArrayList<>();
      List<double[]> town = null;
      for (CityPlan.Wall w : base.walls()) {
         if ("outer".equals(w.kind()) && w.line() != null && w.line().size() >= 3) {
            town = w.line();
         }
      }

      if (town == null) {
         return out;
      }

      org.locationtech.jts.geom.Geometry wall = jtsShape(town).buffer(0);
      org.locationtech.jts.geom.Geometry far = wall.buffer(CAMP_BAND, 4);
      org.locationtech.jts.index.quadtree.Quadtree busy = new org.locationtech.jts.index.quadtree.Quadtree();
      for (CityPlan.Plot p : plots) {
         if (p.outline() != null && p.outline().size() >= 3) {
            take(busy, jtsShape(p.outline()).buffer(0));
         }
      }

      org.locationtech.jts.index.quadtree.Quadtree ways = new org.locationtech.jts.index.quadtree.Quadtree();
      List<List<double[]>> lines = new ArrayList<>(com.settlements2.core.world.BuildPlan.frontRoads(base).roads());
      lines.addAll(base.roads());
      lines.addAll(base.streets());
      for (List<double[]> l : lines) {
         if (l.size() >= 2) {
            org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[l.size()];
            for (int i = 0; i < l.size(); i++) {
               c[i] = new org.locationtech.jts.geom.Coordinate(l.get(i)[0], l.get(i)[1]);
            }

            take(ways, com.settlements2.core.city.fabric.Geo.F.createLineString(c));
         }
      }

      Rnd rnd = StageRandom.of(seed, "pillager camp outside");
      List<PillagerKinds.Want> each = new ArrayList<>();
      for (PillagerKinds.Want w : buildings) {
         for (int i = 0; i < w.count(); i++) {
            each.add(w);
         }
      }

      // (The troughs last, each aimed where a ravager stables went, so it lands by them: 1a.23's "troughs by the pens";
      // the others spread evenly round the wall.)
      List<PillagerKinds.Want> troughs = each.stream().filter(w -> w.kind() == PillagerKinds.TROUGH).toList();
      each.removeAll(troughs);
      int spread = Math.max(1, each.size());
      each.addAll(troughs);
      List<Double> stables = new ArrayList<>();
      double turn = rnd.nextFloat() * Math.PI * 2.0;
      org.locationtech.jts.geom.Point mid = wall.getCentroid();
      for (int i = 0; i < each.size(); i++) {
         PillagerKinds.Want w = each.get(i);
         int front = w.kind().front(w.large());
         int depth = w.kind().depth(w.large());
         double aim = i < spread ? turn + i * Math.PI * 2.0 / spread : stables.isEmpty() ? turn + (i - spread + 0.5) * Math.PI * 2.0 / spread
            : stables.get((i - spread) % stables.size());
         if (w.kind() == PillagerKinds.RAVAGER_STABLES) {
            stables.add(aim);
         }

         // (Its lot's middle at least half its depth and spare, its outline's block and a half more off the wall: half the
         // longest side, as before, left a near-square lot (the public works, 1a.23) a block too near on every spot.)
         double off = Math.max(Math.max(front, depth) / 2.0 + 1.0, (depth + com.settlements2.core.world.Prebuilt.SPARE) / 2.0 + 1.5);
         List<double[]> spots = new ArrayList<>(ring(wall, CAMP_OFF_WALL + off, 4.0));
         spots.sort(java.util.Comparator.comparingDouble(q -> {
            double d = Math.abs(Math.atan2(q[1] - mid.getY(), q[0] - mid.getX()) - aim) % (Math.PI * 2.0);
            return Math.min(d, Math.PI * 2.0 - d);
         }));
         for (double[] q : spots) {
            CityPlan.Plot b = campBuilding(w, q, front, depth);
            if (campFree(b, wall, far, busy, ways, land)) {
               out.add(b);
               take(busy, jtsShape(b.outline()).buffer(0));
               break;
            }
         }
      }

      // The tents: packed ring by ring out from the wall (CAMP_RINGS apart, a spot every CAMP_STEP), each that fits kept,
      // then thinned evenly to the share wanted. (A tent's lot reaches 6.4 blocks across a slanting wall, so three fixed
      // rows lost most of their spots there: two in three tents outside asked for more, 2026-11-04.)
      List<CityPlan.Plot> packed = new ArrayList<>();
      org.locationtech.jts.index.quadtree.Quadtree trial = new org.locationtech.jts.index.quadtree.Quadtree();
      for (Object g : busy.queryAll()) {
         take(trial, (org.locationtech.jts.geom.Geometry)g);
      }

      for (double d = CAMP_OFF_WALL + 4.5; d <= CAMP_BAND - 4.5; d += CAMP_RINGS) {
         for (double[] q : ring(wall, d, CAMP_STEP)) {
            CityPlan.Plot t = campTent(q);
            if (campFree(t, wall, far, trial, ways, land)) {
               packed.add(t);
               take(trial, jtsShape(t.outline()).buffer(0));
            }
         }
      }

      double share = packed.isEmpty() ? 0.0 : Math.min(1.0, tents / (double)packed.size());
      double acc = rnd.nextFloat();
      int placed = 0;
      for (CityPlan.Plot t : packed) {
         acc += share;
         if (acc >= 1.0 && placed < tents) {
            acc -= 1.0;
            out.add(t);
            placed++;
         }
      }

      return out;
   }

   /** A shape put in an index under its own bounds. */
   private static void take(org.locationtech.jts.index.quadtree.Quadtree index, org.locationtech.jts.geom.Geometry g) {
      index.insert(g.getEnvelopeInternal(), g);
   }

   /**
    * Spots every `step` blocks along the line `d` out of a wall's (its largest part), each {x, z, out x, out z}: its way
    * out from the wall.
    */
   private static List<double[]> ring(org.locationtech.jts.geom.Geometry wall, double d, double step) {
      List<double[]> pts = new ArrayList<>();
      org.locationtech.jts.geom.Geometry g = wall.buffer(d, 4);
      org.locationtech.jts.geom.Polygon poly = null;
      for (int i = 0; i < g.getNumGeometries(); i++) {
         if (g.getGeometryN(i) instanceof org.locationtech.jts.geom.Polygon p && (poly == null || p.getArea() > poly.getArea())) {
            poly = p;
         }
      }

      if (poly == null) {
         return pts;
      }

      org.locationtech.jts.geom.LineString edge = poly.getExteriorRing();
      org.locationtech.jts.linearref.LengthIndexedLine along = new org.locationtech.jts.linearref.LengthIndexedLine(edge);
      for (double t = step / 2.0; t < edge.getLength(); t += step) {
         org.locationtech.jts.geom.Coordinate c = along.extractPoint(t);
         org.locationtech.jts.geom.Coordinate near = org.locationtech.jts.operation.distance.DistanceOp.nearestPoints(wall,
            com.settlements2.core.city.fabric.Geo.F.createPoint(c))[0];
         double ox = c.x - near.x;
         double oz = c.y - near.y;
         double n = Fast.hypot(ox, oz);
         if (n > 1e-6) {
            pts.add(new double[]{c.x, c.y, ox / n, oz / n});
         }
      }

      return pts;
   }

   /** A tent of the camp outside the wall at a ring's spot, its open end toward the wall. */
   private static CityPlan.Plot campTent(double[] q) {
      List<CityPlan.Plot> one = new ArrayList<>();
      CampPlanner.faced(one, "tent", CampPlanner.TENT_WIDE, CampPlanner.TENT_LONG, (int)Math.floor(q[0] - q[2] * 10.0), (int)Math.floor(q[1] - q[3] * 10.0),
         (int)Math.floor(q[0]), (int)Math.floor(q[1]));
      return one.get(0);
   }

   /**
    * Gemini's pirate buildings in a cove, each once, the biggest wanted first (the user's 29th list, 1a.47, "coves needs
    * more structures"; the pick "Yes, all of them", docs/picks/core-2026-11-07-ships.json).
    */
   static final String[] COVE_BUILDINGS = {"pirate_captain_mansion", "pirate_crew_barracks", "pirate_rum_tavern_large", "pirate_plunder_store",
      "pirate_rum_distillery", "pirate_smithy", "pirate_lookout_gallows", "pirate_shipwreck_dwelling_large", "pirate_careening_yard",
      "pirate_shipwreck_dwelling_small", "pirate_rum_tavern_small"};
   /** How far round the cove's hamlet middle (blocks) its buildings are looked for, and the step of the rings. */
   static final int COVE_REACH = 72;
   /**
    * How far from the cove's site its buildings and towers may stand (blocks): the plan is cut to its territory (the
    * reach less CityPlan.CLIP_MARGIN), which dropped every one round a hamlet middle the village planner had moved out
    * (148 from the site in a test cove).
    */
   static final double COVE_KEEP = Tier.COVE.reach - CityPlan.CLIP_MARGIN;
   static final int COVE_RING = 6;

   /**
    * Gemini's pirate buildings (COVE_BUILDINGS) round the cove's hamlet spot (`mx`, `mz`: COVE_INLAND back from the site,
    * where the hamlet was asked for), nearest first, their fronts toward it: on dry ground no steeper than CAMP_RISE over
    * its box, COVE_CLEAR off everything `taken` (which each adds to), clear of the hamlet's track, within COVE_KEEP of the
    * site (`siteX`, `siteZ`). A kind with no such spot is left out.
    */
   private static List<CityPlan.Plot> coveBuildings(TerrainSource land, CityPlan base, List<double[]> taken, double siteX, double siteZ, double mx,
      double mz, List<double[]> docks) {
      List<CityPlan.Plot> out = new ArrayList<>();
      for (String kind : COVE_BUILDINGS) {
         double[][] rooms = com.settlements2.core.world.Prebuilt.rooms(kind);
         if (rooms.length == 0) {
            continue;
         }

         CityPlan.Plot found = null;
         // (The careening yard at the water by the pier, its front to it: the 2026-11-19 list's 1m.16, the user: "place it
         // very close to water, near the dock"; round the hamlet it stood 25 blocks inland on its sand.)
         if (CAREEN.equals(kind)) {
            for (int r = COVE_RING; found == null && r <= CAREEN_REACH; r += COVE_RING / 2) {
               for (double[] dock : docks) {
                  int steps = Math.max(8, (int)Math.round(4.0 * Math.PI * r / COVE_RING));
                  for (int i = 0; found == null && i < steps; i++) {
                     double a = 2.0 * Math.PI * i / steps;
                     double[] q = {dock[0] + Math.cos(a) * r, dock[1] + Math.sin(a) * r, Math.cos(a), Math.sin(a)};
                     CityPlan.Plot p = coveBuilding(kind, q, rooms[0]);
                     double[] lot = Shapes.box(p.outline());
                     if (coveFits(land, base, taken, p, q, siteX, siteZ) && shoreWithin(land, Shapes.box(p.footprint()), CAREEN_SHORE)) {
                        found = p;
                        taken.add(lot);
                     }
                  }

                  if (found != null) {
                     break;
                  }
               }
            }

            // (Else anywhere on the cove's shore round its hamlet, nearest first.)
            for (int r = COVE_RING; found == null && r <= COVE_REACH; r += COVE_RING) {
               int steps = Math.max(8, (int)Math.round(2.0 * Math.PI * r / COVE_RING));
               for (int i = 0; found == null && i < steps; i++) {
                  double a = 2.0 * Math.PI * i / steps;
                  double[] q = {mx + Math.cos(a) * r, mz + Math.sin(a) * r, Math.cos(a), Math.sin(a)};
                  CityPlan.Plot p = coveBuilding(kind, q, rooms[0]);
                  if (coveFits(land, base, taken, p, q, siteX, siteZ) && shoreWithin(land, Shapes.box(p.footprint()), CAREEN_SHORE)) {
                     found = p;
                     taken.add(Shapes.box(p.outline()));
                  }
               }
            }

            // (None at the water: no yard, never one inland; CoveCareenTest's cove 508, 1539 of 2026-11-23 had it 8 blocks
            // off the water from the search below.)
            if (found != null) {
               out.add(found);
            }

            continue;
         }

         for (int r = COVE_RING; found == null && r <= COVE_REACH; r += COVE_RING) {
            int steps = Math.max(8, (int)Math.round(2.0 * Math.PI * r / COVE_RING));
            for (int i = 0; found == null && i < steps; i++) {
               double a = 2.0 * Math.PI * i / steps;
               double[] q = {mx + Math.cos(a) * r, mz + Math.sin(a) * r, Math.cos(a), Math.sin(a)};
               CityPlan.Plot p = coveBuilding(kind, q, rooms[0]);
               double[] lot = Shapes.box(p.outline());
               boolean clear = true;
               for (double[] t : taken) {
                  clear &= lot[2] + COVE_CLEAR <= t[0] || t[2] + COVE_CLEAR <= lot[0] || lot[3] + COVE_CLEAR <= t[1] || t[3] + COVE_CLEAR <= lot[1];
               }

               double lo = Double.MAX_VALUE;
               double hi = -Double.MAX_VALUE;
               for (double[] k : new double[][]{{lot[0], lot[1]}, {lot[2], lot[1]}, {lot[0], lot[3]}, {lot[2], lot[3]}, {q[0], q[1]}}) {
                  clear &= !land.water(k[0], k[1]) && Fast.hypot(k[0] - siteX, k[1] - siteZ) <= COVE_KEEP;
                  double h = land.height(k[0], k[1]);
                  lo = Math.min(lo, h);
                  hi = Math.max(hi, h);
               }

               for (int k = 0; clear && k < base.streets().size(); k++) {
                  clear = base.streets().get(k).size() < 2 || !crosses(p.outline(), base.streets().get(k), 2.0);
               }

               if (clear && hi - lo <= CAMP_RISE) {
                  found = p;
                  taken.add(lot);
               }
            }
         }

         if (found != null) {
            out.add(found);
         }
      }

      return out;
   }

   /** The cove's careening yard (1m.16): looked for so far round its pier (blocks), the water at most CAREEN_SHORE off its box. */
   static final String CAREEN = "pirate_careening_yard";
   static final int CAREEN_REACH = 60;
   static final int CAREEN_SHORE = 3;

   /**
    * Whether a cove building's plot `p` at `q` stands clear (coveBuildings' rules): COVE_CLEAR off everything `taken`, its
    * corners and middle on dry ground within COVE_KEEP of the site and rising at most CAMP_RISE, off the hamlet's track.
    */
   private static boolean coveFits(TerrainSource land, CityPlan base, List<double[]> taken, CityPlan.Plot p, double[] q, double siteX, double siteZ) {
      double[] lot = Shapes.box(p.outline());
      boolean clear = true;
      for (double[] t : taken) {
         clear &= lot[2] + COVE_CLEAR <= t[0] || t[2] + COVE_CLEAR <= lot[0] || lot[3] + COVE_CLEAR <= t[1] || t[3] + COVE_CLEAR <= lot[1];
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (double[] k : new double[][]{{lot[0], lot[1]}, {lot[2], lot[1]}, {lot[0], lot[3]}, {lot[2], lot[3]}, {q[0], q[1]}}) {
         clear &= !land.water(k[0], k[1]) && Fast.hypot(k[0] - siteX, k[1] - siteZ) <= COVE_KEEP;
         double h = land.height(k[0], k[1]);
         lo = Math.min(lo, h);
         hi = Math.max(hi, h);
      }

      for (int k = 0; clear && k < base.streets().size(); k++) {
         clear = base.streets().get(k).size() < 2 || !crosses(p.outline(), base.streets().get(k), 2.0);
      }

      return clear && hi - lo <= CAMP_RISE;
   }

   /** Whether water lies within `reach` blocks round the box {x0, z0, x1, z1} (its rims looked over block by block). */
   private static boolean shoreWithin(TerrainSource land, double[] b, int reach) {
      for (int d = 1; d <= reach; d++) {
         for (double x = b[0] - d; x <= b[2] + d; x += 1.0) {
            if (land.water(x + 0.5, b[1] - d + 0.5) || land.water(x + 0.5, b[3] + d + 0.5)) {
               return true;
            }
         }

         for (double z = b[1] - d; z <= b[3] + d; z += 1.0) {
            if (land.water(b[0] - d + 0.5, z + 0.5) || land.water(b[2] + d + 0.5, z + 0.5)) {
               return true;
            }
         }
      }

      return false;
   }

   /** The cove's towers (1a.41): our small pillager watchtower, in the pirates' look (Prebuilt.COVE). */
   static final String COVE_TOWER = "pillager_watchtower_small";
   /** How far round the cove's hamlet middle (blocks) its towers are looked for; how far apart two stand. */
   static final int COVE_TOWER_REACH = 96;
   static final double COVE_TOWERS_APART = 40.0;
   /** A cove's hamlet with this many house lots or more is a bigger one: it gets two towers, the rest one. */
   static final int COVE_TOWERS_TWO = 8;

   /**
    * A cove's towers (the user's 29th list, 1a.41, "put 1 or 2 tower structures in cove settlement"; the pick "Pillager
    * tower, pirate look": 1 in small coves, 2 in bigger ones, on high ground facing the sea): on the highest dry spots of
    * the rings round the hamlet's spot (`mx`, `mz`) no steeper than CAMP_RISE over the box, COVE_CLEAR off everything `taken` (which
    * each adds to), clear of the hamlet's track and COVE_TOWERS_APART from each other, within COVE_KEEP of its site
    * (`siteX`, `siteZ`);
    * their fronts toward the sea (`seaX`, `seaZ`, a unit way from the hamlet's side to the cove's water pieces).
    */
   private static List<CityPlan.Plot> coveTowers(TerrainSource land, CityPlan base, List<double[]> taken, double siteX, double siteZ, double mx,
      double mz, double seaX, double seaZ) {
      List<CityPlan.Plot> out = new ArrayList<>();
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms(COVE_TOWER);
      if (rooms.length == 0) {
         return out;
      }

      long houses = base.plots().stream().filter(p -> "house".equals(p.use())).count();
      int want = houses >= COVE_TOWERS_TWO ? 2 : 1;
      List<double[]> stood = new ArrayList<>();
      while (out.size() < want) {
         CityPlan.Plot best = null;
         double[] bestAt = null;
         double top = -Double.MAX_VALUE;
         for (int r = COVE_RING; r <= COVE_TOWER_REACH; r += COVE_RING) {
            int steps = Math.max(8, (int)Math.round(2.0 * Math.PI * r / COVE_RING));
            for (int i = 0; i < steps; i++) {
               double a = 2.0 * Math.PI * i / steps;
               double x = mx + Math.cos(a) * r;
               double z = mz + Math.sin(a) * r;
               boolean apart = true;
               for (double[] s : stood) {
                  apart &= Fast.hypot(s[0] - x, s[1] - z) >= COVE_TOWERS_APART;
               }

               if (!apart) {
                  continue;
               }

               // (Its front toward the sea: coveBuilding turns the front in from `out`.)
               CityPlan.Plot p = coveBuilding(COVE_TOWER, new double[]{x, z, -seaX, -seaZ}, rooms[0]);
               double[] lot = Shapes.box(p.outline());
               boolean clear = true;
               for (double[] t : taken) {
                  clear &= lot[2] + COVE_CLEAR <= t[0] || t[2] + COVE_CLEAR <= lot[0] || lot[3] + COVE_CLEAR <= t[1] || t[3] + COVE_CLEAR <= lot[1];
               }

               double lo = Double.MAX_VALUE;
               double hi = -Double.MAX_VALUE;
               for (double[] k : new double[][]{{lot[0], lot[1]}, {lot[2], lot[1]}, {lot[0], lot[3]}, {lot[2], lot[3]}, {x, z}}) {
                  clear &= !land.water(k[0], k[1]) && Fast.hypot(k[0] - siteX, k[1] - siteZ) <= COVE_KEEP;
                  double h = land.height(k[0], k[1]);
                  lo = Math.min(lo, h);
                  hi = Math.max(hi, h);
               }

               for (int k = 0; clear && k < base.streets().size(); k++) {
                  clear = base.streets().get(k).size() < 2 || !crosses(p.outline(), base.streets().get(k), 2.0);
               }

               if (clear && hi - lo <= CAMP_RISE && lo > top) {
                  top = lo;
                  best = p;
                  bestAt = new double[]{x, z};
               }
            }
         }

         if (best == null) {
            break;
         }

         out.add(best);
         stood.add(bestAt);
         taken.add(Shapes.box(best.outline()));
      }

      return out;
   }

   /** Pirate building `kind` at a ring's spot {x, z, out x, out z}, `room` (its template's and the spare) round it, its front in. */
   private static CityPlan.Plot coveBuilding(String kind, double[] q, double[] room) {
      boolean alongX = Math.abs(q[2]) >= Math.abs(q[3]);
      int sx = (int)Math.ceil(alongX ? room[1] : room[0]);
      int sz = (int)Math.ceil(alongX ? room[0] : room[1]);
      int x0 = (int)Math.floor(q[0]) - sx / 2;
      int z0 = (int)Math.floor(q[1]) - sz / 2;
      List<double[]> facing;
      if (alongX) {
         double fx = q[2] > 0 ? x0 : x0 + sx;
         facing = List.of(new double[]{fx, z0}, new double[]{fx, z0 + sz});
      } else {
         double fz = q[3] > 0 ? z0 : z0 + sz;
         facing = List.of(new double[]{x0, fz}, new double[]{x0 + sx, fz});
      }

      return new CityPlan.Plot("landmark", kind, null, 1, "camp", CampPlanner.rect(x0 - 1, z0 - 1, x0 + sx, z0 + sz), facing, "none",
         CampPlanner.rect(x0, z0, x0 + sx - 1, z0 + sz - 1), List.of());
   }

   /** One of their buildings in the camp outside the wall at a ring's spot (so `front` wide, `depth` deep), its front toward the wall. */
   private static CityPlan.Plot campBuilding(PillagerKinds.Want w, double[] q, int front, int depth) {
      boolean alongX = Math.abs(q[2]) >= Math.abs(q[3]);
      // (Its template's room and the spare round it, as every cut lot has: a road's edge took a row of a cookhouse's.)
      int sx = (alongX ? depth : front) + (int)com.settlements2.core.world.Prebuilt.SPARE;
      int sz = (alongX ? front : depth) + (int)com.settlements2.core.world.Prebuilt.SPARE;
      int x0 = (int)Math.floor(q[0]) - sx / 2;
      int z0 = (int)Math.floor(q[1]) - sz / 2;
      List<double[]> facing;
      if (alongX) {
         double fx = q[2] > 0 ? x0 : x0 + sx;
         facing = List.of(new double[]{fx, z0}, new double[]{fx, z0 + sz});
      } else {
         double fz = q[3] > 0 ? z0 : z0 + sz;
         facing = List.of(new double[]{x0, fz}, new double[]{x0 + sx, fz});
      }

      // (Open country, no street to it: LandmarkSite's way in ends at its lot's edge, its door on the side nearest `facing`.)
      return new CityPlan.Plot("landmark", PillagerKinds.landmark(w), null, 1, "camp", CampPlanner.rect(x0 - 1, z0 - 1, x0 + sx, z0 + sz), facing, "none",
         CampPlanner.rect(x0, z0, x0 + sx - 1, z0 + sz - 1), List.of());
   }

   /** Whether a piece of the camp outside the wall stands free (see campOutside). */
   private static boolean campFree(CityPlan.Plot p, org.locationtech.jts.geom.Geometry wall, org.locationtech.jts.geom.Geometry far,
      org.locationtech.jts.index.quadtree.Quadtree busy, org.locationtech.jts.index.quadtree.Quadtree ways, TerrainSource land) {
      org.locationtech.jts.geom.Geometry lot = jtsShape(p.outline()).buffer(0);
      if (lot.distance(wall) < CAMP_OFF_WALL || !far.covers(lot)) {
         return false;
      }

      org.locationtech.jts.geom.Geometry room = lot.buffer(CAMP_GAP, 2);
      for (Object b : busy.query(room.getEnvelopeInternal())) {
         if (room.intersects((org.locationtech.jts.geom.Geometry)b)) {
            return false;
         }
      }

      org.locationtech.jts.geom.Geometry body = jtsShape(p.footprint()).buffer(0);
      org.locationtech.jts.geom.Envelope reach = new org.locationtech.jts.geom.Envelope(body.getEnvelopeInternal());
      reach.expandBy(4.0);
      for (Object w : ways.query(reach)) {
         if (body.distance((org.locationtech.jts.geom.Geometry)w) < 4.0) {
            return false;
         }
      }

      double[] b = Shapes.box(p.footprint());
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (double[] k : new double[][]{{b[0], b[1]}, {b[2], b[1]}, {b[0], b[3]}, {b[2], b[3]}, {(b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0}}) {
         if (land.water(k[0], k[1])) {
            return false;
         }

         double h = land.height(k[0], k[1]);
         lo = Math.min(lo, h);
         hi = Math.max(hi, h);
      }

      return hi - lo <= CAMP_RISE;
   }

   private static org.locationtech.jts.geom.Polygon jtsShape(List<double[]> line) {
      org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[line.size() + 1];
      for (int i = 0; i < line.size(); i++) {
         c[i] = new org.locationtech.jts.geom.Coordinate(line.get(i)[0], line.get(i)[1]);
      }

      c[line.size()] = c[0];
      return com.settlements2.core.city.fabric.Geo.F.createPolygon(c);
   }

   private static List<double[]> toBlocks(List<com.settlements2.core.watabou.geom.Point> pts) {
      List<double[]> out = new ArrayList<>();
      for (com.settlements2.core.watabou.geom.Point p : pts) {
         out.add(new double[]{p.x, p.y});
      }

      return out;
   }

   private static double toSegment(com.settlements2.core.watabou.geom.Point p, com.settlements2.core.watabou.geom.Point a,
      com.settlements2.core.watabou.geom.Point b) {
      double dx = b.x - a.x;
      double dz = b.y - a.y;
      double len = dx * dx + dz * dz;
      double t = len < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dz) / len));
      return Fast.hypot(p.x - a.x - dx * t, p.y - a.y - dz * t);
   }

   /** Whether a point stands inside the plan's walls (anywhere, unwalled). */
   private static boolean walledIn(CityPlan plan, double x, double z) {
      boolean any = false;
      for (CityPlan.Wall w : plan.walls()) {
         if (w.line() != null && w.line().size() >= 3) {
            any = true;
            if (Shapes.inside(w.line(), x, z)) {
               return true;
            }
         }
      }

      return !any;
   }

   /**
    * The fortress and the citadel (the redesign's steps 3 and 4; the user's picks citadel_3 and pillager_kinds): a market
    * town's plan or a town's, walled (its town wall), no castle and no nobles' mansion; Gemini's buildings in place of its
    * landmarks, the captain's mansion nearest the market square (Landmarks.pillagers), the fighting pit on the square; a
    * tent on every lot inside the walls that holds one (TENTED), its chiefs' gers on those nearest the middle. The
    * citadel's fort (the pick "B: walled fort ~150") by the market square (Landmarks.pillagerFort): a square inner wall
    * (fortWall), its gate toward the square, its inside laid out anew (fortInside), the town's lots, streets, lanes, small
    * squares and trees in it and under its wall gone, and a way out of its gate to the town's streets where it opens on
    * none (approach). Nothing else of the villagers' town stays: its stalls, fields, works, the lots outside the walls
    * and the landmarks there go (a keep list, not a drop list).
    */
   private static CityPlan walled(TerrainSource land, double x, double z, Tier tier, long seed, CityPlanner cities) {
      List<String> kinds = new ArrayList<>();
      Map<String, double[]> rooms = new HashMap<>();
      List<PillagerKinds.Want> all = new ArrayList<>();
      if (PillagerKinds.centre(tier) != null) {
         all.add(PillagerKinds.centre(tier));
      }

      all.addAll(PillagerKinds.wants(tier));
      // (The captain's mansion first, nearest the market square: the fortress's centre, the citadel's next to its fort.)
      all.sort(java.util.Comparator.comparingInt(w -> w.kind() == PillagerKinds.CAPTAIN_MANSION ? 0 : 1));
      PillagerKinds.Want pit = null;
      List<PillagerKinds.Want> campWants = new ArrayList<>();
      for (PillagerKinds.Want w : all) {
         // (The fighting pit on the market square, as the war camp's command tent on its green: the pick's "the green or
         // market square: the fighting pit".)
         if (w.kind() == PillagerKinds.FIGHTING_PIT) {
            pit = w;
            continue;
         }

         // (The cookhouses and the ravager stables in the camp outside the town wall, campOutside.)
         if (CAMP_KINDS.contains(w.kind())) {
            campWants.add(w);
            continue;
         }

         want(kinds, rooms, w);
      }

      // (A trough by the fighting pit besides those by the stables, cut by the square with its supply depot and well:
      // the user's pick for 1a.3, "A well and trough".)
      if (pit != null) {
         want(kinds, rooms, new PillagerKinds.Want(PillagerKinds.TROUGH, false, 1));
      }

      List<String> fortKinds = new ArrayList<>();
      boolean citadel = tier == Tier.CITADEL;
      if (citadel) {
         want(fortKinds, rooms, new PillagerKinds.Want(PillagerKinds.WARLORDS_FORT, true, 1));
         for (PillagerKinds.Want w : PillagerKinds.CITADEL_FORT_INSIDE) {
            want(fortKinds, rooms, w);
         }
      }

      CityPlanner.Planned planned = cities.planPillagers(land, x, z, tier, seed, kinds, rooms, fortKinds, citadel ? PillagerKinds.CITADEL_FORT : 0.0,
         citadel ? CITADEL_WIDE : FORTRESS_WIDE);
      CityPlan base = planned.blocks();
      // (The fort's wall's line in blocks, {x0, z0, x1, z1}.)
      double[] fort = null;
      if (planned.model().fabric != null && planned.model().fabric.pillagerFort != null) {
         List<double[]> f = new ArrayList<>();
         for (com.settlements2.core.watabou.geom.Point q : planned.model().fabric.pillagerFort) {
            f.add(new double[]{planned.site().bx(q), planned.site().bz(q)});
         }

         double[] b = Shapes.box(f);
         fort = new double[]{Math.round(b[0]) + 0.5, Math.round(b[1]) + 0.5, Math.round(b[2]) + 0.5, Math.round(b[3]) + 0.5};
      }

      double band = com.settlements2.core.city.fabric.Landmarks.FORT_WALL / 2.0 + 1.5;
      // (The market square: the town's main one, its plaza, where it has one (a town has a second market lot, which took
      // the pit and the fort's gate, 2026-11-04); else the market lot nearest its middle.)
      double[] middle = {base.centreX(), base.centreZ()};
      List<double[]> plaza = null;
      if (planned.model().plaza != null && planned.model().plaza.shape != null && !planned.model().plaza.shape.isEmpty()) {
         List<double[]> pl = new ArrayList<>();
         plaza = pl;
         for (com.settlements2.core.watabou.geom.Point q : planned.model().plaza.shape) {
            pl.add(new double[]{planned.site().bx(q), planned.site().bz(q)});
         }

         double[] b = Shapes.box(pl);
         middle = new double[]{(b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0};
      }

      CityPlan.Plot market = null;
      double nearest = Double.MAX_VALUE;
      for (CityPlan.Plot p : base.plots()) {
         if ("market".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3) {
            double d = Shapes.inside(p.outline(), middle[0], middle[1]) ? 0.0 : distance(Shapes.box(p.outline()), middle);
            market = d < nearest ? p : market;
            nearest = Math.min(nearest, d);
         }
      }

      if (market != null && (planned.model().plaza == null || nearest > 0.0)) {
         double[] box = Shapes.box(market.outline());
         middle = new double[]{(box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0};
      }

      // (The fort's wall and the way out of its gate, and the town's lots they take: in the fort, under its wall, on
      // the way.)
      CityPlan.Wall fortWall = fort == null ? null : fortWall(fort, middle, base.streets(), base.squares());
      List<double[]> approach = null;
      if (fortWall != null) {
         double[] g = fortWall.gates().get(0);
         double[] out = g[1] == fort[1] ? new double[]{0, -1} : g[1] == fort[3] ? new double[]{0, 1} : g[0] == fort[0] ? new double[]{-1, 0}
            : new double[]{1, 0};
         approach = approach(g, out, outside(base.streets(), fort, band), base.squares());
         // (Never over one of their buildings: then none.)
         for (CityPlan.Plot p : base.plots()) {
            if (approach != null && p.landmark() != null && p.landmark().startsWith(com.settlements2.core.city.fabric.Landmarks.PILLAGER)
               && p.outline() != null && p.outline().size() >= 3 && crosses(p.outline(), approach, 3.0)) {
               approach = null;
            }
         }
      }
      List<double[]> way = approach;
      double[] f = fort;
      java.util.function.Predicate<CityPlan.Plot> taken = p -> f != null && p.outline() != null && p.outline().size() >= 3
         && (!clear(p.outline(), f, band) || way != null && crosses(p.outline(), way, 3.0));

      // (Each lot's tent in the middle of its outline, else of its house's footprint, where the whole tent fits the lot,
      // the big one (7 x 7) else a narrow one (TENT_NARROW): tents of neighbouring lots so never meet. Open toward its
      // street, toward the middle where it has no frontage. Spots {x, z, across, toward x, toward z}.)
      double[] m = middle;
      Map<CityPlan.Plot, int[]> spots = new HashMap<>();
      for (CityPlan.Plot p : base.plots()) {
         if (!TENTED.contains(p.use()) || p.landmark() != null || p.outline() == null || p.outline().size() < 3 || taken.test(p)) {
            continue;
         }

         int fx = (int)Math.floor(m[0]);
         int fz = (int)Math.floor(m[1]);
         if (p.front() != null && p.front().size() >= 2) {
            double[] a = p.front().get(0);
            double[] b = p.front().get(1);
            fx = (int)Math.floor((a[0] + b[0]) / 2.0);
            fz = (int)Math.floor((a[1] + b[1]) / 2.0);
         }

         double sx = 0.0;
         double sz = 0.0;
         for (double[] v : p.outline()) {
            sx += v[0];
            sz += v[1];
         }

         List<int[]> tries = new ArrayList<>();
         tries.add(new int[]{(int)Math.floor(sx / p.outline().size()), (int)Math.floor(sz / p.outline().size())});
         if (p.footprint() != null) {
            double[] box = Shapes.box(p.footprint());
            tries.add(new int[]{(int)Math.floor((box[0] + box[2]) / 2.0), (int)Math.floor((box[1] + box[3]) / 2.0)});
         }

         look:
         for (int wide : new int[]{CampPlanner.TENT_WIDE, TENT_NARROW}) {
            for (int[] t : tries) {
               if (walledIn(base, t[0] + 0.5, t[1] + 0.5) && fits(p.outline(), tentBox(wide, fx, fz, t[0], t[1]))) {
                  spots.put(p, new int[]{t[0], t[1], wide, fx, fz});
                  break look;
               }
            }
         }
      }

      List<CityPlan.Plot> chiefs = spots.keySet().stream().filter(q -> holds(q.outline(), spots.get(q)[0], spots.get(q)[1], CampPlanner.GER))
         .sorted(java.util.Comparator.comparingDouble(q -> Fast.hypot(spots.get(q)[0] - m[0], spots.get(q)[1] - m[1]))).limit(CHIEFS).toList();
      // (One in three of the tents inside the walls stays, the chiefs' gers and those nearest their buildings; the other
      // two in three camp outside the town wall (campOutside), their lots the camp's open ground: the user's picks of
      // 2026-11-04, "put most tents outside", "About 2 in 3".)
      List<double[]> halls = new ArrayList<>();
      for (CityPlan.Plot p : base.plots()) {
         if (p.landmark() != null && p.landmark().startsWith(com.settlements2.core.city.fabric.Landmarks.PILLAGER) && p.footprint() != null
            && p.footprint().size() >= 3) {
            halls.add(Shapes.box(p.footprint()));
         }
      }

      if (fort != null) {
         halls.add(fort);
      }

      // (Those within PIT_RING of the fighting pit's square first, a ring of onlookers' tents round it: the user's picks
      // for 1a.3, "A ring of tents", "Campfires with seats"; PIT_FIRES of them, every other nearest, campfires.)
      double[] square = middle;
      boolean ringed = pit != null && market != null;
      List<CityPlan.Plot> rest = base.plots().stream().filter(q -> spots.containsKey(q) && !chiefs.contains(q))
         .sorted(java.util.Comparator.comparingDouble(q -> (ringed && Fast.hypot(spots.get(q)[0] - square[0], spots.get(q)[1] - square[1]) <= PIT_RING ? 0.0
            : 1e6) + toBoxes(halls, spots.get(q)[0] + 0.5, spots.get(q)[1] + 0.5))).toList();
      int stay = Math.min(rest.size(), Math.max(0, (int)Math.round(spots.size() / 3.0) - chiefs.size()));
      int out = rest.size() - stay;
      for (CityPlan.Plot q : rest.subList(stay, rest.size())) {
         spots.remove(q);
      }

      java.util.Set<CityPlan.Plot> fires = new java.util.HashSet<>();
      if (ringed) {
         List<CityPlan.Plot> near = rest.subList(0, stay).stream().filter(q -> Fast.hypot(spots.get(q)[0] - square[0], spots.get(q)[1] - square[1]) <= PIT_RING)
            .sorted(java.util.Comparator.comparingDouble(q -> Fast.hypot(spots.get(q)[0] - square[0], spots.get(q)[1] - square[1]))).toList();
         for (int i = 1; i < near.size() && fires.size() < PIT_FIRES; i += 2) {
            fires.add(near.get(i));
         }
      }
      List<CityPlan.Plot> plots = new ArrayList<>();
      for (CityPlan.Plot p : base.plots()) {
         if (p.landmark() != null && p.landmark().startsWith(com.settlements2.core.city.fabric.Landmarks.PILLAGER)) {
            plots.add(p);
            continue;
         }

         // (None in the fort nor under its wall nor on the way out of its gate: those lots go, its own laid out after.)
         if (taken.test(p)) {
            continue;
         }

         // A tent (a chief's ger) where the town's house or garden was, on the town's whole lot: the lot's ground the
         // camp's (grass, the tent's floor coarse dirt), levelled as the town's was, and only the streets left between
         // the lots (ChunkLayout.paving: a camp's dirt paths).
         int[] spot = spots.get(p);
         if (spot != null) {
            List<CityPlan.Plot> one = new ArrayList<>();
            if (fires.contains(p)) {
               // (A campfire with its four log seats where the tent would stand, its lot the camp's ground.)
               plots.add(new CityPlan.Plot("campfire", null, null, 1, "camp", p.outline(), null, null, CampPlanner.rect(spot[0], spot[1], spot[0], spot[1]), List.of()));
               continue;
            } else if (chiefs.contains(p)) {
               CampPlanner.round(one, "ger", spot[0], spot[1], CampPlanner.GER);
            } else if (jtsShape(p.outline()).buffer(0).getArea() >= FILL_SPLIT) {
               // (A big lot's tent not alone on it: the lot filled, 1a.39; a dark house where it holds one since 1m.35, the
               // pick "Half; houses + 1 barracks", else tents.)
               plots.addAll(fill(p, middle, true));
               continue;
            } else {
               CampPlanner.faced(one, "tent", spot[2], CampPlanner.TENT_LONG, spot[3], spot[4], spot[0], spot[1]);
            }

            CityPlan.Plot t = one.get(0);
            plots.add(new CityPlan.Plot(t.use(), null, null, t.storeys(), t.ward(), p.outline(), t.front(), t.faces(), t.footprint(), List.of()));
            continue;
         }

         // The town's other lots inside the walls: filled (1a.39), a dark house on a big house lot, else tents on a grid
         // of the lot, the rest the camp's open ground (its "yard", grass); none outside.
         if (TENTED.contains(p.use()) && p.landmark() == null && p.outline() != null && p.outline().size() >= 3) {
            double[] box = Shapes.box(p.outline());
            if (walledIn(base, (box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0)) {
               plots.addAll(fill(p, middle, true));
            }
         }
      }

      if (pit != null && market != null) {
         // (Off the way out of the fort's gate, which crosses the square to the town's streets: the large pit else the
         // small one, 2026-11-04.)
         CityPlan.Plot lot = pitLot(pit, market, middle, way, f, band, base.walls(), plots);
         if (lot == null && pit.large()) {
            lot = pitLot(new PillagerKinds.Want(pit.kind(), false, pit.count()), market, middle, way, f, band, base.walls(), plots);
         }

         if (lot != null) {
            plots.add(lot);
         }
      }

      // (The fort: its wall, its inside, and the town's streets, lanes, small squares and trees there taken off at its
      // wall; the market square's edge may run into it.)
      List<CityPlan.Wall> walls = new ArrayList<>(base.walls());
      List<List<double[]>> streets = base.streets();
      List<List<double[]>> lanes = base.lanes();
      List<List<double[]>> squares = base.squares();
      List<double[]> trees = base.trees();
      if (fort != null) {
         walls.add(fortWall);
         streets = outside(base.streets(), fort, band);
         lanes = outside(base.lanes(), fort, band);
         squares = base.squares().stream().filter(q -> {
            double[] b = Shapes.box(q);
            return b[0] < f[0] - band || b[2] > f[2] + band || b[1] < f[1] - band || b[3] > f[3] + band;
         }).toList();
         trees = base.trees().stream().filter(t -> t[0] < f[0] - band || t[0] > f[2] + band || t[1] < f[1] - band || t[1] > f[3] + band).toList();
         fortInside(fort, fortWall.gates().get(0), plots, streets);
         if (approach != null) {
            streets.add(approach);
         }
      }

      // (The fighting pit's ring on its square's open ground, after the tents kept round it: 1a.3, pitRing.)
      for (CityPlan.Plot q : new ArrayList<>(plots)) {
         if (q.landmark() != null && q.landmark().startsWith("pillager_" + PillagerKinds.FIGHTING_PIT.id() + "_") && q.footprint() != null) {
            double[] box = Shapes.box(q.footprint());
            List<List<double[]>> ways = new ArrayList<>(streets);
            ways.addAll(lanes);
            ways.addAll(base.roads());
            pitRing(plots, base, box, ways);
         }
      }

      // (The camp's yards inside the town wall and its wide bare ground, tents on them: 1a.39; the town's trees under
      // them gone.)
      List<CityPlan.Plot> open = new ArrayList<>(fillYards(base, plots, middle));
      plots.addAll(open);
      List<CityPlan.Plot> wide = fillOpen(base, plots, walls, fort, band, way, plaza, middle);
      open.addAll(wide);
      plots.addAll(wide);
      if (!open.isEmpty()) {
         trees = trees.stream().filter(t -> open.stream().noneMatch(q -> "tent".equals(q.use()) && Shapes.inside(q.outline(), t[0], t[1]))).toList();
      }

      // (The camp outside the town wall: the tents gone from inside, the cookhouses and ravager stables; the town's trees
      // under it gone.)
      // (A citadel's camp outside its town wall half as many tents: the 39th list's 1k.2, the user, 2026-11-14: "less camps
      // (half) outside the outer wall of pillager citadel settlements"; the others gone, a fortress's as before.)
      List<CityPlan.Plot> camp = campOutside(base, plots, land, citadel ? out / 2 : out, campWants, seed);
      plots.addAll(camp);
      if (!camp.isEmpty()) {
         trees = trees.stream().filter(t -> camp.stream().noneMatch(q -> Shapes.inside(q.outline(), t[0], t[1]))).toList();
      }

      // (The citadel's town wall a palisade, 1.0's pillager style, on the stone wall's own line with its gates, and no
      // outer palisade: the 35th list's 1g.1, the user's pick "palisade + fort", "remove the second stone wall ... and move
      // the palisade wall into the place of the middle stone wall ... so only 1 stone wall and 1 palliside remains". The
      // fort's square keeps its stone wall. A citadel with no room for its fort keeps its town wall in stone and the
      // palisade round it, one of each still.)
      if (citadel && fortWall != null) {
         for (int i = 0; i < walls.size(); i++) {
            CityPlan.Wall w = walls.get(i);
            if (w != fortWall && ("outer".equals(w.kind()) || "ring".equals(w.kind()))) {
               walls.set(i, new CityPlan.Wall("palisade", w.line(), w.sections(), List.of(), w.gates()));
            }
         }
      } else if (citadel) {
         CityPlan.Wall ring = outerPalisade(base, plots, land);
         if (ring != null) {
            walls.add(ring);
         }
      }

      // (The pillagers' tier, not the villagers' town's: the builders, the names and the spawns read it.)
      return new CityPlan(base.archetype(), tier.id, base.centreX(), base.centreZ(), base.unit(), walls, streets, base.roads(),
         base.bridges(), base.wards(), base.quarters(), plots, lanes, squares, trees);
   }

   public static CityPlan plan(TerrainSource land, double x, double z, Tier tier, long seed) {
      if (tier == Tier.COVE) {
         return cove(land, x, z, seed);
      }

      VillagePlan v = VillagePlanner.pillagers(land, x, z, tier, seed);
      CityPlan base = CityPlan.ofVillage(v, tier);
      List<CityPlan.Plot> plots = new ArrayList<>();
      double[] middle = {base.centreX(), base.centreZ()};
      if (!base.squares().isEmpty()) {
         double[] green = Shapes.box(base.squares().get(0));
         middle = new double[]{(green[0] + green[2]) / 2.0, (green[1] + green[3]) / 2.0};
      }

      // (The chiefs' gers in war camps and up, PillagerKinds.gers: the houses nearest the middle.)
      List<CityPlan.Plot> chiefs = new ArrayList<>();
      if (PillagerKinds.gers(tier)) {
         double[] m = middle;
         base.plots().stream().filter(q -> "house".equals(q.use()) && q.footprint() != null)
            .sorted(java.util.Comparator.comparingDouble(q -> distance(Shapes.box(q.footprint()), m))).limit(CHIEFS).forEach(chiefs::add);
      }

      // (A bandits' hideout (P-11, in the woods): tents where the hamlet's houses stood, the one nearest the fire the
      // chief's (ChunkLayout's leader: his chest holds the map to the stash). No log shacks and no lookout since the
      // user's 29th list, 1a.38: "just use tents and basic pillager structures in hideouts and other small pillager
      // settlements, i dont like the small tower or wooden structures u made".)
      boolean hideout = tier == Tier.HIDEOUT;
      CityPlan.Plot chief = null;
      CityPlan.Plot lookout = null;
      if (hideout) {
         double[] m = middle;
         List<CityPlan.Plot> houses = base.plots().stream().filter(q -> "house".equals(q.use()) && q.footprint() != null && q.front() != null
            && q.front().size() >= 2).sorted(java.util.Comparator.comparingDouble(q -> distance(Shapes.box(q.footprint()), m))).toList();
         chief = houses.isEmpty() ? null : houses.get(0);
      }

      // (The public works, 1a.23, in place of house lots' tents: lots the plan already has, so nothing round the buildings
      // moves; a lot cut for each moved the ground by them, and an outpost's jail or cookhouse stood empty.)
      List<CityPlan.Plot> skip = new ArrayList<>(chiefs);
      skip.add(lookout);
      skip.add(chief);
      // (The fighting pit's middle: its well and trough on the house lots nearest it, a ring of tents and campfires round
      // it, pitRing; 1a.3.)
      double[] pitAt = null;
      double[] pitBox = null;
      for (CityPlan.Plot q : base.plots()) {
         if (q.landmark() != null && q.landmark().startsWith("pillager_" + PillagerKinds.FIGHTING_PIT.id() + "_") && q.footprint() != null) {
            double[] box = Shapes.box(q.footprint());
            pitAt = new double[]{(box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0};
            pitBox = box;
         }
      }

      Map<CityPlan.Plot, String> works = works(base, tier, middle, pitAt, skip);
      List<CityPlan.Plot> workPlots = new ArrayList<>();
      for (CityPlan.Plot p : base.plots()) {
         if (works.containsKey(p)) {
            // (A square at the tent's spot, its front toward the road, as the tent's: the village's lots slant with
            // their road and seldom hold a template's square, which turns only by quarters. Open country: its way in
            // ends at its lot's edge, as the camp's buildings' outside a wall.)
            double[] box = Shapes.box(p.footprint());
            double[] a = p.front().get(0);
            double[] b = p.front().get(1);
            List<CityPlan.Plot> one = new ArrayList<>();
            CampPlanner.faced(one, "landmark", WORK_WIDE, WORK_DEEP, (int)Math.floor((a[0] + b[0]) / 2.0), (int)Math.floor((a[1] + b[1]) / 2.0),
               (int)Math.floor((box[0] + box[2]) / 2.0), (int)Math.floor((box[1] + box[3]) / 2.0));
            CityPlan.Plot t = one.get(0);
            CityPlan.Plot work = new CityPlan.Plot("landmark", works.get(p), null, 1, "camp", t.outline(), t.front(), "none", t.footprint(), List.of());
            plots.add(work);
            workPlots.add(work);
            continue;
         }

         if (chiefs.contains(p)) {
            double[] box = Shapes.box(p.footprint());
            CampPlanner.round(plots, "ger", (int)Math.floor((box[0] + box[2]) / 2.0), (int)Math.floor((box[1] + box[3]) / 2.0), CampPlanner.GER);
            continue;
         }

         if (p == lookout) {
            double[] box = Shapes.box(p.footprint());
            CampPlanner.square(plots, "lookout", (int)Math.floor((box[0] + box[2]) / 2.0), (int)Math.floor((box[1] + box[3]) / 2.0), CampPlanner.LOOKOUT);
            continue;
         }

         // A tent where the village's house stood, its open end toward its road (a hideout's shack, the same way).
         if ("house".equals(p.use()) && p.footprint() != null && p.front() != null && p.front().size() >= 2) {
            double[] box = Shapes.box(p.footprint());
            int px = (int)Math.floor((box[0] + box[2]) / 2.0);
            int pz = (int)Math.floor((box[1] + box[3]) / 2.0);
            double[] a = p.front().get(0);
            double[] b = p.front().get(1);
            int fx = (int)Math.floor((a[0] + b[0]) / 2.0);
            int fz = (int)Math.floor((a[1] + b[1]) / 2.0);
            if (hideout) {
               // (The chief's tent first: ChunkLayout takes the plan's first tent for the leader's.)
               List<CityPlan.Plot> one = new ArrayList<>();
               CampPlanner.faced(one, "tent", CampPlanner.TENT_WIDE, CampPlanner.TENT_LONG, fx, fz, px, pz);
               plots.add(p == chief ? 0 : plots.size(), one.get(0));
            } else {
               CampPlanner.faced(plots, "tent", CampPlanner.TENT_WIDE, CampPlanner.TENT_LONG, fx, fz, px, pz);
            }

            continue;
         }

         // (No villagers' gardens, nor the green's well and benches: the tower stands on it.)
         if ("garden".equals(p.use()) || "village_green".equals(p.landmark())) {
            continue;
         }

         // (An outpost's buildings open to the land round them, as its public works: their ways in end at their lots' edges,
         // their paths on to the street over the grass (ChunkLayout.structurePath), since its ground off the streets is no
         // longer a street round every lot (GroundPlan, the 39th list's 1k.7).)
         if (tier == Tier.OUTPOST && p.landmark() != null && p.landmark().startsWith("pillager_")) {
            plots.add(new CityPlan.Plot(p.use(), p.landmark(), p.crop(), p.storeys(), p.ward(), p.outline(), p.front(), "none", p.footprint(), p.sheds()));
            continue;
         }

         plots.add(p);
      }

      // (A tent whose plot runs into a public work's gives way, as to a gatehouse: a midden's plot a tent took two rows of
      // held no site.)
      plots.removeIf(q -> "tent".equals(q.use()) && workPlots.stream().anyMatch(w -> overlap(Shapes.box(q.outline()), Shapes.box(w.outline()))));

      // The centre (pillager_kinds): the outpost's vanilla watchtower (P-4) in the middle of its green, the war camp's
      // big command tent there, the scout camp's fire in the middle of its row.
      int mx = (int)Math.floor(middle[0]);
      int mz = (int)Math.floor(middle[1]);
      if (tier == Tier.OUTPOST && v.green != null) {
         CampPlanner.square(plots, "tower", mx, mz, CampPlanner.TOWER);
      }

      PillagerKinds.Want centre = PillagerKinds.centre(tier);
      if (centre != null && v.green != null) {
         int w = centre.kind().front(centre.large());
         int d = centre.kind().depth(centre.large());
         int x0 = mx - w / 2;
         int z0 = mz - d / 2;
         List<double[]> fp = CampPlanner.rect(x0, z0, x0 + w - 1, z0 + d - 1);
         plots.add(new CityPlan.Plot("landmark", PillagerKinds.landmark(centre), null, 1, "camp", CampPlanner.rect(x0 - 1, z0 - 1, x0 + w, z0 + d), List.of(
            new double[]{x0, z0}, new double[]{x0 + w, z0}), "square", fp, List.of()));
      }

      if (pitAt != null) {
         List<List<double[]>> ways = new ArrayList<>(base.streets());
         ways.addAll(base.roads());
         ways.addAll(base.lanes());
         pitRing(plots, base, pitBox, ways);
      }

      if (tier == Tier.SCOUT_CAMP || hideout) {
         plots.add(new CityPlan.Plot("campfire", null, null, 1, "camp", CampPlanner.rect(mx - 3, mz - 3, mx + 3, mz + 3), null, null,
            CampPlanner.rect(mx, mz, mx, mz), List.of()));
      }

      // The hideout's stash (P-11): a chest buried STASH_NEAR to STASH_FAR out from the fire, off the water, the lots and
      // the road (else the first dry spot drawn).
      if (hideout) {
         Rnd rnd = StageRandom.of(seed, "hideout stash");
         int[] spot = null;
         for (int k = 0; k < 24; k++) {
            double a = rnd.nextFloat() * Math.PI * 2.0;
            int d = rnd.nextInt(CampPlanner.STASH_NEAR, CampPlanner.STASH_FAR + 1);
            int px = mx + (int)Math.round(Math.cos(a) * d);
            int pz = mz + (int)Math.round(Math.sin(a) * d);
            if (land.water(px + 0.5, pz + 0.5)) {
               continue;
            }

            boolean open = true;
            for (CityPlan.Plot q : base.plots()) {
               open &= q.outline() == null || q.outline().size() < 3 || !Shapes.inside(q.outline(), px + 0.5, pz + 0.5) && Shapes.polyline(px + 0.5, pz + 0.5,
                  closed(q.outline())) > 2.0;
            }

            for (List<List<double[]>> ways : List.of(base.streets(), base.lanes())) {
               for (List<double[]> w : ways) {
                  open &= w.size() < 2 || Shapes.polyline(px + 0.5, pz + 0.5, w) > 4.0;
               }
            }

            spot = open || spot == null ? new int[]{px, pz} : spot;
            if (open) {
               break;
            }
         }

         if (spot != null) {
            plots.add(new CityPlan.Plot("stash", null, null, 1, "camp", CampPlanner.rect(spot[0] - 1, spot[1] - 1, spot[0] + 1, spot[1] + 1), null, null,
               CampPlanner.rect(spot[0], spot[1], spot[0], spot[1]), List.of()));
         }
      }

      // (A hideout is hidden: its road only a track HIDEOUT_TRACK past its farthest piece, not the hamlet's road on.)
      List<List<double[]>> streets = base.streets();
      if (hideout) {
         double reach = 0.0;
         for (CityPlan.Plot q : plots) {
            if (!"stash".equals(q.use()) && q.outline() != null) {
               for (double[] c : q.outline()) {
                  reach = Math.max(reach, Fast.hypot(c[0] - middle[0], c[1] - middle[1]));
               }
            }
         }

         streets = new ArrayList<>();
         for (List<double[]> st : base.streets()) {
            streets.addAll(within(st, middle, reach + HIDEOUT_TRACK));
         }
      }

      return new CityPlan(base.archetype(), base.tier(), base.centreX(), base.centreZ(), base.unit(), base.walls(), streets, base.roads(),
         base.bridges(), base.wards(), base.quarters(), plots, base.lanes(), base.squares(), base.trees());
   }

   /**
    * The house lots the public works leave to tents: the first tent is the leader's, with the site's loot chest
    * (ChunkLayout.houses); 1k.7's outposts, three times the buildings, gave their works every house lot but one in three
    * of them and lost the chest. Outposts only: the other sites' works as before.
    */
   static final int TENTS_KEPT = 3;

   /**
    * The village-planned sites' public works (1a.23: PillagerKinds.work) on its house lots, each lot by the landmark it
    * takes: the well and trough on the house nearest the fighting pit `pit` (null: none), else the well nearest the middle, the latrine pits and middens three quarters of the way out (by
    * the palisade, not on it).
    */
   static Map<CityPlan.Plot, String> works(CityPlan base, Tier tier, double[] middle, double[] pit, List<CityPlan.Plot> skip) {
      Map<CityPlan.Plot, String> out = new java.util.LinkedHashMap<>();
      List<CityPlan.Plot> houses = new ArrayList<>(base.plots().stream().filter(q -> "house".equals(q.use()) && q.footprint() != null && q.front() != null
         && q.front().size() >= 2 && !skip.contains(q)).sorted(java.util.Comparator.comparingDouble(q -> distance(Shapes.box(q.footprint()), middle)))
         .toList());
      for (PillagerKinds.Want w : PillagerKinds.wants(tier)) {
         if (!PillagerKinds.work(w.kind())) {
            continue;
         }

         // (By the fighting pit where the site has one, its well and trough (1a.3): the house lot nearest it.)
         boolean byPit = pit != null && (w.kind() == PillagerKinds.WELL || w.kind() == PillagerKinds.TROUGH);
         for (int i = 0; i < w.count() && houses.size() > (tier == Tier.OUTPOST ? TENTS_KEPT : 0); i++) {
            CityPlan.Plot q = byPit ? houses.stream().min(java.util.Comparator.comparingDouble(h -> distance(Shapes.box(h.footprint()), pit))).get()
               : w.kind() == PillagerKinds.WELL ? houses.get(0) : houses.get((int)Math.floor((houses.size() - 1) * 0.75));
            out.put(q, PillagerKinds.landmark(w));
            houses.remove(q);
         }
      }

      return out;
   }

   /**
    * A public work's plot in a village-planned site, so many blocks across its front and deep (a tent's 7 x 7, a block
    * deeper: LandmarkSite's least site, 7 deep, 8 in hot lands).
    */
   static final int WORK_WIDE = 7;
   static final int WORK_DEEP = 8;

   /** How far (blocks) a cove's shacks keep off its shore pieces, and its hamlet's row stands back from its site. */
   static final double COVE_CLEAR = 3.0;
   static final double COVE_INLAND = 40.0;

   /**
    * A pirates' cove (P-12, on the sea coast; step 7b, 2026-11-04): the cove's pieces on the shore laid first from the
    * site, as before (CampPlanner: PC-1..11, the careened ship, the rum tavern, the battery, the gallows, the shacks on
    * stilts, the store, the captain's house (his chest with the map), the crow's nest, the pier, the boardwalk, the wreck,
    * the cave, the fire and the stash), then a hamlet's row of rough shacks on its house lots that keep COVE_CLEAR off
    * them and off the water, its road a track as the hideout's.
    */
   private static CityPlan cove(TerrainSource land, double x, double z, long seed) {
      CityPlan shore = CampPlanner.plan(land, x, z, Tier.COVE, seed);
      // (The hamlet's row COVE_INLAND back from the site, away from the cove's pieces on the water (its pier, boardwalk,
      // wreck): on the site it met the shore pieces and lost its shacks to them.)
      double sx = 0.0;
      double sz = 0.0;
      int wet = 0;
      for (CityPlan.Plot q : shore.plots()) {
         if (com.settlements2.core.world.Camps.COVE_WATER.contains(q.use()) && q.footprint() != null) {
            double[] box = Shapes.box(q.footprint());
            sx += (box[0] + box[2]) / 2.0 - x;
            sz += (box[1] + box[3]) / 2.0 - z;
            wet++;
         }
      }

      double away = Fast.hypot(sx, sz);
      double hx = wet == 0 || away == 0.0 ? x : x - sx / away * COVE_INLAND;
      double hz = wet == 0 || away == 0.0 ? z : z - sz / away * COVE_INLAND;
      CityPlan base = CityPlan.ofVillage(VillagePlanner.pillagers(land, hx, hz, Tier.COVE, seed), Tier.COVE);
      List<double[]> taken = new ArrayList<>();
      for (CityPlan.Plot q : shore.plots()) {
         if (q.outline() != null && q.outline().size() >= 3) {
            taken.add(Shapes.box(q.outline()));
         }
      }

      List<CityPlan.Plot> plots = new ArrayList<>(shore.plots());
      // (Gemini's pirate buildings first, round the hamlet's middle: the shacks fill the lots left.)
      // (Its pier and boardwalk, the dock the careening yard stands by: 1m.16.)
      List<double[]> docks = new ArrayList<>();
      for (CityPlan.Plot q : shore.plots()) {
         if (("pier".equals(q.use()) || "walk".equals(q.use())) && q.footprint() != null) {
            double[] box = Shapes.box(q.footprint());
            docks.add(new double[]{(box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0});
         }
      }

      plots.addAll(coveBuildings(land, base, taken, x, z, hx, hz, docks));
      // (Then its towers on the high ground, looking out to sea: 1a.41.)
      if (wet > 0 && away > 0.0) {
         plots.addAll(coveTowers(land, base, taken, x, z, hx, hz, sx / away, sz / away));
      }
      List<CityPlan.Plot> shacks = new ArrayList<>();
      // (None without the captain's house: a shack would be ChunkLayout's leader then, with a bandits' map.)
      boolean captain = shore.plots().stream().anyMatch(q -> "captain".equals(q.use()));
      for (CityPlan.Plot p : captain ? base.plots() : List.<CityPlan.Plot>of()) {
         if (!"house".equals(p.use()) || p.footprint() == null || p.front() == null || p.front().size() < 2 || p.outline() == null || p.outline().size() < 3) {
            continue;
         }

         double[] box = Shapes.box(p.footprint());
         int px = (int)Math.floor((box[0] + box[2]) / 2.0);
         int pz = (int)Math.floor((box[1] + box[3]) / 2.0);
         double[] a = p.front().get(0);
         double[] b = p.front().get(1);
         List<CityPlan.Plot> one = new ArrayList<>();
         CampPlanner.faced(one, "shack", CampPlanner.SHACK_WIDE, CampPlanner.SHACK_LONG, (int)Math.floor((a[0] + b[0]) / 2.0), (int)Math.floor((a[1]
            + b[1]) / 2.0), px, pz);
         double[] lot = Shapes.box(one.get(0).outline());
         boolean clear = true;
         for (double[] q : taken) {
            clear &= lot[2] + COVE_CLEAR <= q[0] || q[2] + COVE_CLEAR <= lot[0] || lot[3] + COVE_CLEAR <= q[1] || q[3] + COVE_CLEAR <= lot[1];
         }

         for (double[] k : new double[][]{{lot[0], lot[1]}, {lot[2], lot[1]}, {lot[0], lot[3]}, {lot[2], lot[3]}, {px + 0.5, pz + 0.5}}) {
            clear &= !land.water(k[0], k[1]);
         }

         if (clear) {
            taken.add(lot);
            shacks.add(one.get(0));
         }
      }

      plots.addAll(shacks);
      // (The track: the hamlet's road within HIDEOUT_TRACK of its shacks, round their middle; none without shacks. The
      // hamlet's trees off the shore pieces.)
      List<List<double[]>> streets = new ArrayList<>();
      double[] middle = {base.centreX(), base.centreZ()};
      if (!shacks.isEmpty()) {
         double reach = 0.0;
         for (CityPlan.Plot q : shacks) {
            for (double[] k : q.outline()) {
               reach = Math.max(reach, Fast.hypot(k[0] - middle[0], k[1] - middle[1]));
            }
         }

         for (List<double[]> st : base.streets()) {
            streets.addAll(within(st, middle, reach + HIDEOUT_TRACK));
         }

         // (A way from the track's nearest point down toward the cove's fire (by the careened ship), as far as the first of
         // the shore pieces' buildings in its way.)
         CityPlan.Plot fire = shore.plots().stream().filter(q -> "campfire".equals(q.use()) && q.footprint() != null).findFirst().orElse(null);
         double[] from = fire == null ? null : Shapes.centre(fire.footprint());
         double[] best = null;
         double near = Double.MAX_VALUE;
         for (List<double[]> st : from == null ? List.<List<double[]>>of() : streets) {
            for (int i = 0; i + 1 < st.size(); i++) {
               double[] a = st.get(i);
               double[] b = st.get(i + 1);
               double dx = b[0] - a[0];
               double dz = b[1] - a[1];
               double len = dx * dx + dz * dz;
               double t = len == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((from[0] - a[0]) * dx + (from[1] - a[1]) * dz) / len));
               double[] q = {a[0] + dx * t, a[1] + dz * t};
               double d = Fast.hypot(q[0] - from[0], q[1] - from[1]);
               if (d < near) {
                  near = d;
                  best = q;
               }
            }
         }

         if (best != null && near > 4.0) {
            double[] end = best;
            for (double t = 1.0; t <= near; t += 1.0) {
               double[] k = {best[0] + (from[0] - best[0]) * t / near, best[1] + (from[1] - best[1]) * t / near};
               boolean hit = false;
               for (CityPlan.Plot q : shore.plots()) {
                  List<double[]> body = q.footprint() != null && q.footprint().size() >= 3 ? q.footprint() : q.outline();
                  for (double[] o : q == fire || "stash".equals(q.use()) || body == null || body.size() < 3 ? new double[0][] : new double[][]{{0, 0},
                     {1.5, 0}, {-1.5, 0}, {0, 1.5}, {0, -1.5}}) {
                     hit |= Shapes.inside(body, k[0] + o[0], k[1] + o[1]);
                  }
               }

               if (hit) {
                  break;
               }

               end = k;
            }

            if (Fast.hypot(end[0] - best[0], end[1] - best[1]) >= 6.0) {
               streets.add(List.of(best, end));
            }
         }
      }

      List<double[]> trees = base.trees().stream().filter(t -> taken.stream().noneMatch(q -> t[0] > q[0] - 2 && t[0] < q[2] + 2 && t[1] > q[1] - 2
         && t[1] < q[3] + 2)).toList();
      return new CityPlan(base.archetype(), base.tier(), base.centreX(), base.centreZ(), base.unit(), List.of(), streets, base.roads(), base.bridges(),
         base.wards(), base.quarters(), plots, List.of(), List.of(), trees);
   }

   /** How far (blocks) a hideout's track runs on past its farthest shack or lookout. */
   static final double HIDEOUT_TRACK = 10.0;

   /** The pieces of a line within `r` of `m` (cut where it crosses that circle). */
   static List<List<double[]>> within(List<double[]> line, double[] m, double r) {
      List<List<double[]>> pieces = new ArrayList<>();
      List<double[]> run = null;
      for (int i = 0; i + 1 < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get(i + 1);
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double fx = a[0] - m[0];
         double fz = a[1] - m[1];
         double qa = dx * dx + dz * dz;
         double qb = 2.0 * (fx * dx + fz * dz);
         double qc = fx * fx + fz * fz - r * r;
         double disc = qb * qb - 4.0 * qa * qc;
         // (The part of a..b inside the circle, t0..t1 of it; none where it misses.)
         double t0 = 1.0;
         double t1 = 0.0;
         if (qa > 0.0 && disc > 0.0) {
            double root = Math.sqrt(disc);
            t0 = Math.max(0.0, (-qb - root) / (2.0 * qa));
            t1 = Math.min(1.0, (-qb + root) / (2.0 * qa));
         }

         if (t0 >= t1) {
            run = null;
            continue;
         }

         double[] p0 = {a[0] + dx * t0, a[1] + dz * t0};
         double[] p1 = {a[0] + dx * t1, a[1] + dz * t1};
         if (run == null || t0 > 0.0) {
            run = new ArrayList<>();
            run.add(p0);
            pieces.add(run);
         }

         run.add(p1);
         if (t1 < 1.0) {
            run = null;
         }
      }

      pieces.removeIf(q -> q.size() < 2);
      return pieces;
   }
}
