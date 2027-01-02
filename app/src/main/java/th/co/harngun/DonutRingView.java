package th.co.harngun;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

final class DonutRingView extends View {
  final long[] values;
  final int[] colors;
  final String centerMain, centerSub;
  final int subColor;
  final boolean compact;

  DonutRingView(Context c, long[] values, String centerMain, String centerSub) {
    this(c, values, AppTheme.RING_COLORS, centerMain, centerSub, 0xff55635d, false);
  }

  DonutRingView(
      Context c,
      long[] values,
      int[] colors,
      String centerMain,
      String centerSub,
      int subColor,
      boolean compact) {
    super(c);
    this.values = values;
    this.colors = colors != null && colors.length > 0 ? colors : AppTheme.RING_COLORS;
    this.centerMain = centerMain;
    this.centerSub = centerSub;
    this.subColor = subColor;
    this.compact = compact;
  }

  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    float d = getResources().getDisplayMetrics().density;
    float stroke = (compact ? 11.5f : 14f) * d;
    float pad = (compact ? 6f : 8f) * d;
    float size = Math.min(getWidth(), getHeight()) - stroke - pad;
    if (size <= 0) return;
    float left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
    RectF oval = new RectF(left, top, left + size, top + size);
    Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    track.setStyle(Paint.Style.STROKE);
    track.setStrokeWidth(stroke);
    track.setColor(0xffedf3f0);
    canvas.drawOval(oval, track);
    long sum = 0;
    for (long v : values) if (v > 0) sum += v;
    if (sum > 0) {
      Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
      arc.setStyle(Paint.Style.STROKE);
      arc.setStrokeWidth(stroke);
      arc.setStrokeCap(Paint.Cap.ROUND);
      float start = -90f;
      int nonZero = 0;
      for (long v : values) if (v > 0) nonZero++;
      float gap = nonZero > 1 ? (compact ? 10f : 6f) : 0f;
      for (int i = 0; i < values.length; i++) {
        if (values[i] <= 0) continue;
        float rawSweep = 360f * values[i] / sum;
        float sweep = Math.max(3f, rawSweep - gap);
        arc.setColor(colors[i % colors.length]);
        canvas.drawArc(oval, start + gap / 2f, sweep, false, arc);
        start += rawSweep;
      }
    }
    Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    mainPaint.setColor(0xff141d1a);
    float mainSp =
        compact
            ? (centerMain.length() >= 10 ? 12.5f : centerMain.length() >= 8 ? 14f : 15.5f)
            : 21f;
    mainPaint.setTextSize(mainSp * d);
    mainPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    mainPaint.setTextAlign(Paint.Align.CENTER);
    float cy = getHeight() / 2f;
    boolean hasSub = centerSub != null && !centerSub.isEmpty();
    canvas.drawText(
        centerMain, getWidth() / 2f, cy + (hasSub ? (compact ? 2 * d : 4 * d) : 5 * d), mainPaint);
    if (hasSub) {
      Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
      subPaint.setColor(subColor);
      subPaint.setTextSize((compact ? 10.5f : 11.5f) * d);
      if (compact) subPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
      subPaint.setTextAlign(Paint.Align.CENTER);
      canvas.drawText(centerSub, getWidth() / 2f, cy + (compact ? 17 * d : 23 * d), subPaint);
    }
  }
}
