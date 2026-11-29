package com.nexo.authentication.api.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexo.authentication.domain.dto.response.ErrorResponse;
import com.nexo.authentication.domain.exception.ErrorCode;
import com.nexo.authentication.domain.util.RequestContext;
import com.nexo.authentication.domain.util.TokenHasher;
import com.nexo.authentication.infrastructure.service.IdempotencyStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Replays the first response of a retried POST that carries an {@code Idempotency-Key}.
 * <p>
 * Only authenticated calls are covered, and the key is bound to the caller's token, the endpoint and the exact
 * body. The authentication endpoints are excluded: their responses carry credentials (tokens) and must never be
 * served from a cache to anybody who merely repeats a key.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@RequiredArgsConstructor
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAY_HEADER = "Idempotency-Replayed";

    private static final String EXCLUDED_PREFIX = "/api/v1/authentication/";
    private static final int MAX_CACHED_BODY_BYTES = 512 * 1024;
    private static final int MAX_REQUEST_BODY_BYTES = 256 * 1024;

    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !"POST".equalsIgnoreCase(request.getMethod())
                || !StringUtils.hasText(request.getHeader(HEADER))
                || !StringUtils.hasText(request.getHeader(HttpHeaders.AUTHORIZATION))
                || !path.startsWith("/api/v1/")
                || path.startsWith(EXCLUDED_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_REQUEST_BODY_BYTES + 1);
        CachedBodyRequest cachedRequest = new CachedBodyRequest(request, body);
        if (body.length > MAX_REQUEST_BODY_BYTES) {
            filterChain.doFilter(cachedRequest, response);
            return;
        }
        String key = buildKey(request, body);

        IdempotencyStore.CachedResponse cached = idempotencyStore.find(key).orElse(null);
        if (cached != null) {
            replay(response, cached);
            return;
        }

        if (!idempotencyStore.tryLock(key)) {
            reject(request, response);
            return;
        }

        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        try {
            filterChain.doFilter(cachedRequest, wrapper);
            if (wrapper.getStatus() >= 200 && wrapper.getStatus() < 300
                    && wrapper.getContentSize() <= MAX_CACHED_BODY_BYTES) {
                idempotencyStore.save(key, new IdempotencyStore.CachedResponse(
                        wrapper.getStatus(), wrapper.getContentType(), wrapper.getContentAsByteArray()));
            }
        } finally {
            idempotencyStore.unlock(key);
            wrapper.copyBodyToResponse();
        }
    }

    private static String buildKey(HttpServletRequest request, byte[] body) {
        String bodyHash = HexFormat.of().formatHex(TokenHasher.sha256(body));
        return TokenHasher.sha256Hex(request.getHeader(HEADER) + '|' + request.getMethod()
                + '|' + request.getRequestURI() + '|' + request.getHeader(HttpHeaders.AUTHORIZATION)
                + '|' + bodyHash);
    }

    private void replay(HttpServletResponse response, IdempotencyStore.CachedResponse cached) throws IOException {
        response.setStatus(cached.status());
        if (cached.contentType() != null) {
            response.setContentType(cached.contentType());
        }
        response.setHeader(REPLAY_HEADER, "true");
        response.getOutputStream().write(cached.body());
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.CONFLICT.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ErrorResponse body = ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.CONFLICT.value())
                .code(ErrorCode.CONFLICT.name())
                .message("A request with the same Idempotency-Key is already in progress")
                .path(request.getRequestURI())
                .requestId(MDC.get(RequestContext.REQUEST_ID_MDC_KEY))
                .build();
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    /** Lets the body be read again after it was hashed for the key. */
    private static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream source = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return source.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return source.read(buffer, offset, length);
                }

                @Override
                public boolean isFinished() {
                    return source.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException("Asynchronous reads are not supported");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String encoding = getCharacterEncoding();
            return new BufferedReader(new InputStreamReader(getInputStream(),
                    encoding == null ? StandardCharsets.UTF_8 : java.nio.charset.Charset.forName(encoding)));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
