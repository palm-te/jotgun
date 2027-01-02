package th.co.harngun;

import th.co.harngun.Rules.Statements;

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
            + "is_slip (boolean: true ONLY if this image is an actual bank transfer slip, e-slip, or payment confirmation receipt; false for chat screenshots, shopping carts, account balance lists, expense tracker screenshots, or unrelated photos), "
            + "amount (string with 2 decimals like \"120.00\" or \"\"), "
            + "reference (transaction reference number only or empty string), time (24-hour HH:mm or empty string), "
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
        return sanitize(callRawJson(model, key, body, 25000), categories);
      } catch (Exception e) {
        lastErr = e;
        String msg = e.getMessage() == null ? "" : e.getMessage();
        // Don't retry other models on invalid API key (401/403).
        if (msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403")) throw e;
      }
    }
    throw lastErr != null ? lastErr : new IOException("API failed");
  }

  static JSONObject parseReceipt(Context c, Bitmap bmp, List<String> categories) throws Exception {
    String key = loadKey(c);
    if (key.isEmpty()) throw new IOException("No API key");
    Bitmap scaled = scaleDown(bmp, 1400);
    byte[] jpeg;
    try {
      ByteArrayOutputStream baos = new ByteArrayOutputStream();
      if (!scaled.compress(Bitmap.CompressFormat.JPEG, 84, baos)) throw new IOException();
      jpeg = baos.toByteArray();
    } finally {
      if (scaled != bmp) scaled.recycle();
    }
    String b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP);
    String bankList = String.join(", ", Arrays.copyOfRange(Rules.banks, 1, Rules.banks.length));
    String methodList = String.join(", ", Arrays.copyOfRange(Rules.methods, 1, Rules.methods.length));
    String catList = categories == null || categories.isEmpty() ? "" : String.join(", ", categories);
    String prompt =
        "Extract receipt details AND itemized line items from this Thai/English paper receipt or POS bill photo, and return ONLY a JSON object with keys:\n"
            + "- amount: grand total paid (ยอดสุทธิ / Grand Total / Net Total, NOT cash tendered or change) as 2-decimal string like \"1177.00\" or \"\"\n"
            + "- date: Gregorian YYYY-MM-DD (convert Buddhist Era years by subtracting 543) or \"\"\n"
            + "- merchant: clean restaurant/store name without branch address noise, or \"\"\n"
            + "- description: short expense title (usually the store/restaurant name), or \"\"\n"
            + "- payment_method: pick best match from ["
            + methodList
            + "] (VISA/Mastercard/JCB/Credit -> \"บัตรเครดิต\", Debit -> \"บัตรเดบิต\", Cash/เงินสด -> \"เงินสด\", PromptPay/QR/Transfer -> \"โอนเงิน\", TrueMoney/Rabbit/e-Wallet -> \"กระเป๋าเงินดิจิทัล\") or \"\"\n"
            + "- bank: issuing Thai bank if printed on a card slip, one of ["
            + bankList
            + "] or \"\"\n"
            + "- category: pick best match from ["
            + catList
            + "] or \"\"\n"
            + "- service_charge: service charge amount as 2-decimal string or \"\"\n"
            + "- vat: VAT / tax amount as 2-decimal string or \"\"\n"
            + "- is_installment: boolean (true ONLY if receipt explicitly states 0% or monthly installment plan ผ่อนชำระ)\n"
            + "- items: array of purchased line items (max 25), each {\"name\": string, \"amount\": \"120.00\"}. "
            + "Include quantity in name if > 1 (e.g. \"ชาเขียว x2\"). Exclude subtotal, discount summary, service charge, VAT, grand total, cash tendered, and change rows.";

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
        return sanitizeReceipt(callRawJson(model, key, body, 30000), categories);
      } catch (Exception e) {
        lastErr = e;
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403")) throw e;
      }
    }
    throw lastErr != null ? lastErr : new IOException("API failed");
  }

  static final class StatementResult {
    final String issuer;
    final List<Statements.Item> items;
    final Statements.StatementTotals totals;
    final Statements.ChecksumReport checksum;

    StatementResult(
        String issuer,
        List<Statements.Item> items,
        Statements.StatementTotals totals,
        Statements.ChecksumReport checksum) {
      this.issuer = issuer;
      this.items = items;
      this.totals = totals;
      this.checksum = checksum;
    }
  }

  private static long parseOptCents(JSONObject o, String key) {
    if (o == null || !o.has(key)) return 0;
    String raw = o.optString(key, "").replaceAll("[^0-9.,]", "").trim();
    if (raw.isEmpty()) return 0;
    try {
      return Math.abs(Rules.cents(raw));
    } catch (Exception ignored) {
      return 0;
    }
  }

  private static String fmtBahtPlain(long cents) {
    return BigDecimal.valueOf(cents, 2).toPlainString();
  }

  static StatementResult parseStatement(
      Context c,
      byte[] decryptedPdf,
      String extractedText,
      String structuredText,
      String fileName,
      List<String> categories)
      throws Exception {
    String key = loadKey(c);
    if (key.isEmpty()) throw new IOException("No API key");
    String catList = categories == null || categories.isEmpty() ? "" : String.join(", ", categories);
    String prompt =
        "Extract ALL transaction rows AND the statement summary totals from this Thai credit card e-Statement (KBank, KTC, ttb, Krungsri/First Choice, CardX/SCB, BBL, UOB, etc.) and return ONLY a JSON object with keys:\n"
            + "- issuer: string (\"KBank\", \"KTC\", \"ttb\", \"Krungsri\", \"CardX\", \"BBL\", \"UOB\", or bank name)\n"
            + "- previous_balance: positive decimal string of Previous Balance (ยอดเรียกเก็บรอบที่แล้ว / ยอดยกมา) or \"\"\n"
            + "- payments_credits: positive decimal string of Total Payments/Credits (ยอดชำระเงิน / ยอดชำระแล้ว) or \"\"\n"
            + "- new_charges_total: positive decimal string of Total New Charges / Spending this cycle (ยอดใช้จ่ายรอบนี้ / รายการใช้จ่ายใหม่) if explicitly printed, else \"\"\n"
            + "- statement_balance: positive decimal string of Total Statement Balance / Amount Due this cycle (สรุปยอดรอบนี้ / ยอดเรียกเก็บเดือนนี้ / ยอดเงินเรียกเก็บเดือนนี้และยอดค้างชำระ / ยอดรวมทั้งสิ้น / New Balance) or \"\"\n"
            + "- items: array of objects, each with:\n"
            + "  - date: Transaction Date (NOT posting date) in Gregorian YYYY-MM-DD (convert Buddhist Era years by subtracting 543)\n"
            + "  - description: clean merchant name or transaction description\n"
            + "  - raw_amount: exact THB amount text as printed in the statement including any minus sign, space, parentheses, or CR (e.g. \"- 550.00\", \"- 200.00\", \"550.00 CR\", \"(550.00)\", \"799.00\")\n"
            + "  - amount: positive THB decimal string with 2 decimals like \"165.00\"\n"
            + "  - is_credit: boolean — MUST be true if the printed amount has ANY minus sign (including spaced minus like \"- 200.00\" or \"- 550.00\" on KTC statements, trailing \"-\", or Unicode \"−\"), parentheses \"(550.00)\", \"CR\", or is a refund/cashback/reversal/payment\n"
            + "  - is_payment: boolean (true for credit card bill payment received / Payment-KTB / direct debit / auto pay)\n"
            + "  - installment_current: integer (e.g. 1 for 01/10 or 001/010, 8 for 008/010, 0 if not an installment)\n"
            + "  - installment_total: integer (e.g. 10 for 01/10 or 008/010, 0 if not an installment)\n"
            + "  - category: pick best match from ["
            + catList
            + "] or \"\"\n"
            + "Rules: Include every actual cardholder transaction row (including negative/CR conversions, refunds, and installment rows). "
            + "Exclude statement-level summary rows: previous balance (ยอดเรียกเก็บรอบที่แล้ว), total balance (สรุปยอดรอบนี้, ยอดรวมทั้งสิ้น), per-card sub-totals on BBL statements (SUB TOTAL / TOTAL FOR CARD / รวมยอดบัตร), unbilled/outstanding installment summary tables at the end of UOB statements (Installment Summary / สรุปยอดผ่อนชำระคงเหลือ), statement total due (ยอดเงินเรียกเก็บเดือนนี้และยอดค้างชำระ), section total headers (สินเชื่อผ่อนชำระ), credit limit, reward points, and headers. "
            + "For foreign currency rows (e.g. CardX/SCB/UOB showing 'USD 12.99' and '448.50'), ALWAYS extract the THB billed amount (rightmost column), NEVER the foreign currency amount. "
            + "CRITICAL FOR INSTALLMENT TABLES (e.g. Krungsri First Choice สินเชื่อบุคคล / Personal Loan / สินเชื่อผ่อนชำระ): "
            + "When an installment table shows multiple amount columns such as 'เงินต้นคงค้าง / Remaining Principal', 'สินเชื่อคงค้าง / Outstanding Balance', 'งวดที่เรียกเก็บ / Installment Billed' (e.g. 008/010), and rightmost 'ยอดขั้นต่ำที่ต้องชำระ / Minimum Amount Due' (also noted as '(ค่างวด X.XX )' under the description), "
            + "you MUST extract ONLY the monthly installment due for THIS billing cycle (the rightmost 'ยอดขั้นต่ำที่ต้องชำระ' / 'ค่างวด' amount, e.g. 2,328.50, 711.70, 2,626.13) — NEVER extract 'เงินต้นคงค้าง / Remaining Principal' or 'สินเชื่อคงค้าง / Outstanding Balance' (e.g. 6,985.50, 26,261.30)! "
            + "Do NOT emit a separate item for a wrapped '(ค่างวด X.XX )' line at the top of the next page. For rows that only list an approval date (อนุมัติวันที่), use the statement date (วันสรุปยอด) as `date` so the monthly installment is recorded in this billing cycle, and include the approval date in `description` if the merchant name is generic like 'Other goods' or 'ALL__'. "
            + "CRITICAL: Thai credit card statements contain a mandatory 'Example of Interest Calculation' / 'ตัวอย่างการคำนวณดอกเบี้ย' / 'ตัวอย่างใบแจ้งยอด' / 'Methods of Payment' section or page with fake sample rows (such as CASH ADVANCE - ATM 4,000.00, RIVERSIDE HOTEL 5,000.00, INTEREST CHARGE). NEVER extract ANY rows from interest calculation examples, sample statements, or payment instruction sections.";

    String tableRef = "";
    if (structuredText != null && structuredText.contains("|")) {
      tableRef =
          structuredText.length() > 16000 ? structuredText.substring(0, 16000) : structuredText;
    }

    JSONArray parts = buildStatementParts(prompt, decryptedPdf, extractedText, tableRef);
    JSONObject body =
        new JSONObject()
            .put("contents", new JSONArray().put(new JSONObject().put("parts", parts)))
            .put(
                "generationConfig",
                new JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0));

    Exception lastErr = null;
    for (String model : MODELS) {
      try {
        JSONObject raw = callRawJson(model, key, body, 60000);
        StatementResult pass1 =
            sanitizeStatement(raw, extractedText, structuredText, fileName, categories);

        // Self-Correction Gate: if checksum detects a meaningful discrepancy (≥ ฿1), ask Gemini
        // once to audit its own extraction against the statement summary total.
        if (pass1.checksum.isMismatch() && Math.abs(pass1.checksum.diffCents) >= 100) {
          try {
            StatementResult pass2 =
                runSelfCorrectionPass(
                    model,
                    key,
                    prompt,
                    decryptedPdf,
                    extractedText,
                    structuredText,
                    tableRef,
                    fileName,
                    categories,
                    pass1);
            if (pass2 != null
                && !pass2.items.isEmpty()
                && Math.abs(pass2.checksum.diffCents) < Math.abs(pass1.checksum.diffCents)) {
              pass2.checksum.selfCorrected = true;
              return pass2;
            }
          } catch (Exception ignored) {
          }
        }
        return pass1;
      } catch (Exception e) {
        lastErr = e;
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.startsWith("HTTP 401") || msg.startsWith("HTTP 403")) throw e;
      }
    }
    throw lastErr != null ? lastErr : new IOException("API failed");
  }

  private static JSONArray buildStatementParts(
      String prompt, byte[] decryptedPdf, String extractedText, String tableRef) throws Exception {
    JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
    if (decryptedPdf != null && decryptedPdf.length > 0) {
      parts.put(
          new JSONObject()
              .put(
                  "inlineData",
                  new JSONObject()
                      .put("mimeType", "application/pdf")
                      .put("data", Base64.encodeToString(decryptedPdf, Base64.NO_WRAP))));
      if (tableRef != null && !tableRef.isEmpty()) {
        parts.put(
            new JSONObject()
                .put(
                    "text",
                    "Coordinate-extracted column table reference (columns separated by ' | '):\n"
                        + tableRef));
      }
    } else if (tableRef != null && !tableRef.isEmpty()) {
      parts.put(
          new JSONObject()
              .put(
                  "text",
                  "Coordinate-extracted statement table (columns separated by ' | '):\n"
                      + tableRef));
    } else if (extractedText != null && !extractedText.trim().isEmpty()) {
      String trimmed =
          extractedText.length() > 35000 ? extractedText.substring(0, 35000) : extractedText;
      parts.put(new JSONObject().put("text", "Statement text:\n" + trimmed));
    } else {
      throw new IOException("Empty PDF content");
    }
    return parts;
  }

  private static StatementResult runSelfCorrectionPass(
      String model,
      String key,
      String basePrompt,
      byte[] decryptedPdf,
      String extractedText,
      String structuredText,
      String tableRef,
      String fileName,
      List<String> categories,
      StatementResult pass1)
      throws Exception {
    StringBuilder prevSummary = new StringBuilder();
    for (Statements.Item it : pass1.items) {
      prevSummary
          .append("- ")
          .append(it.date)
          .append(" | ")
          .append(it.description)
          .append(" | ")
          .append(it.isCredit ? "-" : "")
          .append(fmtBahtPlain(it.cents))
          .append(it.isPayment ? " [PAYMENT]" : "")
          .append(it.instTotal >= 2 ? " [INST " + it.instCur + "/" + it.instTotal + "]" : "")
          .append('\n');
    }
    String diffSign = pass1.checksum.diffCents >= 0 ? "+" : "-";
    String auditPrompt =
        basePrompt
            + "\n\nCHECKSUM AUDIT — SELF-CORRECTION REQUIRED:\n"
            + "Your previous extraction summed to THB "
            + fmtBahtPlain(pass1.checksum.actualCents)
            + ", but the statement summary ("
            + pass1.checksum.labelEn
            + ") is THB "
            + fmtBahtPlain(pass1.checksum.expectedCents)
            + " (difference: "
            + diffSign
            + "THB "
            + fmtBahtPlain(Math.abs(pass1.checksum.diffCents))
            + ").\n"
            + "Carefully audit the PDF and column table to fix this exact discrepancy:\n"
            + "1. If difference is POSITIVE (over-extracted): check for duplicate sub-totals (BBL), trailing unbilled installment summaries (UOB), Remaining Principal extracted instead of Monthly Installment Due (First Choice), missed credit/refund minus/CR sign, or interest-example rows.\n"
            + "2. If difference is NEGATIVE (under-extracted): check every page for any missed transaction row, page-break row, fee/interest charge, or wrong column (e.g. FX amount instead of THB amount).\n"
            + "3. Also verify that previous_balance, payments_credits, new_charges_total, and statement_balance match the statement summary box accurately.\n"
            + "Previous extracted items:\n"
            + prevSummary
            + "Return the COMPLETE corrected JSON object.";

    JSONArray parts = buildStatementParts(auditPrompt, decryptedPdf, extractedText, tableRef);
    JSONObject body =
        new JSONObject()
            .put("contents", new JSONArray().put(new JSONObject().put("parts", parts)))
            .put(
                "generationConfig",
                new JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0));
    JSONObject raw2 = callRawJson(model, key, body, 60000);
    return sanitizeStatement(raw2, extractedText, structuredText, fileName, categories);
  }

  private static StatementResult sanitizeStatement(
      JSONObject raw,
      String extractedText,
      String structuredText,
      String fileName,
      List<String> categories) {
    String issuer = raw.optString("issuer", "").trim();
    if (issuer.isEmpty()) issuer = Statements.detectCardIssuer(extractedText, fileName);
    String bank = Statements.issuerToBank(issuer);
    // Cross-check against deterministic coordinate/text parse so spaced minus signs (e.g. KTC "- 550.00")
    // and Krungsri First Choice remaining-principal vs monthly-installment amounts are NEVER misread.
    int curYear = LocalDate.now().getYear();
    List<Statements.Item> offlineRef =
        (extractedText != null && !extractedText.isEmpty())
                || (structuredText != null && !structuredText.isEmpty())
            ? Statements.parseOfflineCombined(extractedText, structuredText, fileName, curYear)
            : Collections.emptyList();
    boolean[] offlineUsed = new boolean[offlineRef.size()];
    List<Statements.LoanInstallmentRef> loanRefs =
        (extractedText != null && !extractedText.isEmpty())
                || (structuredText != null && !structuredText.isEmpty())
            ? Statements.extractLoanInstallmentRows(extractedText, structuredText, curYear)
            : Collections.emptyList();
    boolean[] loanUsed = new boolean[loanRefs.size()];

    Statements.StatementTotals aiTotals = new Statements.StatementTotals();
    aiTotals.previousBalanceCents = parseOptCents(raw, "previous_balance");
    aiTotals.paymentsCreditsCents = parseOptCents(raw, "payments_credits");
    aiTotals.newChargesCents = parseOptCents(raw, "new_charges_total");
    aiTotals.statementBalanceCents = parseOptCents(raw, "statement_balance");
    Statements.StatementTotals offlineTotals =
        Statements.extractStatementTotals(extractedText, structuredText);
    Statements.StatementTotals mergedTotals =
        Statements.StatementTotals.merge(aiTotals, offlineTotals);

    List<Statements.Item> items = new ArrayList<>();
    JSONArray arr = raw.optJSONArray("items");
    if (arr != null) {
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.optJSONObject(i);
        if (o == null) continue;
        String rawPrinted = o.optString("raw_amount", "");
        String origAmt = o.optString("amount", "");
        boolean neg =
            Statements.looksNegativeRawAmount(rawPrinted)
                || Statements.looksNegativeRawAmount(origAmt);
        String rawAmt = origAmt.replaceAll("[^0-9.,]", "").trim();
        long cents = 0;
        if (!rawAmt.isEmpty()) {
          try {
            cents = Rules.cents(rawAmt);
          } catch (Exception ignored) {
          }
        }
        if (cents <= 0) continue;
        String date = "";
        String rawDate = o.optString("date", "").trim();
        if (!rawDate.isEmpty()) {
          try {
            LocalDate d = LocalDate.parse(rawDate);
            if (d.getYear() >= 2000 && d.getYear() <= 2100) date = d.toString();
          } catch (Exception ignored) {
            date = Rules.date(rawDate);
          }
        }
        if (date.isEmpty()) date = LocalDate.now().toString();
        String desc = o.optString("description", "").trim();
        if (desc.isEmpty()
            || Statements.isSummaryNoise(desc)
            || desc.matches("^\\(?\\s*ค่างวด\\s*[\\d,.]+\\s*\\)?$")) continue;
        if (desc.length() > 160) desc = desc.substring(0, 160).trim();
        String cat = "";
        String rawCat = o.optString("category", "").trim();
        if (categories != null && !rawCat.isEmpty()) {
          for (String cName : categories) {
            if (cName.equalsIgnoreCase(rawCat)) {
              cat = cName;
              break;
            }
          }
        }
        boolean isCredit = o.optBoolean("is_credit", false) || neg;
        boolean isPayment = o.optBoolean("is_payment", false) || Statements.isPaymentLine(desc);
        int instCur = o.optInt("installment_current", 0);
        int instTotal = o.optInt("installment_total", 0);
        if (instCur < 0 || instTotal < 2 || instCur > instTotal || instTotal > 60) {
          instCur = 0;
          instTotal = 0;
        }
        if (instCur == 0) {
          int[] parsedInst = Statements.parseInstallment(desc);
          if (parsedInst != null) {
            instCur = parsedInst[0];
            instTotal = parsedInst[1];
          }
        }
        // Deterministic guard #1: if description explicitly contains "(ค่างวด X.XX )", use that monthly due amount!
        long khaaDue = Statements.parseInstallmentDueFromText(desc);
        if (khaaDue > 0 && khaaDue != cents) {
          cents = khaaDue;
        }
        // Deterministic guard #2: if AI accidentally grabbed Remaining Principal instead of Monthly Installment Due
        // on a Personal Loan / Krungsri First Choice table, override with the exact monthly due from PDF text!
        Statements.LoanInstallmentRef loanMatch =
            Statements.matchLoanInstallmentRef(
                cents, desc, date, instCur, instTotal, loanRefs, loanUsed);
        if (loanMatch != null) {
          cents = loanMatch.dueCents;
          if (instCur == 0) {
            instCur = loanMatch.instCur;
            instTotal = loanMatch.instTotal;
          }
          if (!loanMatch.billingDate.isEmpty() && date.equals(loanMatch.approvalDate)) {
            date = loanMatch.billingDate;
          }
        }
        // Deterministic PDF-text cross-verification for credit/payment sign!
        for (int j = 0; j < offlineRef.size(); j++) {
          if (offlineUsed[j]) continue;
          Statements.Item ref = offlineRef.get(j);
          if (ref.cents == cents && ref.date.equals(date)) {
            if (ref.isCredit) isCredit = true;
            if (ref.isPayment) isPayment = true;
            offlineUsed[j] = true;
            break;
          }
        }
        items.add(
            new Statements.Item(
                date, desc, cents, bank, issuer, cat, isCredit, isPayment, instCur, instTotal));
      }
    }
    Statements.ChecksumReport checksum = Statements.verifyChecksum(items, mergedTotals);
    return new StatementResult(issuer, items, mergedTotals, checksum);
  }

  private static JSONObject callRawJson(
      String model, String key, JSONObject body, int readTimeoutMs) throws Exception {
    HttpURLConnection conn =
        (HttpURLConnection) new URL(BASE + model + ":generateContent").openConnection();
    conn.setConnectTimeout(15000);
    conn.setReadTimeout(readTimeoutMs);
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
      return new JSONObject(text);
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
        .put("is_slip", raw.optBoolean("is_slip", true)).put("time", Rules.timeOf(raw.optString("time"))).put("reference",Rules.reference("Transaction ID: "+raw.optString("reference")))
        .put("amount", amount)
        .put("date", date)
        .put("bank", bank)
        .put("destination", dest)
        .put("description", desc)
        .put("category", cat)
        .put("ai", true);
  }

  private static JSONObject sanitizeReceipt(JSONObject raw, List<String> categories)
      throws Exception {
    JSONObject base = sanitize(raw, categories);
    String merchant = raw.optString("merchant", "").trim();
    if (merchant.length() > 120) merchant = merchant.substring(0, 120).trim();
    if (!merchant.isEmpty()) {
      if (base.optString("destination").isEmpty()) base.put("destination", merchant);
      if (base.optString("description").isEmpty()) base.put("description", merchant);
    } else if (!base.optString("description").isEmpty()
        && base.optString("destination").isEmpty()) {
      base.put("destination", base.optString("description"));
    }

    String method = "";
    String rawMethod = raw.optString("payment_method", "").trim();
    for (String m : Rules.methods) {
      if (!m.isEmpty() && m.equalsIgnoreCase(rawMethod)) {
        method = m;
        break;
      }
    }
    if (method.isEmpty() && !rawMethod.isEmpty()) {
      String lo = rawMethod.toLowerCase(Locale.US);
      if (lo.contains("credit") || lo.contains("visa") || lo.contains("master") || lo.contains("jcb"))
        method = "บัตรเครดิต";
      else if (lo.contains("debit")) method = "บัตรเดบิต";
      else if (lo.contains("cash") || lo.contains("เงินสด")) method = "เงินสด";
      else if (lo.contains("transfer") || lo.contains("promptpay") || lo.contains("qr") || lo.contains("โอน"))
        method = "โอนเงิน";
      else if (lo.contains("wallet") || lo.contains("truemoney") || lo.contains("rabbit"))
        method = "กระเป๋าเงินดิจิทัล";
    }
    base.put("payment_method", method);

    long scCents = parseOptCents(raw, "service_charge");
    long vatCents = parseOptCents(raw, "vat");
    base.put("service_charge", scCents > 0 ? fmtBahtPlain(scCents) : "");
    base.put("vat", vatCents > 0 ? fmtBahtPlain(vatCents) : "");
    base.put("is_installment", raw.optBoolean("is_installment", false));
    base.put("receipt", true);

    JSONArray cleanItems = new JSONArray();
    JSONArray rawItems = raw.optJSONArray("items");
    if (rawItems != null) {
      int cap = Math.min(rawItems.length(), 25);
      for (int i = 0; i < cap; i++) {
        JSONObject it = rawItems.optJSONObject(i);
        if (it == null) continue;
        String nm = it.optString("name", "").trim();
        if (nm.isEmpty()) continue;
        if (nm.length() > 80) nm = nm.substring(0, 80).trim();
        long ic = parseOptCents(it, "amount");
        if (ic <= 0) continue;
        cleanItems.put(
            new JSONObject()
                .put("name", nm)
                .put("amount", fmtBahtPlain(ic))
                .put("cents", ic));
      }
    }
    base.put("items", cleanItems);
    return base;
  }
}
