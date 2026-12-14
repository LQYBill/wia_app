package org.jeecg.modules.business.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.jeecg.modules.business.entity.Parcel;
import org.jeecg.modules.business.entity.ParcelTrace;
import org.jeecg.modules.business.mapper.ParcelMapper;
import org.jeecg.modules.business.mapper.ParcelTraceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CNEParcelService {
    private static final String SOURCE = "cne api";
    private final ParcelMapper parcels;
    private final ParcelTraceMapper traces;

    @Transactional(rollbackFor = Exception.class)
    public void save(String internal, String number, JsonNode response) {
        List<Parcel> found = parcels.searchByBillCode(Collections.singletonList(internal));
        if (found.size() > 1) throw new IllegalStateException("Duplicate CNE bill code");
        Parcel parcel = found.isEmpty() ? new Parcel() : found.get(0);
        Date now = new Date();
        parcel.setBillCode(internal);
        parcel.setThirdBillCode(number);
        String country = response.path("Response_Info").path("Destination").asText("").trim();
        if (!country.isEmpty()) parcel.setCountry(country);
        parcel.setUpdateBy(SOURCE);
        parcel.setUpdateTime(now);
        if (found.isEmpty()) {
            parcel.setCreateBy(SOURCE);
            parcel.setCreateTime(now);
            parcels.insert(parcel);
        } else {
            parcels.updateById(parcel);
        }

        Map<String, ParcelTrace> seen = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Set<Long> delivered = new HashSet<>();
        for (ParcelTrace previous : traces.selectByMainId(parcel.getId())) {
            if (previous.getScanTime() == null) continue;
            seen.put(eventKey(previous), previous);
            if ("End Delivered".equals(previous.getScanType())) delivered.add(previous.getScanTime().getTime());
        }
        for (JsonNode event : response.path("trackingEventList")) {
            ParcelTrace trace = convert(event);
            ParcelTrace previous = seen.get(eventKey(trace));
            if (trace.getScanType() != null && !delivered.add(trace.getScanTime().getTime())) continue;
            if (previous != null) {
                if (SOURCE.equals(previous.getCreateBy()) && !"3".equals(previous.getTraceStatus())
                        && !trace.getTraceStatus().equals(previous.getTraceStatus())) {
                    previous.setTraceStatus(trace.getTraceStatus());
                    previous.setScanType(trace.getScanType());
                    if (!trace.getTraceLocation().isEmpty()) previous.setTraceLocation(trace.getTraceLocation());
                    previous.setUpdateTime(now);
                    traces.updateById(previous);
                }
                continue;
            }
            trace.setParcelId(parcel.getId());
            trace.setCreateBy(SOURCE);
            trace.setCreateTime(now);
            trace.setUpdateBy(SOURCE);
            trace.setUpdateTime(now);
            traces.insert(trace);
            seen.put(eventKey(trace), trace);
        }
    }

    private static String eventKey(ParcelTrace trace) {
        return trace.getScanTime().getTime() + "\n" + trace.getDescription();
    }

    static ParcelTrace convert(JsonNode event) {
        String details = event.path("details").asText("").trim();
        String state = event.path("state").asText("").trim();
        String place = event.path("place").asText("").trim();
        String time = event.path("date").asText("").trim();
        if (details.isEmpty() || state.isEmpty()) throw new IllegalArgumentException("Incomplete CNE event");
        ParcelTrace trace = new ParcelTrace();
        trace.setScanTime(Timestamp.valueOf(LocalDateTime.parse(time.replace(' ', 'T'))));
        trace.setDescription(details);
        trace.setDescriptionEn(details);
        trace.setTraceStatus(state);
        trace.setTraceLocation(place);
        if ("3".equals(state)) trace.setScanType("End Delivered");
        String key = eventKey(trace);
        trace.setTraceCode(DigestUtils.md5DigestAsHex(key.getBytes(StandardCharsets.UTF_8)).substring(0, 10));
        return trace;
    }
}
