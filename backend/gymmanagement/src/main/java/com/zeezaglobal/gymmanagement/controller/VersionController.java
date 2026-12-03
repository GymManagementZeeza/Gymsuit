package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.VersionResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Public build version: the date and time the running jar was built, as
 * {@code yyyy.MM.dd.HHmm} (IST). Every commit triggers a fresh Jenkins build, so every
 * deploy carries a new version — no manual bump. Use it to check which build is live.
 */
@RestController
@RequestMapping("/api/version")
public class VersionController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter VERSION_FORMAT =
            DateTimeFormatter.ofPattern("yyyy.MM.dd.HHmm").withZone(IST);
    private static final DateTimeFormatter ISO_FORMAT =
            DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(IST);

    private final BuildProperties buildProperties;

    public VersionController(ObjectProvider<BuildProperties> buildProperties) {
        this.buildProperties = buildProperties.getIfAvailable();
    }

    @GetMapping
    public VersionResponse version() {
        if (buildProperties == null || buildProperties.getTime() == null) {
            return new VersionResponse("dev", null);
        }
        return new VersionResponse(
                VERSION_FORMAT.format(buildProperties.getTime()),
                ISO_FORMAT.format(buildProperties.getTime()));
    }
}
