package app.glyphflow;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
  private static final int BACKGROUND = Color.BLACK;
  private static final int CARD = 0xFF141414;
  private static final int FIELD = 0xFF222222;
  private static final int ACTIVE_BG = 0xFF2B1214;
  private static final int NAV_BG = 0xFF0D0D0D;
  private static final int TEXT = Color.WHITE;
  private static final int MUTED = 0xFF8C8C8C;
  private static final int ACCENT = 0xFFD71921;
  private static final int OK_GREEN = 0xFF2E9E5B;
  private static final int INFO_BLUE = 0xFF3B82F6;
  private static final int GAP = 16;
  private static final int RADIUS = 20;
  private static final int CONTROL = 48;
  private static final int PREVIEW = 230;
  private static final int MIN_BRIGHTNESS = 20;
  private static final long REDRAW_IDLE = 15000;
  private static final long THUMB_TICK_MS = 90;
  private static final int ICON = 24;
  private static final int PILL_ICON = 18;
  private static final int SAMPLE_COLUMNS = 4;
  private static final int REQ_IMPORT_JSON = 1001;
  private static final String[] LANGUAGES = {"", "uk", "es", "en", "zh-CN"};
  private static final int[] DURATION_OPTIONS = {3, 4, 5, 8};

  private static final int PREVIEW_SCREEN_ON = 0;
  private static final int PREVIEW_AOD = 1;
  private static final int PREVIEW_PAYMENT = 2;

  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable redraw = this::redraw;
  private final Runnable animateThumbs = this::tickThumbs;
  private final SharedPreferences.OnSharedPreferenceChangeListener changed = (shared, key) -> {
    if (Weather.SCREEN_ON_ANIM.equals(key) || Weather.PAYMENT_ANIM.equals(key)
        || Weather.PAYMENT_DURATION_MS.equals(key)) {
      refreshSummaryAndTriggers();
      rebuildGallery();
    } else if (Weather.LAYOUT.equals(key) || Weather.SHOW_TIME.equals(key)
        || Weather.SHOW_WEATHER.equals(key) || Weather.SHOW_BATTERY.equals(key)
        || Weather.SHOW_TEMPERATURE.equals(key) || Weather.SHOW_RAIN.equals(key)
        || Weather.BATTERY_ZIGZAG.equals(key) || Weather.CLOCK.equals(key)
        || Weather.FAHRENHEIT.equals(key)) {
      previewMode = PREVIEW_AOD;
      updatePreviewToggleLabel();
    }
    redraw();
  };
  private final SharedPreferences.OnSharedPreferenceChangeListener logChanged = (shared, key) -> refreshLogsAndPerms();
  private final SharedPreferences.OnSharedPreferenceChangeListener rulesChanged = (shared, key) -> {
    rebuildAppRules();
    rebuildGallery();
    refreshSummaryAndTriggers();
  };

  private SharedPreferences prefs;
  private ScrollView mainScroll;
  private LinearLayout tabMatrix;
  private LinearLayout tabGallery;
  private LinearLayout tabTriggers;
  private TextView navMatrix;
  private TextView navGallery;
  private TextView navTriggers;
  private View navDotMatrix;
  private View navDotGallery;
  private View navDotTriggers;
  private int currentTab;

  private MatrixView preview;
  private TextView previewToggle;
  private int previewMode = PREVIEW_SCREEN_ON;

  private TextView sumScreenOn;
  private TextView sumPayment;
  private TextView sumApps;

  private EditText city;
  private LinearLayout results;
  private TextView status;
  private TextView updated;

  private LinearLayout galleryGrid;
  private TextView importStatus;

  private TextView accBadge;
  private TextView notifBadge;
  private MatrixView payTriggerThumb;
  private TextView payTriggerTitle;
  private TextView payTriggerSub;
  private LinearLayout payDurationBar;
  private LinearLayout appRulesContainer;
  private TextView logText;

  private final List<ThumbEntry> thumbEntries = new ArrayList<>();
  private long localOverlayUntilMs;
  private long localOverlayStartMs;
  private String localOverlayAnimId = AnimationStore.BUILTIN_COIN;
  private boolean resumed;

  private record ThumbEntry(MatrixView view, AnimationStore.Animation anim) {}

  private interface StringConsumer {
    void accept(String value);
  }

  private interface AnimPicked {
    void picked(AnimationStore.Animation anim);
  }

  private static final class SimpleTextWatcher implements TextWatcher {
    private final StringConsumer onChange;

    SimpleTextWatcher(StringConsumer onChange) {
      this.onChange = onChange;
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
      onChange.accept(s == null ? "" : s.toString());
    }

    @Override
    public void afterTextChanged(Editable s) {}
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    prefs = Weather.prefs(this);
    getWindow().setStatusBarColor(BACKGROUND);
    getWindow().setNavigationBarColor(NAV_BG);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(BACKGROUND);

    // Fixed Header
    LinearLayout header = row();
    header.setPadding(dp(GAP + 4), dp(GAP + 6), dp(GAP + 4), dp(10));
    TextView title = text(getString(R.string.app_name), 26, TEXT, true);
    header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    previewToggle = chip(getString(R.string.preview_screen_on));
    previewToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
    previewToggle.setMinHeight(dp(34));
    previewToggle.setOnClickListener(v -> cyclePreviewMode());
    header.addView(previewToggle);
    root.addView(header);

    // Scrollable Content Area
    mainScroll = new ScrollView(this);
    mainScroll.setBackgroundColor(BACKGROUND);
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(GAP + 4), dp(4), dp(GAP + 4), dp(GAP * 2));

    tabMatrix = buildMatrixTab();
    tabGallery = buildGalleryTab();
    tabTriggers = buildTriggersTab();

    body.addView(tabMatrix, match());
    body.addView(tabGallery, match());
    body.addView(tabTriggers, match());

    mainScroll.addView(body);
    root.addView(mainScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

    // Fixed Bottom Navigation Bar
    root.addView(buildBottomNav());
    setContentView(root);

    switchTab(0);
    rebuildGallery();
    rebuildAppRules();
    refreshSummaryAndTriggers();
    refreshLogsAndPerms();

    prefs.registerOnSharedPreferenceChangeListener(changed);
    PaymentMonitor.prefs(this).registerOnSharedPreferenceChangeListener(logChanged);
    AppRulesStore.prefs(this).registerOnSharedPreferenceChangeListener(rulesChanged);
  }

  @Override
  protected void onDestroy() {
    prefs.unregisterOnSharedPreferenceChangeListener(changed);
    PaymentMonitor.prefs(this).unregisterOnSharedPreferenceChangeListener(logChanged);
    AppRulesStore.prefs(this).unregisterOnSharedPreferenceChangeListener(rulesChanged);
    super.onDestroy();
  }

  @Override
  protected void onResume() {
    super.onResume();
    resumed = true;
    refreshLogsAndPerms();
    refreshSummaryAndTriggers();
    redraw();
    tickThumbs();
    if (Weather.stale(this)) new Thread(() -> Weather.refresh(this)).start();
  }

  @Override
  protected void onPause() {
    super.onPause();
    resumed = false;
    handler.removeCallbacks(redraw);
    handler.removeCallbacks(animateThumbs);
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode == REQ_IMPORT_JSON && resultCode == RESULT_OK && data != null && data.getData() != null) {
      Uri uri = data.getData();
      try {
        AnimationStore.Animation imported = AnimationStore.importFromUri(this, uri);
        AnimationStore.setActiveScreenOnId(this, imported.id());
        importStatus.setTextColor(OK_GREEN);
        importStatus.setText(getString(R.string.import_ok, imported.title()));
        importStatus.setVisibility(View.VISIBLE);
        rebuildGallery();
        refreshSummaryAndTriggers();
        redraw();
      } catch (Exception e) {
        importStatus.setTextColor(ACCENT);
        importStatus.setText(getString(R.string.import_fail) + ": " + e.getMessage());
        importStatus.setVisibility(View.VISIBLE);
      }
    }
  }

  private LinearLayout buildBottomNav() {
    LinearLayout nav = new LinearLayout(this);
    nav.setOrientation(LinearLayout.HORIZONTAL);
    nav.setBackgroundColor(NAV_BG);
    nav.setPadding(dp(8), dp(6), dp(8), dp(10));

    LinearLayout item0 = navItem(getString(R.string.tab_matrix), 0);
    navMatrix = (TextView) item0.getChildAt(0);
    navDotMatrix = item0.getChildAt(1);
    nav.addView(item0, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

    LinearLayout item1 = navItem(getString(R.string.tab_gallery), 1);
    navGallery = (TextView) item1.getChildAt(0);
    navDotGallery = item1.getChildAt(1);
    nav.addView(item1, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

    LinearLayout item2 = navItem(getString(R.string.tab_triggers), 2);
    navTriggers = (TextView) item2.getChildAt(0);
    navDotTriggers = item2.getChildAt(1);
    nav.addView(item2, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

    return nav;
  }

  private LinearLayout navItem(String title, int index) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setGravity(Gravity.CENTER);
    box.setPadding(dp(6), dp(8), dp(6), dp(6));
    TextView lbl = text(title, 13, MUTED, true);
    lbl.setGravity(Gravity.CENTER);
    box.addView(lbl);
    View dot = new View(this);
    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
    dotLp.topMargin = dp(4);
    dot.setBackground(round(ACCENT, 3));
    box.addView(dot, dotLp);
    box.setOnClickListener(v -> switchTab(index));
    return box;
  }

  private void switchTab(int index) {
    currentTab = index;
    tabMatrix.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
    tabGallery.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
    tabTriggers.setVisibility(index == 2 ? View.VISIBLE : View.GONE);

    styleNavItem(navMatrix, navDotMatrix, index == 0);
    styleNavItem(navGallery, navDotGallery, index == 1);
    styleNavItem(navTriggers, navDotTriggers, index == 2);

    mainScroll.post(() -> mainScroll.scrollTo(0, 0));
  }

  private void styleNavItem(TextView label, View dot, boolean active) {
    label.setTextColor(active ? TEXT : MUTED);
    dot.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
  }

  private void cyclePreviewMode() {
    previewMode = (previewMode + 1) % 3;
    updatePreviewToggleLabel();
    redraw();
  }

  private void updatePreviewToggleLabel() {
    if (previewMode == PREVIEW_AOD) previewToggle.setText(R.string.preview_aod);
    else if (previewMode == PREVIEW_PAYMENT) previewToggle.setText(R.string.preview_payment);
    else previewToggle.setText(R.string.preview_screen_on);
  }

  // ==================== TAB 0: MATRIX ====================

  private LinearLayout buildMatrixTab() {
    LinearLayout page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);

    preview = new MatrixView(this);
    LinearLayout.LayoutParams previewSize = new LinearLayout.LayoutParams(dp(PREVIEW), dp(PREVIEW));
    previewSize.gravity = Gravity.CENTER_HORIZONTAL;
    previewSize.topMargin = dp(6);
    previewSize.bottomMargin = dp(GAP);
    page.addView(preview, previewSize);

    // Active scenarios card
    LinearLayout summary = card();
    summary.addView(text(getString(R.string.active_scenarios), 15, TEXT, true));
    sumScreenOn = summaryRow(summary, getString(R.string.scenario_screen_on), ACCENT, v -> switchTab(1));
    sumPayment = summaryRow(summary, getString(R.string.scenario_payment), OK_GREEN, v -> switchTab(2));
    sumApps = summaryRow(summary, getString(R.string.scenario_apps), INFO_BLUE, v -> switchTab(2));
    page.addView(summary, margins(match(), 4));

    // Weather city search
    LinearLayout search = row();
    city = new EditText(this);
    city.setHint(R.string.city);
    city.setSingleLine();
    city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
    city.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    city.setTextColor(TEXT);
    city.setHintTextColor(MUTED);
    city.setBackground(round(FIELD, CONTROL / 2));
    city.setPadding(dp(GAP), 0, dp(GAP), 0);
    city.setText(prefs.getString("place", ""));
    city.setOnEditorActionListener((view, action, event) -> {
      search();
      return true;
    });
    search.addView(city, new LinearLayout.LayoutParams(0, dp(CONTROL), 1));
    ImageView find = button(R.drawable.ic_search, R.string.search, ACCENT);
    find.setOnClickListener(view -> search());
    search.addView(find, square(GAP / 2));
    page.addView(search, margins(match(), GAP));

    results = new LinearLayout(this);
    results.setOrientation(LinearLayout.VERTICAL);
    results.setBackground(round(CARD, RADIUS));
    page.addView(results, margins(match(), GAP / 2));

    status = text("", 13, MUTED, false);
    status.setVisibility(View.GONE);
    page.addView(status, margins(match(), GAP / 2));

    LinearLayout weather = row();
    ImageView refresh = button(R.drawable.ic_refresh, R.string.refresh, FIELD);
    refresh.setOnClickListener(view -> refresh(refresh));
    weather.addView(refresh, square(0));
    updated = text("", 13, MUTED, false);
    LinearLayout.LayoutParams updatedSize = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    updatedSize.leftMargin = dp(GAP / 2 + 4);
    weather.addView(updated, updatedSize);
    page.addView(weather, margins(match(), GAP / 2));

    LinearLayout toggles = card();
    toggles.setPadding(dp(GAP / 2), dp(GAP / 2 - 3), dp(GAP / 2), dp(GAP / 2 - 3));
    LinearLayout shown = row();
    shown.addView(tile(R.drawable.ic_clock, R.string.time, R.string.show_time, Weather.SHOW_TIME), tileSize());
    shown.addView(tile(R.drawable.ic_cloud, R.string.show_weather, R.string.show_weather, Weather.SHOW_WEATHER), tileSize());
    shown.addView(tile(R.drawable.ic_thermometer, R.string.temperature_short, R.string.show_temperature, Weather.SHOW_TEMPERATURE), tileSize());
    shown.addView(tile(R.drawable.ic_battery, R.string.show_battery, R.string.show_battery, Weather.SHOW_BATTERY), tileSize());
    toggles.addView(shown);
    LinearLayout behaviour = row();
    behaviour.addView(tile(R.drawable.ic_drop, R.string.rain_short, R.string.show_rain, Weather.SHOW_RAIN), tileSize());
    behaviour.addView(tile(R.drawable.ic_animation, R.string.animation_short, R.string.animation, Weather.ANIMATE), tileSize());
    behaviour.addView(tile(R.drawable.ic_moon, R.string.night_short, R.string.night, Weather.NIGHT), tileSize());
    behaviour.addView(tile(R.drawable.ic_pocket, R.string.pocket_short, R.string.pocket, Weather.POCKET), tileSize());
    toggles.addView(behaviour);
    page.addView(toggles, margins(match(), GAP));

    LinearLayout display = card();
    display.addView(setting(R.drawable.ic_language, R.string.language, choice(
        new int[] {R.string.clock_auto, R.string.lang_uk, R.string.lang_es, R.string.lang_en, R.string.lang_zh}, null, language(),
        index -> getSystemService(LocaleManager.class).setApplicationLocales(
            index == 0 ? LocaleList.getEmptyLocaleList() : LocaleList.forLanguageTags(LANGUAGES[index]))), false));
    display.addView(setting(R.drawable.ic_top, R.string.on_top, choice(
        new int[] {R.string.show_weather, R.string.time, R.string.layout_ring}, null,
        prefs.getInt(Weather.LAYOUT, Face.WEATHER_ON_TOP),
        index -> prefs.edit().putInt(Weather.LAYOUT, index).apply()), false));
    display.addView(setting(R.drawable.ic_thermometer, R.string.unit, choice(
        new int[] {R.string.celsius, R.string.fahrenheit}, null, prefs.getBoolean(Weather.FAHRENHEIT, false) ? 1 : 0,
        index -> prefs.edit().putBoolean(Weather.FAHRENHEIT, index == 1).apply()), false));
    display.addView(setting(R.drawable.ic_clock, R.string.clock, choice(
        new int[] {R.string.clock_auto, R.string.clock_24, R.string.clock_12}, null, prefs.getInt(Weather.CLOCK, Weather.CLOCK_AUTO),
        index -> prefs.edit().putInt(Weather.CLOCK, index).apply()), false));
    display.addView(setting(R.drawable.ic_refresh, R.string.refresh_every, choice(
        new int[] {R.string.minutes_15, R.string.minutes_30, R.string.hour_1}, null, prefs.getInt(Weather.REFRESH_EVERY, Weather.REFRESH_DEFAULT),
        index -> prefs.edit().putInt(Weather.REFRESH_EVERY, index).apply()), false));
    display.addView(setting(R.drawable.ic_battery, R.string.battery_style, choice(
        new int[] {R.string.zigzag, R.string.dots}, null, prefs.getBoolean(Weather.BATTERY_ZIGZAG, true) ? 0 : 1,
        index -> prefs.edit().putBoolean(Weather.BATTERY_ZIGZAG, index == 0).apply()), false));
    display.addView(setting(R.drawable.ic_sun, R.string.brightness, brightness(), true));
    LinearLayout hours = row();
    hours.addView(hour(Weather.NIGHT_FROM, Weather.NIGHT_START));
    TextView dash = text("–", 14, MUTED, false);
    dash.setGravity(Gravity.CENTER);
    hours.addView(dash, new LinearLayout.LayoutParams(dp(GAP), LinearLayout.LayoutParams.WRAP_CONTENT));
    hours.addView(hour(Weather.NIGHT_TO, Weather.NIGHT_END));
    display.addView(setting(R.drawable.ic_moon, R.string.night_hours, hours, false));
    LinearLayout wGallery = weatherGallery();
    TextView icons = chip(getString(R.string.preview_icons));
    icons.setOnClickListener(view -> wGallery.setVisibility(wGallery.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
    display.addView(setting(R.drawable.ic_cloud, R.string.weather_icons, icons, false));
    page.addView(display, margins(match(), GAP));
    page.addView(wGallery, margins(match(), GAP / 2));

    TextView activate = pill(R.string.activate, R.drawable.ic_add, TEXT, BACKGROUND);
    activate.setOnClickListener(view -> openToys());
    page.addView(activate, margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(CONTROL + 4)), GAP));

    LinearLayout hint = row();
    hint.setGravity(Gravity.CENTER);
    ImageView hold = new ImageView(this);
    hold.setImageResource(R.drawable.ic_hold);
    hold.setImageTintList(ColorStateList.valueOf(MUTED));
    hint.addView(hold, new LinearLayout.LayoutParams(dp(PILL_ICON), dp(PILL_ICON)));
    TextView press = text(getString(R.string.long_press), 12, MUTED, false);
    press.setPadding(dp(GAP / 2), 0, 0, 0);
    hint.addView(press);
    page.addView(hint, margins(match(), GAP));

    TextView credit = text(getString(R.string.credit), 12, MUTED, false);
    credit.setGravity(Gravity.CENTER);
    page.addView(credit, margins(match(), 8));

    return page;
  }

  private TextView summaryRow(LinearLayout parent, String labelText, int valueColor, View.OnClickListener onClick) {
    LinearLayout item = row();
    item.setBackground(round(FIELD, RADIUS - 6));
    item.setPadding(dp(12), dp(10), dp(12), dp(10));
    item.setOnClickListener(onClick);
    TextView lbl = text(labelText, 13, TEXT, false);
    item.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    TextView val = text("", 13, valueColor, true);
    val.setMaxLines(1);
    val.setEllipsize(TextUtils.TruncateAt.END);
    item.addView(val);
    parent.addView(item, margins(match(), 6));
    return val;
  }

  // ==================== TAB 1: GALLERY ====================

  private LinearLayout buildGalleryTab() {
    LinearLayout page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);

    LinearLayout head = row();
    TextView title = text(getString(R.string.gallery_title), 18, TEXT, true);
    head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    TextView importBtn = chip(getString(R.string.import_json));
    importBtn.setBackground(round(ACCENT, CONTROL / 2));
    importBtn.setTextColor(TEXT);
    importBtn.setOnClickListener(v -> pickJsonFile());
    head.addView(importBtn);
    page.addView(head, margins(match(), 4));

    TextView hint = text(getString(R.string.gallery_hint), 12, MUTED, false);
    page.addView(hint, margins(match(), 6));

    importStatus = text("", 12, OK_GREEN, false);
    importStatus.setVisibility(View.GONE);
    page.addView(importStatus, margins(match(), 6));

    galleryGrid = new LinearLayout(this);
    galleryGrid.setOrientation(LinearLayout.VERTICAL);
    page.addView(galleryGrid, margins(match(), 10));

    return page;
  }

  private void rebuildGallery() {
    galleryGrid.removeAllViews();
    thumbEntries.clear();
    String activeScreen = AnimationStore.activeScreenOnId(this);
    String activePay = AnimationStore.activePaymentId(this);

    List<AnimationStore.Animation> anims = AnimationStore.list(this);
    int totalTiles = 1 + anims.size();
    LinearLayout currentRow = null;
    for (int i = 0; i < totalTiles; i++) {
      if (i % 2 == 0) {
        currentRow = row();
        currentRow.setGravity(Gravity.TOP);
        galleryGrid.addView(currentRow, margins(match(), i > 0 ? 8 : 0));
      }
      LinearLayout cell = (i == 0)
          ? buildWeatherTile(AnimationStore.WEATHER_MODE_ID.equals(activeScreen))
          : buildAnimTile(anims.get(i - 1), activeScreen, activePay);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
      lp.setMargins(dp(4), 0, dp(4), 0);
      currentRow.addView(cell, lp);
    }
    if (totalTiles % 2 == 1 && currentRow != null) {
      LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1);
      spacerLp.setMargins(dp(4), 0, dp(4), 0);
      currentRow.addView(new View(this), spacerLp);
    }
  }

  private LinearLayout buildWeatherTile(boolean isActive) {
    LinearLayout tile = new LinearLayout(this);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setPadding(dp(10), dp(12), dp(10), dp(12));
    tile.setBackground(tileBg(isActive));

    MatrixView mv = new MatrixView(this);
    mv.show(Weather.frame(this));
    LinearLayout.LayoutParams mvLp = new LinearLayout.LayoutParams(dp(84), dp(84));
    mvLp.gravity = Gravity.CENTER_HORIZONTAL;
    tile.addView(mv, mvLp);

    TextView name = text(getString(R.string.weather_mode_title), 13, TEXT, true);
    name.setMaxLines(1);
    name.setEllipsize(TextUtils.TruncateAt.END);
    name.setGravity(Gravity.CENTER);
    tile.addView(name, margins(match(), 8));

    TextView badge = badgePill(isActive ? getString(R.string.active_badge) : getString(R.string.builtin_badge), isActive ? ACCENT : FIELD);
    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    bLp.gravity = Gravity.CENTER_HORIZONTAL;
    bLp.topMargin = dp(4);
    tile.addView(badge, bLp);

    tile.setOnClickListener(v -> {
      AnimationStore.setActiveScreenOnId(this, AnimationStore.WEATHER_MODE_ID);
      previewMode = PREVIEW_SCREEN_ON;
      updatePreviewToggleLabel();
      rebuildGallery();
      refreshSummaryAndTriggers();
      redraw();
    });
    return tile;
  }

  private LinearLayout buildAnimTile(AnimationStore.Animation anim, String activeScreen, String activePay) {
    boolean isScreenOn = anim.id().equals(activeScreen);
    boolean isPay = anim.id().equals(activePay);
    int appCount = AppRulesStore.countUsingAnim(this, anim.id());

    LinearLayout tile = new LinearLayout(this);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setPadding(dp(10), dp(12), dp(10), dp(12));
    tile.setBackground(tileBg(isScreenOn));

    MatrixView mv = new MatrixView(this);
    mv.show(anim.frames()[anim.previewIndex()]);
    thumbEntries.add(new ThumbEntry(mv, anim));
    LinearLayout.LayoutParams mvLp = new LinearLayout.LayoutParams(dp(84), dp(84));
    mvLp.gravity = Gravity.CENTER_HORIZONTAL;
    tile.addView(mv, mvLp);

    TextView name = text(anim.title(), 13, TEXT, true);
    name.setMaxLines(1);
    name.setEllipsize(TextUtils.TruncateAt.END);
    name.setGravity(Gravity.CENTER);
    tile.addView(name, margins(match(), 8));

    String metaText = getString(R.string.frames_count, anim.frames().length)
        + (anim.author().isEmpty() ? "" : " • " + anim.author());
    TextView meta = text(metaText, 11, MUTED, false);
    meta.setMaxLines(1);
    meta.setEllipsize(TextUtils.TruncateAt.END);
    meta.setGravity(Gravity.CENTER);
    tile.addView(meta, margins(match(), 2));

    LinearLayout badges = row();
    badges.setGravity(Gravity.CENTER);
    if (isScreenOn) badges.addView(badgePill(getString(R.string.active_badge), ACCENT), badgeMargin());
    if (isPay) badges.addView(badgePill(getString(R.string.payment_badge), OK_GREEN), badgeMargin());
    if (appCount > 0) badges.addView(badgePill(getString(R.string.apps_badge_count, appCount), INFO_BLUE), badgeMargin());
    if (!isScreenOn && !isPay && appCount == 0) {
      badges.addView(badgePill(getString(anim.builtIn() ? R.string.builtin_badge : R.string.imported_badge), 0xFF333333), badgeMargin());
    }
    tile.addView(badges, margins(match(), 6));

    tile.setOnClickListener(v -> openAnimActionsDialog(anim));
    return tile;
  }

  private TextView badgePill(String label, int color) {
    TextView b = text(label, 10, TEXT, true);
    b.setBackground(round(color, 10));
    b.setPadding(dp(7), dp(2), dp(7), dp(2));
    return b;
  }

  private LinearLayout.LayoutParams badgeMargin() {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(dp(2), 0, dp(2), 0);
    return lp;
  }

  private void openAnimActionsDialog(AnimationStore.Animation anim) {
    LinearLayout box = dialogContainer();
    LinearLayout top = row();
    MatrixView mv = new MatrixView(this);
    mv.show(anim.frames()[anim.previewIndex()]);
    thumbEntries.add(new ThumbEntry(mv, anim));
    top.addView(mv, new LinearLayout.LayoutParams(dp(56), dp(56)));
    LinearLayout info = new LinearLayout(this);
    info.setOrientation(LinearLayout.VERTICAL);
    info.setPadding(dp(12), 0, 0, 0);
    info.addView(text(anim.title(), 16, TEXT, true));
    info.addView(text(getString(R.string.frames_count, anim.frames().length), 12, MUTED, false));
    top.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    box.addView(top, margins(match(), 0));

    AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setView(box)
        .create();
    if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(round(CARD, RADIUS));

    box.addView(dialogAction(getString(R.string.action_set_screen_on), FIELD, TEXT, v -> {
      AnimationStore.setActiveScreenOnId(this, anim.id());
      previewMode = PREVIEW_SCREEN_ON;
      updatePreviewToggleLabel();
      dialog.dismiss();
      rebuildGallery();
      refreshSummaryAndTriggers();
      redraw();
    }), margins(match(), 12));

    box.addView(dialogAction(getString(R.string.action_set_payment), FIELD, TEXT, v -> {
      AnimationStore.setActivePaymentId(this, anim.id());
      dialog.dismiss();
      rebuildGallery();
      refreshSummaryAndTriggers();
    }), margins(match(), 8));

    box.addView(dialogAction(getString(R.string.action_assign_app), FIELD, TEXT, v -> {
      dialog.dismiss();
      openAppPickerDialog(anim.id());
    }), margins(match(), 8));

    box.addView(dialogAction(getString(R.string.action_test_matrix), FIELD, TEXT, v -> {
      dialog.dismiss();
      playLocalPreview(anim.id(), 4000);
      PaymentMonitor.testAnimation(this, anim.id(), 4000, PaymentMonitor.PRIORITY_NOTIFICATION, "TEST [" + anim.title() + "]");
    }), margins(match(), 8));

    if (!anim.builtIn()) {
      box.addView(dialogAction(getString(R.string.action_delete), ACTIVE_BG, 0xFFFF6B6B, v -> {
        dialog.dismiss();
        AnimationStore.deleteImported(this, anim.id());
        rebuildGallery();
        rebuildAppRules();
        refreshSummaryAndTriggers();
        redraw();
      }), margins(match(), 8));
    }

    dialog.setOnDismissListener(d -> thumbEntries.removeIf(e -> e.view() == mv));
    dialog.show();
  }

  // ==================== TAB 2: TRIGGERS ====================

  private LinearLayout buildTriggersTab() {
    LinearLayout page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);

    // 1. System Permissions Card
    LinearLayout permCard = card();
    permCard.addView(text(getString(R.string.perm_title), 15, TEXT, true));
    accBadge = statusRow(permCard, getString(R.string.perm_accessibility), v -> openAccessibilitySettings());
    notifBadge = statusRow(permCard, getString(R.string.perm_notifications), v -> openNotificationSettings());
    page.addView(permCard, margins(match(), 4));

    // 2. Payment Trigger Card
    LinearLayout payCard = card();
    LinearLayout payHead = row();
    payHead.addView(text(getString(R.string.payment_title), 16, TEXT, true),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    TextView testPayBtn = chip(getString(R.string.test_payment));
    testPayBtn.setBackground(round(ACCENT, CONTROL / 2));
    testPayBtn.setTextColor(TEXT);
    testPayBtn.setMinHeight(dp(34));
    testPayBtn.setOnClickListener(v -> {
      playLocalPreview(AnimationStore.activePaymentId(this),
          prefs.getInt(Weather.PAYMENT_DURATION_MS, Weather.DEFAULT_PAYMENT_DURATION_MS));
      PaymentMonitor.testTrigger(this);
    });
    payHead.addView(testPayBtn);
    payCard.addView(payHead);
    payCard.addView(text(getString(R.string.payment_desc), 12, MUTED, false), margins(match(), 4));

    // Selected payment animation row
    LinearLayout payAnimRow = row();
    payAnimRow.setBackground(round(FIELD, RADIUS - 6));
    payAnimRow.setPadding(dp(10), dp(10), dp(12), dp(10));
    payTriggerThumb = new MatrixView(this);
    payAnimRow.addView(payTriggerThumb, new LinearLayout.LayoutParams(dp(50), dp(50)));
    LinearLayout payAnimInfo = new LinearLayout(this);
    payAnimInfo.setOrientation(LinearLayout.VERTICAL);
    payAnimInfo.setPadding(dp(12), 0, 0, 0);
    payTriggerTitle = text("", 14, TEXT, true);
    payTriggerSub = text(getString(R.string.tap_to_change), 11, MUTED, false);
    payAnimInfo.addView(payTriggerTitle);
    payAnimInfo.addView(payTriggerSub);
    payAnimRow.addView(payAnimInfo, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    payAnimRow.setOnClickListener(v -> openAnimPickerDialog(anim -> {
      AnimationStore.setActivePaymentId(this, anim.id());
      rebuildGallery();
      refreshSummaryAndTriggers();
    }));
    payCard.addView(payAnimRow, margins(match(), 8));

    // Payment duration selector
    payDurationBar = row();
    payDurationBar.setPadding(0, dp(8), 0, 0);
    payCard.addView(payDurationBar);

    LinearLayout tapRow = row();
    tapRow.setPadding(0, dp(6), 0, 0);
    tapRow.addView(text(getString(R.string.tap_activity_trigger), 13, TEXT, false),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    CheckBox tapCheck = new CheckBox(this);
    tapCheck.setChecked(prefs.getBoolean(Weather.TAP_ACTIVITY_TRIGGER, true));
    tapCheck.setButtonTintList(ColorStateList.valueOf(ACCENT));
    tapCheck.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(Weather.TAP_ACTIVITY_TRIGGER, on).apply());
    tapRow.addView(tapCheck);
    payCard.addView(tapRow);
    page.addView(payCard, margins(match(), GAP));

    // 3. App Notification Triggers Card
    LinearLayout appsCard = card();
    LinearLayout appsHead = row();
    appsHead.addView(text(getString(R.string.app_triggers_title), 16, TEXT, true),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    TextView addAppBtn = chip(getString(R.string.add_app));
    addAppBtn.setBackground(round(ACCENT, CONTROL / 2));
    addAppBtn.setTextColor(TEXT);
    addAppBtn.setMinHeight(dp(34));
    addAppBtn.setOnClickListener(v -> openAppPickerDialog(null));
    appsHead.addView(addAppBtn);
    appsCard.addView(appsHead);
    appsCard.addView(text(getString(R.string.app_triggers_desc), 12, MUTED, false), margins(match(), 4));

    appRulesContainer = new LinearLayout(this);
    appRulesContainer.setOrientation(LinearLayout.VERTICAL);
    appsCard.addView(appRulesContainer, margins(match(), 8));
    page.addView(appsCard, margins(match(), GAP));

    // 4. Recent Events Card
    LinearLayout logCard = card();
    LinearLayout logHead = row();
    logHead.addView(text(getString(R.string.payment_logs), 14, TEXT, true),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    TextView clearBtn = text(getString(R.string.clear_logs), 12, ACCENT, true);
    clearBtn.setPadding(dp(8), dp(4), dp(4), dp(4));
    clearBtn.setOnClickListener(v -> PaymentMonitor.clearLogs(this));
    logHead.addView(clearBtn);
    logCard.addView(logHead);

    logText = text("", 11, MUTED, false);
    logText.setTypeface(Typeface.MONOSPACE);
    logText.setBackground(round(FIELD, RADIUS / 2));
    logText.setPadding(dp(10), dp(8), dp(10), dp(8));
    logCard.addView(logText, margins(match(), 6));
    page.addView(logCard, margins(match(), GAP));

    return page;
  }

  private void rebuildPayDurationBar() {
    payDurationBar.removeAllViews();
    int currentSec = prefs.getInt(Weather.PAYMENT_DURATION_MS, Weather.DEFAULT_PAYMENT_DURATION_MS) / 1000;
    for (int sec : DURATION_OPTIONS) {
      boolean selected = sec == currentSec;
      TextView pill = text(sec + "s", 12, selected ? TEXT : MUTED, true);
      pill.setGravity(Gravity.CENTER);
      pill.setBackground(round(selected ? ACCENT : FIELD, 14));
      pill.setPadding(dp(12), dp(6), dp(12), dp(6));
      pill.setOnClickListener(v -> {
        prefs.edit().putInt(Weather.PAYMENT_DURATION_MS, sec * 1000).apply();
        rebuildPayDurationBar();
        refreshSummaryAndTriggers();
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
      lp.setMargins(dp(3), 0, dp(3), 0);
      payDurationBar.addView(pill, lp);
    }
  }

  private void rebuildAppRules() {
    appRulesContainer.removeAllViews();
    List<AppRulesStore.AppRule> rules = AppRulesStore.list(this);
    if (rules.isEmpty()) {
      TextView empty = text(getString(R.string.no_app_rules), 12, MUTED, false);
      empty.setPadding(dp(4), dp(6), dp(4), dp(6));
      appRulesContainer.addView(empty);
      return;
    }
    PackageManager pm = getPackageManager();
    for (AppRulesStore.AppRule rule : rules) {
      AnimationStore.Animation anim = AnimationStore.resolveOrDefault(this, rule.animId(), AnimationStore.BUILTIN_PULSE);
      LinearLayout row = row();
      row.setBackground(round(FIELD, RADIUS - 6));
      row.setPadding(dp(10), dp(10), dp(10), dp(10));

      ImageView appIcon = new ImageView(this);
      try {
        appIcon.setImageDrawable(pm.getApplicationIcon(rule.pkg()));
      } catch (Exception ignored) {
        appIcon.setImageResource(R.drawable.ic_animation);
      }
      row.addView(appIcon, new LinearLayout.LayoutParams(dp(34), dp(34)));

      LinearLayout info = new LinearLayout(this);
      info.setOrientation(LinearLayout.VERTICAL);
      info.setPadding(dp(10), 0, dp(8), 0);
      TextView appName = text(rule.label(), 13, TEXT, true);
      appName.setMaxLines(1);
      appName.setEllipsize(TextUtils.TruncateAt.END);
      TextView ruleSub = text(anim.title() + " • " + (rule.durationMs() / 1000) + "s", 11, MUTED, false);
      ruleSub.setMaxLines(1);
      ruleSub.setEllipsize(TextUtils.TruncateAt.END);
      info.addView(appName);
      info.addView(ruleSub);
      info.setOnClickListener(v -> openRuleEditorDialog(rule));
      row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

      CheckBox enabled = new CheckBox(this);
      enabled.setChecked(rule.enabled());
      enabled.setButtonTintList(ColorStateList.valueOf(ACCENT));
      enabled.setOnCheckedChangeListener((b, on) -> {
        AppRulesStore.upsert(this, new AppRulesStore.AppRule(rule.pkg(), rule.label(), rule.animId(), rule.durationMs(), on));
      });
      row.addView(enabled);

      ImageView del = new ImageView(this);
      del.setImageResource(R.drawable.ic_delete);
      del.setImageTintList(ColorStateList.valueOf(MUTED));
      del.setPadding(dp(4), dp(4), dp(4), dp(4));
      del.setOnClickListener(v -> AppRulesStore.remove(this, rule.pkg()));
      row.addView(del, new LinearLayout.LayoutParams(dp(28), dp(28)));

      appRulesContainer.addView(row, margins(match(), 8));
    }
  }

  private void openRuleEditorDialog(AppRulesStore.AppRule rule) {
    LinearLayout box = dialogContainer();
    box.addView(text(rule.label(), 16, TEXT, true));

    AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setView(box)
        .create();
    if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(round(CARD, RADIUS));

    AnimationStore.Animation anim = AnimationStore.resolveOrDefault(this, rule.animId(), AnimationStore.BUILTIN_PULSE);
    box.addView(dialogAction(getString(R.string.pick_anim_title) + ": " + anim.title(), FIELD, TEXT, v -> {
      dialog.dismiss();
      openAnimPickerDialog(picked -> {
        AppRulesStore.upsert(this, new AppRulesStore.AppRule(rule.pkg(), rule.label(), picked.id(), rule.durationMs(), rule.enabled()));
      });
    }), margins(match(), 12));

    LinearLayout durRow = row();
    for (int sec : DURATION_OPTIONS) {
      boolean sel = sec * 1000 == rule.durationMs();
      TextView p = text(sec + "s", 12, sel ? TEXT : MUTED, true);
      p.setGravity(Gravity.CENTER);
      p.setBackground(round(sel ? ACCENT : FIELD, 14));
      p.setPadding(dp(10), dp(8), dp(10), dp(8));
      p.setOnClickListener(v -> {
        AppRulesStore.upsert(this, new AppRulesStore.AppRule(rule.pkg(), rule.label(), rule.animId(), sec * 1000, rule.enabled()));
        dialog.dismiss();
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
      lp.setMargins(dp(3), 0, dp(3), 0);
      durRow.addView(p, lp);
    }
    box.addView(durRow, margins(match(), 10));

    box.addView(dialogAction(getString(R.string.action_test_matrix), FIELD, TEXT, v -> {
      dialog.dismiss();
      playLocalPreview(rule.animId(), rule.durationMs());
      PaymentMonitor.testAnimation(this, rule.animId(), rule.durationMs(), PaymentMonitor.PRIORITY_NOTIFICATION,
          "TEST [" + rule.label() + "]");
    }), margins(match(), 10));

    dialog.show();
  }

  private void openAnimPickerDialog(AnimPicked onPicked) {
    LinearLayout box = dialogContainer();
    box.addView(text(getString(R.string.pick_anim_title), 17, TEXT, true));

    ScrollView scroll = new ScrollView(this);
    LinearLayout list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);

    AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setView(box)
        .create();
    if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(round(CARD, RADIUS));

    List<MatrixView> pickerThumbs = new ArrayList<>();
    for (AnimationStore.Animation anim : AnimationStore.list(this)) {
      LinearLayout item = row();
      item.setBackground(round(FIELD, RADIUS - 6));
      item.setPadding(dp(10), dp(8), dp(12), dp(8));
      MatrixView mv = new MatrixView(this);
      mv.show(anim.frames()[anim.previewIndex()]);
      thumbEntries.add(new ThumbEntry(mv, anim));
      pickerThumbs.add(mv);
      item.addView(mv, new LinearLayout.LayoutParams(dp(44), dp(44)));
      LinearLayout info = new LinearLayout(this);
      info.setOrientation(LinearLayout.VERTICAL);
      info.setPadding(dp(10), 0, 0, 0);
      info.addView(text(anim.title(), 14, TEXT, true));
      info.addView(text(getString(R.string.frames_count, anim.frames().length), 11, MUTED, false));
      item.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
      item.setOnClickListener(v -> {
        dialog.dismiss();
        onPicked.picked(anim);
      });
      list.addView(item, margins(match(), 6));
    }

    scroll.addView(list);
    LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(360));
    scrollLp.topMargin = dp(8);
    box.addView(scroll, scrollLp);
    dialog.setOnDismissListener(d -> thumbEntries.removeIf(e -> pickerThumbs.contains(e.view())));
    dialog.show();
  }

  private void openAppPickerDialog(String preselectedAnimId) {
    LinearLayout box = dialogContainer();
    box.addView(text(getString(R.string.pick_app_title), 17, TEXT, true));

    EditText filter = new EditText(this);
    filter.setHint(R.string.search_apps_hint);
    filter.setSingleLine();
    filter.setTextColor(TEXT);
    filter.setHintTextColor(MUTED);
    filter.setBackground(round(FIELD, CONTROL / 2));
    filter.setPadding(dp(14), dp(10), dp(14), dp(10));
    box.addView(filter, margins(match(), 10));

    ScrollView scroll = new ScrollView(this);
    LinearLayout list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);
    list.addView(text(getString(R.string.loading_apps), 13, MUTED, false), margins(match(), 12));
    scroll.addView(list);
    LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(360));
    scrollLp.topMargin = dp(8);
    box.addView(scroll, scrollLp);

    AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setView(box)
        .create();
    if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(round(CARD, RADIUS));
    dialog.show();

    new Thread(() -> {
      List<AppRulesStore.InstalledApp> apps = AppRulesStore.loadLauncherApps(this);
      handler.post(() -> {
        if (!dialog.isShowing()) return;
        renderInstalledApps(list, apps, "", dialog, preselectedAnimId);
        filter.addTextChangedListener(new SimpleTextWatcher(q ->
            renderInstalledApps(list, apps, q, dialog, preselectedAnimId)));
      });
    }).start();
  }

  private void renderInstalledApps(
      LinearLayout list, List<AppRulesStore.InstalledApp> apps, String query,
      AlertDialog dialog, String preselectedAnimId) {
    list.removeAllViews();
    String q = query.trim().toLowerCase(Locale.ROOT);
    PackageManager pm = getPackageManager();
    int shown = 0;
    for (AppRulesStore.InstalledApp app : apps) {
      if (!q.isEmpty() && !app.label().toLowerCase(Locale.ROOT).contains(q)
          && !app.pkg().toLowerCase(Locale.ROOT).contains(q)) {
        continue;
      }
      LinearLayout item = row();
      item.setBackground(round(FIELD, RADIUS - 6));
      item.setPadding(dp(10), dp(8), dp(12), dp(8));

      ImageView icon = new ImageView(this);
      try {
        icon.setImageDrawable(pm.getApplicationIcon(app.pkg()));
      } catch (Exception ignored) {
        icon.setImageResource(R.drawable.ic_animation);
      }
      item.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));

      LinearLayout info = new LinearLayout(this);
      info.setOrientation(LinearLayout.VERTICAL);
      info.setPadding(dp(10), 0, 0, 0);
      TextView name = text(app.label(), 13, TEXT, true);
      name.setMaxLines(1);
      name.setEllipsize(TextUtils.TruncateAt.END);
      TextView pkgTv = text(app.pkg(), 10, MUTED, false);
      pkgTv.setMaxLines(1);
      pkgTv.setEllipsize(TextUtils.TruncateAt.END);
      info.addView(name);
      info.addView(pkgTv);
      item.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

      item.setOnClickListener(v -> {
        dialog.dismiss();
        if (preselectedAnimId != null) {
          AppRulesStore.upsert(this, new AppRulesStore.AppRule(
              app.pkg(), app.label(), preselectedAnimId, AppRulesStore.DEFAULT_DURATION_MS, true));
          switchTab(2);
        } else {
          openAnimPickerDialog(picked -> {
            AppRulesStore.upsert(this, new AppRulesStore.AppRule(
                app.pkg(), app.label(), picked.id(), AppRulesStore.DEFAULT_DURATION_MS, true));
            switchTab(2);
          });
        }
      });
      list.addView(item, margins(match(), 6));
      if (++shown >= 80) break;
    }
  }

  // ==================== SHARED REFRESH & PREVIEW ====================

  private void refreshSummaryAndTriggers() {
    String screenId = AnimationStore.activeScreenOnId(this);
    if (AnimationStore.WEATHER_MODE_ID.equals(screenId)) {
      sumScreenOn.setText(getString(R.string.weather_mode_title) + " ›");
    } else {
      AnimationStore.Animation a = AnimationStore.resolveScreenOn(this);
      sumScreenOn.setText((a != null ? a.title() : "") + " ›");
    }

    AnimationStore.Animation payAnim = AnimationStore.resolvePayment(this);
    int paySec = prefs.getInt(Weather.PAYMENT_DURATION_MS, Weather.DEFAULT_PAYMENT_DURATION_MS) / 1000;
    sumPayment.setText(payAnim.title() + " (" + paySec + "s) ›");
    sumApps.setText(getString(R.string.apps_active_count, AppRulesStore.enabledCount(this)) + " ›");

    payTriggerTitle.setText(payAnim.title());
    payTriggerSub.setText(getString(R.string.duration_label, paySec) + " • " + getString(R.string.tap_to_change));
    rebuildPayDurationBar();
  }

  private void playLocalPreview(String animId, long durationMs) {
    localOverlayAnimId = animId;
    localOverlayStartMs = SystemClock.uptimeMillis();
    localOverlayUntilMs = localOverlayStartMs + durationMs;
    redraw();
  }

  private void tickThumbs() {
    handler.removeCallbacks(animateThumbs);
    if (!resumed) return;
    long now = SystemClock.uptimeMillis();
    for (ThumbEntry entry : thumbEntries) {
      AnimationStore.FrameSample s = AnimationStore.frameAt(entry.anim(), now);
      entry.view().show(s.pixels());
    }
    if (payTriggerThumb != null) {
      AnimationStore.Animation payAnim = AnimationStore.resolvePayment(this);
      AnimationStore.FrameSample ps = AnimationStore.frameAt(payAnim, now);
      payTriggerThumb.show(ps.pixels());
    }
    handler.postDelayed(animateThumbs, THUMB_TICK_MS);
  }

  private void redraw() {
    handler.removeCallbacks(redraw);
    if (!resumed) return;

    long now = SystemClock.uptimeMillis();
    long next = REDRAW_IDLE;

    if (now < localOverlayUntilMs) {
      AnimationStore.Animation anim = AnimationStore.resolveOrDefault(this, localOverlayAnimId, AnimationStore.BUILTIN_COIN);
      AnimationStore.FrameSample s = AnimationStore.frameAt(anim, now - localOverlayStartMs);
      preview.show(Weather.dim(this, s.pixels()));
      next = Math.min(s.delayMs(), Math.max(20L, localOverlayUntilMs - now));
    } else if (Weather.sampleLeft(this) > 0) {
      preview.show(Weather.frame(this));
      long interval = Weather.interval(this);
      long sample = Weather.sampleLeft(this);
      next = interval > 0 ? Math.min(interval - System.currentTimeMillis() % interval, sample) : sample;
    } else if (previewMode == PREVIEW_PAYMENT) {
      AnimationStore.Animation payAnim = AnimationStore.resolvePayment(this);
      AnimationStore.FrameSample s = AnimationStore.frameAt(payAnim, now);
      preview.show(Weather.dim(this, s.pixels()));
      next = s.delayMs();
    } else if (previewMode == PREVIEW_SCREEN_ON && prefs.getBoolean(Weather.ANIMATE, true)) {
      AnimationStore.Animation anim = AnimationStore.resolveScreenOn(this);
      if (anim != null) {
        AnimationStore.FrameSample s = AnimationStore.frameAt(anim, now);
        preview.show(Weather.dim(this, s.pixels()));
        next = s.delayMs();
      } else {
        preview.show(Weather.frame(this));
        long interval = Weather.interval(this);
        if (interval > 0) next = interval - System.currentTimeMillis() % interval;
      }
    } else {
      preview.show(Weather.frame(this));
      long interval = Weather.interval(this);
      if (interval > 0) next = interval - System.currentTimeMillis() % interval;
    }

    long time = prefs.getLong("updated", 0);
    updated.setText(time == 0 ? "" : getString(R.string.updated,
        DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));
    handler.postDelayed(redraw, next);
  }

  private TextView statusRow(LinearLayout parent, String labelText, View.OnClickListener onClick) {
    LinearLayout line = row();
    line.setPadding(0, dp(6), 0, dp(6));
    TextView lbl = text(labelText, 13, TEXT, false);
    line.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    TextView badge = chip(getString(R.string.perm_off));
    badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
    badge.setMinHeight(dp(32));
    badge.setOnClickListener(onClick);
    line.addView(badge);
    parent.addView(line);
    return badge;
  }

  private void refreshLogsAndPerms() {
    boolean accOn = isAccessibilityEnabled();
    accBadge.setText(accOn ? R.string.perm_on : R.string.perm_off);
    accBadge.setBackground(round(accOn ? OK_GREEN : ACCENT, CONTROL / 2));

    boolean notifOn = isNotificationListenerEnabled();
    notifBadge.setText(notifOn ? R.string.perm_on : R.string.perm_off);
    notifBadge.setBackground(round(notifOn ? OK_GREEN : ACCENT, CONTROL / 2));

    String[] logs = PaymentMonitor.logs(this);
    if (logs.length == 0) {
      logText.setText(R.string.no_logs);
    } else {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < logs.length && i < 8; i++) {
        if (i > 0) sb.append('\n');
        sb.append(logs[i]);
      }
      logText.setText(sb.toString());
    }
  }

  private boolean isAccessibilityEnabled() {
    String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    if (enabled == null) return false;
    String full = new ComponentName(this, PaymentAccessibilityService.class).flattenToString();
    String shortName = new ComponentName(this, PaymentAccessibilityService.class).flattenToShortString();
    return enabled.contains(full) || enabled.contains(shortName);
  }

  private boolean isNotificationListenerEnabled() {
    NotificationManager nm = getSystemService(NotificationManager.class);
    return nm != null && nm.isNotificationListenerAccessGranted(new ComponentName(this, PaymentNotificationListener.class));
  }

  private void openAccessibilitySettings() {
    try {
      startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    } catch (ActivityNotFoundException ignored) {}
  }

  private void openNotificationSettings() {
    try {
      startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    } catch (ActivityNotFoundException ignored) {}
  }

  private void pickJsonFile() {
    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
    intent.addCategory(Intent.CATEGORY_OPENABLE);
    intent.setType("*/*");
    intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"application/json", "text/plain", "*/*"});
    startActivityForResult(intent, REQ_IMPORT_JSON);
  }

  private LinearLayout dialogContainer() {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setBackground(round(CARD, RADIUS));
    box.setPadding(dp(GAP), dp(GAP), dp(GAP), dp(GAP));
    return box;
  }

  private TextView dialogAction(String label, int bgColor, int textColor, View.OnClickListener onClick) {
    TextView btn = text(label, 14, textColor, true);
    btn.setBackground(round(bgColor, RADIUS - 6));
    btn.setPadding(dp(14), dp(12), dp(14), dp(12));
    btn.setOnClickListener(onClick);
    return btn;
  }

  private Drawable tileBg(boolean active) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(active ? ACTIVE_BG : FIELD);
    bg.setCornerRadius(dp(RADIUS - 4));
    if (active) bg.setStroke(dp(2), ACCENT);
    return bg;
  }

  private String label(String[] names, int index) {
    if (index < Face.KINDS) return names[index];
    int night = index - Face.KINDS;
    String moon = names[Face.KINDS + night % Face.MOON_PHASES];
    int sky = night / Face.MOON_PHASES;
    return sky == 0 ? moon : getString(sky == 1 ? R.string.cloudy_moon : R.string.showers_moon, moon);
  }

  private LinearLayout weatherGallery() {
    LinearLayout gallery = card();
    gallery.setVisibility(View.GONE);
    String[] names = getResources().getStringArray(R.array.icon_names);
    LinearLayout line = null;
    for (int i = 0; i < Face.SAMPLES + (SAMPLE_COLUMNS - Face.SAMPLES % SAMPLE_COLUMNS) % SAMPLE_COLUMNS; i++) {
      if (i % SAMPLE_COLUMNS == 0) {
        line = row();
        line.setGravity(Gravity.TOP);
        gallery.addView(line);
      }
      LinearLayout cell = new LinearLayout(this);
      cell.setOrientation(LinearLayout.VERTICAL);
      if (i < Face.SAMPLES) {
        int index = i;
        MatrixView icon = new MatrixView(this);
        icon.show(Face.sample(index, -1));
        cell.addView(icon, match());
        String label = label(names, index);
        TextView name = text(label, 11, MUTED, false);
        name.setGravity(Gravity.CENTER);
        cell.addView(name, margins(match(), 4));
        cell.setContentDescription(label);
        cell.setOnClickListener(view -> {
          prefs.edit().putInt(Weather.SAMPLE, index)
              .putLong(Weather.SAMPLE_UNTIL, System.currentTimeMillis() + Weather.SAMPLE_TIME).apply();
        });
      }
      line.addView(cell, tileSize());
    }
    return gallery;
  }

  private void search() {
    String name = city.getText().toString().trim();
    if (name.isEmpty()) return;
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(city.getWindowToken(), 0);
    results.removeAllViews();
    say(R.string.searching, MUTED);
    new Thread(() -> {
      List<Weather.Place> found;
      try {
        found = Weather.places(name);
      } catch (Exception offline) {
        found = null;
      }
      List<Weather.Place> places = found;
      handler.post(() -> {
        if (places == null) say(R.string.offline, ACCENT);
        else if (places.isEmpty()) say(R.string.not_found, ACCENT);
        else if (places.size() == 1) choose(places.get(0));
        else {
          say(0, MUTED);
          for (Weather.Place place : places) results.addView(option(place));
        }
      });
    }).start();
  }

  private TextView option(Weather.Place place) {
    TextView option = text(place.detail(), 15, TEXT, false);
    option.setGravity(Gravity.CENTER_VERTICAL);
    option.setMinHeight(dp(CONTROL));
    option.setPadding(dp(GAP), 0, dp(GAP), 0);
    option.setOnClickListener(view -> choose(place));
    return option;
  }

  private void choose(Weather.Place place) {
    results.removeAllViews();
    city.setText(place.name());
    say(0, MUTED);
    new Thread(() -> Weather.choose(this, place)).start();
  }

  private void refresh(View button) {
    if (!prefs.contains("lat")) {
      city.requestFocus();
      return;
    }
    button.setEnabled(false);
    button.setAlpha(0.4f);
    new Thread(() -> {
      boolean done = Weather.refresh(this);
      handler.post(() -> {
        button.setEnabled(true);
        button.setAlpha(1);
        say(done ? 0 : R.string.offline, ACCENT);
      });
    }).start();
  }

  private void say(int message, int color) {
    status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
    status.setTextColor(color);
    if (message != 0) status.setText(message);
  }

  private void openToys() {
    Intent intent = new Intent();
    intent.setComponent(new ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity"));
    try {
      startActivity(intent);
    } catch (ActivityNotFoundException missing) {
      say(R.string.no_toys, ACCENT);
    }
  }

  private int language() {
    LocaleList chosen = getSystemService(LocaleManager.class).getApplicationLocales();
    if (chosen.isEmpty()) return 0;
    String code = chosen.get(0).getLanguage();
    for (int i = 1; i < LANGUAGES.length; i++) if (LANGUAGES[i].startsWith(code)) return i;
    return 0;
  }

  private interface Choice {
    void picked(int index);
  }

  private View choice(int[] labels, int[] icons, int selected, Choice choice) {
    RadioGroup group = new RadioGroup(this);
    group.setOrientation(LinearLayout.HORIZONTAL);
    group.setBackground(round(FIELD, CONTROL / 2));
    group.setPadding(dp(3), dp(3), dp(3), dp(3));
    for (int i = 0; i < labels.length; i++) {
      RadioButton option = new RadioButton(this);
      option.setId(i + 1);
      option.setSaveEnabled(false);
      option.setButtonDrawable(null);
      option.setGravity(Gravity.CENTER);
      option.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
      option.setTypeface(Typeface.DEFAULT_BOLD);
      option.setTextColor(checked(BACKGROUND, MUTED));
      option.setBackground(states(round(TEXT, CONTROL / 2), round(Color.TRANSPARENT, CONTROL / 2)));
      if (icons == null) {
        option.setText(labels[i]);
        option.setPadding(dp(12), 0, dp(12), 0);
      } else {
        option.setContentDescription(getString(labels[i]));
        option.setTooltipText(getString(labels[i]));
        option.setCompoundDrawablesRelativeWithIntrinsicBounds(icons[i], 0, 0, 0);
        option.setCompoundDrawableTintList(checked(BACKGROUND, MUTED));
        option.setPadding(dp(11), 0, dp(11), 0);
      }
      group.addView(option, new RadioGroup.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(CONTROL - 6)));
    }
    group.check(selected + 1);
    group.setOnCheckedChangeListener((view, id) -> choice.picked(id - 1));
    return group;
  }

  private CheckBox tile(int icon, int label, int description, String key) {
    CheckBox tile = new CheckBox(this);
    tile.setButtonDrawable(null);
    tile.setGravity(Gravity.CENTER);
    tile.setText(label);
    tile.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
    tile.setSingleLine();
    tile.setTextColor(checked(TEXT, MUTED));
    tile.setCompoundDrawablesRelativeWithIntrinsicBounds(0, icon, 0, 0);
    tile.setCompoundDrawableTintList(checked(TEXT, MUTED));
    tile.setCompoundDrawablePadding(dp(4));
    tile.setPadding(0, dp(10), 0, dp(8));
    tile.setBackground(states(round(ACCENT, RADIUS - 6), round(FIELD, RADIUS - 6)));
    tile.setTooltipText(getString(description));
    tile.setChecked(prefs.getBoolean(key, true));
    tile.setOnCheckedChangeListener((view, on) -> prefs.edit().putBoolean(key, on).apply());
    return tile;
  }

  private LinearLayout.LayoutParams tileSize() {
    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    size.setMargins(dp(3), dp(3), dp(3), dp(3));
    return size;
  }

  private TextView hour(String key, int fallback) {
    TextView chip = chip(clock(prefs.getInt(key, fallback)));
    chip.setOnClickListener(view -> {
      int minutes = prefs.getInt(key, fallback);
      new TimePickerDialog(this, (picker, hour, minute) -> {
        prefs.edit().putInt(key, hour * 60 + minute).apply();
        chip.setText(clock(hour * 60 + minute));
      }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(this)).show();
    });
    return chip;
  }

  private TextView chip(String label) {
    TextView chip = text(label, 14, TEXT, true);
    chip.setGravity(Gravity.CENTER);
    chip.setPadding(dp(14), 0, dp(14), 0);
    chip.setMinHeight(dp(CONTROL - 6));
    chip.setBackground(round(FIELD, CONTROL / 2));
    return chip;
  }

  private String clock(int minutes) {
    Calendar time = Calendar.getInstance();
    time.set(Calendar.HOUR_OF_DAY, minutes / 60);
    time.set(Calendar.MINUTE, minutes % 60);
    return DateFormat.getTimeFormat(this).format(time.getTime());
  }

  private View brightness() {
    LinearLayout box = row();
    SeekBar slider = new SeekBar(this);
    slider.setMax(Weather.FULL_BRIGHTNESS - MIN_BRIGHTNESS);
    slider.setProgress(prefs.getInt(Weather.BRIGHTNESS, Weather.FULL_BRIGHTNESS) - MIN_BRIGHTNESS);
    slider.setProgressTintList(ColorStateList.valueOf(ACCENT));
    slider.setThumbTintList(ColorStateList.valueOf(TEXT));
    slider.setProgressBackgroundTintList(ColorStateList.valueOf(MUTED));
    slider.setContentDescription(getString(R.string.brightness));
    box.addView(slider, new LinearLayout.LayoutParams(0, dp(CONTROL), 1));
    TextView value = text((slider.getProgress() + MIN_BRIGHTNESS) + " %", 14, MUTED, false);
    value.setGravity(Gravity.END);
    box.addView(value, new LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.WRAP_CONTENT));
    slider.setOnSeekBarChangeListener(new BrightnessListener(value, MIN_BRIGHTNESS, prefs));
    return box;
  }

  private LinearLayout setting(int icon, int label, View control, boolean stretch) {
    LinearLayout line = row();
    line.setPadding(0, dp(GAP / 2), 0, dp(GAP / 2));
    ImageView symbol = new ImageView(this);
    symbol.setImageResource(icon);
    symbol.setImageTintList(ColorStateList.valueOf(MUTED));
    symbol.setContentDescription(getString(label));
    symbol.setTooltipText(getString(label));
    LinearLayout.LayoutParams symbolSize = new LinearLayout.LayoutParams(dp(ICON), dp(ICON));
    symbolSize.rightMargin = dp(GAP);
    line.addView(symbol, symbolSize);
    if (stretch) {
      line.addView(control, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    } else {
      line.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
      line.addView(control);
    }
    return line;
  }

  private LinearLayout card() {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setBackground(round(CARD, RADIUS));
    card.setPadding(dp(GAP), dp(GAP - 4), dp(GAP), dp(GAP - 4));
    return card;
  }

  private LinearLayout row() {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    return row;
  }

  private ImageView button(int icon, int label, int fill) {
    ImageView button = new ImageView(this);
    button.setImageResource(icon);
    button.setImageTintList(ColorStateList.valueOf(TEXT));
    button.setScaleType(ImageView.ScaleType.CENTER);
    button.setBackground(round(fill, CONTROL / 2));
    button.setContentDescription(getString(label));
    button.setTooltipText(getString(label));
    return button;
  }

  private TextView pill(int label, int icon, int fill, int ink) {
    TextView pill = text(getString(label), 16, ink, true);
    pill.setGravity(Gravity.CENTER);
    pill.setBackground(round(fill, (CONTROL + 4) / 2));
    pill.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
    pill.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
    pill.setCompoundDrawablePadding(dp(8));
    pill.setPadding(dp(20), 0, dp(20), 0);
    return pill;
  }

  private TextView text(String body, int size, int color, boolean bold) {
    TextView text = new TextView(this);
    text.setText(body);
    text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
    text.setTextColor(color);
    if (bold) text.setTypeface(Typeface.DEFAULT_BOLD);
    return text;
  }

  private Drawable round(int color, int radius) {
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(color);
    shape.setCornerRadius(dp(radius));
    return shape;
  }

  private StateListDrawable states(Drawable on, Drawable off) {
    StateListDrawable list = new StateListDrawable();
    list.addState(new int[] {android.R.attr.state_checked}, on);
    list.addState(new int[0], off);
    return list;
  }

  private ColorStateList checked(int on, int off) {
    return new ColorStateList(new int[][] {new int[] {android.R.attr.state_checked}, new int[0]}, new int[] {on, off});
  }

  private LinearLayout.LayoutParams match() {
    return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
  }

  private LinearLayout.LayoutParams square(int margin) {
    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(CONTROL), dp(CONTROL));
    size.leftMargin = dp(margin);
    return size;
  }

  private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams size, int top) {
    size.topMargin = dp(top);
    return size;
  }

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }
}
