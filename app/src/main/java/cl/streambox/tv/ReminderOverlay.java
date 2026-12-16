package cl.streambox.tv;

import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Aviso compacto sobre cualquier app (requiere "Mostrar sobre otras apps"):
 * «Recordatorio · canal» con campana y el programa, con «Ver» a la derecha.
 * OK lleva al canal; Atrás o {@link #AUTO_DISMISS_MS} ms lo cierran.
 */
final class ReminderOverlay {
    static final long AUTO_DISMISS_MS = 15_000L;

    private static final int WINDOW_WIDTH_DP = 520;
    private static final int WINDOW_HEIGHT_DP = 380;

    // Ventana del sistema inflada con el contexto de la aplicación: guardarla en un campo
    // estático no retiene ninguna Activity (auditoría 0.6.01).
    @android.annotation.SuppressLint("StaticFieldLeak")
    private static View current;

    private ReminderOverlay() {
    }

    /**
     * Muestra el aviso; devuelve false si falta el permiso o la tele lo rechaza.
     * {@code channelIdentity} null abre VibeM3U en el canal que tenía.
     */
    static boolean show(Context context, String channelName, String title, String channelIdentity,
                        long startMillis) {
        Context app = context.getApplicationContext();
        if (!ReminderAlerts.canDrawOverlays(app)) return false;
        WindowManager windows = app.getSystemService(WindowManager.class);
        if (windows == null) return false;
        remove(windows);

        Context themed = new ContextThemeWrapper(app, R.style.Theme_VibeM3U);
        @android.annotation.SuppressLint("InflateParams") // Ventana propia: no hay vista padre.
        View card = LayoutInflater.from(themed).inflate(R.layout.reminder_overlay, null);
        ((TextView) card.findViewById(R.id.reminder_kicker)).setText(kicker(app));
        ((TextView) card.findViewById(R.id.reminder_title)).setText(title);
        TextView sub = card.findViewById(R.id.reminder_sub);
        if (sub != null) sub.setText(subtitle(app, channelName, startMillis));
        View watch = card.findViewById(R.id.reminder_watch);

        Handler handler = new Handler(Looper.getMainLooper());
        Runnable dismiss = () -> remove(windows);
        watch.setOnClickListener(view -> {
            handler.removeCallbacks(dismiss);
            remove(windows);
            // Por nombre: MainActivity usa API inestable de Media3 y no se referencia aquí.
            Intent open = new Intent()
                    .setClassName(app, "cl.streambox.tv.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            if (channelIdentity != null) {
                open.putExtra(ReminderAlerts.EXTRA_OPEN_CHANNEL_IDENTITY, channelIdentity);
            }
            app.startActivity(open);
        });
        watch.setOnKeyListener((view, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) {
                handler.removeCallbacks(dismiss);
                remove(windows);
            }
            return true;
        });

        float density = app.getResources().getDisplayMetrics().density;
        // Tamaño fijo (0.5.98): la sombra nace en la esquina y necesita espacio para
        // desvanecerse; con WRAP_CONTENT quedaba como una caja de bordes duros.
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.round(WINDOW_WIDTH_DP * density),
                Math.round(WINDOW_HEIGHT_DP * density),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.END;
        // 0.5.98: la ventana llega a la esquina (su sombra nace ahí); el texto lleva los
        // márgenes de TV dentro del layout.
        params.x = 0;
        params.y = 0;
        params.windowAnimations = android.R.style.Animation_Toast;
        params.setTitle("VibeM3U recordatorio");
        try {
            windows.addView(card, params);
        } catch (RuntimeException error) {
            return false;
        }
        current = card;
        watch.requestFocus();
        handler.postDelayed(dismiss, AUTO_DISMISS_MS);
        return true;
    }

    /** «Recordatorio · VibeM3U» en cian; el anillo cian va como drawable. */
    private static CharSequence kicker(Context context) {
        return context.getString(R.string.reminder_label) + " · " + context.getString(R.string.app_name);
    }

    /** «Canal · 19:30» con la hora en cian. */
    private static CharSequence subtitle(Context context, String channelName, long startMillis) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (channelName != null && !channelName.trim().isEmpty()) {
            text.append(channelName.trim()).append(" · ");
        }
        String time = new SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(new Date(startMillis > 0L ? startMillis : System.currentTimeMillis()));
        int start = text.length();
        text.append(time);
        text.setSpan(new ForegroundColorSpan(context.getColor(R.color.cyan)),
                start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private static void remove(WindowManager windows) {
        View card = current;
        current = null;
        if (card == null) return;
        try {
            windows.removeViewImmediate(card);
        } catch (RuntimeException ignored) {
            // Ya se había quitado.
        }
    }
}
