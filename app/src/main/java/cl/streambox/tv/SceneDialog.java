package cl.streambox.tv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/**
 * Diálogos «escena» (2026-10-03): ocupan la pantalla sobre el video, sin tarjeta ni
 * atenuado del sistema. El velo y el degradado del OSD vienen en el propio layout.
 */
final class SceneDialog {
    private SceneDialog() {}

    static Dialog create(Activity activity, int layout) {
        Dialog dialog = new Dialog(activity, R.style.Theme_VibeM3U_Scene);
        dialog.setContentView(layout);
        AppFonts.exact(dialog.findViewById(android.R.id.content));
        dialog.setCanceledOnTouchOutside(false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            // Ventanas chicas del rediseño: foco SemiBold con su ancho reservado (abajo).
            boolean window24 = layout == R.layout.dialog_scene || layout == R.layout.dialog_exit
                    || layout == R.layout.dialog_github_link || layout == R.layout.dialog_premium_pair
                    || layout == R.layout.dialog_adult_unlock || layout == R.layout.dialog_update;
            if (window24) setupWindow24Buttons(window.getDecorView());
            // «Flotante minimalista» (0.5.98): la acción con foco va en negrita.
            window.getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener(
                    (oldFocus, newFocus) -> {
                        if (window24) {
                            setWindow24Button(oldFocus, false);
                            setWindow24Button(newFocus, true);
                        } else {
                            if (!(oldFocus instanceof android.widget.CompoundButton)) {
                                setBold(oldFocus, false);
                            }
                            if (!(newFocus instanceof android.widget.CompoundButton)) {
                                setBold(newFocus, true);
                            }
                        }
                        // Animaciones B (2026-11-14): la acción marcada crece con resorte.
                        // En las ventanas chicas el foco es solo color y peso, como el mockup.
                        if (window24) return;
                        // Los Switch de las escenas (Labs › Funciones de voz) ya marcan su título
                        // con el selector de color: no se ponen en negrita ni escalan la fila.
                        if (oldFocus instanceof android.widget.Button
                                && !(oldFocus instanceof android.widget.CompoundButton)) {
                            Motion.focusScale(oldFocus, false, Motion.FOCUS_SCALE);
                        }
                        if (newFocus instanceof android.widget.Button
                                && !(newFocus instanceof android.widget.CompoundButton)) {
                            Motion.focusScale(newFocus, true, Motion.FOCUS_SCALE);
                        }
                    });
            View decor = window.getDecorView();
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) {
                    decor.removeOnAttachStateChangeListener(this);
                    // Al mostrarse ya están los textos que puso quien llama: reserva el ancho.
                    if (window24) {
                        applyWindow24Buttons(decor);
                        // Después del foco inicial, que quien llama pide al mostrarse.
                        decor.post(() -> anchorWindow24Buttons(decor, decor.findFocus()));
                    }
                    View content = dialog.findViewById(android.R.id.content);
                    if (content instanceof android.view.ViewGroup) {
                        android.view.ViewGroup frame = (android.view.ViewGroup) content;
                        if (frame.getChildCount() > 0) animateIn(frame.getChildAt(0));
                    }
                }

                @Override public void onViewDetachedFromWindow(View view) {}
            });
        }
        return dialog;
    }

    /**
     * Entrada de una escena: los velos se funden y el texto y las acciones suben escalonados.
     * Las escenas son del estilo moderno (dialog_scene y sus variantes).
     */
    static void animateIn(View root) {
        if (!(root instanceof android.view.ViewGroup)) {
            Motion.enter(root, 0, 0f);
            return;
        }
        android.view.ViewGroup group = (android.view.ViewGroup) root;
        float rise = 14f * root.getResources().getDisplayMetrics().density;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof android.view.ViewGroup) {
                Motion.staggerChildren((android.view.ViewGroup) child, rise);
            } else {
                child.setAlpha(0f);
                Motion.fadeTo(child, 1f, 400L, null);
            }
        }
    }

    /** Negrita en la acción con foco (Button); el resto de los textos no cambia. */
    static void setBold(View view, boolean bold) {
        if (!(view instanceof android.widget.Button)) return;
        ((android.widget.Button) view).setTypeface(bold
                ? AppFonts.bold(view.getContext())
                : AppFonts.regular(view.getContext()));
    }

    /**
     * Foco de ventana chica: SemiBold con foco y Regular sin él, reservando siempre el ancho
     * SemiBold en el padding final para que cambiar de foco no mueva a las otras acciones.
     * El color (amarillo, blanco al 66 %, rosa al 85 %) lo da el estado del estilo.
     */
    private static void setWindow24Button(View view, boolean focused) {
        if (!(view instanceof android.widget.Button)) return;
        android.widget.Button button = (android.widget.Button) view;
        button.setTypeface(focused
                ? AppFonts.semiBold(button.getContext())
                : AppFonts.regular(button.getContext()));
        // Las acciones alineadas a la izquierda reservan el ancho SemiBold en el padding
        // final. Las centradas (teclas del teclado de adultos) no: su celda es fija y el
        // texto queda centrado en ambos pesos, sin correrse.
        if ((button.getGravity() & android.view.Gravity.CENTER_HORIZONTAL) != 0) return;
        int reserve = focused ? 0 : window24Reserve(button);
        button.setPaddingRelative(button.getPaddingStart(), button.getPaddingTop(),
                reserve, button.getPaddingBottom());
    }

    private static int window24Reserve(android.widget.Button button) {
        CharSequence text = button.getText();
        if (text == null || text.length() == 0) return 0;
        float semibold = AppFonts.width(button, AppFonts.semiBold(button.getContext()));
        float regular = AppFonts.width(button, AppFonts.regular(button.getContext()));
        // En píxeles enteros, como mide el botón: así ocupa lo mismo con foco y sin él.
        return Math.max(0, (int) (Math.ceil(semibold) - Math.ceil(regular)));
    }

    /** Reserva el ancho SemiBold de cada acción apenas se conoce (XML o {@code setText}). */
    private static void setupWindow24Buttons(View view) {
        if (view instanceof android.widget.Button) {
            android.widget.Button button = (android.widget.Button) view;
            setWindow24Button(button, button.isFocused());
            button.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override public void afterTextChanged(Editable s) {
                    setWindow24Button(button, button.isFocused());
                }
            });
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                setupWindow24Buttons(group.getChildAt(index));
            }
        }
    }

    private static void applyWindow24Buttons(View view) {
        if (view instanceof android.widget.Button) {
            setWindow24Button(view, view.isFocused());
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                applyWindow24Buttons(group.getChildAt(index));
            }
        }
    }

    /**
     * Separa las acciones como el mockup con el foco inicial: esa cuenta su ancho SemiBold y las
     * demás el Regular. Queda fijo: al mover el foco ninguna se corre (el SemiBold sobresale).
     * El botón mide en píxeles enteros hacia arriba; la separación devuelve ese sobrante para
     * que no se acumule de una acción a la siguiente.
     */
    private static void anchorWindow24Buttons(View view, View initialFocus) {
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        float expected = 0f;
        int actual = 0;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (!(child instanceof android.widget.Button)) {
                anchorWindow24Buttons(child, initialFocus);
                continue;
            }
            ViewGroup.LayoutParams params = child.getLayoutParams();
            if (child.getVisibility() == View.GONE
                    || !(params instanceof ViewGroup.MarginLayoutParams)) continue;
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            // Reanclar una vista permanente (pantalla de error) parte del margen original:
            // si no, cada vez se come el redondeo al píxel entero de la acción anterior.
            Object original = child.getTag(R.id.scene24_original_margin_end);
            if (original instanceof Integer) {
                margins.setMarginEnd((Integer) original);
            } else {
                child.setTag(R.id.scene24_original_margin_end, margins.getMarginEnd());
            }
            if (margins.getMarginEnd() <= 0) continue;
            android.widget.Button button = (android.widget.Button) child;
            float regular = AppFonts.width(button, AppFonts.regular(button.getContext()));
            float semibold = AppFonts.width(button, AppFonts.semiBold(button.getContext()));
            expected += (button == initialFocus ? semibold : regular) + margins.getMarginEnd();
            int width = (int) Math.ceil(Math.max(regular, semibold));
            margins.setMarginEnd(Math.round(expected) - actual - width);
            actual += width + margins.getMarginEnd();
            button.setLayoutParams(margins);
        }
    }

    /**
     * Acciones Scene24 fuera de una escena (error, recordatorio y mejor calidad):
     * el mismo foco SemiBold con ancho reservado que en las escenas, sin tocar las demás
     * vistas. Quien muestra debe pedir el foco inicial y llamar a
     * {@link #applyAndAnchorWindow24Buttons} si hay vecinas separadas por margen.
     */
    static void window24WhenFocused(View... views) {
        for (View view : views) {
            if (view == null) continue;
            setupWindow24Buttons(view);
            View.OnFocusChangeListener previous = view.getOnFocusChangeListener();
            view.setOnFocusChangeListener((v, focused) -> {
                setWindow24Button(v, focused);
                if (previous != null) previous.onFocusChange(v, focused);
            });
            setWindow24Button(view, view.isFocused());
        }
    }

    /** Aplica el ancho reservado y reancla las acciones separadas por margen (ver arriba). */
    static void applyAndAnchorWindow24Buttons(View root, View initialFocus) {
        if (root == null) return;
        applyWindow24Buttons(root);
        root.post(() -> anchorWindow24Buttons(root, initialFocus));
    }

    /**
     * Oculta {@code host} (p. ej. el menú de Opciones, que es translúcido sobre el video)
     * mientras la escena está abierta, para que detrás solo quede el video. Llamar después de
     * {@code show()}. Varias escenas encadenadas comparten un contador: el menú vuelve al
     * cerrarse la última.
     */
    static void hideHostWhileShown(Dialog dialog, View host) {
        Window window = dialog.getWindow();
        if (host == null || window == null || !dialog.isShowing()) return;
        View decor = window.getDecorView();
        Object tag = host.getTag(R.id.scene_host_hidden_count);
        int count = tag instanceof Integer ? (Integer) tag : 0;
        host.setTag(R.id.scene_host_hidden_count, count + 1);
        host.setVisibility(View.INVISIBLE);
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}

            @Override public void onViewDetachedFromWindow(View view) {
                decor.removeOnAttachStateChangeListener(this);
                Object current = host.getTag(R.id.scene_host_hidden_count);
                int left = (current instanceof Integer ? (Integer) current : 1) - 1;
                host.setTag(R.id.scene_host_hidden_count, Math.max(0, left));
                if (left <= 0) host.setVisibility(View.VISIBLE);
            }
        });
    }

    /** Oculta las barras del sistema también en la ventana del diálogo. */
    static void hideSystemBars(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            window.getDecorView().setSystemUiVisibility(
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                            | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }
}
