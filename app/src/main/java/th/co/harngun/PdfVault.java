package th.co.harngun;

import th.co.harngun.Rules.Statements;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.*;
import java.util.*;
import org.json.*;

/**
 * Handles PDF decryption (via PDFBox-Android), encrypted password vault (Android KeyStore AES-GCM),
 * imported statement fingerprint tracking, and skipped full-amount installment plans.
 */
class PdfVault {
  static final String[] CARD_ISSUERS = {"KBank", "KTC", "ttb", "Krungsri", "อื่น ๆ"};
  private static final int MAX_PDF_BYTES = 18 * 1024 * 1024; // 18 MB safety cap
  private static final int MAX_GEMINI_PDF_BYTES = 6 * 1024 * 1024; // 6 MB inlineData cap
  private static volatile boolean pdfBoxReady = false;

  static final class SavedPassword {
    final String id;
    final String bank;
    final String label;
    final String enc;

    SavedPassword(String id, String bank, String label, String enc) {
      this.id = id;
      this.bank = bank;
      this.label = label;
      this.enc = enc;
    }
  }

  static final class UnlockResult {
    final boolean unlocked;
    final boolean needsPassword;
    final String usedPassword;
    final String matchedBank;
    final String extractedText;
    final byte[] decryptedPdfBytes;
    final int pageCount;

    UnlockResult(
        boolean unlocked,
        boolean needsPassword,
        String usedPassword,
        String matchedBank,
        String extractedText,
        byte[] decryptedPdfBytes,
        int pageCount) {
      this.unlocked = unlocked;
      this.needsPassword = needsPassword;
      this.usedPassword = usedPassword;
      this.matchedBank = matchedBank;
      this.extractedText = extractedText;
      this.decryptedPdfBytes = decryptedPdfBytes;
      this.pageCount = pageCount;
    }
  }

