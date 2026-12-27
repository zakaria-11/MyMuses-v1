import id.jek.museng.FileChooserParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class FileChooserParserTest {
    static int pass = 0, fail = 0;
    static void check(String name, List<String> got, List<String> want) {
        if (got.equals(want)) { pass++; }
        else { fail++; System.out.println("FAIL " + name + " got=" + got + " want=" + want); }
    }
    public static void main(String[] args) {
        check("cancel-null", FileChooserParser.merge(null, null), Collections.emptyList());
        check("cancel-empty", FileChooserParser.merge(Collections.emptyList(), ""),
                Collections.emptyList());
        check("single-data", FileChooserParser.merge(null, "content://a/1"),
                Arrays.asList("content://a/1"));
        check("three-clip", FileChooserParser.merge(
                Arrays.asList("content://a/1", "content://a/2", "content://a/3"), null),
                Arrays.asList("content://a/1", "content://a/2", "content://a/3"));
        check("clip-plus-data-dup", FileChooserParser.merge(
                Arrays.asList("content://a/1", "content://a/2"), "content://a/1"),
                Arrays.asList("content://a/1", "content://a/2"));
        check("dedupe-and-blanks", FileChooserParser.merge(
                Arrays.asList("content://a/1", null, "", "content://a/1", "content://a/2"),
                "content://a/3"),
                Arrays.asList("content://a/1", "content://a/2", "content://a/3"));
        check("accept ekstensi pdf dipetakan",
                FileChooserParser.acceptMimes(new String[]{".pdf"}),
                Arrays.asList("application/pdf"));
        check("accept campuran mime+ekstensi",
                FileChooserParser.acceptMimes(
                        new String[]{"image/*", ".docx,.txt"}),
                Arrays.asList("image/*",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "text/plain"));
        check("accept ekstensi tak dikenal = tanpa batasan",
                FileChooserParser.acceptMimes(new String[]{".xyz123"}),
                Arrays.asList());
        check("accept kosong = tanpa batasan",
                FileChooserParser.acceptMimes(null), Arrays.asList());
        System.out.println("FileChooserParserTest " + pass + "/" + (pass + fail) + " passed");
        if (fail > 0) System.exit(1);
    }
}
