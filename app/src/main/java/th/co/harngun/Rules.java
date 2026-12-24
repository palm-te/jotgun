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
    "กสิกรไทย|kasikorn|kbank|k\\s*plus",
    "ไทยพาณิชย์|siam commercial|scb",
    "กรุงไทย|krungthai|krung thai|ktb",
    "ธนาคารกรุงเทพ|bangkok bank|bbl",
    "กรุงศรี|krungsri|bay",
    "ทหารไทยธนชาต|ทีทีบี|ttb",
    "ออมสิน|gsb",
    "ธ\\.?ก\\.?ส\\.?|baac",
    "ยูโอบี|uob",
    "ซีไอเอ็มบี|cimb",
    "เกียรตินาคิน|kkp"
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

  static long share(long n, String split) {
    return split.equals("A") ? n : split.equals("HALF") ? (n + 1) / 2 : 0;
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

  static String date(String t) {
    String[] months = "ม.ค. ก.พ. มี.ค. เม.ย. พ.ค. มิ.ย. ก.ค. ส.ค. ก.ย. ต.ค. พ.ย. ธ.ค.".split(" ");
    for (int i = 0; i < 12; i++) t = t.replace(months[i], "/" + (i + 1) + "/");
    Matcher m =
        Pattern.compile("\\b(\\d{1,4})\\s*[-/]\\s*(\\d{1,2})\\s*[-/]\\s*(\\d{2,4})\\b").matcher(t);
    if (m.find())
      try {
        boolean iso = m.group(1).length() == 4;
        int y = Integer.parseInt(m.group(iso ? 1 : 3));
        if (y < 100) y += 2500;
        return LocalDate.of(
                y > 2400 ? y - 543 : y,
                Integer.parseInt(m.group(2)),
                Integer.parseInt(m.group(iso ? 3 : 1)))
            .toString();
      } catch (Exception ignored) {
      }
    return "";
  }
}
