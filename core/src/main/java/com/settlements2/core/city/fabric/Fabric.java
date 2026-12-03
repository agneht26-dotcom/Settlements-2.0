/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.Fast;
import com.settlements2.core.city.archetype.StageRandom;
import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.watabou.wards.Castle;
import com.settlements2.core.watabou.wards.Ward;
import com.settlements2.core.watabou.wards.WardType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.locationtech.jts.geom.Geometry;

/**
 * The urban fabric (PLAN §7.8-7.9): each ward's land cut into blocks by lanes, and each block into lots along its
 * street sides - deep narrow plots with the house at the front and a garden or yard behind, corner lots fronting
 * the busier street, what is left inside a block a shared courtyard. Slums keep watabou's crooked cutting.
 *
 * <p>The buildings become the wards' geometry, so everything that draws or checks buildings sees them.
 */
public final class Fabric {
   public final List<Block> blocks = new ArrayList<>();
   public final List<Lot> lots = new ArrayList<>();
   /** The buildings (houses and sheds) given up to the bigger shop lots (bigShops), the mage towers and libraries. */
   public int joined;
   /**
    * Whether the settlement's nobles' mansion found no room inside its walls (Landmarks.mansion): the planner then plans
    * it bigger (CityPlanner.plan; the user's pick "inside only, make adjustments if it doesnt fit", 2026-11-03).
    */
   public boolean mansionMissing;
   /**
    * S2: a pillagers' site's buildings no block inside its walls had room for (Landmarks.pillagers), one name each time;
    * the planner then plans it bigger (CityPlanner.plan). Always empty for the villagers' towns.
    */
   public final List<String> pillagersShort = new ArrayList<>();
   /** S2: a pillagers' site's fort's square (model units: its wall's line), null with none (Landmarks.pillagerFort). */
   public Polygon pillagerFort = null;
   /** ChatGPT's big ones (stables, building sites) no town block had room for: Countryside sets them outside the walls. */
   public final List<String> outside = new ArrayList<>();
   /**
    * The open ground round a capital's arena and round its tavern, inn and houses (Countryside.arenaFirst): the fields
    * drawn after them are cleared off it.
    */
   final List<Polygon> arenaLand = new ArrayList<>();
   /** The hamlets' lanes as lines, {junction on the road, far end} (for their sign posts and lamps, 1a.10), and their landmark's kind. */
   public final List<Point[]> hamletWays = new ArrayList<>();
   public final List<String> hamletKinds = new ArrayList<>();
   /** The shepherds' farmsteads outside the town, the hubs of its pens (Countryside.PEN_HUB), and the pens each has left. */
   final List<Point> penHubs = new ArrayList<>();
   int[] pensLeft = new int[0];
   /** The lanes cut between blocks (their middle lines), for drawing and for the street builder. */
   public final List<Point[]> lanes = new ArrayList<>();
   /** Small squares opened where main streets meet. */
   public final List<Polygon> squares = new ArrayList<>();
   /** Single trees (in squares, gardens, churchyards). */
   public final List<Point> trees = new ArrayList<>();
   /** The patches whose buildings are the lots' (the rest keep their own and only gain landmarks such as windmills). */
   private final java.util.Set<Patch> managed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
   /**
    * The big ones set outside the walls (Countryside.outside): not counted as buildings when the town is sized either, or
    * a town just short of its tier's buildings would stop growing on them (a different, smaller town).
    */
   int outsideWorks;

   /** Wards the cutting failed on (they keep watabou's buildings). */
   public int failed;
   /** Lanes laid along the contour (on slopes). */
   public int contourCuts;
   /** Lane width between blocks of one ward (model units; about 3 blocks). */
   public static final double LANE = 1.1;

   private final Model model;
   private final Rnd rnd;
   /** 1 in the oldest ring, 0 at the edge and outside: how much of each lot is built over. */
   private double density;
   private final Map<Point, Map<Point, Frontage>> classes = new HashMap<>();
   private final Map<Point, Map<Point, Patch>> owner = new HashMap<>();

   private Fabric(Model model) {
      this.model = model;
      this.rnd = StageRandom.of(model.options.seed, "fabric");
   }

   private Fabric() {
      this.model = null;
      this.rnd = null;
   }

   /** An empty fabric, filled by a planner of its own (villages and hamlets). */
   public static Fabric empty() {
      return new Fabric();
   }

