package th.co.harngun;

import static th.co.harngun.I18n.t;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;

final class SlipScanner {
  private final Main activity;

  SlipScanner(Main activity) {
    this.activity = activity;
  }

  void scan(Uri u) {
    if (u == null) {
      if (Main.scanning || !activity.slips.contains("since")) return;
      if (!Main.canReadGallery(activity)) {
        Main.scanStatus = t("ต้องอนุญาตอ่านรูปก่อน", "Allow photo access first");
        activity.render();
        return;
      }
    }
    SharedPreferences slipPrefs = activity.slips;
    Main.scanning = true;
    Main.scanStatus = t("กำลังอ่านรูป…", "Scanning images…");
    activity.render();
    Main.photos.execute(
        () -> {
          try {
            Main.scanStatus = Photos.scan(activity.getApplicationContext(), slipPrefs, u);
          } catch (Throwable e) {
            Main.scanStatus =
                t(
                    "อ่านรูปบางรายการไม่ได้ ลองเลือกรูปเอง",
                    "Could not read some images. Try picking an image manually.");
          } finally {
            activity.timer.post(
                () -> {
                  Main.scanning = false;
                  Main cur = Main.active;
                  if (cur != null) cur.render();
                  else activity.render();
                });
          }
        });
  }

  void launchReceiptCamera(Runnable onCapturedDismiss) {
    try {
      File out = ReceiptProvider.prepareCaptureFile(activity);
      Uri outUri = ReceiptProvider.uriForFile(activity, out);
      Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
      intent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, outUri);
      intent.addFlags(
          Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
      List<android.content.pm.ResolveInfo> handlers =
          activity
              .getPackageManager()
              .queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
      if (handlers == null || handlers.isEmpty()) {
        activity.ui.toast(t("ไม่พบแอปกล้องในเครื่อง", "No camera app available"));
        return;
      }
      for (android.content.pm.ResolveInfo ri : handlers) {
        activity.grantUriPermission(
            ri.activityInfo.packageName,
            outUri,
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
      }
      activity.pendingReceiptFile = out;
      activity.pendingReceiptDismiss = onCapturedDismiss;
      activity.startActivityForResult(intent, 6);
    } catch (Exception ex) {
      activity.ui.toast(t("เปิดกล้องไม่สำเร็จ", "Unable to open camera"));
    }
  }

  void processCapturedReceipt(File capFile) {
    if (capFile == null || !capFile.exists() || capFile.length() == 0) {
      activity.ui.toast(t("ไม่พบรูปที่ถ่าย กรุณาลองใหม่", "No photo captured, please try again"));
      return;
    }
    boolean useAi = Gemini.isEnabled(activity);
    AlertDialog prog =
        new AlertDialog.Builder(activity)
            .setTitle(
                useAi
                    ? t("📷 กำลังอ่านใบเสร็จด้วย AI...", "📷 Reading receipt with AI...")
                    : t("📷 กำลังประมวลผลใบเสร็จ...", "📷 Processing receipt..."))
            .setMessage(
                useAi
                    ? t(
                        "กำลังดึงยอดรวม ร้านค้า วิธีจ่าย และรายการอาหาร",
                        "Extracting total, merchant, payment method, and line items")
                    : t(
                        "กำลังบันทึกรูปใบเสร็จ (เปิด Gemini AI ในตั้งค่าเพื่ออ่านรายการอัตโนมัติ)",
                        "Saving receipt photo (enable Gemini AI in Settings for auto line-item"
                            + " extraction)"))
            .setCancelable(false)
            .show();
    List<String> catsSnapshot = activity.categories.categories();
    Main.network.execute(
        () -> {
          String photoId = "photo-rcpt-" + UUID.randomUUID().toString().substring(0, 12);
          JSONObject parsed = new JSONObject();
          boolean aiOk = false;
          String aiErr = "";
          try {
            Uri capUri = ReceiptProvider.uriForFile(activity.getApplicationContext(), capFile);
            Bitmap bmp = Photos.decode(activity.getApplicationContext(), capUri, 1600);
            try {
              // Save a normalized JPEG copy under app filesDir so preview & zoom work permanently.
              File dest = new File(activity.getFilesDir(), photoId + ".jpg");
              try (FileOutputStream fos = new FileOutputStream(dest)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos);
              }
              if (useAi) {
                try {
                  parsed = Gemini.parseReceipt(activity.getApplicationContext(), bmp, catsSnapshot);
                  aiOk = true;
                } catch (Exception ex) {
                  aiErr = ex.getMessage() == null ? "" : ex.getMessage();
                }
              }
            } finally {
              bmp.recycle();
            }
          } catch (Exception ex) {
            aiErr = ex.getMessage() == null ? "" : ex.getMessage();
          } finally {
            capFile.delete();
          }
          try {
            parsed.put("photo", photoId);
            parsed.put("receipt", true);
            parsed.put("source", "App");
            if (parsed.optString("date").isEmpty()) parsed.put("date", LocalDate.now().toString());
            activity.slips.edit().putString(photoId, parsed.toString()).apply();
          } catch (Exception ignored) {
          }
          JSONObject finalParsed = parsed;
          boolean finalAiOk = aiOk;
          String finalErr = aiErr;
          activity.runOnUiThread(
              () -> {
                if (prog.isShowing()) prog.dismiss();
                activity.render();
                if (finalAiOk) {
                  int itemCnt =
                      finalParsed.optJSONArray("items") == null
                          ? 0
                          : finalParsed.optJSONArray("items").length();
                  activity.ui.toast(
                      itemCnt > 0
                          ? t(
                              "✨ AI อ่านใบเสร็จแล้ว (" + itemCnt + " รายการย่อย)",
                              "✨ AI parsed receipt (" + itemCnt + " line items)")
                          : t("✨ AI อ่านใบเสร็จเรียบร้อย", "✨ AI parsed receipt"));
                } else if (useAi && !finalErr.isEmpty()) {
                  activity.ui.toast(
                      t("เรียก AI ไม่สำเร็จ กรอกข้อมูลเองได้เลย", "AI failed; fill in manually"));
                }
                activity.editor.edit(finalParsed);
              });
        });
  }

