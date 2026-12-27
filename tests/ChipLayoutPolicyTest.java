package id.jek.museng;
public class ChipLayoutPolicyTest {
 static int passed; static void check(String n,boolean c){if(!c)throw new AssertionError(n);passed++;System.out.println("ok - "+n);}
 public static void main(String[] a){
  String[] f={"Semua","Siap","Perhatian","Otomasi","Proxy","Ter-pin"};
  check("label Pin",ChipLayoutPolicy.label("Ter-pin").equals("Pin"));
  check("muat 360",ChipLayoutPolicy.wrapsFit(360,f,3));
  check("peek24",ChipLayoutPolicy.PEEK_DP==24&&ChipLayoutPolicy.PADDING_X_DP==10&&ChipLayoutPolicy.FONT_SP==12);
  System.out.println("ChipLayoutPolicyTest "+passed+"/"+passed+" passed");
 }
}
