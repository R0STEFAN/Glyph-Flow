package app.glyphflow;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import com.nothing.ketchum.Glyph;
import com.nothing.ketchum.GlyphMatrixFrame;
import com.nothing.ketchum.GlyphMatrixManager;
import com.nothing.ketchum.GlyphMatrixObject;

public final class AppMatrixOverlay implements GlyphMatrixManager.Callback {
  private static AppMatrixOverlay active;
  private final Context context;
  private final AnimationStore.Animation animation;
  private final long durationMs;
  private final int priority;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private GlyphMatrixManager manager;
  private long startMs;
  private boolean stopped;

  private AppMatrixOverlay(Context context, AnimationStore.Animation animation, long durationMs, int priority) {
    this.context = context.getApplicationContext();
    this.animation = animation;
    this.durationMs = durationMs;
    this.priority = priority;
  }

  public static synchronized void play(Context context, AnimationStore.Animation animation, long durationMs, int priority) {
    if (active != null && !active.stopped && priority < active.priority) {
      return;
    }
    if (active != null) active.stop();
    active = new AppMatrixOverlay(context, animation, durationMs, priority);
    active.start();
  }

  private void start() {
    manager = GlyphMatrixManager.getInstance(context);
    manager.init(this);
  }

  @Override
  public void onServiceConnected(ComponentName name) {
    handler.post(() -> {
      if (stopped || manager == null) return;
      manager.register(Glyph.DEVICE_23112);
      startMs = SystemClock.uptimeMillis();
      tick();
    });
  }

  @Override
  public void onServiceDisconnected(ComponentName name) {
    stop();
  }

  private void tick() {
    if (stopped || manager == null) return;
    long elapsed = SystemClock.uptimeMillis() - startMs;
    if (elapsed >= durationMs) {
      stop();
      return;
    }
    AnimationStore.FrameSample sample = AnimationStore.frameAt(animation, elapsed);
    int[] levels = Weather.dim(context, sample.pixels());
    Bitmap bitmap = Bitmap.createBitmap(Face.SIZE, Face.SIZE, Bitmap.Config.ARGB_8888);
    for (int i = 0; i < levels.length; i++) {
      bitmap.setPixel(i % Face.SIZE, i / Face.SIZE, Color.rgb(levels[i], levels[i], levels[i]));
    }
    try {
      GlyphMatrixObject obj = new GlyphMatrixObject.Builder().setImageSource(bitmap).build();
      manager.setAppMatrixFrame(new GlyphMatrixFrame.Builder().addTop(obj).build(context));
    } catch (Exception e) {
      Log.w("GlyphFlow", "Overlay frame rejected", e);
    }
    handler.postDelayed(this::tick, Math.min(sample.delayMs(), (int) Math.max(20, durationMs - elapsed)));
  }

  private synchronized void stop() {
    if (stopped) return;
    stopped = true;
    handler.removeCallbacksAndMessages(null);
    if (manager != null) {
      try {
        manager.closeAppMatrix();
      } catch (Exception ignored) {}
      try {
        manager.unInit();
      } catch (Exception ignored) {}
      manager = null;
    }
    if (active == this) active = null;
  }
}
