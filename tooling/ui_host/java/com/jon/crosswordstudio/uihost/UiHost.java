package com.jon.crosswordstudio.uihost;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

/**
 * Drives the real {@link MainActivity} on the host JVM and writes PNG snapshots of what it draws.
 *
 * Development tool only. It is compiled and run by tooling/ui_shots.sh under Robolectric with
 * native graphics, and is never packaged into the APK. Nothing here changes app behavior: the
 * activity, its views, its assets and its JavaScript engine (through host Javet) are the real ones.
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

    private final String run;
    private final Device device;
    private final File out;
    private ActivityController<MainActivity> controller;
    private MainActivity activity;
    private final long openedNanos = System.nanoTime();
    private long clockNanos;
    private int toastsReported;
    private final List<File> snapshots = new ArrayList<>();

    private UiHost(String run, Device device, File out) { this.run = run; this.device = device; this.out = out; }

    /**
     * Applies the device (screen size, density, orientation, font scale, system bars) to the
     * Robolectric environment. Call {@link #prefs} next if the scenario needs stored settings,
     * then {@link #launch}.
     */
    public static UiHost open(String run, Device device, File out) {
        RuntimeEnvironment.setQualifiers(device.qualifiers());
        RuntimeEnvironment.setFontScale(device.fontScale);
        systemBars(device.systemBars);
        if (!out.isDirectory() && !out.mkdirs()) throw new Failure("Cannot create " + out);
        return new UiHost(run, device, out);
    }

    public Device device() { return device; }

    /** The app's SharedPreferences file of that name, for settings that must exist before launch. */
    public SharedPreferences prefs(String name) {
        return RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** Creates, starts and resumes MainActivity, attaches its window and lays it out. */
    public UiHost launch() {
        if (activity != null) throw new Failure("The activity is already running.");
        clockNanos = System.nanoTime();
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        activity = controller.get();
        log("launched " + device.describe(activity.getResources().getDisplayMetrics(), activity.getResources().getConfiguration().fontScale));
        return pause(50);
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

    /** Waits until a view with exactly this visible text or content description is on screen. */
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
        return waitFor("a complete fill", timeoutMillis, () -> { View keep = findOrNull("Keep word", false); return keep != null && keep.isEnabled(); });
    }

    private void pump() {
        long now = System.nanoTime(), millis = (now - clockNanos) / 1000000L;
        if (millis > 0) { clockNanos += millis * 1000000L; ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(millis)); }
        else ShadowLooper.shadowMainLooper().idle();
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

    // ---------------------------------------------------------------- finding views

    /**
     * The first visible view whose text or content description is exactly this label, searching
     * the topmost window first and never below a modal window (a dialog hides what is behind it).
     */
    public View find(String label) {
        View view = findOrNull(label, false);
        if (view == null) throw new Failure("No visible view labeled \"" + label + "\". Visible: " + labels());
        return view;
    }

    /** Like {@link #find}, for a label that only needs to contain this text. */
    public View findContaining(String part) {
        View view = findOrNull(part, true);
        if (view == null) throw new Failure("No visible view containing \"" + part + "\". Visible: " + labels());
        return view;
    }

    public boolean has(String label) { return findOrNull(label, false) != null; }

    /** The first visible view of this class in the reachable windows, or a failure. */
    public <T extends View> T first(Class<T> type) {
        for (Root root : reachable()) { T found = firstOf(root.view, type); if (found != null) return found; }
        throw new Failure("No visible " + type.getSimpleName() + ". Visible: " + labels());
    }

    /** Every label a tap could reach now, top window first. Useful in failure messages. */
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
        if (matches(text(view), label, contains) || matches(view.getContentDescription(), label, contains)) return view;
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
    private static boolean matches(CharSequence actual, String wanted, boolean contains) {
        if (actual == null) return false;
        String value = actual.toString().trim();
        return contains ? value.contains(wanted) : value.equals(wanted);
    }
    private static String clip(String value) { String line = value.replace('\n', ' '); return line.length() > 60 ? line.substring(0, 57) + "..." : line; }

    // ---------------------------------------------------------------- input

    /** Taps the middle of the view with this label, scrolling it into view first if needed. */
    public UiHost tap(String label) { log("tap \"" + label + "\""); return touch(find(label), .5f, .5f, 60); }
    public UiHost tap(View view) { return touch(view, .5f, .5f, 60); }
    /** Taps inside the view: fx and fy run from 0 (left, top) to 1 (right, bottom). */
    public UiHost tapAt(View view, float fx, float fy) { return touch(view, fx, fy, 60); }
    public UiHost longPress(String label) { log("long press \"" + label + "\""); return touch(find(label), .5f, .5f, ViewConfiguration.getLongPressTimeout() + 200); }
    public UiHost longPressAt(View view, float fx, float fy) { return touch(view, fx, fy, ViewConfiguration.getLongPressTimeout() + 200); }

    /**
     * Taps one square of the crossword grid, rows and columns from 0. The arithmetic repeats
     * GridView.onDraw for an unzoomed grid: a centered square whose side is the smaller of
     * width - 16 and height - 16.
     */
    public UiHost tapCell(int row, int column) {
        GridView grid = first(GridView.class);
        int n = gridSize(grid);
        float side = Math.min(grid.getWidth() - 16, grid.getHeight() - 16), cell = side / n;
        float x = (grid.getWidth() - side) / 2 + (column + .5f) * cell, y = (grid.getHeight() - side) / 2 + (row + .5f) * cell;
        log("tap grid row " + row + " column " + column);
        return touch(grid, x / grid.getWidth(), y / grid.getHeight(), 60);
    }

    private static int gridSize(GridView grid) {
        try {
            Field puzzle = GridView.class.getDeclaredField("puzzle"); puzzle.setAccessible(true);
            Object value = puzzle.get(grid);
            return value.getClass().getField("size").getInt(value);
        } catch (ReflectiveOperationException | RuntimeException error) { throw new Failure("Cannot read the grid size: " + error, error); }
    }

    private UiHost touch(View view, float fx, float fy, long holdMillis) {
        pump();
        Rect visible = new Rect();
        if (!view.isShown()) throw new Failure("The view is not shown: " + describe(view));
        int px = Math.round(view.getWidth() * fx), py = Math.round(view.getHeight() * fy);
        if (!view.getGlobalVisibleRect(visible) || !containsPoint(view, visible, px, py)) {
            view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
            pause(120);
            if (!view.getGlobalVisibleRect(visible) || !containsPoint(view, visible, px, py)) throw new Failure("The view cannot be scrolled into view: " + describe(view));
        }
        // The app computes hit areas while drawing, as on a device where a frame precedes a touch.
        for (Root root : roots()) root.view.updateDisplayListIfDirty();
        View rootView = view.getRootView();
        int[] at = new int[2]; view.getLocationInWindow(at);
        float x = at[0] + px, y = at[1] + py;
        long down = SystemClock.uptimeMillis();
        dispatch(rootView, MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0));
        pause(holdMillis);
        dispatch(rootView, MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0));
        return pause(120);
    }

    private static boolean containsPoint(View view, Rect visibleOnScreen, int px, int py) {
        int[] at = new int[2]; view.getLocationInWindow(at);
        // getGlobalVisibleRect is in window coordinates of the view's root.
        return visibleOnScreen.contains(at[0] + px, at[1] + py);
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

    /** Replaces the text of the first visible text field in the top window. */
    public UiHost enterText(String text) {
        EditText field = first(EditText.class);
        log("enter text \"" + text + "\"");
        field.requestFocus(); field.setText(text); field.setSelection(field.getText().length());
        return pause(100);
    }

    /** The system Back action: closes the top dialog, or asks the activity to go back. */
    public UiHost back() {
        log("back");
        View top = focusedRoot();
        for (Dialog dialog : ShadowDialog.getShownDialogs()) {
            if (dialog.isShowing() && dialog.getWindow() != null && dialog.getWindow().getDecorView() == top) { dialog.onBackPressed(); return pause(150); }
        }
        activity().onBackPressed();
        return pause(150);
    }

    private static View focusedRoot() {
        List<Root> roots = roots();
        for (int i = roots.size() - 1; i >= 0; i--) {
            if ((roots.get(i).params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0) return roots.get(i).view;
        }
        throw new Failure("No focusable window.");
    }

    // ---------------------------------------------------------------- snapshots

    /**
     * Writes build/ui-shots/&lt;name&gt;.png: every visible window composed as the display would
     * show it, with the dimming a dialog asks for. Also writes &lt;name&gt;.txt, the view tree
     * with bounds and text, for checks that should not depend on pixels.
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
    public UiHost scrollTo(String label) {
        View view = find(label);
        log("scroll to \"" + label + "\"");
        view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
        return pause(150);
    }

    /** Called when a scenario fails: keeps a picture of the screen it failed on, if one can be drawn. */
    void failureSnapshot(String name) {
        try { if (activity != null) write(name + "-FAILED", "FAILURE SNAPSHOT"); }
        catch (Throwable error) { log("no failure snapshot: " + error); }
    }

    private View scroller() {
        for (Root root : reachable()) { View found = scrollerIn(root.view); if (found != null) return found; }
        return null;
    }

    private static View scrollerIn(View view) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if ((view instanceof ScrollView || view instanceof AbsListView) && (view.canScrollVertically(1) || view.canScrollVertically(-1))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) { View found = scrollerIn(group.getChildAt(i)); if (found != null) return found; }
        }
        return null;
    }

    private File write(String plainName, String kind) {
        pump();
        if (!plainName.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) throw new Failure("Snapshot names use letters, digits, dot, dash and underscore: " + plainName);
        // Every device but the default phone is part of the file name: grid-15--narrow-bigfont.png.
        String name = plainName + (device.isDefault() ? "" : "--" + device.name.replace('+', '-'));
        DisplayMetrics metrics = activity().getResources().getDisplayMetrics();
        Bitmap screen = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen); canvas.drawColor(Color.BLACK);
        StringBuilder tree = new StringBuilder();
        tree.append("snapshot ").append(name).append("  ").append(device.describe(metrics, activity().getResources().getConfiguration().fontScale)).append('\n');
        List<Root> roots = roots();
        if (roots.isEmpty()) throw new Failure("No visible window to snapshot.");
        String renderer = null;
        for (Root root : roots) {
            if ((root.params.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) canvas.drawColor(Color.argb(Math.round(root.params.dimAmount * 255), 0, 0, 0));
            Bitmap window = Bitmap.createBitmap(root.view.getWidth(), root.view.getHeight(), Bitmap.Config.ARGB_8888);
            String used = Renderer.draw(root.view, window);
            renderer = renderer == null || renderer.equals(used) ? used : "mixed";
            canvas.drawBitmap(window, root.x, root.y, null); window.recycle();
            tree.append("window type ").append(root.params.type).append(" at ").append(root.x).append(',').append(root.y).append(" size ")
                .append(root.view.getWidth()).append('x').append(root.view.getHeight()).append(" title \"").append(root.params.getTitle()).append("\"\n");
            dump(root.view, 1, tree);
        }
        File png = new File(out, name + ".png"), text = new File(out, name + ".txt");
        try (FileOutputStream stream = new FileOutputStream(png)) {
            if (!screen.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new Failure("PNG encoding failed for " + png);
        } catch (java.io.IOException error) { throw new Failure("Cannot write " + png + ": " + error, error); }
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(text), StandardCharsets.UTF_8)) { writer.write(tree.toString()); }
        catch (java.io.IOException error) { throw new Failure("Cannot write " + text + ": " + error, error); }
        int blank = blankShare(screen);
        System.out.println(kind + " " + png.getPath() + "  " + screen.getWidth() + "x" + screen.getHeight() + " px  " + png.length() + " bytes  " + roots.size()
            + (roots.size() == 1 ? " window  " : " windows  ") + renderer + " rendering");
        screen.recycle();
        if (blank >= 995) throw new Failure("Snapshot " + name + " is a single flat color; nothing was drawn.");
        return png;
    }

    public List<File> snapshots() { return snapshots; }

    /** Per mille of sampled pixels equal to the first pixel: a cheap check that something was drawn. */
    private static int blankShare(Bitmap bitmap) {
        int first = bitmap.getPixel(0, 0), same = 0, total = 0;
        for (int y = 0; y < bitmap.getHeight(); y += 7) for (int x = 0; x < bitmap.getWidth(); x += 7) { total++; if (bitmap.getPixel(x, y) == first) same++; }
        return total == 0 ? 1000 : same * 1000 / total;
    }

    private static void dump(View view, int depth, StringBuilder tree) {
        if (view.getVisibility() != View.VISIBLE) return;
        int[] at = new int[2]; view.getLocationOnScreen(at);
        for (int i = 0; i < depth; i++) tree.append("  ");
        tree.append(view.getClass().getSimpleName().isEmpty() ? view.getClass().getName() : view.getClass().getSimpleName());
        tree.append(" [").append(at[0]).append(',').append(at[1]).append(' ').append(view.getWidth()).append('x').append(view.getHeight()).append(']');
        CharSequence text = text(view), description = view.getContentDescription();
        if (text != null && text.length() > 0) tree.append(" text=\"").append(text.toString().replace("\n", "\\n")).append('"');
        if (description != null && description.length() > 0) tree.append(" desc=\"").append(description.toString().replace("\n", "\\n")).append('"');
        if (view instanceof TextView) {
            TextView label = (TextView) view;
            tree.append(" textPx=").append(Math.round(label.getTextSize()));
            android.text.Layout layout = label.getLayout();
            if (layout != null) {
                tree.append(" lines=").append(layout.getLineCount());
                boolean cut = false; for (int i = 0; i < layout.getLineCount(); i++) if (layout.getEllipsisCount(i) > 0) cut = true;
                if (cut) tree.append(" ELLIPSIZED");
                if (layout.getHeight() > label.getHeight() - label.getCompoundPaddingTop() - label.getCompoundPaddingBottom() + 1) tree.append(" CLIPPED");
            }
        }
        if (!view.isEnabled()) tree.append(" disabled");
        if (view.isClickable()) tree.append(" clickable");
        if (view.getAlpha() < 1f) tree.append(" alpha=").append(view.getAlpha());
        tree.append('\n');
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) dump(group.getChildAt(i), depth + 1, tree); }
    }

    private static String describe(View view) {
        CharSequence text = text(view), description = view.getContentDescription();
        return view.getClass().getSimpleName() + (text != null && text.length() > 0 ? " \"" + clip(text.toString()) + "\"" : description != null ? " [" + clip(description.toString()) + "]" : "");
    }

    // ---------------------------------------------------------------- shutdown

    /** Pauses, stops and destroys the activity, then waits for its engine thread to finish. */
    @Override public void close() {
        if (controller == null) return;
        try {
            pump();
            controller.pause().stop().destroy();
            // onDestroy asks the engine thread to close its V8 runtime and quit; give it time to.
            long end = System.nanoTime() + 10000L * 1000000L;
            do { pump(); nap(); } while (System.nanoTime() < end && backgroundBusy());
            if (backgroundBusy()) log("background work was still running 10 s after the activity was destroyed");
        } finally { controller = null; activity = null; }
    }

    private void log(String message) {
        System.out.println(String.format(java.util.Locale.ROOT, "  [%s %5.1fs] %s", run, (System.nanoTime() - openedNanos) / 1e9, message));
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