   /** The wards cut into lots (city wards of ordinary buildings; the rest keep their own geometry). */
   public static Fabric build(Model model) {
      Fabric f = new Fabric(model);
      f.classify();
      for (Patch patch : model.patches) {
         if (patch.ward != null && !patch.water && fabricWard(patch.ward.type())) {
            try {
               f.ward(patch);
            } catch (RuntimeException e) {
               // A ward the cutting cannot handle keeps watabou's buildings.
               f.failed++;
               if (Model.DEBUG) {
                  e.printStackTrace();
               }
            }
         }
      }

      for (Lot lot : f.lots) {
         f.managed.add(lot.patch);
      }

      try {
         // (A capital's arena with its tavern, inn and houses first: the town's own taverns and inns keep LM-1 and LM-2
         // from them; the user's pick for 1a.3, "arena tavern get priority, so generate that first".)
         Countryside.arenaFirst(f, model);
         Landmarks.reserve(f, model, StageRandom.of(model.options.seed, "landmarks"));
         for (Lot lot : f.lots) {
            if (lot.use == Lot.Use.LANDMARK) {
               f.managed.add(lot.patch);
            }
         }

         // A park's groves as gardens (LIST-38 1j.34, the user 2026-11-14: "explain these empty areas", a ~100 x 80 bare
         // paved plaza): watabou's groves stayed its ward's geometry, which nothing laid on the ground, so a capital's walled
         // park was one paved plaza (4248 blocks of street ground on no lot in BarePlazaProbe). As gardens they are lawns
         // with trees (OpenSpaces.trees), the paths between them paved. Not managed: the park's geometry, and so the town's
         // size, stays as it was.
         for (Patch patch : model.patches) {
            if (patch.ward != null && !patch.water && patch.ward.type() == WardType.PARK) {
               for (Polygon grove : new ArrayList<>(patch.ward.geometry)) {
                  if (grove.size() >= 3 && Math.abs(grove.square()) > 1.0) {
                     f.lots.add(new Lot(grove, null, null, Frontage.NONE, Lot.Use.GARDEN, patch, WardType.PARK));
                  }
               }
            }
         }

         OpenSpaces.lay(f, model, StageRandom.of(model.options.seed, "open spaces"));
         Countryside.lay(f, model, StageRandom.of(model.options.seed, "countryside"));
      } catch (RuntimeException e) {
         if (Model.DEBUG) {
            e.printStackTrace();
         }
      }

      f.syncGeometry();
      return f;
   }

   /**
    * Each fabric ward's buildings are its lots' footprints and sheds; other patches (farms, countryside) keep their
    * own and gain the buildings on their lots (windmills).
    */
   public void syncGeometry() {
      Map<Patch, List<Polygon>> byPatch = new java.util.LinkedHashMap<>();
      for (Lot lot : this.lots) {
         // (Not a hamlet's houses: Lot.hamlet.)
         if (lot.hamlet) {
            continue;
         }

         List<Polygon> g = byPatch.computeIfAbsent(lot.patch, k -> new ArrayList<>());
         if (lot.footprint != null) {
            g.add(lot.footprint);
         }

         g.addAll(lot.sheds);
      }

      for (Map.Entry<Patch, List<Polygon>> e : byPatch.entrySet()) {
         Patch p = e.getKey();
         if (this.managed.contains(p)) {
            p.ward.geometry = e.getValue();
         } else {
            List<Polygon> g = new ArrayList<>(p.ward.geometry);
            for (Polygon b : e.getValue()) {
               if (!g.contains(b)) {
                  g.add(b);
               }
            }

            p.ward.geometry = g;
         }
      }
   }

   /**
    * How many market stalls stand (all of them since 1g.2, OpenSpaces.stalls): not counted as buildings when the town is
    * sized. The market lots' sheds as they are now, so a pad that Squaring could not square to the world's axes and
    * dropped is not taken off as well (counted as laid, a river market town's 14 came off for the 10 built: 86 for 90).
    */
   public int extraStalls() {
      int n = 0;
      for (Lot lot : this.lots) {
         n += !lot.hamlet && "market".equals(lot.landmark) ? lot.sheds.size() : 0;
      }

      return n;
   }

   /** How many of the big ones stand outside the walls (stables, building sites). */
   public int outsideWorks() {
      return this.outsideWorks;
   }

   /** The model planned on. */
   Model model() {
      return this.model;
   }

