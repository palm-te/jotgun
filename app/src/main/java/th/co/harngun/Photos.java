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
          if (!p.contains(id)) {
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
                File f = new File(c.getFilesDir(), id + ".jpg");
                try (OutputStream out = new FileOutputStream(f)) {
                  if (!b.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException();
                }
                JSONObject j =
                    new JSONObject()
                        .put("photo", id)
                        .put("bank", bank)
                        .put("date", Rules.date(text))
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
