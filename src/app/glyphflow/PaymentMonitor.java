package app.glyphflow;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;

public final class PaymentMonitor {
  public static final int PRIORITY_NOTIFICATION = 1;
  public static final int PRIORITY_PAYMENT = 2;

  public interface Listener {
    void onTrigger(String animId, long durationMs, int priority, String reason);
  }

  private static final String PREFS = "payment_monitor";
  private static final String LOGS_KEY = "logs";
  private static final int MAX_LOGS = 25;
  private static final long PAYMENT_COOLDOWN_MS = 8000L;
  private static final long APP_COOLDOWN_MS = 3500L;
  private static long lastPaymentAt;
  private static final Map<String, Long> LAST_APP_AT = new HashMap<>();
  private static Listener activeListener;

  private PaymentMonitor() {}

  public static synchronized void setListener(Listener listener) {
    activeListener = listener;
  }

  public static SharedPreferences prefs(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  public static synchronized void logOnly(Context context, String source, String pkg, String detail) {
    appendLog(context, source + " [" + shortPkg(pkg) + "] " + detail);
  }

  public static void trigger(Context context, String source, String pkg, String detail) {
    long now = System.currentTimeMillis();
    boolean skip;
    Listener listener;
    synchronized (PaymentMonitor.class) {
      skip = (now - lastPaymentAt) < PAYMENT_COOLDOWN_MS;
      if (!skip) lastPaymentAt = now;
      listener = activeListener;
    }
    if (skip) {
      appendLog(context, source + " [" + shortPkg(pkg) + "] (cooldown) " + detail);
      return;
    }
    appendLog(context, "PAY! " + source + " [" + shortPkg(pkg) + "] " + detail);
    String animId = AnimationStore.activePaymentId(context);
    long duration = Weather.prefs(context).getInt(Weather.PAYMENT_DURATION_MS, Weather.DEFAULT_PAYMENT_DURATION_MS);
    dispatchPlayback(context.getApplicationContext(), listener, animId, duration, PRIORITY_PAYMENT, detail);
  }

  public static void triggerAppNotification(
      Context context, String pkg, String appLabel, String animId, long durationMs, String detail) {
    long now = System.currentTimeMillis();
    boolean skip;
    Listener listener;
    synchronized (PaymentMonitor.class) {
      Long prev = LAST_APP_AT.get(pkg);
      skip = prev != null && (now - prev) < APP_COOLDOWN_MS;
      if (!skip) LAST_APP_AT.put(pkg, now);
      listener = activeListener;
    }
    if (skip) return;
    appendLog(context, "APP [" + appLabel + "] " + detail);
    dispatchPlayback(context.getApplicationContext(), listener, animId, durationMs, PRIORITY_NOTIFICATION, appLabel);
  }

  public static void testTrigger(Context context) {
    testAnimation(context, AnimationStore.activePaymentId(context),
        Weather.prefs(context).getInt(Weather.PAYMENT_DURATION_MS, Weather.DEFAULT_PAYMENT_DURATION_MS),
        PRIORITY_PAYMENT, "TEST Payment simulation");
  }

  public static void testAnimation(Context context, String animId, long durationMs, int priority, String logLabel) {
    Listener listener;
    synchronized (PaymentMonitor.class) {
      if (priority == PRIORITY_PAYMENT) lastPaymentAt = System.currentTimeMillis();
      listener = activeListener;
    }
    appendLog(context, logLabel);
    dispatchPlayback(context.getApplicationContext(), listener, animId, durationMs, priority, logLabel);
  }

  private static void dispatchPlayback(
      Context appContext, Listener listener, String animId, long durationMs, int priority, String detail) {
    if (listener != null) {
      listener.onTrigger(animId, durationMs, priority, detail);
    } else {
      AnimationStore.Animation anim = AnimationStore.resolveOrDefault(
          appContext, animId, priority == PRIORITY_PAYMENT ? AnimationStore.BUILTIN_COIN : AnimationStore.BUILTIN_PULSE);
      AppMatrixOverlay.play(appContext, anim, durationMs, priority);
    }
  }

  public static synchronized String[] logs(Context context) {
    String raw = prefs(context).getString(LOGS_KEY, "[]");
    try {
      JSONArray arr = new JSONArray(raw);
      String[] out = new String[arr.length()];
      for (int i = 0; i < arr.length(); i++) out[i] = arr.getString(i);
      return out;
    } catch (Exception ignored) {
      return new String[0];
    }
  }

  public static synchronized void clearLogs(Context context) {
    prefs(context).edit().putString(LOGS_KEY, "[]").apply();
  }

  private static synchronized void appendLog(Context context, String entry) {
    String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
    String line = time + " • " + entry;
    String[] prev = logs(context);
    JSONArray next = new JSONArray();
    next.put(line);
    for (int i = 0; i < prev.length && i < MAX_LOGS - 1; i++) next.put(prev[i]);
    prefs(context).edit().putString(LOGS_KEY, next.toString()).apply();
  }

  private static String shortPkg(String pkg) {
    if (pkg == null) return "?";
    if (pkg.contains("walletnfcrel")) return "Wallet";
    if (pkg.contains("ftband.mono")) return "Mono";
    if (pkg.contains("privatbank")) return "Privat24";
    if (pkg.contains("abank")) return "A-Bank";
    if (pkg.contains("novapay")) return "NovaPay";
    if (pkg.equals("com.google.android.gms")) return "GMS";
    return pkg;
  }
}
