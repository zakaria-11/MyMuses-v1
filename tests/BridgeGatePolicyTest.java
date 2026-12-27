package id.jek.museng;

/** Gerbang 64KB bridge: substring blob_download tidak membuka. */
public class BridgeGatePolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    static String big(String type, String dataPad) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"type\":\"").append(type)
          .append("\",\"data\":{\"pad\":\"");
        for (int i = 0; i < 70000; i++) sb.append('x');
        sb.append(dataPad).append("\"}}");
        return sb.toString();
    }

    public static void main(String[] args) {
        check("pesan kecil lolos",
                BridgeGatePolicy.accepts(
                        "{\"type\":\"state\",\"data\":{}}"));
        check("blob_download sah besar lolos",
                BridgeGatePolicy.accepts(big("blob_download", "")));
        check("type lain besar ditolak meski ada substring",
                !BridgeGatePolicy.accepts(
                        big("state", "blob_download")));
        check("substring di label ditolak",
                !BridgeGatePolicy.accepts(
                        "{\"type\":\"auto_choice\",\"data\":{\"label\":"
                        + "\"\\\"blob_download\\\""
                        + "x".repeat(70000) + "\"}}"));
        check("type mirip blob_download2 ditolak",
                !BridgeGatePolicy.accepts(big("blob_download2", "")));
        check("type bersarang di data tidak membuka",
                !BridgeGatePolicy.accepts(
                        "{\"data\":{\"type\":\"blob_download\",\"pad\":\""
                        + "x".repeat(70000)
                        + "\"},\"type\":\"state\"}"));
        check("type duplikat: terakhir menang (state)",
                !BridgeGatePolicy.accepts(
                        "{\"type\":\"blob_download\",\"type\":\"state\","
                        + "\"data\":{\"pad\":\"" + "x".repeat(70000)
                        + "\"}}"));
        check("type duplikat: terakhir blob_download lolos",
                BridgeGatePolicy.accepts(
                        "{\"type\":\"state\",\"type\":\"blob_download\","
                        + "\"data\":{\"pad\":\"" + "x".repeat(70000)
                        + "\"}}"));
        check("escape unicode type eksak lolos",
                BridgeGatePolicy.accepts(
                        "{\"type\":\"blob\\u005fdownload\",\"data\":"
                        + "{\"pad\":\"" + "x".repeat(70000) + "\"}}"));
        check("type bukan string ditolak",
                !BridgeGatePolicy.accepts(
                        "{\"type\":123,\"data\":{\"pad\":\""
                        + "x".repeat(70000) + "\"}}"));
        check("JSON rusak besar ditolak",
                !BridgeGatePolicy.accepts(
                        "{\"type\":\"blob_download\",\"data\":\""
                        + "x".repeat(70000)));
        check("blob melebihi cap absolut ditolak",
                !BridgeGatePolicy.accepts(
                        "{\"type\":\"blob_download\",\"data\":{\"pad\":\""
                        + "x".repeat(BridgeGatePolicy.MAX_BLOB_CHARS)
                        + "\"}}"));
        check("null ditolak", !BridgeGatePolicy.accepts(null));
        check("topLevelType eksak",
                "state".equals(BridgeGatePolicy.topLevelType(
                        " { \"data\" : {\"type\":\"blob_download\"} ,"
                        + " \"type\" : \"state\" } ")));

        System.out.println("BRIDGE_GATE_POLICY_TESTS_OK "
                + passed + "/" + passed);
    }
}
