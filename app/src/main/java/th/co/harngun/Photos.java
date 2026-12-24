package th.co.harngun;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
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

  // Re-read the pale line between the large heading and amount on portrait ttb slips.
  static String retryDate(TessBaseAPI api, Bitmap original) {
    int w = original.getWidth(), h = original.getHeight();
    if (h < 1.35 * w || h > 2.15 * w || w < 240) return "";
    Bitmap strip =
        Bitmap.createBitmap(
            1280, Math.max(1, (int) (1280f * h * .039f / (w * .56f))), Bitmap.Config.ARGB_8888);
    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    paint.setColorFilter(
        new ColorMatrixColorFilter(
            new float[] {
              .9f, 1.8f, .3f, 0, -510, .9f, 1.8f, .3f, 0, -510, .9f, 1.8f, .3f, 0, -510, 0, 0, 0, 1,
              0
            }));
    new Canvas(strip)
        .drawBitmap(
            original,
            new Rect((int) (w * .22), (int) (h * .322), (int) (w * .78), (int) (h * .361)),
            new Rect(0, 0, strip.getWidth(), strip.getHeight()),
            paint);
    try {
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE);
      api.setImage(strip);
      return Rules.date(Objects.toString(api.getUTF8Text(), ""));
    } finally {
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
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
                if (day.isEmpty()) day = retryDate(api, b);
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
