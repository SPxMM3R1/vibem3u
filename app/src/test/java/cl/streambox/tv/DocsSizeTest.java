package cl.streambox.tv;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Los archivos que todo agente lee al empezar tienen tope (pedido del usuario, 2026-11-28:
 * «que sea lo más reducido posible… no un diario de vida»). Si uno lo pasa, se resume: la
 * historia va en los commits o en docs/archivo/, no aquí.
 */
public final class DocsSizeTest {
    private static int chars(String name) throws Exception {
        File file = new File("..", name);
        if (!file.isFile()) file = new File(name);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).length();
    }

    @Test
    public void agentsStaysShort() throws Exception {
        int size = chars("AGENTS.md");
        assertTrue("AGENTS.md tiene " + size + " caracteres (tope 14000)", size <= 14_000);
    }

    @Test
    public void reglasStaysShort() throws Exception {
        int size = chars("REGLAS.md");
        assertTrue("REGLAS.md tiene " + size + " caracteres (tope 14000)", size <= 14_000);
    }

    @Test
    public void estadoStaysShort() throws Exception {
        int size = chars("ESTADO.md");
        assertTrue("ESTADO.md tiene " + size + " caracteres (tope 5000)", size <= 5_000);
    }

    @Test
    public void designGuideStaysShort() throws Exception {
        int size = chars("DISENO.md");
        assertTrue("DISENO.md tiene " + size + " caracteres (tope 13000)", size <= 13_000);
    }
}
