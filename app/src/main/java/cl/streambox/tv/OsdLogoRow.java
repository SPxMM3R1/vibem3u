package cl.streambox.tv;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/**
 * Fila del logo del OSD. Se funde al entrar y su hijo dibuja fuera de la medida (THE OCHO); sin
 * búfer propio el dibujo no se recorta. Solo tiene un hijo, así que no hay superposición visible.
 */
public final class OsdLogoRow extends LinearLayout {

    public OsdLogoRow(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
