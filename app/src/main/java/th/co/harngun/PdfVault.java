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
import com.tom_roush.pdfbox.text.TextPosition;
import java.io.*;
import java.util.*;
import org.json.*;

/**
 * Handles PDF decryption (via PDFBox-Android), coordinate-aware table extraction, encrypted
 * password vault (Android KeyStore AES-GCM), imported statement fingerprint tracking, and skipped
 * full-amount installment plans.
 */
class PdfVault {
  static final String[] CARD_ISSUERS = {
    "KBank", "KTC", "ttb", "Krungsri", "CardX", "BBL", "UOB", "อื่น ๆ"
  };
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
    final String structuredText;
    final byte[] decryptedPdfBytes;
    final int pageCount;

    UnlockResult(
        boolean unlocked,
        boolean needsPassword,
        String usedPassword,
        String matchedBank,
        String extractedText,
        String structuredText,
        byte[] decryptedPdfBytes,
        int pageCount) {
      this.unlocked = unlocked;
      this.needsPassword = needsPassword;
      this.usedPassword = usedPassword;
      this.matchedBank = matchedBank;
      this.extractedText = extractedText;
      this.structuredText = structuredText == null ? "" : structuredText;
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
        StringBuilder keptStructured = new StringBuilder();
        List<Integer> pagesToRemove = new ArrayList<>();
        try {
          PDFTextStripper stripper = new PDFTextStripper();
          stripper.setSortByPosition(true);
          CoordinateTableStripper tableStripper = new CoordinateTableStripper();
          for (int pNum = 1; pNum <= totalPages; pNum++) {
            stripper.setStartPage(pNum);
            stripper.setEndPage(pNum);
            String pageText = stripper.getText(doc);
            if (pNum >= 2 && Statements.isInterestExamplePage(pageText)) {
              pagesToRemove.add(pNum - 1);
            } else {
              if (keptText.length() > 0) keptText.append('\n');
              keptText.append(pageText);
              try {
                String pageTable = tableStripper.extractPage(doc, pNum);
                if (!pageTable.isEmpty()) {
                  if (keptStructured.length() > 0) keptStructured.append('\n');
                  keptStructured.append(pageTable);
                }
              } catch (Exception ignored) {
              }
            }
          }
        } catch (Exception ignored) {
        }
        String text = keptText.toString();
        String structured = keptStructured.toString();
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
        return new UnlockResult(true, false, pwd, cand[1], text, structured, plainBytes, keptPages);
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
    if (sawInvalidPassword)
      return new UnlockResult(false, true, "", hintedIssuer, "", "", null, 0);
    throw new IOException("Invalid PDF file");
  }

  /**
   * Coordinate-aware PDFBox stripper that groups glyphs by (y) baseline and splits distinct
   * horizontal table columns with " | " based on exact (x) gaps while keeping Thai combining marks
   * attached to their base characters.
   */
  private static final class CoordinateTableStripper extends PDFTextStripper {
    private static final class Frag {
      float x, endX, y, spaceW;
      final StringBuilder sb = new StringBuilder();

      Frag(float x, float endX, float y, float spaceW, String initial) {
        this.x = x;
        this.endX = endX;
        this.y = y;
        this.spaceW = spaceW;
        this.sb.append(initial);
      }
    }

    private final List<Frag> frags = new ArrayList<>();

    CoordinateTableStripper() throws IOException {
      super();
      setSortByPosition(true);
    }

