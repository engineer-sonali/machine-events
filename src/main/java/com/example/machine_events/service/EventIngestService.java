package com.example.machine_events.service;

import com.example.machine_events.dto.EventDTO;
import com.example.machine_events.model.MachineEvent;
import com.example.machine_events.repository.MachineEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
public class EventIngestService {

    private final MachineEventRepository repo;

    public EventIngestService(MachineEventRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public IngestResult ingest(EventDTO dto) {

        validate(dto);

        String hash = HashUtil.hash(dto);
        Instant now = Instant.now();

        Optional<MachineEvent> existingOpt =
                repo.findByEventId(dto.eventId);

        if (existingOpt.isEmpty()) {
            saveNew(dto, hash, now);
            return IngestResult.ACCEPTED;
        }

        MachineEvent existing = existingOpt.get();

        if (existing.getPayloadHash().equals(hash)) {
            return IngestResult.DEDUPED;
        }

        if (now.isAfter(existing.getReceivedTime())) {
            update(existing, dto, hash, now);
            return IngestResult.UPDATED;
        }

        return IngestResult.IGNORED;
    }

    private void validate(EventDTO dto) {
        if (dto.durationMs < 0 || dto.durationMs > 6 * 60 * 60 * 1000) {
            throw new IllegalArgumentException("INVALID_DURATION");
        }

        if (dto.eventTime.isAfter(Instant.now().plusSeconds(900))) {
            throw new IllegalArgumentException("FUTURE_EVENT");
        }
    }

    private void saveNew(EventDTO dto, String hash, Instant now) {
        MachineEvent e = new MachineEvent();
        e.setEventId(dto.eventId);
        e.setEventTime(dto.eventTime);
        e.setMachineId(dto.machineId);
        e.setDurationMs(dto.durationMs);
        e.setDefectCount(dto.defectCount);
        e.setPayloadHash(hash);
        e.setReceivedTime(now);
        repo.save(e);
    }

    private void update(
            MachineEvent e, EventDTO dto, String hash, Instant now) {

        e.setEventTime(dto.eventTime);
        e.setMachineId(dto.machineId);
        e.setDurationMs(dto.durationMs);
        e.setDefectCount(dto.defectCount);
        e.setPayloadHash(hash);
        e.setReceivedTime(now);
        repo.save(e);
    }
}


