package th.co.harngun;

import static th.co.harngun.I18n.t;
import static th.co.harngun.Rules.Statements;
import static th.co.harngun.Rules.banks;
import static th.co.harngun.Rules.cents;
import static th.co.harngun.Rules.destinationKey;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

final class CreditCardManager {
  private final Main activity;

  CreditCardManager(Main activity) {
    this.activity = activity;
  }

  boolean isPdfUri(Uri u, String explicitMime) {
    if (u == null) return false;
    if ("application/pdf".equalsIgnoreCase(explicitMime)) return true;
    try {
      String resolved = activity.getContentResolver().getType(u);
      if ("application/pdf".equalsIgnoreCase(resolved)) return true;
    } catch (Exception ignored) {
    }
    return PdfVault.fileName(activity, u).toLowerCase(Locale.ROOT).endsWith(".pdf");
  }

  // ==================== Credit Card PDF e-Statement Import ====================

  void addPdfPasswordDialog() {
    LinearLayout l = activity.ui.col();
    l.setPadding(activity.ui.dp(18), activity.ui.dp(14), activity.ui.dp(18), activity.ui.dp(8));
    activity.ui.muted(
        l,
        t(
            "รหัสผ่านจะถูกเข้ารหัสด้วย Android KeyStore เก็บไว้ในเครื่องเท่านั้น",
            "Passwords are encrypted with Android KeyStore and stored on-device only."),
        12.5f);
    TextView bLbl = activity.ui.line(l, t("ธนาคาร / บัตร", "Bank / Card"), 12.5f);
    bLbl.setTextColor(0xff46534e);
    bLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    String[] chosenBank = {PdfVault.CARD_ISSUERS[0]};
    FlowLayout bChips = new FlowLayout(activity);
    l.addView(bChips, -1, -2);
    Runnable[] drawBanks = {null};
    drawBanks[0] =
        () -> {
          bChips.removeAllViews();
          for (String b : PdfVault.CARD_ISSUERS) {
            activity.ui.m3Chip(
                bChips,
                b,
                b.equals(chosenBank[0]),
                () -> {
                  chosenBank[0] = b;
                  drawBanks[0].run();
                });
          }
        };
    drawBanks[0].run();

    EditText labelInput = activity.ui.field(l, t("ป้ายกำกับ (ไม่บังคับ)", "Label (optional)"), "");
    labelInput.setHint(t("เช่น บัตรหลัก, วันเกิด", "e.g. Main card, DOB"));
    EditText pwdInput = activity.ui.field(l, t("รหัสผ่านเปิดไฟล์ PDF", "PDF password"), "");
    pwdInput.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    CheckBox showPwd = new CheckBox(activity);
    showPwd.setText(t("แสดงรหัสผ่าน", "Show password"));
    showPwd.setOnCheckedChangeListener(
        (btn, checked) -> {
          pwdInput.setInputType(
              checked
                  ? (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                  : (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
          pwdInput.setSelection(pwdInput.getText().length());
        });
    l.addView(showPwd);

    new AlertDialog.Builder(activity)
        .setTitle(t("เพิ่มรหัสผ่าน PDF", "Add PDF password"))
        .setView(l)
        .setPositiveButton(
            t("บันทึก", "Save"),
            (d, w) -> {
              String raw = activity.ui.str(pwdInput);
              if (raw.isEmpty()) {
                activity.ui.toast(t("กรุณากรอกรหัสผ่าน", "Please enter a password"));
                return;
              }
              try {
                PdfVault.savePassword(activity, chosenBank[0], activity.ui.str(labelInput), raw);
                activity.ui.toast(t("บันทึกรหัสผ่านแล้ว", "Password saved"));
                activity.render();
              } catch (Exception ex) {
                activity.ui.toast(t("บันทึกรหัสผ่านไม่สำเร็จ", "Could not save password"));
              }
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void manageSkippedPlansDialog() {
    Map<String, String> plans = PdfVault.skippedPlanLabels(activity);
    if (plans.isEmpty()) {
      activity.ui.toast(t("ไม่มีแผนผ่อนที่ข้ามไว้", "No skipped installment plans"));
      return;
    }
    LinearLayout l = activity.ui.col();
    l.setPadding(activity.ui.dp(18), activity.ui.dp(12), activity.ui.dp(18), activity.ui.dp(8));
    activity.ui.muted(
        l,
        t(
            "รายการผ่อนเหล่านี้จะถูกติ๊กออกอัตโนมัติในรอบบิลถัดไป เพราะนับยอดเต็มไปแล้ว"
                + " แตะลบหากต้องการนำเข้าใหม่",
            "These installment plans auto-skip in future PDFs because the full amount was already"
                + " recorded. Tap remove to re-enable."),
        12.5f);
    Dialog[] holder = {null};
    for (Map.Entry<String, String> en : plans.entrySet()) {
      LinearLayout r = activity.ui.row();
      r.setPadding(activity.ui.dp(10), activity.ui.dp(8), activity.ui.dp(10), activity.ui.dp(8));
      activity.ui.style(r, 0xfff4f8f6, 14, 0);
      TextView tv = new TextView(activity);
      tv.setText(en.getValue());
      tv.setTextSize(13);
      tv.setTextColor(0xff141d1a);
      r.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));
      TextView del = new TextView(activity);
      del.setText(t("ลบ", "Remove"));
      del.setTextSize(12);
      del.setTextColor(0xffba1a1a);
      del.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      del.setOnClickListener(
          v -> {
            PdfVault.removeSkippedFullPlan(activity, en.getKey());
            if (holder[0] != null) holder[0].dismiss();
            activity.render();
            if (!PdfVault.skippedPlanLabels(activity).isEmpty()) manageSkippedPlansDialog();
          });
      r.addView(del, -2, -2);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.setMargins(0, activity.ui.dp(4), 0, activity.ui.dp(4));
      l.addView(r, lp);
    }
    ScrollView sv = new ScrollView(activity);
    sv.addView(l);
    holder[0] =
        new AlertDialog.Builder(activity)
            .setTitle(t("แผนผ่อนที่นับยอดเต็มไปแล้ว", "Skipped installment plans"))
            .setView(sv)
            .setPositiveButton(t("ปิด", "Close"), null)
            .show();
  }

  void importPdf(Uri uri) {
    if (uri == null) return;
    String name = PdfVault.fileName(activity, uri);
    AlertDialog loading =
        new AlertDialog.Builder(activity)
            .setTitle(t("กำลังเปิดไฟล์ PDF", "Opening PDF"))
            .setMessage(
                name + "\n" + t("กำลังลองปลดล็อกด้วยรหัสที่จำไว้…", "Trying saved passwords…"))
            .setCancelable(false)
            .show();
    Main.photos.execute(
        () -> {
          try {
            byte[] bytes = PdfVault.readUriBytes(activity.getApplicationContext(), uri);
            PdfVault.UnlockResult res =
                PdfVault.unlock(activity.getApplicationContext(), bytes, name, null);
            activity.runOnUiThread(
                () -> {
                  if (loading.isShowing()) loading.dismiss();
                  if (activity.isFinishing() || activity.isDestroyed()) return;
                  if (res.unlocked) {
                    parseAndReviewPdf(bytes, name, res);
                  } else if (res.needsPassword) {
                    promptPdfPassword(bytes, name, res.matchedBank, false);
                  } else {
                    activity.ui.toast(t("เปิดไฟล์ PDF ไม่ได้", "Could not open PDF file"));
                  }
                });
          } catch (Throwable ex) {
            activity.runOnUiThread(
                () -> {
                  if (loading.isShowing()) loading.dismiss();
                  activity.ui.toast(
                      t("อ่านไฟล์ PDF ไม่สำเร็จ", "Failed to read PDF")
                          + (ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")"));
                });
          }
        });
  }

  void promptPdfPassword(
      byte[] pdfBytes, String fileName, String hintedIssuer, boolean wrongAttempt) {
    LinearLayout l = activity.ui.col();
    l.setPadding(activity.ui.dp(18), activity.ui.dp(12), activity.ui.dp(18), activity.ui.dp(8));
    activity.ui.muted(l, fileName, 12.5f);
    if (wrongAttempt) {
      TextView err =
          activity.ui.line(
              l, t("รหัสผ่านไม่ถูกต้อง กรุณาลองใหม่", "Wrong password, please try again"), 13);
      err.setTextColor(0xffba1a1a);
      err.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    }
    EditText pwdInput = activity.ui.field(l, t("รหัสผ่านเปิดไฟล์ PDF", "PDF password"), "");
    pwdInput.setHint(t("เช่น วันเกิด DDMMYYYY หรือเลขบัตร", "e.g. DOB DDMMYYYY"));
    pwdInput.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    CheckBox showPwd = new CheckBox(activity);
    showPwd.setText(t("แสดงรหัสผ่าน", "Show password"));
    showPwd.setOnCheckedChangeListener(
        (btn, checked) -> {
          pwdInput.setInputType(
              checked
                  ? (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                  : (android.text.InputType.TYPE_CLASS_TEXT
                      | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
          pwdInput.setSelection(pwdInput.getText().length());
        });
    l.addView(showPwd);

    TextView bLbl = activity.ui.line(l, t("ธนาคารของบัตร", "Card bank"), 12.5f);
    bLbl.setTextColor(0xff46534e);
    bLbl.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    String initialBank = PdfVault.CARD_ISSUERS[0];
    if (hintedIssuer != null && !hintedIssuer.isEmpty()) {
      for (String b : PdfVault.CARD_ISSUERS) {
        if (b.equalsIgnoreCase(hintedIssuer)) {
          initialBank = b;
          break;
        }
      }
    }
    String[] chosenBank = {initialBank};
    FlowLayout bChips = new FlowLayout(activity);
    l.addView(bChips, -1, -2);
    Runnable[] drawBanks = {null};
    drawBanks[0] =
        () -> {
          bChips.removeAllViews();
          for (String b : PdfVault.CARD_ISSUERS) {
            activity.ui.m3Chip(
                bChips,
                b,
                b.equals(chosenBank[0]),
                () -> {
                  chosenBank[0] = b;
                  drawBanks[0].run();
                });
          }
        };
    drawBanks[0].run();

    CheckBox remember = new CheckBox(activity);
    remember.setText(
        t("จำรหัสผ่านนี้ไว้ (เข้ารหัสในเครื่อง)", "Remember password (encrypted on-device)"));
    remember.setChecked(true);
    l.addView(remember);

    new AlertDialog.Builder(activity)
        .setTitle(t("ใส่รหัสไฟล์ PDF", "Unlock PDF"))
        .setView(l)
        .setPositiveButton(
            t("ปลดล็อก", "Unlock"),
            (d, w) -> {
              String entered = activity.ui.str(pwdInput);
              if (entered.isEmpty()) {
                promptPdfPassword(pdfBytes, fileName, chosenBank[0], true);
                return;
              }
              AlertDialog trying =
                  new AlertDialog.Builder(activity)
                      .setMessage(t("กำลังปลดล็อก PDF…", "Unlocking PDF…"))
                      .setCancelable(false)
                      .show();
              Main.photos.execute(
                  () -> {
                    try {
                      PdfVault.UnlockResult res =
                          PdfVault.unlock(
                              activity.getApplicationContext(), pdfBytes, fileName, entered);
                      if (res.unlocked && remember.isChecked()) {
                        try {
                          String detected =
                              Statements.detectCardIssuer(res.extractedText, fileName);
                          String saveBank = !detected.isEmpty() ? detected : chosenBank[0];
                          PdfVault.savePassword(
                              activity.getApplicationContext(), saveBank, saveBank, entered);
                        } catch (Exception ignored) {
                        }
                      }
                      activity.runOnUiThread(
                          () -> {
                            if (trying.isShowing()) trying.dismiss();
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            if (res.unlocked) {
                              parseAndReviewPdf(pdfBytes, fileName, res);
                            } else {
                              promptPdfPassword(pdfBytes, fileName, chosenBank[0], true);
                            }
                          });
                    } catch (Throwable ex) {
                      activity.runOnUiThread(
                          () -> {
                            if (trying.isShowing()) trying.dismiss();
                            activity.ui.toast(t("ปลดล็อก PDF ไม่สำเร็จ", "Failed to unlock PDF"));
                          });
                    }
                  });
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  List<Statements.ExistingEntry> collectAllExistingEntries() {
    List<Statements.ExistingEntry> list = new ArrayList<>();
    for (Groups.Entry ge : Groups.list(activity)) {
      SharedPreferences gp = Groups.prefs(activity, ge.id);
      Map<String, JSONObject> merged = new LinkedHashMap<>();
      try {
        JSONArray cache = new JSONArray(gp.getString("cache", "[]"));
        for (int i = 0; i < cache.length(); i++) {
          JSONObject r = cache.getJSONObject(i);
          merged.put(r.optString("id"), r);
        }
      } catch (Exception ignored) {
      }
      for (String k : gp.getAll().keySet()) {
        if (!k.startsWith("out-")) continue;
        try {
          JSONObject r = new JSONObject(gp.getString(k, ""));
          merged.put(r.optString("id"), r);
        } catch (Exception ignored) {
        }
      }
      for (JSONObject r : merged.values()) {
        if ("void".equals(r.optString("status"))) continue;
        if (!"expense".equals(r.optString("type", "expense"))) continue;
        long cVal = 0;
        try {
          cVal = cents(r.optString("amount"));
        } catch (Exception ignored) {
        }
        if (cVal <= 0) continue;
        String desc = r.optString("description");
        String dest = gp.getString("dest:" + r.optString("id"), "");
        if (!dest.isEmpty()
            && !desc.toLowerCase(Locale.ROOT).contains(dest.toLowerCase(Locale.ROOT)))
          desc = desc + " " + dest;
        list.add(
            new Statements.ExistingEntry(
                r.optString("id"),
                ge.id,
                ge.name,
                r.optString("date"),
                cVal,
                desc,
                r.optString("bank"),
                r.optString("payment_method"),
                r.optString("note")));
      }
    }
    // Also include pending unconfirmed slips in shared inbox.
    for (String k : activity.slips.getAll().keySet()) {
      if (!k.startsWith("photo-")) continue;
      String raw = activity.slips.getString(k, "");
      if (raw.isEmpty()) continue;
      try {
        JSONObject r = new JSONObject(raw);
        long cVal = 0;
        try {
          cVal = cents(r.optString("amount"));
        } catch (Exception ignored) {
        }
        if (cVal <= 0) continue;
        String desc = r.optString("description", r.optString("destination", ""));
        list.add(
            new Statements.ExistingEntry(
                k,
                "__slip__",
                t("คิวสลิป", "Slip queue"),
                r.optString("date"),
                cVal,
                desc,
                r.optString("bank"),
                r.optString("payment_method"),
                ""));
      } catch (Exception ignored) {
      }
    }
    return list;
  }

  void parseAndReviewPdf(byte[] pdfBytes, String fileName, PdfVault.UnlockResult unlocked) {
    boolean aiReady = Gemini.isEnabled(activity);
    AlertDialog loading =
        new AlertDialog.Builder(activity)
            .setTitle(t("กำลังอ่านไฟล์ PDF", "Parsing PDF"))
            .setMessage(
                aiReady
                    ? t(
                        "✨ กำลังใช้ Gemini AI อ่านรายการทั้งหมด (" + unlocked.pageCount + " หน้า)…",
                        "✨ Reading all transactions with Gemini AI ("
                            + unlocked.pageCount
                            + " pages)…")
                    : t(
                        "กำลังดึงรายการจากไฟล์ PDF แบบออฟไลน์…",
                        "Extracting transactions offline from PDF…"))
            .setCancelable(false)
            .show();

    List<Statements.ExistingEntry> existingSnapshot = collectAllExistingEntries();
    String detectedIssuerHint =
        !Statements.detectCardIssuer(unlocked.extractedText, fileName).isEmpty()
            ? Statements.detectCardIssuer(unlocked.extractedText, fileName)
            : unlocked.matchedBank;
    String prefGroupId = PdfVault.lastGroupForIssuer(activity, detectedIssuerHint);
    if (prefGroupId.isEmpty() || !Groups.find(activity, prefGroupId).id.equals(prefGroupId))
      prefGroupId = Groups.activeId(activity);
    String initialGroupId = prefGroupId;
    List<String> catsSnapshot =
        activity.categories.categories(Groups.prefs(activity, initialGroupId));

    Main.network.execute(
        () -> {
          String issuer = detectedIssuerHint;
          List<Statements.Item> parsed = new ArrayList<>();
          Statements.StatementTotals stmtTotals = null;
          Statements.ChecksumReport checksum = null;
          boolean usedAi = false;
          String aiErr = "";
          if (aiReady) {
            try {
              Gemini.StatementResult sr =
                  Gemini.parseStatement(
                      activity.getApplicationContext(),
                      unlocked.decryptedPdfBytes,
                      unlocked.extractedText,
                      unlocked.structuredText,
                      fileName,
                      catsSnapshot);
              if (!sr.issuer.isEmpty()) issuer = sr.issuer;
              parsed = sr.items;
              stmtTotals = sr.totals;
              checksum = sr.checksum;
              usedAi = true;
            } catch (Exception ex) {
              aiErr = ex.getMessage() == null ? "AI error" : ex.getMessage();
            }
          }
          if (parsed.isEmpty()) {
            parsed =
                Statements.parseOfflineCombined(
                    unlocked.extractedText,
                    unlocked.structuredText,
                    fileName,
                    LocalDate.now().getYear());
            if (issuer.isEmpty())
              issuer = Statements.detectCardIssuer(unlocked.extractedText, fileName);
            stmtTotals =
                Statements.extractStatementTotals(unlocked.extractedText, unlocked.structuredText);
            checksum = Statements.verifyChecksum(parsed, stmtTotals);
          } else if (stmtTotals == null) {
            stmtTotals =
                Statements.extractStatementTotals(unlocked.extractedText, unlocked.structuredText);
            checksum = Statements.verifyChecksum(parsed, stmtTotals);
          }
          // Auto-fill category from local destination memory when empty.
          SharedPreferences gp = Groups.prefs(activity.getApplicationContext(), initialGroupId);
          for (Statements.Item it : parsed) {
            if (it.category.isEmpty()) {
              String dk = destinationKey(it.description);
              String saved = dk.isEmpty() ? "" : gp.getString("defaultCat:" + dk, "");
              if (!saved.isEmpty() && catsSnapshot.contains(saved)) it.category = saved;
            }
          }
          Statements.ReconcileSummary summary =
              Statements.reconcile(
                  parsed,
                  existingSnapshot,
                  PdfVault.importedFingerprints(activity.getApplicationContext()),
                  PdfVault.skippedFullPlans(activity.getApplicationContext()));
          summary.statementTotals = stmtTotals;
          summary.checksum = checksum;
          String finalIssuer = issuer.isEmpty() ? t("บัตรเครดิต", "Credit Card") : issuer;
          boolean finalUsedAi = usedAi;
          String finalAiErr = aiErr;
          activity.runOnUiThread(
              () -> {
                if (loading.isShowing()) loading.dismiss();
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (summary.results.isEmpty()) {
                  activity.ui.toast(
                      t("ไม่พบรายการในใบแจ้งยอดนี้", "No transactions found in this PDF")
                          + (finalAiErr.isEmpty() ? "" : " (" + finalAiErr + ")"));
                  return;
                }
                if (!finalUsedAi && !finalAiErr.isEmpty()) {
                  activity.ui.toast(
                      t("เรียก AI ไม่สำเร็จ สลับใช้ออฟไลน์แล้ว", "AI failed; used offline parser"));
                }
                SharedPreferences initPrefs = Groups.prefs(activity, initialGroupId);
                List<String> initMembers = Arrays.asList(activity.members.names(initPrefs));
                PdfVault.DraftStatement ds =
                    PdfVault.createDraft(
                        activity,
                        fileName,
                        finalIssuer,
                        finalUsedAi,
                        initialGroupId,
                        activity.members.member(initPrefs),
                        initMembers,
                        summary);
                activity.render();
                activity.review.reviewPdfDraft(ds, false);
              });
        });
  }

  String formatDraftSplitSummary(PdfVault.DraftEntry de, List<String> ids) {
    if (ids.size() <= 1 || de.mr.item.isPayment || de.mr.item.isCredit)
      return t("จ่ายคนเดียว", "Solo");
    if (de.customSplit != null
        && !de.customSplit.isEmpty()
        && Group.isCustomSplit(de.customSplit)
        && Group.parseSplitShares(de.mr.item.cents, de.customSplit) != null) {
      return activity.fmt.formatSplitDisplay(de.customSplit);
    }
    int n = 0;
    for (String mId : ids) if (de.splitMembers.contains(mId)) n++;
    if (n <= 0) n = ids.size();
    return n == 1 ? t("จ่ายคนเดียว", "Solo") : t("หาร " + n + " คน", "Split " + n);
  }

  String commitDraftEntries(
      PdfVault.DraftStatement ds,
      List<PdfVault.DraftEntry> batch,
      String targetGroupId,
      String targetGroupName,
      String paid,
      List<String> ids) {
    if (batch == null || batch.isEmpty()) return "";
    try {
      SharedPreferences dst = Groups.prefs(activity, targetGroupId);
      SharedPreferences.Editor ed = dst.edit();
      Set<String> extraSyncGroups = new LinkedHashSet<>();
      List<String> fpsToRecord = new ArrayList<>();
      int savedCnt = 0, updatedCnt = 0, voidedCnt = 0, skippedPlansCnt = 0;

      for (PdfVault.DraftEntry de : batch) {
        if (!PdfVault.REVIEW_PENDING.equals(de.reviewState)) continue;
        Statements.MatchResult mr = de.mr;
        if (Statements.ACTION_SKIP.equals(mr.action)) {
          mr.action =
              Statements.STATUS_INST_FULL_FOUND.equals(mr.status)
                  ? Statements.ACTION_VOID_FULL_AND_ADD
                  : Statements.ACTION_ADD;
        }

        if (Statements.ACTION_MARK_FULL_SKIP.equals(mr.action)) {
          String lbl =
              mr.item.description
                  + " ("
                  + activity.fmt.baht(mr.item.cents)
                  + " × "
                  + mr.item.instTotal
                  + t(" งวด)", " mos)");
          PdfVault.addSkippedFullPlan(activity, mr.item.instPlanKey, lbl);
          fpsToRecord.add(mr.item.fingerprint);
          de.reviewState = PdfVault.REVIEW_SAVED;
          de.checked = false;
          de.savedGroupName = t("จำแผนผ่อน", "Plan skipped");
          skippedPlansCnt++;
          continue;
        }

        if (Statements.ACTION_UPDATE_AMOUNT.equals(mr.action) && mr.matched != null) {
          if (mutateExistingEntry(mr.matched.groupId, mr.matched.id, mr.item.amount, false)) {
            extraSyncGroups.add(mr.matched.groupId);
            fpsToRecord.add(mr.item.fingerprint);
            de.reviewState = PdfVault.REVIEW_SAVED;
            de.checked = false;
            de.savedGroupName = t("อัปเดตยอด", "Updated");
            updatedCnt++;
          }
          continue;
        }

        if (Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action) && mr.matched != null) {
          if (mutateExistingEntry(mr.matched.groupId, mr.matched.id, null, true)) {
            extraSyncGroups.add(mr.matched.groupId);
            voidedCnt++;
          }
        }

        if (Statements.ACTION_ADD.equals(mr.action)
            || Statements.ACTION_VOID_FULL_AND_ADD.equals(mr.action)) {
          String id = UUID.randomUUID().toString();
          String bankVal = mr.item.bank;
          if (!Arrays.asList(banks).contains(bankVal)) bankVal = "อื่น ๆ";
          String split = "";
          if (de.customSplit != null
              && !de.customSplit.isEmpty()
              && Group.isCustomSplit(de.customSplit)
              && Group.parseSplitShares(mr.item.cents, de.customSplit) != null) {
            split = de.customSplit;
          } else {
            for (String mId : ids)
              if (de.splitMembers.contains(mId)) split += (split.isEmpty() ? "" : ",") + mId;
          }
          if (split.isEmpty()) split = paid;
          JSONObject j =
              new JSONObject()
                  .put("id", id)
                  .put("date", mr.item.date)
                  .put("description", mr.item.description)
                  .put("amount", mr.item.amount)
                  .put("paid_by", paid)
                  .put("split", split)
                  .put("type", "expense")
                  .put("category", mr.item.category)
                  .put("note", mr.item.note)
                  .put("payment_method", "บัตรเครดิต")
                  .put("bank", bankVal)
                  .put("source", "App")
                  .put("status", "active")
                  .put("version", "")
                  .put("change", UUID.randomUUID().toString());
          j.put("_sheet", dst.getString("sheet", null));
          ed.putString("out-" + id, j.toString());
          ed.putString("dest:" + id, mr.item.description);
          String dk = destinationKey(mr.item.description);
          if (!dk.isEmpty() && !mr.item.category.isEmpty())
            ed.putString("defaultCat:" + dk, mr.item.category);
          fpsToRecord.add(mr.item.fingerprint);
          de.reviewState = PdfVault.REVIEW_SAVED;
          de.checked = false;
          de.savedGroupName = targetGroupName;
          savedCnt++;
        }
      }

      if (savedCnt == 0 && updatedCnt == 0 && skippedPlansCnt == 0) return "";
      if (savedCnt > 0 && !ed.commit()) throw new IOException();
      PdfVault.recordImportedFingerprints(activity, fpsToRecord);
      PdfVault.setLastGroupForIssuer(activity, ds.issuer, targetGroupId);
      PdfVault.saveDraft(activity, ds);

      if (targetGroupId.equals(Groups.activeId(activity))) {
        activity.sheets.sync();
      } else if (!Groups.LOCAL_ID.equals(targetGroupId) && dst.contains("url")) {
        Main.network.execute(
            () -> {
              try {
                RetryJob.schedule(activity, targetGroupId, dst);
                Sync.run(dst);
              } catch (Exception ignored) {
              }
            });
      }
      for (String gid : extraSyncGroups) {
        if (!gid.equals(targetGroupId) && !Groups.LOCAL_ID.equals(gid)) {
          SharedPreferences gp = Groups.prefs(activity, gid);
          if (gp.contains("url"))
            Main.network.execute(
                () -> {
                  try {
                    RetryJob.schedule(activity, gid, gp);
                    Sync.run(gp);
                  } catch (Exception ignored) {
                  }
                });
        }
      }

      StringBuilder msg = new StringBuilder();
      if (savedCnt > 0)
        msg.append(
            t(
                "✓ บันทึก " + savedCnt + " รายการเข้า \"" + targetGroupName + "\"",
                "✓ Saved " + savedCnt + " to \"" + targetGroupName + "\""));
      if (voidedCnt > 0)
        msg.append(msg.length() > 0 ? " • " : "")
            .append(t("ยกเลิกยอดเต็ม " + voidedCnt, "Voided " + voidedCnt));
      if (updatedCnt > 0)
        msg.append(msg.length() > 0 ? " • " : "")
            .append(t("อัปเดตยอด " + updatedCnt, "Updated " + updatedCnt));
      if (skippedPlansCnt > 0)
        msg.append(msg.length() > 0 ? " • " : "")
            .append(
                t("จำแผนผ่อน " + skippedPlansCnt, "Remembered " + skippedPlansCnt + " plan(s)"));
      return msg.toString();
    } catch (Exception ex) {
      activity.ui.toast(t("บันทึกไม่สำเร็จ กรุณาลองใหม่", "Save failed, please try again"));
      return "";
    }
  }

  boolean mutateExistingEntry(String groupId, String entryId, String newAmount, boolean voidEntry) {
    if (groupId == null || groupId.isEmpty() || "__slip__".equals(groupId)) return false;
    SharedPreferences gp = Groups.prefs(activity, groupId);
    JSONObject target = null;
    String outRaw = gp.getString("out-" + entryId, "");
    if (!outRaw.isEmpty()) {
      try {
        target = new JSONObject(outRaw);
      } catch (Exception ignored) {
      }
    }
    if (target == null) {
      try {
        JSONArray cache = new JSONArray(gp.getString("cache", "[]"));
        for (int i = 0; i < cache.length(); i++) {
          JSONObject r = cache.getJSONObject(i);
          if (entryId.equals(r.optString("id"))) {
            target = r;
            break;
          }
        }
      } catch (Exception ignored) {
      }
    }
    if (target == null) return false;
    try {
      if (newAmount != null && !newAmount.isEmpty()) {
        String oldSplit = target.optString("split");
        if (Group.isCustomSplit(oldSplit)) {
          long oldC = 0, newC = 0;
          try {
            oldC = cents(target.optString("amount"));
          } catch (Exception ignored) {
          }
          try {
            newC = cents(newAmount);
          } catch (Exception ignored) {
          }
          if (newC > 0) {
            target.put("split", Group.rescaleCustomSplit(oldSplit, oldC, newC));
          }
        }
        target.put("amount", newAmount);
      }
      if (voidEntry) target.put("status", "void");
      target.put("change", UUID.randomUUID().toString());
      return gp.edit().putString("out-" + entryId, target.toString()).commit();
    } catch (Exception ex) {
      return false;
    }
  }
}
