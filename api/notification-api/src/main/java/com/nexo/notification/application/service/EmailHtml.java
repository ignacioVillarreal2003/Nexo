package com.nexo.notification.application.service;

final class EmailHtml {

    private EmailHtml() {
    }

    static String escape(String value) {
        return value == null ? "" : value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    static String safeUrl(String url) {
        String trimmed = url == null ? "" : url.trim();
        return trimmed.startsWith("https://") || trimmed.startsWith("http://") ? trimmed : "#";
    }
}