    String extractPage(PDDocument doc, int pageNum) throws IOException {
      frags.clear();
      setStartPage(pageNum);
      setEndPage(pageNum);
      getText(doc);
      if (frags.isEmpty()) return "";

      // Group fragments into visual rows within ±3.0pt vertical baseline tolerance.
      List<List<Frag>> rows = new ArrayList<>();
      List<Float> rowYs = new ArrayList<>();
      frags.sort((a, b) -> Float.compare(a.y, b.y));
      for (Frag f : frags) {
        String s = f.sb.toString().trim();
        if (s.isEmpty()) continue;
        int target = -1;
        float bestDy = 3.2f;
        for (int i = rows.size() - 1; i >= 0; i--) {
          float dy = Math.abs(f.y - rowYs.get(i));
          if (dy <= bestDy) {
            bestDy = dy;
            target = i;
          } else if (f.y - rowYs.get(i) > 8.0f) {
            break;
          }
        }
        if (target < 0) {
          List<Frag> nr = new ArrayList<>();
          nr.add(f);
          rows.add(nr);
          rowYs.add(f.y);
        } else {
          rows.get(target).add(f);
        }
      }

      StringBuilder out = new StringBuilder();
      for (List<Frag> r : rows) {
        r.sort((a, b) -> Float.compare(a.x, b.x));
        List<String> cells = new ArrayList<>();
        StringBuilder curCell = new StringBuilder();
        float prevEndX = -1f;
        float prevSpaceW = 3.5f;
        for (Frag f : r) {
          String txt = f.sb.toString().trim().replaceAll("\\s+", " ");
          if (txt.isEmpty()) continue;
          if (curCell.length() == 0) {
            curCell.append(txt);
          } else {
            float gap = f.x - prevEndX;
            float colThreshold = Math.max(prevSpaceW * 2.3f, 9.0f);
            if (gap > colThreshold) {
              cells.add(curCell.toString().trim());
              curCell.setLength(0);
              curCell.append(txt);
            } else {
              curCell.append(' ').append(txt);
            }
          }
          prevEndX = Math.max(prevEndX, f.endX);
          if (f.spaceW > 0.5f) prevSpaceW = f.spaceW;
        }
        if (curCell.length() > 0) cells.add(curCell.toString().trim());
        if (cells.isEmpty()) continue;
        if (out.length() > 0) out.append('\n');
        if (cells.size() == 1) {
          out.append(cells.get(0));
        } else {
          for (int i = 0; i < cells.size(); i++) {
            if (i > 0) out.append(" | ");
            out.append(cells.get(i));
          }
        }
      }
      return out.toString();
    }

    @Override
    protected void writeString(String text, List<TextPosition> positions) {
      if (positions == null || positions.isEmpty()) return;
      Frag cur = null;
      for (TextPosition pos : positions) {
        String u = pos.getUnicode();
        if (u == null || u.isEmpty()) continue;
        char ch = u.charAt(0);
        boolean isSpace = Character.isWhitespace(ch);
        boolean isMark =
            Character.getType(ch) == Character.NON_SPACING_MARK
                || Character.getType(ch) == Character.COMBINING_SPACING_MARK
                || pos.getWidthDirAdj() <= 0.01f;
        float x = pos.getXDirAdj();
        float w = Math.max(0f, pos.getWidthDirAdj());
        float y = pos.getYDirAdj();
        float sw = pos.getWidthOfSpace() > 0.5f ? pos.getWidthOfSpace() : 3.5f;

        if (isSpace) {
          if (cur != null) {
            frags.add(cur);
            cur = null;
          }
          continue;
        }
        if (cur == null) {
          cur = new Frag(x, x + w, y, sw, u);
        } else if (isMark || (Math.abs(y - cur.y) <= 3.0f && (x - cur.endX) <= Math.max(sw * 1.4f, 4.5f))) {
          cur.sb.append(u);
          if (!isMark) cur.endX = Math.max(cur.endX, x + w);
        } else {
          frags.add(cur);
          cur = new Frag(x, x + w, y, sw, u);
        }
      }
      if (cur != null) frags.add(cur);
    }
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

  // --- Persistent Multi-Statement Draft Queue (Hybrid Review & Partial Save) ---

  static final String REVIEW_PENDING = "pending";
  static final String REVIEW_SAVED = "saved";
  static final String REVIEW_SKIPPED = "skipped";

  static final class DraftEntry {
    final String entryId;
    final Statements.MatchResult mr;
    String reviewState; // pending | saved | skipped
    boolean checked;
    String savedGroupName = "";
    final Set<String> splitMembers = new LinkedHashSet<>();
    String customSplit = "";

    DraftEntry(String entryId, Statements.MatchResult mr, String reviewState, boolean checked) {
      this.entryId = entryId;
      this.mr = mr;
      this.reviewState = reviewState;
      this.checked = checked;
    }
  }

  static final class DraftStatement {
    final String id;
    final String fileName;
    final String issuer;
    final boolean usedAi;
    String targetGroupId;
    String payer;
    final long createdAt;
    long updatedAt;
    int focusIndex;
    int cancelledConvertCount;
    Statements.StatementTotals statementTotals;
    Statements.ChecksumReport checksum;
    final List<DraftEntry> entries = new ArrayList<>();

