package com.jtech.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Field;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReadingGeneratorClientTest {
    @Test
    void rateLimitResponseIsRecorded() throws Exception {
        var http = mock(HttpClient.class);
        var tracker = mock(GeminiRateLimitTracker.class);
        doReturn(response(429), response(500)).when(http).send(any(), any());
        var client = new ReadingGeneratorClient(new ObjectMapper(), "test-key", "test-model", "", 5, tracker);
        Field httpField = ReadingGeneratorClient.class.getDeclaredField("http");
        httpField.setAccessible(true);
        httpField.set(client, http);

        var source = new ReadingGeneratorClient.Source("chapter", List.of("語彙"), List.of("文法"), List.of());
        assertNull(client.generate(source));

        verify(tracker).record(GeminiRateLimitTracker.Feature.AI_READING, "test-model");
    }

    private static HttpResponse<String> response(int status) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn("{\"error\":\"test\"}");
        return response;
    }
}
