package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import androidx.media3.common.Format;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

public final class SelectorBlocksTest {
    private static SelectorBlocks.BlockDef options(SelectorBlocks.Block block, String inUse,
                                                   String... items) {
        return SelectorBlocks.BlockDef.options(block, Arrays.asList(items), inUse);
    }

    private static MainState.PlaybackOption qualityOption(int height, int bitrate, int trackIndex) {
        Format format = new Format.Builder()
                .setWidth(height * 16 / 9)
                .setHeight(height)
                .setAverageBitrate(bitrate)
                .build();
        return MainState.PlaybackOption.quality(
                new MainState.VideoTrackOption(null, trackIndex, format), false);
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

    @Test
    public void sameHeightQualitiesHaveUniqueIdsAndTraverse() {
        // Dos 1080 de distinto bitrate (Mega) y una tercera con el mismo alto y bitrate que la segunda.
        java.util.List<MainState.PlaybackOption> options = Arrays.asList(
                MainState.PlaybackOption.automatic(false),
                qualityOption(720, 2_000_000, 0),
                qualityOption(1080, 4_000_000, 1),
                qualityOption(1080, 8_000_000, 2),
                qualityOption(1080, 8_000_000, 3));
        java.util.List<String> ids = SelectorLabels.qualityItemIds(options);
        assertEquals("quality:auto", ids.get(0));
        assertEquals("quality:720:2000000", ids.get(1));
        assertEquals("quality:1080:4000000", ids.get(2));
        assertEquals("quality:1080:8000000", ids.get(3));
        // Alto + bitrate repetidos: sufijo por orden de aparición.
        assertEquals("quality:1080:8000000#2", ids.get(4));
        assertEquals(ids.size(), new HashSet<>(ids).size());

        // El foco parte en la primera 1080 de 8 Mbps, pasa con ▶ a la segunda y vuelve con ◀.
        SelectorBlocks blocks = new SelectorBlocks(Collections.singletonList(
                options(SelectorBlocks.Block.QUALITY, ids.get(3),
                        ids.toArray(new String[0]))),
                SelectorBlocks.Block.QUALITY);
        assertEquals(SelectorBlocks.Result.ENTERED, blocks.enter());
        assertEquals(ids.get(3), blocks.focusedItem());
        assertTrue(blocks.isFocused(SelectorBlocks.Block.QUALITY, ids.get(3)));
        assertFalse(blocks.isFocused(SelectorBlocks.Block.QUALITY, ids.get(4)));
        assertEquals(SelectorBlocks.Result.MOVED, blocks.right());
        assertEquals(ids.get(4), blocks.focusedItem());
        assertTrue(blocks.isFocused(SelectorBlocks.Block.QUALITY, ids.get(4)));
        assertFalse(blocks.isFocused(SelectorBlocks.Block.QUALITY, ids.get(3)));
        // En el extremo rebota.
        assertEquals(SelectorBlocks.Result.BUMP, blocks.right());
        assertEquals(ids.get(4), blocks.focusedItem());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.left());
        assertEquals(ids.get(3), blocks.focusedItem());
        assertEquals(SelectorBlocks.Result.MOVED, blocks.left());
        assertEquals(ids.get(2), blocks.focusedItem());
    }

