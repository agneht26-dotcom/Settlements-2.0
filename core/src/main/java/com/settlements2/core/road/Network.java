/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.triangulate.DelaunayTriangulationBuilder;

/**
 * Which places get a road, and of which class (docs/ROADS.md §2, by tier only until realms come, §11.1), after Galin et
 * al. 2011 and watabou's Perilous Shores: level by level from the top, a greedy t-spanner (t = 2.2) over Delaunay
 * neighbours and the 6 nearest, cheapest first by a terrain cost, so the network is sparse yet has no long detours.
 * Royal highways join the capitals and cities, trade roads add the towns and market towns (the royal roads counted at
 * half price, so they are shared), then each village joins the nearest point of the network by a lane and each hamlet by
 * a track, nearest first, in a T-junction (a new node on the road it meets), with no loops; last each pillagers' site
 * by a rough track of its own (R12, step 8) to the nearest villagers' road, never to another pillagers' track. The edges are straight between their nodes; step 4 routes each over the land.
 * Written for Settlements 2 (TongDaWay's hub lattice is not used, §1).
 */
public final class Network {
   /** The spanner's stretch: an edge is added when the network's way between its ends is dearer than this times it. */
   public static final double T = 2.2;
   /** Candidate neighbours besides Delaunay's. */
   static final int NEAREST = 6;
   /** The terrain is read every this many blocks along an edge for its cost. */
   static final double SAMPLE = 32.0;
   /**
    * Each block of water past a bridge's span (Profile.SPAN) costs this much more: open water is crossed only by a ferry
    * or a causeway (step 6), so the network goes by land wherever a land way is not far longer.
    */
   static final double OPEN_WATER = 30.0;
   /** A junction on a road no nearer its end than this (else the lane meets the end itself). */
   static final double END_GAP = 24.0;

   /** A place on the network: a settlement (its atlas id) or a junction (site -1). */
   public record Node(int id, double x, double z, int site, RoadClass cls) {
   }

   /** A road between two nodes, its class and its terrain cost. */
   public record Edge(int a, int b, RoadClass cls, double cost) {
   }

   /**
    * A settlement to join: its atlas id, centre and the class of road it calls for; `major` a major pillagers' site (a
    * citadel, fortress or war camp: in the pillagers' chain, 1h.36).
    */
   public record Place(int site, double x, double z, RoadClass cls, boolean major) {
      public Place(int site, double x, double z, RoadClass cls) {
         this(site, x, z, cls, false);
      }
   }

   /**
    * A road as it was added, from one place to another (or to a junction or another road's end), of one class: its nodes
    * in order, the junctions that later split it among them. Step 4 routes each road whole (RoadPlan).
    */
   public record Road(RoadClass cls, List<Integer> nodes) {
   }

   public final List<Node> nodes = new ArrayList<>();
   public final List<Edge> edges = new ArrayList<>();
   public final List<Road> roads = new ArrayList<>();
   /** Each edge's road (an index into roads). */
   private final List<Integer> edgeRoad = new ArrayList<>();
   /** For each junction node, the road it splits (the one it lies on). */
   public final java.util.Map<Integer, Integer> on = new java.util.HashMap<>();
   /**
    * A royal or trade place with no road of its level (the only one of them: no spanner): a point of the network for the
    * lanes and tracks to join all the same (a lone town in a small area got none, its villages joined among themselves).
    */
   private final List<Integer> alone = new ArrayList<>();
   private final TerrainSource land;

   private Network(TerrainSource land) {
      this.land = land;
   }

   /** The class of road a settlement's tier calls for: null for the pillagers'. */
   public static RoadClass classOf(Tier tier) {
      if (tier.pillager) {
         return null;
      }

      return switch (tier) {
         case CAPITAL, CITY -> RoadClass.ROYAL;
         case TOWN, MARKET_TOWN -> RoadClass.TRADE;
         case VILLAGE -> RoadClass.LANE;
         default -> RoadClass.TRACK;
      };
   }

   /** The major pillagers' sites, chained by their own tracks (the user's pick for 1h.36, "Citadel, fortress, war camp"). */
   static final Set<com.settlements2.core.city.archetype.Tier> MAJOR = Set.of(com.settlements2.core.city.archetype.Tier.CITADEL,
      com.settlements2.core.city.archetype.Tier.FORTRESS, com.settlements2.core.city.archetype.Tier.WAR_CAMP);