   /**
    * A building across the front of a lot: the strip `depth` deep behind its street side, `side` in from each end,
    * `back` back from the street, cut to the lot.
    */
   static Polygon frontStrip(Lot lot, double depth, double side, double back) {
      double len = Point.distance(lot.frontA, lot.frontB);
      double ux = (lot.frontB.x - lot.frontA.x) / len;
      double uy = (lot.frontB.y - lot.frontA.y) / len;
      double nx = -uy;
      double ny = ux;
      Point a = new Point(lot.frontA.x + ux * side - nx * 0.1, lot.frontA.y + uy * side - ny * 0.1);
      Point b = new Point(lot.frontB.x - ux * side - nx * 0.1, lot.frontB.y - uy * side - ny * 0.1);
      Geometry strip = Geo.quad(new Point(a.x + nx * back, a.y + ny * back), new Point(b.x + nx * back, b.y + ny * back),
         new Point(b.x + nx * (depth + back), b.y + ny * (depth + back)), new Point(a.x + nx * (depth + back), a.y + ny * (depth + back)));
      return Geo.largest(Geo.intersection(Geo.of(lot.shape), strip));
   }

   private static boolean fabricWard(WardType t) {
      return switch (t) {
         case CRAFTSMEN, MERCHANT, PATRICIATE, ADMINISTRATION, SLUM, GATE, MILITARY, DOCKS -> true;
         default -> false;
      };
   }

   // ------------------------------------------------------------------ what each patch edge faces

   private void classify() {
      for (Patch p : this.model.patches) {
         for (int i = 0; i < p.shape.size(); i++) {
            Point a = p.shape.get(i);
            Point b = p.shape.get((i + 1) % p.shape.size());
            this.owner.computeIfAbsent(a, k -> new HashMap<>()).put(b, p);
         }
      }

      for (Polygon artery : this.model.arteries) {
         for (int i = 1; i < artery.size(); i++) {
            this.classes.computeIfAbsent(artery.get(i - 1), k -> new HashMap<>()).put(artery.get(i), Frontage.ARTERY);
            this.classes.computeIfAbsent(artery.get(i), k -> new HashMap<>()).put(artery.get(i - 1), Frontage.ARTERY);
         }
      }

      if (this.model.plaza != null) {
         Polygon s = this.model.plaza.shape;
         for (int i = 0; i < s.size(); i++) {
            Point a = s.get(i);
            Point b = s.get((i + 1) % s.size());
            this.classes.computeIfAbsent(a, k -> new HashMap<>()).put(b, Frontage.PLAZA);
            this.classes.computeIfAbsent(b, k -> new HashMap<>()).put(a, Frontage.PLAZA);
         }
      }

      List<CurtainWall> walls = new ArrayList<>(this.model.walls());
      if (this.model.citadel != null && this.model.citadel.ward instanceof Castle castle) {
         walls.add(castle.wall);
      }

      // The outer wall and the castle: houses back onto them. An inner ring has a lane along it (the old
      // pomerium), and the houses on both sides face it.
      for (CurtainWall w : walls) {
         Frontage f = this.model.rings.contains(w) ? Frontage.LANE : Frontage.WALL;
         for (int i = 0; i < w.shape.size(); i++) {
            if (w.segments.get(i)) {
               Point a = w.shape.get(i);
               Point b = w.shape.get((i + 1) % w.shape.size());
               this.classes.computeIfAbsent(a, k -> new HashMap<>()).put(b, f);
               this.classes.computeIfAbsent(b, k -> new HashMap<>()).put(a, f);
            }
         }
      }
   }

   /** What the side a-b of patch p faces. */
   private Frontage faces(Patch p, Point a, Point b) {
      Frontage c = this.classes.getOrDefault(a, Map.of()).get(b);
      if (c != null) {
         return c;
      }

      if (this.model.riverEdge(a, b)) {
         return Frontage.WATER;
      }

      Patch q = this.owner.getOrDefault(b, Map.of()).get(a);
      if (q == null) {
         return Frontage.NONE;
      }

      if (q.water) {
         return Frontage.WATER;
      }

      if (p.withinCity && q.withinCity) {
         return p.withinWalls || q.withinWalls || this.model.wall == null ? Frontage.STREET : Frontage.LANE;
      }

      return Frontage.NONE;
   }

   // ------------------------------------------------------------------ a ward

