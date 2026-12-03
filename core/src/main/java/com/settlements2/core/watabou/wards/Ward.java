/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Cutter;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.GeomUtils;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.util.Rnd;
import java.util.ArrayList;
import java.util.List;

/** A ward: what a patch is used for, and its buildings (geometry). The plain Ward is empty countryside. */
public class Ward {
   public static final double MAIN_STREET = 2.0;
   public static final double REGULAR_STREET = 1.0;
   public static final double ALLEY = 0.6;
   /**
    * S2: on a real site the streets are wider (a unit is 2.75 blocks): main streets about six and a half blocks,
    * others four, alleys under three, so they are walkable in Minecraft and have room for lamps and carts. S2: since
    * 2026-10-31 the streets between wards six blocks (the user's 0y.24, "make the main roads in towns and bigger
    * settlements be at least 6 blocks in width", the pick "Ward streets 6 too").
    */
   public static final double SITE_MAIN_STREET = 2.4;
   public static final double SITE_REGULAR_STREET = 2.3;
   /** S2: the quay along a river on a real site, the streets' old width (the river's banks did not move with them). */
   public static final double SITE_QUAY = 1.5;
   public static final double SITE_ALLEY = 1.0;
   /**
    * S2: 1k.28 (the user's pick of 2026-11-15, "keep plots off roads"): on a real site a block's side along one of the
    * roads out of the town is set back this far (2 units, 5.5 blocks: half the widest road the roads mod lays, a royal
    * road of 9, and a block), not the main street's 1.2 (3.3 blocks): a royal or trade road takes over the town's gate
    * road at its own width (GateStretch) and is never laid on a lot, so the gate wards' lots used to narrow or cut it.
    */
   public static final double SITE_ROAD_KEEP = 2.0;
   /** S2: 1k.28's set-back on (the previews and tests turn it off on their thread to see the old blocks). */
   public static final ThreadLocal<Boolean> ROAD_KEEP_ON = ThreadLocal.withInitial(() -> Boolean.TRUE);
   public final Model model;
   public final Patch patch;
   public List<Polygon> geometry = new ArrayList<>();

   public Ward(Model model, Patch patch) {
      this.model = model;
      this.patch = patch;
   }

   public WardType type() {
      return WardType.COUNTRYSIDE;
   }

   public void createGeometry() {
      this.geometry = new ArrayList<>();
   }

