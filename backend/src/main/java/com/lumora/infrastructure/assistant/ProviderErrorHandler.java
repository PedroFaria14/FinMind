package com.lumora.infrastructure.assistant;

import java.io.IOException;
import java.net.URI;
import com.lumora.domain.assistant.AssistantFailure;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.ResponseErrorHandler;

/** Never read, log or attach an external error body that might echo private input or credentials. */
public final class ProviderErrorHandler implements ResponseErrorHandler {
    @Override public boolean hasError(ClientHttpResponse response) throws IOException { return response.getStatusCode().isError(); }
    @Override public void handleError(URI url, HttpMethod method, ClientHttpResponse response) {
        throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
    }
}
