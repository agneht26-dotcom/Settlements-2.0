/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.building;

import com.settlements2.core.watabou.geom.Graph;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The graph of patch corners that streets and roads are routed on (wall and castle corners blocked but at gates).
 *
 * <p>S2, with a site: water patches carry no streets, nothing runs along a river and rivers are crossed only at the
 * bridges, and climbing costs more than walking on the level. Inner wall rings are not blocked like the outer wall:
 * each of their corners is two nodes, one inside the ring and one outside, joined only at gates - so streets can run
 * along a ring on either side (the lanes by the old walls) but cross it only through a gate.
 */
public final class Topology {
   private final Graph graph = new Graph();
   /** A corner's node (for a corner of an inner ring, its innermost side's node). */
   public final Map<Point, Graph.Node> pt2node = new LinkedHashMap<>();
   public final Map<Graph.Node, Point> node2pt = new LinkedHashMap<>();
   private final Set<Point> blocked = new LinkedHashSet<>();
   public final List<Graph.Node> inner = new ArrayList<>();
   public final List<Graph.Node> outer = new ArrayList<>();
   private final Model model;
   private final Map<Point, Double> heights = new HashMap<>();
   /** S2: for a corner on inner rings (not at their gates), the ring indices it is on. */
   private final Map<Point, List<Integer>> ringCorners = new HashMap<>();
   /** S2: the nodes of the last path built, and the links already made cheaper by reuse. */
   private List<Graph.Node> lastPath;
   private final Map<Graph.Node, Set<Graph.Node>> reused = new HashMap<>();
   /** S2: the nodes of each split corner by its side signature. */
   private final Map<Point, Map<Integer, Graph.Node>> sides = new HashMap<>();

   public Topology(Model model) {
      this.model = model;
      // Blocked: the outer wall and the castle, except at the gates.
      if (model.citadel != null) {
         this.blocked.addAll(model.citadel.shape);
      }

      if (model.wall != null) {
         this.blocked.addAll(model.wall.shape);
      }

      // S2: river corners, but at the bridges.
      for (Point v : model.riverVertices) {
         if (!model.bridgeCorners.contains(v)) {
            this.blocked.add(v);
         }
      }

      this.blocked.removeAll(model.gates);
      for (int k = 0; k < model.rings.size(); k++) {
         CurtainWall ring = model.rings.get(k);
         for (Point v : ring.shape) {
            if (!ring.gates.contains(v)) {
               this.ringCorners.computeIfAbsent(v, x -> new ArrayList<>()).add(k);
            }
         }
      }

      Polygon border = model.border.shape;
      Set<Graph.Node> innerSet = new LinkedHashSet<>();
      Set<Graph.Node> outerSet = new LinkedHashSet<>();
      for (Patch p : model.patches) {
         if (p.water) {
            continue; // S2: no streets on the water (its shore edges belong to the land patches too)
         }

         boolean withinCity = p.withinCity;
         Point v1 = p.shape.last();
         Graph.Node n1 = this.processPoint(v1, p);
         for (int i = 0; i < p.shape.size(); i++) {
            Point v0 = v1;
            v1 = p.shape.get(i);
            Graph.Node n0 = n1;
            n1 = this.processPoint(v1, p);
            if (n0 != null && !border.containsPoint(v0)) {
               (withinCity ? innerSet : outerSet).add(n0);
            }

            if (n1 != null && !border.containsPoint(v1)) {
               (withinCity ? innerSet : outerSet).add(n1);
            }

            if (n0 != null && n1 != null && (!model.riverEdge(v0, v1) || model.bridgeEdge(v0, v1))) {
               n0.link(n1, this.price(v0, v1));
            }
         }
      }

      // S2: a corner shared by the city and the land outside it (not on the wall: round a lake, along a river) is
      // the city's.
      if (model.site != null) {
         outerSet.removeAll(innerSet);
      }

      this.inner.addAll(innerSet);
      this.outer.addAll(outerSet);
   }

   /** The original's price is the length; S2 adds the climb (a steep street costs up to several times as much). */
   private double price(Point a, Point b) {
      double length = Point.distance(a, b);
      if (this.model.site == null) {
         return length;
      }

      double dh = Math.abs(this.height(a) - this.height(b));
      double grade = dh / Math.max(1e-6, length * this.model.site.unit);
      return length * (1.0 + 80.0 * grade * grade);
   }

