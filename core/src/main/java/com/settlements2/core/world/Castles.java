/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;

/**
 * The castles inside the castle wards (the user's picks of 2026-10-18, docs/MANSIONS-CASTLES.md): ranges built against
 * the castle's own walls round its courtyard, along each wall's side at its own angle (CK-3; the user: "i dont want
 * castles to be all made of square or grid shaped"), holding the great hall (CK-5), the lord's chamber, a kitchen, a
 * chapel, stables, a smithy, barracks and stores (CK-6); in the court a tower keep, square and turned to face the gate
 * or round, with a forebuilding to its door a storey up (CK-1), or a tall round Bergfried (CK-2); a well. A capital's
 * hall is its palace, higher, with tall windows (CK-7). Worked out from the plan alone (every chunk agrees); the blocks
 * of each room and of the keep are made whole on the plan's ground and laid by `ChunkLayout.castles` where they fall in
 * its chunk.
 */
final class Castles {
   static final int HALL = 0;
   static final int KITCHEN = 1;
   static final int LORD = 2;
   static final int CHAPEL = 3;
   static final int STABLES = 4;
   static final int SMITHY = 5;
   static final int BARRACKS = 6;
   static final int STORE = 7;
   /** The garrison's own (step F): an armoury, and the guardrooms by the gate. */
   static final int ARMOURY = 8;
   static final int GUARDROOM = 9;
   /** A capital's gate lodge (the user's PN-5): two storeys against the curtain wall beside the gatehouse, two balconies. */
   static final int LODGE = 10;
   static final String[] ROOM_NAMES = {"hall", "kitchen", "lord", "chapel", "stables", "smithy", "barracks", "store", "armoury", "guardroom", "lodge"};
   /** The name boards over the garrison's doors (step F), by kind. */
   static final String[] BOARD_NAMES = {"Hall", "Kitchen", "Lord's Rooms", "Chapel", "Stables", "Smithy", "Barracks", "Stores", "Armoury", "Guardroom",
      "Gate Lodge"};
   /**
    * Step F (the user's picks of 2026-10-20, `docs/picks/castle-f.json`): the garrison's rooms by priority, barracks, the
    * armoury and stables first (CA-7, "core and priority"), then the guardrooms by the gate, a smithy, stores; and the
    * yard kept between their court face and the castle building.
    */
   static final int[] GARRISON = {BARRACKS, ARMOURY, STABLES, GUARDROOM, GUARDROOM, SMITHY, STORE, BARRACKS, STABLES, STORE};
   static final double GARRISON_YARD = 6.0;
   /** Past those, along a long wall, in turn. */
   static final int[] GARRISON_MORE = {STORE, BARRACKS, STABLES, STORE, ARMOURY, BARRACKS, STORE, SMITHY};

   /** Keeps: a square tower keep turned to the gate, a round donjon (CK-1), a Bergfried (CK-2). */
   static final int SQUARE = 0;
   static final int ROUND = 1;
   static final int BERGFRIED = 2;

   /** The keys of the keep's and the well's blocks among a castle's (rooms are 0 up). */
   static final int KEEP_BLOCKS = 9998;
   static final int WELL_BLOCKS = 9999;

   /** A range's depth from the curtain wall's inner face, a storey's height, the court face's top over the ground. */
   static final int DEPTH = 8;
   static final int STOREY = 5;
   static final int EAVES = 9;
   /** A palace hall's court face (CK-7). */
   static final int PALACE_EAVES = 13;
   /** The ranges stop this far along a side from a tower, either side of the gate and of a flight up to the walk. */
   static final double TOWER_GAP = 7.0;
   static final double GATE_GAP = 9.0;
   /**
    * A gate lodge's length along the wall, and the room left between it and the gatehouse's tower (its end balcony's,
    * PN-5).
    */
   static final double LODGE_LONG = 12.0;
   static final double LODGE_GAP = 3.0;
   static final double FLIGHT_GAP = 3.0;
   /** A room's length along its side (about), the hall's at least. */
   static final double ROOM = 10.0;
   static final double HALL_LONG = 15.0;
   /** The court kept clear round the keep, and round the well. */
   static final double KEEP_CLEAR = 5.0;

   record Side(double ax, double az, double ux, double uz, double nx, double nz, double len) {
      double along(double px, double pz) {
         return (px - this.ax) * this.ux + (pz - this.az) * this.uz;
      }

      double across(double px, double pz) {
         return (px - this.ax) * this.nx + (pz - this.az) * this.nz;
      }
   }

   /** A room of a range: its side, its stretch along it, its kind and storeys (1: one high room, the roof over it). */
   record Room(int side, double from, double to, int kind, int storeys) {
   }

   /** The keep: its kind, middle, the way it faces (to the gate), its half width (radius) and storeys. */
   record Keep(int kind, double x, double z, double ux, double uz, int half, int storeys) {
   }

   final List<double[]> line;
   final double half;
   final int base;
   final int walk;
   final List<Side> sides = new ArrayList<>();
   final List<Room> rooms = new ArrayList<>();
   final Keep keep;
   final int[] well;
   final boolean capital;
   final int colour;
   /** Its roofing (`CastleShell.roofing`): its own in the world, whatever its template was made with (P11). */
   final Material roof;
   final double[] gate;
   /** The castle's gateway as the walls built it (for its dressing, CK-8), or null. */
   WallLayout.Gate gateway;

   /**
    * Whether this is a concentric castle's outer ward (its inner ring stands inside: garrison and service along the
    * curtain, no keep, hall or lord's rooms) or its inner ward (CASTLES.md stage 2); both false in a one-ring castle.
    */
   final boolean outerWard;
   final boolean innerWard;
   /** The inner ring's line, kept clear in an outer ward's court (null otherwise). */
   final List<double[]> hole;
   /**
    * The castle itself (the user's correction of 2026-10-19, `docs/CASTLES.md` §0): one big building inside the walls,
    * a city's or capital's; null in a town's castle or where none fits. Planned only so far (step B): step C builds it.
    * Where it is planned, nothing else is built in the ward but the gate's dressing (cleared 2026-10-19).
    */
   final PolygonCastle building;
   /** Its shell, laid a chunk at a time (`CastleShell`), or null. */
   final CastleShell shell;
   /**
    * In the world (`CastleWalls.prebuilt()`, P10c4): the template its wall was drawn from (its climate's), and where it stands;
    * null otherwise. It owns every column inside the wall's line and those its blocks stand on outside it (`owns`).
    */
   final CastleTemplate template;
   final CastleTemplate.Placing placing;

   /**
    * In the world: why its wall stands with no building in it, with where (Q-E's "missing castle", 2026-11-04), or null
    * when it has its template. For the mod's log.
    */
   String noBuilding() {
      if (this.template != null) {
         return null;
      }

      double[] m = Shapes.centre(this.line);
      return "at " + (int)m[0] + ", " + (int)m[1] + ": " + (this.building == null ? "its wall reads back as no castle's" : "no template has its wall")
         + " (" + this.line.size() + " corners)";
   }

   /**
    * A settlement's one colour (the user, 2026-10-28: "all flag colors on a settlements should be the same, cos its
    * supposed to eventually have a unique flag-pattern/Sigil"; any of the 16 dyes, picks "one flag colour"): every flag
    * and banner laid in it, and its lord's colour, from its plan's middle.
    */
   /**
    * The export's lord colour (`CastleExport`): cyan, which no other carpet or banner of a castle has, so the world can
    * tell the lord's runners and flags in a template from the rest (`CastleTemplate.lord`) and give them the settlement's.
    */
   static final ThreadLocal<Integer> EXPORT_COLOUR = new ThreadLocal<>();
   static final int EXPORT_LORD = 9;

   static int colour(CityPlan plan) {
      return Math.floorMod((int)(Math.floor(plan.centreX()) * 31 + Math.floor(plan.centreZ()) * 17), 16);
   }

   private Castles(List<double[]> line, double half, int base, int walk, boolean capital, double[] gate, List<int[]> keepOut, String tier, Style.Climate climate,
      boolean innerWard, List<double[]> hole, boolean harbour, int colour) {
      this.innerWard = innerWard;
      this.outerWard = hole != null;
      this.hole = hole;
      this.line = line;
      this.half = half;
      this.base = base;
      this.walk = walk;
      this.capital = capital;
      this.gate = gate;
      double[] c = Shapes.centre(line);
      int h = Math.floorMod((int)Math.floor(c[0]) * 73 + (int)Math.floor(c[1]) * 151, 1 << 16);
      // (The lord's colour is the settlement's own: its one flag colour, the user's pick "one flag colour".)
      this.colour = colour;
      // The castle itself, planned first: where it stands the old keep, palace, tiltyard, well and the ranges along the
      // walls are not built (the user, 2026-10-19: "theres alot of old buildings still inside the castle walls ...
      // clear them now"); the building comes in step C, the ranges along the walls redone in step F.
      double[] drawn = PolygonCastle.ofWall(line, gate);
      int sides = drawn == null ? 0 : (int)drawn[0];
      this.building = drawn == null ? null
         : PolygonCastle.of(sides, drawn[1], drawn[2], CastleWalls.buildingRadius(tier, sides, drawn[3]), (int)drawn[4], base, tier, climate, h, drawn[5]);
      this.roof = CastleShell.roofing(climate, capital, harbour, h);
      this.shell = this.building == null ? null : new CastleShell(this.building, climate, this.colour, h, harbour);
      CastleTemplate.Placing placing = drawn == null || !CastleWalls.prebuilt() ? null
         : CastleTemplate.placingOf(tier, drawn[1], drawn[2], (int)drawn[4], drawn[3], sides, drawn[5]);
      this.template = placing == null ? null : CastleTemplate.load(placing.variant() + "-" + climate.name().toLowerCase());
      this.placing = this.template == null ? null : placing;
      // The sides, each with the way along it and the way in.
      for (int i = 0; i < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % line.size());
         double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         if (len < 1.0) {
            continue;
         }

         double ux = (b[0] - a[0]) / len;
         double uz = (b[1] - a[1]) / len;
         double nx = -uz;
         double nz = ux;
         if (!Shapes.inside(line, (a[0] + b[0]) / 2.0 + nx * 3.0, (a[1] + b[1]) / 2.0 + nz * 3.0)) {
            nx = -nx;
            nz = -nz;
         }

         this.sides.add(new Side(a[0], a[1], ux, uz, nx, nz, len));
      }

      // Each side's stretches free of its towers, the gate and the flights up to the walk, cut into rooms.
      List<double[]> stretches = new ArrayList<>();
      List<Room> lodges = new ArrayList<>();
      for (int s = 0; s < this.sides.size(); s++) {
         Side side = this.sides.get(s);
         List<double[]> cuts = new ArrayList<>();
         cuts.add(new double[]{-1e9, TOWER_GAP});
         cuts.add(new double[]{side.len() - TOWER_GAP, 1e9});

         for (int[] k : keepOut) {
            double across = side.across(k[0] + 0.5, k[1] + 0.5);
            if (across > -2.0 && across < half + DEPTH + 2.0) {
               double t = side.along(k[0] + 0.5, k[1] + 0.5);
               cuts.add(new double[]{t - k[2], t + k[2]});
            }
         }

         // (Step F: the garrison's ranges a yard clear of the castle building, its towers and its grand stair.)
         for (double t = 0.0; this.building != null && t <= side.len(); t += 1.0) {
            for (double v = half; v <= half + DEPTH + GARRISON_YARD; v += 2.0) {
               if (this.nearBuilding(side.ax() + side.ux() * t + side.nx() * v, side.az() + side.uz() * t + side.nz() * v)) {
                  cuts.add(new double[]{t - 1.5, t + 1.5});
                  break;
               }
            }
         }

         // (The gate's last: a capital's gate lodges either side of it, PN-5, where they keep clear of the rest; the ranges
         // past them.)
         if (gate != null && Math.abs(side.across(gate[0], gate[1])) < 4.0) {
            double t = side.along(gate[0], gate[1]);
            double reach = GATE_GAP;
            for (int sg = -1; sg <= 1 && this.lodged(); sg += 2) {
               double[] lodge = this.lodge(t, sg, cuts);
               if (lodge != null) {
                  lodges.add(new Room(s, lodge[0], lodge[1], LODGE, 2));
                  reach = Math.max(reach, Math.max(Math.abs(lodge[0] - t), Math.abs(lodge[1] - t)) + 1.0);
               }
            }

            cuts.add(new double[]{t - reach, t + reach});
         }

         cuts.sort((p, q) -> Double.compare(p[0], q[0]));
         double at = 0.0;
         for (double[] cut : cuts) {
            if (cut[0] > at) {
               stretches.add(new double[]{s, at, Math.min(cut[0], side.len())});
            }

            at = Math.max(at, cut[1]);
         }
      }

      List<Room> raw = new ArrayList<>();
      for (double[] st : stretches) {
         double len = st[2] - st[1];
         if (len < 6.0) {
            continue;
         }

         int n = Math.max(1, (int)Math.round(len / ROOM));
         for (int k = 0; k < n; k++) {
            raw.add(new Room((int)st[0], st[1] + len * k / n, st[1] + len * (k + 1) / n, STORE, 2));
         }
      }

      // (Step F: the garrison's rooms in a cleared ward, from the stretches as cut, before the old hall's joins.)
      List<Room> garrison = new ArrayList<>(raw);

      // The hall on the side farthest from the gate: its room nearest the side's middle, joined to the next until long
      // enough; the kitchen and the lord's chamber either side of it. (Not in a concentric castle's outer ward: its
      // hall and the lord's rooms are the inner ward's.)
      int hall = -1;
      double far = -1.0;
      for (int r = 0; r < raw.size() && !this.outerWard; r++) {
         Room room = raw.get(r);
         Side side = this.sides.get(room.side());
         double mid = (room.from() + room.to()) / 2.0;
         double d = gate == null ? 0.0 : Fast.hypot(side.ax() + side.ux() * mid - gate[0], side.az() + side.uz() * mid - gate[1]);
         if (d > far) {
            far = d;
            hall = r;
         }
      }

