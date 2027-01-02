package th.co.harngun;

import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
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

  private static final Pattern NON_SLIP_SCREENSHOT =
      Pattern.compile(
          "(?is)(จดกัน|jotgun|ยอดรอเคลียร์|สแกนอัตโนมัติ|จัดการกลุ่ม|รายการประจำ"
              + "|เพิ่มลงรถเข็น|ตะกร้าสินค้า|เก็บโค้ด|จัดส่งฟรี|ยอดขายแล้ว|add\\s+to\\s+cart|buy\\s+now)");

  private static final Pattern STRONG_SLIP_MARKER =
      Pattern.compile(
          "(?is)(โอนเงินสำเร็จ|ทำรายการสำเร็จ|ชำระเงินสำเร็จ|จ่ายบิลสำเร็จ|ชำระบิลสำเร็จ"
              + "|รหัสอ้างอิง|เลขที่อ้างอิง|เลขที่รายการ|รหัสธุรกรรม|เลขที่ธุรกรรม"
              + "|ผู้โอน|ผู้รับเงิน|บัญชีผู้รับ|พร้อมเพย์|สลิปโอนเงิน|ค่าธรรมเนียม"
              + "|transfer\\s+successful|payment\\s+successful|transaction\\s+successful"
              + "|successful\\s+transfer|promptpay|biller\\s*id|e-?slip"
              + "|ref(?:erence)?\\s*(?:no|id|code|\\.|#|:))");

  private static final Pattern TRANSFER_WORD =
      Pattern.compile(
          "(?is)(โอนเงิน|ชำระเงิน|จ่ายบิล|ชำระบิล|transfer|payment|paid|receipt|successful)");

  private static final Pattern SLIP_MASKED_ACCOUNT =
      Pattern.compile(
          "(?i)(?:x{2,}[-\\s]?x[-\\s]?x?\\d|x{3,}[-\\s]?\\d{2,}|\\*{3,}[-\\s]?\\d{2,})");

  private static final Pattern TIME_STAMP = Pattern.compile("(?<!\\d)\\d{1,2}:\\d{2}(?!\\d)");

  static String reference(String text) {
    Matcher m =
        Pattern.compile(
                "(?i)(?:reference\\s*(?:no\\.?|number)|transaction\\s*id|รหัสอ้างอิง|เลขที่รายการ|เลขที่อ้างอิง)[:"
                    + " .#-]*([a-z0-9-]{8,64})")
            .matcher(text);
    return m.find() ? m.group(1).toUpperCase(Locale.ROOT) : "";
  }

  static String timeOf(String text) {
    Matcher m =
        Pattern.compile("(?i)(?<!\\d)([01]?\\d|2[0-3]):([0-5]\\d)(?::[0-5]\\d)?(?!\\d)\\s*(AM|PM)?")
            .matcher(text);
    if (!m.find()) return "";
    int h = Integer.parseInt(m.group(1));
    if (m.group(3) != null) h = h % 12 + ("PM".equalsIgnoreCase(m.group(3)) ? 12 : 0);
    return String.format(Locale.US, "%02d:%s", h, m.group(2));
  }

  private static String fingerprint(String value) {
    if (value.isEmpty()) return "0";
    try {
      byte[] digest =
          java.security.MessageDigest.getInstance("SHA-256")
              .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder();
      for (int i = 0; i < 10; i++)
        hex.append(Integer.toHexString((digest[i] & 255) + 256).substring(1));
      return hex.toString();
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  // The three tokens fit in the existing 100-character Sheet id. No raw reference is shared.
  static String slipId(
      String photo,
      String bank,
      String reference,
      String day,
      String time,
      String amount,
      String destination) {
    String ref = reference.trim().toUpperCase(Locale.ROOT);
    String dest = destinationKey(destination);
    String detail =
        time.isEmpty() || dest.isEmpty() || bank.isEmpty()
            ? ""
            : bank + "|" + day + "|" + time + "|" + amount + "|" + dest;
    return "sl_"
        + fingerprint(photo)
        + "_"
        + fingerprint(ref.length() < 8 ? "" : bank + "|" + ref)
        + "_"
        + fingerprint(detail);
  }

  static boolean sameSlip(String a, String b) {
    if (!a.startsWith("sl_") || !b.startsWith("sl_")) return false;
    String[] x = a.split("_"), y = b.split("_");
    if (x.length < 4 || y.length < 4) return false;
    for (int i = 1; i <= 3; i++) if (!x[i].equals("0") && x[i].equals(y[i])) return true;
    return false;
  }

  static boolean candidate(boolean trustedFolder, String amt, String bank, String text) {
    if (trustedFolder) return true;
    if (amt == null || amt.isEmpty() || text == null || text.isEmpty()) return false;
    if (NON_SLIP_SCREENSHOT.matcher(text).find()) return false;
    if (STRONG_SLIP_MARKER.matcher(text).find()) return true;
    boolean hasBank = bank != null && !bank.isEmpty();
    boolean hasTransfer = TRANSFER_WORD.matcher(text).find();
    boolean hasMasked = SLIP_MASKED_ACCOUNT.matcher(text).find();
    boolean hasDateOrTime = !date(text).isEmpty() || TIME_STAMP.matcher(text).find();
    if (hasBank && (hasTransfer || hasMasked) && hasDateOrTime) return true;
    return hasTransfer && hasMasked && hasDateOrTime;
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
          "(?i)^\\s*(?:ธนาคาร)?\\s*(?:กสิกร(?:ไทย)?|kasikorn(?:bank)?|kbank|k\\s*plus|ไทยพาณิชย์|siam"
              + " commercial(?:\\s+bank)?|scb(?:\\s+easy)?|กรุงไทย|krungthai|krung\\s+thai|ktb|กรุงเทพ|bangkok\\s+bank|bbl|กรุงศรี(?:อยุธยา)?|krungsri|bay|ทหารไทยธนชาต|ทีทีบี|t["
              + " ]*t[ ]*b|ออมสิน|gsb|my[ ]*mo|government\\s+savings\\s+bank|ธ[. ]*ก[."
              + " ]*[สศ]\\.?|baac|ยูโอบี|uob|ซีไอเอ็มบี|cimb(?:\\s+thai)?|เกียรตินาคิน(?:ภัทร)?|kiatnakin(?:\\s+phatra)?|kkp|พร้อมเพย์|prompt\\s*pay|e-?wallet|กระเป๋าเงินอิเล็กทรอนิกส์)\\s*$");

  private static final Pattern RECIPIENT_LABEL =
      Pattern.compile(
          "(?i)^\\s*(?:ผู้รับ(?:เงิน)?|โอนไปยัง|โอนไป|ไปยัง|ถึง|ปลายทาง|บัญชีปลายทาง|เข้าบัญชี|ชำระให้|จ่ายบิล|ร้านค้า|ผู้ให้บริการ|recipient\\b|payee\\b|receiver\\b|merchant\\b|biller\\b|pay\\s+to\\b|to\\b)["
              + " \\t:：-]*(.*)$");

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

  private static final Pattern CARD_BILL_PAY =
      Pattern.compile(
          "(?:บัตรเครดิต|ชำระค่าบัตร|จ่ายบิลบัตร|credit\\s*card|k-?credit|ktc\\s*(?:credit|card|flexi)?|krungsri\\s*(?:card|credit|first\\s*choice)|ttb\\s*credit|cardx|central\\s*the\\s*1|lotus'?s\\s*money)",
          Pattern.CASE_INSENSITIVE);

  static boolean isCreditCardBillPayment(String destination, String description) {
    String combined =
        ((destination == null ? "" : destination) + " " + (description == null ? "" : description))
            .trim();
    return !combined.isEmpty() && CARD_BILL_PAY.matcher(combined).find();
  }

  public static class Statements {

  static final String STATUS_NEW = "NEW";
  static final String STATUS_DUPLICATE = "DUPLICATE";
  static final String STATUS_NEAR_DUPLICATE = "NEAR_DUPLICATE";
  static final String STATUS_INST_FULL_FOUND = "INST_FULL_FOUND";
  static final String STATUS_INST_PLAN_SKIPPED = "INST_PLAN_SKIPPED";
  static final String STATUS_PAYMENT_OR_CREDIT = "PAYMENT_OR_CREDIT";
  static final String STATUS_CANCELLED_CONVERT = "CANCELLED_CONVERT";

  static final String ACTION_ADD = "ADD";
  static final String ACTION_SKIP = "SKIP";
  static final String ACTION_UPDATE_AMOUNT = "UPDATE_AMOUNT";
  static final String ACTION_VOID_FULL_AND_ADD = "VOID_FULL_AND_ADD";
  static final String ACTION_MARK_FULL_SKIP = "MARK_FULL_SKIP";

  static final class Item {
    String date = "";
    String description = "";
    String amount = "";
    long cents = 0;
    String bank = "";
    String cardBrand = "";
    String category = "";
    String note = "";
    boolean isCredit = false;
    boolean isPayment = false;
    int instCur = 0;
    int instTotal = 0;
    String instPlanKey = "";
    String fingerprint = "";

    Item() {}

    Item(
        String date,
        String description,
        long cents,
        String bank,
        String cardBrand,
        String category,
        boolean isCredit,
        boolean isPayment,
        int instCur,
        int instTotal) {
      this.date = date == null ? "" : date.trim();
      this.description = description == null ? "" : description.trim();
      this.cents = Math.abs(cents);
      this.amount = BigDecimal.valueOf(this.cents, 2).toPlainString();
      this.bank = bank == null ? "" : bank.trim();
      this.cardBrand = cardBrand == null ? "" : cardBrand.trim();
      this.category = category == null ? "" : category.trim();
      this.isCredit = isCredit;
      this.isPayment = isPayment;
      this.instCur = instCur;
      this.instTotal = instTotal;
      finalizeDerived();
    }

    void finalizeDerived() {
      if (instTotal <= 0 && !description.isEmpty()) {
        int[] parsed = parseInstallment(description);
        if (parsed != null) {
          instCur = parsed[0];
          instTotal = parsed[1];
        }
      }
      if (!isPayment && isPaymentLine(description)) isPayment = true;
      if (bank.isEmpty() && !cardBrand.isEmpty()) bank = issuerToBank(cardBrand);
      StringBuilder n = new StringBuilder();
      if ("KTC".equalsIgnoreCase(cardBrand)) n.append("KTC");
      if (instCur > 0 && instTotal >= 2) {
        if (n.length() > 0) n.append(" • ");
        n.append("ผ่อน ").append(instCur).append("/").append(instTotal);
      }
      if (note.isEmpty() && n.length() > 0) note = n.toString();
      if (instTotal >= 2) {
        instPlanKey = buildInstPlanKey(bank, cardBrand, description, cents, instTotal);
      }
    }
  }

  static final class ExistingEntry {
    final String id;
    final String groupId;
    final String groupName;
    final String date;
    final long cents;
    final String description;
    final String bank;
    final String paymentMethod;
    final String note;

    ExistingEntry(
        String id,
        String groupId,
        String groupName,
        String date,
        long cents,
        String description,
        String bank,
        String paymentMethod,
        String note) {
      this.id = id == null ? "" : id;
      this.groupId = groupId == null ? "" : groupId;
      this.groupName = groupName == null ? "" : groupName;
      this.date = date == null ? "" : date;
      this.cents = Math.abs(cents);
      this.description = description == null ? "" : description;
      this.bank = bank == null ? "" : bank;
      this.paymentMethod = paymentMethod == null ? "" : paymentMethod;
      this.note = note == null ? "" : note;
    }
  }

  static final class MatchResult {
    final Item item;
    String status;
    String action;
    boolean selected;
    ExistingEntry matched;
    String reasonTh = "";
    String reasonEn = "";

    MatchResult(Item item, String status, String action, boolean selected) {
      this.item = item;
      this.status = status;
      this.action = action;
      this.selected = selected;
    }
  }

  static final class StatementTotals {
    long previousBalanceCents;
    long paymentsCreditsCents;
    long newChargesCents;
    long statementBalanceCents;

    boolean hasAnyTarget() {
      return newChargesCents > 0 || statementBalanceCents > 0;
    }

    static StatementTotals merge(StatementTotals primary, StatementTotals fallback) {
      StatementTotals out = new StatementTotals();
      if (primary != null) {
        out.previousBalanceCents = primary.previousBalanceCents;
        out.paymentsCreditsCents = primary.paymentsCreditsCents;
        out.newChargesCents = primary.newChargesCents;
        out.statementBalanceCents = primary.statementBalanceCents;
      }
      if (fallback != null) {
        if (out.previousBalanceCents <= 0) out.previousBalanceCents = fallback.previousBalanceCents;
        if (out.paymentsCreditsCents <= 0) out.paymentsCreditsCents = fallback.paymentsCreditsCents;
        if (out.newChargesCents <= 0) out.newChargesCents = fallback.newChargesCents;
        if (out.statementBalanceCents <= 0)
          out.statementBalanceCents = fallback.statementBalanceCents;
      }
      return out;
    }
  }

  static final class ChecksumReport {
    static final String STATUS_MATCHED = "MATCHED";
    static final String STATUS_MISMATCH = "MISMATCH";
    static final String STATUS_UNAVAILABLE = "UNAVAILABLE";

    final String status;
    final long expectedCents;
    final long actualCents;
    final long diffCents;
    final String labelTh;
    final String labelEn;
    boolean selfCorrected;

    ChecksumReport(
        String status,
        long expectedCents,
        long actualCents,
        long diffCents,
        String labelTh,
        String labelEn) {
      this.status = status;
      this.expectedCents = expectedCents;
      this.actualCents = actualCents;
      this.diffCents = diffCents;
      this.labelTh = labelTh == null ? "" : labelTh;
      this.labelEn = labelEn == null ? "" : labelEn;
    }

    boolean isMatched() {
      return STATUS_MATCHED.equals(status);
    }

    boolean isMismatch() {
      return STATUS_MISMATCH.equals(status);
    }

    boolean isAvailable() {
      return !STATUS_UNAVAILABLE.equals(status);
    }
  }

  static final class ReconcileSummary {
    final List<MatchResult> results = new ArrayList<>();
    int cancelledConvertCount = 0;
    StatementTotals statementTotals;
    ChecksumReport checksum;
  }

    private static final Pattern INTEREST_EXAMPLE_MARKER =
        Pattern.compile(
            "(?:ตัวอย่างการคำนวณดอกเบี้ย|ตัวอย่างใบแจ้งยอด|วิธีคำนวณดอกเบี้ย|วิธีการชำระเงินและตัวอย่าง|example\\s+of\\s+interest\\s+calculation|interest\\s+calculation\\s+example|methods\\s+of\\s+payment\\s+and\\s+example|sample\\s+(?:credit\\s+card\\s+)?statement)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TRAILING_SUMMARY_SECTION =
        Pattern.compile(
            "(?:^|\\|)\\s*(?:installment\\s+(?:plan\\s+)?summary|unbilled\\s+installment|outstanding\\s+installment|สรุปยอดผ่อนชำระคงเหลือ|รายละเอียดการผ่อนชำระคงเหลือ|รายการผ่อนชำระคงเหลือ)",
            Pattern.CASE_INSENSITIVE);

  static boolean isInterestExamplePage(String text) {
    if (text == null || text.isEmpty()) return false;
    // Ignore short QR scan callouts like "สแกนดูตัวอย่างวิธีการคำนวณดอกเบี้ย" if that's the only match.
    String cleaned = text.replaceAll("สแกนดูตัวอย่าง[^\n]*", "");
    return INTEREST_EXAMPLE_MARKER.matcher(cleaned).find();
  }

    private static final Pattern SUMMARY_NOISE =
        Pattern.compile(
            "(?:previous\\s*balance|new\\s*balance|total\\s*(?:balance|due|amount|payment|spending|purchases|charges|credit|for\\s*card)|minimum\\s*(?:payment|due)|credit\\s*limit|available\\s*credit|statement\\s*date|payment\\s*due|reward\\s*points?|point\\s*balance|sub\\s*-?\\s*total|installment\\s*summary|unbilled\\s*installment|outstanding\\s*installment|ยอดยกมา|ยอดเรียกเก็บรอบที่แล้ว|สรุปยอดรอบนี้|ยอดค้างชำระ|ยอดชำระขั้นต่ำ|ยอดรวมทั้งสิ้น|ยอดรวมบัตร|รวมยอดบัตร|ยอดเงินที่ยังไม่ถึงกำหนดชำระ|ยอดเงินเรียกเก็บเดือนนี้|สรุปยอดผ่อนชำระคงเหลือ|รวมยอด|วงเงินบัตร|วงเงินคงเหลือ|คะแนนสะสม|วันสรุปยอด|วันครบกำหนด|^\\s*(?:สินเชื่อผ่อนชำระ|สินเชื่อบุคคล|personal\\s*loan|ค่างวด)\\s*$)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern PAYMENT_LINE =
        Pattern.compile(
            "(?:^payment\\b|payment\\s*received|payment\\s*-\\s*(?:thank|ktb|kbank|ttb|scb|cardx|bbl|bay|krungsri|uob|promptpay|internet|mobile|online|app|bank|counter)|direct\\s*debit|auto\\s*pay(?:ment)?|kplus\\s*payment|k-?bank\\s*payment|ktc\\s*payment|scb\\s*payment|cardx\\s*payment|uob\\s*payment|bbl\\s*payment|bill\\s*payment\\s*received|online\\s*payment\\s*thank|ชำระ(?:เงิน|ค่าบัตร|ยอด)|หักบัญชีอัตโนมัติ|รับชำระ)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern CONVERT_REVERSAL =
        Pattern.compile(
            "(?:smart\\s*pay|so\\s*goood|flexi|u\\s*plan|deejung|be\\s*smart|uob\\s*ipp|installment\\s*plan|ipp\\s*convert|transfer\\s*to\\s*ipp|convert(?:ed)?\\s*to\\s*(?:ipp|inst)|reversal|cancel\\s*plan|ดีจังแบ่งจ่าย|แบ่งจ่าย|ผ่อนชำระ\\s*0%)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern INST_EXPLICIT =
        Pattern.compile(
            "(?:ipp|inst(?:allment)?|term|smart\\s*pay|so\\s*goood|flexi|u\\s*plan|deejung|be\\s*smart|pay\\s*plan|ดีจังแบ่งจ่าย|งวด(?:ที่)?)[^\\d]{0,6}0{0,2}(\\d{1,2})\\s*/\\s*0{0,2}(\\d{1,2})",
            Pattern.CASE_INSENSITIVE);

  private static final Pattern INST_PAREN =
      Pattern.compile("[(\\[\\s]0{0,2}(\\d{1,2})\\s*/\\s*0{0,2}(\\d{1,2})(?:[)\\]\\s]|$)");

  private static final Pattern KHA_NGUAD_AMT =
      Pattern.compile(
          "(?:\\(\\s*)?ค่างวด\\s*:?\\s*(\\d{1,3}(?:,\\d{3})*\\.\\d{2}|\\d+\\.\\d{2})\\s*\\)?");

  private static final Pattern APPROVAL_DATE =
      Pattern.compile("อนุมัติวันที่\\s*(\\d{1,2})[/-](\\d{1,2})[/-](\\d{2,4})");

    private static final Pattern LOAN_INSTALLMENT_ROW =
        Pattern.compile(
            "^(.+?)\\s+(\\d{1,3}(?:,\\d{3})*\\.\\d{2})(?:\\s+\\d{1,3}(?:,\\d{3})*\\.\\d{2}){1,5}\\s+0{0,2}(\\d{1,2})/0{0,2}(\\d{1,2})\\s+(\\d{1,3}(?:,\\d{3})*\\.\\d{2})\\s*$");

  static final class LoanInstallmentRef {
    final String description;
    final String approvalDate;
    final String billingDate;
    final long remainingPrincipalCents;
    final long dueCents;
    final int instCur;
    final int instTotal;

    LoanInstallmentRef(
        String description,
        String approvalDate,
        String billingDate,
        long remainingPrincipalCents,
        long dueCents,
        int instCur,
        int instTotal) {
      this.description = description;
      this.approvalDate = approvalDate;
      this.billingDate = billingDate;
      this.remainingPrincipalCents = remainingPrincipalCents;
      this.dueCents = dueCents;
      this.instCur = instCur;
      this.instTotal = instTotal;
    }
  }

  private static final Set<Integer> COMMON_TENORS =
      new HashSet<>(Arrays.asList(2, 3, 4, 5, 6, 9, 10, 12, 15, 18, 24, 36, 48, 60));

  private static final Pattern LINE_DATE_NUM =
      Pattern.compile("^(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?(?=\\s)");

  private static final Pattern LINE_DATE_TEXT =
      Pattern.compile(
          "^(\\d{1,2})\\s+([A-Za-z]{3,9}|[ก-๙.]{2,12})\\s*(\\d{2,4})?(?=\\s)",
          Pattern.CASE_INSENSITIVE);

    private static final Pattern TRAILING_AMT =
        Pattern.compile(
            "(?:^|\\s)(?:(CR)\\s*)?(?:(\\()\\s*|([-+\\u2212\\u2013])\\s*)?(\\d{1,3}(?:,\\d{3})*\\.\\d{2}|\\d+\\.\\d{2})(?:\\s*(\\))|\\s*(CR|[-\\u2212\\u2013]))?\\s*$",
            Pattern.CASE_INSENSITIVE);

  static boolean looksNegativeRawAmount(String raw) {
    if (raw == null) return false;
    String s = raw.trim();
    if (s.isEmpty()) return false;
    return s.contains("-")
        || s.contains("\u2212")
        || s.contains("\u2013")
        || (s.startsWith("(") && s.endsWith(")"))
        || s.toUpperCase(Locale.ROOT).contains("CR");
  }

  static long parseInstallmentDueFromText(String text) {
    if (text == null || text.isEmpty()) return 0;
    Matcher m = KHA_NGUAD_AMT.matcher(text);
    if (!m.find()) return 0;
    try {
      return new BigDecimal(m.group(1).replace(",", "")).movePointRight(2).longValueExact();
    } catch (Exception ignored) {
      return 0;
    }
  }

  static String detectCardIssuer(String text, String fileName) {
    String src = ((fileName == null ? "" : fileName) + "\n" + (text == null ? "" : text));
    String head = src.length() > 3500 ? src.substring(0, 3500) : src;
    String low = head.toLowerCase(Locale.ROOT);
    if (low.contains("ktc") || low.contains("krungthai card") || low.contains("บัตรกรุงไทย"))
      return "KTC";
    if (low.contains("kasikorn")
        || low.contains("kbank")
        || low.contains("k-credit")
        || low.contains("kcard")
        || low.contains("กสิกร")) return "KBank";
    if (low.contains("tmbthanachart")
        || low.contains("ttb")
        || low.contains("ทหารไทยธนชาต")
        || low.contains("so goood")
        || low.contains("so fast")
        || low.contains("so smart")
        || low.contains("so chill")) return "ttb";
    if (low.contains("krungsri")
        || low.contains("กรุงศรี")
        || low.contains("uchoose")
        || low.contains("first choice")
        || low.contains("firstchoice")
        || low.contains("อยุธยา แคปปิตอล")
        || low.contains("ayudhya capital")
        || low.contains("central the 1")
        || low.contains("lotus's money")
        || low.contains("kcc")) return "Krungsri";
    if (low.contains("cardx")
        || low.contains("คาร์ดเอกซ์")
        || low.contains("คาร์ด เอกซ์")
        || low.contains("ดีจังแบ่งจ่าย")
        || low.contains("deejung")
        || low.contains("scb prime")
        || low.contains("scb first")
        || low.contains("up2me")
        || low.contains("ไทยพาณิชย์")) return "CardX";
    if (low.contains("bangkok bank")
        || low.contains("ธนาคารกรุงเทพ")
        || low.contains("bualuang")
        || low.contains("บัวหลวง")
        || low.contains("be smart")) return "BBL";
    if (low.contains("united overseas bank")
        || low.contains("ธนาคารยูโอบี")
        || low.contains("ยูโอบี")
        || low.contains("uob")
        || low.contains("tmrw")) return "UOB";
    String b = Rules.bank(head);
    return b.isEmpty() ? "" : b;
  }

  static String issuerToBank(String issuer) {
    if (issuer == null || issuer.isEmpty()) return "";
    String low = issuer.toLowerCase(Locale.ROOT).trim();
    if (low.equals("kbank") || low.contains("kasikorn")) return "KBank";
    if (low.equals("ktc") || low.equals("ktb") || low.contains("krungthai")) return "KTB";
    if (low.equals("ttb") || low.contains("tmb")) return "ttb";
    if (low.equals("krungsri")
        || low.equals("bay")
        || low.contains("first choice")
        || low.contains("firstchoice")
        || low.contains("ayudhya")) return "BAY";
    if (low.equals("scb") || low.contains("cardx")) return "SCB";
    if (low.equals("bbl") || low.contains("bangkok")) return "BBL";
    if (low.equals("uob")) return "UOB";
    if (low.equals("gsb")) return "GSB";
    if (low.equals("cimb") || low.contains("cimb")) return "CIMB Thai";
    if (low.equals("kkp")) return "KKP";
    for (String b : Rules.banks) if (!b.isEmpty() && b.equalsIgnoreCase(issuer)) return b;
    return "อื่น ๆ";
  }

  static boolean isPaymentLine(String desc) {
    if (desc == null || desc.trim().isEmpty()) return false;
    return PAYMENT_LINE.matcher(desc).find();
  }

  static boolean isSummaryNoise(String line) {
    if (line == null || line.trim().isEmpty()) return true;
    return SUMMARY_NOISE.matcher(line).find();
  }

  static boolean isConversionReversal(String desc) {
    if (desc == null || desc.trim().isEmpty()) return false;
    return CONVERT_REVERSAL.matcher(desc).find();
  }

  static int[] parseInstallment(String desc) {
    if (desc == null || desc.isEmpty()) return null;
    Matcher m = INST_EXPLICIT.matcher(desc);
    if (m.find()) {
      int cur = Integer.parseInt(m.group(1));
      int total = Integer.parseInt(m.group(2));
      if (cur >= 1 && total >= 2 && cur <= total && total <= 60) return new int[] {cur, total};
    }
    Matcher p = INST_PAREN.matcher(desc);
    while (p.find()) {
      int start = p.start();
      int end = p.end();
      // Ignore dates like 15/12/26.
      if (end < desc.length() && desc.charAt(end) == '/') continue;
      if (start > 0 && desc.charAt(start - 1) == '/') continue;
      int cur = Integer.parseInt(p.group(1));
      int total = Integer.parseInt(p.group(2));
      boolean bracketed =
          (desc.charAt(start) == '(' || desc.charAt(start) == '[')
              && end <= desc.length()
              && (desc.charAt(end - 1) == ')' || desc.charAt(end - 1) == ']');
      if (cur >= 1
          && total >= 2
          && cur <= total
          && total <= 60
          && (bracketed || COMMON_TENORS.contains(total))) {
        return new int[] {cur, total};
      }
    }
    return null;
  }

  static String normalizeMerchant(String desc) {
    if (desc == null) return "";
    String s = desc.toLowerCase(Locale.ROOT);
    // Strip installment tags, Thai/Eng filler words, trailing country/city codes.
    s = INST_EXPLICIT.matcher(s).replaceAll(" ");
    s = INST_PAREN.matcher(s).replaceAll(" ");
      s =
          s.replaceAll(
              "(?:smart\\s*pay|so\\s*goood|flexi|u\\s*plan|ipp|installment|งวด(?:ที่)?|ผ่อนชำระ|ผ่อน|bangkok|bkk|thailand|\\bth\\b|\\bco\\.?\\s*ltd\\.?|\\bltd\\.?|\\binc\\.?)",
              " ");
    s = s.replaceAll("[^\\p{L}\\p{N}\\s]", " ");
    return s.replaceAll("\\s+", " ").trim();
  }

  static String merchantKey(String desc) {
    return normalizeMerchant(desc).replace(" ", "");
  }

  static double merchantSimilarity(String a, String b) {
    String na = normalizeMerchant(a);
    String nb = normalizeMerchant(b);
    if (na.isEmpty() || nb.isEmpty()) return 0.0;
    String ka = na.replace(" ", "");
    String kb = nb.replace(" ", "");
    if (ka.equals(kb)) return 1.0;
    if (ka.length() >= 4 && kb.length() >= 4 && (ka.contains(kb) || kb.contains(ka))) return 0.85;
    Set<String> ta = new HashSet<>(Arrays.asList(na.split(" ")));
    Set<String> tb = new HashSet<>(Arrays.asList(nb.split(" ")));
    ta.remove("");
    tb.remove("");
    if (ta.isEmpty() || tb.isEmpty()) return 0.0;
    int inter = 0;
    for (String t : ta) {
      if (tb.contains(t)) {
        inter++;
      } else if (t.length() >= 4) {
        for (String u : tb) {
          if (u.length() >= 4 && (u.startsWith(t) || t.startsWith(u))) {
            inter++;
            break;
          }
        }
      }
    }
    int minSize = Math.min(ta.size(), tb.size());
    int unionSize = ta.size() + tb.size() - inter;
    double overlap = minSize > 0 ? (double) inter / minSize : 0.0;
    double jaccard = unionSize > 0 ? (double) inter / unionSize : 0.0;
    return Math.max(jaccard, overlap * 0.8);
  }

  static String buildInstPlanKey(
      String bank, String cardBrand, String desc, long installmentCents, int totalMonths) {
    String issuer = !bank.isEmpty() ? bank : issuerToBank(cardBrand);
    String mk = merchantKey(desc);
    if (mk.length() > 16) mk = mk.substring(0, 16);
    // Bucket installment cents to nearest 100 cents (1 THB) to tolerate ±1 THB rounding on last/first month.
    long bucket = Math.round(installmentCents / 100.0);
    return issuer + "|" + mk + "|" + bucket + "|" + totalMonths;
  }

  private static int normalizeYear(int rawYear, int fallbackYear) {
    if (rawYear <= 0) return fallbackYear;
    if (rawYear >= 2400) return rawYear - 543;
    if (rawYear >= 1900) return rawYear;
    // Two-digit year: 55..99 -> Thai Buddhist Era (2555..2599 -> 2012..2056), 00..54 -> Gregorian 2000..2054.
    if (rawYear >= 55 && rawYear <= 99) return 2500 + rawYear - 543;
    return 2000 + rawYear;
  }

  private static String[] extractLeadingDate(String line, int fallbackYear) {
    Matcher m = LINE_DATE_NUM.matcher(line);
    if (m.find()) {
      int d = Integer.parseInt(m.group(1));
      int mo = Integer.parseInt(m.group(2));
      int y =
          m.group(3) != null ? normalizeYear(Integer.parseInt(m.group(3)), fallbackYear) : fallbackYear;
      try {
        String iso = LocalDate.of(y, mo, d).toString();
        return new String[] {iso, line.substring(m.end()).trim()};
      } catch (Exception ignored) {
      }
    }
    Matcher t = LINE_DATE_TEXT.matcher(line);
    if (t.find()) {
      String monToken = t.group(2);
      String yrToken = t.group(3);
        String probe =
            t.group(1)
                + " "
                + monToken
                + " "
                + (yrToken != null ? yrToken : String.valueOf(fallbackYear));
      String iso = Rules.date(probe);
      if (!iso.isEmpty()) return new String[] {iso, line.substring(t.end()).trim()};
    }
    return null;
  }

  /**
   * Offline parser for digital PDF text extracted from KBank, KTC, ttb, and Krungsri statements.
   */
  static List<Item> parseOfflineText(String rawText, String fileName, int fallbackYear) {
    List<Item> out = new ArrayList<>();
    if (rawText == null || rawText.trim().isEmpty()) return out;
    String issuer = detectCardIssuer(rawText, fileName);
    String bank = issuerToBank(issuer);

    // Try to detect statement year from header if present.
    int stmtYear = fallbackYear;
    String headerDate = Rules.date(rawText.length() > 2000 ? rawText.substring(0, 2000) : rawText);
    if (!headerDate.isEmpty()) {
      try {
        stmtYear = LocalDate.parse(headerDate).getYear();
      } catch (Exception ignored) {
      }
    }

    String[] lines = rawText.replace("\r", "").split("\n");
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i].trim().replaceAll("\\s+", " ");
      if (!line.contains("สแกน") && INTEREST_EXAMPLE_MARKER.matcher(line).find()) break;
      if (TRAILING_SUMMARY_SECTION.matcher(line).find()) break;
      if (line.length() < 8) continue;
      String[] firstDate = extractLeadingDate(line, stmtYear);
      if (firstDate == null) continue;
      String transDate = firstDate[0];
      String rest = firstDate[1];
      // Many Thai credit card statements show TWO dates: Transaction Date + Posting Date.
      String[] secondDate = extractLeadingDate(rest, stmtYear);
      if (secondDate != null) rest = secondDate[1];

      Matcher am = TRAILING_AMT.matcher(rest);
      if (!am.find()) {
        // Handle wrapped amount on the immediately following line.
        if (i + 1 < lines.length) {
          String nextLine = lines[i + 1].trim().replaceAll("\\s+", " ");
          if (extractLeadingDate(nextLine, stmtYear) == null) {
            Matcher nam = TRAILING_AMT.matcher(nextLine);
            if (nam.find()) {
              rest = (rest + " " + nextLine).trim();
              am = TRAILING_AMT.matcher(rest);
              if (!am.find()) continue;
              i++;
            } else {
              continue;
            }
          } else {
            continue;
          }
        } else {
          continue;
        }
      }
      String leadCr = am.group(1);
      String openParen = am.group(2);
      String leadSign = am.group(3);
      String rawNum = am.group(4);
      String closeParen = am.group(5);
      String trailSuffix = am.group(6);
      boolean isCredit =
          leadCr != null
              || (openParen != null && closeParen != null)
              || ("-".equals(leadSign) || "\u2212".equals(leadSign) || "\u2013".equals(leadSign))
              || trailSuffix != null;
      String cleanNum = rawNum.replace(",", "");
      long cents;
      try {
        cents = new BigDecimal(cleanNum).movePointRight(2).longValueExact();
      } catch (Exception ex) {
        continue;
      }
      if (cents <= 0) continue;

      String desc = rest.substring(0, am.start()).trim();
      if (desc.isEmpty() || isSummaryNoise(desc)) continue;

      // Peek at the next line for wrapped installment tag (e.g. "IPP 01/10" or "งวดที่ 1/6") when it has no date/amount.
      if (i + 1 < lines.length) {
        String peek = lines[i + 1].trim().replaceAll("\\s+", " ");
        if (!peek.isEmpty()
            && extractLeadingDate(peek, stmtYear) == null
            && !TRAILING_AMT.matcher(peek).find()
            && parseInstallment(peek) != null) {
          desc = desc + " " + peek;
          i++;
        }
      }

      boolean isPayment = isPaymentLine(desc);
      int[] inst = parseInstallment(desc);
      Item item =
          new Item(
              transDate,
              desc,
              cents,
              bank,
              issuer,
              "",
              isCredit,
              isPayment,
              inst != null ? inst[0] : 0,
              inst != null ? inst[1] : 0);
      out.add(item);
    }

    // Also parse multi-column Personal Loan / Installment tables (e.g. Krungsri First Choice "สินเชื่อผ่อนชำระ")
    // where each row lists Remaining Principal ... Installment Billed (008/010) ... Minimum Amount Due (monthly installment).
    for (LoanInstallmentRef ref : extractLoanInstallmentRows(rawText, fallbackYear)) {
      String itemDate =
          !ref.billingDate.isEmpty()
              ? ref.billingDate
              : (!ref.approvalDate.isEmpty() ? ref.approvalDate : LocalDate.now().toString());
      out.add(
          new Item(
              itemDate,
              ref.description,
              ref.dueCents,
              bank,
              issuer,
              "",
              false,
              false,
              ref.instCur,
              ref.instTotal));
    }
    return out;
  }

    private static final Pattern PURE_AMT_CELL =
        Pattern.compile(
            "^\\s*(?:(CR)\\s*)?(?:(\\()\\s*|([-+\\u2212\\u2013])\\s*)?(\\d{1,3}(?:,\\d{3})*\\.\\d{2}|\\d+\\.\\d{2})(?:\\s*(\\))|\\s*(CR|[-\\u2212\\u2013]))?\\s*$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern PURE_DATE_CELL =
        Pattern.compile(
            "^\\s*(?:(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?|(\\d{1,2})\\s+([A-Za-z]{3,9}|[ก-๙.]{2,12})(?:\\s*(\\d{2,4}))?)\\s*$",
            Pattern.CASE_INSENSITIVE);

  private static final Pattern PURE_INST_CELL =
      Pattern.compile("^\\s*0{0,2}(\\d{1,2})\\s*/\\s*0{0,2}(\\d{1,2})\\s*$");

    private static final Pattern FX_CELL =
        Pattern.compile(
            "^\\s*(?:USD|EUR|GBP|JPY|SGD|HKD|CNY|AUD|KRW|TWD|MYR|CHF|CAD|NZD)\\s+[\\d,]+(?:\\.\\d{1,2})?\\s*$",
            Pattern.CASE_INSENSITIVE);

  private static long[] parseAmountCell(String cell) {
    if (cell == null) return null;
    Matcher m = PURE_AMT_CELL.matcher(cell.trim());
    if (!m.matches()) return null;
    boolean isNeg =
        m.group(1) != null
            || (m.group(2) != null && m.group(5) != null)
            || ("-".equals(m.group(3)) || "\u2212".equals(m.group(3)) || "\u2013".equals(m.group(3)))
            || m.group(6) != null;
    try {
      long cents = new BigDecimal(m.group(4).replace(",", "")).movePointRight(2).longValueExact();
      return new long[] {cents, isNeg ? 1L : 0L};
    } catch (Exception ignored) {
      return null;
    }
  }

  private static String parseDateCell(String cell, int fallbackYear) {
    if (cell == null) return "";
    String trimmed = cell.trim();
    if (!PURE_DATE_CELL.matcher(trimmed).matches()) return "";
    String[] res = extractLeadingDate(trimmed + " x", fallbackYear);
    return res != null ? res[0] : "";
  }

  /**
   * Column-aware parser for " | "-delimited table rows generated by coordinate-based PDF extraction
   * (PdfVault.CoordinateTableStripper). Distinguishes THB amount columns from FX columns, Debit vs
   * Credit columns, and Remaining Principal vs Minimum Amount Due on Personal Loan tables.
   */
  static List<Item> parseStructuredTable(String structuredText, String fileName, int fallbackYear) {
    List<Item> out = new ArrayList<>();
    if (structuredText == null || !structuredText.contains("|")) return out;
    String issuer = detectCardIssuer(structuredText, fileName);
    String bank = issuerToBank(issuer);
    int stmtYear = fallbackYear;
    String billingDate =
        Rules.date(structuredText.length() > 2500 ? structuredText.substring(0, 2500) : structuredText);
    if (!billingDate.isEmpty()) {
      try {
        stmtYear = LocalDate.parse(billingDate).getYear();
      } catch (Exception ignored) {
      }
    }

    String[] lines = structuredText.replace("\r", "").split("\n");
    int creditColIdx = -1;
    int debitColIdx = -1;
    int thbColIdx = -1;
    boolean inLoanTable = false;

    for (int i = 0; i < lines.length; i++) {
      String line = lines[i].trim();
      if (line.isEmpty()) continue;
      if (!line.contains("สแกน") && INTEREST_EXAMPLE_MARKER.matcher(line).find()) break;
      if (TRAILING_SUMMARY_SECTION.matcher(line).find()) break;
      if (!line.contains("|")) continue;

      String[] cells = line.split("\\s*\\|\\s*");
      if (cells.length < 2) continue;

      // Detect header rows to map explicit column semantics.
      String lowLine = line.toLowerCase(Locale.ROOT);
      if ((lowLine.contains("เงินต้นคงค้าง") || lowLine.contains("remaining principal"))
          && (lowLine.contains("ยอดขั้นต่ำ")
              || lowLine.contains("minimum")
              || lowLine.contains("งวดที่เรียกเก็บ"))) {
        inLoanTable = true;
        continue;
      }
      if ((lowLine.contains("วันที่") || lowLine.contains("date"))
          && (lowLine.contains("รายการ") || lowLine.contains("description"))) {
        inLoanTable = false;
        creditColIdx = -1;
        debitColIdx = -1;
        thbColIdx = -1;
        for (int c = 0; c < cells.length; c++) {
          String lc = cells[c].toLowerCase(Locale.ROOT);
          if (lc.contains("credit") || lc.contains("เครดิต")) creditColIdx = c;
          else if (lc.contains("debit") || lc.contains("เดบิต")) debitColIdx = c;
          else if (lc.contains("thb")
              || lc.contains("baht")
              || lc.contains("บาท")
              || lc.contains("amount")
              || lc.contains("จำนวนเงิน")) thbColIdx = c;
        }
        continue;
      }
      if (inLoanTable) continue; // Handled cleanly by structured loan installment extractor below.

      // Parse standard multi-column credit card row starting with a date cell.
      String transDate = parseDateCell(cells[0], stmtYear);
      int descStart = 1;
      if (transDate.isEmpty()) {
        // Sometimes date + description are merged in cell 0 when horizontal gap is small.
        String[] fd = extractLeadingDate(cells[0], stmtYear);
        if (fd == null) continue;
        transDate = fd[0];
        String rest0 = fd[1];
        String[] sd = extractLeadingDate(rest0, stmtYear);
        if (sd != null) rest0 = sd[1];
        cells[0] = rest0;
        descStart = 0;
      } else if (cells.length >= 3 && !parseDateCell(cells[1], stmtYear).isEmpty()) {
        descStart = 2; // Skip Posting Date column.
      }

      // Pick the THB amount column (prefer explicit column index, else rightmost pure amount cell).
      int amtCol = -1;
      long[] parsedAmt = null;
      boolean fromCreditCol = false;
      if (creditColIdx >= descStart && creditColIdx < cells.length) {
        long[] ca = parseAmountCell(cells[creditColIdx]);
        if (ca != null && ca[0] > 0) {
          amtCol = creditColIdx;
          parsedAmt = ca;
          fromCreditCol = true;
        }
      }
      if (parsedAmt == null && debitColIdx >= descStart && debitColIdx < cells.length) {
        long[] da = parseAmountCell(cells[debitColIdx]);
        if (da != null && da[0] > 0) {
          amtCol = debitColIdx;
          parsedAmt = da;
        }
      }
      if (parsedAmt == null && thbColIdx >= descStart && thbColIdx < cells.length) {
        long[] ta = parseAmountCell(cells[thbColIdx]);
        if (ta != null && ta[0] > 0) {
          amtCol = thbColIdx;
          parsedAmt = ta;
        }
      }
      if (parsedAmt == null) {
        for (int c = cells.length - 1; c >= descStart; c--) {
          if (FX_CELL.matcher(cells[c]).matches()) continue;
          long[] pa = parseAmountCell(cells[c]);
          if (pa != null && pa[0] > 0) {
            amtCol = c;
            parsedAmt = pa;
            break;
          }
        }
      }
      if (parsedAmt == null || parsedAmt[0] <= 0) continue;

      StringBuilder descSb = new StringBuilder();
      String fxTag = "";
      for (int c = descStart; c < amtCol; c++) {
        String cell = cells[c].trim();
        if (cell.isEmpty()) continue;
        if (FX_CELL.matcher(cell).matches()) {
          fxTag = cell;
          continue;
        }
        if (descSb.length() > 0) descSb.append(' ');
        descSb.append(cell);
      }
      String desc = descSb.toString().trim();
      if (desc.isEmpty() || isSummaryNoise(desc)) continue;
      if (!fxTag.isEmpty() && !desc.contains(fxTag)) desc = desc + " (" + fxTag + ")";

      // Peek next line for wrapped installment tag (no leading date, no amount).
      if (i + 1 < lines.length) {
        String peek = lines[i + 1].trim().replaceAll("\\s*\\|\\s*", " ");
        if (!peek.isEmpty()
            && extractLeadingDate(peek, stmtYear) == null
            && !TRAILING_AMT.matcher(peek).find()
            && parseInstallment(peek) != null) {
          desc = desc + " " + peek;
          i++;
        }
      }

      boolean isCredit = fromCreditCol || parsedAmt[1] == 1L;
      boolean isPayment = isPaymentLine(desc);
      int[] inst = parseInstallment(desc);
      out.add(
          new Item(
              transDate,
              desc,
              parsedAmt[0],
              bank,
              issuer,
              "",
              isCredit,
              isPayment,
              inst != null ? inst[0] : 0,
              inst != null ? inst[1] : 0));
    }

    // Add Personal Loan / First Choice installment rows extracted from structured columns.
    for (LoanInstallmentRef ref : extractLoanInstallmentRows("", structuredText, fallbackYear)) {
      String itemDate =
          !ref.billingDate.isEmpty()
              ? ref.billingDate
              : (!ref.approvalDate.isEmpty() ? ref.approvalDate : LocalDate.now().toString());
      out.add(
          new Item(
              itemDate,
              ref.description,
              ref.dueCents,
              bank,
              issuer,
              "",
              false,
              false,
              ref.instCur,
              ref.instTotal));
    }
    return out;
  }

  /**
   * Combined offline parser that prefers coordinate-extracted structured table rows when available
   * and falls back to flat text parsing when needed.
   */
  static List<Item> parseOfflineCombined(
      String rawText, String structuredText, String fileName, int fallbackYear) {
    List<Item> fromTable = parseStructuredTable(structuredText, fileName, fallbackYear);
    List<Item> fromFlat = parseOfflineText(rawText, fileName, fallbackYear);
    if (fromTable.isEmpty()) return fromFlat;
    if (fromFlat.isEmpty()) return fromTable;
    // Prefer structured table when it captures at least as many rows (or when checksum matches better).
    StatementTotals totals = extractStatementTotals(rawText, structuredText);
    if (totals.hasAnyTarget()) {
      ChecksumReport rTable = verifyChecksum(fromTable, totals);
      ChecksumReport rFlat = verifyChecksum(fromFlat, totals);
      if (rTable.isMatched() && !rFlat.isMatched()) return fromTable;
      if (rFlat.isMatched() && !rTable.isMatched()) return fromFlat;
      if (rTable.isAvailable() && rFlat.isAvailable()) {
        return Math.abs(rTable.diffCents) <= Math.abs(rFlat.diffCents) ? fromTable : fromFlat;
      }
    }
    return fromTable.size() >= fromFlat.size() ? fromTable : fromFlat;
  }

  static List<LoanInstallmentRef> extractLoanInstallmentRows(String rawText, int fallbackYear) {
    return extractLoanInstallmentRows(rawText, "", fallbackYear);
  }

  static List<LoanInstallmentRef> extractLoanInstallmentRows(
      String rawText, String structuredText, int fallbackYear) {
    List<LoanInstallmentRef> refs = new ArrayList<>();
    String basis =
        (structuredText != null && structuredText.contains("|")) ? structuredText : rawText;
    if (basis == null || basis.trim().isEmpty()) return refs;
    int stmtYear = fallbackYear;
    String headSource = (rawText != null && !rawText.isEmpty()) ? rawText : basis;
    String billingDate =
        Rules.date(headSource.length() > 2500 ? headSource.substring(0, 2500) : headSource);
    if (!billingDate.isEmpty()) {
      try {
        stmtYear = LocalDate.parse(billingDate).getYear();
      } catch (Exception ignored) {
      }
    }

    // Pass A: Coordinate-extracted " | "-delimited Personal Loan / Installment rows.
    if (structuredText != null && structuredText.contains("|")) {
      String[] slines = structuredText.replace("\r", "").split("\n");
      int dueColHint = -1;
      int instColHint = -1;
      for (int i = 0; i < slines.length; i++) {
        String line = slines[i].trim();
        if (line.isEmpty()) continue;
        if (!line.contains("สแกน") && INTEREST_EXAMPLE_MARKER.matcher(line).find()) break;
        if (!line.contains("|")) continue;
        String[] cells = line.split("\\s*\\|\\s*");
        String low = line.toLowerCase(Locale.ROOT);
        if ((low.contains("เงินต้นคงค้าง") || low.contains("remaining principal"))
            && (low.contains("ยอดขั้นต่ำ")
                || low.contains("minimum")
                || low.contains("งวดที่เรียกเก็บ"))) {
          dueColHint = -1;
          instColHint = -1;
          for (int c = 0; c < cells.length; c++) {
            String lc = cells[c].toLowerCase(Locale.ROOT);
            if (lc.contains("งวดที่เรียกเก็บ") || lc.contains("installment")) instColHint = c;
            if (lc.contains("ยอดขั้นต่ำ") || lc.contains("minimum")) dueColHint = c;
          }
          continue;
        }
        if (cells.length < 4) continue;
        int instCol = -1;
        int instCur = 0, instTotal = 0;
        if (instColHint >= 1 && instColHint < cells.length) {
          Matcher im = PURE_INST_CELL.matcher(cells[instColHint]);
          if (im.matches()) {
            instCol = instColHint;
            instCur = Integer.parseInt(im.group(1));
            instTotal = Integer.parseInt(im.group(2));
          }
        }
        if (instCol < 0) {
          for (int c = cells.length - 1; c >= 1; c--) {
            Matcher im = PURE_INST_CELL.matcher(cells[c]);
            if (im.matches()) {
              instCol = c;
              instCur = Integer.parseInt(im.group(1));
              instTotal = Integer.parseInt(im.group(2));
              break;
            }
          }
        }
        if (instCol < 0 || instCur < 1 || instTotal < 2 || instCur > instTotal || instTotal > 60)
          continue;

        // Remaining Principal is the first numeric cell before instCol; Due is the numeric cell after instCol (or dueColHint).
        long remainingCents = 0;
        int firstNumCol = -1;
        for (int c = 1; c < instCol; c++) {
          long[] pa = parseAmountCell(cells[c]);
          if (pa != null && pa[0] > 0) {
            remainingCents = pa[0];
            firstNumCol = c;
            break;
          }
        }
        long dueCents = 0;
        if (dueColHint > instCol && dueColHint < cells.length) {
          long[] da = parseAmountCell(cells[dueColHint]);
          if (da != null && da[0] > 0) dueCents = da[0];
        }
        if (dueCents <= 0) {
          for (int c = cells.length - 1; c > instCol; c--) {
            long[] da = parseAmountCell(cells[c]);
            if (da != null && da[0] > 0) {
              dueCents = da[0];
              break;
            }
          }
        }
        if (dueCents <= 0 || firstNumCol <= 0) continue;

        StringBuilder descSb = new StringBuilder();
        for (int c = 0; c < firstNumCol; c++) {
          String part = cells[c].trim();
          if (!part.isEmpty()) {
            if (descSb.length() > 0) descSb.append(' ');
            descSb.append(part);
          }
        }
        String rawDesc = descSb.toString().trim();
        if (rawDesc.isEmpty() || isSummaryNoise(rawDesc)) continue;

        String approvalDate = "";
        String approvalRaw = "";
        for (int p = i + 1; p < Math.min(slines.length, i + 4); p++) {
          String peek = slines[p].trim().replaceAll("\\s*\\|\\s*", " ");
          if (peek.isEmpty()) continue;
          if (PURE_INST_CELL.matcher(peek).find() || isSummaryNoise(peek)) break;
          Matcher adm = APPROVAL_DATE.matcher(peek);
          if (adm.find()) {
            int d = Integer.parseInt(adm.group(1));
            int mo = Integer.parseInt(adm.group(2));
            int y = normalizeYear(Integer.parseInt(adm.group(3)), stmtYear);
            approvalRaw = adm.group(1) + "/" + adm.group(2) + "/" + adm.group(3);
            try {
              approvalDate = LocalDate.of(y, mo, d).toString();
            } catch (Exception ignored) {
            }
          }
          long khaa = parseInstallmentDueFromText(peek);
          if (khaa > 0) dueCents = khaa;
        }
        String fullDesc =
            !approvalRaw.isEmpty() ? rawDesc + " (อนุมัติ " + approvalRaw + ")" : rawDesc;
        refs.add(
            new LoanInstallmentRef(
                fullDesc, approvalDate, billingDate, remainingCents, dueCents, instCur, instTotal));
      }
      if (!refs.isEmpty()) return refs;
    }

    // Pass B: Flat text fallback regex for Personal Loan / First Choice tables.
    if (rawText == null || rawText.trim().isEmpty()) return refs;
    String[] lines = rawText.replace("\r", "").split("\n");
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i].trim().replaceAll("\\s+", " ");
      if (!line.contains("สแกน") && INTEREST_EXAMPLE_MARKER.matcher(line).find()) break;
      Matcher lm = LOAN_INSTALLMENT_ROW.matcher(line);
      if (!lm.find()) continue;
      String rawDesc = lm.group(1).trim();
      if (rawDesc.isEmpty() || isSummaryNoise(rawDesc)) continue;
      int instCur = Integer.parseInt(lm.group(3));
      int instTotal = Integer.parseInt(lm.group(4));
      if (instCur < 1 || instTotal < 2 || instCur > instTotal || instTotal > 60) continue;
      long remainingCents, dueCents;
      try {
        remainingCents =
            new BigDecimal(lm.group(2).replace(",", "")).movePointRight(2).longValueExact();
        dueCents = new BigDecimal(lm.group(5).replace(",", "")).movePointRight(2).longValueExact();
      } catch (Exception ignored) {
        continue;
      }
      if (dueCents <= 0) continue;

      String approvalDate = "";
      String approvalRaw = "";
      for (int p = i + 1; p < Math.min(lines.length, i + 4); p++) {
        String peek = lines[p].trim().replaceAll("\\s+", " ");
        if (peek.isEmpty()) continue;
        if (LOAN_INSTALLMENT_ROW.matcher(peek).find() || isSummaryNoise(peek)) break;
        Matcher adm = APPROVAL_DATE.matcher(peek);
        if (adm.find()) {
          int d = Integer.parseInt(adm.group(1));
          int mo = Integer.parseInt(adm.group(2));
          int y = normalizeYear(Integer.parseInt(adm.group(3)), stmtYear);
          approvalRaw = adm.group(1) + "/" + adm.group(2) + "/" + adm.group(3);
          try {
            approvalDate = LocalDate.of(y, mo, d).toString();
          } catch (Exception ignored) {
          }
        }
        long khaa = parseInstallmentDueFromText(peek);
        if (khaa > 0) dueCents = khaa;
      }
      String fullDesc =
          !approvalRaw.isEmpty() ? rawDesc + " (อนุมัติ " + approvalRaw + ")" : rawDesc;
      refs.add(
          new LoanInstallmentRef(
              fullDesc, approvalDate, billingDate, remainingCents, dueCents, instCur, instTotal));
    }
    return refs;
  }

  private static final Pattern SUMMARY_PREV_LABEL =
      Pattern.compile(
          "(?:previous\\s*balance|ยอดเรียกเก็บรอบที่แล้ว|ยอดยกมา|ยอดค้างชำระรอบก่อน)",
          Pattern.CASE_INSENSITIVE);

    private static final Pattern SUMMARY_PAY_LABEL =
        Pattern.compile(
            "(?:payments?\\s*(?:/\\s*credits?)?|total\\s*payments?|ยอดชำระเงิน|ยอดชำระแล้ว|ยอดชำระคืน)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern SUMMARY_NEW_CHARGES_LABEL =
        Pattern.compile(
            "(?:(?:total\\s*)?new\\s*charges?|total\\s*(?:spending|purchases)|current\\s*charges?|ยอดใช้จ่ายรอบนี้|ยอดใช้จ่ายใหม่|รายการใช้จ่ายรอบนี้|ยอดซื้อสินค้า(?:และบริการ)?)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern SUMMARY_NEW_BAL_LABEL =
        Pattern.compile(
            "(?:new\\s*balance|total\\s*amount\\s*due|statement\\s*balance|สรุปยอดรอบนี้|ยอดเรียกเก็บเดือนนี้|ยอดเงินเรียกเก็บเดือนนี้และยอดค้างชำระ|ยอดรวมที่ต้องชำระ|ยอดชำระเต็มจำนวน)",
            Pattern.CASE_INSENSITIVE);

  private static final Pattern SUMMARY_FALLBACK_BAL_LABEL =
      Pattern.compile(
          "(?:total\\s*balance|current\\s*balance|ยอดรวมทั้งสิ้น)",
          Pattern.CASE_INSENSITIVE);

  private static final Pattern ANY_AMOUNT_TOKEN =
      Pattern.compile(
          "(?:[-+\\u2212\\u2013]\\s*)?(\\d{1,3}(?:,\\d{3})*\\.\\d{2}|\\d+\\.\\d{2})(?:\\s*CR)?",
          Pattern.CASE_INSENSITIVE);

  private static long extractAmountAfter(String text, int startIdx) {
    if (text == null || startIdx < 0 || startIdx >= text.length()) return 0;
    Matcher m = ANY_AMOUNT_TOKEN.matcher(text.substring(startIdx));
    if (!m.find()) return 0;
    try {
      return new BigDecimal(m.group(1).replace(",", "")).movePointRight(2).longValueExact();
    } catch (Exception ignored) {
      return 0;
    }
  }

  /**
   * Extracts statement-level summary totals (Previous Balance, Payments, New Charges, Statement
   * Balance / Amount Due) from both coordinate-aligned summary boxes and inline text lines.
   */
  static StatementTotals extractStatementTotals(String rawText, String structuredText) {
    StatementTotals totals = new StatementTotals();
    long fallbackBal = 0;
    // Pass 1: Horizontal multi-column summary boxes in structuredText (header row + numeric row).
    if (structuredText != null && structuredText.contains("|")) {
      String[] slines = structuredText.replace("\r", "").split("\n");
      for (int i = 0; i < slines.length; i++) {
        String line = slines[i].trim();
        if (!line.contains("สแกน") && INTEREST_EXAMPLE_MARKER.matcher(line).find()) break;
        if (!line.contains("|")) continue;
        String[] hCells = line.split("\\s*\\|\\s*");
        boolean hasSummaryHdr = false;
        for (String hc : hCells) {
          if (SUMMARY_PREV_LABEL.matcher(hc).find()
              || SUMMARY_NEW_CHARGES_LABEL.matcher(hc).find()
              || SUMMARY_NEW_BAL_LABEL.matcher(hc).find()
              || SUMMARY_FALLBACK_BAL_LABEL.matcher(hc).find()) {
            hasSummaryHdr = true;
            break;
          }
        }
        if (!hasSummaryHdr) continue;
        // Check if values are on the immediately following 1..2 pipe-delimited rows.
        for (int p = i + 1; p < Math.min(slines.length, i + 3); p++) {
          String next = slines[p].trim();
          if (!next.contains("|")) continue;
          String[] vCells = next.split("\\s*\\|\\s*");
          int numCells = 0;
          for (String vc : vCells) if (parseAmountCell(vc) != null) numCells++;
          if (numCells < 2) continue;
          if (vCells.length == hCells.length) {
            for (int c = 0; c < hCells.length; c++) {
              long[] amt = parseAmountCell(vCells[c]);
              if (amt == null || amt[0] <= 0) continue;
              String hc = hCells[c];
              if (totals.previousBalanceCents <= 0 && SUMMARY_PREV_LABEL.matcher(hc).find())
                totals.previousBalanceCents = amt[0];
              else if (totals.paymentsCreditsCents <= 0 && SUMMARY_PAY_LABEL.matcher(hc).find())
                totals.paymentsCreditsCents = amt[0];
              else if (totals.newChargesCents <= 0
                  && SUMMARY_NEW_CHARGES_LABEL.matcher(hc).find())
                totals.newChargesCents = amt[0];
              else if (totals.statementBalanceCents <= 0
                  && SUMMARY_NEW_BAL_LABEL.matcher(hc).find())
                totals.statementBalanceCents = amt[0];
              else if (fallbackBal <= 0 && SUMMARY_FALLBACK_BAL_LABEL.matcher(hc).find())
                fallbackBal = amt[0];
            }
          }
          break;
        }
      }
    }

    // Pass 2: Same-line "Label ... Amount" scan on flat/structured text (ignoring BoT example pages).
    String scanText = (rawText != null && !rawText.isEmpty()) ? rawText : structuredText;
    if (scanText != null && !scanText.trim().isEmpty()) {
      String[] lines = scanText.replace("\r", "").split("\n");
      for (String rawLine : lines) {
        String line = rawLine.trim().replaceAll("\\s+", " ");
        if (!line.contains("สแกน") && INTEREST_EXAMPLE_MARKER.matcher(line).find()) break;
        if (line.length() < 6) continue;

        if (totals.previousBalanceCents <= 0) {
          Matcher m = SUMMARY_PREV_LABEL.matcher(line);
          if (m.find()) {
            long v = extractAmountAfter(line, m.end());
            if (v > 0) totals.previousBalanceCents = v;
          }
        }
        if (totals.paymentsCreditsCents <= 0) {
          Matcher m = SUMMARY_PAY_LABEL.matcher(line);
          if (m.find()) {
            long v = extractAmountAfter(line, m.end());
            if (v > 0) totals.paymentsCreditsCents = v;
          }
        }
        if (totals.newChargesCents <= 0) {
          Matcher m = SUMMARY_NEW_CHARGES_LABEL.matcher(line);
          if (m.find()) {
            long v = extractAmountAfter(line, m.end());
            if (v > 0) totals.newChargesCents = v;
          }
        }
        if (totals.statementBalanceCents <= 0) {
          Matcher m = SUMMARY_NEW_BAL_LABEL.matcher(line);
          if (m.find()) {
            long v = extractAmountAfter(line, m.end());
            if (v > 0) totals.statementBalanceCents = v;
          }
        }
        if (fallbackBal <= 0) {
          Matcher m = SUMMARY_FALLBACK_BAL_LABEL.matcher(line);
          if (m.find()) {
            long v = extractAmountAfter(line, m.end());
            if (v > 0) fallbackBal = v;
          }
        }
      }
    }
    if (totals.statementBalanceCents <= 0 && fallbackBal > 0) {
      totals.statementBalanceCents = fallbackBal;
    }
    return totals;
  }

  /**
   * Mathematical checksum gate: verifies whether extracted charges/credits reconcile against the
   * statement summary total (exact match within ±1 satang).
   */
  static ChecksumReport verifyChecksum(List<Item> rawItems, StatementTotals totals) {
    if (totals == null || !totals.hasAnyTarget()) {
      return new ChecksumReport(ChecksumReport.STATUS_UNAVAILABLE, 0, 0, 0, "", "");
    }
    long debits = 0, refunds = 0, payments = 0;
    if (rawItems != null) {
      for (Item it : rawItems) {
        if (it.isPayment) payments += it.cents;
        else if (it.isCredit) refunds += it.cents;
        else debits += it.cents;
      }
    }
    long netCharges = debits - refunds;
    return evaluateChecksum(netCharges, payments, totals);
  }

  static ChecksumReport recalculateChecksumFromMatches(
      List<MatchResult> results, StatementTotals totals, ChecksumReport base) {
    if (totals == null || !totals.hasAnyTarget()) {
      return base != null
          ? base
          : new ChecksumReport(ChecksumReport.STATUS_UNAVAILABLE, 0, 0, 0, "", "");
    }
    long debits = 0, refunds = 0, payments = 0;
    if (results != null) {
      for (MatchResult mr : results) {
        if (mr == null || mr.item == null) continue;
        if (mr.item.isPayment) payments += mr.item.cents;
        else if (mr.item.isCredit) refunds += mr.item.cents;
        else debits += mr.item.cents;
      }
    }
    ChecksumReport rep = evaluateChecksum(debits - refunds, payments, totals);
    if (base != null && base.selfCorrected) rep.selfCorrected = true;
    return rep;
  }

  private static ChecksumReport evaluateChecksum(
      long netCharges, long extractedPayments, StatementTotals totals) {
    ChecksumReport best = null;
    // Candidate 1: Explicit New Charges / Total Spending this cycle.
    if (totals.newChargesCents > 0) {
      long diff = netCharges - totals.newChargesCents;
      String st = Math.abs(diff) <= 1 ? ChecksumReport.STATUS_MATCHED : ChecksumReport.STATUS_MISMATCH;
      best =
          new ChecksumReport(
              st, totals.newChargesCents, netCharges, diff, "ยอดใช้จ่ายรอบนี้", "New charges");
      if (best.isMatched()) return best;
    }

    // Candidate 2: Statement Balance / Total Amount Due (with Previous Balance roll-forward check).
    if (totals.statementBalanceCents > 0) {
      long paid = extractedPayments > 0 ? extractedPayments : totals.paymentsCreditsCents;
      long expectedNet;
      String lblTh, lblEn;
      if (totals.previousBalanceCents <= 0 || Math.abs(totals.previousBalanceCents - paid) <= 1) {
        expectedNet = totals.statementBalanceCents;
        lblTh = "ยอดสรุปในบิล";
        lblEn = "Statement total";
      } else if (paid > 0) {
        expectedNet = totals.statementBalanceCents - totals.previousBalanceCents + paid;
        lblTh = "ยอดรวมตามบิล";
        lblEn = "Statement balance";
      } else {
        long directDiff = Math.abs(netCharges - totals.statementBalanceCents);
        long carryExpected = totals.statementBalanceCents - totals.previousBalanceCents;
        long carryDiff = Math.abs(netCharges - carryExpected);
        if (carryExpected > 0 && carryDiff < directDiff) {
          expectedNet = carryExpected;
          lblTh = "ยอดรวมตามบิล";
          lblEn = "Statement balance";
        } else {
          expectedNet = totals.statementBalanceCents;
          lblTh = "ยอดสรุปในบิล";
          lblEn = "Statement total";
        }
      }
      if (expectedNet > 0) {
        long diff = netCharges - expectedNet;
        String st =
            Math.abs(diff) <= 1 ? ChecksumReport.STATUS_MATCHED : ChecksumReport.STATUS_MISMATCH;
        ChecksumReport cand = new ChecksumReport(st, expectedNet, netCharges, diff, lblTh, lblEn);
        if (cand.isMatched()) return cand;
        if (best == null || Math.abs(cand.diffCents) < Math.abs(best.diffCents)) best = cand;
      }
    }

    return best != null
        ? best
        : new ChecksumReport(ChecksumReport.STATUS_UNAVAILABLE, 0, netCharges, 0, "", "");
  }

  static LoanInstallmentRef matchLoanInstallmentRef(
      long extractedCents,
      String desc,
      String date,
      int instCur,
      int instTotal,
      List<LoanInstallmentRef> refs,
      boolean[] used) {
    if (refs == null || refs.isEmpty()) return null;
    // Pass 1: exact remainingPrincipal match + matching installment (cur/total) or approval date.
    for (int j = 0; j < refs.size(); j++) {
      if (used[j]) continue;
      LoanInstallmentRef ref = refs.get(j);
      if (extractedCents != ref.remainingPrincipalCents) continue;
      boolean instMatch = instCur == ref.instCur && instTotal == ref.instTotal;
      boolean dateMatch = !ref.approvalDate.isEmpty() && ref.approvalDate.equals(date);
      if (instMatch || dateMatch) {
        used[j] = true;
        return ref;
      }
    }
    // Pass 2: exact remainingPrincipal match when remaining != due and installment tag missing or matching.
    for (int j = 0; j < refs.size(); j++) {
      if (used[j]) continue;
      LoanInstallmentRef ref = refs.get(j);
      if (extractedCents != ref.remainingPrincipalCents) continue;
      if (ref.remainingPrincipalCents == ref.dueCents) continue;
      if (instCur == 0 || (instCur == ref.instCur && instTotal == ref.instTotal)) {
        used[j] = true;
        return ref;
      }
    }
    return null;
  }

  private static boolean banksCompatible(String a, String b) {
    if (a == null || a.isEmpty() || b == null || b.isEmpty()) return true;
    return a.equalsIgnoreCase(b);
  }

  private static long daysBetween(String isoA, String isoB) {
    try {
      return ChronoUnit.DAYS.between(LocalDate.parse(isoA), LocalDate.parse(isoB));
    } catch (Exception ex) {
      return 9999;
    }
  }

  /**
   * 3-Tier Deduplication + Conversion Pair Cancellation + Installment Reconciliation.
   */
  static ReconcileSummary reconcile(
      List<Item> rawItems,
      List<ExistingEntry> existing,
      Set<String> importedFingerprints,
      Set<String> skippedFullPlans) {
    ReconcileSummary summary = new ReconcileSummary();
    if (rawItems == null || rawItems.isEmpty()) return summary;
    List<ExistingEntry> safeExisting = existing == null ? Collections.emptyList() : existing;
    Set<String> safeImported =
        importedFingerprints == null ? Collections.emptySet() : importedFingerprints;
    Set<String> safeSkippedPlans =
        skippedFullPlans == null ? Collections.emptySet() : skippedFullPlans;

    // Ensure derived fields are populated on every item.
    for (Item item : rawItems) item.finalizeDerived();

    // Step 1: Detect and cancel +X / -X installment conversion pairs (Smart Pay / so goood / Flexi / U Plan).
    boolean[] cancelled = new boolean[rawItems.size()];
    for (int i = 0; i < rawItems.size(); i++) {
      if (cancelled[i]) continue;
      Item credit = rawItems.get(i);
      if (!credit.isCredit || credit.isPayment) continue;
      boolean looksConvert = isConversionReversal(credit.description);
      // Look for a matching positive charge with identical cents in the same statement.
      int chargeIdx = -1;
      for (int j = 0; j < rawItems.size(); j++) {
        if (i == j || cancelled[j]) continue;
        Item charge = rawItems.get(j);
        if (charge.isCredit || charge.isPayment || charge.instTotal > 0) continue;
        if (charge.cents != credit.cents) continue;
        if (looksConvert || merchantSimilarity(charge.description, credit.description) >= 0.45) {
          chargeIdx = j;
          break;
        }
      }
      if (chargeIdx >= 0) {
        // Confirm cancellation if credit looks like conversion OR an installment 1/N exists whose total ≈ cents.
        boolean hasInst = looksConvert;
        if (!hasInst) {
          for (int k = 0; k < rawItems.size(); k++) {
            Item inst = rawItems.get(k);
            if (inst.instCur == 1 && inst.instTotal >= 2) {
              long estFull = inst.cents * inst.instTotal;
              long diff = Math.abs(estFull - credit.cents);
              if (diff <= Math.max(1000L, Math.round(credit.cents * 0.03))) {
                hasInst = true;
                break;
              }
            }
          }
        }
        if (hasInst) {
          cancelled[i] = true;
          cancelled[chargeIdx] = true;
          summary.cancelledConvertCount++;
        }
      }
    }

    // Step 2: Assign deterministic per-occurrence fingerprints so duplicate same-day coffees remain distinct.
    Map<String, Integer> seqMap = new HashMap<>();
    for (int i = 0; i < rawItems.size(); i++) {
      if (cancelled[i]) continue;
      Item it = rawItems.get(i);
      String mk = merchantKey(it.description);
      if (mk.length() > 18) mk = mk.substring(0, 18);
        String baseKey =
            "pdf:"
                + it.bank
                + ":"
                + it.date
                + ":"
                + it.cents
                + ":"
                + mk
                + ":"
                + it.instCur
                + "/"
                + it.instTotal;
      int seq = seqMap.getOrDefault(baseKey, 0) + 1;
      seqMap.put(baseKey, seq);
      it.fingerprint = baseKey + "#" + seq;
    }

    // Step 3: 1-to-1 matching against existing entries & saved plans.
    boolean[] usedExisting = new boolean[safeExisting.size()];

    for (int i = 0; i < rawItems.size(); i++) {
      if (cancelled[i]) continue;
      Item it = rawItems.get(i);

      // Payment received or refund/cashback credit.
      if (it.isPayment || it.isCredit) {
        MatchResult mr =
            new MatchResult(it, STATUS_PAYMENT_OR_CREDIT, ACTION_SKIP, false);
          mr.reasonTh =
              it.isPayment ? "รายการชำระบิลบัตรเครดิต (คัดออก)" : "ยอดคืนเงิน / เครดิตเงินคืน";
        mr.reasonEn = it.isPayment ? "Card bill payment (excluded)" : "Refund / cashback credit";
        summary.results.add(mr);
        continue;
      }

      // Already imported from this/same PDF statement before.
      if (safeImported.contains(it.fingerprint)) {
        MatchResult mr = new MatchResult(it, STATUS_DUPLICATE, ACTION_SKIP, false);
        mr.reasonTh = "เคยนำเข้าจากใบแจ้งยอด PDF แล้ว";
        mr.reasonEn = "Already imported from PDF statement";
        summary.results.add(mr);
        continue;
      }

      // Installment 02/N..N/N whose full amount was already counted in month 1.
      if (it.instTotal >= 2 && safeSkippedPlans.contains(it.instPlanKey)) {
        MatchResult mr = new MatchResult(it, STATUS_INST_PLAN_SKIPPED, ACTION_SKIP, false);
        mr.reasonTh = "นับยอดเต็มไปแล้ว (ข้ามงวด " + it.instCur + "/" + it.instTotal + ")";
        mr.reasonEn = "Full amount already counted (skip " + it.instCur + "/" + it.instTotal + ")";
        summary.results.add(mr);
        continue;
      }

      // Installment 01/N: check if user already confirmed the full amount from notification/slip!
      if (it.instCur == 1 && it.instTotal >= 2) {
        long estFull = it.cents * it.instTotal;
        long tol = Math.max(1000L, Math.round(estFull * 0.03)); // ฿10 or 3%
        int fullIdx = -1;
        double bestSim = -1;
        for (int j = 0; j < safeExisting.size(); j++) {
          if (usedExisting[j]) continue;
          ExistingEntry e = safeExisting.get(j);
          if (!banksCompatible(it.bank, e.bank)) continue;
          if (Math.abs(e.cents - estFull) > tol) continue;
          long diffDays = daysBetween(e.date, it.date);
          if (diffDays < -7 || diffDays > 38) continue;
          double sim = merchantSimilarity(it.description, e.description);
          if (sim >= 0.35 || Math.abs(e.cents - estFull) <= 100) {
            if (sim > bestSim) {
              bestSim = sim;
              fullIdx = j;
            }
          }
        }
        if (fullIdx >= 0) {
          usedExisting[fullIdx] = true;
          MatchResult mr = new MatchResult(it, STATUS_INST_FULL_FOUND, ACTION_SKIP, false);
          mr.matched = safeExisting.get(fullIdx);
          mr.reasonTh =
              "พบยอดเต็มเดิม "
                  + formatBaht(mr.matched.cents)
                  + " ("
                  + mr.matched.description
                  + ") • ผ่อน "
                  + it.instCur
                  + "/"
                  + it.instTotal;
          mr.reasonEn =
              "Matches full entry "
                  + formatBaht(mr.matched.cents)
                  + " ("
                  + mr.matched.description
                  + ") • Installment "
                  + it.instCur
                  + "/"
                  + it.instTotal;
          summary.results.add(mr);
          continue;
        }
      }

      // Tier 1: Exact 1-to-1 Duplicate (exact amount + compatible bank + ±5 days for posting lag,
      // even when the PDF statement arrives 1-2 months after the paper receipt).
      int exactIdx = -1;
      double exactScore = -1;
      for (int j = 0; j < safeExisting.size(); j++) {
        if (usedExisting[j]) continue;
        ExistingEntry e = safeExisting.get(j);
        if (e.cents != it.cents) continue;
        if (!banksCompatible(it.bank, e.bank)) continue;
        long absDays = Math.abs(daysBetween(e.date, it.date));
        if (absDays > 5) continue;
        double sim = merchantSimilarity(it.description, e.description);
        boolean cardMethod = "บัตรเครดิต".equals(e.paymentMethod) || e.paymentMethod.isEmpty();
        // Exact amount within ±2 days on credit card matches even when receipt is Thai and PDF is English.
        if (sim >= 0.30 || (cardMethod && absDays <= 2)) {
          double score = sim * 10.0 - absDays + (cardMethod ? 2.0 : 0.0);
          if (score > exactScore) {
            exactScore = score;
            exactIdx = j;
          }
        }
      }
      if (exactIdx >= 0) {
        usedExisting[exactIdx] = true;
        MatchResult mr = new MatchResult(it, STATUS_DUPLICATE, ACTION_SKIP, false);
        mr.matched = safeExisting.get(exactIdx);
        mr.reasonTh =
            "ตรงกับ: "
                + mr.matched.description
                + " • "
                + mr.matched.date
                + " ["
                + mr.matched.groupName
                + "]";
        mr.reasonEn =
            "Matches: "
                + mr.matched.description
                + " • "
                + mr.matched.date
                + " ["
                + mr.matched.groupName
                + "]";
        summary.results.add(mr);
        continue;
      }

      // Tier 2: Near Duplicate (e.g. FX rate difference: ±5 days, same merchant, within 6% or ฿5).
      int nearIdx = -1;
      double nearScore = -1;
      long nearTol = Math.max(500L, Math.round(it.cents * 0.06));
      for (int j = 0; j < safeExisting.size(); j++) {
        if (usedExisting[j]) continue;
        ExistingEntry e = safeExisting.get(j);
        if (!banksCompatible(it.bank, e.bank)) continue;
        long absDays = Math.abs(daysBetween(e.date, it.date));
        if (absDays > 5) continue;
        long amtDiff = Math.abs(e.cents - it.cents);
        if (amtDiff == 0 || amtDiff > nearTol) continue;
        double sim = merchantSimilarity(it.description, e.description);
        if (sim >= 0.45) {
          double score = sim * 10.0 - absDays;
          if (score > nearScore) {
            nearScore = score;
            nearIdx = j;
          }
        }
      }
      if (nearIdx >= 0) {
        usedExisting[nearIdx] = true;
        MatchResult mr = new MatchResult(it, STATUS_NEAR_DUPLICATE, ACTION_SKIP, false);
        mr.matched = safeExisting.get(nearIdx);
        mr.reasonTh =
            "ยอดต่างเล็กน้อยกับ "
                + mr.matched.description
                + " (เดิม "
                + formatBaht(mr.matched.cents)
                + " → บิล "
                + formatBaht(it.cents)
                + ")";
        mr.reasonEn =
            "Slight difference vs "
                + mr.matched.description
                + " (was "
                + formatBaht(mr.matched.cents)
                + " → billed "
                + formatBaht(it.cents)
                + ")";
        summary.results.add(mr);
        continue;
      }

      // Tier 3: New entry!
      MatchResult mr = new MatchResult(it, STATUS_NEW, ACTION_ADD, true);
      if (it.instCur > 0 && it.instTotal >= 2) {
        mr.reasonTh = "ผ่อนงวดที่ " + it.instCur + "/" + it.instTotal;
        mr.reasonEn = "Installment " + it.instCur + "/" + it.instTotal;
      }
      summary.results.add(mr);
    }

    return summary;
  }

  /**
   * Layer 1 & Layer 3 Deduplication: finds the closest existing entry or pending slip
   * matching a receipt or slip by exact amount within ±3 days (or ±5 days for credit cards).
   */
  static ExistingEntry findDuplicateCandidate(
      String dateIso,
      long amountCents,
      String description,
      String paymentMethod,
      String excludeId,
      List<ExistingEntry> existing) {
    if (amountCents <= 0 || dateIso == null || dateIso.isEmpty() || existing == null) return null;
    boolean isCard = "บัตรเครดิต".equals(paymentMethod);
    long maxDays = isCard ? 5 : 3;
    ExistingEntry best = null;
    double bestScore = -1e9;
    for (ExistingEntry e : existing) {
      if (e == null || e.cents != amountCents) continue;
      if (excludeId != null && !excludeId.isEmpty() && excludeId.equals(e.id)) continue;
      long absDays = Math.abs(daysBetween(e.date, dateIso));
      if (absDays > maxDays) continue;
      double sim =
          (description == null || description.isEmpty() || e.description == null || e.description.isEmpty())
              ? 0.0
              : merchantSimilarity(description, e.description);
      // Same-day exact amount always flags; multi-day requires either card method or merchant similarity.
      if (absDays == 0 || sim >= 0.30 || (absDays <= 2 && (isCard || "บัตรเครดิต".equals(e.paymentMethod)))) {
        double score = sim * 10.0 - absDays * 2.0 + ("__slip__".equals(e.groupId) ? 0.5 : 1.0);
        if (score > bestScore) {
          bestScore = score;
          best = e;
        }
      }
    }
    return best;
  }

  private static String formatBaht(long cents) {
    return String.format(Locale.US, "฿%,.2f", cents / 100.0);
  }
}

}
