class Credentials {
    // ruleid: kbi.java.hardcoded-secret
    private static final String DB_PASSWORD = "changeit";

    // ruleid: kbi.java.hardcoded-secret
    private String apiKey = "local-dev";

    // ok: kbi.java.hardcoded-secret
    private static final String PASSWORD_PROPERTY = "";

    // ok: kbi.java.hardcoded-secret
    private final String region = "eu-west-1";

    void configure(String injected) {
        // ruleid: kbi.java.hardcoded-secret
        String token = "abc";
        // ok: kbi.java.hardcoded-secret
        String password = injected;
    }
}
