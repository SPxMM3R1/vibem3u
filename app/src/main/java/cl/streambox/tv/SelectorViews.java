package cl.streambox.tv;

import android.view.View;

/**
 * Vistas puras del selector: el chip de barrido y las flechas finas.
 * Sin estado de la pantalla.
 */
final class SelectorViews {
    private SelectorViews() {
    }

    /** Texto en mayúsculas, chico y en negrita, dentro de un recuadro de borde fino. */
    static final class ScanChipSpan extends android.text.style.ReplacementSpan {
        final float stroke;
        final float padX;
        final float radius;
        final float scale;

        ScanChipSpan(float stroke, float padX, float radius, float scale) {
            this.stroke = stroke;
            this.padX = padX;
            this.radius = radius;
            this.scale = scale;
        }

        private android.graphics.Paint chipPaint(android.graphics.Paint base) {
            android.graphics.Paint paint = new android.graphics.Paint(base);
            paint.setTextSize(base.getTextSize() * scale);
            paint.setFakeBoldText(true);
            paint.setLetterSpacing(0.1f);
            return paint;
        }

        @Override
        public int getSize(android.graphics.Paint paint, CharSequence text, int start, int end,
                           android.graphics.Paint.FontMetricsInt fm) {
            return Math.round(chipPaint(paint).measureText(text, start, end) + padX * 2 + stroke * 2);
        }

        @Override
        public void draw(android.graphics.Canvas canvas, CharSequence text, int start, int end, float x,
                         int top, int y, int bottom, android.graphics.Paint paint) {
            android.graphics.Paint chip = chipPaint(paint);
            float width = chip.measureText(text, start, end) + padX * 2;
            android.graphics.Paint.FontMetrics metrics = chip.getFontMetrics();
            float textHeight = metrics.descent - metrics.ascent;
            float center = y - paint.getTextSize() * 0.35f;
            float boxTop = center - textHeight / 2f - stroke * 2;
            float boxBottom = center + textHeight / 2f + stroke * 2;
            android.graphics.Paint border = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            border.setStyle(android.graphics.Paint.Style.STROKE);
            border.setStrokeWidth(stroke);
            border.setColor(0xBFFFFFFF);
            canvas.drawRoundRect(x + stroke / 2f, boxTop, x + stroke / 2f + width + stroke, boxBottom,
                    radius, radius, border);
            chip.setColor(0xFFFFFFFF);
            canvas.drawText(text, start, end, x + stroke + padX, center - (metrics.ascent + metrics.descent) / 2f, chip);
        }
    }

    /** Flecha fina (‹ › ⌃ ⌄) en blanco tenue. */
    static final class ChevronView extends View {
        static final int UP = 0;
        static final int DOWN = 1;
        static final int LEFT = 2;
        static final int RIGHT = 3;
        private final int direction;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();

        ChevronView(android.content.Context context, int direction, float stroke) {
            super(context);
            this.direction = direction;
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            paint.setColor(0x9EFFFFFF);
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float inset = paint.getStrokeWidth();
            float right = getWidth() - inset;
            float bottom = getHeight() - inset;
            path.reset();
            switch (direction) {
                case UP:
                    path.moveTo(inset, bottom);
                    path.lineTo(getWidth() / 2f, inset);
                    path.lineTo(right, bottom);
                    break;
                case DOWN:
                    path.moveTo(inset, inset);
                    path.lineTo(getWidth() / 2f, bottom);
                    path.lineTo(right, inset);
                    break;
                case LEFT:
                    path.moveTo(right, inset);
                    path.lineTo(inset, getHeight() / 2f);
                    path.lineTo(right, bottom);
                    break;
                default:
                    path.moveTo(inset, inset);
                    path.lineTo(right, getHeight() / 2f);
                    path.lineTo(inset, bottom);
                    break;
            }
            canvas.drawPath(path, paint);
        }
    }
}