   private void ward(Patch patch) {
      Ward ward = patch.ward;
      WardType type = ward.type();
      WardProfile profile = WardProfile.of(type);
      boolean outside = this.model.wall != null && !patch.withinWalls;
      if (outside) {
         profile = profile.outskirts();
      }

      // The old core is denser than the newer rings: deeper houses, more back-houses.
      double core = patch.ring >= 0 && this.model.ringPatches.size() > 1 ? 1.0 - (double)patch.ring / (this.model.ringPatches.size() - 1) : 0.5;
      this.density = outside ? 0.0 : core;
      Polygon land = ward.getCityBlock();
      if (land.size() < 3 || Math.abs(land.square()) < 2.0) {
         return;
      }

      land = ccw(land);
      // Each side of the land: what the patch side nearest to it faces.
      List<Block.Side> sides = new ArrayList<>();
      for (int i = 0; i < land.size(); i++) {
         Point a = land.get(i);
         Point b = land.get((i + 1) % land.size());
         sides.add(new Block.Side(a, b, this.nearestFace(patch, a, b)));
      }

      List<Lot> lots = new ArrayList<>();
      if (profile.recursive()) {
         // Slums: watabou's crooked cutting, every piece a hovel.
         for (Polygon piece : Ward.createAlleys(this.rnd, land, 10 + 30 * this.rnd.nextFloat() * this.rnd.nextFloat(), 0.8, 0.8, 0.03, true)) {
            Lot lot = new Lot(piece, null, null, Frontage.NONE, Lot.Use.HOUSE, patch, type);
            lot.footprint = piece;
            lot.storeys = 1 + this.rnd.nextInt(0, 2);
            lots.add(lot);
         }

         Block block = new Block(land, sides, patch);
         for (Lot lot : lots) {
            lot.block = block;
         }

         block.lots.addAll(lots);
         this.blocks.add(block);
      } else {
         for (Block block : this.split(new Block(land, sides, patch), profile, 0)) {
            this.lots(block, profile, type);
            this.blocks.add(block);
            lots.addAll(block.lots);
         }
      }

      this.lots.addAll(lots);
   }

   /** What the patch side nearest to (and running with) the land side a-b faces. */
   private Frontage nearestFace(Patch patch, Point a, Point b) {
      Point m = new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0);
      double len = Point.distance(a, b);
      Frontage best = Frontage.NONE;
      double bestD = Double.MAX_VALUE;
      for (int i = 0; i < patch.shape.size(); i++) {
         Point p = patch.shape.get(i);
         Point q = patch.shape.get((i + 1) % patch.shape.size());
         double pl = Point.distance(p, q);
         if (pl < 1e-9 || len < 1e-9) {
            continue;
         }

         double cos = Math.abs(((b.x - a.x) * (q.x - p.x) + (b.y - a.y) * (q.y - p.y)) / (len * pl));
         double d = segmentDistance(m, p, q);
         if (cos > 0.8 && d < bestD) {
            bestD = d;
            best = this.faces(patch, p, q);
         }
      }

