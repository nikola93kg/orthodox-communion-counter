package org.orthodox.communioncounter.cloud;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONException;
import org.orthodox.communioncounter.R;
import org.orthodox.communioncounter.db.LiturgyDbHelper;
import org.orthodox.communioncounter.model.LiturgyRecord;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the Chronicle on this device and the shared one in step. The device's database is always
 * written first, so counting and saving work without internet; changes wait here until they are sent.
 * Call the public methods on the main thread.
 */
public final class ChronicleSync {

    public enum State {
        /** The app was built without a Firebase project. */
        OFF,
        /** The code was not entered yet, or it was changed. */
        NO_CODE,
        SYNCING,
        DONE,
        OFFLINE,
        FAILED
    }

    public interface Listener {
        void onSyncChanged(boolean recordsChanged);
    }

    public enum ConnectResult {
        CONNECTED, WRONG_CODE, OFFLINE, FAILED
    }

    public interface ConnectCallback {
        void onResult(ConnectResult result);
    }

    private static final String TAG = "ChronicleSync";
    private static final String KEY_TOKEN = "refresh_token";
    private static final String KEY_SINCE = "since";
    private static final String KEY_PROMPTED = "prompted";
    private static final String BEGINNING = "1970-01-01T00:00:00Z";
    private static final int PUSH_SIZE = 200;
    private static final long INTERVAL_MS = 60 * 1000;
    /** A change can become visible slightly after its own time, so each pull looks back a little. */
    private static final long LOOK_BACK_MS = 2 * 60 * 1000;

    private static ChronicleSync instance;

    private final LiturgyDbHelper db;
    private final SharedPreferences prefs;
    private final CloudClient client;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            syncNow();
            main.postDelayed(this, INTERVAL_MS);
        }
    };

    private Listener listener;
    private State state;
    private Date lastSync;
    private boolean running;
    private boolean runAgain;

    public static synchronized ChronicleSync get(Context context) {
        if (instance == null) {
            instance = new ChronicleSync(context.getApplicationContext());
        }
        return instance;
    }

    private ChronicleSync(Context context) {
        db = LiturgyDbHelper.get(context);
        prefs = context.getSharedPreferences("ChronicleSync", Context.MODE_PRIVATE);
        String projectId = context.getString(R.string.firebase_project_id);
        String apiKey = context.getString(R.string.firebase_api_key);
        client = new CloudClient(projectId, apiKey);
        if (projectId.isEmpty() || apiKey.isEmpty()) {
            state = State.OFF;
        } else {
            state = prefs.contains(KEY_TOKEN) ? State.SYNCING : State.NO_CODE;
        }
    }

    public State getState() {
        return state;
    }

    /** When the shared Chronicle was last up to date here, or null if not since the app started. */
    public Date getLastSync() {
        return lastSync;
    }

    public boolean isConnected() {
        return state != State.OFF && state != State.NO_CODE;
    }

    /** True once, so that the app asks for the code by itself only the first time. */
    public boolean shouldPromptForCode() {
        if (state != State.NO_CODE || prefs.getBoolean(KEY_PROMPTED, false)) return false;
        prefs.edit().putBoolean(KEY_PROMPTED, true).apply();
        return true;
    }

    /** Syncs now and every minute while a screen is open. */
    public void start(Listener listener) {
        this.listener = listener;
        main.removeCallbacks(tick);
        tick.run();
    }

    public void stop(Listener listener) {
        if (this.listener != listener) return;
        this.listener = null;
        main.removeCallbacks(tick);
    }

    public void connect(final String code, final ConnectCallback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                ConnectResult result;
                try {
                    String token = client.signIn(code);
                    prefs.edit().putString(KEY_TOKEN, token).commit();
                    result = ConnectResult.CONNECTED;
                } catch (CloudClient.CodeRejectedException e) {
                    result = ConnectResult.WRONG_CODE;
                } catch (CloudClient.ServerException | JSONException e) {
                    Log.e(TAG, "Could not connect", e);
                    result = ConnectResult.FAILED;
                } catch (IOException e) {
                    result = ConnectResult.OFFLINE;
                }
                final ConnectResult finalResult = result;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (finalResult == ConnectResult.CONNECTED) {
                            state = State.SYNCING;
                            syncNow();
                        }
                        callback.onResult(finalResult);
                    }
                });
            }
        });
    }

    public void syncNow() {
        if (!isConnected()) return;
        if (running) {
            runAgain = true;
            return;
        }
        running = true;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                boolean changed = false;
                State result;
                try {
                    client.authorize(prefs.getString(KEY_TOKEN, ""));
                    push();
                    changed = pull();
                    result = State.DONE;
                } catch (CloudClient.CodeRejectedException e) {
                    prefs.edit().remove(KEY_TOKEN).commit();
                    result = State.NO_CODE;
                } catch (CloudClient.ServerException | JSONException | RuntimeException e) {
                    Log.e(TAG, "Sync failed", e);
                    result = State.FAILED;
                } catch (IOException e) {
                    result = State.OFFLINE;
                }
                finish(result, changed);
            }
        });
    }

    private void finish(final State result, final boolean changed) {
        main.post(new Runnable() {
            @Override
            public void run() {
                running = false;
                state = result;
                if (result == State.DONE) lastSync = new Date();
                if (listener != null) listener.onSyncChanged(changed);
                if (runAgain) {
                    runAgain = false;
                    syncNow();
                }
            }
        });
    }

    private void push() throws IOException, JSONException {
        List<LiturgyRecord> waiting;
        while (!(waiting = db.getUnsentRecords(PUSH_SIZE)).isEmpty()) {
            client.push(waiting);
            db.markSent(waiting);
        }
    }

    private boolean pull() throws IOException, JSONException {
        String since = prefs.getString(KEY_SINCE, BEGINNING);
        boolean changed = false;
        CloudClient.Page page;
        do {
            page = client.pull(since);
            changed |= db.applyShared(page.records);
            if (page.lastUpdated != null) since = page.lastUpdated;
        } while (!page.last);
        if (page.readTime != null) {
            prefs.edit().putString(KEY_SINCE, lookBack(page.readTime)).commit();
        }
        return changed;
    }

    private static String lookBack(String serverTime) throws JSONException {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            return format.format(new Date(format.parse(serverTime).getTime() - LOOK_BACK_MS)) + "Z";
        } catch (ParseException e) {
            throw new JSONException("Unexpected server time " + serverTime);
        }
    }
}
