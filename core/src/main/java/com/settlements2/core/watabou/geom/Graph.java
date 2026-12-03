/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.geom;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A weighted graph and its path search (the original's "aStar": a first-in-first-out relaxation search). */
public final class Graph {
   public final List<Node> nodes = new ArrayList<>();

   public Node add() {
      Node node = new Node();
      this.nodes.add(node);
      return node;
   }

   public void remove(Node node) {
      node.unlinkAll();
      this.nodes.remove(node);
   }

   /** A path from start to goal (goal first, start last) avoiding the excluded nodes, or null. */
   public List<Node> aStar(Node start, Node goal, List<Node> exclude) {
      Set<Node> closedSet = exclude != null ? new HashSet<>(exclude) : new HashSet<>();
      List<Node> openSet = new ArrayList<>();
      openSet.add(start);
      Set<Node> inOpen = new HashSet<>(openSet);
      Map<Node, Node> cameFrom = new HashMap<>();
      Map<Node, Double> gScore = new HashMap<>();
      gScore.put(start, 0.0);
      int head = 0;
      while (head < openSet.size()) {
         Node current = openSet.get(head++);
         inOpen.remove(current);
         if (current == goal) {
            return this.buildPath(cameFrom, current);
         }

         closedSet.add(current);
         double curScore = gScore.get(current);
         for (Map.Entry<Node, Double> link : current.links.entrySet()) {
            Node neighbour = link.getKey();
            if (closedSet.contains(neighbour)) {
               continue;
            }

            double score = curScore + link.getValue();
            if (!inOpen.contains(neighbour)) {
               openSet.add(neighbour);
               inOpen.add(neighbour);
            } else if (score >= gScore.get(neighbour)) {
               continue;
            }

            cameFrom.put(neighbour, current);
            gScore.put(neighbour, score);
         }
      }

      return null;
   }

   /**
    * S2: the cheapest path (a true shortest path, where the original's search takes the first it finds), goal first
    * as aStar returns it.
    */
   public List<Node> dijkstra(Node start, Node goal, List<Node> exclude) {
      Set<Node> closed = exclude != null ? new HashSet<>(exclude) : new HashSet<>();
      closed.remove(start);
      closed.remove(goal);
      Map<Node, Double> dist = new HashMap<>();
      Map<Node, Node> cameFrom = new HashMap<>();
      java.util.PriorityQueue<Object[]> queue = new java.util.PriorityQueue<>((x, y) -> Double.compare((Double)x[1], (Double)y[1]));
      dist.put(start, 0.0);
      queue.add(new Object[]{start, 0.0});
      Set<Node> done = new HashSet<>();
      while (!queue.isEmpty()) {
         Object[] top = queue.poll();
         Node current = (Node)top[0];
         if (!done.add(current)) {
            continue;
         }

         if (current == goal) {
            return this.buildPath(cameFrom, current);
         }

         double d = (Double)top[1];
         for (Map.Entry<Node, Double> link : current.links.entrySet()) {
            Node next = link.getKey();
            if (closed.contains(next) || done.contains(next)) {
               continue;
            }

            double nd = d + link.getValue();
            if (nd < dist.getOrDefault(next, Double.POSITIVE_INFINITY)) {
               dist.put(next, nd);
               cameFrom.put(next, current);
               queue.add(new Object[]{next, nd});
            }
         }
      }

      return null;
   }

   private List<Node> buildPath(Map<Node, Node> cameFrom, Node current) {
      List<Node> path = new ArrayList<>();
      path.add(current);
      while (cameFrom.containsKey(current)) {
         current = cameFrom.get(current);
         path.add(current);
      }

      return path;
   }

   public static final class Node {
      /** Linked nodes and the price of each link (insertion order kept, so searches are deterministic). */
      public final Map<Node, Double> links = new LinkedHashMap<>();

      public void link(Node node, double price) {
         this.links.put(node, price);
         node.links.put(this, price);
      }

      public void unlink(Node node) {
         this.links.remove(node);
         node.links.remove(this);
      }

      public void unlinkAll() {
         for (Node node : new ArrayList<>(this.links.keySet())) {
            this.unlink(node);
         }
      }
   }
}
