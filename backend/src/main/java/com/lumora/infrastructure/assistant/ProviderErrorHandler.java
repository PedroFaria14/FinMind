package com.lumora.infrastructure.assistant;

import java.io.IOException;
import com.lumora.domain.assistant.AssistantFailure;

/** Never read, log or attach an external error body that might echo private input or credentials. */
public final class ProviderErrorHandler implements okhttp3.Interceptor {
    @Override public okhttp3.Response intercept(okhttp3.Interceptor.Chain chain) throws IOException {
        var response = chain.proceed(chain.request());
        if (!response.isSuccessful()) {
            response.close(); throw new AssistantFailure(AssistantFailure.Reason.PROVIDER_UNAVAILABLE);
        }
        return response;
    }
}
