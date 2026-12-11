package com.jon.crosswordstudio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CopyOnWriteArraySet;
import org.json.JSONObject;

/**
 * Runs one Complete Puzzle search at a time in the background, independent of the WebView and
 * of any Activity: a foreground service that owns a {@link CompleteJobRunner} (its own Javet V8
 * runtime with the construction engine) on its own thread.
 *
 * - Jobs are files in app-private storage ({@link CompleteJobStore}); the app writes a job before
 *   asking for it to start, and reads results from the same files. Checkpoints are written at
 *   most every three seconds and whenever the job ends.
 * - A job found running in its file when the service starts again (the process was killed) is
 *   marked interrupted and continues from that checkpoint. Nothing restarts it automatically
 *   (START_NOT_STICKY); after a force-stop it continues only when the user asks.
 * - A request for the job already running is ignored, so reconnecting never starts a duplicate.
 * - Progress updates are throttled (about once a second); the wake lock is partial, has a
 *   ten-minute timeout, is renewed only while the search runs, and is released when it ends.
 * - Notifications need the notification permission on Android 13 and later; without it the
 *   search still runs and the app shows its state.
 */
public final class CompleteJobService extends Service {
    static final String ACTION_START = "com.jon.crosswordstudio.complete.START";
    static final String ACTION_RESUME = "com.jon.crosswordstudio.complete.RESUME";
    static final String ACTION_PAUSE = "com.jon.crosswordstudio.complete.PAUSE";
    static final String ACTION_STOP = "com.jon.crosswordstudio.complete.STOP";
    static final String EXTRA_ID = "com.jon.crosswordstudio.complete.ID";
    static final String EXTRA_MORE_MS = "com.jon.crosswordstudio.complete.MORE_MS";
    /** Set on the Activity intent a notification opens: the job whose result to show. */
    public static final String EXTRA_OPEN_JOB = "com.jon.crosswordstudio.complete.OPEN_JOB";
    private static final String CHANNEL_PROGRESS = "complete-progress", CHANNEL_RESULT = "complete-result";
    private static final int PROGRESS_NOTIFICATION = 4101;
    private static final long WAKE_TIMEOUT_MS = 10 * 60 * 1000L, WAKE_RENEW_MS = 5 * 60 * 1000L, NOTIFY_INTERVAL_MS = 1000;
    private static final String TAG = "CompleteJobService";

    /**
     * In-process observers (the 2.0 interface's bridge), on the main thread: a job's progress
     * view, its final view ({@code ended}), or a null view when the search failed.
     */
    public interface Observer { void changed(String jobId, String viewJson, boolean ended); }
    private static final CopyOnWriteArraySet<Observer> observers = new CopyOnWriteArraySet<>();
    private static volatile String runningId;
    public static void observe(Observer observer) { observers.add(observer); }
    public static void unobserve(Observer observer) { observers.remove(observer); }
    /** The job this process is running now, or null. */
    public static String runningJob() { return runningId; }
    static File storeDir(Context context) { return new File(context.getFilesDir(), "complete-jobs"); }
    public static CompleteJobStore store(Context context) { return new CompleteJobStore(storeDir(context)); }

