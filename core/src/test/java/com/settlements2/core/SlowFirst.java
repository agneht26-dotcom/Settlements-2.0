/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.ClassDescriptor;
import org.junit.jupiter.api.ClassOrderer;
import org.junit.jupiter.api.ClassOrdererContext;

/**
 * The test classes, slowest first (the user, 2026-11-09: "can we lower it further?"): the 14 threads of the test run
 * (core/build.gradle) each take the next class as they come free, and a long class taken last kept one thread running
 * minutes after the rest had finished. The seconds each class took are in `test-times.txt` (the test resources); a class
 * not in it counts as a minute. Re-measure after the suite changes much: from a full run's
 * `core/build/test-results/test/*.xml`, each testsuite's name and time, slowest first.
 */
public final class SlowFirst implements ClassOrderer {
   private static final Map<String, Integer> SECONDS = read();

   private static Map<String, Integer> read() {
      Map<String, Integer> out = new HashMap<>();
      try (InputStream in = SlowFirst.class.getResourceAsStream("/test-times.txt")) {
         if (in == null) {
            return out;
         }

         BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
         for (String line = r.readLine(); line != null; line = r.readLine()) {
            String[] p = line.trim().split(" ");
            if (p.length == 2 && !line.startsWith("#")) {
               out.put(p[0], Integer.parseInt(p[1]));
            }
         }
      } catch (IOException | NumberFormatException e) {
         return out;
      }

      return out;
   }

   @Override
   public void orderClasses(ClassOrdererContext context) {
      context.getClassDescriptors().sort(Comparator.comparingInt((ClassDescriptor d) -> SECONDS.getOrDefault(d.getTestClass().getName(), 60)).reversed());
   }
}
