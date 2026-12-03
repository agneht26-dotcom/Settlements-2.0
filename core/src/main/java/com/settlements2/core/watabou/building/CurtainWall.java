/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.building;

import com.settlements2.core.Fast;   // S2: Fast.hypot for Math.hypot (the performance pass, 2026-11-25)
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A wall round a set of patches (the city's, or a castle's): its line, its gates and its towers. */
public final class CurtainWall {
   public Polygon shape;
   public List<Boolean> segments;
   public List<Point> gates;
   public List<Point> towers = new ArrayList<>();
   /**
    * S2: where the wall is built (a closed line): the shape, with any stretch in the water moved to the shore on the
    * city side; null until settled. builtSections flags each of its sections as segments does the shape's.
    */
   public List<Point> built;
   public List<Boolean> builtSections;
   /** S2: where each corner of the shape (towers, gates) ended up on the built line. */
   public java.util.Map<Point, Point> builtAt = new java.util.HashMap<>();
   /** S2: towers where the built wall stops at a river or the sea (it is open across the water). */
   public final List<Point> bankTowers = new ArrayList<>();
   /** S2: how far (model units) a stretch in the water may move inland to the shore before it is left open. */
   public static final double MAX_SETTLE = 6.0;
   private final Set<Point> drowned = new HashSet<>();
   private final boolean real;
   private final List<Patch> patches;

   public CurtainWall(boolean real, Model model, List<Patch> patches, List<Point> reservedList) {
      this(real, model, patches, reservedList, List.of(), 0);
   }

   /**
    * S2: the first gates face the given directions (radians, model space: where roads arrive), then gates are
    * spread as the original does, up to maxGates (0: no limit).
    */
   public CurtainWall(boolean real, Model model, List<Patch> patches, List<Point> reservedList, List<Double> approaches, int maxGates) {
      // S2: a set, since a river adds hundreds of reserved vertices (Point keeps identity equality).
      Set<Point> reserved = new HashSet<>(reservedList);
      // (The original sets this to true whatever it is given; kept.)
      this.real = true;
      this.patches = patches;
      if (patches.size() == 1) {
         this.shape = patches.get(0).shape;
      } else {
         this.shape = Model.findCircumference(patches);
         if (real && (model.options == null || model.options.smoothWalls)) {
            double smoothFactor = Math.min(1.0, 40.0 / patches.size());
            List<Point> smoothed = new ArrayList<>();
            for (Point v : this.shape) {
               // S2: a corner on a river stays put, or smoothing pulls a wall along the river onto the far bank.
               boolean river = model.riverVertices != null && model.riverVertices.contains(v);
               smoothed.add(reserved.contains(v) || river ? v : this.shape.smoothVertex(v, smoothFactor));
            }

            this.shape.set(smoothed);
         }
      }

      this.segments = new ArrayList<>();
      for (int i = 0; i < this.shape.size(); i++) {
         this.segments.add(true);
      }

      this.buildGates(real, model, reserved, approaches, maxGates);
   }

   /** S2: radians of turning from a road's direction that a block of climb by a gate is worth. */
   static final double GATE_FLAT = 0.04;
   /** S2: blocks in and out from a gate over which its climb is read. */
   static final double GATE_REACH = 24.0;
   /**
    * S2: a gate where the land climbs more than this (blocks, see climb) goes elsewhere when any entrance has less (the
    * user's 0w.55, 2026-10-18: "if the terrain is too steep near a gate, try to generate a gate some where else"): a
    * steep one (see steep) weighs GATE_AWAY radians more, so a gentle one up to a quarter turn from the road's way is
    * taken first.
    */
   static final double GATE_STEEP = 6.0;
   static final double GATE_AWAY = Math.PI / 2.0;
   /** S2: the most a wall may turn at a gate's corner (radians) before it counts as rough as GATE_REACH. */
   static final double GATE_TURN = 0.5;
   /**
    * S2: the most the land rises or falls from a wall corner within GATE_REACH blocks straight in and out across the
    * wall, and a third of that along it (blocks; 0 without a site). Water straight in or out counts as GATE_REACH: a
    * gate does not open onto it; so does a corner where the wall turns by more than GATE_TURN (its pieces either side
    * would stand in the gate's way).
    */
   double climb(Model model, Point v) {
      if (model.site == null) {
         return 0.0;
      }

      Point along = this.shape.next(v).subtract(this.shape.prev(v));
      if (along.length() < 1e-9) {
         return 0.0;
      }

      Point in = v.subtract(this.shape.prev(v));
      Point out = this.shape.next(v).subtract(v);
      if (in.length() > 1e-9 && out.length() > 1e-9 && Math.acos(Math.max(-1.0, Math.min(1.0, in.norm().dot(out.norm())))) > GATE_TURN) {
         return GATE_REACH;
      }

      along = along.norm();
      Point across = new Point(along.y, -along.x);
      double h0 = model.site.height(v);
      double most = 0.0;
      for (double d = 4.0; d <= GATE_REACH; d += 4.0) {
         double u = d / model.site.unit;
         for (Point p : new Point[]{v.add(across.scale(u)), v.subtract(across.scale(u))}) {
            most = Math.max(most, model.site.water(p) ? GATE_REACH : Math.abs(model.site.height(p) - h0));
         }

         if (d <= 12.0) {
            for (Point p : new Point[]{v.add(along.scale(u)), v.subtract(along.scale(u))}) {
               if (!model.site.water(p)) {
                  most = Math.max(most, Math.abs(model.site.height(p) - h0) / 3.0);
               }
            }
         }
      }

      return most;
   }

