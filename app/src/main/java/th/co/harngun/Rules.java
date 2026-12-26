package th.co.harngun;

import java.math.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;

public class Rules {
  static final String[] banks = {
    "",
    "KBank",
    "SCB",
    "KTB",
    "BBL",
    "BAY",
    "ttb",
    "GSB",
    "BAAC",
    "UOB",
    "CIMB Thai",
    "KKP",
    "อื่น ๆ"
  };
  static final String[] methods = {
    "", "เงินสด", "โอนเงิน", "บัตรเครดิต", "บัตรเดบิต", "กระเป๋าเงินดิจิทัล", "อื่น ๆ"
  };
  static final String[] aliases = {
    "",
    "กสิกร(?:ไทย)?|kasikorn|kbank|k\\s*plus",
    "ไทยพาณิชย์|siam commercial|scb",
    "กรุงไทย|krungthai|krung thai|ktb",
    "ธนาคารกรุงเทพ|bangkok bank|bbl",
    "กรุงศรี|krungsri|bay",
    "ทหารไทยธนชาต|ทีทีบี|t[ ]*t[ ]*b",
    "ออมสิน|gsb|my[ ]*mo|government savings bank",
    "ธ[. ]*ก[. ]*[สศ]\\.?|baac|ธนาคารเพื่อการเกษตร",
    "ยูโอบี|uob",
    "ซีไอเอ็มบี|cimb",
    "เกียรตินาคิน|kiatnakin|kkp"
  };

  static String bank(String raw) {
    String text = raw.toLowerCase(Locale.ROOT);
    Matcher from =
        Pattern.compile("(?m)^\\s*(?:จาก|ผู้โอน|บัญชีต้นทาง|ธนาคารต้นทาง|from\\b|sender\\b)")
            .matcher(text);
    boolean marked = from.find();
    if (!marked
        && Pattern.compile("(?m)^\\s*(?:ผู้รับ|โอนไป|ปลายทาง|ธนาคารปลายทาง|recipient|to\\b)")
            .matcher(text)
            .lookingAt()) return "";
    String part = marked ? text.substring(from.end()) : text;
    part =
        part.split(
                "(?m)^\\s*(?:ไปยัง|ถึง|ผู้รับ|ปลายทาง|บัญชีปลายทาง|ธนาคารปลายทาง|โอนไป|to\\b|recipient\\b)|\\bto\\b|ผู้รับ|ไปยัง",
                2)[0];
    if (!marked) part = part.trim().split("\\n", 2)[0];
    else {
      String[] lines = part.trim().split("\\n", 4);
      part = String.join("\n", Arrays.copyOf(lines, Math.min(3, lines.length)));
    }
    Set<String> found = new HashSet<>();
    for (int i = 1; i < aliases.length; i++)
      if (Pattern.compile("(?<![a-z])(?:" + aliases[i] + ")(?![a-z])").matcher(part).find())
        found.add(banks[i]);
    return found.size() == 1 ? found.iterator().next() : "";
  }

  static String source(String original, boolean image) {
    return original.isEmpty() ? (image ? "Slip" : "App") : original;
  }

  static long cents(String s) {
    if (!s.matches("(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d{1,2})?"))
      throw new IllegalArgumentException();
    long n = new BigDecimal(s.replace(",", "")).movePointRight(2).longValueExact();
    if (n <= 0 || n >= 100000000000L) throw new IllegalArgumentException();
    return n;
  }

  static String amount(String t) {
    Matcher m =
        Pattern.compile("(?<![\\d.,])(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}(?!\\d)")
            .matcher(t.replaceAll("(?im)^.*(?:fee|ค่าธรรมเนียม|balance|คงเหลือ).*", ""));
    while (m.find())
      try {
        return BigDecimal.valueOf(cents(m.group()), 2).toPlainString();
      } catch (Exception ignored) {
      }
    return "";
  }

