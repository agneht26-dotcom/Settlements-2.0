/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Sign posts by the main street crossings of towns, cities and capitals (user, 2026-10-13: "sign boards near roads
 * within big settlements showing the name and the directions to the other wards"; 2026-10-14: Supplementaries sign
 * posts when it is installed, vanilla signs on posts otherwise, at main street crossings and near gates). A crossing is
 * a corner of a main street where the street ground runs out three or more separate ways; posts keep 40 blocks apart;
 * each stands beside its crossing, off the street, and points (with the distance) to the nearest outer gate (by its
 * name, `gateNames`), market and great building, then to the nearest other quarters (the plan's named wards,
 * `CityPlan.quarters`). The settlement's own name joins them with M7's names. Worked out from the
 * plan alone (`BuildPlan.of`), so every chunk agrees.
 */
public final class SignPosts {
   /** One arm: a quarter's name, the way to it (degrees, atan2(dx, dz), as TongDaWay's way signs) and how far (blocks). */
   public record Arm(String name, double yaw, int distance, double dx, double dz) {
   }

   /** A post at x, z, beside the crossing at (toX, toZ), with its arms (at most four). */
   public record Post(int x, int z, double toX, double toZ, List<Arm> arms) {
   }

   static final double APART = 40.0;
   static final int ARMS = 4;

   /** A place a post may point to: its name, where it is, and what it is (GATE, MARKET, BUILDING or QUARTER). */
   record Target(String name, double x, double z, int kind) {
   }

   static final int GATE = 0;
   static final int MARKET = 1;
   static final int BUILDING = 2;
   static final int QUARTER = 3;
   /** An arm points only to what is at least this far (blocks): nearer, it is in sight. */
   static final double NEAR = 24.0;

   /** An outer gate's name (user, 2026-10-14: "the gates should get a unique name"): where it is, and the name. */
   public record GateName(double x, double z, String name) {
   }

   /** Names for a second gate the same way out of town (after what such gates were named for). */
   static final String[] GATE_STEMS = {"Mill", "Bridge", "Hill", "Market", "Forest", "Ford", "Abbey", "Tower", "Wool", "Salt", "Kings", "Bell"};

   /**
    * The outer gates' names, unique in the settlement: by the way out of town ("North Gate", "Southeast Gate"), and
    * for a second the same way one of GATE_STEMS ("Mill Gate"), chosen by the gate's place (every chunk agrees).
    */
   public static List<GateName> gateNames(CityPlan plan) {
      String[] ways = {"East", "Southeast", "South", "Southwest", "West", "Northwest", "North", "Northeast"};
      List<GateName> out = new ArrayList<>();
      java.util.Set<String> used = new java.util.HashSet<>();
      for (CityPlan.Wall wall : plan.walls()) {
         if (!"outer".equals(wall.kind()) && !"palisade".equals(wall.kind())) {
            continue;
         }

         for (double[] g : wall.gates()) {
            double dx = g[0] - plan.centreX();
            double dz = g[1] - plan.centreZ();
            String name = ways[Math.floorMod((int)Math.round(Math.atan2(dz, dx) / (Math.PI / 4.0)), 8)] + " Gate";
            int h = Math.floorMod((int)Math.floor(g[0]) * 31 + (int)Math.floor(g[1]) * 17, GATE_STEMS.length);
            for (int k = 0; used.contains(name) && k < GATE_STEMS.length; k++) {
               name = GATE_STEMS[(h + k) % GATE_STEMS.length] + " Gate";
            }

            used.add(name);
            out.add(new GateName(g[0], g[1], name));
         }
      }

      return out;
   }

   /**
    * What the posts point to (user, 2026-10-14: "the signs that leads to the next or major wards or markets or capital
    * buidlings should have directions and distance to them", "the gates should get ... directions using sign boards
    * leading to them"): the outer gates by name, the markets, the great buildings (the castle, the cathedral, the town
    * hall, the arena) and the quarters.
    */
   static List<Target> targets(CityPlan plan) {
      return targets(plan, java.util.Set.of());
   }

   static List<Target> targets(CityPlan plan, java.util.Set<Integer> skip) {
      List<Target> out = new ArrayList<>();
      for (GateName g : gateNames(plan)) {
         out.add(new Target(g.name(), g.x(), g.z(), GATE));
      }

      List<CityPlan.Plot> markets = new ArrayList<>();
      for (int i = 0; i < plan.plots().size(); i++) {
         CityPlan.Plot p = plan.plots().get(i);
         if ("market".equals(p.landmark()) && !skip.contains(i)) {
            markets.add(p);
         }
      }

      for (CityPlan.Plot p : markets) {
         double[] c = Shapes.centre(p.outline());
         String name = "Market";
         if (markets.size() > 1) {
            CityPlan.Quarter q = nearest(plan, c[0], c[1]);
            name = q != null && q.name() != null && q.name().length() <= 9 ? q.name() + " Market" : "Market";
         }

         out.add(new Target(name, c[0], c[1], MARKET));
      }

      for (CityPlan.Plot p : plan.plots()) {
         String name = p.landmark() == null ? null : switch (p.landmark()) {
            case "castle", "citadel" -> "Castle";
            case "cathedral" -> "Cathedral";
            case "town_hall" -> "Town Hall";
            case "arena" -> "Arena";
            default -> null;
         };
         if (name != null) {
            double[] c = Shapes.centre(p.footprint() != null ? p.footprint() : p.outline());
            out.add(new Target(name, c[0], c[1], BUILDING));
         }
      }

      for (CityPlan.Quarter q : plan.quarters()) {
         if (q.name() != null && !q.name().isEmpty()) {
            out.add(new Target(q.name(), q.centre()[0], q.centre()[1], QUARTER));
         }
      }

      return out;
   }

