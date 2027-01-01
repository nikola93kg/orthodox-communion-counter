package org.orthodox.communioncounter;

import android.app.Activity;
import android.app.Dialog;
import android.util.DisplayMetrics;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.orthodox.communioncounter.cloud.ChronicleSync;

/** Builds the app's dialogs so that they share one look and fit every screen width. */
final class Dialogs {

    private static final int SIDE_MARGIN_DP = 16;

    private Dialogs() {
    }

    static Dialog create(Activity activity, int layout) {
        Dialog dialog = new Dialog(activity, R.style.LiturgicalDialogTheme);
        dialog.setContentView(layout);
        Fonts.apply(dialog.findViewById(android.R.id.content));
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        fitWidth(dialog);
        return dialog;
    }

    /** Call again after a rotation. */
    static void fitWidth(Dialog dialog) {
        DisplayMetrics metrics = dialog.getContext().getResources().getDisplayMetrics();
        int available = metrics.widthPixels - (int) (2 * SIDE_MARGIN_DP * metrics.density);
        int width = Math.min(available, dialog.getContext().getResources().getDimensionPixelSize(R.dimen.dialog_width));
        dialog.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    static Dialog confirm(Activity activity, int title, String message, int confirmText, final Runnable onConfirm) {
        final Dialog dialog = create(activity, R.layout.dialog_confirm);
        ((TextView) dialog.findViewById(R.id.tv_confirm_title)).setText(title);
        ((TextView) dialog.findViewById(R.id.tv_confirm_message)).setText(message);
        Button ok = dialog.findViewById(R.id.btn_confirm_ok);
        ok.setText(confirmText);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                onConfirm.run();
            }
        });
        dialog.findViewById(R.id.btn_confirm_cancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        dialog.show();
        return dialog;
    }

    /** Asks for the church code. The dialog closes by itself once the code is accepted. */
    static Dialog askForCode(final Activity activity) {
        final Dialog dialog = create(activity, R.layout.dialog_code);
        final EditText etCode = dialog.findViewById(R.id.et_code);
        final TextView tvError = dialog.findViewById(R.id.tv_code_error);
        final Button btnConnect = dialog.findViewById(R.id.btn_code_connect);
        btnConnect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String code = etCode.getText().toString().trim();
                if (TextUtils.isEmpty(code)) return;
                btnConnect.setEnabled(false);
                btnConnect.setText(R.string.code_connecting);
                tvError.setVisibility(View.GONE);
                ChronicleSync.get(activity).connect(code, new ChronicleSync.ConnectCallback() {
                    @Override
                    public void onResult(ChronicleSync.ConnectResult result) {
                        if (!dialog.isShowing()) return;
                        if (result == ChronicleSync.ConnectResult.CONNECTED) {
                            dialog.dismiss();
                            return;
                        }
                        btnConnect.setEnabled(true);
                        btnConnect.setText(R.string.code_connect);
                        tvError.setText(result == ChronicleSync.ConnectResult.WRONG_CODE ? R.string.code_wrong
                                : result == ChronicleSync.ConnectResult.OFFLINE ? R.string.code_offline
                                : R.string.code_failed);
                        tvError.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
        dialog.findViewById(R.id.btn_code_later).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        dialog.show();
        return dialog;
    }
}