    DraftStatement(
        String id,
        String fileName,
        String issuer,
        boolean usedAi,
        String targetGroupId,
        String payer,
        long createdAt,
        long updatedAt) {
      this.id = id;
      this.fileName = fileName == null ? "statement.pdf" : fileName;
      this.issuer = issuer == null ? "" : issuer;
      this.usedAi = usedAi;
      this.targetGroupId = targetGroupId == null ? "" : targetGroupId;
      this.payer = payer == null ? "" : payer;
      this.createdAt = createdAt;
      this.updatedAt = updatedAt;
    }

    int pendingCount() {
      int n = 0;
      for (DraftEntry e : entries) if (REVIEW_PENDING.equals(e.reviewState)) n++;
      return n;
    }

    int savedCount() {
      int n = 0;
      for (DraftEntry e : entries) if (REVIEW_SAVED.equals(e.reviewState)) n++;
      return n;
    }

    int skippedCount() {
      int n = 0;
      for (DraftEntry e : entries) if (REVIEW_SKIPPED.equals(e.reviewState)) n++;
      return n;
    }

    long pendingCents() {
      long sum = 0;
      for (DraftEntry e : entries)
        if (REVIEW_PENDING.equals(e.reviewState)) sum += e.mr.item.cents;
      return sum;
    }

    List<Statements.MatchResult> allMatchResults() {
      List<Statements.MatchResult> out = new ArrayList<>(entries.size());
      for (DraftEntry e : entries) out.add(e.mr);
      return out;
    }
  }

  private static SharedPreferences draftPrefs(Context c) {
    return c.getSharedPreferences("pdf_drafts", 0);
  }

  static DraftStatement createDraft(
      Context c,
      String fileName,
      String issuer,
      boolean usedAi,
      String targetGroupId,
      String payer,
      List<String> defaultMembers,
      Statements.ReconcileSummary summary) {
    long now = System.currentTimeMillis();
    DraftStatement ds =
        new DraftStatement(
            UUID.randomUUID().toString(),
            fileName,
            issuer,
            usedAi,
            targetGroupId,
            payer,
            now,
            now);
    ds.cancelledConvertCount = summary.cancelledConvertCount;
    ds.statementTotals = summary.statementTotals;
    ds.checksum = summary.checksum;
    for (Statements.MatchResult mr : summary.results) {
      boolean skipInitial = Statements.ACTION_SKIP.equals(mr.action);
      String rState = skipInitial ? REVIEW_SKIPPED : REVIEW_PENDING;
      DraftEntry de = new DraftEntry(UUID.randomUUID().toString(), mr, rState, !skipInitial);
      if (defaultMembers != null) de.splitMembers.addAll(defaultMembers);
      ds.entries.add(de);
    }
    saveDraft(c, ds);
    return ds;
  }