   private static CityPlan.Quarter nearest(CityPlan plan, double x, double z) {
      CityPlan.Quarter best = null;
      double d = Double.MAX_VALUE;
      for (CityPlan.Quarter q : plan.quarters()) {
         double e = Fast.hypot(q.centre()[0] - x, q.centre()[1] - z);
         if (e < d) {
            d = e;
            best = q;
         }
      }

      return best;
   }

   private SignPosts() {
   }

   static boolean signed(String tier) {
      return "town".equals(tier) || "city".equals(tier) || "capital".equals(tier);
   }

   static List<Post> of(CityPlan plan, GroundPlan ground) {
      return of(plan, ground, java.util.Set.of());
   }

   /** The same, the plots in `skip` not signed to (a steep market's upper tiers: MarketTiers, its lowest stands for it). */
   static List<Post> of(CityPlan plan, GroundPlan ground, java.util.Set<Integer> skip) {
      List<Post> out = new ArrayList<>();
      hamlets(plan, ground, out);
      if (!signed(plan.tier()) || plan.quarters().size() < 2) {
         return out;
      }

      List<double[]> crossings = new ArrayList<>();
      for (List<double[]> street : plan.streets()) {
         for (double[] v : street) {
            boolean near = false;
            for (double[] c : crossings) {
               near |= Fast.hypot(c[0] - v[0], c[1] - v[1]) < APART;
            }

            if (!near && arms(ground, v[0], v[1]) >= 3) {
               crossings.add(v);
            }
         }
      }

      List<Target> targets = targets(plan, skip);
      for (double[] c : crossings) {
         int[] at = spot(plan, ground, c[0], c[1]);
         if (at == null) {
            continue;
         }

         // The nearest gate, market and great building (each at least NEAR away), then the nearest other quarters (the
         // quarter the crossing is in, the nearest middle, left out), up to ARMS, each with its way and distance.
         CityPlan.Quarter here = nearest(plan, c[0], c[1]);
         List<Target> chosen = new ArrayList<>();
         for (int kind : new int[]{GATE, MARKET, BUILDING, QUARTER, QUARTER, QUARTER}) {
            Target best = null;
            double d = Double.MAX_VALUE;
            for (Target t : targets) {
               double e = Fast.hypot(t.x() - at[0], t.z() - at[1]);
               if (t.kind() == kind && e >= NEAR && e < d && !chosen.contains(t) && !(kind == QUARTER && here != null && t.name().equals(here.name()))
                  && chosen.stream().noneMatch(o -> o.name().equals(t.name()) || kind == QUARTER && Fast.hypot(o.x() - t.x(), o.z() - t.z()) < 30.0)) {
                  d = e;
                  best = t;
               }
            }

            if (best != null && chosen.size() < ARMS) {
               chosen.add(best);
            }
         }

         List<Arm> arms = new ArrayList<>();
         for (Target t : chosen) {
            double dx = t.x() - at[0];
            double dz = t.z() - at[1];
            int metres = (int)(Math.round(Fast.hypot(dx, dz) / 10.0) * 10);
            arms.add(new Arm(t.name(), Math.toDegrees(Math.atan2(dx, dz)), Math.max(10, metres), dx, dz));
         }

         if (!arms.isEmpty() && out.stream().noneMatch(o -> Fast.hypot(o.toX() - c[0], o.toZ() - c[1]) < APART)) {
            out.add(new Post(at[0], at[1], c[0], c[1], arms));
         }
      }

      return out;
   }

   /** The names on a hamlet's post for its work landmark (Countryside.HAMLET_KINDS). */
   static final java.util.Map<String, String> HAMLET_NAMES = java.util.Map.of("mine_entrance", "Mine", "stable", "Stables", "building_site",
      "Building Site", "shipyard", "Shipyard", "ferry_house", "Ferry", "inn", "Inn", "tavern", "Tavern");

