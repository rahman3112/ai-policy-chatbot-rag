package com.copart.chatbot.usage;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Identifies the caller for rate limiting and budgets: the X-User-Id header if present and valid,
 * otherwise the client IP. (A real deployment would take the user from authentication instead.)
 * X-Forwarded-For is deliberately NOT trusted, since any client can spoof it.
 */
public final class UserIdResolver {

    public static final String HEADER = "X-User-Id";
    private static final String VALID = "^[A-Za-z0-9_.@-]{1,64}$";

    private UserIdResolver() {
    }

    public static String resolve(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (header != null && header.matches(VALID)) {
            return "user:" + header;
        }
        return "ip:" + request.getRemoteAddr();
    }
}
