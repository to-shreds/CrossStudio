package com.jon.crosswordstudio.uihost;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowManagerGlobal;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import com.jon.crosswordstudio.GridView;
import com.jon.crosswordstudio.MainActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

/**
 * Drives the real {@link MainActivity} on the host JVM and writes PNG snapshots of what it draws,
 * each with a text file of the laid-out view tree.
 *
 * Development tool only. It is compiled and run by tooling/ui_shots.sh under Robolectric with
 * native graphics, and is never packaged into the APK. Nothing here changes app behavior: the
 * activity, its views, its assets and its JavaScript engine (through host Javet) are the real ones.
 *
 * Controls are found by their visible text, their content description or (for an empty text
 * field) their hint, never by position or by a field of the app, so a scenario keeps working when
 * a screen is rearranged and says "control not found: NAME" when a control was renamed. The one
 * exception is a square of the grid, which has no label: tapCell asks GridView where its squares are.
 *
 * Time: Robolectric pauses Android's clock. Every wait in this class advances that clock by the
 * real time that passed, so the engine's worker thread, its budgets and the app's delayed work
 * behave as they do on a device. Waits are therefore real waits.
 */
public final class UiHost implements AutoCloseable {
    /** A condition polled by {@link #waitFor}. */
    public interface Check { boolean ok() throws Exception; }

    /** Thrown when a view, a state or a snapshot is not what the scenario asked for. */
    public static final class Failure extends RuntimeException {
        public Failure(String message) { super(message); }
        public Failure(String message, Throwable cause) { super(message, cause); }
    }

    /** What {@link #measureRows} found. Lengths are in dp. */
    public static final class Rows {
        public int full, partial, total; public float viewportWidth, viewportHeight, minHeight, medianHeight, maxHeight; public String rule = "", first = "";
    }

    /** Group headings a menu item may sit under once the menu collapses its groups. */
    private static final String[] MENU_GROUPS = { "Puzzles", "Construction", "Fill & repair", "Clues & review", "Review & submission", "Import & export", "Settings & help" };

    private final String run;
    private final Device device;
    private final File out;
    private ActivityController<MainActivity> controller;
    private MainActivity activity;
    private final long openedNanos = System.nanoTime();
    private long clockNanos;
    private int toastsReported;
    private int keyboardDp;
    private final List<File> snapshots = new ArrayList<>();
    private final List<String> measureFiles = new ArrayList<>();

    private UiHost(String run, Device device, File out) { this.run = run; this.device = device; this.out = out; }

    /**
     * Applies the device (screen size, density, orientation, font scale, system bars) to the
     * Robolectric environment. Call {@link #pref} and {@link #project} next if the scenario needs
     * stored state, then {@link #launch}.
     */
    public static UiHost open(String run, Device device, File out) {
        RuntimeEnvironment.setQualifiers(device.qualifiers());
        RuntimeEnvironment.setFontScale(device.fontScale);
        systemBars(device.systemBars);
        if (!out.isDirectory() && !out.mkdirs()) throw new Failure("Cannot create " + out);
        return new UiHost(run, device, out);
    }

    public Device device() { return device; }

    // ---------------------------------------------------------------- stored state

    /** The app's SharedPreferences file of that name ("studio" holds the app's settings). */
    public SharedPreferences prefs(String name) {
        return RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** Sets one preference: a String, Boolean, Integer, Long or Float; null removes it. */
    public UiHost pref(String file, String key, Object value) {
        SharedPreferences.Editor edit = prefs(file).edit();
        if (value == null) edit.remove(key);
        else if (value instanceof String) edit.putString(key, (String) value);
        else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) edit.putInt(key, (Integer) value);
        else if (value instanceof Long) edit.putLong(key, (Long) value);
        else if (value instanceof Float) edit.putFloat(key, (Float) value);
        else throw new Failure("pref(): unsupported value type " + value.getClass().getName());
        if (!edit.commit()) throw new Failure("The preference " + file + "/" + key + " could not be written.");
        log("pref " + file + "/" + key + " = " + value);
        return this;
    }

