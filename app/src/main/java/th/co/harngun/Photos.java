package th.co.harngun;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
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
    if (picked != null) images.put(picked, true);
    else if (Main.canReadGallery(c)) {
      long since = p.getLong("since", 0);
      String sinceStr = Long.toString(since);
      Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
      String[] cols =
          Build.VERSION.SDK_INT >= 29
              ? new String[] {"_id", "date_modified", "_size", "bucket_display_name", "relative_path"}
              : new String[] {"_id", "date_modified", "_size", "bucket_display_name"};
      List<Uri> others = new ArrayList<>();
      try (android.database.Cursor cur =
          c.getContentResolver()
              .query(
                  base,
                  cols,
                  "date_added>=? OR date_modified>=?",
                  new String[] {sinceStr, sinceStr},
                  "date_added DESC, date_modified DESC")) {
        while (cur != null && images.size() < 30 && cur.moveToNext()) {
          String relPath = Build.VERSION.SDK_INT >= 29 ? cur.getString(4) : null;
          boolean bank = Rules.bankAlbum(cur.getString(3), relPath);
          if (!bank && others.size() >= 30) continue;
          Uri key =
              ContentUris.withAppendedId(base, cur.getLong(0))
                  .buildUpon()
                  .fragment(cur.getString(1) + "-" + cur.getString(2))
                  .build();
          if (bank) {
            if (!p.contains("folderSeen" + key)) images.put(key, true);
          } else if (!p.contains("seen" + key)) others.add(key);
        }
      }
      for (Uri key : others) {
        if (images.size() >= 30) break;
        images.put(key, false);
      }
    }
    if (images.isEmpty())
      return I18n.t("ไม่มีรูปใหม่ที่เข้าถึงได้", "No new accessible images");
    TessBaseAPI api = new TessBaseAPI();
    try {
      if (!api.init(c.getFilesDir().getPath(), "tha+eng", TessBaseAPI.OEM_LSTM_ONLY))
        throw new IOException();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
      int errors = 0, found = 0;
      for (Uri key : images.keySet())
        try {
          Uri u = key.buildUpon().fragment(null).build();
          MessageDigest md = MessageDigest.getInstance("SHA-256");
          try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) throw new IOException();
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
                found++;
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
      if (errors > 0) throw new IOException();
      return I18n.t(
              "ตรวจแล้ว " + images.size() + " รูป" + (found > 0 ? " • พบสลิป " + found + " ใบ" : ""),
              "Scanned "
                  + images.size()
                  + (images.size() == 1 ? " image" : " images")
                  + (found > 0 ? " • Found " + found + (found == 1 ? " slip" : " slips") : ""))
          + (images.size() == 30
              ? I18n.t(" • กดตรวจต่อเพื่ออ่านชุดถัดไป", " • Tap Scan more for the next batch")
              : "");
    } finally {
      api.recycle();
    }
  }
}
