package org.orthodox.communioncounter;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.orthodox.communioncounter.cloud.ChronicleSync;
import org.orthodox.communioncounter.db.LiturgyDbHelper;
import org.orthodox.communioncounter.model.LiturgyRecord;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity implements ChronicleSync.Listener {

    private static final String PREFS_NAME = "CommunionCounterPrefs";
    private static final String KEY_COUNT = "saved_count";

    private TextView tvCurrentDate;
    private CounterView tapCounterArea;
    private Button btnUndo;
    private Button btnFinishSave;
    private Button btnReset;
    private Button btnOpenChronicle;

    private int currentCount = 0;
    private Vibrator vibrator;
    private LiturgyDbHelper dbHelper;
    private Dialog openDialog;

    private static final String[] SERBIAN_DAYS = {
            "Недеља", "Понедељак", "Уторак", "Среда", "Четвртак", "Петак", "Субота"
    };

    private static final String[] SERBIAN_MONTHS = {
            "јануар", "фебруар", "март", "април", "мај", "јун",
            "јул", "август", "септембар", "октобар", "новембар", "децембар"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep screen on during Holy Liturgy
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        dbHelper = LiturgyDbHelper.get(this);

        currentCount = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getInt(KEY_COUNT, 0);
        showLayout();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The app may have been left open since yesterday
        updateDateDisplay();

        ChronicleSync sync = ChronicleSync.get(this);
        sync.start(this);
        // Never in the middle of counting
        if (currentCount == 0 && sync.shouldPromptForCode()) {
            openDialog = Dialogs.askForCode(this);
        }
    }

    @Override
    protected void onPause() {
        ChronicleSync.get(this).stop(this);
        super.onPause();
    }

    @Override
    public void onSyncChanged(boolean recordsChanged) {
        // This screen shows nothing from the Chronicle
    }

    /** Loads the layout for the new orientation without closing an open dialog. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        showLayout();
        if (openDialog != null && openDialog.isShowing()) {
            Dialogs.fitWidth(openDialog);
        }
    }

    private void showLayout() {
        setContentView(R.layout.activity_main);
        Fonts.apply(findViewById(android.R.id.content));
        initViews();
        updateCounterDisplay();
        updateDateDisplay();
        setupListeners();
    }

    private void initViews() {
        tvCurrentDate = findViewById(R.id.tv_current_date);
        tapCounterArea = findViewById(R.id.tap_counter_area);
        btnUndo = findViewById(R.id.btn_undo);
        btnFinishSave = findViewById(R.id.btn_finish_save);
        btnReset = findViewById(R.id.btn_reset);
        btnOpenChronicle = findViewById(R.id.btn_open_chronicle);
    }

    private void saveCurrentCount() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putInt(KEY_COUNT, currentCount).apply();
    }

    private void updateCounterDisplay() {
        tapCounterArea.setCount(currentCount);
        setAvailable(btnUndo, currentCount > 0);
        setAvailable(btnReset, currentCount > 0);
    }

    private static void setAvailable(Button button, boolean available) {
        button.setEnabled(available);
        button.setAlpha(available ? 1.0f : 0.4f);
    }

    private void updateDateDisplay() {
        Calendar cal = Calendar.getInstance();
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - 1; // 0 = Sunday
        int dayOfMonth = cal.get(Calendar.DAY_OF_MONTH);
        int month = cal.get(Calendar.MONTH);
        int year = cal.get(Calendar.YEAR);

        String serbianDate = SERBIAN_DAYS[dayOfWeek] + ", " + dayOfMonth + ". " + SERBIAN_MONTHS[month] + " " + year + ".";
        tvCurrentDate.setText(serbianDate);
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
        // Main huge tap target (+1)
        tapCounterArea.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentCount++;
                updateCounterDisplay();
                saveCurrentCount();
                triggerHapticFeedback(35);
            }
        });

        // Undo button (-1)
        btnUndo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentCount > 0) {
                    currentCount--;
                    updateCounterDisplay();
                    saveCurrentCount();
                    triggerHapticFeedback(25);
                }
            }
        });

        // Reset button with confirmation
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showResetConfirmationDialog();
            }
        });

        // Finish and save to Church Chronicle
        btnFinishSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSaveLiturgyDialog();
            }
        });

        // Open Chronicle activity
        btnOpenChronicle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(MainActivity.this, ChronicleActivity.class);
                startActivity(intent);
            }
        });
    }

    private void showResetConfirmationDialog() {
        openDialog = Dialogs.confirm(this, R.string.confirm_reset_title,
                getString(R.string.confirm_reset_msg, currentCount), R.string.confirm_reset_ok, new Runnable() {
                    @Override
                    public void run() {
                        currentCount = 0;
                        updateCounterDisplay();
                        saveCurrentCount();
                        triggerHapticFeedback(50);
                    }
                });
    }

    private void showSaveLiturgyDialog() {
        final Dialog dialog = Dialogs.create(this, R.layout.dialog_save_liturgy);
        openDialog = dialog;

        final TextView tvDialogCount = dialog.findViewById(R.id.tv_dialog_count);
        final TextView tvDialogDate = dialog.findViewById(R.id.tv_dialog_date);
        final EditText etFeastName = dialog.findViewById(R.id.et_feast_name);
        final EditText etNotes = dialog.findViewById(R.id.et_notes);

        Calendar cal = Calendar.getInstance();
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - 1;
        String dayName = SERBIAN_DAYS[dayOfWeek];
        SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy. HH:mm", Locale.getDefault());
        final String formattedDate = sdf.format(new Date());

        tvDialogCount.setText(String.valueOf(currentCount));
        tvDialogDate.setText(dayName + ", " + formattedDate);

        setupPreset(dialog, R.id.btn_preset_sunday, R.string.feast_preset_sunday, etFeastName);
        setupPreset(dialog, R.id.btn_preset_feast, R.string.feast_preset_feast, etFeastName);
        setupPreset(dialog, R.id.btn_preset_slava, R.string.feast_preset_slava, etFeastName);
        setupPreset(dialog, R.id.btn_preset_presanctified, R.string.feast_preset_presanctified, etFeastName);

        // Pre-select default feast based on Sunday or weekday
        etFeastName.setText(dayOfWeek == 0 ? R.string.feast_preset_sunday : R.string.feast_preset_feast);

        Button btnSaveEntry = dialog.findViewById(R.id.btn_save_entry);
        Button btnCancelEntry = dialog.findViewById(R.id.btn_cancel_entry);

        final String finalDayName = dayName;
        btnSaveEntry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String feast = etFeastName.getText().toString().trim();
                if (feast.isEmpty()) {
                    feast = getString(R.string.feast_preset_sunday);
                }
                String notes = etNotes.getText().toString().trim();

                LiturgyRecord record = new LiturgyRecord(
                        System.currentTimeMillis(),
                        formattedDate,
                        finalDayName,
                        feast,
                        currentCount,
                        notes
                );

                if (dbHelper.insertRecord(record) == -1) {
                    // Keep the count and the dialog so the user can try again
                    Toast.makeText(MainActivity.this, R.string.toast_save_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(MainActivity.this, R.string.toast_saved, Toast.LENGTH_SHORT).show();

                // Reset counter for next service
                currentCount = 0;
                updateCounterDisplay();
                saveCurrentCount();

                dialog.dismiss();

                // Open chronicle to show saved entry
                Intent intent = new Intent(MainActivity.this, ChronicleActivity.class);
                startActivity(intent);
            }
        });

        btnCancelEntry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        dialog.show();
    }

    /** A quick choice fills in the name, and is highlighted while the name matches it. */
    private void setupPreset(Dialog dialog, int buttonId, int nameId, final EditText etFeastName) {
        final Button button = dialog.findViewById(buttonId);
        final String name = getString(nameId);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etFeastName.setText(name);
                etFeastName.setSelection(name.length());
            }
        });
        etFeastName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                button.setSelected(name.equals(text.toString().trim()));
            }
        });
    }
}
