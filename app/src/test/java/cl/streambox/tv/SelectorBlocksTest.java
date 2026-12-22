package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public final class SelectorBlocksTest {
    private static SelectorBlocks.BlockDef options(SelectorBlocks.Block block, String inUse,
                                                   String... items) {
        return SelectorBlocks.BlockDef.options(block, Arrays.asList(items), inUse);
    }

    private static java.util.List<SelectorBlocks.BlockDef> full() {
        return Arrays.asList(
                options(SelectorBlocks.Block.QUALITY, "q720", "auto", "q480", "q720", "q1080"),
                options(SelectorBlocks.Block.SIGNALS, "direct-principal",
                        "direct-principal", "direct-backup-1", "direct-backup-2"),
                options(SelectorBlocks.Block.TVVOO, null, "tvvoo-uk", "tvvoo-de"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH));
    }

    @Test
    public void opensOnPlayingBlock() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.SIGNALS);
        assertEquals(SelectorBlocks.Block.SIGNALS, blocks.currentBlock());
        assertEquals(SelectorBlocks.Mode.BETWEEN, blocks.mode());
        assertNull(blocks.focusedItem());

        blocks = new SelectorBlocks(full(), SelectorBlocks.Block.TVVOO);
        assertEquals(SelectorBlocks.Block.TVVOO, blocks.currentBlock());
    }

    @Test
    public void opensOnQualityThenFirstAction() {
        // Sin lo que suena: Calidad.
        SelectorBlocks blocks = new SelectorBlocks(full(), null);
        assertEquals(SelectorBlocks.Block.QUALITY, blocks.currentBlock());

        // Sin lo que suena ni Calidad: la primera acción, aunque haya Señales.
        blocks = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.SIGNALS, null, "direct-principal"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH)), null);
        assertEquals(SelectorBlocks.Block.HIDE, blocks.currentBlock());
    }

    @Test
    public void wrapsAroundBetweenBlocks() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.SIGNALS);
        assertEquals(SelectorBlocks.Result.MOVED, blocks.left());
        assertEquals(SelectorBlocks.Block.QUALITY, blocks.currentBlock());
        // Da la vuelta en el extremo izquierdo.
        assertEquals(SelectorBlocks.Result.MOVED, blocks.left());
        assertEquals(SelectorBlocks.Block.TRASH, blocks.currentBlock());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(SelectorBlocks.Block.QUALITY, blocks.currentBlock());

        // Solo un bloque: no hay a dónde ir.
        SelectorBlocks single = new SelectorBlocks(Collections.singletonList(
                options(SelectorBlocks.Block.OPTIONS, null, "a", "b")), null);
        assertEquals(SelectorBlocks.Result.BUMP, single.right());
        assertEquals(SelectorBlocks.Block.OPTIONS, single.currentBlock());
    }

    @Test
    public void absentBlocksAreSkipped() {
        // Sin Calidad ni Señales: solo quedan TvVoo y las acciones.
        SelectorBlocks blocks = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.TVVOO, null, "tvvoo-uk"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH)),
                SelectorBlocks.Block.TVVOO);
        assertEquals(SelectorBlocks.Block.TVVOO, blocks.currentBlock());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(SelectorBlocks.Block.HIDE, blocks.currentBlock());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(SelectorBlocks.Block.TRASH, blocks.currentBlock());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(SelectorBlocks.Block.TVVOO, blocks.currentBlock());

        // Un bloque sin versiones no existe (TvVoo aún consultando, sin ninguna).
        blocks = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.TVVOO, null),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)), null);
        assertEquals(1, blocks.blocks().size());
        assertEquals(SelectorBlocks.Block.HIDE, blocks.currentBlock());
    }

    @Test
    public void enterMovesBackAndSecondBackCloses() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.SIGNALS);
        // Entrar: el foco parte en la versión en uso.
        assertEquals(SelectorBlocks.Result.ENTERED, blocks.enter());
        assertEquals(SelectorBlocks.Mode.INSIDE, blocks.mode());
        assertEquals("direct-principal", blocks.focusedItem());
        assertTrue(blocks.isFocused(SelectorBlocks.Block.SIGNALS, "direct-principal"));
        assertFalse(blocks.isFocused(SelectorBlocks.Block.SIGNALS, "direct-backup-1"));

        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals("direct-backup-1", blocks.focusedItem());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals("direct-backup-2", blocks.focusedItem());
        // En el extremo rebota y no sale del bloque.
        assertEquals(SelectorBlocks.Result.BUMP, blocks.right());
        assertEquals("direct-backup-2", blocks.focusedItem());
        assertEquals(SelectorBlocks.Mode.INSIDE, blocks.mode());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.left());
        assertEquals("direct-backup-1", blocks.focusedItem());

        // OK dentro aplica la versión.
        assertEquals(SelectorBlocks.Result.APPLIED, blocks.enter());

        // Atrás vuelve entre bloques, en el mismo bloque.
        assertEquals(SelectorBlocks.Result.EXITED, blocks.back());
        assertEquals(SelectorBlocks.Mode.BETWEEN, blocks.mode());
        assertEquals(SelectorBlocks.Block.SIGNALS, blocks.currentBlock());
        assertNull(blocks.focusedItem());
        // Otro Atrás cierra.
        assertEquals(SelectorBlocks.Result.CLOSE, blocks.back());
    }

    @Test
    public void enterStartsAtFirstWhenNothingInUse() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.TVVOO);
        assertEquals(SelectorBlocks.Result.ENTERED, blocks.enter());
        assertEquals("tvvoo-uk", blocks.focusedItem());
    }

    @Test
    public void actionExecutesWithoutEntering() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.HIDE);
        assertEquals(SelectorBlocks.Block.HIDE, blocks.currentBlock());
        assertEquals(SelectorBlocks.Result.EXECUTED, blocks.enter());
        assertEquals(SelectorBlocks.Mode.BETWEEN, blocks.mode());
        assertNull(blocks.focusedItem());
        // Sigue viajando entre bloques como si nada.
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(SelectorBlocks.Block.TRASH, blocks.currentBlock());
    }

    @Test
    public void manualBackupActionsAreBlocks() {
        SelectorBlocks blocks = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.SIGNALS, "direct-backup-1",
                        "direct-principal", "direct-backup-1"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.PROMOTE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH_BACKUP),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH)),
                SelectorBlocks.Block.SIGNALS);
        blocks.right();
        assertEquals(SelectorBlocks.Block.PROMOTE, blocks.currentBlock());
        assertEquals(SelectorBlocks.Result.EXECUTED, blocks.enter());
        blocks.right();
        assertEquals(SelectorBlocks.Block.TRASH_BACKUP, blocks.currentBlock());
        blocks.right();
        assertEquals(SelectorBlocks.Block.HIDE, blocks.currentBlock());
    }

    @Test
    public void verticalAlwaysBumps() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.SIGNALS);
        assertEquals(SelectorBlocks.Result.BUMP, blocks.up());
        assertEquals(SelectorBlocks.Result.BUMP, blocks.down());
        assertEquals(SelectorBlocks.Block.SIGNALS, blocks.currentBlock());
        blocks.enter();
        assertEquals(SelectorBlocks.Result.BUMP, blocks.up());
        assertEquals("direct-principal", blocks.focusedItem());
    }

    @Test
    public void singleOptionsBlockMovesWithin() {
        SelectorBlocks blocks = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.OPTIONS, "b", "a", "b", "c"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH)),
                SelectorBlocks.Block.OPTIONS);
        assertEquals(SelectorBlocks.Result.ENTERED, blocks.enter());
        assertEquals("b", blocks.focusedItem());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals("c", blocks.focusedItem());
        assertEquals(SelectorBlocks.Result.EXITED, blocks.back());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(SelectorBlocks.Block.HIDE, blocks.currentBlock());
    }

    @Test
    public void restoreKeepsFocusByIdNotPosition() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.SIGNALS);
        blocks.enter();
        blocks.right();
        SelectorBlocks.Snapshot snapshot = blocks.snapshot();
        assertEquals("direct-backup-1", snapshot.focusedItem);

        // Llegó TvVoo: hay un bloque y una versión nueva antes; el foco sigue por id.
        SelectorBlocks restored = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.QUALITY, "q720", "auto", "q720"),
                options(SelectorBlocks.Block.SIGNALS, "direct-principal",
                        "direct-backup-0", "direct-principal", "direct-backup-1"),
                options(SelectorBlocks.Block.TVVOO, null, "tvvoo-uk"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)), null);
        restored.restoreFrom(snapshot);
        assertEquals(SelectorBlocks.Mode.INSIDE, restored.mode());
        assertEquals(SelectorBlocks.Block.SIGNALS, restored.currentBlock());
        assertEquals("direct-backup-1", restored.focusedItem());
    }

    @Test
    public void restoreFallsToNeighborBetweenBlocksWhenBlockGone() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.TVVOO);
        blocks.enter();
        SelectorBlocks.Snapshot snapshot = blocks.snapshot();

        SelectorBlocks restored = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.QUALITY, null, "auto"),
                options(SelectorBlocks.Block.SIGNALS, null, "direct-principal"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)), null);
        restored.restoreFrom(snapshot);
        // TvVoo era el índice 2: queda el vecino en esa posición, entre bloques.
        assertEquals(SelectorBlocks.Mode.BETWEEN, restored.mode());
        assertEquals(SelectorBlocks.Block.HIDE, restored.currentBlock());
        assertNull(restored.focusedItem());
    }

    @Test
    public void restoreKeepsBetweenBlocksBlock() {
        SelectorBlocks blocks = new SelectorBlocks(full(), SelectorBlocks.Block.QUALITY);
        blocks.right();
        SelectorBlocks.Snapshot snapshot = blocks.snapshot();
        SelectorBlocks restored = new SelectorBlocks(full(), SelectorBlocks.Block.TVVOO);
        restored.restoreFrom(snapshot);
        assertEquals(SelectorBlocks.Mode.BETWEEN, restored.mode());
        assertEquals(SelectorBlocks.Block.SIGNALS, restored.currentBlock());
    }
}
