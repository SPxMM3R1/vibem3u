package cl.streambox.tv;

import android.view.View;

/**
 * Vistas puras del selector: las flechas finas.
 * Sin estado de la pantalla.
 */
final class SelectorViews {
    private SelectorViews() {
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