   /** The patch inset by half the width of the street (or wall) along each of its sides. */
   public Polygon getCityBlock() {
      boolean site = this.model.site != null;
      double mainStreet = site ? SITE_MAIN_STREET : MAIN_STREET;
      double regularStreet = site ? SITE_REGULAR_STREET : REGULAR_STREET;
      double alley = site ? SITE_ALLEY : ALLEY;
      List<Double> insetDist = new ArrayList<>();
      List<Integer> roadSides = new ArrayList<>();
      boolean innerPatch = this.model.wall == null || this.patch.withinWalls;
      this.patch.shape.forEdge((v0, v1) -> {
         boolean onWall = false;
         for (com.settlements2.core.watabou.building.CurtainWall w : this.model.walls()) {
            onWall |= w.bordersBy(this.patch, v0, v1);
         }

         // S2: an edge can be a wall and a river (or shore) at once; it keeps the widest margin that applies.
         double water = 0.0;
         if (this.model.riverEdge(v0, v1)) {
            // Back from the river by half its width and a quay.
            water = this.model.nearestRiver((v0.x + v1.x) / 2.0, (v0.y + v1.y) / 2.0)[1] + (site ? SITE_QUAY : REGULAR_STREET);
         } else if (this.model.site != null && this.facesWater(v0, v1)) {
            // A quay or shore path along sea and lake (the shore itself is followed by dryBlock).
            water = mainStreet / 2.0;
         }

         if (onWall) {
            // Not too close to the wall.
            insetDist.add(Math.max(mainStreet / 2.0, water));
         } else if (water > 0.0) {
            insetDist.add(water);
         } else {
            boolean onStreet = innerPatch && this.model.plaza != null && this.model.plaza.shape.findEdge(v1, v0) != -1;
            if (!onStreet) {
               for (Polygon street : this.model.arteries) {
                  if (street.containsPoint(v0) && street.containsPoint(v1)) {
                     onStreet = true;
                     break;
                  }
               }
            }

            double inset = (onStreet ? mainStreet : innerPatch ? regularStreet : alley) / 2.0;
            // S2: 1k.28, a side along a road out of the town set back for the roads mod's widest road.
            if (site && onStreet && ROAD_KEEP_ON.get() && this.model.roads != null) {
               for (Polygon road : this.model.roads) {
                  if (road.containsPoint(v0) && road.containsPoint(v1)) {
                     roadSides.add(insetDist.size());
                     break;
                  }
               }
            }

            insetDist.add(inset);
         }
      });
      double[] d = new double[insetDist.size()];
      for (int i = 0; i < d.length; i++) {
         d[i] = insetDist.get(i);
      }

      Polygon block = this.patch.shape.isConvex() ? this.patch.shape.shrink(d) : this.patch.shape.buffer(d);
      if (!roadSides.isEmpty()) {
         // S2: 1k.28 only where it leaves a usable block: a wedge or a narrow ward would lose its lots (and the
         // landmarks' squares) to the full set-back, and an uneven inset of a concave ward can fold the block over
         // itself. The set-back is tried at full, then half; the plain street inset stays when neither keeps the
         // block's area (at least 92%) and, for a concave ward, a simple outline. A pillagers' site keeps the full
         // set-back as 1k.28 first made it (its citadels' size, yards and tents were measured with it: CitadelSizeTest,
         // PillagerFillTest, CampOutsideTest).
         boolean pillagers = this.model.options.pillagerKinds != null;
         double base = Math.abs(block.square());
         for (double keep : new double[]{SITE_ROAD_KEEP, (SITE_ROAD_KEEP + mainStreet / 2.0) / 2.0}) {
            double[] e = d.clone();
            for (int k : roadSides) {
               e[k] = Math.max(e[k], keep);
            }

            Polygon wide = this.patch.shape.isConvex() ? this.patch.shape.shrink(e) : this.patch.shape.buffer(e);
            if (wide != null && wide.size() >= 3 && (pillagers || Math.abs(wide.square()) >= 0.92 * base && (this.patch.shape.isConvex() || wide.isConvex()))) {
               block = wide;
               break;
            }
         }
      }

      return this.model.site != null ? this.dryBlock(block) : block;
   }

   /** S2: how close (model units, about a block) to water a building may stand. */
   public static final double SHORE_MARGIN = 0.4;

   /**
    * S2: the block kept on land: its sides cut into short steps, and every point that is in (or right by) the water
    * pulled back towards the block's middle to the last dry ground, so the block follows the shore. A block whose
    * middle is wet is left alone (the buildings' last check moves or drops what still stands in water).
    */
   protected Polygon dryBlock(Polygon block) {
      if (block.size() < 3) {
         return block;
      }

      Point c = block.centroid();
      if (!this.dry(c)) {
         return block;
      }

      List<Point> dense = new ArrayList<>();
      boolean wet = false;
      for (int i = 0; i < block.size(); i++) {
         Point a = block.get(i);
         Point b = block.get((i + 1) % block.size());
         int n = Math.max(1, (int)Math.ceil(Point.distance(a, b) / 1.0));
         for (int k = 0; k < n; k++) {
            Point v = new Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n);
            if (this.dry(v)) {
               dense.add(v);
               continue;
            }

            wet = true;
            double lo = 0.0;
            double hi = 1.0;
            for (int step = 0; step < 12; step++) {
               double mid = (lo + hi) / 2.0;
               if (this.dry(new Point(c.x + (v.x - c.x) * mid, c.y + (v.y - c.y) * mid))) {
                  lo = mid;
               } else {
                  hi = mid;
               }
            }

            dense.add(new Point(c.x + (v.x - c.x) * lo, c.y + (v.y - c.y) * lo));
         }
      }

      if (!wet) {
         return block;
      }