  private static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("pdf_vault", 0);
  }

  private static void ensurePdfBox(Context c) {
    if (!pdfBoxReady) {
      PDFBoxResourceLoader.init(c.getApplicationContext());
      pdfBoxReady = true;
    }
  }

  static byte[] readUriBytes(Context c, Uri uri) throws IOException {
    try (InputStream in = c.getContentResolver().openInputStream(uri)) {
      if (in == null) throw new IOException("Cannot open PDF");
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[16384];
      int n, total = 0;
      while ((n = in.read(buf)) >= 0) {
        total += n;
        if (total > MAX_PDF_BYTES) throw new IOException("PDF too large");
        out.write(buf, 0, n);
      }
      return out.toByteArray();
    }
  }

  static String fileName(Context c, Uri uri) {
    if (uri == null) return "statement.pdf";
    try (Cursor cur =
        c.getContentResolver()
            .query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (cur != null && cur.moveToFirst()) {
        String name = cur.getString(0);
        if (name != null && !name.trim().isEmpty()) return name.trim();
      }
    } catch (Exception ignored) {
    }
    String seg = uri.getLastPathSegment();
    return seg == null || seg.isEmpty() ? "statement.pdf" : seg;
  }

  static List<SavedPassword> listPasswords(Context c) {
    List<SavedPassword> out = new ArrayList<>();
    try {
      JSONArray arr = new JSONArray(prefs(c).getString("passwords", "[]"));
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        String enc = o.optString("enc");
        if (enc.isEmpty()) continue;
        out.add(
            new SavedPassword(
                o.optString("id", UUID.randomUUID().toString()),
                o.optString("bank", "อื่น ๆ"),
                o.optString("label", o.optString("bank", "PDF")),
                enc));
      }
    } catch (Exception ignored) {
    }
    return out;
  }

  static void savePassword(Context c, String bank, String label, String rawPassword)
      throws Exception {
    String trimmed = rawPassword == null ? "" : rawPassword.trim();
    if (trimmed.isEmpty()) return;
    String b = bank == null || bank.trim().isEmpty() ? "อื่น ๆ" : bank.trim();
    String lbl = label == null || label.trim().isEmpty() ? b : label.trim();
    List<SavedPassword> current = listPasswords(c);
    // Avoid duplicate identical password for the same bank/label.
    for (SavedPassword sp : current) {
      try {
        if (sp.bank.equalsIgnoreCase(b) && trimmed.equals(Sync.secret(sp.enc, false))) return;
      } catch (Exception ignored) {
      }
    }
    JSONArray arr = new JSONArray();
    for (SavedPassword sp : current) {
      arr.put(
          new JSONObject()
              .put("id", sp.id)
              .put("bank", sp.bank)
              .put("label", sp.label)
              .put("enc", sp.enc));
    }
    arr.put(
        new JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("bank", b)
            .put("label", lbl)
            .put("enc", Sync.secret(trimmed, true)));
    prefs(c).edit().putString("passwords", arr.toString()).commit();
  }

  static void deletePassword(Context c, String id) {
    try {
      JSONArray arr = new JSONArray(prefs(c).getString("passwords", "[]"));
      JSONArray next = new JSONArray();
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        if (!id.equals(o.optString("id"))) next.put(o);
      }
      prefs(c).edit().putString("passwords", next.toString()).commit();
    } catch (Exception ignored) {
    }
  }

  /**
   * Attempts to open the PDF using:
   * 1. manualPassword (if supplied),
   * 2. empty password (unencrypted PDF),
   * 3. saved passwords matching detected bank from filename,
   * 4. all other saved passwords.
   */
  static UnlockResult unlock(
      Context c, byte[] pdfBytes, String fileName, String manualPassword) throws IOException {
    ensurePdfBox(c);
    String hintedIssuer = Statements.detectCardIssuer("", fileName);
    List<String[]> candidates = new ArrayList<>(); // [password, bankTag]
    if (manualPassword != null && !manualPassword.isEmpty()) {
      candidates.add(new String[] {manualPassword, hintedIssuer});
    } else {
      candidates.add(new String[] {"", hintedIssuer});
      List<SavedPassword> saved = listPasswords(c);
      // Try bank-matching passwords first.
      for (SavedPassword sp : saved) {
        if (!hintedIssuer.isEmpty() && sp.bank.equalsIgnoreCase(hintedIssuer)) {
          try {
            candidates.add(new String[] {Sync.secret(sp.enc, false), sp.bank});
          } catch (Exception ignored) {
          }
        }
      }
      // Then try remaining saved passwords.
      for (SavedPassword sp : saved) {
        if (hintedIssuer.isEmpty() || !sp.bank.equalsIgnoreCase(hintedIssuer)) {
          try {
            candidates.add(new String[] {Sync.secret(sp.enc, false), sp.bank});
          } catch (Exception ignored) {
          }
        }
      }
    }

    Set<String> tried = new HashSet<>();
    boolean sawInvalidPassword = false;
    for (String[] cand : candidates) {
      String pwd = cand[0];
      if (!tried.add(pwd)) continue;
      PDDocument doc = null;
      try {
        doc = PDDocument.load(pdfBytes, pwd);
        int totalPages = doc.getNumberOfPages();
        StringBuilder keptText = new StringBuilder();
        List<Integer> pagesToRemove = new ArrayList<>();
        try {
          PDFTextStripper stripper = new PDFTextStripper();
          stripper.setSortByPosition(true);
          for (int pNum = 1; pNum <= totalPages; pNum++) {
            stripper.setStartPage(pNum);
            stripper.setEndPage(pNum);
            String pageText = stripper.getText(doc);
            if (pNum >= 2 && Statements.isInterestExamplePage(pageText)) {
              pagesToRemove.add(pNum - 1);
            } else {
              if (keptText.length() > 0) keptText.append('\n');
              keptText.append(pageText);
            }
          }
        } catch (Exception ignored) {
        }
        String text = keptText.toString();
        for (int i = pagesToRemove.size() - 1; i >= 0; i--) {
          try {
            doc.removePage(pagesToRemove.get(i));
          } catch (Exception ignored) {
          }
        }
        int keptPages = Math.max(1, doc.getNumberOfPages());
        byte[] plainBytes = null;
        try {
          doc.setAllSecurityToBeRemoved(true);
          ByteArrayOutputStream baos = new ByteArrayOutputStream();
          doc.save(baos);
          byte[] out = baos.toByteArray();
          if (out.length <= MAX_GEMINI_PDF_BYTES) plainBytes = out;
        } catch (Exception ignored) {
        }
        return new UnlockResult(true, false, pwd, cand[1], text, plainBytes, keptPages);
      } catch (InvalidPasswordException ex) {
        sawInvalidPassword = true;
      } finally {
        if (doc != null) {
          try {
            doc.close();
          } catch (Exception ignored) {
          }
        }
      }
    }
    if (sawInvalidPassword) return new UnlockResult(false, true, "", hintedIssuer, "", null, 0);
    throw new IOException("Invalid PDF file");
  }

  // --- Imported Fingerprints (prevent re-importing identical PDF statements) ---

  static Set<String> importedFingerprints(Context c) {
    Set<String> set = new LinkedHashSet<>();
    try {
      JSONArray arr = new JSONArray(prefs(c).getString("imported", "[]"));
      for (int i = 0; i < arr.length(); i++) set.add(arr.getString(i));
    } catch (Exception ignored) {
    }
    return set;
  }

  static void recordImportedFingerprints(Context c, Collection<String> fps) {
    if (fps == null || fps.isEmpty()) return;
    LinkedHashSet<String> all = new LinkedHashSet<>(importedFingerprints(c));
    all.addAll(fps);
    List<String> list = new ArrayList<>(all);
    if (list.size() > 3000) list = list.subList(list.size() - 3000, list.size());
    JSONArray arr = new JSONArray();
    for (String s : list) arr.put(s);
    prefs(c).edit().putString("imported", arr.toString()).commit();
  }

  // --- Skipped Full-Amount Installment Plans ---

  static Set<String> skippedFullPlans(Context c) {
    Set<String> set = new LinkedHashSet<>();
    try {
      JSONArray arr = new JSONArray(prefs(c).getString("skippedPlans", "[]"));
      for (int i = 0; i < arr.length(); i++) set.add(arr.getString(i));
    } catch (Exception ignored) {
    }
    return set;
  }

  static void addSkippedFullPlan(Context c, String planKey, String label) {
    if (planKey == null || planKey.isEmpty()) return;
    LinkedHashSet<String> all = new LinkedHashSet<>(skippedFullPlans(c));
    all.add(planKey);
    JSONArray arr = new JSONArray();
    for (String s : all) arr.put(s);
    JSONObject labels;
    try {
      labels = new JSONObject(prefs(c).getString("skippedPlanLabels", "{}"));
    } catch (Exception e) {
      labels = new JSONObject();
    }
    try {
      if (label != null && !label.isEmpty()) labels.put(planKey, label);
    } catch (Exception ignored) {
    }
    prefs(c)
        .edit()
        .putString("skippedPlans", arr.toString())
        .putString("skippedPlanLabels", labels.toString())
        .commit();
  }

  static Map<String, String> skippedPlanLabels(Context c) {
    Map<String, String> out = new LinkedHashMap<>();
    Set<String> keys = skippedFullPlans(c);
    JSONObject labels;
    try {
      labels = new JSONObject(prefs(c).getString("skippedPlanLabels", "{}"));
    } catch (Exception e) {
      labels = new JSONObject();
    }
    for (String k : keys) out.put(k, labels.optString(k, k));
    return out;
  }

  static void removeSkippedFullPlan(Context c, String planKey) {
    LinkedHashSet<String> all = new LinkedHashSet<>(skippedFullPlans(c));
    all.remove(planKey);
    JSONArray arr = new JSONArray();
    for (String s : all) arr.put(s);
    prefs(c).edit().putString("skippedPlans", arr.toString()).commit();
  }

  // --- Remember last target group per card issuer ---

  static String lastGroupForIssuer(Context c, String issuer) {
    if (issuer == null || issuer.isEmpty()) return "";
    return prefs(c).getString("lastGroup:" + issuer.toLowerCase(Locale.ROOT), "");
  }

  static void setLastGroupForIssuer(Context c, String issuer, String groupId) {
    if (issuer == null || issuer.isEmpty() || groupId == null || groupId.isEmpty()) return;
    prefs(c).edit().putString("lastGroup:" + issuer.toLowerCase(Locale.ROOT), groupId).apply();
  }
}
