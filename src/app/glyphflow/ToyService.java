package app.glyphflow;

import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.SystemClock;
import android.util.Log;
import com.nothing.ketchum.Glyph;
import com.nothing.ketchum.GlyphException;
import com.nothing.ketchum.GlyphMatrixFrame;
import com.nothing.ketchum.GlyphMatrixManager;
import com.nothing.ketchum.GlyphMatrixObject;
import com.nothing.ketchum.GlyphToy;

public class ToyService extends Service implements GlyphMatrixManager.Callback {
  private final Handler handler = new Handler(Looper.getMainLooper(), this::onMessage);
  private final Messenger messenger = new Messenger(handler);
  private final Ticker ticker = new Ticker();
  private final SharedPreferences.OnSharedPreferenceChangeListener changed = (prefs, key) -> {
    if (Weather.SCREEN_ON_ANIM.equals(key)) screenOnStartMs = 0;
    render();
  };
  private GlyphMatrixManager manager;
  private boolean connected;
  private static final long DETAIL = 5000;
  private final Runnable animate = this::render;
  private final Runnable hideDetail = () -> {
    detail = false;
    render();
  };
  private Pocket pocket;
  private boolean fetching;
  private boolean detail;
  private long screenOnStartMs;
  private String lastScreenOnId = "";
  private String overlayAnimId = AnimationStore.BUILTIN_COIN;
  private long overlayStartMs;
  private long overlayUntilMs;
  private int overlayPriority;

  @Override
  public IBinder onBind(Intent intent) {
    IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_TICK);
    filter.addAction(Intent.ACTION_TIME_CHANGED);
    filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
    filter.addAction(Intent.ACTION_SCREEN_ON);
    filter.addAction(Intent.ACTION_SCREEN_OFF);
    filter.addAction(Intent.ACTION_USER_PRESENT);
    registerReceiver(ticker, filter);
    Weather.prefs(this).registerOnSharedPreferenceChangeListener(changed);
    pocket = new Pocket(getSystemService(SensorManager.class), this::render);
    pocket.start();
    PaymentMonitor.setListener(this::onTrigger);
    manager = GlyphMatrixManager.getInstance(getApplicationContext());
    manager.init(this);
    return messenger.getBinder();
  }

  @Override
  public boolean onUnbind(Intent intent) {
    PaymentMonitor.setListener(null);
    unregisterReceiver(ticker);
    handler.removeCallbacks(animate);
    handler.removeCallbacks(hideDetail);
    pocket.stop();
    Weather.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);
    connected = false;
    manager.turnOff();
    manager.unInit();
    manager = null;
    return false;
  }

  @Override
  public void onServiceConnected(ComponentName name) {
    handler.post(() -> {
      if (manager == null) return;
      manager.register(Glyph.DEVICE_23112);
      connected = true;
      tick();
    });
  }

  @Override
  public void onServiceDisconnected(ComponentName name) {
    connected = false;
  }

  private void onTrigger(String animId, long durationMs, int priority, String reason) {
    handler.post(() -> {
      long now = SystemClock.uptimeMillis();
      if (now < overlayUntilMs && priority < overlayPriority) {
        return;
      }
      overlayAnimId = animId;
      overlayPriority = priority;
      overlayStartMs = now;
      overlayUntilMs = now + durationMs;
      render();
    });
  }

  void tick() {
    pocket.check();
    render();
    if (fetching || !Weather.stale(this)) return;
    fetching = true;
    new Thread(() -> {
      Weather.refresh(this);
      handler.post(() -> {
        fetching = false;
        render();
      });
    }).start();
  }

  void onUserPresent() {
    tick();
    if (!Weather.isUnlockedInteractive(this)) {
      handler.postDelayed(animate, 150);
    }
  }

  private boolean onMessage(Message message) {
    if (message.what != GlyphToy.MSG_GLYPH_TOY) return false;
    String event = message.getData().getString(GlyphToy.MSG_GLYPH_TOY_DATA);
    if (GlyphToy.EVENT_AOD.equals(event)) tick();
    if (GlyphToy.EVENT_CHANGE.equals(event) && Weather.fresh(this)) {
      detail = true;
      render();
      handler.removeCallbacks(hideDetail);
      handler.postDelayed(hideDetail, DETAIL);
    }
    return true;
  }

  private void render() {
    handler.removeCallbacks(animate);
    if (!connected || manager == null) return;

    long now = SystemClock.uptimeMillis();
    int[] levels;
    long delayMs = 0;

    if (now < overlayUntilMs) {
      AnimationStore.Animation anim = AnimationStore.resolveOrDefault(
          this, overlayAnimId,
          overlayPriority == PaymentMonitor.PRIORITY_PAYMENT ? AnimationStore.BUILTIN_COIN : AnimationStore.BUILTIN_PULSE);
      AnimationStore.FrameSample sample = AnimationStore.frameAt(anim, now - overlayStartMs);
      levels = Weather.dim(this, sample.pixels());
      delayMs = Math.min(sample.delayMs(), Math.max(20L, overlayUntilMs - now));
    } else if (detail) {
      levels = Weather.detail(this);
    } else if (Weather.sampleLeft(this) > 0) {
      levels = Weather.frame(this);
      long interval = Weather.interval(this);
      delayMs = interval > 0 ? interval - System.currentTimeMillis() % interval : Weather.sampleLeft(this);
    } else if (pocket.inside() && Weather.prefs(this).getBoolean(Weather.POCKET, true)) {
      levels = new int[Face.SIZE * Face.SIZE];
    } else if (Weather.isUnlockedInteractive(this) && Weather.prefs(this).getBoolean(Weather.ANIMATE, true)) {
      AnimationStore.Animation screenAnim = AnimationStore.resolveScreenOn(this);
      if (screenAnim != null) {
        if (screenOnStartMs == 0 || !screenAnim.id().equals(lastScreenOnId)) {
          screenOnStartMs = now;
          lastScreenOnId = screenAnim.id();
        }
        AnimationStore.FrameSample sample = AnimationStore.frameAt(screenAnim, now - screenOnStartMs);
        levels = Weather.dim(this, sample.pixels());
        delayMs = sample.delayMs();
      } else {
        screenOnStartMs = 0;
        levels = Weather.frame(this);
        long interval = Weather.interval(this);
        if (interval > 0) delayMs = interval - System.currentTimeMillis() % interval;
      }
    } else {
      screenOnStartMs = 0;
      levels = Weather.frame(this);
      long interval = Weather.interval(this);
      if (interval > 0) delayMs = interval - System.currentTimeMillis() % interval;
    }

    if (delayMs > 0) handler.postDelayed(animate, delayMs);

    Bitmap bitmap = Bitmap.createBitmap(Face.SIZE, Face.SIZE, Bitmap.Config.ARGB_8888);
    for (int i = 0; i < levels.length; i++) {
      bitmap.setPixel(i % Face.SIZE, i / Face.SIZE, Color.rgb(levels[i], levels[i], levels[i]));
    }
    try {
      GlyphMatrixObject object = new GlyphMatrixObject.Builder().setImageSource(bitmap).build();
      manager.setMatrixFrame(new GlyphMatrixFrame.Builder().addTop(object).build(this).render());
    } catch (GlyphException | RuntimeException rejected) {
      Log.w("GlyphFlow", "Frame rejected", rejected);
    }
  }
}
