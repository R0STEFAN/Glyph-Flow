package app.glyphflow;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AppRulesStore {
  private static final String PREFS = "app_rules";
  private static final String KEY_RULES = "rules";
  public static final int DEFAULT_DURATION_MS = 4000;

  public record AppRule(String pkg, String label, String animId, int durationMs, boolean enabled) {}
  public record InstalledApp(String pkg, String label) {}

  private AppRulesStore() {}

  public static SharedPreferences prefs(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  public static synchronized List<AppRule> list(Context context) {
    List<AppRule> out = new ArrayList<>();
    String raw = prefs(context).getString(KEY_RULES, "[]");
    try {
      JSONArray arr = new JSONArray(raw);
      for (int i = 0; i < arr.length(); i++) {
        JSONObject obj = arr.getJSONObject(i);
        String pkg = obj.optString("pkg", "");
        if (pkg.isEmpty()) continue;
        out.add(new AppRule(
            pkg,
            obj.optString("label", pkg),
            obj.optString("animId", AnimationStore.BUILTIN_PULSE),
            Math.max(1000, obj.optInt("durationMs", DEFAULT_DURATION_MS)),
            obj.optBoolean("enabled", true)));
      }
    } catch (Exception ignored) {}
    return out;
  }

  public static synchronized void upsert(Context context, AppRule rule) {
    List<AppRule> rules = list(context);
    List<AppRule> next = new ArrayList<>();
    boolean replaced = false;
    for (AppRule r : rules) {
      if (r.pkg().equals(rule.pkg())) {
        next.add(rule);
        replaced = true;
      } else {
        next.add(r);
      }
    }
    if (!replaced) next.add(rule);
    save(context, next);
  }

  public static synchronized void remove(Context context, String pkg) {
    List<AppRule> rules = list(context);
    List<AppRule> next = new ArrayList<>();
    for (AppRule r : rules) {
      if (!r.pkg().equals(pkg)) next.add(r);
    }
    save(context, next);
  }

  public static synchronized void replaceAnimUsage(Context context, String deletedAnimId, String fallbackAnimId) {
    List<AppRule> rules = list(context);
    boolean changed = false;
    List<AppRule> next = new ArrayList<>();
    for (AppRule r : rules) {
      if (deletedAnimId.equals(r.animId())) {
        next.add(new AppRule(r.pkg(), r.label(), fallbackAnimId, r.durationMs(), r.enabled()));
        changed = true;
      } else {
        next.add(r);
      }
    }
    if (changed) save(context, next);
  }

  public static synchronized AppRule findEnabled(Context context, String pkg) {
    if (pkg == null) return null;
    for (AppRule r : list(context)) {
      if (r.enabled() && pkg.equals(r.pkg())) return r;
    }
    return null;
  }

  public static int countUsingAnim(Context context, String animId) {
    int count = 0;
    for (AppRule r : list(context)) {
      if (animId.equals(r.animId())) count++;
    }
    return count;
  }

  public static int enabledCount(Context context) {
    int count = 0;
    for (AppRule r : list(context)) {
      if (r.enabled()) count++;
    }
    return count;
  }

  public static List<InstalledApp> loadLauncherApps(Context context) {
    PackageManager pm = context.getPackageManager();
    Intent intent = new Intent(Intent.ACTION_MAIN);
    intent.addCategory(Intent.CATEGORY_LAUNCHER);
    List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
    Set<String> seen = new HashSet<>();
    List<InstalledApp> apps = new ArrayList<>();
    String self = context.getPackageName();
    for (ResolveInfo info : resolved) {
      if (info.activityInfo == null) continue;
      String pkg = info.activityInfo.packageName;
      if (self.equals(pkg) || !seen.add(pkg)) continue;
      CharSequence cs = info.loadLabel(pm);
      String label = cs != null ? cs.toString().trim() : pkg;
      apps.add(new InstalledApp(pkg, label.isEmpty() ? pkg : label));
    }
    apps.sort(Comparator.comparing(a -> a.label().toLowerCase()));
    return apps;
  }

  private static void save(Context context, List<AppRule> rules) {
    JSONArray arr = new JSONArray();
    for (AppRule r : rules) {
      try {
        JSONObject obj = new JSONObject();
        obj.put("pkg", r.pkg());
        obj.put("label", r.label());
        obj.put("animId", r.animId());
        obj.put("durationMs", r.durationMs());
        obj.put("enabled", r.enabled());
        arr.put(obj);
      } catch (Exception ignored) {}
    }
    prefs(context).edit().putString(KEY_RULES, arr.toString()).apply();
  }
}
