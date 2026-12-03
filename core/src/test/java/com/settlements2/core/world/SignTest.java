/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-13: "sign boards near roads within big settlements showing the name and the directions to the other
 * wards" (towns and up; 2026-10-14: Supplementaries sign posts when installed, vanilla signs otherwise).
 */
class SignTest {
   @Test
   void townsGetSignPostsToTheirQuarters() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      assertTrue(build.plan.quarters().size() >= 2, "the town has named quarters");
      assertTrue(build.signs.size() >= 2, build.signs.size() + " sign posts");
      for (SignPosts.Post post : build.signs) {
         double px = post.x() + 0.5;
         double pz = post.z() + 0.5;
         assertTrue(build.ground.kind(px, pz) != GroundPlan.STREET && build.ground.kind(px, pz) != GroundPlan.WATER, "a post off the street at " + post);
         assertTrue(!post.arms().isEmpty() && post.arms().size() <= SignPosts.ARMS, "arms of " + post);
         for (SignPosts.Arm a : post.arms()) {
            assertTrue(!a.name().isEmpty() && a.distance() >= 10, "an arm " + a);
         }

         for (SignPosts.Post other : build.signs) {
            assertTrue(other == post || Math.hypot(other.toX() - post.toX(), other.toZ() - post.toZ()) >= SignPosts.APART - 1e-9, "posts apart");
         }
      }

      // Each post comes out in its own chunk's work, once.
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
      int laid = 0;
      for (SignPosts.Post post : build.signs) {
         laid += build.chunk(Math.floorDiv(post.x(), 16), Math.floorDiv(post.z(), 16), real).signs.stream()
            .filter(s -> s.x() == post.x() && s.z() == post.z()).count();
      }

      assertTrue(laid >= build.signs.size() * 0.75, laid + " of " + build.signs.size() + " posts laid");

      // User, 2026-10-14: posts lead to the gates (by their unique names), the markets and the great buildings too.
      List<SignPosts.GateName> gates = SignPosts.gateNames(build.plan);
      assertEquals(gates.size(), gates.stream().map(SignPosts.GateName::name).distinct().count(), "gate names unique: " + gates);
      long toGates = build.signs.stream().flatMap(p -> p.arms().stream()).filter(a -> a.name().endsWith(" Gate")).count();
      assertTrue(gates.isEmpty() || toGates >= build.signs.size() / 2, toGates + " arms to gates on " + build.signs.size() + " posts");
      // Each gate's name on a board over its arch.
      int boarded = 0;
      for (SignPosts.GateName g : gates) {
         boolean named = false;
         for (int a = -1; a <= 1 && !named; a++) {
            for (int b = -1; b <= 1 && !named; b++) {
               named = build.chunk(Math.floorDiv((int)Math.floor(g.x()), 16) + a, Math.floorDiv((int)Math.floor(g.z()), 16) + b, real).boards.stream()
                  .anyMatch(k -> k.lines().contains(g.name()));
            }
         }

         boarded += named ? 1 : 0;
      }

      System.out.println("SignTest: " + build.signs.size() + " posts, " + toGates + " arms to gates; " + boarded + " of " + gates.size() + " gates named on boards " + gates);
      assertTrue(boarded >= gates.size() * 0.75, boarded + " of " + gates.size() + " gates with their name on a board");
      // (A market town has no posts at its crossings; only its hamlets' posts outside the walls, 1a.10.)
      assertTrue(SignPosts.of(SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.MARKET_TOWN, 3).blocks(), build.ground).stream()
         .allMatch(p -> p.arms().stream().anyMatch(a -> SignPosts.HAMLET_NAMES.containsValue(a.name()))), "market towns have none at their crossings");
      long hamletPosts = build.signs.stream().filter(p -> p.arms().stream().anyMatch(a -> SignPosts.HAMLET_NAMES.containsValue(a.name()))).count();
      System.out.println("SignTest: " + hamletPosts + " hamlet posts");
   }
}