    /**
     * Makes a saved project the current puzzle, as if the app had saved it earlier: the JSON is
     * written where ProjectStore keeps projects and selected as current, and the app's own
     * loading code reads it at launch. The name is a file in tooling/ui_host/projects without
     * ".json". Call before {@link #launch} (or before {@link #relaunch}).
     */
    public UiHost project(String name) {
        File file = new File(System.getProperty("uihost.projects", "tooling/ui_host/projects"), name + ".json");
        try { return projectJson(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)); }
        catch (java.io.IOException error) { throw new Failure("Cannot read the project " + file + ": " + error, error); }
    }

    /** Like {@link #project}, from the JSON text of a Crossword Studio project file. */
    public UiHost projectJson(String json) {
        if (activity != null) throw new Failure("Open the project before launch().");
        try {
            String id = new JSONObject(json).getString("id");
            if (!id.matches("[A-Za-z0-9-]{1,80}")) throw new Failure("The project id is not one the app accepts: " + id);
            File folder = new File(RuntimeEnvironment.getApplication().getFilesDir(), "puzzles");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new Failure("Cannot create " + folder);
            Files.write(new File(folder, id + ".json").toPath(), json.getBytes(StandardCharsets.UTF_8));
            pref("studio", "current", id);
            return this;
        } catch (org.json.JSONException | java.io.IOException error) { throw new Failure("The project could not be stored: " + error, error); }
    }

    // ---------------------------------------------------------------- lifecycle

    /** Creates, starts and resumes MainActivity, attaches its window and lays it out. */
    public UiHost launch() {
        if (activity != null) throw new Failure("The activity is already running.");
        clockNanos = System.nanoTime();
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        activity = controller.get();
        log("launched " + device.describe(activity.getResources().getDisplayMetrics(), activity.getResources().getConfiguration().fontScale));
        return pause(50);
    }

    /** Leaves the app and starts it again, as after closing it: files and preferences stay. */
    public UiHost relaunch() {
        log("relaunch");
        stopActivity();
        keyboardDp = 0;
        return launch();
    }

    public MainActivity activity() { if (activity == null) throw new Failure("Call launch() first."); return activity; }

    // ---------------------------------------------------------------- time

    /** Runs the app for about this many milliseconds of real time. */
    public UiHost pause(long millis) {
        long end = System.nanoTime() + millis * 1000000L;
        while (true) {
            pump();
            if (System.nanoTime() >= end) return this;
            nap();
        }
    }

    /** Polls until the check passes; fails with what was being waited for after the timeout. */
    public UiHost waitFor(String what, long timeoutMillis, Check check) {
        long start = System.nanoTime(), end = start + timeoutMillis * 1000000L;
        while (true) {
            pump();
            boolean ok;
            try { ok = check.ok(); } catch (Exception error) { throw new Failure("Waiting for " + what + " failed: " + error, error); }
            if (ok) { log("waited " + (System.nanoTime() - start) / 1000000L + " ms for " + what); return this; }
            if (System.nanoTime() >= end) throw new Failure("Timed out after " + timeoutMillis + " ms waiting for " + what + ". Visible: " + labels());
            nap();
        }
    }

    /** Waits until a view with exactly this text, content description or hint is on screen. */
    public UiHost waitForText(String label, long timeoutMillis) { return waitFor("\"" + label + "\"", timeoutMillis, () -> has(label)); }

    /**
     * Waits until the fill engine and every other background looper has nothing running, nothing
     * due and nothing arriving for a moment, and the main thread has handled what they posted.
     * With the default settings the engine keeps improving a fill until its allowance ends, so
     * this can take as long as the search allowance (30 s by default) plus a few seconds.
     */
    public UiHost waitForEngine(long timeoutMillis) {
        long start = System.nanoTime(), end = start + timeoutMillis * 1000000L, quietSince = -1;
        while (true) {
            pump();
            long now = System.nanoTime();
            if (backgroundBusy()) quietSince = -1;
            else if (quietSince < 0) quietSince = now;
            else if (now - quietSince >= 400 * 1000000L) { log("engine idle after " + (now - start) / 1000000L + " ms"); return this; }
            if (now >= end) throw new Failure("The engine was still working after " + timeoutMillis + " ms.");
            nap();
        }
    }

    /**
     * Waits until the grid screen shows a checked complete fill. The app enables "Keep word" only
     * while a suggestion is displayed (MainActivity.refreshSelection), so that is the signal.
     */
    public UiHost waitForFill(long timeoutMillis) {
        return waitFor("a complete fill (the \"Keep word\" control enabled)", timeoutMillis, () -> { View keep = findOrNull("Keep word", false); return keep != null && keep.isEnabled(); });
    }

    /** Like {@link #waitForFill}, but a search that finds nothing in time is logged, not a failure. */
    public boolean waitForFillOrGiveUp(long timeoutMillis) {
        try { waitForFill(timeoutMillis); return true; }
        catch (Failure none) { log("no complete fill after " + timeoutMillis + " ms; continuing with the screen as it is"); return false; }
    }

    /**
     * Waits until the screen stops changing: the same windows, views, bounds and texts for a
     * quarter of a second. Gives up quietly after four seconds (a running search keeps updating
     * its status line), so it never fails a scenario by itself.
     */
    public UiHost settle() {
        long start = System.nanoTime(), stableSince = -1; int last = 0;
        while (true) {
            pump();
            long now = System.nanoTime(); int signature = signature();
            if (signature != last) { last = signature; stableSince = now; }
            else if (now - stableSince >= 250 * 1000000L) return this;
            if (now - start >= 4000 * 1000000L) { log("the screen was still changing after 4 s"); return this; }
            nap();
        }
    }

    private void pump() {
        long now = System.nanoTime(), millis = (now - clockNanos) / 1000000L;
        if (millis > 0) { clockNanos += millis * 1000000L; ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(millis)); }
        else ShadowLooper.shadowMainLooper().idle();
        reportToasts();
    }

    /** Moves the app's clock forward by exactly this much and runs what falls due, whatever the wall clock did meanwhile. */
    private void advance(long millis) {
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(millis));
        clockNanos = System.nanoTime();
        reportToasts();
    }

    private static void nap() {
        try { Thread.sleep(2); } catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new Failure("Interrupted."); }
    }

    private static boolean backgroundBusy() {
        for (Looper looper : ShadowLooper.getAllLoopers()) {
            if (looper == Looper.getMainLooper() || !looper.getThread().isAlive()) continue;
            if (!Shadows.shadowOf(looper).isIdle()) return true;
        }
        return !ShadowLooper.shadowMainLooper().isIdle();
    }

    private void reportToasts() {
        // Robolectric records toasts instead of adding a window, so they are not in snapshots.
        while (toastsReported < ShadowToast.shownToastCount()) {
            toastsReported = ShadowToast.shownToastCount();
            log("toast (not drawn in snapshots): " + ShadowToast.getTextOfLatestToast());
        }
    }

    // ---------------------------------------------------------------- windows

    /** One attached window: the activity, a dialog or a popup. */
    private static final class Root {
        final View view; final WindowManager.LayoutParams params; final int index; final int x, y;
        Root(View view, int index) {
            this.view = view; this.index = index; params = (WindowManager.LayoutParams) view.getLayoutParams();
            int[] at = new int[2]; view.getLocationOnScreen(at); x = at[0]; y = at[1];
        }
        boolean touchable() { return (params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0; }
        boolean modal() {
            return (params.flags & (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)) == 0;
        }
    }

    /** Visible windows, bottom first: ordered by window type, then by the order they were added. */
    private static List<Root> roots() {
        List<View> views = WindowManagerGlobal.getInstance().getWindowViews();
        List<Root> roots = new ArrayList<>();
        for (int i = 0; i < views.size(); i++) {
            View view = views.get(i);
            if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
            if (!(view.getLayoutParams() instanceof WindowManager.LayoutParams)) continue;
            roots.add(new Root(view, i));
        }
        Collections.sort(roots, (a, b) -> a.params.type != b.params.type ? Integer.compare(a.params.type, b.params.type) : Integer.compare(a.index, b.index));
        return roots;
    }

    /** Windows a touch can reach, top first: everything down to and including the first modal one. */
    private static List<Root> reachable() {
        List<Root> all = roots(), reachable = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            Root root = all.get(i);
            if (!root.touchable()) continue;
            reachable.add(root);
            if (root.modal()) break;
        }
        return reachable;
    }

    /** How many windows are on screen: 1 is the activity alone, 2 means a dialog or menu is open. */
    public int windows() { pump(); return roots().size(); }

    // ---------------------------------------------------------------- finding views

    /**
     * The first visible view whose text, content description or hint is exactly one of these
     * labels (tried in the order given), searching the topmost window first and never below a
     * modal window, since a dialog hides what is behind it. Give several labels when a control
     * may carry an older or a newer name.
     */
    public View find(String... labels) {
        pump();
        for (String label : labels) { View view = findOrNull(label, false); if (view != null) return view; }
        throw new Failure("control not found: " + String.join(" | ", labels) + ". On screen: " + labels());
    }

    /** Like {@link #find}, for a label that only needs to contain this text. */
    public View findContaining(String part) {
        pump();
        View view = findOrNull(part, true);
        if (view == null) throw new Failure("control not found: any label containing \"" + part + "\". On screen: " + labels());
        return view;
    }

    public boolean has(String label) { return findOrNull(label, false) != null; }

    /** The first visible view of this class in the reachable windows, or a failure. */
    public <T extends View> T first(Class<T> type) {
        for (Root root : reachable()) { T found = firstOf(root.view, type); if (found != null) return found; }
        throw new Failure("control not found: a " + type.getSimpleName() + ". On screen: " + labels());
    }

    /** How many visible views of this class the reachable windows hold (for example text fields). */
    public int count(Class<? extends View> type) {
        pump();
        int total = 0;
        for (Root root : reachable()) total += countOf(root.view, type);
        return total;
    }

    private static int countOf(View view, Class<? extends View> type) {
        if (view.getVisibility() != View.VISIBLE) return 0;
        int total = type.isInstance(view) ? 1 : 0;
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) total += countOf(group.getChildAt(i), type); }
        return total;
    }

    /** Every label a tap could reach now, top window first. Used in failure messages. */
    public List<String> labels() {
        List<String> labels = new ArrayList<>();
        for (Root root : reachable()) collectLabels(root.view, labels);
        return labels;
    }

    private View findOrNull(String label, boolean contains) {
        for (Root root : reachable()) { View found = search(root.view, label, contains); if (found != null) return found; }
        return null;
    }

    private static View search(View view, String label, boolean contains) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (matches(text(view), label, contains) || matches(view.getContentDescription(), label, contains) || matches(hint(view), label, contains)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) { View found = search(group.getChildAt(i), label, contains); if (found != null) return found; }
        }
        return null;
    }

    private static <T extends View> T firstOf(View view, Class<T> type) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) { T found = firstOf(group.getChildAt(i), type); if (found != null) return found; }
        }
        return null;
    }

    private static void collectLabels(View view, List<String> labels) {
        if (view.getVisibility() != View.VISIBLE) return;
        CharSequence text = text(view), description = view.getContentDescription();
        if (text != null && text.length() > 0) labels.add(clip(text.toString()));
        else if (description != null && description.length() > 0) labels.add("[" + clip(description.toString()) + "]");
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) collectLabels(group.getChildAt(i), labels); }
    }

    private static CharSequence text(View view) { return view instanceof TextView ? ((TextView) view).getText() : null; }
    /** The hint counts as a label only while the field is empty, which is when it is what a person sees. */
    private static CharSequence hint(View view) {
        if (!(view instanceof TextView)) return null;
        TextView field = (TextView) view;
        return field.getText().length() == 0 ? field.getHint() : null;
    }
    private static boolean matches(CharSequence actual, String wanted, boolean contains) {
        if (actual == null) return false;
        String value = actual.toString().trim();
        return contains ? value.contains(wanted) : value.equals(wanted);
    }
    private static String clip(String value) { String line = value.replace('\n', ' '); return line.length() > 60 ? line.substring(0, 57) + "..." : line; }

    private int signature() {
        int hash = 17;
        for (Root root : roots()) { hash = hash * 31 + root.x; hash = hash * 31 + root.y; hash = signature(root.view, hash); }
        return hash;
    }

    private static int signature(View view, int hash) {
        if (view.getVisibility() != View.VISIBLE) return hash * 31 + 1;
        hash = hash * 31 + view.getLeft(); hash = hash * 31 + view.getTop(); hash = hash * 31 + view.getWidth(); hash = hash * 31 + view.getHeight();
        hash = hash * 31 + view.getScrollY(); hash = hash * 31 + (view.isEnabled() ? 1 : 0);
        CharSequence text = text(view); if (text != null) hash = hash * 31 + text.toString().hashCode();
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) hash = signature(group.getChildAt(i), hash); }
        return hash;
    }

    // ---------------------------------------------------------------- input

    /** Taps the middle of the control with one of these labels, scrolling it into view first if needed. */
    public UiHost tap(String... labels) { View view = find(labels); log("tap " + describe(view)); return touch(view, .5f, .5f, 60).settle(); }
    public UiHost tap(View view) { return touch(view, .5f, .5f, 60).settle(); }
    /** Taps the control if it is there and reports whether it was. For controls only some versions have. */
    public boolean tapIfPresent(String... labels) {
        pump();
        for (String label : labels) { View view = findOrNull(label, false); if (view != null) { log("tap " + describe(view)); touch(view, .5f, .5f, 60).settle(); return true; } }
        return false;
    }
    /** Taps inside the view: fx and fy run from 0 (left, top) to 1 (right, bottom). */
    public UiHost tapAt(View view, float fx, float fy) { return touch(view, fx, fy, 60).settle(); }
    public UiHost longPress(String... labels) { View view = find(labels); log("long press " + describe(view)); return touch(view, .5f, .5f, ViewConfiguration.getLongPressTimeout() + 200).settle(); }
    public UiHost longPressAt(View view, float fx, float fy) { return touch(view, fx, fy, ViewConfiguration.getLongPressTimeout() + 200).settle(); }

    /**
     * Opens the menu and taps one of its items. If the item is not shown (a menu that keeps its
     * groups collapsed), each group heading is tried until the item appears.
     */
    public UiHost menu(String... item) {
        tap("Menu");
        boolean shown = false; for (String label : item) if (has(label)) shown = true;
        if (!shown) for (String group : MENU_GROUPS) {
            View heading = findOrNull(group, false);
            if (heading == null || !heading.isClickable()) continue;
            tap(heading);
            for (String label : item) if (has(label)) shown = true;
            if (shown) break;
        }
        return tap(item);
    }

    /**
     * Taps one square of the crossword grid, rows and columns from 0. The place comes from the
     * numbers GridView itself uses to read a touch (cell, originX, originY, set while drawing).
     */
    public UiHost tapCell(int row, int column) { log("tap grid row " + row + " column " + column); return cell(row, column, 60); }
    public UiHost longPressCell(int row, int column) { log("long press grid row " + row + " column " + column); return cell(row, column, ViewConfiguration.getLongPressTimeout() + 200); }

    private UiHost cell(int row, int column, long holdMillis) {
        GridView grid = first(GridView.class);
        pump();
        for (Root root : roots()) root.view.updateDisplayListIfDirty();
        float x, y;
        try {
            // The grid works its geometry out while drawing and reads touches with the same three numbers.
            float cell = gridFloat(grid, "cell"), originX = gridFloat(grid, "originX"), originY = gridFloat(grid, "originY");
            if (!(cell > 0)) throw new Failure("The grid has not been drawn, so its squares cannot be found.");
            x = originX + (column + .5f) * cell; y = originY + (row + .5f) * cell;
        } catch (ReflectiveOperationException renamed) {
            // A grid without those fields: the 1.0 arithmetic for an unzoomed grid.
            int n = gridSize(grid);
            float side = Math.min(grid.getWidth() - 16, grid.getHeight() - 16), cell = side / n;
            x = (grid.getWidth() - side) / 2 + (column + .5f) * cell; y = (grid.getHeight() - side) / 2 + (row + .5f) * cell;
        }
        if (x < 0 || y < 0 || x >= grid.getWidth() || y >= grid.getHeight()) throw new Failure("Square row " + row + " column " + column + " is not on screen: the grid shows another part of the puzzle.");
        return touch(grid, x / grid.getWidth(), y / grid.getHeight(), holdMillis).settle();
    }

    private static float gridFloat(GridView grid, String name) throws ReflectiveOperationException {
        Field field = GridView.class.getDeclaredField(name); field.setAccessible(true);
        return field.getFloat(grid);
    }

    private static int gridSize(GridView grid) {
        try {
            Field puzzle = GridView.class.getDeclaredField("puzzle"); puzzle.setAccessible(true);
            Object value = puzzle.get(grid);
            return value.getClass().getField("size").getInt(value);
        } catch (ReflectiveOperationException | RuntimeException error) { throw new Failure("Cannot read the grid size (GridView.puzzle.size): " + error, error); }
    }

    private UiHost touch(View view, float fx, float fy, long holdMillis) {
        pump();
        Rect visible = new Rect();
        if (!view.isShown()) throw new Failure("The control is not shown: " + describe(view));
        int px = Math.round(view.getWidth() * fx), py = Math.round(view.getHeight() * fy);
        if (!view.getGlobalVisibleRect(visible) || !containsPoint(view, visible, px, py)) {
            view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
            pause(120);
            if (!view.getGlobalVisibleRect(visible) || !containsPoint(view, visible, px, py)) throw new Failure("The control cannot be scrolled into view: " + describe(view));
        }
        if (!view.isEnabled()) log("note: " + describe(view) + " is disabled; the tap will do nothing");
        // The app computes hit areas while drawing, as on a device where a frame precedes a touch.
        for (Root root : roots()) root.view.updateDisplayListIfDirty();
        View rootView = view.getRootView();
        int[] at = new int[2]; view.getLocationInWindow(at);
        float x = at[0] + px, y = at[1] + py;
        // The press lasts exactly holdMillis on the app's clock, however long the host took to draw:
        // on a busy machine a tap timed by the wall clock can turn into a long press.
        pump();
        long down = SystemClock.uptimeMillis();
        dispatch(rootView, MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0));
        advance(holdMillis);
        dispatch(rootView, MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0));
        return pause(120);
    }

    private static boolean containsPoint(View view, Rect visibleInWindow, int px, int py) {
        int[] at = new int[2]; view.getLocationInWindow(at);
        return visibleInWindow.contains(at[0] + px, at[1] + py);
    }

    private static void dispatch(View root, MotionEvent event) {
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try { root.dispatchTouchEvent(event); } finally { event.recycle(); }
    }

    /**
     * Types on a hardware keyboard into the focused window: letters and digits, with '\b' for
     * Delete, '\t' for Tab and '\n' for Enter. On the grid screen the activity handles the keys.
     */
    public UiHost type(String keys) {
        log("type \"" + keys.replace("\n", "\\n").replace("\t", "\\t").replace("\b", "\\b") + "\"");
        for (int i = 0; i < keys.length(); i++) {
            char c = keys.charAt(i); int code;
            if (c >= 'a' && c <= 'z') code = KeyEvent.KEYCODE_A + (c - 'a');
            else if (c >= 'A' && c <= 'Z') code = KeyEvent.KEYCODE_A + (c - 'A');
            else if (c >= '0' && c <= '9') code = KeyEvent.KEYCODE_0 + (c - '0');
            else if (c == ' ') code = KeyEvent.KEYCODE_SPACE;
            else if (c == '.') code = KeyEvent.KEYCODE_PERIOD;
            else if (c == '\b') code = KeyEvent.KEYCODE_DEL;
            else if (c == '\t') code = KeyEvent.KEYCODE_TAB;
            else if (c == '\n') code = KeyEvent.KEYCODE_ENTER;
            else throw new Failure("type() has no key for '" + c + "'. Use enterText for free text.");
            View target = focusedRoot();
            long now = SystemClock.uptimeMillis();
            target.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
            target.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
            pause(30);
        }
        return pause(100);
    }

    /** Replaces the text of a text field: the one with this label (content description or hint), or the first one on screen for null. */
    public UiHost enterText(String label, String text) {
        View found = label == null ? first(EditText.class) : find(label);
        if (!(found instanceof EditText)) throw new Failure("Not a text field: " + describe(found));
        EditText field = (EditText) found;
        log("enter text \"" + clip(text) + "\" in " + describe(field));
        field.requestFocus(); field.setText(text); field.setSelection(field.getText().length());
        return pause(100).settle();
    }

    /**
     * Gives a text field the input focus, as tapping into it does, without the cursor handle and
     * the text menu a touch brings up. Do this before {@link #keyboard}: a screen that scrolls
     * keeps the focused field in view when the keyboard takes its space, as on a phone.
     */
    public UiHost focus(View view) {
        log("focus " + describe(view));
        if (!view.requestFocus()) throw new Failure("The control does not take the focus: " + describe(view));
        return pause(100).settle();
    }
    public UiHost focus(String... labels) { return focus(find(labels)); }

    /** The system Back action: closes the top dialog, or asks the activity to go back. */
    public UiHost back() {
        log("back");
        View top = focusedRoot();
        for (Dialog dialog : ShadowDialog.getShownDialogs()) {
            if (dialog.isShowing() && dialog.getWindow() != null && dialog.getWindow().getDecorView() == top) { dialog.onBackPressed(); return pause(150).settle(); }
        }
        activity().onBackPressed();
        return pause(150).settle();
    }

    private static View focusedRoot() {
        List<Root> roots = roots();
        for (int i = roots.size() - 1; i >= 0; i--) {
            if ((roots.get(i).params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0) return roots.get(i).view;
        }
        throw new Failure("No focusable window.");
    }

    /**
     * Simulates the soft keyboard: the activity window is told that the bottom of the screen is
     * covered by this many dp (measured from the bottom edge, as the system reports it), and the
     * app lays itself out again as it does for android:windowSoftInputMode="adjustResize".
     * The keyboard itself is not drawn; snapshots show a labeled gray area in its place.
     * 0 removes it.
     */
    public UiHost keyboard(int heightDp) {
        log(heightDp > 0 ? "soft keyboard inset " + heightDp + " dp" : "soft keyboard hidden");
        keyboardDp = Math.max(0, heightDp);
        applyKeyboard(true);
        return pause(100).settle();
    }

    /**
     * Sends the window insets a device sends while the keyboard is up. Robolectric has no input
     * method window, so the inset is delivered to the view tree directly; the framework may send
     * its own insets again after the content view changes, so this is repeated before every
     * snapshot and measurement.
     */
    private void applyKeyboard(boolean always) {
        if (activity == null || keyboardDp == 0 && !always) return;
        View decor = activity.getWindow().getDecorView();
        if (keyboardDp == 0) { decor.requestApplyInsets(); return; }
        WindowInsets current = decor.getRootWindowInsets();
        if (current == null) throw new Failure("The window has no insets yet; call keyboard() after launch().");
        Insets bars = current.getInsets(WindowInsets.Type.navigationBars());
        int bottom = Math.max(bars.bottom, Math.round(keyboardDp * decor.getResources().getDisplayMetrics().density));
        // Views that use fitsSystemWindows (every screen of this app) read the compatibility
        // "system window insets". On a device with adjustResize those include the keyboard; for
        // insets built here they are the bar insets, so the keyboard height goes in as the bottom bar.
        WindowInsets withKeyboard = new WindowInsets.Builder(current)
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(bars.left, bars.top, bars.right, bottom))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, bottom)).setVisible(WindowInsets.Type.ime(), true).build();
        decor.dispatchApplyWindowInsets(withKeyboard);
        decor.requestLayout();
        pump();
    }

    // ---------------------------------------------------------------- snapshots

    /**
     * Writes &lt;name&gt;.png in the output folder: every visible window composed as the display
     * would show it, with the dimming a dialog asks for. Also writes &lt;name&gt;.txt, the laid-out
     * view tree (class, bounds in dp, text, content description, visibility) with a list of
     * texts that are cut off and controls without a label, for checks that do not need pixels.
     */
    public File snapshot(String name) {
        File png = write(name, "SNAPSHOT");
        snapshots.add(png);
        return png;
    }

    /**
     * Snapshots a long screen page by page: &lt;name&gt;-1.png, then it scrolls the screen's
     * scrolling view down by most of its height for &lt;name&gt;-2.png, and so on to the end or
     * to maxPages. A screen that does not scroll gives just &lt;name&gt;-1.png.
     */
    public List<File> snapshotPages(String name, int maxPages) {
        List<File> pages = new ArrayList<>();
        pages.add(snapshot(name + "-1"));
        View scroller = scroller();
        for (int page = 2; scroller != null && scroller.canScrollVertically(1); page++) {
            if (page > maxPages) { log("stopped after " + maxPages + " pages; the screen continues"); break; }
            int step = Math.round(scroller.getHeight() * .85f);
            if (scroller instanceof AbsListView) ((AbsListView) scroller).scrollListBy(step); else scroller.scrollBy(0, step);
            pause(150);
            pages.add(snapshot(name + "-" + page));
        }
        return pages;
    }

    /** Scrolls the view with this label into view inside whatever scrolls it. */
    public UiHost scrollTo(String... labels) {
        View view = find(labels);
        log("scroll to " + describe(view));
        view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
        return pause(150);
    }

    /** Called when a scenario fails: keeps a picture of the screen it failed on, if one can be drawn. */
    void failureSnapshot(String name) {
        try { if (activity != null) write(name + "-FAILED", "FAILURE SNAPSHOT"); }
        catch (Throwable error) { log("no failure snapshot: " + error); }
    }

    /** The largest view that scrolls vertically (a ScrollView or a list) in the reachable windows. */
    private View scroller() {
        View best = null;
        for (Root root : reachable()) { best = largerScroller(root.view, best); if (best != null) break; }
        return best;
    }

    private static View largerScroller(View view, View best) {
        if (view.getVisibility() != View.VISIBLE) return best;
        if ((view instanceof ScrollView || view instanceof AbsListView) && (best == null || (long) view.getWidth() * view.getHeight() > (long) best.getWidth() * best.getHeight())) best = view;
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) best = largerScroller(group.getChildAt(i), best); }
        return best;
    }

    private File write(String plainName, String kind) {
        pump();
        applyKeyboard(false);
        if (!plainName.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) throw new Failure("Snapshot names use letters, digits, dot, dash and underscore: " + plainName);
        // Every device but the default phone is part of the file name: grid-15--narrow-bigfont.png.
        String name = fileName(plainName);
        DisplayMetrics metrics = activity().getResources().getDisplayMetrics();
        float density = metrics.density;
        Bitmap screen = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen); canvas.drawColor(Color.BLACK);
        StringBuilder tree = new StringBuilder();
        tree.append("snapshot ").append(name).append("\ndevice ").append(device.describe(metrics, activity().getResources().getConfiguration().fontScale)).append('\n');
        tree.append("source ").append(System.getProperty("uihost.source", "unknown")).append('\n');
        if (keyboardDp > 0) tree.append("soft keyboard simulated: bottom ").append(keyboardDp).append(" dp covered\n");
        tree.append("bounds are x,y width x height in dp from the top left of the screen\n");
        List<Root> roots = roots();
        if (roots.isEmpty()) throw new Failure("No visible window to snapshot.");
        String renderer = null; List<String> findings = new ArrayList<>();
        for (Root root : roots) {
            if ((root.params.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) canvas.drawColor(Color.argb(Math.round(root.params.dimAmount * 255), 0, 0, 0));
            Bitmap window = Bitmap.createBitmap(root.view.getWidth(), root.view.getHeight(), Bitmap.Config.ARGB_8888);
            String used = Renderer.draw(root.view, window);
            renderer = renderer == null || renderer.equals(used) ? used : "mixed";
            canvas.drawBitmap(window, root.x, root.y, null); window.recycle();
            tree.append("\nwindow ").append(windowKind(root.params.type)).append(" [").append(dp(root.x, density)).append(',').append(dp(root.y, density)).append(' ')
                .append(dp(root.view.getWidth(), density)).append('x').append(dp(root.view.getHeight(), density)).append("] title \"").append(root.params.getTitle()).append("\"\n");
            dump(root.view, 1, density, tree, findings);
        }
        if (keyboardDp > 0) drawKeyboard(canvas, metrics);
        tree.append("\nchecks: ").append(findings.isEmpty() ? "nothing cut off, every clickable control has a label" : findings.size() + " to look at").append('\n');
        for (String finding : findings) tree.append("  ").append(finding).append('\n');
        File png = new File(out, name + ".png"), text = new File(out, name + ".txt");
        try (FileOutputStream stream = new FileOutputStream(png)) {
            if (!screen.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new Failure("PNG encoding failed for " + png);
        } catch (java.io.IOException error) { throw new Failure("Cannot write " + png + ": " + error, error); }
        writeText(text, tree.toString());
        int blank = blankShare(screen);
        System.out.println(kind + " " + png.getPath() + "  " + screen.getWidth() + "x" + screen.getHeight() + " px  " + png.length() + " bytes  " + roots.size()
            + (roots.size() == 1 ? " window  " : " windows  ") + renderer + " rendering  " + findings.size() + " check finding" + (findings.size() == 1 ? "" : "s"));
        screen.recycle();
        if (blank >= 995) throw new Failure("Snapshot " + name + " is a single flat color; nothing was drawn.");
        return png;
    }

    private String fileName(String plainName) { return plainName + (device.isDefault() ? "" : "--" + device.name.replace('+', '-')); }

    private static void writeText(File file, String text) {
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) { writer.write(text); }
        catch (java.io.IOException error) { throw new Failure("Cannot write " + file + ": " + error, error); }
    }

    private void drawKeyboard(Canvas canvas, DisplayMetrics metrics) {
        int top = metrics.heightPixels - Math.round(keyboardDp * metrics.density);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.rgb(96, 104, 110)); canvas.drawRect(0, top, metrics.widthPixels, metrics.heightPixels, paint);
        paint.setColor(Color.WHITE); paint.setTextSize(14 * metrics.density); paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("soft keyboard area (simulated, " + keyboardDp + " dp)", metrics.widthPixels / 2f, top + (metrics.heightPixels - top) / 2f, paint);
    }

    public List<File> snapshots() { return snapshots; }

    /** Per mille of sampled pixels equal to the first pixel: a cheap check that something was drawn. */
    private static int blankShare(Bitmap bitmap) {
        int first = bitmap.getPixel(0, 0), same = 0, total = 0;
        for (int y = 0; y < bitmap.getHeight(); y += 7) for (int x = 0; x < bitmap.getWidth(); x += 7) { total++; if (bitmap.getPixel(x, y) == first) same++; }
        return total == 0 ? 1000 : same * 1000 / total;
    }

    private static String windowKind(int type) {
        if (type == WindowManager.LayoutParams.TYPE_BASE_APPLICATION || type == WindowManager.LayoutParams.TYPE_APPLICATION) return "activity or dialog (type " + type + ")";
        if (type >= WindowManager.LayoutParams.FIRST_SUB_WINDOW && type <= WindowManager.LayoutParams.LAST_SUB_WINDOW) return "popup (type " + type + ")";
        return "type " + type;
    }

    /** A length in dp, with one decimal only when it is not a whole number. */
    private static String dp(float px, float density) {
        float value = px / density;
        return Math.abs(value - Math.round(value)) < .05f ? Integer.toString(Math.round(value)) : String.format(Locale.ROOT, "%.1f", value);
    }

    private static void dump(View view, int depth, float density, StringBuilder tree, List<String> findings) {
        int[] at = new int[2]; view.getLocationOnScreen(at);
        for (int i = 0; i < depth; i++) tree.append("  ");
        String type = view.getClass().getSimpleName().isEmpty() ? view.getClass().getName() : view.getClass().getSimpleName();
        tree.append(type);
        if (view.getVisibility() != View.VISIBLE) {
            // A hidden view takes no part in the picture; one line records that it exists.
            tree.append(view.getVisibility() == View.GONE ? " GONE" : " INVISIBLE");
            CharSequence hiddenText = text(view), hiddenDescription = view.getContentDescription();
            if (hiddenText != null && hiddenText.length() > 0) tree.append(" text=\"").append(clip(hiddenText.toString())).append('"');
            if (hiddenDescription != null && hiddenDescription.length() > 0) tree.append(" desc=\"").append(clip(hiddenDescription.toString())).append('"');
            tree.append('\n');
            return;
        }
        String bounds = "[" + dp(at[0], density) + "," + dp(at[1], density) + " " + dp(view.getWidth(), density) + "x" + dp(view.getHeight(), density) + "]";
        tree.append(' ').append(bounds);
        CharSequence text = text(view), description = view.getContentDescription(), hint = hint(view);
        if (text != null && text.length() > 0) tree.append(" text=\"").append(text.toString().replace("\n", "\\n")).append('"');
        if (hint != null && hint.length() > 0) tree.append(" hint=\"").append(hint.toString().replace("\n", "\\n")).append('"');
        if (description != null && description.length() > 0) tree.append(" desc=\"").append(description.toString().replace("\n", "\\n")).append('"');
        String shown = text != null && text.length() > 0 ? "\"" + clip(text.toString()) + "\"" : description != null && description.length() > 0 ? "[" + clip(description.toString()) + "]" : "(no label)";
        if (view instanceof TextView) {
            TextView label = (TextView) view;
            tree.append(" textSp=").append(dp(label.getTextSize() / label.getResources().getConfiguration().fontScale, density));
            android.text.Layout layout = label.getLayout();
            if (layout != null) {
                tree.append(" lines=").append(layout.getLineCount());
                boolean cut = false; for (int i = 0; i < layout.getLineCount(); i++) if (layout.getEllipsisCount(i) > 0) cut = true;
                if (cut) { tree.append(" ELLIPSIZED"); findings.add("ELLIPSIZED " + type + " " + shown + " " + bounds); }
                if (layout.getHeight() > label.getHeight() - label.getCompoundPaddingTop() - label.getCompoundPaddingBottom() + 1 && !(label instanceof EditText) && label.getScrollY() == 0 && !label.canScrollVertically(1)) {
                    tree.append(" CLIPPED"); findings.add("CLIPPED (text taller than its view) " + type + " " + shown + " " + bounds);
                }
                // A label on one line that is wider than the room inside its view is cut at the edge
                // without an ellipsis (a text field is left out: its text scrolls with the cursor).
                float widest = 0; for (int i = 0; i < layout.getLineCount(); i++) widest = Math.max(widest, layout.getLineMax(i));  // without the space a wrapped line ends in
                int room = label.getWidth() - label.getCompoundPaddingLeft() - label.getCompoundPaddingRight();
                if (!cut && !(label instanceof EditText) && widest > room + 1) {
                    tree.append(" CUT-OFF"); findings.add("CUT OFF (text " + dp(widest, density) + " dp wide, room " + dp(room, density) + " dp) " + type + " " + shown + " " + bounds);
                }
            }
        }
        if (!view.isEnabled()) tree.append(" disabled");
        if (view.isClickable()) tree.append(" clickable");
        if (view.isLongClickable()) tree.append(" long-clickable");
        if (view.isFocused()) tree.append(" focused");
        if (view.getAlpha() < 1f) tree.append(" alpha=").append(view.getAlpha());
        if (view.isClickable() && !(view instanceof ViewGroup) && (text == null || text.length() == 0) && (description == null || description.length() == 0) && (hint == null || hint.length() == 0)) {
            tree.append(" NO-LABEL"); findings.add("NO LABEL (clickable, no text or content description) " + type + " " + bounds);
        }
        tree.append('\n');
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) dump(group.getChildAt(i), depth + 1, density, tree, findings); }
    }

    private static String describe(View view) {
        CharSequence text = text(view), description = view.getContentDescription(), hint = hint(view);
        return view.getClass().getSimpleName() + (text != null && text.length() > 0 ? " \"" + clip(text.toString()) + "\"" : description != null && description.length() > 0 ? " [" + clip(description.toString()) + "]"
            : hint != null && hint.length() > 0 ? " (hint " + clip(hint.toString()) + ")" : "");
    }

    // ---------------------------------------------------------------- measuring a list

    /**
     * Counts the rows of the screen's list that are completely visible, from the laid-out view
     * tree. The list is the largest vertically scrolling view; it is scrolled to its top first.
     * A row is a child of the list's content that holds a text field (so headings are not
     * counted); if no child holds one, every child that is a group counts; failing that, every
     * child. With a simulated keyboard the area it covers never counts as visible. The result is
     * printed as a MEASURE line and appended to &lt;name&gt;.measure.txt in the output folder.
     */
    public Rows measureRows(String name, String note) {
        pump();
        applyKeyboard(false);
        View list = scroller();
        if (list == null) throw new Failure("control not found: a scrolling list to measure. On screen: " + labels());
        if (list instanceof AbsListView) ((AbsListView) list).setSelection(0); else list.scrollTo(0, 0);
        pause(150);
        applyKeyboard(false);
        ViewGroup content = list instanceof ScrollView && ((ScrollView) list).getChildCount() > 0 && ((ScrollView) list).getChildAt(0) instanceof ViewGroup
            ? (ViewGroup) ((ScrollView) list).getChildAt(0) : (ViewGroup) list;
        List<View> rows = new ArrayList<>(); Rows result = new Rows();
        for (int i = 0; i < content.getChildCount(); i++) { View child = content.getChildAt(i); if (child.getVisibility() == View.VISIBLE && firstOf(child, EditText.class) != null) rows.add(child); }
        result.rule = "children of the list that hold a text field";
        if (rows.isEmpty()) {
            for (int i = 0; i < content.getChildCount(); i++) { View child = content.getChildAt(i); if (child.getVisibility() == View.VISIBLE && child instanceof ViewGroup) rows.add(child); }
            result.rule = "children of the list that are groups (none holds a text field)";
        }
        if (rows.isEmpty()) {
            for (int i = 0; i < content.getChildCount(); i++) { View child = content.getChildAt(i); if (child.getVisibility() == View.VISIBLE) rows.add(child); }
            result.rule = "every child of the list";
        }
        DisplayMetrics metrics = activity().getResources().getDisplayMetrics(); float density = metrics.density;
        int[] at = new int[2]; list.getLocationOnScreen(at);
        int top = at[1] + list.getPaddingTop(), bottom = at[1] + list.getHeight() - list.getPaddingBottom();
        if (keyboardDp > 0) bottom = Math.min(bottom, metrics.heightPixels - Math.round(keyboardDp * density));
        List<Float> heights = new ArrayList<>();
        for (View row : rows) {
            row.getLocationOnScreen(at);
            int rowTop = at[1], rowBottom = at[1] + row.getHeight();
            heights.add(row.getHeight() / density);
            if (rowTop >= top && rowBottom <= bottom) { if (result.full == 0) result.first = clip(firstLabel(row)); result.full++; }
            else if (rowBottom > top && rowTop < bottom) result.partial++;
        }
        Collections.sort(heights);
        result.total = rows.size(); result.viewportWidth = list.getWidth() / density; result.viewportHeight = Math.max(0, bottom - top) / density;
        if (!heights.isEmpty()) { result.minHeight = heights.get(0); result.maxHeight = heights.get(heights.size() - 1); result.medianHeight = heights.get(heights.size() / 2); }
        String line = String.format(Locale.ROOT, "MEASURE %s [%s] device %s, keyboard %d dp: %d rows fully visible (%d more partly) of %d; list viewport %.1f x %.1f dp; row height dp min %.1f median %.1f max %.1f; first row %s; rows are %s",
            name, note, device.name, keyboardDp, result.full, result.partial, result.total, result.viewportWidth, result.viewportHeight, result.minHeight, result.medianHeight, result.maxHeight, result.first, result.rule);
        System.out.println(line);
        // One file per name and run: the first measurement of a run replaces an older file.
        String file = fileName(name) + ".measure.txt"; boolean first = !measureFiles.contains(file);
        if (first) measureFiles.add(file);
        try {
            Files.write(new File(out, file).toPath(), first ? Arrays.asList("source " + System.getProperty("uihost.source", "unknown"), line) : Arrays.asList(line), StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE, first ? java.nio.file.StandardOpenOption.TRUNCATE_EXISTING : java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException error) { throw new Failure("Cannot write the measurement: " + error, error); }
        return result;
    }

    private static String firstLabel(View view) {
        List<String> labels = new ArrayList<>(); collectLabels(view, labels);
        return labels.isEmpty() ? "(no label)" : "\"" + labels.get(0) + "\"";
    }

    // ---------------------------------------------------------------- shutdown

    /** Pauses, stops and destroys the activity, then waits for its engine thread to finish. */
    @Override public void close() { stopActivity(); }

    private void stopActivity() {
        if (controller == null) return;
        try {
            pump();
            controller.pause().stop().destroy();
            // onDestroy asks the engine thread to close its V8 runtime and quit; give it time to.
            long end = System.nanoTime() + 10000L * 1000000L;
            do { pump(); nap(); } while (System.nanoTime() < end && backgroundBusy());
            if (backgroundBusy()) log("background work was still running 10 s after the activity was destroyed");
        } finally { controller = null; activity = null; keyboardDp = 0; }
    }

    void log(String message) {
        System.out.println(String.format(Locale.ROOT, "  [%s %5.1fs] %s", run, (System.nanoTime() - openedNanos) / 1e9, message));
    }

    private static void systemBars(boolean shown) {
        // Robolectric keeps its system bar model package-private for now, so it is reached by name.
        try {
            Class<?> ui = Class.forName("org.robolectric.shadows.SystemUi");
            Method forDisplay = ui.getDeclaredMethod("systemUiForDefaultDisplay"); forDisplay.setAccessible(true);
            Object systemUi = forDisplay.invoke(null);
            Field status = ui.getDeclaredField(shown ? "STANDARD_STATUS_BAR" : "NO_STATUS_BAR"); status.setAccessible(true);
            Field navigation = ui.getDeclaredField(shown ? "GESTURAL_NAVIGATION" : "NO_NAVIGATION_BAR"); navigation.setAccessible(true);
            Method set = ui.getDeclaredMethod("setBehavior", Class.forName("org.robolectric.shadows.SystemUi$StatusBarBehavior"), Class.forName("org.robolectric.shadows.SystemUi$NavigationBarBehavior"));
            set.setAccessible(true); set.invoke(systemUi, status.get(null), navigation.get(null));
        } catch (ReflectiveOperationException | RuntimeException error) {
            throw new Failure("Robolectric's system bar model could not be set (it is internal and may have changed): " + error, error);
        }
    }
}