    /** Starts (or continues) a job already written to the store. */
    public static void request(Context context, String action, String id, long moreMs) {
        Intent intent = new Intent(context, CompleteJobService.class).setAction(action).putExtra(EXTRA_ID, id).putExtra(EXTRA_MORE_MS, moreMs);
        if (ACTION_START.equals(action) || ACTION_RESUME.equals(action)) context.startForegroundService(intent);
        else context.startService(intent);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile CompleteJobRunner runner;
    private volatile String currentId;
    private PowerManager.WakeLock wake;
    private long wakeAt, notifiedAt;
    private String title = "";

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        String id = intent == null ? null : intent.getStringExtra(EXTRA_ID);
        if (action == null || !CompleteJobStore.validId(id)) { if (currentId == null) stopSelf(startId); return START_NOT_STICKY; }
        switch (action) {
            case ACTION_START: case ACTION_RESUME:
                if (currentId != null) {
                    // Already running: reconnecting must not start a second copy, and only one job runs at a time.
                    if (!currentId.equals(id)) Log.w(TAG, "Another Complete Puzzle search is running.");
                    return START_NOT_STICKY;
                }
                begin(id, ACTION_RESUME.equals(action), intent.getLongExtra(EXTRA_MORE_MS, 0));
                break;
            case ACTION_PAUSE: case ACTION_STOP: {
                CompleteJobRunner active = runner;
                if (active != null && id.equals(currentId)) active.control(ACTION_PAUSE.equals(action) ? "pause" : "stop");
                else if (currentId == null) stopSelf(startId);
                break;
            }
            default: if (currentId == null) stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    private void begin(final String id, final boolean resume, final long moreMs) {
        currentId = id; runningId = id; title = "";
        channels();
        Notification starting = progressNotification(id, "Starting the search…", null);
        if (Build.VERSION.SDK_INT >= 34) startForeground(PROGRESS_NOTIFICATION, starting, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(PROGRESS_NOTIFICATION, starting);
        holdWake();
        Thread worker = new Thread(() -> work(id, resume, moreMs), "complete-job");
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    private void work(String id, boolean resume, long moreMs) {
        CompleteJobStore store = store(this);
        try (CompleteJobRunner active = new CompleteJobRunner()) {
            runner = active;
            String state = store.read(id);
            if (state == null) throw new IOException("The search was not found.");
            active.open(name -> asset(name));
            if (resume) {
                state = active.markInterrupted(state, "Interrupted when the app was closed. Continue resumes from the last checkpoint.");
                state = active.prepareResume(state, moreMs);
            }
            title = new JSONObject(active.view(state)).optString("title", "");
            store.write(id, state);
            final String job = id;
            String outcome = active.run(state, new CompleteJobRunner.Listener() {
                @Override public void checkpoint(CompleteJobRunner source) {
                    try { store.writeThrottled(job, source.checkpointJson(), System.currentTimeMillis()); }
                    catch (Exception error) { Log.w(TAG, "Checkpoint not written", error); }
                }
                @Override public void progress(String viewJson) { progressed(job, viewJson); }
            });
            store.write(id, outcome);
            String view = active.view(outcome);
            main.post(() -> finished(job, view));
        } catch (Throwable error) {
            final String job = id, cause = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            Log.w(TAG, "Complete Puzzle search stopped", error);
            main.post(() -> failed(job, cause));
        } finally {
            runner = null;
            main.post(this::end);
        }
    }

    private String asset(String name) throws IOException {
        try (InputStream input = getAssets().open(name)) { return ProjectStore.read(input, 20000000); }
        catch (IOException error) { throw error; }
        catch (Exception error) { throw new IOException("Cannot read " + name, error); }
    }

    private void progressed(String id, String viewJson) {
        long now = System.currentTimeMillis();
        if (now - wakeAt > WAKE_RENEW_MS) main.post(this::holdWake);
        main.post(() -> { for (Observer observer : observers) observer.changed(id, viewJson, false); });
        if (now - notifiedAt < NOTIFY_INTERVAL_MS) return;
        notifiedAt = now;
        try {
            JSONObject view = new JSONObject(viewJson);
            String text = view.optString("message", "");
            final Notification notification = progressNotification(id, text, view);
            main.post(() -> { if (id.equals(currentId) && canNotify()) manager().notify(PROGRESS_NOTIFICATION, notification); });
        } catch (Exception ignored) { }
    }

    private void finished(String id, String viewJson) {
        for (Observer observer : observers) observer.changed(id, viewJson, true);
        try {
            JSONObject view = new JSONObject(viewJson);
            String status = view.optString("status");
            JSONObject best = view.optJSONObject("best");
            String text = view.optString("message", "");
            if (best != null) text = best.optInt("clued") + " of " + best.optInt("answers") + " answers clued"
                + (best.isNull("average") ? "" : ", average fill score " + best.opt("average")) + ". " + text;
            Notification.Builder builder = new Notification.Builder(this, CHANNEL_RESULT)
                .setSmallIcon(statusIcon())
                .setContentTitle("Complete Puzzle: " + statusLabel(status))
                .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open(id)).setAutoCancel(true).setOnlyAlertOnce(true);
            if ("paused".equals(status) || "time-limit".equals(status) || "source-unavailable".equals(status))
                builder.addAction(new Notification.Action.Builder(null, "Continue", service(ACTION_RESUME, id, "time-limit".equals(status) ? 600000 : 0)).build());
            if (canNotify()) manager().notify(resultId(id), builder.build());
        } catch (Exception error) { Log.w(TAG, "Result notification not shown", error); }
    }

    private void failed(String id, String cause) {
        for (Observer observer : observers) observer.changed(id, null, true);
        if (!canNotify()) return;
        String text = "The search stopped unexpectedly (" + cause + "). Its last checkpoint is kept.";
        manager().notify(resultId(id), new Notification.Builder(this, CHANNEL_RESULT).setSmallIcon(statusIcon())
            .setContentTitle("Complete Puzzle stopped").setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(open(id)).setAutoCancel(true).build());
    }

    private void end() {
        releaseWake();
        currentId = null; runningId = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        // The system or the app is ending the service: pause so the last state is written.
        CompleteJobRunner active = runner;
        if (active != null) active.control("pause");
        releaseWake();
        super.onDestroy();
    }

    private static String statusLabel(String status) {
        switch (status) {
            case "complete": return "Complete";
            case "exhausted": return "Search exhausted";
            case "time-limit": return "Time limit reached";
            case "stopped": return "Stopped";
            case "source-unavailable": return "Clue source unavailable";
            case "paused": return "Paused";
            case "failed": return "Failed";
            default: return "Running";
        }
    }
    private static int resultId(String id) { return 4200 + (id.hashCode() & 0x3ff); }

    private Notification progressNotification(String id, String text, JSONObject view) {
        String heading = "Complete Puzzle" + (title.isEmpty() ? "" : ": " + title);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(statusIcon()).setContentTitle(heading).setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setContentIntent(open(id))
            .addAction(new Notification.Action.Builder(null, "Pause", service(ACTION_PAUSE, id, 0)).build())
            .addAction(new Notification.Action.Builder(null, "Stop", service(ACTION_STOP, id, 0)).build());
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (view != null) {
            JSONObject best = view.optJSONObject("best");
            if (best != null && best.optInt("answers") > 0) builder.setProgress(best.optInt("answers"), best.optInt("clued"), false);
            else builder.setProgress(0, 0, true);
        }
        return builder.build();
    }
    private PendingIntent open(String id) {
        // Complete Puzzle belongs to the 2.0 interface, which shows the result.
        Intent intent = new Intent(this, StudioActivity.class).putExtra(EXTRA_OPEN_JOB, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, id.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private PendingIntent service(String action, String id, long moreMs) {
        Intent intent = new Intent(this, CompleteJobService.class).setAction(action).putExtra(EXTRA_ID, id).putExtra(EXTRA_MORE_MS, moreMs);
        int code = (action + id).hashCode();
        return ACTION_RESUME.equals(action)
            ? PendingIntent.getForegroundService(this, code, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
            : PendingIntent.getService(this, code, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private Icon statusIcon;
    /** A small grid, white on transparent as the status bar requires, drawn here so no resource is needed. */
    private Icon statusIcon() {
        if (statusIcon != null) return statusIcon;
        int size = Math.round(24 * getResources().getDisplayMetrics().density), cell = size / 4, gap = Math.max(1, size / 24);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG); white.setColor(0xFFFFFFFF);
        Paint faint = new Paint(Paint.ANTI_ALIAS_FLAG); faint.setColor(0x80FFFFFF);
        int[][] blocks = {{0, 2}, {1, 1}, {2, 0}};
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            boolean block = false;
            for (int[] b : blocks) block |= b[0] == row && b[1] == col;
            float left = cell / 2f + col * cell, top = cell / 2f + row * cell;
            canvas.drawRect(left + gap, top + gap, left + cell - gap, top + cell - gap, block ? faint : white);
        }
        return statusIcon = Icon.createWithBitmap(bitmap);
    }
    private NotificationManager manager() { return (NotificationManager) getSystemService(NOTIFICATION_SERVICE); }
    private boolean canNotify() { return manager().areNotificationsEnabled(); }
    private void channels() {
        NotificationManager manager = manager();
        NotificationChannel progress = new NotificationChannel(CHANNEL_PROGRESS, "Complete Puzzle progress", NotificationManager.IMPORTANCE_LOW);
        progress.setDescription("Shows a running Complete Puzzle search.");
        NotificationChannel result = new NotificationChannel(CHANNEL_RESULT, "Complete Puzzle results", NotificationManager.IMPORTANCE_DEFAULT);
        result.setDescription("Tells you when a Complete Puzzle search ends.");
        manager.createNotificationChannel(progress); manager.createNotificationChannel(result);
    }
    private void holdWake() {
        if (currentId == null) return;
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        if (wake == null) { wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CrosswordStudio:complete"); wake.setReferenceCounted(false); }
        wake.acquire(WAKE_TIMEOUT_MS);
        wakeAt = System.currentTimeMillis();
    }
    private void releaseWake() { if (wake != null && wake.isHeld()) wake.release(); }
}
