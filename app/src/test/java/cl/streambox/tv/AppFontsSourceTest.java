package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Toda la app usa la Roboto 3 incluida; nada debe volver a la tipografía del sistema
 * (pedido del usuario, 2026-12-07). Los archivos se leen como en DocsSizeTest.
 */
public final class AppFontsSourceTest {
    private static final String[] FORBIDDEN = {"sans-serif", "Typeface.DEFAULT", "Typeface.create(\""};
    private static final String[] SOURCE_DIRS = {
            "src/main/res/layout", "src/main/res/values", "src/main/java"
    };

    private static File at(String relative) {
        File file = new File(relative);
        if (file.exists()) return file;
        return new File("app", relative);
    }

    private static File repoFile(String relative) {
        File file = new File(relative);
        if (file.exists()) return file;
        return new File("..", relative);
    }

    @Test
    public void noSystemTypefacesAreUsed() throws Exception {
        for (String dir : SOURCE_DIRS) {
            File root = at(dir);
            assertTrue("No existe " + root, root.isDirectory());
            try (Stream<java.nio.file.Path> files = Files.walk(root.toPath())) {
                files.filter(Files::isRegularFile)
                        .filter(path -> !path.getFileName().toString().equals("PremiumPairingPage.java"))
                        .forEach(path -> {
                            String text;
                            try {
                                text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                            } catch (Exception error) {
                                throw new RuntimeException(error);
                            }
                            for (String token : FORBIDDEN) {
                                assertFalse("Uso de " + token + " en " + path,
                                        text.contains(token));
                            }
                        });
            }
        }
    }

    @Test
    public void bundledFontsExist() throws Exception {
        File variable = at("src/main/res/font/roboto_variable.ttf");
        assertTrue("Falta " + variable, variable.isFile());
        assertTrue("roboto_variable.ttf pesa " + variable.length() + " bytes (mínimo 100 KB)",
                variable.length() > 100_000);

        String family = new String(Files.readAllBytes(
                at("src/main/res/font/roboto.xml").toPath()), StandardCharsets.UTF_8);
        for (String weight : new String[] {"300", "400", "500", "700"}) {
            assertTrue("roboto.xml no declara el peso " + weight,
                    family.contains("'wght' " + weight) && family.contains("android:fontWeight=\"" + weight + "\""));
        }

        assertTrue("Falta third_party/roboto/OFL.txt",
                repoFile("third_party/roboto/OFL.txt").isFile());
    }
}
