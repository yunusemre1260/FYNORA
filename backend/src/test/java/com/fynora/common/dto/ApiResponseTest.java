package com.fynora.common.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ApiResponseTest {

    @Test
    void ok_withoutData() {
        ApiResponse<Void> response = ApiResponse.ok();

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isNull();
        assertThat(response.message()).isNull();
        assertThat(response.timestamp()).isNotNull();
    }

    @Test
    void ok_withData() {
        Map<String, String> data = Map.of("status", "UP");

        ApiResponse<Map<String, String>> response = ApiResponse.ok(data);

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo(data);
    }

    @Test
    void ok_withMessageAndData() {
        ApiResponse<String> response = ApiResponse.ok("İşlem başarılı.", "payload");

        assertThat(response.success()).isTrue();
        assertThat(response.message()).isEqualTo("İşlem başarılı.");
        assertThat(response.data()).isEqualTo("payload");
    }
}
