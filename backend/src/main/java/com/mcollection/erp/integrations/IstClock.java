package com.mcollection.erp.integrations;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;

/** IST clock + small shared helpers for the integrations module. */
@Service
public class IstClock {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    public LocalDate today() {
        return LocalDate.now(IST);
    }
}
