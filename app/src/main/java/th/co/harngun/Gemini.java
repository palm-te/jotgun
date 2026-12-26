package th.co.harngun;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.Base64;
import java.io.*;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDate;
import java.util.*;
import org.json.*;

class Gemini {
  private static final String[] MODELS = {
    "gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.6-flash"
  };
  private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";

  static boolean isEnabled(Context c) {
    SharedPreferences mode = c.getSharedPreferences("mode", 0);
    return mode.getBoolean("geminiEnabled", false) && !mode.getString("geminiKey", "").isEmpty();
  }

  static boolean hasKey(Context c) {
    return !c.getSharedPreferences("mode", 0).getString("geminiKey", "").isEmpty();
  }

  static void setEnabled(Context c, boolean on) {
    c.getSharedPreferences("mode", 0).edit().putBoolean("geminiEnabled", on).apply();
  }

  static void saveKey(Context c, String rawKey) throws Exception {
    SharedPreferences.Editor ed = c.getSharedPreferences("mode", 0).edit();
    String trimmed = rawKey == null ? "" : rawKey.trim();
    if (trimmed.isEmpty()) {
      ed.remove("geminiKey").putBoolean("geminiEnabled", false).apply();
    } else {
      ed.putString("geminiKey", Sync.secret(trimmed, true))
          .putBoolean("geminiEnabled", true)
          .apply();
    }
  }

  static String loadKey(Context c) {
    try {
      String enc = c.getSharedPreferences("mode", 0).getString("geminiKey", "");
      return enc.isEmpty() ? "" : Sync.secret(enc, false);
    } catch (Exception e) {
      return "";
    }
  }

