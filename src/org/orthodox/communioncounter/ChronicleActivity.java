package org.orthodox.communioncounter;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.orthodox.communioncounter.cloud.ChronicleSync;
import org.orthodox.communioncounter.db.LiturgyDbHelper;
import org.orthodox.communioncounter.model.ChronicleCsv;
import org.orthodox.communioncounter.model.LiturgyRecord;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChronicleActivity extends Activity implements ChronicleSync.Listener {

    private static final int REQUEST_EXPORT = 1;

    private LiturgyDbHelper dbHelper;
    private ChronicleSync sync;
    private TextView tvSyncStatus;
    private ListView lvRecords;
    private View emptyRecords;
    private TextView tvStatTotalCommunicants;
    private TextView tvStatTotalLiturgies;
    private TextView tvStatAverage;
    private View btnBackToCounter;
    private Button btnExport;
    private LiturgyAdapter adapter;
    private Vibrator vibrator;
    private Dialog openDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep screen awake while reviewing the chronicle
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        dbHelper = LiturgyDbHelper.get(this);
        sync = ChronicleSync.get(this);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);

        showLayout();
    }

    @Override
    protected void onResume() {
        super.onResume();
        sync.start(this);
    }

    @Override
    protected void onPause() {
        sync.stop(this);
        super.onPause();
    }

    @Override
    public void onSyncChanged(boolean recordsChanged) {
        if (recordsChanged) {
            loadData();
        } else {
            updateSyncStatus();
        }
    }

    private void updateSyncStatus() {
        String status = "";
        switch (sync.getState()) {
            case OFF:
                break;
            case NO_CODE:
                status = getString(R.string.sync_no_code);
                break;
            case SYNCING:
                status = getString(R.string.sync_running);
                break;
            case DONE:
                status = getString(R.string.sync_done,
                        new SimpleDateFormat("HH:mm", Locale.US).format(sync.getLastSync()));
                break;
            case OFFLINE:
                int waiting = dbHelper.countUnsentRecords();
                status = waiting == 0 ? getString(R.string.sync_offline)
                        : getString(R.string.sync_offline_waiting, waiting);
                break;
            case FAILED:
                status = getString(R.string.sync_failed);
                break;
        }
        tvSyncStatus.setText(status);
        tvSyncStatus.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Loads the sizes for the new orientation, keeping the place in the list and any open dialog. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int position = lvRecords.getFirstVisiblePosition();
        showLayout();
        lvRecords.setSelection(position);
        if (openDialog != null && openDialog.isShowing()) {
            Dialogs.fitWidth(openDialog);
        }
    }

    private void showLayout() {
        setContentView(R.layout.activity_chronicle);
        adapter = null;
        initViews();
        Fonts.apply(findViewById(android.R.id.content));
        loadData();
        setupListeners();
    }

    private void initViews() {
        lvRecords = findViewById(R.id.lv_records);
        tvSyncStatus = findViewById(R.id.tv_sync_status);
        emptyRecords = findViewById(R.id.empty_records);
        // The statistics scroll with the list, which leaves room for records on short screens
        View stats = getLayoutInflater().inflate(R.layout.header_chronicle_stats, lvRecords, false);
        Fonts.apply(stats);
        lvRecords.addHeaderView(stats, null, false);
        tvStatTotalCommunicants = findViewById(R.id.tv_stat_total_communicants);
        tvStatTotalLiturgies = findViewById(R.id.tv_stat_total_liturgies);
        tvStatAverage = findViewById(R.id.tv_stat_average);
        btnBackToCounter = findViewById(R.id.btn_back_to_counter);
        btnExport = findViewById(R.id.btn_export);
    }

    private void loadData() {
        List<LiturgyRecord> records = dbHelper.getAllRecords();

        if (adapter == null) {
            adapter = new LiturgyAdapter(this, records);
            adapter.setOnRecordActionListener(new LiturgyAdapter.OnRecordActionListener() {
                @Override
                public void onDelete(LiturgyRecord record) {
                    triggerHapticFeedback(45);
                    showDeleteDialog(record);
                }
            });
            lvRecords.setAdapter(adapter);
        } else {
            adapter.updateData(records);
        }

        if (records.isEmpty()) {
            emptyRecords.setVisibility(View.VISIBLE);
            lvRecords.setVisibility(View.GONE);
        } else {
            emptyRecords.setVisibility(View.GONE);
            lvRecords.setVisibility(View.VISIBLE);
        }

        updateSyncStatus();
        btnExport.setEnabled(!records.isEmpty());
        btnExport.setAlpha(records.isEmpty() ? 0.4f : 1.0f);

        // Update statistics
        LiturgyDbHelper.SummaryStats stats = dbHelper.getSummaryStats();
        tvStatTotalCommunicants.setText(String.valueOf(stats.totalCommunicants));
        tvStatTotalLiturgies.setText(String.valueOf(stats.totalLiturgies));
        tvStatAverage.setText(String.format(Locale.getDefault(), "%.1f", stats.averagePerLiturgy));
    }

    private void triggerHapticFeedback(int durationMs) {
        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(durationMs);
            }
        }
    }

    private void setupListeners() {
        btnBackToCounter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        tvSyncStatus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (sync.getState() == ChronicleSync.State.NO_CODE) {
                    openDialog = Dialogs.askForCode(ChronicleActivity.this);
                } else {
                    sync.syncNow();
                }
            }
        });

        btnExport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chooseExportFile();
            }
        });
    }

    private void chooseExportFile() {
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/csv")
                .putExtra(Intent.EXTRA_TITLE, "letopis-" + date + ".csv");
        try {
            startActivityForResult(intent, REQUEST_EXPORT);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.toast_export_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EXPORT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            boolean exported = writeExport(data.getData());
            Toast.makeText(this, exported ? R.string.toast_exported : R.string.toast_export_failed,
                    Toast.LENGTH_LONG).show();
        }
    }

    private boolean writeExport(Uri uri) {
        byte[] csv = ChronicleCsv.format(dbHelper.getAllRecords()).getBytes(StandardCharsets.UTF_8);
        // "wt" truncates, in case the user picked an existing longer file
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) return false;
            out.write(csv);
        } catch (IOException | RuntimeException e) {
            Log.e("ChronicleActivity", "Could not export the chronicle", e);
            return false;
        }
        return true;
    }

    private void showDeleteDialog(final LiturgyRecord record) {
        String fullDate = (record.getDayName() != null && !record.getDayName().isEmpty())
                ? record.getDayName() + ", " + record.getDateFormatted()
                : record.getDateFormatted();

        openDialog = Dialogs.confirm(this, R.string.dialog_delete_title,
                getString(R.string.dialog_delete_msg, record.getFeastName(), fullDate, record.getCount(),
                        getString(sync.isConnected() ? R.string.dialog_delete_shared : R.string.dialog_delete_local)),
                R.string.btn_delete, new Runnable() {
                    @Override
                    public void run() {
                        dbHelper.deleteRecord(record.getId());
                        Toast.makeText(ChronicleActivity.this, R.string.toast_deleted, Toast.LENGTH_SHORT).show();
                        loadData();
                        sync.syncNow();
                    }
                });
    }
}