   /** The settlements of an atlas as places to join: the villagers' by their tier, the pillagers' by a rough track. */
   public static List<Place> places(com.settlements2.core.world.Atlas atlas) {
      return places(atlas, RoadOptions.world());
   }

   /** As above, only the kinds of settlement the settings join (1h.10). */
   public static List<Place> places(com.settlements2.core.world.Atlas atlas, RoadOptions opts) {
      List<Place> out = new ArrayList<>();
      for (com.settlements2.core.world.Atlas.Site s : atlas.sites) {
         RoadClass c = s.tier().pillager ? RoadClass.PILLAGER : classOf(s.tier());
         if (c != null && opts.joins(s.tier())) {
            out.add(new Place(s.id(), s.x(), s.z(), c, MAJOR.contains(s.tier())));
         }
      }

      return out;
   }

   /** The network joining the places over the land. */
   public static Network plan(List<Place> places, TerrainSource land) {
      Network n = new Network(land);
      List<Integer> royal = new ArrayList<>();
      List<Integer> trade = new ArrayList<>();
      List<Integer> lanes = new ArrayList<>();
      List<Integer> tracks = new ArrayList<>();
      List<Integer> pillagers = new ArrayList<>();
      List<Integer> majors = new ArrayList<>();
      for (Place p : places) {
         int id = n.nodes.size();
         n.nodes.add(new Node(id, p.x(), p.z(), p.site(), p.cls()));
         if (p.cls() == RoadClass.PILLAGER && p.major()) {
            majors.add(id);
         }

         (switch (p.cls()) {
            case ROYAL -> royal;
            case TRADE -> trade;
            case LANE -> lanes;
            case TRACK -> tracks;
            case PILLAGER -> pillagers;
         }).add(id);
      }

      n.spanner(royal, RoadClass.ROYAL);
      List<Integer> upToTrade = new ArrayList<>(royal);
      upToTrade.addAll(trade);
      n.spanner(upToTrade, RoadClass.TRADE);
      if (upToTrade.size() == 1) {
         n.alone.add(upToTrade.get(0));
      }

      n.branches(lanes, RoadClass.LANE);
      n.branches(tracks, RoadClass.TRACK);
      n.branches(pillagers, RoadClass.PILLAGER);
      n.chain(majors);
      return n;
   }

   /**
    * The longest a pillagers' road may be, straight from end to end (1m.36, the user's "pillager roads should only be 500
    * blocks or less in strength [length], they should only connect to nearby pillager settlements if they are within 500 blocks",
    * docs/picks/pillager-roads-500-2026-11-19.json): a site's track to the villagers' roads only to one that near, and the
    * major sites' chain links only between sites that near.
    */
   public static final double PILLAGER_MAX = 500.0;

   /**
    * The 36th list's 1h.36 (the user's picks "all mojor ones in a chain" and "Citadel, fortress, war camp"): the major
    * pillagers' sites joined into one chain of their own rough tracks, besides each one's own track to the villagers'
    * roads (outposts, scout camps and hideouts keep only theirs): the shortest links first (straight), each site linked
    * to two others at most and never in a loop, until one chain runs through them all (greedy, as for a travelling
    * salesman's path); since 1m.36 only links of PILLAGER_MAX or less, so a few short chains.
    */
   private void chain(List<Integer> ids) {
      int n = ids.size();
      List<int[]> pairs = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         for (int j = i + 1; j < n; j++) {
            pairs.add(new int[]{i, j});
         }
      }

      pairs.sort(java.util.Comparator.comparingDouble((int[] p) -> this.length(ids.get(p[0]), ids.get(p[1]))).thenComparingInt(p -> p[0]).thenComparingInt(p -> p[1]));
      int[] degree = new int[n];
      int[] parent = new int[n];
      for (int i = 0; i < n; i++) {
         parent[i] = i;
      }

