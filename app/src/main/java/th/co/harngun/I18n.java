package th.co.harngun;

final class I18n {
  static volatile boolean en;

  static String t(String th, String enText) {
    return en ? enText : th;
  }

  static String emptyOption() {
    return t("— ไม่ระบุ —", "— None —");
  }

  static String methodLabel(String value) {
    if (value == null || value.isEmpty()) return "";
    if (!en) return value;
    switch (value) {
      case "เงินสด":
        return "Cash";
      case "โอนเงิน":
        return "Bank transfer";
      case "บัตรเครดิต":
        return "Credit card";
      case "บัตรเดบิต":
        return "Debit card";
      case "กระเป๋าเงินดิจิทัล":
        return "E-wallet";
      case "อื่น ๆ":
        return "Other";
      default:
        return value;
    }
  }

  static String bankLabel(String value) {
    if (value == null || value.isEmpty()) return "";
    if (!en) return value;
    return "อื่น ๆ".equals(value) ? "Other" : value;
  }

  static String[] methodLabels(String[] values) {
    String[] out = new String[values.length];
    for (int i = 0; i < values.length; i++)
      out[i] = values[i].isEmpty() ? emptyOption() : methodLabel(values[i]);
    return out;
  }

  static String[] bankLabels(String[] values) {
    String[] out = new String[values.length];
    for (int i = 0; i < values.length; i++)
      out[i] = values[i].isEmpty() ? emptyOption() : bankLabel(values[i]);
    return out;
  }
}
