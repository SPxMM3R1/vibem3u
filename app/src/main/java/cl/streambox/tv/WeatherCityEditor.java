package cl.streambox.tv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/**
 * «Ciudad» de Opciones › Interfaz: la automática y las fijas se guardan al instante al apretar
 * OK; al terminar de escribir («Listo» o ▼) busca la ciudad: si hay una sola la guarda, y si hay
 * varias las lista debajo, escondiendo las fijas. Borrar un nombre escrito vuelve a la automática;
 * salir sin elegir deja la que estaba.
 */
final class WeatherCityEditor {
    private static final int IN_USE = 0xFF00B8D9;
    private static final int NORMAL = 0xA8FFFFFF;

    private final Context context;
    private final EditText field;
    private final LinearLayout presets;
    private final TextView status;
    private final LinearLayout results;
    private final ExecutorService executor;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Cambia con cada búsqueda o cancelación: una respuesta atrasada se descarta. */
    private int search;
    private boolean searching;
    /** Último nombre buscado: ▼ o Atrás no lo repiten, así nunca atrapan el foco. */
    private String searched = "";
    private boolean closed;

    WeatherCityEditor(EditText field, LinearLayout presets, TextView status, LinearLayout results,
                      ExecutorService executor) {
        this.context = field.getContext();
        this.field = field;
        this.presets = presets;
        this.status = status;
        this.results = results;
        this.executor = executor;
        field.setCursorVisible(false);
        TvKeyboard.openOnClick(field);
        field.setOnEditorActionListener((view, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            submit();
            return true;
        });
        field.setOnKeyListener((view, keyCode, event) -> onFieldKey(keyCode, event));
        field.setOnFocusChangeListener((view, focused) -> {
            if (focused) return;
            field.setCursorVisible(false);
            leaveIfFocusIsElsewhere();
        });
        buildPresets();
        showSaved();
    }

    void close() {
        closed = true;
        search++;
    }

    /** Con el foco en una fila (fija o resultado) la búsqueda sigue; en otro lado, se abandona. */
    private void leaveIfFocusIsElsewhere() {
        field.post(() -> {
            if (!closed && !field.hasFocus() && !presets.hasFocus() && !results.hasFocus()) {
                showSaved();
            }
        });
    }

    private boolean pending() {
        return !typed().equals(savedName()) && !typed().equals(searched);
    }

    /**
     * Atrás con un nombre recién escrito lo busca (en la tele Atrás también cierra el teclado);
     * con una búsqueda a medias vuelve al campo con la ciudad guardada.
     */
    boolean handleBack() {
        if (field.hasFocus() && pending()) {
            submit();
            return true;
        }
        if (!searching && results.getChildCount() == 0) return false;
        field.requestFocus();
        showSaved();
        return true;
    }