  private static final Pattern BANK_ALBUM =
      Pattern.compile(
          "(?i)^(?:"
              + "scb(?:[ _.-]*(?:easy|slips?|bank|payment|transfer))*"
              + "|k[ _.-]*plus(?:[ _.-]*(?:slips?|bank|kbank))*"
              + "|kbank(?:[ _.-]*(?:slips?|plus))*"
              + "|kasikorn(?:bank)?(?:[ _.-]*slips?)*"
              + "|make(?:[ _.-]*by[ _.-]*kbank)?(?:[ _.-]*slips?)*"
              + "|ttb(?:[ _.-]*(?:touch|slips?|bank))*"
              + "|tmb(?:[ _.-]*(?:touch|slips?|bank))*"
              + "|krungthai(?:[ _.-]*(?:next|slips?|bank))*"
              + "|ktb(?:[ _.-]*(?:next|netbank|slips?))*"
              + "|paotang|เป๋าตัง"
              + "|bangkok[ _.-]*bank(?:[ _.-]*slips?)*"
              + "|bualuang(?:[ _.-]*m)?(?:[ _.-]*slips?)*"
              + "|bbl(?:[ _.-]*(?:slips?|bank))*"
              + "|kma(?:[ _.-]*(?:krungsri|slips?|bank))*"
              + "|krungsri(?:[ _.-]*(?:kma|slips?|bank))*"
              + "|kept(?:[ _.-]*by[ _.-]*krungsri)?(?:[ _.-]*slips?)*"
              + "|mymo(?:[ _.-]*(?:by[ _.-]*gsb|gsb|slips?))*"
              + "|gsb(?:[ _.-]*(?:mymo|slips?|bank))*"
              + "|baac(?:[ _.-]*(?:mobile|slips?|bank))*|a[ _.-]*mobile"
              + "|uob(?:[ _.-]*(?:tmrw|mighty|slips?|bank))*|tmrw"
              + "|cimb(?:[ _.-]*(?:thai|slips?|bank))*"
              + "|kkp(?:[ _.-]*(?:mobile|slips?|bank))*|kiatnakin(?:[ _.-]*phatra)?"
              + "|dime!?(?:[ _.-]*slips?)*"
              + "|ghb(?:[ _.-]*(?:all(?:[ _.-]*gen)?|bank|slips?))*|ghbank"
              + "|lhb(?:[ _.-]*(?:you|bank|slips?))*|lh[ _.-]*bank"
              + "|tisco(?:[ _.-]*(?:my[ _.-]*wealth|slips?|bank))*"
              + "|true[ _.-]*money(?:[ _.-]*(?:wallet|slips?))*|true[ _.-]*wallet"
              + "|(?:e[ _.-]*)?slips?|สลิป(?:โอนเงิน)?"
              + ")$");

  static boolean scbAlbum(String album) {
    return bankAlbum(album, null);
  }

  static boolean bankAlbum(String album, String relativePath) {
    if (album != null && BANK_ALBUM.matcher(album.trim()).matches()) return true;
    if (relativePath != null && !relativePath.isEmpty()) {
      for (String seg : relativePath.split("[/\\\\]+")) {
        if (BANK_ALBUM.matcher(seg.trim()).matches()) return true;
      }
    }
    return false;
  }

  static boolean candidate(boolean trustedFolder, String amt, String bank, String text) {
    return trustedFolder
        || (!amt.isEmpty()
            && (!bank.isEmpty()
                || text.matches(
                    "(?is).*(โอน|ธนาคาร|รายการ|พร้อมเพย์|ชำระ|สลิป|บาท|บิล|ผู้รับ|ผู้โอน|เลขที่อ้างอิง|รหัสอ้างอิง|transfer|successful|bank|transaction|amount|promptpay|receipt|payment|paid|biller|thb|baht).*")));
  }

