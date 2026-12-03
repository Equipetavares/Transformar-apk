package com.tavares.nfcfacil;

public final class WebLinkTest {
    private static void accepts(String input, String expected) {
        String actual = WebLink.normalize(input);
        if (!expected.equals(actual)) throw new AssertionError(actual);
    }

    private static void rejects(String input) {
        try {
            WebLink.normalize(input);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted malformed link: " + input);
    }

    public static void main(String[] args) {
        accepts("idoc.business", "https://idoc.business");
        accepts("https://idoc.business", "https://idoc.business");
        accepts(" HTTPS://wa.me/5511999999999 ", "https://wa.me/5511999999999");
        accepts("https://example.org/path?q=https://idoc.business#test", "https://example.org/path?q=https://idoc.business#test");
        accepts("example.org:8443/test", "https://example.org:8443/test");
        rejects("https:idoc.business");
        rejects("https://https:idoc.business");
        rejects("https://https://idoc.business");
        rejects("https://");
        rejects("https://example.org:70000");
        rejects("https://example.org/a b");
        rejects("https://user@example.org");
        rejects("ftp://example.org");
        System.out.println("13 URL validation checks passed");
    }
}
