package org.orthodox.communioncounter.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import org.orthodox.communioncounter.model.LiturgyRecord;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SQLite Database Helper for the Holy Trinity Church Communion Chronicle.
 */
public class LiturgyDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "orthodox_records.db";
    private static final int DATABASE_VERSION = 2;

    public static final String TABLE_LITURGIES = "liturgy_records";
    public static final String COLUMN_ID = "id";
    public static final String COLUMN_TIMESTAMP = "timestamp";
    public static final String COLUMN_DATE_FORMATTED = "date_formatted";
    public static final String COLUMN_DAY_NAME = "day_name";
    public static final String COLUMN_FEAST_NAME = "feast_name";
    public static final String COLUMN_COUNT = "count";
    public static final String COLUMN_NOTES = "notes";
    public static final String COLUMN_CLOUD_ID = "cloud_id";
    /** 1 while the latest change has not reached the shared Chronicle. */
    public static final String COLUMN_UNSENT = "unsent";
    /** Deleted rows stay, hidden, so that the deletion can reach the other devices. */
    public static final String COLUMN_DELETED = "deleted";

    private static final String SQL_CREATE_TABLE =
            "CREATE TABLE " + TABLE_LITURGIES + " (" +
                    COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    COLUMN_TIMESTAMP + " INTEGER NOT NULL, " +
                    COLUMN_DATE_FORMATTED + " TEXT NOT NULL, " +
                    COLUMN_DAY_NAME + " TEXT, " +
                    COLUMN_FEAST_NAME + " TEXT NOT NULL, " +
                    COLUMN_COUNT + " INTEGER NOT NULL, " +
                    COLUMN_NOTES + " TEXT, " +
                    COLUMN_CLOUD_ID + " TEXT, " +
                    COLUMN_UNSENT + " INTEGER NOT NULL DEFAULT 1, " +
                    COLUMN_DELETED + " INTEGER NOT NULL DEFAULT 0" +
                    ");";

    private static final String SQL_CREATE_INDEX =
            "CREATE UNIQUE INDEX idx_cloud_id ON " + TABLE_LITURGIES + " (" + COLUMN_CLOUD_ID + ");";

    private static LiturgyDbHelper instance;

    /** One shared helper, so that the screens and the sync do not lock each other out. */
    public static synchronized LiturgyDbHelper get(Context context) {
        if (instance == null) {
            instance = new LiturgyDbHelper(context.getApplicationContext());
        }
        return instance;
    }

    private LiturgyDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(SQL_CREATE_TABLE);
        db.execSQL(SQL_CREATE_INDEX);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Never drop the table: it holds the church's only copy of the Chronicle.
        // When DATABASE_VERSION is raised, add an ALTER TABLE step here for each version.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE_LITURGIES + " ADD COLUMN " + COLUMN_CLOUD_ID + " TEXT");
            db.execSQL("ALTER TABLE " + TABLE_LITURGIES + " ADD COLUMN " + COLUMN_UNSENT + " INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE " + TABLE_LITURGIES + " ADD COLUMN " + COLUMN_DELETED + " INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE " + TABLE_LITURGIES + " SET " + COLUMN_CLOUD_ID + " = lower(hex(randomblob(16)))");
            db.execSQL(SQL_CREATE_INDEX);
        }
    }

    /**
     * Inserts a new liturgy communion entry into the database.
     * @return the row ID of the newly inserted row, or -1 on error
     */
    public long insertRecord(LiturgyRecord record) {
        ContentValues values = toValues(record);
        values.put(COLUMN_CLOUD_ID, UUID.randomUUID().toString());
        try {
            return getWritableDatabase().insert(TABLE_LITURGIES, null, values);
        } catch (SQLiteException e) {
            // The database could not be opened for writing, e.g. the storage is full
            Log.e("LiturgyDbHelper", "Could not save the record", e);
            return -1;
        }
    }

    /**
     * Retrieves all records ordered chronologically (newest first).
     */
    public List<LiturgyRecord> getAllRecords() {
        return query(COLUMN_DELETED + " = 0", COLUMN_TIMESTAMP + " DESC", null);
    }

    /** Returns records whose latest change, including a deletion, has not been sent yet. */
    public List<LiturgyRecord> getUnsentRecords(int limit) {
        return query(COLUMN_UNSENT + " = 1", COLUMN_ID, String.valueOf(limit));
    }

    public int countUnsentRecords() {
        return (int) DatabaseUtils.queryNumEntries(getReadableDatabase(), TABLE_LITURGIES, COLUMN_UNSENT + " = 1");
    }

    private List<LiturgyRecord> query(String where, String orderBy, String limit) {
        List<LiturgyRecord> records = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(TABLE_LITURGIES, null, where, null, null, null, orderBy, limit)) {
            while (cursor.moveToNext()) {
                LiturgyRecord record = new LiturgyRecord(
                        cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ID)),
                        cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_TIMESTAMP)),
                        cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_DATE_FORMATTED)),
                        cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_DAY_NAME)),
                        cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_FEAST_NAME)),
                        cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_COUNT)),
                        cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_NOTES)));
                record.setCloudId(cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLOUD_ID)));
                record.setDeleted(cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_DELETED)) == 1);
                records.add(record);
            }
        }
        return records;
    }

    private static ContentValues toValues(LiturgyRecord record) {
        ContentValues values = new ContentValues();
        values.put(COLUMN_TIMESTAMP, record.getTimestamp());
        values.put(COLUMN_DATE_FORMATTED, record.getDateFormatted());
        values.put(COLUMN_DAY_NAME, record.getDayName());
        values.put(COLUMN_FEAST_NAME, record.getFeastName());
        values.put(COLUMN_COUNT, record.getCount());
        values.put(COLUMN_NOTES, record.getNotes());
        return values;
    }

    /**
     * Hides a record by its row ID and leaves the deletion to be sent.
     */
    public boolean deleteRecord(long id) {
        ContentValues values = new ContentValues();
        values.put(COLUMN_DELETED, 1);
        values.put(COLUMN_UNSENT, 1);
        return getWritableDatabase().update(TABLE_LITURGIES, values, COLUMN_ID + " = ?",
                new String[]{String.valueOf(id)}) > 0;
    }

    /** Marks records as sent, except any that were deleted while they were being sent. */
    public void markSent(List<LiturgyRecord> records) {
        ContentValues values = new ContentValues();
        values.put(COLUMN_UNSENT, 0);
        for (LiturgyRecord record : records) {
            getWritableDatabase().update(TABLE_LITURGIES, values,
                    COLUMN_CLOUD_ID + " = ? AND " + COLUMN_DELETED + " = ?",
                    new String[]{record.getCloudId(), record.isDeleted() ? "1" : "0"});
        }
    }

    /**
     * Stores records from the shared Chronicle. A change made here that is still waiting to be sent wins.
     * @return whether anything on this device changed
     */
    public boolean applyShared(List<LiturgyRecord> records) {
        if (records.isEmpty()) return false;
        boolean changed = false;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (LiturgyRecord record : records) {
                ContentValues values = toValues(record);
                values.put(COLUMN_DELETED, record.isDeleted() ? 1 : 0);
                values.put(COLUMN_UNSENT, 0);
                String[] id = {record.getCloudId()};
                if (DatabaseUtils.queryNumEntries(db, TABLE_LITURGIES, COLUMN_CLOUD_ID + " = ?", id) == 0) {
                    values.put(COLUMN_CLOUD_ID, record.getCloudId());
                    db.insertOrThrow(TABLE_LITURGIES, null, values);
                    changed = true;
                } else {
                    changed |= db.update(TABLE_LITURGIES, values,
                            COLUMN_CLOUD_ID + " = ? AND " + COLUMN_UNSENT + " = 0", id) > 0;
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return changed;
    }

    /**
     * Statistics container for total summary figures.
     */
    public static class SummaryStats {
        public final int totalCommunicants;
        public final int totalLiturgies;
        public final double averagePerLiturgy;

        public SummaryStats(int totalCommunicants, int totalLiturgies, double averagePerLiturgy) {
            this.totalCommunicants = totalCommunicants;
            this.totalLiturgies = totalLiturgies;
            this.averagePerLiturgy = averagePerLiturgy;
        }
    }

    /**
     * Computes the aggregated statistics across all liturgies.
     */
    public SummaryStats getSummaryStats() {
        SQLiteDatabase db = this.getReadableDatabase();
        String query = "SELECT COUNT(*), SUM(" + COLUMN_COUNT + ") FROM " + TABLE_LITURGIES +
                " WHERE " + COLUMN_DELETED + " = 0";

        int totalLiturgies = 0;
        int totalCommunicants = 0;

        Cursor cursor = db.rawQuery(query, null);
        if (cursor != null && cursor.moveToFirst()) {
            totalLiturgies = cursor.getInt(0);
            totalCommunicants = cursor.getInt(1);
            cursor.close();
        }

        double average = totalLiturgies > 0 ? ((double) totalCommunicants / totalLiturgies) : 0.0;
        return new SummaryStats(totalCommunicants, totalLiturgies, average);
    }
}