  static void saveDraft(Context c, DraftStatement ds) {
    if (ds == null || ds.id == null || ds.id.isEmpty()) return;
    ds.updatedAt = System.currentTimeMillis();
    try {
      JSONObject root = new JSONObject();
      root.put("id", ds.id);
      root.put("fileName", ds.fileName);
      root.put("issuer", ds.issuer);
      root.put("usedAi", ds.usedAi);
      root.put("targetGroupId", ds.targetGroupId);
      root.put("payer", ds.payer);
      root.put("createdAt", ds.createdAt);
      root.put("updatedAt", ds.updatedAt);
      root.put("focusIndex", ds.focusIndex);
      root.put("cancelledConvertCount", ds.cancelledConvertCount);
      if (ds.statementTotals != null) {
        root.put(
            "totals",
            new JSONObject()
                .put("prev", ds.statementTotals.previousBalanceCents)
                .put("pay", ds.statementTotals.paymentsCreditsCents)
                .put("chg", ds.statementTotals.newChargesCents)
                .put("bal", ds.statementTotals.statementBalanceCents));
      }
      if (ds.checksum != null) {
        root.put(
            "checksum",
            new JSONObject()
                .put("status", ds.checksum.status)
                .put("expected", ds.checksum.expectedCents)
                .put("actual", ds.checksum.actualCents)
                .put("diff", ds.checksum.diffCents)
                .put("labelTh", ds.checksum.labelTh)
                .put("labelEn", ds.checksum.labelEn)
                .put("selfCorrected", ds.checksum.selfCorrected));
      }
      JSONArray arr = new JSONArray();
      for (DraftEntry de : ds.entries) {
        Statements.MatchResult mr = de.mr;
        Statements.Item it = mr.item;
        JSONObject jo = new JSONObject();
        jo.put("entryId", de.entryId);
        jo.put("reviewState", de.reviewState);
        jo.put("checked", de.checked);
        jo.put("savedGroupName", de.savedGroupName == null ? "" : de.savedGroupName);
        jo.put("customSplit", de.customSplit == null ? "" : de.customSplit);
        JSONArray spArr = new JSONArray();
        for (String m : de.splitMembers) spArr.put(m);
        jo.put("splitMembers", spArr);
        jo.put("status", mr.status);
        jo.put("action", mr.action);
        jo.put("selected", mr.selected);
        jo.put("reasonTh", mr.reasonTh == null ? "" : mr.reasonTh);
        jo.put("reasonEn", mr.reasonEn == null ? "" : mr.reasonEn);
        jo.put(
            "item",
            new JSONObject()
                .put("date", it.date)
                .put("description", it.description)
                .put("cents", it.cents)
                .put("bank", it.bank)
                .put("cardBrand", it.cardBrand)
                .put("category", it.category)
                .put("note", it.note)
                .put("isCredit", it.isCredit)
                .put("isPayment", it.isPayment)
                .put("instCur", it.instCur)
                .put("instTotal", it.instTotal)
                .put("instPlanKey", it.instPlanKey)
                .put("fingerprint", it.fingerprint));
        if (mr.matched != null) {
          jo.put(
              "matched",
              new JSONObject()
                  .put("id", mr.matched.id)
                  .put("groupId", mr.matched.groupId)
                  .put("groupName", mr.matched.groupName)
                  .put("date", mr.matched.date)
                  .put("cents", mr.matched.cents)
                  .put("description", mr.matched.description)
                  .put("bank", mr.matched.bank)
                  .put("paymentMethod", mr.matched.paymentMethod)
                  .put("note", mr.matched.note));
        }
        arr.put(jo);
      }
      root.put("entries", arr);

      SharedPreferences dp = draftPrefs(c);
      List<String> order = draftOrder(dp);
      order.remove(ds.id);
      order.add(0, ds.id);
      SharedPreferences.Editor ed = dp.edit().putString("draft_" + ds.id, root.toString());
      while (order.size() > 12) {
        String drop = order.remove(order.size() - 1);
        ed.remove("draft_" + drop);
      }
      JSONArray ordArr = new JSONArray();
      for (String id : order) ordArr.put(id);
      ed.putString("order", ordArr.toString()).apply();
    } catch (Exception ignored) {
    }
  }

  private static List<String> draftOrder(SharedPreferences dp) {
    List<String> out = new ArrayList<>();
    try {
      JSONArray arr = new JSONArray(dp.getString("order", "[]"));
      for (int i = 0; i < arr.length(); i++) {
        String id = arr.optString(i);
        if (!id.isEmpty() && !out.contains(id)) out.add(id);
      }
    } catch (Exception ignored) {
    }
    return out;
  }

