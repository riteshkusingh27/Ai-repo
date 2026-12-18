package com.example.airepo.repository;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

public record GitHubRepositoryUrl(String owner, String name) {

    private static final Pattern PATH = Pattern.compile(
            "/([a-zA-Z0-9](?:[a-zA-Z0-9]|-(?=[a-zA-Z0-9])){0,38})/([a-zA-Z0-9_.-]{1,104})/?");

    public static GitHubRepositoryUrl parse(String value) {
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException exception) {
            throw unsupportedUrl();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())
                || uri.getPort() != -1 || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || uri.getRawPath() == null) {
            throw unsupportedUrl();
        }
        var matcher = PATH.matcher(uri.getRawPath());
        if (!matcher.matches()) {
            throw unsupportedUrl();
        }
        String owner = matcher.group(1).toLowerCase(Locale.ROOT);
        String name = matcher.group(2).toLowerCase(Locale.ROOT);
        if (name.endsWith(".git")) {
            name = name.substring(0, name.length() - 4);
        }
        if (name.isEmpty() || name.length() > 100 || name.equals(".") || name.equals("..")) {
            throw unsupportedUrl();
        }
        return new GitHubRepositoryUrl(owner, name);
    }

    public String canonicalUrl() {
        return "https://github.com/" + owner + "/" + name;
    }

    private static IllegalArgumentException unsupportedUrl() {
        return new IllegalArgumentException("Use an HTTPS GitHub repository URL in the form https://github.com/owner/name.");
    }
}
