package th.co.harngun;

import static th.co.harngun.I18n.emptyOption;

import android.app.DatePickerDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.time.LocalDate;
import java.util.Arrays;

final class MaterialComponents {
  private final Main activity;

  MaterialComponents(Main activity) {
    this.activity = activity;
  }

  int dp(int v) {
    return Math.round(v * activity.getResources().getDisplayMetrics().density);
  }

  LinearLayout col() {
    LinearLayout l = new LinearLayout(activity);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(dp(16), dp(12), dp(16), dp(12));
    return l;
  }

  LinearLayout row() {
    LinearLayout l = new LinearLayout(activity);
    l.setOrientation(LinearLayout.HORIZONTAL);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  void style(View v, int color) {
    style(v, color, 22, 0);
  }

  void style(View v, int color, int radiusDp, int strokeColor) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radiusDp));
    if (strokeColor != 0) d.setStroke(Math.max(1, dp(1)), strokeColor);
    v.setBackground(d);
  }

  TextView line(LinearLayout l, String s, float size) {
    TextView t = new TextView(activity);
    t.setTextSize(size);
    t.setTextColor(0xff141d1a);
    t.setText(s);
    t.setPadding(dp(4), dp(5), dp(4), dp(5));
    l.addView(t, -1, -2);
    return t;
  }

  TextView muted(LinearLayout l, String s, float size) {
    TextView tv = line(l, s, size);
    tv.setTextColor(0xff55635d);
    return tv;
  }

  TextView badge(ViewGroup l, String text, int bg, int fg) {
    TextView tv = new TextView(activity);
    tv.setText(text);
    tv.setTextSize(12);
    tv.setTextColor(fg);
    tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tv.setPadding(dp(10), dp(4), dp(10), dp(4));
    style(tv, bg, 16, 0);
    if (l instanceof LinearLayout) {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
      lp.setMargins(0, 0, dp(6), 0);
      l.addView(tv, lp);
    } else {
      l.addView(tv, new ViewGroup.LayoutParams(-2, -2));
    }
    return tv;
  }

  Button button(LinearLayout l, String s, Runnable r) {
    return pillButton(l, s, 0xff006b5b, 0xffffffff, r);
  }

  Button tonalButton(LinearLayout l, String s, Runnable r) {
    return pillButton(l, s, 0xffcdeee4, 0xff005144, r);
  }

  Button subtleButton(LinearLayout l, String s, Runnable r) {
    return pillButton(l, s, 0xffe8f1ed, 0xff283530, r);
  }

  Button pillButton(LinearLayout l, String s, int bg, int fg, Runnable r) {
    Button b = new Button(activity);
    b.setText(s);
    b.setTextSize(13.5f);
    b.setPadding(dp(14), dp(10), dp(14), dp(10));
    b.setMinimumHeight(dp(42));
    b.setMinHeight(dp(42));
    b.setAllCaps(false);
    b.setTextColor(fg);
    b.setStateListAnimator(null);
    style(b, bg, 22, 0);
    b.setOnClickListener(v -> r.run());
    boolean horiz = l.getOrientation() == LinearLayout.HORIZONTAL;
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(horiz ? 0 : -1, -2, horiz ? 1 : 0);
    lp.setMargins(dp(3), dp(5), dp(3), dp(5));
    l.addView(b, lp);
    return b;
  }

  Button chipButton(LinearLayout l, String s, int bg, int fg, Runnable r) {
    Button b = new Button(activity);
    b.setText(s);
    b.setTextSize(13);
    b.setPadding(dp(14), dp(7), dp(14), dp(7));
    b.setMinimumHeight(dp(36));
    b.setMinHeight(dp(36));
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setAllCaps(false);
    b.setTextColor(fg);
    b.setStateListAnimator(null);
    style(b, bg, 18, bg == 0xffffffff ? 0xffdce6e2 : 0);
    b.setOnClickListener(v -> r.run());
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.setMargins(0, dp(3), dp(8), dp(3));
    l.addView(b, lp);
    return b;
  }

  void setStartIcon(TextView tv, int resId, int tintColor, int sizeDp) {
    android.graphics.drawable.Drawable d = activity.getDrawable(resId);
    if (d == null) return;
    d = d.mutate();
    d.setTint(tintColor);
    int px = dp(sizeDp);
    d.setBounds(0, 0, px, px);
    tv.setCompoundDrawablesRelative(d, null, null, null);
    tv.setCompoundDrawablePadding(dp(5));
    tv.setGravity(Gravity.CENTER_VERTICAL);
  }

  LinearLayout card() {
    LinearLayout c = col();
    style(c, 0xffffffff, 24, 0xffe3ece8);
    activity.body.addView(c, -1, -2);
    activity.body.addView(new View(activity), 1, dp(12));
    return c;
  }

  EditText field(LinearLayout l, String label, String value) {
    TextView lbl = line(l, label, 12.5f);
    lbl.setTextColor(0xff46534e);
    lbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    EditText e = new EditText(activity);
    e.setSingleLine();
    e.setText(value);
    e.setTextSize(16);
    e.setTextColor(0xff141d1a);
    e.setPadding(dp(12), dp(10), dp(12), dp(10));
    style(e, 0xffffffff, 14, 0xffd4e0db);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, 0, 0, dp(6));
    l.addView(e, lp);
    return e;
  }

  Spinner select(LinearLayout l, String title, String[] options, String current) {
    return select(l, title, options, null, current);
  }

  Spinner select(LinearLayout l, String title, String[] options, String[] labels, String current) {
    TextView lbl = line(l, title, 12.5f);
    lbl.setTextColor(0xff46534e);
    lbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    Spinner s = new Spinner(activity);
    setOptions(s, options, labels, current);
    style(s, 0xffffffff, 14, 0xffd4e0db);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
    lp.setMargins(0, 0, 0, dp(6));
    l.addView(s, lp);
    return s;
  }

  void setOptions(Spinner s, String[] options, String current) {
    setOptions(s, options, null, current);
  }

  void setOptions(Spinner s, String[] options, String[] customLabels, String current) {
    String[] labels = customLabels != null ? customLabels.clone() : options.clone();
    for (int i = 0; i < labels.length; i++) if (labels[i].isEmpty()) labels[i] = emptyOption();
    s.setAdapter(
        new ArrayAdapter<String>(activity, android.R.layout.simple_spinner_dropdown_item, labels));
    s.setSelection(Math.max(0, Arrays.asList(options).indexOf(current)));
  }

  String str(EditText e) {
    return e.getText().toString().trim();
  }

  void toast(String s) {
    Toast.makeText(activity, s, Toast.LENGTH_LONG).show();
  }

  void chooseDate(EditText date) {
    LocalDate day;
    try {
      day = LocalDate.parse(str(date));
    } catch (Exception e) {
      day = LocalDate.now();
    }
    new DatePickerDialog(
            activity,
            (v, y, m, d) -> date.setText(LocalDate.of(y, m + 1, d).toString()),
            day.getYear(),
            day.getMonthValue() - 1,
            day.getDayOfMonth())
        .show();
  }

  TextView m3Chip(FlowLayout parent, String label, boolean active, Runnable onClick) {
    TextView tv = new TextView(activity);
    tv.setText((active ? "✓ " : "") + label);
    tv.setTextSize(12.5f);
    tv.setTextColor(active ? 0xff005144 : 0xff3f4d47);
    tv.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    tv.setPadding(dp(12), dp(7), dp(12), dp(7));
    style(tv, active ? 0xffcdeee4 : 0xfff4f8f6, 18, active ? 0xff006b5b : 0xffdce6e2);
    tv.setOnClickListener(v -> onClick.run());
    parent.addView(tv);
    return tv;
  }

  LinearLayout sheetCard(LinearLayout parent) {
    LinearLayout c = col();
    style(c, 0xffffffff, 24, 0xffe3ece8);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, 0, 0, dp(12));
    parent.addView(c, lp);
    return c;
  }
}
