package th.co.harngun;

import static java.util.Arrays.asList;

public class RulesTest {
  static int count;

  static void eq(Object wanted, Object got) {
    count++;
    if (!wanted.equals(got)) throw new AssertionError(wanted + " vs " + got);
  }

  public static void main(String[] args) {
    eq(
        asList("อาหาร", "รถ", "บ้าน"),
        Group.mergeAdditions(asList("อาหาร"), asList("อาหาร", "บ้าน"), asList("อาหาร", "รถ")));
    eq(
        asList("อาหาร", "บ้าน", "รถ"),
        Group.mergeAdditions(asList("อาหาร"), asList("อาหาร", "รถ"), asList("อาหาร", "บ้าน")));
    eq(
        asList("อาหาร", "รถ"),
        Group.mergeAdditions(asList("อาหาร"), asList("อาหาร", "รถ"), asList("อาหาร", "รถ")));
    eq(asList("รถ", "บ้าน"), Group.mergeAdditions(asList(), asList("บ้าน"), asList("รถ")));
    eq(
        asList("รถ", "บ้าน"),
        Group.mergeAdditions(asList("อาหาร"), asList("อาหาร", "บ้าน"), asList("รถ")));
    eq(true, Group.mergeAdditions(asList("อาหาร"), asList("บ้าน"), asList("รถ")) == null);
    eq(
        true,
        Group.mergeAdditions(
                asList("รถ", "บ้าน"), asList("บ้าน", "รถ"), asList("รถ", "บ้าน", "อาหาร"))
            == null);
    for (String time : new String[] {"9:14 AM", "4:26 PM", "4:28 PM"})
      eq("2026-12-22", Rules.date("Payment successful\n22 Dec 26, " + time));
    eq("2026-12-22", Rules.date("22DEC26"));
    eq("", Rules.date("31 Feb 26"));
    eq("", Rules.date("22 Dec 261"));
    eq(true, Rules.scbAlbum("SCB"));
    eq(true, Rules.scbAlbum("SCB Easy"));
    eq(true, Rules.scbAlbum("SCB_Slips"));
    eq(false, Rules.scbAlbum("NotSCB"));
    eq(false, Rules.scbAlbum(null));
    eq(true, Rules.candidate(true, "", "", ""));
    eq(false, Rules.candidate(false, "", "", ""));
    eq(true, Rules.candidate(false, "12.00", "", "ชำระเงิน"));
    eq("SCB", Rules.bank("SCB EASY"));
    eq("ttb", Rules.bank("T T B"));
    eq("KTB", Rules.bank("Krungthai NEXT"));
    eq("KBank", Rules.bank("K PLUS"));
    eq("KKP", Rules.bank("Kiatnakin Phatra"));
    eq("BAAC", Rules.bank("ธ.ก.ส."));
    eq("BAAC", Rules.bank("ธกศ"));
    eq("GSB", Rules.bank("MyMo"));
    eq("2026-12-17", Rules.date("17 Dec 2026 09:29"));
    eq("2026-09-07", Rules.date("7-September-2026"));
    eq("", Rules.date("31 Apr 2026"));
    eq("KBank", Rules.bank("จาก ธนาคารกสิกรไทย\nถึง ธนาคารกรุงไทย"));
    eq("SCB", Rules.bank("From: SCB\nTo: KBank"));
    eq("", Rules.bank("Transfer successful\nTo: SCB"));
    eq("", Rules.bank("จาก KTB SCB\nถึง KBank"));
    eq("", Rules.bank("โอนเงินสำเร็จ\nผู้รับ ธนาคารกรุงเทพ"));
    eq("", Rules.bank("ผู้รับ SCB"));
    eq("", Rules.bank("โอนไปยัง KBank"));
    eq("GSB", Rules.bank("ธนาคารต้นทาง ออมสิน\nบัญชีปลายทาง ธนาคารกรุงเทพ"));
    eq("BBL", Rules.bank("Bangkok Bank\nTransfer successful"));
    eq("ttb", Rules.bank("จากบัญชี ttb\nไปยัง UOB"));
    eq("KTB", Rules.bank("K PLUS\nบัญชีต้นทาง กรุงไทย\nผู้รับ SCB"));
    eq("Sheet", Rules.source("Sheet", false));
    eq("Slip", Rules.source("Slip", false));
    eq("Slip", Rules.source("", true));
    eq("App", Rules.source("", false));
    eq("1250.50", Rules.amount("จำนวนเงิน 1,250.50 บาท\nค่าธรรมเนียม 0.00"));
    eq("2026-10-06", Rules.date("6 ต.ค. 2569"));
    String[] users = {"ปาล์ม", "เมย์", "ฝน", "โอ๊ต", "อาร์ต"};
    Group g = new Group(users);
    g.add(101, "ปาล์ม", "ปาล์ม,เมย์", false);
    eq(51L, g.costs[0]);
    eq(50L, g.costs[1]);
    g.add(50, "เมย์", "ปาล์ม", true);
    eq(0, g.transfers().size());
    g.add(10001, "โอ๊ต", "ปาล์ม,ฝน,อาร์ต", false);
    eq(3334L, g.net[0] * -1);
    eq(3334L, g.costs[2]);
    eq(3333L, g.costs[4]);
    eq(10001L, g.net[3]);
    eq(3, g.transfers().size());
    g.add(3333, "อาร์ต", "โอ๊ต", true);
    eq(0L, g.net[4]);
    eq(6668L, g.net[3]);
    for (int mask = 1; mask <= 31; mask++) {
      String ids = "";
      for (int i = 0; i < 5; i++)
        if ((mask & (1 << i)) != 0) ids += (ids.isEmpty() ? "" : ",") + users[i];
      Group test = new Group(users);
      test.add(10003, "อาร์ต", ids, false);
      eq(10003L, java.util.Arrays.stream(test.costs).sum());
      eq(0L, java.util.Arrays.stream(test.net).sum());
      for (long[] tr : test.transfers())
        test.add(tr[2], users[(int) tr[0]], users[(int) tr[1]], true);
      eq(0, test.transfers().size());
    }
    long[] beforeNet = g.net.clone(), beforeCosts = g.costs.clone();
    eq(false, g.record(250000, "เมย์", "เมย์", "transfer"));
    eq(true, java.util.Arrays.equals(beforeNet, g.net));
    eq(true, java.util.Arrays.equals(beforeCosts, g.costs));
    try {
      g.record(500, "ฝน", "เมย์", "transfer");
      throw new AssertionError("different recipient accepted");
    } catch (IllegalArgumentException expected) {
    }
    eq("2026-12-17", Rules.date("17 ธ.ค. 69, 09:29 น."));
    eq("2026-12-17", Rules.date("๑๗ ธ . ค ๖๙, 09:29 น."));
    eq("2026-12-17", Rules.date("17 ธันวาคม พ.ศ. 2569"));
    eq("2026-12-17", Rules.date("17ธค69"));
    eq("", Rules.date("31 ก.พ. 69"));
    eq(
        "ร้านตัวอย่าง • KKP 1234",
        Rules.destination("ต้นทาง\nXXX-X-XX987-6\nttb\nร้านตัวอย่าง\nXXX-X-XX123-4\nKKP"));
    eq("", Rules.destination("ผู้โอน\nXXX-X-XX987-6\nttb"));
    eq("ร้านกาแฟ", Rules.destination("ผู้รับเงิน: ร้านกาแฟ"));
    eq(
        "นาย สมชาย ใจดี • KBank 4321",
        Rules.destination("นาย ผู้โอน\nXXX-X-XX987-6\nSCB\nนาย สมชาย ใจดี\nธนาคารกสิกรไทย\nXXX-X-XX432-1"));
    eq(
        "Cafe Amazon",
        Rules.destination(
            "โอนเงินสำเร็จ\nนาย ผู้โอน\nXXX-X-XX987-6\nSCB\nCafe Amazon\nBiller ID : 010753600031501\nจำนวนเงิน 120.00 บาท"));
    eq(
        "ร้านก๋วยเตี๋ยวเรือ",
        Rules.destination(
            "นาย ผู้โอน\nXXX-X-XX987-6\nธนาคารกรุงไทย\nร้านก๋วยเตี๋ยวเรือ\nพร้อมเพย์\nรหัสร้านค้า 1234567890\nจำนวนเงิน 85.00"));
    eq(
        "7-Eleven",
        Rules.destination("จ่ายบิลสำเร็จ\nนาย ผู้โอน\nxxx-x-xx111-2\nKBank\nชำระให้\n\n7-Eleven\nจำนวนเงิน 55.00"));
    eq(
        "Lotus Fresh",
        Rules.destination("นาย ผู้โอน\nXXX-X-XX987-6\nttb\nLotus Fresh\nจำนวนเงิน 350.00 บาท"));
    eq(Rules.destinationKey("Cafe One"), Rules.destinationKey("CAFE  ONE"));
    for (String album :
        new String[] {
          "K PLUS",
          "KPlus",
          "MAKE by KBank",
          "MAKE",
          "SCB Easy",
          "ttb touch",
          "Krungthai NEXT",
          "Bangkok Bank",
          "BualuangM",
          "KMA",
          "Krungsri",
          "Kept",
          "MyMo",
          "GSB",
          "BAAC Mobile",
          "UOB TMRW",
          "CIMB Thai",
          "KKP MOBILE",
          "Dime!",
          "GHB ALL GEN",
          "LHB You",
          "TISCO My Wealth",
          "TrueMoney",
          "Slips",
          "สลิปโอนเงิน"
        }) eq(true, Rules.bankAlbum(album, null));
    eq(true, Rules.bankAlbum("2026", "Pictures/K PLUS/2026/"));
    eq(true, Rules.bankAlbum("Receipts", "DCIM/ttb touch/"));
    for (String nonBank :
        new String[] {"Camera", "Screenshots", "Download", "LINE", "Pictures", "Makeup", "NotSCB"})
      eq(false, Rules.bankAlbum(nonBank, "Pictures/" + nonBank + "/"));
    eq(true, Rules.candidate(false, "85.00", "", "85.00 บาท"));
    eq(true, Rules.candidate(false, "120.00", "", "PromptPay 120.00"));
    System.out.println(count + " passed");
  }
}
