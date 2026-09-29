package vstorage.block;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * OVERVIEW §4.9 — the dock's shape is its model.
 *
 * <p>The bug this pins: the shape was written by hand for an earlier model and outlived it, so the outline stood on
 * the wrong side of the block at the wrong size. Reading the shipped model file is what makes "the shape matches the
 * model" a fact the build checks rather than a promise two files make.
 */
class DockGeometryTest {
    private static final Pattern ELEMENT = Pattern.compile(
            "\"from\"\\s*:\\s*\\[([^\\]]*)\\]\\s*,\\s*\"to\"\\s*:\\s*\\[([^\\]]*)\\]");

    private static List<double[]> modelBoxes() throws IOException {
        try (InputStream in = DockGeometryTest.class.getResourceAsStream(
                "/assets/vstorage/models/block/vs_dock.json")) {
            assertNotNull(in, "vs_dock.json is not on the test classpath");
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            List<double[]> boxes = new ArrayList<>();
            Matcher matcher = ELEMENT.matcher(json);
            while (matcher.find()) {
                double[] box = new double[6];
                String[] from = matcher.group(1).split(",");
                String[] to = matcher.group(2).split(",");
                boolean flat = false;
                for (int i = 0; i < 3; i++) {
                    box[i] = Double.parseDouble(from[i].trim());
                    box[i + 3] = Double.parseDouble(to[i].trim());
                    flat |= box[i] == box[i + 3];
                }
                // The lining's border skins are planes: something to draw on, not something to bump into.
                if (!flat) {
                    boxes.add(box);
                }
            }
            return boxes;
        }
    }

    @Test
    void everySolidModelElementIsACollisionBoxAndNothingElseIs() throws IOException {
        List<double[]> model = modelBoxes();
        assertEquals(model.size(), DockGeometry.BOXES.length);
        for (int i = 0; i < model.size(); i++) {
            assertArrayEquals(model.get(i), DockGeometry.BOXES[i], 1e-9, "element " + i);
        }
    }

    @Test
    void theBackWallIsAgainstTheWallAndTheOpeningFacesThePlayer() {
        // FACING=NORTH faces the player at -Z. The tallest box is the back wall, and it must be at +Z: the first
        // import of the new model had it at -Z, so a placed dock turned its back to the player who placed it.
        double[] tallest = DockGeometry.BOXES[0];
        for (double[] box : DockGeometry.BOXES) {
            if (box[4] > tallest[4]) {
                tallest = box;
            }
        }
        assertTrue(tallest[2] >= 8, "back wall should be on the +Z half, was z=" + tallest[2] + ".." + tallest[5]);
    }

    @Test
    void everyBoxIsInsideTheBlock() {
        for (double[] box : DockGeometry.BOXES) {
            for (int i = 0; i < 3; i++) {
                assertTrue(0 <= box[i] && box[i] < box[i + 3] && box[i + 3] <= 16, "box outside the block");
            }
        }
    }
}
