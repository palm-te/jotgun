package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class BackupRecovery {
  private final Main activity;

  BackupRecovery(Main activity) {
    this.activity = activity;
  }

  void rolloverDialog() {
    LinearLayout l = activity.ui.col();
    activity.ui.muted(
        l,
        t(
            "ระบบจะเก็บชีตเดิมเป็น Archive ในโฟลเดอร์เดิม สร้างไฟล์ Google Sheets ใหม่ (รองรับ"
                + " 5,000 รายการ) แชร์ให้สมาชิกเดิมครบทุกคน และสลับชีตให้แอปของทุกคนอัตโนมัติ",
            "Archives the current sheet in the same folder, creates a fresh 5,000-row sheet shared"
                + " with all members, and auto-switches everyone's app."),
        13);
    String curName = Groups.active(activity).name;
    EditText nextName = activity.ui.field(l, t("ชื่อชีตใหม่", "New sheet name"), curName);
    CheckBox carry = new CheckBox(activity);
    carry.setText(t("ยกยอดค้างที่ยังไม่เคลียร์ไปชีตใหม่ด้วย", "Carry forward unsettled balances"));
    carry.setChecked(true);
    l.addView(carry);
    new AlertDialog.Builder(activity)
        .setTitle(t("ขึ้นชีตใหม่", "New sheet"))
        .setView(l)
        .setPositiveButton(
            t("ขึ้นชีตใหม่เลย", "Roll over now"),
            (d, w) -> {
              String nn = activity.ui.str(nextName).isEmpty() ? curName : activity.ui.str(nextName);
              boolean cf = carry.isChecked();
              SharedPreferences prefs = activity.p;
              if (Sync.hasPending(prefs)) {
                activity.ui.toast(
                    t("ซิงก์และแก้ข้อขัดแย้งก่อน", "Sync and resolve pending changes first"));
                return;
              }
              activity.task(
                  () -> {
                    JSONObject preview =
                        Sync.send(prefs, new JSONObject().put("action", "previewRollover"));
                    if (!preview.optBoolean("ok"))
                      return t(
                          "ตรวจแถวผิดปกติหรืออัปเดต Code.gs",
                          "Check invalid rows or update Code.gs");
                    StringBuilder info =
                        new StringBuilder(t("จำนวนรายการ ", "Entries ") + preview.getInt("count"));
                    JSONArray transfers = preview.getJSONArray("transfers");
                    for (int i = 0; i < transfers.length(); i++) {
                      JSONObject tr = transfers.getJSONObject(i);
                      info.append("\n")
                          .append(
                              tr.getString("from")
                                  + " → "
                                  + tr.getString("to")
                                  + " ฿"
                                  + tr.getString("amount"));
                    }
                    info.append(
                        cf
                            ? t("\nยกยอดค้างไปด้วย", "\nCarry balances")
                            : t("\nไม่ยกยอด", "\nDo not carry balances"));
                    String revision = preview.getString("revision");
                    activity.runOnUiThread(
                        () -> {
                          if (!activity.isFinishing()
                              && !activity.isDestroyed()
                              && activity.p == prefs)
                            new AlertDialog.Builder(activity)
                                .setTitle(t("ตรวจยอดก่อนปิดรอบ", "Review closing balances"))
                                .setMessage(info)
                                .setNegativeButton(t("กลับ", "Back"), null)
                                .setPositiveButton(
                                    t("ยืนยัน", "Confirm"),
                                    (x, y) ->
                                        activity.task(() -> Sync.rollover(prefs, nn, cf, revision)))
                                .show();
                        });
                    return t("ตรวจยอดก่อนยืนยัน", "Review before confirming");
                  });
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void recoverSheetDialog() {
    int localCount = 0;
    try {
      Set<String> ids = new HashSet<>();
      JSONArray cache = new JSONArray(activity.p.getString("cache", "[]"));
      for (int i = 0; i < cache.length(); i++) {
        String rid = cache.getJSONObject(i).optString("id");
        if (!rid.isEmpty()) ids.add(rid);
      }
      for (String k : activity.p.getAll().keySet()) {
        if (k.startsWith("out-")) {
          String rid = new JSONObject(activity.p.getString(k, "")).optString("id");
          if (!rid.isEmpty()) ids.add(rid);
        }
      }
      localCount = ids.size();
    } catch (Exception ignored) {
    }
    LinearLayout l = activity.ui.col();
    activity.ui.muted(
        l,
        t(
            "ใช้เมื่อไฟล์ Google Sheets เดิมค้างหรือเปิดไม่ได้ (503)\n\n"
                + "ระบบจะสร้างชีตใหม่สะอาด (5,000 แถว ไม่มีแท็บ Calc) แชร์ให้สมาชิกเดิมครบทุกคน"
                + " อัปโหลดข้อมูลทั้งหมดที่มีในเครื่องนี้ ("
                + localCount
                + " รายการ) ขึ้นชีตใหม่"
                + " และสลับให้สมาชิกทุกคนซิงก์ต่อได้ทันทีโดยไม่ต้องส่งลิงก์เชิญใหม่",
            "Use if the current Google Sheet is stuck or fails to open (503).\n\n"
                + "Creates a clean 5,000-row sheet (no Calc tab) shared with all existing members,"
                + " uploads all "
                + localCount
                + " local records from this device, and auto-switches everyone without"
                + " re-inviting."),
        13);
    String curName = Groups.active(activity).name;
    EditText nextName = activity.ui.field(l, t("ชื่อชีตใหม่", "New sheet name"), curName);
    activity.ui.muted(
        l,
        t(
            "หมายเหตุ: ต้องอัปเดตและ Deploy ไฟล์ Code.gs รุ่น 0.10.2+ ก่อนกดกู้ชีต",
            "Note: Requires deploying Code.gs v0.10.2+ first."),
        12);
    new AlertDialog.Builder(activity)
        .setTitle(t("🛠 กู้ชีตใหม่จากข้อมูลในเครื่อง", "🛠 Recover sheet from device"))
        .setView(l)
        .setPositiveButton(
            t("กู้ชีตใหม่เลย", "Recover now"),
            (d, w) -> {
              String nn = activity.ui.str(nextName).isEmpty() ? curName : activity.ui.str(nextName);
              if (Main.syncing) {
                activity.ui.toast(t("กำลังซิงก์", "Syncing"));
                return;
              }
              SharedPreferences prefs = activity.p;
              LinearLayout content = activity.ui.col();
              TextView count =
                  activity.ui.line(content, t("ตรวจสำเนาในเครื่อง", "Checking local backup"), 15);
              ProgressBar bar =
                  new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
              content.addView(bar, -1, activity.ui.dp(16));
              AlertDialog progress =
                  new AlertDialog.Builder(activity)
                      .setTitle(t("กำลังกู้ข้อมูล", "Restoring"))
                      .setView(content)
                      .setCancelable(false)
                      .show();
              activity.task(
                  () -> {
                    try {
                      return Sync.recoverSheet(
                          prefs,
                          nn,
                          (n, total) ->
                              activity.runOnUiThread(
                                  () -> {
                                    count.setText(n + " / " + total);
                                    bar.setMax(total);
                                    bar.setProgress(n);
                                  }));
                    } finally {
                      activity.runOnUiThread(progress::dismiss);
                    }
                  });
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  private static String csvCell(String s) {
    String v = s == null ? "" : s;
    if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r"))
      return "\"" + v.replace("\"", "\"\"") + "\"";
    return v;
  }

  void exportBackupDialog() {
    String gName = Groups.active(activity).name;
    String safeName = gName.replaceAll("[^\\p{L}\\p{N}_-]+", "_");
    if (safeName.isEmpty()) safeName = "JotGun";
    String today = LocalDate.now().toString();
    String[] opts = {
      t(
          "📊 ส่งออกเป็น CSV (เปิดใน Excel / Google Sheets)",
          "📊 Export as CSV (Excel / Google Sheets)"),
      t("📦 ส่งออกเป็น JSON (ข้อมูลสำรองครบถ้วน)", "📦 Export as JSON (Full backup snapshot)")
    };
    String finalSafe = safeName;
    new AlertDialog.Builder(activity)
        .setTitle(t("📤 ส่งออกไฟล์สำรอง • ", "📤 Export backup • ") + gName)
        .setItems(
            opts,
            (d, which) -> {
              boolean asJson = which == 1;
              Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
              intent.addCategory(Intent.CATEGORY_OPENABLE);
              intent.setType(asJson ? "application/json" : "text/csv");
              intent.putExtra(
                  Intent.EXTRA_TITLE,
                  "JotGun-" + finalSafe + "-" + today + (asJson ? ".json" : ".csv"));
              activity.startActivityForResult(intent, asJson ? 5 : 4);
            })
        .setNegativeButton(t("ยกเลิก", "Cancel"), null)
        .show();
  }

  void writeBackupFile(Uri uri, boolean asJson) {
    try {
      Map<String, JSONObject> all = new LinkedHashMap<>();
      JSONArray cache = new JSONArray(activity.p.getString("cache", "[]"));
      for (int i = 0; i < cache.length(); i++) {
        JSONObject r = cache.getJSONObject(i);
        String rid = r.optString("id");
        if (!rid.isEmpty()) all.put(rid, r);
      }
      for (String k : activity.p.getAll().keySet()) {
        if (k.startsWith("out-")) {
          JSONObject r = new JSONObject(activity.p.getString(k, ""));
          String rid = r.optString("id");
          if (!rid.isEmpty()) all.put(rid, r);
        }
      }
      List<JSONObject> rows = new ArrayList<>(all.values());
      rows.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));

      byte[] payload;
      if (asJson) {
        JSONObject snap = new JSONObject();
        snap.put("app", "JotGun");
        snap.put("exported_at", Instant.now().toString());
        snap.put("group", Groups.active(activity).name);
        snap.put("members", new JSONArray(Arrays.asList(activity.members.names())));
        snap.put("categories", new JSONArray(activity.categories.categories()));
        snap.put("income_categories", new JSONArray(activity.categories.incomeCategories()));
        JSONArray recArr = new JSONArray();
        for (JSONObject r : rows) recArr.put(r);
        snap.put("records", recArr);
        payload = snap.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
      } else {
        String[] cols = {
          "id", "date", "type", "description", "amount", "paid_by", "split",
          "category", "note", "status", "updated_at", "payment_method", "bank", "source"
        };
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM for Thai compatibility in Excel
        sb.append(String.join(",", cols)).append("\r\n");
        for (JSONObject r : rows) {
          for (int c = 0; c < cols.length; c++) {
            if (c > 0) sb.append(',');
            sb.append(csvCell(r.optString(cols[c], "")));
          }
          sb.append("\r\n");
        }
        payload = sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
      }
      try (OutputStream out = activity.getContentResolver().openOutputStream(uri)) {
        if (out == null) throw new IOException("Cannot open output stream");
        out.write(payload);
      }
      activity.ui.toast(
          t(
              "✓ ส่งออก " + rows.size() + " รายการเรียบร้อย (" + (asJson ? "JSON" : "CSV") + ")",
              "✓ Exported " + rows.size() + " records (" + (asJson ? "JSON" : "CSV") + ")"));
    } catch (Exception ex) {
      activity.ui.toast(t("ส่งออกไฟล์สำรองไม่สำเร็จ", "Failed to export backup"));
    }
  }

  void showPendingActions() throws JSONException {
    if (activity.p.contains("recoveryJob")) {
      LinearLayout box = activity.ui.card();
      activity.ui.line(
          box,
          t("กู้ข้อมูลค้างอยู่ • ", "Recovery paused • ") + activity.p.getInt("recoveryOffset", 0),
          15);
      activity.ui.tonalButton(box, t("กู้ชีตต่อ", "Resume recovery"), this::recoverSheetDialog);
      activity.ui.subtleButton(
          box,
          t("ยกเลิกและเก็บสำเนาไว้", "Cancel and retain backup"),
          () -> {
            if (!Main.syncing) {
              activity.p.edit().remove("recoveryJob").remove("recoveryOffset").apply();
              activity.render();
            }
          });
    }
    if (activity.tab == 3) {
      for (String key : activity.p.getAll().keySet())
        if (key.startsWith("held-out-")) {
          JSONObject held = new JSONObject(activity.p.getString(key, ""));
          LinearLayout box = activity.ui.card();
          activity.ui.line(
              box,
              t("สำเนาในเครื่อง • ", "Local copy • ")
                  + held.optString("date")
                  + " • "
                  + held.optString("description")
                  + " ฿"
                  + held.optString("amount"),
              14);
          activity.ui.muted(
              box,
              held.optString("paid_by")
                  + " • "
                  + held.optString("split")
                  + " • "
                  + held.optString("note"),
              13);
        }
    }
    if (activity.p.contains("periodTarget")) {
      LinearLayout box = activity.ui.card();
      activity.ui.line(
          box,
          t("เปลี่ยนชีตแล้ว • ยังไม่ส่งรายการรอบเดิม", "Sheet changed • Old entries are on hold"),
          15);
      for (String key : activity.p.getAll().keySet())
        if (key.startsWith("out-")) {
          JSONObject item = new JSONObject(activity.p.getString(key, ""));
          String target = activity.p.getString("periodTarget", "");
          activity.ui.line(
              box,
              item.optString("date")
                  + " • "
                  + item.optString("description")
                  + " ฿"
                  + item.optString("amount"),
              14);
          if (target.equals(item.optString("_sheet"))) continue;
          if (item.optString("version").isEmpty())
            activity.ui.tonalButton(
                box,
                t("อนุญาตส่งเข้ารอบใหม่", "Allow in new period"),
                () -> {
                  if (Main.syncing) return;
                  try {
                    item.put("_sheet", target);
                    activity.p.edit().putString(key, item.toString()).apply();
                    activity.sheets.sync();
                  } catch (Exception ignored) {
                  }
                });
          activity.ui.subtleButton(
              box,
              t("เก็บแยกในเครื่อง", "Keep local copy only"),
              () -> {
                if (Main.syncing) return;
                activity
                    .p
                    .edit()
                    .putString("held-" + key, item.toString())
                    .remove(key)
                    .remove("conflict-" + item.optString("id"))
                    .apply();
                activity.sheets.sync();
              });
        }
    }
  }
}
