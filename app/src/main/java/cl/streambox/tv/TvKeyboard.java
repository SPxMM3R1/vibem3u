package cl.streambox.tv;

import android.content.Context;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/**
 * Teclado en la tele: {@code TextView.onKeyUp} abre el teclado solo si el campo no tiene
 * {@code OnClickListener}; como acá lo ponemos para mostrar el cursor, el teclado se pide
 * a mano al apretar OK.
 */
final class TvKeyboard {
    private TvKeyboard() {}

    static void openOnClick(EditText field) {
        field.setOnClickListener(view -> {
            field.requestFocus();
            field.setCursorVisible(true);
            InputMethodManager keyboard = (InputMethodManager) field.getContext()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(field, 0);
        });
    }
}
