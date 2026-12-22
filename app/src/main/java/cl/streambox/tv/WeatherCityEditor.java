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
 * Campo «Ciudad» de Opciones › Interfaz. Al terminar de escribir («Listo» o ▼) busca la ciudad:
 * si hay una sola la guarda, y si hay varias las lista debajo. Vacío vuelve a la automática; salir
 * sin elegir deja la que estaba.
 */
final class WeatherCityEditor {
    private final Context context;
    private final EditText field;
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

    WeatherCityEditor(EditText field, TextView status, LinearLayout results,
                      ExecutorService executor) {
        this.context = field.getContext();
        this.field = field;
        this.status = status;
        this.results = results;
        this.executor = executor;
        field.setCursorVisible(false);
        field.setOnClickListener(view -> field.setCursorVisible(true));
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
        showSaved();
    }

    void close() {
        closed = true;
        search++;
    }

    /** Con el foco en un resultado la búsqueda sigue; en otro lado, se abandona. */
    private void leaveIfFocusIsElsewhere() {
        field.post(() -> {
            if (!closed && !field.hasFocus() && !results.hasFocus()) showSaved();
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

    private String savedName() {
        WeatherCity saved = WeatherCity.fromJson(WeatherCity.saved(context));
        return saved == null ? "" : saved.place.city;
    }

    private void submit() {
        InputMethodManager keyboard =
                (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
        field.setCursorVisible(false);
        String name = typed();
        if (name.isEmpty()) {
            WeatherCity.save(context, "");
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
                            MainGuide.fetchGuideWeatherText(WeatherCity.searchUrl(name)), country);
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
        float density = context.getResources().getDisplayMetrics().density;
        for (int index = 0; index < cities.size(); index++) {
            WeatherCity city = cities.get(index);
            LinearLayout row = new LinearLayout(context);
            row.setId(View.generateViewId());
            row.setNextFocusLeftId(row.getId());
            row.setNextFocusRightId(row.getId());
            row.setFocusable(true);
            row.setClickable(true);
            TextView name = text(city.place.city, 11f, 0xA8FFFFFF);
            row.addView(name);
            TextView region = text(city.region, 9f, 0x80FFFFFF);
            region.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            beside.leftMargin = Math.round(8f * density);
            row.addView(region, beside);
            row.setOnClickListener(view -> choose(city));
            row.setOnFocusChangeListener((view, focused) -> {
                if (!focused) leaveIfFocusIsElsewhere();
            });
            // Cada fila mide 24 dp, el paso entre ciudades del mockup.
            results.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(24f * density)));
        }
        AppFonts.exact(results);
        results.getChildAt(0).setNextFocusUpId(field.getId());
        results.getChildAt(0).requestFocus();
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
        WeatherCity saved = WeatherCity.fromJson(WeatherCity.saved(context));
        String detected = WeatherCity.detectedCity(context);
        field.setHint(detected.isEmpty()
                ? context.getString(R.string.weather_city_automatic)
                : context.getString(R.string.weather_city_automatic_detected, detected));
        field.setText(saved == null ? "" : saved.place.city);
        field.setSelection(field.length());
        status.setText(saved == null ? context.getString(R.string.weather_city_automatic_help)
                : context.getString(R.string.weather_city_saved_help, saved.region));
    }
}