    private boolean onFieldKey(int keyCode, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            // Sube de una vez, sin llevar primero el cursor al inicio.
            View above = field.focusSearch(View.FOCUS_UP);
            return above != null && above.requestFocus(View.FOCUS_UP);
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (searching) return true;
            if (results.getChildCount() > 0) return results.getChildAt(0).requestFocus();
            if (pending()) {
                submit();
                return true;
            }
        }
        return false;
    }

    private String typed() {
        return field.getText().toString().trim();
    }

    /** Lo que muestra el campo por la guardada: vacío si es la automática o una fija. */
    private String savedName() {
        WeatherCity saved = WeatherCity.fromJson(WeatherCity.saved(context));
        return saved == null || isPreset(saved) ? "" : saved.place.city;
    }

    private static boolean isPreset(WeatherCity saved) {
        if (saved == null) return false;
        for (WeatherCity preset : WeatherCity.PRESETS) {
            if (preset.samePlace(saved)) return true;
        }
        return false;
    }

    /** Automática y las cinco fijas, una vez: al guardar solo se repintan, para no perder el foco. */
    private void buildPresets() {
        String detected = WeatherCity.detectedCity(context);
        addRow(presets, createRow(context.getString(R.string.weather_city_automatic),
                detected.isEmpty()
                        ? context.getString(R.string.weather_city_according_to_connection)
                        : context.getString(R.string.weather_city_automatic_detected, detected),
                NORMAL, view -> choosePreset(0)));
        for (int index = 0; index < WeatherCity.PRESETS.size(); index++) {
            int presetIndex = index + 1;
            addRow(presets, createRow(WeatherCity.PRESETS.get(index).place.city, null,
                    NORMAL, view -> choosePreset(presetIndex)));
        }
        AppFonts.exact(presets);
    }

    private void choosePreset(int index) {
        if (index == 0) {
            WeatherCity.save(context, "");
        } else {
            try {
                WeatherCity.save(context, WeatherCity.PRESETS.get(index - 1).toJson());
            } catch (JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        // Sin pedir el foco de vuelta: queda en la fila apretada.
        showSaved();
    }

    private void refreshPresets(WeatherCity saved) {
        if (presets.getChildCount() == 0) return;
        ViewGroup automatic = (ViewGroup) presets.getChildAt(0);
        if (automatic.getChildCount() > 1) {
            String detected = WeatherCity.detectedCity(context);
            ((TextView) automatic.getChildAt(1)).setText(detected.isEmpty()
                    ? context.getString(R.string.weather_city_according_to_connection)
                    : context.getString(R.string.weather_city_automatic_detected, detected));
        }
        for (int index = 0; index < presets.getChildCount(); index++) {
            boolean inUse = index == 0
                    ? saved == null
                    : saved != null && WeatherCity.PRESETS.get(index - 1).samePlace(saved);
            ViewGroup row = (ViewGroup) presets.getChildAt(index);
            if (row.getChildCount() > 0) {
                ((TextView) row.getChildAt(0)).setTextColor(inUse ? IN_USE : NORMAL);
            }
        }
    }

    /** ▼ de «Canal…» y ▲ del campo saltan a la lista o al campo según esté escondida. */
    private void updatePresetFocusLinks() {
        int count = presets.getChildCount();
        if (count == 0) return;
        boolean visible = presets.getVisibility() == View.VISIBLE;
        for (int index = 0; index < count; index++) {
            presets.getChildAt(index).setNextFocusUpId(index == 0
                    ? R.id.channel_up_next : presets.getChildAt(index - 1).getId());
            presets.getChildAt(index).setNextFocusDownId(index == count - 1
                    ? field.getId() : presets.getChildAt(index + 1).getId());
        }
        field.setNextFocusUpId(visible
                ? presets.getChildAt(count - 1).getId() : R.id.channel_up_next);
        View root = field.getRootView();
        View next = root.findViewById(R.id.channel_up_next);
        if (next != null) {
            next.setNextFocusDownId(visible ? presets.getChildAt(0).getId() : field.getId());
        }
        View previous = root.findViewById(R.id.channel_up_previous);
        if (previous != null) {
            previous.setNextFocusDownId(visible ? presets.getChildAt(0).getId() : field.getId());
        }
    }

    private void submit() {
        InputMethodManager keyboard =
                (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
        field.setCursorVisible(false);
        String name = typed();
        if (name.isEmpty()) {
            // Vacío sin una escrita guardada (automática o fija) no guarda nada; haber borrado
            // un nombre escrito antes sí vuelve a la automática.
            if (!savedName().isEmpty()) WeatherCity.save(context, "");
            showSaved();
            return;
        }
        searched = name;
        int current = ++search;
        searching = true;
        results.removeAllViews();
        status.setText(R.string.weather_city_searching);
        String country = WeatherCity.countryCode(context);
        try {
            executor.execute(() -> {
                List<WeatherCity> found = null;
                try {
                    found = WeatherCity.parseResults(
                            WeatherCity.fetch(WeatherCity.searchUrl(name)), country);
                } catch (IOException | JSONException | RuntimeException failed) {
                    // Se informa en pantalla.
                }
                List<WeatherCity> cities = found;
                handler.post(() -> {
                    if (current == search) showResults(cities);
                });
            });
        } catch (RejectedExecutionException closing) {
            searching = false;
        }
    }

    private void showResults(List<WeatherCity> cities) {
        searching = false;
        if (cities == null || cities.isEmpty()) {
            status.setText(cities == null
                    ? R.string.weather_city_failed : R.string.weather_city_not_found);
            return;
        }
        if (cities.size() == 1) {
            choose(cities.get(0));
            return;
        }
        status.setText(R.string.weather_city_pick);
        // Con varias coincidencias las fijas se esconden y el campo sube a su línea de hoy.
        presets.setVisibility(View.GONE);
        updatePresetFocusLinks();
        for (int index = 0; index < cities.size(); index++) {
            WeatherCity city = cities.get(index);
            addRow(results, createRow(city.place.city, city.region, NORMAL,
                    view -> choose(city)));
        }
        AppFonts.exact(results);
        results.getChildAt(0).setNextFocusUpId(field.getId());
        results.getChildAt(0).requestFocus();
    }

    /** Una fila de ciudad: nombre a 11 sp y, si lo trae, detalle a 9 sp a 8 dp a la derecha. */
    private LinearLayout createRow(String name, String subtitle, int nameColor,
                                   View.OnClickListener click) {
        LinearLayout row = new LinearLayout(context);
        row.setId(View.generateViewId());
        row.setNextFocusLeftId(row.getId());
        row.setNextFocusRightId(row.getId());
        row.setFocusable(true);
        row.setClickable(true);
        row.addView(text(name, 11f, nameColor));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView detail = text(subtitle, 9f, 0x80FFFFFF);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            beside.leftMargin = Math.round(8f * context.getResources().getDisplayMetrics().density);
            row.addView(detail, beside);
        }
        row.setOnClickListener(click);
        row.setOnFocusChangeListener((view, focused) -> {
            if (!focused) leaveIfFocusIsElsewhere();
        });
        return row;
    }

    private void addRow(LinearLayout parent, LinearLayout row) {
        // Cada fila mide 24 dp, el paso entre ciudades del mockup.
        float density = context.getResources().getDisplayMetrics().density;
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(24f * density)));
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(context);
        view.setIncludeFontPadding(false);
        view.setSingleLine(true);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setText(value);
        return view;
    }

    private void choose(WeatherCity city) {
        try {
            WeatherCity.save(context, city.toJson());
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        field.requestFocus();
        showSaved();
    }

    private void showSaved() {
        search++;
        searching = false;
        searched = "";
        results.removeAllViews();
        presets.setVisibility(View.VISIBLE);
        WeatherCity saved = WeatherCity.fromJson(WeatherCity.saved(context));
        refreshPresets(saved);
        // El campo muestra texto solo si la guardada no es la automática ni una fija.
        boolean custom = saved != null && !isPreset(saved);
        field.setTextColor(context.getColorStateList(custom
                ? R.color.weather_city_in_use : R.color.playlist_url_text));
        field.setHint(context.getString(R.string.weather_city_write_hint));
        field.setText(custom ? saved.place.city : "");
        field.setSelection(field.length());
        status.setText(custom
                ? context.getString(R.string.weather_city_saved_help, saved.region) : "");
        updatePresetFocusLinks();
    }
}
