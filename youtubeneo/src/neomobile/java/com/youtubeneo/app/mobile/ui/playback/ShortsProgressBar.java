package com.youtubeneo.app.mobile.ui.playback;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * Thin Shorts progress indicator, like the native YouTube Shorts player: a red played segment
 * with a red dot at the current position over a translucent light track. No touch handling.
 * Height comes from the layout (12dp); the line itself is 3dp and centred.
 */
public class ShortsProgressBar extends View {
    private static final int TRACK_COLOR = 0x99FFFFFF;
    private static final int PLAYED_COLOR = 0xFFFF0000;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mLineHeight;
    private final float mDotRadius;
    private float mProgress; // 0..1

    public ShortsProgressBar(Context context) {
        this(context, null);
    }

    public ShortsProgressBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ShortsProgressBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mPaint.setStyle(Paint.Style.FILL);
        float density = context.getResources().getDisplayMetrics().density;
        mLineHeight = 3f * density;
        mDotRadius = 5f * density;
    }

    public void setProgress(float progress) {
        float clamped = progress < 0f ? 0f : (progress > 1f ? 1f : progress);
        if (clamped == mProgress) {
            return;
        }
        mProgress = clamped;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float cy = h / 2f;
        float halfLine = Math.min(mLineHeight, h) / 2f;
        mPaint.setColor(TRACK_COLOR);
        canvas.drawRect(0f, cy - halfLine, w, cy + halfLine, mPaint);

        float radius = Math.min(mDotRadius, w / 2f);
        float dotX = mProgress * w;
        if (dotX < radius) {
            dotX = radius;
        } else if (dotX > w - radius) {
            dotX = w - radius;
        }
        mPaint.setColor(PLAYED_COLOR);
        if (dotX > 0f) {
            canvas.drawRect(0f, cy - halfLine, dotX, cy + halfLine, mPaint);
        }
        canvas.drawCircle(dotX, cy, radius, mPaint);
    }
}
