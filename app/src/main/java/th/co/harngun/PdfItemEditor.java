package th.co.harngun;

import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.Statements;
import static th.co.harngun.Rules.cents;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PdfItemEditor {
  private final Main activity;

  PdfItemEditor(Main activity) {
    this.activity = activity;
  }

  void editPdfStatementItem(
      Statements.MatchResult mr,
      List<String> ids,
      List<String> groupCats,
      Map<Statements.MatchResult, Set<String>> itemSplits,
      Map<Statements.MatchResult, String> itemCustomSplits,
      Runnable onSaved) {
    Dialog dlg = new Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar);
    if (dlg.getWindow() != null)
      dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

    LinearLayout root = new LinearLayout(activity);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0xfff4f8f6);
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          view.setPadding(
              insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });

    LinearLayout topBar = activity.ui.row();
    topBar.setPadding(
        activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(14), activity.ui.dp(10));
    TextView backBtn = new TextView(activity);
    backBtn.setText("←");
    backBtn.setTextSize(18);
    backBtn.setTextColor(0xff005144);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    activity.ui.style(backBtn, 0xffe6f1ec, 18, 0);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp =
        new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
    bLp.setMargins(0, 0, activity.ui.dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout tCol = new LinearLayout(activity);
    tCol.setOrientation(LinearLayout.VERTICAL);
    TextView hTitle = new TextView(activity);
    hTitle.setText(t("แก้ไขรายการ", "Edit entry"));
    hTitle.setTextSize(17.5f);
    hTitle.setTextColor(0xff141d1a);
    hTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tCol.addView(hTitle, -1, -2);
    TextView hSub = new TextView(activity);
    hSub.setText(t("ตรวจข้อมูลก่อนบันทึก", "Check before saving"));
    hSub.setTextSize(11.5f);
    hSub.setTextColor(0xff55635d);
    tCol.addView(hSub, -1, -2);
    topBar.addView(tCol, new LinearLayout.LayoutParams(0, -2, 1));
    activity.ui.badge(
        topBar,
        mr.item.cardBrand.isEmpty() ? t("บัตรเครดิต", "Credit card") : mr.item.cardBrand,
        0xffefe8fb,
        0xff6246b0);
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(activity);
    LinearLayout l = activity.ui.col();
    l.setPadding(activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(14));
    sv.addView(l);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // Card 1: Title, Amount, Category, Date
    LinearLayout coreCard = activity.ui.sheetCard(l);
    EditText title = activity.ui.field(coreCard, t("ชื่อรายการ", "Title"), mr.item.description);
    title.setHint(t("เช่น กาแฟ, ซื้อของเข้าบ้าน", "e.g. Coffee, Groceries"));

    TextView amtLbl = activity.ui.line(coreCard, t("ยอดเงิน", "Amount"), 12.5f);
    amtLbl.setTextColor(0xff46534e);
    amtLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    LinearLayout amtWrap = activity.ui.row();
    amtWrap.setPadding(
        activity.ui.dp(12), activity.ui.dp(4), activity.ui.dp(12), activity.ui.dp(4));
    activity.ui.style(amtWrap, 0xfff7faf8, 16, 0xffd9e5e0);
    TextView bahtPrefix = new TextView(activity);
    bahtPrefix.setText("฿");
    bahtPrefix.setTextSize(20);
    bahtPrefix.setTextColor(0xff006b5b);
    bahtPrefix.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    bahtPrefix.setPadding(0, 0, activity.ui.dp(8), 0);
    amtWrap.addView(bahtPrefix, -2, -2);
    EditText amount = new EditText(activity);
    amount.setSingleLine();
    amount.setText(mr.item.amount);
    amount.setHint("0.00");
    amount.setTextSize(22);
    amount.setTextColor(0xff141d1a);
    amount.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    amount.setBackground(null);
    amount.setPadding(0, activity.ui.dp(6), 0, activity.ui.dp(6));
    amount.setInputType(8194);
    amtWrap.addView(amount, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams amtLp = new LinearLayout.LayoutParams(-1, -2);
    amtLp.setMargins(0, 0, 0, activity.ui.dp(8));
    coreCard.addView(amtWrap, amtLp);

    List<String> choices = new ArrayList<>(groupCats);
    String[] selectedCat = {mr.item.category};
    if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0])) choices.add(selectedCat[0]);
    TextView catLbl = activity.ui.line(coreCard, t("หมวดหมู่", "Category"), 12.5f);
    catLbl.setTextColor(0xff46534e);
    catLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout catChips = new FlowLayout(activity);
    catChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(6));
    coreCard.addView(catChips, -1, -2);
    Runnable[] renderCats = {null};
    renderCats[0] =
        () -> {
          catChips.removeAllViews();
          for (String cName : choices) {
            boolean act = cName.equals(selectedCat[0]);
            activity.ui.m3Chip(
                catChips,
                cName,
                act,
                () -> {
                  selectedCat[0] = act ? "" : cName;
                  renderCats[0].run();
                });
          }
        };
    renderCats[0].run();

    String[] dateIso = {mr.item.date.isEmpty() ? LocalDate.now().toString() : mr.item.date};
    TextView dateLbl = activity.ui.line(coreCard, t("วันที่", "Date"), 12.5f);
    dateLbl.setTextColor(0xff46534e);
    dateLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    LinearLayout dateRow = activity.ui.row();
    dateRow.setPadding(
        activity.ui.dp(14), activity.ui.dp(10), activity.ui.dp(10), activity.ui.dp(10));
    activity.ui.style(dateRow, 0xfff7faf8, 16, 0xffd9e5e0);
    TextView dateDisplay = new TextView(activity);
    dateDisplay.setText(activity.fmt.formatDisplayDate(dateIso[0]));
    dateDisplay.setTextSize(15);
    dateDisplay.setTextColor(0xff141d1a);
    dateDisplay.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dateRow.addView(dateDisplay, new LinearLayout.LayoutParams(0, -2, 1));
    activity.ui.badge(dateRow, t("เปลี่ยน", "Change"), 0xffe6f4ef, 0xff006b5b);
    dateRow.setOnClickListener(
        v -> {
          LocalDate day;
          try {
            day = LocalDate.parse(dateIso[0]);
          } catch (Exception ex) {
            day = LocalDate.now();
          }
          new DatePickerDialog(
                  activity,
                  (view, y, m, d) -> {
                    dateIso[0] = LocalDate.of(y, m + 1, d).toString();
                    dateDisplay.setText(activity.fmt.formatDisplayDate(dateIso[0]));
                  },
                  day.getYear(),
                  day.getMonthValue() - 1,
                  day.getDayOfMonth())
              .show();
        });
    coreCard.addView(dateRow, -1, -2);

    // Card 2: Split (4 modes when multiple members)
    SplitController[] pdfSplitCtrl = {null};
    if (ids.size() > 1 && !mr.item.isPayment && !mr.item.isCredit) {
      LinearLayout splitCard = activity.ui.sheetCard(l);
      String existingItemSplit = itemCustomSplits.get(mr);
      if (existingItemSplit == null || existingItemSplit.isEmpty()) {
        Set<String> eqSet =
            itemSplits.containsKey(mr) && !itemSplits.get(mr).isEmpty()
                ? itemSplits.get(mr)
                : new LinkedHashSet<>(ids);
        StringBuilder sb = new StringBuilder();
        for (String mId : ids) {
          if (eqSet.contains(mId)) {
            if (sb.length() > 0) sb.append(',');
            sb.append(mId);
          }
        }
        existingItemSplit = sb.toString();
      }
      pdfSplitCtrl[0] =
          new SplitController(
              activity,
              splitCard,
              ids,
              mr.item.cents,
              existingItemSplit,
              () -> {
                try {
                  return cents(activity.ui.str(amount));
                } catch (Exception ignored) {
                  return 0L;
                }
              });
    }

    // Card 3: Note
    LinearLayout noteCard = activity.ui.sheetCard(l);
    EditText note = activity.ui.field(noteCard, t("หมายเหตุ", "Note"), mr.item.note);
    note.setHint(t("เพิ่มโน้ตสั้น ๆ...", "Add a short note..."));

    amount.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            if (pdfSplitCtrl[0] != null) pdfSplitCtrl[0].updateMath();
          }
        });

    View divider = new View(activity);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, activity.ui.dp(1)));
    LinearLayout bottomBar = activity.ui.row();
    bottomBar.setBackgroundColor(0xffffffff);
    bottomBar.setPadding(
        activity.ui.dp(14), activity.ui.dp(10), activity.ui.dp(14), activity.ui.dp(12));
    Button cancelBtn = activity.ui.subtleButton(bottomBar, t("ยกเลิก", "Cancel"), dlg::dismiss);
    cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams())
        .setMargins(0, 0, activity.ui.dp(8), 0);
    activity.ui.button(
        bottomBar,
        t("บันทึก", "Save"),
        () -> {
          try {
            LocalDate day = LocalDate.parse(dateIso[0]);
            if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
            String newTitle = activity.ui.str(title);
            String newNote = activity.ui.str(note);
            if (newTitle.isEmpty() || newTitle.length() > 200 || newNote.length() > 2000)
              throw new Exception();
            long newCents = cents(activity.ui.str(amount));
            if (newCents <= 0) throw new Exception();
            String builtSplit = "";
            if (pdfSplitCtrl[0] != null) {
              String[] splitErr = {""};
              builtSplit = pdfSplitCtrl[0].buildSplitOrError(newCents, splitErr);
              if (builtSplit.isEmpty()) {
                activity.ui.toast(splitErr[0]);
                return;
              }
            }
            mr.item.description = newTitle;
            mr.item.cents = newCents;
            mr.item.amount = java.math.BigDecimal.valueOf(newCents, 2).toPlainString();
            mr.item.date = day.toString();
            mr.item.category = selectedCat[0];
            mr.item.note = newNote;
            if (!builtSplit.isEmpty()) {
              if (Group.isCustomSplit(builtSplit)) {
                itemCustomSplits.put(mr, builtSplit);
                itemSplits.put(mr, new LinkedHashSet<>(Group.splitMembers(builtSplit)));
              } else {
                itemCustomSplits.remove(mr);
                itemSplits.put(mr, new LinkedHashSet<>(Group.splitMembers(builtSplit)));
              }
            }
            dlg.dismiss();
            onSaved.run();
          } catch (Exception ex) {
            activity.ui.toast(
                t("กรุณาตรวจชื่อรายการ ยอดเงิน และวันที่", "Please check title, amount, and date"));
          }
        });
    root.addView(bottomBar, -1, -2);

    dlg.setContentView(root);
    dlg.show();
  }
}