  static String date(String raw) {
    String t = raw.replaceAll("[\\u200B-\\u200D\\uFEFF]", "").replace('\u00a0', ' ');
    for (int i = 0; i < 10; i++) t = t.replace((char) ('๐' + i), (char) ('0' + i));
    Matcher english =
        Pattern.compile(
                "(?i)(?<!\\d)(\\d{1,2})["
                    + " .-]*(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)["
                    + " .-]*(\\d{4}|\\d{2})(?!\\d)")
            .matcher(t);
    StringBuffer normalized = new StringBuffer();
    while (english.find()) {
      int month =
          "janfebmaraprmayjunjulaugsepoctnovdec"
                      .indexOf(english.group(2).substring(0, 3).toLowerCase(Locale.ROOT))
                  / 3
              + 1;
      english.appendReplacement(
          normalized,
          english.group(1)
              + "/"
              + month
              + "/"
              + (english.group(3).length() == 2 ? "20" : "")
              + english.group(3));
    }
    t = english.appendTail(normalized).toString();
    String[] months = "มค กพ มีค เมย พค มิย กค สค กย ตค พย ธค".split(" ");
    String[] full =
        "มกราคม กุมภาพันธ์ มีนาคม เมษายน พฤษภาคม มิถุนายน กรกฎาคม สิงหาคม กันยายน ตุลาคม พฤศจิกายน ธันวาคม"
            .split(" ");
    for (int i = 0; i < 12; i++) {
      String abbr = months[i];
      String pattern =
          abbr.substring(0, abbr.length() - 1) + "[.\\s·]*" + abbr.substring(abbr.length() - 1);
      t =
          t.replaceAll(
              "(?<=\\d)\\s*(?:"
                  + full[i]
                  + "|"
                  + pattern
                  + ")[.\\s·]*(?:พ\\.?\\s*ศ\\.?\\s*)?(?=\\d)",
              "/" + (i + 1) + "/");
    }
    Matcher m =
        Pattern.compile(
                "(?<!\\d)(\\d{1,4})\\s*[-/]\\s*(\\d{1,2})\\s*[-/]\\s*(\\d{4}|\\d{2})(?!\\d)")
            .matcher(t);
    while (m.find())
      try {
        boolean iso = m.group(1).length() == 4;
        int year = Integer.parseInt(m.group(iso ? 1 : 3));
        if (year < 100) year += 2500;
        if (year > 2400) year -= 543;
        if (year >= 2000 && year <= 2100)
          return LocalDate.of(
                  year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(iso ? 3 : 1)))
              .toString();
      } catch (DateTimeException ignored) {
      }
    return "";
  }

  private static final Pattern STOP_LINE =
      Pattern.compile(
          "(?i)^\\s*(?:จำนวนเงิน|ยอดเงิน|ค่าธรรมเนียม|รหัสรายการ|เลขที่รายการ|รหัสอ้างอิง|หมายเลขอ้างอิง|บันทึกช่วยจำ|สแกนตรวจสอบ|amount\\b|fee\\b|ref(?:erence)?\\b|transaction\\b|memo\\b|note\\b|balance\\b|คงเหลือ)");

  private static final Pattern NOISE_LINE =
      Pattern.compile(
          "(?i)^\\s*(?:โอนเงินสำเร็จ|ชำระเงินสำเร็จ|จ่ายบิลสำเร็จ|รายการสำเร็จ|ทำรายการสำเร็จ|transfer\\s+successful|payment\\s+successful|completed|จาก|ต้นทาง|ผู้โอน|บัญชีต้นทาง|ธนาคารต้นทาง|from\\b|sender\\b|ถึง|ไปยัง|โอนไปยัง|โอนไป|ผู้รับ(?:เงิน)?|ปลายทาง|บัญชีปลายทาง|ธนาคารปลายทาง|เข้าบัญชี|ชำระให้|จ่ายบิล|ร้านค้า|ผู้ให้บริการ|to\\b|recipient\\b|payee\\b|receiver\\b|merchant\\b|biller\\b|pay\\s+to\\b|วันที่|เวลา|date\\b|time\\b)[:：\\s-]*$");

  private static final Pattern BANK_ONLY =
      Pattern.compile(
          "(?i)^\\s*(?:ธนาคาร)?\\s*(?:กสิกร(?:ไทย)?|kasikorn(?:bank)?|kbank|k\\s*plus|ไทยพาณิชย์|siam commercial(?:\\s+bank)?|scb(?:\\s+easy)?|กรุงไทย|krungthai|krung\\s+thai|ktb|กรุงเทพ|bangkok\\s+bank|bbl|กรุงศรี(?:อยุธยา)?|krungsri|bay|ทหารไทยธนชาต|ทีทีบี|t[ ]*t[ ]*b|ออมสิน|gsb|my[ ]*mo|government\\s+savings\\s+bank|ธ[. ]*ก[. ]*[สศ]\\.?|baac|ยูโอบี|uob|ซีไอเอ็มบี|cimb(?:\\s+thai)?|เกียรตินาคิน(?:ภัทร)?|kiatnakin(?:\\s+phatra)?|kkp|พร้อมเพย์|prompt\\s*pay|e-?wallet|กระเป๋าเงินอิเล็กทรอนิกส์)\\s*$");

  private static final Pattern RECIPIENT_LABEL =
      Pattern.compile(
          "(?i)^\\s*(?:ผู้รับ(?:เงิน)?|โอนไปยัง|โอนไป|ไปยัง|ถึง|ปลายทาง|บัญชีปลายทาง|เข้าบัญชี|ชำระให้|จ่ายบิล|ร้านค้า|ผู้ให้บริการ|recipient\\b|payee\\b|receiver\\b|merchant\\b|biller\\b|pay\\s+to\\b|to\\b)[ \\t:：-]*(.*)$");

  private static final Pattern MERCHANT_ID_LINE =
      Pattern.compile(
          "(?i)(?:biller\\s*id|merchant\\s*id|รหัสร้านค้า|รหัสผู้ให้บริการ|รหัสร้าน|พร้อมเพย์|prompt\\s*pay|เลขประจำตัวผู้เสียภาษี|tax\\s*id|ref(?:erence)?\\s*1|อ้างอิง\\s*1|รหัสลูกค้า)");

  private static final Pattern MASKED_ACCOUNT =
      Pattern.compile(
          "(?i)(?:[x*•●○·][\\s-]*){2,}[\\s0-9x*•●○·-]*\\d[\\s0-9x*•●○·-]*|\\b0\\d[\\d-]*[x*•●○·][x*•●○·\\d-]{4,}");

  private static String cleanLine(String s) {
    return s == null
        ? ""
        : s.replaceAll("[\\u200B-\\u200D\\uFEFF]", "")
            .replace('\u00a0', ' ')
            .replaceAll("^[\\s•·●○\\-:|]+|[\\s•·●○\\-:|]+$", "")
            .trim();
  }

  private static boolean usableName(String s) {
    if (s.length() < 2 || s.length() > 100) return false;
    if (!s.matches(".*\\p{L}.*")) return false;
    if (BANK_ONLY.matcher(s).matches()
        || NOISE_LINE.matcher(s).matches()
        || STOP_LINE.matcher(s).find()
        || MASKED_ACCOUNT.matcher(s).find()
        || MERCHANT_ID_LINE.matcher(s).find()) return false;
    if (!date(s).isEmpty() || !amount(s).isEmpty()) return false;
    return true;
  }

  private static String findNameAbove(String[] lines, int idx, int minIdx) {
    for (int j = idx - 1; j >= Math.max(minIdx, idx - 2); j--) {
      String c = cleanLine(lines[j]);
      if (usableName(c)) return c;
    }
    return "";
  }

  static String destination(String text) {
    // Handle P2P (two masked accounts), merchant QR / Biller ID / PromptPay, and labeled slips.
    String[] lines = text.split("\\n");
    int count = 0, firstIdx = -1, lastIdx = -1;
    String lastDigits = "", lastInlineName = "";
    for (int i = 0; i < lines.length; i++) {
      Matcher account = MASKED_ACCOUNT.matcher(lines[i]);
      if (!account.find()) continue;
      count++;
      if (firstIdx < 0) firstIdx = i;
      lastIdx = i;
      lastDigits = account.group().replaceAll("\\D", "");
      lastInlineName = cleanLine(lines[i].substring(0, account.start()));
    }
    if (count >= 2 && lastDigits.length() >= 3) {
      String name = usableName(lastInlineName) ? lastInlineName : findNameAbove(lines, lastIdx, firstIdx + 1);
      String bank = lastIdx + 1 < lines.length ? bank(lines[lastIdx + 1]) : "";
      if (bank.isEmpty() && lastIdx - 1 > firstIdx && BANK_ONLY.matcher(cleanLine(lines[lastIdx - 1])).matches())
        bank = bank(lines[lastIdx - 1]);
      if (!name.isEmpty())
        return name + " • " + (bank.isEmpty() ? "" : bank + " ") + lastDigits;
    }

    int startAfterSender = firstIdx >= 0 ? firstIdx + 1 : 0;
    if (firstIdx >= 0 && startAfterSender < lines.length && BANK_ONLY.matcher(cleanLine(lines[startAfterSender])).matches())
      startAfterSender++;

    // Explicit recipient label (prefer section after sender when sender account was found).
    for (int pass = 0; pass < (firstIdx >= 0 ? 2 : 1); pass++) {
      int from = pass == 0 ? startAfterSender : 0;
      for (int i = from; i < lines.length; i++) {
        String raw = lines[i].trim();
        if (MERCHANT_ID_LINE.matcher(raw).find()) continue;
        Matcher m = RECIPIENT_LABEL.matcher(raw);
        if (!m.matches()) continue;
        String inline = cleanLine(m.group(1));
        if (usableName(inline)) return inline;
        for (int j = i + 1; j <= Math.min(lines.length - 1, i + 3); j++) {
          String next = cleanLine(lines[j]);
          if (STOP_LINE.matcher(next).find()) break;
          if (usableName(next)) return next;
        }
      }
    }

    // Merchant QR / Biller ID / PromptPay after sender account.
    if (firstIdx >= 0) {
      for (int i = startAfterSender; i < lines.length; i++) {
        String c = cleanLine(lines[i]);
        if (STOP_LINE.matcher(c).find()) break;
        if (MERCHANT_ID_LINE.matcher(c).find()) {
          String name = findNameAbove(lines, i, startAfterSender);
          if (!name.isEmpty()) return name;
        }
      }
      // Structural fallback when banks use a downward arrow without a text label.
      for (int i = startAfterSender; i < lines.length; i++) {
        String c = cleanLine(lines[i]);
        if (STOP_LINE.matcher(c).find()) break;
        if (usableName(c)) return c;
      }
    }
    return "";
  }

  static String destinationKey(String value) {
    return value.toLowerCase(Locale.ROOT).replaceAll("[\\s\\u200B\\u00a0]+", "");
  }
}