  static JSONObject parseSlip(Context c, Bitmap bmp, List<String> categories) throws Exception {
    String key = loadKey(c);
    if (key.isEmpty()) throw new IOException("No API key");
    Bitmap scaled = scaleDown(bmp, 1024);
    byte[] jpeg;
    try {
      ByteArrayOutputStream baos = new ByteArrayOutputStream();
      if (!scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)) throw new IOException();
      jpeg = baos.toByteArray();
    } finally {
      if (scaled != bmp) scaled.recycle();
    }
    String b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP);
    String bankList = String.join(", ", Arrays.copyOfRange(Rules.banks, 1, Rules.banks.length));
    String catList = categories == null || categories.isEmpty() ? "" : String.join(", ", categories);
    String prompt =
        "Extract transaction details from this Thai bank payment slip image and return ONLY a JSON object with keys: "
            + "amount (string with 2 decimals like \"120.00\" or \"\"), "
            + "date (Gregorian YYYY-MM-DD converting Buddhist Era years by subtracting 543, or \"\"), "
            + "bank (sender bank, must be one of ["
            + bankList
            + "] or \"\"), "
            + "destination (clean recipient or merchant name, omit masked account numbers and labels, or \"\"), "
            + "description (short expense title in Thai or English, usually the merchant/recipient name, or \"\"), "
            + "category (pick best match from ["
            + catList
            + "] or \"\").";

    JSONObject body =
        new JSONObject()
            .put(
                "contents",
                new JSONArray()
                    .put(
                        new JSONObject()
                            .put(
                                "parts",
                                new JSONArray()
                                    .put(new JSONObject().put("text", prompt))
                                    .put(
                                        new JSONObject()
                                            .put(
                                                "inlineData",
                                                new JSONObject()
                                                    .put("mimeType", "image/jpeg")
                                                    .put("data", b64))))))
            .put(
                "generationConfig",
                new JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0));

    Exception lastErr = null;
    for (String model : MODELS) {
      try {
        return callModel(model, key, body, categories);
      } catch (Exception e) {
        lastErr = e;
        String msg = e.getMessage() == null ? "" : e.getMessage();
        // Don't retry other models on invalid API key (401/403).
        if (msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403")) throw e;
      }
    }
    throw lastErr != null ? lastErr : new IOException("API failed");
  }

  private static JSONObject callModel(
      String model, String key, JSONObject body, List<String> categories) throws Exception {
    HttpURLConnection conn =
        (HttpURLConnection) new URL(BASE + model + ":generateContent").openConnection();
    conn.setConnectTimeout(15000);
    conn.setReadTimeout(25000);
    conn.setRequestMethod("POST");
    conn.setDoOutput(true);
    conn.setRequestProperty("Content-Type", "application/json");
    conn.setRequestProperty("x-goog-api-key", key);
    try {
      try (OutputStream out = conn.getOutputStream()) {
        out.write(body.toString().getBytes(UTF_8));
      }
      int code = conn.getResponseCode();
      InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
      StringBuilder sb = new StringBuilder();
      if (stream != null) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, UTF_8))) {
          String line;
          while ((line = br.readLine()) != null) sb.append(line);
        }
      }
      if (code < 200 || code >= 300) {
        String detail = "";
        try {
          detail = new JSONObject(sb.toString()).getJSONObject("error").optString("message", "");
        } catch (Exception ignored) {
        }
        if (detail.length() > 80) detail = detail.substring(0, 80);
        throw new IOException("HTTP " + code + (detail.isEmpty() ? "" : ": " + detail));
      }
      JSONObject resp = new JSONObject(sb.toString());
      JSONArray parts =
          resp.getJSONArray("candidates")
              .getJSONObject(0)
              .getJSONObject("content")
              .getJSONArray("parts");
      String text = "";
      for (int i = parts.length() - 1; i >= 0; i--) {
        JSONObject part = parts.getJSONObject(i);
        if (!part.optBoolean("thought", false) && part.has("text")) {
          text = part.getString("text").trim();
          if (!text.isEmpty()) break;
        }
      }
      if (text.isEmpty()) throw new IOException("Empty response");
      if (text.startsWith("```")) {
        text = text.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "").trim();
      }
      int start = text.indexOf('{'), end = text.lastIndexOf('}');
      if (start >= 0 && end > start) text = text.substring(start, end + 1);
      return sanitize(new JSONObject(text), categories);
    } finally {
      conn.disconnect();
    }
  }

  private static Bitmap scaleDown(Bitmap src, int maxDim) {
    int w = src.getWidth(), h = src.getHeight();
    int longest = Math.max(w, h);
    if (longest <= maxDim) return src;
    float scale = maxDim / (float) longest;
    return Bitmap.createScaledBitmap(
        src, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
  }

  private static JSONObject sanitize(JSONObject raw, List<String> categories) throws Exception {
    String amount = "";
    String rawAmt = raw.optString("amount", "").replaceAll("[^0-9.,]", "").trim();
    if (!rawAmt.isEmpty()) {
      try {
        amount = BigDecimal.valueOf(Rules.cents(rawAmt), 2).toPlainString();
      } catch (Exception ignored) {
      }
    }
    String date = "";
    String rawDate = raw.optString("date", "").trim();
    if (!rawDate.isEmpty()) {
      try {
        LocalDate d = LocalDate.parse(rawDate);
        if (d.getYear() >= 2000 && d.getYear() <= 2100) date = d.toString();
      } catch (Exception ignored) {
        date = Rules.date(rawDate);
      }
    }
    String bank = "";
    String rawBank = raw.optString("bank", "").trim();
    for (String b : Rules.banks) {
      if (!b.isEmpty() && b.equalsIgnoreCase(rawBank)) {
        bank = b;
        break;
      }
    }
    if (bank.isEmpty() && !rawBank.isEmpty()) bank = Rules.bank(rawBank);

    String dest = raw.optString("destination", "").trim();
    if (dest.length() > 120) dest = dest.substring(0, 120).trim();
    String desc = raw.optString("description", "").trim();
    if (desc.length() > 120) desc = desc.substring(0, 120).trim();

    String cat = "";
    String rawCat = raw.optString("category", "").trim();
    if (categories != null && !rawCat.isEmpty()) {
      for (String c : categories) {
        if (c.equalsIgnoreCase(rawCat)) {
          cat = c;
          break;
        }
      }
    }
    return new JSONObject()
        .put("amount", amount)
        .put("date", date)
        .put("bank", bank)
        .put("destination", dest)
        .put("description", desc)
        .put("category", cat)
        .put("ai", true);
  }
}