   private double height(Point p) {
      return this.heights.computeIfAbsent(p, q -> this.model.site.height(q));
   }

   /** The node of corner v as seen from patch p (null where blocked). */
   private Graph.Node processPoint(Point v, Patch p) {
      if (this.blocked.contains(v)) {
         if (!this.pt2node.containsKey(v)) {
            Graph.Node n = this.graph.add();
            this.pt2node.put(v, n);
            this.node2pt.put(n, v);
         }

         return null;
      }

      List<Integer> rings = this.ringCorners.get(v);
      if (rings == null) {
         Graph.Node n = this.pt2node.get(v);
         if (n == null) {
            n = this.graph.add();
            this.pt2node.put(v, n);
            this.node2pt.put(n, v);
         }

         return n;
      }

      // S2: which side of each ring through this corner the patch is on.
      int signature = 0;
      for (int b = 0; b < rings.size(); b++) {
         int k = rings.get(b);
         if (p.ring >= 0 && p.ring <= k) {
            signature |= 1 << b;
         }
      }

      Map<Integer, Graph.Node> bySide = this.sides.computeIfAbsent(v, x -> new HashMap<>());
      Graph.Node n = bySide.get(signature);
      if (n == null) {
         n = this.graph.add();
         bySide.put(signature, n);
         this.node2pt.put(n, v);
         // The innermost side answers for the corner.
         Graph.Node current = this.pt2node.get(v);
         if (current == null || signature > this.signatureOf(v, current)) {
            this.pt2node.put(v, n);
         }
      }

      return n;
   }

   private int signatureOf(Point v, Graph.Node n) {
      for (Map.Entry<Integer, Graph.Node> e : this.sides.getOrDefault(v, Map.of()).entrySet()) {
         if (e.getValue() == n) {
            return e.getKey();
         }
      }

      return -1;
   }

   /** Whether a corner has any street link (S2: water and river corners may have none). */
   public boolean linked(Point v) {
      Graph.Node n = this.pt2node.get(v);
      return n != null && !n.links.isEmpty();
   }

   /** A path of points from one corner to another, avoiding the excluded nodes, or null. */
   public Polygon buildPath(Point from, Point to, List<Graph.Node> exclude) {
      List<Graph.Node> path = this.model.site == null
         ? this.graph.aStar(this.pt2node.get(from), this.pt2node.get(to), exclude)
         : this.graph.dijkstra(this.pt2node.get(from), this.pt2node.get(to), exclude);
      this.lastPath = path;
      if (path == null) {
         return null;
      }

      Polygon out = new Polygon();
      for (Graph.Node n : path) {
         out.add(this.node2pt.get(n));
      }

      return out;
   }

   /** S2: no street through this corner any more (a gate walled up). */
   public void close(Point v) {
      for (Graph.Node n : this.sides.getOrDefault(v, Map.of(0, this.pt2node.getOrDefault(v, new Graph.Node()))).values()) {
         for (Graph.Node other : new ArrayList<>(n.links.keySet())) {
            other.links.remove(n);
         }

         n.links.clear();
      }

      Graph.Node n = this.pt2node.get(v);
      if (n != null) {
         for (Graph.Node other : new ArrayList<>(n.links.keySet())) {
            other.links.remove(n);
         }

         n.links.clear();
      }
   }

   /**
    * S2: the links of the last path made cheaper (once each) by `factor`, so later streets join it and the streets
    * merge into trees as real towns' do.
    */
   public void reuseLast(double factor) {
      if (this.lastPath == null || factor >= 1.0) {
         return;
      }

      for (int i = 1; i < this.lastPath.size(); i++) {
         Graph.Node a = this.lastPath.get(i - 1);
         Graph.Node b = this.lastPath.get(i);
         Double price = a.links.get(b);
         if (price != null && this.reused.computeIfAbsent(a, k -> new java.util.HashSet<>()).add(b)) {
            this.reused.computeIfAbsent(b, k -> new java.util.HashSet<>()).add(a);
            a.links.put(b, price * factor);
            b.links.put(a, price * factor);
         }
      }
   }
}
