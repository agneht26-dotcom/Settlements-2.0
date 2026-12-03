/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.village;

import com.settlements2.core.Fast;
import com.settlements2.core.city.Site;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.SiteFeatures;
import com.settlements2.core.city.archetype.StageRandom;
import com.settlements2.core.city.fabric.Countryside;
import com.settlements2.core.city.fabric.Frontage;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.watabou.wards.WardType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.triangulate.VoronoiDiagramBuilder;

/**
 * Villages and hamlets, after watabou's Village generator: roads leave a middle (a green, a crossing or a bend of
 * one road), plots line the roads with their houses thinning out away from the middle (a density falling with
 * distance), the church, tavern and smithy take the best plots, a mill stands on the rise or the stream, some
 * villages raise a palisade round the houses, and fields fill the land round about.
 */
public final class VillagePlanner {
   private static final double U = 2.75;

   private final VillagePlan plan;
   private final Rnd rnd;
   /** The settlement's site (blocks): its land is its tier's reach round it (`CityPlan.within`). */
   private double homeX;
   private double homeZ;
   /**
    * The pillagers' site this plan is for (the redesign, docs/PILLAGERS-REDESIGN.md: their sites laid out as the
    * villagers' are, the user's "cant u reuse the layout of villager settlements"), null for the villagers' own; and the
    * rooms its buildings are cut for (blocks: across the front, back from it), by their landmark names.
    */
   private com.settlements2.core.city.archetype.Tier pillager;
   private final java.util.Map<String, double[]> pillagerRooms = new java.util.LinkedHashMap<>();
   private Geometry taken = Geo.F.createPolygon();
   /**
    * The windmill's lot (1m.80): the fields kept off it, not off its open ground nor the margin round the village's
    * plots (`taken`), so they come up to it.
    */
   private Geometry millLot = Geo.F.createPolygon();
   /** Half a road's room between its lots (units): its lots' fronts a tenth further out. */
   private double roadHalf = 0.9;
   /**
    * A small pillagers' site's (a scout camp's, a hideout's, a cove's: a hamlet's plan) (1m.7, the user's screenshot of
    * 2026-11-19, "decrease the width of smaller pilager settlements", and their list of that morning, "reduce the path
    * width in smaller pillager settlements, its too wide for their size right now"): its way about four blocks between its
    * lots, as wide as the pillagers' track to it (RoadClass.PILLAGER), not five and a half.
    */
   static final double PILLAGER_ROW_HALF = 0.7;
   /** Candidate plots along the roads, with their distance along the road from the middle. */
   private final List<Object[]> candidates = new ArrayList<>();

   private VillagePlanner(VillagePlan plan, Rnd rnd) {
      this.plan = plan;
      this.rnd = rnd;
   }

   /** A village has at most so many landmarks (every prebuilt building that is no house), a hamlet so many (1g.34). */
   public static final int VILLAGE_LANDMARKS = 5;
   public static final int HAMLET_LANDMARKS = 2;
   /** What a village picks its landmarks from besides its church and well, a big one's stable and shepherd too. */
   private static final String[] VILLAGE_PICKS = {"tavern", "smithy", "mill", "village_pavilion", "washhouse", "latrine", "midden", "farmer"};
   private static final String[] BIG_VILLAGE_PICKS = {"stable", "shepherd"};
   /** The landmarks this village or hamlet may build (`keep`); null for a pillagers' site: it builds all it wants. */
   private java.util.Set<String> kept;

   /**
    * The landmarks this village may build (the user's 35th list, 1g.34, "should be only max 2 landmarks in hamlets and
    * only max 5 landmarks in villages"; the pick "Everything, mixed": every prebuilt building that is no house counts,
    * and each village picks its five by its seed, always a well and a church, the other three varying): a village its
    * church, a well and three of the tavern, smithy, mill, pavilion, washhouse, latrine, midden and farmer's (a big one's
    * stable and shepherd's among them, the net shop and smokehouse of one by the water); a hamlet a well and its chapel, else a latrine or a mill. By dice of their own
    * (the plan's seed), so the layout's dice roll as before.
    */
   private java.util.Set<String> keep() {
      java.util.Set<String> keep = new java.util.LinkedHashSet<>();
      java.util.Random dice = new java.util.Random(this.plan.seed * 0x9E3779B97F4A7C15L + 134L);
      keep.add("well");
      if (this.plan.hamlet) {
         keep.add(this.plan.form == VillagePlan.Form.CHAPEL_HAMLET ? "chapel" : dice.nextInt(10) < 3 ? "mill" : "latrine");
         return keep;
      }

      keep.add("church");
      List<String> picks = new ArrayList<>(List.of(VILLAGE_PICKS));
      if (this.dwellings() >= WORKS_TWICE) {
         picks.addAll(List.of(BIG_VILLAGE_PICKS));
      }

      // (A village by the water its net shop and smokehouse among them.)
      if (this.plan.site.shore(new Point(0.0, 0.0)) <= WATER_BY) {
         picks.addAll(com.settlements2.core.city.fabric.Landmarks.WATER_VILLAGE);
      }

      java.util.Collections.shuffle(picks, dice);
      keep.addAll(picks.subList(0, VILLAGE_LANDMARKS - keep.size()));
      return keep;
   }

   /** A village (hamlet false) or hamlet at (x, z), of a form chosen by the seed. */
   public static VillagePlan plan(TerrainSource terrain, double x, double z, boolean hamlet, long seed) {
      Rnd form = StageRandom.of(seed, "village form");
      double r = form.nextFloat();
      VillagePlan.Form f = hamlet
         ? r < 0.35 ? VillagePlan.Form.FARMSTEADS : r < 0.7 ? VillagePlan.Form.ROADSIDE_ROW : VillagePlan.Form.CHAPEL_HAMLET
         : r < 0.35 ? VillagePlan.Form.GREEN : r < 0.7 ? VillagePlan.Form.STREET : VillagePlan.Form.CROSSROADS;
      return plan(terrain, x, z, f, seed);
   }

   /**
    * A village or hamlet of the given form. One with fewer buildings than its tier allows (hemmed in by water or
    * steep land) is laid out again from another seed, up to five times; the largest is kept if none is big enough.
    */
   public static VillagePlan plan(TerrainSource terrain, double x, double z, VillagePlan.Form form, long seed) {
      return plan(terrain, x, z, form, seed, null);
   }

   /**
    * A pillagers' site laid out as the villagers' settlement it reuses the plan of (Tier.planAs; the user's pick "5
    * steps"): a hamlet's a row along its road, a village's round a green (its centre). Gemini's buildings in place of the
    * landmarks (PillagerKinds), no mill, fields, wells or pavilion, its palisade by PillagerKinds.walls; the tents in
    * place of the houses are PillagerPlanner's.
    */
   public static VillagePlan pillagers(TerrainSource terrain, double x, double z, com.settlements2.core.city.archetype.Tier tier, long seed) {
      VillagePlan.Form form = tier.planAs() == com.settlements2.core.city.archetype.Tier.HAMLET ? VillagePlan.Form.ROADSIDE_ROW : VillagePlan.Form.GREEN;
      return plan(terrain, x, z, form, seed, tier);
   }

   private static VillagePlan plan(TerrainSource terrain, double x, double z, VillagePlan.Form form, long seed, com.settlements2.core.city.archetype.Tier pillager) {
      int least = (hamlet(form) ? com.settlements2.core.city.archetype.Tier.HAMLET : com.settlements2.core.city.archetype.Tier.VILLAGE).minBuildings;
      // (A pillagers' site: the try that placed the most of its buildings, all of them ending the search; a war camp's
      // first try on plains found room for four of its twelve.) (Its buildings only, not the public works, 1a.23: those take
      // house lots afterwards, PillagerPlanner.works.)
      if (pillager != null) {
         int wanted = 0;
         for (com.settlements2.core.city.PillagerKinds.Want w : com.settlements2.core.city.PillagerKinds.wants(pillager)) {
            wanted += com.settlements2.core.city.PillagerKinds.work(w.kind()) ? 0 : w.count();
         }

         VillagePlan most = null;
         int placed = -1;
         for (int k = 0; k < 6; k++) {
            VillagePlan v = planOnce(terrain, x, z, form, k == 0 ? seed : StageRandom.seed(seed, "village retry " + k), pillager);
            int n = (int)v.fabric.lots.stream().filter(l -> l.use == Lot.Use.LANDMARK && l.landmark != null
               && !com.settlements2.core.city.PillagerKinds.work(l.landmark)).count();
            if (n > placed || n == placed && v.buildings() > most.buildings()) {
               most = v;
               placed = n;
            }

            if (n >= wanted && v.buildings() >= least) {
               return v;
            }
         }

         return most;
      }

      VillagePlan best = null;
      for (int k = 0; k < 6; k++) {
         VillagePlan v = planOnce(terrain, x, z, form, k == 0 ? seed : StageRandom.seed(seed, "village retry " + k), pillager);
         if (best == null || v.buildings() > best.buildings()) {
            best = v;
         }

         if (v.buildings() >= least) {
            return v;
         }
      }

      return best;
   }

   private static boolean hamlet(VillagePlan.Form form) {
      return form == VillagePlan.Form.FARMSTEADS || form == VillagePlan.Form.ROADSIDE_ROW || form == VillagePlan.Form.CHAPEL_HAMLET;
   }

   private static VillagePlan planOnce(TerrainSource terrain, double x, double z, VillagePlan.Form form, long seed, com.settlements2.core.city.archetype.Tier pillager) {
      boolean hamlet = hamlet(form);
      int patches = hamlet ? 2 : 4;
      SiteAnalysis analysis = CityPlanner.analyse(terrain, x, z, patches);
      SiteFeatures f = SiteFeatures.measure(terrain, analysis, x, z, patches, Site.DENSE_UNIT);
      SiteFeatures.Placement at = f.place(com.settlements2.core.city.archetype.Recipe.Centre.FLAT);
      Site site = new Site(terrain, analysis, at.x(), at.z(), Site.DENSE_UNIT);
      VillagePlan plan = new VillagePlan(form, hamlet, site, seed);
      VillagePlanner p = new VillagePlanner(plan, StageRandom.of(seed, "village"));
      p.homeX = x;
      p.homeZ = z;
      p.pillager = pillager;
      if (pillager != null && hamlet) {
         p.roadHalf = PILLAGER_ROW_HALF;
      }

      if (pillager != null) {
         for (com.settlements2.core.city.PillagerKinds.Want w : com.settlements2.core.city.PillagerKinds.wants(pillager)) {
            p.pillagerRooms.put(com.settlements2.core.city.PillagerKinds.landmark(w), new double[]{w.kind().front(w.large()) + com.settlements2.core.world.Prebuilt.SPARE,
               w.kind().depth(w.large()) + com.settlements2.core.world.Prebuilt.SPARE});
         }
      }

      p.lay(f);
      // Buildings squared to the world (or to the palisade they stand near inside) and two blocks clear of it (user,
      // 2026-10-13).
      List<com.settlements2.core.city.fabric.Squaring.Wall> walls = new ArrayList<>();
      if (plan.palisade != null) {
         walls.add(new com.settlements2.core.city.fabric.Squaring.Wall(plan.palisade, null, 0.5, List.of(), 0.0, plan.palisadeGates, 2.5, false));
      }

      com.settlements2.core.city.fabric.Squaring.apply(plan.fabric.lots, plan.site, walls);
      return plan;
   }