      // Further than any inset (a river's half-width and a quay): a side made by the shore cut.
      return bestD < 8.0 ? best : Frontage.WATER;
   }

   // ------------------------------------------------------------------ blocks

   /** Blocks bigger than the ward allows cut in two by a lane across their longest street side. */
   private List<Block> split(Block block, WardProfile profile, int depth) {
      double area = Math.abs(block.shape.square());
      if (area <= profile.maxBlock() || depth > 6) {
         return List.of(block);
      }

      // Across the longest side (the street side if there is one), between 40% and 60% along it.
      Block.Side side = block.sides.stream().max(Comparator.comparingDouble(s -> s.length() * (s.faces().fronted ? 1.5 : 1.0))).orElseThrow();
      double len = side.length();
      double ux = (side.b().x - side.a().x) / len;
      double uy = (side.b().y - side.a().y) / len;
      double t = len * (0.4 + 0.2 * this.rnd.nextFloat());
      Point p = new Point(side.a().x + ux * t, side.a().y + uy * t);
      // A slight slant, as old towns' lanes have.
      double slant = (this.rnd.nextFloat() - 0.5) * 0.25;
      double cx = ux * Math.cos(slant) - uy * Math.sin(slant);
      double cy = ux * Math.sin(slant) + uy * Math.cos(slant);
      // On a slope the lane follows the contour through the block's middle: the blocks become terraces.
      if (this.model.site != null) {
         Point c = block.shape.centroid();
         double e = 2.0;
         double hx = (this.model.site.height(new Point(c.x + e, c.y)) - this.model.site.height(new Point(c.x - e, c.y))) / (2.0 * e * this.model.site.unit);
         double hy = (this.model.site.height(new Point(c.x, c.y + e)) - this.model.site.height(new Point(c.x, c.y - e))) / (2.0 * e * this.model.site.unit);
         double grade = Fast.hypot(hx, hy);
         if (grade > 0.08) {
            cx = hx / grade;
            cy = hy / grade;
            p = c;
            this.contourCuts++;
         }
      }

      List<Block> out = new ArrayList<>();
      for (int s : new int[]{-1, 1}) {
         // The half-plane on side s of the lane (the lane is LANE wide, centred on p, running along (-cy, cx)).
         double off = s * LANE / 2.0;
         Point o = new Point(p.x + cx * off, p.y + cy * off);
         double big = 1e4;
         Point d = new Point(-cy * big, cx * big);
         Point e = new Point(cx * big * s, cy * big * s);
         Geometry half = Geo.quad(new Point(o.x - d.x, o.y - d.y), new Point(o.x + d.x, o.y + d.y), new Point(o.x + d.x + e.x, o.y + d.y + e.y),
            new Point(o.x - d.x + e.x, o.y - d.y + e.y));
         for (Polygon piece : Geo.polygons(Geo.intersection(Geo.of(block.shape), half))) {
            if (Math.abs(piece.square()) < 1.0) {
               continue;
            }

            out.addAll(this.split(new Block(piece, this.inheritSides(piece, block.sides), block.patch), profile, depth + 1));
         }
      }

      // The lane's middle line, where it crosses the block.
      Geometry line = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
         new org.locationtech.jts.geom.Coordinate(p.x - cy * 1e4, p.y + cx * 1e4), new org.locationtech.jts.geom.Coordinate(p.x + cy * 1e4, p.y - cx * 1e4)});
      Geometry inside;
      try {
         inside = Geo.of(block.shape).intersection(line);
      } catch (RuntimeException e) {
         inside = Geo.F.createLineString();
      }

      for (int i = 0; i < inside.getNumGeometries(); i++) {
         org.locationtech.jts.geom.Coordinate[] c = inside.getGeometryN(i).getCoordinates();
         if (c.length >= 2) {
            this.lanes.add(new Point[]{new Point(c[0].x, c[0].y), new Point(c[c.length - 1].x, c[c.length - 1].y)});
         }
      }

      return out.isEmpty() ? List.of(block) : out;
   }

   /** The sides of a piece: those lying on a side of the parent keep what it faces; new ones face the lane. */
   private List<Block.Side> inheritSides(Polygon piece, List<Block.Side> parent) {
      List<Block.Side> out = new ArrayList<>();
      for (int i = 0; i < piece.size(); i++) {
         Point a = piece.get(i);
         Point b = piece.get((i + 1) % piece.size());
         Frontage f = Frontage.LANE;
         for (Block.Side s : parent) {
            if (segmentDistance(a, s.a(), s.b()) < 0.02 && segmentDistance(b, s.a(), s.b()) < 0.02) {
               f = s.faces();
               break;
            }
         }

         out.add(new Block.Side(a, b, f));
      }

      return out;
   }

   // ------------------------------------------------------------------ lots

   /** Lots walked along the block's street sides, busiest first; the rest of the block is a courtyard. */
   private void lots(Block block, WardProfile profile, WardType type) {
      Geometry remaining = Geo.of(block.shape);
      List<Block.Side> sides = new ArrayList<>(block.sides);
      sides.removeIf(s -> !s.faces().fronted || s.length() < profile.frontMin() * 0.8);
      sides.sort(Comparator.comparingInt((Block.Side s) -> -s.faces().importance).thenComparingDouble(s -> -s.length()));
      double minArea = profile.frontMin() * profile.lotDepthMin() * 0.35;
      for (Block.Side side : sides) {
         double len = side.length();
         double ux = (side.b().x - side.a().x) / len;
         double uy = (side.b().y - side.a().y) / len;
         // Inward (the block is counter-clockwise: inside is on the left).
         double nx = -uy;
         double ny = ux;
         double reach = this.depthInside(block.shape, side, nx, ny);
         // Lots run in along the world's nearest axis when the street is within 35 degrees of one (user, 2026-10-13:
         // buildings square to the world): parallelograms whose houses square up with only a small front yard lost.
         double ax = Math.abs(nx) >= Math.abs(ny) ? Math.signum(nx) : 0.0;
         double ay = Math.abs(nx) >= Math.abs(ny) ? 0.0 : Math.signum(ny);
         double cos = nx * ax + ny * ay;
         if (cos >= Math.cos(Math.toRadians(35.0))) {
            nx = ax / cos;
            ny = ay / cos;
         }

         double t = 0.0;
         int order = 0;
         while (t < len - profile.frontMin() * 0.5) {
            double w = profile.frontMin() + (profile.frontMax() - profile.frontMin()) * this.rnd.nextFloat();
            if (len - (t + w) < profile.frontMin() * 0.6) {
               w = len - t;
            }

            double d = profile.lotDepthMin() + (profile.lotDepthMax() - profile.lotDepthMin()) * this.rnd.nextFloat();
            // A thin block: lots run through it; a thick one: they stop short of the middle.
            d = reach < profile.lotDepthMin() * 2.0 ? reach + 0.1 : Math.min(d, reach * 0.55);
            Point p0 = new Point(side.a().x + ux * t, side.a().y + uy * t);
            Point p1 = new Point(side.a().x + ux * (t + w), side.a().y + uy * (t + w));
            Geometry quad = Geo.quad(new Point(p0.x - nx * 0.05, p0.y - ny * 0.05), new Point(p1.x - nx * 0.05, p1.y - ny * 0.05),
               new Point(p1.x + nx * d, p1.y + ny * d), new Point(p0.x + nx * d, p0.y + ny * d));
            Polygon shape = this.frontPiece(Geo.intersection(remaining, quad), p0, p1);
            if (shape != null && Math.abs(shape.square()) >= minArea) {
               remaining = Geo.difference(remaining, Geo.of(shape));
               Lot lot = new Lot(shape, p0, p1, side.faces(), use(type, side.faces()), block.patch, type);
               // S2: a market town's street fronts are mostly shops (`Options.shopShare`; drawn from the lot's place,
               // so the fabric's own draws, and every other town, stay as they were).
               if (this.model != null && this.model.options.shopShare > 0.0 && (lot.use == Lot.Use.HOUSE || lot.use == Lot.Use.WORKSHOP)
                  && (side.faces() == Frontage.STREET || side.faces() == Frontage.ARTERY || side.faces() == Frontage.PLAZA)
                  && draw(p0) < this.model.options.shopShare) {
                  lot.use = Lot.Use.SHOP;
               }

               lot.side = side;
               lot.order = order++;
               lot.block = block;
               this.house(lot, profile, ux, uy, nx, ny);
               block.lots.add(lot);
            }

            t += w;
         }
      }

      // What is left inside: courtyards and gardens (outside the walls it stays open country).
      if (this.density <= 0.0 && this.model.wall != null && !block.patch.withinWalls) {
         return;
      }

      for (Polygon rest : Geo.polygons(remaining)) {
         if (Math.abs(rest.square()) > 0.5) {
            Lot court = new Lot(rest, null, null, Frontage.NONE, type == WardType.PATRICIATE ? Lot.Use.GARDEN : Lot.Use.COURTYARD, block.patch, type);
            court.block = block;
            block.lots.add(court);
         }
      }
   }

   /** A big shop lot's frontage at least (blocks): ChatGPT's shops 11 to 19 wide, a block and a half off the neighbours
    * either side (TradeBuildings.near). */
   private static final double SHOP_FRONT = 16.0;
   /** The share of the shops' and workshops' lots made big, and how many lots one may take at most. */
   private static final double SHOP_BIG = 0.35;
   private static final int SHOP_LOTS = 3;
   /** How far (blocks) the ground may rise between the lots of a big shop lot. */
   private static final double SHOP_RISE = 2.0;
   private static final double U = 2.75;

   /**
    * S2: a share of the shop and workshop lots joined with the lots after them along their street until their frontage
    * holds one of ChatGPT's shop templates (the user's pick of 2026-10-31, "Bigger shop lots"; TradeBuildings): the first
    * lot's house kept as it is (its trade the same), the others' houses gone, their ground the lot's; on level ground
    * only. The plan's last step (Model, after the squaring), drawn from each lot's place, so nothing else planned moves.
    */
   public static void bigShops(Fabric f, com.settlements2.core.city.Site site) {
      for (Block block : f.blocks) {
         List<Lot> lots = block.lots;
         for (int i = 0; i < lots.size(); i++) {
            // (A lot this cannot join is left as it is: a failure here would start the whole plan again, Model.)
            try {
               i = join(f, lots, i, site);
            } catch (RuntimeException e) {
               // (left as it was)
            }
         }
      }
   }

   /** Lot i of a block's `lots` joined with the next ones where it is drawn for a big shop lot (bigShops); its index after. */
   private static int join(Fabric f, List<Lot> lots, int i, com.settlements2.core.city.Site site) {
      Lot first = lots.get(i);
      if (first.use != Lot.Use.SHOP && first.use != Lot.Use.WORKSHOP || first.landmark != null || first.footprint == null || first.side == null
         || first.frontA == null || draw(new Point(first.frontA.x + 0.371, first.frontA.y - 0.613)) >= SHOP_BIG) {
         return i;
      }

      List<Lot> run = new ArrayList<>(List.of(first));
      double front = first.frontage();
      // (On level ground only: the lot gets one level, and a run over a slope stood far above or below its
      // neighbours.)
      double low = height(site, first.shape.centroid());
      double high = low;
      while (run.size() < SHOP_LOTS && front * U < SHOP_FRONT) {
         Lot last = run.get(run.size() - 1);
         Lot next = null;
         for (Lot l : lots) {
            next = l.side == first.side && l.order == last.order + 1 ? l : next;
         }

         if (next == null || next.landmark != null || next.frontA == null || !(next.use == Lot.Use.HOUSE || next.use == Lot.Use.SHOP
            || next.use == Lot.Use.WORKSHOP || next.use == Lot.Use.VACANT)) {
            break;
         }

         double h = height(site, next.shape.centroid());
         if (Math.max(high, h) - Math.min(low, h) > SHOP_RISE) {
            break;
         }

         low = Math.min(low, h);
         high = Math.max(high, h);
         run.add(next);
         front += next.frontage();
      }

      if (run.size() < 2 || front * U < SHOP_FRONT) {
         return i;
      }

      Geometry union = Geo.F.createPolygon();
      for (Lot l : run) {
         union = Geo.union(union, Geo.of(l.shape));
      }

      // (Closed over hairline gaps, and every lot's own ground kept whole, so the house stays inside it.)
      Polygon shape = Geo.largest(Geo.union(union.buffer(0.05).buffer(-0.05), union));
      if (shape == null || !Geo.of(shape).buffer(0.01).covers(Geo.of(first.footprint))) {
         return i;
      }

      // (Its front the first lot's, the house's: doors, counters and the house's frame are taken from it.)
      Lot big = new Lot(shape, first.frontA, first.frontB, first.front, first.use, first.patch, first.ward);
      big.footprint = first.footprint;
      big.sheds.addAll(first.sheds);
      big.storeys = first.storeys;
      big.side = first.side;
      big.order = run.get(run.size() - 1).order;
      big.block = first.block;
      lots.set(i, big);
      lots.removeAll(run.subList(1, run.size()));
      int at = f.lots.indexOf(first);
      if (at >= 0) {
         f.lots.set(at, big);
      }

      f.lots.removeAll(run.subList(1, run.size()));
      for (Lot l : run.subList(1, run.size())) {
         f.joined += (l.footprint != null ? 1 : 0) + l.sheds.size();
      }

      return lots.indexOf(big);
   }

   /** The ground's height (blocks) at p, 0 with no site (a flat test plan). */
   private static double height(com.settlements2.core.city.Site site, Point p) {
      return site == null ? 0.0 : site.height(p);
   }

   /** How deep the block is straight in from the middle of a side. */
   private double depthInside(Polygon shape, Block.Side side, double nx, double ny) {
      double mx = (side.a().x + side.b().x) / 2.0 + nx * 0.05;
      double my = (side.a().y + side.b().y) / 2.0 + ny * 0.05;
      double d = 0.0;
      while (d < 200.0 && com.settlements2.core.city.Footprints.inside(shape, mx + nx * (d + 0.25), my + ny * (d + 0.25))) {
         d += 0.25;
      }

      return d;
   }

   /** Of what a lot's quad cut out, the piece on the street (the largest touching the front). */
   private Polygon frontPiece(Geometry g, Point p0, Point p1) {
      Polygon best = null;
      for (Polygon piece : Geo.polygons(g)) {
         boolean touches = false;
         for (Point v : piece) {
            touches |= segmentDistance(v, p0, p1) < 0.1;
         }

         if (touches && (best == null || Math.abs(piece.square()) > Math.abs(best.square()))) {
            best = piece;
         }
      }

      return best;
   }

   /** A draw in [0, 1) from a point (the same point, the same draw). */
   private static double draw(Point p) {
      long h = Double.doubleToLongBits(p.x) * 0x9E3779B97F4A7C15L ^ Double.doubleToLongBits(p.y) * 0xC2B2AE3D27D4EB4FL;
      h ^= h >>> 31;
      h *= 0xBF58476D1CE4E5B9L;
      h ^= h >>> 29;
      return (h >>> 11) / (double)(1L << 53);
   }

   private static Lot.Use use(WardType type, Frontage front) {
      boolean busy = front == Frontage.ARTERY || front == Frontage.PLAZA;
      return switch (type) {
         case MERCHANT -> busy || front == Frontage.STREET ? Lot.Use.SHOP : Lot.Use.HOUSE;
         case CRAFTSMEN, GATE -> busy ? Lot.Use.SHOP : Lot.Use.WORKSHOP;
         // (The nobles' lots rich houses, their one mansion a template: the user's picks of 2026-11-03, mansion_merge.)
         case PATRICIATE -> Lot.Use.HOUSE;
         case MILITARY -> Lot.Use.BARRACKS;
         case DOCKS -> front == Frontage.WATER ? Lot.Use.WAREHOUSE : Lot.Use.WORKSHOP;
         default -> Lot.Use.HOUSE;
      };
   }

   /** The house at the front of a lot (the whole width in a row; apart, with room either side); a shed behind. */
   private void house(Lot lot, WardProfile profile, double ux, double uy, double nx, double ny) {
      lot.storeys = profile.storeysMin() + this.rnd.nextInt(0, profile.storeysMax() - profile.storeysMin() + 1);
      if (this.rnd.bool(profile.empty())) {
         lot.use = lot.ward == WardType.PATRICIATE ? Lot.Use.GARDEN : Lot.Use.VACANT;
         return;
      }

      double h = profile.houseDepthMin() + (profile.houseDepthMax() - profile.houseDepthMin()) * this.rnd.nextFloat();
      if (!profile.detached()) {
         // Dense cores build further back into the plot.
         double deep = Math.sqrt(Math.abs(lot.shape.square())) * 0.0 + profile.lotDepthMin() * 0.85;
         h = h + (Math.max(h, deep) - h) * this.density;
      }

      double side = profile.detached() ? Math.min(0.5, lot.frontage() * 0.15) : 0.0;
      double back = profile.detached() ? 0.35 : 0.0;
      Point a = new Point(lot.frontA.x + ux * side - nx * 0.1, lot.frontA.y + uy * side - ny * 0.1);
      Point b = new Point(lot.frontB.x - ux * side - nx * 0.1, lot.frontB.y - uy * side - ny * 0.1);
      Geometry strip = Geo.quad(new Point(a.x + nx * back, a.y + ny * back), new Point(b.x + nx * back, b.y + ny * back),
         new Point(b.x + nx * (h + back), b.y + ny * (h + back)), new Point(a.x + nx * (h + back), a.y + ny * (h + back)));
      Polygon fp = Geo.largest(Geo.intersection(Geo.of(lot.shape), strip));
      if (fp == null || Math.abs(fp.square()) < 1.0) {
         lot.use = Lot.Use.VACANT;
         return;
      }

      lot.footprint = fp;
      // A back-house or shed in a deep enough yard.
      double yard = Math.abs(lot.shape.square()) - Math.abs(fp.square());
      if (!profile.detached() && yard > 6.0 && this.rnd.bool(0.25 + 0.35 * this.density)) {
         double w = Math.min(lot.frontage() * 0.6, 1.6);
         Point m = new Point((lot.frontA.x + lot.frontB.x) / 2.0, (lot.frontA.y + lot.frontB.y) / 2.0);
         double d0 = h + 1.0;
         Geometry shed = Geo.quad(new Point(m.x - ux * w / 2 + nx * d0, m.y - uy * w / 2 + ny * d0), new Point(m.x + ux * w / 2 + nx * d0, m.y + uy * w / 2 + ny * d0),
            new Point(m.x + ux * w / 2 + nx * (d0 + 1.4), m.y + uy * w / 2 + ny * (d0 + 1.4)),
            new Point(m.x - ux * w / 2 + nx * (d0 + 1.4), m.y - uy * w / 2 + ny * (d0 + 1.4)));
         Polygon s = Geo.largest(Geo.intersection(Geo.of(lot.shape), shed));
         if (s != null && Math.abs(s.square()) > 0.8) {
            lot.sheds.add(s);
         }
      }
   }

   // ------------------------------------------------------------------ helpers

   static Polygon ccw(Polygon p) {
      Polygon out = new Polygon();
      for (Point v : p) {
         out.add(new Point(v.x, v.y));
      }

      if (out.square() < 0.0) {
         java.util.Collections.reverse(out);
      }

      return out;
   }

   static double segmentDistance(Point p, Point a, Point b) {
      double dx = b.x - a.x;
      double dy = b.y - a.y;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2));
      return Fast.hypot(p.x - a.x - dx * t, p.y - a.y - dy * t);
   }

   /** After buildings were moved off water (old footprint to new, or to null when left out): the lots follow. */
   public void moved(Map<Polygon, Polygon> replaced) {
      for (Lot lot : this.lots) {
         if (lot.footprint != null && replaced.containsKey(lot.footprint)) {
            lot.footprint = replaced.get(lot.footprint);
            if (lot.footprint == null) {
               lot.use = Lot.Use.VACANT;
            }
         }

         lot.sheds.replaceAll(s -> replaced.containsKey(s) ? replaced.get(s) : s);
         lot.sheds.removeIf(java.util.Objects::isNull);
      }
   }

   /** Counts by use, for previews and tests. */
   public Map<Lot.Use, Integer> census() {
      Map<Lot.Use, Integer> out = new java.util.EnumMap<>(Lot.Use.class);
      for (Lot lot : this.lots) {
         out.merge(lot.use, 1, Integer::sum);
      }

      return out;
   }

}
