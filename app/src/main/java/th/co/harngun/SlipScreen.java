package th.co.harngun;

import static th.co.harngun.I18n.bankLabel;
import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.Statements;
import static th.co.harngun.Rules.cents;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

final class SlipScreen {
  private final Main activity;

  SlipScreen(Main activity) {
    this.activity = activity;
  }

  void show(
      List<JSONObject> inbox,
      List<Recurring.DueItem> dueConfirm,
      List<PdfVault.DraftStatement> pdfDrafts)
      throws Exception {
    LinearLayout ctrl = activity.ui.card();
    LinearLayout top = activity.ui.row();
    TextView title = new TextView(activity);
    title.setText(t("รอตรวจ " + inbox.size() + " ใบ", inbox.size() + " to review"));
    title.setTextSize(17);
    title.setTextColor(0xff141d1a);
    title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    if (activity.slips.contains("since"))
      activity.ui.badge(top, t("สแกนอัตโนมัติ", "Auto-scan on"), 0xffe6f4ef, 0xff006b5b);
    ctrl.addView(top, -1, -2);
    if (!Main.scanStatus.isEmpty()) activity.ui.muted(ctrl, Main.scanStatus, 13);
    HorizontalScrollView actionsScroll = new HorizontalScrollView(activity);
    actionsScroll.setHorizontalScrollBarEnabled(false);
    LinearLayout actions = activity.ui.row();
    Button scanRcptBtn =
        activity.ui.chipButton(
            actions,
            t("ถ่ายใบเสร็จ", "Scan receipt"),
            0xff006b5b,
            0xffffffff,
            () -> activity.scanner.launchReceiptCamera(null));
    activity.ui.setStartIcon(scanRcptBtn, R.drawable.ic_receipt_scan, 0xffffffff, 16);
    activity.ui.chipButton(
        actions,
        t("＋ เลือกรูป", "＋ Pick slip"),
        0xffe6f4ef,
        0xff005144,
        () ->
            activity.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),
                1));
    Button cardPdfBtn =
        activity.ui.chipButton(
            actions,
            t("บิลบัตร PDF", "Card PDF"),
            0xffefe8fb,
            0xff6246b0,
            () ->
                activity.startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("application/pdf")
                        .addCategory(Intent.CATEGORY_OPENABLE),
                    3));
    activity.ui.setStartIcon(cardPdfBtn, R.drawable.ic_card_pdf, 0xff6246b0, 16);
    activity.ui.chipButton(
        actions,
        t("ตั้งค่าสแกน", "Scan settings"),
        0xffe8f1ed,
        0xff1f332d,
        () -> {
          boolean bankOnly = activity.slips.getBoolean("bankAlbumsOnly", false);
          String[] opts = {
            t("เริ่มสแกนตั้งแต่วันนี้", "Scan photos since today"),
            t("เริ่มสแกนย้อนหลัง 7 วัน", "Scan photos from last 7 days"),
            (bankOnly ? "✓ " : "   ")
                + t("เฉพาะอัลบั้มธนาคาร (กันแคปหน้าจอหลุด)", "Bank albums only (skip screenshots)"),
            (!bankOnly ? "✓ " : "   ")
                + t("ทุกรูปในเครื่อง (รวม Screenshots)", "All device photos (incl. Screenshots)")
          };
          new AlertDialog.Builder(activity)
              .setTitle(t("ตั้งค่าการสแกนสลิป", "Slip scan settings"))
              .setItems(
                  opts,
                  (d, i) -> {
                    if (i == 0 || i == 1) {
                      activity
                          .slips
                          .edit()
                          .putLong(
                              "since",
                              LocalDate.now()
                                  .minusDays(i * 7)
                                  .atStartOfDay(ZoneId.systemDefault())
                                  .toEpochSecond())
                          .apply();
                      activity.requestPermissions(
                          Build.VERSION.SDK_INT >= 34
                              ? new String[] {Main.permission(), Main.partial}
                              : new String[] {Main.permission()},
                          2);
                    } else {
                      boolean nextBankOnly = (i == 2);
                      activity.slips.edit().putBoolean("bankAlbumsOnly", nextBankOnly).apply();
                      activity.ui.toast(
                          nextBankOnly
                              ? t(
                                  "ตั้งเป็นสแกนเฉพาะอัลบั้มธนาคารแล้ว",
                                  "Set to scan bank albums only")
                              : t(
                                  "ตั้งเป็นสแกนทุกรูปในเครื่องแล้ว",
                                  "Set to scan all device photos"));
                      activity.render();
                    }
                  })
              .show();
        });
    actionsScroll.addView(actions);
    LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(-1, -2);
    asLp.setMargins(0, activity.ui.dp(6), 0, activity.ui.dp(4));
    ctrl.addView(actionsScroll, asLp);
    activity.ui.muted(
        ctrl,
        t(
            "สแกนสลิปธนาคารไทยอัตโนมัติ หรือแชร์ PDF บิลบัตรเครดิตจากแอปธนาคาร / Gmail เข้า"
                + " จดกัน ได้เลย",
            "Auto-scans Thai bank slips, or share credit card PDFs directly from bank apps /"
                + " Gmail to JotGun"),
        12);
    if (activity.slips.contains("since")) {
      boolean bankOnlyNow = activity.slips.getBoolean("bankAlbumsOnly", false);
      activity.ui.muted(
          ctrl,
          t("เริ่มสแกน ", "Since ")
              + Instant.ofEpochSecond(activity.slips.getLong("since", 0))
                  .atZone(ZoneId.systemDefault())
                  .toLocalDate()
              + (bankOnlyNow
                  ? t(" • เฉพาะอัลบั้มธนาคาร", " • Bank albums only")
                  : t(" • ทุกรูปในเครื่อง", " • All photos")),
          12);
      if (activity.checkSelfPermission(Main.permission())
          != android.content.pm.PackageManager.PERMISSION_GRANTED)
        activity.ui.muted(
            ctrl,
            Main.canReadGallery(activity)
                ? t(
                    "Android ให้ดูเฉพาะรูปที่เลือก • กดตั้งค่าสแกนแล้วเลือก \"อนุญาตทั้งหมด\""
                        + " เพื่อสแกนอัตโนมัติ",
                    "Android only allows selected photos • Tap Scan settings and choose \"Allow"
                        + " all\" to auto-scan new slips")
                : t(
                    "ยังไม่มีสิทธิ์อ่านคลังรูป • กดตั้งค่าสแกน",
                    "No gallery permission • Tap Scan settings"),
            12);
      LinearLayout scanBtns = activity.ui.row();
      activity.ui.tonalButton(
          scanBtns, t("สแกนเพิ่ม", "Scan now"), () -> activity.scanner.scan(null));
      activity.ui.subtleButton(
          scanBtns,
          t("ปิดอัตโนมัติ", "Turn off"),
          () -> {
            activity.slips.edit().remove("since").apply();
            activity.render();
          });
      ctrl.addView(scanBtns, -1, -2);
    }
    if (!dueConfirm.isEmpty()) {
      TextView recHdr =
          activity.ui.line(
              activity.body,
              t(
                  "รายการประจำถึงกำหนด (" + dueConfirm.size() + ")",
                  "Recurring due (" + dueConfirm.size() + ")"),
              12.5f);
      recHdr.setTextColor(0xff006b5b);
      recHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      recHdr.setPadding(activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(2));
      for (Recurring.DueItem item : dueConfirm) {
        boolean isInc = "income".equals(item.rule.type);
        boolean isTrf = "transfer".equals(item.rule.type);
        int bg = isInc ? 0xffe5f7ef : isTrf ? 0xffeceffe : 0xfffdeceb;
        int fg = isInc ? 0xff0f8a5f : isTrf ? 0xff3b5ccc : 0xffc63d32;
        String ico = isInc ? "↙" : isTrf ? "⇄" : "↗";
        String sign = isInc ? "+" : isTrf ? "" : "-";

        LinearLayout rc = activity.ui.card();
        LinearLayout topR = activity.ui.row();
        TextView lead = new TextView(activity);
        lead.setText(ico);
        lead.setTextSize(16);
        lead.setTextColor(fg);
        lead.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        lead.setGravity(Gravity.CENTER);
        activity.ui.style(lead, bg, 12, 0);
        LinearLayout.LayoutParams lLp =
            new LinearLayout.LayoutParams(activity.ui.dp(36), activity.ui.dp(36));
        lLp.setMargins(0, 0, activity.ui.dp(10), 0);
        topR.addView(lead, lLp);

        LinearLayout mid = new LinearLayout(activity);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView nm = new TextView(activity);
        nm.setText(item.formattedDescription);
        nm.setTextSize(14.5f);
        nm.setTextColor(0xff141d1a);
        nm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        mid.addView(nm, -1, -2);
        TextView sub = new TextView(activity);
        sub.setText(
            t("กำหนด ", "Due ")
                + activity.fmt.shortThaiDate(item.date)
                + (item.rule.category.isEmpty() ? "" : " • " + item.rule.category));
        sub.setTextSize(12);
        sub.setTextColor(0xff55635d);
        mid.addView(sub, -1, -2);
        topR.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

        TextView av = new TextView(activity);
        try {
          av.setText(sign + activity.fmt.baht(cents(item.rule.amount)));
        } catch (Exception ignored) {
          av.setText(sign + "฿" + item.rule.amount);
        }
        av.setTextSize(14.5f);
        av.setTextColor(fg);
        av.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        topR.addView(av, -2, -2);
        rc.addView(topR, -1, -2);

        LinearLayout actRow = activity.ui.row();
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(-1, -2);
        arLp.setMargins(0, activity.ui.dp(8), 0, 0);
        activity.ui.chipButton(
            actRow,
            t("ยืนยัน / แก้ยอด", "Confirm / Edit"),
            0xff006b5b,
            0xffffffff,
            () -> {
              try {
                activity.editor.edit(activity.recurring.buildRecurringRecord(item, activity.p));
              } catch (Exception ignored) {
              }
            });
        activity.ui.chipButton(
            actRow,
            t("ข้ามเดือนนี้", "Skip month"),
            0xffe8f1ed,
            0xff46534e,
            () -> {
              List<Recurring.Rule> rules = activity.recurring.loadRecurringRules(activity.p);
              for (Recurring.Rule rr : rules) {
                if (rr.id.equals(item.rule.id)) {
                  Recurring.markHandled(rr, item.month, false);
                  break;
                }
              }
              activity.recurring.saveRecurringRules(activity.p, rules);
              activity.ui.toast(t("ข้ามรายการประจำเดือนนี้แล้ว", "Skipped for this month"));
              activity.render();
            });
        rc.addView(actRow, arLp);
      }
    }
    if (!pdfDrafts.isEmpty()) {
      TextView draftHdr =
          activity.ui.line(
              activity.body, t("บิลบัตรเครดิตค้างตรวจ", "Saved card bill drafts"), 12.5f);
      draftHdr.setTextColor(0xff46534e);
      draftHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      draftHdr.setPadding(
          activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(2));
      for (PdfVault.DraftStatement ds : pdfDrafts) {
        int pend = ds.pendingCount();
        int sav = ds.savedCount();
        int actionable = pend + sav;
        int pct = actionable == 0 ? 100 : Math.round((sav * 100f) / actionable);
        long pendSum = ds.pendingCents();

        LinearLayout dc = activity.ui.card();
        activity.ui.style(dc, 0xfff8fdfb, 22, 0xffb7dfd2);
        dc.setPadding(
            activity.ui.dp(14), activity.ui.dp(12), activity.ui.dp(14), activity.ui.dp(12));

        LinearLayout dTop = activity.ui.row();
        TextView dIco = new TextView(activity);
        dIco.setText("📄");
        dIco.setTextSize(16);
        dIco.setGravity(Gravity.CENTER);
        activity.ui.style(dIco, 0xffe6f4ef, 14, 0);
        LinearLayout.LayoutParams icoLp =
            new LinearLayout.LayoutParams(activity.ui.dp(36), activity.ui.dp(36));
        icoLp.setMargins(0, 0, activity.ui.dp(10), 0);
        dTop.addView(dIco, icoLp);

        LinearLayout dTitleCol = new LinearLayout(activity);
        dTitleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout dTitleRow = activity.ui.row();
        TextView dTitle = new TextView(activity);
        dTitle.setText(t("บิลบัตร • ", "Card bill • ") + ds.issuer);
        dTitle.setTextSize(14.5f);
        dTitle.setTextColor(0xff141d1a);
        dTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        dTitleRow.addView(dTitle, -2, -2);
        activity.ui.badge(
            dTitleRow,
            ds.usedAi ? "AI ✨" : t("ออฟไลน์", "Offline"),
            ds.usedAi ? 0xffefe8fb : 0xffe6f4ef,
            ds.usedAi ? 0xff6246b0 : 0xff006b5b);
        dTitleCol.addView(dTitleRow, -1, -2);
        TextView dFile = new TextView(activity);
        dFile.setText(ds.fileName);
        dFile.setTextSize(11.5f);
        dFile.setTextColor(0xff55635d);
        dFile.setSingleLine();
        dFile.setEllipsize(android.text.TextUtils.TruncateAt.END);
        dTitleCol.addView(dFile, -1, -2);
        dTop.addView(dTitleCol, new LinearLayout.LayoutParams(0, -2, 1));

        TextView dPct = new TextView(activity);
        dPct.setText(pct + "%");
        dPct.setTextSize(12);
        dPct.setTextColor(0xff006b5b);
        dPct.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        dPct.setPadding(activity.ui.dp(4), 0, activity.ui.dp(6), 0);
        dTop.addView(dPct, -2, -2);

        TextView dDel = new TextView(activity);
        dDel.setText("✕");
        dDel.setTextSize(13);
        dDel.setTextColor(0xff6b7a74);
        dDel.setPadding(activity.ui.dp(6), activity.ui.dp(4), activity.ui.dp(4), activity.ui.dp(4));
        dDel.setOnClickListener(
            v -> {
              if (pend == 0) {
                PdfVault.deleteDraft(activity, ds.id);
                activity.render();
              } else {
                new AlertDialog.Builder(activity)
                    .setTitle(t("ลบบิลค้างตรวจนี้?", "Remove this bill draft?"))
                    .setMessage(
                        t(
                            "ยังมีรายการรอตรวจอีก "
                                + pend
                                + " รายการ (รายการที่บันทึกไปแล้วจะไม่ถูกลบ)",
                            pend
                                + " item(s) still pending review (already saved entries will"
                                + " remain intact)."))
                    .setPositiveButton(
                        t("ลบคิวนี้", "Remove"),
                        (d, w) -> {
                          PdfVault.deleteDraft(activity, ds.id);
                          activity.render();
                        })
                    .setNegativeButton(t("ยกเลิก", "Cancel"), null)
                    .show();
              }
            });
        dTop.addView(dDel, -2, -2);
        dc.addView(dTop, -1, -2);

        // Progress bar
        LinearLayout barTrack = new LinearLayout(activity);
        barTrack.setOrientation(LinearLayout.HORIZONTAL);
        activity.ui.style(barTrack, 0xffe3efe9, 6, 0);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(-1, activity.ui.dp(7));
        btLp.setMargins(0, activity.ui.dp(8), 0, activity.ui.dp(6));
        View barFill = new View(activity);
        activity.ui.style(barFill, 0xff006b5b, 6, 0);
        barTrack.addView(barFill, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, pct)));
        if (pct < 100) {
          View barRest = new View(activity);
          barTrack.addView(barRest, new LinearLayout.LayoutParams(0, -1, 100 - pct));
        }
        dc.addView(barTrack, btLp);

        LinearLayout dMeta = activity.ui.row();
        TextView dLeft = new TextView(activity);
        dLeft.setText(
            pend > 0
                ? t(
                    "เหลือรอตรวจ " + pend + " / " + actionable + " รายการ",
                    pend + " / " + actionable + " pending")
                : t("✓ ตรวจครบแล้ว • บันทึก " + sav + " รายการ", "✓ Completed • Saved " + sav));
        dLeft.setTextSize(12);
        dLeft.setTextColor(pend > 0 ? 0xff364540 : 0xff006b5b);
        dLeft.setTypeface(Typeface.DEFAULT, pend > 0 ? Typeface.NORMAL : Typeface.BOLD);
        dMeta.addView(dLeft, new LinearLayout.LayoutParams(0, -2, 1));
        if (pend > 0) {
          TextView dAmt = new TextView(activity);
          dAmt.setText(activity.fmt.baht(pendSum));
          dAmt.setTextSize(12.5f);
          dAmt.setTextColor(0xff006b5b);
          dAmt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
          dMeta.addView(dAmt, -2, -2);
        }
        dc.addView(dMeta, -1, -2);

        LinearLayout dBtns = activity.ui.row();
        dBtns.setPadding(0, activity.ui.dp(8), 0, 0);
        Button resumeListBtn =
            activity.ui.button(
                dBtns,
                pend > 0 ? t("ทำต่อ (ลิสต์) →", "Resume list →") : t("ดูสรุปบิล", "View summary"),
                () -> activity.review.reviewPdfDraft(ds, false));
        if (pend > 0) {
          ((LinearLayout.LayoutParams) resumeListBtn.getLayoutParams())
              .setMargins(0, 0, activity.ui.dp(8), 0);
          Button focusBtn =
              activity.ui.tonalButton(
                  dBtns, t("⚡ ทีละใบ", "⚡ Focus"), () -> activity.review.reviewPdfDraft(ds, true));
          focusBtn.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        }
        dc.addView(dBtns, -1, -2);
      }
      if (!inbox.isEmpty()) {
        TextView slipHdr =
            activity.ui.line(
                activity.body,
                t(
                    "สลิปรูปภาพรอตรวจ (" + inbox.size() + " ใบ)",
                    "Pending slip photos (" + inbox.size() + ")"),
                12.5f);
        slipHdr.setTextColor(0xff46534e);
        slipHdr.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        slipHdr.setPadding(
            activity.ui.dp(4), activity.ui.dp(6), activity.ui.dp(4), activity.ui.dp(2));
      }
    }
    if (inbox.isEmpty() && pdfDrafts.isEmpty()) {
      LinearLayout empty = activity.ui.card();
      TextView emptyTv = activity.ui.muted(empty, t("ไม่มีสลิปรอตรวจ", "All caught up"), 13.5f);
      emptyTv.setGravity(Gravity.CENTER);
    }
    List<Statements.ExistingEntry> savedOnlyForDup = new ArrayList<>();
    if (!inbox.isEmpty()) {
      for (Statements.ExistingEntry e : activity.cards.collectAllExistingEntries()) {
        if (!"__slip__".equals(e.groupId)) savedOnlyForDup.add(e);
      }
    }
    for (JSONObject r : inbox) {
      LinearLayout c = activity.ui.card();
      LinearLayout head = activity.ui.row();
      boolean isRcpt = r.optBoolean("receipt", false);
      String bName = bankLabel(r.optString("bank"));
      if (isRcpt) {
        activity.ui.badge(head, t("🧾 ใบเสร็จ", "🧾 Receipt"), 0xffe6f4ef, 0xff006b5b);
      } else {
        activity.ui.badge(head, bName.isEmpty() ? "SLIP" : bName, 0xffefe8fb, 0xff6246b0);
      }
      if (r.optBoolean("ai", false)) activity.ui.badge(head, "AI ✨", 0xffe6f4ef, 0xff006b5b);
      TextView dt = new TextView(activity);
      dt.setText(r.optString("date"));
      dt.setTextSize(12);
      dt.setTextColor(0xff55635d);
      dt.setGravity(Gravity.END);
      head.addView(dt, new LinearLayout.LayoutParams(0, -2, 1));
      c.addView(head, -1, -2);
      LinearLayout midRow = activity.ui.row();
      midRow.setPadding(0, activity.ui.dp(6), 0, activity.ui.dp(4));
      String dest = r.optString("destination", r.optString("description", ""));
      TextView destTv = new TextView(activity);
      destTv.setText(
          dest.isEmpty()
              ? t("ยังไม่ระบุร้านค้า", "Add merchant")
              : (isRcpt ? dest : t("จ่ายให้: ", "To: ") + dest));
      destTv.setTextSize(14);
      destTv.setTextColor(dest.isEmpty() ? 0xff55635d : 0xff141d1a);
      destTv.setTypeface(Typeface.DEFAULT, dest.isEmpty() ? Typeface.NORMAL : Typeface.BOLD);
      midRow.addView(destTv, new LinearLayout.LayoutParams(0, -2, 1));
      TextView amt = new TextView(activity);
      amt.setText(r.optString("amount").isEmpty() ? "—" : "฿" + r.optString("amount"));
      amt.setTextSize(17);
      amt.setTextColor(0xff141d1a);
      amt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      midRow.addView(amt, -2, -2);
      c.addView(midRow, -1, -2);
      long slipCents = 0;
      try {
        if (!r.optString("amount").isEmpty()) slipCents = cents(r.optString("amount"));
      } catch (Exception ignored) {
      }
      Statements.ExistingEntry dupMatch =
          slipCents > 0
              ? Statements.findDuplicateCandidate(
                  r.optString("date"),
                  slipCents,
                  dest,
                  r.optString("payment_method"),
                  r.optString("photo"),
                  savedOnlyForDup)
              : null;
      if (dupMatch != null) {
        TextView dupNote = new TextView(activity);
        dupNote.setText(
            t(
                "⚠ อาจซ้ำกับที่บันทึกแล้ว: " + dupMatch.description + " (" + dupMatch.date + ")",
                "⚠ Possible duplicate of: " + dupMatch.description + " (" + dupMatch.date + ")"));
        dupNote.setTextSize(11.5f);
        dupNote.setTextColor(0xff9c4a00);
        dupNote.setPadding(
            activity.ui.dp(10), activity.ui.dp(6), activity.ui.dp(10), activity.ui.dp(6));
        activity.ui.style(dupNote, 0xfffff4e3, 12, 0xfff5d7a8);
        LinearLayout.LayoutParams dnLp = new LinearLayout.LayoutParams(-1, -2);
        dnLp.setMargins(0, activity.ui.dp(2), 0, activity.ui.dp(6));
        c.addView(dupNote, dnLp);
      }
      LinearLayout btnRow = activity.ui.row();
      activity.ui.tonalButton(btnRow, t("ตรวจสอบ", "Review"), () -> activity.editor.edit(r));
      activity.ui.subtleButton(
          btnRow,
          dupMatch != null ? t("ข้าม (ซ้ำ)", "Skip dup") : t("ข้าม", "Skip"),
          () -> {
            String id = r.optString("photo");
            activity.slips.edit().putString(id, "").apply();
            new File(activity.getFilesDir(), id + ".jpg").delete();
            activity.render();
          });
      c.addView(btnRow, -1, -2);
    }
  }
}