   /**
    * A post where each hamlet's lane leaves the road (the user's 29th list, 1a.10, the pick "Signpost + lamps",
    * docs/picks/list29-1a9-1a10-hamlets.json; any walled settlement): one arm along the lane to its work landmark, one to
    * the nearest gate, with their distances. A hamlet's lane is found in the plan alone: a road of two points on a
    * world axis whose start and middle lie within LANE_BY blocks of a work landmark's lot, outside it (Countryside.hamlets
    * runs it LANE_OFF beside the lot from the road).
    */
   private static void hamlets(CityPlan plan, GroundPlan ground, List<Post> out) {
      List<Target> gates = new ArrayList<>();
      for (GateName g : gateNames(plan)) {
         gates.add(new Target(g.name(), g.x(), g.z(), GATE));
      }

      for (List<double[]> road : plan.roads()) {
         if (road.size() != 2) {
            continue;
         }

         double[] a = road.get(0);
         double[] b = road.get(1);
         if (Math.abs(a[0] - b[0]) > 0.6 && Math.abs(a[1] - b[1]) > 0.6) {
            continue;
         }

         double mx = (a[0] + b[0]) / 2.0;
         double mz = (a[1] + b[1]) / 2.0;
         CityPlan.Plot work = null;
         for (CityPlan.Plot p : plan.plots()) {
            if (p.landmark() != null && HAMLET_NAMES.containsKey(p.landmark()) && p.outline() != null && !Shapes.inside(p.outline(), a[0], a[1])
               && Shapes.edge(a[0], a[1], p.outline()) <= LANE_BY && Shapes.edge(mx, mz, p.outline()) <= LANE_BY) {
               work = p;
               break;
            }
         }

         if (work == null || out.stream().anyMatch(o -> Fast.hypot(o.toX() - a[0], o.toZ() - a[1]) < APART)) {
            continue;
         }

         int[] at = spot(plan, ground, a[0], a[1]);
         if (at == null) {
            continue;
         }

         List<Target> chosen = new ArrayList<>();
         double[] c = Shapes.centre(work.footprint() != null ? work.footprint() : work.outline());
         chosen.add(new Target(HAMLET_NAMES.get(work.landmark()), c[0], c[1], BUILDING));
         Target gate = null;
         for (Target g : gates) {
            if (gate == null || Fast.hypot(g.x() - at[0], g.z() - at[1]) < Fast.hypot(gate.x() - at[0], gate.z() - at[1])) {
               gate = g;
            }
         }

         if (gate != null) {
            chosen.add(gate);
         }

         List<Arm> arms = new ArrayList<>();
         for (Target t : chosen) {
            double dx = t.x() - at[0];
            double dz = t.z() - at[1];
            int metres = (int)(Math.round(Fast.hypot(dx, dz) / 10.0) * 10);
            arms.add(new Arm(t.name(), Math.toDegrees(Math.atan2(dx, dz)), Math.max(10, metres), dx, dz));
         }

         out.add(new Post(at[0], at[1], a[0], a[1], arms));
      }
   }

   /** How near (blocks) a work landmark's lot a hamlet's lane runs (Countryside.LANE_OFF 3, and the rounding to blocks). */
   static final double LANE_BY = 4.5;

   /** How many separate ways the street ground runs out from a point (16 directions, 6 blocks out). */
   private static int arms(GroundPlan ground, double x, double z) {
      boolean[] street = new boolean[16];
      for (int k = 0; k < 16; k++) {
         double a = k * Math.PI / 8.0;
         double px = x + Math.cos(a) * 6.0;
         double pz = z + Math.sin(a) * 6.0;
         street[k] = ground.covers(px, pz) && ground.kind(px, pz) == GroundPlan.STREET;
      }

      int runs = 0;
      for (int k = 0; k < 16; k++) {
         runs += street[k] && !street[(k + 15) % 16] ? 1 : 0;
      }

      return runs;
   }

   /** A spot beside a crossing, between its arms: 4 to 6 blocks out, not street, water or a building's footprint. */
   private static int[] spot(CityPlan plan, GroundPlan ground, double x, double z) {
      for (double r = 4.0; r <= 6.0; r += 1.0) {
         for (int k = 0; k < 16; k++) {
            double a = (k + 0.5) * Math.PI / 8.0;
            int px = (int)Math.floor(x + Math.cos(a) * r);
            int pz = (int)Math.floor(z + Math.sin(a) * r);
            double cx = px + 0.5;
            double cz = pz + 0.5;
            if (!ground.covers(cx, cz) || ground.kind(cx, cz) == GroundPlan.STREET || ground.kind(cx, cz) == GroundPlan.WATER || ground.ramp(cx, cz)) {
               continue;
            }

            boolean free = true;
            for (CityPlan.Plot p : plan.plots()) {
               double[] first = p.outline().get(0);
               if (Math.abs(first[0] - cx) > 96.0 || Math.abs(first[1] - cz) > 96.0) {
                  continue;
               }

               if (p.footprint() != null && (Shapes.inside(p.footprint(), cx, cz) || Shapes.edge(cx, cz, p.footprint()) < 1.5)) {
                  free = false;
                  break;
               }

               for (List<double[]> shed : p.sheds()) {
                  free &= !Shapes.inside(shed, cx, cz);
               }
            }

            if (free) {
               return new int[]{px, pz};
            }
         }
      }

      return null;
   }
}
