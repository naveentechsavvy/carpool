package com.carpooling.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Puts vehicles approved without a photo back to PENDING once their photo deadline passes. */
@Component
public class VehiclePhotoScheduler {

    private static final Logger log = LoggerFactory.getLogger(VehiclePhotoScheduler.class);

    private final AdminService admin;

    public VehiclePhotoScheduler(AdminService admin) {
        this.admin = admin;
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    public void expireMissingPhotos() {
        int n = admin.expireMissingPhotos();
        if (n > 0) {
            log.info("Vehicle photo deadline passed for {} vehicle(s)", n);
        }
    }
}
