package th.co.harngun;

import java.math.BigDecimal;
import java.util.*;

final class Group {
  // Only rebase additions. Never resurrect a removed name or overwrite a reorder.
  static List<String> mergeAdditions(
      List<String> base, List<String> proposed, List<String> latest) {
    List<String> retained = new ArrayList<>(proposed);
    retained.retainAll(base);
    if (!retained.equals(base)) return null;
    LinkedHashSet<String> merged = new LinkedHashSet<>(latest);
    for (String name : proposed) if (!base.contains(name)) merged.add(name);
    return new ArrayList<>(merged);
  }

  static boolean isCustomSplit(String split) {
    return split != null && split.indexOf('=') >= 0;
  }

  static List<String> splitMembers(String split) {
    List<String> out = new ArrayList<>();
    if (split == null || split.trim().isEmpty()) return out;
    for (String raw : split.split(",")) {
      String part = raw.trim();
      if (part.isEmpty()) continue;
      int eq = part.lastIndexOf('=');
      String name = eq >= 0 ? part.substring(0, eq).trim() : part;
      if (!name.isEmpty()) out.add(name);
    }
    return out;
  }

  /**
   * Parses either an equal split ("Palm,Kun") or an explicit custom split
   * ("Palm=300.00,Kun=200.00") into cent-exact per-member shares summing to {@code amount}.
   * Returns null if malformed, duplicated, non-positive, or sum != amount.
   */
  static Map<String, Long> parseSplitShares(long amount, String split) {
    if (amount <= 0 || split == null || split.trim().isEmpty()) return null;
    String[] parts = split.split(",");
    LinkedHashMap<String, Long> out = new LinkedHashMap<>();
    if (isCustomSplit(split)) {
      long sum = 0;
      for (String raw : parts) {
        String p = raw.trim();
        int eq = p.lastIndexOf('=');
        if (eq <= 0 || eq >= p.length() - 1) return null;
        String name = p.substring(0, eq).trim();
        String amtStr = p.substring(eq + 1).trim();
        if (name.isEmpty() || out.containsKey(name)) return null;
        if (!amtStr.matches("\\d+(?:\\.\\d{1,2})?")) return null;
        long cents;
        try {
          cents = new BigDecimal(amtStr).movePointRight(2).longValueExact();
        } catch (Exception ex) {
          return null;
        }
        if (cents <= 0) return null;
        out.put(name, cents);
        sum += cents;
      }
      if (out.isEmpty() || sum != amount) return null;
      return out;
    }
    List<String> members = new ArrayList<>();
    for (String raw : parts) {
      String name = raw.trim();
      if (name.isEmpty() || out.containsKey(name)) return null;
      out.put(name, 0L);
      members.add(name);
    }
    if (members.isEmpty()) return null;
    int n = members.size();
    for (int i = 0; i < n; i++) {
      long part = amount / n + (i < amount % n ? 1 : 0);
      out.put(members.get(i), part);
    }
    return out;
  }

