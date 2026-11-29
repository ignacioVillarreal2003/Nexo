package com.nexo.authentication.domain.util;

public final class RequestContext {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String REQUEST_ID_MDC_KEY = "requestId";
    public static final String CLIENT_IP_MDC_KEY = "clientIp";
    public static final String USER_AGENT_MDC_KEY = "userAgent";

    private RequestContext() {
    }
}
