package th.co.harngun;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;
import java.io.*;
import java.security.*;
import java.util.*;
import org.json.*;

class Photos {
  static Bitmap decode(Context c, Uri u, int size) throws IOException {
    return ImageDecoder.decodeBitmap(
        ImageDecoder.createSource(c.getContentResolver(), u),
        (d, i, s) -> {
          float scale =
              Math.min(
                  1f, size / (float) Math.max(i.getSize().getWidth(), i.getSize().getHeight()));
          d.setTargetSize(
              Math.max(1, (int) (i.getSize().getWidth() * scale)),
              Math.max(1, (int) (i.getSize().getHeight() * scale)));
          d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
  }

  // Search across layouts, then focus on a single line containing a time.
  static String retryDate(TessBaseAPI api, Bitmap original, String bank) {
    int w = original.getWidth(), h = original.getHeight();
    if (w < 240 || h < 240) return "";
    int width = Math.min(1600, w * 2);
    Bitmap top =
        Bitmap.createBitmap(
            width,
            Math.min(1800, Math.max(1, Math.round(width * .5f * h / w))),
            Bitmap.Config.ARGB_8888);
    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    try {
      new Canvas(top)
          .drawBitmap(
              original, new Rect(0, 0, w, h / 2), new Rect(0, 0, width, top.getHeight()), paint);
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
      api.setImage(top);
      String text = Objects.toString(api.getUTF8Text(), "");
      String day = Rules.date(text);
      if (!day.isEmpty()) return day;
      if (!text.isEmpty()) {
        Rect line = timeLine(api);
        if (line != null) {
          int pad = line.height();
          line.inset(-pad, -pad / 2);
          if (line.intersect(0, 0, width, top.getHeight())) {
            day = readLine(api, top, line, paint, Math.min(1600, line.width() * 2));
            if (!day.isEmpty()) return day;
          }
        }
      }
      // Pale strip between the heading and amount on portrait ttb slips.
      if ((!bank.isEmpty() && !bank.equals("ttb")) || h < 1.35 * w || h > 2.15 * w) return "";
      paint.setColorFilter(
          new ColorMatrixColorFilter(
              new float[] {
                .9f, 1.8f, .3f, 0, -510, .9f, 1.8f, .3f, 0, -510, .9f, 1.8f, .3f, 0, -510, 0, 0, 0,
                1, 0
              }));
      // ttb merchant receipts vary in height, but the header scales with width.
      if (h >= 1.85 * w) {
        day =
            readLine(
                api,
                original,
                new Rect((int) (w * .22), (int) (w * .565), (int) (w * .78), (int) (w * .635)),
                paint,
                1280);
        if (!day.isEmpty()) return day;
      }
      return readLine(
          api,
          original,
          new Rect((int) (w * .22), (int) (h * .322), (int) (w * .78), (int) (h * .361)),
          paint,
          1280);
    } finally {
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
      top.recycle();
    }
  }

  // Re-scan the middle account/recipient band when full-page OCR misses the destination.
  static String retryDestination(TessBaseAPI api, Bitmap original) {
    int w = original.getWidth(), h = original.getHeight();
    if (w < 240 || h < 320) return "";
    int topY = (int) (h * .18f), botY = (int) (h * .70f);
    int cropH = Math.max(1, botY - topY);
    int width = Math.min(1600, w * 2);
    int height = Math.min(1800, Math.max(1, Math.round((float) width * cropH / w)));
    Bitmap mid = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    try {
      new Canvas(mid)
          .drawBitmap(original, new Rect(0, topY, w, botY), new Rect(0, 0, width, height), paint);
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
      api.setImage(mid);
      return Rules.destination(Objects.toString(api.getUTF8Text(), ""));
    } finally {
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
      mid.recycle();
    }
  }

  static Rect timeLine(TessBaseAPI api) {
    ResultIterator it = api.getResultIterator();
    if (it == null) return null;
    int level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
    try {
      it.begin();
      do {
        String line = it.getUTF8Text(level);
        if (line != null && line.matches("(?s).*\\d.*\\d.*\\d{1,2}:\\d{2}.*")) {
          Rect box = it.getBoundingRect(level);
          if (box != null && box.width() > box.height() * 3) return box;
        }
      } while (it.next(level));
      return null;
    } finally {
      it.delete();
    }
  }

  static String readLine(TessBaseAPI api, Bitmap src, Rect area, Paint paint, int width) {
    int height = Math.max(1, Math.round((float) width * area.height() / area.width()));
    if (height > 600) return "";
    Bitmap strip = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    try {
      new Canvas(strip).drawBitmap(src, area, new Rect(0, 0, width, height), paint);
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE);
      api.setImage(strip);
      return Rules.date(Objects.toString(api.getUTF8Text(), ""));
    } finally {
      api.clear();
      strip.recycle();
    }
  }

  static String scan(Context c, SharedPreferences p, Uri picked) throws Exception {
    File dir = new File(c.getFilesDir(), "tessdata");
    dir.mkdirs();
    byte[] buf = new byte[8192];
    int n;
    for (String lang : new String[] {"tha", "eng"}) {
      File f = new File(dir, lang + ".traineddata");
      if (!f.exists()) {
        File tmp = new File(dir, "copy.tmp");
        try (InputStream in = c.getAssets().open("tessdata/" + f.getName());
            OutputStream out = new FileOutputStream(tmp)) {
          while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        }
        if (!tmp.renameTo(f)) throw new IOException();
      }
    }
    Map<Uri, Boolean> images = new LinkedHashMap<>();
    boolean folderError = false;
    if (picked != null) images.put(picked, true);
    else {
      long since = p.getLong("since", 0);
      String folder = p.getString("slipFolder", "");
      if (!folder.isEmpty()) {
        try {
          Uri tree = Uri.parse(folder);
          Uri children =
              DocumentsContract.buildChildDocumentsUriUsingTree(
                  tree, DocumentsContract.getTreeDocumentId(tree));
          try (android.database.Cursor cur =
              c.getContentResolver()
                  .query(
                      children,
                      new String[] {"document_id", "mime_type", "last_modified", "_size"},
                      null,
                      null,
                      null)) {
            if (cur == null) throw new IOException();
            while (images.size() < 30 && cur.moveToNext()) {
              if (!Objects.toString(cur.getString(1), "").startsWith("image/")
                  || (cur.getLong(2) > 0 && cur.getLong(2) / 1000 < since)) continue;
              Uri key =
                  DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0))
                      .buildUpon()
                      .fragment(cur.getString(2) + "-" + cur.getString(3))
                      .build();
              if (!p.contains("folderSeen" + key)) images.put(key, true);
            }
          }
        } catch (Exception e) {
          folderError = true;
        }
      }
      if (images.size() < 30 && Main.canReadGallery(c)) {
        Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        List<Uri> others = new ArrayList<>();
        try (android.database.Cursor cur =
            c.getContentResolver()
                .query(
                    base,
                    new String[] {"_id", "date_modified", "_size", "bucket_display_name"},
                    "date_added>=?",
                    new String[] {Long.toString(since)},
                    "date_added DESC")) {
          while (cur != null && images.size() < 30 && cur.moveToNext()) {
            boolean scb = Rules.scbAlbum(cur.getString(3));
            if (!scb && others.size() >= 30) continue;
            Uri key =
                ContentUris.withAppendedId(base, cur.getLong(0))
                    .buildUpon()
                    .fragment(cur.getString(1) + "-" + cur.getString(2))
                    .build();
            if (scb) {
              if (!p.contains("folderSeen" + key)) images.put(key, true);
            } else if (!p.contains("seen" + key)) others.add(key);
          }
        }
        for (Uri key : others) {
          if (images.size() >= 30) break;
          images.put(key, false);
        }
      }
    }
    if (images.isEmpty())
      return folderError
          ? I18n.t(
              "เปิดโฟลเดอร์ไม่ได้ • เลือกโฟลเดอร์สลิปอีกครั้ง",
              "Unable to open folder • Please select the slip folder again")
          : I18n.t("ไม่มีรูปใหม่ที่เข้าถึงได้", "No new accessible images");
    TessBaseAPI api = new TessBaseAPI();
    try {
      if (!api.init(c.getFilesDir().getPath(), "tha+eng", TessBaseAPI.OEM_LSTM_ONLY))
        throw new IOException();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
      int errors = 0;
      for (Uri key : images.keySet())
        try {
          Uri u = key.buildUpon().fragment(null).build();
          MessageDigest md = MessageDigest.getInstance("SHA-256");
          try (InputStream in = c.getContentResolver().openInputStream(u)) {
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
          }
          String id = "photo-" + android.util.Base64.encodeToString(md.digest(), 11);
          if (!p.contains(id) || (picked != null && !p.getString(id, "").isEmpty())) {
            Bitmap b = decode(c, u, 2000);
            try {
              api.setImage(b);
              String text = Objects.toString(api.getUTF8Text(), "");
              String amt = Rules.amount(text), bank = Rules.bank(text);
              if (Rules.candidate(images.get(key), amt, bank, text)) {
                String day = Rules.date(text);
                if (day.isEmpty()) day = retryDate(api, b, bank);
                String dest = Rules.destination(text);
                if (dest.isEmpty()) dest = retryDestination(api, b);
                File f = new File(c.getFilesDir(), id + ".jpg");
                try (OutputStream out = new FileOutputStream(f)) {
                  if (!b.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException();
                }
                JSONObject j =
                    new JSONObject()
                        .put("photo", id)
                        .put("bank", bank)
                        .put("date", day)
                        .put("destination", dest)
                        .put("amount", amt);
                p.edit().putString(id, j.toString()).commit();
              }
            } finally {
              api.clear();
              b.recycle();
            }
          }
          if (picked == null)
            p.edit().putBoolean((images.get(key) ? "folderSeen" : "seen") + key, true).apply();
        } catch (Exception e) {
          errors++;
        }
      if (folderError)
        return I18n.t(
            "เปิดโฟลเดอร์ไม่ได้ • เลือกโฟลเดอร์สลิปอีกครั้ง",
            "Unable to open folder • Please select the slip folder again");
      if (errors > 0) throw new IOException();
      return I18n.t(
              "ตรวจแล้ว " + images.size() + " รูป",
              "Scanned " + images.size() + (images.size() == 1 ? " image" : " images"))
          + (images.size() == 30
              ? I18n.t(" • กดตรวจต่อเพื่ออ่านชุดถัดไป", " • Tap Scan more for the next batch")
              : "");
    } finally {
      api.recycle();
    }
  }
}
