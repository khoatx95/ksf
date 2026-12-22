class Orders {
    private static final String TABLE = "orders";
    private static final byte[] FIXED = "0123456789abcdef".getBytes();

    Object find(JdbcTemplate jdbc, EntityManager em, String id, String sort) {
        // ruleid: kbi.java.sql-injection
        jdbc.queryForObject("select * from orders where id = '" + id + "'", Order.class);
        // ruleid: kbi.java.sql-injection
        em.createNativeQuery(String.format("select * from orders order by %s", sort));
        String sql = "delete from orders where id = " + id;
        // ruleid: kbi.java.sql-injection
        jdbc.update(sql);
        // ok: kbi.java.sql-injection
        jdbc.queryForObject("select * from " + TABLE + " where id = ?", Order.class, id);
        // ok: kbi.java.sql-injection
        jdbc.query("select * from orders " + "where status = ?", mapper, "OPEN");
        // ok: kbi.java.sql-injection
        cache.update(id + ":order");
        return null;
    }

    void run(String file) throws Exception {
        // ruleid: kbi.java.command-injection
        Runtime.getRuntime().exec("convert " + file);
        // ruleid: kbi.java.command-injection
        new ProcessBuilder("convert", file).start();
        // ok: kbi.java.command-injection
        new ProcessBuilder("git", "--version").start();
    }

    Object evaluate(SpelExpressionParser parser, String input) {
        // ruleid: kbi.java.spel-injection
        parser.parseExpression(input).getValue();
        // ok: kbi.java.spel-injection
        return parser.parseExpression("amount * 2").getValue();
    }

    Object read(InputStream in, ObjectMapper mapper) throws Exception {
        // ruleid: kbi.java.unsafe-deserialization
        Object value = new ObjectInputStream(in).readObject();
        // ruleid: kbi.java.unsafe-deserialization
        mapper.activateDefaultTyping(mapper.getPolymorphicTypeValidator());
        // ok: kbi.java.unsafe-deserialization
        return mapper.readValue(in, Order.class);
    }

    // ruleid: kbi.java.unsafe-deserialization
    @JsonTypeInfo(use = JsonTypeInfo.Id.CLASS)
    interface Payload { }

    // ok: kbi.java.unsafe-deserialization
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME)
    interface Event { }

    Object keys(byte[] key, byte[] iv) throws Exception {
        // ruleid: kbi.java.hardcoded-crypto-key
        new SecretKeySpec("0123456789abcdef".getBytes(StandardCharsets.UTF_8), "AES");
        // ruleid: kbi.java.hardcoded-crypto-key
        new IvParameterSpec(new byte[16]);
        // ruleid: kbi.java.hardcoded-crypto-key
        new GCMParameterSpec(128, new byte[] {1, 2, 3});
        // ruleid: kbi.java.hardcoded-crypto-key
        new SecretKeySpec(Base64.getDecoder().decode("c2VjcmV0"), "HmacSHA256");
        // ruleid: kbi.java.hardcoded-crypto-key
        new javax.crypto.spec.SecretKeySpec("k".getBytes(), "AES");
        // ok: kbi.java.hardcoded-crypto-key
        new GCMParameterSpec(128, iv);
        // ok: kbi.java.hardcoded-crypto-key
        return new SecretKeySpec(key, "AES");
    }

    void algorithms() throws Exception {
        // ruleid: kbi.java.weak-cryptography
        MessageDigest.getInstance("MD5");
        // ruleid: kbi.java.weak-cryptography
        MessageDigest.getInstance("SHA-1");
        // ruleid: kbi.java.weak-cryptography
        Cipher.getInstance("DES/CBC/PKCS5Padding");
        // ruleid: kbi.java.weak-cryptography
        Cipher.getInstance("AES/ECB/PKCS5Padding");
        // ruleid: kbi.java.weak-cryptography
        Cipher.getInstance("AES");
        // ruleid: kbi.java.weak-cryptography
        DigestUtils.md5Hex("value");
        // ruleid: kbi.java.weak-cryptography
        Hashing.sha1();
        // ruleid: kbi.java.weak-cryptography
        java.security.MessageDigest.getInstance("SHA1");
        // ruleid: kbi.java.weak-cryptography
        javax.crypto.Cipher.getInstance("RC4");
        // ok: kbi.java.weak-cryptography
        MessageDigest.getInstance("SHA-256");
        // ok: kbi.java.weak-cryptography
        Cipher.getInstance("AES/GCM/NoPadding");
        // ok: kbi.java.weak-cryptography
        DigestUtils.sha256Hex("value");
    }

    Object encoders() {
        // ruleid: kbi.java.weak-password-encoder
        PasswordEncoder plain = NoOpPasswordEncoder.getInstance();
        // ruleid: kbi.java.weak-password-encoder
        PasswordEncoder sha = new StandardPasswordEncoder("pepper");
        // ok: kbi.java.weak-password-encoder
        return new BCryptPasswordEncoder();
    }

    void tls(HttpsURLConnection connection, SSLContextBuilder builder) throws Exception {
        // ruleid: kbi.java.insecure-tls
        connection.setHostnameVerifier((host, session) -> true);
        // ruleid: kbi.java.insecure-tls
        HttpClients.custom().setSSLHostnameVerifier(NoopHostnameVerifier.INSTANCE);
        // ruleid: kbi.java.insecure-tls
        builder.loadTrustMaterial(null, (chain, type) -> true);
        // ok: kbi.java.insecure-tls
        connection.setHostnameVerifier(verifier);
    }

    UserDetailsService users() {
        // ruleid: kbi.java.default-credentials
        UserDetails admin = User.withDefaultPasswordEncoder().username("admin").password("admin").build();
        // ruleid: kbi.java.default-credentials
        UserDetails user = User.withUsername("user").password("{noop}user").roles("USER").build();
        // ok: kbi.java.default-credentials
        return new JdbcUserDetailsManager(dataSource);
    }
}

class TrustEverything implements X509TrustManager {
    public void checkClientTrusted(X509Certificate[] chain, String type) { }

    // ruleid: kbi.java.insecure-tls
    public void checkServerTrusted(X509Certificate[] chain, String type) { }

    // ruleid: kbi.java.insecure-tls
    public X509Certificate[] getAcceptedIssuers() { return null; }
}

class CheckingTrust implements X509TrustManager {
    // ok: kbi.java.insecure-tls
    public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
        delegate.checkServerTrusted(chain, type);
    }
}
