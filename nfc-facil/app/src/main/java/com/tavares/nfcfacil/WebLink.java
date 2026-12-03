package com.tavares.nfcfacil;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

final class WebLink {
    private static final String HELP = "Informe um link válido, por exemplo https://idoc.business.";

    private WebLink() {}

    static String normalize(String value) {
        String input = value.trim();
        String candidate = input.contains("://") ? input : "https://" + input;
        try {
            URI uri = new URI(candidate).parseServerAuthority();
            String scheme = uri.getScheme();
            String authority = uri.getRawAuthority();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || uri.getHost() == null || authority == null || authority.endsWith(":")
                || uri.getRawUserInfo() != null || uri.getPort() == 0 || uri.getPort() > 65535) {
                throw new IllegalArgumentException(HELP);
            }
            return scheme.toLowerCase(Locale.ROOT) + uri.toASCIIString().substring(scheme.length());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(HELP, e);
        }
    }
}
