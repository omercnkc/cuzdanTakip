package com.cuzdan.group.dto.response;

import java.time.Instant;

public record PingResponse(String service, String status, Instant time) {
}