  void viewSlip(String receipt) {
    try {
      Bitmap bmp =
          Photos.decode(
              activity, Uri.fromFile(new File(activity.getFilesDir(), receipt + ".jpg")), 2400);
      Dialog viewer = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
      FrameLayout root = new FrameLayout(activity);
      root.setBackgroundColor(0xff0e1513);
      ScrollView sv = new ScrollView(activity);
      sv.setFillViewport(true);
      HorizontalScrollView hsv = new HorizontalScrollView(activity);
      hsv.setFillViewport(true);
      ImageView full = new ImageView(activity);
      full.setImageBitmap(bmp);
      full.setScaleType(ImageView.ScaleType.FIT_CENTER);
      full.setAdjustViewBounds(true);
      boolean[] zoomed = {false};
      int screenW = activity.getResources().getDisplayMetrics().widthPixels;
      int screenH = activity.getResources().getDisplayMetrics().heightPixels;
      full.setLayoutParams(new FrameLayout.LayoutParams(screenW, screenH));
      full.setOnClickListener(
          v -> {
            zoomed[0] = !zoomed[0];
            int factor = zoomed[0] ? 2 : 1;
            full.setLayoutParams(new FrameLayout.LayoutParams(screenW * factor, screenH * factor));
            full.requestLayout();
          });
      hsv.addView(full);
      sv.addView(hsv);
      root.addView(sv, -1, -1);
      TextView close = new TextView(activity);
      close.setText(t("✕ ปิด • แตะรูปเพื่อซูม", "✕ Close • Tap image to zoom"));
      close.setTextSize(13);
      close.setTextColor(0xffffffff);
      close.setPadding(
          activity.ui.dp(16), activity.ui.dp(10), activity.ui.dp(16), activity.ui.dp(10));
      activity.ui.style(close, 0xcc141d1a, 20, 0x55ffffff);
      close.setOnClickListener(v -> viewer.dismiss());
      FrameLayout.LayoutParams cLp =
          new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
      cLp.setMargins(
          activity.ui.dp(16), activity.ui.dp(40), activity.ui.dp(16), activity.ui.dp(16));
      root.addView(close, cLp);
      viewer.setContentView(root);
      viewer.show();
    } catch (Exception e) {
      activity.ui.toast(t("เปิดรูปไม่ได้", "Unable to open image"));
    }
  }

  List<JSONObject> pendingSlips() throws JSONException {
    SharedPreferences slips = activity.slips;
    List<JSONObject> inbox = new ArrayList<>();
    for (String k : slips.getAll().keySet()) {
      if (k.startsWith("photo-") && !slips.getString(k, "").isEmpty())
        inbox.add(new JSONObject(slips.getString(k, "")));
    }
    inbox.sort(
        (a, b) -> {
          int cmp = b.optString("date").compareTo(a.optString("date"));
          if (cmp != 0) return cmp;
          long ta =
              a.optLong(
                  "ts",
                  new File(activity.getFilesDir(), a.optString("photo") + ".jpg").lastModified()
                      / 1000);
          long tb =
              b.optLong(
                  "ts",
                  new File(activity.getFilesDir(), b.optString("photo") + ".jpg").lastModified()
                      / 1000);
          return Long.compare(tb, ta);
        });
    return inbox;
  }
}