   /**
    * S2: whether a climb is the land's own and steep (0w.55): over GATE_STEEP, short of GATE_REACH, which marks water or a
    * sharp turn of the wall (those keep only their weight by GATE_FLAT: counted as steep, every gate by a river or a
    * bend was sent from its road, and a capital found no street in 200 tries).
    */
   static boolean steep(double climb) {
      return climb > GATE_STEEP && climb < GATE_REACH;
   }

   /** S2, 1m.70: the entrance whose land climbs least (a wall's one gate where every entrance is steep). */
   private int flattest(Model model, List<Point> entrances) {
      int index = 0;
      double least = Double.MAX_VALUE;
      for (int i = 0; i < entrances.size(); i++) {
         double c = this.climb(model, entrances.get(i));
         if (c < least) {
            least = c;
            index = i;
         }
      }

      return index;
   }

   private void buildGates(boolean real, Model model, Set<Point> reserved, List<Double> approaches, int maxGates) {
      this.gates = new ArrayList<>();
      // Entrances: wall vertices with more than one inner ward, so a street can lead from them to the centre.
      List<Point> entrances = new ArrayList<>();
      if (this.patches.size() > 1) {
         for (Point v : this.shape) {
            if (reserved.contains(v)) {
               continue;
            }

            int count = 0;
            for (Patch p : this.patches) {
               if (p.shape.containsPoint(v)) {
                  count++;
               }
            }

            if (count > 1) {
               entrances.add(v);
            }
         }
      } else {
         for (Point v : this.shape) {
            if (!reserved.contains(v)) {
               entrances.add(v);
            }
         }
      }

      if (entrances.isEmpty()) {
         if (Model.DEBUG) {
            int res = 0;
            for (Point v : this.shape) {
               res += reserved.contains(v) ? 1 : 0;
            }

            System.err.println("no entrance: patches " + this.patches.size() + " corners " + this.shape.size() + " reserved " + res);
         }

         throw new BuildError("Bad walled area shape! (no entrance)");
      }

      List<Double> facing = new ArrayList<>(approaches);
      do {
         int index;
         if (!facing.isEmpty()) {
            // S2: the entrance nearest in direction to an arriving road.
            double want = facing.remove(0);
            index = -1;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < entrances.size(); i++) {
               Point v = entrances.get(i);
               double diff = Math.abs(Math.IEEEremainder(Math.atan2(v.y, v.x) - want, 2.0 * Math.PI));
               // S2: and on the flattest ground (user, 2026-10-14: "should try to generate gates on flat terrain to avoid
               // building stairs that are too steep leading to and from the gate"): a block of climb near the gate
               // weighs as much as GATE_FLAT radians of turning away from the road. (1m.70, the user's screenshot of
               // 2026-11-20, "only generate gates if the terrain is flat around the area", their pick "No gate on steep
               // land": never a steep one; the road comes round to a flat gate. A wall whose every entrance is steep keeps
               // its flattest, `flattest`.)
               double climb = this.climb(model, v);
               if (steep(climb)) {
                  continue;
               }

               double score = diff + GATE_FLAT * climb;
               if (score < best) {
                  best = score;
                  index = i;
               }
            }

            if (index < 0) {
               if (!this.gates.isEmpty()) {
                  continue;
               }

               index = this.flattest(model, entrances);
            }
         } else {
            // S2: the one drawn at random or a neighbour of it, the flattest (the same draws as before, so the rest of
            // the plan keeps its course).
            int drawn = model.rnd.nextInt(0, entrances.size());
            index = drawn;
            for (int other : new int[]{drawn - 1, drawn + 1}) {
               if (other >= 0 && other < entrances.size() && this.climb(model, entrances.get(other)) < this.climb(model, entrances.get(index))) {
                  index = other;
               }
            }

            // S2: still steep (0w.55): the nearest entrance round the wall that is not.
            if (steep(this.climb(model, entrances.get(index)))) {
               for (int step = 2; step < entrances.size(); step++) {
                  int found = -1;
                  for (int other : new int[]{drawn - step, drawn + step}) {
                     if (found < 0 && other >= 0 && other < entrances.size() && !steep(this.climb(model, entrances.get(other)))) {
                        found = other;
                     }
                  }

                  if (found >= 0) {
                     index = found;
                     break;
                  }
               }
            }

            // (1m.70: none flat left: no more gates; the first one the flattest entrance.)
            if (steep(this.climb(model, entrances.get(index)))) {
               if (!this.gates.isEmpty()) {
                  break;
               }

               index = this.flattest(model, entrances);
            }
         }

         Point gate = entrances.get(index);
         this.gates.add(gate);
         if (real) {
            List<Patch> outerWards = new ArrayList<>();
            for (Patch w : model.patchByVertex(gate)) {
               if (!this.patches.contains(w)) {
                  outerWards.add(w);
               }
            }

            if (outerWards.size() == 1) {
               // No road could lead out of the walled patches here: one is made by splitting the outer ward.
               Patch outer = outerWards.get(0);
               if (outer.shape.size() > 3) {
                  Point wall = this.shape.next(gate).subtract(this.shape.prev(gate));
                  Point out = new Point(wall.y, -wall.x);
                  Point farthest = outer.shape.max(v -> {
                     if (this.shape.containsPoint(v) || reserved.contains(v)) {
                        return Double.NEGATIVE_INFINITY;
                     }

                     Point dir = v.subtract(gate);
                     return dir.dot(out) / dir.length();
                  });
                  List<Patch> newPatches = new ArrayList<>();
                  for (Polygon half : outer.shape.split(gate, farthest)) {
                     newPatches.add(new Patch(half));
                  }

                  model.replacePatch(outer, newPatches);
               }
            }
         }

         // The entrances next to it are dropped, so no gates are too close.
         if (index == 0) {
            entrances.subList(0, Math.min(2, entrances.size())).clear();
            if (!entrances.isEmpty()) {
               entrances.remove(entrances.size() - 1);
            }
         } else if (index == entrances.size() - 1) {
            entrances.subList(index - 1, index + 1).clear();
            if (!entrances.isEmpty()) {
               entrances.remove(0);
            }
         } else {
            entrances.subList(index - 1, Math.min(index + 2, entrances.size())).clear();
         }
      } while (!entrances.isEmpty() && (!facing.isEmpty() || entrances.size() >= 3) && (maxGates <= 0 || this.gates.size() < maxGates));