      int links = 0;
      for (int[] p : pairs) {
         // (Only sites within PILLAGER_MAX of each other, 1m.36; the pairs come shortest first.)
         if (links == n - 1 || this.length(ids.get(p[0]), ids.get(p[1])) > PILLAGER_MAX) {
            break;
         }

         int ra = find(parent, p[0]);
         int rb = find(parent, p[1]);
         if (degree[p[0]] < 2 && degree[p[1]] < 2 && ra != rb) {
            parent[ra] = rb;
            degree[p[0]]++;
            degree[p[1]]++;
            int a = ids.get(p[0]);
            int b = ids.get(p[1]);
            this.road(new Edge(a, b, RoadClass.PILLAGER, this.cost(a, b, RoadClass.PILLAGER)));
            links++;
         }
      }
   }

   /** The straight length between two nodes. */
   private double length(int a, int b) {
      Node p = this.nodes.get(a);
      Node q = this.nodes.get(b);
      return Fast.hypot(p.x() - q.x(), p.z() - q.z());
   }

   /** The terrain cost of a straight road between two points (Route's grade cost, read every SAMPLE blocks). */
   double cost(double ax, double az, double bx, double bz, RoadClass cls) {
      double len = Fast.hypot(bx - ax, bz - az);
      int k = Math.max(1, (int)Math.ceil(len / SAMPLE));
      double sub = len / k;
      double total = 0.0;
      double before = this.land.height(ax, az);
      boolean wasWet = this.land.water(ax, az);
      double run = 0.0;
      for (int i = 1; i <= k; i++) {
         double x = ax + (bx - ax) * i / k;
         double z = az + (bz - az) * i / k;
         double here = this.land.height(x, z);
         boolean wet = this.land.water(x, z);
         run = wet ? run + sub : 0.0;
         if (wet || wasWet) {
            total += sub * (1.0 + Route.WATER) + (wet && !wasWet ? Route.WATER_ONCE : 0.0) + (run > Profile.SPAN ? sub * OPEN_WATER : 0.0);
         } else {
            // (Over SAMPLE blocks the land's ups and downs are smoothed out: a road winds over them, so the grade here is
            // the trend, capped as Route's steep penalty would be by the winding it causes.)
            double g = Math.min(3.0, Math.abs(here - before) / sub / cls.maxGrade);
            total += sub * (1.0 + 6.0 * g * g);
         }

         before = here;
         wasWet = wet;
      }

      return total;
   }

   private double cost(int a, int b, RoadClass cls) {
      Node p = this.nodes.get(a);
      Node q = this.nodes.get(b);
      return this.cost(p.x(), p.z(), q.x(), q.z(), cls);
   }

   /** The greedy t-spanner over these nodes: candidates cheapest first, each added if the network's way is over T times it. */
   private void spanner(List<Integer> ids, RoadClass cls) {
      if (ids.size() < 2) {
         return;
      }

      record Candidate(int a, int b, double cost) {
      }

      List<Candidate> candidates = new ArrayList<>();
      for (long pair : this.neighbours(ids)) {
         int a = (int)(pair >> 32);
         int b = (int)pair;
         candidates.add(new Candidate(a, b, this.cost(a, b, cls)));
      }

      candidates.sort(Comparator.comparingDouble(Candidate::cost));
      for (Candidate c : candidates) {
         if (this.way(c.a(), c.b(), c.cost() * T, cls) > c.cost() * T) {
            this.road(new Edge(c.a(), c.b(), cls, c.cost()));
         }
      }
   }

   /** Delaunay neighbours and the NEAREST nearest of each, as pairs (smaller id << 32 | larger). */
   private Set<Long> neighbours(List<Integer> ids) {
      Set<Long> pairs = new HashSet<>();
      if (ids.size() >= 3) {
         GeometryFactory f = new GeometryFactory();
         Coordinate[] cs = new Coordinate[ids.size()];
         java.util.Map<Coordinate, Integer> back = new java.util.HashMap<>();
         for (int i = 0; i < ids.size(); i++) {
            Node p = this.nodes.get(ids.get(i));
            cs[i] = new Coordinate(p.x(), p.z());
            back.put(new Coordinate(p.x(), p.z()), ids.get(i));
         }

         DelaunayTriangulationBuilder d = new DelaunayTriangulationBuilder();
         d.setSites(f.createMultiPointFromCoords(cs));
         Geometry lines = d.getEdges(f);
         for (int g = 0; g < lines.getNumGeometries(); g++) {
            Coordinate[] e = lines.getGeometryN(g).getCoordinates();
            Integer a = back.get(new Coordinate(e[0].x, e[0].y));
            Integer b = back.get(new Coordinate(e[1].x, e[1].y));
            if (a != null && b != null && !a.equals(b)) {
               pairs.add(pair(a, b));
            }
         }
      }

      for (int a : ids) {
         Node p = this.nodes.get(a);
         Integer[] near = ids.stream().filter(b -> b != a).toArray(Integer[]::new);
         Arrays.sort(near, Comparator.comparingDouble(b -> Fast.hypot(this.nodes.get(b).x() - p.x(), this.nodes.get(b).z() - p.z())));
         for (int k = 0; k < Math.min(NEAREST, near.length); k++) {
            pairs.add(pair(a, near[k]));
         }
      }

      return pairs;
   }

   private static long pair(int a, int b) {
      return (long)Math.min(a, b) << 32 | Math.max(a, b);
   }

   /**
    * The cheapest way between two nodes over the edges so far for a road of class cls (Dijkstra, given up past `limit`:
    * infinity then).
    */
   double way(int from, int to, double limit, RoadClass cls) {
      int n = this.nodes.size();
      List<List<int[]>> adj = this.adjacency();
      double[] dist = new double[n];
      Arrays.fill(dist, Double.POSITIVE_INFINITY);
      dist[from] = 0.0;
      PriorityQueue<double[]> open = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
      open.add(new double[]{0.0, from});
      while (!open.isEmpty()) {
         double[] top = open.poll();
         int u = (int)top[1];
         if (top[0] > dist[u]) {
            continue;
         }

         if (u == to) {
            return dist[u];
         }

         if (top[0] > limit) {
            break;
         }

         for (int[] e : adj.get(u)) {
            Edge edge = this.edges.get(e[1]);
            // (A road of a higher class counts at half price: a trade road takes the royal road where it can.)
            double c = edge.cls().ordinal() < cls.ordinal() ? edge.cost() * 0.5 : edge.cost();
            if (dist[u] + c < dist[e[0]]) {
               dist[e[0]] = dist[u] + c;
               open.add(new double[]{dist[e[0]], e[0]});
            }
         }
      }

      return Double.POSITIVE_INFINITY;
   }

   /** Each node's edges as {other node, edge index}. */
   List<List<int[]>> adjacency() {
      List<List<int[]>> adj = new ArrayList<>();
      for (int i = 0; i < this.nodes.size(); i++) {
         adj.add(new ArrayList<>());
      }

      for (int i = 0; i < this.edges.size(); i++) {
         Edge e = this.edges.get(i);
         adj.get(e.a()).add(new int[]{e.b(), i});
         adj.get(e.b()).add(new int[]{e.a(), i});
      }

      return adj;
   }

   /**
    * Each of these places joins the network by its own road to the nearest point of it, nearest first (so a far one may
    * join a nearer one's lane): a T-junction where that point is along a road (the road split there), its end otherwise.
    * With no network yet, the first joins the nearest of the others.
    */
   private void branches(List<Integer> ids, RoadClass cls) {
      List<Integer> left = new ArrayList<>(ids);
      while (!left.isEmpty()) {
         int pick = -1;
         double[] best = null;
         for (int k = 0; k < left.size(); k++) {
            double[] at = this.nearestPoint(left.get(k));
            if (at != null && (best == null || at[0] < best[0])) {
               best = at;
               pick = k;
            }
         }

         // (A pillagers' track only to a road within PILLAGER_MAX, 1m.36: the rest, all further, get none.)
         if (cls == RoadClass.PILLAGER && best != null && best[0] > PILLAGER_MAX) {
            return;
         }

         if (pick < 0) {
            // (No road at all yet, nor a royal or trade place: the two nearest of these joined first; pillagers' sites
            // are never joined to each other.)
            if (left.size() < 2 || cls == RoadClass.PILLAGER) {
               return;
            }

            int ka = 0;
            int kb = 1;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < left.size(); i++) {
               for (int j = i + 1; j < left.size(); j++) {
                  Node p = this.nodes.get(left.get(i));
                  Node q = this.nodes.get(left.get(j));
                  double d = Fast.hypot(p.x() - q.x(), p.z() - q.z());
                  if (d < bd) {
                     bd = d;
                     ka = i;
                     kb = j;
                  }
               }
            }

            int a = left.get(ka);
            int b = left.get(kb);
            this.road(new Edge(a, b, cls, this.cost(a, b, cls)));
            // (Both joined by it: the second given no road of its own as well, which would make a loop.)
            left.remove(kb);
            left.remove(ka);
            continue;
         }

         int id = left.remove(pick);
         int to = this.junction(best);
         this.road(new Edge(id, to, cls, this.cost(id, to, cls)));
      }
   }

   /** {distance, x, z, edge index (or -1 at a node), node at an end (or -1)}: the nearest point of the network to a node. */
   private double[] nearestPoint(int id) {
      Node p = this.nodes.get(id);
      double[] best = null;
      for (int i = 0; i < this.edges.size(); i++) {
         Edge e = this.edges.get(i);
         if (e.a() == id || e.b() == id || e.cls() == RoadClass.PILLAGER) {
            continue;
         }

         Node a = this.nodes.get(e.a());
         Node b = this.nodes.get(e.b());
         double dx = b.x() - a.x();
         double dz = b.z() - a.z();
         double l2 = dx * dx + dz * dz;
         double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x() - a.x()) * dx + (p.z() - a.z()) * dz) / l2));
         double len = Math.sqrt(l2);
         // (Near an end the lane meets the end itself: no junction squeezed beside a settlement or another junction.)
         int end = -1;
         if (t * len < END_GAP) {
            t = 0.0;
            end = e.a();
         } else if ((1.0 - t) * len < END_GAP) {
            t = 1.0;
            end = e.b();
         }

         double x = a.x() + dx * t;
         double z = a.z() + dz * t;
         double d = Fast.hypot(x - p.x(), z - p.z());
         if (best == null || d < best[0]) {
            best = new double[]{d, x, z, end >= 0 ? -1 : i, end};
         }
      }

      // (A lone royal or trade place is on the network with no road yet.)
      for (int a : this.alone) {
         Node q = this.nodes.get(a);
         double d = Fast.hypot(q.x() - p.x(), q.z() - p.z());
         if (a != id && (best == null || d < best[0])) {
            best = new double[]{d, q.x(), q.z(), -1, a};
         }
      }

      return best;
   }

   /** The node at a nearest point: the end node itself, or a new junction splitting the edge there. */
   private int junction(double[] at) {
      if (at[3] < 0) {
         return (int)at[4];
      }

      Edge e = this.edges.get((int)at[3]);
      int id = this.nodes.size();
      this.nodes.add(new Node(id, at[1], at[2], -1, e.cls()));
      this.edges.set((int)at[3], new Edge(e.a(), id, e.cls(), this.cost(e.a(), id, e.cls())));
      this.edges.add(new Edge(id, e.b(), e.cls(), this.cost(id, e.b(), e.cls())));
      // (The junction goes into its road's nodes between the two it splits.)
      int r = this.edgeRoad.get((int)at[3]);
      this.edgeRoad.add(r);
      this.on.put(id, r);
      List<Integer> chain = this.roads.get(r).nodes();
      for (int k = 0; k + 1 < chain.size(); k++) {
         int u = chain.get(k);
         int v = chain.get(k + 1);
         if (u == e.a() && v == e.b() || u == e.b() && v == e.a()) {
            chain.add(k + 1, id);
            break;
         }
      }

      return id;
   }

   /** A new road of one edge. */
   private void road(Edge e) {
      this.edgeRoad.add(this.roads.size());
      this.roads.add(new Road(e.cls(), new ArrayList<>(List.of(e.a(), e.b()))));
      this.edges.add(e);
   }

   /** The number of separate pieces of the network (1: every node joined). */
   public int pieces() {
      int[] parent = new int[this.nodes.size()];
      for (int i = 0; i < parent.length; i++) {
         parent[i] = i;
      }

      for (Edge e : this.edges) {
         parent[find(parent, e.a())] = find(parent, e.b());
      }

      Set<Integer> roots = new HashSet<>();
      for (int i = 0; i < parent.length; i++) {
         roots.add(find(parent, i));
      }

      return roots.size();
   }

   private static int find(int[] parent, int i) {
      while (parent[i] != i) {
         parent[i] = parent[parent[i]];
         i = parent[i];
      }

      return i;
   }
}