      // Straight runs back to single sides (the cutting below works side by side).
      Polygon out = new Polygon();
      for (int i = 0; i < dense.size(); i++) {
         Point prev = dense.get((i + dense.size() - 1) % dense.size());
         Point v = dense.get(i);
         Point next = dense.get((i + 1) % dense.size());
         double area = Math.abs((v.x - prev.x) * (next.y - prev.y) - (v.y - prev.y) * (next.x - prev.x));
         if (area > 0.05 * Point.distance(prev, next) || Point.distance(prev, next) < 1e-9) {
            out.add(v);
         }
      }

      return out.size() >= 3 && Math.abs(out.square()) > 1.0 ? out : block;
   }

   /** S2: dry ground here and all round within the shore margin. */
   protected boolean dry(Point p) {
      com.settlements2.core.city.Site site = this.model.site;
      if (site.water(p)) {
         return false;
      }

      for (int k = 0; k < 6; k++) {
         double a = k * Math.PI / 3.0;
         if (site.water(new Point(p.x + Math.cos(a) * SHORE_MARGIN, p.y + Math.sin(a) * SHORE_MARGIN))) {
            return false;
         }
      }

      return true;
   }

   /** S2: the patch across the edge v0-v1 is water. */
   private boolean facesWater(Point v0, Point v1) {
      for (Patch p : this.model.waterbody) {
         if (p.shape.findEdge(v1, v0) != -1) {
            return true;
         }
      }

      return false;
   }

   /** Thins out buildings away from the roads and the city (ribbon development outside the walls). */
   protected void filterOutskirts() {
      record Edge(double x, double y, double dx, double dy, double d) {
      }

      List<Edge> populatedEdges = new ArrayList<>();
      Polygon shape = this.patch.shape;
      shape.forEdge((v1, v2) -> {
         boolean onRoad = false;
         for (Polygon street : this.model.arteries) {
            if (street.containsPoint(v1) && street.containsPoint(v2)) {
               onRoad = true;
               break;
            }
         }

         double factor = -1.0;
         if (onRoad) {
            factor = 1.0;
         } else {
            Patch n = this.model.getNeighbour(this.patch, v1);
            if (n != null && n.withinCity) {
               factor = this.model.isEnclosed(n) ? 1.0 : 0.4;
            }
         }

         if (factor >= 0.0) {
            double dx = v2.x - v1.x;
            double dy = v2.y - v1.y;
            double f = factor;
            double best = Double.NEGATIVE_INFINITY;
            for (Point v : shape) {
               double dist = (v != v1 && v != v2 ? GeomUtils.distance2line(v1.x, v1.y, dx, dy, v.x, v.y) : 0.0) * f;
               best = Math.max(best, dist);
            }

            populatedEdges.add(new Edge(v1.x, v1.y, dx, dy, best));
         }
      });
      // Per vertex: 1 at a gate, a random 0..2 where only city patches meet, else 0.
      double[] density = new double[shape.size()];
      for (int i = 0; i < shape.size(); i++) {
         Point v = shape.get(i);
         if (this.model.gates.contains(v)) {
            density[i] = 1.0;
         } else {
            boolean allCity = true;
            for (Patch p : this.model.patchByVertex(v)) {
               allCity &= p.withinCity;
            }

            density[i] = allCity ? 2.0 * this.model.rnd.nextFloat() : 0.0;
         }
      }

      List<Polygon> kept = new ArrayList<>();
      for (Polygon building : this.geometry) {
         double minDist = 1.0;
         for (Edge edge : populatedEdges) {
            for (Point v : building) {
               double d = GeomUtils.distance2line(edge.x(), edge.y(), edge.dx(), edge.dy(), v.x, v.y);
               double dist = d / edge.d();
               if (dist < minDist) {
                  minDist = dist;
               }
            }
         }

         Point c = building.center();
         double[] i = shape.interpolate(c);
         double p = 0.0;
         for (int j = 0; j < i.length; j++) {
            p += density[j] * i[j];
         }

         minDist /= p;
         if (this.model.rnd.fuzzy(1.0) > minDist) {
            kept.add(building);
         }
      }

      this.geometry = kept;
   }

   public String getLabel() {
      return null;
   }

   /** Cuts a block into buildings (recursive bisection with alleys between the bigger parts). */
   public static List<Polygon> createAlleys(Rnd rnd, Polygon p, double minSq, double gridChaos, double sizeChaos, double emptyProb, boolean split) {
      return createAlleys(rnd, p, minSq, gridChaos, sizeChaos, emptyProb, split, 0);
   }

   /**
    * S2: with its depth; a half that is not smaller than its parent (a degenerate cut), or a cut forty deep, is kept
    * as a building instead of being cut again (it overflowed the stack on a capital in game).
    */
   private static List<Polygon> createAlleys(Rnd rnd, Polygon p, double minSq, double gridChaos, double sizeChaos, double emptyProb, boolean split,
      int depth) {
      // The longest edge is cut.
      Point v = null;
      double length = -1.0;
      for (int k = 0; k < p.size(); k++) {
         Point p0 = p.get(k);
         Point p1 = p.get((k + 1) % p.size());
         double len = Point.distance(p0, p1);
         if (len > length) {
            length = len;
            v = p0;
         }
      }

      double spread = 0.8 * gridChaos;
      double ratio = (1.0 - spread) / 2.0 + rnd.nextFloat() * spread;
      // Buildings kept rectangular even in chaotic wards.
      double angleSpread = Math.PI / 6.0 * gridChaos * (p.square() < minSq * 4.0 ? 0.0 : 1.0);
      double b = (rnd.nextFloat() - 0.5) * angleSpread;
      List<Polygon> halves = Cutter.bisect(p, v, ratio, b, split ? ALLEY : 0.0);
      List<Polygon> buildings = new ArrayList<>();
      for (Polygon half : halves) {
         if (half.square() < minSq * Math.pow(2.0, 4.0 * sizeChaos * (rnd.nextFloat() - 0.5))) {
            if (!rnd.bool(emptyProb)) {
               buildings.add(half);
            }
         } else if (depth >= 40 || Math.abs(half.square()) > Math.abs(p.square()) * 0.98) {
            buildings.add(half);
         } else {
            buildings.addAll(createAlleys(rnd, half, minSq, gridChaos, sizeChaos, emptyProb, half.square() > minSq / (rnd.nextFloat() * rnd.nextFloat()),
               depth + 1));
         }
      }

      return buildings;
   }

   private static Point findLongestEdge(Polygon poly) {
      return poly.min(v -> -poly.vector(v).length());
   }

   /** Cuts a block into buildings with cuts at right angles only. */
   public static List<Polygon> createOrthoBuilding(Rnd rnd, Polygon poly, double minBlockSq, double fill) {
      if (poly.square() < minBlockSq) {
         return new ArrayList<>(List.of(poly));
      }

      Point c1 = poly.vector(findLongestEdge(poly));
      Point c2 = c1.rotate90();
      for (int attempt = 0; attempt < 1000; attempt++) {
         List<Polygon> blocks = slice(rnd, poly, c1, c2, minBlockSq, fill, 0);
         if (!blocks.isEmpty()) {
            return blocks;
         }
      }

      return new ArrayList<>(List.of(poly));
   }

   private static List<Polygon> slice(Rnd rnd, Polygon poly, Point c1, Point c2, double minBlockSq, double fill, int depth) {
      Point v0 = findLongestEdge(poly);
      Point v1 = poly.next(v0);
      Point v = v1.subtract(v0);
      double ratio = 0.4 + rnd.nextFloat() * 0.2;
      Point p1 = GeomUtils.interpolate(v0, v1, ratio);
      Point c = Math.abs(GeomUtils.scalar(v.x, v.y, c1.x, c1.y)) < Math.abs(GeomUtils.scalar(v.x, v.y, c2.x, c2.y)) ? c1 : c2;
      List<Polygon> halves = poly.cut(p1, p1.add(c));
      List<Polygon> buildings = new ArrayList<>();
      for (Polygon half : halves) {
         if (half.square() < minBlockSq * Math.pow(2.0, rnd.normal() * 2.0 - 1.0) || depth > 40) {
            if (rnd.bool(fill)) {
               buildings.add(half);
            }
         } else {
            buildings.addAll(slice(rnd, half, c1, c2, minBlockSq, fill, depth + 1));
         }
      }

      return buildings;
   }
}
