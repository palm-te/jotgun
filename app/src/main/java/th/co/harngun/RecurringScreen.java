package th.co.harngun;

import static th.co.harngun.I18n.methodLabels;
import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.cents;
import static th.co.harngun.Rules.methods;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class RecurringScreen {
  private final Main activity;

  RecurringScreen(Main activity) {
    this.activity = activity;
  }

  void openRecurringManager() {
    Dialog dlg = new Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar);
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

    Runnable[] rebuild = {null};
    LinearLayout topBar = activity.ui.row();
    topBar.setPadding(
        activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(14), activity.ui.dp(10));
    TextView backBtn = new TextView(activity);
    backBtn.setText("←");
    backBtn.setTextSize(19);
    backBtn.setTextColor(0xff141d1a);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    activity.ui.style(backBtn, 0xffffffff, 16, 0xffe0eae6);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp =
        new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
    bLp.setMargins(0, 0, activity.ui.dp(10), 0);
    topBar.addView(backBtn, bLp);

    LinearLayout titleCol = new LinearLayout(activity);
    titleCol.setOrientation(LinearLayout.VERTICAL);
    TextView hdr = new TextView(activity);
    hdr.setText(t("รายการประจำอัตโนมัติ", "Recurring entries"));
    hdr.setTextSize(17);
    hdr.setTextColor(0xff141d1a);
    hdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    titleCol.addView(hdr, -2, -2);
    TextView subHdr = new TextView(activity);
    subHdr.setText(t("เก็บกฎในเครื่อง • กันลงซ้ำอัตโนมัติ", "Stored on-device • Auto deduped"));
    subHdr.setTextSize(11.5f);
    subHdr.setTextColor(0xff55635d);
    titleCol.addView(subHdr, -2, -2);
    topBar.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

    activity.ui.chipButton(
        topBar,
        t("＋ เพิ่ม", "＋ Add"),
        0xff006b5b,
        0xffffffff,
        () -> openRecurringEditor(null, () -> rebuild[0].run()));
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(activity);
    LinearLayout content = new LinearLayout(activity);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(
        activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(24));
    sv.addView(content, -1, -2);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    rebuild[0] =
        () -> {
          content.removeAllViews();
          List<Recurring.Rule> rules = activity.recurring.loadRecurringRules(activity.p);
          long incSum = 0, expSum = 0;
          for (Recurring.Rule r : rules) {
            if (!r.enabled || Recurring.isCompleted(r)) continue;
            try {
              long amtC = cents(r.amount);
              if ("income".equals(r.type)) incSum += amtC;
              else if ("expense".equals(r.type)) expSum += amtC;
            } catch (Exception ignored) {
            }
          }

          // Summary card
          LinearLayout sumCard = activity.ui.sheetCard(content);
          LinearLayout sumRow = activity.ui.row();
          LinearLayout incBox = new LinearLayout(activity);
          incBox.setOrientation(LinearLayout.VERTICAL);
          incBox.setPadding(
              activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
          activity.ui.style(incBox, 0xffe5f7ef, 16, 0);
          TextView incL =
              activity.ui.line(incBox, t("↙ รายรับประจำ/เดือน", "↙ Monthly income"), 11.5f);
          incL.setTextColor(0xff3f5e53);
          TextView incV = activity.ui.line(incBox, "+" + activity.fmt.baht(incSum), 16f);
          incV.setTextColor(0xff0f8a5f);
          incV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, -2, 1);
          ilp.setMargins(0, 0, activity.ui.dp(4), 0);
          sumRow.addView(incBox, ilp);

          LinearLayout expBox = new LinearLayout(activity);
          expBox.setOrientation(LinearLayout.VERTICAL);
          expBox.setPadding(
              activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
          activity.ui.style(expBox, 0xfffdeceb, 16, 0);
          TextView expL =
              activity.ui.line(expBox, t("↗ รายจ่ายประจำ/เดือน", "↗ Monthly expense"), 11.5f);
          expL.setTextColor(0xff6b4b48);
          TextView expV = activity.ui.line(expBox, "-" + activity.fmt.baht(expSum), 16f);
          expV.setTextColor(0xffc63d32);
          expV.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -2, 1);
          elp.setMargins(activity.ui.dp(4), 0, 0, 0);
          sumRow.addView(expBox, elp);
          sumCard.addView(sumRow, -1, -2);

          if (rules.isEmpty()) {
            LinearLayout emp = activity.ui.sheetCard(content);
            TextView et =
                activity.ui.line(emp, t("ยังไม่มีรายการประจำ", "No recurring rules yet"), 15f);
            et.setTextColor(0xff141d1a);
            et.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            activity.ui.muted(
                emp,
                t(
                    "กด \"＋ เพิ่ม\" ด้านบน เพื่อตั้งเงินเดือน ผ่อนรถ ค่าเน็ต"
                        + " หรือรายการที่โอนอัตโนมัติทุกเดือน",
                    "Tap \"＋ Add\" above to schedule salary, car installments, or monthly bills"),
                12.5f);
            return;
          }

          rules.sort(
              (a, b) -> {
                boolean ac = a.enabled && !Recurring.isCompleted(a);
                boolean bc = b.enabled && !Recurring.isCompleted(b);
                if (ac != bc) return ac ? -1 : 1;
                int da = a.endOfMonth ? 32 : a.dayOfMonth;
                int db = b.endOfMonth ? 32 : b.dayOfMonth;
                return Integer.compare(da, db);
              });

          LocalDate today = LocalDate.now();
          for (Recurring.Rule r : rules) {
            boolean isInc = "income".equals(r.type);
            boolean isTrf = "transfer".equals(r.type);
            boolean completed = Recurring.isCompleted(r);
            int bg = isInc ? 0xffe5f7ef : isTrf ? 0xffeceffe : 0xfffdeceb;
            int fg = isInc ? 0xff0f8a5f : isTrf ? 0xff3b5ccc : 0xffc63d32;
            String ico = isInc ? "↙" : isTrf ? "⇄" : "↗";
            String sign = isInc ? "+" : isTrf ? "" : "-";

            LinearLayout rc = activity.ui.sheetCard(content);
            if (!r.enabled || completed) rc.setAlpha(0.65f);

            LinearLayout topR = activity.ui.row();
            topR.setOnClickListener(v -> openRecurringEditor(r, () -> rebuild[0].run()));
            TextView lead = new TextView(activity);
            lead.setText(ico);
            lead.setTextSize(16);
            lead.setTextColor(fg);
            lead.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            lead.setGravity(Gravity.CENTER);
            activity.ui.style(lead, bg, 12, 0);
            LinearLayout.LayoutParams lLp =
                new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
            lLp.setMargins(0, 0, activity.ui.dp(10), 0);
            topR.addView(lead, lLp);

            LinearLayout mid = new LinearLayout(activity);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(activity);
            nm.setText(r.description);
            nm.setTextSize(15);
            nm.setTextColor(0xff141d1a);
            nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            mid.addView(nm, -1, -2);
            String dayStr =
                r.endOfMonth
                    ? t("วันสิ้นเดือน", "End of month")
                    : t("ทุกวันที่ " + r.dayOfMonth, "Day " + r.dayOfMonth);
            String modeStr =
                r.autoPost
                    ? t("อัตโนมัติต้นเดือน", "Auto-post")
                    : t("รอยืนยันเมื่อถึงวัน", "Confirm when due");
            TextView meta = new TextView(activity);
            meta.setText(dayStr + " • " + modeStr);
            meta.setTextSize(11.5f);
            meta.setTextColor(0xff55635d);
            mid.addView(meta, -1, -2);
            topR.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

            TextView av = new TextView(activity);
            try {
              av.setText(sign + activity.fmt.baht(cents(r.amount)));
            } catch (Exception ignored) {
              av.setText(sign + "฿" + r.amount);
            }
            av.setTextSize(15);
            av.setTextColor(fg);
            av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            topR.addView(av, -2, -2);
            rc.addView(topR, -1, -2);

            if (r.totalInstallments > 0) {
              LinearLayout progBox = new LinearLayout(activity);
              progBox.setOrientation(LinearLayout.VERTICAL);
              progBox.setPadding(
                  activity.ui.dp(10), activity.ui.dp(8), activity.ui.dp(10), activity.ui.dp(8));
              activity.ui.style(progBox, 0xfff4f8f6, 12, 0);
              LinearLayout pHead = activity.ui.row();
              int doneCount = Math.min(r.totalInstallments, Math.max(0, r.nextInstallment - 1));
              int remain = Math.max(0, r.totalInstallments - doneCount);
              TextView pLeft = new TextView(activity);
              pLeft.setText(
                  completed
                      ? t(
                          "ผ่อนครบแล้ว ✓ (" + r.totalInstallments + "/" + r.totalInstallments + ")",
                          "Completed ✓ (" + r.totalInstallments + "/" + r.totalInstallments + ")")
                      : t(
                          "งวดถัดไป " + r.nextInstallment + " / " + r.totalInstallments,
                          "Next " + r.nextInstallment + " / " + r.totalInstallments));
              pLeft.setTextSize(11.5f);
              pLeft.setTextColor(0xff005144);
              pLeft.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
              pHead.addView(pLeft, new LinearLayout.LayoutParams(0, -2, 1));
              TextView pRight = new TextView(activity);
              pRight.setText(
                  completed
                      ? t("จบแล้ว", "Done")
                      : t("เหลือ " + remain + " งวด", remain + " left"));
              pRight.setTextSize(11.5f);
              pRight.setTextColor(0xff5c6b66);
              pHead.addView(pRight, -2, -2);
              progBox.addView(pHead, -1, -2);

              LinearLayout track = new LinearLayout(activity);
              track.setOrientation(LinearLayout.HORIZONTAL);
              track.setWeightSum(100f);
              activity.ui.style(track, 0xffdce7e3, 6, 0);
              float pctW = Math.min(100f, Math.max(2f, (doneCount * 100f) / r.totalInstallments));
              View fill = new View(activity);
              activity.ui.style(fill, 0xff006b5b, 6, 0);
              track.addView(fill, new LinearLayout.LayoutParams(0, activity.ui.dp(6), pctW));
              if (pctW < 100f)
                track.addView(
                    new View(activity),
                    new LinearLayout.LayoutParams(0, activity.ui.dp(6), 100f - pctW));
              LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, activity.ui.dp(6));
              tLp.setMargins(0, activity.ui.dp(5), 0, 0);
              progBox.addView(track, tLp);

              LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, -2);
              pbLp.setMargins(0, activity.ui.dp(8), 0, 0);
              rc.addView(progBox, pbLp);
            }

            View div = new View(activity);
            div.setBackgroundColor(0xffeef4f1);
            LinearLayout.LayoutParams dvLp =
                new LinearLayout.LayoutParams(-1, Math.max(1, activity.ui.dp(1)));
            dvLp.setMargins(0, activity.ui.dp(9), 0, activity.ui.dp(8));
            rc.addView(div, dvLp);

            LinearLayout foot = activity.ui.row();
            YearMonth nextYm = Recurring.nextDueMonth(r, today);
            String nextLabel =
                completed
                    ? t("ครบกำหนดแล้ว", "Completed")
                    : (nextYm != null
                        ? t("ถัดไป ", "Next ")
                            + activity.fmt.shortThaiDate(
                                Recurring.scheduledDate(nextYm, r.dayOfMonth, r.endOfMonth))
                        : "");
            activity.ui.badge(foot, nextLabel, 0xffe6f4ef, 0xff006b5b);
            foot.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));

            if (!completed && nextYm != null) {
              activity.ui.chipButton(
                  foot,
                  t("ลงงวดนี้เลย", "Post now"),
                  0xfff4f8f6,
                  0xff141d1a,
                  () -> {
                    try {
                      LocalDate sched = Recurring.scheduledDate(nextYm, r.dayOfMonth, r.endOfMonth);
                      String recId = Recurring.recordId(r.id, nextYm);
                      int inst = r.totalInstallments > 0 ? r.nextInstallment : 0;
                      String desc =
                          Recurring.formattedDescription(r.description, inst, r.totalInstallments);
                      Recurring.DueItem dueNow =
                          new Recurring.DueItem(r, nextYm, sched, recId, inst, desc);
                      activity.editor.edit(
                          activity.recurring.buildRecurringRecord(dueNow, activity.p),
                          () -> rebuild[0].run());
                    } catch (Exception ignored) {
                    }
                  });
            }
            if (!completed) {
              activity.ui.chipButton(
                  foot,
                  r.enabled ? t("เปิดอยู่", "On") : t("หยุดพัก", "Paused"),
                  r.enabled ? 0xffcdeee4 : 0xffe8f1ed,
                  r.enabled ? 0xff005144 : 0xff5c6b66,
                  () -> {
                    List<Recurring.Rule> allRules =
                        activity.recurring.loadRecurringRules(activity.p);
                    for (Recurring.Rule item : allRules) {
                      if (item.id.equals(r.id)) {
                        item.enabled = !item.enabled;
                        break;
                      }
                    }
                    activity.recurring.saveRecurringRules(activity.p, allRules);
                    rebuild[0].run();
                  });
            }
            rc.addView(foot, -1, -2);
          }
        };

    rebuild[0].run();
    dlg.setOnDismissListener(d -> activity.render());
    dlg.setContentView(root);
    dlg.show();
  }

  void openRecurringEditor(Recurring.Rule existing, Runnable onChanged) {
    boolean isEdit = existing != null;
    Recurring.Rule draft = new Recurring.Rule();
    if (isEdit) {
      draft.id = existing.id;
      draft.type = existing.type;
      draft.description = existing.description;
      draft.amount = existing.amount;
      draft.category = existing.category;
      draft.paidBy = existing.paidBy;
      draft.split = existing.split;
      draft.paymentMethod = existing.paymentMethod;
      draft.bank = existing.bank;
      draft.note = existing.note;
      draft.dayOfMonth = existing.dayOfMonth;
      draft.endOfMonth = existing.endOfMonth;
      draft.autoPost = existing.autoPost;
      draft.totalInstallments = existing.totalInstallments;
      draft.nextInstallment = existing.nextInstallment;
      draft.startMonth = existing.startMonth;
      draft.lastPostedMonth = existing.lastPostedMonth;
      draft.enabled = existing.enabled;
    } else {
      draft.id = Recurring.newRuleId();
      draft.paidBy = activity.members.member();
      draft.split = activity.members.member();
      draft.dayOfMonth = LocalDate.now().getDayOfMonth();
      draft.startMonth = YearMonth.now().toString();
    }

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
    backBtn.setTextSize(19);
    backBtn.setTextColor(0xff141d1a);
    backBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    backBtn.setGravity(Gravity.CENTER);
    activity.ui.style(backBtn, 0xffffffff, 16, 0xffe0eae6);
    backBtn.setOnClickListener(v -> dlg.dismiss());
    LinearLayout.LayoutParams bLp =
        new LinearLayout.LayoutParams(activity.ui.dp(38), activity.ui.dp(38));
    bLp.setMargins(0, 0, activity.ui.dp(10), 0);
    topBar.addView(backBtn, bLp);

    TextView hdr = new TextView(activity);
    hdr.setText(
        isEdit
            ? t("แก้ไขรายการประจำ", "Edit recurring rule")
            : t("เพิ่มรายการประจำ", "Add recurring rule"));
    hdr.setTextSize(17);
    hdr.setTextColor(0xff141d1a);
    hdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    topBar.addView(hdr, new LinearLayout.LayoutParams(0, -2, 1));

    if (isEdit) {
      activity.ui.chipButton(
          topBar,
          t("ลบ", "Delete"),
          0xfffdeceb,
          0xffc63d32,
          () ->
              new AlertDialog.Builder(activity)
                  .setTitle(t("ลบรายการประจำนี้?", "Delete this recurring rule?"))
                  .setMessage(
                      t(
                          "รายการที่บันทึกไปแล้วในชีตจะไม่ถูกลบ",
                          "Entries already posted to the sheet will not be deleted"))
                  .setPositiveButton(
                      t("ลบ", "Delete"),
                      (d, w) -> {
                        List<Recurring.Rule> allRules =
                            activity.recurring.loadRecurringRules(activity.p);
                        allRules.removeIf(x -> x.id.equals(existing.id));
                        activity.recurring.saveRecurringRules(activity.p, allRules);
                        dlg.dismiss();
                        if (onChanged != null) onChanged.run();
                      })
                  .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                  .show());
    }
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(activity);
    LinearLayout l = new LinearLayout(activity);
    l.setOrientation(LinearLayout.VERTICAL);
    l.setPadding(activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(24));
    sv.addView(l, -1, -2);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    // Card 1: Type, Title, Amount, Category
    LinearLayout c1 = activity.ui.sheetCard(l);
    String[] typeCodes = {"expense", "income", "transfer"};
    String[] typeLabels = {
      t("↗ รายจ่าย", "↗ Expense"), t("↙ รายรับ", "↙ Income"), t("⇄ โอนเอง", "⇄ Transfer")
    };
    int[] typeColors = {0xffc63d32, 0xff0f8a5f, 0xff3b5ccc};
    TextView[] typeBtns = new TextView[3];
    LinearLayout typeSeg = activity.ui.row();
    typeSeg.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    activity.ui.style(typeSeg, 0xffeef5f2, 18, 0);
    for (int i = 0; i < 3; i++) {
      TextView tb = new TextView(activity);
      tb.setText(typeLabels[i]);
      tb.setTextSize(12.5f);
      tb.setGravity(Gravity.CENTER);
      tb.setPadding(activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
      typeBtns[i] = tb;
      typeSeg.addView(tb, new LinearLayout.LayoutParams(0, -2, 1));
    }
    LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(-1, -2);
    tsLp.setMargins(0, 0, 0, activity.ui.dp(10));
    c1.addView(typeSeg, tsLp);

    EditText titleEt = activity.ui.field(c1, t("ชื่อรายการ", "Title"), draft.description);
    titleEt.setHint(t("เช่น ผ่อนรถ, เงินเดือน, ค่าเน็ต", "e.g. Car loan, Salary, Internet"));
    EditText amtEt = activity.ui.field(c1, t("ยอดเงิน (บาท)", "Amount (THB)"), draft.amount);
    amtEt.setInputType(8194);
    amtEt.setHint("0.00");

    TextView catLbl = activity.ui.line(c1, t("หมวดหมู่", "Category"), 12.5f);
    catLbl.setTextColor(0xff46534e);
    catLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout catFlow = new FlowLayout(activity);
    catFlow.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(4));
    c1.addView(catFlow, -1, -2);

    // Card 2: Schedule (Free day 1-31 / EOM, Mode, Installments, Live Preview)
    LinearLayout c2 = activity.ui.sheetCard(l);
    TextView schLbl =
        activity.ui.line(
            c2,
            t("ลงทุกวันที่ (เลือกได้อิสระ 1–31)", "Day of month (1–31 or End of month)"),
            12.5f);
    schLbl.setTextColor(0xff46534e);
    schLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

    LinearLayout dayRow = activity.ui.row();
    LinearLayout dayStepper = activity.ui.row();
    dayStepper.setPadding(
        activity.ui.dp(6), activity.ui.dp(4), activity.ui.dp(6), activity.ui.dp(4));
    activity.ui.style(dayStepper, 0xfff4f8f6, 14, 0xffd9e5e0);
    TextView dayMinus = new TextView(activity);
    dayMinus.setText("−");
    dayMinus.setTextSize(17);
    dayMinus.setTextColor(0xff005144);
    dayMinus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dayMinus.setGravity(Gravity.CENTER);
    activity.ui.style(dayMinus, 0xffffffff, 10, 0);
    dayStepper.addView(
        dayMinus, new LinearLayout.LayoutParams(activity.ui.dp(30), activity.ui.dp(30)));

    EditText dayEt = new EditText(activity);
    dayEt.setSingleLine();
    dayEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    dayEt.setGravity(Gravity.CENTER);
    dayEt.setTextSize(15);
    dayEt.setTextColor(0xff141d1a);
    dayEt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dayEt.setBackground(null);
    dayEt.setText(String.valueOf(draft.dayOfMonth));
    dayStepper.addView(dayEt, new LinearLayout.LayoutParams(0, -2, 1));

    TextView dayPlus = new TextView(activity);
    dayPlus.setText("+");
    dayPlus.setTextSize(17);
    dayPlus.setTextColor(0xff005144);
    dayPlus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    dayPlus.setGravity(Gravity.CENTER);
    activity.ui.style(dayPlus, 0xffffffff, 10, 0);
    dayStepper.addView(
        dayPlus, new LinearLayout.LayoutParams(activity.ui.dp(30), activity.ui.dp(30)));
    LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(0, -2, 1);
    dsLp.setMargins(0, 0, activity.ui.dp(8), 0);
    dayRow.addView(dayStepper, dsLp);

    TextView eomBtn = new TextView(activity);
    eomBtn.setText(t("วันสิ้นเดือน", "End of month"));
    eomBtn.setTextSize(12.5f);
    eomBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    eomBtn.setPadding(activity.ui.dp(12), activity.ui.dp(9), activity.ui.dp(12), activity.ui.dp(9));
    dayRow.addView(eomBtn, -2, -2);
    LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(-1, -2);
    drLp.setMargins(0, activity.ui.dp(4), 0, activity.ui.dp(6));
    c2.addView(dayRow, drLp);

    FlowLayout quickDays = new FlowLayout(activity);
    int[] qDayVals = {1, 5, 10, 15, 20, 25, 28};
    TextView[] qDayBtns = new TextView[qDayVals.length];
    for (int i = 0; i < qDayVals.length; i++) {
      TextView qd = new TextView(activity);
      qd.setText(String.valueOf(qDayVals[i]));
      qd.setTextSize(12);
      qd.setPadding(activity.ui.dp(10), activity.ui.dp(5), activity.ui.dp(10), activity.ui.dp(5));
      qDayBtns[i] = qd;
      quickDays.addView(qd);
    }
    c2.addView(quickDays, -1, -2);

    TextView modeLbl = activity.ui.line(c2, t("วิธีลงรายการในแต่ละเดือน", "Posting mode"), 12.5f);
    modeLbl.setTextColor(0xff46534e);
    modeLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    modeLbl.setPadding(0, activity.ui.dp(8), 0, activity.ui.dp(4));
    LinearLayout modeSeg = activity.ui.row();
    modeSeg.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    activity.ui.style(modeSeg, 0xffeef5f2, 18, 0);
    TextView autoModeBtn = new TextView(activity);
    autoModeBtn.setText(t("ลงอัตโนมัติ (ต้นเดือน)", "Auto-post (1st of mo)"));
    autoModeBtn.setTextSize(12);
    autoModeBtn.setGravity(Gravity.CENTER);
    autoModeBtn.setPadding(
        activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
    modeSeg.addView(autoModeBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView confModeBtn = new TextView(activity);
    confModeBtn.setText(t("รอยืนยันเมื่อถึงวัน", "Confirm on due date"));
    confModeBtn.setTextSize(12);
    confModeBtn.setGravity(Gravity.CENTER);
    confModeBtn.setPadding(
        activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
    modeSeg.addView(confModeBtn, new LinearLayout.LayoutParams(0, -2, 1));
    c2.addView(modeSeg, -1, -2);

    TextView instLbl = activity.ui.line(c2, t("จำนวนงวด", "Installments"), 12.5f);
    instLbl.setTextColor(0xff46534e);
    instLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    instLbl.setPadding(0, activity.ui.dp(10), 0, activity.ui.dp(4));
    boolean[] limitedMode = {draft.totalInstallments > 0};
    LinearLayout instSeg = activity.ui.row();
    instSeg.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    activity.ui.style(instSeg, 0xffeef5f2, 18, 0);
    TextView foreverBtn = new TextView(activity);
    foreverBtn.setText(t("ทำซ้ำเรื่อยๆ", "Repeat forever"));
    foreverBtn.setTextSize(12.5f);
    foreverBtn.setGravity(Gravity.CENTER);
    foreverBtn.setPadding(
        activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
    instSeg.addView(foreverBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView limitedBtn = new TextView(activity);
    limitedBtn.setText(t("จำกัดจำนวนงวด", "Fixed installments"));
    limitedBtn.setTextSize(12.5f);
    limitedBtn.setGravity(Gravity.CENTER);
    limitedBtn.setPadding(
        activity.ui.dp(6), activity.ui.dp(8), activity.ui.dp(6), activity.ui.dp(8));
    instSeg.addView(limitedBtn, new LinearLayout.LayoutParams(0, -2, 1));
    c2.addView(instSeg, -1, -2);

    LinearLayout instInputs = activity.ui.row();
    LinearLayout.LayoutParams iiLp = new LinearLayout.LayoutParams(-1, -2);
    iiLp.setMargins(0, activity.ui.dp(8), 0, 0);
    LinearLayout curCol = new LinearLayout(activity);
    curCol.setOrientation(LinearLayout.VERTICAL);
    EditText curInstEt =
        activity.ui.field(
            curCol,
            t("งวดถัดไป (งวดที่)", "Next installment #"),
            (isEdit && draft.totalInstallments > 0)
                ? String.valueOf(Math.max(1, draft.nextInstallment))
                : "");
    curInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    curInstEt.setHint(t("เช่น 1, 13", "e.g. 1, 13"));
    LinearLayout.LayoutParams ccl = new LinearLayout.LayoutParams(0, -2, 1);
    ccl.setMargins(0, 0, activity.ui.dp(6), 0);
    instInputs.addView(curCol, ccl);

    LinearLayout maxCol = new LinearLayout(activity);
    maxCol.setOrientation(LinearLayout.VERTICAL);
    EditText maxInstEt =
        activity.ui.field(
            maxCol,
            t("จำนวนงวดทั้งหมด", "Total installments"),
            (isEdit && draft.totalInstallments > 0) ? String.valueOf(draft.totalInstallments) : "");
    maxInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    maxInstEt.setHint(t("เช่น 48", "e.g. 48"));
    LinearLayout.LayoutParams mcl = new LinearLayout.LayoutParams(0, -2, 1);
    mcl.setMargins(activity.ui.dp(6), 0, 0, 0);
    instInputs.addView(maxCol, mcl);
    c2.addView(instInputs, iiLp);

    TextView previewTv = new TextView(activity);
    previewTv.setTextSize(12);
    previewTv.setTextColor(0xff005144);
    previewTv.setPadding(
        activity.ui.dp(12), activity.ui.dp(9), activity.ui.dp(12), activity.ui.dp(9));
    activity.ui.style(previewTv, 0xffe6f4ef, 14, 0xffc6e6dc);
    LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(-1, -2);
    pvLp.setMargins(0, activity.ui.dp(10), 0, 0);
    c2.addView(previewTv, pvLp);

    // Card 3: Payer / Split & Payment Method / Bank / Note
    LinearLayout c3 = activity.ui.sheetCard(l);
    List<String> ids = new ArrayList<>(Arrays.asList(activity.members.names()));
    TextView payerLbl = activity.ui.line(c3, t("คนจ่าย", "Paid by"), 12.5f);
    payerLbl.setTextColor(0xff46534e);
    payerLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout payerFlow = new FlowLayout(activity);
    payerFlow.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(8));
    c3.addView(payerFlow, -1, -2);

    LinearLayout splitSec = new LinearLayout(activity);
    splitSec.setOrientation(LinearLayout.VERTICAL);
    long initCents = 0;
    try {
      initCents = cents(draft.amount);
    } catch (Exception ignored) {
    }
    SplitController splitCtrl =
        new SplitController(
            activity,
            splitSec,
            ids,
            initCents,
            draft.split,
            () -> {
              try {
                return cents(activity.ui.str(amtEt));
              } catch (Exception ignored) {
                return 0L;
              }
            });
    c3.addView(splitSec, -1, -2);

    TextView methLbl = activity.ui.line(c3, t("ช่องทาง", "Method"), 12.5f);
    methLbl.setTextColor(0xff46534e);
    methLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout methFlow = new FlowLayout(activity);
    methFlow.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(8));
    c3.addView(methFlow, -1, -2);

    EditText noteEt =
        activity.ui.field(c3, t("หมายเหตุ (ไม่บังคับ)", "Note (optional)"), draft.note);

    Runnable[] refreshEditor = {null};
    refreshEditor[0] =
        () -> {
          boolean isExp = "expense".equals(draft.type);
          boolean isInc = "income".equals(draft.type);
          for (int i = 0; i < 3; i++) {
            boolean act = typeCodes[i].equals(draft.type);
            activity.ui.style(typeBtns[i], act ? typeColors[i] : 0x00000000, 14, 0);
            typeBtns[i].setTextColor(act ? 0xffffffff : 0xff46534e);
            typeBtns[i].setTypeface(Typeface.DEFAULT, act ? Typeface.BOLD : Typeface.NORMAL);
          }

          catLbl.setVisibility((isExp || isInc) ? View.VISIBLE : View.GONE);
          catFlow.setVisibility((isExp || isInc) ? View.VISIBLE : View.GONE);
          catFlow.removeAllViews();
          if (isExp || isInc) {
            List<String> cats =
                isInc ? activity.categories.incomeCategories() : activity.categories.categories();
            for (String cName : cats) {
              activity.ui.m3Chip(
                  catFlow,
                  cName,
                  cName.equals(draft.category),
                  () -> {
                    draft.category = cName.equals(draft.category) ? "" : cName;
                    refreshEditor[0].run();
                  });
            }
          }

          dayStepper.setAlpha(draft.endOfMonth ? 0.45f : 1f);
          activity.ui.style(
              eomBtn,
              draft.endOfMonth ? 0xff006b5b : 0xfff4f8f6,
              14,
              draft.endOfMonth ? 0 : 0xffd9e5e0);
          eomBtn.setTextColor(draft.endOfMonth ? 0xffffffff : 0xff141d1a);
          for (int i = 0; i < qDayVals.length; i++) {
            boolean on = !draft.endOfMonth && qDayVals[i] == draft.dayOfMonth;
            activity.ui.style(
                qDayBtns[i], on ? 0xffcdeee4 : 0xffffffff, 14, on ? 0xff006b5b : 0xffe0eae6);
            qDayBtns[i].setTextColor(on ? 0xff005144 : 0xff5c6b66);
            qDayBtns[i].setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
          }

          activity.ui.style(autoModeBtn, draft.autoPost ? 0xff006b5b : 0x00000000, 14, 0);
          autoModeBtn.setTextColor(draft.autoPost ? 0xffffffff : 0xff46534e);
          autoModeBtn.setTypeface(
              Typeface.DEFAULT, draft.autoPost ? Typeface.BOLD : Typeface.NORMAL);
          activity.ui.style(confModeBtn, !draft.autoPost ? 0xff006b5b : 0x00000000, 14, 0);
          confModeBtn.setTextColor(!draft.autoPost ? 0xffffffff : 0xff46534e);
          confModeBtn.setTypeface(
              Typeface.DEFAULT, !draft.autoPost ? Typeface.BOLD : Typeface.NORMAL);

          activity.ui.style(foreverBtn, !limitedMode[0] ? 0xff006b5b : 0x00000000, 14, 0);
          foreverBtn.setTextColor(!limitedMode[0] ? 0xffffffff : 0xff46534e);
          foreverBtn.setTypeface(
              Typeface.DEFAULT, !limitedMode[0] ? Typeface.BOLD : Typeface.NORMAL);
          activity.ui.style(limitedBtn, limitedMode[0] ? 0xff006b5b : 0x00000000, 14, 0);
          limitedBtn.setTextColor(limitedMode[0] ? 0xffffffff : 0xff46534e);
          limitedBtn.setTypeface(
              Typeface.DEFAULT, limitedMode[0] ? Typeface.BOLD : Typeface.NORMAL);
          instInputs.setVisibility(limitedMode[0] ? View.VISIBLE : View.GONE);

          payerLbl.setText(isInc ? t("เข้าบัญชีใคร", "Received by") : t("คนจ่าย", "Paid by"));
          payerFlow.removeAllViews();
          for (String id : ids) {
            activity.ui.m3Chip(
                payerFlow,
                id,
                id.equals(draft.paidBy),
                () -> {
                  draft.paidBy = id;
                  refreshEditor[0].run();
                });
          }
          splitSec.setVisibility(isExp ? View.VISIBLE : View.GONE);

          methFlow.removeAllViews();
          String[] mLabels = methodLabels(methods);
          for (int i = 1; i < methods.length; i++) {
            String key = methods[i];
            activity.ui.m3Chip(
                methFlow,
                mLabels[i],
                key.equals(draft.paymentMethod),
                () -> {
                  draft.paymentMethod = key;
                  refreshEditor[0].run();
                });
          }

          // Live preview with exact date!
          int curI = 1, maxI = 0;
          if (limitedMode[0]) {
            try {
              curI = Math.max(1, Integer.parseInt(activity.ui.str(curInstEt)));
            } catch (Exception ignored) {
            }
            try {
              maxI = Math.max(1, Integer.parseInt(activity.ui.str(maxInstEt)));
            } catch (Exception ignored) {
            }
          }
          String sampleTitle =
              Recurring.formattedDescription(
                  activity.ui.str(titleEt).isEmpty()
                      ? t("รายการประจำ", "Recurring item")
                      : activity.ui.str(titleEt),
                  maxI > 0 ? curI : 0,
                  maxI);
          YearMonth nextYm = Recurring.nextDueMonth(draft, LocalDate.now());
          if (nextYm == null) nextYm = YearMonth.now();
          LocalDate nextDate = Recurring.scheduledDate(nextYm, draft.dayOfMonth, draft.endOfMonth);
          String modeNote =
              draft.autoPost
                  ? t(
                      "ลงอัตโนมัติต้นเดือน (รวมใน Chart ทันที)",
                      "Auto-posts at start of month (included in Chart)")
                  : t(
                      "แจ้งรอยืนยันเมื่อถึงวันที่ " + activity.fmt.shortThaiDate(nextDate),
                      "Prompts to confirm on " + activity.fmt.shortThaiDate(nextDate));
          previewTv.setText(
              t("ตัวอย่างรอบถัดไป: ", "Next preview: ")
                  + sampleTitle
                  + "\n"
                  + t("• วันที่ลงรายการ: ", "• Entry date: ")
                  + activity.fmt.shortThaiDate(nextDate)
                  + "\n• "
                  + modeNote);
        };

    for (int i = 0; i < 3; i++) {
      final String tc = typeCodes[i];
      typeBtns[i].setOnClickListener(
          v -> {
            draft.type = tc;
            draft.category = "";
            refreshEditor[0].run();
          });
    }
    dayMinus.setOnClickListener(
        v -> {
          draft.endOfMonth = false;
          draft.dayOfMonth = Recurring.clampDay(draft.dayOfMonth - 1);
          dayEt.setText(String.valueOf(draft.dayOfMonth));
          refreshEditor[0].run();
        });
    dayPlus.setOnClickListener(
        v -> {
          draft.endOfMonth = false;
          draft.dayOfMonth = Recurring.clampDay(draft.dayOfMonth + 1);
          dayEt.setText(String.valueOf(draft.dayOfMonth));
          refreshEditor[0].run();
        });
    eomBtn.setOnClickListener(
        v -> {
          draft.endOfMonth = !draft.endOfMonth;
          refreshEditor[0].run();
        });
    for (int i = 0; i < qDayVals.length; i++) {
      final int qv = qDayVals[i];
      qDayBtns[i].setOnClickListener(
          v -> {
            draft.endOfMonth = false;
            draft.dayOfMonth = qv;
            dayEt.setText(String.valueOf(qv));
            refreshEditor[0].run();
          });
    }
    autoModeBtn.setOnClickListener(
        v -> {
          draft.autoPost = true;
          refreshEditor[0].run();
        });
    confModeBtn.setOnClickListener(
        v -> {
          draft.autoPost = false;
          refreshEditor[0].run();
        });
    foreverBtn.setOnClickListener(
        v -> {
          limitedMode[0] = false;
          refreshEditor[0].run();
        });
    limitedBtn.setOnClickListener(
        v -> {
          limitedMode[0] = true;
          refreshEditor[0].run();
        });

    android.text.TextWatcher liveWatch =
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

          public void onTextChanged(CharSequence s, int st, int b, int c) {}

          public void afterTextChanged(android.text.Editable s) {
            try {
              int parsed = Integer.parseInt(activity.ui.str(dayEt));
              if (parsed >= 1 && parsed <= 31) {
                draft.dayOfMonth = parsed;
                draft.endOfMonth = false;
              }
            } catch (Exception ignored) {
            }
            refreshEditor[0].run();
          }
        };
    dayEt.addTextChangedListener(liveWatch);
    titleEt.addTextChangedListener(liveWatch);
    curInstEt.addTextChangedListener(liveWatch);
    maxInstEt.addTextChangedListener(liveWatch);

    TextView saveBtn = new TextView(activity);
    saveBtn.setText(t("บันทึกรายการประจำ", "Save recurring rule"));
    saveBtn.setTextSize(15);
    saveBtn.setTextColor(0xffffffff);
    saveBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    saveBtn.setGravity(Gravity.CENTER);
    saveBtn.setPadding(
        activity.ui.dp(16), activity.ui.dp(13), activity.ui.dp(16), activity.ui.dp(13));
    activity.ui.style(saveBtn, 0xff006b5b, 22, 0);
    saveBtn.setOnClickListener(
        v -> {
          String tName = activity.ui.str(titleEt);
          if (tName.isEmpty()) {
            activity.ui.toast(t("กรอกชื่อรายการ", "Enter a title"));
            return;
          }
          long amtCents;
          String amtStr;
          try {
            amtCents = cents(activity.ui.str(amtEt));
            if (amtCents <= 0) throw new IllegalArgumentException();
            amtStr = java.math.BigDecimal.valueOf(amtCents, 2).toPlainString();
          } catch (Exception ex) {
            activity.ui.toast(t("กรอกยอดเงินให้ถูกต้อง", "Enter a valid amount"));
            return;
          }
          try {
            draft.dayOfMonth = Recurring.clampDay(Integer.parseInt(activity.ui.str(dayEt)));
          } catch (Exception ignored) {
          }
          draft.description = tName;
          draft.amount = amtStr;
          draft.note = activity.ui.str(noteEt);
          if ("expense".equals(draft.type)) {
            String[] splitErr = {""};
            String sp = splitCtrl.buildSplitOrError(amtCents, splitErr);
            if (sp.isEmpty()) {
              activity.ui.toast(
                  splitErr[0].isEmpty()
                      ? t("เลือกผู้ร่วมหาร", "Select split members")
                      : splitErr[0]);
              return;
            }
            draft.split = sp;
          } else {
            draft.split = draft.paidBy;
          }
          if (limitedMode[0]) {
            int curI = 1, maxI = 12;
            try {
              curI = Math.max(1, Integer.parseInt(activity.ui.str(curInstEt)));
            } catch (Exception ignored) {
            }
            try {
              maxI = Math.max(1, Integer.parseInt(activity.ui.str(maxInstEt)));
            } catch (Exception ignored) {
            }
            draft.totalInstallments = maxI;
            draft.nextInstallment = curI;
            draft.enabled = curI <= maxI;
          } else {
            draft.totalInstallments = 0;
            draft.nextInstallment = 1;
          }
          if (draft.startMonth == null || draft.startMonth.isEmpty()) {
            draft.startMonth = YearMonth.now().toString();
          }
          List<Recurring.Rule> allRules = activity.recurring.loadRecurringRules(activity.p);
          boolean replaced = false;
          for (int i = 0; i < allRules.size(); i++) {
            if (allRules.get(i).id.equals(draft.id)) {
              allRules.set(i, draft);
              replaced = true;
              break;
            }
          }
          if (!replaced) allRules.add(draft);
          activity.recurring.saveRecurringRules(activity.p, allRules);
          activity.ui.toast(t("บันทึกรายการประจำเรียบร้อย", "Recurring rule saved"));
          dlg.dismiss();
          if (onChanged != null) onChanged.run();
        });
    LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(-1, -2);
    svLp.setMargins(0, activity.ui.dp(4), 0, activity.ui.dp(12));
    l.addView(saveBtn, svLp);

    refreshEditor[0].run();
    dlg.setContentView(root);
    dlg.show();
  }
}
