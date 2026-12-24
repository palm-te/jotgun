package th.co.harngun;

import java.io.*;

public class OcrScores {
  public static void main(String[] args) throws Exception {
    BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
    int[] hits = new int[5], wrong = new int[5];
    int total = 0;
    for (String row; (row = br.readLine()) != null; ) {
      String[] data = row.split("\t", -1);
      String result = "";
      total++;
      for (int i = 0; i < 5; i++) {
        String d = i == 4 ? result : Rules.date(data[i + 1]);
        if (i < 3 && result.isEmpty()) result = d;
        if (d.equals(data[0])) hits[i]++;
        else if (!d.isEmpty()) wrong[i]++;
      }
    }
    System.out.println(total + " samples: auto, sparse, line, Thai line, auto + sparse + line");
    System.out.println("correct " + java.util.Arrays.toString(hits));
    System.out.println("incorrect non-empty " + java.util.Arrays.toString(wrong));
  }
}
