package th.co.harngun;

import static th.co.harngun.I18n.bankLabels;
import static th.co.harngun.I18n.methodLabels;
import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.Statements;
import static th.co.harngun.Rules.banks;
import static th.co.harngun.Rules.cents;
import static th.co.harngun.Rules.destinationKey;
import static th.co.harngun.Rules.methods;
import static th.co.harngun.Rules.source;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class TransactionEditor {
  private final Main activity;

  TransactionEditor(Main activity) {
    this.activity = activity;
  }

  void edit(JSONObject r) {
    edit(r, null);
  }

  void edit(JSONObject r, Runnable onSaved) {
    if ("opening".equals(r.optString("type"))) {
      activity.ui.toast(t("ยอดยกมา • ดูในชีต", "Opening balance • View in Sheets"));
      return;
    }
    boolean slip = r.has("photo"), existing = r.has("id");
    boolean isReceipt = r.optBoolean("receipt", false);
    String origin = source(r.optString("source"), slip);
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

    // Top Material 3 App Bar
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
    hTitle.setText(
        isReceipt
            ? t("ตรวจใบเสร็จ", "Review receipt")
            : slip
                ? t("ตรวจสลิป", "Review slip")
                : existing ? t("แก้ไขรายการ", "Edit entry") : t("เพิ่มรายการ", "Add entry"));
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

    boolean[] aiParsed = {r.optBoolean("ai", false)};
    TextView sourcePill;
    if (!slip && !existing) {
      sourcePill =
          activity.ui.badge(topBar, t("ถ่ายใบเสร็จ", "Scan receipt"), 0xff006b5b, 0xffffffff);
      sourcePill.setPadding(
          activity.ui.dp(11), activity.ui.dp(6), activity.ui.dp(11), activity.ui.dp(6));
      activity.ui.setStartIcon(sourcePill, R.drawable.ic_receipt_scan, 0xffffffff, 15);
      sourcePill.setOnClickListener(v -> activity.scanner.launchReceiptCamera(dlg::dismiss));
    } else {
      sourcePill =
          activity.ui.badge(
              topBar,
              isReceipt
                  ? (aiParsed[0]
                      ? t("ใบเสร็จ • AI ✨", "Receipt • AI ✨")
                      : t("จากใบเสร็จ", "Receipt"))
                  : slip
                      ? (aiParsed[0]
                          ? t("จากสลิป • AI ✨", "Slip • AI ✨")
                          : t("จากสลิป", "From slip"))
                      : "Sheet".equals(origin) ? t("จากชีต", "Sheet") : t("กรอกเอง", "Manual"),
              isReceipt ? 0xffe6f4ef : (slip ? 0xffefe8fb : 0xffe6f4ef),
              isReceipt ? 0xff006b5b : (slip ? 0xff6246b0 : 0xff006b5b));
    }
    root.addView(topBar, -1, -2);

    ScrollView sv = new ScrollView(activity);
    LinearLayout l = activity.ui.col();
    l.setPadding(activity.ui.dp(14), activity.ui.dp(4), activity.ui.dp(14), activity.ui.dp(14));
    sv.addView(l);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    String receipt =
        slip ? r.optString("photo") : activity.p.getString("receipt-" + r.optString("id"), "");
    TextView[] aiBtnHolder = {null};
    if (!receipt.isEmpty()) {
      FrameLayout previewBox = new FrameLayout(activity);
      activity.ui.style(previewBox, 0xffe9f2ee, 24, 0xffdce6e2);
      previewBox.setClipToOutline(true);
      ImageView iv = new ImageView(activity);
      iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
      try {
        iv.setImageBitmap(
            Photos.decode(
                activity, Uri.fromFile(new File(activity.getFilesDir(), receipt + ".jpg")), 1200));
      } catch (Exception e) {
        activity.ui.toast(t("เปิดรูปไม่ได้", "Unable to open image"));
      }
      previewBox.addView(iv, -1, activity.ui.dp(220));
      TextView zoomHint = new TextView(activity);
      zoomHint.setText(t("แตะเพื่อขยาย", "Tap to zoom"));
      zoomHint.setTextSize(11.5f);
      zoomHint.setTextColor(0xffffffff);
      zoomHint.setPadding(
          activity.ui.dp(10), activity.ui.dp(5), activity.ui.dp(10), activity.ui.dp(5));
      activity.ui.style(zoomHint, 0xb3141d1a, 16, 0);
      FrameLayout.LayoutParams zLp =
          new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
      zLp.setMargins(
          activity.ui.dp(10), activity.ui.dp(10), activity.ui.dp(10), activity.ui.dp(10));
      previewBox.addView(zoomHint, zLp);
      if (Gemini.isEnabled(activity)) {
        TextView aiBtn = new TextView(activity);
        aiBtn.setText(t("✨ อ่านด้วย AI", "✨ Scan with AI"));
        aiBtn.setTextSize(11.5f);
        aiBtn.setTextColor(0xff005144);
        aiBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        aiBtn.setPadding(
            activity.ui.dp(12), activity.ui.dp(5), activity.ui.dp(12), activity.ui.dp(5));
        activity.ui.style(aiBtn, 0xf0ffffff, 16, 0xffcdeee4);
        FrameLayout.LayoutParams aLp =
            new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        aLp.setMargins(
            activity.ui.dp(10), activity.ui.dp(10), activity.ui.dp(10), activity.ui.dp(10));
        previewBox.addView(aiBtn, aLp);
        aiBtnHolder[0] = aiBtn;
      }
      previewBox.setOnClickListener(v -> activity.scanner.viewSlip(receipt));
      LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, activity.ui.dp(220));
      pLp.setMargins(0, 0, 0, activity.ui.dp(10));
      l.addView(previewBox, pLp);
    }

    if (isReceipt && r.optBoolean("is_installment", false)) {
      TextView instWarn = new TextView(activity);
      instWarn.setText(
          t(
              "💡 ใบเสร็จนี้ดูเหมือนรายการผ่อนชำระ • หากตั้งใจนำเข้าค่างวดรายเดือนจากบิลบัตร PDF"
                  + " อยู่แล้ว ไม่ควรบันทึกยอดเต็มซ้ำที่นี่",
              "💡 This receipt looks like an installment plan • If you plan to import monthly"
                  + " installments from your card PDF statement, avoid recording the full total"
                  + " here."));
      instWarn.setTextSize(12);
      instWarn.setTextColor(0xff9c4a00);
      instWarn.setPadding(
          activity.ui.dp(12), activity.ui.dp(9), activity.ui.dp(12), activity.ui.dp(9));
      activity.ui.style(instWarn, 0xfffff4e3, 16, 0xfff5d7a8);
      LinearLayout.LayoutParams iwLp = new LinearLayout.LayoutParams(-1, -2);
      iwLp.setMargins(0, 0, 0, activity.ui.dp(10));
      l.addView(instWarn, iwLp);
    }

    LinearLayout dupBannerHost = new LinearLayout(activity);
    dupBannerHost.setOrientation(LinearLayout.VERTICAL);
    dupBannerHost.setVisibility(View.GONE);
    LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(-1, -2);
    dbLp.setMargins(0, 0, 0, activity.ui.dp(10));
    l.addView(dupBannerHost, dbLp);
    List<Statements.ExistingEntry> existingForDupCheck =
        (slip && !existing) ? activity.cards.collectAllExistingEntries() : Collections.emptyList();

    // === Card 1: Core Details (Target Group -> Description -> Amount -> Destination -> Category ->
    // Date) ===
    LinearLayout coreCard = activity.ui.sheetCard(l);
    SharedPreferences[] targetPrefs = {activity.p};
    String[] targetGroupId = {Groups.activeId(activity)};
    List<Groups.Entry> allGroups = Groups.list(activity);
    FlowLayout targetGroupChips = null;
    if (slip && allGroups.size() > 1) {
      TextView grpLbl = activity.ui.line(coreCard, t("บันทึกลง", "Save to"), 12.5f);
      grpLbl.setTextColor(0xff46534e);
      grpLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      targetGroupChips = new FlowLayout(activity);
      targetGroupChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(8));
      coreCard.addView(targetGroupChips, -1, -2);
    }
    FlowLayout targetGroupChipsFinal = targetGroupChips;
    String initialDest =
        r.optString("destination", targetPrefs[0].getString("dest:" + r.optString("id"), ""));
    String defaultDesc =
        r.optString(
            "description",
            !initialDest.isEmpty()
                ? initialDest.split(" • ", 2)[0]
                : (slip ? t("โอนเงิน", "Transfer") : ""));

    boolean billPayHint =
        slip
            && !existing
            && r.optString("type").isEmpty()
            && Rules.isCreditCardBillPayment(initialDest, defaultDesc);
    // 0 = expense, 1 = settlement, 2 = transfer, 3 = income
    int[] typeIdx = {
      "income".equals(r.optString("type"))
          ? 3
          : (r.optString("type").equals("transfer") || billPayHint)
              ? 2
              : r.optString("type").equals("settlement") ? 1 : 0
    };

    // Unified 1x4 Type selector: at top of coreCard for manual entries, or in splitCard for slips
    TextView[] segBtns = new TextView[4];
    String[] segLabels = {
      t("↗ รายจ่าย", "↗ Expense"),
      t("↩ คืนเงิน", "↩ Settle"),
      t("⇄ โอนเอง", "⇄ Transfer"),
      t("↙ รายรับ", "↙ Income")
    };
    int[] segOrder = {0, 3, 1, 2};
    java.util.function.Consumer<LinearLayout> addTypeBar1x4 =
        host -> {
          LinearLayout segWrap = activity.ui.row();
          segWrap.setPadding(
              activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
          activity.ui.style(segWrap, 0xffeaf2ee, 18, 0);
          for (int code : segOrder) {
            TextView sb = new TextView(activity);
            sb.setText(segLabels[code]);
            sb.setTextSize(11.5f);
            sb.setSingleLine(true);
            sb.setGravity(Gravity.CENTER);
            sb.setPadding(
                activity.ui.dp(2), activity.ui.dp(9), activity.ui.dp(2), activity.ui.dp(9));
            segBtns[code] = sb;
            segWrap.addView(sb, new LinearLayout.LayoutParams(0, -2, 1));
          }
          LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, -2);
          segLp.setMargins(0, 0, 0, activity.ui.dp(10));
          host.addView(segWrap, segLp);
        };
    if (!slip) addTypeBar1x4.accept(coreCard);

    EditText title = activity.ui.field(coreCard, t("ชื่อรายการ", "Title"), defaultDesc);
    title.setHint(
        typeIdx[0] == 3
            ? t("เช่น เงินเดือน, โบนัส, ปันผล", "e.g. Salary, Bonus, Dividend")
            : t("เช่น กาแฟ, ข้าวเที่ยง", "e.g. Coffee, Lunch"));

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
    amount.setText(r.optString("amount"));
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

    LinearLayout destHdr = activity.ui.row();
    TextView destLbl = new TextView(activity);
    destLbl.setText(t("ร้านค้า / ปลายทาง", "Merchant"));
    destLbl.setTextSize(12.5f);
    destLbl.setTextColor(0xff46534e);
    destLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    destHdr.addView(destLbl, new LinearLayout.LayoutParams(0, -2, 1));
    TextView destPriv = new TextView(activity);
    destPriv.setText(t("เก็บในเครื่องเท่านั้น", "Device only"));
    destPriv.setTextSize(11);
    destPriv.setTextColor(0xff6b7b75);
    destHdr.addView(destPriv, -2, -2);
    destHdr.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(2));
    coreCard.addView(destHdr, -1, -2);
    EditText destination = new EditText(activity);
    destination.setSingleLine();
    destination.setText(initialDest);
    destination.setTextSize(15);
    destination.setTextColor(0xff141d1a);
    destination.setPadding(
        activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
    activity.ui.style(destination, 0xfff7faf8, 16, 0xffd9e5e0);
    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
    dLp.setMargins(0, 0, 0, activity.ui.dp(8));
    coreCard.addView(destination, dLp);

    // Category Chips (dynamically switches between Expense and Income category sets!)
    List<String> choices =
        new ArrayList<>(
            typeIdx[0] == 3
                ? activity.categories.incomeCategories(targetPrefs[0])
                : activity.categories.categories(targetPrefs[0]));
    String[] selectedCat = {r.optString("category", "")};
    if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0])) choices.add(selectedCat[0]);
    LinearLayout catHdr = activity.ui.row();
    catHdr.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    TextView catLbl = new TextView(activity);
    catLbl.setText(t("หมวดหมู่", "Category"));
    catLbl.setTextSize(12.5f);
    catLbl.setTextColor(0xff46534e);
    catLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    catHdr.addView(catLbl, new LinearLayout.LayoutParams(0, -2, 1));
    TextView catHint = activity.ui.badge(catHdr, "", 0xffe6f4ef, 0xff006b5b);
    catHint.setVisibility(View.GONE);
    coreCard.addView(catHdr, -1, -2);
    FlowLayout catChips = new FlowLayout(activity);
    catChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(6));
    coreCard.addView(catChips, -1, -2);

    Runnable[] renderCatChips = {null};
    renderCatChips[0] =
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
                  catHint.setVisibility(View.GONE);
                  renderCatChips[0].run();
                });
          }
        };

    Runnable reloadCategories =
        () -> {
          boolean incMode = typeIdx[0] == 3;
          List<String> nextList =
              incMode
                  ? activity.categories.incomeCategories(targetPrefs[0])
                  : activity.categories.categories(targetPrefs[0]);
          choices.clear();
          choices.addAll(nextList);
          if (!selectedCat[0].isEmpty() && !choices.contains(selectedCat[0])) {
            selectedCat[0] = "";
          }
          renderCatChips[0].run();
        };

    Runnable suggest =
        () -> {
          if (typeIdx[0] == 3) {
            catHint.setVisibility(View.GONE);
            renderCatChips[0].run();
            return;
          }
          String key = destinationKey(activity.ui.str(destination));
          String saved = key.isEmpty() ? "" : targetPrefs[0].getString("defaultCat:" + key, "");
          if (!saved.isEmpty() && choices.contains(saved)) {
            selectedCat[0] = saved;
            catHint.setText(t("✨ จำจากร้านนี้", "✨ Auto-matched"));
            catHint.setVisibility(View.VISIBLE);
          } else if (selectedCat[0].isEmpty()) {
            catHint.setVisibility(View.GONE);
          }
          renderCatChips[0].run();
        };
    if (!existing) suggest.run();
    else renderCatChips[0].run();
    destination.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable value) {
            suggest.run();
          }
        });

    // Compact Tappable Date Row
    String[] dateIso = {
      r.optString("date").isEmpty() ? LocalDate.now().toString() : r.optString("date")
    };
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

    // === Card 2: Payer/Receiver, Split (plus 1x4 Type bar when reviewing a slip) ===
    LinearLayout splitCard = activity.ui.sheetCard(l);
    if (slip) {
      TextView typeLbl = activity.ui.line(splitCard, t("ประเภท", "Type"), 12.5f);
      typeLbl.setTextColor(0xff46534e);
      typeLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      addTypeBar1x4.accept(splitCard);
    }

    String[][] rosterRef = {activity.members.names(targetPrefs[0])};
    List<String> ids = new ArrayList<>(Arrays.asList(rosterRef[0]));
    String[] selectedPayer = {
      ids.contains(r.optString("paid_by"))
          ? r.optString("paid_by")
          : activity.members.member(targetPrefs[0])
    };
    String[] selectedRecv = {
      r.optString("type").equals("settlement") && ids.contains(r.optString("split"))
          ? r.optString("split")
          : (ids.size() > 1 && selectedPayer[0].equals(ids.get(0)) ? ids.get(1) : ids.get(0))
    };

    TextView payerLbl = activity.ui.line(splitCard, t("คนจ่าย", "Paid by"), 12.5f);
    payerLbl.setTextColor(0xff46534e);
    payerLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout payerChips = new FlowLayout(activity);
    payerChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(8));
    splitCard.addView(payerChips, -1, -2);

    LinearLayout sharesSec = new LinearLayout(activity);
    sharesSec.setOrientation(LinearLayout.VERTICAL);

    LinearLayout receiptItemsBox = new LinearLayout(activity);
    receiptItemsBox.setOrientation(LinearLayout.VERTICAL);
    receiptItemsBox.setVisibility(View.GONE);
    LinearLayout.LayoutParams riLp = new LinearLayout.LayoutParams(-1, -2);
    riLp.setMargins(0, 0, 0, activity.ui.dp(8));
    sharesSec.addView(receiptItemsBox, riLp);
    JSONArray[] receiptItemsRef = {r.optJSONArray("items")};
    int[][] receiptItemAssignRef = {null};
    String[] receiptScRef = {r.optString("service_charge", "")};
    String[] receiptVatRef = {r.optString("vat", "")};

    long initialAmtCents = 0;
    try {
      initialAmtCents = cents(activity.ui.str(amount));
    } catch (Exception ignored) {
    }
    SplitController splitCtrl =
        new SplitController(
            activity,
            sharesSec,
            ids,
            initialAmtCents,
            (existing || !r.optString("split").isEmpty()) ? r.optString("split") : "",
            () -> {
              try {
                return cents(activity.ui.str(amount));
              } catch (Exception ignored) {
                return 0L;
              }
            });
    splitCard.addView(sharesSec, -1, -2);

    LinearLayout recvSec = new LinearLayout(activity);
    recvSec.setOrientation(LinearLayout.VERTICAL);
    TextView recvLbl = activity.ui.line(recvSec, t("คืนเงินให้", "Paid to"), 12.5f);
    recvLbl.setTextColor(0xff46534e);
    recvLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    FlowLayout recvChips = new FlowLayout(activity);
    recvSec.addView(recvChips, -1, -2);
    splitCard.addView(recvSec, -1, -2);

    TextView selfBanner = new TextView(activity);
    selfBanner.setTextSize(12.5f);
    selfBanner.setTextColor(0xff23433b);
    selfBanner.setPadding(
        activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
    activity.ui.style(selfBanner, 0xfff0f7f4, 16, 0xffcdeee4);
    splitCard.addView(selfBanner, -1, -2);

    // === Card 3: Payment Method (Chips), Bank (Spinner), Note, Void ===
    LinearLayout payCard = activity.ui.sheetCard(l);
    TextView methLbl = activity.ui.line(payCard, t("จ่ายด้วย", "Paid via"), 12.5f);
    methLbl.setTextColor(0xff46534e);
    methLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    String[] selectedMethod = {
      r.optString("payment_method", (slip && !isReceipt) ? "โอนเงิน" : "")
    };
    String[] priorMethod = {selectedMethod[0]};
    FlowLayout methodChips = new FlowLayout(activity);
    methodChips.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(6));
    payCard.addView(methodChips, -1, -2);

    LinearLayout bankSec = new LinearLayout(activity);
    bankSec.setOrientation(LinearLayout.VERTICAL);
    Spinner bank =
        activity.ui.select(
            bankSec, t("ธนาคาร", "Bank"), banks, bankLabels(banks), r.optString("bank"));
    payCard.addView(bankSec, -1, -2);

    EditText note = activity.ui.field(payCard, t("หมายเหตุ", "Note"), r.optString("note"));
    note.setHint(t("เพิ่มโน้ตสั้น ๆ...", "Add a short note..."));
    CheckBox cancel = new CheckBox(activity);
    cancel.setText(t("ยกเลิกรายการ", "Void entry"));
    cancel.setChecked(r.optString("status").equals("void"));
    if (existing) payCard.addView(cancel);

    // === Optional Recurring Shortcut Card (for new Expense / Income entries) ===
    LinearLayout recShortcutCard = activity.ui.sheetCard(l);
    recShortcutCard.setVisibility(!existing ? View.VISIBLE : View.GONE);
    CheckBox recEnableCb = new CheckBox(activity);
    recEnableCb.setText(t("ตั้งเป็นรายการประจำทุกเดือน", "Repeat monthly"));
    recEnableCb.setTextSize(14);
    recEnableCb.setTextColor(0xff141d1a);
    recEnableCb.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    recShortcutCard.addView(recEnableCb, -1, -2);

    LinearLayout recFieldsBox = new LinearLayout(activity);
    recFieldsBox.setOrientation(LinearLayout.VERTICAL);
    recFieldsBox.setVisibility(View.GONE);
    int initRecDay = LocalDate.now().getDayOfMonth();
    try {
      initRecDay = LocalDate.parse(dateIso[0]).getDayOfMonth();
    } catch (Exception ignored) {
    }
    int[] recDayRef = {Recurring.clampDay(initRecDay)};
    boolean[] recEomRef = {false};
    boolean[] recAutoRef = {true};
    boolean[] recLimitedRef = {false};

    TextView rDayLbl = activity.ui.line(recFieldsBox, t("ลงทุกวันที่", "Day of month"), 12f);
    rDayLbl.setTextColor(0xff46534e);
    rDayLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayLbl.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(2));

    LinearLayout rDayRow = activity.ui.row();
    LinearLayout rDayStep = activity.ui.row();
    rDayStep.setPadding(activity.ui.dp(6), activity.ui.dp(3), activity.ui.dp(6), activity.ui.dp(3));
    activity.ui.style(rDayStep, 0xfff4f8f6, 14, 0xffd9e5e0);
    TextView rDayMin = new TextView(activity);
    rDayMin.setText("−");
    rDayMin.setTextSize(16);
    rDayMin.setTextColor(0xff005144);
    rDayMin.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayMin.setGravity(Gravity.CENTER);
    activity.ui.style(rDayMin, 0xffffffff, 10, 0);
    rDayStep.addView(
        rDayMin, new LinearLayout.LayoutParams(activity.ui.dp(28), activity.ui.dp(28)));

    EditText rDayEt = new EditText(activity);
    rDayEt.setSingleLine();
    rDayEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    rDayEt.setGravity(Gravity.CENTER);
    rDayEt.setTextSize(14);
    rDayEt.setTextColor(0xff141d1a);
    rDayEt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayEt.setBackground(null);
    rDayEt.setText(String.valueOf(recDayRef[0]));
    rDayStep.addView(rDayEt, new LinearLayout.LayoutParams(0, -2, 1));

    TextView rDayPls = new TextView(activity);
    rDayPls.setText("+");
    rDayPls.setTextSize(16);
    rDayPls.setTextColor(0xff005144);
    rDayPls.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rDayPls.setGravity(Gravity.CENTER);
    activity.ui.style(rDayPls, 0xffffffff, 10, 0);
    rDayStep.addView(
        rDayPls, new LinearLayout.LayoutParams(activity.ui.dp(28), activity.ui.dp(28)));
    LinearLayout.LayoutParams rdsLp = new LinearLayout.LayoutParams(0, -2, 1);
    rdsLp.setMargins(0, 0, activity.ui.dp(8), 0);
    rDayRow.addView(rDayStep, rdsLp);

    TextView rEomBtn = new TextView(activity);
    rEomBtn.setText(t("วันสิ้นเดือน", "End of month"));
    rEomBtn.setTextSize(12);
    rEomBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    rEomBtn.setPadding(
        activity.ui.dp(11), activity.ui.dp(8), activity.ui.dp(11), activity.ui.dp(8));
    rDayRow.addView(rEomBtn, -2, -2);
    LinearLayout.LayoutParams rdrLp = new LinearLayout.LayoutParams(-1, -2);
    rdrLp.setMargins(0, activity.ui.dp(2), 0, activity.ui.dp(8));
    recFieldsBox.addView(rDayRow, rdrLp);

    LinearLayout rModeSeg = activity.ui.row();
    rModeSeg.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    activity.ui.style(rModeSeg, 0xffeef5f2, 16, 0);
    TextView rAutoBtn = new TextView(activity);
    rAutoBtn.setText(t("ลงอัตโนมัติ (ต้นเดือน)", "Auto-post (1st)"));
    rAutoBtn.setTextSize(11.5f);
    rAutoBtn.setGravity(Gravity.CENTER);
    rAutoBtn.setPadding(activity.ui.dp(6), activity.ui.dp(7), activity.ui.dp(6), activity.ui.dp(7));
    rModeSeg.addView(rAutoBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView rConfBtn = new TextView(activity);
    rConfBtn.setText(t("รอยืนยันเมื่อถึงวัน", "Confirm when due"));
    rConfBtn.setTextSize(11.5f);
    rConfBtn.setGravity(Gravity.CENTER);
    rConfBtn.setPadding(activity.ui.dp(6), activity.ui.dp(7), activity.ui.dp(6), activity.ui.dp(7));
    rModeSeg.addView(rConfBtn, new LinearLayout.LayoutParams(0, -2, 1));
    recFieldsBox.addView(rModeSeg, -1, -2);

    LinearLayout rInstSeg = activity.ui.row();
    rInstSeg.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
    activity.ui.style(rInstSeg, 0xffeef5f2, 16, 0);
    TextView rForeverBtn = new TextView(activity);
    rForeverBtn.setText(t("ทำซ้ำเรื่อยๆ", "Repeat forever"));
    rForeverBtn.setTextSize(11.5f);
    rForeverBtn.setGravity(Gravity.CENTER);
    rForeverBtn.setPadding(
        activity.ui.dp(6), activity.ui.dp(7), activity.ui.dp(6), activity.ui.dp(7));
    rInstSeg.addView(rForeverBtn, new LinearLayout.LayoutParams(0, -2, 1));
    TextView rLimitedBtn = new TextView(activity);
    rLimitedBtn.setText(t("จำกัดจำนวนงวด", "Fixed installments"));
    rLimitedBtn.setTextSize(11.5f);
    rLimitedBtn.setGravity(Gravity.CENTER);
    rLimitedBtn.setPadding(
        activity.ui.dp(6), activity.ui.dp(7), activity.ui.dp(6), activity.ui.dp(7));
    rInstSeg.addView(rLimitedBtn, new LinearLayout.LayoutParams(0, -2, 1));
    LinearLayout.LayoutParams risLp = new LinearLayout.LayoutParams(-1, -2);
    risLp.setMargins(0, activity.ui.dp(8), 0, 0);
    recFieldsBox.addView(rInstSeg, risLp);

    LinearLayout rInstRow = activity.ui.row();
    rInstRow.setVisibility(View.GONE);
    LinearLayout.LayoutParams rirLp = new LinearLayout.LayoutParams(-1, -2);
    rirLp.setMargins(0, activity.ui.dp(8), 0, 0);
    LinearLayout rCurCol = new LinearLayout(activity);
    rCurCol.setOrientation(LinearLayout.VERTICAL);
    EditText rCurInstEt =
        activity.ui.field(rCurCol, t("งวดนี้ (งวดที่)", "This installment #"), "");
    rCurInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    rCurInstEt.setHint(t("เช่น 1, 13", "e.g. 1, 13"));
    LinearLayout.LayoutParams rccl = new LinearLayout.LayoutParams(0, -2, 1);
    rccl.setMargins(0, 0, activity.ui.dp(6), 0);
    rInstRow.addView(rCurCol, rccl);

    LinearLayout rMaxCol = new LinearLayout(activity);
    rMaxCol.setOrientation(LinearLayout.VERTICAL);
    EditText rMaxInstEt =
        activity.ui.field(rMaxCol, t("จำนวนงวดทั้งหมด", "Total installments"), "");
    rMaxInstEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    rMaxInstEt.setHint(t("เช่น 48", "e.g. 48"));
    LinearLayout.LayoutParams rmcl = new LinearLayout.LayoutParams(0, -2, 1);
    rmcl.setMargins(activity.ui.dp(6), 0, 0, 0);
    rInstRow.addView(rMaxCol, rmcl);
    recFieldsBox.addView(rInstRow, rirLp);

    TextView rNoteTv = new TextView(activity);
    rNoteTv.setTextSize(11.5f);
    rNoteTv.setTextColor(0xff005144);
    rNoteTv.setPadding(
        activity.ui.dp(10), activity.ui.dp(7), activity.ui.dp(10), activity.ui.dp(7));
    activity.ui.style(rNoteTv, 0xffe6f4ef, 12, 0xffc6e6dc);
    LinearLayout.LayoutParams rntLp = new LinearLayout.LayoutParams(-1, -2);
    rntLp.setMargins(0, activity.ui.dp(8), 0, 0);
    recFieldsBox.addView(rNoteTv, rntLp);
    recShortcutCard.addView(recFieldsBox, -1, -2);

    Runnable updateRecShortcut =
        () -> {
          rDayStep.setAlpha(recEomRef[0] ? 0.45f : 1f);
          activity.ui.style(
              rEomBtn, recEomRef[0] ? 0xff006b5b : 0xfff4f8f6, 12, recEomRef[0] ? 0 : 0xffd9e5e0);
          rEomBtn.setTextColor(recEomRef[0] ? 0xffffffff : 0xff141d1a);
          activity.ui.style(rAutoBtn, recAutoRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rAutoBtn.setTextColor(recAutoRef[0] ? 0xffffffff : 0xff46534e);
          rAutoBtn.setTypeface(Typeface.DEFAULT, recAutoRef[0] ? Typeface.BOLD : Typeface.NORMAL);
          activity.ui.style(rConfBtn, !recAutoRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rConfBtn.setTextColor(!recAutoRef[0] ? 0xffffffff : 0xff46534e);
          rConfBtn.setTypeface(Typeface.DEFAULT, !recAutoRef[0] ? Typeface.BOLD : Typeface.NORMAL);

          activity.ui.style(rForeverBtn, !recLimitedRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rForeverBtn.setTextColor(!recLimitedRef[0] ? 0xffffffff : 0xff46534e);
          rForeverBtn.setTypeface(
              Typeface.DEFAULT, !recLimitedRef[0] ? Typeface.BOLD : Typeface.NORMAL);
          activity.ui.style(rLimitedBtn, recLimitedRef[0] ? 0xff006b5b : 0x00000000, 12, 0);
          rLimitedBtn.setTextColor(recLimitedRef[0] ? 0xffffffff : 0xff46534e);
          rLimitedBtn.setTypeface(
              Typeface.DEFAULT, recLimitedRef[0] ? Typeface.BOLD : Typeface.NORMAL);
          rInstRow.setVisibility(recLimitedRef[0] ? View.VISIBLE : View.GONE);

          LocalDate thisDay = LocalDate.now();
          try {
            thisDay = LocalDate.parse(dateIso[0]);
          } catch (Exception ignored) {
          }
          LocalDate nextMonthDate =
              Recurring.scheduledDate(
                  YearMonth.from(thisDay).plusMonths(1), recDayRef[0], recEomRef[0]);
          String modeTxt =
              recAutoRef[0] ? t("ลงอัตโนมัติ ", "Auto-posts ") : t("รอยืนยัน ", "Confirm on ");
          int curI = 1, maxI = 0;
          if (recLimitedRef[0]) {
            try {
              if (!activity.ui.str(rCurInstEt).isEmpty())
                curI = Math.max(1, Integer.parseInt(activity.ui.str(rCurInstEt)));
            } catch (Exception ignored) {
            }
            try {
              if (!activity.ui.str(rMaxInstEt).isEmpty())
                maxI = Math.max(0, Integer.parseInt(activity.ui.str(rMaxInstEt)));
            } catch (Exception ignored) {
            }
          }
          if (recLimitedRef[0] && maxI > 0) {
            if (curI >= maxI) {
              rNoteTv.setText(
                  t(
                      "✓ งวดนี้ ("
                          + curI
                          + "/"
                          + maxI
                          + ") ลงวันที่ "
                          + activity.fmt.shortThaiDate(thisDay)
                          + "\n• เป็นงวดสุดท้าย ไม่สร้างรอบถัดไป",
                      "✓ This ("
                          + curI
                          + "/"
                          + maxI
                          + ") on "
                          + activity.fmt.shortThaiDate(thisDay)
                          + "\n• Final installment, won't repeat"));
            } else {
              rNoteTv.setText(
                  t(
                      "✓ งวดนี้ ("
                          + curI
                          + "/"
                          + maxI
                          + ") ลงวันที่ "
                          + activity.fmt.shortThaiDate(thisDay)
                          + "\n• งวดถัดไป ("
                          + (curI + 1)
                          + "/"
                          + maxI
                          + ") "
                          + modeTxt
                          + activity.fmt.shortThaiDate(nextMonthDate),
                      "✓ This ("
                          + curI
                          + "/"
                          + maxI
                          + ") on "
                          + activity.fmt.shortThaiDate(thisDay)
                          + "\n• Next ("
                          + (curI + 1)
                          + "/"
                          + maxI
                          + ") "
                          + modeTxt
                          + activity.fmt.shortThaiDate(nextMonthDate)));
            }
          } else if (recLimitedRef[0]) {
            rNoteTv.setText(
                t(
                    "กรอกจำนวนงวดทั้งหมด (เช่น 48) • เว้นช่องงวดนี้ว่างจะเริ่มนับเป็นงวดที่ 1",
                    "Enter total installments (e.g. 48) • Blank starts at installment 1"));
          } else {
            rNoteTv.setText(
                t(
                    "✓ งวดนี้ลงวันที่ "
                        + activity.fmt.shortThaiDate(thisDay)
                        + "\n• รอบถัดไป "
                        + modeTxt
                        + activity.fmt.shortThaiDate(nextMonthDate)
                        + " (ทำซ้ำเรื่อยๆ)",
                    "✓ This entry on "
                        + activity.fmt.shortThaiDate(thisDay)
                        + "\n• Next "
                        + modeTxt
                        + activity.fmt.shortThaiDate(nextMonthDate)
                        + " (repeats monthly)"));
          }
        };

    recEnableCb.setOnCheckedChangeListener(
        (b, checked) -> {
          recFieldsBox.setVisibility(checked ? View.VISIBLE : View.GONE);
          if (checked) updateRecShortcut.run();
        });
    rDayMin.setOnClickListener(
        v -> {
          recEomRef[0] = false;
          recDayRef[0] = Recurring.clampDay(recDayRef[0] - 1);
          rDayEt.setText(String.valueOf(recDayRef[0]));
          updateRecShortcut.run();
        });
    rDayPls.setOnClickListener(
        v -> {
          recEomRef[0] = false;
          recDayRef[0] = Recurring.clampDay(recDayRef[0] + 1);
          rDayEt.setText(String.valueOf(recDayRef[0]));
          updateRecShortcut.run();
        });
    rEomBtn.setOnClickListener(
        v -> {
          recEomRef[0] = !recEomRef[0];
          updateRecShortcut.run();
        });
    rAutoBtn.setOnClickListener(
        v -> {
          recAutoRef[0] = true;
          updateRecShortcut.run();
        });
    rConfBtn.setOnClickListener(
        v -> {
          recAutoRef[0] = false;
          updateRecShortcut.run();
        });
    rForeverBtn.setOnClickListener(
        v -> {
          recLimitedRef[0] = false;
          updateRecShortcut.run();
        });
    rLimitedBtn.setOnClickListener(
        v -> {
          recLimitedRef[0] = true;
          updateRecShortcut.run();
        });
    android.text.TextWatcher recShortcutWatch =
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

          public void onTextChanged(CharSequence s, int st, int b, int c) {}

          public void afterTextChanged(android.text.Editable s) {
            try {
              int d = Integer.parseInt(activity.ui.str(rDayEt));
              if (d >= 1 && d <= 31) {
                recDayRef[0] = d;
                recEomRef[0] = false;
              }
            } catch (Exception ignored) {
            }
            if (recEnableCb.isChecked()) updateRecShortcut.run();
          }
        };
    rDayEt.addTextChangedListener(recShortcutWatch);
    rCurInstEt.addTextChangedListener(recShortcutWatch);
    rMaxInstEt.addTextChangedListener(recShortcutWatch);
    dateDisplay.addTextChangedListener(recShortcutWatch);

    // === Sticky Bottom Action Bar ===
    LinearLayout bottomBar = activity.ui.row();
    bottomBar.setBackgroundColor(0xffffffff);
    bottomBar.setPadding(
        activity.ui.dp(14), activity.ui.dp(10), activity.ui.dp(14), activity.ui.dp(12));
    View divider = new View(activity);
    divider.setBackgroundColor(0xffdce7e2);
    root.addView(divider, -1, Math.max(1, activity.ui.dp(1)));
    Button cancelBtn = activity.ui.subtleButton(bottomBar, t("ยกเลิก", "Cancel"), dlg::dismiss);
    cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    ((LinearLayout.LayoutParams) cancelBtn.getLayoutParams())
        .setMargins(0, 0, activity.ui.dp(8), 0);
    Button saveBtn = activity.ui.button(bottomBar, t("บันทึก", "Save"), () -> {});
    root.addView(bottomBar, -1, -2);

    Runnable[] refreshForm = {null};
    Runnable updateAmounts =
        () -> {
          long cVal = 0;
          try {
            cVal = cents(activity.ui.str(amount));
          } catch (Exception ignored) {
          }
          boolean isInc = typeIdx[0] == 3;
          splitCtrl.updateMath();
          if (isInc) {
            saveBtn.setText(
                cVal > 0
                    ? t(
                        "บันทึกรายรับ +" + activity.fmt.baht(cVal),
                        "Save income +" + activity.fmt.baht(cVal))
                    : t("บันทึกรายรับ", "Save income"));
          } else {
            saveBtn.setText(
                cVal > 0
                    ? t("บันทึก " + activity.fmt.baht(cVal), "Save " + activity.fmt.baht(cVal))
                    : t("บันทึก", "Save"));
          }
        };

    java.util.function.IntConsumer selectType =
        idx -> {
          boolean wasInc = typeIdx[0] == 3;
          boolean nowInc = idx == 3;
          if (idx == 2) {
            priorMethod[0] = selectedMethod[0];
            selectedMethod[0] = "โอนเงิน";
            if (activity.ui.str(title).isEmpty())
              title.setHint(t("โอนระหว่างบัญชี", "Own-account transfer"));
          } else {
            if (typeIdx[0] == 2) selectedMethod[0] = priorMethod[0];
            title.setHint(
                nowInc
                    ? t("เช่น เงินเดือน, โบนัส, ปันผล", "e.g. Salary, Bonus, Dividend")
                    : t("เช่น กาแฟ, ข้าวเที่ยง", "e.g. Coffee, Lunch"));
          }
          typeIdx[0] = idx;
          if (wasInc != nowInc) {
            reloadCategories.run();
            if (!nowInc && !existing) suggest.run();
          }
          refreshForm[0].run();
        };

    for (int i = 0; i < 4; i++) {
      int idx = i;
      segBtns[i].setOnClickListener(v -> selectType.accept(idx));
    }

    refreshForm[0] =
        () -> {
          boolean isInc = typeIdx[0] == 3;
          if (targetGroupChipsFinal != null) {
            targetGroupChipsFinal.removeAllViews();
            for (Groups.Entry ge : allGroups) {
              boolean act = ge.id.equals(targetGroupId[0]);
              activity.ui.m3Chip(
                  targetGroupChipsFinal,
                  (ge.isLocal ? "👤 " : "👥 ") + ge.name,
                  act,
                  () -> {
                    if (act) return;
                    targetGroupId[0] = ge.id;
                    targetPrefs[0] = Groups.prefs(activity, ge.id);
                    reloadCategories.run();
                    rosterRef[0] = activity.members.names(targetPrefs[0]);
                    ids.clear();
                    ids.addAll(Arrays.asList(rosterRef[0]));
                    selectedPayer[0] = activity.members.member(targetPrefs[0]);
                    long curAmt = 0;
                    try {
                      curAmt = cents(activity.ui.str(amount));
                    } catch (Exception ignored) {
                    }
                    splitCtrl.resetRoster(ids, curAmt, "");
                    selectedRecv[0] =
                        ids.size() > 1 && selectedPayer[0].equals(ids.get(0))
                            ? ids.get(1)
                            : ids.get(0);
                    suggest.run();
                    refreshForm[0].run();
                  });
            }
          }
          int[] segActColors = {0xffc63d32, 0xffb85d00, 0xff3b5ccc, 0xff0f8a5f};
          for (int i = 0; i < 4; i++) {
            boolean act = i == typeIdx[0];
            int actBg = segActColors[i];
            activity.ui.style(segBtns[i], act ? actBg : 0x00000000, 14, 0);
            segBtns[i].setTextColor(act ? 0xffffffff : 0xff3b4b45);
            segBtns[i].setTypeface(Typeface.DEFAULT, act ? Typeface.BOLD : Typeface.NORMAL);
          }

          // Visual feedback for Income vs Expense
          if (!slip && !existing) {
            hTitle.setText(isInc ? t("เพิ่มรายรับ", "Add income") : t("เพิ่มรายการ", "Add entry"));
          }
          bahtPrefix.setText(isInc ? "+฿" : "฿");
          bahtPrefix.setTextColor(isInc ? 0xff0f8a5f : 0xff006b5b);
          amount.setTextColor(isInc ? 0xff0f8a5f : 0xff141d1a);
          activity.ui.style(
              amtWrap, isInc ? 0xfff3fbf7 : 0xfff7faf8, 16, isInc ? 0xff0f8a5f : 0xffd9e5e0);
          destLbl.setText(
              isInc ? t("ที่มา / ผู้โอน", "Source / From") : t("ร้านค้า / ปลายทาง", "Merchant"));
          catLbl.setText(
              isInc ? t("หมวดหมู่รายรับ", "Income category") : t("หมวดหมู่", "Category"));
          payerLbl.setText(isInc ? t("เข้าบัญชีใคร", "Received by") : t("คนจ่าย", "Paid by"));
          methLbl.setText(isInc ? t("รับทาง", "Received via") : t("จ่ายด้วย", "Paid via"));
          activity.ui.style(saveBtn, isInc ? 0xff0f8a5f : 0xff006b5b, 20, 0);
          boolean showCats = typeIdx[0] == 0 || typeIdx[0] == 3;
          catHdr.setVisibility(showCats ? View.VISIBLE : View.GONE);
          catChips.setVisibility(showCats ? View.VISIBLE : View.GONE);
          recShortcutCard.setVisibility((!existing && showCats) ? View.VISIBLE : View.GONE);

          payerChips.removeAllViews();
          for (String id : ids) {
            activity.ui.m3Chip(
                payerChips,
                id,
                id.equals(selectedPayer[0]),
                () -> {
                  selectedPayer[0] = id;
                  if (selectedRecv[0].equals(id) && ids.size() > 1) {
                    for (String other : ids)
                      if (!other.equals(id)) {
                        selectedRecv[0] = other;
                        break;
                      }
                  }
                  refreshForm[0].run();
                });
          }
          recvChips.removeAllViews();
          for (String id : ids) {
            if (id.equals(selectedPayer[0])) continue;
            activity.ui.m3Chip(
                recvChips,
                id,
                id.equals(selectedRecv[0]),
                () -> {
                  selectedRecv[0] = id;
                  refreshForm[0].run();
                });
          }
          if (isInc) {
            selfBanner.setText(
                t(
                    "✓ บันทึกเป็นรายรับส่วนตัวของ "
                        + selectedPayer[0]
                        + " • ไม่กระทบยอด \"ยอดรอเคลียร์\"",
                    "✓ Saved as personal income for "
                        + selectedPayer[0]
                        + " • Does not affect group settlements"));
            activity.ui.style(selfBanner, 0xffedf8f3, 16, 0xffbde5d2);
            selfBanner.setTextColor(0xff0c724e);
          } else {
            selfBanner.setText(
                billPayHint
                    ? t(
                        "ตรวจพบสลิปจ่ายบิลบัตรเครดิต •"
                            + " แนะนำตั้งเป็นโอนเองเพื่อไม่ให้นับซ้ำกับรายการรูดบัตร",
                        "Credit card bill payment detected • Suggested as Transfer to avoid"
                            + " double-counting card charges")
                    : t(
                        "ย้ายเงินระหว่างบัญชีของ "
                            + selectedPayer[0]
                            + " • ไม่นับรวมในรายจ่ายและยอดค้าง",
                        "Own-account transfer for "
                            + selectedPayer[0]
                            + " • Excluded from expenses and balances"));
            activity.ui.style(selfBanner, 0xfff0f7f4, 16, 0xffcdeee4);
            selfBanner.setTextColor(0xff23433b);
          }
          sharesSec.setVisibility(typeIdx[0] == 0 ? View.VISIBLE : View.GONE);
          recvSec.setVisibility(typeIdx[0] == 1 ? View.VISIBLE : View.GONE);
          selfBanner.setVisibility((typeIdx[0] == 2 || typeIdx[0] == 3) ? View.VISIBLE : View.GONE);

          methodChips.removeAllViews();
          String[] mLabels = methodLabels(methods);
          for (int i = 1; i < methods.length; i++) {
            String key = methods[i];
            String lbl = mLabels[i];
            boolean act = key.equals(selectedMethod[0]);
            activity.ui.m3Chip(
                methodChips,
                lbl,
                act,
                () -> {
                  if (typeIdx[0] == 2) return;
                  selectedMethod[0] = act ? "" : key;
                  priorMethod[0] = selectedMethod[0];
                  refreshForm[0].run();
                });
          }
          boolean isCash = "เงินสด".equals(selectedMethod[0]);
          bankSec.setVisibility(isCash ? View.GONE : View.VISIBLE);
          if (isCash) bank.setSelection(0);
          updateAmounts.run();
        };

    Runnable[] renderReceiptItems = {null};
    renderReceiptItems[0] =
        () -> {
          receiptItemsBox.removeAllViews();
          JSONArray itemsArr = receiptItemsRef[0];
          if (itemsArr == null || itemsArr.length() == 0 || ids.size() < 2) {
            receiptItemsBox.setVisibility(View.GONE);
            return;
          }
          if (receiptItemAssignRef[0] == null
              || receiptItemAssignRef[0].length != itemsArr.length()) {
            receiptItemAssignRef[0] = new int[itemsArr.length()];
          }
          int[] assigns = receiptItemAssignRef[0];
          receiptItemsBox.setVisibility(View.VISIBLE);
          activity.ui.style(receiptItemsBox, 0xfff5fbf8, 16, 0xffcdeee4);
          receiptItemsBox.setPadding(
              activity.ui.dp(10), activity.ui.dp(8), activity.ui.dp(10), activity.ui.dp(8));

          LinearLayout hdrR = activity.ui.row();
          TextView hdrT = new TextView(activity);
          hdrT.setText(
              t(
                  "✨ รายการจากใบเสร็จ (" + itemsArr.length() + ") • แตะชื่อเพื่อแยกรายคน",
                  "✨ Receipt items (" + itemsArr.length() + ") • Tap to assign"));
          hdrT.setTextSize(12);
          hdrT.setTextColor(0xff005144);
          hdrT.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          hdrR.addView(hdrT, new LinearLayout.LayoutParams(0, -2, 1));
          receiptItemsBox.addView(hdrR, -1, -2);

          if (!receiptScRef[0].isEmpty() || !receiptVatRef[0].isEmpty()) {
            StringBuilder svInfo = new StringBuilder();
            if (!receiptScRef[0].isEmpty()) svInfo.append("SC ฿").append(receiptScRef[0]);
            if (!receiptVatRef[0].isEmpty()) {
              if (svInfo.length() > 0) svInfo.append(" • ");
              svInfo.append("VAT ฿").append(receiptVatRef[0]);
            }
            TextView svTv =
                activity.ui.muted(
                    receiptItemsBox,
                    svInfo.toString() + t(" (เฉลี่ยตามสัดส่วนอัตโนมัติ)", " (auto-prorated)"),
                    11);
            svTv.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(4));
          }

          int[] memberBgs = {
            0xffe6f4ef, 0xffefe8fb, 0xfffff3e0, 0xffe8f0fe, 0xfffce8ec, 0xffe0f2f1
          };
          int[] memberFgs = {
            0xff006b5b, 0xff6246b0, 0xffb25000, 0xff1a56db, 0xffad1457, 0xff00695c
          };

          for (int k = 0; k < itemsArr.length(); k++) {
            JSONObject itObj = itemsArr.optJSONObject(k);
            if (itObj == null) continue;
            int itemIdx = k;
            String itemName = itObj.optString("name");
            long itemCents = itObj.optLong("cents", 0);
            if (itemCents <= 0) {
              try {
                itemCents = cents(itObj.optString("amount"));
              } catch (Exception ignored) {
              }
            }
            int assigned = assigns[itemIdx];
            if (assigned > ids.size()) assigned = 0;

            LinearLayout itemRow = activity.ui.row();
            itemRow.setPadding(0, activity.ui.dp(4), 0, activity.ui.dp(4));
            TextView nmTv = new TextView(activity);
            nmTv.setText(itemName);
            nmTv.setTextSize(12.5f);
            nmTv.setTextColor(0xff141d1a);
            nmTv.setSingleLine();
            nmTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            itemRow.addView(nmTv, new LinearLayout.LayoutParams(0, -2, 1));

            TextView prTv = new TextView(activity);
            prTv.setText(activity.fmt.baht(itemCents));
            prTv.setTextSize(12.5f);
            prTv.setTextColor(0xff3b4b45);
            prTv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            prTv.setPadding(activity.ui.dp(6), 0, activity.ui.dp(8), 0);
            itemRow.addView(prTv, -2, -2);

            String pillTxt = assigned == 0 ? t("หารกัน", "Shared") : ids.get(assigned - 1);
            int pBg = memberBgs[assigned % memberBgs.length];
            int pFg = memberFgs[assigned % memberFgs.length];
            TextView whoPill = activity.ui.badge(itemRow, pillTxt + " ▾", pBg, pFg);
            whoPill.setOnClickListener(
                v -> {
                  assigns[itemIdx] = (assigns[itemIdx] + 1) % (ids.size() + 1);
                  Map<String, Long> personalMap = new LinkedHashMap<>();
                  for (int j = 0; j < itemsArr.length(); j++) {
                    int a = assigns[j];
                    if (a >= 1 && a <= ids.size()) {
                      JSONObject jo = itemsArr.optJSONObject(j);
                      if (jo == null) continue;
                      long ic = jo.optLong("cents", 0);
                      if (ic <= 0) {
                        try {
                          ic = cents(jo.optString("amount"));
                        } catch (Exception ignored) {
                        }
                      }
                      if (ic > 0) {
                        String mem = ids.get(a - 1);
                        personalMap.put(mem, personalMap.getOrDefault(mem, 0L) + ic);
                      }
                    }
                  }
                  splitCtrl.applyReceiptItems(personalMap);
                  renderReceiptItems[0].run();
                });
            receiptItemsBox.addView(itemRow, -1, -2);
          }

          LinearLayout footRow = activity.ui.row();
          footRow.setPadding(0, activity.ui.dp(4), 0, 0);
          TextView copyNoteBtn =
              activity.ui.badge(
                  footRow,
                  t("📝 ใส่รายการในโน้ต", "📝 Copy items to note"),
                  0xffffffff,
                  0xff005144);
          copyNoteBtn.setOnClickListener(
              v -> {
                StringBuilder sb = new StringBuilder();
                for (int j = 0; j < itemsArr.length(); j++) {
                  JSONObject jo = itemsArr.optJSONObject(j);
                  if (jo == null) continue;
                  if (sb.length() > 0) sb.append(", ");
                  sb.append(jo.optString("name")).append(" ").append(jo.optString("amount"));
                }
                String curN = activity.ui.str(note);
                String addN = sb.toString();
                if (!addN.isEmpty()) {
                  note.setText(curN.isEmpty() ? addN : curN + "\n" + addN);
                  activity.ui.toast(t("คัดลอกรายการลงหมายเหตุแล้ว", "Items copied to note"));
                }
              });
          receiptItemsBox.addView(footRow, -1, -2);
        };

    Runnable refreshDupBanner =
        () -> {
          dupBannerHost.removeAllViews();
          if (!slip || existing || existingForDupCheck.isEmpty()) {
            dupBannerHost.setVisibility(View.GONE);
            return;
          }
          long curAmtCents = 0;
          try {
            if (!activity.ui.str(amount).isEmpty()) curAmtCents = cents(activity.ui.str(amount));
          } catch (Exception ignored) {
          }
          if (curAmtCents <= 0) {
            dupBannerHost.setVisibility(View.GONE);
            return;
          }
          final long finalAmtCents = curAmtCents;
          Statements.ExistingEntry match =
              Statements.findDuplicateCandidate(
                  dateIso[0],
                  finalAmtCents,
                  activity.ui.str(title),
                  selectedMethod[0],
                  r.optString("photo"),
                  existingForDupCheck);
          if (match == null) {
            dupBannerHost.setVisibility(View.GONE);
            return;
          }
          dupBannerHost.setVisibility(View.VISIBLE);
          activity.ui.style(dupBannerHost, 0xfffff4e3, 18, 0xfff5d7a8);
          dupBannerHost.setPadding(
              activity.ui.dp(12), activity.ui.dp(10), activity.ui.dp(12), activity.ui.dp(10));
          TextView dHdr = new TextView(activity);
          dHdr.setText(
              "__slip__".equals(match.groupId)
                  ? t("⚠ พบสลิปยอดเท่ากันในคิวรอตรวจ", "⚠ Matching slip found in queue")
                  : t("⚠ พบรายการยอดเท่ากันที่บันทึกไว้แล้ว", "⚠ Matching saved entry found"));
          dHdr.setTextSize(12.5f);
          dHdr.setTextColor(0xff9c4a00);
          dHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          dupBannerHost.addView(dHdr, -1, -2);

          TextView dSub = new TextView(activity);
          dSub.setText(
              match.description
                  + " • "
                  + activity.fmt.baht(match.cents)
                  + " • "
                  + match.date
                  + " ["
                  + match.groupName
                  + "]");
          dSub.setTextSize(11.5f);
          dSub.setTextColor(0xff6b4a1f);
          dSub.setPadding(0, activity.ui.dp(2), 0, activity.ui.dp(6));
          dupBannerHost.addView(dSub, -1, -2);

          LinearLayout actRow = activity.ui.row();
          activity.ui.chipButton(
              actRow,
              t("✕ ข้าม (ซ้ำ)", "✕ Skip dup"),
              0xffffffff,
              0xff9c4a00,
              () -> {
                String pid = r.optString("photo");
                activity.slips.edit().putString(pid, "").apply();
                new File(activity.getFilesDir(), pid + ".jpg").delete();
                dlg.dismiss();
                activity.render();
                activity.ui.toast(t("ข้ามรายการซ้ำแล้ว", "Duplicate skipped"));
              });
          if (!"__slip__".equals(match.groupId)) {
            activity.ui.chipButton(
                actRow,
                t("🔗 รวมเข้าตัวเดิม", "🔗 Merge into existing"),
                0xff006b5b,
                0xffffffff,
                () -> {
                  try {
                    SharedPreferences gp = Groups.prefs(activity, match.groupId);
                    JSONObject existObj = null;
                    String outRaw = gp.getString("out-" + match.id, "");
                    if (!outRaw.isEmpty()) existObj = new JSONObject(outRaw);
                    if (existObj == null) {
                      JSONArray cache = new JSONArray(gp.getString("cache", "[]"));
                      for (int ci = 0; ci < cache.length(); ci++) {
                        JSONObject cj = cache.getJSONObject(ci);
                        if (match.id.equals(cj.optString("id"))) {
                          existObj = cj;
                          break;
                        }
                      }
                    }
                    if (existObj == null) {
                      activity.ui.toast(t("ไม่พบรายการเดิม", "Original entry not found"));
                      return;
                    }
                    String[] splitErr = {""};
                    String mergedSplit =
                        typeIdx[0] == 0 ? splitCtrl.buildSplitOrError(finalAmtCents, splitErr) : "";
                    if (!mergedSplit.isEmpty() && Group.isCustomSplit(mergedSplit)) {
                      existObj.put("split", mergedSplit);
                    }
                    if (!activity.ui.str(note).isEmpty()) {
                      String oldNote = existObj.optString("note", "");
                      existObj.put(
                          "note",
                          oldNote.isEmpty()
                              ? activity.ui.str(note)
                              : oldNote + " | " + activity.ui.str(note));
                    }
                    existObj.put("change", UUID.randomUUID().toString());
                    SharedPreferences.Editor ged = gp.edit();
                    ged.putString("out-" + match.id, existObj.toString());
                    String pid = r.optString("photo");
                    if (!pid.isEmpty()) {
                      ged.putString("receipt-" + match.id, pid);
                      activity.slips.edit().putString(pid, "").apply();
                    }
                    ged.apply();
                    dlg.dismiss();
                    activity.render();
                    if (match.groupId.equals(Groups.activeId(activity))) activity.sheets.sync();
                    activity.ui.toast(
                        t(
                            "รวมรายละเอียดใบเสร็จเข้าตัวเดิมแล้ว",
                            "Merged receipt into existing entry"));
                  } catch (Exception ex) {
                    activity.ui.toast(t("รวมรายการไม่สำเร็จ", "Failed to merge"));
                  }
                });
          }
          dupBannerHost.addView(actRow, -1, -2);
        };

    amount.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(android.text.Editable s) {
            updateAmounts.run();
            refreshDupBanner.run();
          }
        });

    if (aiBtnHolder[0] != null) {
      aiBtnHolder[0].setOnClickListener(
          v -> {
            aiBtnHolder[0].setEnabled(false);
            aiBtnHolder[0].setText(t("✨ กำลังอ่าน...", "✨ Reading..."));
            List<String> catsSnapshot = new ArrayList<>(choices);
            Main.network.execute(
                () -> {
                  try {
                    Bitmap bmp =
                        Photos.decode(
                            activity.getApplicationContext(),
                            Uri.fromFile(new File(activity.getFilesDir(), receipt + ".jpg")),
                            1600);
                    JSONObject ai;
                    try {
                      ai =
                          isReceipt
                              ? Gemini.parseReceipt(
                                  activity.getApplicationContext(), bmp, catsSnapshot)
                              : Gemini.parseSlip(
                                  activity.getApplicationContext(), bmp, catsSnapshot);
                    } finally {
                      bmp.recycle();
                    }
                    activity.runOnUiThread(
                        () -> {
                          aiBtnHolder[0].setEnabled(true);
                          aiBtnHolder[0].setText(t("✨ อ่านด้วย AI", "✨ Scan with AI"));
                          if (!dlg.isShowing()) return;
                          for (String k : new String[] {"reference", "time"})
                            if (!ai.optString(k).isEmpty())
                              try {
                                r.put(k, ai.optString(k));
                              } catch (JSONException ignored) {
                              }
                          if (!ai.optString("amount").isEmpty())
                            amount.setText(ai.optString("amount"));
                          if (!ai.optString("destination").isEmpty())
                            destination.setText(ai.optString("destination"));
                          if (!ai.optString("description").isEmpty())
                            title.setText(ai.optString("description"));
                          else if (!ai.optString("destination").isEmpty())
                            title.setText(ai.optString("destination"));
                          if (!ai.optString("date").isEmpty()) {
                            dateIso[0] = ai.optString("date");
                            dateDisplay.setText(activity.fmt.formatDisplayDate(dateIso[0]));
                          }
                          if (!ai.optString("bank").isEmpty()) {
                            int bPos = Arrays.asList(banks).indexOf(ai.optString("bank"));
                            if (bPos >= 0) bank.setSelection(bPos);
                          }
                          if (!ai.optString("payment_method").isEmpty()) {
                            selectedMethod[0] = ai.optString("payment_method");
                            priorMethod[0] = selectedMethod[0];
                          }
                          if (!ai.optString("category").isEmpty()
                              && choices.contains(ai.optString("category"))) {
                            selectedCat[0] = ai.optString("category");
                            catHint.setText(t("✨ แนะนำโดย AI", "✨ Suggested by AI"));
                            catHint.setVisibility(View.VISIBLE);
                            renderCatChips[0].run();
                          }
                          if (isReceipt) {
                            receiptItemsRef[0] = ai.optJSONArray("items");
                            receiptItemAssignRef[0] = null;
                            receiptScRef[0] = ai.optString("service_charge", "");
                            receiptVatRef[0] = ai.optString("vat", "");
                            renderReceiptItems[0].run();
                          }
                          aiParsed[0] = true;
                          sourcePill.setText(
                              isReceipt
                                  ? t("ใบเสร็จ • AI ✨", "Receipt • AI ✨")
                                  : t("จากสลิป • AI ✨", "Slip • AI ✨"));
                          refreshForm[0].run();
                          refreshDupBanner.run();
                          activity.ui.toast(
                              isReceipt
                                  ? t("✨ AI อ่านใบเสร็จเรียบร้อย", "✨ AI parsed receipt")
                                  : t("✨ AI อ่านสลิปเรียบร้อย", "✨ AI parsed slip"));
                        });
                  } catch (Exception ex) {
                    String err = ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")";
                    activity.runOnUiThread(
                        () -> {
                          aiBtnHolder[0].setEnabled(true);
                          aiBtnHolder[0].setText(t("✨ อ่านด้วย AI", "✨ Scan with AI"));
                          activity.ui.toast(t("เรียก AI ไม่สำเร็จ", "AI failed") + err);
                        });
                  }
                });
          });
    }

    refreshForm[0].run();
    renderReceiptItems[0].run();
    refreshDupBanner.run();
    dlg.setContentView(root);
    dlg.show();

    if (activity.p.contains("sheet")) {
      SharedPreferences prefs = activity.p;
      SharedPreferences.OnSharedPreferenceChangeListener listener =
          (source, key) -> {
            String watchKey = typeIdx[0] == 3 ? "groupIncomeCategories" : "groupCategories";
            if (!watchKey.equals(key) || !dlg.isShowing() || targetPrefs[0] != prefs) return;
            List<String> updated =
                typeIdx[0] == 3
                    ? activity.categories.incomeCategories(prefs)
                    : activity.categories.categories(prefs);
            if (!selectedCat[0].isEmpty() && !updated.contains(selectedCat[0]))
              updated.add(selectedCat[0]);
            if (!choices.equals(updated)) {
              choices.clear();
              choices.addAll(updated);
              renderCatChips[0].run();
              catHint.setText(t("อัปเดตหมวดจากกลุ่มแล้ว", "Categories updated"));
              catHint.setVisibility(View.VISIBLE);
            }
          };
      prefs.registerOnSharedPreferenceChangeListener(listener);
      listener.onSharedPreferenceChanged(
          prefs, typeIdx[0] == 3 ? "groupIncomeCategories" : "groupCategories");
      dlg.setOnDismissListener(d -> prefs.unregisterOnSharedPreferenceChangeListener(listener));
      if (System.currentTimeMillis() - prefs.getLong("categoriesReceived", 0) > 15000)
        activity.sheets.sync();
    }

    String[] approvedDuplicate = {""};
    saveBtn.setOnClickListener(
        v -> {
          try {
            LocalDate day = LocalDate.parse(dateIso[0]);
            if (day.getYear() < 2000 || day.getYear() > 2100) throw new Exception();
            boolean selfTransfer = typeIdx[0] == 2;
            boolean isInc = typeIdx[0] == 3;
            if (selfTransfer && activity.ui.str(title).isEmpty())
              title.setText(t("โอนระหว่างบัญชี", "Own-account transfer"));
            if (activity.ui.str(title).isEmpty()
                || activity.ui.str(title).length() > 200
                || activity.ui.str(destination).length() > 200
                || activity.ui.str(note).length() > 2000) throw new Exception();
            String id = r.optString("id", UUID.randomUUID().toString());
            boolean repay = typeIdx[0] == 1;
            SharedPreferences dst = targetPrefs[0];
            if (dst.contains("recoveryJob") || dst.contains("periodTarget")) {
              activity.ui.toast(
                  t(
                      "ตรวจการกู้คืนหรือรายการต่างรอบก่อน",
                      "Resolve recovery or held entries first"));
              return;
            }
            if (!Arrays.equals(rosterRef[0], activity.members.names(dst))) {
              activity.ui.toast(
                  t(
                      "รายชื่อเปลี่ยน กรุณาเปิดรายการใหม่",
                      "Member list changed. Please reopen this entry."));
              return;
            }
            String paid = selectedPayer[0], split = "";
            if (selfTransfer || isInc) split = paid;
            else if (repay) {
              split = selectedRecv[0];
              if (split.equals(paid)) {
                activity.ui.toast(
                    t("ผู้รับต้องต่างจากผู้จ่าย", "Recipient must differ from payer"));
                return;
              }
            } else {
              String[] splitErr = {""};
              split = splitCtrl.buildSplitOrError(cents(activity.ui.str(amount)), splitErr);
              if (split.isEmpty()) {
                activity.ui.toast(splitErr[0]);
                return;
              }
            }
            if (slip && activity.slips.getString(r.optString("photo"), "").isEmpty()) {
              activity.ui.toast(t("สลิปนี้จัดการแล้ว", "This slip was already processed"));
              dlg.dismiss();
              return;
            }
            String methodVal = selfTransfer ? "โอนเงิน" : selectedMethod[0];
            String savedType =
                isInc ? "income" : (selfTransfer ? "transfer" : (repay ? "settlement" : "expense"));
            String savedBank =
                "เงินสด".equals(methodVal) ? "" : banks[bank.getSelectedItemPosition()];
            String savedCat = (repay || selfTransfer) ? "" : selectedCat[0];
            String savedAmt =
                java.math.BigDecimal.valueOf(cents(activity.ui.str(amount)), 2).toPlainString();
            String savedDesc = activity.ui.str(title);
            String saveId = id;
            if (slip && !existing && "expense".equals(savedType)) {
              String evidence =
                  Rules.slipId(
                      r.optString("photo"),
                      savedBank,
                      r.optString("reference"),
                      day.toString(),
                      r.optString("time"),
                      savedAmt,
                      activity.ui.str(destination));
              JSONObject match =
                  new LedgerRepository(dst)
                      .duplicate(
                          evidence,
                          day.toString(),
                          savedAmt,
                          savedBank,
                          activity.ui.str(destination),
                          savedDesc);
              String confirmation = evidence + targetGroupId[0] + savedAmt + savedDesc + day;
              if (match != null && !confirmation.equals(approvedDuplicate[0])) {
                LinearLayout warning = activity.ui.col();
                warning.setPadding(
                    activity.ui.dp(24), activity.ui.dp(18), activity.ui.dp(24), activity.ui.dp(20));
                activity.ui.line(warning, t("พบรายการที่อาจซ้ำ", "Possible duplicate"), 20);
                activity.ui.line(
                    warning,
                    match.optString("description") + " • ฿" + match.optString("amount"),
                    17);
                activity.ui.muted(
                    warning,
                    match.optString("date")
                        + " • "
                        + match.optString("bank")
                        + " • "
                        + match.optString("paid_by"),
                    14);
                Dialog sheet = new Dialog(activity);
                sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
                activity.ui.style(warning, 0xffffffff, 24, 0xffe3ece8);
                activity.ui.tonalButton(
                    warning,
                    t("ดูรายการเดิม", "View previous entry"),
                    () ->
                        new AlertDialog.Builder(activity)
                            .setTitle(match.optString("description"))
                            .setMessage(
                                activity.fmt.describe(match)
                                    + "\n"
                                    + match.optString("category")
                                    + " • "
                                    + match.optString("payment_method")
                                    + "\n"
                                    + match.optString("note"))
                            .setPositiveButton(t("ปิด", "Close"), null)
                            .show());
                activity.ui.subtleButton(
                    warning,
                    t("ยืนยันบันทึกแยก", "Save separately"),
                    () -> {
                      sheet.dismiss();
                      approvedDuplicate[0] = confirmation;
                      saveBtn.performClick();
                    });
                activity.ui.subtleButton(warning, t("ยกเลิก", "Cancel"), sheet::dismiss);
                sheet.setContentView(warning);
                sheet.show();
                sheet.getWindow().setGravity(Gravity.BOTTOM);
                sheet.getWindow().setLayout(-1, -2);
                sheet.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                return;
              }
              approvedDuplicate[0] = "";
              saveId =
                  evidence
                      + (match == null ? "" : "_" + UUID.randomUUID().toString().substring(0, 12));
            }
            Recurring.Rule createdRule = null;
            if (!existing && recEnableCb.isChecked() && (typeIdx[0] == 0 || typeIdx[0] == 3)) {
              int curI = 1, maxI = 0;
              if (recLimitedRef[0]) {
                try {
                  if (!activity.ui.str(rCurInstEt).isEmpty())
                    curI = Math.max(1, Integer.parseInt(activity.ui.str(rCurInstEt)));
                } catch (Exception ignored) {
                }
                try {
                  if (!activity.ui.str(rMaxInstEt).isEmpty())
                    maxI = Math.max(0, Integer.parseInt(activity.ui.str(rMaxInstEt)));
                } catch (Exception ignored) {
                }
                if (maxI <= 0) {
                  activity.ui.toast(t("กรอกจำนวนงวดทั้งหมด", "Enter total installments"));
                  return;
                }
              }
              int chosenDay = recDayRef[0];
              try {
                chosenDay = Recurring.clampDay(Integer.parseInt(activity.ui.str(rDayEt)));
              } catch (Exception ignored) {
              }
              if (maxI > 0)
                savedDesc = Recurring.formattedDescription(activity.ui.str(title), curI, maxI);
              String newRuleId = Recurring.newRuleId();
              YearMonth entryYm = YearMonth.from(day);
              saveId = Recurring.recordId(newRuleId, entryYm);
              if (maxI == 0 || curI < maxI) {
                createdRule = new Recurring.Rule();
                createdRule.id = newRuleId;
                createdRule.type = savedType;
                createdRule.description = activity.ui.str(title);
                createdRule.amount = savedAmt;
                createdRule.category = savedCat;
                createdRule.paidBy = paid;
                createdRule.split = split;
                createdRule.paymentMethod = methodVal;
                createdRule.bank = savedBank;
                createdRule.note = activity.ui.str(note);
                createdRule.dayOfMonth = chosenDay;
                createdRule.endOfMonth = recEomRef[0];
                createdRule.autoPost = recAutoRef[0];
                createdRule.totalInstallments = maxI;
                createdRule.nextInstallment = maxI > 0 ? curI + 1 : 1;
                createdRule.startMonth = entryYm.toString();
                createdRule.lastPostedMonth = entryYm.toString();
                createdRule.enabled = true;
              }
            }
            JSONObject j =
                new JSONObject()
                    .put("id", saveId)
                    .put("date", day.toString())
                    .put("description", savedDesc)
                    .put("amount", savedAmt)
                    .put("paid_by", paid)
                    .put("split", split)
                    .put("type", savedType)
                    .put("category", savedCat)
                    .put("note", activity.ui.str(note))
                    .put("payment_method", methodVal)
                    .put("bank", savedBank)
                    .put("source", origin)
                    .put("status", cancel.isChecked() ? "void" : "active")
                    .put("version", r.optString("version"))
                    .put("change", UUID.randomUUID().toString());
            j.put("_sheet", dst.getString("sheet", null));
            SharedPreferences.Editor e = dst.edit().putString("out-" + saveId, j.toString());
            if (slip) e.putString("receipt-" + saveId, r.optString("photo"));
            String destKey = destinationKey(activity.ui.str(destination));
            e.putString("dest:" + saveId, activity.ui.str(destination));
            if (!destKey.isEmpty() && !cancel.isChecked() && !repay && !selfTransfer && !isInc) {
              String category = j.getString("category");
              if (category.isEmpty()) e.remove("defaultCat:" + destKey);
              else e.putString("defaultCat:" + destKey, category);
            }
            if (!e.commit()) throw new IOException();
            if (createdRule != null) {
              List<Recurring.Rule> rList = activity.recurring.loadRecurringRules(dst);
              rList.add(createdRule);
              activity.recurring.saveRecurringRules(dst, rList);
            } else if (existing && Recurring.isRecurringRecordId(saveId)) {
              activity.recurring.markRecurringConfirmedByRecordId(dst, saveId);
            }
            if (slip && !activity.slips.edit().putString(r.optString("photo"), "").commit())
              throw new IOException();
            if (!targetGroupId[0].equals(Groups.activeId(activity))) {
              Groups.setActive(activity, targetGroupId[0]);
              activity.p = dst;
              Main.status = "";
              activity.entryLimit = 100;
            }
            dlg.dismiss();
            activity.render();
            if (onSaved != null) onSaved.run();
            activity.sheets.sync();
            activity.ui.toast(
                createdRule != null
                    ? t("บันทึกและตั้งเป็นรายการประจำแล้ว", "Saved & scheduled monthly")
                    : t("บันทึกแล้ว", "Saved"));
          } catch (Exception ex) {
            activity.ui.toast(
                t("กรุณาตรวจชื่อรายการ ยอดเงิน และวันที่", "Please check title, amount, and date"));
          }
        });
  }
}
