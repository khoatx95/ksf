class Login {
    void login(User user, String password, String accessToken) {
        // ruleid: kbi.java.sensitive-data-in-logs
        log.info("Login {} with {}", user.name(), password);
        // ruleid: kbi.java.sensitive-data-in-logs
        LOGGER.debug("token={}", accessToken);
        // ruleid: kbi.java.sensitive-data-in-logs
        logger.warn("user {}", user.getPassword());
        // ok: kbi.java.sensitive-data-in-logs
        log.info("Password reset requested for {}", user.name());
        // ok: kbi.java.sensitive-data-in-logs
        audit.record(password);
    }
}