   private void lay(SiteFeatures features) {
      VillagePlan.Form form = this.plan.form;
      Site site = this.plan.site;
      // The roads: how many, which ways (dry land), how far.
      int count = switch (form) {
         case GREEN -> 2 + this.rnd.nextInt(0, 3);
         case STREET, ROADSIDE_ROW -> 2;
         case CROSSROADS -> 3 + this.rnd.nextInt(0, 2);
         case FARMSTEADS -> 1 + this.rnd.nextInt(0, 2);
         case CHAPEL_HAMLET -> 3 + this.rnd.nextInt(0, 2);
      };
      List<Double> dirs = features.approaches(site.cx, site.cz, count, this.rnd);
      if (dirs.isEmpty()) {
         dirs = new ArrayList<>(List.of(this.rnd.nextFloat() * 2.0 * Math.PI));
      }

      if ((form == VillagePlan.Form.STREET || form == VillagePlan.Form.ROADSIDE_ROW) && dirs.size() >= 1) {
         // One road through: the second way straight on.
         dirs = new ArrayList<>(List.of(dirs.get(0), dirs.get(0) + Math.PI));
      }

      // The middle: a green, a small square where roads meet, or nothing.
      double greenR = switch (form) {
         case GREEN -> 6.0 + this.rnd.nextFloat() * 3.0;
         case CROSSROADS -> 2.6;
         case CHAPEL_HAMLET -> 2.0;
         default -> 0.0;
      };
      if (greenR > 0.0) {
         Polygon green = new Polygon();
         int n = form == VillagePlan.Form.GREEN ? 9 : 8;
         for (int k = 0; k < n; k++) {
            double a = k * 2.0 * Math.PI / n;
            double rr = greenR * (form == VillagePlan.Form.GREEN ? 0.8 + this.rnd.nextFloat() * 0.4 : 1.0);
            green.add(new Point(Math.cos(a) * rr, Math.sin(a) * rr));
         }

         this.plan.green = green;
         this.take(Geo.of(green));
      }

      double length = this.plan.hamlet ? 32.0 : 55.0;
      // (A war camp a big village, the user's pick "5 steps": its roads half as long again.)
      if (this.pillager == com.settlements2.core.city.archetype.Tier.WAR_CAMP) {
         length *= 1.5;
      }

      for (double dir : dirs) {
         List<Point> road = this.trace(dir, greenR * 0.9, length);
         if (road.size() >= 2) {
            this.plan.roads.add(road);
            this.take(this.roadArea(road));
         }
      }

      if (form == VillagePlan.Form.FARMSTEADS) {
         this.farmsteads();
      } else {
         if (form == VillagePlan.Form.GREEN) {
            // (A crossing's small square is too small to front: its sides would give slivers.)
            this.frontGreen();
         }

         this.roadside();
         this.houses();
         if (this.plan.houses() < (this.plan.hamlet ? 3 : 8)) {
            // Hemmed in (water, steep land): the rest gather round the middle.
            this.cluster();
         }

         this.kept = this.pillager == null ? this.keep() : null;
         this.landmarks();
         // (A pillagers' site: no commons, wells or pavilion, mill or fields; its palisade by its kind, citadel_4.)
         if (this.pillager == null) {
            this.commons();
            this.smallWorks();
         }
      }

      if (this.pillager == null) {
         this.mill(features);
      }

      if (form == VillagePlan.Form.CROSSROADS) {
         this.trimArms();
      }

      this.millTrack();

      boolean palisade = this.pillager != null ? com.settlements2.core.city.PillagerKinds.walls(this.pillager) == com.settlements2.core.city.PillagerKinds.Walls.PALISADE
         : !this.plan.hamlet && this.rnd.bool(0.25);
      if (palisade) {
         this.palisade();
      }

      if (this.pillager == com.settlements2.core.city.archetype.Tier.WAR_CAMP && this.plan.palisade != null) {
         this.trimOutside();
      }

      if (this.pillager == null) {
         if (this.millPoly != null && Countryside.MILL_MIDDLE.get()) {
            Point mc = this.millPoly.centroid();
            Countryside.NO_WOOD.set(new double[]{mc.x, mc.y, 45.0 / this.plan.site.unit});
         }

         try {
            this.fields();
         } finally {
            Countryside.NO_WOOD.set(null);
         }
      }

      this.trees();
   }

   // ------------------------------------------------------------------ roads

   /** A road out from the middle: steps of 1.5 units, each turning a little to keep level and off water. */
   private List<Point> trace(double dir, double start, double length) {
      Site site = this.plan.site;
      List<Point> road = new ArrayList<>();
      Point p = new Point(Math.cos(dir) * start, Math.sin(dir) * start);
      if (site.water(p)) {
         return road;
      }

      road.add(new Point(0.0, 0.0));
      road.add(p);
      double heading = dir;
      double step = 1.5;
      for (double walked = start; walked < length; walked += step) {
         double best = Double.MAX_VALUE;
         Point next = null;
         double nextHeading = heading;
         for (double turn : new double[]{0.0, -0.18, 0.18, -0.35, 0.35}) {
            double h = heading + turn;
            Point q = new Point(p.x + Math.cos(h) * step, p.y + Math.sin(h) * step);
            if (site.water(q)) {
               continue;
            }

            double climb = Math.abs(site.height(q) - site.height(p)) / (step * U);
            double cost = climb * 8.0 + Math.abs(Math.IEEEremainder(h - dir, 2.0 * Math.PI)) * 0.6 + Math.abs(turn) * 0.3;
            if (cost < best) {
               best = cost;
               next = q;
               nextHeading = h;
            }
         }

         if (next == null) {
            break;
         }

         road.add(next);
         p = next;
         heading = nextHeading;
      }

      return road;
   }

   private Geometry roadArea(List<Point> road) {
      Coordinate[] c = new Coordinate[road.size()];
      for (int i = 0; i < road.size(); i++) {
         c[i] = new Coordinate(road.get(i).x, road.get(i).y);
      }

      return Geo.F.createLineString(c).buffer(this.roadHalf);
   }

   private void take(Geometry g) {
      this.taken = Geo.union(this.taken, g);
   }

   /** How near a road's point a lot counts as along it (units), and how far a trimmed arm runs past its last lot (points). */
   static final double ARM_REACH = 2.5;
   static final int ARM_PAST = 2;
   /**
    * 1m.19 (the user's screenshot of 2026-11-19, "trim the extra paths coming from pillager war camp settlements", and
    * their list of that morning): a war camp's ways end ARM_PAST points (about eight blocks) past its palisade's gate
    * instead of running half as far again into the land round it; their ground given back. The roads between settlements
    * start at the ends as before.
    */
   private void trimOutside() {
      Geometry inside = Geo.of(this.plan.palisade);
      for (int r = 0; r < this.plan.roads.size(); r++) {
         List<Point> road = this.plan.roads.get(r);
         int in = 0;
         for (int i = road.size() - 1; i >= 0; i--) {
            if (inside.contains(Geo.F.createPoint(new Coordinate(road.get(i).x, road.get(i).y)))) {
               in = i;
               break;
            }
         }

         int cut = in + 1 + ARM_PAST;
         if (cut >= road.size() - 1) {
            continue;
         }

         this.taken = Geo.difference(this.taken, this.roadArea(road.subList(cut, road.size())));
         List<Point> trimmed = new ArrayList<>(road.subList(0, cut + 1));
         this.plan.roads.set(r, trimmed);
         this.take(this.roadArea(trimmed));
      }
   }

   /** An arm whose last lot is before this point (about 15 blocks from the middle) carries nothing past the crossing. */
   static final int ARM_BARE = 3;

   /**
    * 1m.39 (the user's list of 2026-11-19 morning, "remove the extra path of cross road village crossroads settlement";
    * their pick "Arms ending at nothing", docs/picks/crossroads-arms-2026-11-19.json): a crossroads village's arms cut
    * back to a little past their last lot (house, landmark, commons, mill), and an arm with none past the crossing
    * dropped while two or more stay; the cut road's ground given back for the fields. The roads between settlements
    * start at the arms' ends as before (PlanCost.ends).
    */
   private void trimArms() {
      List<Geometry> lots = new ArrayList<>();
      for (Lot l : this.plan.fabric.lots) {
         lots.add(Geo.of(l.shape));
      }

      List<int[]> lasts = new ArrayList<>();
      for (int r = 0; r < this.plan.roads.size(); r++) {
         List<Point> road = this.plan.roads.get(r);
         int last = 0;
         for (int i = road.size() - 1; i > 0 && last == 0; i--) {
            Geometry at = Geo.F.createPoint(new Coordinate(road.get(i).x, road.get(i).y));
            for (Geometry g : lots) {
               if (g.distance(at) <= ARM_REACH) {
                  last = i;
                  break;
               }
            }
         }

         lasts.add(new int[]{r, last});
      }

      // (The barest arms dropped first, while more than two stay.)
      lasts.sort(Comparator.comparingInt(a -> a[1]));
      int arms = this.plan.roads.size();
      List<List<Point>> kept = new ArrayList<>(this.plan.roads);
      for (int[] a : lasts) {
         List<Point> road = this.plan.roads.get(a[0]);
         int cut = a[1] < ARM_BARE && arms > 2 ? 0 : Math.min(road.size() - 1, Math.max(1, a[1] + ARM_PAST));
         if (cut == 0) {
            arms--;
         }

         if (cut >= road.size() - 1) {
            continue;
         }

         this.taken = Geo.difference(this.taken, this.roadArea(road.subList(Math.max(0, cut), road.size())));
         if (cut == 0) {
            kept.set(a[0], null);
         } else {
            List<Point> trimmed = new ArrayList<>(road.subList(0, cut + 1));
            kept.set(a[0], trimmed);
            this.take(this.roadArea(trimmed));
         }
      }

      this.plan.roads.clear();
      for (List<Point> road : kept) {
         if (road != null) {
            this.plan.roads.add(road);
            this.take(this.roadArea(road));
         }
      }

      if (this.plan.green != null) {
         this.take(Geo.of(this.plan.green));
      }
   }

   // ------------------------------------------------------------------ plots and houses

   /** Plots facing the green, all round it except where roads leave. */
   private void frontGreen() {
      Polygon green = this.plan.green;
      for (int i = 0; i < green.size(); i++) {
         Point a = green.get(i);
         Point b = green.get((i + 1) % green.size());
         this.walk(List.of(a, b), -1, 0.4, 0.0, true);
      }
   }

   /** Candidate plots both sides of every road. */
   private void roadside() {
      for (List<Point> road : this.plan.roads) {
         for (int side : new int[]{1, -1}) {
            this.walk(road.subList(1, road.size()), side, this.roadHalf + 0.1, Point.distance(road.get(0), road.get(1)), false);
         }
      }
   }

   /**
    * Plots along a line, walked by its length (a road bends in short steps; a plot spans several): frontage 8-12
    * blocks, depth 7-12 units (a croft behind the house), on side `side` of it (+1 left, -1 right), `off` from its
    * middle; each remembered with its distance from the village's middle.
    */
   private void walk(List<Point> line, int side, double off, double startDist, boolean green) {
      double[] at = new double[line.size()];
      for (int i = 1; i < line.size(); i++) {
         at[i] = at[i - 1] + Point.distance(line.get(i - 1), line.get(i));
      }

      double total = at[line.size() - 1];
      for (double t = 0.0; t < total - 1.0; ) {
         double w = (8.0 + this.rnd.nextFloat() * 4.0) / U;
         double e = Math.min(total, t + w);
         Point a = along(line, at, t);
         Point b = along(line, at, e);
         double len = Point.distance(a, b);
         if (len < 1.0) {
            break;
         }

         double ux = (b.x - a.x) / len;
         double uy = (b.y - a.y) / len;
         double nx = -uy * side;
         double ny = ux * side;
         double d = this.plan.hamlet ? 7.0 + this.rnd.nextFloat() * 4.0 : 6.0 + this.rnd.nextFloat() * 5.0;
         Point p0 = new Point(a.x + nx * off, a.y + ny * off);
         Point p1 = new Point(b.x + nx * off, b.y + ny * off);
         Point p2 = new Point(p1.x + nx * d, p1.y + ny * d);
         Point p3 = new Point(p0.x + nx * d, p0.y + ny * d);
         this.candidates.add(new Object[]{p0, p1, p2, p3, startDist + t, green});
         t = e;
      }
   }

