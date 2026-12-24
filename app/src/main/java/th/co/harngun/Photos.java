package th.co.harngun;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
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

  static void scan(Context c, SharedPreferences p, Uri picked) throws Exception {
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
    List<Uri> images = new ArrayList<>();
    if (picked != null) images.add(picked);
    else {
      Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
      try (android.database.Cursor cur =
          c.getContentResolver()
              .query(
                  base,
                  new String[] {"_id", "date_modified", "_size"},
                  "date_added>=?",
                  new String[] {"" + p.getLong("since", 0)},
                  "date_added ASC")) {
        while (cur != null && cur.moveToNext() && images.size() < 30) {
          Uri u =
              ContentUris.withAppendedId(base, cur.getLong(0))
                  .buildUpon()
                  .fragment(cur.getString(1) + "-" + cur.getString(2))
                  .build();
          if (!p.contains("seen" + u)) images.add(u);
        }
      }
    }
    if (images.isEmpty()) return;
    TessBaseAPI api = new TessBaseAPI();
    try {
      if (!api.init(c.getFilesDir().getPath(), "tha+eng", TessBaseAPI.OEM_LSTM_ONLY))
        throw new IOException();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
      int errors = 0;
      for (Uri key : images)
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
              if (picked != null
                  || (!amt.isEmpty()
                      && (!bank.isEmpty()
                          || text.matches(
                              "(?is).*(โอน|ธนาคาร|รายการ|พร้อมเพย์|transfer|successful|bank|transaction|amount).*")))) {
                String day = Rules.date(text);
                if (day.isEmpty()) day = retryDate(api, b, bank);
                File f = new File(c.getFilesDir(), id + ".jpg");
                try (OutputStream out = new FileOutputStream(f)) {
                  if (!b.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException();
                }
                JSONObject j =
                    new JSONObject()
                        .put("photo", id)
                        .put("bank", bank)
                        .put("date", day)
                        .put("destination", Rules.destination(text))
                        .put("amount", amt);
                p.edit().putString(id, j.toString()).commit();
              }
            } finally {
              api.clear();
              b.recycle();
            }
          }
          if (picked == null) p.edit().putBoolean("seen" + key, true).apply();
        } catch (Exception e) {
          errors++;
        }
      if (errors > 0) throw new IOException();
    } finally {
      api.recycle();
    }
  }
}