      int[] kinds = new int[raw.size()];
      java.util.Arrays.fill(kinds, -1);
      if (hall >= 0) {
         Room h0 = raw.get(hall);
         // (Joined to a neighbour on the same stretch while short.)
         if (h0.to() - h0.from() < HALL_LONG && hall + 1 < raw.size() && raw.get(hall + 1).side() == h0.side()
            && Math.abs(raw.get(hall + 1).from() - h0.to()) < 0.01) {
            raw.set(hall, new Room(h0.side(), h0.from(), raw.get(hall + 1).to(), HALL, 1));
            raw.remove(hall + 1);
            kinds = new int[raw.size()];
            java.util.Arrays.fill(kinds, -1);
         }

         kinds[hall] = HALL;
         // (An inner ward's kitchen is the outer ward's great kitchen: a chapel beside the hall instead.)
         if (hall + 1 < raw.size() && raw.get(hall + 1).side() == raw.get(hall).side()) {
            kinds[hall + 1] = this.innerWard ? CHAPEL : KITCHEN;
         }

         if (hall - 1 >= 0 && raw.get(hall - 1).side() == raw.get(hall).side()) {
            kinds[hall - 1] = LORD;
         }
      }

      // The rest by their distance from the gate: stables and the smithy nearest it, a chapel, barracks and stores.
      List<Integer> rest = new ArrayList<>();
      for (int r = 0; r < raw.size(); r++) {
         if (kinds[r] < 0) {
            rest.add(r);
         }
      }

      List<Room> fixed = raw;
      rest.sort(java.util.Comparator.comparingDouble(r -> {
         Room room = fixed.get(r);
         Side side = this.sides.get(room.side());
         double mid = (room.from() + room.to()) / 2.0;
         return gate == null ? 0.0 : Fast.hypot(side.ax() + side.ux() * mid - gate[0], side.az() + side.uz() * mid - gate[1]);
      }));
      int[] order = this.outerWard ? new int[]{STABLES, BARRACKS, SMITHY, KITCHEN, STORE, BARRACKS, CHAPEL, STABLES, STORE, BARRACKS, STORE, KITCHEN}
         : this.innerWard ? new int[]{STORE, LORD, STORE, STORE, LORD, STORE}
         : new int[]{STABLES, SMITHY, CHAPEL, BARRACKS, STORE, BARRACKS, STABLES, STORE, BARRACKS, STORE};
      for (int k = 0; k < rest.size(); k++) {
         kinds[rest.get(k)] = order[k % order.length];
      }

      // (A kitchen or a lord's chamber missing beside a short hall: the next rooms take them; an outer ward has
      // neither lord nor hall, an inner ward its kitchen outside.)
      boolean kitchen = this.innerWard;
      boolean lord = this.outerWard;
      for (int k : kinds) {
         kitchen |= k == KITCHEN;
         lord |= k == LORD;
      }

      for (int k = rest.size() - 1; k >= 0 && (!kitchen || !lord); k--) {
         int r = rest.get(k);
         if (kinds[r] == STORE || kinds[r] == BARRACKS) {
            kinds[r] = !kitchen ? KITCHEN : LORD;
            kitchen |= kinds[r] == KITCHEN;
            lord |= kinds[r] == LORD;
         }
      }

      if (CLEARED) {
         this.garrison(garrison, gate);
      }

      this.rooms.addAll(lodges);

      for (int r = 0; r < raw.size() && !CLEARED; r++) {
         int kind = kinds[r];
         int storeys = kind == HALL || kind == CHAPEL || kind == STABLES ? 1 : 2;
         this.rooms.add(new Room(raw.get(r).side(), raw.get(r).from(), raw.get(r).to(), kind, storeys));
      }

      // The keep (CK-1, CK-2): a Bergfried in cold lands and a third of the rest, otherwise a tower keep, square or
      // round by turns; in the court where it stands clear of the ranges, farthest from the gate (a Bergfried nearest
      // the court's middle), facing the gate.
      // (A capital's always a tower keep: its palace stands beside it.)
      // (An inner ward's keep is a tall lookout, CA-4; none in a concentric castle's outer ward.)
      int kind = !capital && (climate == Style.Climate.COLD || h % 3 == 0 || this.innerWard) ? BERGFRIED : h % 2 == 0 ? SQUARE : ROUND;
      int size = kind == BERGFRIED ? 4 : "capital".equals(tier) ? 9 : "city".equals(tier) ? 8 : 7;
      int storeys = kind == BERGFRIED ? 6 : "town".equals(tier) ? 4 : 5;
      Keep found = null;
      for (int tries = this.outerWard ? 3 : 0; tries < 3 && found == null; tries++) {
         double reach = (kind == SQUARE ? size * 1.42 : size) + (kind == BERGFRIED ? 0 : 7) + KEEP_CLEAR;
         double[] best = null;
         double score = -Double.MAX_VALUE;
         double[] box = Shapes.box(line);
         for (double x = Math.floor(box[0]); x <= box[2]; x += 2.0) {
            for (double z = Math.floor(box[1]); z <= box[3]; z += 2.0) {
               if (!Shapes.inside(line, x, z) || this.edge(x, z) < half + DEPTH + reach || this.inHole(x, z, reach)) {
                  continue;
               }

               double sc = kind == BERGFRIED ? -Fast.hypot(x - c[0], z - c[1]) : gate == null ? 0.0 : Fast.hypot(x - gate[0], z - gate[1]);
               if (sc > score) {
                  score = sc;
                  best = new double[]{x, z};
               }
            }
         }

         if (best != null) {
            double ux = gate == null ? 1.0 : gate[0] - best[0];
            double uz = gate == null ? 0.0 : gate[1] - best[1];
            double l = Math.max(1e-6, Fast.hypot(ux, uz));
            found = new Keep(kind, best[0], best[1], ux / l, uz / l, size, storeys);
         } else {
            size = Math.max(kind == BERGFRIED ? 3 : 5, size - 2);
         }
      }

      this.keep = CLEARED ? null : found;
      // The well: in the court, clear of the ranges and the keep, nearest the way from the gate to the keep, aside.
      int[] w = null;
      if (gate != null) {
         double tx = this.keep == null ? c[0] : (gate[0] + this.keep.x()) / 2.0;
         double tz = this.keep == null ? c[1] : (gate[1] + this.keep.z()) / 2.0;
         double best = Double.MAX_VALUE;
         for (int r = 4; r <= 30 && w == null; r += 2) {
            for (int a = 0; a < 12; a++) {
               double x = tx + Math.cos(a * Math.PI / 6.0) * r;
               double z = tz + Math.sin(a * Math.PI / 6.0) * r;
               boolean clearKeep = this.keep == null || Fast.hypot(x - this.keep.x(), z - this.keep.z()) > this.keep.half() * 1.42 + 9.0;
               if (Shapes.inside(line, x, z) && this.edge(x, z) > half + DEPTH + 4.0 && clearKeep && Fast.hypot(x - gate[0], z - gate[1]) > 12.0
                  && !this.inHole(x, z, 6.0)) {
                  double d = Fast.hypot(x - tx, z - tz);
                  if (d < best) {
                     best = d;
                     w = new int[]{(int)Math.floor(x), (int)Math.floor(z)};
                  }
               }
            }
         }
      }

      this.well = CLEARED ? null : w;
      // A capital's palace (CK-7): beside the keep, its long front toward the gate; a tiltyard in a big court.
      double[] pal = null;
      this.palace = null;
      if (capital && this.keep != null && gate != null) {
         double lx = -this.keep.uz();
         double lz = this.keep.ux();
         // (Beside the keep to either side, then stepped out and toward the gate, until it stands clear.)
         double reach = this.keep.half() * 1.5 + FORE + 4.0 + PALACE_LONG + 3.0;
         for (int fwd = 0; fwd <= 40 && pal == null; fwd += 8) {
            for (int s = 0; s < 8 && pal == null; s++) {
               double side = s % 2 == 0 ? 1.0 : -1.0;
               double push = (s / 2) * 5.0;
               double x = this.keep.x() + lx * side * (reach + push) + this.keep.ux() * fwd;
               double z = this.keep.z() + lz * side * (reach + push) + this.keep.uz() * fwd;
               if (this.clearRect(x, z, this.keep.ux(), this.keep.uz(), PALACE_DEEP + 2.0, PALACE_LONG + 2.0)) {
                  pal = new double[]{x, z, this.keep.ux(), this.keep.uz()};
               }
            }
         }
      }

      // (Failing a place beside the keep, the nearest clear place in the court, its front to the gate or square to it,
      // with its margin narrowed last: a concentric castle's inner court is ringed with ranges and, inset from a castle
      // grown of several patches, often long and bent.)
      for (double margin : new double[]{2.0, 0.5}) {
         if (!capital || this.keep == null || gate == null || pal != null) {
            break;
         }

         double[] box = Shapes.box(line);
         double near = Double.MAX_VALUE;
         for (double x = Math.floor(box[0]); x <= box[2]; x += 3.0) {
            for (double z = Math.floor(box[1]); z <= box[3]; z += 3.0) {
               double gx = gate[0] - x;
               double gz = gate[1] - z;
               double gl = Math.max(1e-6, Fast.hypot(gx, gz));
               double d = Fast.hypot(x - this.keep.x(), z - this.keep.z());
               for (double[] f : new double[][]{{gx / gl, gz / gl}, {-gz / gl, gx / gl}}) {
                  if (d < near && this.clearRect(x, z, f[0], f[1], PALACE_DEEP + margin, PALACE_LONG + margin) && this.offPath(x, z, PALACE_DEEP + 3.0)) {
                     near = d;
                     pal = new double[]{x, z, f[0], f[1]};
                  }
               }
            }
         }
      }

      this.palace = pal;
      double[] yard = null;
      if (gate != null && this.edgeArea() > 7000.0 && !this.outerWard && !CLEARED) {
         double tx = this.keep == null ? c[0] : (c[0] + this.keep.x()) / 2.0;
         double tz = this.keep == null ? c[1] : (c[1] + this.keep.z()) / 2.0;
         double gx = gate[0] - tx;
         double gz = gate[1] - tz;
         double gl = Math.max(1e-6, Fast.hypot(gx, gz));
         for (int r = 0; r <= 60 && yard == null; r += 3) {
            for (int a = 0; a < 12 && yard == null; a++) {
               double x = tx + Math.cos(a * Math.PI / 6.0) * r;
               double z = tz + Math.sin(a * Math.PI / 6.0) * r;
               if (this.clearRect(x, z, gx / gl, gz / gl, YARD_DEEP + 3.0, YARD_LONG + 3.0) && this.offPath(x, z, YARD_LONG + 6.0)) {
                  yard = new double[]{x, z, gx / gl, gz / gl};
               }
            }
         }
      }

