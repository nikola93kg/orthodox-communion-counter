package org.orthodox.communioncounter;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Applies the app's own Cyrillic font, since XML can name a bundled font only from Android 8.
 * Large numbers, tagged "number" in the styles, keep the system serif font.
 */
final class Fonts {

    private static Typeface regular;
    private static Typeface bold;
    private static Typeface italic;

    private Fonts() {
    }

    static Typeface regular(Context context) {
        if (regular == null) {
            regular = Typeface.createFromAsset(context.getAssets(), "fonts/Philosopher-Regular.ttf");
            bold = Typeface.createFromAsset(context.getAssets(), "fonts/Philosopher-Bold.ttf");
            italic = Typeface.createFromAsset(context.getAssets(), "fonts/Philosopher-Italic.ttf");
        }
        return regular;
    }

    static void apply(View view) {
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                apply(group.getChildAt(i));
            }
        } else if (view instanceof TextView && !"number".equals(view.getTag())) {
            TextView text = (TextView) view;
            Typeface normal = regular(view.getContext());
            Typeface current = text.getTypeface();
            text.setTypeface(current == null ? normal : current.isBold() ? bold : current.isItalic() ? italic : normal);
        }
    }
}