  /**
   * Formats explicit per-member shares as "Palm=300.00,Kun=200.00". If only one member has a
   * positive share, returns just that member name ("Palm") for clean single-person compatibility.
   */
  static String formatCustomSplit(Map<String, Long> shares, List<String> order) {
    if (shares == null || shares.isEmpty()) return "";
    List<String> keys = new ArrayList<>();
    if (order != null) {
      for (String m : order) {
        Long v = shares.get(m);
        if (v != null && v > 0) keys.add(m);
      }
    }
    for (Map.Entry<String, Long> e : shares.entrySet()) {
      if (e.getValue() != null && e.getValue() > 0 && !keys.contains(e.getKey()))
        keys.add(e.getKey());
    }
    if (keys.isEmpty()) return "";
    if (keys.size() == 1) return keys.get(0);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < keys.size(); i++) {
      if (i > 0) sb.append(',');
      String m = keys.get(i);
      sb.append(m).append('=').append(BigDecimal.valueOf(shares.get(m), 2).toPlainString());
    }
    return sb.toString();
  }

  /**
   * Converts percentage shares (summing to 100%) into cent-exact amounts summing to totalCents
   * via the largest-remainder method.
   */
  static long[] splitByPercent(long totalCents, double[] percents) {
    if (totalCents <= 0 || percents == null || percents.length == 0) return null;
    double sumPct = 0;
    for (double p : percents) {
      if (Double.isNaN(p) || Double.isInfinite(p) || p < 0) return null;
      sumPct += p;
    }
    if (Math.abs(sumPct - 100.0) > 0.05) return null;
    return distributeByWeights(totalCents, percents);
  }

  /**
   * Computes final per-member shares when each member has a personal subtotal and the remaining
   * balance (totalCents - sum(personalCents), e.g. SC/VAT or shared dishes) is distributed either
   * proportionally to personal subtotals or equally among all selected members.
   */
  static long[] splitByItemsAndShared(
      long totalCents, long[] personalCents, boolean proportional) {
    if (totalCents <= 0 || personalCents == null || personalCents.length == 0) return null;
    int n = personalCents.length;
    long personalSum = 0;
    for (long c : personalCents) {
      if (c < 0) return null;
      personalSum += c;
    }
    if (personalSum > totalCents) return null;
    long shared = totalCents - personalSum;
    long[] out = Arrays.copyOf(personalCents, n);
    if (shared == 0) return out;
    if (proportional && personalSum > 0) {
      double[] weights = new double[n];
      for (int i = 0; i < n; i++) weights[i] = personalCents[i];
      long[] add = distributeByWeights(shared, weights);
      if (add == null) return null;
      for (int i = 0; i < n; i++) out[i] += add[i];
    } else {
      for (int i = 0; i < n; i++) {
        out[i] += shared / n + (i < shared % n ? 1 : 0);
      }
    }
    return out;
  }

  private static long[] distributeByWeights(long totalCents, double[] weights) {
    int n = weights.length;
    double sumW = 0;
    for (double w : weights) sumW += w;
    if (sumW <= 0) return null;
    long[] out = new long[n];
    double[] frac = new double[n];
    long floorSum = 0;
    for (int i = 0; i < n; i++) {
      double exact = (totalCents * weights[i]) / sumW;
      long fl = (long) Math.floor(exact);
      out[i] = fl;
      frac[i] = exact - fl;
      floorSum += fl;
    }
    long rem = totalCents - floorSum;
    Integer[] idx = new Integer[n];
    for (int i = 0; i < n; i++) idx[i] = i;
    Arrays.sort(
        idx,
        (a, b) -> {
          int cmp = Double.compare(frac[b], frac[a]);
          return cmp != 0 ? cmp : Integer.compare(a, b);
        });
    for (int k = 0; k < rem && k < n; k++) out[idx[k]] += 1;
    return out;
  }

  /**
   * Proportionally rescales a custom split string (e.g. "Palm=650.00,Kun=470.00")
   * when the entry's total amount changes (e.g. foreign-currency credit card FX update).
   * Returns the original split unchanged if it is not a custom split.
   */
  static String rescaleCustomSplit(String split, long oldTotalCents, long newTotalCents) {
    if (split == null || !isCustomSplit(split) || newTotalCents <= 0) return split;
    Map<String, Long> parsed = parseSplitShares(oldTotalCents > 0 ? oldTotalCents : 0, split);
    if (parsed == null || parsed.isEmpty()) {
      // Fallback: parse weights directly even if oldTotalCents didn't match.
      parsed = new LinkedHashMap<>();
      for (String raw : split.split(",")) {
        String p = raw.trim();
        int eq = p.lastIndexOf('=');
        if (eq <= 0 || eq >= p.length() - 1) return split;
        String nm = p.substring(0, eq).trim();
        long c = Rules.cents(p.substring(eq + 1).trim());
        if (c > 0) parsed.put(nm, c);
      }
      if (parsed.isEmpty()) return split;
    }
    List<String> order = new ArrayList<>(parsed.keySet());
    double[] weights = new double[order.size()];
    for (int i = 0; i < order.size(); i++) {
      weights[i] = parsed.get(order.get(i));
    }
    long[] scaled = distributeByWeights(newTotalCents, weights);
    if (scaled == null) return split;
    Map<String, Long> next = new LinkedHashMap<>();
    for (int i = 0; i < order.size(); i++) {
      if (scaled[i] > 0) next.put(order.get(i), scaled[i]);
    }
    return formatCustomSplit(next, order);
  }

  final List<String> names;

  Group(String[] values) {
    names = Arrays.asList(values);
  }

  final long[] costs = new long[5], net = new long[5], incomes = new long[5];

  // Only expenses contribute to spending totals.
  boolean record(long amount, String payer, String split, String kind) {
    switch (kind) {
      case "transfer":
        if (isCustomSplit(split) || !payer.equals(split) || !names.contains(payer))
          throw new IllegalArgumentException();
        return false;
      case "income":
        if (amount <= 0 || isCustomSplit(split) || !payer.equals(split) || !names.contains(payer))
          throw new IllegalArgumentException();
        incomes[names.indexOf(payer)] += amount;
        return false;
      case "opening":
      case "settlement":
        add(amount, payer, split, true);
        return false;
      case "expense":
        add(amount, payer, split, false);
        return true;
      default:
        throw new IllegalArgumentException();
    }
  }

  void add(long amount, String payer, String split, boolean repayment) {
    int paid = names.indexOf(payer);
    if (paid < 0 || split == null || split.isEmpty()) throw new IllegalArgumentException();
    if (repayment && (isCustomSplit(split) || split.contains(",") || payer.equals(split)))
      throw new IllegalArgumentException();
    Map<String, Long> shares = parseSplitShares(amount, split);
    if (shares == null || shares.isEmpty()) throw new IllegalArgumentException();
    // Validate all member names before mutating balances.
    for (String member : shares.keySet()) {
      if (names.indexOf(member) < 0) throw new IllegalArgumentException();
    }
    net[paid] += amount;
    for (Map.Entry<String, Long> e : shares.entrySet()) {
      int who = names.indexOf(e.getKey());
      long part = e.getValue();
      if (!repayment) costs[who] += part;
      net[who] -= part;
    }
  }

  // Exact split share for one member (or full amount when member is null/empty).
  static long shareOf(long amount, String split, String member) {
    if (amount <= 0 || split == null || split.isEmpty()) return 0;
    if (member == null || member.isEmpty()) return amount;
    Map<String, Long> shares = parseSplitShares(amount, split);
    if (shares == null) return 0;
    Long part = shares.get(member);
    return part == null ? 0 : part;
  }

  // Exact income for one member (or full amount when member is null/empty).
  static long incomeOf(long amount, String paidBy, String member) {
    if (amount <= 0 || paidBy == null || paidBy.isEmpty()) return 0;
    if (member == null || member.isEmpty()) return amount;
    return paidBy.equals(member) ? amount : 0;
  }

  List<long[]> transfers() {
    long[] left = net.clone();
    List<long[]> result = new ArrayList<>();
    for (int from = 0; from < 5; from++)
      for (int to = 0; to < 5; to++)
        if (left[from] < 0 && left[to] > 0) {
          long amount = Math.min(-left[from], left[to]);
          result.add(new long[] {from, to, amount});
          left[from] += amount;
          left[to] -= amount;
        }
    return result;
  }
}