      this.tiltyard = yard;
      // The garrison's name boards (step F): a hanging sign over each door, outside, the kind's name on it.
      for (int r = 0; r < this.rooms.size() && CLEARED; r++) {
         int[] b = this.roomBox(r);
         int[] door = this.door(r, b, this.cells(r, b));
         if (door != null) {
            int x = b[0] + door[0] + WAYS[door[2]][0];
            int z = b[1] + door[1] + WAYS[door[2]][1];
            this.boards.add(new ChunkWork.Board(x, this.base + 3, z, door[2], true, List.of(BOARD_NAMES[this.rooms.get(r).kind()])));
         }
      }
   }

   /** The garrison's name boards (step F), laid by `ChunkLayout.castles` where they fall in its chunk. */
   final List<ChunkWork.Board> boards = new ArrayList<>();

   /** Whether a point lies on or near the castle building: its footprint, its towers or its grand stair, two blocks out. */
   private boolean nearBuilding(double px, double pz) {
      PolygonCastle c = this.building;
      if (c == null) {
         return false;
      }

      List<double[]> outer = java.util.Arrays.asList(c.outer);
      if (Shapes.inside(outer, px, pz) || Shapes.edge(px, pz, outer) < 3.0) {
         return true;
      }

      for (PolygonCastle.Tower t : c.towers) {
         if (Fast.hypot(px - t.x(), pz - t.z()) < t.r() + 3.0) {
            return true;
         }
      }

      int[] st = this.shell.stair;
      return st != null && px > st[0] - 3.0 && px < st[2] + 4.0 && pz > st[1] - 3.0 && pz < st[3] + 4.0;
   }

   /**
    * Step F (the user's picks of 2026-10-20, `docs/picks/castle-f.json`: lean-to against the castle wall, stone below,
    * timber above): the garrison's rooms, as many of GARRISON's kinds by priority as there are rooms (then GARRISON_MORE's
    * in turn), placed by the gate in turn: the guardrooms nearest it, then the stables and the smithy, the
    * barracks and the armoury, the stores farthest. Stables are one high room under the roof, the rest two storeys.
    */
   private void garrison(List<Room> raw, double[] gate) {
      int n = raw.size();
      List<Integer> kinds = new ArrayList<>();
      for (int k = 0; k < n; k++) {
         kinds.add(k < GARRISON.length ? GARRISON[k] : GARRISON_MORE[(k - GARRISON.length) % GARRISON_MORE.length]);
      }

      kinds.sort(java.util.Comparator.comparingInt(Castles::byGate));
      List<Integer> order = new ArrayList<>();
      for (int r = 0; r < n; r++) {
         order.add(r);
      }

      order.sort(java.util.Comparator.comparingDouble(r -> {
         Room room = raw.get(r);
         Side side = this.sides.get(room.side());
         double mid = (room.from() + room.to()) / 2.0;
         return gate == null ? 0.0 : Fast.hypot(side.ax() + side.ux() * mid - gate[0], side.az() + side.uz() * mid - gate[1]);
      }));
      Room[] placed = new Room[n];
      for (int k = 0; k < n; k++) {
         Room room = raw.get(order.get(k));
         int kind = kinds.get(k);
         placed[order.get(k)] = new Room(room.side(), room.from(), room.to(), kind, kind == STABLES ? 1 : 2);
      }

      this.rooms.addAll(java.util.Arrays.asList(placed));
   }

   /**
    * A gate lodge's balcony doors on its upper floor {x, z, facing}: over its door on the court face, and on its end toward
    * the gate (the wall block of that end nearest its middle with the court before it).
    */
   private List<int[]> balconyDoors(Room room, Side side, int[] b, int[][] cell, int[] door) {
      List<int[]> got = new ArrayList<>();
      if (door != null) {
         got.add(new int[]{b[0] + door[0], b[1] + door[1], door[2]});
      }

      double tg = this.gate == null ? room.from() : side.along(this.gate[0], this.gate[1]);
      double end = Math.abs(room.from() - tg) < Math.abs(room.to() - tg) ? room.from() : room.to();
      double fx = side.ax() + side.ux() * end + side.nx() * (this.half + DEPTH / 2.0);
      double fz = side.az() + side.uz() * end + side.nz() * (this.half + DEPTH / 2.0);
      int[] best = null;
      double bd = Double.MAX_VALUE;
      for (int i = 0; i < cell.length; i++) {
         for (int j = 0; j < cell[0].length; j++) {
            for (int d = 0; d < 4 && cell[i][j] == 1; d++) {
               int ii = i - WAYS[d][0];
               int ij = j - WAYS[d][1];
               boolean in = ii >= 0 && ij >= 0 && ii < cell.length && ij < cell[0].length && cell[ii][ij] == 2;
               double dist = Fast.hypot(b[0] + i + 0.5 - fx, b[1] + j + 0.5 - fz);
               if (in && this.court(b[0] + i + WAYS[d][0], b[1] + j + WAYS[d][1]) && dist < bd) {
                  bd = dist;
                  best = new int[]{b[0] + i, b[1] + j, d};
               }
            }
         }
      }

      if (best != null && (door == null || best[2] != door[2])) {
         got.add(best);
      }

      return got;
   }

   /** The balcony door at (x, z) or beside it along its wall, or null. */
   private static int[] balcony(List<int[]> doors, int x, int z) {
      for (int[] d : doors) {
         if (Math.abs(d[0] - x) + Math.abs(d[1] - z) <= 1) {
            return d;
         }
      }

      return null;
   }

   /** Whether this castle has gate lodges (PN-5): a capital's, round its building. */
   private boolean lodged() {
      return this.capital && this.building != null;
   }

   /**
    * A gate lodge's stretch along the gate's side {from, to}, the gate at t, on the side sg (-1 or 1) of it: past the
    * gatehouse's tower (as `WallLayout` stands it: the gateway 4 either side, the tower a block wider than the wall's half,
    * half a block clear), LODGE_GAP on, LODGE_LONG long; cut short by anything else kept clear there, none under 8 long.
    */
   private double[] lodge(double t, int sg, List<double[]> cuts) {
      double r = Math.max(3.0, this.half + 1.0);
      double near = 4.0 + r + 0.5 + r + LODGE_GAP;
      double a = t + sg * near;
      double b = t + sg * (near + LODGE_LONG);
      for (double[] cut : cuts) {
         if (sg > 0 && cut[1] > a && cut[0] < b) {
            b = Math.min(b, cut[0]);
            a = cut[0] <= a ? Double.NaN : a;
         } else if (sg < 0 && cut[0] < a && cut[1] > b) {
            b = Math.max(b, cut[1]);
            a = cut[1] >= a ? Double.NaN : a;
         }
      }

      if (Double.isNaN(a) || Math.abs(b - a) < 8.0) {
         return null;
      }

      return new double[]{Math.min(a, b), Math.max(a, b)};
   }

   /** A garrison room's place by the gate (lower: nearer). */
   private static int byGate(int kind) {
      return switch (kind) {
         case GUARDROOM -> 0;
         case STABLES -> 1;
         case SMITHY -> 2;
         case BARRACKS -> 3;
         case ARMOURY -> 4;
         default -> 5;
      };
   }

   /** Whether (x, z) lies within `reach` of the inner ring (inside it or near its line), in an outer ward. */
   boolean inHole(double x, double z, double reach) {
      return this.hole != null && (Shapes.inside(this.hole, x, z) || Shapes.edge(x, z, this.hole) < reach + 4.0);
   }

   /** A capital's palace: half its depth and length (blocks), its walls' height. */
   static final double PALACE_DEEP = 6.0;
   static final double PALACE_LONG = 14.0;
   static final int PALACE_HIGH = 12;
   /** A tiltyard (the castle's training ground): half its depth and length. */
   static final double YARD_DEEP = 6.0;
   static final double YARD_LONG = 11.0;

   /** A capital's palace {x, z, the way its front faces}, or null; a big court's tiltyard, likewise. */
   double[] palace;
   double[] tiltyard;

   /** The court's area (the walls' polygon's). */
   private double edgeArea() {
      double s = 0.0;
      for (int i = 0; i < this.line.size(); i++) {
         double[] a = this.line.get(i);
         double[] b = this.line.get((i + 1) % this.line.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(s) / 2.0;
   }

   /**
    * Whether a turned rectangle (middle, the way its depth runs, half depth and half length) stands in the court clear
    * of the ranges, the keep (and its forebuilding), the well and the palace.
    */
   private boolean clearRect(double x, double z, double fx, double fz, double deep, double long_) {
      double lx = -fz;
      double lz = fx;
      for (double a = -deep; a <= deep + 0.01; a += deep / 3.0) {
         for (double b = -long_; b <= long_ + 0.01; b += long_ / 6.0) {
            double px = x + fx * a + lx * b;
            double pz = z + fz * a + lz * b;
            if (!Shapes.inside(this.line, px, pz) || this.edge(px, pz) < this.half + DEPTH + 3.0 || this.inHole(px, pz, 2.0)) {
               return false;
            }

            if (this.keep != null && Fast.hypot(px - this.keep.x(), pz - this.keep.z()) < this.keep.half() * 1.5 + FORE + 4.0) {
               return false;
            }

            if (this.well != null && Fast.hypot(px - this.well[0], pz - this.well[1]) < 5.0) {
               return false;
            }

            if (this.palace != null) {
               double rx = px - this.palace[0];
               double rz = pz - this.palace[1];
               double pa = rx * this.palace[2] + rz * this.palace[3];
               double pb = -rx * this.palace[3] + rz * this.palace[2];
               if (Math.abs(pa) < PALACE_DEEP + 4.0 && Math.abs(pb) < PALACE_LONG + 4.0) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   /** Whether a point keeps this far from the way between the gate and the keep. */
   private boolean offPath(double x, double z, double far) {
      if (this.gate == null || this.keep == null) {
         return true;
      }

      double ax = this.gate[0];
      double az = this.gate[1];
      double bx = this.keep.x() - ax;
      double bz = this.keep.z() - az;
      double l2 = bx * bx + bz * bz;
      double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - ax) * bx + (z - az) * bz) / l2));
      return Fast.hypot(ax + bx * t - x, az + bz * t - z) >= far;
   }

   /** The castle of each castle ward with a citadel's lot (its walls' inner face, its ground, its gate), or none. */
   /** Whether its template owns column (x, z): inside its wall's line, or where the template's blocks stand (P10c4). */
   boolean owns(int x, int z) {
      return this.template != null && (Shapes.inside(this.line, x + 0.5, z + 0.5)
         || this.template.builds(x - this.placing.ox(), z - this.placing.oz(), this.placing.turn()));
   }

   /** How high over its ground a template's lowest block outside its line stands for the column to be only overhung. */
   static final int OVERHANG = 5;

   /**
    * Under its overhangs outside its wall's line (a drum's cone roof, its eaves high over the ground) the town's own blocks
    * stay, up to the overhang (the user's 28th list, 0z.13: under a drum's eaves the town's wall stopped 2-3 blocks short
    * of it, "a gap between castle walls and settlement walls"): the height under which they do in an owned column, or
    * Integer.MIN_VALUE where the castle takes the whole column.
    */
   int townUnder(int x, int z) {
      if (this.template == null || Shapes.inside(this.line, x + 0.5, z + 0.5)) {
         return Integer.MIN_VALUE;
      }

      int low = this.template.lowest(x - this.placing.ox(), z - this.placing.oz(), this.placing.turn());
      return low != Integer.MAX_VALUE && low >= OVERHANG ? this.base + low : Integer.MIN_VALUE;
   }

   static List<Castles> of(CityPlan plan, WallLayout walls, GroundPlan ground, Style style) {
      List<Castles> got = new ArrayList<>();
      int citadel = -1;
      for (int p = 0; p < plan.plots().size(); p++) {
         if ("citadel".equals(plan.plots().get(p).landmark())) {
            citadel = p;
         }
      }

      if (citadel < 0 || ground.terrace(citadel) == Integer.MIN_VALUE) {
         return got;
      }

      for (CityPlan.Wall w : plan.walls()) {
         if (!WallLayout.castleKind(w.kind()) || w.line().size() < 3) {
            continue;
         }

         // The wall's half thickness and its walk's height, from its pieces along the line.
         double half = 2.0;
         int walk = Integer.MIN_VALUE;
         List<double[]> closed = new ArrayList<>(w.line());
         closed.add(w.line().get(0));
         for (WallLayout.Piece pc : walls.pieces) {
            if (Shapes.polyline((pc.ax() + pc.bx()) / 2.0, (pc.az() + pc.bz()) / 2.0, closed) < 1.5) {
               half = Math.max(half, pc.half());
               walk = Math.max(walk, pc.top());
            }
         }

         // The flights up to the walk and the towers keep their ground: {x, z, half reach}.
         List<int[]> keepOut = new ArrayList<>();
         for (WallStairs.Flight f : walls.flights) {
            int[] b = f.box();
            keepOut.add(new int[]{(b[0] + b[2]) / 2, (b[1] + b[3]) / 2, (int)Math.ceil(Math.max(b[2] - b[0], b[3] - b[1]) / 2.0 + FLIGHT_GAP + WallStairs.APPROACH)});
         }

         for (double[] t : w.towers()) {
            keepOut.add(new int[]{(int)Math.floor(t[0]), (int)Math.floor(t[1]), (int)TOWER_GAP});
         }

         double[] gate = w.gates().isEmpty() ? null : w.gates().get(0);
         int base = ground.terrace(citadel);
         Castles castle = new Castles(w.line(), half, base, walk == Integer.MIN_VALUE ? base + 12 : walk, "capital".equals(plan.tier()), gate, keepOut,
            plan.tier(), style.climate(), false, null, "harbour".equals(plan.archetype()), EXPORT_COLOUR.get() != null ? EXPORT_COLOUR.get() : colour(plan));
         for (WallLayout.Gate g : walls.gates) {
            if (gate != null && g.kind() == WallLayout.Kind.STONE && Fast.hypot(g.x() - gate[0], g.z() - gate[1]) < 3.0) {
               castle.gateway = g;
            }
         }

         got.add(castle);
      }

      return got;
   }

   /** The distance from a point to the nearest of the walls' lines. */
   double edge(double px, double pz) {
      double d = Double.MAX_VALUE;
      for (Side s : this.sides) {
         double t = Math.max(0.0, Math.min(s.len(), s.along(px, pz)));
         d = Math.min(d, Fast.hypot(s.ax() + s.ux() * t - px, s.az() + s.uz() * t - pz));
      }

      return d;
   }

   /** The room a block lies in (its range's band, walls included), or -1. */
   int roomAt(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!Shapes.inside(this.line, px, pz)) {
         return -1;
      }

      int best = -1;
      double bd = Double.MAX_VALUE;
      for (int s = 0; s < this.sides.size(); s++) {
         Side side = this.sides.get(s);
         double t = side.along(px, pz);
         double d = side.across(px, pz);
         if (t < 0.0 || t > side.len() || d < -1.0) {
            continue;
         }

         if (d < bd) {
            bd = d;
            best = s;
         }
      }

      if (best < 0) {
         return -1;
      }

      // (Off the wall's walk: the band starts at the wall's inner face.)
      double v = bd - this.half;
      if (v < 0.0 || v > DEPTH) {
         return -1;
      }

      double t = this.sides.get(best).along(px, pz);
      for (int r = 0; r < this.rooms.size(); r++) {
         Room room = this.rooms.get(r);
         if (room.side() == best && t >= room.from() && t < room.to()) {
            return r;
         }
      }

      return -1;
   }

   /** {minX, minZ, maxX, maxZ} of a room's blocks. */
   int[] roomBox(int r) {
      Room room = this.rooms.get(r);
      Side s = this.sides.get(room.side());
      double[][] corners = new double[4][];
      int k = 0;
      for (double t : new double[]{room.from(), room.to()}) {
         for (double d : new double[]{this.half - 1.0, this.half + DEPTH + 1.0}) {
            corners[k++] = new double[]{s.ax() + s.ux() * t + s.nx() * d, s.az() + s.uz() * t + s.nz() * d};
         }
      }

      int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      for (double[] c : corners) {
         b[0] = Math.min(b[0], (int)Math.floor(c[0]) - 1);
         b[1] = Math.min(b[1], (int)Math.floor(c[1]) - 1);
         b[2] = Math.max(b[2], (int)Math.floor(c[0]) + 1);
         b[3] = Math.max(b[3], (int)Math.floor(c[1]) + 1);
      }

      return b;
   }

   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /** The way (0 north to 3 west) nearest a direction. */
   static int way(double dx, double dz) {
      return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
   }

   /** A room's height over the ground of its roof at depth v (a lean-to from the walk down to its court face). */
   private double roof(Room room, double v, double at) {
      // (A gate lodge's hipped: from its eaves all round, a block up for a block in, PN-5's mock-up.)
      if (room.kind() == LODGE) {
         double in = Math.min(Math.min(Math.max(0.0, v), DEPTH - v), Math.min(at - room.from(), room.to() - at));
         return EAVES + 1.0 + Math.max(0.0, Math.floor(in));
      }

      int eaves = room.kind() == HALL && this.capital ? PALACE_EAVES : EAVES;
      double top = Math.max(eaves + 1.0, this.walk - this.base - 1.0);
      double slope = Math.max(0.25, Math.min(0.75, (top - eaves) / DEPTH));
      return Math.min(top + 1.0, eaves + 1.0 + (DEPTH - Math.max(0.0, v)) * slope);
   }

   /**
    * A room's blocks, whole: its walls (the court face and its ends; its back the curtain wall, built up solid), its
    * floors, its lean-to roof of slabs and blocks at any angle, windows, the door onto the court, a ladder up, its
    * lights and its kit by its kind.
    */
   List<ChunkWork.Block> roomBlocks(int r) {
      Room room = this.rooms.get(r);
      Side side = this.sides.get(room.side());
      int[] b = this.roomBox(r);
      int w = b[2] - b[0] + 1;
      int l = b[3] - b[1] + 1;
      int[][] cell = this.cells(r, b);
      List<ChunkWork.Block> out = new ArrayList<>();
      int y0 = this.base;
      int eaves = room.kind() == HALL && this.capital ? PALACE_EAVES : EAVES;
      int[] door = this.door(r, b, cell);
      // (No glass beside a door: the usual house rule, step F.)
      double doorT = door == null ? Double.NaN : side.along(b[0] + door[0] + 0.5, b[1] + door[1] + 0.5);
      return this.roomBlocks(r, room, side, b, w, l, cell, out, y0, eaves, door, doorT);
   }

   /** A room's cells in its box: 0 none, 1 wall, 2 inside. */
   private int[][] cells(int r, int[] b) {
      Room room = this.rooms.get(r);
      Side side = this.sides.get(room.side());
      int w = b[2] - b[0] + 1;
      int l = b[3] - b[1] + 1;
      int[][] cell = new int[w][l];
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (this.roomAt(b[0] + i, b[1] + j) != r) {
               continue;
            }

            double v = side.across(b[0] + i + 0.5, b[1] + j + 0.5) - this.half;
            boolean wall = v < 1.0;
            for (int[] d : WAYS) {
               wall |= this.roomAt(b[0] + i + d[0], b[1] + j + d[1]) != r;
            }

            cell[i][j] = wall ? 1 : 2;
         }
      }

      return cell;
   }

   /** A room's door {i, j in its box, the way out}: the court face's block nearest its middle opening onto the court. */
   private int[] door(int r, int[] b, int[][] cell) {
      Room room = this.rooms.get(r);
      Side side = this.sides.get(room.side());
      int w = cell.length;
      int l = cell[0].length;
      // The door: the court face's block nearest the room's middle whose way out is the court and way in the room.
      double mid = (room.from() + room.to()) / 2.0;
      double fx = side.ax() + side.ux() * mid + side.nx() * (this.half + DEPTH - 0.5);
      double fz = side.az() + side.uz() * mid + side.nz() * (this.half + DEPTH - 0.5);
      int[] door = null;
      double dd = Double.MAX_VALUE;
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (cell[i][j] != 1) {
               continue;
            }

            for (int d = 0; d < 4; d++) {
               int oi = i + WAYS[d][0];
               int oj = j + WAYS[d][1];
               int ii = i - WAYS[d][0];
               int ij = j - WAYS[d][1];
               boolean court = this.court(b[0] + oi, b[1] + oj);
               boolean in = ii >= 0 && ij >= 0 && ii < w && ij < l && cell[ii][ij] == 2;
               double dist = Fast.hypot(b[0] + i + 0.5 - fx, b[1] + j + 0.5 - fz);
               if (court && in && dist < dd) {
                  dd = dist;
                  door = new int[]{i, j, d};
               }
            }
         }
      }

      return door;
   }

   /**
    * The roofing of the castle's smaller buildings (the ranges along its wall, the well): its building's (the user,
    * 2026-10-28: "roofs of wallside structures of a desert castle should follow the roof pallete"), dark where it has none.
    */
   private Material roofing() {
      return this.shell == null ? Material.ROOF_DARK : this.shell.roofing();
   }

   private List<ChunkWork.Block> roomBlocks(int r, Room room, Side side, int[] b, int w, int l, int[][] cell, List<ChunkWork.Block> out, int y0, int eaves,
      int[] door, double doorT) {
      // The ladder up (two storeys): inside against the back wall, the one nearest the room's start.
      int[] ladder = null;
      if (room.storeys() == 2) {
         double sx = side.ax() + side.ux() * (room.from() + 1.5) + side.nx() * (this.half + 1.5);
         double sz = side.az() + side.uz() * (room.from() + 1.5) + side.nz() * (this.half + 1.5);
         double ld = Double.MAX_VALUE;
         for (int i = 0; i < w; i++) {
            for (int j = 0; j < l; j++) {
               if (cell[i][j] != 2) {
                  continue;
               }

               for (int d = 0; d < 4; d++) {
                  int bi = i + WAYS[d][0];
                  int bj = j + WAYS[d][1];
                  int fi = i - WAYS[d][0];
                  int fj = j - WAYS[d][1];
                  boolean back = bi >= 0 && bj >= 0 && bi < w && bj < l && cell[bi][bj] == 1;
                  boolean front = fi >= 0 && fj >= 0 && fi < w && fj < l && cell[fi][fj] == 2;
                  double dist = Fast.hypot(b[0] + i + 0.5 - sx, b[1] + j + 0.5 - sz);
                  if (back && front && dist < ld) {
                     ld = dist;
                     ladder = new int[]{i, j, (d + 2) % 4};
                  }
               }
            }
         }
      }

      java.util.Set<Integer> keep = new java.util.HashSet<>();
      if (door != null) {
         int ii = door[0] - WAYS[door[2]][0];
         int ij = door[1] - WAYS[door[2]][1];
         keep.add(ii * 256 + ij);
         for (int[] d : WAYS) {
            keep.add((ii + d[0]) * 256 + ij + d[1]);
         }
      }

      if (ladder != null) {
         keep.add(ladder[0] * 256 + ladder[1]);
         keep.add((ladder[0] + WAYS[ladder[2]][0]) * 256 + ladder[1] + WAYS[ladder[2]][1]);
      }

      int ci = 0;
      int cj = 0;
      int n = 0;
      List<int[]> balconies = room.kind() == LODGE ? this.balconyDoors(room, side, b, cell, door) : List.of();
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (cell[i][j] == 0) {
               continue;
            }

            int x = b[0] + i;
            int z = b[1] + j;
            double v = side.across(x + 0.5, z + 0.5) - this.half;
            double h = this.roof(room, v, side.along(x + 0.5, z + 0.5));
            int ry = y0 + (int)Math.floor(h);
            boolean slab = h - Math.floor(h) >= 0.5;
            out.add(new ChunkWork.Block(x, y0, z, cell[i][j] == 1 ? Material.WALL_DARK : Material.HOUSE_FLOOR));
            if (cell[i][j] == 1) {
               boolean courtFace = false;
               // (A corner of the walls: the court on two sides square to each other, no glass there, 0x.16.)
               boolean[] open = new boolean[4];
               for (int d = 0; d < 4; d++) {
                  open[d] = this.court(x + WAYS[d][0], z + WAYS[d][1]);
                  courtFace |= open[d];
               }

               boolean bend = (open[0] || open[2]) && (open[1] || open[3]);
               int t = (int)Math.floor(side.along(x + 0.5, z + 0.5));
               // (The court face's ends: its corner pillars, 0x.37.)
               double at = side.along(x + 0.5, z + 0.5);
               boolean corner = courtFace && (at - room.from() < 1.0 || room.to() - at < 1.0);
               boolean isDoor = door != null && door[0] == i && door[1] == j;
               for (int y = y0 + 1; y < ry; y++) {
                  int up = y - y0;
                  boolean byDoor = CLEARED && !Double.isNaN(doorT) && Math.abs(side.along(x + 0.5, z + 0.5) - doorT) < 1.6;
                  boolean window = courtFace && !isDoor && !byDoor && !corner && !bend && (room.storeys() == 1 && !CLEARED
                     ? Math.floorMod(t, 4) == 2 && up >= 2 && up <= eaves - 3
                     : Math.floorMod(t, 3) == 1 && (up == 2 || up == 3 || up == STOREY + 2 || up == STOREY + 3));
                  int[] onto = balcony(balconies, x, z);
                  boolean upper = up > STOREY && up <= STOREY + 3;
                  window &= !(upper && onto != null);
                  if (isDoor && (up == 1 || up == 2)) {
                     out.add(new ChunkWork.Block(x, y, z, up == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, door[2]));
                  } else if (onto != null && onto[0] == x && onto[1] == z && (up == STOREY + 1 || up == STOREY + 2)) {
                     out.add(new ChunkWork.Block(x, y, z, up == STOREY + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, onto[2]));
                  } else {
                     out.add(new ChunkWork.Block(x, y, z, window ? Material.WINDOW : this.rangeWall(v, up, t, courtFace, corner)));
                  }
               }
            } else {
               ci += i;
               cj += j;
               n++;
               if (room.storeys() == 2 && !(ladder != null && ladder[0] == i && ladder[1] == j)) {
                  out.add(new ChunkWork.Block(x, y0 + STOREY, z, Material.HOUSE_FLOOR));
               }
            }

            out.add(new ChunkWork.Block(x, ry, z, this.roofing(), Material.Shape.FULL, -1));
            if (slab) {
               out.add(new ChunkWork.Block(x, ry + 1, z, this.roofing(), Material.Shape.SLAB, -1));
            }
         }
      }

      // A gate lodge's balconies (PN-5, the user's "both faces"): before each upper door a deck two out and five wide on
      // corbels at its ends, a railing round it.
      for (int[] bd : balconies) {
         int[] f = WAYS[bd[2]];
         int[] across = WAYS[(bd[2] + 1) % 4];
         for (int k = 1; k <= 2; k++) {
            for (int s = -2; s <= 2; s++) {
               int x = bd[0] + f[0] * k + across[0] * s;
               int z = bd[1] + f[1] * k + across[1] * s;
               out.add(new ChunkWork.Block(x, y0 + STOREY, z, Material.HOUSE_FLOOR));
               if (Math.abs(s) == 2) {
                  out.add(new ChunkWork.Block(x, y0 + STOREY - 1, z, Material.WALL_DARK));
               }

               if (k == 2 || Math.abs(s) == 2) {
                  out.add(new ChunkWork.Block(x, y0 + STOREY + 1, z, Material.FIELD_FENCE));
               }
            }
         }
      }

      if (ladder != null) {
         for (int y = y0 + 1; y <= y0 + STOREY; y++) {
            out.add(new ChunkWork.Block(b[0] + ladder[0], y, b[1] + ladder[1], Material.LADDER, Material.Shape.FULL, ladder[2]));
         }
      }

      // The lights: hung over the room's middle on each storey.
      if (n > 0) {
         int[] m = this.nearestInside(cell, ci / (double)n, cj / (double)n, keep);
         if (m != null) {
            int x = b[0] + m[0];
            int z = b[1] + m[1];
            double v = side.across(x + 0.5, z + 0.5) - this.half;
            int ry = y0 + (int)Math.floor(this.roof(room, v, side.along(x + 0.5, z + 0.5)));
            if (room.storeys() == 2) {
               out.add(new ChunkWork.Block(x, y0 + STOREY - 1, z, Material.LANTERN_HANGING));
            }

            out.add(new ChunkWork.Block(x, ry - 1, z, Material.LANTERN_HANGING));
         }
      }

      List<ChunkWork.Thing> things = new ArrayList<>();
      this.kit(room, side, cell, b, door, keep, out, things);
      this.things.put(r, things);
      return out;
   }

   /** The garrison rooms' armour stands and frames (step F2), by room, set as their blocks are made. */
   private final java.util.concurrent.ConcurrentHashMap<Integer, List<ChunkWork.Thing>> things = new java.util.concurrent.ConcurrentHashMap<>();

   /** A room's armour stands and frames: read after its blocks are made (`BuildPlan.castleBlocks`), none before. */
   List<ChunkWork.Thing> roomThings(int r) {
      return this.things.getOrDefault(r, List.of());
   }

   /**
    * A range's wall block (step F, the user's pick "stone below, timber above"): the castle's stone up to the upper floor
    * and on the curtain wall's face; over it half-timbering, posts every three along the court face and at its corners,
    * the infill between. The old ranges all stone. The court face's ends its corner pillars (the 26th list's 0x.37, "the
    * corner pillars of any structure should be stone bricks/log wood/darker color"): the darker stone, a post in timber.
    */
   private Material rangeWall(double v, int up, int t, boolean courtFace, boolean corner) {
      if (corner) {
         return CLEARED && v >= 1.0 && up > STOREY ? Material.HOUSE_POST : Material.WALL_DARK;
      }

      if (!CLEARED || v < 1.0 || up <= STOREY) {
         return Material.WALL;
      }

      boolean post = courtFace ? Math.floorMod(t, 3) == 0 : v < 2.0 || v > DEPTH - 1.0;
      return post ? Material.HOUSE_POST : Material.HOUSE_UPPER;
   }

   /** Whether a block is the open court (inside the walls, in no range, off the walls). */
   boolean court(int x, int z) {
      if (!Shapes.inside(this.line, x + 0.5, z + 0.5) || this.roomAt(x, z) >= 0) {
         return false;
      }

      return this.edge(x + 0.5, z + 0.5) > this.half + 0.5;
   }

   private int[] nearestInside(int[][] cell, double ci, double cj, java.util.Set<Integer> keep) {
      int[] best = null;
      double bd = Double.MAX_VALUE;
      for (int i = 0; i < cell.length; i++) {
         for (int j = 0; j < cell[0].length; j++) {
            double d = Fast.hypot(i - ci, j - cj);
            if (cell[i][j] == 2 && !keep.contains(i * 256 + j) && d < bd) {
               bd = d;
               best = new int[]{i, j};
            }
         }
      }

      return best;
   }

   /** The kit's pieces. */
   private static final int K_BARREL = 0;
   private static final int K_CHEST = 1;
   private static final int K_SMOKER = 2;
   private static final int K_CAULDRON = 3;
   private static final int K_CRAFTING = 4;
   private static final int K_BED = 5;
   private static final int K_BOOKSHELF = 6;
   private static final int K_LECTERN = 7;
   private static final int K_HAY = 8;
   private static final int K_TROUGH = 9;
   private static final int K_ANVIL = 10;
   private static final int K_BLAST = 11;
   private static final int K_GRINDSTONE = 12;
   private static final int K_SMITHING = 13;
   private static final int K_TABLE = 14;
   private static final int K_BANNER = 15;
   private static final int K_BENCH = 16;
   /** An armour stand in armour (step F2: the barracks', the armoury's and the guardroom's), its tier by the castle. */
   private static final int K_STAND = 17;
   /** Step F4: the smithy's forge (an open fire against the wall), stores stacked two high (barrels, sacks), firewood. */
   private static final int K_FORGE = 18;
   private static final int K_BARRELS = 19;
   private static final int K_SACKS = 20;
   private static final int K_LOGS = 21;
   /** The smithy's tools and arms in frames over its kit (step F4). */
   private static final int[] SMITHY_GOODS = {Showcase.PICKAXE, Showcase.AXE, Showcase.SWORD, Showcase.SHOVEL, Showcase.HOE, Showcase.SHIELD};
   /** The frames' arms on the curtain wall over the garrison's kit (step F2), by kind. */
   private static final int[] BARRACKS_ARMS = {Showcase.SHIELD, Showcase.SWORD, Showcase.BOW, Showcase.SHIELD, Showcase.CROSSBOW};
   private static final int[] ARMOURY_ARMS = {Showcase.SWORD, Showcase.SHIELD, Showcase.BOW, Showcase.AXE, Showcase.CROSSBOW, Showcase.SHIELD, Showcase.HELMET};

   /** Each kind's kit, ground storey then upper. */
   private static int[] kit(int kind, int storey) {
      return switch (kind) {
         case KITCHEN -> storey == 0 ? new int[]{K_SMOKER, K_CAULDRON, K_BARREL, K_CRAFTING, K_SMOKER, K_BARREL, K_CHEST, K_BARREL}
            : new int[]{K_BARREL, K_CHEST, K_BARREL, K_HAY, K_BARREL, K_CHEST};
         case LORD -> storey == 0 ? new int[]{K_TABLE, K_BOOKSHELF, K_LECTERN, K_BOOKSHELF, K_CHEST, K_BOOKSHELF}
            : new int[]{K_BED, K_CHEST, K_BOOKSHELF, K_BANNER, K_BOOKSHELF};
         case CHAPEL -> new int[]{};
         case STABLES -> new int[]{K_HAY, K_TROUGH, K_HAY, K_BARREL, K_HAY, K_TROUGH, K_HAY, K_CHEST};
         // (Step F4: the forge first, against the curtain wall, the anvil and the furnaces by it; the smith's bed above.)
         case SMITHY -> storey == 0 && CLEARED ? new int[]{K_FORGE, K_ANVIL, K_BLAST, K_GRINDSTONE, K_SMITHING, K_BARREL, K_CHEST, K_LOGS, K_BLAST}
            : storey == 0 ? new int[]{K_ANVIL, K_BLAST, K_GRINDSTONE, K_SMITHING, K_BARREL, K_CHEST, K_BLAST}
            : new int[]{K_BED, K_CHEST, K_BED, K_BARREL};
         // (Step F2, BK-1: the garrison's hall below, a grindstone, tables, arrows in barrels, armour stands; the bunks
         // with a chest each above. A one-storey barracks of the old ranges: its bunks.)
         case BARRACKS -> storey == 0 && CLEARED ? new int[]{K_GRINDSTONE, K_TABLE, K_BARREL, K_STAND, K_TABLE, K_CHEST, K_STAND, K_BARREL, K_TABLE}
            : new int[]{K_BED, K_CHEST, K_BED, K_BED, K_CHEST, K_BED, K_BED, K_CHEST, K_BED};
         // (The armoury: armour stands by the castle's tier, a grindstone, chests and barrels of arms; more stores above.)
         case ARMOURY -> storey == 0 ? new int[]{K_STAND, K_STAND, K_GRINDSTONE, K_STAND, K_CHEST, K_STAND, K_STAND, K_BARREL, K_STAND}
            : new int[]{K_CHEST, K_STAND, K_BARREL, K_CHEST, K_STAND, K_BARREL};
         // (A guardroom by the gate: a table, a chest, a stand, arrows; bunks above.)
         case GUARDROOM -> storey == 0 ? new int[]{K_TABLE, K_CHEST, K_STAND, K_BARREL, K_TABLE}
            : new int[]{K_BED, K_CHEST, K_BED, K_BARREL};
         // (A gate lodge: the gatekeeper's room below, the porter's lodging above, PN-5.)
         case LODGE -> storey == 0 ? new int[]{K_TABLE, K_CHEST, K_STAND, K_BARREL, K_BOOKSHELF}
            : new int[]{K_BED, K_CHEST, K_TABLE, K_BOOKSHELF, K_BANNER};
         // (Step F4, the stores and the granary: barrels and sacks stacked two high, chests, firewood.)
         // (Hay, sacks of it, in half the places: "way more haystacks in food storage rooms", the 26th list's 0x.33.)
         case STORE -> CLEARED ? new int[]{K_SACKS, K_BARRELS, K_SACKS, K_CHEST, K_SACKS, K_LOGS, K_SACKS, K_BARRELS, K_SACKS, K_SACKS}
            : new int[]{K_BARREL, K_CHEST, K_HAY, K_BARREL, K_BARREL, K_CHEST, K_HAY, K_BARREL};
         default -> new int[]{};
      };
   }

   /**
    * A room's kit along its walls (the curtain wall's side first), off the door's way in and the ladder: by its kind;
    * the hall its high table on a dais at its start, the lord's chair, long tables with benches down its middle, banners
    * of the lord's colours on the walls, a hearth in the back wall; the chapel its altar and pews.
    */
   private void kit(Room room, Side side, int[][] cell, int[] b, int[] door, java.util.Set<Integer> keep, List<ChunkWork.Block> out,
      List<ChunkWork.Thing> things) {
      int w = cell.length;
      int l = cell[0].length;
      int y0 = this.base;
      java.util.Set<Integer> used = new java.util.HashSet<>(keep);
      if (room.kind() == HALL || room.kind() == CHAPEL) {
         this.hall(room, side, cell, b, used, out);
         return;
      }

      if (room.kind() == STABLES && CLEARED) {
         this.stables(room, side, cell, b, used, out, things);
         return;
      }

      for (int s = 0; s < room.storeys(); s++) {
         int fl = y0 + s * STOREY;
         java.util.Set<Integer> taken = new java.util.HashSet<>(used);
         // The places: inside blocks against a wall, the way they face (into the room), in order along the side.
         List<int[]> places = new ArrayList<>();
         for (int i = 0; i < w; i++) {
            for (int j = 0; j < l; j++) {
               if (cell[i][j] != 2 || taken.contains(i * 256 + j)) {
                  continue;
               }

               for (int d = 0; d < 4; d++) {
                  int bi = i + WAYS[d][0];
                  int bj = j + WAYS[d][1];
                  int fi = i - WAYS[d][0];
                  int fj = j - WAYS[d][1];
                  boolean back = bi >= 0 && bj >= 0 && bi < w && bj < l && cell[bi][bj] == 1;
                  boolean front = fi >= 0 && fj >= 0 && fi < w && fj < l && cell[fi][fj] == 2;
                  if (back && front) {
                     double v = side.across(b[0] + i + 0.5, b[1] + j + 0.5) - this.half;
                     places.add(new int[]{i, j, (d + 2) % 4, (int)Math.round(side.along(b[0] + i + 0.5, b[1] + j + 0.5) * 4) + (v < DEPTH / 2.0 ? 0 : 100000)});
                     break;
                  }
               }
            }
         }

         places.sort(java.util.Comparator.comparingInt(p -> p[3]));
         int[] items = kit(room.kind(), s);
         int k = 0;
         for (int[] p : places) {
            if (k >= items.length) {
               break;
            }

            int cellKey = p[0] * 256 + p[1];
            if (taken.contains(cellKey)) {
               continue;
            }

            int x = b[0] + p[0];
            int z = b[1] + p[1];
            int into = p[2];
            int item = items[k];
            if (item == K_BED && (room.kind() == BARRACKS || room.kind() == GUARDROOM)) {
               // (The garrison's: the user's bunk bed (0z.26, Bunk), against the curtain's side only, the block past its foot
               // kept clear, so the room's way stays open.)
               boolean fits = p[3] < 100000;
               for (int d = 0; d <= 4 && fits; d++) {
                  int bi = p[0] + WAYS[into][0] * d;
                  int bj = p[1] + WAYS[into][1] * d;
                  fits = bi >= 0 && bj >= 0 && bi < w && bj < l && cell[bi][bj] == 2 && !taken.contains(bi * 256 + bj);
               }
               if (!fits) {
                  continue;
               }

               out.addAll(Bunk.blocks(x, z, fl + 1, into));
               for (int d = 0; d <= 4; d++) {
                  taken.add((p[0] + WAYS[into][0] * d) * 256 + p[1] + WAYS[into][1] * d);
               }
            } else if (item == K_BED) {
               // (Its head against the wall, its foot a block into the room.)
               int fi = p[0] + WAYS[into][0];
               int fj = p[1] + WAYS[into][1];
               if (fi < 0 || fj < 0 || fi >= w || fj >= l || cell[fi][fj] != 2 || taken.contains(fi * 256 + fj)) {
                  continue;
               }

               int colour = room.kind() == LORD ? this.colour : 12;
               int toHead = (into + 2) % 4;
               out.add(new ChunkWork.Block(x, fl + 1, z, Material.BED_HEAD, Material.Shape.FULL, colour << 2 | toHead));
               out.add(new ChunkWork.Block(b[0] + fi, fl + 1, b[1] + fj, Material.BED_FOOT, Material.Shape.FULL, colour << 2 | toHead));
               taken.add(fi * 256 + fj);
            } else if (item == K_STAND) {
               int roll = Math.floorMod(x * 31 + z * 17 + fl * 7, 100);
               int set = room.kind() == ARMOURY && roll % 3 != 0 ? Showcase.ARMOUR : Showcase.ARMOUR_ARMED;
               things.add(new ChunkWork.Thing(ChunkWork.Thing.STAND, x, fl + 1, z, into, Showcase.item(set, Showcase.tier(this.capital, false, roll))));
            } else {
               this.piece(item, x, fl + 1, z, into, out);
            }

            // (Arms in frames on the curtain wall over the garrison's ground-storey kit, none over a piece two high or the
            // forge: steps F2, F4.)
            boolean tall = item == K_TABLE || item == K_FORGE || item == K_BARRELS || item == K_SACKS || item == K_LOGS;
            int[] arms = tall ? null : room.kind() == ARMOURY ? ARMOURY_ARMS
               : room.kind() == BARRACKS || room.kind() == GUARDROOM ? BARRACKS_ARMS : room.kind() == SMITHY ? SMITHY_GOODS : null;
            int bi = p[0] - WAYS[into][0];
            int bj = p[1] - WAYS[into][1];
            if (CLEARED && arms != null && s == 0 && side.across(b[0] + bi + 0.5, b[1] + bj + 0.5) - this.half < 1.0) {
               int roll = Math.floorMod(x * 13 + z * 29, 100);
               things.add(new ChunkWork.Thing(ChunkWork.Thing.FRAME, x, fl + 2, z, into,
                  Showcase.item(arms[Math.floorMod(x + z, arms.length)], Showcase.tier(this.capital, false, roll))));
            }

            taken.add(cellKey);
            // (A gap after each piece, so its front stays free.)
            for (int[] d : WAYS) {
               if (d[0] == WAYS[into][0] && d[1] == WAYS[into][1]) {
                  taken.add((p[0] + d[0]) * 256 + p[1] + d[1]);
               }
            }

            k++;
         }
      }
   }

   /**
    * Step F3 (CA-7; CASTLES.md §4, "Stables: stalls with gates, hay, troughs, horses, a tack room, a hay loft"): along
    * the curtain wall bays three along, the first the tack room (saddles and leads in frames on the wall, a chest, a
    * barrel) with a ladder up to the hay loft against the room's end, the others stalls two wide and three deep behind a
    * fence with a gate, hay and a trough at the back and a horse in each; the hay loft over the stalls (hay on it); the
    * aisle along the court face to the door.
    */
   /** A stable's bay along its wall: a partition and a stall three wide. */
   private static final int STALL = 4;

   private void stables(Room room, Side side, int[][] cell, int[] b, java.util.Set<Integer> used, List<ChunkWork.Block> out, List<ChunkWork.Thing> things) {
      int w = cell.length;
      int l = cell[0].length;
      int y0 = this.base;
      int toCourt = way(side.nx(), side.nz());
      int along = way(side.ux(), side.uz());
      // The bays counted on the grid along the axis nearest the wall, four blocks each, so every partition is one straight
      // row of blocks from the back wall to the stall's front (the user, 2026-10-20: "fences separating the horses should
      // be 1 straight line"), even where the wall runs at a slant.
      int first = Integer.MAX_VALUE;
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            double v = side.across(b[0] + i + 0.5, b[1] + j + 0.5) - this.half;
            if (cell[i][j] == 2 && !used.contains(i * 256 + j) && v < 4.0) {
               first = Math.min(first, (b[0] + i) * WAYS[along][0] + (b[1] + j) * WAYS[along][1]);
            }
         }
      }

      // (A stable under two bays long, at the end of a wall's run between towers: its bays all stalls, no tack room nor
      // loft ladder, so a horse stands in it.)
      int last = Integer.MIN_VALUE;
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            double v = side.across(b[0] + i + 0.5, b[1] + j + 0.5) - this.half;
            if (cell[i][j] == 2 && !used.contains(i * 256 + j) && v < 4.0) {
               last = Math.max(last, (b[0] + i) * WAYS[along][0] + (b[1] + j) * WAYS[along][1] - first);
            }
         }
      }

      boolean tack = (last + 1) / STALL >= 2;
      // (The ladder: in the tack room's bay against the room's end, the nearest its start.)
      int[] ladder = null;
      int nearest = Integer.MAX_VALUE;
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            int rel = (b[0] + i) * WAYS[along][0] + (b[1] + j) * WAYS[along][1] - first;
            double v = side.across(b[0] + i + 0.5, b[1] + j + 0.5) - this.half;
            int bi = i - WAYS[along][0];
            int bj = j - WAYS[along][1];
            if (tack && cell[i][j] == 2 && rel < 3 && v >= 2.0 && v < 4.0 && bi >= 0 && bj >= 0 && bi < w && bj < l && cell[bi][bj] == 1 && rel < nearest) {
               nearest = rel;
               ladder = new int[]{i, j};
            }
         }
      }

      int horses = 0;
      // (A line one block thick on the grid, measured across the wall: 1 square to it, to 1.41 slanted; the stalls' fronts
      // that thick, so no gap opens between their blocks where the wall runs at a slant.)
      double band = Math.abs(side.ux()) + Math.abs(side.uz());
      // (Each stall's horse: its best place, by bay, {x, z, score}: the stall's middle, a block or more off the manger.)
      java.util.Map<Integer, int[]> stall = new java.util.HashMap<>();
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (cell[i][j] != 2 || used.contains(i * 256 + j)) {
               continue;
            }

            int x = b[0] + i;
            int z = b[1] + j;
            double v = side.across(x + 0.5, z + 0.5) - this.half;
            if (v >= 4.0 + band) {
               continue;
            }

            // (Bays four along: a stall three wide for each horse behind a partition, the user's "there should be some fences
            // or something between horses separating them" and "each horse's stall walled off completely", 2026-10-20.)
            int rel = x * WAYS[along][0] + z * WAYS[along][1] - first;
            int bay = Math.floorDiv(rel, STALL);
            int at = Math.floorMod(rel, STALL);
            if (ladder != null && ladder[0] == i && ladder[1] == j) {
               for (int y = y0 + 1; y <= y0 + 4; y++) {
                  out.add(new ChunkWork.Block(x, y, z, Material.LADDER, Material.Shape.FULL, along));
               }

               continue;
            }

            // The hay loft over the stalls and their fronts, hay on it.
            out.add(new ChunkWork.Block(x, y0 + 4, z, Material.HOUSE_FLOOR));
            if (v < 3.0 && (bay >= 1 || !tack) && at != 0 && Math.floorMod(i + j, 2) == 0) {
               out.add(new ChunkWork.Block(x, y0 + 5, z, Material.HAY));
            }

            if (bay == 0 && tack) {
               // The tack room: a chest and a barrel at the back, saddles and leads in frames on the wall over them.
               if (v < 2.0) {
                  out.add(new ChunkWork.Block(x, y0 + 1, z, at == 1 ? Material.CHEST : Material.BARREL, Material.Shape.FULL, toCourt));
                  things.add(new ChunkWork.Thing(ChunkWork.Thing.FRAME, x, y0 + 2, z, toCourt, Showcase.item(at == 1 ? Showcase.SADDLE : Showcase.LEAD, 0)));
               }

               continue;
            }

            if (v >= 4.0) {
               // The stall's front: a fence, a gate in its middle (before the horse) onto the aisle.
               out.add(new ChunkWork.Block(x, y0 + 1, z, at == 2 ? Material.BALCONY_GATE : Material.TIMBER_RAIL, Material.Shape.FULL, toCourt));
            } else if (at == 0) {
               // (The partition between two stalls: planks two high, a fence over them, back wall to front, straight.)
               out.add(new ChunkWork.Block(x, y0 + 1, z, Material.TIMBER));
               out.add(new ChunkWork.Block(x, y0 + 2, z, Material.TIMBER));
               out.add(new ChunkWork.Block(x, y0 + 3, z, Material.TIMBER_RAIL));
            } else if (v < 2.0) {
               // At the stall's back its hay and, before the horse, its trough.
               out.add(new ChunkWork.Block(x, y0 + 1, z, at == 2 ? Material.TROUGH : Material.HAY));
            } else if (v >= 2.0) {
               // (One horse a stall: in its middle, a block off the manger, its body, about a block and a half square, clear
               // of the hay, the trough and the partitions where it fits, 0x.34's "the horses are dieing from being in a
               // tight space".)
               int score = (at == 2 ? 4 : 0) + (v >= 3.0 ? 2 : 0);
               int[] best = stall.get(bay);
               if (best == null || score > best[2]) {
                  stall.put(bay, new int[]{x, z, score});
               }
            }
         }
      }

      for (java.util.Map.Entry<Integer, int[]> e : new java.util.TreeMap<>(stall).entrySet()) {
         if (e.getKey() >= 1 || !tack) {
            things.add(new ChunkWork.Thing(ChunkWork.Thing.ANIMAL, e.getValue()[0], y0 + 1, e.getValue()[1], (toCourt + 2) % 4, ChunkWork.Thing.HORSE));
            horses++;
         }
      }
   }

   /** One kit piece at x, y, z facing `into`. */
   private void piece(int item, int x, int y, int z, int into, List<ChunkWork.Block> out) {
      switch (item) {
         case K_BARREL -> out.add(new ChunkWork.Block(x, y, z, Material.BARREL));
         case K_CHEST -> out.add(new ChunkWork.Block(x, y, z, Material.CHEST, Material.Shape.FULL, into));
         case K_SMOKER -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(1, into)));
         case K_CAULDRON -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(7, into)));
         case K_CRAFTING -> out.add(new ChunkWork.Block(x, y, z, Material.CRAFTING_TABLE));
         case K_BOOKSHELF -> {
            out.add(new ChunkWork.Block(x, y, z, Material.BOOKSHELF));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.BOOKSHELF));
         }
         case K_LECTERN -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(8, into)));
         case K_HAY -> out.add(new ChunkWork.Block(x, y, z, Material.HAY));
         case K_FORGE -> out.add(new ChunkWork.Block(x, y, z, Material.FIRE_BASKET));
         case K_BARRELS -> {
            out.add(new ChunkWork.Block(x, y, z, Material.BARREL));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.BARREL));
         }
         case K_SACKS -> {
            out.add(new ChunkWork.Block(x, y, z, Material.HAY));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.HAY));
         }
         case K_LOGS -> {
            out.add(new ChunkWork.Block(x, y, z, Material.LOG_STACK, Material.Shape.FULL, into % 2 == 1 ? 2 : 1));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.LOG_STACK, Material.Shape.FULL, into % 2 == 1 ? 2 : 1));
         }
         case K_TROUGH -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(7, into)));
         case K_ANVIL -> out.add(new ChunkWork.Block(x, y, z, Material.ANVIL, Material.Shape.FULL, into));
         case K_BLAST -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(0, into)));
         case K_GRINDSTONE -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(12, into)));
         case K_SMITHING -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(11, into)));
         case K_TABLE -> {
            out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
         }
         case K_BANNER -> out.add(new ChunkWork.Block(x, y + 2, z, Material.WALL_BANNER, Material.Shape.FULL, this.colour << 2 | into));
         default -> {
         }
      }
   }

   /**
    * The great hall (CK-5) or the chapel: the room's line down its middle; the hall's dais (a step up) at its start with
    * the lord's chair, banners of his colours along both walls, long tables with benches down the middle, a hearth in
    * the back wall, a carpet from the door; the chapel's altar with candles at its start, pews facing it.
    */
   private void hall(Room room, Side side, int[][] cell, int[] b, java.util.Set<Integer> used, List<ChunkWork.Block> out) {
      int y0 = this.base;
      int w = cell.length;
      int l = cell[0].length;
      double midV = this.half + DEPTH / 2.0;
      boolean chapel = room.kind() == CHAPEL;
      int toStart = way(-side.ux(), -side.uz());
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (cell[i][j] != 2 || used.contains(i * 256 + j)) {
               continue;
            }

            int x = b[0] + i;
            int z = b[1] + j;
            double t = side.along(x + 0.5, z + 0.5) - room.from();
            double v = side.across(x + 0.5, z + 0.5);
            double off = v - midV;
            double long_ = room.to() - room.from();
            if (t < 3.5) {
               // The dais (the hall's) or the sanctuary: a block up, a slab's step before it; the chair or the altar on
               // its middle.
               boolean step = t >= 2.5;
               out.add(new ChunkWork.Block(x, y0 + 1, z, chapel ? Material.WALL : Material.STAIR_WOOD, step ? Material.Shape.SLAB : Material.Shape.FULL, -1));
               if (step) {
                  continue;
               }

               if (t >= 1.0 && t < 2.0 && Math.abs(off) < 0.75) {
                  if (chapel) {
                     out.add(new ChunkWork.Block(x, y0 + 2, z, Material.WALL));
                     out.add(new ChunkWork.Block(x, y0 + 3, z, Material.CANDLE, Material.Shape.FULL, 3));
                  } else {
                     // (The lord's chair, its back to the hall's end.)
                     out.add(new ChunkWork.Block(x, y0 + 2, z, Material.STAIR_WOOD, Material.Shape.STAIRS, toStart));
                  }
               } else if (!chapel && t >= 1.0 && t < 2.0 && Math.abs(off) < 2.0) {
                  // (The high table either side of the chair.)
                  out.add(new ChunkWork.Block(x, y0 + 2, z, Material.TABLE));
                  out.add(new ChunkWork.Block(x, y0 + 3, z, Material.TABLE_TOP));
               }

               continue;
            }

            if (chapel) {
               // Pews in rows facing the altar, an aisle down the middle.
               if (Math.floorMod((int)Math.floor(t), 2) == 0 && Math.abs(off) >= 1.0 && t < long_ - 2.0) {
                  out.add(new ChunkWork.Block(x, y0 + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (toStart + 2) % 4));
               }

               continue;
            }

            if (t < long_ - 2.0 && Math.abs(off) < 0.75) {
               // The long tables down the middle (a gap every eight blocks to pass), their benches either side.
               if (Math.floorMod((int)Math.floor(t), 8) != 7) {
                  out.add(new ChunkWork.Block(x, y0 + 1, z, Material.TABLE));
                  out.add(new ChunkWork.Block(x, y0 + 2, z, Material.TABLE_TOP));
               }
            } else if (t < long_ - 2.0 && Math.abs(off) >= 0.75 && Math.abs(off) < 1.75 && Math.floorMod((int)Math.floor(t), 8) != 7) {
               int toTable = way(-side.nx() * Math.signum(off), -side.nz() * Math.signum(off));
               out.add(new ChunkWork.Block(x, y0 + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (toTable + 2) % 4));
            } else {
               // The carpet of the lord's colour on the rest of the floor near the middle.
               if (Math.abs(off) < 2.75) {
                  out.add(new ChunkWork.Block(x, y0 + 1, z, Material.CARPET, Material.Shape.FULL, this.colour));
               }
            }
         }
      }

      // Banners along the walls (every third block, where a wall stands behind), and the hearth in the back wall.
      int hearthT = (int)Math.round((room.to() - room.from()) / 2.0);
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (cell[i][j] != 2 || used.contains(i * 256 + j)) {
               continue;
            }

            int x = b[0] + i;
            int z = b[1] + j;
            int t = (int)Math.floor(side.along(x + 0.5, z + 0.5) - room.from());
            for (int d = 0; d < 4; d++) {
               int bi = i + WAYS[d][0];
               int bj = j + WAYS[d][1];
               if (bi < 0 || bj < 0 || bi >= w || bj >= l || cell[bi][bj] != 1) {
                  continue;
               }

               double v = side.across(x + 0.5, z + 0.5) - this.half;
               boolean back = v < DEPTH / 2.0;
               if (!chapel && back && t == hearthT) {
                  out.add(new ChunkWork.Block(b[0] + bi, y0 + 1, b[1] + bj, Material.CAMPFIRE));
               } else if (!chapel && t >= 4 && Math.floorMod(t, 3) == 0) {
                  out.add(new ChunkWork.Block(x, y0 + 4, z, Material.WALL_BANNER, Material.Shape.FULL, this.colour << 2 | (d + 2) % 4));
               }

               break;
            }
         }
      }
   }

   /** {minX, minZ, maxX, maxZ} of the keep's blocks (its forebuilding with it). */
   int[] keepBox() {
      Keep k = this.keep;
      int r = (int)Math.ceil(k.half() * 1.5) + 9;
      return new int[]{(int)Math.floor(k.x()) - r, (int)Math.floor(k.z()) - r, (int)Math.floor(k.x()) + r, (int)Math.floor(k.z()) + r};
   }

   /** Whether a block is the keep's (its tower and, a tower keep's, its corner turrets), by the keep's kind. */
   private boolean inKeep(int x, int z) {
      Keep k = this.keep;
      double dx = x + 0.5 - k.x();
      double dz = z + 0.5 - k.z();
      if (k.kind() != SQUARE) {
         return Fast.hypot(dx, dz) <= k.half() + 0.5;
      }

      double a = dx * k.ux() + dz * k.uz();
      double c = -dx * k.uz() + dz * k.ux();
      if (Math.abs(a) <= k.half() + 0.5 && Math.abs(c) <= k.half() + 0.5) {
         return true;
      }

      for (int sa = -1; sa <= 1; sa += 2) {
         for (int sc = -1; sc <= 1; sc += 2) {
            if (Fast.hypot(a - sa * k.half(), c - sc * k.half()) <= 2.6) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether a block is a corner turret's (it rises over the keep's battlements). */
   private boolean turret(int x, int z) {
      Keep k = this.keep;
      if (k.kind() != SQUARE) {
         return false;
      }

      double dx = x + 0.5 - k.x();
      double dz = z + 0.5 - k.z();
      double a = dx * k.ux() + dz * k.uz();
      double c = -dx * k.uz() + dz * k.ux();
      for (int sa = -1; sa <= 1; sa += 2) {
         for (int sc = -1; sc <= 1; sc += 2) {
            if (Fast.hypot(a - sa * k.half(), c - sc * k.half()) <= 2.6) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether a block is the forebuilding's (a tower keep's: a two-storey block before its face toward the gate). */
   private boolean inFore(int x, int z) {
      Keep k = this.keep;
      if (k.kind() == BERGFRIED) {
         return false;
      }

      double dx = x + 0.5 - k.x();
      double dz = z + 0.5 - k.z();
      double a = dx * k.ux() + dz * k.uz();
      double c = -dx * k.uz() + dz * k.ux();
      return a > k.half() - 0.5 && a <= k.half() + FORE && Math.abs(c) <= 2.5;
   }

   /** A forebuilding's reach out from the keep's face. */
   static final int FORE = 5;

   /**
    * The keep's blocks, whole. A tower keep: walls of the castle's dark stone, a floor a storey apart, arrow slits on its
    * faces, a ladder up its inside, a flat roof behind battlements with the lord's banner on a pole, its corner turrets
    * rising over them (the square keep's); its door a storey up, reached through the forebuilding (a door at the foot,
    * a ladder up inside it). A Bergfried: a tall round tower, its door at the foot, under a cone of tiles. Inside: stores
    * and a well at the bottom, a guard room, the lord's room, a chapel, the garrison's beds at the top.
    */
   List<ChunkWork.Block> keepBlocks() {
      Keep k = this.keep;
      List<ChunkWork.Block> out = new ArrayList<>();
      if (k == null) {
         return out;
      }

      int[] box = this.keepBox();
      int y0 = this.base;
      int top = y0 + k.storeys() * STOREY;
      int w = box[2] - box[0] + 1;
      int l = box[3] - box[1] + 1;
      // 0 none, 1 wall, 2 inside; the forebuilding apart (3 wall, 4 inside).
      int[][] cell = new int[w][l];
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            int x = box[0] + i;
            int z = box[1] + j;
            if (this.inKeep(x, z)) {
               boolean wall = false;
               for (int[] d : WAYS) {
                  wall |= !this.inKeep(x + d[0], z + d[1]);
               }

               // (A turret is solid below the battlements: its round reads from outside.)
               cell[i][j] = wall || this.turret(x, z) ? 1 : 2;
            } else if (this.inFore(x, z)) {
               boolean wall = false;
               for (int[] d : WAYS) {
                  wall |= !this.inFore(x + d[0], z + d[1]) && !this.inKeep(x + d[0], z + d[1]);
               }

               cell[i][j] = wall ? 3 : 4;
            }
         }
      }

      // The way in: the forebuilding's door at its foot (its face toward the gate), the keep's door a storey up from
      // it; a Bergfried's door at its foot toward the gate.
      int front = way(k.ux(), k.uz());
      int[] outerDoor = null;
      int[] keepDoor = null;
      double bestO = Double.MAX_VALUE;
      double bestK = Double.MAX_VALUE;
      double ox = k.x() + k.ux() * (k.half() + FORE);
      double oz = k.z() + k.uz() * (k.half() + FORE);
      double kx = k.x() + k.ux() * k.half();
      double kz = k.z() + k.uz() * k.half();
      for (int i = 1; i < w - 1; i++) {
         for (int j = 1; j < l - 1; j++) {
            int fi = i + WAYS[front][0];
            int fj = j + WAYS[front][1];
            int bi = i - WAYS[front][0];
            int bj = j - WAYS[front][1];
            double dO = Fast.hypot(box[0] + i + 0.5 - ox, box[1] + j + 0.5 - oz);
            double dK = Fast.hypot(box[0] + i + 0.5 - kx, box[1] + j + 0.5 - kz);
            int wallKind = k.kind() == BERGFRIED ? 1 : 3;
            int inKind = k.kind() == BERGFRIED ? 2 : 4;
            if (cell[i][j] == wallKind && cell[fi][fj] == 0 && cell[bi][bj] == inKind && dO < bestO) {
               bestO = dO;
               outerDoor = new int[]{i, j};
            }

            if (k.kind() != BERGFRIED && cell[i][j] == 1 && cell[fi][fj] == 4 && cell[bi][bj] == 2 && dK < bestK) {
               bestK = dK;
               keepDoor = new int[]{i, j};
            }
         }
      }

      // The ladder up the keep: inside against its back wall (away from the gate), and the forebuilding's against the
      // keep's face beside the door.
      int back = (front + 2) % 4;
      int[] ladder = null;
      double bestL = Double.MAX_VALUE;
      double lx = k.x() - k.ux() * (k.half() - 1.5);
      double lz = k.z() - k.uz() * (k.half() - 1.5);
      for (int i = 1; i < w - 1; i++) {
         for (int j = 1; j < l - 1; j++) {
            if (cell[i][j] != 2) {
               continue;
            }

            for (int d = 0; d < 4; d++) {
               int bi = i + WAYS[d][0];
               int bj = j + WAYS[d][1];
               int fi = i - WAYS[d][0];
               int fj = j - WAYS[d][1];
               double dl = Fast.hypot(box[0] + i + 0.5 - lx, box[1] + j + 0.5 - lz);
               if (cell[bi][bj] == 1 && cell[fi][fj] == 2 && dl < bestL) {
                  bestL = dl;
                  ladder = new int[]{i, j, (d + 2) % 4};
               }
            }
         }
      }

      int[] foreLadder = null;
      if (keepDoor != null) {
         for (int side : new int[]{1, -1}) {
            int perp = (front + (side > 0 ? 1 : 3)) % 4;
            int i = keepDoor[0] + WAYS[front][0] + WAYS[perp][0];
            int j = keepDoor[1] + WAYS[front][1] + WAYS[perp][1];
            if (foreLadder == null && i > 0 && j > 0 && i < w - 1 && j < l - 1 && cell[i][j] == 4 && cell[i - WAYS[front][0]][j - WAYS[front][1]] == 1) {
               foreLadder = new int[]{i, j, front};
            }
         }
      }

      int roofTop = k.kind() == BERGFRIED ? top : top;
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            int x = box[0] + i;
            int z = box[1] + j;
            int c = cell[i][j];
            if (c == 0) {
               continue;
            }

            if (c == 1 || c == 2) {
               out.add(new ChunkWork.Block(x, y0, z, c == 1 ? Material.WALL_DARK : Material.HOUSE_FLOOR));
               boolean doorHere = outerDoor != null && k.kind() == BERGFRIED && outerDoor[0] == i && outerDoor[1] == j;
               boolean keepDoorHere = keepDoor != null && keepDoor[0] == i && keepDoor[1] == j;
               for (int y = y0 + 1; y <= top; y++) {
                  int up = y - y0;
                  if (c == 1) {
                     // Arrow slits: on the blocks of each face nearest its middle, two high in each storey.
                     boolean slit = this.slit(x, z) && Math.floorMod(up, STOREY) >= 2 && Math.floorMod(up, STOREY) <= 3 && up > STOREY;
                     if (doorHere && (up == 1 || up == 2)) {
                        out.add(new ChunkWork.Block(x, y, z, up == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, front));
                     } else if (keepDoorHere && (up == STOREY + 1 || up == STOREY + 2)) {
                        out.add(new ChunkWork.Block(x, y, z, up == STOREY + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, front));
                     } else {
                        out.add(new ChunkWork.Block(x, y, z, slit ? Material.WINDOW : Material.WALL_DARK));
                     }
                  } else if (up % STOREY == 0 && !(ladder != null && ladder[0] == i && ladder[1] == j)) {
                     out.add(new ChunkWork.Block(x, y, z, k.kind() == BERGFRIED && y == top ? Material.HOUSE_FLOOR : up == k.storeys() * STOREY ? Material.WALKWAY : Material.HOUSE_FLOOR));
                  }
               }

               if (k.kind() == BERGFRIED) {
                  continue;
               }

               // The battlements over the walls; the turrets three higher with their own.
               if (c == 1) {
                  boolean tur = this.turret(x, z);
                  int crown = tur ? top + 3 : top;
                  for (int y = top + 1; y <= crown; y++) {
                     out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
                  }

                  if (Math.floorMod(x + z, 2) == 0) {
                     out.add(new ChunkWork.Block(x, crown + 1, z, Material.WALL_DARK));
                  }
               }
            } else {
               // The forebuilding: two storeys, a floor at the keep's door, a flat roof behind battlements.
               int foreTop = y0 + STOREY * 2;
               out.add(new ChunkWork.Block(x, y0, z, c == 3 ? Material.WALL_DARK : Material.HOUSE_FLOOR));
               boolean doorHere = outerDoor != null && outerDoor[0] == i && outerDoor[1] == j;
               for (int y = y0 + 1; y <= foreTop; y++) {
                  int up = y - y0;
                  if (c == 3) {
                     if (doorHere && (up == 1 || up == 2)) {
                        out.add(new ChunkWork.Block(x, y, z, up == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, front));
                     } else {
                        out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
                     }
                  } else if (up == STOREY && !(foreLadder != null && foreLadder[0] == i && foreLadder[1] == j)) {
                     out.add(new ChunkWork.Block(x, y, z, Material.HOUSE_FLOOR));
                  } else if (up == STOREY * 2) {
                     out.add(new ChunkWork.Block(x, y, z, Material.WALKWAY));
                  }
               }

               if (c == 3 && Math.floorMod(x + z, 2) == 0) {
                  out.add(new ChunkWork.Block(x, foreTop + 1, z, Material.WALL_DARK));
               } else if (c == 3) {
                  out.add(new ChunkWork.Block(x, foreTop + 1, z, Material.WALL_DARK, Material.Shape.SLAB, -1));
               }
            }
         }
      }

      if (ladder != null) {
         for (int y = y0 + 1; y <= top; y++) {
            out.add(new ChunkWork.Block(box[0] + ladder[0], y, box[1] + ladder[1], Material.LADDER, Material.Shape.FULL, ladder[2]));
         }

      }

      if (foreLadder != null) {
         for (int y = y0 + 1; y <= y0 + STOREY; y++) {
            out.add(new ChunkWork.Block(box[0] + foreLadder[0], y, box[1] + foreLadder[1], Material.LADDER, Material.Shape.FULL, foreLadder[2]));
         }
      }

      // A Bergfried's cone of tiles over its top, its eaves a block out.
      if (k.kind() == BERGFRIED) {
         double r = k.half() + 1.0;
         for (int i = 0; i < w; i++) {
            for (int j = 0; j < l; j++) {
               double d = Fast.hypot(box[0] + i + 0.5 - k.x(), box[1] + j + 0.5 - k.z());
               if (d > r + 0.5) {
                  continue;
               }

               double h = (r + 0.5 - d) * 1.6;
               int hy = (int)Math.floor(h);
               for (int y = top + 1; y <= top + hy; y++) {
                  out.add(new ChunkWork.Block(box[0] + i, y, box[1] + j, Material.ROOF_DARK));
               }

               if (h - hy >= 0.5) {
                  out.add(new ChunkWork.Block(box[0] + i, top + hy + 1, box[1] + j, Material.ROOF_DARK, Material.Shape.SLAB, -1));
               }
            }
         }
      } else {
         // The lord's banner on a pole in the middle of the roof.
         int px = (int)Math.floor(k.x());
         int pz = (int)Math.floor(k.z());
         for (int y = top + 1; y <= top + 4; y++) {
            out.add(new ChunkWork.Block(px, y, pz, Material.FIELD_FENCE));
         }

         out.add(new ChunkWork.Block(px, top + 5, pz, Material.BANNER, Material.Shape.FULL, this.colour * 16 + Math.floorMod(front * 4, 16)));
      }

      this.keepKit(k, cell, box, ladder, keepDoor, outerDoor, out);
      return out;
   }

   /** Whether a keep's wall block takes an arrow slit (the blocks nearest each face's middle, four ways round). */
   private boolean slit(int x, int z) {
      Keep k = this.keep;
      double dx = x + 0.5 - k.x();
      double dz = z + 0.5 - k.z();
      double a = dx * k.ux() + dz * k.uz();
      double c = -dx * k.uz() + dz * k.ux();
      return Math.abs(a) < 0.71 || Math.abs(c) < 0.71;
   }

   /** The keep's storeys' kit: stores and a well, the guards, the lord, a chapel, the garrison; a lantern on each. */
   private void keepKit(Keep k, int[][] cell, int[] box, int[] ladder, int[] keepDoor, int[] outerDoor, List<ChunkWork.Block> out) {
      int w = cell.length;
      int l = cell[0].length;
      java.util.Set<Integer> keep = new java.util.HashSet<>();
      if (ladder != null) {
         keep.add(ladder[0] * 256 + ladder[1]);
         keep.add((ladder[0] + WAYS[ladder[2]][0]) * 256 + ladder[1] + WAYS[ladder[2]][1]);
      }

      for (int[] door : new int[][]{keepDoor, outerDoor}) {
         if (door == null) {
            continue;
         }

         for (int[] d : WAYS) {
            keep.add((door[0] + d[0]) * 256 + door[1] + d[1]);
            keep.add((door[0] + 2 * d[0]) * 256 + door[1] + 2 * d[1]);
         }
      }

      int[][] kits = {
         {K_BARREL, K_CHEST, K_BARREL, K_HAY, K_BARREL, K_CHEST, K_BARREL},
         {K_TABLE, K_BANNER, K_CHEST, K_BANNER, K_BARREL, K_BANNER},
         {K_BED, K_CHEST, K_BOOKSHELF, K_BANNER, K_BOOKSHELF, K_LECTERN},
         {K_BENCH, K_BENCH, K_BANNER, K_BENCH, K_BENCH},
         {K_BED, K_CHEST, K_BED, K_BED, K_CHEST, K_BED},
         {K_BED, K_CHEST, K_BED, K_BARREL}};
      double ci = k.x() - box[0] - 0.5;
      double cj = k.z() - box[1] - 0.5;
      for (int s = 0; s < k.storeys(); s++) {
         int fl = this.base + s * STOREY;
         java.util.Set<Integer> taken = new java.util.HashSet<>(keep);
         List<int[]> places = new ArrayList<>();
         for (int i = 1; i < w - 1; i++) {
            for (int j = 1; j < l - 1; j++) {
               if (cell[i][j] != 2 || taken.contains(i * 256 + j)) {
                  continue;
               }

               for (int d = 0; d < 4; d++) {
                  int bi = i + WAYS[d][0];
                  int bj = j + WAYS[d][1];
                  int fi = i - WAYS[d][0];
                  int fj = j - WAYS[d][1];
                  if (cell[bi][bj] == 1 && cell[fi][fj] == 2) {
                     places.add(new int[]{i, j, (d + 2) % 4, (int)Math.round(Math.atan2(j - cj, i - ci) * 1000)});
                     break;
                  }
               }
            }
         }

         places.sort(java.util.Comparator.comparingInt(p -> p[3]));
         int[] items = kits[Math.min(s, kits.length - 1)];
         if (s == 3 && k.kind() != BERGFRIED) {
            // (The chapel's altar: on the floor's middle block.)
            int[] m = this.nearestInside(cell, ci, cj, taken);
            if (m != null) {
               out.add(new ChunkWork.Block(box[0] + m[0], fl + 1, box[1] + m[1], Material.WALL));
               out.add(new ChunkWork.Block(box[0] + m[0], fl + 2, box[1] + m[1], Material.CANDLE, Material.Shape.FULL, 3));
               taken.add(m[0] * 256 + m[1]);
            }
         }

         int n = 0;
         for (int[] p : places) {
            if (n >= items.length || taken.contains(p[0] * 256 + p[1])) {
               continue;
            }

            int x = box[0] + p[0];
            int z = box[1] + p[1];
            int item = items[n];
            if (item == K_BED) {
               int fi = p[0] + WAYS[p[2]][0];
               int fj = p[1] + WAYS[p[2]][1];
               if (cell[fi][fj] != 2 || taken.contains(fi * 256 + fj)) {
                  continue;
               }

               int colour = s == 2 ? this.colour : 12;
               int toHead = (p[2] + 2) % 4;
               out.add(new ChunkWork.Block(x, fl + 1, z, Material.BED_HEAD, Material.Shape.FULL, colour << 2 | toHead));
               out.add(new ChunkWork.Block(box[0] + fi, fl + 1, box[1] + fj, Material.BED_FOOT, Material.Shape.FULL, colour << 2 | toHead));
               taken.add(fi * 256 + fj);
            } else if (item == K_BENCH) {
               out.add(new ChunkWork.Block(x, fl + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (p[2] + 2) % 4));
            } else {
               this.piece(item, x, fl + 1, z, p[2], out);
            }

            taken.add(p[0] * 256 + p[1]);
            taken.add((p[0] + WAYS[p[2]][0]) * 256 + p[1] + WAYS[p[2]][1]);
            n++;
         }

         // The well at the bottom: water down three in the floor's middle; a lantern hung on every storey.
         int[] m = this.nearestInside(cell, ci, cj, taken);
         if (m != null) {
            if (s == 0) {
               for (int y = fl; y >= fl - 2; y--) {
                  out.add(new ChunkWork.Block(box[0] + m[0], y, box[1] + m[1], Material.WATER));
               }
            }

            out.add(new ChunkWork.Block(box[0] + m[0], fl + STOREY - 1, box[1] + m[1], Material.LANTERN_HANGING));
         }
      }
   }

   /**
    * Every castle ward cleared of the old keep, ranges along the walls, palace, tiltyard and well (the user, 2026-10-19:
    * "clear them now", then "i still see some old structures inside of some castles", towns' and market towns'): the
    * polygon castle stands there instead (`PolygonCastle`), the ranges along the walls come back redone (step F). The old
    * pieces' code goes in the clean-up after P2.
    */
   static final boolean CLEARED = true;

   /** The key of the gate's dressing among a castle's blocks. */
   static final int GATE_BLOCKS = 9997;

   /** {minX, minZ, maxX, maxZ} of the gate's dressing. */
   int[] gateBox() {
      WallLayout.Gate g = this.gateway;
      int r = (int)Math.ceil(g.half() + this.half + 4.0);
      return new int[]{(int)Math.floor(g.x()) - r, (int)Math.floor(g.z()) - r, (int)Math.floor(g.x()) + r, (int)Math.floor(g.z()) + r};
   }

   /**
    * The castle's gate dressed (CK-8; the user: "we already have gatehouse for castles i think, so just decorate it"):
    * over the arch on the outer face a gallery standing out on corbels (machicolations), battlemented; under it two
    * banners of the lord's colours either side of the arch's middle.
    */
   List<ChunkWork.Block> gateBlocks() {
      List<ChunkWork.Block> out = new ArrayList<>();
      WallLayout.Gate g = this.gateway;
      if (g == null) {
         return out;
      }

      // The way out: across the wall, away from the court.
      double px = -g.dz();
      double pz = g.dx();
      if (Shapes.inside(this.line, g.x() + px * 6.0, g.z() + pz * 6.0)) {
         px = -px;
         pz = -pz;
      }

      int outward = way(px, pz);
      int inward = (outward + 2) % 4;
      int archTop = g.floor() + g.height();
      int gallery = Math.max(archTop + 3, this.walk - 1);
      int[] box = this.gateBox();
      for (int x = box[0]; x <= box[2]; x++) {
         for (int z = box[1]; z <= box[3]; z++) {
            double rx = x + 0.5 - g.x();
            double rz = z + 0.5 - g.z();
            double a = rx * g.dx() + rz * g.dz();
            double c = rx * px + rz * pz;
            // (The block just outside the wall's outer face, across the arch and a block either side.)
            if (Math.abs(a) > g.half() + 1.0 || c <= this.half || c > this.half + 1.0) {
               continue;
            }

            out.add(new ChunkWork.Block(x, gallery, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, inward));
            out.add(new ChunkWork.Block(x, gallery + 1, z, Material.WALL_DARK));
            out.add(new ChunkWork.Block(x, gallery + 2, z, Material.WALL_DARK));
            if (Math.floorMod(x + z, 2) == 0) {
               out.add(new ChunkWork.Block(x, gallery + 3, z, Material.WALL_DARK));
            }

            if (Math.abs(Math.abs(a) - 1.5) < 0.5) {
               out.add(new ChunkWork.Block(x, gallery - 1, z, Material.WALL_BANNER, Material.Shape.FULL, this.colour << 2 | outward));
            }
         }
      }

      return out;
   }

   /** The keys of the palace's and the tiltyard's blocks. */
   static final int PALACE_BLOCKS = 9996;
   static final int YARD_BLOCKS = 9995;

   /** {minX, minZ, maxX, maxZ} round a turned rectangle's middle. */
   static int[] around(double[] at, double reach) {
      int r = (int)Math.ceil(reach) + 2;
      return new int[]{(int)Math.floor(at[0]) - r, (int)Math.floor(at[1]) - r, (int)Math.floor(at[0]) + r, (int)Math.floor(at[1]) + r};
   }

   /**
    * A capital's palace (CK-7, the king's hall): one great room PALACE_HIGH high under a roof of slabs ridged along its
    * length (at any angle), tall windows down both long sides, the door in the middle of its front (toward the gate);
    * inside the throne on a dais at its far end, a carpet of the king's colour down the middle, his banners down the
    * walls, lanterns hung on chains along it.
    */
   List<ChunkWork.Block> palaceBlocks() {
      List<ChunkWork.Block> out = new ArrayList<>();
      double[] p = this.palace;
      if (p == null) {
         return out;
      }

      double fx = p[2];
      double fz = p[3];
      double lx = -fz;
      double lz = fx;
      int[] box = around(p, Fast.hypot(PALACE_DEEP, PALACE_LONG) + 2.0);
      int w = box[2] - box[0] + 1;
      int l = box[3] - box[1] + 1;
      int[][] cell = new int[w][l];
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (this.inRect(box[0] + i, box[1] + j, p, PALACE_DEEP, PALACE_LONG)) {
               boolean wall = false;
               for (int[] d : WAYS) {
                  wall |= !this.inRect(box[0] + i + d[0], box[1] + j + d[1], p, PALACE_DEEP, PALACE_LONG);
               }

               cell[i][j] = wall ? 1 : 2;
            }
         }
      }

      int front = way(fx, fz);
      int[] door = null;
      double best = Double.MAX_VALUE;
      for (int i = 1; i < w - 1; i++) {
         for (int j = 1; j < l - 1; j++) {
            int oi = i + WAYS[front][0];
            int oj = j + WAYS[front][1];
            int ii = i - WAYS[front][0];
            int ij = j - WAYS[front][1];
            double d = Fast.hypot(box[0] + i + 0.5 - (p[0] + fx * PALACE_DEEP), box[1] + j + 0.5 - (p[1] + fz * PALACE_DEEP));
            if (cell[i][j] == 1 && cell[oi][oj] == 0 && cell[ii][ij] == 2 && d < best) {
               best = d;
               door = new int[]{i, j};
            }
         }
      }

      int y0 = this.base;
      int toThrone = way(lx, lz);
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            if (cell[i][j] == 0) {
               continue;
            }

            int x = box[0] + i;
            int z = box[1] + j;
            double rx = x + 0.5 - p[0];
            double rz = z + 0.5 - p[1];
            double a = rx * fx + rz * fz;
            double b = rx * lx + rz * lz;
            double h = PALACE_HIGH + 1.0 + (PALACE_DEEP + 1.0 - Math.abs(a)) * 0.8;
            int ry = y0 + (int)Math.floor(h);
            boolean slab = h - Math.floor(h) >= 0.5;
            out.add(new ChunkWork.Block(x, y0, z, cell[i][j] == 1 ? Material.WALL_DARK : Material.HOUSE_FLOOR));
            if (cell[i][j] == 1) {
               boolean longSide = Math.abs(a) > PALACE_DEEP - 1.0;
               boolean isDoor = door != null && door[0] == i && door[1] == j;
               for (int y = y0 + 1; y < ry; y++) {
                  int up = y - y0;
                  boolean window = longSide && !isDoor && Math.floorMod((int)Math.floor(b), 3) == 1 && up >= 3 && up <= PALACE_HIGH - 2;
                  if (isDoor && up <= 2) {
                     out.add(new ChunkWork.Block(x, y, z, up == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, front));
                  } else {
                     out.add(new ChunkWork.Block(x, y, z, window ? Material.WINDOW : Material.WALL));
                  }
               }
            } else {
               // The throne's dais at the far end, the carpet down the middle, lanterns hung along it.
               if (b > PALACE_LONG - 4.0) {
                  out.add(new ChunkWork.Block(x, y0 + 1, z, Material.STAIR_WOOD, b > PALACE_LONG - 3.0 ? Material.Shape.FULL : Material.Shape.SLAB, -1));
                  if (b > PALACE_LONG - 2.5 && b < PALACE_LONG - 1.5 && Math.abs(a) < 0.75) {
                     out.add(new ChunkWork.Block(x, y0 + 2, z, Material.STAIR_WOOD, Material.Shape.STAIRS, toThrone));
                  }
               } else if (Math.abs(a) < 1.25) {
                  out.add(new ChunkWork.Block(x, y0 + 1, z, Material.CARPET, Material.Shape.FULL, this.colour));
                  if (Math.floorMod((int)Math.floor(b), 6) == 0 && Math.abs(a) < 0.75) {
                     out.add(new ChunkWork.Block(x, ry - 1, z, Material.CHAIN));
                     out.add(new ChunkWork.Block(x, ry - 2, z, Material.LANTERN_HANGING));
                  }
               }

               // Banners down the long walls, every third block between the windows.
               for (int d = 0; d < 4; d++) {
                  int bi = i + WAYS[d][0];
                  int bj = j + WAYS[d][1];
                  if (cell[bi][bj] == 1 && Math.abs(a) > PALACE_DEEP - 2.0 && Math.floorMod((int)Math.floor(b), 3) == 2 && b < PALACE_LONG - 4.0) {
                     out.add(new ChunkWork.Block(x, y0 + 6, z, Material.WALL_BANNER, Material.Shape.FULL, this.colour << 2 | (d + 2) % 4));
                     break;
                  }
               }
            }

            out.add(new ChunkWork.Block(x, ry, z, Material.ROOF_DARK));
            if (slab) {
               out.add(new ChunkWork.Block(x, ry + 1, z, Material.ROOF_DARK, Material.Shape.SLAB, -1));
            }
         }
      }

      return out;
   }

   /** Whether a block lies in a turned rectangle {x, z, the way its depth runs}. */
   private boolean inRect(int x, int z, double[] r, double deep, double long_) {
      double rx = x + 0.5 - r[0];
      double rz = z + 0.5 - r[1];
      double a = rx * r[2] + rz * r[3];
      double b = -rx * r[3] + rz * r[2];
      return Math.abs(a) <= deep + 0.5 && Math.abs(b) <= long_ + 0.5;
   }

   /**
    * The tiltyard (the castle's training ground, in a big court): gravel inside a fence, open toward the gate; targets
    * on posts at one end, hay bales at the other.
    */
   List<ChunkWork.Block> yardBlocks() {
      List<ChunkWork.Block> out = new ArrayList<>();
      double[] r = this.tiltyard;
      if (r == null) {
         return out;
      }

      int[] box = around(r, Fast.hypot(YARD_DEEP, YARD_LONG) + 1.0);
      int y0 = this.base;
      for (int x = box[0]; x <= box[2]; x++) {
         for (int z = box[1]; z <= box[3]; z++) {
            if (!this.inRect(x, z, r, YARD_DEEP, YARD_LONG)) {
               continue;
            }

            boolean edge = false;
            for (int[] d : WAYS) {
               edge |= !this.inRect(x + d[0], z + d[1], r, YARD_DEEP, YARD_LONG);
            }

            double rx = x + 0.5 - r[0];
            double rz = z + 0.5 - r[1];
            double a = rx * r[2] + rz * r[3];
            double b = -rx * r[3] + rz * r[2];
            out.add(new ChunkWork.Block(x, y0, z, Material.GRAVEL));
            // (The way in: the middle of the side toward the gate.)
            if (edge && !(a > YARD_DEEP - 1.0 && Math.abs(b) < 1.5)) {
               out.add(new ChunkWork.Block(x, y0 + 1, z, Material.FIELD_FENCE));
            } else if (!edge && b > YARD_LONG - 2.0 && Math.floorMod((int)Math.floor(a), 3) == 0) {
               out.add(new ChunkWork.Block(x, y0 + 1, z, Material.FIELD_FENCE));
               out.add(new ChunkWork.Block(x, y0 + 2, z, Material.TARGET));
            } else if (!edge && b < -YARD_LONG + 2.0 && Math.floorMod((int)Math.floor(a), 4) == 1) {
               out.add(new ChunkWork.Block(x, y0 + 1, z, Material.HAY));
            }
         }
      }

      return out;
   }

   /** The court's well (CK-6): a rim of the castle's stone, posts, a roof, a chain; water three deep. */
   List<ChunkWork.Block> wellBlocks() {
      List<ChunkWork.Block> out = new ArrayList<>();
      if (this.well == null) {
         return out;
      }

      int x = this.well[0];
      int z = this.well[1];
      int y = this.base;
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) {
               for (int k = 0; k >= -2; k--) {
                  out.add(new ChunkWork.Block(x, y + k, z, Material.WATER));
               }
            } else {
               out.add(new ChunkWork.Block(x + dx, y + 1, z + dz, Material.WALL));
            }

            if (dx != 0 && dz != 0) {
               out.add(new ChunkWork.Block(x + dx, y + 2, z + dz, Material.FIELD_FENCE));
               out.add(new ChunkWork.Block(x + dx, y + 3, z + dz, Material.FIELD_FENCE));
            }

            out.add(new ChunkWork.Block(x + dx, y + 4, z + dz, this.roofing(), Material.Shape.SLAB, -1));
         }
      }

      out.add(new ChunkWork.Block(x, y + 3, z, Material.CHAIN));
      return out;
   }
}