    @Test
    public void untouchedRestoreChoosesOpeningBlockEachRedraw() {
        // Abre con el provisorio; sin apretar ninguna tecla, ningún redibujo restaura ese bloque.
        SelectorBlocks provisional = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.OPTIONS, null, "v1", "v2"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.TRASH)), null);
        SelectorBlocks.Snapshot snapshot = provisional.snapshot();
        assertFalse(snapshot.touched);

        // Llegan los datos y suena TvVoo: el bloque de apertura, no el índice 0.
        SelectorBlocks restored = new SelectorBlocks(full(), SelectorBlocks.Block.TVVOO);
        restored.restoreFrom(snapshot);
        assertEquals(SelectorBlocks.Mode.BETWEEN, restored.mode());
        assertEquals(SelectorBlocks.Block.TVVOO, restored.currentBlock());
        assertNull(restored.focusedItem());
        assertFalse(restored.touched());

        // Otro redibujo sin teclas vuelve a elegir como al abrir (esta vez suena Señales).
        SelectorBlocks.Snapshot again = restored.snapshot();
        SelectorBlocks restoredAgain = new SelectorBlocks(full(), SelectorBlocks.Block.SIGNALS);
        restoredAgain.restoreFrom(again);
        assertEquals(SelectorBlocks.Block.SIGNALS, restoredAgain.currentBlock());

        // Sin nada sonando, Calidad.
        SelectorBlocks restoredThird = new SelectorBlocks(full(), null);
        restoredThird.restoreFrom(restoredAgain.snapshot());
        assertEquals(SelectorBlocks.Block.QUALITY, restoredThird.currentBlock());
    }

    @Test
    public void touchedOptionsInsideRestoresToBlockContainingSameVersion() {
        SelectorBlocks provisional = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.OPTIONS, "a", "a", "b", "c"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)),
                SelectorBlocks.Block.OPTIONS);
        provisional.enter();
        provisional.right();
        assertEquals("b", provisional.focusedItem());
        SelectorBlocks.Snapshot snapshot = provisional.snapshot();
        assertTrue(snapshot.touched);
        assertEquals("b", snapshot.currentItem);

        // OPTIONS desaparece: la versión «b» ahora vive en TvVoo, aunque suene Señales.
        SelectorBlocks restored = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.QUALITY, "q", "q"),
                options(SelectorBlocks.Block.SIGNALS, "a", "a", "x"),
                options(SelectorBlocks.Block.TVVOO, null, "b", "d"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)),
                SelectorBlocks.Block.SIGNALS);
        restored.restoreFrom(snapshot);
        assertEquals(SelectorBlocks.Mode.INSIDE, restored.mode());
        assertEquals(SelectorBlocks.Block.TVVOO, restored.currentBlock());
        assertEquals("b", restored.focusedItem());
        assertTrue(restored.isFocused(SelectorBlocks.Block.TVVOO, "b"));
    }

    @Test
    public void touchedOptionsBetweenRestoresToBlockContainingInUseVersion() {
        SelectorBlocks provisional = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.OPTIONS, "b", "a", "b"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)),
                SelectorBlocks.Block.OPTIONS);
        // El usuario ya se movió (a Ocultar y de vuelta) y quedó entre bloques, en OPTIONS.
        provisional.right();
        provisional.left();
        assertEquals(SelectorBlocks.Block.OPTIONS, provisional.currentBlock());
        assertEquals(SelectorBlocks.Mode.BETWEEN, provisional.mode());
        SelectorBlocks.Snapshot snapshot = provisional.snapshot();
        assertTrue(snapshot.touched);
        assertEquals("b", snapshot.currentItem);

        // La versión en uso «b» queda en Señales, aunque el bloque que suena sea TvVoo.
        SelectorBlocks restored = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.QUALITY, "q", "q"),
                options(SelectorBlocks.Block.SIGNALS, "a", "a", "b"),
                options(SelectorBlocks.Block.TVVOO, null, "c"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)),
                SelectorBlocks.Block.TVVOO);
        restored.restoreFrom(snapshot);
        assertEquals(SelectorBlocks.Mode.BETWEEN, restored.mode());
        assertEquals(SelectorBlocks.Block.SIGNALS, restored.currentBlock());
        assertNull(restored.focusedItem());
    }

    @Test
    public void touchedOptionsVersionGoneFallsToPlayingBlock() {
        SelectorBlocks provisional = new SelectorBlocks(Arrays.asList(
                options(SelectorBlocks.Block.OPTIONS, "a", "a", "b", "z"),
                SelectorBlocks.BlockDef.action(SelectorBlocks.Block.HIDE)),
                SelectorBlocks.Block.OPTIONS);
        provisional.enter();
        provisional.right();
        provisional.right();
        assertEquals("z", provisional.focusedItem());
        SelectorBlocks.Snapshot snapshot = provisional.snapshot();

        // «z» no está en ningún bloque nuevo: va al que suena, entre bloques.
        SelectorBlocks restored = new SelectorBlocks(full(), SelectorBlocks.Block.TVVOO);
        restored.restoreFrom(snapshot);
        assertEquals(SelectorBlocks.Mode.BETWEEN, restored.mode());
        assertEquals(SelectorBlocks.Block.TVVOO, restored.currentBlock());
        assertNull(restored.focusedItem());
    }
}