      if (this.gates.isEmpty()) {
         throw new BuildError("Bad walled area shape!");
      }

      // The wall sections with gates smoothed further.
      if (real) {
         for (Point gate : this.gates) {
            gate.set(this.shape.smoothVertex(gate));
         }
      }
   }

   public void buildTowers() {
      this.towers = new ArrayList<>();
      if (this.real) {
         int len = this.shape.size();
         for (int i = 0; i < len; i++) {
            Point t = this.shape.get(i);
            if (!this.gates.contains(t) && (this.segments.get((i + len - 1) % len) || this.segments.get(i))) {
               this.towers.add(t);
            }
         }
      }
   }

   /** S2: the sections running along another wall (an inner ring meeting the outer wall) are left to that wall. */
   public void dropSharedSections(List<Polygon> others) {
      int len = this.shape.size();
      for (int i = 0; i < len; i++) {
         Point v0 = this.shape.get(i);
         Point v1 = this.shape.get((i + 1) % len);
         for (Polygon other : others) {
            if (other.findEdge(v0, v1) != -1 || other.findEdge(v1, v0) != -1) {
               this.segments.set(i, false);
               break;
            }
         }
      }
   }

   /**
    * S2: the built sections that run along another wall's built line (both ends and the middle within `eps` of one of
    * its built sections) are left to that wall.
    */
   public void leaveTo(CurtainWall other, double eps) {
      List<Point> line = new ArrayList<>(this.line());
      List<Boolean> sections = new ArrayList<>(this.lineSections());
      boolean changed = false;
      for (int i = 0; i < line.size(); i++) {
         Point a = line.get(i);
         Point b = line.get((i + 1) % line.size());
         if (sections.get(i) && other.runsThrough(a, eps, true) && other.runsThrough(b, eps, true)
            && other.runsThrough(new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0), eps, true)) {
            sections.set(i, false);
            changed = true;
         }
      }

      if (changed) {
         this.built = line;
         this.builtSections = sections;
      }
   }

   /**
    * S2: a gate on a corner where another wall's built line arrives (the castle's gate where the town's wall leaves the
    * castle's: user, 2026-10-13, "gates and walls overlapping") is moved along this wall, `dist` onto the stretch the
    * other wall has left to it ({@link #leaveTo}), or to the middle of that stretch if it is short. The corner stays
    * a corner of the line; the gate's built position is the new point.
    */
   public void gatesOffJunctions(List<CurtainWall> others, double dist, double eps) {
      for (Point gate : this.gates) {
         if (this.drowned(gate)) {
            continue;
         }

         List<Point> line = new ArrayList<>(this.line());
         List<Boolean> sections = new ArrayList<>(this.lineSections());
         Point g = this.builtPosition(gate);
         int i = -1;
         for (int k = 0; k < line.size(); k++) {
            if (line.get(k) == g || Point.distance(line.get(k), g) < 1e-6) {
               i = k;
            }
         }

         boolean junction = false;
         for (CurtainWall other : others) {
            junction |= other != this && other.runsThrough(g, eps, true);
         }

         if (i < 0 || !junction) {
            continue;
         }

         // How far each way this wall alone stands on a line it shares with another.
         int m = line.size();
         double[] shared = new double[2];
         for (int way = 0; way < 2; way++) {
            for (int k = 0; k < m - 1; k++) {
               int from = way == 0 ? (i + k) % m : (i - k - 1 + 2 * m) % m;
               Point a = line.get(from);
               Point b = line.get((from + 1) % m);
               Point mid = new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0);
               boolean left = false;
               boolean taken = false;
               for (CurtainWall other : others) {
                  left |= other != this && other.runsThrough(mid, eps, false);
                  taken |= other != this && other.runsThrough(mid, eps, true);
               }

               if (!sections.get(from) || !left || taken) {
                  break;
               }

               shared[way] += Point.distance(a, b);
            }
         }

         int way = shared[0] >= shared[1] ? 0 : 1;
         double go = Math.min(dist, shared[way] / 2.0);
         if (go < dist / 2.0) {
            continue; // no room: the gate stays where it is
         }

         // The point `go` along the line that way, put into the line as a corner.
         double walked = 0.0;
         for (int k = 0; k < m - 1; k++) {
            int from = way == 0 ? (i + k) % m : (i - k - 1 + 2 * m) % m;
            Point a = line.get(way == 0 ? from : (from + 1) % m);
            Point b = line.get(way == 0 ? (from + 1) % m : from);
            double d = Point.distance(a, b);
            if (walked + d >= go - 1e-9) {
               double t = d < 1e-9 ? 0.0 : (go - walked) / d;
               Point at = t > 1.0 - 1e-6 ? b : new Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t);
               if (at != b) {
                  line.add(from + 1, at);
                  sections.add(from + 1, sections.get(from));
               }

               this.builtAt.put(gate, at);
               this.built = line;
               this.builtSections = sections;
               break;
            }

            walked += d;
         }
      }
   }

   /** S2: whether a section of this wall's line (a built one, or with `built` false one that is not built) passes within `eps` of a point. */
   private boolean runsThrough(Point p, double eps, boolean built) {
      List<Point> line = this.line();
      List<Boolean> sections = this.lineSections();
      for (int i = 0; i < line.size(); i++) {
         if (sections.get(i) != built) {
            continue;
         }

         Point a = line.get(i);
         Point b = line.get((i + 1) % line.size());
         double vx = b.x - a.x;
         double vy = b.y - a.y;
         double l2 = vx * vx + vy * vy;
         double t = l2 < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * vx + (p.y - a.y) * vy) / l2));
         if (Fast.hypot(p.x - a.x - t * vx, p.y - a.y - t * vy) <= eps) {
            return true;
         }
      }

      return false;
   }

   public double radius() {
      double radius = 0.0;
      for (Point v : this.shape) {
         radius = Math.max(radius, v.length());
      }

      return radius;
   }

   public boolean bordersBy(Patch p, Point v0, Point v1) {
      int index = this.patches.contains(p) ? this.shape.findEdge(v0, v1) : this.shape.findEdge(v1, v0);
      return index != -1 && this.segments.get(index);
   }

   public boolean borders(Patch p) {
      boolean withinWalls = this.patches.contains(p);
      int length = this.shape.size();
      for (int i = 0; i < length; i++) {
         if (this.segments.get(i)) {
            Point v0 = this.shape.get(i);
            Point v1 = this.shape.get((i + 1) % length);
            int index = withinWalls ? p.shape.findEdge(v0, v1) : p.shape.findEdge(v1, v0);
            if (index != -1) {
               return true;
            }
         }
      }

      return false;
   }

   public List<Patch> patches() {
      return this.patches;
   }

   /** S2: the built line (or the shape, when not settled) and the flags of its sections. */
   public List<Point> line() {
      return this.built != null ? this.built : this.shape;
   }

   public List<Boolean> lineSections() {
      return this.builtSections != null ? this.builtSections : this.segments;
   }

   /** S2: where a corner of the shape stands once built. */
   public Point builtPosition(Point v) {
      return this.builtAt.getOrDefault(v, v);
   }

   /**
    * S2: the built line: the shape walked in steps of about a unit. A point in the water moves straight inland (at
    * right angles to the wall, into the walled area) to the first dry ground within MAX_SETTLE: the bank, the shore.
    * Where that is too far (the wall crosses a river or an inlet) or a stretch would still cross water, the wall is
    * left open there and ends on each bank in a tower (bankTowers). Corners left in the open water are drowned.
    */
   public void settle(java.util.function.Predicate<Point> dry) {
      this.settle(dry, null);
   }

   /**
    * S2: as {@link #settle(java.util.function.Predicate)}; and where the wall is left open across water that is not a
    * river (`river` says which is), across a bay or an inlet of the sea or a lake, it follows the shore round the
    * water instead (user, 2026-10-13: walls along the shore), unless that is more than five times as long as the
    * gap (or 250 units: a town round both sides of a lake stays open there). Rivers through the town stay open
    * between their bank towers.
    */
   public void settle(java.util.function.Predicate<Point> dry, java.util.function.Predicate<Point> river) {
      this.built = null;
      this.builtSections = null;
      this.builtAt.clear();
      this.bankTowers.clear();
      this.drowned.clear();
      List<Point> line = new ArrayList<>();
      List<Boolean> planned = new ArrayList<>();
      List<Boolean> ok = new ArrayList<>();
      int[] corner = new int[this.shape.size()];
      boolean changed = false;
      int len = this.shape.size();
      // Inland is the side of each edge the walled area is on: the left going round counter-clockwise.
      double side = this.shape.square() > 0.0 ? 1.0 : -1.0;
      for (int i = 0; i < len; i++) {
         Point a = this.shape.get(i);
         Point b = this.shape.get((i + 1) % len);
         double d = Math.max(1e-9, Point.distance(a, b));
         double nx = -(b.y - a.y) / d * side;
         double ny = (b.x - a.x) / d * side;

         int n = Math.max(1, (int)Math.ceil(d));
         corner[i] = line.size();
         for (int k = 0; k < n; k++) {
            Point p = new Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n);
            Point q = p;
            if (!dry.test(p)) {
               q = null;
               for (double step = 0.25; step <= MAX_SETTLE; step += 0.25) {
                  Point c = new Point(p.x + nx * step, p.y + ny * step);
                  if (dry.test(c)) {
                     q = c;
                     break;
                  }
               }
            }

            changed |= q != p;
            line.add(q != null ? q : p);
            ok.add(q != null);
            planned.add(this.segments.get(i));
            if (k == 0 && q != null && q != p) {
               this.builtAt.put(a, q);
            }
         }
      }

      // A section is built if planned, both ends stand on dry ground and nothing between them is water.
      int m = line.size();
      List<Boolean> sections = new ArrayList<>();
      boolean[] open = new boolean[m];
      for (int j = 0; j < m; j++) {
         Point u = line.get(j);
         Point v = line.get((j + 1) % m);
         boolean across = ok.get(j) && ok.get((j + 1) % m);
         for (int t = 1; t < 5 && across; t++) {
            across = dry.test(new Point(u.x + (v.x - u.x) * t / 5.0, u.y + (v.y - u.y) * t / 5.0));
         }

         open[j] = planned.get(j) && !across;
         changed |= open[j];
         sections.add(planned.get(j) && across);
      }

      if (!changed) {
         this.builtAt.clear();
         return;
      }

      // Towers where the wall stops at the water's edge.
      for (int j = 0; j < m; j++) {
         int prev = (j + m - 1) % m;
         if (open[j] && sections.get(prev)) {
            this.bankTowers.add(line.get(j));
         }

         if (open[j] && sections.get((j + 1) % m)) {
            this.bankTowers.add(line.get((j + 1) % m));
         }
      }

      for (int i = 0; i < len; i++) {
         int j = corner[i];
         if (!ok.get(j) || open[j] && open[(j + m - 1) % m]) {
            this.drowned.add(this.shape.get(i));
         }
      }

      if (river != null) {
         this.followShores(line, sections, open, ok, dry, river);
      }

      this.built = line;
      this.builtSections = sections;
   }

   /** S2: open stretches across a bay or an inlet replaced by the shortest dry path round the water. */
   private void followShores(List<Point> line, List<Boolean> sections, boolean[] open, List<Boolean> ok, java.util.function.Predicate<Point> dry,
      java.util.function.Predicate<Point> river) {
      int m = line.size();
      if (open[0] && open[m - 1]) {
         return; // a run round the start of the line: left as it is (rare)
      }

      List<Point> out = new ArrayList<>();
      List<Boolean> flags = new ArrayList<>();
      int j = 0;
      while (j < m) {
         if (!open[j]) {
            out.add(line.get(j));
            flags.add(sections.get(j));
            j++;
            continue;
         }

         int k = j;
         while (k + 1 < m && open[k + 1]) {
            k++;
         }

         Point a = line.get(j);
         Point b = line.get((k + 1) % m);
         boolean followable = ok.get(j) && ok.get((k + 1) % m);
         for (int t = j + 1; t <= k && followable; t++) {
            followable = !river.test(line.get(t)) || dry.test(line.get(t));
         }

         for (int t = 1; t < 8 && followable; t++) {
            Point c = new Point(a.x + (b.x - a.x) * t / 8.0, a.y + (b.y - a.y) * t / 8.0);
            followable = dry.test(c) || !river.test(c);
         }

         List<Point> path = followable ? shorePath(a, b, dry) : null;
         if (path == null) {
            for (int t = j; t <= k; t++) {
               out.add(line.get(t));
               flags.add(sections.get(t));
            }
         } else {
            // The wall built along the path: no towers at the water's edge any more.
            this.bankTowers.remove(a);
            this.bankTowers.remove(b);
            out.add(a);
            flags.add(true);
            for (Point p : path) {
               out.add(p);
               flags.add(true);
            }
         }

         j = k + 1;
      }

      line.clear();
      line.addAll(out);
      sections.clear();
      sections.addAll(flags);
   }

   /**
    * S2: the shortest dry path from a to b (A* on a half-unit grid, eight ways), its inner points every unit or so;
    * null if there is none within five times the gap (and 250 units).
    */
   private static List<Point> shorePath(Point a, Point b, java.util.function.Predicate<Point> dry) {
      double gap = Point.distance(a, b);
      double limit = Math.min(250.0, 5.0 * gap + 10.0);
      double margin = Math.min(120.0, gap * 2.0 + 10.0);
      double g = 0.5;
      double x0 = Math.min(a.x, b.x) - margin;
      double y0 = Math.min(a.y, b.y) - margin;
      int w = (int)Math.ceil((Math.abs(b.x - a.x) + 2 * margin) / g) + 1;
      int h = (int)Math.ceil((Math.abs(b.y - a.y) + 2 * margin) / g) + 1;
      int start = (int)Math.round((a.x - x0) / g) * h + (int)Math.round((a.y - y0) / g);
      int goal = (int)Math.round((b.x - x0) / g) * h + (int)Math.round((b.y - y0) / g);
      double[] cost = new double[w * h];
      java.util.Arrays.fill(cost, Double.MAX_VALUE);
      int[] from = new int[w * h];
      byte[] state = new byte[w * h]; // 0 unknown, 1 dry, 2 wet
      java.util.PriorityQueue<double[]> queue = new java.util.PriorityQueue<>(java.util.Comparator.comparingDouble(e -> e[0]));
      cost[start] = 0.0;
      from[start] = -1;
      queue.add(new double[]{gap, start});
      int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
      while (!queue.isEmpty()) {
         double[] e = queue.poll();
         int c = (int)e[1];
         if (c == goal) {
            break;
         }

         if (e[0] - heuristic(c, h, x0, y0, g, b) > cost[c] + 1e-9) {
            continue;
         }

         int ci = c / h;
         int cj = c % h;
         for (int[] d : dirs) {
            int ni = ci + d[0];
            int nj = cj + d[1];
            if (ni < 0 || nj < 0 || ni >= w || nj >= h) {
               continue;
            }

            int n = ni * h + nj;
            if (state[n] == 0) {
               state[n] = (byte)(n == goal || dry.test(new Point(x0 + ni * g, y0 + nj * g)) ? 1 : 2);
            }

            if (state[n] == 2) {
               continue;
            }

            double nc = cost[c] + (d[0] != 0 && d[1] != 0 ? Math.sqrt(2.0) : 1.0) * g;
            if (nc < cost[n] && nc <= limit) {
               cost[n] = nc;
               from[n] = c;
               queue.add(new double[]{nc + heuristic(n, h, x0, y0, g, b), n});
            }
         }
      }

      if (cost[goal] == Double.MAX_VALUE) {
         return null;
      }

      List<Point> cells = new ArrayList<>();
      for (int c = from[goal]; c >= 0 && c != start; c = from[c]) {
         cells.add(0, new Point(x0 + (c / h) * g, y0 + (c % h) * g));
      }

      // Every other grid point: about a unit apart, like the rest of the built line.
      List<Point> path = new ArrayList<>();
      for (int i = 1; i < cells.size(); i += 2) {
         path.add(cells.get(i));
      }

      return path;
   }

   private static double heuristic(int c, int h, double x0, double y0, double g, Point b) {
      return Fast.hypot(x0 + (c / h) * g - b.x, y0 + (c % h) * g - b.y);
   }

   /**
    * S2: the wall made straight along the world's axes at each gate (user, 2026-10-13: "try to avoid gates diagonally";
    * a gate's door and leaf are only built square to the world): see {@link #straighten}. Towers on the stretches it
    * replaces are not built.
    */
   public void squareGates(java.util.function.Predicate<Point> dry, double reach) {
      List<Point> line = new ArrayList<>(this.line());
      List<Boolean> sections = new ArrayList<>(this.lineSections());
      boolean changed = false;
      for (Point gate : this.gates) {
         if (this.drowned(gate)) {
            continue;
         }

         Point g = this.builtPosition(gate);
         int i = -1;
         for (int k = 0; k < line.size(); k++) {
            if (line.get(k) == g || Point.distance(line.get(k), g) < 1e-6) {
               i = k;
            }
         }

         List<Point> others = new ArrayList<>();
         for (Point other : this.gates) {
            if (other != gate && !this.drowned(other)) {
               others.add(this.builtPosition(other));
            }
         }

         java.util.Set<Point> gone = new java.util.HashSet<>();
         if (i >= 0 && straighten(line, sections, i, reach, dry, others, gone)) {
            changed = true;
            for (Point t : this.towers) {
               if (gone.contains(this.builtPosition(t))) {
                  this.drowned.add(t);
               }
            }
         }
      }

      if (changed) {
         this.built = line;
         this.builtSections = sections;
      }
   }

   /**
    * S2: a closed line made straight along the world's axes through its vertex i: the line within `reach` of it either
    * way becomes one straight piece through it, along the axis nearer the line's direction there, if every piece of
    * that stretch is built (`sections`, changed in step), the new pieces stay `dry`, cross no other piece and come no
    * nearer than twice `reach` to the points in `keepClear`. The vertices it replaces go into `gone`. Whether it did.
    */
   public static boolean straighten(List<Point> line, List<Boolean> sections, int i, double reach, java.util.function.Predicate<Point> dry,
      List<Point> keepClear, java.util.Set<Point> gone) {
      int m = line.size();
      if (m < 6) {
         return false;
      }

      Point g = line.get(i);
      // The stretch within reach each way: the last vertex inside it.
      int lo = i;
      double back = 0.0;
      while (true) {
         int prev = (lo + m - 1) % m;
         double d = Point.distance(line.get(lo), line.get(prev));
         if (prev == i || back + d > reach) {
            break;
         }

         back += d;
         lo = prev;
      }

      int hi = i;
      double fore = 0.0;
      while (true) {
         int next = (hi + 1) % m;
         double d = Point.distance(line.get(hi), line.get(next));
         if (next == i || next == lo || fore + d > reach) {
            break;
         }

         fore += d;
         hi = next;
      }

      int before = (lo + m - 1) % m;
      int after = (hi + 1) % m;
      if (before == after || before == hi || after == lo) {
         return false;
      }

      // The line's way there, from the point `reach` before the vertex to the one after, and the nearer axis.
      Point pb = along(line, before, lo, reach - back);
      Point pa = along(line, after, hi, reach - fore);
      double dx = pa.x - pb.x;
      double dz = pa.y - pb.y;
      double len = Fast.hypot(dx, dz);
      if (len < 1e-6) {
         return false;
      }

      double ux = Math.abs(dx) >= Math.abs(dz) ? Math.signum(dx) : 0.0;
      double uz = Math.abs(dx) >= Math.abs(dz) ? 0.0 : Math.signum(dz);
      if (Math.abs(dx * ux + dz * uz) / len > Math.cos(Math.toRadians(2.0))) {
         return false; // square already
      }

      Point a = new Point(g.x - ux * reach, g.y - uz * reach);
      Point b = new Point(g.x + ux * reach, g.y + uz * reach);
      boolean ok = sections.get(before) && sections.get(hi);
      for (int k = lo; ok && k != hi; k = (k + 1) % m) {
         ok = sections.get(k);
      }

      for (Point o : keepClear) {
         ok &= Point.distance(o, g) > reach * 2.0;
      }

      Point[] path = {line.get(before), a, g, b, line.get(after)};
      for (int k = 0; ok && k < path.length - 1; k++) {
         for (int t = 0; ok && t <= 8; t++) {
            ok = dry.test(new Point(path[k].x + (path[k + 1].x - path[k].x) * t / 8.0, path[k].y + (path[k + 1].y - path[k].y) * t / 8.0));
         }

         for (int j = after; ok && j != before; j = (j + 1) % m) {
            if (j == after && k == path.length - 2 || (j + 1) % m == before && k == 0) {
               continue;
            }

            ok = !crosses(path[k], path[k + 1], line.get(j), line.get((j + 1) % m));
         }
      }

      if (!ok) {
         return false;
      }

      for (int k = lo; ; k = (k + 1) % m) {
         if (k != i) {
            gone.add(line.get(k));
         }

         if (k == hi) {
            break;
         }
      }

      // The new line: ... before, a, g, b, after ...
      List<Point> out = new ArrayList<>();
      List<Boolean> flags = new ArrayList<>();
      for (int k = after; ; k = (k + 1) % m) {
         out.add(line.get(k));
         flags.add(sections.get(k));
         if (k == before) {
            break;
         }
      }

      out.add(a);
      flags.add(true);
      out.add(g);
      flags.add(true);
      out.add(b);
      flags.add(true);
      line.clear();
      line.addAll(out);
      sections.clear();
      sections.addAll(flags);
      return true;
   }

   /** The point `dist` from line[from] towards line[to] (neighbours on the line). */
   private static Point along(List<Point> line, int from, int to, double dist) {
      Point f = line.get(to);
      Point t = line.get(from);
      double d = Point.distance(f, t);
      double k = d < 1e-9 ? 0.0 : Math.min(1.0, Math.max(0.0, dist / d));
      return new Point(f.x + (t.x - f.x) * k, f.y + (t.y - f.y) * k);
   }

   /** Whether segments ab and cd cross (touching ends do not count). */
   private static boolean crosses(Point a, Point b, Point c, Point d) {
      double d1 = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
      double d2 = (b.x - a.x) * (d.y - a.y) - (b.y - a.y) * (d.x - a.x);
      double d3 = (d.x - c.x) * (a.y - c.y) - (d.y - c.y) * (a.x - c.x);
      double d4 = (d.x - c.x) * (b.y - c.y) - (d.y - c.y) * (b.x - c.x);
      return d1 * d2 < -1e-12 && d3 * d4 < -1e-12;
   }

   /** S2: a corner of the shape (tower, gate) left in the water where the wall is open: not built. */
   public boolean drowned(Point v) {
      return this.drowned.contains(v);
   }
}
