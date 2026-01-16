package com.example.machine_events.controller;

import com.example.machine_events.dto.EventDTO;
import com.example.machine_events.service.EventIngestService;
import com.example.machine_events.service.IngestResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
@RequestMapping("/events")
public class EventController {

    private final EventIngestService ingestService;

    public EventController(EventIngestService ingestService) {
        this.ingestService = ingestService;
    }

    @PostMapping("/batch")
    public ResponseEntity<Map<String, Object>> ingestBatch(@RequestBody List<EventDTO> events) {

        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger deduped = new AtomicInteger();
        AtomicInteger updated = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Map<String, String>> rejections = Collections.synchronizedList(new ArrayList<>());

        events.parallelStream().forEach(dto -> {
            try {
                IngestResult result = ingestService.ingest(dto);
                switch (result) {
                    case ACCEPTED -> accepted.incrementAndGet();
                    case DEDUPED -> deduped.incrementAndGet();
                    case UPDATED -> updated.incrementAndGet();
                    case IGNORED -> {} // ignore older payloads
                }
            } catch (IllegalArgumentException e) {
                rejected.incrementAndGet();
                Map<String, String> reason = new HashMap<>();
                reason.put("eventId", dto.eventId);
                reason.put("reason", e.getMessage());
                rejections.add(reason);
            }
        });

        Map<String, Object> response = new HashMap<>();
        response.put("accepted", accepted.get());
        response.put("deduped", deduped.get());
        response.put("updated", updated.get());
        response.put("rejected", rejected.get());
        response.put("rejections", rejections);

        return ResponseEntity.ok(response);
    }
}
