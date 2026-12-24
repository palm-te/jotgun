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

  static boolean scbAlbum(String album) {
    return album != null
        && album.trim().matches("(?i)scb(?:[ _.-]*(?:easy|slips?|bank|payment|transfer))*");
  }

  static boolean candidate(boolean trustedFolder, String amt, String bank, String text) {
    return trustedFolder
        || (!amt.isEmpty()
            && (!bank.isEmpty()
                || text.matches(
                    "(?is).*(โอน|ธนาคาร|รายการ|พร้อมเพย์|ชำระ|transfer|successful|bank|transaction|amount).*")));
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

  static String destination(String text) {
    // For two account blocks, take the recipient, never just the sender.
    String[] lines = text.split("\\n");
    Pattern masked = Pattern.compile("(?i)[x*•]{2,}[-\\s0-9x*•]*\\d[-\\s0-9x*•]*");
    int count = 0;
    String candidate = "";
    for (int i = 0; i < lines.length; i++) {
      Matcher account = masked.matcher(lines[i]);
      if (!account.find()) continue;
      count++;
      String digits = account.group().replaceAll("\\D", "");
      String name = lines[i].substring(0, account.start()).trim();
      if (name.isEmpty() && i > 0) name = lines[i - 1].trim();
      String bank = i + 1 < lines.length ? bank(lines[i + 1]) : "";
      candidate =
          digits.length() >= 3 && name.matches(".*\\p{L}.*")
              ? name + " • " + (bank.isEmpty() ? "" : bank + " ") + digits
              : "";
    }
    if (count == 2 && !candidate.isEmpty()) return candidate;
    Matcher label =
        Pattern.compile(
                "(?im)^\\s*(?:ผู้รับ(?:เงิน)?|โอนไปยัง|ไปยัง|recipient\\b|to\\b)[ \\t:：]*\\n"
                    + "?[ \\t]*([^\\n"
                    + "]{2,100})")
            .matcher(text);
    if (label.find() && label.group(1).matches(".*\\p{L}.*")) return label.group(1).trim();
    return "";
  }

  static String destinationKey(String value) {
    return value.toLowerCase(Locale.ROOT).replaceAll("[\\s\\u200B\\u00a0]+", "");
  }
}
