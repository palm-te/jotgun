package th.co.harngun;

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

  final List<String> names;

  Group(String[] values) {
    names = Arrays.asList(values);
  }

  final long[] costs = new long[5], net = new long[5];

  // Only expenses contribute to spending totals.
  boolean record(long amount, String payer, String split, String kind) {
    switch (kind) {
      case "transfer":
        if (!payer.equals(split) || !names.contains(payer)) throw new IllegalArgumentException();
        return false;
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
    String[] group = split.split(",");
    if (paid < 0
        || split.isEmpty()
        || new HashSet<>(Arrays.asList(group)).size() != group.length
        || repayment && (group.length != 1 || payer.equals(split)))
      throw new IllegalArgumentException();
    net[paid] += amount;
    for (int i = 0; i < group.length; i++) {
      int who = names.indexOf(group[i]);
      if (who < 0) throw new IllegalArgumentException();
      long part = amount / group.length + (i < amount % group.length ? 1 : 0);
      if (!repayment) costs[who] += part;
      net[who] -= part;
    }
  }

  // Exact split share for one member (or full amount when member is null/empty).
  static long shareOf(long amount, String split, String member) {
    if (amount <= 0 || split == null || split.isEmpty()) return 0;
    if (member == null || member.isEmpty()) return amount;
    String[] group = split.split(",");
    for (int i = 0; i < group.length; i++) {
      if (member.equals(group[i])) {
        return amount / group.length + (i < amount % group.length ? 1 : 0);
      }
    }
    return 0;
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
