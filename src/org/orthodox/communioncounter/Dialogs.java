package org.orthodox.communioncounter;

import android.app.Activity;
import android.app.Dialog;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

/** Builds the app's dialogs so that they share one look and fit every screen width. */
final class Dialogs {

    private static final int SIDE_MARGIN_DP = 16;

    private Dialogs() {
    }

    static Dialog create(Activity activity, int layout) {
        Dialog dialog = new Dialog(activity, R.style.LiturgicalDialogTheme);
        dialog.setContentView(layout);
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
}
