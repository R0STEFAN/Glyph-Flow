package app.glyphflow;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AnimationStore {
  public static final String WEATHER_MODE_ID = "__weather__";
  public static final String BUILTIN_CAKE = "builtin_minecraft_cake";
  public static final String BUILTIN_COIN = "builtin_coin";
  public static final String BUILTIN_PULSE = "builtin_pulse";
  private static final int CIRCLE_LED_COUNT = 489;
  private static final int GRID_LED_COUNT = Face.SIZE * Face.SIZE;
  private static final int DEFAULT_DURATION = 70;
  private static final Map<String, Animation> CACHE = new HashMap<>();

  public record Animation(
      String id,
      String title,
      String author,
      boolean builtIn,
      int[][] frames,
      int[] durationsMs,
      int totalDurationMs) {
    public int previewIndex() {
      return frames.length > 0 ? Math.min(frames.length - 1, frames.length / 4) : 0;
    }
  }

  public record FrameSample(int[] pixels, int delayMs) {}

  private AnimationStore() {}

  public static String activeScreenOnId(Context context) {
    return Weather.prefs(context).getString(Weather.SCREEN_ON_ANIM, BUILTIN_CAKE);
  }

  public static void setActiveScreenOnId(Context context, String id) {
    Weather.prefs(context).edit().putString(Weather.SCREEN_ON_ANIM, id).apply();
  }

  public static String activePaymentId(Context context) {
    return Weather.prefs(context).getString(Weather.PAYMENT_ANIM, BUILTIN_COIN);
  }

  public static void setActivePaymentId(Context context, String id) {
    Weather.prefs(context).edit().putString(Weather.PAYMENT_ANIM, id).apply();
  }

  public static synchronized List<Animation> list(Context context) {
    List<Animation> result = new ArrayList<>();
    result.add(getOrLoadBuiltin(context, BUILTIN_CAKE));
    result.add(getOrLoadBuiltin(context, BUILTIN_COIN));
    result.add(getOrLoadBuiltin(context, BUILTIN_PULSE));

    File dir = animationsDir(context);
    File[] files = dir.listFiles();
    if (files != null) {
      Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
      for (File file : files) {
        if (!file.getName().endsWith(".json")) continue;
        String id = file.getName().substring(0, file.getName().length() - 5);
        Animation anim = findById(context, id);
        if (anim != null) result.add(anim);
      }
    }
    return result;
  }

  public static synchronized Animation findById(Context context, String id) {
    if (id == null || id.isEmpty() || WEATHER_MODE_ID.equals(id)) return null;
    Animation cached = CACHE.get(id);
    if (cached != null) return cached;
    if (BUILTIN_CAKE.equals(id) || BUILTIN_COIN.equals(id) || BUILTIN_PULSE.equals(id)) {
      return getOrLoadBuiltin(context, id);
    }
    File file = new File(animationsDir(context), safeName(id) + ".json");
    if (!file.exists()) return null;
    try (FileInputStream in = new FileInputStream(file)) {
      String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      Animation parsed = parseGlyphJson(raw, id, id, false);
      CACHE.put(id, parsed);
      return parsed;
    } catch (Exception ignored) {
      return null;
    }
  }

  public static Animation resolveScreenOn(Context context) {
    String id = activeScreenOnId(context);
    if (WEATHER_MODE_ID.equals(id)) return null;
    Animation anim = findById(context, id);
    return anim != null ? anim : findById(context, BUILTIN_CAKE);
  }

  public static Animation resolvePayment(Context context) {
    String id = activePaymentId(context);
    Animation anim = findById(context, id);
    return anim != null ? anim : findById(context, BUILTIN_COIN);
  }

  public static Animation resolveOrDefault(Context context, String id, String fallbackId) {
    Animation anim = findById(context, id);
    if (anim != null) return anim;
    Animation fb = findById(context, fallbackId);
    return fb != null ? fb : findById(context, BUILTIN_COIN);
  }

  public static synchronized Animation importFromUri(Context context, Uri uri) throws Exception {
    String raw;
    try (InputStream in = context.getContentResolver().openInputStream(uri)) {
      if (in == null) throw new IllegalArgumentException("Cannot open file");
      raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    String fallbackName = displayName(context, uri);
    String slug = safeName(fallbackName.replaceAll("\\.json$", ""));
    if (slug.isEmpty()) slug = "anim";
    String id = "imp_" + System.currentTimeMillis() + "_" + slug;
    Animation parsed = parseGlyphJson(raw, fallbackName.replaceAll("\\.json$", ""), id, false);
    File out = new File(animationsDir(context), id + ".json");
    try (FileOutputStream fos = new FileOutputStream(out)) {
      fos.write(raw.getBytes(StandardCharsets.UTF_8));
    }
    CACHE.put(id, parsed);
    return parsed;
  }

  public static synchronized boolean deleteImported(Context context, String id) {
    if (id == null || id.startsWith("builtin_") || WEATHER_MODE_ID.equals(id)) return false;
    CACHE.remove(id);
    File file = new File(animationsDir(context), safeName(id) + ".json");
    boolean deleted = file.exists() && file.delete();
    SharedPreferences prefs = Weather.prefs(context);
    SharedPreferences.Editor ed = prefs.edit();
    if (id.equals(prefs.getString(Weather.SCREEN_ON_ANIM, ""))) ed.putString(Weather.SCREEN_ON_ANIM, BUILTIN_CAKE);
    if (id.equals(prefs.getString(Weather.PAYMENT_ANIM, ""))) ed.putString(Weather.PAYMENT_ANIM, BUILTIN_COIN);
    ed.apply();
    AppRulesStore.replaceAnimUsage(context, id, BUILTIN_PULSE);
    return deleted;
  }

  public static FrameSample frameAt(Animation anim, long elapsedMs) {
    if (anim == null || anim.frames().length == 0) return new FrameSample(new int[GRID_LED_COUNT], 500);
    int total = Math.max(1, anim.totalDurationMs());
    long pos = ((elapsedMs % total) + total) % total;
    int acc = 0;
    for (int i = 0; i < anim.frames().length; i++) {
      int d = anim.durationsMs()[i];
      if (pos < acc + d) {
        return new FrameSample(anim.frames()[i], Math.max(20, (int) (acc + d - pos)));
      }
      acc += d;
    }
    return new FrameSample(anim.frames()[0], Math.max(20, anim.durationsMs()[0]));
  }

  public static Animation parseGlyphJson(String raw, String fallbackTitle, String id, boolean builtIn) throws Exception {
    JSONObject root = new JSONObject(raw);
    JSONArray framesJson = root.getJSONArray("frames");
    if (framesJson.length() == 0) throw new IllegalArgumentException("Empty frames");
    JSONObject meta = root.optJSONObject("meta");
    String title = meta != null ? meta.optString("title", "").trim() : "";
    if (title.isEmpty()) title = fallbackTitle;
    String author = meta != null ? meta.optString("author", "").trim() : "";

    int count = framesJson.length();
    int[][] frames = new int[count][];
    int[] durations = new int[count];
    int total = 0;
    for (int i = 0; i < count; i++) {
      JSONObject frameObj = framesJson.getJSONObject(i);
      JSONArray pixels = frameObj.getJSONArray("p");
      frames[i] = decodePixels(pixels);
      int d = frameObj.optInt("d", DEFAULT_DURATION);
      if (d < 20) d = 20;
      if (d > 10000) d = 10000;
      durations[i] = d;
      total += d;
    }
    return new Animation(id, title, author, builtIn, frames, durations, total);
  }

  public static int[] decodePixels(JSONArray p) throws Exception {
    int len = p.length();
    int[] grid = new int[GRID_LED_COUNT];
    if (len == CIRCLE_LED_COUNT) {
      int idx = 0;
      for (int y = 0; y < Face.SIZE; y++) {
        int hw = Face.HALF_WIDTHS[y];
        for (int x = 12 - hw; x <= 12 + hw; x++) {
          int v = clamp(p.getInt(idx++));
          grid[y * Face.SIZE + x] = v;
        }
      }
      return grid;
    }
    if (len == GRID_LED_COUNT) {
      for (int y = 0; y < Face.SIZE; y++) {
        for (int x = 0; x < Face.SIZE; x++) {
          if (Face.led(x, y)) grid[y * Face.SIZE + x] = clamp(p.getInt(y * Face.SIZE + x));
        }
      }
      return grid;
    }
    throw new IllegalArgumentException("Unsupported pixel array length: " + len);
  }

  private static Animation getOrLoadBuiltin(Context context, String id) {
    Animation cached = CACHE.get(id);
    if (cached != null) return cached;
    Animation created;
    if (BUILTIN_CAKE.equals(id)) {
      created = loadRawCake(context);
    } else if (BUILTIN_COIN.equals(id)) {
      created = buildCoinAnimation();
    } else {
      created = buildPulseAnimation();
    }
    CACHE.put(id, created);
    return created;
  }

  private static Animation loadRawCake(Context context) {
    try (InputStream in = context.getResources().openRawResource(R.raw.minecraft_cake)) {
      String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      return parseGlyphJson(raw, "Minecraft Cake", BUILTIN_CAKE, true);
    } catch (Exception ignored) {
      return buildPulseAnimation();
    }
  }

  private static Animation buildCoinAnimation() {
    // 10 frames spinning coin + 6 frames bold checkmark celebration
    int totalFrames = 16;
    int[][] frames = new int[totalFrames][GRID_LED_COUNT];
    int[] durations = new int[totalFrames];
    double[] widths = {8.5, 6.8, 4.5, 2.2, 1.0, 2.2, 4.5, 6.8, 8.5, 8.5};
    for (int f = 0; f < 10; f++) {
      durations[f] = 65;
      double rx = widths[f];
      double ry = 8.5;
      for (int y = 0; y < Face.SIZE; y++) {
        for (int x = 0; x < Face.SIZE; x++) {
          if (!Face.led(x, y)) continue;
          double dx = x - 12.0;
          double dy = y - 12.0;
          double norm = (dx * dx) / (rx * rx) + (dy * dy) / (ry * ry);
          if (norm <= 1.0 && norm >= 0.58) {
            frames[f][y * Face.SIZE + x] = 255;
          } else if (norm < 0.58) {
            // Inner coin shine + vertical bar when facing front
            boolean innerMark = rx >= 4.0 && Math.abs(dx) <= 1.1 && Math.abs(dy) <= 4.2;
            boolean innerCross = rx >= 6.5 && Math.abs(dy + 1.5) <= 0.8 && Math.abs(dx) <= 2.5;
            frames[f][y * Face.SIZE + x] = (innerMark || innerCross) ? 245 : 70;
          }
        }
      }
      // Subtle sparkle dots outside coin
      if (f % 2 == 0) {
        setIfLed(frames[f], 4, 4, 170);
        setIfLed(frames[f], 20, 20, 170);
      } else {
        setIfLed(frames[f], 20, 4, 170);
        setIfLed(frames[f], 4, 20, 170);
      }
    }
    // Checkmark + ring confirmation frames
    String[] check = {
      ".............",
      "...........#.",
      "..........##.",
      ".........##..",
      "........##...",
      ".#.....##....",
      ".##...##.....",
      "..##.##......",
      "...###.......",
      "....#........"
    };
    for (int f = 10; f < totalFrames; f++) {
      durations[f] = f == 15 ? 450 : 90;
      double ringR = 9.0 + (f - 10) * 0.6;
      for (int y = 0; y < Face.SIZE; y++) {
        for (int x = 0; x < Face.SIZE; x++) {
          if (!Face.led(x, y)) continue;
          double d = Math.hypot(x - 12.0, y - 12.0);
          if (Math.abs(d - ringR) <= 0.8) {
            frames[f][y * Face.SIZE + x] = Math.max(60, 230 - (f - 10) * 30);
          }
        }
      }
      for (int cy = 0; cy < check.length; cy++) {
        for (int cx = 0; cx < check[cy].length(); cx++) {
          if (check[cy].charAt(cx) == '#') {
            setIfLed(frames[f], 6 + cx, 7 + cy, 255);
          }
        }
      }
    }
    int total = 0;
    for (int d : durations) total += d;
    return new Animation(BUILTIN_COIN, "Payment Coin", "GlyphFlow", true, frames, durations, total);
  }

  private static Animation buildPulseAnimation() {
    int count = 16;
    int[][] frames = new int[count][GRID_LED_COUNT];
    int[] durations = new int[count];
    for (int f = 0; f < count; f++) {
      durations[f] = 75;
      double r1 = ((f / (double) count) * 12.5);
      double r2 = (((f + count / 2) % count) / (double) count) * 12.5;
      for (int y = 0; y < Face.SIZE; y++) {
        for (int x = 0; x < Face.SIZE; x++) {
          if (!Face.led(x, y)) continue;
          double d = Math.hypot(x - 12.0, y - 12.0);
          int b1 = Math.abs(d - r1) < 1.1 ? (int) (240 * (1.0 - r1 / 14.0)) : 0;
          int b2 = Math.abs(d - r2) < 1.1 ? (int) (240 * (1.0 - r2 / 14.0)) : 0;
          frames[f][y * Face.SIZE + x] = clamp(Math.max(b1, b2));
        }
      }
    }
    return new Animation(BUILTIN_PULSE, "Pulse Radar", "GlyphFlow", true, frames, durations, count * 75);
  }

  private static void setIfLed(int[] grid, int x, int y, int level) {
    if (Face.led(x, y)) grid[y * Face.SIZE + x] = clamp(level);
  }

  private static int clamp(int v) {
    return v < 0 ? 0 : Math.min(255, v);
  }

  private static File animationsDir(Context context) {
    File dir = new File(context.getFilesDir(), "animations");
    if (!dir.exists()) dir.mkdirs();
    return dir;
  }

  private static String safeName(String name) {
    return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
  }

  private static String displayName(Context context, Uri uri) {
    try (Cursor c = context.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (c != null && c.moveToFirst()) {
        String name = c.getString(0);
        if (name != null && !name.isEmpty()) return name;
      }
    } catch (Exception ignored) {}
    String path = uri.getLastPathSegment();
    return path != null ? path : "animation.json";
  }
}
