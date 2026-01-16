package com.example.machine_events.service;

import com.example.machine_events.dto.EventDTO;
import org.apache.commons.codec.digest.DigestUtils;

public class HashUtil {

    public static String hash(EventDTO dto) {
        String raw =
                dto.eventTime + "|" +
                dto.machineId + "|" +
                dto.durationMs + "|" +
                dto.defectCount;

        return DigestUtils.sha256Hex(raw);
    }
}
