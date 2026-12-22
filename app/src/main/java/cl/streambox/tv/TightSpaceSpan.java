package cl.streambox.tv;

import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;

/**
 * Espacio sin interletrado: en los mockups un rótulo de dos partes («SIN SEÑAL» y « · CANAL») no
 * suma el interletrado de la última letra de la primera.
 */
final class TightSpaceSpan extends MetricAffectingSpan {
    @Override
    public void updateMeasureState(TextPaint paint) {
        paint.setLetterSpacing(0f);
    }

    @Override
    public void updateDrawState(TextPaint paint) {
        paint.setLetterSpacing(0f);
    }
}