  static DraftStatement getDraft(Context c, String id) {
    if (id == null || id.isEmpty()) return null;
    String raw = draftPrefs(c).getString("draft_" + id, "");
    if (raw.isEmpty()) return null;
    try {
      JSONObject root = new JSONObject(raw);
      DraftStatement ds =
          new DraftStatement(
              root.getString("id"),
              root.optString("fileName", "statement.pdf"),
              root.optString("issuer", ""),
              root.optBoolean("usedAi", false),
              root.optString("targetGroupId", ""),
              root.optString("payer", ""),
              root.optLong("createdAt", System.currentTimeMillis()),
              root.optLong("updatedAt", System.currentTimeMillis()));
      ds.focusIndex = Math.max(0, root.optInt("focusIndex", 0));
      ds.cancelledConvertCount = root.optInt("cancelledConvertCount", 0);
      JSONObject tot = root.optJSONObject("totals");
      if (tot != null) {
        Statements.StatementTotals st = new Statements.StatementTotals();
        st.previousBalanceCents = tot.optLong("prev", 0);
        st.paymentsCreditsCents = tot.optLong("pay", 0);
        st.newChargesCents = tot.optLong("chg", 0);
        st.statementBalanceCents = tot.optLong("bal", 0);
        ds.statementTotals = st;
      }
      JSONObject cs = root.optJSONObject("checksum");
      if (cs != null) {
        Statements.ChecksumReport rep =
            new Statements.ChecksumReport(
                cs.optString("status", Statements.ChecksumReport.STATUS_UNAVAILABLE),
                cs.optLong("expected", 0),
                cs.optLong("actual", 0),
                cs.optLong("diff", 0),
                cs.optString("labelTh", ""),
                cs.optString("labelEn", ""));
        rep.selfCorrected = cs.optBoolean("selfCorrected", false);
        ds.checksum = rep;
      }
      JSONArray arr = root.optJSONArray("entries");
      if (arr != null) {
        for (int i = 0; i < arr.length(); i++) {
          JSONObject jo = arr.getJSONObject(i);
          JSONObject io = jo.getJSONObject("item");
          Statements.Item it =
              new Statements.Item(
                  io.optString("date", ""),
                  io.optString("description", ""),
                  io.optLong("cents", 0),
                  io.optString("bank", ""),
                  io.optString("cardBrand", ""),
                  io.optString("category", ""),
                  io.optBoolean("isCredit", false),
                  io.optBoolean("isPayment", false),
                  io.optInt("instCur", 0),
                  io.optInt("instTotal", 0));
          it.note = io.optString("note", it.note);
          if (!io.optString("instPlanKey").isEmpty()) it.instPlanKey = io.optString("instPlanKey");
          it.fingerprint = io.optString("fingerprint", "");
          Statements.MatchResult mr =
              new Statements.MatchResult(
                  it,
                  jo.optString("status", Statements.STATUS_NEW),
                  jo.optString("action", Statements.ACTION_ADD),
                  jo.optBoolean("selected", true));
          mr.reasonTh = jo.optString("reasonTh", "");
          mr.reasonEn = jo.optString("reasonEn", "");
          JSONObject mo = jo.optJSONObject("matched");
          if (mo != null) {
            mr.matched =
                new Statements.ExistingEntry(
                    mo.optString("id", ""),
                    mo.optString("groupId", ""),
                    mo.optString("groupName", ""),
                    mo.optString("date", ""),
                    mo.optLong("cents", 0),
                    mo.optString("description", ""),
                    mo.optString("bank", ""),
                    mo.optString("paymentMethod", ""),
                    mo.optString("note", ""));
          }
          DraftEntry de =
              new DraftEntry(
                  jo.optString("entryId", UUID.randomUUID().toString()),
                  mr,
                  jo.optString("reviewState", REVIEW_PENDING),
                  jo.optBoolean("checked", false));
          de.savedGroupName = jo.optString("savedGroupName", "");
          de.customSplit = jo.optString("customSplit", "");
          JSONArray spArr = jo.optJSONArray("splitMembers");
          if (spArr != null) {
            for (int j = 0; j < spArr.length(); j++) {
              String m = spArr.optString(j);
              if (!m.isEmpty()) de.splitMembers.add(m);
            }
          }
          ds.entries.add(de);
        }
      }
      return ds;
    } catch (Exception ignored) {
      return null;
    }
  }

  static List<DraftStatement> listDrafts(Context c) {
    SharedPreferences dp = draftPrefs(c);
    List<DraftStatement> out = new ArrayList<>();
    for (String id : draftOrder(dp)) {
      DraftStatement ds = getDraft(c, id);
      if (ds != null) out.add(ds);
    }
    return out;
  }

  static void deleteDraft(Context c, String id) {
    if (id == null || id.isEmpty()) return;
    SharedPreferences dp = draftPrefs(c);
    List<String> order = draftOrder(dp);
    order.remove(id);
    JSONArray ordArr = new JSONArray();
    for (String x : order) ordArr.put(x);
    dp.edit().remove("draft_" + id).putString("order", ordArr.toString()).commit();
  }

  static int totalPendingDraftItems(Context c) {
    int n = 0;
    for (DraftStatement ds : listDrafts(c)) n += ds.pendingCount();
    return n;
  }
}
