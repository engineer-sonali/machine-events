package com.example.machine_events;

import com.example.machine_events.repository.MachineEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class MachineEventsApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MachineEventRepository repository;

    @BeforeEach
    void cleanDb() {
        repository.deleteAll();
    }

    // 1️⃣ Context load
    @Test
    void contextLoads() {
        assertThat(mockMvc).isNotNull();
    }

    // 2️⃣ Invalid duration rejected
    @Test
    void invalidDurationRejected() throws Exception {
        String payload = """
        [
          {"eventId":"E-1","eventTime":"2026-01-14T07:00:00Z","machineId":"M-1","durationMs":-1,"defectCount":0}
        ]
        """;

        mockMvc.perform(post("/events/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected").value(1));
    }

    // 3️⃣ Future event rejected
    @Test
    void futureEventRejected() throws Exception {
        String payload = """
        [
          {"eventId":"E-2","eventTime":"2099-01-01T00:00:00Z","machineId":"M-1","durationMs":100,"defectCount":0}
        ]
        """;

        mockMvc.perform(post("/events/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected").value(1));
    }

    // 4️⃣ Identical duplicate → DEDUPED (separate requests to avoid DB unique violation)
    @Test
    void identicalDuplicateIsDeduped() throws Exception {
        String first = """
        [
          {"eventId":"E-3","eventTime":"2026-01-14T07:10:00Z","machineId":"M-1","durationMs":100,"defectCount":1}
        ]
        """;

        String duplicate = """
        [
          {"eventId":"E-3","eventTime":"2026-01-14T07:10:00Z","machineId":"M-1","durationMs":100,"defectCount":1}
        ]
        """;

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(first))
                .andExpect(status().isOk());

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(duplicate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deduped").value(1));
    }

    // 5️⃣ Same eventId + NEWER receivedTime → UPDATE
    @Test
    void newerEventUpdatesExisting() throws Exception {
        String first = """
        [
          {"eventId":"E-4","eventTime":"2026-01-14T07:20:00Z","machineId":"M-1","durationMs":100,"defectCount":0}
        ]
        """;

        String updated = """
        [
          {"eventId":"E-4","eventTime":"2026-01-14T07:20:00Z","machineId":"M-1","durationMs":200,"defectCount":1}
        ]
        """;

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(first))
                .andExpect(status().isOk());

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(updated))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));
    }

    // 6️⃣ Same eventId + OLDER receivedTime → IGNORE (counts as deduped)
    @Test
    void olderEventIgnored() throws Exception {
        String newer = """
        [
          {"eventId":"E-5","eventTime":"2026-01-14T07:30:00Z","machineId":"M-1","durationMs":200,"defectCount":1}
        ]
        """;

        String older = """
        [
          {"eventId":"E-5","eventTime":"2026-01-14T07:30:00Z","machineId":"M-1","durationMs":100,"defectCount":0}
        ]
        """;

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(newer))
                .andExpect(status().isOk());

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(older))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deduped").value(1)); // older is treated as duplicate
    }

    // 7️⃣ defectCount = -1 ignored in stats
    @Test
    void defectMinusOneIgnoredInStats() throws Exception {
        String payload = """
        [
          {"eventId":"E-6","eventTime":"2026-01-14T08:00:00Z","machineId":"M-2","durationMs":100,"defectCount":-1},
          {"eventId":"E-7","eventTime":"2026-01-14T08:10:00Z","machineId":"M-2","durationMs":100,"defectCount":2}
        ]
        """;

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk());

        mockMvc.perform(get("/stats")
                .param("machineId", "M-2")
                .param("start", "2026-01-14T07:00:00Z")
                .param("end", "2026-01-14T09:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defectsCount").value(2)); // ignores defect=-1
    }

    // 8️⃣ start inclusive, end exclusive test
    @Test
    void startInclusiveEndExclusive() throws Exception {
        String payload = """
        [
          {"eventId":"E-8","eventTime":"2026-01-14T09:00:00Z","machineId":"M-3","durationMs":100,"defectCount":1}
        ]
        """;

        mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk());

        // Start = 09:00, End = 09:00 → exclusive, should return 0 events
        mockMvc.perform(get("/stats")
                .param("machineId", "M-3")
                .param("start", "2026-01-14T09:00:00Z")
                .param("end", "2026-01-14T09:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventsCount").value(0));
    }

    // 9️⃣ Thread safety test: simulate concurrent POSTs
    @Test
    void concurrentBatchIngestion() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(5);

        for (int i = 0; i < 5; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    String payload = String.format("""
                    [
                      {"eventId":"E-T%d","eventTime":"2026-01-14T10:00:0%dZ","machineId":"M-THREAD","durationMs":100,"defectCount":0}
                    ]
                    """, idx, idx);
                    mockMvc.perform(post("/events/batch").contentType(MediaType.APPLICATION_JSON).content(payload))
                            .andExpect(status().isOk());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
        executor.shutdown();
        while (!executor.isTerminated()) { Thread.sleep(50); }

        mockMvc.perform(get("/stats")
                .param("machineId", "M-THREAD")
                .param("start", "2026-01-14T10:00:00Z")
                .param("end", "2026-01-14T11:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventsCount").value(5));
    }
}
