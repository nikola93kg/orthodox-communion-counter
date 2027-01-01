package org.orthodox.communioncounter;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/**
 * The large tap panel, with the church behind the count. In portrait the panel is arched like an icon
 * niche; in landscape it is a plain rounded rectangle, so that it fills the screen.
 * Everything is sized from the view's own bounds, so it fits any phone or tablet.
 */
public class CounterView extends View {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint countPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path frame = new Path();
    private final Path innerFrame = new Path();
    private final RectF imageBounds = new RectF();
    private final Bitmap church;
    private final float dp;
    private final float sp;
    private final int gold;
    private final int muted;
    private final int background;

    private int count;

    public CounterView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        sp = getResources().getDisplayMetrics().scaledDensity;
        gold = getResources().getColor(R.color.gold_primary);
        muted = getResources().getColor(R.color.parchment_muted);
        background = getResources().getColor(R.color.liturgical_burgundy);

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        church = BitmapFactory.decodeResource(getResources(), R.drawable.bg_church_watermark, options);

        linePaint.setStyle(Paint.Style.STROKE);
        countPaint.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        countPaint.setTextAlign(Paint.Align.CENTER);
        countPaint.setColor(getResources().getColor(R.color.gold_bright));
        labelPaint.setTypeface(Fonts.regular(context));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        setCount(0);
    }

    public void setCount(int count) {
        this.count = count;
        setContentDescription(getResources().getString(R.string.counter_description, count));
        invalidate();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        buildFrame(frame, w, h, dp);
        buildFrame(innerFrame, w, h, 7 * dp);

        // Show the full height of the church. The picture's sides fade into the panel color.
        float scale = (float) h / church.getHeight();
        float halfW = church.getWidth() * scale / 2;
        float halfH = church.getHeight() * scale / 2;
        imageBounds.set(w / 2f - halfW, h / 2f - halfH, w / 2f + halfW, h / 2f + halfH);
    }

    private void buildFrame(Path path, int w, int h, float inset) {
        float bottom = Math.max(24 * dp - inset, 0);
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        float top = wide ? bottom : Math.min(w / 2f, h * 0.42f) - inset;
        path.reset();
        path.addRoundRect(new RectF(inset, inset, w - inset, h - inset),
                new float[]{top, top, top, top, bottom, bottom, bottom, bottom}, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();

        canvas.save();
        canvas.clipPath(frame);
        fillPaint.setColor(background);
        canvas.drawPaint(fillPaint);
        canvas.drawBitmap(church, null, imageBounds, imagePaint);
        if (isPressed()) {
            fillPaint.setColor(0x1FF3E5AB);
            canvas.drawPaint(fillPaint);
        }
        canvas.restore();

        linePaint.setColor(gold);
        linePaint.setStrokeCap(Paint.Cap.BUTT);
        linePaint.setStrokeWidth((isFocused() ? 4 : 2) * dp);
        canvas.drawPath(frame, linePaint);
        linePaint.setAlpha(90);
        linePaint.setStrokeWidth(dp);
        canvas.drawPath(innerFrame, linePaint);

        // Room for three digits is always reserved, so the size does not jump at 10 or 100
        String digits = String.valueOf(count);
        String widest = digits.length() > 3 ? digits : "000";
        countPaint.setTextSize(100);
        float fitWidth = 100 * (w * 0.66f) / countPaint.measureText(widest);
        float size = Math.min(fitWidth, h * 0.46f);
        countPaint.setTextSize(size);

        float digitHeight = size * 0.72f;
        float baseline = h * 0.54f + digitHeight / 2;
        canvas.drawText(digits, w / 2f, baseline, countPaint);

        float crossHeight = Math.min(h * 0.12f, 64 * dp);
        drawCross(canvas, w / 2f, baseline - digitHeight - h * 0.06f - crossHeight, crossHeight);

        labelPaint.setColor(muted);
        labelPaint.setTextSize(Math.min(Math.max(18 * sp, size * 0.15f), h * 0.11f));
        float labelBaseline = baseline + labelPaint.getTextSize() * 1.9f;
        canvas.drawText(getResources().getString(R.string.communicants_label), w / 2f, labelBaseline, labelPaint);

        if (count == 0) {
            float gap = labelPaint.getTextSize() * 0.6f;
            String hint = getResources().getString(R.string.tap_hint);
            labelPaint.setTextSize(14 * sp);
            labelPaint.setTextSize(14 * sp * Math.min(1, w * 0.84f / labelPaint.measureText(hint)));
            float hintBaseline = labelBaseline + gap + labelPaint.getTextSize();
            if (hintBaseline < h - 16 * dp) {
                canvas.drawText(hint, w / 2f, hintBaseline, labelPaint);
            }
        }
    }

    /** Three-bar Orthodox cross, drawn because not every phone has the ☦ character. */
    private void drawCross(Canvas canvas, float x, float top, float height) {
        linePaint.setColor(gold);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeWidth(height * 0.09f);
        canvas.drawLine(x, top, x, top + height, linePaint);
        canvas.drawLine(x - height * 0.14f, top + height * 0.17f, x + height * 0.14f, top + height * 0.17f, linePaint);
        canvas.drawLine(x - height * 0.29f, top + height * 0.36f, x + height * 0.29f, top + height * 0.36f, linePaint);
        canvas.drawLine(x - height * 0.17f, top + height * 0.64f, x + height * 0.17f, top + height * 0.78f, linePaint);
    }
}
