package cl.streambox.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Regla pura de movimiento del selector «Fuentes y calidades» (rediseño aprobado, paso 3;
 * mockup `07-navegacion-selector`, `header()`/`inuse_cyan()`/`acts` de `selector_pulsos.py`).
 *
 * <p>Dos modos: {@code BETWEEN} (viajar entre bloques con ◀ ▶, que dan la vuelta en los
 * extremos) e {@code INSIDE} (dentro de un bloque de opciones: ◀ ▶ recorre sus versiones en
 * el orden en que se ven y rebota en los extremos). OK entra a un bloque de opciones o
 * ejecuta una acción sin entrar; Atrás sale del bloque y otro Atrás cierra. ▲ ▼ siempre
 * rebota. Los {@link BlockDef} llegan ya filtrados a los bloques que existen, en orden de
 * izquierda a derecha, con sus versiones por id estable (el {@code variantId} de cada
 * candidata, la clave de cada calidad) en el orden visual.
 */
final class SelectorBlocks {
    /** Bloques del selector, de izquierda a derecha. */
    enum Block {
        QUALITY,
        SIGNALS,
        TVVOO,
        /** Lista simple de versiones o modo cargando: todas las opciones en un solo bloque. */
        OPTIONS,
        PROMOTE,
        TRASH_BACKUP,
        HIDE,
        TRASH
    }

    enum Mode {
        /** Entre bloques: ninguna versión lleva el foco; el bloque actual va marcado. */
        BETWEEN,
        /** Dentro de un bloque: una de sus versiones lleva el foco. */
        INSIDE
    }

    enum Result {
        MOVED,
        BUMP,
        ENTERED,
        EXECUTED,
        APPLIED,
        EXITED,
        CLOSE
    }

    /** Un bloque existente: sus versiones en orden visual, o una sola acción. */
    static final class BlockDef {
        final Block block;
        final List<String> items;
        final boolean action;
        /** Id de la versión en uso («lo que suena»), o null si no se sabe. */
        final String inUseItem;

        BlockDef(Block block, List<String> items, boolean action, String inUseItem) {
            this.block = block;
            this.items = items == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(items));
            this.action = action;
            this.inUseItem = inUseItem;
        }

        static BlockDef options(Block block, List<String> items, String inUseItem) {
            return new BlockDef(block, items, false, inUseItem);
        }

