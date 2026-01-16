package com.example.machine_events.dto;

import java.time.Instant;

public class EventDTO {
    public String eventId;
    public Instant eventTime;
    public String machineId;
    public long durationMs;
    public int defectCount;
}
