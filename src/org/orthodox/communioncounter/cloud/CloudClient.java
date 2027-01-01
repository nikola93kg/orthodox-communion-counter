package org.orthodox.communioncounter.cloud;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.orthodox.communioncounter.model.LiturgyRecord;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Talks to Firebase over its REST API, so that the app needs no libraries. Blocks; never call it on the main thread. */
class CloudClient {

    /** The one shared account. The church code is its password. */
    private static final String ACCOUNT = "letopis@example.com";
    private static final String COLLECTION = "liturgies";
    private static final int PAGE_SIZE = 500;
    private static final int TIMEOUT_MS = 20000;

    static String signInUrl = "https://identitytoolkit.googleapis.com/v1/";
    static String tokenUrl = "https://securetoken.googleapis.com/v1/";
    static String firestoreUrl = "https://firestore.googleapis.com/v1/";

    /** The server answered, but with an error. */
    static class ServerException extends IOException {
        final int status;

        ServerException(int status, String body) {
            super("HTTP " + status + ": " + body);
            this.status = status;
        }
    }

    /** The code is wrong, or it was changed after this device connected. */
    static class CodeRejectedException extends IOException {
        CodeRejectedException(Throwable cause) {
            super(cause);
        }
    }

    static class Page {
        final List<LiturgyRecord> records = new ArrayList<>();
        String lastUpdated;
        String readTime;
        boolean last;
    }

    private final String apiKey;
    private final String database;
    private String idToken;
    private long idTokenExpires;

    CloudClient(String projectId, String apiKey) {
        this.apiKey = apiKey;
        this.database = "projects/" + projectId + "/databases/(default)/documents";
    }

    /** Checks the code and returns the long-lived token that keeps this device connected. */
    String signIn(String code) throws IOException, JSONException {
        JSONObject body = new JSONObject()
                .put("email", ACCOUNT)
                .put("password", code)
                .put("returnSecureToken", true);
        try {
            JSONObject reply = new JSONObject(post(signInUrl + "accounts:signInWithPassword?key=" + apiKey,
                    "application/json", body.toString(), null));
            rememberIdToken(reply.getString("idToken"), reply.getLong("expiresIn"));
            return reply.getString("refreshToken");
        } catch (ServerException e) {
            String message = e.getMessage();
            if (message.contains("INVALID_LOGIN_CREDENTIALS") || message.contains("INVALID_PASSWORD")) {
                throw new CodeRejectedException(e);
            }
            throw e;
        }
    }

    void authorize(String refreshToken) throws IOException, JSONException {
        if (idToken != null && System.currentTimeMillis() < idTokenExpires) return;
        try {
            JSONObject reply = new JSONObject(post(tokenUrl + "token?key=" + apiKey,
                    "application/x-www-form-urlencoded",
                    "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refreshToken, "UTF-8"), null));
            rememberIdToken(reply.getString("id_token"), reply.getLong("expires_in"));
        } catch (ServerException e) {
            String message = e.getMessage();
            if (message.contains("TOKEN_EXPIRED") || message.contains("INVALID_REFRESH_TOKEN")
                    || message.contains("USER_NOT_FOUND") || message.contains("USER_DISABLED")) {
                throw new CodeRejectedException(e);
            }
            throw e;
        }
    }

    private void rememberIdToken(String token, long expiresInSeconds) {
        idToken = token;
        idTokenExpires = System.currentTimeMillis() + (expiresInSeconds - 300) * 1000;
    }

    /** Creates or updates the records in one all-or-nothing step. */
    void push(List<LiturgyRecord> records) throws IOException, JSONException {
        JSONArray writes = new JSONArray();
        for (LiturgyRecord r : records) {
            JSONObject fields = new JSONObject()
                    .put("timestamp", integer(r.getTimestamp()))
                    .put("date", string(r.getDateFormatted()))
                    .put("day", string(r.getDayName()))
                    .put("feast", string(r.getFeastName()))
                    .put("count", integer(r.getCount()))
                    .put("notes", string(r.getNotes()))
                    .put("deleted", new JSONObject().put("booleanValue", r.isDeleted()));
            JSONObject serverTime = new JSONObject()
                    .put("fieldPath", "updated")
                    .put("setToServerValue", "REQUEST_TIME");
            writes.put(new JSONObject()
                    .put("update", new JSONObject()
                            .put("name", database + "/" + COLLECTION + "/" + r.getCloudId())
                            .put("fields", fields))
                    .put("updateTransforms", new JSONArray().put(serverTime)));
        }
        post(firestoreUrl + database + ":commit", "application/json",
                new JSONObject().put("writes", writes).toString(), idToken);
    }

    /** Returns records changed at or after the given server time, oldest change first. */
    Page pull(String since) throws IOException, JSONException {
        JSONObject updated = new JSONObject().put("fieldPath", "updated");
        JSONObject query = new JSONObject()
                .put("from", new JSONArray().put(new JSONObject().put("collectionId", COLLECTION)))
                .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                        .put("field", updated)
                        .put("op", "GREATER_THAN_OR_EQUAL")
                        .put("value", new JSONObject().put("timestampValue", since))))
                .put("orderBy", new JSONArray().put(new JSONObject().put("field", updated)))
                .put("limit", PAGE_SIZE);
        JSONArray rows = new JSONArray(post(firestoreUrl + database + ":runQuery", "application/json",
                new JSONObject().put("structuredQuery", query).toString(), idToken));

        Page page = new Page();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            page.readTime = row.optString("readTime", page.readTime);
            JSONObject document = row.optJSONObject("document");
            if (document == null) continue;

            String name = document.getString("name");
            JSONObject fields = document.getJSONObject("fields");
            LiturgyRecord r = new LiturgyRecord(
                    Long.parseLong(value(fields, "timestamp", "integerValue", "0")),
                    value(fields, "date", "stringValue", ""),
                    value(fields, "day", "stringValue", ""),
                    value(fields, "feast", "stringValue", ""),
                    Integer.parseInt(value(fields, "count", "integerValue", "0")),
                    value(fields, "notes", "stringValue", ""));
            r.setCloudId(name.substring(name.lastIndexOf('/') + 1));
            r.setDeleted(Boolean.parseBoolean(value(fields, "deleted", "booleanValue", "false")));
            page.records.add(r);
            page.lastUpdated = value(fields, "updated", "timestampValue", since);
        }
        page.last = page.records.size() < PAGE_SIZE;
        return page;
    }

    private static String value(JSONObject fields, String name, String type, String fallback) {
        JSONObject field = fields.optJSONObject(name);
        return field == null ? fallback : field.optString(type, fallback);
    }

    private static JSONObject string(String value) throws JSONException {
        return new JSONObject().put("stringValue", value == null ? "" : value);
    }

    private static JSONObject integer(long value) throws JSONException {
        return new JSONObject().put("integerValue", String.valueOf(value));
    }

    private static String post(String url, String contentType, String body, String token) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", contentType);
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if (status >= 400) throw new ServerException(status, read(connection.getErrorStream()));
            return read(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}