   /** The point at distance t along a polyline whose cumulative lengths are `at`. */
   private static Point along(List<Point> line, double[] at, double t) {
      for (int i = 1; i < line.size(); i++) {
         if (t <= at[i] || i == line.size() - 1) {
            double seg = at[i] - at[i - 1];
            double k = seg < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, (t - at[i - 1]) / seg));
            Point a = line.get(i - 1);
            Point b = line.get(i);
            return new Point(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k);
         }
      }

      return line.get(line.size() - 1);
   }

   /** How many more house lots an outpost lays than a village (1k.7). */
   static final int OUTPOST_MORE = 28;

   /** Plots taken in order of distance from the middle, each kept by the density there, until the size is reached. */
   private void houses() {
      int target = this.plan.hamlet ? 5 + this.rnd.nextInt(0, 6) : 18 + this.rnd.nextInt(0, 30);
      double sigma = this.plan.hamlet ? 14.0 : 26.0;
      // (A war camp: two dozen more and further out, its twelve buildings taking theirs; it kept five tents.)
      if (this.pillager == com.settlements2.core.city.archetype.Tier.WAR_CAMP) {
         target += 24;
         sigma = 40.0;
      }
      // (An outpost: about three times its buildings since the 39th list's 1k.7, each on a lot of its own, and its tents
      // on the house lots left: so many more lots, a little further out, on the same roads.)
      if (this.pillager == com.settlements2.core.city.archetype.Tier.OUTPOST) {
         target += OUTPOST_MORE;
         sigma = 34.0;
      }

      this.candidates.sort(Comparator.comparingDouble(c -> (Boolean)c[5] ? -1.0 : (Double)c[4]));
      int built = 0;
      for (Object[] c : this.candidates) {
         if (built >= target) {
            break;
         }

         double dist = (Double)c[4];
         double density = (Boolean)c[5] ? 1.0 : Math.exp(-dist / sigma);
         if (built >= 2 && this.rnd.nextFloat() > density * 1.15) {
            continue;
         }

         Lot lot = this.plot((Point)c[0], (Point)c[1], (Point)c[2], (Point)c[3], Lot.Use.HOUSE);
         if (lot != null) {
            built++;
         }
      }
   }

   /** Plots in a ring round the middle, facing it: for a site too cramped for plots along the roads. */
   private void cluster() {
      int want = (this.plan.hamlet ? 3 : 8) - this.plan.houses();
      double r = this.plan.green == null ? 4.5 : Math.max(4.5, this.radius(this.plan.green) + 1.2);
      for (int ring = 0; ring < 3 && want > 0; ring++, r += 7.0) {
         // Plots about four units along the ring, wider than they are deep where the houses stand.
         int n = Math.max(5, (int)(2.0 * Math.PI * r / 4.2));
         double start = this.rnd.nextFloat() * 2.0 * Math.PI;
         for (int k = 0; k < n && want > 0; k++) {
            double a0 = start + k * 2.0 * Math.PI / n;
            double a1 = a0 + 2.0 * Math.PI / n * 0.8;
            Point p0 = new Point(Math.cos(a1) * r, Math.sin(a1) * r);
            Point p1 = new Point(Math.cos(a0) * r, Math.sin(a0) * r);
            double d = 6.0;
            Point p2 = new Point(p1.x + Math.cos(a0) * d, p1.y + Math.sin(a0) * d);
            Point p3 = new Point(p0.x + Math.cos(a1) * d, p0.y + Math.sin(a1) * d);
            if (this.plot(p0, p1, p2, p3, Lot.Use.HOUSE) != null) {
               want--;
            }
         }
      }
   }

   private double radius(Polygon p) {
      double r = 0.0;
      for (Point v : p) {
         r = Math.max(r, v.length());
      }

      return r;
   }

   /** A plot cut from the free land, with a cottage at its front and maybe a barn or shed behind. */
   private Lot plot(Point p0, Point p1, Point p2, Point p3, Lot.Use use) {
      Geometry whole = Geo.quad(p0, p1, p2, p3);
      Polygon shape = this.frontPiece(Geo.difference(whole, this.taken), p0, p1);
      // Most of the plot or none (a sliver left between two others is no plot).
      if (shape == null || Math.abs(shape.square()) < Math.max(10.0, whole.getArea() * 0.5) || this.plan.site.water(shape.centroid())) {
         return null;
      }

      for (Point v : shape) {
         if (this.plan.site.water(v)) {
            return null;
         }
      }

      Lot lot = new Lot(shape, p0, p1, Frontage.STREET, use, null, WardType.VILLAGE);
      // Mostly one storey (the user, 2026-10-15: "less double or more storied structures in smaller settlements like
      // villages"): two on one house in four in a village, one in eight in a hamlet (one in two until 2026-10-17).
      lot.storeys = this.rnd.nextInt(0, this.plan.hamlet ? 8 : 4) == 0 ? 2 : 1;
      double fw = Point.distance(p0, p1);
      double ux = (p1.x - p0.x) / fw;
      double uy = (p1.y - p0.y) / fw;
      double nx = (p3.x - p0.x) / Point.distance(p0, p3);
      double ny = (p3.y - p0.y) / Point.distance(p0, p3);
      double side = Math.min(0.6, fw * 0.15);
      double back = 0.3;
      double depth = (7.0 + this.rnd.nextFloat() * 3.0) / U;
      Geometry room = Geo.quad(new Point(p0.x + ux * side + nx * back, p0.y + uy * side + ny * back),
         new Point(p1.x - ux * side + nx * back, p1.y - uy * side + ny * back),
         new Point(p1.x - ux * side + nx * (back + depth), p1.y - uy * side + ny * (back + depth)),
         new Point(p0.x + ux * side + nx * (back + depth), p0.y + uy * side + ny * (back + depth)));
      Polygon house = Geo.largest(Geo.intersection(Geo.of(shape), room));
      if (house == null || Math.abs(house.square()) < Math.max(2.0, room.getArea() * 0.6)) {
         return null;
      }

      lot.footprint = house;
      if (this.rnd.bool(0.5)) {
         // A barn or shed in the croft.
         double bx = (p0.x + p1.x) / 2.0 + nx * (back + depth + 1.5);
         double by = (p0.y + p1.y) / 2.0 + ny * (back + depth + 1.5);
         double bw = 1.2 + this.rnd.nextFloat() * 0.8;
         double bd = 1.0 + this.rnd.nextFloat() * 0.8;
         Polygon barn = Geo.largest(Geo.intersection(Geo.of(shape), Geo.quad(new Point(bx - ux * bw, by - uy * bw), new Point(bx + ux * bw, by + uy * bw),
            new Point(bx + ux * bw + nx * bd * 2, by + uy * bw + ny * bd * 2), new Point(bx - ux * bw + nx * bd * 2, by - uy * bw + ny * bd * 2))));
         if (barn != null && Math.abs(barn.square()) > 1.0) {
            lot.sheds.add(barn);
         }
      }

      this.take(Geo.of(shape));
      this.plan.fabric.lots.add(lot);
      return lot;
   }

   private Polygon frontPiece(Geometry g, Point p0, Point p1) {
      Polygon best = null;
      for (Polygon piece : Geo.polygons(g)) {
         boolean touches = false;
         for (Point v : piece) {
            touches |= distance(v, p0, p1) < 0.2;
         }

         if (touches && (best == null || Math.abs(piece.square()) > Math.abs(best.square()))) {
            best = piece;
         }
      }

      return best;
   }

   /** Hamlet of farmsteads: each a farmhouse, barn and stable round a yard, on the track. */
   private void farmsteads() {
      int n = 2 + this.rnd.nextInt(0, 3);
      int made = 0;
      for (List<Point> road : this.plan.roads) {
         for (int i = 3; i < road.size() && made < n; i += 6) {
            Point a = road.get(i - 1);
            Point b = road.get(i);
            double len = Point.distance(a, b);
            double ux = (b.x - a.x) / len;
            double uy = (b.y - a.y) / len;
            int side = this.rnd.bool() ? 1 : -1;
            double nx = -uy * side;
            double ny = ux * side;
            double w = 5.0;
            double d = 6.0;
            Point p0 = new Point(a.x + nx * 1.0, a.y + ny * 1.0);
            Point p1 = new Point(a.x + ux * w + nx * 1.0, a.y + uy * w + ny * 1.0);
            Point p2 = new Point(p1.x + nx * d, p1.y + ny * d);
            Point p3 = new Point(p0.x + nx * d, p0.y + ny * d);
            Lot lot = this.plot(p0, p1, p2, p3, Lot.Use.HOUSE);
            if (lot == null) {
               continue;
            }

            // Barn and stable on the yard's other sides.
            lot.sheds.clear();
            Point m = new Point((p0.x + p2.x) / 2.0, (p0.y + p2.y) / 2.0);
            lot.sheds.add(rect(new Point(m.x + nx * 1.6 - ux * 0.7, m.y + ny * 1.6 - uy * 0.7), ux, uy, 1.5, 1.0));
            lot.sheds.add(rect(new Point(m.x + ux * 1.75 + nx * 1.5, m.y + uy * 1.75 + ny * 1.5), nx, ny, 1.1, 0.7));
            Geometry house = lot.footprint == null ? Geo.F.createPolygon() : Geo.of(lot.footprint).buffer(0.2);
            lot.sheds.removeIf(s -> !Geo.of(lot.shape).contains(Geo.of(s)) || Geo.of(s).intersects(house));
            lot.landmark = "farmstead";
            made++;
         }
      }
   }

   private static Polygon rect(Point c, double ux, double uy, double halfLong, double halfShort) {
      double nx = -uy;
      double ny = ux;
      Polygon r = new Polygon();
      r.add(new Point(c.x - ux * halfLong - nx * halfShort, c.y - uy * halfLong - ny * halfShort));
      r.add(new Point(c.x + ux * halfLong - nx * halfShort, c.y + uy * halfLong - ny * halfShort));
      r.add(new Point(c.x + ux * halfLong + nx * halfShort, c.y + uy * halfLong + ny * halfShort));
      r.add(new Point(c.x - ux * halfLong + nx * halfShort, c.y - uy * halfLong + ny * halfShort));
      return r;
   }

   // ------------------------------------------------------------------ the village's buildings

   /** A pillagers' site's buildings by their landmark names, each as many times as it wants (PillagerKinds). */
   private String[] pillagerWanted() {
      List<String> names = new ArrayList<>();
      for (com.settlements2.core.city.PillagerKinds.Want w : com.settlements2.core.city.PillagerKinds.wants(this.pillager)) {
         // (Not the public works: they take house lots afterwards, PillagerPlanner.works.)
         for (int i = 0; i < (com.settlements2.core.city.PillagerKinds.work(w.kind()) ? 0 : w.count()); i++) {
            names.add(com.settlements2.core.city.PillagerKinds.landmark(w));
         }
      }

      return names.toArray(new String[0]);
   }

   /** The church on the best plot by the middle (a chapel in a chapel hamlet), the tavern, the smithy, a well. */
   private void landmarks() {
      List<Lot> lots = new ArrayList<>(this.plan.fabric.lots);
      lots.sort(Comparator.comparingDouble(l -> Point.distance(l.shape.centroid(), new Point(0.0, 0.0))));
      boolean chapelOnly = this.plan.form == VillagePlan.Form.CHAPEL_HAMLET;
      String[] wanted = this.pillager != null ? this.pillagerWanted()
         : this.plan.hamlet ? chapelOnly ? new String[]{"chapel"} : new String[]{} : new String[]{"church", "tavern", "smithy"};
      // (Only the ones this village picked, 1g.34.)
      if (this.kept != null) {
         wanted = java.util.Arrays.stream(wanted).filter(this.kept::contains).toArray(String[]::new);
      }

      int k = 0;
      // (Where a pillagers' fighting pit was cut, for its supply depot; where a hideout's first watchtower was.)
      Point pitAt = null;
      Point towerAt = null;
      for (String name : wanted) {
         // (Nor the church's cemetery, taken just before.)
         // (Nor one an earlier landmark's square took.)
         while (k < lots.size() && (lots.get(k).use == Lot.Use.LANDMARK || lots.get(k).use == Lot.Use.CEMETERY || !this.plan.fabric.lots.contains(lots.get(k)))) {
            k++;
         }

         if (k >= lots.size()) {
            break;
         }

         // ChatGPT's builders need their room inside the lot, a block in from the edge (its smithy 10 x 12, a tower church
         // 10 x 20, a tavern 11 x 12): the nearest lot that roomy, else the next as before (S2: every kind, the user's
         // 0v.4, "make sure the important buildigns are not failing").
         double[] room = ROOM.get(name);
         if (room != null) {
            for (int r = k; r < lots.size(); r++) {
               Lot l = lots.get(r);
               if (l.use != Lot.Use.LANDMARK && l.use != Lot.Use.CEMETERY && roomy(l, room[0], room[1])) {
                  lots.add(k, lots.remove(r));
                  break;
               }
            }
         }

         // (Since 0y.4 a square on the world's axes for the biggest of its templates that fits, cut beside a road near the
         // middle over up to LANDMARK_HOUSES houses (carve): the user's "Yes, same rule", 2026-11-02; a strip at the road's
         // slant held none of them. Where none fits, a lot as before.)
         Lot carved = null;
         int buildings = this.plan.buildings();
         int dwellings = this.dwellings();
         double[][] rooms = this.pillagerRooms.containsKey(name) ? new double[][]{this.pillagerRooms.get(name)} : com.settlements2.core.world.Prebuilt.rooms(name);
         // (Each near the middle, LANDMARK_NEAR, over LANDMARK_HOUSES houses, the biggest first; then the smallest within
         // twice that over twice as many (a green and its roads fill a green village's middle); then the smallest wherever
         // it fits: a church at the edge had no churchyard.)
         List<double[]> tries = new ArrayList<>();
         for (double[] r : rooms) {
            tries.add(new double[]{r[0], r[1], LANDMARK_HOUSES, 1});
         }

         if (rooms.length > 0) {
            double[] small = rooms[rooms.length - 1];
            tries.add(new double[]{small[0], small[1], LANDMARK_HOUSES * 2, 2});
            // (Not a pillagers' building: one far out stood outside its palisade; it tries three times as far, over three
            // times the houses, instead: a war camp's twelve found room for four.)
            if (this.pillager == null) {
               tries.add(new double[]{small[0], small[1], LANDMARK_HOUSES, 0});
            } else {
               tries.add(new double[]{small[0], small[1], LANDMARK_HOUSES * 3, 3});
            }
         }

         // (A pillagers' supply depot cut by their fighting pit, cut before it: the user's pick for 1a.3, "Supply depot or
         // cookhouse".)
         Point by = this.pillager != null && com.settlements2.core.city.PillagerKinds.byPit(name) ? pitAt : null;
         // (A hideout's two watchtowers at its row's ends, the user's 34th list, 1f.12, "pillager hideout roadside row,
         // needs other structure types, like towers": the first the farthest from the middle, the second the farthest from
         // the first, each within END_REACH.)
         boolean end = this.pillager == com.settlements2.core.city.archetype.Tier.HIDEOUT && name.startsWith("pillager_watchtower_bastion_");
         Point from = towerAt;
         for (double[] t : tries) {
            double reach = end ? END_REACH : t[3] * LANDMARK_NEAR;
            carved = this.carve(new double[]{t[0], t[1]}, c -> reach > 0.0 && c.length() * U > reach ? Double.POSITIVE_INFINITY
               : end ? from != null ? -Point.distance(c, from) : -c.length() : by != null ? Point.distance(c, by) : c.length(), (int)t[2], true);
            if (carved != null) {
               break;
            }
         }

         // (Its houses still counted, as a town's (Fabric.joined) and the waterfront's: the village's size and its small
         // works as before.)
         if (carved != null) {
            this.plan.waterTaken += Math.max(0, buildings - this.plan.buildings() + 1);
            this.landmarkHouses += Math.max(0, dwellings - this.dwellings());
         }

         // (A pillagers' building only where its template's square was cut: the strips along the road hold none.)
         if (carved == null && this.pillager != null) {
            continue;
         }

         Lot lot = carved != null ? carved : lots.get(k++);
         if (carved != null) {
            carved.footprint = carved.footprint != null ? carved.footprint : carved.shape;
            carved.sheds.clear();
         }

         // (Too narrow, a village's lots being strips along the road: grown into its neighbours along the road, their
         // houses gone, until it has its room.)
         if (carved == null && room != null && !roomy(lot, room[0], room[1])) {
            List<Lot> gone = new ArrayList<>();
            Lot grown = this.grow(lot, room, gone, false);
            for (Lot g : gone) {
               int at = lots.indexOf(g);
               if (at >= 0) {
                  lots.remove(at);
                  k -= at < k ? 1 : 0;
               }
            }

            if (grown != lot) {
               int here = lots.indexOf(lot);
               if (here >= 0) {
                  lots.set(here, grown);
               }

               int there = this.plan.fabric.lots.indexOf(lot);
               if (there >= 0) {
                  this.plan.fabric.lots.set(there, grown);
               } else {
                  this.plan.fabric.lots.add(grown);
               }

               lot = grown;
            }
         }

         lot.use = Lot.Use.LANDMARK;
         lot.landmark = name;
         if (name.startsWith("pillager_fighting_pit_")) {
            pitAt = (lot.footprint != null ? lot.footprint : lot.shape).centroid();
         }

         if (end) {
            towerAt = (lot.footprint != null ? lot.footprint : lot.shape).centroid();
         }

         lot.storeys = name.equals("church") ? 2 : 1;
         if (carved == null && (name.equals("church") || name.equals("chapel"))) {
            // A longer building, its churchyard round it.
            Polygon fp = lot.footprint;
            Point c = fp.centroid();
            lot.footprint = com.settlements2.core.city.Footprints.scaled(fp, name.equals("church") ? 1.25 : 1.0);
            Polygon clipped = Geo.largest(Geo.intersection(Geo.of(lot.footprint), Geo.of(lot.shape)));
            lot.footprint = clipped != null ? clipped : fp;
            lot.sheds.clear();
         }

         // ChatGPT's builders (docs/CHATGPT-MERGE.md) build on a rectangle at any heading (its LandmarkAngled): a
         // village's lots are long rectangles at the road's slant, so the building takes the lot, a block in from its
         // edge (a house's footprint left the church a 5 x 8 it could not use; one along the world's axes no more).
         if (carved == null && (name.equals("church") || name.equals("chapel") || name.equals("tavern") || name.equals("smithy"))) {
            // (S2: the biggest rectangle along its road in the lot, a block in from its edge, no bigger than makes a
            // well-proportioned building, its front on the road: the user's screenshots of 2026-10-17, "landmarks too
            // wide", "landmarks too thing and too long"; a grown lot is no rectangle.)
            double[] most = MOST.get(name);
            Polygon site = most == null || lot.frontA == null || lot.frontB == null ? null : frontRect(lot.shape, lot.frontA, lot.frontB, most[0], most[1]);
            Polygon inset = site != null ? site : Geo.largest(Geo.of(lot.shape).buffer(-1.0 / com.settlements2.core.city.Site.DENSE_UNIT));
            if (inset != null && inset.size() == 4) {
               lot.footprint = inset;
               lot.sheds.clear();
            }
         }

         // Its churchyard (the user, 2026-10-15: "graveyards should always be near church/chapel"): the nearest free lot
         // within about thirty blocks, its house given up; the graves are built by the world's Graveyard.
         if (name.equals("church") || name.equals("chapel")) {
            // (Since 2026-10-31 square, the user's 0y.29: the nearest lot within forty blocks holding a square 12 wide along
            // the world's axes, else 10, else 8, else the nearest within thirty as before; Graveyard lays the square.)
            Lot yard = null;
            for (double[] want : new double[][]{{12.0, 40.0}, {10.0, 40.0}, {8.0, 40.0}, {0.0, 30.0}}) {
               double nearest = want[1] / com.settlements2.core.city.Site.DENSE_UNIT;
               for (Lot other : this.plan.fabric.lots) {
                  if (other == lot || other.use != Lot.Use.HOUSE && other.use != Lot.Use.GARDEN && other.use != Lot.Use.VACANT) {
                     continue;
                  }

                  double d = Point.distance(other.shape.centroid(), lot.shape.centroid());
                  if (d < nearest && (want[0] == 0.0 || squareRoomy(other, want[0], want[0]))) {
                     nearest = d;
                     yard = other;
                  }
               }

               if (yard != null) {
                  break;
               }
            }

            // (None free near a church its template's square put out at the edge: a square of its own cut beside the road
            // within forty blocks of it, 0y.4.)
            if (yard == null && carved != null) {
               Point at = lot.shape.centroid();
               yard = this.carve(YARD_ROOM, c -> Point.distance(c, at) * U > 40.0 ? Double.POSITIVE_INFINITY : Point.distance(c, at), CARVE_HOUSES, true);
            }

            if (yard != null) {
               yard.use = Lot.Use.CEMETERY;
               yard.footprint = null;
               yard.sheds.clear();
               yard.storeys = 0;
               Point c = yard.shape.centroid();
               this.plan.fabric.trees.add(new Point(c.x + 0.6, c.y - 0.6));
            }
         }

         // (The churchyard's tree, off the church.)
         if ((name.equals("church") || name.equals("chapel")) && lot.footprint != null) {
            Point c = lot.shape.centroid();
            Point tree = new Point(c.x + 2.0, c.y + 1.0);
            if (!Geo.of(lot.footprint).contains(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(tree.x, tree.y)))) {
               this.plan.fabric.trees.add(tree);
            }
         }
      }

      if (this.plan.green != null) {
         // A well in the middle of the green or square.
         Polygon well = new Polygon();
         for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3.0;
            well.add(new Point(Math.cos(a) * 0.4, Math.sin(a) * 0.4));
         }

         Lot green = new Lot(this.plan.green, null, null, Frontage.NONE, Lot.Use.LANDMARK, null, WardType.VILLAGE);
         green.landmark = this.plan.form == VillagePlan.Form.GREEN ? "village_green" : "square";
         green.sheds.add(well);
         this.plan.fabric.lots.add(green);
      }
   }

   /** One house lot in this many is left open as a common (OC-2), in villages of COMMONS_FROM houses or more. */
   static final int COMMON_EVERY = 7;
   static final int COMMONS_FROM = 8;

   /**
    * Open commons (OC-2, the user's pick of 2026-10-18: "some lots in villages and towns stay open grass"): one house lot
    * in COMMON_EVERY, chosen by its place (not by the planner's dice, so the rest of the village comes out as before),
    * left open: grass, a tree, sheep or a cow (`Commons`); room for the player to build and, with the compat mod, for
    * installed mods' village pieces. Hamlets and villages of fewer than COMMONS_FROM houses keep all theirs.
    */
   private void commons() {
      List<Lot> houses = new ArrayList<>();
      for (Lot lot : this.plan.fabric.lots) {
         if (lot.use == Lot.Use.HOUSE && lot.footprint != null) {
            houses.add(lot);
         }
      }

      if (this.plan.hamlet || houses.size() < COMMONS_FROM) {
         return;
      }

      houses.sort(java.util.Comparator.comparingInt(l -> Math.floorMod(Double.hashCode(l.shape.get(0).x * 31.0 + l.shape.get(0).y), 1 << 16)));
      for (int k = 0; k < houses.size() / COMMON_EVERY; k++) {
         Lot lot = houses.get(k);
         lot.use = Lot.Use.VACANT;
         lot.footprint = null;
         lot.sheds.clear();
      }
   }

   /** A watermill on a stream close by, else a windmill on the highest ground round about (some hamlets go without). */
   private void mill(SiteFeatures features) {
      // (Only where the village or hamlet picked it, 1g.34; a farmsteads' hamlet, which picks none, as before.)
      if (this.kept != null ? !this.kept.contains("mill") : this.plan.hamlet && !this.rnd.bool(0.3)) {
         return;
      }

      Site site = this.plan.site;
      Point best = null;
      double bestH = -Double.MAX_VALUE;
      for (int k = 0; k < 40; k++) {
         double a = this.rnd.nextFloat() * 2.0 * Math.PI;
         double r = 18.0 + this.rnd.nextFloat() * 20.0;
         Point p = new Point(Math.cos(a) * r, Math.sin(a) * r);
         if (site.water(p) || this.taken.distance(Geo.F.createPoint(new Coordinate(p.x, p.y))) < 4.0) {
            continue;
         }

         double h = site.height(p);
         if (h > bestH) {
            bestH = h;
            best = p;
         }
      }

      if (best == null) {
         return;
      }

      // A stream close by: a watermill on its bank, the side towards the village.
      if (features.riverPoint != null && features.riverDistance < 40.0 * U) {
         Point river = site.toModel(features.riverPoint[0], features.riverPoint[1]);
         double d = Math.max(1e-6, river.length());
         for (double t = 0.0; t < 1.0; t += 0.02) {
            Point p = new Point(river.x * (1.0 - t), river.y * (1.0 - t));
            if (!site.water(p) && !site.water(new Point(p.x + river.x / d * 1.5, p.y + river.y / d * 1.5))) {
               continue; // still too far from the water's edge
            }

            if (site.water(p)) {
               continue;
            }

            // Back from the edge until the whole mill stands on the bank (its wheel turns in the water beside it).
            for (double back = 1.3; back < 6.0; back += 0.5) {
               Point c = new Point(p.x - river.x / d * back, p.y - river.y / d * back);
               Polygon mill = rect(c, -river.y / d, river.x / d, 1.6, 1.1);
               boolean dry = true;
               for (Point q : com.settlements2.core.city.Footprints.samples(mill, 0.5, 0.4)) {
                  dry &= !site.water(q);
               }

               if (dry && !this.taken.intersects(Geo.of(mill).buffer(0.6))) {
                  Polygon base = rect(new Point(p.x - river.x / d * (back - 0.6), p.y - river.y / d * (back - 0.6)), -river.y / d, river.x / d, 2.6,
                     1.9);
                  Lot lot = new Lot(base, null, null, Frontage.WATER, Lot.Use.LANDMARK, null, WardType.VILLAGE);
                  lot.landmark = "watermill";
                  lot.footprint = mill;
                  lot.storeys = 2;
                  this.plan.fabric.lots.add(lot);
                  this.take(Geo.of(base).buffer(1.0));
                  return;
               }
            }

            break;
         }
      }

      // A windmill: the timber mill (ChatGPT's, cardinal only, its lot its template's size, Countryside.MILL, 1g.15) on the
      // highest, levelest open ground round about, clear of the village.
      double reach = 55.0;
      Polygon around = new Polygon();
      around.add(new Point(-reach, -reach));
      around.add(new Point(reach, -reach));
      around.add(new Point(reach, reach));
      around.add(new Point(-reach, reach));
      // LIST-40 1n.15 (the user: "windwill ... should spawn in the middle of the fields surrounded by fields"; their pick "A:
      // middle of the fields"): the place with the most field-to-be all round it (the fields() disc, off the village's plots,
      // roads and water), its yard 2 blocks of grass; the cart track follows in millTrack.
      Polygon[] mill;
      if (Countryside.MILL_MIDDLE.get()) {
         Point home = site.toModel(this.homeX, this.homeZ);
         double fieldReach = this.fieldReach();
         org.locationtech.jts.geom.prep.PreparedGeometry plots = org.locationtech.jts.geom.prep.PreparedGeometryFactory.prepare(this.taken.buffer(1.0));
         List<Point[]> roadSegments = new ArrayList<>();
         for (List<Point> road : this.plan.roads) {
            for (int i = 1; i < road.size(); i++) {
               roadSegments.add(new Point[]{road.get(i - 1), road.get(i)});
            }
         }

         double half = Countryside.millHalf(0) + Countryside.MILL_YARD;
         mill = Countryside.openMill(site, around, this.taken.buffer(2.0), 0, 0.0,
            q -> Countryside.MILL_CROP_WEIGHT * Countryside.ringShare(r -> Point.distance(r, home) <= fieldReach && !site.water(r)
               && site.height(r) - site.height(new Point(0.0, 0.0)) <= Countryside.FIELD_ABOVE
               && !plots.intersects(Geo.F.createPoint(new Coordinate(r.x, r.y))), q, half, site.unit),
            q -> q.length() < 18.0 || Countryside.wayDistance(roadSegments, q) * site.unit > Countryside.TRACK_NEAR);
      } else {
         mill = com.settlements2.core.city.fabric.Countryside.millSite(site, around, this.taken.buffer(2.0), 0,
            q -> q.length() < 18.0);
      }

      if (mill == null) {
         return;
      }

      Lot lot = new Lot(mill[1], null, null, Frontage.NONE, Lot.Use.LANDMARK, null, WardType.VILLAGE);
      lot.landmark = "windmill";
      lot.footprint = mill[0];
      lot.storeys = 3;
      this.plan.fabric.lots.add(lot);
      // (Not taken: the fields up to its lot, the user's "add fields around them", 1m.80.)
      this.millLot = Geo.of(mill[1]);
      this.millPoly = mill[1];
   }

   /** The windmill's lot, for its track (LIST-40 1n.15); null when there is no windmill. */
   private Polygon millPoly;

   /** How far (units) the village's fields reach from its home: the fields() disc. */
   private double fieldReach() {
      com.settlements2.core.city.archetype.Tier own = this.plan.hamlet ? com.settlements2.core.city.archetype.Tier.HAMLET : com.settlements2.core.city.archetype.Tier.VILLAGE;
      double reachBlocks = own.reach * own.landFactor();
      return (reachBlocks - com.settlements2.core.city.CityPlan.CLIP_MARGIN - 2.0) / this.plan.site.unit;
   }

   /**
    * LIST-40 1n.15 ("it should spawn in the middle of the fields ... "; their pick "A"): the windmill's cart track, 2 blocks
    * wide, straight in from the nearest road, kept off the village's lots, water; the fields are cut from it (millLot).
    * Laid after the arms are trimmed, so it ends on a road that stays.
    */
   private void millTrack() {
      if (this.millPoly == null || !Countryside.MILL_MIDDLE.get()) {
         return;
      }

      Geometry roads = Geo.F.createPolygon();
      List<Point[]> ways = new ArrayList<>();
      for (List<Point> road : this.plan.roads) {
         roads = Geo.union(roads, this.roadArea(road));
         for (int i = 1; i < road.size(); i++) {
            ways.add(new Point[]{road.get(i - 1), road.get(i)});
         }
      }

      Geometry houses = Geo.difference(this.taken, roads);
      Point[] track = Countryside.millTrack(this.plan.site, this.millPoly, ways, strip -> strip.intersects(houses));
      if (track == null) {
         return;
      }

      this.plan.fabric.lanes.add(track);
      this.millLot = Geo.union(this.millLot, Geo.F.createLineString(new Coordinate[]{new Coordinate(track[0].x, track[0].y),
         new Coordinate(track[1].x, track[1].y)}).buffer(Countryside.TRACK_HALF / this.plan.site.unit));
   }

   /** Whether a lot holds a rectangle of a x b blocks (its narrowest enclosing rectangle's sides, either way round). */
   /**
    * A lot grown along its road into the house lots beside it (the same road's, touching it), the nearest first, until
    * it has `room` (square: along the world's axes, `squareRoomy`) or four are taken; the lots taken go into `gone` and out
    * of the village. A new lot, or `lot` itself.
    */
   private Lot grow(Lot lot, double[] room, List<Lot> gone, boolean square) {
      Lot now = lot;
      for (int t = 0; t < 4 && !fits(now, room, square) && now.frontA != null && now.frontB != null; t++) {
         double len = Point.distance(now.frontA, now.frontB);
         if (len < 1e-6) {
            break;
         }

         double ux = (now.frontB.x - now.frontA.x) / len;
         double uy = (now.frontB.y - now.frontA.y) / len;
         Point c = now.shape.centroid();
         Geometry here = Geo.of(now.shape);
         Lot best = null;
         double near = Double.MAX_VALUE;
         for (Lot o : this.plan.fabric.lots) {
            if (o == now || o.use != Lot.Use.HOUSE || o.frontA == null || o.frontB == null || Geo.of(o.shape).distance(here) > 0.1) {
               continue;
            }

            double ol = Point.distance(o.frontA, o.frontB);
            Point oc = o.shape.centroid();
            double along = Math.abs((oc.x - c.x) * ux + (oc.y - c.y) * uy);
            double across = Math.abs(-(oc.x - c.x) * uy + (oc.y - c.y) * ux);
            double cos = ol < 1e-6 ? 0.0 : Math.abs((o.frontB.x - o.frontA.x) * ux + (o.frontB.y - o.frontA.y) * uy) / ol;
            if (cos < 0.9 || across > along) {
               continue;
            }

            if (along < near) {
               near = along;
               best = o;
            }
         }

         if (best == null) {
            break;
         }

         Polygon shape = Geo.largest(Geo.union(here, Geo.of(best.shape)).buffer(0.05).buffer(-0.05));
         if (shape == null) {
            break;
         }

         // (Its front: the two outermost of the lots' front corners along the road.)
         Point[] corners = {now.frontA, now.frontB, best.frontA, best.frontB};
         Point lo = corners[0];
         Point hi = corners[0];
         for (Point p : corners) {
            double s = (p.x - now.frontA.x) * ux + (p.y - now.frontA.y) * uy;
            lo = s < (lo.x - now.frontA.x) * ux + (lo.y - now.frontA.y) * uy ? p : lo;
            hi = s > (hi.x - now.frontA.x) * ux + (hi.y - now.frontA.y) * uy ? p : hi;
         }

         Lot joined = new Lot(shape, lo, hi, now.front, now.use, now.patch, now.ward);
         joined.footprint = now.footprint;
         this.plan.fabric.lots.remove(best);
         gone.add(best);
         now = joined;
      }

      return now;
   }

   /**
    * ChatGPT's prebuilt small works in a village (world/Prebuilt; the user's pick of 2026-10-29, "villages and hamlets gets
    * 1 minimum and 2 max", in the village's own palette): the well, pavilion and washhouse near the middle, the latrine and
    * midden out at the edge; two of each from WORKS_TWICE houses up. Each on an open common first (OC-2), else a house's
    * lot, grown along the road into its neighbours until its template's room (WORK_ROOM) fits. A hamlet gets a well and a
    * latrine (the user's pick "hamlets", 2026-10-29).
    * The green's own little well is dropped where a prebuilt one stands. Chosen by place, not the planner's dice.
    */
   private void smallWorks() {
      int houses = this.dwellings() + this.landmarkHouses;

      // (One of each, and only the ones this village picked, 1g.34: two of each from WORKS_TWICE houses before.)
      int each = 1;
      boolean well = false;
      // (A big village's stable too, one, out at the edge: the user's pick "Only big villages", 2026-10-30.)
      String[] kinds = this.plan.hamlet ? new String[]{"well", "latrine"} : houses >= WORKS_TWICE ? STABLED : WORKS;
      for (String kind : kinds) {
         if (this.kept != null && !this.kept.contains(kind)) {
            continue;
         }

         boolean middle = !kind.equals("latrine") && !kind.equals("midden") && !kind.equals("stable");
         double[] room = WORK_ROOM.get(kind);
         // (Each but the stable near a house, 1a.18: a stable stands out at the edge, as a town's by its gates.)
         boolean housed = !kind.equals("stable");
         // (The middles of the ones of this kind set so far: the next kept WORKS_APART from them.)
         List<Point> set = new ArrayList<>();
         for (int n = 0; n < (kind.equals("stable") ? 1 : each); n++) {
            List<Lot> lots = new ArrayList<>();
            for (Lot lot : this.plan.fabric.lots) {
               if ((lot.use == Lot.Use.VACANT || lot.use == Lot.Use.HOUSE && lot.footprint != null) && !near(set, lot.shape.centroid())
                  && (!housed || this.houseNear(lot.shape.centroid(), room, lot))) {
                  lots.add(lot);
               }
            }

            // (Commons first; then by the distance from the middle, near or far by the kind.)
            lots.sort(Comparator.<Lot>comparingInt(l -> l.use == Lot.Use.VACANT ? 0 : 1)
               .thenComparingDouble(l -> (middle ? 1.0 : -1.0) * l.shape.centroid().length()));
            Lot chosen = null;
            for (Lot lot : lots) {
               if (fits(lot, room, true)) {
                  chosen = lot;
                  break;
               }
            }

            for (int t = 0; chosen == null && t < Math.min(6, lots.size()); t++) {
               Lot lot = lots.get(t);
               // (A lot an earlier one grew into is gone.)
               if (lot.frontA == null || lot.frontB == null || !this.plan.fabric.lots.contains(lot)) {
                  continue;
               }

               List<Lot> gone = new ArrayList<>();
               Lot grown = this.grow(lot, room, gone, true);
               if (!fits(grown, room, true) || housed && !this.houseNear(grown.shape.centroid(), room, grown)) {
                  // (Not room enough even grown: the houses it took given back.)
                  this.plan.fabric.lots.addAll(gone);
                  continue;
               }

               if (grown != lot) {
                  int there = this.plan.fabric.lots.indexOf(lot);
                  if (there >= 0) {
                     this.plan.fabric.lots.set(there, grown);
                  } else {
                     this.plan.fabric.lots.add(grown);
                  }
               }

               chosen = grown;
            }

            boolean cut = chosen == null;
            if (cut) {
               // (No lot, even grown, holds a square site: one cut beside a road, 0z prebuilt step.)
               chosen = this.carve(room, c -> near(set, c) || housed && !this.houseNear(c, room, null) ? Double.POSITIVE_INFINITY : (middle ? 1.0 : -1.0) * c.length(),
                  CARVE_HOUSES);
            }

            if (chosen == null) {
               break;
            }

            set.add(chosen.shape.centroid());

            chosen.use = Lot.Use.LANDMARK;
            chosen.landmark = kind;
            chosen.footprint = cut ? chosen.footprint : chosen.shape;
            chosen.sheds.clear();
            chosen.storeys = 1;
            well |= kind.equals("well");
         }
      }

      // A harbour village's net shop and smokehouse (ChatGPT's village ones; the user's picks of 2026-10-30/31, the
      // waterfront by tier, rivers and lakes too): each cut beside a road as near the water as it can stand, within
      // WATER_NEAR blocks of it; none where the village is not by the water. Not a hamlet's.
      if (!this.plan.hamlet) {
         Site site = this.plan.site;
         int before = this.plan.buildings();
         for (String kind : com.settlements2.core.city.fabric.Landmarks.WATER_VILLAGE) {
            if (this.kept != null && !this.kept.contains(kind)) {
               continue;
            }

            Lot lot = this.carve(com.settlements2.core.city.fabric.Landmarks.waterRoom(kind, false)[0], c -> {
               double s = site.shore(c);
               return s > WATER_NEAR ? Double.POSITIVE_INFINITY : s;
            }, WATER_HOUSES);
            if (lot == null) {
               continue;
            }

            lot.use = Lot.Use.LANDMARK;
            lot.landmark = kind;
            lot.footprint = lot.footprint != null ? lot.footprint : lot.shape;
            lot.sheds.clear();
            lot.storeys = 1;
         }

         this.plan.waterTaken += Math.max(0, before - this.plan.buildings());
      }

      // The farmer's farmstead out at the edge, a big village's shepherd's too (ChatGPT's; the user's pick of 2026-10-31,
      // "Farms out, library in"): cut beside a road, the farmstead's room where there is, else the cottage's. Not a
      // hamlet's: it is all farmsteads. Last, so the works before keep their lots; the village's size counted as before.
      if (!this.plan.hamlet) {
         int before = this.plan.buildings();
         for (String kind : houses >= WORKS_TWICE ? new String[]{"farmer", "shepherd"} : new String[]{"farmer"}) {
            if (this.kept != null && !this.kept.contains(kind)) {
               continue;
            }

            Lot lot = null;
            for (double[] room : com.settlements2.core.city.fabric.Countryside.FARM_ROOM.get(kind)) {
               // (A farmstead a home itself: it may take the house a small work stood by, standing there in its place.)
               this.dwelling = true;
               lot = lot != null ? lot : this.carve(room, false);
               this.dwelling = false;
            }

            if (lot == null) {
               continue;
            }

            lot.use = Lot.Use.LANDMARK;
            lot.landmark = kind;
            lot.footprint = lot.footprint != null ? lot.footprint : lot.shape;
            lot.sheds.clear();
            lot.storeys = 1;
         }

         // (Neither bigger nor smaller for them: one on open land would add a building, and VillagePlanner.plan keeps
         // the retry with the most, another village.)
         this.plan.waterTaken += before - this.plan.buildings();
      }

      if (well) {
         for (Lot lot : this.plan.fabric.lots) {
            if ("village_green".equals(lot.landmark) || "square".equals(lot.landmark)) {
               lot.sheds.clear();
            }
         }
      }
   }

   /**
    * A square site on the world's axes for a small work of `room` blocks (across, deep, either way round), cut beside a
    * road: its near side just off the road, facing it the cardinal way nearest the road's own, over at most CARVE_HOUSES
    * house lots (they go) or open land, clear of the green, the roads, water and the other landmarks; near the middle or
    * out at the edge by `middle`, then taking the fewest houses. A village's lots are strips at its roads' slant, so a
    * template that turns by quarter turns only rarely has room on one (the pavilions and washhouses never set). Null
    * where none fits.
    */
   /** Whether a point (the plan's units) is within WORKS_APART blocks of any of `set`. */
   private static boolean near(List<Point> set, Point p) {
      for (Point q : set) {
         if (Point.distance(p, q) * U < WORKS_APART) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether a house or farmstead (its footprint) other than `self` stands within HOUSE_NEAR blocks of a small work of
    * `room` whose middle is `c` (from the work's side: half its smaller side added).
    */
   private boolean houseNear(Point c, double[] room, Lot self) {
      return this.houseNear(c, room, self, List.of());
   }

   /** As above, the lots `gone` not counted. */
   private boolean houseNear(Point c, double[] room, Lot self, List<Lot> gone) {
      double reach = (HOUSE_NEAR + Math.min(room[0], room[1]) / 2.0) / U;
      org.locationtech.jts.geom.Point at = Geo.F.createPoint(new Coordinate(c.x, c.y));
      for (Lot lot : this.plan.fabric.lots) {
         if (lot != self && (lot.use == Lot.Use.HOUSE || lot.use == Lot.Use.LANDMARK && DWELLING.contains(lot.landmark)) && lot.footprint != null
            && !gone.contains(lot) && Math.abs(lot.footprint.centroid().x - c.x) < reach + 10.0
            && Math.abs(lot.footprint.centroid().y - c.y) < reach + 10.0 && Geo.of(lot.footprint).distance(at) <= reach) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether taking the lots `gone` leaves a small work with a house near it (houseNear) with none; `home`, where not
    * null, the new site of a farmstead counted as a house.
    */
   private boolean strands(List<Lot> gone, Geometry home) {
      for (Lot w : this.plan.fabric.lots) {
         double[] room = w.use == Lot.Use.LANDMARK && w.landmark != null && !w.landmark.equals("stable") ? WORK_ROOM.get(w.landmark) : null;
         if (room != null && !gone.contains(w) && this.houseNear(w.shape.centroid(), room, w) && !this.houseNear(w.shape.centroid(), room, w, gone)
            && (home == null || home.distance(Geo.F.createPoint(new Coordinate(w.shape.centroid().x, w.shape.centroid().y)))
               > (HOUSE_NEAR + Math.min(room[0], room[1]) / 2.0) / U)) {
            return true;
         }
      }

      return false;
   }

   private Lot carve(double[] room, boolean middle) {
      return this.carve(room, c -> (middle ? 1.0 : -1.0) * c.length(), CARVE_HOUSES);
   }

   /**
    * As above, the site with the lowest `rank` (of its middle) winning, one ranked infinite never taken, over at most
    * `most` house lots.
    */
   private Lot carve(double[] room, java.util.function.ToDoubleFunction<Point> rank, int most) {
      return this.carve(room, rank, most, false);
   }

   /** As above; `along`: tried every CARVE_STEP blocks along each road, not only at its pieces' middles (0y.4's landmarks). */
   private Lot carve(double[] room, java.util.function.ToDoubleFunction<Point> rank, int most, boolean along) {
      Geometry roads = Geo.F.createPolygon();
      for (List<Point> road : this.plan.roads) {
         roads = Geo.union(roads, this.roadArea(road));
      }

      Geometry green = this.plan.green == null ? null : Geo.of(this.plan.green).buffer(0.3);
      Site site = this.plan.site;
      Polygon best = null;
      Point[] bestFront = null;
      List<Lot> bestGone = null;
      double bestScore = Double.MAX_VALUE;
      for (List<Point> road : this.plan.roads) {
         for (int i = 1; i < road.size(); i++) {
            Point a = road.get(i - 1);
            Point b = road.get(i);
            double len = Point.distance(a, b);
            if (len < 1e-6) {
               continue;
            }

            int steps = along ? Math.max(1, (int)Math.floor(len * U / CARVE_STEP)) : 1;
            for (int st = 0; st < steps; st++) {
            double f = (st + 0.5) / steps;
            Point m = new Point(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f);
            for (int side : new int[]{1, -1}) {
               double nx = -(b.y - a.y) / len * side;
               double ny = (b.x - a.x) / len * side;
               // (The cardinal way out from the road nearest its own normal.)
               int ax = Math.abs(nx) >= Math.abs(ny) ? (int)Math.signum(nx) : 0;
               int ay = ax == 0 ? (int)Math.signum(ny) : 0;
               // (A pillagers' building only with its front along the road: turned, its template's depth lay along the road
               // and its lot was a block or two too shallow, an archery range left empty, 2026-11-04.)
               for (int turn = 0; turn < (this.pillager != null ? 1 : 2); turn++) {
                  double wide = (turn == 0 ? room[0] : room[1]) / U;
                  double deep = (turn == 0 ? room[1] : room[0]) / U;
                  Polygon box = null;
                  Point[] front = null;
                  for (double push = 0.0; push <= CARVE_GAP / U; push += 0.25) {
                     double x0 = ax != 0 ? m.x + ax * push : m.x - wide / 2.0;
                     double y0 = ay != 0 ? m.y + ay * push : m.y - wide / 2.0;
                     double x1 = ax != 0 ? m.x + ax * (push + deep) : m.x + wide / 2.0;
                     double y1 = ay != 0 ? m.y + ay * (push + deep) : m.y + wide / 2.0;
                     Polygon r = new Polygon();
                     r.add(new Point(Math.min(x0, x1), Math.min(y0, y1)));
                     r.add(new Point(Math.max(x0, x1), Math.min(y0, y1)));
                     r.add(new Point(Math.max(x0, x1), Math.max(y0, y1)));
                     r.add(new Point(Math.min(x0, x1), Math.max(y0, y1)));
                     if (!roads.intersects(Geo.of(r))) {
                        box = r;
                        front = ax != 0
                           ? new Point[]{new Point(x0, m.y - wide / 2.0), new Point(x0, m.y + wide / 2.0)}
                           : new Point[]{new Point(m.x - wide / 2.0, y0), new Point(m.x + wide / 2.0, y0)};
                        break;
                     }
                  }

                  if (box == null) {
                     continue;
                  }

                  Geometry g = Geo.of(box);
                  if (green != null && green.intersects(g)) {
                     continue;
                  }

                  boolean ok = true;
                  List<Lot> gone = new ArrayList<>();
                  for (Lot l : this.plan.fabric.lots) {
                     if (!ok || l.shape == null || l.shape.size() < 3) {
                        continue;
                     }

                     Geometry lg = Geo.of(l.shape);
                     // (By the robust overlay: a lot's slightly bent edge failed plain JTS, "found non-noded intersection",
                     // and the whole village went unplanned, village 165 in the user's log of 2026-11-04.)
                     if (!lg.intersects(g) || Geo.intersection(lg, g).getArea() < 0.05) {
                        continue;
                     }

                     if (l.use == Lot.Use.HOUSE || l.use == Lot.Use.VACANT) {
                        gone.add(l);
                     } else {
                        ok = false;
                     }
                  }

                  int houses = 0;
                  for (Lot l : gone) {
                     houses += l.use == Lot.Use.HOUSE ? 1 : 0;
                  }

                  if (!ok || houses > most) {
                     continue;
                  }

                  // (Every half unit of it dry, not a five by five: a trimmed smokehouse's room slipped a creek between those,
                  // 2026-11-02.)
                  for (Point q : com.settlements2.core.city.Footprints.samples(box, 0.5, 0.1)) {
                     if (!ok) {
                        break;
                     }

                     ok = !site.water(q);
                  }

                  if (!ok) {
                     continue;
                  }

                  Point c = box.centroid();
                  double score = rank.applyAsDouble(c) + houses * 3.0;
                  // (Never the last house near a small work: 1a.18.)
                  if (score < bestScore && (houses == 0 || !this.strands(gone, this.dwelling ? g : null))) {
                     bestScore = score;
                     best = box;
                     bestFront = front;
                     bestGone = gone;
                  }
               }
            }
         }
         }
      }

      if (best == null) {
         return null;
      }

      // (What of the lots it took the square does not need goes back as lots on their road, their houses kept where they
      // still fit: the user's "give back the spare ground for all landmarks and all type of settlements", 2026-11-02;
      // Landmarks.giveBack, as in towns.)
      Geometry need = Geo.of(best).buffer(com.settlements2.core.city.fabric.Landmarks.GIVE_GAP / U);
      // (The ground between its square and what goes back is its own yard, not a strip of no one's: on a slope such a
      // strip, held to both, climbed in a cliff, StreetClimbTest.)
      List<Lot> back = new ArrayList<>();
      Geometry yard = Geo.of(best);
      for (Lot l : bestGone) {
         Lot given = com.settlements2.core.city.fabric.Landmarks.giveBack(l, need);
         if (given != null) {
            back.add(given);
            yard = Geo.union(yard, Geo.difference(Geo.intersection(Geo.of(l.shape), need), Geo.of(given.shape)));
         }
      }

      Polygon shape = Geo.largest(yard.buffer(0.05).buffer(-0.05));
      if (shape == null || !Geo.of(shape).buffer(0.05).covers(Geo.of(best))) {
         shape = best;
      }

      this.plan.fabric.lots.removeAll(bestGone);
      this.plan.fabric.lots.addAll(back);
      Lot lot = new Lot(shape, bestFront[0], bestFront[1], Frontage.STREET, Lot.Use.LANDMARK, null, WardType.VILLAGE);
      // (Its building on the square itself: the callers keep this footprint.)
      lot.footprint = best;
      this.plan.fabric.lots.add(lot);
      this.take(Geo.of(shape));
      return lot;
   }

   /** The house lots the village's church, tavern and smithy took for their templates' squares (0y.4). */
   private int landmarkHouses;
   /** Set while a farmstead's site is cut (see strands). */
   private boolean dwelling;

   /** The village's house lots. */
   private int dwellings() {
      int houses = 0;
      for (Lot lot : this.plan.fabric.lots) {
         houses += lot.use == Lot.Use.HOUSE ? 1 : 0;
      }

      return houses;
   }

   /** How near the water (blocks, from its middle) a village's net shop and smokehouse stand. */
   private static final double WATER_NEAR = 48.0;
   /** A village whose middle is within so many blocks of the water may pick them (keep). */
   private static final double WATER_BY = 120.0;
   /** And how many house lots one may take (bigger than the small works). */
   private static final int WATER_HOUSES = 6;
   /** How far from its road's middle line a cut site may stand (blocks), and how many house lots it may take. */
   private static final double CARVE_GAP = 12.0;
   private static final int CARVE_HOUSES = 3;
   /** How many house lots a village's church, chapel, tavern or smithy may take for its template's square (0y.4). */
   private static final int LANDMARK_HOUSES = 3;
   /** A churchyard's own square (blocks), where none is free by its church (0y.4). */
   private static final double[] YARD_ROOM = {14.0, 14.0};
   /** How far apart (blocks) along a road a landmark's square is tried. */
   private static final double CARVE_STEP = 6.0;
   /** How far (blocks) from a village's middle a bigger one of its landmark's templates may stand. */
   private static final double LANDMARK_NEAR = 48.0;
   /** How far (blocks) from a hideout's middle its watchtowers at the row's ends may stand (1f.12). */
   private static final double END_REACH = 48.0;

   /** The village's small works, the order they take their lots in. */
   private static final String[] WORKS = {"well", "village_pavilion", "washhouse", "latrine", "midden"};
   /**
    * A big village's: its works and one stable (ChatGPT's village stable, 35 x 41), second: before the other works at the
    * edge, as it needs no house by it (set last, it took the house a latrine's or midden's nearness hung on, 1a.18).
    */
   private static final String[] STABLED = {"well", "stable", "village_pavilion", "washhouse", "latrine", "midden"};
   /** From this many houses a village has two of each small work, and a stable. */
   static final int WORKS_TWICE = 20;
   /**
    * A village's second work of a kind stands at least this far (blocks) from its first (the user's 29th list, 1a.11: "no
    * landmarks of the same type should be closer to eachother, i see 2 well next to eachother on villages"); where no lot
    * that far off holds it, the village keeps the one.
    */
   public static final double WORKS_APART = 48.0;
   /**
    * A village's small work (not its stable) stands within this many blocks of a house (the user's 29th list, 1a.18,
    * "they should only generate nearby housingstructures", the pick "24 near"): none where no lot or cut site is so near
    * one.
    */
   static final double HOUSE_NEAR = 24.0;
   /** Landmarks counted as houses for HOUSE_NEAR: the farmer's and shepherd's farmsteads (their cottages). */
   private static final java.util.Set<String> DWELLING = java.util.Set.of("farmer", "shepherd");
   /** The room (blocks) each small work's lot must hold: its smaller template and a block round it. */
   private static final java.util.Map<String, double[]> WORK_ROOM = java.util.Map.of(
      "well", new double[]{11.0, 13.0}, "latrine", new double[]{17.0, 17.0}, "midden", new double[]{19.0, 18.0},
      "washhouse", new double[]{21.0, 25.0}, "village_pavilion", new double[]{21.0, 23.0}, "stable", new double[]{35.0, 41.0});

   /** The room (blocks: across the road, deep) a village landmark's lot must have; its site at most MOST. */
   private static final java.util.Map<String, double[]> ROOM = java.util.Map.of(
      "church", new double[]{12.0, 18.0}, "chapel", new double[]{9.0, 14.0}, "tavern", new double[]{14.0, 15.0}, "smithy", new double[]{12.0, 14.0});
   private static final java.util.Map<String, double[]> MOST = java.util.Map.of(
      "church", new double[]{14.0, 26.0}, "chapel", new double[]{11.0, 18.0}, "tavern", new double[]{16.0, 17.0}, "smithy", new double[]{14.0, 16.0});

   /**
    * The biggest rectangle along the road (frontA to frontB) in `shape`, a block in from its edge, at most `wide` along
    * the road and `deep` back from it (blocks), kept to the front and centred along it; null where none is 5 x 5.
    */
   static Polygon frontRect(Polygon shape, Point frontA, Point frontB, double wide, double deep) {
      double unit = com.settlements2.core.city.Site.DENSE_UNIT;
      double len = Point.distance(frontA, frontB);
      if (len < 1e-6 || shape.size() < 3) {
         return null;
      }

      double ux = (frontB.x - frontA.x) / len;
      double uy = (frontB.y - frontA.y) / len;
      double nx = -uy;
      double ny = ux;
      Point c = shape.centroid();
      if ((c.x - frontA.x) * nx + (c.y - frontA.y) * ny < 0.0) {
         nx = -nx;
         ny = -ny;
      }

      int m = shape.size();
      double[] la = new double[m];
      double[] ld = new double[m];
      double a0 = Double.MAX_VALUE;
      double a1 = -Double.MAX_VALUE;
      for (int k = 0; k < m; k++) {
         Point p = shape.get(k);
         la[k] = (p.x - frontA.x) * ux + (p.y - frontA.y) * uy;
         ld[k] = (p.x - frontA.x) * nx + (p.y - frontA.y) * ny;
         a0 = Math.min(a0, la[k]);
         a1 = Math.max(a1, la[k]);
      }

      double step = 0.5 / unit;
      int n = (int)Math.floor((a1 - a0) / step) + 1;
      if (n < 2) {
         return null;
      }

      double[] lo = new double[n];
      double[] hi = new double[n];
      for (int k = 0; k < n; k++) {
         double a = Math.min(a1 - 1e-4, Math.max(a0 + 1e-4, a0 + k * step));
         lo[k] = Double.MAX_VALUE;
         hi[k] = -Double.MAX_VALUE;
         for (int e = 0; e < m; e++) {
            int e2 = (e + 1) % m;
            if ((la[e] - a) * (la[e2] - a) > 0.0 || la[e] == la[e2]) {
               continue;
            }

            double t = (a - la[e]) / (la[e2] - la[e]);
            double d = ld[e] + (ld[e2] - ld[e]) * t;
            lo[k] = Math.min(lo[k], d);
            hi[k] = Math.max(hi[k], d);
         }
      }

      double in = 1.0 / unit;
      double maxW = wide / unit;
      double maxD = deep / unit;
      double best = 0.0;
      double[] got = null;
      for (int i = 0; i < n; i++) {
         double cl = -Double.MAX_VALUE;
         double ch = Double.MAX_VALUE;
         for (int j = i; j < n; j++) {
            if (lo[j] > hi[j]) {
               break;
            }

            cl = Math.max(cl, lo[j]);
            ch = Math.min(ch, hi[j]);
            double w = Math.min(maxW, (j - i) * step - 2.0 * in);
            double d = Math.min(maxD, ch - cl - 2.0 * in);
            if (w > 0.0 && d > 0.0 && w * d > best) {
               best = w * d;
               got = new double[]{a0 + i * step, a0 + j * step, cl, ch};
            }
         }
      }

      if (got == null) {
         return null;
      }

      double w = Math.min(maxW, got[1] - got[0] - 2.0 * in);
      double d = Math.min(maxD, got[3] - got[2] - 2.0 * in);
      if (w * unit < 5.0 || d * unit < 5.0) {
         return null;
      }

      double from = (got[0] + got[1]) / 2.0 - w / 2.0;
      double d0 = got[2] + in;
      Polygon out = new Polygon();
      out.add(new Point(frontA.x + ux * from + nx * d0, frontA.y + uy * from + ny * d0));
      out.add(new Point(frontA.x + ux * (from + w) + nx * d0, frontA.y + uy * (from + w) + ny * d0));
      out.add(new Point(frontA.x + ux * (from + w) + nx * (d0 + d), frontA.y + uy * (from + w) + ny * (d0 + d)));
      out.add(new Point(frontA.x + ux * from + nx * (d0 + d), frontA.y + uy * from + ny * (d0 + d)));
      return out;
   }

   /**
    * A rectangle cut to at most `wide` along its front (the edge nearest `front`) and `deep` back from it, kept on the
    * front and centred along it (blocks).
    */
   static Polygon cap(Polygon quad, Point front, double wide, double deep) {
      int best = 0;
      double near = Double.MAX_VALUE;
      for (int i = 0; i < 4; i++) {
         Point a = quad.get(i);
         Point b = quad.get((i + 1) % 4);
         double d = Point.distance(new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0), front);
         if (d < near) {
            near = d;
            best = i;
         }
      }

      Point a = quad.get(best);
      Point b = quad.get((best + 1) % 4);
      double len = Point.distance(a, b);
      if (len < 1e-6) {
         return quad;
      }

      double ux = (b.x - a.x) / len;
      double uy = (b.y - a.y) / len;
      Point c = quad.centroid();
      double nx = -uy;
      double ny = ux;
      if ((c.x - a.x) * nx + (c.y - a.y) * ny < 0.0) {
         nx = -nx;
         ny = -ny;
      }

      double d1 = 0.0;
      for (Point p : quad) {
         d1 = Math.max(d1, (p.x - a.x) * nx + (p.y - a.y) * ny);
      }

      double unit = com.settlements2.core.city.Site.DENSE_UNIT;
      double w = Math.min(len, wide / unit);
      double d = Math.min(d1, deep / unit);
      double from = (len - w) / 2.0;
      Polygon out = new Polygon();
      out.add(new Point(a.x + ux * from, a.y + uy * from));
      out.add(new Point(a.x + ux * (from + w), a.y + uy * (from + w)));
      out.add(new Point(a.x + ux * (from + w) + nx * d, a.y + uy * (from + w) + ny * d));
      out.add(new Point(a.x + ux * from + nx * d, a.y + uy * from + ny * d));
      return out;
   }

   /** `roomy`, and with `square` `squareRoomy` too. */
   private static boolean fits(Lot lot, double[] room, boolean square) {
      return roomy(lot, room[0], room[1]) && (!square || squareRoomy(lot, room[0], room[1]));
   }

   /**
    * Whether a lot holds a rectangle of a x b blocks (either way round) along the world's axes: ChatGPT's templates turn by
    * quarter turns only (the user, 2026-10-27), and a village's lots run at its roads' slant, so a lot whose narrowest
    * rectangle has the room may still hold no square site for them (the pavilions and washhouses that were never set).
    */
   static boolean squareRoomy(Lot lot, double a, double b) {
      if (lot.shape == null || lot.shape.size() < 3) {
         return false;
      }

      double unit = com.settlements2.core.city.Site.DENSE_UNIT;
      double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
      for (Point q : lot.shape) {
         x0 = Math.min(x0, q.x * unit);
         z0 = Math.min(z0, q.y * unit);
         x1 = Math.max(x1, q.x * unit);
         z1 = Math.max(z1, q.y * unit);
      }

      int w = (int)Math.floor(x1 - x0);
      int d = (int)Math.floor(z1 - z0);
      int lo = (int)Math.ceil(Math.min(a, b));
      int hi = (int)Math.ceil(Math.max(a, b));
      if (w < lo || d < lo || w > 256 || d > 256 || Math.max(w, d) < hi) {
         return false;
      }

      // (The blocks inside the lot, then the biggest rectangle of them, a row at a time.)
      Geometry g = Geo.of(lot.shape);
      org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator in = new org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator(g);
      int[] heights = new int[w];
      for (int z = 0; z < d; z++) {
         for (int x = 0; x < w; x++) {
            Coordinate c = new Coordinate((x0 + x + 0.5) / unit, (z0 + z + 0.5) / unit);
            heights[x] = in.locate(c) == org.locationtech.jts.geom.Location.INTERIOR ? heights[x] + 1 : 0;
         }

         int[] stack = new int[w + 1];
         int size = 0;
         for (int x = 0; x <= w; x++) {
            int h = x == w ? 0 : heights[x];
            while (size > 0 && heights[stack[size - 1]] >= h) {
               int depth = heights[stack[--size]];
               int width = x - (size == 0 ? 0 : stack[size - 1] + 1);
               if (width >= lo && depth >= hi || width >= hi && depth >= lo) {
                  return true;
               }
            }

            stack[size++] = x;
         }
      }

      return false;
   }

   private static boolean roomy(Lot lot, double a, double b) {
      // (A lot worn to a sliver, its corners in a line, has no rectangle: JTS fails on it.)
      Geometry g = Geo.of(lot.shape);
      if (g.isEmpty() || g.getArea() < 1e-6) {
         return false;
      }

      Geometry box;
      try {
         box = new org.locationtech.jts.algorithm.MinimumDiameter(g).getMinimumRectangle();
      } catch (RuntimeException e) {
         return false;
      }

      Coordinate[] c = box.getCoordinates();
      if (c.length < 4) {
         return false;
      }

      double u = c[0].distance(c[1]) * com.settlements2.core.city.Site.DENSE_UNIT;
      double v = c[1].distance(c[2]) * com.settlements2.core.city.Site.DENSE_UNIT;
      return Math.min(u, v) >= Math.min(a, b) && Math.max(u, v) >= Math.max(a, b);
   }

   /** How far (plan units) apart a pillagers' camp's lots may stand and still be one camp (dropFar). */
   static final double CAMP_GAP = 6.0;

   /**
    * A pillagers' camp's far lots left empty (the user's pick of 2026-11-04, "Drop far lots": tents only inside its
    * palisade; a war camp's grew a lobe with a double gate round two tents out along a road, and one tent stood alone 50
    * blocks outside it): the lots linked to its middle (its green, else the lot nearest the middle of them all) through
    * footprints no more than CAMP_GAP apart stay, its buildings (landmarks) always; the rest go.
    */
   private void dropFar() {
      List<Lot> built = new ArrayList<>();
      for (Lot lot : this.plan.fabric.lots) {
         if (lot.footprint != null) {
            built.add(lot);
         }
      }

      if (built.size() < 2) {
         return;
      }

      List<Geometry> shapes = new ArrayList<>();
      for (Lot lot : built) {
         shapes.add(Geo.of(lot.footprint));
      }

      boolean[] linked = new boolean[built.size()];
      Geometry green = this.plan.green != null ? Geo.of(this.plan.green) : null;
      Geometry all = Geo.F.createGeometryCollection(shapes.toArray(new Geometry[0]));
      org.locationtech.jts.geom.Point middle = green != null ? green.getCentroid() : all.getCentroid();
      int nearest = 0;
      for (int i = 0; i < built.size(); i++) {
         linked[i] = green != null && shapes.get(i).distance(green) <= CAMP_GAP;
         nearest = shapes.get(i).distance(middle) < shapes.get(nearest).distance(middle) ? i : nearest;
      }

      linked[nearest] = true;
      for (boolean more = true; more; ) {
         more = false;
         for (int i = 0; i < built.size(); i++) {
            for (int j = 0; j < built.size() && !linked[i]; j++) {
               if (linked[j] && shapes.get(i).distance(shapes.get(j)) <= CAMP_GAP) {
                  linked[i] = true;
                  more = true;
               }
            }
         }
      }

      for (int i = 0; i < built.size(); i++) {
         Lot lot = built.get(i);
         if (!linked[i] && lot.landmark == null) {
            this.plan.fabric.lots.remove(lot);
            if (lot.block != null) {
               lot.block.lots.remove(lot);
            }
         }
      }
   }

   /** A palisade round the houses (a quarter of villages), with gates where the roads pass. */
   private void palisade() {
      // Round the built-up core (houses near the middle), hugging it: grown, merged, shrunk back a little. (A pillagers'
      // site's round all of it, its tents, buildings and green, rounder: a camp's palisade keeps everything in.)
      boolean camp = this.pillager != null;
      if (camp) {
         this.dropFar();
      }

      Geometry houses = camp && this.plan.green != null ? Geo.of(this.plan.green) : Geo.F.createPolygon();
      for (Lot lot : this.plan.fabric.lots) {
         if (lot.footprint != null && lot.landmark == null || "church".equals(lot.landmark) || "tavern".equals(lot.landmark)
            || "smithy".equals(lot.landmark) || "well".equals(lot.landmark) || "village_pavilion".equals(lot.landmark)
            || "washhouse".equals(lot.landmark) || camp && lot.footprint != null) {
            if (lot.footprint != null && (camp || lot.shape.centroid().length() < 28.0)) {
               houses = Geo.union(houses, Geo.of(lot.footprint));
            }
         }
      }

      if (houses.isEmpty()) {
         return;
      }

      Polygon ring = Geo.outline(camp ? houses.buffer(9.0, 4).buffer(-6.0, 4) : houses.buffer(5.0, 4).buffer(-2.5, 4));
      if (ring == null) {
         return;
      }

      this.plan.palisade = ring;
      Geometry line = Geo.F.createLinearRing(close(ring));
      for (List<Point> road : this.plan.roads) {
         Coordinate[] c = new Coordinate[road.size()];
         for (int i = 0; i < road.size(); i++) {
            c[i] = new Coordinate(road.get(i).x, road.get(i).y);
         }

         Geometry cross = line.intersection(Geo.F.createLineString(c));
         for (Coordinate k : cross.getCoordinates()) {
            this.plan.palisadeGates.add(new Point(k.x, k.y));
         }
      }

      // Straight along the world's axes either side of each gate (user, 2026-10-13: no diagonal gates): each gate put
      // on the ring as a corner, then the ring straightened through it where the land allows.
      List<Point> pts = new ArrayList<>(ring);
      for (Point g : this.plan.palisadeGates) {
         int best = -1;
         double bestD = 1e-3;
         for (int i = 0; i < pts.size(); i++) {
            double d = distance(g, pts.get(i), pts.get((i + 1) % pts.size()));
            if (d < bestD) {
               bestD = d;
               best = i;
            }
         }

         if (best >= 0) {
            pts.add(best + 1, g);
         }
      }

      List<Boolean> flags = new ArrayList<>(java.util.Collections.nCopies(pts.size(), true));
      double reach = com.settlements2.core.watabou.building.Model.GATE_STRAIGHT / this.plan.site.unit;
      // (A camp's buildings kept clear of the straightened stretches: one within Squaring's gap of it was turned to follow
      // it, and its template, on quarter turns only, no longer fitted; an outpost's pens, 2026-11-04.)
      List<Geometry> keep = new ArrayList<>();
      for (Lot lot : this.plan.fabric.lots) {
         if (camp && lot.use == Lot.Use.LANDMARK && lot.footprint != null) {
            keep.add(Geo.of(lot.footprint).buffer((com.settlements2.core.city.fabric.Squaring.WALL_GAP + 1.5) / this.plan.site.unit));
         }
      }

      for (Point g : this.plan.palisadeGates) {
         int i = pts.indexOf(g);
         List<Point> others = new ArrayList<>(this.plan.palisadeGates);
         others.remove(g);
         if (i >= 0) {
            com.settlements2.core.watabou.building.CurtainWall.straighten(pts, flags, i, reach, p -> !this.plan.site.water(p)
               && keep.stream().noneMatch(k -> k.contains(Geo.F.createPoint(new Coordinate(p.x, p.y)))), others, new java.util.HashSet<>());
         }
      }

      this.plan.palisade = new Polygon(pts);
   }

   private static Coordinate[] close(Polygon p) {
      Coordinate[] c = new Coordinate[p.size() + 1];
      for (int i = 0; i < p.size(); i++) {
         c[i] = new Coordinate(p.get(i).x, p.get(i).y);
      }

      c[p.size()] = new Coordinate(c[0]);
      return c;
   }

   // ------------------------------------------------------------------ fields and trees

   /** Fields all round: the land in reach cut into parcels, each farmed by its slope, strips across from the nearest road. */
   private void fields() {
      // More fields round farmsteads and villages (user, 2026-10-14, twice: "farm-related settlements have far more
      // farms than others"): out to the edge of the settlement's land, round its site (its tier's reach less the
      // margin `CityPlan.within` keeps: a parcel reaching past it was dropped whole, and the outer ring stood half
      // empty), in more parcels, the ragged edge thin.
      com.settlements2.core.city.archetype.Tier own = this.plan.hamlet ? com.settlements2.core.city.archetype.Tier.HAMLET : com.settlements2.core.city.archetype.Tier.VILLAGE;
      double reachBlocks = own.reach * own.landFactor();
      double reach = (reachBlocks - com.settlements2.core.city.CityPlan.CLIP_MARGIN - 2.0) / this.plan.site.unit;
      Point home = this.plan.site.toModel(this.homeX, this.homeZ);
      int parcels = this.plan.hamlet ? 25 : 50;
      VoronoiDiagramBuilder vb = new VoronoiDiagramBuilder();
      List<Coordinate> sites = new ArrayList<>();
      for (int k = 0; k < parcels; k++) {
         double a = this.rnd.nextFloat() * 2.0 * Math.PI;
         double r = Math.sqrt(this.rnd.nextFloat()) * reach;
         sites.add(new Coordinate(home.x + Math.cos(a) * r, home.y + Math.sin(a) * r));
      }

      vb.setSites(sites);
      vb.setClipEnvelope(new org.locationtech.jts.geom.Envelope(home.x - reach, home.x + reach, home.y - reach, home.y + reach));
      Geometry cells = vb.getDiagram(Geo.F);
      Geometry disc = Geo.F.createPoint(new Coordinate(home.x, home.y)).buffer(reach, 32);
      // Clear of the village (its plots and a margin), the roads and the water.
      Geometry village = Geo.union(Geo.union(this.taken.buffer(1.0), this.millLot), this.water(reach + Fast.hypot(home.x, home.y)));
      for (int i = 0; i < cells.getNumGeometries(); i++) {
         // A ragged edge: the outer parcels farmed or not (most of them since 2026-10-14: "villages more fields").
         org.locationtech.jts.geom.Point centre = cells.getGeometryN(i).getCentroid();
         if (Fast.hypot(centre.getX() - home.x, centre.getY() - home.y) > reach * (0.95 + 0.15 * this.rnd.nextFloat())) {
            continue;
         }

         Geometry cell = Geo.difference(Geo.intersection(cells.getGeometryN(i), disc), village);
         for (Polygon parcel : Geo.polygons(cell)) {
            if (Math.abs(parcel.square()) < 20.0) {
               continue;
            }

            // Strips across from the nearest road.
            Point c = parcel.centroid();
            Point[] seg = this.nearestRoadSegment(c);
            // (A village's pens round its shepherd's farmstead only, 1k.30: Countryside.hubs.)
            Countryside.hubsOnce(this.plan.fabric);

            Countryside.farm(this.plan.fabric, this.plan.site, parcel, List.of(), seg[0], seg[1], null, WardType.FARM, this.rnd);
         }
      }
   }

   /** The water within reach, traced a unit at a time (rows of wet cells merged), with a strip of bank. */
   private Geometry water(double reach) {
      Site site = this.plan.site;
      double step = 1.0;
      List<Geometry> rows = new ArrayList<>();
      for (double y = -reach; y < reach; y += step) {
         double start = Double.NaN;
         for (double x = -reach; x <= reach; x += step) {
            boolean wet = x + step <= reach && site.water(new Point(x + step / 2.0, y + step / 2.0));
            if (wet && Double.isNaN(start)) {
               start = x;
            } else if (!wet && !Double.isNaN(start)) {
               rows.add(Geo.quad(new Point(start, y), new Point(x, y), new Point(x, y + step), new Point(start, y + step)));
               start = Double.NaN;
            }
         }
      }

      if (rows.isEmpty()) {
         return Geo.F.createPolygon();
      }

      return org.locationtech.jts.operation.union.UnaryUnionOp.union(rows).buffer(0.5, 2);
   }

   private Point[] nearestRoadSegment(Point c) {
      Point[] best = {new Point(0.0, 0.0), new Point(1.0, 0.0)};
      double bestD = Double.MAX_VALUE;
      for (List<Point> road : this.plan.roads) {
         for (int i = 1; i < road.size(); i++) {
            double d = distance(c, road.get(i - 1), road.get(i));
            if (d < bestD) {
               bestD = d;
               best = new Point[]{road.get(i - 1), road.get(i)};
            }
         }
      }

      return best;
   }

   /** Trees on the green and round the church. */
   private void trees() {
      if (this.plan.green != null && this.plan.form == VillagePlan.Form.GREEN) {
         Polygon g = this.plan.green;
         int n = 3 + this.rnd.nextInt(0, 4);
         for (int k = 0; k < n; k++) {
            Point v = g.get(this.rnd.nextInt(0, g.size()));
            this.plan.fabric.trees.add(new Point(v.x * 0.7, v.y * 0.7));
         }
      }
   }

   static double distance(Point p, Point a, Point b) {
      double dx = b.x - a.x;
      double dy = b.y - a.y;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2));
      return Fast.hypot(p.x - a.x - dx * t, p.y - a.y - dy * t);
   }
}
