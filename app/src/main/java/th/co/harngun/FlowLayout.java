package th.co.harngun;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

final class FlowLayout extends ViewGroup {
  final int hGap = Math.round(6 * getResources().getDisplayMetrics().density),
      vGap = Math.round(6 * getResources().getDisplayMetrics().density);

  FlowLayout(Context c) {
    super(c);
  }

  protected void onMeasure(int wSpec, int hSpec) {
    int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
    int x = 0, y = 0, rowH = 0;
    for (int i = 0; i < getChildCount(); i++) {
      View ch = getChildAt(i);
      if (ch.getVisibility() == GONE) continue;
      measureChild(
          ch,
          MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
          MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
      int cw = ch.getMeasuredWidth(), cH = ch.getMeasuredHeight();
      if (x > 0 && x + cw > maxW) {
        y += rowH + vGap;
        x = 0;
        rowH = 0;
      }
      x += cw + hGap;
      rowH = Math.max(rowH, cH);
    }
    setMeasuredDimension(
        MeasureSpec.getSize(wSpec),
        resolveSize(y + rowH + getPaddingTop() + getPaddingBottom(), hSpec));
  }

  protected void onLayout(boolean changed, int l, int t, int r, int b) {
    int maxW = r - l - getPaddingLeft() - getPaddingRight();
    int x = getPaddingLeft(), y = getPaddingTop(), rowH = 0;
    for (int i = 0; i < getChildCount(); i++) {
      View ch = getChildAt(i);
      if (ch.getVisibility() == GONE) continue;
      int cw = ch.getMeasuredWidth(), cH = ch.getMeasuredHeight();
      if (x > getPaddingLeft() && x + cw > getPaddingLeft() + maxW) {
        y += rowH + vGap;
        x = getPaddingLeft();
        rowH = 0;
      }
      ch.layout(x, y, x + cw, y + cH);
      x += cw + hGap;
      rowH = Math.max(rowH, cH);
    }
  }
}
