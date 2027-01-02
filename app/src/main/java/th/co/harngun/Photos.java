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

  // Reconstruct reading order by grouping OCR lines that share the same visual row (fixes 2-column slips).
  static String spatialText(TessBaseAPI api) {
    ResultIterator it = api.getResultIterator();
    if (it == null) return "";
    int level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
    List<Object[]> items = new ArrayList<>();
    try {
      it.begin();
      do {
        String line = it.getUTF8Text(level);
        Rect box = it.getBoundingRect(level);
        if (line != null && box != null) {
          String trimmed = line.replace('\n', ' ').trim();
          if (!trimmed.isEmpty()) items.add(new Object[] {box, trimmed});
        }
      } while (it.next(level));
    } finally {
      it.delete();
    }
    if (items.isEmpty()) return "";
    items.sort(
        (a, b) -> {
          Rect ra = (Rect) a[0], rb = (Rect) b[0];
          int cyA = (ra.top + ra.bottom) / 2, cyB = (rb.top + rb.bottom) / 2;
          return Integer.compare(cyA, cyB);
        });
    List<List<Object[]>> rows = new ArrayList<>();
    for (Object[] item : items) {
      Rect r = (Rect) item[0];
      int cy = (r.top + r.bottom) / 2;
      boolean placed = false;
      for (List<Object[]> row : rows) {
        Rect ref = (Rect) row.get(0)[0];
        int refCy = (ref.top + ref.bottom) / 2;
        int tol = Math.max(12, Math.round(Math.min(r.height(), ref.height()) * 0.65f));
        if (Math.abs(cy - refCy) <= tol) {
          row.add(item);
          placed = true;
          break;
        }
      }
      if (!placed) {
        List<Object[]> row = new ArrayList<>();
        row.add(item);
        rows.add(row);
      }
    }
    StringBuilder sb = new StringBuilder();
    for (List<Object[]> row : rows) {
      row.sort((a, b) -> Integer.compare(((Rect) a[0]).left, ((Rect) b[0]).left));
      for (int i = 0; i < row.size(); i++) {
        if (i > 0) sb.append(' ');
        sb.append((String) row.get(i)[1]);
      }
      sb.append('\n');
    }
    return sb.toString();
  }

  // Re-scan the middle account/recipient band with contrast preprocessing + spatial row grouping.
  static String retryDestination(TessBaseAPI api, Bitmap original) {
    int w = original.getWidth(), h = original.getHeight();
    if (w < 240 || h < 320) return "";
    int topY = (int) (h * .16f), botY = (int) (h * .74f);
    int cropH = Math.max(1, botY - topY);
    int width = Math.min(1600, w * 2);
    int height = Math.min(1800, Math.max(1, Math.round((float) width * cropH / w)));
    Bitmap mid = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    // Grayscale + boosted contrast to suppress bank slip watermarks and sharpen light text.
    float c = 1.45f, t = -55f;
    paint.setColorFilter(
        new ColorMatrixColorFilter(
            new float[] {
              0.299f * c, 0.587f * c, 0.114f * c, 0, t,
              0.299f * c, 0.587f * c, 0.114f * c, 0, t,
              0.299f * c, 0.587f * c, 0.114f * c, 0, t,
              0, 0, 0, 1, 0
            }));
    try {
      new Canvas(mid)
          .drawBitmap(original, new Rect(0, topY, w, botY), new Rect(0, 0, width, height), paint);
      api.clear();
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
      api.setImage(mid);
      String raw = Objects.toString(api.getUTF8Text(), "");
      String spatial = spatialText(api);
      String dest = Rules.destination(spatial);
      if (dest.isEmpty()) dest = Rules.destination(raw);
      return dest;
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
      boolean bankAlbumsOnly = p.getBoolean("bankAlbumsOnly", false);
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
          if (!bank && (bankAlbumsOnly || others.size() >= 30)) continue;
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
      if (!bankAlbumsOnly) {
        for (Uri key : others) {
          if (images.size() >= 30) break;
          images.put(key, false);
        }
      }
    }
    boolean useAi = Gemini.isEnabled(c);
    List<String> cats =
        useAi ? currentCategories(Groups.prefs(c, Groups.activeId(c))) : Collections.emptyList();
    if (images.isEmpty()) {
      int upgraded = (picked == null && useAi) ? upgradePendingWithAi(c, p, cats) : 0;
      if (upgraded > 0)
        return I18n.t(
            "✨ AI อ่านสลิปค้างแล้ว " + upgraded + " ใบ",
            "✨ AI parsed " + upgraded + " pending " + (upgraded == 1 ? "slip" : "slips"));
      return I18n.t("ไม่มีรูปใหม่ที่เข้าถึงได้", "No new accessible images");
    }
    TessBaseAPI api = null;
    try {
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
              boolean trusted = Boolean.TRUE.equals(images.get(key));
              String amt = "", bank = "", day = "", dest = "", desc = "", cat = "";
              String ref="",time="";
              boolean aiUsed = false, accepted = false;
              // AI-first for bank-album and manually picked slips when Gemini API key is configured.
              if (useAi && trusted) {
                try {
                  JSONObject ai = Gemini.parseSlip(c, b, cats);
                  ref=ai.optString("reference");time=ai.optString("time");
                  amt = ai.optString("amount");
                  day = ai.optString("date");
                  bank = ai.optString("bank");
                  dest = ai.optString("destination");
                  desc = ai.optString("description");
                  cat = ai.optString("category");
                  aiUsed = true;
                  accepted = true;
                } catch (Exception ignored) {
                }
              }
              // Offline Tesseract OCR (used when AI is off, for general-album filtering, or as fallback).
              if (!aiUsed) {
                if (api == null) {
                  api = new TessBaseAPI();
                  if (!api.init(c.getFilesDir().getPath(), "tha+eng", TessBaseAPI.OEM_LSTM_ONLY))
                    throw new IOException();
                  api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
                }
                api.setImage(b);
                String text = Objects.toString(api.getUTF8Text(), "");
                String spatial = spatialText(api);
                ref=Rules.reference(text);time=Rules.timeOf(text);
                amt = Rules.amount(text);
                bank = Rules.bank(text);
                if (bank.isEmpty() && !spatial.isEmpty()) bank = Rules.bank(spatial);
                accepted = Rules.candidate(trusted, amt, bank, text);
                if (accepted) {
                  if (useAi) {
                    try {
                      JSONObject ai = Gemini.parseSlip(c, b, cats);
                      if (!trusted && !ai.optBoolean("is_slip", true)) {
                        accepted = false;
                      } else {
                        if (!ai.optString("amount").isEmpty()) amt = ai.optString("amount");
                        if (!ai.optString("date").isEmpty()) day = ai.optString("date");
                        if (!ai.optString("bank").isEmpty()) bank = ai.optString("bank");
                        if (!ai.optString("destination").isEmpty()) dest = ai.optString("destination");
                        if (!ai.optString("description").isEmpty()) desc = ai.optString("description");
                        if (!ai.optString("category").isEmpty()) cat = ai.optString("category");
                        if(ref.isEmpty())ref=ai.optString("reference");
                        if(time.isEmpty())time=ai.optString("time");
                        aiUsed = true;
                      }
                    } catch (Exception ignored) {
                    }
                  }
                  if (accepted && day.isEmpty()) {
                    day = Rules.date(text);
                    if (day.isEmpty()) day = retryDate(api, b, bank);
                  }
                  if (accepted && dest.isEmpty()) {
                    dest = Rules.destination(spatial);
                    if (dest.isEmpty()) dest = Rules.destination(text);
                    if (dest.isEmpty()) dest = retryDestination(api, b);
                  }
                }
              }
              if (accepted) {
                File f = new File(c.getFilesDir(), id + ".jpg");
                try (OutputStream out = new FileOutputStream(f)) {
                  if (!b.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException();
                }
                long ts = System.currentTimeMillis() / 1000;
                String frag = key.getFragment();
                if (frag != null && frag.contains("-")) {
                  try {
                    long m = Long.parseLong(frag.substring(0, frag.indexOf('-')));
                    if (m > 0) ts = m;
                  } catch (Exception ignored) {
                  }
                }
                JSONObject j =
                    new JSONObject()
                        .put("photo", id).put("reference",ref).put("time",time)
                        .put("bank", bank)
                        .put("date", day)
                        .put("destination", dest)
                        .put("amount", amt)
                        .put("ts", ts);
                if (!desc.isEmpty()) j.put("description", desc);
                if (!cat.isEmpty()) j.put("category", cat);
                if (aiUsed) j.put("ai", true);
                p.edit().putString(id, j.toString()).commit();
                found++;
              }
            } finally {
              if (api != null) api.clear();
              b.recycle();
            }
          }
          if (picked == null)
            p.edit().putBoolean((images.get(key) ? "folderSeen" : "seen") + key, true).apply();
        } catch (Exception e) {
          errors++;
        }
      int upgraded = (picked == null && useAi) ? upgradePendingWithAi(c, p, cats) : 0;
      if (errors > 0) throw new IOException();
      return I18n.t(
              "ตรวจแล้ว "
                  + images.size()
                  + " รูป"
                  + (found > 0 ? " • พบสลิป " + found + " ใบ" : "")
                  + (upgraded > 0 ? " • AI อัปเดต " + upgraded + " ใบ" : ""),
              "Scanned "
                  + images.size()
                  + (images.size() == 1 ? " image" : " images")
                  + (found > 0 ? " • Found " + found + (found == 1 ? " slip" : " slips") : "")
                  + (upgraded > 0 ? " • AI updated " + upgraded : ""))
          + (images.size() == 30
              ? I18n.t(" • กดตรวจต่อเพื่ออ่านชุดถัดไป", " • Tap Scan more for the next batch")
              : "");
    } finally {
      if (api != null) api.recycle();
    }
  }

  static int upgradePendingWithAi(Context c, SharedPreferences p, List<String> cats) {
    List<JSONObject> pending = new ArrayList<>();
    for (String k : p.getAll().keySet()) {
      if (!k.startsWith("photo-")) continue;
      String raw = p.getString(k, "");
      if (raw.isEmpty()) continue;
      try {
        JSONObject j = new JSONObject(raw);
        if (!j.optBoolean("ai", false)) pending.add(j);
      } catch (Exception ignored) {
      }
    }
    if (pending.isEmpty()) return 0;
    pending.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
    int upgraded = 0;
    for (int i = 0; i < Math.min(10, pending.size()); i++) {
      JSONObject j = pending.get(i);
      String id = j.optString("photo");
      File f = new File(c.getFilesDir(), id + ".jpg");
      if (!f.exists()) continue;
      try {
        Bitmap b = decode(c, Uri.fromFile(f), 1600);
        try {
          JSONObject ai = Gemini.parseSlip(c, b, cats);
          for(String k:new String[]{"reference","time"})if(!ai.optString(k).isEmpty())j.put(k,ai.optString(k));
          if (!ai.optString("amount").isEmpty()) j.put("amount", ai.optString("amount"));
          if (!ai.optString("date").isEmpty()) j.put("date", ai.optString("date"));
          if (!ai.optString("bank").isEmpty()) j.put("bank", ai.optString("bank"));
          if (!ai.optString("destination").isEmpty())
            j.put("destination", ai.optString("destination"));
          if (!ai.optString("description").isEmpty())
            j.put("description", ai.optString("description"));
          if (!ai.optString("category").isEmpty()) j.put("category", ai.optString("category"));
          j.put("ai", true);
          p.edit().putString(id, j.toString()).commit();
          upgraded++;
        } finally {
          b.recycle();
        }
      } catch (Exception e) {
        break;
      }
    }
    return upgraded;
  }

  static List<String> currentCategories(SharedPreferences p) {
    try {
      JSONArray shared = new JSONArray(p.getString("groupCategories", "[]"));
      List<String> values = new ArrayList<>();
      for (int i = 0; i < shared.length(); i++) values.add(shared.getString(i));
      if (!values.isEmpty()) return values;
    } catch (JSONException ignored) {
    }
    return new ArrayList<>(
        Arrays.asList(
            p.getString("categories", "อาหาร\nเดินทาง\nของใช้\nที่พัก\nสุขภาพ\nช้อปปิ้ง\nอื่น ๆ")
                .split("\n")));
  }
}
