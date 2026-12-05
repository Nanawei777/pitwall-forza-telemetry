package io.pitwall.fmtelemetry;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.window.OnBackInvokedCallback;
import android.widget.EditText;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import static io.pitwall.fmtelemetry.Graphics.*;

public final class MainActivity extends Activity {
    private static final int DEFAULT_PORT = 5300;
    private static final int PAGE_SIZE = 30;
    private static final int EXIT_BUTTON_TIMEOUT_MS = 3200;
    private static final int OPEN_TRACK_PHOTO = 31;
    private static final int OPEN_CAR_PHOTO = 32;
    private static final int EXPORT_TRACK_LAYOUTS = 33;
    private static final String SPEED = "speed", ENGINE = "engine", INPUT = "input";
    private static final String FORCE = "force", TEMPERATURE = "temperature", WEAR = "wear";
    private static final String WORK = "work", TIMES = "times", RECORD = "record";
    private static final String SLIP_GLOW = "slip_glow";
    private static final String SHIFT_LIGHTS = "shift_lights";
    private static final String RECORD_DETAILS = "record_details";
    private static final String SHOW_TRACK_LAYOUT = "show_track_layout";
    private static final String MAP_ALIGNMENT = "map_alignment_v26_", MAP_PHOTO_SELECTED = "map_photo_selected_v26_";
    private static final String REAL_MAP_ALIGNMENT = "real_map_alignment_v1_";
    private static final String MAP_PINNED_START = "map_pinned_start_v26_";
    private static final String PALETTE_KEY = "palette", BORDERLESS = "borderless";
    private static final String EMPTY = "—";
    private static final String[] WHEEL_NAMES = {"左前", "右前", "左后", "右后"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService historyWorker = Executors.newSingleThreadExecutor();
    private SharedPreferences preferences;
    private Graphics.Palette palette;
    private boolean borderless;
    private LapStore lapStore;
    private ForzaCatalog catalog;
    private DriveState state;
    private boolean running, demo, landscape, wideDashboard, compactDashboard, fullscreen;
    private boolean fastestHistory, cleanupRunning, selectingLaps;
    private final Set<Integer> historyTracks = new LinkedHashSet<>();
    private final Set<Integer> historyCars = new LinkedHashSet<>();
    private final LinkedHashMap<Long, LapTracker.Lap> selectedLaps = new LinkedHashMap<>();
    private TextView selectionCount, selectionDelete, selectionCancel;
    private LapTracker.Lap reviewedLap, comparisonLap;
    private LapCharts.Review lapReview;
    private LapCharts.Mode reviewMode = LapCharts.Mode.DRIVING;
    private enum LivePanel { VEHICLE, TIRES, FORCE, INPUTS, TIMES, SHIFT }
    private enum LiveReading {
        SPEED("车速", "km/h"), GEAR("挡位", null), RPM("转速", null),
        POWER("功率", null), TORQUE("扭矩", null), FUEL("油量", null),
        THROTTLE("油门", null), BRAKE("制动", null), STEERING("转向", null),
        LATERAL("横向 G 力", null), LONGITUDINAL("纵向 G 力", null), TOTAL_G("总 G", null),
        CURRENT("当前圈速", null), LAST("上一圈圈速", null), BEST("最佳圈速", null);

        final String title, unit;
        LiveReading(String title, String unit) { this.title = title; this.unit = unit; }
    }
    private LapCharts.Panel expandedChart;
    private LivePanel expandedLive;
    private LiveReading expandedReading;
    private boolean expandedMap, expandedReference;
    private TrackMap galleryMap;
    private TrackLayout galleryLayout;
    private Map<Integer, TrackLayout> bundledLayouts;
    private String galleryName;
    private final LapViewport.Route referenceViewport = new LapViewport.Route();
    private int expandedWheel = -1, panelScroll, carPhotoTarget = CarImages.DEFAULT;
    private final List<LapCharts.Trace> reviewTraces = new ArrayList<>();
    private LapCharts.Map reviewMap;
    private TrackLayout reviewTrackLayout;
    private TrackPhoto reviewPhoto;
    private TrackMap referenceMap, alignedTrackMap, fallbackTrackMap;
    private int mapFitRevision;
    private String mapFitStatus;
    private boolean calibratingTrack;
    private TextView reviewWidth;
    private String reviewWidthPrefix;
    private TextView cursorReading;
    private SeekBar reviewSeek;
    private TextView replayButton, replayRateButton;
    private boolean replayPlaying;
    private int replayRate = 1;
    private long replayStarted;
    private float replayStartTime;
    private final Runnable replayFrame = this::advanceReplay;
    private int historyScroll;
    private int widthDp;
    private int tab, port, historyLimit = PAGE_SIZE, historyRevision;
    private long ipCheckedAt;
    private String lastAddress;
    private LinearLayout root, content, waiting, historyRows;
    private ScrollView scroll;
    private TextView exitFullscreen, fullscreenStatus;
    private GestureDetector fullscreenTap;
    private Runnable unregisterFullscreenBack;
    private TextView connection, destination, ipSetting, speed, gear, rpm, power, torque, fuel, vehicleTrack, vehicleName;
    private TextView throttle, brake, steering, lateral, longitudinal, current, best, last, lapContext;
    private TextView totalG, carImageSource;
    private Graphics.Bar rpmBar, throttleBar, brakeBar;
    private Graphics.ForcePlot plot;
    private Graphics.ShiftLights shiftLights;
    private Graphics.CarMap carMap;
    private Graphics.SlipGlow slipGlow;
    private final WheelView[] wheelViews = new WheelView[4];
    private final Runnable refreshSlipGlow = this::syncSlipGlow;
    private final Runnable hideExitButton = () -> {
        if (exitFullscreen != null) exitFullscreen.setVisibility(View.GONE);
    };
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!running) return;
            render(state.snapshot(plot != null));
            handler.postDelayed(this, 50);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        preferences = getSharedPreferences("settings", MODE_PRIVATE);
        palette = Graphics.Palette.named(preferences.getString(PALETTE_KEY, ""));
        usePalette(palette);
        borderless = preferences.getBoolean(BORDERLESS, false);
        resetLegacyMapCalibrations();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attributes);
        }
        port = preferences.getInt("port", DEFAULT_PORT);
        demo = saved != null && saved.getBoolean("demo");
        tab = saved == null ? 0 : saved.getInt("tab");
        fullscreen = tab != 2 && saved != null && saved.getBoolean("fullscreen");
        if (saved != null) {
            carPhotoTarget = saved.getInt("carPhotoTarget", CarImages.DEFAULT);
            fastestHistory = saved.getBoolean("fastestHistory");
            ArrayList<Integer> tracks = saved.getIntegerArrayList("historyTracks");
            ArrayList<Integer> cars = saved.getIntegerArrayList("historyCars");
            if (tracks != null) historyTracks.addAll(tracks);
            if (cars != null) historyCars.addAll(cars);
        }
        fullscreenTap = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }

            @Override public boolean onSingleTapUp(MotionEvent event) {
                revealExitButton();
                return true;
            }
        });
        lapStore = new LapStore(this);
        catalog = new ForzaCatalog(getResources());
        state = new DriveState(lapStore, enabled(RECORD), enabled(RECORD_DETAILS), () -> {
            handler.removeCallbacks(refreshSlipGlow);
            handler.post(refreshSlipGlow);
        });
        build();
        updateFullscreenBack();
    }

    private void resetLegacyMapCalibrations() {
        if (preferences.getBoolean("legacy_map_calibrations_removed", false)) return;
        TrackPhoto.discardLegacy(this);
        SharedPreferences.Editor changes = preferences.edit();
        for (String key : preferences.getAll().keySet()) {
            if (key.matches("(map_alignment_|map_photo_selected_)\\d+")) changes.remove(key);
        }
        changes.putBoolean(SHOW_TRACK_LAYOUT, true).putBoolean("legacy_map_calibrations_removed", true).apply();
    }

    @Override public void onSaveInstanceState(Bundle saved) {
        super.onSaveInstanceState(saved);
        saved.putBoolean("demo", demo);
        saved.putInt("tab", tab);
        saved.putBoolean("fullscreen", fullscreen);
        saved.putInt("carPhotoTarget", carPhotoTarget);
        saved.putBoolean("fastestHistory", fastestHistory);
        saved.putIntegerArrayList("historyTracks", new ArrayList<>(historyTracks));
        saved.putIntegerArrayList("historyCars", new ArrayList<>(historyCars));
    }

    @Override public void onStart() {
        super.onStart();
        running = true;
        startSource();
        handler.post(refresh);
    }

    @Override public void onStop() {
        pauseReplay();
        running = false;
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(hideExitButton);
        state.stop();
        handler.removeCallbacks(refreshSlipGlow);
        syncSlipGlow();
        super.onStop();
    }

    private void syncSlipGlow() {
        if (slipGlow != null) slipGlow.setActive(running && state.liveTireSlip());
    }

    @Override public void onDestroy() {
        if (unregisterFullscreenBack != null) unregisterFullscreenBack.run();
        historyWorker.execute(lapStore::close);
        historyWorker.shutdown();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        build();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applySystemBars();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        boolean wasFullscreen = fullscreen && !expanded();
        boolean handled = super.dispatchTouchEvent(event);
        if (wasFullscreen && fullscreen && fullscreenTap != null) fullscreenTap.onTouchEvent(event);
        return handled;
    }

    @Override public void onBackPressed() {
        if (!handlePageBack()) super.onBackPressed();
    }

    private boolean handlePageBack() {
        if (expanded()) closeExpanded();
        else if (selectingLaps && !cleanupRunning) endLapSelection();
        else if (fullscreen) setFullscreen(false);
        else if (lapReview != null) closeLapReview();
        else return false;
        return true;
    }

    private boolean expanded() {
        return expandedMap || expandedReference || galleryMap != null || galleryLayout != null || expandedChart != null
                || expandedLive != null || expandedReading != null || expandedWheel >= 0;
    }

    private boolean immersive() { return fullscreen || expanded(); }

    private void expandPanel(Runnable selection) {
        panelScroll = scroll.getScrollY();
        selection.run();
        build();
        updateFullscreenBack();
    }

    private void clearExpanded() {
        expandedMap = false;
        expandedReference = false;
        galleryMap = null;
        galleryLayout = null;
        galleryName = null;
        expandedChart = null;
        expandedLive = null;
        expandedReading = null;
        expandedWheel = -1;
    }

    private void closeExpanded() {
        clearExpanded();
        build();
        ScrollView rebuilt = scroll;
        int position = panelScroll;
        rebuilt.post(() -> rebuilt.scrollTo(0, position));
        updateFullscreenBack();
    }

    private boolean enabled(String feature) {
        return preferences.getBoolean(feature, true);
    }

    private void startSource() {
        if (demo) state.startDemo();
        else state.listen(port);
    }

    private void setDemo(boolean enabled) {
        demo = enabled;
        historyLimit = PAGE_SIZE;
        historyTracks.clear();
        historyCars.clear();
        startSource();
        selectTab(0);
    }

    private void selectTab(int selection) {
        pauseReplay();
        clearExpanded();
        if (selection != 1) {
            selectingLaps = false;
            selectedLaps.clear();
        }
        lapReview = null;
        reviewTrackLayout = null;
        reviewPhoto = null;
        referenceMap = alignedTrackMap = fallbackTrackMap = null;
        mapFitRevision++;
        reviewedLap = comparisonLap = null;
        tab = selection;
        if (tab == 2 && fullscreen) {
            setFullscreen(false);
            return;
        }
        build();
        updateFullscreenBack();
    }

    private void setFullscreen(boolean enabled) {
        int position = scroll.getScrollY();
        fullscreen = enabled;
        build();
        ScrollView rebuilt = scroll;
        rebuilt.post(() -> rebuilt.scrollTo(0, position));
        updateFullscreenBack();
        if (fullscreen) revealExitButton();
    }

    private void revealExitButton() {
        if (exitFullscreen == null) return;
        exitFullscreen.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideExitButton);
        handler.postDelayed(hideExitButton, EXIT_BUTTON_TIMEOUT_MS);
    }

    private void updateFullscreenBack() {
        if (unregisterFullscreenBack != null) {
            unregisterFullscreenBack.run();
            unregisterFullscreenBack = null;
        }
        if ((immersive() || lapReview != null || selectingLaps) && Build.VERSION.SDK_INT >= 33) {
            OnBackInvokedCallback exit = () -> handlePageBack();
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, exit);
            unregisterFullscreenBack = () -> getOnBackInvokedDispatcher()
                    .unregisterOnBackInvokedCallback(exit);
        }
    }

    private void applySystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller == null) return;
            int bars = WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars();
            if (immersive()) {
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(bars);
            } else {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_DEFAULT);
                controller.show(bars);
            }
        } else {
            int layout = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            int hidden = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(immersive() ? layout | hidden : layout);
        }
    }

    private void applyInsets(View view, WindowInsets insets) {
        Rect safe;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets area = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            safe = new Rect(area.left, area.top, area.right, area.bottom);
        } else {
            safe = immersive() ? new Rect() : new Rect(insets.getSystemWindowInsetLeft(),
                    insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(),
                    insets.getSystemWindowInsetBottom());
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                android.view.DisplayCutout cutout = insets.getDisplayCutout();
                safe.set(Math.max(safe.left, cutout.getSafeInsetLeft()),
                        Math.max(safe.top, cutout.getSafeInsetTop()),
                        Math.max(safe.right, cutout.getSafeInsetRight()),
                        Math.max(safe.bottom, cutout.getSafeInsetBottom()));
            }
        }
        if (immersive() && Build.VERSION.SDK_INT >= 31) {
            int topLeft = cornerMargin(insets, RoundedCorner.POSITION_TOP_LEFT);
            int topRight = cornerMargin(insets, RoundedCorner.POSITION_TOP_RIGHT);
            int bottomLeft = cornerMargin(insets, RoundedCorner.POSITION_BOTTOM_LEFT);
            int bottomRight = cornerMargin(insets, RoundedCorner.POSITION_BOTTOM_RIGHT);
            safe.set(Math.max(safe.left, Math.max(topLeft, bottomLeft)),
                    Math.max(safe.top, Math.max(topLeft, topRight)),
                    Math.max(safe.right, Math.max(topRight, bottomRight)),
                    Math.max(safe.bottom, Math.max(bottomLeft, bottomRight)));
        }
        view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
    }

    private static int cornerMargin(WindowInsets insets, int position) {
        RoundedCorner corner = insets.getRoundedCorner(position);
        return corner == null ? 0 : (corner.getRadius() + 2) / 3;
    }

    private void build() {
        Configuration configuration = getResources().getConfiguration();
        widthDp = configuration.screenWidthDp;
        landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                && widthDp >= 560;
        boolean splitReview = landscape && tab == 1 && lapReview != null && !expanded();
        wideDashboard = widthDp >= 720 || (widthDp >= 680
                && widthDp >= configuration.screenHeightDp * 2.08f);
        compactDashboard = tab == 0 && landscape && wideDashboard && !immersive()
                && configuration.screenHeightDp <= 420;
        waiting = null;
        fullscreenStatus = null;
        connection = destination = null;
        exitFullscreen = null;
        handler.removeCallbacks(hideExitButton);
        historyRows = null;
        selectionCount = selectionDelete = selectionCancel = null;
        ipSetting = null;
        speed = gear = rpm = power = torque = fuel = throttle = brake = steering = lateral = longitudinal = null;
        vehicleTrack = vehicleName = null;
        carImageSource = null;
        totalG = null;
        current = best = last = lapContext = null;
        rpmBar = throttleBar = brakeBar = null;
        plot = null;
        shiftLights = null;
        carMap = null;
        slipGlow = null;
        reviewTraces.clear();
        reviewMap = null;
        reviewWidth = null;
        reviewSeek = null;
        replayButton = replayRateButton = null;
        cursorReading = null;
        historyRevision = -1;
        ipCheckedAt = -2000;
        for (int i = 0; i < 4; i++) wheelViews[i] = null;

        root = vertical();
        FrameLayout surface = new FrameLayout(this);
        surface.setBackgroundColor(BACKGROUND);
        FrameLayout frame = new FrameLayout(this);
        surface.addView(frame, new FrameLayout.LayoutParams(-1, -1));
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        frame.setOnApplyWindowInsetsListener((view, insets) -> {
            applyInsets(view, insets);
            return insets;
        });
        if (tab == 0 && enabled(SLIP_GLOW)) {
            slipGlow = new Graphics.SlipGlow(this);
            surface.addView(slipGlow, new FrameLayout.LayoutParams(-1, -1));
        }
        setContentView(surface);
        frame.requestApplyInsets();
        if (!immersive() && !splitReview) header();
        if (expanded()) {
            LinearLayout actions = horizontal();
            actions.setPadding(dp(10), 0, dp(10), 0);
            TextView back = button("返回", false, this::closeExpanded);
            back.setContentDescription("退出单项全屏");
            add(actions, back, 84, 38);
            add(root, actions, -1, -2);
        }
        content = vertical();
        int sidePadding = fullscreen && landscape ? 12 : landscape ? 10 : 16;
        content.setPadding(dp(sidePadding), dp(fullscreen ? 8 : landscape ? 2 : 6),
                dp(sidePadding), dp(fullscreen ? 2 : landscape ? 4 : 18));
        if (splitReview) {
            root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            scroll = scrollPane(content);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        if (expanded()) expandedContent();
        else if (tab == 0) dashboard();
        else if (tab == 1) {
            if (lapReview == null) laps();
            else lapReview();
        }
        else settings();
        if (fullscreen && !expanded() && !splitReview) {
            fullscreenStatus = label("", 11, MUTED, true);
            fullscreenStatus.setGravity(Gravity.END);
            fullscreenStatus.setPadding(dp(12), 0, dp(12), dp(2));
            add(root, fullscreenStatus, -1, -2);
            addFullscreenExit(frame);
        } else if (!immersive() && !landscape) {
            add(root, navigation(), -1, -2);
        }
        applySystemBars();
        render(state.snapshot(plot != null));
    }

    private ScrollView scrollPane(LinearLayout pane) {
        ScrollView viewport = new ScrollView(this);
        viewport.setFillViewport(true);
        viewport.setClipToPadding(false);
        viewport.addView(pane, new ScrollView.LayoutParams(-1, -2));
        return viewport;
    }

    private void addFullscreenExit(FrameLayout frame) {
        exitFullscreen = button("退出全屏", true, () -> setFullscreen(false));
        exitFullscreen.setVisibility(View.GONE);
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(dp(100), dp(44),
                Gravity.TOP | Gravity.END);
        bounds.topMargin = dp(10);
        bounds.setMarginEnd(dp(12));
        frame.addView(exitFullscreen, bounds);
    }

    private void expandedContent() {
        if (galleryLayout != null) {
            LapCharts.ReferenceMap map = new LapCharts.ReferenceMap(this, galleryLayout, referenceViewport);
            referenceMapCard(content, map, galleryName, "沿左右边线标定", true, false);
        } else if (galleryMap != null) {
            referenceMapCard(content, galleryMap, galleryName, true, false);
        } else if (expandedMap) {
            reviewMapCard(content, true);
            updateReviewReadings(lapReview.index);
        } else if (expandedReference) {
            referenceMapCard(content, referenceMap, "赛道路线", true, true);
        } else if (expandedChart != null) {
            reviewChart(content, expandedChart, true, true);
            reviewCursor(content);
            updateReviewReadings(lapReview.index);
        } else if (expandedWheel >= 0) {
            LinearLayout panel = card(content);
            WheelView wheel = new WheelView(WHEEL_NAMES[expandedWheel]);
            wheelViews[expandedWheel] = wheel;
            add(panel, wheel.box, -1, -2);
            fillPanel(panel);
        } else if (expandedReading != null) {
            expandedLiveReading();
        } else {
            switch (expandedLive) {
                case VEHICLE: vehicle(content); break;
                case TIRES: tires(content); break;
                case FORCE: forces(content); break;
                case INPUTS: inputs(content); break;
                case TIMES: timing(content, false); break;
                case SHIFT: shiftLights(content, true); break;
            }
        }
    }

    private void fillPanel(LinearLayout panel) {
        LinearLayout.LayoutParams size = (LinearLayout.LayoutParams) panel.getLayoutParams();
        size.weight = 1;
        panel.setLayoutParams(size);
    }

    private void expandedLiveReading() {
        LinearLayout panel = card(content);
        fillPanel(panel);
        panel.setGravity(Gravity.CENTER);
        panel.addView(label(expandedReading.title, 21, MUTED, true));
        TextView reading = number(EMPTY, 88, expandedReading == LiveReading.BRAKE ? BRAKE : ACCENT);
        reading.setGravity(Gravity.CENTER);
        reading.setMaxLines(1);
        reading.setAutoSizeTextTypeUniformWithConfiguration(28, 88, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        add(panel, reading, -1, 112);
        if (expandedReading.unit != null) panel.addView(label(expandedReading.unit, 18, MUTED, true));
        switch (expandedReading) {
            case SPEED: speed = reading; break;
            case GEAR: gear = reading; break;
            case RPM: rpm = reading; break;
            case POWER: power = reading; break;
            case TORQUE: torque = reading; break;
            case FUEL: fuel = reading; break;
            case THROTTLE: throttle = reading; break;
            case BRAKE: brake = reading; break;
            case STEERING: steering = reading; break;
            case LATERAL: lateral = reading; break;
            case LONGITUDINAL: longitudinal = reading; break;
            case TOTAL_G: totalG = reading; break;
            case CURRENT: current = reading; break;
            case LAST: last = reading; break;
            case BEST: best = reading; break;
        }
    }

    private void header() {
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(landscape ? 10 : 16), dp(landscape ? 2 : 8),
                dp(landscape ? 10 : 16), dp(landscape ? 6 : 10));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_pitwall);
        add(bar, icon, landscape ? 32 : 38, landscape ? 32 : 38);
        LinearLayout title = vertical();
        title.setPadding(dp(9), 0, dp(8), 0);
        title.addView(label("赛道遥测", landscape ? 17 : 21, TEXT, true));
        TextView game = label("FORZA MOTORSPORT", 9, MUTED, true);
        game.setLetterSpacing(.11f);
        title.addView(game);
        if (landscape) {
            add(bar, title, -2, -2);
            weighted(bar, navigation(), 4);
        } else {
            bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout network = vertical();
        network.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        network.setPadding(dp(9), dp(5), dp(9), dp(5));
        network.setMinimumHeight(dp(landscape ? 42 : 48));
        network.setBackground(touch(PANEL));
        network.setOnClickListener(view -> selectTab(2));
        connection = label("", 11, MUTED, true);
        connection.setMaxWidth(dp(landscape ? 168 : 114));
        destination = number("", 11, MUTED);
        network.addView(connection);
        network.addView(destination);
        add(bar, network, -2, -2);
        if (tab != 2) {
            TextView expand = button("全屏", false, () -> setFullscreen(true));
            LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(dp(56), dp(44));
            dimensions.setMarginStart(dp(7));
            bar.addView(expand, dimensions);
        }
        add(root, bar, -1, -2);
    }

    private LinearLayout navigation() {
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(landscape ? 4 : 16), dp(landscape ? 0 : 6),
                dp(landscape ? 10 : 16), dp(landscape ? 0 : 6));
        if (!landscape && !borderless) bar.setBackgroundColor(PANEL);
        String[] names = {"实时仪表", "圈速记录", "设置"};
        for (int index = 0; index < names.length; index++) {
            final int target = index;
            TextView item = button(names[index], index == tab, () -> selectTab(target));
            item.setSelected(index == tab);
            item.setPadding(dp(3), 0, dp(3), 0);
            item.setMaxLines(2);
            LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(0, dp(landscape ? 44 : 46), 1);
            if (index > 0) dimensions.setMarginStart(dp(6));
            bar.addView(item, dimensions);
        }
        return bar;
    }

    private void dashboard() {
        if (enabled(SHIFT_LIGHTS)) shiftLights(content, false);
        if (!demo && !fullscreen) {
            waiting = card(content);
            LinearLayout actions = horizontal();
            actions.setGravity(Gravity.CENTER_VERTICAL);
            if (landscape) {
                TextView prompt = label("进入赛道后即可接收数据", 13, MUTED, false);
                weighted(actions, prompt, 0);
            } else {
                waiting.addView(label("连接游戏", 17, TEXT, true));
                message(waiting, "手机与 PC / Xbox 连到同一路由器，进赛道后即可接收数据。");
            }
            int actionWidth = landscape ? dp(92) : 0;
            float actionWeight = landscape ? 0 : 1;
            actions.addView(button("连接设置", true, () -> selectTab(2)),
                    new LinearLayout.LayoutParams(actionWidth, dp(44), actionWeight));
            LinearLayout.LayoutParams demoSize = new LinearLayout.LayoutParams(
                    actionWidth, dp(44), actionWeight);
            demoSize.leftMargin = dp(8);
            actions.addView(button("试用演示", false, () -> setDemo(true)), demoSize);
            add(waiting, actions, -1, -2);
        }

        boolean any = enabled(SPEED) || enabled(ENGINE) || enabled(INPUT) || enabled(FORCE)
                || enabled(TEMPERATURE) || enabled(WEAR) || enabled(WORK) || enabled(TIMES);
        if (!any) {
            LinearLayout empty = card(content);
            message(empty, enabled(SHIFT_LIGHTS) ? "当前仅显示换挡指示灯。" : "仪表模块已全部关闭。");
            empty.addView(button("选择显示模块", true, () -> selectTab(2)));
            return;
        }
        boolean vehicle = enabled(SPEED) || enabled(ENGINE);
        boolean tires = enabled(TEMPERATURE) || enabled(WEAR) || enabled(WORK);
        if (landscape) {
            landscapeDashboard(vehicle, tires);
        } else {
            if (vehicle) vehicle(content);
            if (tires) tires(content);
            if (enabled(FORCE)) forces(content);
            if (enabled(INPUT)) inputs(content);
            if (enabled(TIMES)) timing(content, false);
        }
    }

    private void shiftLights(LinearLayout parent, boolean full) {
        shiftLights = new Graphics.ShiftLights(this);
        if (full) {
            LinearLayout panel = card(parent);
            panel.setGravity(Gravity.CENTER);
            fillPanel(panel);
            panel.addView(label("换挡指示灯", 19, TEXT, true));
            top(panel, shiftLights, 12, 40);
        } else {
            shiftLights.setContentDescription("全屏查看换挡指示灯");
            shiftLights.setFocusable(true);
            shiftLights.setOnClickListener(view -> expandPanel(() -> expandedLive = LivePanel.SHIFT));
            add(parent, shiftLights, -1, landscape ? 15 : 24);
        }
    }

    private void landscapeDashboard(boolean vehicle, boolean tires) {
        LinearLayout main = horizontal();
        boolean force = enabled(FORCE);
        boolean input = enabled(INPUT);
        if (tires) tires(column(main, 1.28f));
        if (force) forces(column(main, 1));
        LinearLayout driving = main;
        if (!wideDashboard && tires && force) driving = horizontal();
        if (vehicle || input) {
            LinearLayout readings = column(driving, 1.02f);
            if (vehicle) vehicle(readings);
            if (input) inputs(driving == main ? readings : column(driving, 1));
        }
        if (main.getChildCount() > 0) {
            if (fullscreen && driving == main) {
                stretchDashboardRow(main);
                content.addView(main, new LinearLayout.LayoutParams(-1, -2, 1));
            } else {
                content.addView(main);
            }
        }
        if (driving != main && driving.getChildCount() > 0) content.addView(driving);
        if (enabled(TIMES)) timing(content, true);
    }

    private static void stretchDashboardRow(LinearLayout row) {
        for (int index = 0; index < row.getChildCount(); index++) {
            LinearLayout column = (LinearLayout) row.getChildAt(index);
            LinearLayout.LayoutParams columnSize = (LinearLayout.LayoutParams) column.getLayoutParams();
            columnSize.height = -1;
            column.setLayoutParams(columnSize);
            for (int child = 0; child < column.getChildCount(); child++) {
                View panel = column.getChildAt(child);
                LinearLayout.LayoutParams size = (LinearLayout.LayoutParams) panel.getLayoutParams();
                size.weight = 1;
                panel.setLayoutParams(size);
            }
        }
    }

    private LinearLayout column(LinearLayout row, float weight) {
        LinearLayout column = vertical();
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, weight);
        if (row.getChildCount() > 0) size.leftMargin = dp(8);
        row.addView(column, size);
        return column;
    }

    private void vehicle(LinearLayout parent) {
        LinearLayout card = card(parent);
        liveHeading(card, "车辆仪表", LivePanel.VEHICLE);
        vehicleTrack = label("", expandedLive != null ? 17 : 11, MUTED, false);
        vehicleName = label("", expandedLive != null ? 17 : 11, TEXT, true);
        for (TextView identity : new TextView[]{vehicleTrack, vehicleName}) {
            identity.setMaxLines(expandedLive != null ? 2 : 1);
            identity.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (compactDashboard) identity.setIncludeFontPadding(false);
            top(card, identity, 0);
        }
        if (enabled(SPEED)) {
            LinearLayout readings = horizontal();
            readings.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout speedGroup = horizontal();
            speedGroup.setGravity(Gravity.BOTTOM);
            int speedSize = expandedLive != null ? 100 : compactDashboard ? 35 : fullscreen ? 55 : landscape ? 43 : 58;
            speed = number(EMPTY, speedSize, TEXT);
            liveReading(speedGroup, LiveReading.SPEED);
            speed.setIncludeFontPadding(false);
            speedGroup.addView(speed);
            TextView unit = label("km/h", 13, MUTED, false);
            unit.setPadding(dp(8), 0, 0, dp(7));
            speedGroup.addView(unit);
            readings.addView(speedGroup, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout gearGroup = vertical();
            gearGroup.setGravity(Gravity.CENTER);
            int gearPadding = compactDashboard ? 0 : landscape ? 2 : 5;
            gearGroup.setPadding(dp(landscape ? 8 : 12), dp(gearPadding),
                    dp(landscape ? 8 : 12), dp(gearPadding));
            gearGroup.setBackground(shape(INSET, 10, BORDER));
            gear = number(EMPTY, expandedLive != null ? 62 : compactDashboard ? 21 : landscape ? 24 : 32, ACCENT);
            liveReading(gearGroup, LiveReading.GEAR);
            gearGroup.addView(gear);
            gearGroup.addView(label("挡位", 11, MUTED, false));
            readings.addView(gearGroup);
            card.addView(readings, new LinearLayout.LayoutParams(-1, -2, fullscreen ? 1 : 0));
        }
        if (enabled(ENGINE)) {
            rpm = number("转速  — RPM", expandedLive != null ? 24 : landscape ? 12 : 14, TEXT);
            liveReading(rpm, LiveReading.RPM);
            if (compactDashboard) rpm.setIncludeFontPadding(false);
            top(card, rpm, landscape ? 4 : 10);
            rpmBar = new Graphics.Bar(this, ACCENT);
            top(card, rpmBar, landscape ? 3 : 5, landscape ? 4 : 6);
            LinearLayout readings = horizontal();
            power = engineReading(readings, LiveReading.POWER);
            torque = engineReading(readings, LiveReading.TORQUE);
            fuel = engineReading(readings, LiveReading.FUEL);
            top(card, readings, landscape ? 4 : 10);
        }
    }

    private TextView engineReading(LinearLayout row, LiveReading metric) {
        TextView value = label("", expandedLive != null ? 18 : landscape ? 11 : 13, MUTED, false);
        value.setMaxLines(1);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (compactDashboard) value.setIncludeFontPadding(false);
        liveReading(value, metric);
        weighted(row, value, row.getChildCount() == 0 ? 0 : 5);
        return value;
    }

    private void tires(LinearLayout parent) {
        LinearLayout card = card(parent);
        LinearLayout title = horizontal();
        title.setGravity(Gravity.CENTER_VERTICAL);
        weighted(title, label("轮胎", 15, TEXT, true), 0);
        carImageSource = label("", 10, MUTED, false);
        carImageSource.setPadding(0, 0, dp(6), 0);
        add(title, carImageSource, -2, -2);
        TextView photo = button("车图", false, this::chooseCarImage);
        photo.setContentDescription("自定义车辆顶视图");
        photo.setPadding(0, 0, 0, 0);
        add(title, photo, 38, compactDashboard ? 27 : 32);
        panelExpand(title, "轮胎", () -> expandedLive = LivePanel.TIRES);
        add(card, title, -1, -2);
        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = vertical();
        LinearLayout right = vertical();
        int columnHeight = immersive() && landscape ? -1 : -2;
        row.addView(left, new LinearLayout.LayoutParams(0, columnHeight, 1));
        carMap = new Graphics.CarMap(this);
        int diagramWidth = fullscreen && wideDashboard ? 78 : landscape ? 57 : widthDp < 360 ? 56 : 72;
        if (expandedLive != null) diagramWidth = landscape ? 130 : 100;
        add(row, carMap, diagramWidth, immersive() && landscape ? -1 : landscape ? 125 : expandedLive != null ? 330 : 202);
        row.addView(right, new LinearLayout.LayoutParams(0, columnHeight, 1));
        for (int i = 0; i < 4; i++) {
            WheelView wheel = new WheelView(WHEEL_NAMES[i]);
            wheelViews[i] = wheel;
            int index = i;
            if (!expanded()) wheel.box.setOnClickListener(view -> expandPanel(() -> expandedWheel = index));
            LinearLayout.LayoutParams wheelSize = new LinearLayout.LayoutParams(-1, -2,
                    fullscreen && landscape ? 1 : 0);
            wheelSize.topMargin = dp(i < 2 ? 0 : landscape ? 5 : 9);
            (i % 2 == 0 ? left : right).addView(wheel.box, wheelSize);
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2, fullscreen && landscape ? 1 : 0));
        if (enabled(TEMPERATURE)) {
            LinearLayout legend = horizontal();
            legend.setGravity(Gravity.CENTER);
            for (TextView entry : new TextView[]{
                    label("● <75°", 11, COOL, true),
                    label("● 75–99°", 11, WARM, true),
                    label("● ≥100°", 11, HOT, true)}) {
                entry.setGravity(Gravity.CENTER);
                legend.addView(entry, new LinearLayout.LayoutParams(0, -2, 1));
            }
            top(card, legend, compactDashboard ? 3 : landscape ? 5 : 10);
        }
    }

    private final class WheelView {
        final LinearLayout box = vertical();
        final TextView temperature, wear, slip, suspension;
        final Graphics.Bar wearBar;

        WheelView(String name) {
            if (fullscreen && landscape) box.setGravity(Gravity.CENTER_VERTICAL);
            int verticalPadding = compactDashboard ? 3 : landscape ? 4 : 7;
            box.setPadding(dp(landscape ? 6 : 8), dp(verticalPadding),
                    dp(landscape ? 6 : 8), dp(verticalPadding));
            box.setBackground(shape(INSET, 10, BORDER));
            int large = expandedWheel >= 0 ? 1 : 0;
            TextView title = label(name, large == 1 ? 30 : landscape ? 11 : 12, TEXT, true);
            temperature = enabled(TEMPERATURE) ? number(EMPTY, large == 1 ? 64 : landscape ? 21 : 25, MUTED) : null;
            if (temperature != null) {
                temperature.setMaxLines(1);
                if (large == 0) temperature.setAutoSizeTextTypeUniformWithConfiguration(11, landscape ? 21 : 25, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
                temperature.setIncludeFontPadding(false);
            }
            if (landscape && temperature != null && large == 0) {
                LinearLayout line = horizontal();
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.addView(title);
                temperature.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0,
                        dp(compactDashboard ? 23 : 25), 1);
                size.leftMargin = dp(3);
                line.addView(temperature, size);
                box.addView(line);
            } else {
                box.addView(title);
                if (temperature != null) top(box, temperature, 2, large == 1 ? -2 : 33);
            }
            wear = enabled(WEAR) ? label("", large == 1 ? 23 : 11, MUTED, false) : null;
            wearBar = wear == null ? null : new Graphics.Bar(MainActivity.this, WARM);
            if (wear != null) {
                if (compactDashboard) wear.setIncludeFontPadding(false);
                top(box, wear, landscape ? 1 : 3);
                top(box, wearBar, landscape ? 1 : 3, 3);
            }
            slip = enabled(WORK) ? label("", large == 1 ? 23 : 11, MUTED, true) : null;
            suspension = enabled(WORK) ? label("", large == 1 ? 23 : 11, MUTED, false) : null;
            if (slip != null) {
                if (compactDashboard) {
                    slip.setIncludeFontPadding(false);
                    suspension.setIncludeFontPadding(false);
                }
                top(box, slip, landscape ? 1 : 4);
                top(box, suspension, landscape ? 0 : 2);
            }
        }

        void update(Telemetry.Wheel wheel) {
            if (temperature != null) {
                float celsius = wheel == null ? Float.NaN : wheel.temperature;
                set(temperature, Float.isFinite(celsius) ? Math.round(celsius) + "°C" : "— °C");
                temperature.setTextColor(tireColor(celsius));
            }
            if (wear != null) {
                float remaining = wheel == null ? Float.NaN : wheel.treadRemaining();
                set(wear, "剩余 " + percent(remaining));
                wearBar.set(remaining, WARM);
            }
            if (slip != null) {
                float value = wheel == null ? Float.NaN : Math.abs(wheel.slip);
                boolean slipping = wheel != null && wheel.isSlipping();
                String condition = slipping ? "滑移" : "抓地";
                set(slip, Float.isFinite(value) ? condition + " " + decimal(value, 2) : "滑移 —");
                slip.setTextColor(slipping ? HOT : Float.isFinite(value) ? ACCENT : MUTED);
                set(suspension, wheel == null ? "悬架 —" : "悬架 " + percent(wheel.suspension)
                        + (wheel.onKerb ? " / 路肩" : ""));
            }
        }
    }

    private void forces(LinearLayout parent) {
        LinearLayout card = card(parent);
        liveHeading(card, "G 力图", LivePanel.FORCE);
        plot = new Graphics.ForcePlot(this, borderless);
        boolean full = expandedLive == LivePanel.FORCE;
        if (full) fillPanel(card);
        int plotHeight = full ? 130 : compactDashboard ? 123 : !landscape ? 210 : widthDp >= 880 ? 165 : 147;
        card.addView(plot, new LinearLayout.LayoutParams(-1, dp(plotHeight),
                full || fullscreen && landscape ? 1 : 0));
        LinearLayout values = horizontal();
        lateral = number("", 14, TEXT);
        longitudinal = number("", 14, TEXT);
        totalG = number("", 14, ACCENT);
        weighted(values, grouped("横向", lateral, LiveReading.LATERAL), 0);
        weighted(values, grouped("纵向", longitudinal, LiveReading.LONGITUDINAL), 6);
        weighted(values, grouped("总 G", totalG, LiveReading.TOTAL_G), 6);
        card.addView(values);
    }

    private void inputs(LinearLayout parent) {
        LinearLayout card = card(parent);
        liveHeading(card, "踏板与转向", LivePanel.INPUTS);
        throttle = label("", landscape ? 12 : 13, TEXT, true);
        brake = label("", landscape ? 12 : 13, TEXT, true);
        liveReading(throttle, LiveReading.THROTTLE);
        liveReading(brake, LiveReading.BRAKE);
        if (compactDashboard) {
            throttle.setIncludeFontPadding(false);
            brake.setIncludeFontPadding(false);
        }
        throttleBar = new Graphics.Bar(this, ACCENT);
        brakeBar = new Graphics.Bar(this, BRAKE);
        if (landscape) {
            LinearLayout pedals = horizontal();
            if (fullscreen) pedals.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout accel = column(pedals, 1);
            LinearLayout decel = column(pedals, 1);
            accel.addView(throttle);
            decel.addView(brake);
            top(accel, throttleBar, 3, 5);
            top(decel, brakeBar, 3, 5);
            card.addView(pedals, new LinearLayout.LayoutParams(-1, -2, fullscreen ? 1 : 0));
        } else {
            card.addView(throttle);
            top(card, throttleBar, 5, 6);
            top(card, brake, 10);
            top(card, brakeBar, 5, 6);
        }
        steering = label("", landscape ? 11 : 13, MUTED, false);
        liveReading(steering, LiveReading.STEERING);
        if (compactDashboard) steering.setIncludeFontPadding(false);
        top(card, steering, landscape ? 4 : 10);
    }

    private void timing(LinearLayout parent, boolean inline) {
        LinearLayout card = card(parent);
        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        current = number("", 14, TEXT);
        last = number("", 14, TEXT);
        best = number("", 14, ACCENT);
        lapContext = label("", 12, MUTED, false);
        if (inline) {
            lapContext.setMaxLines(1);
            lapContext.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        if (inline) {
            LinearLayout title = vertical();
            title.addView(label("圈速", 15, TEXT, true));
            title.addView(lapContext);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1.5f));
        } else {
            liveHeading(card, "圈速", LivePanel.TIMES);
        }
        weighted(row, grouped("当前", current, LiveReading.CURRENT), inline ? 6 : 0);
        weighted(row, grouped("上一圈", last, LiveReading.LAST), 6);
        weighted(row, grouped("最佳", best, LiveReading.BEST), 6);
        if (inline) panelExpand(row, "圈速", () -> expandedLive = LivePanel.TIMES);
        card.addView(row);
        if (!inline) top(card, lapContext, 9);
    }

    private void laps() {
        if (enabled(TIMES)) timing(content, landscape);
        LinearLayout block = card(content);
        if (selectingLaps) {
            LinearLayout title = horizontal();
            title.setGravity(Gravity.CENTER_VERTICAL);
            selectionCount = label("", 16, TEXT, true);
            weighted(title, selectionCount, 0);
            selectionCancel = button("取消选择", false, this::endLapSelection);
            selectionDelete = button("删除已选", true, this::confirmSelectedLaps);
            add(title, selectionCancel, 88, 44);
            LinearLayout.LayoutParams deleteSize = new LinearLayout.LayoutParams(dp(88), dp(44));
            deleteSize.setMarginStart(dp(6));
            title.addView(selectionDelete, deleteSize);
            add(block, title, -1, -2);
            updateSelectionButtons();
        } else if (demo) {
            heading(block, "演示圈速", "模拟");
        } else {
            LinearLayout title = horizontal();
            title.setGravity(Gravity.CENTER_VERTICAL);
            weighted(title, label("本地圈速", 16, TEXT, true), 0);
            toolbarButton(title, button("赛道图", false, this::chooseTrackPreview), 75, false);
            toolbarButton(title, button("管理圈速", false, this::manageHistory), 96, false);
            top(block, title, 0);
        }

        LinearLayout modes = horizontal();
        weighted(modes, button("全部圈速", !fastestHistory, () -> selectHistoryMode(false)), 0);
        weighted(modes, button("最快圈速", fastestHistory, () -> selectHistoryMode(true)), 6);
        LinearLayout filters = horizontal();
        weighted(filters, historyFilter(filterLabel(true), true), 0);
        weighted(filters, historyFilter(filterLabel(false), false), 6);
        if (selectingLaps) {
            top(block, filters, 6);
        } else if (landscape && widthDp >= 720) {
            LinearLayout controls = horizontal();
            controls.setGravity(Gravity.CENTER_VERTICAL);
            controls.addView(modes, new LinearLayout.LayoutParams(dp(192), -2));
            weighted(controls, filters, 12);
            block.addView(controls);
        } else {
            block.addView(modes);
            top(block, filters, 6);
        }
        if (!enabled(RECORD)) message(block, "自动记录已关闭。");
        historyRows = vertical();
        top(block, historyRows, 3);
    }

    private void chooseTrackPreview() {
        pickCatalog(true, "查找赛道布局", track -> {
            TrackLayout layout = calibratedTrackLayout(track);
            TrackMap map = layout == null ? loadSuppliedMap(track) : null;
            if (map == null && layout == null) {
                Toast.makeText(this, "这个布局的路线图暂不可用", Toast.LENGTH_SHORT).show();
                return;
            }
            referenceViewport.reset();
            expandPanel(() -> {
                galleryMap = map;
                galleryLayout = layout;
                galleryName = catalog.trackName(track);
            });
        });
    }

    private void selectHistoryMode(boolean fastest) {
        if (fastestHistory == fastest) return;
        fastestHistory = fastest;
        historyLimit = PAGE_SIZE;
        build();
    }

    private String filterLabel(boolean track) {
        Set<Integer> selection = track ? historyTracks : historyCars;
        String noun = track ? "赛道" : "车辆";
        if (selection.isEmpty()) return "全部" + noun;
        if (selection.size() == 1) {
            int id = selection.iterator().next();
            return track ? catalog.trackName(id) : catalog.carName(id);
        }
        return noun + " · 已选 " + selection.size();
    }

    private TextView historyFilter(String name, boolean track) {
        TextView filter = button(name + " ▾", false, () -> chooseHistoryFilter(track));
        filter.setMaxLines(2);
        filter.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return filter;
    }

    private void chooseHistoryFilter(boolean track) {
        List<Integer> choices;
        Set<Integer> selected = track ? historyTracks : historyCars;
        try {
            choices = demo ? new ArrayList<>(Collections.singletonList(track ? Demo.TRACK : Demo.CAR))
                    : lapStore.recordedIds(track);
        } catch (android.database.sqlite.SQLiteException error) {
            new AlertDialog.Builder(this).setMessage("无法读取本地圈速。")
                    .setPositiveButton("关闭", null).show();
            return;
        }
        for (int id : selected) {
            if (!choices.contains(id)) choices.add(id);
        }
        choices.sort(Comparator.comparing(id -> track ? catalog.trackName(id) : catalog.carName(id),
                String.CASE_INSENSITIVE_ORDER));
        Set<Integer> pending = new LinkedHashSet<>(selected);
        CharSequence[] labels = new CharSequence[choices.size()];
        boolean[] checked = new boolean[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            int id = choices.get(i);
            labels[i] = track ? catalog.trackName(id) : catalog.carName(id);
            checked[i] = selected.contains(id);
        }
        new AlertDialog.Builder(this).setTitle(track ? "多选赛道布局" : "多选车辆")
                .setMultiChoiceItems(labels, checked, (dialog, row, enabled) -> {
                    if (enabled) pending.add(choices.get(row));
                    else pending.remove(choices.get(row));
                })
                .setPositiveButton("应用", (dialog, which) -> applyHistoryFilter(selected, pending))
                .setNeutralButton("清空筛选", (dialog, which) -> applyHistoryFilter(selected, Collections.emptySet()))
                .setNegativeButton("取消", null).show();
    }

    private void applyHistoryFilter(Set<Integer> selection, Set<Integer> next) {
        selection.clear();
        selection.addAll(next);
        historyLimit = PAGE_SIZE;
        build();
    }

    private boolean isHistoryFiltered() {
        return !historyTracks.isEmpty() || !historyCars.isEmpty();
    }

    private List<LapTracker.Lap> demoHistory() {
        if ((!historyTracks.isEmpty() && !historyTracks.contains(Demo.TRACK))
                || (!historyCars.isEmpty() && !historyCars.contains(Demo.CAR))) return Collections.emptyList();
        List<LapTracker.Lap> laps = state.demoHistory();
        if (!fastestHistory || laps.isEmpty()) return laps;
        return Collections.singletonList(Collections.min(laps, Comparator.comparingLong(lap -> lap.milliseconds)));
    }

    private void renderHistory(int revision) {
        if (historyRows == null || historyRevision == revision) return;
        historyRevision = revision;
        historyRows.removeAllViews();
        boolean showFastest = fastestHistory && !selectingLaps;
        List<LapTracker.Lap> items;
        try {
            items = demo ? demoHistory()
                    : lapStore.find(showFastest, historyTracks, historyCars, historyLimit + 1);
        } catch (android.database.sqlite.SQLiteException error) {
            message(historyRows, "无法读取本地圈速。");
            return;
        }
        if (items.isEmpty()) {
            String empty = isHistoryFiltered() ? "当前筛选下没有圈速。"
                    : showFastest ? "记录带有赛道和车辆编号的完成圈后，即可查看最快圈速。"
                    : "接收游戏数据后，完成一圈即可在这里查看。";
            message(historyRows, empty);
            return;
        }
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        Integer lastTrack = null;
        for (int i = 0; i < Math.min(historyLimit, items.size()); i++) {
            LapTracker.Lap lap = items.get(i);
            String track = catalog.trackName(lap.track);
            if (showFastest && (lastTrack == null || lastTrack != lap.track)) {
                top(historyRows, label(track, 14, ACCENT, true), 10);
                lastTrack = lap.track;
            }
            LinearLayout row = horizontal();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(shape(INSET, 10, BORDER));
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout detail = vertical();
            String car = catalog.carName(lap.car);
            if (showFastest) {
                detail.addView(label(car, 14, TEXT, true));
            } else {
                detail.addView(label(track, 14, TEXT, true));
                detail.addView(label(car, 13, TEXT, false));
            }
            String recorded = "第 " + lap.number + " 圈";
            if (!demo) recorded += " · " + date.format(new Date(lap.recordedAt));
            if (selectingLaps) addLapCheckbox(row, lap, recorded);
            detail.addView(label(recorded, 11, MUTED, false));
            weighted(row, detail, 0);
            LinearLayout result = vertical();
            result.setGravity(Gravity.END);
            result.addView(number(clock(lap.milliseconds), 18, ACCENT));
            if (selectingLaps) {
                result.addView(label(lap.sampleCount > 0 ? "含驾驶日志" : "仅圈时", 11, MUTED, false));
            } else if (lap.sampleCount > 0) {
                result.addView(label("驾驶日志 ›", 11, COOL, true));
                row.setBackground(touch(INSET));
                row.setOnClickListener(view -> openLapReview(lap));
                row.setFocusable(true);
            } else if (!demo) {
                result.addView(label("仅圈时", 11, MUTED, false));
            }
            if (!demo && !selectingLaps) {
                row.setOnLongClickListener(view -> {
                    beginLapSelection(lap);
                    return true;
                });
            }
            row.addView(result);
            top(historyRows, row, 6);
        }
        if (items.size() > historyLimit) {
            top(historyRows, button("查看更多", false, () -> {
                historyLimit += PAGE_SIZE;
                historyRevision = -1;
            }), 8, 44);
        }
    }

    private void addLapCheckbox(LinearLayout row, LapTracker.Lap lap, String recorded) {
        CheckBox check = new CheckBox(this);
        check.setButtonTintList(new ColorStateList(new int[][]{
                new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{ACCENT, MUTED}));
        check.setContentDescription("选择 " + clock(lap.milliseconds) + " · " + recorded);
        check.setChecked(selectedLaps.containsKey(lap.id));
        check.setEnabled(!cleanupRunning);
        check.setOnCheckedChangeListener((view, checked) -> {
            if (checked) selectedLaps.put(lap.id, lap);
            else selectedLaps.remove(lap.id);
            updateSelectionButtons();
        });
        row.setBackground(touch(INSET));
        row.setOnClickListener(view -> {
            if (!cleanupRunning) check.toggle();
        });
        add(row, check, 42, 44);
    }

    private void beginLapSelection(LapTracker.Lap first) {
        if (cleanupRunning) return;
        int position = fastestHistory || first == null ? 0 : scroll.getScrollY();
        selectedLaps.clear();
        if (first != null) selectedLaps.put(first.id, first);
        selectingLaps = true;
        build();
        ScrollView rebuilt = scroll;
        rebuilt.post(() -> rebuilt.scrollTo(0, position));
        updateFullscreenBack();
    }

    private void endLapSelection() {
        if (cleanupRunning) return;
        selectingLaps = false;
        selectedLaps.clear();
        build();
        updateFullscreenBack();
    }

    private void updateSelectionButtons() {
        set(selectionCount, "已选 " + selectedLaps.size() + " 圈");
        if (selectionDelete == null) return;
        boolean canDelete = !cleanupRunning && !selectedLaps.isEmpty();
        selectionDelete.setEnabled(canDelete);
        selectionDelete.setAlpha(canDelete ? 1 : .45f);
        selectionCancel.setEnabled(!cleanupRunning);
    }

    private void confirmSelectedLaps() {
        if (cleanupRunning || selectedLaps.isEmpty()) return;
        List<LapTracker.Lap> laps = new ArrayList<>(selectedLaps.values());
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        StringBuilder message = new StringBuilder("永久删除以下 " + laps.size() + " 圈及其驾驶日志：");
        for (LapTracker.Lap lap : laps) {
            message.append("\n\n").append(clock(lap.milliseconds)).append(" · 第 ").append(lap.number)
                    .append(" 圈\n").append(catalog.trackName(lap.track)).append("\n")
                    .append(catalog.carName(lap.car)).append(" · ").append(date.format(new Date(lap.recordedAt)));
        }
        new AlertDialog.Builder(this).setTitle("删除已选圈速")
                .setMessage(message)
                .setPositiveButton("确认删除", (dialog, which) -> runHistoryCleanup(
                        () -> lapStore.deleteSelected(laps)))
                .setNegativeButton("取消", null).show();
    }

    private void manageHistory() {
        if (cleanupRunning) {
            Toast.makeText(this, "正在清理圈速数据", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean filtered = isHistoryFiltered();
        CharSequence[] actions = {"选择具体圈速删除", "清理筛选范围的日志缓存", "仅保留最快圈"};
        new AlertDialog.Builder(this).setTitle(filtered ? "管理筛选结果" : "管理本地圈速")
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        beginLapSelection(null);
                    } else if (which == 1 && !filtered) {
                        new AlertDialog.Builder(this).setMessage("请先筛选赛道或车型，再清理这部分记录。")
                                .setPositiveButton("关闭", null).show();
                    } else {
                        confirmCleanup(which == 1 ? LapStore.Cleanup.LOGS : LapStore.Cleanup.KEEP_FASTEST);
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    private void confirmCleanup(LapStore.Cleanup action) {
        LapStore.CleanupPlan plan;
        try {
            plan = lapStore.previewCleanup(action, historyTracks, historyCars);
        } catch (android.database.sqlite.SQLiteException error) {
            Toast.makeText(this, "无法读取清理范围。", Toast.LENGTH_LONG).show();
            return;
        }
        if (plan.count == 0) {
            Toast.makeText(this, "当前范围没有可清理的数据。", Toast.LENGTH_LONG).show();
            return;
        }
        String scope = isHistoryFiltered() ? filterLabel(true) + " / " + filterLabel(false) : "全部本地圈速";
        String description;
        if (action == LapStore.Cleanup.LOGS) {
            description = "移除 " + plan.count + " 圈的详细采样，保留圈时和最快圈速。";
        } else {
            description = "按赛道布局和车型各保留一个最快圈，永久删除其余 " + plan.count
                    + " 圈及其日志。缺少编号的记录保留。";
        }
        new AlertDialog.Builder(this).setTitle("确认清理")
                .setMessage("范围 · " + scope + "\n\n" + description)
                .setPositiveButton("确认清理", (dialog, which) -> runHistoryCleanup(() -> lapStore.clean(plan)))
                .setNegativeButton("取消", null).show();
    }

    private void runHistoryCleanup(IntSupplier operation) {
        if (cleanupRunning) return;
        cleanupRunning = true;
        updateSelectionButtons();
        historyWorker.execute(() -> {
            int cleaned;
            try {
                cleaned = operation.getAsInt();
            } catch (android.database.sqlite.SQLiteException error) {
                android.util.Log.e("Pitwall", "Could not clean lap records", error);
                cleaned = -1;
            }
            int rows = cleaned;
            handler.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                cleanupRunning = false;
                historyRevision = -1;
                if (rows >= 0 && selectingLaps) endLapSelection();
                else if (tab == 1 && lapReview == null) build();
                Toast.makeText(this, rows < 0 ? "清理失败，请重试。" : "已清理 " + rows + " 圈",
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void openLapReview(LapTracker.Lap entry) {
        try {
            LapLog log = lapStore.loadLog(entry);
            if (log == null) return;
            pauseReplay();
            replayRate = 1;
            TrackLayout layout = calibratedTrackLayout(entry.track);
            TrackMap supplied = loadSuppliedMap(entry.track);
            TrackMap aligned = supplied == null ? null : alignSuppliedMap(entry.track, supplied);
            TrackPhoto photo = entry.track >= 0 ? TrackPhoto.load(this, entry.track, log, supplied == null) : null;
            historyScroll = scroll.getScrollY();
            reviewedLap = entry;
            comparisonLap = null;
            reviewMode = LapCharts.Mode.DRIVING;
            reviewTrackLayout = layout;
            reviewPhoto = photo;
            referenceMap = supplied;
            alignedTrackMap = aligned;
            fallbackTrackMap = null;
            mapFitRevision++;
            boolean tryFit = supplied != null && aligned == null && layout == null
                    && (photo == null || !showingSavedPhoto(entry.track));
            mapFitStatus = tryFit ? "正在用完整圈匹配底图" : null;
            referenceViewport.reset();
            lapReview = new LapCharts.Review(log, null, 0);
            lapReview.start = log.startPosition(entry.milliseconds / 1000f);
            build();
            updateFullscreenBack();
            if (tryFit) {
                alignMapAtStart(entry, supplied, log, lapReview.start);
            }
        } catch (IOException | android.database.sqlite.SQLiteException error) {
            new AlertDialog.Builder(this).setMessage("无法读取这圈的驾驶日志。")
                    .setPositiveButton("关闭", null).show();
        }
    }

    private void closeLapReview() {
        pauseReplay();
        lapReview = null;
        reviewTrackLayout = null;
        reviewPhoto = null;
        referenceMap = alignedTrackMap = fallbackTrackMap = null;
        mapFitRevision++;
        reviewedLap = comparisonLap = null;
        build();
        ScrollView history = scroll;
        history.post(() -> history.scrollTo(0, historyScroll));
        updateFullscreenBack();
    }

    private void trackLayoutOptions() {
        if (calibratingTrack) return;
        boolean visible = enabled(SHOW_TRACK_LAYOUT);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (reviewTrackLayout != null || reviewPhoto != null || referenceMap != null) {
            labels.add(visible ? "隐藏赛道底图" : "显示赛道底图");
            actions.add(() -> {
                preferences.edit().putBoolean(SHOW_TRACK_LAYOUT, !visible).apply();
                build();
            });
        }
        if (referenceMap != null && !referenceMap.worldCoordinates) {
            labels.add("用完整圈重新自动对齐");
            actions.add(this::retryAutoAlignment);
            labels.add("微调底图");
            actions.add(this::calibrateSuppliedMap);
        }
        if (referenceMap != null && reviewPhoto != null) {
            int track = reviewedLap.track;
            boolean photo = showingSavedPhoto(track);
            labels.add(photo ? "使用内置赛道图" : "使用本机已对齐图");
            actions.add(() -> {
                preferences.edit().putBoolean(MAP_PHOTO_SELECTED + track, !photo)
                        .putBoolean(SHOW_TRACK_LAYOUT, true).apply();
                if (photo && alignedTrackMap == null && reviewTrackLayout == null) retryAutoAlignment();
                else build();
            });
        }
        labels.add("导入俯视图并对齐");
        actions.add(this::pickTrackPhoto);
        if (reviewPhoto != null) {
            labels.add("重新对齐当前俯视图");
            actions.add(() -> alignTrackPhoto(reviewPhoto.image, reviewPhoto.credit));
            if (!reviewPhoto.credit.isEmpty()) {
                labels.add("地图来源");
                actions.add(() -> new AlertDialog.Builder(this).setTitle("地图来源")
                        .setMessage(reviewPhoto.credit + "\n\n灰色轮廓为参考路线，路边的位置以游戏内实测为准。")
                        .setPositiveButton("关闭", null).show());
            }
        }
        labels.add(reviewTrackLayout == null ? "用沿边日志标定宽度" : "重新标定左右边线");
        actions.add(this::beginTrackCalibration);
        new AlertDialog.Builder(this).setTitle("赛道底图")
                .setItems(labels.toArray(new String[0]), (dialog, item) -> actions.get(item).run())
                .setNegativeButton("取消", null).show();
    }

    private TrackMap loadSuppliedMap(int track) {
        if (track < 0) return null;
        TrackMap map = null;
        try {
            map = TrackMap.read(getAssets().open("track-maps/" + track + ".bin"));
        } catch (java.io.FileNotFoundException ignored) {
            // A future layout may only have geographic reference data.
        } catch (IOException error) {
            android.util.Log.w("Pitwall", "Could not read bundled track map", error);
        }
        if (map != null && map.worldCoordinates) return map;
        try {
            return TrackMap.readRealWidths(getAssets().open("real-track-widths/" + track + ".csv"));
        } catch (FileNotFoundException ignored) {
            return map;
        } catch (IOException error) {
            android.util.Log.w("Pitwall", "Could not read reference widths", error);
            return map;
        }
    }

    private TrackLayout calibratedTrackLayout(int track) {
        if (track < 0) return null;
        TrackLayout local = lapStore.loadTrackLayout(track);
        if (local != null) return local;
        if (bundledLayouts == null) {
            try (InputStream source = getAssets().open(TrackLayoutPack.FILE_NAME)) {
                bundledLayouts = TrackLayoutPack.read(source);
            } catch (FileNotFoundException noPack) {
                bundledLayouts = Collections.emptyMap();
            } catch (IOException error) {
                android.util.Log.w("Pitwall", "Invalid bundled track layout pack", error);
                bundledLayouts = Collections.emptyMap();
            }
        }
        return bundledLayouts.get(track);
    }

    private TrackMap alignSuppliedMap(int track, TrackMap map) {
        if (map.worldCoordinates) return map;
        MapAlignment alignment = savedMapAlignment(track, map);
        return alignment == null ? null : map.align(alignment);
    }

    private String mapAlignmentKey(int track, TrackMap map) {
        return (map.realReference() ? REAL_MAP_ALIGNMENT : MAP_ALIGNMENT) + track;
    }

    private MapAlignment savedMapAlignment(int track, TrackMap map) {
        String value = preferences.getString(mapAlignmentKey(track, map), "");
        String[] numbers = value.split(",");
        if (numbers.length != 6) return null;
        try {
            double[] terms = new double[6];
            for (int i = 0; i < terms.length; i++) terms[i] = Double.parseDouble(numbers[i]);
            return new MapAlignment(terms[0], terms[1], terms[2], terms[3], terms[4], terms[5]);
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    private boolean showingSavedPhoto(int track) {
        return preferences.getBoolean(MAP_PHOTO_SELECTED + track, false);
    }

    private void alignMapAtStart(LapTracker.Lap entry, TrackMap map, LapLog log, float[] start) {
        int revision = ++mapFitRevision;
        historyWorker.execute(() -> {
            MapAlignment match = StartMapAlignment.fit(map, log, start);
            TrackMap driven = TrackMap.fromLap(log, start);
            try {
                int checked = 0;
                for (LapTracker.Lap candidate : lapStore.boundaryLaps(entry.track, 5)) {
                    if (match != null || checked >= 4) break;
                    if (candidate.id == entry.id) continue;
                    checked++;
                    LapLog earlier = lapStore.loadLog(candidate);
                    if (earlier == null) continue;
                    float[] timingLine = earlier.startPosition(candidate.milliseconds / 1000f);
                    if (timingLine == null) continue;
                    if (driven == null) driven = TrackMap.fromLap(earlier, timingLine);
                    match = StartMapAlignment.fit(map, earlier, timingLine);
                }
            } catch (IOException | android.database.sqlite.SQLiteException error) {
                android.util.Log.w("Pitwall", "Could not read complete laps for map alignment", error);
            }
            MapAlignment result = match;
            TrackMap aligned = result == null ? null : map.align(result);
            TrackMap fallback = driven;
            handler.post(() -> {
                if (isDestroyed() || isFinishing() || reviewedLap != entry || revision != mapFitRevision
                        || reviewTrackLayout != null || calibratingTrack) return;
                if (result != null) {
                    saveSuppliedAlignment(entry.track, map, result, true);
                    alignedTrackMap = aligned;
                    mapFitStatus = null;
                } else {
                    fallbackTrackMap = fallback;
                    mapFitStatus = fallback == null ? "记录一圈完整计时圈后自动对齐"
                            : "参考底图与实跑路线有偏差";
                }
                if (!expandedReference) rebuildKeepingScroll();
            });
        });
    }

    private void retryAutoAlignment() {
        preferences.edit().putBoolean(SHOW_TRACK_LAYOUT, true).putBoolean(MAP_PHOTO_SELECTED + reviewedLap.track, false).apply();
        mapFitStatus = "正在用完整圈匹配底图";
        rebuildKeepingScroll();
        alignMapAtStart(reviewedLap, referenceMap, lapReview.main, lapReview.start);
    }

    private void saveSuppliedAlignment(int track, TrackMap map, MapAlignment alignment, boolean pinnedStart) {
        preferences.edit().putString(mapAlignmentKey(track, map),
                alignment.xx + "," + alignment.xy + "," + alignment.x0 + ","
                        + alignment.zx + "," + alignment.zy + "," + alignment.z0)
                .putBoolean(MAP_PINNED_START + track, pinnedStart).apply();
    }

    private void calibrateSuppliedMap() {
        pauseReplay();
        int track = reviewedLap.track;
        TrackMap map = referenceMap;
        float[] start = lapReview.start;
        new MapAdjustment(this, map, lapReview.main, start, savedMapAlignment(track, map), borderless, this::retryAutoAlignment, alignment -> {
            mapFitRevision++;
            saveSuppliedAlignment(track, map, alignment, false);
            preferences.edit().putBoolean(SHOW_TRACK_LAYOUT, true).putBoolean(MAP_PHOTO_SELECTED + track, false).apply();
            alignedTrackMap = map.align(alignment);
            mapFitStatus = null;
            rebuildKeepingScroll();
            Toast.makeText(this, "赛道图已对齐", Toast.LENGTH_SHORT).show();
        }).show();
    }

    private void pickTrackPhoto() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(open, OPEN_TRACK_PHOTO);
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(this, "找不到可打开俯视图的文件应用", Toast.LENGTH_SHORT).show();
        }
    }

    private void chooseCarImage() {
        Telemetry frame = state.snapshot(false).frame;
        int car = frame == null || frame.car < 0 ? CarImages.DEFAULT : frame.car;
        carImageOptions(car);
    }

    private void carImageOptions(int car) {
        boolean defaultImage = car == CarImages.DEFAULT;
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add("从手机选择顶视图");
        actions.add(() -> pickCarImage(car));
        if (CarImages.customized(this, car)) {
            labels.add(defaultImage ? "恢复内置默认车图" : "恢复自动切换");
            actions.add(() -> {
                CarImages.remove(this, car);
                rebuildKeepingScroll();
            });
        }
        if (!defaultImage) {
            labels.add("设置默认车图");
            actions.add(() -> carImageOptions(CarImages.DEFAULT));
        }
        labels.add("按车型配置车图");
        actions.add(() -> pickCatalog(false, "查找车型", this::carImageOptions));
        new AlertDialog.Builder(this)
                .setTitle(defaultImage ? "默认车辆顶视图" : catalog.liveCarName(car))
                .setItems(labels.toArray(new String[0]), (dialog, item) -> actions.get(item).run())
                .setNegativeButton("取消", null).show();
    }

    private void pickCatalog(boolean tracks, String title, IntConsumer onPick) {
        LinearLayout panel = vertical();
        panel.setPadding(dp(18), 0, dp(18), 0);
        EditText search = new EditText(this);
        search.setSingleLine();
        search.setHint(tracks ? "输入赛道或布局名称" : "输入品牌或车型");
        search.setTextColor(TEXT);
        search.setHintTextColor(MUTED);
        add(panel, search, -1, 44);
        ListView choices = new ListView(this);
        ArrayAdapter<ForzaCatalog.Entry> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, catalog.entries(tracks));
        choices.setAdapter(adapter);
        add(panel, choices, -1, landscape ? 185 : 300);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(panel)
                .setNegativeButton("取消", null).create();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.getFilter().filter(s.toString().trim());
            }
            @Override public void afterTextChanged(Editable text) { }
        });
        choices.setOnItemClickListener((view, row, index, id) -> {
            ForzaCatalog.Entry entry = adapter.getItem(index);
            if (entry == null) return;
            dialog.dismiss();
            onPick.accept(entry.id);
        });
        choices.setFocusableInTouchMode(true);
        choices.requestFocus();
        dialog.show();
    }

    private void pickCarImage(int car) {
        carPhotoTarget = car;
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(open, OPEN_CAR_PHOTO);
        } catch (android.content.ActivityNotFoundException error) {
            carPhotoTarget = CarImages.DEFAULT;
            Toast.makeText(this, "找不到可选择图片的文件应用", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveCarImage(int car, android.net.Uri uri) {
        historyWorker.execute(() -> {
            String message;
            try {
                CarImages.save(this, car, uri);
                message = "顶视图已保存";
            } catch (IOException | RuntimeException error) {
                android.util.Log.w("Pitwall", "Could not save car image", error);
                message = "无法读取或保存图片";
            }
            String result = message;
            handler.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                rebuildKeepingScroll();
                Toast.makeText(this, result, Toast.LENGTH_SHORT).show();
            });
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == EXPORT_TRACK_LAYOUTS) {
            if (result == RESULT_OK && data != null && data.getData() != null) exportTrackLayouts(data.getData());
            return;
        }
        if (request == OPEN_CAR_PHOTO) {
            int car = carPhotoTarget;
            carPhotoTarget = CarImages.DEFAULT;
            if (result == RESULT_OK && data != null && data.getData() != null) saveCarImage(car, data.getData());
            return;
        }
        if (request != OPEN_TRACK_PHOTO || result != RESULT_OK || data == null || data.getData() == null || lapReview == null) return;
        try {
            alignTrackPhoto(TrackPhoto.readImage(this, data.getData()), "");
        } catch (IOException | SecurityException error) {
            new AlertDialog.Builder(this).setMessage("无法读取俯视图。请选择清晰的 PNG、JPG 或 WebP 图片。")
                    .setPositiveButton("关闭", null).show();
        }
    }

    private void alignTrackPhoto(Bitmap image, String credit) {
        int track = reviewedLap.track;
        LapLog lap = lapReview.main;
        new PhotoCalibration(this, lap, image, catalog.trackName(track), lapReview.start, borderless,
                alignment -> recalibratePhoto(track, image, alignment, credit, lap)).show();
    }

    private void recalibratePhoto(int track, Bitmap image, MapAlignment alignment, String credit, LapLog lap) {
        calibratingTrack = true;
        historyWorker.execute(() -> {
            TrackPhoto saved;
            try {
                TrackPhoto photo = TrackPhoto.fromLap(image, alignment, credit, lap);
                photo.save(this, track);
                saved = photo;
            } catch (IOException error) {
                android.util.Log.w("Pitwall", "Aligned photo could not be saved", error);
                saved = null;
            }
            TrackPhoto result = saved;
            handler.post(() -> {
                calibratingTrack = false;
                if (isDestroyed() || isFinishing()) return;
                if (result != null && reviewedLap != null && reviewedLap.track == track) {
                    mapFitRevision++;
                    reviewPhoto = result;
                    SharedPreferences.Editor setting = preferences.edit().putBoolean(SHOW_TRACK_LAYOUT, true);
                    setting.putBoolean(MAP_PHOTO_SELECTED + track, true);
                    setting.apply();
                    build();
                }
                Toast.makeText(this, result != null ? "赛道轮廓已保存" : "无法保存赛道轮廓", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void beginTrackCalibration() {
        List<LapTracker.Lap> laps;
        try {
            laps = lapStore.boundaryLaps(reviewedLap.track);
        } catch (android.database.sqlite.SQLiteException error) {
            new AlertDialog.Builder(this).setMessage("无法读取这个布局的完整圈速。")
                    .setPositiveButton("关闭", null).show();
            return;
        }
        AlertDialog.Builder guide = new AlertDialog.Builder(this).setTitle("标定赛道边线")
                .setMessage("在练习中用同一布局、同一方向，沿赛道左边和右边各慢速跑一整圈。打开「详细驾驶日志」，尽量让车保持贴近同一侧边线。\n\n两圈的走线会生成赛道底图和参考宽度。")
                .setNegativeButton("取消", null);
        if (laps.size() >= 2) {
            guide.setPositiveButton("选择边线圈", (dialog, button) -> chooseBoundaryLap(laps, null));
        } else {
            guide.setMessage("此布局至少需要两条完整的驾驶日志。请在练习中沿左边线和右边线各跑一整圈，然后回来标定。");
        }
        guide.show();
    }

    private void chooseBoundaryLap(List<LapTracker.Lap> laps, LapTracker.Lap left) {
        List<LapTracker.Lap> choices = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        SimpleDateFormat date = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
        for (LapTracker.Lap candidate : laps) {
            if (left != null && candidate.id == left.id) continue;
            choices.add(candidate);
            labels.add("第 " + candidate.number + " 圈  ·  " + clock(candidate.milliseconds) + "  ·  "
                    + catalog.carName(candidate.car) + "  ·  " + date.format(new Date(candidate.recordedAt)));
        }
        new AlertDialog.Builder(this).setTitle(left == null ? "选择左侧边线圈" : "选择右侧边线圈")
                .setItems(labels.toArray(new String[0]), (dialog, index) -> {
                    if (left == null) chooseBoundaryLap(laps, choices.get(index));
                    else calibrateTrack(left, choices.get(index));
                }).setNegativeButton("取消", null).show();
    }

    private void calibrateTrack(LapTracker.Lap left, LapTracker.Lap right) {
        calibratingTrack = true;
        historyWorker.execute(() -> {
            TrackLayout layout;
            try {
                layout = TrackLayout.calibrate(lapStore.loadLog(left), lapStore.loadLog(right));
                lapStore.saveTrackLayout(left.track, layout);
            } catch (IllegalArgumentException | IOException | android.database.sqlite.SQLiteException error) {
                handler.post(() -> {
                    calibratingTrack = false;
                    if (isDestroyed() || isFinishing() || reviewedLap == null || reviewedLap.track != left.track) return;
                    String message = error instanceof IllegalArgumentException
                            ? "两圈无法对齐成赛道边线。请选择同一布局、同一方向沿左右两侧分别跑完的完整记录。"
                            : "无法保存赛道底图。";
                    new AlertDialog.Builder(this).setMessage(message).setPositiveButton("关闭", null).show();
                });
                return;
            }
            handler.post(() -> {
                calibratingTrack = false;
                if (isDestroyed() || isFinishing()) return;
                preferences.edit().putBoolean(SHOW_TRACK_LAYOUT, true).apply();
                if (reviewedLap != null && reviewedLap.track == left.track) {
                    reviewTrackLayout = layout;
                    build();
                }
                Toast.makeText(this, "赛道底图已保存", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void chooseComparison() {
        try {
            List<LapTracker.Lap> choices = lapStore.comparisons(reviewedLap);
            if (choices.isEmpty()) {
                new AlertDialog.Builder(this).setMessage("同一赛道布局还没有另一条带完整采样的圈速。")
                        .setPositiveButton("关闭", null).show();
                return;
            }
            CharSequence[] items = new CharSequence[choices.size()];
            SimpleDateFormat date = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            for (int i = 0; i < choices.size(); i++) {
                LapTracker.Lap lap = choices.get(i);
                items[i] = clock(lap.milliseconds) + "  ·  " + catalog.carName(lap.car)
                        + "  ·  " + date.format(new Date(lap.recordedAt));
            }
            new AlertDialog.Builder(this).setTitle("选择同一赛道布局的对比圈")
                    .setItems(items, (dialog, i) -> showComparison(choices.get(i)))
                    .setNegativeButton("取消", null).show();
        } catch (android.database.sqlite.SQLiteException error) {
            new AlertDialog.Builder(this).setMessage("无法读取对比圈。")
                    .setPositiveButton("关闭", null).show();
        }
    }

    private void showComparison(LapTracker.Lap entry) {
        try {
            LapLog reference = entry == null ? null : lapStore.loadLog(entry);
            if (entry != null && reference == null) return;
            comparisonLap = entry;
            lapReview = new LapCharts.Review(lapReview, reference);
            if (lapReview.delta == null && reviewMode == LapCharts.Mode.DELTA) {
                reviewMode = LapCharts.Mode.DRIVING;
            }
            build();
        } catch (IOException | android.database.sqlite.SQLiteException error) {
            new AlertDialog.Builder(this).setMessage("无法读取对比圈的驾驶日志。")
                    .setPositiveButton("关闭", null).show();
        }
    }

    private void lapReview() {
        LinearLayout modes = horizontal();
        for (LapCharts.Mode mode : LapCharts.Mode.values()) {
            if (mode == LapCharts.Mode.DELTA && lapReview.delta == null) continue;
            TextView control = button(mode.label, mode == reviewMode, () -> {
                reviewMode = mode;
                build();
            });
            control.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(landscape ? 38 : 44), 1);
            if (modes.getChildCount() > 0) size.setMarginStart(dp(4));
            modes.addView(control, size);
        }
        boolean showReference = enabled(SHOW_TRACK_LAYOUT) && referenceMap != null && alignedTrackMap == null
                && reviewTrackLayout == null && (reviewPhoto == null || !showingSavedPhoto(reviewedLap.track));
        LinearLayout charts;
        if (landscape) {
            charts = landscapeReview(modes, showReference);
        } else {
            portraitReviewOverview(modes);
            if (showReference) referenceMapCard(content, referenceMap, "赛道路线", false, true);
            reviewMapCard(content, false);
            charts = content;
        }
        for (LapCharts.Panel panel : reviewMode.panels) {
            reviewChart(charts, panel, reviewTraces.isEmpty(), false);
        }
        updateReviewReadings(lapReview.index);
    }

    private void portraitReviewOverview(LinearLayout modes) {
        LinearLayout overview = card(content);
        LinearLayout actions = horizontal();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        add(actions, button("返回圈速", false, this::closeLapReview), 90, 44);
        weighted(actions, lapIdentity(), 12);
        overview.addView(actions);

        if (reviewedLap.track >= 0) {
            LinearLayout commands = horizontal();
            weighted(commands, button("赛道底图", false, this::trackLayoutOptions), 0);
            if (reviewedLap.completeLog) weighted(commands, comparisonButton(), 6);
            top(overview, commands, 6);
        }
        addSamplingNote(overview);
        if (comparisonLap != null) {
            LinearLayout compare = horizontal();
            compare.setGravity(Gravity.CENTER_VERTICAL);
            weighted(compare, label(comparisonLabel(), 12, COOL, false), 0);
            add(compare, button("取消对比", false, () -> showComparison(null)), 85, 44);
            overview.addView(compare);
        }
        top(overview, modes, 5);
    }

    private LinearLayout lapIdentity() {
        LinearLayout names = vertical();
        names.addView(label(catalog.trackName(reviewedLap.track), 16, TEXT, true));
        names.addView(label(catalog.carName(reviewedLap.car) + "  ·  " + clock(reviewedLap.milliseconds),
                13, MUTED, false));
        return names;
    }

    private TextView comparisonButton() {
        return button(comparisonLap == null ? "选择对比圈" : "换对比圈", true, this::chooseComparison);
    }

    private void addSamplingNote(LinearLayout parent) {
        if (!reviewedLap.completeLog) {
            top(parent, label("部分采样 · 缺失区段在图上留空", 12, WARM, false), 5);
        }
    }

    private LinearLayout landscapeReview(LinearLayout modes, boolean showReference) {
        LinearLayout layout = horizontal();
        content.addView(layout, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout route = vertical();
        layout.addView(route, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout chartPane = vertical();
        LinearLayout.LayoutParams chartSize = new LinearLayout.LayoutParams(0, -1, 1.15f);
        chartSize.setMarginStart(dp(8));
        layout.addView(chartPane, chartSize);

        LinearLayout actions = horizontal();
        toolbarButton(actions, button("返回圈速", false, this::closeLapReview), 0, true, 38);
        if (reviewedLap.track >= 0) {
            toolbarButton(actions, button("赛道底图", false, this::trackLayoutOptions), 0, true, 38);
            if (reviewedLap.completeLog) toolbarButton(actions, comparisonButton(), 0, true, 38);
        }
        if (comparisonLap != null) {
            toolbarButton(actions, button("取消对比", false, () -> showComparison(null)), 0, true, 38);
        }
        toolbarButton(actions, button(fullscreen ? "退出全屏" : "全屏", false, () -> setFullscreen(!fullscreen)),
                0, true, 38);
        add(chartPane, actions, -1, -2);
        top(chartPane, modes, 4);

        LinearLayout charts = vertical();
        scroll = scrollPane(charts);
        scroll.setContentDescription("圈速数据图");
        chartPane.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout readings = card(charts);
        readings.addView(lapIdentity());
        addSamplingNote(readings);
        if (comparisonLap != null) top(readings, label(comparisonLabel(), 11, COOL, false), 3);
        cursorReading = label("", 12, TEXT, true);
        top(readings, cursorReading, 4);
        reviewMapCard(route, false, readings, showReference);
        return charts;
    }

    private void referenceMapCard(LinearLayout parent, TrackMap track, String title, boolean full, boolean inReview) {
        LapCharts.ReferenceMap map = new LapCharts.ReferenceMap(this, track, referenceViewport);
        String caption = track.realReference() ? "现实参考 · 沿程道路宽度"
                : track.measured() ? "游戏内双侧轨迹" : track.worldCoordinates ? "游戏内路线坐标" : "路线示意";
        if (inReview && mapFitStatus != null) caption += " · " + mapFitStatus;
        LinearLayout panel = referenceMapCard(parent, map, title, caption, full, inReview && !track.worldCoordinates);
        if (track.realReference()) {
            TextView width = label("点路面查看参考宽度", 11, MUTED, false);
            panel.addView(width);
            map.onWidthSelected(value -> set(width, Float.isFinite(value)
                    ? String.format(Locale.ROOT, "现实参考宽度 %.1f m", value) : "请选择靠近赛道路面的位置"));
        }
    }

    private LinearLayout referenceMapCard(LinearLayout parent, LapCharts.ReferenceMap map, String title, String caption,
            boolean full, boolean canAlign) {
        LinearLayout panel = card(parent);
        if (full) fillPanel(panel);
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        weighted(header, label(title, 15, TEXT, true), 0);
        if (full) {
            addZoomControls(header, "赛道路线", "全图", map::zoomBy, map::resetZoom);
        }
        panelExpand(header, "赛道路线", () -> expandedReference = true);
        panel.addView(header);
        panel.addView(label(caption, 11, MUTED, false));
        int height = full ? 135 : landscape ? 104 : 194;
        panel.addView(map, new LinearLayout.LayoutParams(-1, dp(height), full ? 1 : 0));
        if (!full && canAlign) {
            add(panel, button("用完整圈自动对齐", false, this::retryAutoAlignment), -1, 35);
        }
        return panel;
    }

    private void reviewMapCard(LinearLayout parent, boolean full) {
        reviewMapCard(parent, full, null, false);
    }

    private void reviewMapCard(LinearLayout parent, boolean full, LinearLayout chartReadings, boolean showReference) {
        boolean pinned = chartReadings != null;
        LinearLayout mapCard = card(parent);
        if (pinned) {
            LinearLayout.LayoutParams size = (LinearLayout.LayoutParams) mapCard.getLayoutParams();
            size.height = 0;
            size.weight = 1;
            mapCard.setLayoutParams(size);
        } else if (full) fillPanel(mapCard);
        LinearLayout mapLegend = horizontal();
        mapLegend.setGravity(Gravity.CENTER_VERTICAL);
        TrackLayout visibleLayout = enabled(SHOW_TRACK_LAYOUT) ? reviewTrackLayout : null;
        boolean preferSavedPhoto = reviewPhoto != null && showingSavedPhoto(reviewedLap.track);
        TrackMap visibleMap = enabled(SHOW_TRACK_LAYOUT) && visibleLayout == null && !preferSavedPhoto
                ? (alignedTrackMap != null ? alignedTrackMap : fallbackTrackMap) : null;
        TrackPhoto visiblePhoto = enabled(SHOW_TRACK_LAYOUT) && visibleMap == null && (preferSavedPhoto || referenceMap == null)
                ? reviewPhoto : null;
        if (visibleLayout == null && visiblePhoto == null && visibleMap == null) {
            weighted(mapLegend, label("行驶走线", 15, TEXT, true), 0);
        } else {
            LinearLayout mapTitle = vertical();
            mapTitle.addView(label(visibleMap != null && !visibleMap.measured() ? "赛道走线" : "赛道路面", 15, TEXT, true));
            if (visibleLayout != null || (visibleMap != null && visibleMap.measured())) {
                reviewWidth = label("", 11, MUTED, true);
                reviewWidthPrefix = visibleLayout != null ? "标定宽度 "
                        : visibleMap.realReference() ? "现实参考宽度 " : "双侧间距 ";
                mapTitle.addView(reviewWidth);
            } else if (visibleMap != null) {
                boolean anchored = preferences.getBoolean(MAP_PINNED_START + reviewedLap.track, false);
                String source = visibleMap == fallbackTrackMap || referenceMap == visibleMap
                        ? "游戏内路线坐标" : anchored ? "起点对齐 · 参考中心线" : "已微调 · 参考中心线";
                mapTitle.addView(label(source, 11, MUTED, false));
            } else {
                mapTitle.addView(label(visiblePhoto.credit.isEmpty() ? "对齐的示意图" : "现实赛道参考", 11, MUTED, false));
            }
            weighted(mapLegend, mapTitle, 0);
        }
        if (showReference) {
            TextView reference = button(referenceMap.realReference() ? "现实底图" : "示意图", false,
                    () -> expandPanel(() -> expandedReference = true));
            reference.setContentDescription("全屏查看赛道路线示意图");
            add(mapLegend, reference, 58, 34);
            if (mapFitStatus != null) chartReadings.addView(label(mapFitStatus, 11, MUTED, false));
        }
        reviewMap = new LapCharts.Map(this, lapReview, visibleLayout, visiblePhoto == null ? null : visiblePhoto.outline, visibleMap,
                this::seekReview, this::redrawReviewPlots);
        boolean separateTools = !full || !landscape;
        LinearLayout tools = separateTools ? horizontal() : mapLegend;
        tools.setGravity(Gravity.CENTER_VERTICAL);
        if (reviewMap.hasRoute()) {
            addZoomControls(tools, "地图", "全图", reviewMap::zoomBy, () -> {
                pauseReplay();
                lapReview.following = false;
                lapReview.route.reset();
                updateReviewReadings(lapReview.index);
                redrawReviewPlots();
            }, separateTools, pinned ? 34 : 44);
            TextView focus = button("局部", false, reviewMap::focusAtCursor);
            focus.setContentDescription("放大当前路段");
            toolbarButton(tools, focus, 54, separateTools, pinned ? 34 : 44);
        }
        panelExpand(mapLegend, "赛道走线", () -> expandedMap = true);
        add(mapCard, mapLegend, -1, -2);
        if (separateTools && tools.getChildCount() > 0) top(mapCard, tools, pinned ? 3 : 5);
        LinearLayout keys = horizontal();
        boolean comparing = lapReview.reference != null;
        keys.addView(label("给油实线  ", 10, comparing ? COMPARISON_MAIN : ACCENT, true));
        keys.addView(label("滑行虚线  ", 10, MUTED, true));
        keys.addView(label("刹车实线  ", 10, BRAKE, true));
        keys.addView(label("● 滑移", 10, WARM, true));
        mapCard.addView(keys);
        LinearLayout notes = pinned ? chartReadings : mapCard;
        if (comparing) notes.addView(label("青色虚线 · 对比圈", 10, COMPARISON, true));
        if (lapReview.start != null) notes.addView(label("○ 游戏起终点", 10, MUTED, false));
        for (float[] sample : lapReview.main.values) {
            if (LapLog.kerbs(sample) == 0) continue;
            notes.addView(label("浅色标记 · 压路肩", 10, MUTED, false));
            break;
        }

        int mapHeight = pinned ? 0 : full ? 145 : 248;
        mapCard.addView(reviewMap, new LinearLayout.LayoutParams(-1, dp(mapHeight), full || pinned ? 1 : 0));
        if (visiblePhoto != null && !visiblePhoto.credit.isEmpty()) {
            notes.addView(label("© OpenStreetMap contributors", 9, MUTED, false));
        }
        LinearLayout replay = horizontal();
        replay.setGravity(Gravity.CENTER_VERTICAL);
        if (reviewMap.hasRoute() && lapReview.playback.end > lapReview.main.values[0][LapLog.TIME]) {
            replayButton = button("", true, this::toggleReplay);
            replayRateButton = button("", false, this::changeReplayRate);
            add(replay, replayButton, pinned ? 58 : 96, pinned ? 34 : 40);
            LinearLayout.LayoutParams rate = new LinearLayout.LayoutParams(dp(pinned ? 42 : 52), dp(pinned ? 34 : 40));
            rate.leftMargin = dp(6);
            replay.addView(replayRateButton, rate);
            updateReplayButtons();
        }
        if (pinned) {
            weighted(replay, reviewScrubber(), replay.getChildCount() == 0 ? 0 : 4);
            top(mapCard, replay, 3);
        } else {
            if (replay.getChildCount() > 0) top(mapCard, replay, 4);
            reviewCursor(mapCard);
        }
    }

    private void reviewCursor(LinearLayout parent) {
        add(parent, reviewScrubber(), -1, 28);
        cursorReading = label("", 12, TEXT, true);
        parent.addView(cursorReading);
    }

    private SeekBar reviewScrubber() {
        reviewSeek = new SeekBar(this);
        reviewSeek.setMax(lapReview.main.values.length - 1);
        reviewSeek.setContentDescription("圈内采样游标");
        reviewSeek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        reviewSeek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        reviewSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int point, boolean fromUser) {
                if (fromUser) seekReview(point);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        return reviewSeek;
    }

    private void reviewChart(LinearLayout parent, LapCharts.Panel panel, boolean zoom, boolean full) {
        LinearLayout chart = card(parent);
        if (full) fillPanel(chart);
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        weighted(header, label(panel.title, 15, TEXT, true), 0);
        if (zoom) {
            addZoomControls(header, "曲线", "整圈", this::zoomCurves, () -> {
                lapReview.curve.reset();
                redrawReviewPlots();
            });
        }
        panelExpand(header, panel.title, () -> expandedChart = panel);
        chart.addView(header);
        LinearLayout legend = horizontal();
        String[] series = panel.legend.split(" / ");
        boolean comparing = lapReview.aligned != null && reviewMode != LapCharts.Mode.DELTA;
        for (int i = 0; i < series.length; i++) {
            TextView entry = label((i == 0 ? "● " : "  ● ") + series[i], 11, panel.color(i, comparing), true);
            if (!full && panel.channels.length > 1) {
                int channel = i;
                entry.setFocusable(true);
                entry.setOnClickListener(view -> expandPanel(() -> expandedChart = panel.singleSeries(channel, series[channel])));
            }
            legend.addView(entry);
        }
        chart.addView(legend);
        if (comparing) {
            LinearLayout references = horizontal();
            references.addView(label("对比圈虚线  ", 10, MUTED, false));
            for (int i = 0; i < panel.channels.length; i++) {
                references.addView(label((i == 0 ? "●" : "  ●"), 11, panel.referenceColor(i), true));
            }
            chart.addView(references);
        }
        LapCharts.Trace trace = new LapCharts.Trace(this, lapReview, panel, this::seekReview, this::redrawReviewPlots);
        reviewTraces.add(trace);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(landscape ? 102 : 126), full ? 1 : 0);
        size.topMargin = dp(6);
        chart.addView(trace, size);
    }

    private void addZoomControls(LinearLayout row, String target, String resetText,
            DoubleConsumer zoom, Runnable reset) {
        addZoomControls(row, target, resetText, zoom, reset, false, 44);
    }

    private void addZoomControls(LinearLayout row, String target, String resetText,
            DoubleConsumer zoom, Runnable reset, boolean evenlySpaced, int height) {
        TextView out = button("−", false, () -> zoom.accept(.5));
        TextView in = button("+", false, () -> zoom.accept(2));
        TextView restore = button(resetText, false, reset);
        out.setContentDescription("缩小" + target);
        in.setContentDescription("放大" + target);
        restore.setContentDescription("重置" + target + "缩放");
        toolbarButton(row, out, 44, evenlySpaced, height);
        toolbarButton(row, in, 44, evenlySpaced, height);
        toolbarButton(row, restore, 50, evenlySpaced, height);
    }

    private void toolbarButton(LinearLayout row, TextView button, int width, boolean evenlySpaced) {
        toolbarButton(row, button, width, evenlySpaced, 44);
    }

    private void toolbarButton(LinearLayout row, TextView button, int width, boolean evenlySpaced, int height) {
        button.setPadding(dp(3), 0, dp(3), 0);
        button.setMaxLines(2);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                evenlySpaced ? 0 : dp(width), dp(height), evenlySpaced ? 1 : 0);
        if (row.getChildCount() > 0) size.setMarginStart(dp(6));
        row.addView(button, size);
    }

    private void zoomCurves(double factor) {
        float fraction = lapReview.curve.fraction(lapReview.axis[lapReview.index]);
        float anchor = fraction >= 0 && fraction <= 1 ? fraction : .5f;
        lapReview.curve.scale((float) factor, anchor, anchor);
        redrawReviewPlots();
    }

    private String comparisonLabel() {
        String detail = "对比圈 · " + catalog.carName(comparisonLap.car)
                + "  " + clock(comparisonLap.milliseconds);
        return detail + (lapReview.delta == null ? " · 无法按位置对齐曲线" : "");
    }

    private void seekReview(int index) {
        pauseReplay();
        lapReview.playback.seek(lapReview.main.values[index][LapLog.TIME]);
        updateReviewPosition(index);
    }

    private void updateReviewPosition(int index) {
        lapReview.index = index;
        lapReview.curve.reveal(lapReview.axis[index]);
        if (reviewMap != null && !lapReview.following) reviewMap.reveal(index);
        redrawReviewPlots();
        updateReviewReadings(index);
    }

    private void toggleReplay() {
        if (replayPlaying) {
            pauseReplay();
            return;
        }
        LapPlayback playback = lapReview.playback;
        if (!lapReview.following) playback.seek(lapReview.main.values[lapReview.index][LapLog.TIME]);
        if (playback.time >= playback.end) playback.seek(lapReview.main.values[0][LapLog.TIME]);
        lapReview.following = true;
        replayPlaying = true;
        replayStarted = android.os.SystemClock.uptimeMillis();
        replayStartTime = playback.time;
        if (reviewMap != null) reviewMap.followVehicle();
        updateReplayButtons();
        advanceReplay();
    }

    private void advanceReplay() {
        if (!replayPlaying || lapReview == null) return;
        LapPlayback playback = lapReview.playback;
        float seconds = (android.os.SystemClock.uptimeMillis() - replayStarted) * (replayRate / 1000f);
        playback.seek(replayStartTime + seconds);
        updateReviewPosition(playback.index);
        if (playback.time >= playback.end) pauseReplay();
        else handler.postDelayed(replayFrame, 33);
    }

    private void changeReplayRate() {
        if (replayPlaying) {
            replayStartTime = lapReview.playback.time;
            replayStarted = android.os.SystemClock.uptimeMillis();
        }
        replayRate = replayRate == 4 ? 1 : replayRate * 2;
        updateReplayButtons();
    }

    private void pauseReplay() {
        replayPlaying = false;
        handler.removeCallbacks(replayFrame);
        updateReplayButtons();
    }

    private void updateReplayButtons() {
        if (replayButton != null) {
            String action = replayPlaying ? "暂停走线" : "播放走线";
            set(replayButton, replayPlaying ? "暂停" : landscape && !expanded() ? "播放" : action);
            replayButton.setContentDescription(action);
        }
        set(replayRateButton, replayRate + "×");
        if (replayRateButton != null) replayRateButton.setContentDescription("播放速度 " + replayRate + " 倍");
    }

    private void redrawReviewPlots() {
        if (reviewMap != null) reviewMap.invalidate();
        for (LapCharts.Trace trace : reviewTraces) trace.invalidate();
    }

    private void updateReviewReadings(int index) {
        if (reviewSeek != null && reviewSeek.getProgress() != index) reviewSeek.setProgress(index);
        float[] row = lapReview.main.values[index];
        String position = lapReview.distance ? Math.round(lapReview.axis[index]) + " m  ·  " : "";
        float time = lapReview.following ? lapReview.playback.time : row[LapLog.TIME];
        String detail = position + clock(Math.round(time * 1000.0))
                + "  ·  " + decimal(row[LapLog.SPEED], 0) + " km/h";
        if (reviewWidth != null) {
            TrackMap.Section section = reviewMap.sectionAt(row);
            float width = reviewTrackLayout != null
                    ? reviewTrackLayout.widthAt(row[LapLog.X], row[LapLog.Y], row[LapLog.Z])
                    : section == null ? Float.NaN : section.width();
            set(reviewWidth, reviewWidthPrefix + (Float.isFinite(width) ? String.format(Locale.ROOT, "%.1f m", width) : "—"));
        }
        if (reviewMode == LapCharts.Mode.DRIVING || reviewMode == LapCharts.Mode.PEDALS) {
            detail += "\n油门 " + Math.round(row[LapLog.THROTTLE]) + "%  ·  刹车 "
                    + Math.round(row[LapLog.BRAKE]) + "%";
            if (reviewMode == LapCharts.Mode.DRIVING) {
                detail += "  ·  转向 " + Math.round(row[LapLog.STEER]) + "%"
                        + "\n" + decimal(row[LapLog.RPM], 0) + " rpm  ·  "
                        + (row[LapLog.GEAR] < 0 ? "R" : row[LapLog.GEAR] == 0
                            ? "N" : Math.round(row[LapLog.GEAR])) + " 挡";
            }
        } else if (reviewMode == LapCharts.Mode.FORCE) {
            detail += "\n横向 " + signedG(row[LapLog.LATERAL]) + "  ·  纵向 " + signedG(row[LapLog.LONGITUDINAL])
                    + "\n总 G  " + decimal(row[LapLog.TOTAL_G], 2) + " G";
        } else if (reviewMode == LapCharts.Mode.DELTA) {
            detail += "\n时间差 " + String.format(Locale.ROOT, "%+.3f 秒", lapReview.delta[index]);
        } else {
            int offset = reviewMode == LapCharts.Mode.TEMPS ? LapLog.TEMP
                    : reviewMode == LapCharts.Mode.TREAD_LEFT ? LapLog.TREAD : LapLog.SLIP;
            String unit = offset == LapLog.TEMP ? " °C" : offset == LapLog.TREAD ? "%" : "";
            String[] wheels = {"左前", "右前", "左后", "右后"};
            for (int i = 0; i < wheels.length; i++) {
                detail += (i % 2 == 0 ? "\n" : "  ·  ") + wheels[i] + " "
                        + decimal(row[offset + i], offset == LapLog.SLIP ? 2 : 0) + unit;
            }
        }
        set(cursorReading, detail);
    }

    private void settings() {
        LinearLayout connectionColumn = content;
        LinearLayout modulesColumn = content;
        if (landscape) {
            LinearLayout columns = horizontal();
            connectionColumn = column(columns, 1);
            modulesColumn = column(columns, 1.25f);
            content.addView(columns);
        }
        LinearLayout network = card(connectionColumn);
        heading(network, "游戏连接", "UDP");
        ipSetting = number("", 17, ACCENT);
        network.addView(ipSetting);
        top(network, button("接收端口  " + port + "  ·  更改", false, this::editPort), 9, 46);
        message(network, "游戏内进入「设置 → 游戏玩法与 HUD → UDP 比赛遥测」，打开 Data Out。IP 填上方手机地址，端口与这里一致，格式选 Dash（Car Dash）。进赛道后开始发送。");
        message(network, "连接不上时，检查手机与游戏设备是否在同一局域网，以及路由器是否开启访客网络隔离。");
        top(network, button(demo ? "退出演示，接收游戏数据" : "试用演示数据",
                true, () -> setDemo(!demo)), 2, 46);

        LinearLayout appearance = card(connectionColumn);
        heading(appearance, "外观", null);
        top(appearance, button("配色 · " + palette.label + "  ›", false, this::choosePalette), 2, 44);
        addSwitch(appearance, "无边框模式", borderless, checked -> {
            borderless = checked;
            preferences.edit().putBoolean(BORDERLESS, checked).apply();
            rebuildKeepingScroll();
        });

        LinearLayout maps = card(connectionColumn);
        heading(maps, "赛道标定", null);
        top(maps, button("导出赛道标定包", false, this::chooseTrackExportLocation), 2, 44);

        LinearLayout modules = card(modulesColumn);
        heading(modules, "模块开关", null);
        LinearLayout general = modules;
        LinearLayout tireAndTiming = modules;
        if (landscape && widthDp >= 720) {
            LinearLayout groups = horizontal();
            general = column(groups, 1);
            tireAndTiming = column(groups, 1);
            modules.addView(groups);
        }
        option(general, SPEED, "速度与挡位");
        option(general, ENGINE, "转速、动力与油量");
        option(general, SHIFT_LIGHTS, "换挡指示灯");
        option(general, INPUT, "踏板与转向");
        option(general, FORCE, "G 力图");
        option(general, SLIP_GLOW, "滑移边缘黄光");
        option(tireAndTiming, TEMPERATURE, "轮胎温度");
        option(tireAndTiming, WEAR, "轮胎磨损");
        option(tireAndTiming, WORK, "轮胎工作状态");
        option(tireAndTiming, TIMES, "实时圈速");
        option(tireAndTiming, RECORD, "自动保存完成圈");
        option(tireAndTiming, RECORD_DETAILS, "详细驾驶日志");
    }

    private void chooseTrackExportLocation() {
        historyWorker.execute(() -> {
            boolean available;
            try {
                available = lapStore.hasTrackLayouts();
            } catch (android.database.sqlite.SQLiteException error) {
                android.util.Log.w("Pitwall", "Track layout database could not be read", error);
                handler.post(() -> showTrackExportStatus("无法读取手机上的赛道标定。"));
                return;
            }
            boolean hasLayouts = available;
            handler.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (!hasLayouts) {
                    showTrackExportStatus("这台手机还没有保存的双侧赛道标定。");
                    return;
                }
                Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, TrackLayoutPack.FILE_NAME);
                try {
                    startActivityForResult(create, EXPORT_TRACK_LAYOUTS);
                } catch (android.content.ActivityNotFoundException error) {
                    showTrackExportStatus("找不到可保存标定包的文件应用。");
                }
            });
        });
    }

    private void exportTrackLayouts(android.net.Uri uri) {
        historyWorker.execute(() -> {
            String message;
            try {
                Map<Integer, byte[]> layouts = lapStore.exportTrackLayouts();
                try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                    if (output == null) throw new IOException("Export destination unavailable");
                    TrackLayoutPack.write(output, layouts);
                }
                message = "已导出 " + layouts.size() + " 个赛道布局的标定。";
            } catch (IOException | SecurityException | android.database.sqlite.SQLiteException error) {
                android.util.Log.w("Pitwall", "Track layout pack could not be exported", error);
                message = "无法导出标定包。请重试或选择其他保存位置。";
            }
            String result = message;
            handler.post(() -> showTrackExportStatus(result));
        });
    }

    private void showTrackExportStatus(String message) {
        if (!isDestroyed() && !isFinishing()) {
            new AlertDialog.Builder(this).setTitle("赛道标定").setMessage(message).setPositiveButton("关闭", null).show();
        }
    }

    private void option(LinearLayout parent, String key, String name) {
        addSwitch(parent, name, enabled(key), checked -> {
            preferences.edit().putBoolean(key, checked).apply();
            if (RECORD.equals(key)) state.record(checked);
            if (RECORD_DETAILS.equals(key)) state.recordDetails(checked);
        });
    }

    private void choosePalette() {
        Graphics.Palette[] styles = Graphics.Palette.values();
        String[] names = new String[styles.length];
        for (int i = 0; i < styles.length; i++) names[i] = styles[i].label;
        new AlertDialog.Builder(this).setTitle("应用配色")
                .setSingleChoiceItems(names, palette.ordinal(), (dialog, which) -> {
                    palette = styles[which];
                    usePalette(palette);
                    preferences.edit().putString(PALETTE_KEY, palette.name()).apply();
                    dialog.dismiss();
                    getWindow().setStatusBarColor(BACKGROUND);
                    getWindow().setNavigationBarColor(BACKGROUND);
                    rebuildKeepingScroll();
                }).setNegativeButton("取消", null).show();
    }

    private void rebuildKeepingScroll() {
        int position = scroll.getScrollY();
        build();
        ScrollView rebuilt = scroll;
        rebuilt.post(() -> rebuilt.scrollTo(0, position));
    }

    private void addSwitch(LinearLayout parent, String name, boolean selected, java.util.function.Consumer<Boolean> action) {
        Switch control = new Switch(this);
        control.setText(name);
        control.setTextSize(landscape ? 13 : 15);
        control.setTextColor(TEXT);
        control.setMinHeight(dp(48));
        control.setSwitchMinWidth(dp(38));
        int[][] states = {new int[]{android.R.attr.state_checked}, new int[0]};
        control.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, MUTED}));
        int checkedTrack = (ACCENT & 0x00ffffff) | (palette == Graphics.Palette.GRAPHITE ? 0xaa000000 : 0x70000000);
        control.setTrackTintList(new ColorStateList(states, new int[]{checkedTrack, BORDER}));
        control.setChecked(selected);
        control.setOnCheckedChangeListener((view, checked) -> action.accept(checked));
        add(parent, control, -1, -2);
    }

    private void editPort() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setText(Integer.toString(port));
        field.selectAll();
        LinearLayout container = vertical();
        container.setPadding(dp(20), dp(6), dp(20), 0);
        container.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("设置 UDP 接收端口").setView(container)
                .setNegativeButton("取消", null).setPositiveButton("保存", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    int next;
                    try {
                        next = Integer.parseInt(field.getText().toString());
                    } catch (NumberFormatException error) {
                        next = -1;
                    }
                    if (next < 1024 || next > 65535) {
                        field.setError("请输入 1024–65535");
                        return;
                    }
                    port = next;
                    preferences.edit().putInt("port", port).apply();
                    if (!demo) state.listen(port);
                    dialog.dismiss();
                    build();
                }));
        dialog.show();
    }

    private void render(DriveState.Snapshot snapshot) {
        syncSlipGlow();
        Telemetry frame = snapshot.frame;
        boolean hasFrame = frame != null;
        if (shiftLights != null) shiftLights.set(frame);
        if (connection != null) {
            set(connection, "●  " + snapshot.status);
            connection.setTextColor(snapshot.frozen ? WARM : snapshot.connected ? ACCENT : MUTED);
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - ipCheckedAt >= 2000 || lastAddress == null) {
                ipCheckedAt = now;
                lastAddress = localAddresses();
            }
            String address = lastAddress.split("\\n", 2)[0];
            set(destination, demo ? "点此切换" : address + ":" + port);
            set(ipSetting, lastAddress.equals(EMPTY) ? "未找到局域网 IPv4" : lastAddress);
        }
        if (fullscreenStatus != null) {
            fullscreenStatus.setVisibility(demo || snapshot.frozen || !hasFrame
                    ? View.VISIBLE : View.INVISIBLE);
            fullscreenStatus.setTextColor(snapshot.frozen ? WARM : MUTED);
            set(fullscreenStatus, snapshot.status);
        }
        if (waiting != null) waiting.setVisibility(snapshot.connected || hasFrame
                ? View.GONE : View.VISIBLE);

        String trackName = hasFrame ? catalog.liveTrackName(frame.track) : "等待赛道数据";
        String carName = hasFrame ? catalog.liveCarName(frame.car) : "等待车辆数据";
        set(vehicleTrack, trackName);
        set(vehicleName, carName);
        set(speed, hasFrame ? decimal(frame.speed, 0) : EMPTY);
        set(gear, hasFrame ? (frame.gear == 0 ? "R" : frame.gear == 255 ? "N"
                : Integer.toString(frame.gear)) : EMPTY);
        if (rpm != null) {
            set(rpm, readingPrefix(LiveReading.RPM, "转速") + (hasFrame ? decimal(frame.rpm, 0) : EMPTY) + " RPM");
        }
        if (rpmBar != null) {
            float load = hasFrame && frame.maxRpm > 0 ? frame.rpm / frame.maxRpm : 0;
            rpmBar.set(load, load >= .92f ? BRAKE : ACCENT);
        }
        if (power != null) set(power, (hasFrame ? decimal(frame.power, 0) : EMPTY) + " kW");
        if (torque != null) set(torque, (hasFrame ? decimal(frame.torque, 0) : EMPTY) + " N·m");
        if (fuel != null) set(fuel, readingPrefix(LiveReading.FUEL, "油量") + (hasFrame ? percent(frame.fuel) : EMPTY));
        if (carMap != null) {
            CarImages.Source source = carMap.set(frame, enabled(TEMPERATURE));
            set(carImageSource, source.label);
        }
        for (int i = 0; i < wheelViews.length; i++) {
            if (wheelViews[i] != null) wheelViews[i].update(hasFrame ? frame.wheels[i] : null);
        }
        if (plot != null) plot.set(snapshot);
        if (lateral != null) set(lateral, hasFrame ? signedG(frame.lateral) : "— G");
        if (longitudinal != null) set(longitudinal, hasFrame ? signedG(frame.longitudinal) : "— G");
        if (totalG != null) {
            float total = hasFrame ? frame.totalG() : Float.NaN;
            set(totalG, Float.isFinite(total) ? decimal(total, 2) + " G" : "— G");
        }
        if (throttle != null || brake != null) {
            float accel = hasFrame ? frame.throttle / 255f : Float.NaN;
            float decel = hasFrame ? frame.brake / 255f : Float.NaN;
            set(throttle, readingPrefix(LiveReading.THROTTLE, "油门") + percent(accel));
            set(brake, readingPrefix(LiveReading.BRAKE, "制动") + percent(decel));
            if (throttleBar != null) throttleBar.set(accel, ACCENT);
            if (brakeBar != null) brakeBar.set(decel, BRAKE);
        }
        if (steering != null) set(steering, readingPrefix(LiveReading.STEERING, "转向")
                + (hasFrame ? steering(frame.steering) : EMPTY));
        if (current != null) set(current, lapTime(hasFrame ? frame.currentLap : 0));
        if (last != null) set(last, lapTime(hasFrame ? frame.lastLap : 0));
        if (best != null) set(best, lapTime(hasFrame ? frame.bestLap : 0));
        set(lapContext, hasFrame ? trackName + "  ·  " + carName
                + (frame.place > 0 ? "  ·  第 " + frame.place + " 名" : "") : "等待赛道数据");
        renderHistory(snapshot.revision);
    }

    private String readingPrefix(LiveReading metric, String text) {
        return expandedReading == metric ? "" : text + "  ";
    }

    private String localAddresses() {
        ConnectivityManager manager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (manager == null) return EMPTY;
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
            LinkProperties link = manager.getLinkProperties(network);
            if (link == null) continue;
            for (LinkAddress address : link.getLinkAddresses()) {
                if (address.getAddress() instanceof Inet4Address) {
                    result.add(address.getAddress().getHostAddress());
                }
            }
        }
        return result.isEmpty() ? EMPTY : String.join("\n", result);
    }

    private static String steering(int steering) {
        if (steering == 0) return "居中";
        float fraction = steering < 0 ? -steering / 128f : steering / 127f;
        return (steering < 0 ? "左 " : "右 ") + percent(fraction);
    }

    private static String percent(float value) {
        return Float.isFinite(value) ? Math.round(unit(value) * 100) + "%" : EMPTY;
    }

    private static String signedG(float value) {
        return Float.isFinite(value) ? String.format(Locale.ROOT, "%+.2f G", value) : "— G";
    }

    private static String decimal(float value, int precision) {
        if (!Float.isFinite(value)) return EMPTY;
        return String.format(Locale.ROOT, precision == 0 ? "%.0f" : "%.2f", value);
    }

    private static String lapTime(float seconds) {
        return seconds > 0 && Float.isFinite(seconds) ? clock(Math.round(seconds * 1000.0))
                : "—:—.———";
    }

    private static String clock(long ms) {
        return String.format(Locale.ROOT, "%d:%02d.%03d", ms / 60000, ms / 1000 % 60, ms % 1000);
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = vertical();
        int verticalPadding = compactDashboard ? 5 : landscape ? 7 : 12;
        card.setPadding(dp(landscape ? 9 : 13), dp(verticalPadding),
                dp(landscape ? 9 : 13), dp(landscape ? verticalPadding : 13));
        card.setBackground(shape(PANEL, 14, BORDER));
        LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(-1, -2);
        dimensions.bottomMargin = dp(compactDashboard ? 5 : landscape ? 7 : 10);
        parent.addView(card, dimensions);
        return card;
    }

    private void heading(LinearLayout parent, String title, String caption) {
        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, 0, dp(landscape ? 5 : 9));
        weighted(row, label(title, landscape ? 15 : 17, TEXT, true), 0);
        if (caption != null) row.addView(label(caption, 11, MUTED, false));
        parent.addView(row);
    }

    private void liveHeading(LinearLayout parent, String title, LivePanel panel) {
        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        weighted(row, label(title, landscape ? 15 : 17, TEXT, true), 0);
        panelExpand(row, title, () -> expandedLive = panel);
        parent.addView(row);
    }

    private void panelExpand(LinearLayout row, String title, Runnable selection) {
        if (expanded()) return;
        TextView maximize = button("⛶", false, () -> expandPanel(selection));
        maximize.setTextSize(20);
        maximize.setPadding(0, 0, 0, 0);
        maximize.setContentDescription("全屏查看" + title);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(38), dp(compactDashboard ? 27 : 32));
        size.setMarginStart(dp(4));
        row.addView(maximize, size);
    }

    private void liveReading(View view, LiveReading reading) {
        if (expanded()) return;
        view.setFocusable(true);
        view.setOnClickListener(ignored -> expandPanel(() -> expandedReading = reading));
    }

    private LinearLayout grouped(String title, TextView reading, LiveReading metric) {
        LinearLayout cell = vertical();
        cell.setBackground(shape(INSET, 9, BORDER));
        cell.setPadding(dp(7), dp(landscape ? 3 : 6), dp(7), dp(landscape ? 3 : 6));
        cell.addView(label(title, 11, MUTED, false));
        reading.setMaxLines(1);
        reading.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        add(cell, reading, -1, landscape ? 21 : 23);
        liveReading(cell, metric);
        return cell;
    }

    private void message(LinearLayout panel, String text) {
        TextView description = label(text, 13, MUTED, false);
        description.setLineSpacing(dp(2), 1);
        description.setPadding(0, dp(6), 0, dp(9));
        panel.addView(description);
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private TextView number(String text, int size, int color) {
        TextView view = label(text, size, color, true);
        view.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        view.setFontFeatureSettings("tnum");
        return view;
    }

    private TextView button(String text, boolean primary, Runnable action) {
        TextView view = label(text, 13, primary ? (borderless ? ACCENT : BACKGROUND) : TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(8), 0, dp(8), 0);
        view.setMinHeight(dp(44));
        view.setBackground(touch(primary ? ACCENT : INSET));
        view.setOnClickListener(ignored -> action.run());
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
        return view;
    }

    private GradientDrawable shape(int background, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(borderless ? android.graphics.Color.TRANSPARENT : background);
        shape.setCornerRadius(dp(radius));
        if (!borderless && stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private RippleDrawable touch(int color) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(android.graphics.Color.WHITE);
        mask.setCornerRadius(dp(10));
        return new RippleDrawable(ColorStateList.valueOf((ACCENT & 0x00ffffff) | 0x38000000),
                shape(color, 10, color == ACCENT ? 0 : BORDER), mask);
    }

    private int dp(int value) {
        return value < 0 ? value : Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setBaselineAligned(false);
        return layout;
    }

    private void add(ViewGroup parent, View child, int width, int height) {
        parent.addView(child, new LinearLayout.LayoutParams(dp(width), dp(height)));
    }

    private void top(LinearLayout parent, View child, int margin) {
        top(parent, child, margin, -2);
    }

    private void top(LinearLayout parent, View child, int margin, int height) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, dp(height));
        layout.topMargin = dp(margin);
        parent.addView(child, layout);
    }

    private void weighted(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -2, 1);
        layout.leftMargin = dp(margin);
        parent.addView(child, layout);
    }

    private static void set(TextView view, String text) {
        if (view != null && !text.contentEquals(view.getText())) view.setText(text);
    }
}
