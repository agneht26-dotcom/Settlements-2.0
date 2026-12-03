/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.Shapes;
import com.settlements2.core.world.StreetLayout;
import com.settlements2.core.world.Style;
import java.util.ArrayList;
import java.util.List;

/**
 * Roads step 6c (docs/ROADS.md §11.15; R19-R22): the roads' bridges built into one chunk, its own columns only, as
 * Settlements 2 builds its towns' stone bridges (ChunkLayout.bridges' stone bridges, written again here on a road's
 * RoadBridge; docs/BRIDGES.md): the piers solid from the bed or the ground, over each arch the masonry from its curve up
 * to the deck, the land under an arch on land left open (BR-2); the ramps solid where they run low; a slab on each half
 * block; a parapet along both edges a block over the walk (a block and a slab on a half block); a stair cornice under the
 * deck's edge along the arches (none on a bridge running slantwise); over the water each pier's cutwaters carried up as
 * a refuge in the parapet, a lantern or a bench by turns (BR-4); lanterns on posts at the deck's ends and middle (L-7).
 * On a lane or a hamlet track over a stream under 8 blocks wide a timber trestle instead (1h.19, RoadBridge.timber).
 * Settlements 2's materials, turned into blocks by its palette for the bridge's climate (the stone weathered, BR-5);
 * every choice a function of the world position, the bridge and the column's own land, so chunks meet with no seam.
 */
public final class BridgeChunk {
   /** How far past a bridge's half width its blocks reach (the refuges and the cornice), and a block. */
   static final double BAND = 2.5;

   /** One bridge's blocks in the chunk, in the climate (at the bridge's middle) its palette is chosen by. */
   public record Laid(Style.Climate climate, List<ChunkWork.Block> blocks) {
   }

   private BridgeChunk() {
   }

   /**
    * The blocks of every bridge of `lines` in chunk cx, cz (AIR where the walk over a deck is cleared). `owner`'s columns
    * (a settlement's streets, lots, walls and water) are left to the settlement, as the roads' paving is.
    */
   public static List<Laid> chunk(List<RoadLine> lines, int cx, int cz, RoadChunk.Land land, RoadChunk.Owner owner, RoadChunk.Climates climates) {
      List<Laid> out = new ArrayList<>();
      int x0 = cx * 16;
      int z0 = cz * 16;
      for (RoadLine l : lines) {
         for (RoadBridge rb : l.bridges()) {
            StreetLayout.Bridge br = rb.bridge();
            if (!touches(br, x0, z0)) {
               continue;
            }

            List<ChunkWork.Block> blocks = new ArrayList<>();
            build(br, RoadChunk.headroom(l.cls), x0, z0, land, owner, blocks);
            if (!blocks.isEmpty()) {
               double[] mid = br.line().get(br.line().size() / 2);
               out.add(new Laid(climates.at((int)Math.floor(mid[0]), (int)Math.floor(mid[1])), blocks));
            }
         }
      }

      return out;
   }

   /**
    * Whether a settlement's ground of this kind (GroundPlan's) is left to the settlement under a road's bridge: its
    * streets and lots only. (LIST-39 1k.20, the user's screenshots of 2026-11-14: "none of the bridges i saw was
    * generating properly", every road bridge in a settlement's territory built as its two bank ends: the town's WATER
    * ground was left to the town too, which builds nothing over a river it does not cross, so the span was never laid.)
    */
   public static boolean leftToTown(byte kind) {
      return kind == com.settlements2.core.world.GroundPlan.STREET || kind == com.settlements2.core.world.GroundPlan.LOT;
   }

   /** Whether a bridge's blocks may reach the chunk at x0, z0 (its line's box, grown by its width). */
   private static boolean touches(StreetLayout.Bridge br, int x0, int z0) {
      double r = br.half() + BAND;
      double minX = Double.MAX_VALUE;
      double minZ = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double maxZ = -Double.MAX_VALUE;
      for (double[] p : br.line()) {
         minX = Math.min(minX, p[0]);
         minZ = Math.min(minZ, p[1]);
         maxX = Math.max(maxX, p[0]);
         maxZ = Math.max(maxZ, p[1]);
      }

      return maxX + r >= x0 && minX - r <= x0 + 16 && maxZ + r >= z0 && minZ - r <= z0 + 16;
   }

