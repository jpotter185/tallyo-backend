package com.tallyo.tallyo_backend.config;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.zip.GZIPInputStream;

/**
 * Asks for compressed answers and unpacks them, which Java's own HTTP client doesn't do. ESPN's lists shrink to less
 * than a tenth: a Saturday of college basketball, read every 20 seconds, from 2.7 MB to 0.2 MB.
 */
class GzipInterceptor implements ClientHttpRequestInterceptor {

    private static final String GZIP = "gzip";

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        request.getHeaders().set(HttpHeaders.ACCEPT_ENCODING, GZIP);
        ClientHttpResponse response = execution.execute(request, body);
        return GZIP.equalsIgnoreCase(response.getHeaders().getFirst(HttpHeaders.CONTENT_ENCODING))
                ? new UnpackedResponse(response) : response;
    }

    private static class UnpackedResponse implements ClientHttpResponse {

        private final ClientHttpResponse packed;
        private final HttpHeaders headers = new HttpHeaders();
        private InputStream body;

        UnpackedResponse(ClientHttpResponse packed) {
            this.packed = packed;
            headers.putAll(packed.getHeaders());
            // Both are about the packed body.
            headers.remove(HttpHeaders.CONTENT_ENCODING);
            headers.remove(HttpHeaders.CONTENT_LENGTH);
        }

        @Override
        public InputStream getBody() throws IOException {
            if (body == null) {
                // An answer without a body isn't a gzip file either.
                PushbackInputStream content = new PushbackInputStream(packed.getBody());
                int first = content.read();
                if (first < 0) {
                    body = content;
                } else {
                    content.unread(first);
                    body = new GZIPInputStream(content, 8192);
                }
            }
            return body;
        }

        @Override
        public HttpHeaders getHeaders() {
            return headers;
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return packed.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return packed.getStatusText();
        }

        @Override
        public void close() {
            // Frees what unpacking uses outside Java's memory, which closing the packed answer doesn't.
            try (ClientHttpResponse ignored = packed) {
                if (body != null) {
                    body.close();
                }
            } catch (IOException e) {
                // The answer has been read, or given up on, by now.
            }
        }
    }
}
