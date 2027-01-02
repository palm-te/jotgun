package th.co.harngun;

import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

final class SwipeLinearLayout extends LinearLayout {
  final int touchSlop;
  final float maxShift, triggerDist;
  final java.util.function.IntPredicate onSwipe;
  final Runnable onTap;
  float startRawX, startRawY;
  boolean locked;

  SwipeLinearLayout(Context c, java.util.function.IntPredicate onSwipe, Runnable onTap) {
    super(c);
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    float d = c.getResources().getDisplayMetrics().density;
    this.touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
    this.maxShift = 48 * d;
    this.triggerDist = 40 * d;
    this.onSwipe = onSwipe;
    this.onTap = onTap;
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent ev) {
    int act = ev.getActionMasked();
    if (act == MotionEvent.ACTION_DOWN) {
      startRawX = ev.getRawX();
      startRawY = ev.getRawY();
      locked = false;
      return false;
    } else if (act == MotionEvent.ACTION_MOVE) {
      float dx = ev.getRawX() - startRawX;
      float dy = ev.getRawY() - startRawY;
      if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
        locked = true;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
      }
      return false;
    } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
      locked = false;
      return false;
    }
    return false;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }

  @Override
  public boolean onTouchEvent(MotionEvent ev) {
    int act = ev.getActionMasked();
    if (act == MotionEvent.ACTION_DOWN) {
      startRawX = ev.getRawX();
      startRawY = ev.getRawY();
      locked = false;
      return true;
    } else if (act == MotionEvent.ACTION_MOVE) {
      float dx = ev.getRawX() - startRawX;
      float dy = ev.getRawY() - startRawY;
      if (!locked && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
        locked = true;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
      }
      if (locked) {
        setTranslationX(Math.max(-maxShift, Math.min(maxShift, dx * 0.35f)));
        return true;
      }
      return true;
    } else if (act == MotionEvent.ACTION_UP) {
      float dx = ev.getRawX() - startRawX;
      float dy = ev.getRawY() - startRawY;
      if (locked) {
        locked = false;
        boolean changed = false;
        if (Math.abs(dx) > triggerDist) {
          performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
          if (onSwipe != null) changed = onSwipe.test(dx > 0 ? -1 : 1);
        }
        if (!changed) animate().translationX(0f).setDuration(140).start();
        return true;
      }
      if (getTranslationX() != 0f) animate().translationX(0f).setDuration(140).start();
      if (Math.abs(dx) <= touchSlop && Math.abs(dy) <= touchSlop) {
        performClick();
        if (onTap != null) onTap.run();
      }
      return true;
    } else if (act == MotionEvent.ACTION_CANCEL) {
      locked = false;
      animate().translationX(0f).setDuration(120).start();
      return true;
    }
    return super.onTouchEvent(ev);
  }
}
