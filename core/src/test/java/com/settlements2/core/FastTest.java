/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Fast distances (the performance pass, 2026-11-25): the quick length matches Math.hypot, and the mods no longer call the slow one. */
class FastTest {
   @Test
   void matchesMathHypot() {
      Random random = new Random(20261125L);
      for (int i = 0; i < 1_000_000; i++) {
         double scale = switch (i % 4) {
            case 0 -> 1.0;
            case 1 -> 64.0;
            case 2 -> 4096.0;
            default -> 100_000.0;
         };
         double x = (random.nextDouble() * 2.0 - 1.0) * scale;
         double y = (random.nextDouble() * 2.0 - 1.0) * scale;
         double want = Math.hypot(x, y);
         assertEquals(want, Fast.hypot(x, y), 2.0 * Math.ulp(want), "(" + x + ", " + y + ")");
      }

      assertEquals(0.0, Fast.hypot(0.0, 0.0));
      assertEquals(5.0, Fast.hypot(3.0, -4.0));
      assertEquals(7.5, Fast.hypot(-7.5, 0.0));
   }

   @Test
   void noSlowHypotLeft() throws IOException {
      List<String> offenders = new ArrayList<>();
      int scanned = 0;
      int modules = 0;
      Path root = Path.of("").toAbsolutePath().getParent();
      for (String module : List.of("core", "neoforge", "roads")) {
         Path src = root.resolve(module).resolve("src/main/java");
         if (!Files.isDirectory(src)) {
            continue;
         }

         modules++;

         try (Stream<Path> files = Files.walk(src)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
               scanned++;
               if (Files.readString(file).contains("Math.hypot(")) {
                  offenders.add(root.relativize(file).toString());
               }
            }
         }
      }

      assertEquals(3, modules, "source folders found of core, neoforge and roads");
      assertTrue(scanned > 100, "source files scanned: " + scanned);
      assertTrue(offenders.isEmpty(), "Math.hypot is slow on Java 21; use Fast.hypot: " + offenders);
   }
}