        static BlockDef action(Block block) {
            return new BlockDef(block, Collections.singletonList(block.name()), true, null);
        }
    }

    /** Dónde estaba el foco antes de un redibujo, para restaurarlo por id. */
    static final class Snapshot {
        final Mode mode;
        final Block block;
        final int blockIndex;
        final String focusedItem;

        Snapshot(Mode mode, Block block, int blockIndex, String focusedItem) {
            this.mode = mode;
            this.block = block;
            this.blockIndex = blockIndex;
            this.focusedItem = focusedItem;
        }
    }

    /**
     * Bloque con el que se abre el selector: el que tiene lo que está sonando ({@code playing}:
     * TvVoo o Señales, u Options en los modos sin barras), o si no hay, Calidad; sin ninguno,
     * la primera acción, y si tampoco hay, el primer bloque.
     */
    static Block openingBlock(List<BlockDef> blocks, Block playing) {
        if (blocks == null || blocks.isEmpty()) return null;
        if (playing != null && contains(blocks, playing)) return playing;
        if (contains(blocks, Block.QUALITY)) return Block.QUALITY;
        for (BlockDef def : blocks) {
            if (def.action) return def.block;
        }
        return blocks.get(0).block;
    }

    private static boolean contains(List<BlockDef> blocks, Block block) {
        for (BlockDef def : blocks) {
            if (def.block == block) return true;
        }
        return false;
    }

    private final List<BlockDef> blocks = new ArrayList<>();
    private int blockIndex = -1;
    private Mode mode = Mode.BETWEEN;
    private String focusedItem;

    SelectorBlocks(List<BlockDef> defs, Block playing) {
        if (defs != null) {
            for (BlockDef def : defs) {
                // Solo los bloques que existen: sin versiones no hay bloque al que entrar.
                if (def != null && !def.items.isEmpty()) blocks.add(def);
            }
        }
        Block opening = openingBlock(blocks, playing);
        blockIndex = opening == null ? -1 : indexOf(opening);
    }

    List<BlockDef> blocks() {
        return Collections.unmodifiableList(blocks);
    }

    Mode mode() {
        return mode;
    }

    Block currentBlock() {
        return blockIndex >= 0 && blockIndex < blocks.size() ? blocks.get(blockIndex).block : null;
    }

    BlockDef currentDef() {
        return blockIndex >= 0 && blockIndex < blocks.size() ? blocks.get(blockIndex) : null;
    }

    /** Versión con foco dentro del bloque actual; null entre bloques. */
    String focusedItem() {
        return mode == Mode.INSIDE ? focusedItem : null;
    }

    boolean isCurrent(Block block) {
        return currentBlock() == block;
    }

    /** True solo para la versión que lleva el foco visual (dentro de su bloque). */
    boolean isFocused(Block block, String itemId) {
        return mode == Mode.INSIDE && currentBlock() == block && itemId != null
                && itemId.equals(focusedItem);
    }

    /** ◀: entre bloques da la vuelta; dentro recorre y rebota en el extremo. */
    Result left() {
        return move(-1);
    }

    /** ▶: entre bloques da la vuelta; dentro recorre y rebota en el extremo. */
    Result right() {
        return move(1);
    }

    private Result move(int delta) {
        if (blocks.isEmpty()) return Result.BUMP;
        if (mode == Mode.BETWEEN) {
            if (blocks.size() == 1) return Result.BUMP;
            blockIndex = (blockIndex + delta + blocks.size()) % blocks.size();
            return Result.MOVED;
        }
        BlockDef def = currentDef();
        int at = def.items.indexOf(focusedItem);
        int next = at + delta;
        if (at < 0 || next < 0 || next >= def.items.size()) return Result.BUMP;
        focusedItem = def.items.get(next);
        return Result.MOVED;
    }

    /** ▲: rebota y no cambia nada, en cualquier modo. */
    Result up() {
        return Result.BUMP;
    }

    /** ▼: rebota y no cambia nada, en cualquier modo. */
    Result down() {
        return Result.BUMP;
    }

    /**
     * OK: entre bloques entra a uno de opciones (el foco parte en la versión en uso o, si no
     * hay, en la primera) y en una acción la ejecuta sin entrar; dentro aplica la versión.
     */
    Result enter() {
        BlockDef def = currentDef();
        if (def == null) return Result.BUMP;
        if (mode == Mode.INSIDE) return Result.APPLIED;
        if (def.action) return Result.EXECUTED;
        mode = Mode.INSIDE;
        focusedItem = entryItem(def);
        return Result.ENTERED;
    }

    /** Atrás: dentro de un bloque vuelve entre bloques; entre bloques cierra el selector. */
    Result back() {
        if (mode == Mode.INSIDE) {
            mode = Mode.BETWEEN;
            focusedItem = null;
            return Result.EXITED;
        }
        return Result.CLOSE;
    }

    Snapshot snapshot() {
        return new Snapshot(mode, currentBlock(), blockIndex, focusedItem);
    }

    /**
     * Restaura tras un redibujo conservando modo, bloque y versión por id (no por posición).
     * Si el bloque desapareció, queda el vecino en esa posición, entre bloques. Si la versión
     * desapareció dentro del bloque, el foco parte en la en uso o en la primera.
     */
    void restoreFrom(Snapshot snapshot) {
        mode = Mode.BETWEEN;
        focusedItem = null;
        if (blocks.isEmpty() || snapshot == null) {
            blockIndex = blocks.isEmpty() ? -1 : 0;
            return;
        }
        int at = snapshot.block == null ? -1 : indexOf(snapshot.block);
        if (at < 0) {
            blockIndex = Math.min(Math.max(snapshot.blockIndex, 0), blocks.size() - 1);
            return;
        }
        blockIndex = at;
        if (snapshot.mode == Mode.INSIDE) {
            BlockDef def = currentDef();
            mode = Mode.INSIDE;
            focusedItem = def.items.contains(snapshot.focusedItem)
                    ? snapshot.focusedItem : entryItem(def);
        }
    }

    private int indexOf(Block block) {
        for (int index = 0; index < blocks.size(); index++) {
            if (blocks.get(index).block == block) return index;
        }
        return -1;
    }

    private static String entryItem(BlockDef def) {
        if (def.items.isEmpty()) return null;
        return def.inUseItem != null && def.items.contains(def.inUseItem)
                ? def.inUseItem : def.items.get(0);
    }
}
