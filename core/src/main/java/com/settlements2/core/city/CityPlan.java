/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.Fast;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.wards.Castle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A planned city in block coordinates (x, z), as the world builder (M4) reads it: walls with their towers and gates,
 * streets and roads, bridges, wards with their buildings' footprints, and the named quarters. Points are {x, z}.
 */
public record CityPlan(String archetype, String tier, double centreX, double centreZ, double unit, List<Wall> walls,
   List<List<double[]>> streets, List<List<double[]>> roads, List<double[]> bridges, List<Ward> wards, List<Quarter> quarters, List<Plot> plots,
   List<List<double[]>> lanes, List<List<double[]>> squares, List<double[]> trees) {

   /**
    * A lot (M3): its outline, its use (house, shop, workshop, warehouse, mansion, barracks, landmark, courtyard,
    * garden, yard, vacant, cemetery, field, orchard, pasture, vineyard), the landmark if any (town_hall, church,
    * tavern, inn, guild_hall, guardhouse, granary, bathhouse, barracks, wizard_tower, arena, windmill, citadel,
    * cathedral, market), the crop of a field, storeys, the street side it faces (null inside a block) and what that
    * is, the main building's footprint (null on open lots) and any sheds or stalls.
    */
   public record Plot(String use, String landmark, String crop, int storeys, String ward, List<double[]> outline, List<double[]> front,
      String faces, List<double[]> footprint, List<List<double[]>> sheds) {
   }

   /** A wall: its closed line, which sections stand (false: left to a wall it runs along), towers and gates. */
   public record Wall(String kind, List<double[]> line, List<Boolean> sections, List<double[]> towers, List<double[]> gates) {
   }

   public record Ward(String type, boolean walled, List<double[]> outline, List<List<double[]>> buildings, int quarter) {
   }

   public record Quarter(String name, String type, double[] centre) {
   }

   public static CityPlan of(CityPlanner.Planned p) {
      Model m = p.model();
      Site site = p.site();
      List<Wall> walls = new ArrayList<>();
      for (CurtainWall w : m.walls()) {
         walls.add(wall(site, w == m.wall ? "outer" : "ring", w));
      }

      if (m.citadel != null && m.citadel.ward instanceof Castle castle) {
         walls.add(wall(site, "castle", castle.wall));
      }

      Map<Patch, Integer> quarterOf = new HashMap<>();
      List<Quarter> quarters = new ArrayList<>();
      for (int i = 0; i < p.neighbourhoods().size(); i++) {
         Neighbourhoods.Neighbourhood n = p.neighbourhoods().get(i);
         quarters.add(new Quarter(n.name(), n.type().name().toLowerCase(), block(site, n.centre())));
         for (Patch patch : n.patches()) {
            quarterOf.put(patch, i);
         }
      }

      List<Ward> wards = new ArrayList<>();
      for (Patch patch : m.patches) {
         if (patch.ward == null || patch.water) {
            continue;
         }

         List<List<double[]>> buildings = new ArrayList<>();
         for (Polygon b : patch.ward.geometry) {
            buildings.add(line(site, b));
         }

         wards.add(new Ward(patch.ward.type().name().toLowerCase(), patch.withinWalls, line(site, patch.shape), buildings,
            quarterOf.getOrDefault(patch, -1)));
      }

      List<double[]> bridges = new ArrayList<>();
      for (Point b : m.bridges) {
         bridges.add(block(site, b));
      }

      List<Plot> plots = new ArrayList<>();
      List<List<double[]>> lanes = new ArrayList<>();
      List<List<double[]>> squares = new ArrayList<>();
      List<double[]> trees = new ArrayList<>();
      if (m.fabric != null) {
         for (com.settlements2.core.city.fabric.Lot lot : m.fabric.lots) {
            List<List<double[]>> sheds = new ArrayList<>();
            for (Polygon shed : lot.sheds) {
               sheds.add(line(site, shed));
            }

            List<double[]> outline = line(site, lot.shape);
            if (barren(site, outline)) {
               continue;
            }

            plots.add(new Plot(lot.use.name().toLowerCase(), lot.landmark, lot.crop, lot.storeys, lot.ward.name().toLowerCase(), outline,
               lot.frontA == null ? null : List.of(block(site, lot.frontA), block(site, lot.frontB)), lot.front.name().toLowerCase(),
               lot.footprint == null ? null : line(site, lot.footprint), sheds));
         }

         for (Point[] lane : m.fabric.lanes) {
            lanes.add(List.of(block(site, lane[0]), block(site, lane[1])));
         }

         for (Polygon sq : m.fabric.squares) {
            squares.add(line(site, sq));
         }

         for (Point t : m.fabric.trees) {
            trees.add(block(site, t));
         }
      }

      // S2: a city's or capital's castle wall drawn round its building, the town's wall run out to it, a street on to its
      // gate (CastleWalls, the user's wish of 2026-10-19).
      com.settlements2.core.world.CastleWalls.note(m.citadelNote);
      var drawn = com.settlements2.core.world.CastleWalls.draw(walls, lines(site, m.streets), p.tier().id, new double[]{site.cx, site.cz}, (x, z) -> site.terrain.water(x, z),
         (x, z) -> built(plots, x, z), (x, z) -> landmark(plots, x, z));
      // S2: the hamlets' lanes outside the walls join the roads (Countryside.hamlets, 1a.9; kept off the model's roads, which
      // the fabric is laid from again as the town grows).
      List<List<double[]>> roads = lines(site, m.roads);
      if (m.fabric != null) {
         for (Point[] way : m.fabric.hamletWays) {
            roads.add(List.of(block(site, way[0]), block(site, way[1])));
         }
      }

      // S2: LIST-38 1j.38, no animal pen on a path, at a lane's end or in front of a door (PenClear).
      List<List<double[]>> ways = new ArrayList<>(lines(site, m.streets));
      ways.addAll(roads);
      ways.addAll(lanes);
      List<List<double[]>> free = new ArrayList<>(lanes);
      if (m.fabric != null) {
         for (Point[] way : m.fabric.hamletWays) {
            free.add(List.of(block(site, way[0]), block(site, way[1])));
         }
      }

      PenClear.apply(plots, ways, free);
      // S2: no ground walled in with no way in (1g.36: an inner ring's run shutting a market in a triangle left down, or a
      // gate where a street crosses it); a gate where the castle's way out meets a town wall (1g.35).
      List<Wall> opened = com.settlements2.core.world.WallPockets.open(drawn.walls(), drawn.streets(), drawn.main(), (x, z) -> site.terrain.water(x, z));
      // S2: R10, the roads out end 100 blocks past the outer gates (where Settlements 2.0: Roads joins them), farm tracks on
      // to the outlying farms, mills and hamlets (GateRoads; the user's pick "Farm track", 2026-11-11).
      // S2: the 36th list's 1h.12, a town, market town, city or capital with a river in its land and no bridge yet gets one:
      // the road out that meets the river soonest goes on over it (GateRoads; the user's pick "River within its fields").
      String tid = p.tier().id;
      boolean bridge = "market_town".equals(tid) || "town".equals(tid) || "city".equals(tid) || "capital".equals(tid);
      var trimmed = com.settlements2.core.world.GateRoads.trim(roads, opened, plots, lanes, (x, z) -> site.terrain.water(x, z), drawn.streets(), bridge);
      roads = trimmed.roads();
      lanes.addAll(trimmed.tracks());
      // S2: 1m.28, a lane from every building outside the walls more than a few blocks from any way (OutsideLinks).
      // S2: LIST-40 1n.5: the castle ward's spare lots (houses and gardens) are laid before the lanes, so their houses outside the wall get a lane too.
      List<Plot> laid = com.settlements2.core.world.CastleSpare.lots(com.settlements2.core.world.CastleWalls.clearedPlots(plots, opened, drawn.streets(),
         drawn.main(), p.tier().id), opened, drawn.streets(), drawn.main(), site.terrain);
      lanes.addAll(com.settlements2.core.world.OutsideLinks.link(laid, opened, roads, lanes, drawn.streets(), (x, z) -> site.terrain.water(x, z)));
      return new CityPlan(p.recipe().id, p.tier().id, site.cx, site.cz, site.unit, opened, drawn.streets(), roads, bridges,
         wards, quarters, laid, lanes, squares, trees);
   }

   /** Whether a point is on a landmark's plot (a church, a hall, a well...; not the citadel's own). */
   /**
    * LIST-41 1o.14 (the user: "there shouldnt be structures or roads or settlements parts on this biome"): whether a lot's
    * outline, its corners or the middles of its sides, lies on barren ground (TerrainSource.barren: icebergs, ice spikes,
    * mushroom fields). Such a lot is not laid: a field's land is judged by its centre alone, so the edge of one was left.
    */
   private static boolean barren(Site site, List<double[]> outline) {
      int n = outline.size();
      for (int i = 0; i < n; i++) {
         double[] a = outline.get(i);
         double[] b = outline.get((i + 1) % n);
         if (site.terrain.barrenLand(a[0], a[1]) || site.terrain.barrenLand((a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0)) {
            return true;
         }
      }

      return false;
   }

   private static boolean landmark(List<Plot> plots, double x, double z) {
      for (Plot q : plots) {
         if (q.landmark() != null && !q.landmark().isEmpty() && !"citadel".equals(q.landmark()) && q.outline().size() >= 3
            && com.settlements2.core.world.Shapes.inside(q.outline(), x, z)) {
            return true;
         }
      }

      return false;
   }

   /** Whether a point is on a plot of the town's (a house's, a garden's...; not the citadel's own). */
   private static boolean built(List<Plot> plots, double x, double z) {
      for (Plot q : plots) {
         if (!"citadel".equals(q.landmark()) && q.outline().size() >= 3 && com.settlements2.core.world.Shapes.inside(q.outline(), x, z)) {
            return true;
         }
      }

      return false;
   }

   /** A village or hamlet: its palisade (if any) as the wall, its roads as streets, its green as a square. */
   public static CityPlan ofVillage(com.settlements2.core.city.village.VillagePlan v, com.settlements2.core.city.archetype.Tier tier) {
      Site site = v.site;
      List<Wall> walls = new ArrayList<>();
      if (v.palisade != null) {
         List<Boolean> sections = new ArrayList<>();
         for (int i = 0; i < v.palisade.size(); i++) {
            sections.add(true);
         }

         List<double[]> gates = new ArrayList<>();
         for (Point g : v.palisadeGates) {
            gates.add(block(site, g));
         }

         walls.add(new Wall("palisade", line(site, v.palisade), sections, List.of(), gates));
      }

      List<List<double[]>> roads = new ArrayList<>();
      for (List<Point> road : v.roads) {
         roads.add(line(site, road));
      }

      List<Plot> plots = new ArrayList<>();
      for (com.settlements2.core.city.fabric.Lot lot : v.fabric.lots) {
         List<List<double[]>> sheds = new ArrayList<>();
         for (Polygon shed : lot.sheds) {
            sheds.add(line(site, shed));
         }

         List<double[]> outline = line(site, lot.shape);
         if (barren(site, outline)) {
            continue;
         }

         plots.add(new Plot(lot.use.name().toLowerCase(), lot.landmark, lot.crop, lot.storeys, lot.ward.name().toLowerCase(), outline,
            lot.frontA == null ? null : List.of(block(site, lot.frontA), block(site, lot.frontB)), lot.front.name().toLowerCase(),
            lot.footprint == null ? null : line(site, lot.footprint), sheds));
      }

      List<List<double[]>> squares = new ArrayList<>();
      if (v.green != null) {
         squares.add(line(site, v.green));
      }

      List<double[]> trees = new ArrayList<>();
      for (Point t : v.fabric.trees) {
         trees.add(block(site, t));
      }

      // S2: LIST-38 1j.38, no animal pen on a path or in front of a door (PenClear).
      // S2: LIST-40 1n.15, the windmill's cart track is a lane (a village has no other lanes).
      List<List<double[]>> lanes = new ArrayList<>();
      for (Point[] lane : v.fabric.lanes) {
         lanes.add(List.of(block(site, lane[0]), block(site, lane[1])));
      }

      List<List<double[]>> paths = new ArrayList<>(roads);
      paths.addAll(lanes);
      PenClear.apply(plots, paths, lanes);
      return new CityPlan("settlements2:" + v.form.name().toLowerCase(), tier.id, site.cx, site.cz, site.unit, walls, roads, List.of(), List.of(),
         List.of(), List.of(), plots, lanes, squares, trees);
   }

   /**
    * The plan cut to its territory, less a margin for the ground's fade (the atlas consults a site's plan only within
    * its reach, and neighbours share the land between them): lots, squares and trees outside are dropped, streets,
    * roads and lanes cut where they leave. The walls are kept (the atlas spaces sites so that towns lie well inside).
    */
   public CityPlan within(Territory t) {
      List<Plot> plots = new ArrayList<>();
      List<Plot> gone = new ArrayList<>();
      for (Plot p : this.plots) {
         // (The citadel's lot always kept, as its castle wall is: past the territory's edge, on land shared with a
         // neighbour, it went and the wall stood with no castle in it (capital 0, city 4, market town 11 of the test worlds;
         // the user's pick of 2026-11-12, "Keep castle whole"; CitadelCutTest).)
         if ("citadel".equals(p.landmark()) || owns(t, p.outline())) {
            // (1o.2: a windmill only where half the least distance between windmills lies on this side of every neighbour, so
            // the mills of two settlements are Countryside.MILL_APART apart; its cart track goes with it.)
            if ("windmill".equals(p.landmark()) && !t.clearOfOthers(centre(p)[0], centre(p)[1], com.settlements2.core.city.fabric.Countryside.MILL_APART / 2.0)) {
               // (Its cleared square left a plain field, not a bare one.)
               gone.add(p);
               plots.add(new Plot("field", null, "wheat", 0, p.ward(), p.outline(), null, "none", null, List.of()));
               continue;
            }

            plots.add(p);
         }
      }

      List<List<double[]>> lanes = new ArrayList<>();
      for (List<double[]> lane : this.lanes) {
         boolean orphan = false;
         for (Plot g : gone) {
            orphan |= lane.size() == 2 && near(g.outline(), lane.get(0)[0], lane.get(0)[1]);
         }

         if (!orphan) {
            lanes.add(lane);
         }
      }

      List<List<double[]>> squares = new ArrayList<>();
      for (List<double[]> sq : this.squares) {
         if (owns(t, sq)) {
            squares.add(sq);
         }
      }

      List<double[]> bridges = new ArrayList<>();
      for (double[] b : this.bridges) {
         if (t.owns(b[0], b[1], CLIP_MARGIN)) {
            bridges.add(b);
         }
      }

      List<double[]> trees = new ArrayList<>();
      for (double[] p : this.trees) {
         if (t.owns(p[0], p[1], CLIP_MARGIN)) {
            trees.add(p);
         }
      }

      List<Ward> wards = new ArrayList<>();
      for (Ward w : this.wards) {
         List<List<double[]>> buildings = new ArrayList<>();
         for (List<double[]> b : w.buildings()) {
            if (owns(t, b)) {
               buildings.add(b);
            }
         }

         wards.add(new Ward(w.type(), w.walled(), w.outline(), buildings, w.quarter()));
      }

      return new CityPlan(this.archetype, this.tier, this.centreX, this.centreZ, this.unit, this.walls, cut(this.streets, t), cut(this.roads, t), bridges,
         wards, this.quarters, plots, cut(lanes, t), squares, trees);
   }

   /** The mean of a plot's footprint (its outline without one), as x, z. */
   private static double[] centre(Plot p) {
      List<double[]> poly = p.footprint() != null ? p.footprint() : p.outline();
      double x = 0.0;
      double z = 0.0;
      for (double[] v : poly) {
         x += v[0];
         z += v[1];
      }

      return new double[]{x / poly.size(), z / poly.size()};
   }

   /** Whether (x, z) lies on or within a block of the box of `poly` (a dropped mill's lot: where its cart track starts). */
   private static boolean near(List<double[]> poly, double x, double z) {
      double x0 = Double.MAX_VALUE;
      double z0 = Double.MAX_VALUE;
      double x1 = -Double.MAX_VALUE;
      double z1 = -Double.MAX_VALUE;
      for (double[] v : poly) {
         x0 = Math.min(x0, v[0]);
         x1 = Math.max(x1, v[0]);
         z0 = Math.min(z0, v[1]);
         z1 = Math.max(z1, v[1]);
      }

      return x >= x0 - 1.0 && x <= x1 + 1.0 && z >= z0 - 1.0 && z <= z1 + 1.0;
   }

   /** The same plan with more streets (links to parts of the town across water, M4). */
   public CityPlan withStreets(List<List<double[]>> more) {
      List<List<double[]>> all = new ArrayList<>(this.streets);
      all.addAll(more);
      return new CityPlan(this.archetype, this.tier, this.centreX, this.centreZ, this.unit, this.walls, all, this.roads, this.bridges, this.wards,
         this.quarters, this.plots, this.lanes, this.squares, this.trees);
   }

   /** Blocks kept clear inside the territory's edge: the ground plan's margin round what is built, and a little more. */
   public static final double CLIP_MARGIN = 32.0;

   private static boolean owns(Territory t, List<double[]> poly) {
      for (double[] v : poly) {
         if (!t.owns(v[0], v[1], CLIP_MARGIN)) {
            return false;
         }
      }

      return true;
   }

   /** Polylines cut to the territory: the pieces inside, each ended where it leaves. */
   private static List<List<double[]>> cut(List<List<double[]>> lines, Territory t) {
      List<List<double[]>> out = new ArrayList<>();
      for (List<double[]> line : lines) {
         List<double[]> piece = new ArrayList<>();
         for (int i = 0; i < line.size(); i++) {
            double[] b = line.get(i);
            boolean in = t.owns(b[0], b[1], CLIP_MARGIN);
            if (i > 0) {
               double[] a = line.get(i - 1);
               boolean was = t.owns(a[0], a[1], CLIP_MARGIN);
               if (was != in) {
                  piece.add(was ? edge(t, a, b) : edge(t, b, a));
                  if (was) {
                     if (piece.size() >= 2) {
                        out.add(piece);
                     }

                     piece = new ArrayList<>();
                  }
               }
            }

            if (in) {
               piece.add(b);
            }
         }

         if (piece.size() >= 2) {
            out.add(piece);
         }
      }

      return out;
   }

   /** The last point of the segment from `in` (inside) towards `out` that is still inside (to a tenth of a block). */
   private static double[] edge(Territory t, double[] in, double[] out) {
      double lo = 0.0;
      double hi = 1.0;
      while ((hi - lo) * Fast.hypot(out[0] - in[0], out[1] - in[1]) > 0.1) {
         double mid = (lo + hi) / 2.0;
         if (t.owns(in[0] + (out[0] - in[0]) * mid, in[1] + (out[1] - in[1]) * mid, CLIP_MARGIN)) {
            lo = mid;
         } else {
            hi = mid;
         }
      }

      return new double[]{in[0] + (out[0] - in[0]) * lo, in[1] + (out[1] - in[1]) * lo};
   }

   /**
    * S2 (Q-E, the user's pick of 2026-11-05 "Move it to dry ground"): whether the plan's castle can stand on its castle's
    * land, off the water (CastleWalls.standsOn, its gate toward its old gate or the town's middle); true where it has no
    * castle. A lake or creeks across that land had left the castle's wall empty in 3 of 46 walled towns of the smoke world.
    */
   public static boolean castleStands(CityPlanner.Planned p) {
      Model m = p.model();
      if (m.citadel == null || !(m.citadel.ward instanceof Castle castle) || castle.wall == null) {
         return true;
      }

      Site site = p.site();
      Wall w = wall(site, "castle", castle.wall);
      double[] aim = w.gates().isEmpty() ? new double[]{site.cx, site.cz} : w.gates().get(0);
      return com.settlements2.core.world.CastleWalls.standsOn(w, p.tier().id, aim, (x, z) -> site.terrain.water(x, z));
   }

   private static Wall wall(Site site, String kind, CurtainWall w) {
      // Where it is built: on the bank or shore where the plan runs along water; open across rivers, with a tower
      // on each bank, and nothing left standing in the water.
      List<double[]> towers = new ArrayList<>();
      for (Point t : w.towers) {
         if (!w.drowned(t)) {
            towers.add(block(site, w.builtPosition(t)));
         }
      }

      for (Point t : w.bankTowers) {
         towers.add(block(site, t));
      }

      List<double[]> gates = new ArrayList<>();
      for (Point g : w.gates) {
         if (!w.drowned(g)) {
            gates.add(block(site, w.builtPosition(g)));
         }
      }

      return new Wall(kind, line(site, w.line()), List.copyOf(w.lineSections()), towers, gates);
   }

   private static List<List<double[]>> lines(Site site, List<Polygon> polys) {
      List<List<double[]>> out = new ArrayList<>();
      for (Polygon poly : polys) {
         out.add(line(site, poly));
      }

      return out;
   }

   private static List<double[]> line(Site site, List<Point> points) {
      List<double[]> out = new ArrayList<>(points.size());
      for (Point v : points) {
         out.add(block(site, v));
      }

      return out;
   }

   private static double[] block(Site site, Point v) {
      return new double[]{site.bx(v), site.bz(v)};
   }
}
