package th.co.harngun;

public class RulesTest {
  static int count;

  static void eq(Object wanted, Object got) {
    count++;
    if (!wanted.equals(got)) throw new AssertionError(wanted + " vs " + got);
  }

  public static void main(String[] args) {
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
    eq(51L, Rules.share(101, "HALF"));
    eq(0L, Rules.share(100, "B"));
    System.out.println(count + " passed");
  }
}