   private static void build(StreetLayout.Bridge bridge, int headroom, int x0, int z0, RoadChunk.Land land, RoadChunk.Owner owner, List<ChunkWork.Block> blocks) {
      List<double[]> line = bridge.line();
      double half = bridge.half();
      // (A bridge running slantwise: no cornice of stairs (they zigzag block by block) and a parapet of whole blocks, as
      // the towns' (the 35th list's 1g.21).)
      double[] lineA = line.get(0);
      double[] lineB = line.get(line.size() - 1);
      double lineLen = Fast.hypot(lineB[0] - lineA[0], lineB[1] - lineA[1]);
      boolean slant = lineLen > 1e-6 && Math.min(Math.abs(lineB[0] - lineA[0]), Math.abs(lineB[1] - lineA[1])) / lineLen > 0.26;
      // (The deck's ends and middle, for its lanterns: L-7.)
      int deckA = -1;
      int deckB = -1;
      for (int i = 0; i < line.size(); i++) {
         if (bridge.heights()[i] >= bridge.deck() - 1e-6) {
            deckA = deckA < 0 ? i : deckA;
            deckB = i;
         }
      }

      int deckMid = (deckA + deckB) / 2;
      boolean timber = bridge.kind() == StreetLayout.TIMBER;
      // (Along the line: its beams' axis, 1 x or 2 z.)
      int along1 = Math.abs(lineB[0] - lineA[0]) >= Math.abs(lineB[1] - lineA[1]) ? 1 : 2;
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int x = x0 + lx;
            int z = z0 + lz;
            double px = x + 0.5;
            double pz = z + 0.5;
            double d = Shapes.polyline(px, pz, line);
            if (d > half + BAND || owner.owns(x, z)) {
               continue;
            }

            if (timber) {
               if (d <= half + 0.5) {
                  trestle(bridge, headroom, x, z, d, along1, deckA, deckB, deckMid, land, blocks);
               }

               continue;
            }

            int index = nearest(line, px, pz);
            double h = bridge.heights()[index];
            int top = (int)Math.floor(h);
            boolean slab = h - top >= 0.5;
            boolean wet = land.water(x, z);
            // The ground under it: the river's bed, else the land.
            int floor = land.ground(x, z);
            int[] pier = bridge.pier(index);
            StreetLayout.Arch arch = bridge.arch(index);
            boolean carried = pier != null || arch != null;
            double[] q = line.get(index);
            int inward = facing(q[0] - px, q[1] - pz);
            // A refuge over a pier's cutwaters (BR-4): the pier's middle blocks, over the water.
            boolean refuge = pier != null && wet && pier[1] - pier[0] >= 2;
            boolean refugeMiddle = refuge && index > pier[0] && index < pier[1];
            if (d > half + 0.5) {
               boolean band1 = d <= half + 1.5;
               if (refuge && (band1 || refugeMiddle)) {
                  // The cutwater from the bed, the refuge's floor level with the deck, its parapet round its outer side
                  // and ends; in the first band at the pier's middle a lantern on a post or a bench, by the pier's number.
                  for (int k = floor + 1; k <= top; k++) {
                     blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
                  }

                  int deckTop = top;
                  if (slab) {
                     blocks.add(new ChunkWork.Block(x, top + 1, z, Material.BRIDGE, Material.Shape.SLAB, 0));
                     deckTop = top + 1;
                  }

                  if (!band1 || index == pier[0] || index == pier[1]) {
                     blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.BRIDGE_RAIL));
                  } else if (index == (pier[0] + pier[1]) / 2) {
                     if (bridge.piers().indexOf(pier) % 2 == 0) {
                        blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.LAMP_POST));
                        blocks.add(new ChunkWork.Block(x, deckTop + 2, z, Material.LANTERN));
                     } else {
                        blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (inward + 2) % 4));
                     }
                  }

                  clear(x, z, deckTop + 3, deckTop + headroom, blocks);
               } else if (band1 && carried && !slant && top - 1 > floor + 1) {
                  // The cornice (CIR's archCornice): an upside-down stair under the deck's edge along the arches.
                  blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BRIDGE, Material.Shape.STAIRS_TOP, inward));
               }

               continue;
            }

            if (carried) {
               // On its arches and piers: a pier solid from the ground, over an arch the masonry from its curve up; the
               // ground under an arch on land left as it is (the way along the bank, BR-2).
               int from = pier != null ? floor + 1 : Math.max(floor + 1, (int)Math.floor(arch.top(index)) + 1);
               for (int k = from; k <= top; k++) {
                  blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
               }
            } else {
               // A ramp: solid from the ground up to its surface, where that is above it.
               if (top + (slab ? 1 : 0) <= floor) {
                  continue;
               }

               for (int k = floor + 1; k <= top; k++) {
                  blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
               }
            }

            int deckTop = top;
            if (slab) {
               blocks.add(new ChunkWork.Block(x, top + 1, z, Material.BRIDGE, Material.Shape.SLAB, 0));
               deckTop = top + 1;
            }

            // (Not round its ends: past the line's first or last point the distance curves round the end.)
            boolean past = false;
            if (index == 0 || index == line.size() - 1) {
               double[] e = line.get(index);
               double[] f = line.get(index == 0 ? 1 : line.size() - 2);
               past = (px - e[0]) * (e[0] - f[0]) + (pz - e[1]) * (e[1] - f[1]) > 0.0;
            }

            int clearFrom = deckTop + 1;
            if (d > half - 0.5 && !refugeMiddle && !past) {
               // The parapet a block over the walk; on a half-block slab a block and a slab on it, so its top steps by half
               // blocks with the deck (1g.21).
               int railTop = deckTop + 1;
               if (slab) {
                  blocks.add(new ChunkWork.Block(x, top + 1, z, slant ? Material.BRIDGE : Material.BRIDGE_RAIL));
                  blocks.add(new ChunkWork.Block(x, top + 2, z, Material.BRIDGE, Material.Shape.SLAB, 0));
                  blocks.removeIf(b -> b.x() == x && b.z() == z && b.y() == top + 1 && b.shape() == Material.Shape.SLAB);
               } else {
                  blocks.add(new ChunkWork.Block(x, deckTop + 1, z, slant ? Material.BRIDGE : Material.BRIDGE_RAIL));
               }

               clearFrom = railTop + 1;
               // A lantern on a short post at each end of the deck and over its middle (L-7).
               if (deckA >= 0 && (index == deckA || index == deckB || index == deckMid) && Math.abs(d - half) < 0.75) {
                  blocks.add(new ChunkWork.Block(x, railTop + 1, z, Material.LAMP_POST));
                  blocks.add(new ChunkWork.Block(x, railTop + 2, z, Material.LANTERN));
                  clearFrom = railTop + 3;
               }
            }

            clear(x, z, clearFrom, deckTop + headroom, blocks);
         }
      }
   }

   /**
    * A column of a timber trestle (1h.19, the towns' timber bridges of BR-10 on the roads): a plank deck on beams along its
    * edges and across every three blocks, posts down to the bed or the ground at its edges every three, over the water and
    * over the land alike where it stands above it (the ground left open under it); a plank slab on each half block; a
    * fence along both edges a block over the walk, a lantern on it at the deck's ends and middle (L-7).
    */
   private static void trestle(StreetLayout.Bridge bridge, int headroom, int x, int z, double d, int along1, int deckA, int deckB, int deckMid,
      RoadChunk.Land land, List<ChunkWork.Block> blocks) {
      List<double[]> line = bridge.line();
      double half = bridge.half();
      double px = x + 0.5;
      double pz = z + 0.5;
      int index = nearest(line, px, pz);
      double h = bridge.heights()[index];
      int top = (int)Math.floor(h);
      boolean slab = h - top >= 0.5;
      int floor = land.ground(x, z);
      if (top + (slab ? 1 : 0) <= floor) {
         return; // (its ramp in the ground: the road's paving)
      }

      boolean edge = d > half - 0.5;
      if (top > floor) {
         blocks.add(new ChunkWork.Block(x, top, z, Material.DOCK));
         if (edge && index % 3 == 0) {
            for (int k = floor + 1; k < top; k++) {
               blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
            }
         } else if (top - 1 > floor && (edge || index % 3 == 0)) {
            blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, edge ? along1 : 3 - along1));
         }
      }

      int deckTop = top;
      if (slab) {
         blocks.add(new ChunkWork.Block(x, top + 1, z, Material.DOCK, Material.Shape.SLAB, 0));
         deckTop = top + 1;
      }

      // (Not round its ends: past the line's first or last point the distance curves round the end.)
      boolean past = false;
      if (index == 0 || index == line.size() - 1) {
         double[] e = line.get(index);
         double[] f = line.get(index == 0 ? 1 : line.size() - 2);
         past = (px - e[0]) * (e[0] - f[0]) + (pz - e[1]) * (e[1] - f[1]) > 0.0;
      }

      int clearFrom = deckTop + 1;
      if (edge && !past) {
         blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.TIMBER_RAIL));
         clearFrom = deckTop + 2;
         if (deckA >= 0 && (index == deckA || index == deckB || index == deckMid) && Math.abs(d - half) < 0.75) {
            blocks.add(new ChunkWork.Block(x, deckTop + 2, z, Material.LANTERN));
            clearFrom = deckTop + 3;
         }
      }

      clear(x, z, clearFrom, deckTop + headroom, blocks);
   }

   /** Air from y `from` up to `to` (the walk kept clear over the deck: the land of a hill the ramp runs into, a tree). */
   private static void clear(int x, int z, int from, int to, List<ChunkWork.Block> blocks) {
      for (int k = from; k <= to; k++) {
         blocks.add(new ChunkWork.Block(x, k, z, Material.AIR));
      }
   }

   /** The index of a line's point nearest x, z. */
   private static int nearest(List<double[]> line, double x, double z) {
      int best = 0;
      double bestD = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         double d = Fast.hypot(line.get(i)[0] - x, line.get(i)[1] - z);
         if (d < bestD) {
            bestD = d;
            best = i;
         }
      }

      return best;
   }

   /** The world direction (0 north, 1 east, 2 south, 3 west) nearest dx, dz. */
   private static int facing(double dx, double dz) {
      return Math.abs(dx) >= Math.abs(dz) ? dx >= 0.0 ? 1 : 3 : dz >= 0.0 ? 2 : 0;
   }
}
