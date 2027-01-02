package th.co.harngun;

import th.co.harngun.Rules.Statements;

import static java.util.Arrays.asList;

public class RulesTest {
  static int count;

  static void eq(Object wanted, Object got) {
    count++;
    if (!wanted.equals(got)) throw new AssertionError(wanted + " vs " + got);
  }

  public static void main(String[] args) {
    eq("16:26", Rules.timeOf("22 Dec 26, 4:26 PM"));
    eq("00:01",Rules.timeOf("12:01 AM"));
    eq("", Rules.timeOf("25:76"));
    eq("ABCD123456",Rules.reference("Transaction ID: abcd123456"));
    eq("123456789",Rules.reference("รหัสอ้างอิง: 123456789"));
    eq("",Rules.reference("Merchant ID: 123456789"));
    String firstSlip=Rules.slipId("photo-a","ttb","ABCD123456","2026-12-22","16:26","195.00","Test Cafe");
    eq(true,firstSlip.length()<=100 && firstSlip.matches("[a-z0-9_]+"));
    eq(true,Rules.sameSlip(firstSlip,Rules.slipId("photo-a","SCB","","","","","")));
    eq(true,Rules.sameSlip(firstSlip,Rules.slipId("photo-b","ttb","abcd123456","","","","")));
    eq(true,Rules.sameSlip(firstSlip,Rules.slipId("photo-c","ttb","","2026-12-22","16:26","195.00","testcafe")));
    eq(false,Rules.sameSlip(firstSlip,Rules.slipId("photo-d","ttb","","2026-12-22","16:28","195.00","testcafe")));
    eq(false,Rules.sameSlip(firstSlip,"manual-id"));
    eq(false,Rules.sameSlip("sl_abc_0_0","sl_def_0_0"));
    Group opening = new Group(new String[]{"Alice","Bob"});
    eq(false,opening.record(50000L,"Alice","Bob","opening"));
    eq(0L,opening.costs[1]); eq(50000L,opening.net[0]); eq(-50000L,opening.net[1]);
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
    eq(true, Rules.candidate(false, "12.00", "", "ชำระเงินสำเร็จ 12.00 บาท"));
    eq(false, Rules.candidate(false, "12.00", "", "ชำระเงิน"));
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
    // Screenshot false-positive rejection vs real bank slip acceptance
    eq(false, Rules.candidate(false, "85.00", "", "85.00 บาท"));
    eq(false, Rules.candidate(false, "120.00", "", "จดกัน ยอดรอเคลียร์ 120.00 บาท"));
    eq(false, Rules.candidate(false, "199.00", "", "เพิ่มลงรถเข็น 199.00 บาท"));
    eq(false, Rules.candidate(false, "15420.00", "KBank", "K PLUS ยอดเงินที่ใช้ได้ 15,420.00"));
    eq(true, Rules.candidate(false, "120.00", "", "PromptPay 120.00"));
    eq(true, Rules.candidate(false, "450.00", "KBank", "โอนเงินสำเร็จ 450.00 บาท 02 ม.ค. 70 14:22"));
    eq(true, Rules.candidate(false, "320.00", "SCB", "SCB โอนเงิน xxx-x-x1234-x 14:05 320.00"));

    // Credit card bill-payment slip detection
    eq(true, Rules.isCreditCardBillPayment("บัตรเครดิตกสิกรไทย", ""));
    eq(true, Rules.isCreditCardBillPayment("KTC Credit Card", ""));
    eq(true, Rules.isCreditCardBillPayment("ttb credit card", ""));
    eq(true, Rules.isCreditCardBillPayment("Krungsri First Choice", ""));
    eq(false, Rules.isCreditCardBillPayment("Starbucks Coffee", "กาแฟ"));

    // Card issuer detection & Sheets bank mapping
    eq("KBank", Statements.detectCardIssuer("KASIKORNBANK Credit Card Statement", "stmt.pdf"));
    eq("KTC", Statements.detectCardIssuer("Krungthai Card Public Company Limited", "ktc_dec.pdf"));
    eq("ttb", Statements.detectCardIssuer("TMBThanachart Bank so goood", "ttb.pdf"));
    eq("Krungsri", Statements.detectCardIssuer("Krungsri Credit Card UCHOOSE", "bay.pdf"));
    eq("KBank", Statements.issuerToBank("KBank"));
    eq("KTB", Statements.issuerToBank("KTC"));
    eq("ttb", Statements.issuerToBank("ttb"));
    eq("BAY", Statements.issuerToBank("Krungsri"));

    // Installment tag parsing
    int[] inst1 = Statements.parseInstallment("APPLE STORE BANGKOK (IPP 01/10)");
    eq(true, inst1 != null && inst1[0] == 1 && inst1[1] == 10);
    int[] inst2 = Statements.parseInstallment("SHOPEE งวดที่ 2/6");
    eq(true, inst2 != null && inst2[0] == 2 && inst2[1] == 6);
    int[] inst3 = Statements.parseInstallment("LAZADA SO GOOOD 01/03");
    eq(true, inst3 != null && inst3[0] == 1 && inst3[1] == 3);
    eq(true, Statements.parseInstallment("STARBUCKS COFFEE 15/12/26") == null);

    // Offline PDF text parser (KBank / ttb / KTC / Krungsri style rows)
    String sampleStmt =
        "TMBThanachart Bank (ttb) Credit Card Statement\n"
            + "Statement Date 25/12/2026\n"
            + "Previous Balance 10,000.00\n"
            + "10/12/26 11/12/26 PAYMENT RECEIVED - THANK YOU 10,000.00 CR\n"
            + "15/12/26 16/12/26 STARBUCKS COFFEE THAILAND 165.00\n"
            + "15/12/26 16/12/26 STARBUCKS COFFEE THAILAND 165.00\n"
            + "16/12/26 17/12/26 UNIQLO TOKYO JPY 1,028.00\n"
            + "18/12/26 19/12/26 APPLE STORE BANGKOK (IPP 01/10) 3,000.00\n"
            + "20/12/26 20/12/26 CENTRAL DEPARTMENT STORE 6,000.00\n"
            + "20/12/26 20/12/26 SO GOOOD CONVERTED TO IPP 6,000.00 CR\n"
            + "20/12/26 20/12/26 CENTRAL DEPARTMENT STORE SO GOOOD 01/03 2,000.00\n"
            + "Total New Balance 16,358.00\n";
    java.util.List<Statements.Item> parsedStmt = Statements.parseOfflineText(sampleStmt, "ttb_dec.pdf", 2026);
    eq(8, parsedStmt.size());
    eq("2026-12-15", parsedStmt.get(1).date);
    eq(16500L, parsedStmt.get(1).cents);
    eq("ttb", parsedStmt.get(1).bank);
    eq(true, parsedStmt.get(0).isPayment);

    // 3-Tier Deduplication + Conversion Pair Cancellation + Installment Reconciliation
    java.util.List<Statements.ExistingEntry> existing =
        asList(
            new Statements.ExistingEntry("e1", "g1", "กลุ่มหลัก", "2026-12-15", 16500L, "Starbucks", "ttb", "บัตรเครดิต", ""),
            new Statements.ExistingEntry("e2", "g1", "กลุ่มหลัก", "2026-12-16", 100000L, "UNIQLO TOKYO", "ttb", "บัตรเครดิต", ""),
            new Statements.ExistingEntry("e3", "g1", "กลุ่มหลัก", "2026-12-18", 3000000L, "Apple Store", "ttb", "บัตรเครดิต", ""));
    Statements.ReconcileSummary rec =
        Statements.reconcile(parsedStmt, existing, java.util.Collections.emptySet(), java.util.Collections.emptySet());
    // Conversion pair (+6000 / -6000 SO GOOOD) should be auto-cancelled!
    eq(1, rec.cancelledConvertCount);
    eq(6, rec.results.size());
    // 0: Payment Received -> excluded
    eq(Statements.STATUS_PAYMENT_OR_CREDIT, rec.results.get(0).status);
    // 1: First Starbucks 165 -> 1-to-1 DUPLICATE
    eq(Statements.STATUS_DUPLICATE, rec.results.get(1).status);
    // 2: Second same-day Starbucks 165 -> NEW (strict 1-to-1 matching!)
    eq(Statements.STATUS_NEW, rec.results.get(2).status);
    // 3: UNIQLO 1028 vs 1000 (2.8% FX diff) -> NEAR_DUPLICATE
    eq(Statements.STATUS_NEAR_DUPLICATE, rec.results.get(3).status);
    // 4: APPLE STORE IPP 01/10 (3,000) vs existing full 30,000 -> INST_FULL_FOUND
    eq(Statements.STATUS_INST_FULL_FOUND, rec.results.get(4).status);
    eq("e3", rec.results.get(4).matched.id);
    // 5: CENTRAL SO GOOOD 01/03 (2,000) -> NEW (conversion pair cancelled cleanly!)
    eq(Statements.STATUS_NEW, rec.results.get(5).status);

    // Month 2 installment (02/10) auto-skips when plan was marked "full counted"
    String applePlanKey = rec.results.get(4).item.instPlanKey;
    Statements.Item month2 =
        new Statements.Item("2027-01-18", "APPLE STORE BANGKOK (IPP 02/10)", 300000L, "ttb", "ttb", "", false, false, 2, 10);
    Statements.ReconcileSummary rec2 =
        Statements.reconcile(asList(month2), java.util.Collections.emptyList(), java.util.Collections.emptySet(), java.util.Collections.singleton(applePlanKey));
    eq(Statements.STATUS_INST_PLAN_SKIPPED, rec2.results.get(0).status);

    // Re-importing already imported PDF statement -> fingerprints match #1 and #2 as DUPLICATE
    java.util.Set<String> importedFps = new java.util.HashSet<>(asList(rec.results.get(1).item.fingerprint, rec.results.get(2).item.fingerprint));
    Statements.ReconcileSummary rec3 =
        Statements.reconcile(asList(parsedStmt.get(1), parsedStmt.get(2)), java.util.Collections.emptyList(), importedFps, java.util.Collections.emptySet());
    eq(Statements.STATUS_DUPLICATE, rec3.results.get(0).status);
    eq(Statements.STATUS_DUPLICATE, rec3.results.get(1).status);

    // KBank page 2 "Example of Interest Calculation" must NEVER be parsed as real transactions
    String kbankPage1 = "KASIKORNBANK CREDIT CARD STATEMENT\n15/12/26 16/12/26 CAFE AMAZON 75.00\n";
    String kbankPage2 =
        "วิธีการชำระเงินและตัวอย่างการคำนวณดอกเบี้ย\n"
            + "Methods of Payment and Example of Interest Calculation\n"
            + "ตัวอย่างใบแจ้งยอดบัญชีบัตรเครดิตประจำเดือน สิงหาคม 2569\n"
            + "01/08/2026 01/08/2026 CASH ADVANCE - ATM 4,000.00\n"
            + "01/08/2026 01/08/2026 CASH ADVANCE FEE 100.00\n"
            + "02/08/2026 03/08/2026 RIVERSIDE HOTEL 5,000.00\n"
            + "10/08/2026 INTEREST CHARGE 17.53\n";
    eq(false, Statements.isInterestExamplePage(kbankPage1));
    eq(true, Statements.isInterestExamplePage(kbankPage2));
    java.util.List<Statements.Item> kbankOnlyReal =
        Statements.parseOfflineText(kbankPage1 + "\n" + kbankPage2, "kbank_dec.pdf", 2026);
    eq(1, kbankOnlyReal.size());
    eq("CAFE AMAZON", kbankOnlyReal.get(0).description);

    // KTC statement with spaced minus signs ("- 200.00", "- 550.00"), Payment-KTB, and QR callout
    String ktcStmt =
        "KRUNGTHAI CARD PUBLIC COMPANY LIMITED\n"
            + "สแกนดูตัวอย่างวิธีการคำนวณดอกเบี้ยและค่าธรรมเนียม\n"
            + "ยอดเรียกเก็บรอบที่แล้ว 750.00\n"
            + "02/12/26 02/12/26 Payment-KTB Internet - 200.00\n"
            + "25/11/26 26/11/26 GOOGLE*GOOGLE*ONE 01M 650-2530000 USA - 550.00\n"
            + "17/12/26 17/12/26 Google MeowJot Auto T 650-2530000 USA 799.00\n"
            + "สรุปยอดรอบนี้ MR. DEMO 799.00\n";
    java.util.List<Statements.Item> ktcItems = Statements.parseOfflineText(ktcStmt, "ktc_dec.pdf", 2026);
    eq(3, ktcItems.size());
    eq(true, ktcItems.get(0).isCredit);
    eq(true, ktcItems.get(0).isPayment);
    eq(20000L, ktcItems.get(0).cents);
    eq(true, ktcItems.get(1).isCredit);
    eq(false, ktcItems.get(1).isPayment);
    eq(55000L, ktcItems.get(1).cents);
    eq(false, ktcItems.get(2).isCredit);
    eq(false, ktcItems.get(2).isPayment);
    eq(79900L, ktcItems.get(2).cents);
    Statements.ReconcileSummary ktcRec =
        Statements.reconcile(ktcItems, java.util.Collections.emptyList(), java.util.Collections.emptySet(), java.util.Collections.emptySet());
    eq(Statements.STATUS_PAYMENT_OR_CREDIT, ktcRec.results.get(0).status);
    eq(false, ktcRec.results.get(0).selected);
    eq(Statements.STATUS_PAYMENT_OR_CREDIT, ktcRec.results.get(1).status);
    eq(false, ktcRec.results.get(1).selected);
    eq(Statements.STATUS_NEW, ktcRec.results.get(2).status);
    eq(true, ktcRec.results.get(2).selected);
    eq(true, Statements.looksNegativeRawAmount("- 550.00"));
    eq(true, Statements.looksNegativeRawAmount("(550.00)"));
    eq(true, Statements.looksNegativeRawAmount("550.00 CR"));
    eq(false, Statements.looksNegativeRawAmount("799.00"));

    // Group.shareOf exact split math & I18n display labels
    eq(101L, Group.shareOf(101, "Palm,Kun", ""));
    eq(51L, Group.shareOf(101, "Palm,Kun", "Palm"));
    eq(50L, Group.shareOf(101, "Palm,Kun", "Kun"));
    eq(0L, Group.shareOf(101, "Palm,Kun", "Other"));
    eq(1000L, Group.shareOf(1000, "Palm", "Palm"));
    eq(0L, Group.shareOf(1000, "Palm", "Kun"));
    eq(3334L, Group.shareOf(10001, "A,B,C", "A"));
    eq(3334L, Group.shareOf(10001, "A,B,C", "B"));
    eq(3333L, Group.shareOf(10001, "A,B,C", "C"));
    I18n.en = false;
    eq("e-Wallet", I18n.methodLabel("กระเป๋าเงินดิจิทัล"));
    eq("โอนเงิน", I18n.methodLabel("โอนเงิน"));
    I18n.en = true;
    eq("e-Wallet", I18n.methodLabel("กระเป๋าเงินดิจิทัล"));
    eq("Transfer", I18n.methodLabel("โอนเงิน"));
    I18n.en = false;

    // Krungsri First Choice Personal Loan / Installment statement (must extract monthly due, NEVER remaining principal!)
    String fcStmt =
        "บริษัท อยุธยา แคปปิตอล เซอร์วิสเซส จำกัด (สำนักงานใหญ่)\n"
            + "วันสรุปยอด 15/12/2569\n"
            + "สินเชื่อบุคคล Personal Loan\n"
            + "สินเชื่อผ่อนชำระ 69,247.29 0.00 0.00 0.00 69,247.29 11,953.71\n"
            + "Other goods 969.00 0.00 0.00 0.00 969.00 010/010 969.00\n"
            + "อนุมัติวันที่ 03/02/69\n"
            + "(ค่างวด 969.00 )\n"
            + "Other goods 751.60 0.00 0.00 0.00 751.60 010/010 751.60\n"
            + "อนุมัติวันที่ 09/02/69\n"
            + "(ค่างวด 751.60 )\n"
            + "Other goods 6,985.50 0.00 0.00 0.00 6,985.50 008/010 2,328.50\n"
            + "อนุมัติวันที่ 11/04/69\n"
            + "(ค่างวด 2,328.50 )\n"
            + "Other goods 3,558.50 0.00 0.00 0.00 3,558.50 006/010 711.70\n"
            + "อนุมัติวันที่ 08/06/69\n"
            + "(ค่างวด 711.70 )\n"
            + "ALL__ 1,130.55 0.00 0.00 0.00 1,130.55 006/006 1,130.55\n"
            + "อนุมัติวันที่ 08/06/69\n"
            + "(ค่างวด 1,130.55 )\n"
            + "Other goods 4,673.20 0.00 0.00 0.00 4,673.20 004/010 667.60\n"
            + "อนุมัติวันที่ 29/07/69\n"
            + "(ค่างวด 667.60 )\n"
            + "ALL__ 24,917.64 0.00 0.00 0.00 24,917.64 002/010 2,768.63\n"
            + "อนุมัติวันที่ 10/10/69\n"
            + "(ค่างวด 2,768.63 )\n"
            + "ALL__ 26,261.30 0.00 0.00 0.00 26,261.30 001/010 2,626.13\n"
            + "อนุมัติวันที่ 11/11/69\n"
            + "(ค่างวด 2,626.13 )\n"
            + "ยอดรวมทั้งสิ้น 69,247.29 0.00 0.00 0.00 69,247.29 11,953.71\n"
            + "ยอดเงินที่ยังไม่ถึงกำหนดชำระ 57,293.58 0.00 0.00 0.00 57,293.58\n"
            + "ยอดเงินเรียกเก็บเดือนนี้และยอดค้างชำระ (ถ้ามี) 11,953.71 0.00 0.00 0.00 11,953.71\n";
    eq("Krungsri", Statements.detectCardIssuer(fcStmt, "fc.pdf"));
    eq("BAY", Statements.issuerToBank("Krungsri"));
    java.util.List<Statements.Item> fcItems = Statements.parseOfflineText(fcStmt, "fc.pdf", 2026);
    eq(8, fcItems.size());
    long fcSum = 0;
    for (Statements.Item it : fcItems) fcSum += it.cents;
    eq(1195371L, fcSum);
    eq(232850L, fcItems.get(2).cents);
    eq(8, fcItems.get(2).instCur);
    eq(10, fcItems.get(2).instTotal);
    eq(71170L, fcItems.get(3).cents);
    eq(66760L, fcItems.get(5).cents);
    eq(276863L, fcItems.get(6).cents);
    eq(262613L, fcItems.get(7).cents);
    eq(1, fcItems.get(7).instCur);
    eq(10, fcItems.get(7).instTotal);
    eq("2026-12-15", fcItems.get(2).date);
    eq(232850L, Statements.parseInstallmentDueFromText("Other goods (ค่างวด 2,328.50 )"));
    int[] padInst = Statements.parseInstallment("Other goods 008/010");
    eq(true, padInst != null && padInst[0] == 8 && padInst[1] == 10);
    // Deterministic AI rescue when Gemini mistakenly outputs Remaining Principal instead of Monthly Due
    java.util.List<Statements.LoanInstallmentRef> fcRefs =
        Statements.extractLoanInstallmentRows(fcStmt, 2026);
    boolean[] fcUsed = new boolean[fcRefs.size()];
    Statements.LoanInstallmentRef fix1 =
        Statements.matchLoanInstallmentRef(698550L, "Other goods", "2026-04-11", 8, 10, fcRefs, fcUsed);
    eq(true, fix1 != null && fix1.dueCents == 232850L);
    Statements.LoanInstallmentRef fix2 =
        Statements.matchLoanInstallmentRef(2626130L, "ALL__", "2026-11-11", 0, 0, fcRefs, fcUsed);
    eq(true, fix2 != null && fix2.dueCents == 262613L && fix2.instCur == 1 && fix2.instTotal == 10);

    // Checksum verification on Krungsri First Choice (must pick 11,953.71 due over 69,247.29 total principal)
    Statements.StatementTotals fcTotals = Statements.extractStatementTotals(fcStmt, "");
    eq(1195371L, fcTotals.statementBalanceCents);
    Statements.ChecksumReport fcCheck = Statements.verifyChecksum(fcItems, fcTotals);
    eq(true, fcCheck.isMatched());
    eq(0L, fcCheck.diffCents);
    eq(1195371L, fcCheck.expectedCents);

    // Coordinate-extracted structured table (" | " columns) for First Choice loan installments
    String fcStructured =
        "บริษัท อยุธยา แคปปิตอล เซอร์วิสเซส จำกัด\n"
            + "วันสรุปยอด 15/12/2569\n"
            + "รายการ | เงินต้นคงค้าง | ดอกเบี้ย | ค่าธรรมเนียม | สินเชื่อคงค้าง | งวดที่เรียกเก็บ | ยอดขั้นต่ำที่ต้องชำระ\n"
            + "Other goods | 6,985.50 | 0.00 | 0.00 | 6,985.50 | 008/010 | 2,328.50\n"
            + "อนุมัติวันที่ 11/04/69\n"
            + "ALL__ | 26,261.30 | 0.00 | 0.00 | 26,261.30 | 001/010 | 2,626.13\n"
            + "อนุมัติวันที่ 11/11/69\n"
            + "ยอดเงินเรียกเก็บเดือนนี้และยอดค้างชำระ | 4,954.63\n";
    java.util.List<Statements.Item> fcStructItems =
        Statements.parseStructuredTable(fcStructured, "fc.pdf", 2026);
    eq(2, fcStructItems.size());
    eq(232850L, fcStructItems.get(0).cents);
    eq(8, fcStructItems.get(0).instCur);
    eq(262613L, fcStructItems.get(1).cents);
    eq(1, fcStructItems.get(1).instCur);
    Statements.ChecksumReport fcStructCheck =
        Statements.verifyChecksum(
            fcStructItems, Statements.extractStatementTotals("", fcStructured));
    eq(true, fcStructCheck.isMatched());

    // CardX (SCB): issuer detection + structured coordinate table with FX column vs THB column + horizontal summary box
    String cardxStructured =
        "CardX Credit Card e-Statement\n"
            + "Statement Date 25/12/2026\n"
            + "Previous Balance | Payments / Credits | New Charges | New Balance\n"
            + "10,000.00 | 10,000.00 CR | 1,247.50 | 1,247.50\n"
            + "Transaction Date | Posting Date | Description | Foreign Currency | Amount (THB)\n"
            + "20/12/26 | 21/12/26 | NETFLIX.COM | USD 12.99 | 448.50\n"
            + "22/12/26 | 23/12/26 | STARBUCKS BKK | | 799.00\n"
            + "24/12/26 | 24/12/26 | CardX Payment Received | | 10,000.00 CR\n";
    eq("CardX", Statements.detectCardIssuer(cardxStructured, "cardx.pdf"));
    eq("SCB", Statements.issuerToBank("CardX"));
    java.util.List<Statements.Item> cxItems =
        Statements.parseStructuredTable(cardxStructured, "cardx.pdf", 2026);
    eq(3, cxItems.size());
    eq(44850L, cxItems.get(0).cents);
    eq(true, cxItems.get(0).description.contains("NETFLIX.COM"));
    eq(true, cxItems.get(0).description.contains("USD 12.99"));
    eq(79900L, cxItems.get(1).cents);
    eq(true, cxItems.get(2).isPayment && cxItems.get(2).isCredit);
    Statements.StatementTotals cxTotals = Statements.extractStatementTotals("", cardxStructured);
    eq(1000000L, cxTotals.previousBalanceCents);
    eq(124750L, cxTotals.newChargesCents);
    eq(124750L, cxTotals.statementBalanceCents);
    Statements.ChecksumReport cxCheck = Statements.verifyChecksum(cxItems, cxTotals);
    eq(true, cxCheck.isMatched());

    // BBL: issuer detection + multi-card Sub-Total filtering
    String bblStmt =
        "Bangkok Bank Credit Card Statement\n"
            + "Statement Date 28/12/2026\n"
            + "10/12/26 11/12/26 TOPS SUPERMARKET 1,500.00\n"
            + "15/12/26 16/12/26 SUB TOTAL FOR CARD 1,500.00\n"
            + "18/12/26 19/12/26 GRAB TRANSPORT 320.00\n"
            + "28/12/26 28/12/26 TOTAL FOR CARD 320.00\n"
            + "New Balance 1,820.00\n";
    eq("BBL", Statements.detectCardIssuer(bblStmt, "bbl.pdf"));
    eq("BBL", Statements.issuerToBank("BBL"));
    java.util.List<Statements.Item> bblItems = Statements.parseOfflineText(bblStmt, "bbl.pdf", 2026);
    eq(2, bblItems.size());
    eq(
        true,
        Statements.verifyChecksum(bblItems, Statements.extractStatementTotals(bblStmt, ""))
            .isMatched());

    // UOB: issuer detection + stop before trailing "Installment Plan Summary" table
    String uobStmt =
        "United Overseas Bank (Thai) TMRW Statement\n"
            + "Statement Date 28/12/2026\n"
            + "05/12/26 06/12/26 APPLE STORE TH 01/10 3,590.00\n"
            + "12/12/26 13/12/26 CAFE AMAZON 85.00\n"
            + "สรุปยอดผ่อนชำระคงเหลือ\n"
            + "05/12/26 06/12/26 APPLE STORE TH 32,310.00\n"
            + "Total Amount Due 3,675.00\n";
    eq("UOB", Statements.detectCardIssuer(uobStmt, "uob.pdf"));
    eq("UOB", Statements.issuerToBank("UOB"));
    java.util.List<Statements.Item> uobItems = Statements.parseOfflineText(uobStmt, "uob.pdf", 2026);
    eq(2, uobItems.size());
    eq(359000L, uobItems.get(0).cents);
    eq(8500L, uobItems.get(1).cents);

    // Checksum mismatch detection + live flip to MATCHED when user edits misread item
    Statements.StatementTotals ktcTotals = new Statements.StatementTotals();
    ktcTotals.previousBalanceCents = 1200000L;
    ktcTotals.paymentsCreditsCents = 1200000L;
    ktcTotals.statementBalanceCents = 150000L;
    java.util.List<Statements.Item> misItems = new java.util.ArrayList<>();
    misItems.add(new Statements.Item("2026-12-05", "Payment-KTB", 1200000L, "KTB", "KTC", "", true, true, 0, 0));
    misItems.add(new Statements.Item("2026-12-10", "SHOP A", 200000L, "KTB", "KTC", "", false, false, 0, 0));
    Statements.ChecksumReport misCheck = Statements.verifyChecksum(misItems, ktcTotals);
    eq(true, misCheck.isMismatch());
    eq(50000L, misCheck.diffCents);
    Statements.ReconcileSummary liveRec = Statements.reconcile(misItems, null, null, null);
    liveRec.results.get(1).item.cents = 150000L; // user edits 2,000.00 -> 1,500.00
    Statements.ChecksumReport fixedCheck =
        Statements.recalculateChecksumFromMatches(liveRec.results, ktcTotals, misCheck);
    eq(true, fixedCheck.isMatched());
    eq(0L, fixedCheck.diffCents);

    // Custom unequal splits: parsing, formatting, validation, percentage & items+shared math
    eq(true, Group.isCustomSplit("Palm=300.00,Kun=200.00"));
    eq(false, Group.isCustomSplit("Palm,Kun"));
    eq(asList("Palm", "Kun"), Group.splitMembers("Palm=300.00,Kun=200.00"));
    eq(asList("Palm", "Kun"), Group.splitMembers("Palm,Kun"));

    java.util.Map<String, Long> parsedCustom = Group.parseSplitShares(50000L, "Palm=300.00,Kun=200.00");
    eq(true, parsedCustom != null && parsedCustom.get("Palm") == 30000L && parsedCustom.get("Kun") == 20000L);
    eq(30000L, Group.shareOf(50000L, "Palm=300.00,Kun=200.00", "Palm"));
    eq(20000L, Group.shareOf(50000L, "Palm=300.00,Kun=200.00", "Kun"));
    eq(0L, Group.shareOf(50000L, "Palm=300.00,Kun=200.00", "Other"));
    eq(50000L, Group.shareOf(50000L, "Palm=300.00,Kun=200.00", ""));
    // Reject malformed, mismatched sum, duplicate member, or zero amount
    eq(true, Group.parseSplitShares(50000L, "Palm=300.00,Kun=199.00") == null);
    eq(true, Group.parseSplitShares(50000L, "Palm=300.00,Palm=200.00") == null);
    eq(true, Group.parseSplitShares(50000L, "Palm=500.00,Kun=0.00") == null);
    eq(true, Group.parseSplitShares(50000L, "Palm=abc,Kun=200.00") == null);

    // Formatting collapses single positive member to plain name
    java.util.LinkedHashMap<String, Long> fmtMap = new java.util.LinkedHashMap<>();
    fmtMap.put("Kun", 20000L);
    fmtMap.put("Palm", 30000L);
    eq("Palm=300.00,Kun=200.00", Group.formatCustomSplit(fmtMap, asList("Palm", "Kun")));
    java.util.LinkedHashMap<String, Long> singleMap = new java.util.LinkedHashMap<>();
    singleMap.put("Palm", 50000L);
    singleMap.put("Kun", 0L);
    eq("Palm", Group.formatCustomSplit(singleMap, asList("Palm", "Kun")));

    // Group balances & transfers with custom unequal splits
    Group cg = new Group(users);
    eq(true, cg.record(50000L, "ปาล์ม", "ปาล์ม=300.00,เมย์=200.00", "expense"));
    eq(30000L, cg.costs[0]);
    eq(20000L, cg.costs[1]);
    eq(20000L, cg.net[0]);
    eq(-20000L, cg.net[1]);
    java.util.List<long[]> cgTr = cg.transfers();
    eq(1, cgTr.size());
    eq(1L, cgTr.get(0)[0]); // เมย์ pays
    eq(0L, cgTr.get(0)[1]); // ปาล์ม receives
    eq(20000L, cgTr.get(0)[2]);
    // Settlement & transfer must reject custom splits with '='
    try {
      cg.record(20000L, "เมย์", "ปาล์ม=200.00", "settlement");
      throw new AssertionError("custom split settlement accepted");
    } catch (IllegalArgumentException expected) {
    }
    try {
      cg.record(20000L, "ปาล์ม", "ปาล์ม=200.00", "transfer");
      throw new AssertionError("custom split transfer accepted");
    } catch (IllegalArgumentException expected) {
    }

    // Percent split (largest-remainder exact satang)
    long[] pct2 = Group.splitByPercent(100000L, new double[] {60.0, 40.0});
    eq(true, pct2 != null && pct2[0] == 60000L && pct2[1] == 40000L);
    long[] pct3 = Group.splitByPercent(10001L, new double[] {33.33, 33.33, 33.34});
    eq(true, pct3 != null && pct3[0] + pct3[1] + pct3[2] == 10001L);
    eq(true, Group.splitByPercent(10000L, new double[] {50.0, 40.0}) == null);

    // Items + Shared SC/VAT split (both proportional and split-evenly)
    // Total ฿1,177.00 (1000 food + 177 SC/VAT): Palm 400, Kun 600
    long[] prop = Group.splitByItemsAndShared(117700L, new long[] {40000L, 60000L}, true);
    eq(true, prop != null && prop[0] == 47080L && prop[1] == 70620L);
    long[] even = Group.splitByItemsAndShared(117700L, new long[] {40000L, 60000L}, false);
    eq(true, even != null && even[0] == 48850L && even[1] == 68850L);
    // Personal sum exceeding total must return null
    eq(true, Group.splitByItemsAndShared(50000L, new long[] {30000L, 30000L}, true) == null);

    // Personal income (Type A): tracks per-member income without affecting costs or settlement transfers
    Group ig = new Group(users);
    eq(true, ig.record(50000L, "ปาล์ม", "ปาล์ม,เมย์", "expense"));
    long[] netBeforeInc = ig.net.clone();
    long[] costBeforeInc = ig.costs.clone();
    eq(false, ig.record(4200000L, "ปาล์ม", "ปาล์ม", "income"));
    eq(false, ig.record(3000000L, "เมย์", "เมย์", "income"));
    eq(4200000L, ig.incomes[0]);
    eq(3000000L, ig.incomes[1]);
    eq(true, java.util.Arrays.equals(netBeforeInc, ig.net));
    eq(true, java.util.Arrays.equals(costBeforeInc, ig.costs));
    eq(4200000L, Group.incomeOf(4200000L, "ปาล์ม", ""));
    eq(4200000L, Group.incomeOf(4200000L, "ปาล์ม", "ปาล์ม"));
    eq(0L, Group.incomeOf(4200000L, "ปาล์ม", "เมย์"));
    // Income must reject split != paid_by or custom '=' syntax
    try {
      ig.record(100000L, "ปาล์ม", "เมย์", "income");
      throw new AssertionError("mismatched income recipient accepted");
    } catch (IllegalArgumentException expected) {
    }
    try {
      ig.record(100000L, "ปาล์ม", "ปาล์ม=1000.00", "income");
      throw new AssertionError("custom split income accepted");
    } catch (IllegalArgumentException expected) {
    }

    // Recurring rules: free day clamping (1-31 / EOM), auto-post start-of-month, confirm on due date, installments & dedup
    eq("2027-02-28", Recurring.scheduledDate(java.time.YearMonth.of(2027, 2), 31, false).toString());
    eq("2028-02-29", Recurring.scheduledDate(java.time.YearMonth.of(2028, 2), 31, false).toString());
    eq("2027-04-30", Recurring.scheduledDate(java.time.YearMonth.of(2027, 4), 15, true).toString());
    eq("2027-01-20", Recurring.scheduledDate(java.time.YearMonth.of(2027, 1), 20, false).toString());
    eq("ผ่อนรถ (13/48)", Recurring.formattedDescription("ผ่อนรถ", 13, 48));
    eq("ผ่อนรถ (13/48)", Recurring.formattedDescription("ผ่อนรถ (13/48)", 13, 48));
    eq("เงินเดือน", Recurring.formattedDescription("เงินเดือน", 0, 0));

    Recurring.Rule carRule = new Recurring.Rule();
    carRule.id = "car12345";
    carRule.type = "expense";
    carRule.description = "ผ่อนรถ";
    carRule.amount = "12500.00";
    carRule.dayOfMonth = 20;
    carRule.autoPost = true;
    carRule.totalInstallments = 48;
    carRule.nextInstallment = 13;
    carRule.startMonth = "2027-01";
    carRule.enabled = true;

    Recurring.Rule elecRule = new Recurring.Rule();
    elecRule.id = "elc12345";
    elecRule.type = "expense";
    elecRule.description = "ค่าไฟ";
    elecRule.amount = "1500.00";
    elecRule.dayOfMonth = 20;
    elecRule.autoPost = false; // Confirm first: only due on/after 20th!
    elecRule.startMonth = "2027-01";
    elecRule.enabled = true;

    java.util.List<Recurring.Rule> recRules = java.util.Arrays.asList(carRule, elecRule);
    // On Jan 5: autoPost carRule IS due (start-of-month commit, dated 2027-01-20), confirm elecRule is NOT due yet
    java.util.List<Recurring.DueItem> jan5Due =
        Recurring.evaluateDue(recRules, java.time.LocalDate.of(2027, 1, 5), new java.util.HashSet<>());
    eq(1, jan5Due.size());
    eq("rec_car12345_2027-01", jan5Due.get(0).recordId);
    eq("2027-01-20", jan5Due.get(0).date.toString());
    eq("ผ่อนรถ (13/48)", jan5Due.get(0).formattedDescription);

    // Deterministic ID prevents duplicate posting
    java.util.Set<String> seenIds = new java.util.HashSet<>();
    seenIds.add("rec_car12345_2027-01");
    eq(0, Recurring.evaluateDue(recRules, java.time.LocalDate.of(2027, 1, 5), seenIds).size());

    // On Jan 20: confirm-first elecRule becomes due!
    java.util.List<Recurring.DueItem> jan20Due =
        Recurring.evaluateDue(recRules, java.time.LocalDate.of(2027, 1, 20), seenIds);
    eq(1, jan20Due.size());
    eq("rec_elc12345_2027-01", jan20Due.get(0).recordId);

    // Final installment marks rule completed & disabled
    carRule.nextInstallment = 48;
    Recurring.markHandled(carRule, java.time.YearMonth.of(2027, 1), true);
    eq(true, Recurring.isCompleted(carRule));
    eq(false, carRule.enabled);

    // === v0.10.0 Receipt Camera & 3-Layer Deduplication Tests ===
    // 1. Proportional custom-split rescaling when FX credit card statement updates amount
    String rescaled = Group.rescaleCustomSplit("Palm=650.00,Kun=470.00", 112000L, 115840L);
    java.util.Map<String, Long> rescaledShares = Group.parseSplitShares(115840L, rescaled);
    eq(true, rescaledShares != null && rescaledShares.size() == 2);
    eq(115840L, rescaledShares.get("Palm") + rescaledShares.get("Kun"));
    // Equal split stays untouched
    eq("Palm,Kun", Group.rescaleCustomSplit("Palm,Kun", 112000L, 115840L));

    // 2. Credit card paper receipt photographed on Jan 2 vs PDF statement arriving 1-2 months later
    //    (posting lag +4 days -> Tier 1 auto-skip; FX diff +3.4% -> Tier 2 near-match)
    java.util.List<Rules.Statements.ExistingEntry> receiptHistory =
        java.util.Arrays.asList(
            new Rules.Statements.ExistingEntry(
                "rcpt-1", "g1", "บ้าน", "2027-01-02", 117700L, "MK Restaurants", "", "บัตรเครดิต", ""),
            new Rules.Statements.ExistingEntry(
                "rcpt-2", "g1", "บ้าน", "2027-01-05", 112000L, "ICHIRAN TOKYO", "", "บัตรเครดิต", ""));
    java.util.List<Rules.Statements.Item> latePdfItems =
        java.util.Arrays.asList(
            new Rules.Statements.Item(
                "2027-01-06", "MK RESTAURANTS BANGKOK", 117700L, "KBank", "KBank", "", false, false, 0, 0),
            new Rules.Statements.Item(
                "2027-01-07", "ICHIRAN TOKYO JP", 115840L, "KBank", "KBank", "", false, false, 0, 0));
    Rules.Statements.ReconcileSummary lateRec =
        Rules.Statements.reconcile(latePdfItems, receiptHistory, null, null);
    eq(2, lateRec.results.size());
    eq(Rules.Statements.STATUS_DUPLICATE, lateRec.results.get(0).status);
    eq(Rules.Statements.ACTION_SKIP, lateRec.results.get(0).action);
    eq("rcpt-1", lateRec.results.get(0).matched.id);
    eq(Rules.Statements.STATUS_NEAR_DUPLICATE, lateRec.results.get(1).status);
    eq("rcpt-2", lateRec.results.get(1).matched.id);

    // 3. Layer 1 & Layer 3 findDuplicateCandidate (same-day transfer slip vs paper receipt, self-exclusion)
    Rules.Statements.ExistingEntry dupHit =
        Rules.Statements.findDuplicateCandidate(
            "2027-01-02", 117700L, "MK สุกี้", "โอนเงิน", "photo-new", receiptHistory);
    eq(true, dupHit != null && "rcpt-1".equals(dupHit.id));
    // Excluding self returns null
    Rules.Statements.ExistingEntry selfExcluded =
        Rules.Statements.findDuplicateCandidate(
            "2027-01-02", 117700L, "MK Restaurants", "บัตรเครดิต", "rcpt-1", receiptHistory);
    eq(true, selfExcluded == null);
    // Different amount returns null
    Rules.Statements.ExistingEntry diffAmt =
        Rules.Statements.findDuplicateCandidate(
            "2027-01-02", 99900L, "MK Restaurants", "บัตรเครดิต", "photo-new", receiptHistory);
    eq(true, diffAmt == null);

    System.out.println(count + " passed");
  }
}
