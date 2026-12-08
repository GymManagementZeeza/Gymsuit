package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.service.AdmsService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/**
 * ADMS ("iclock" push protocol) endpoints that eSSL / ZKTeco terminals call. The paths are fixed by the
 * device firmware. Devices can't log in, so only serial numbers a gym has registered are accepted.
 * Request bodies are never logged: some tables carry biometric templates.
 */
@Slf4j
@RestController
@RequestMapping("/iclock")
@RequiredArgsConstructor
public class AdmsController {

    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;

    private final AdmsService admsService;

    /** Handshake: tells the device what to upload and how often. */
    @GetMapping({"/cdata", "/cdata.aspx"})
    public ResponseEntity<String> handshake(HttpServletRequest request) {
        return forDevice(request, device -> """
                GET OPTION FROM: %s
                ATTLOGStamp=%s
                OPERLOGStamp=9999
                ATTPHOTOStamp=9999
                ErrorDelay=30
                Delay=10
                TransTimes=00:00;12:00
                TransInterval=1
                TransFlag=TransData AttLog
                TimeZone=330
                Realtime=1
                Encrypt=None
                """.formatted(device.getSerialNumber(),
                device.getAttLogStamp() == null ? "None" : device.getAttLogStamp()));
    }

    @PostMapping({"/cdata", "/cdata.aspx"})
    public ResponseEntity<String> upload(HttpServletRequest request) throws IOException {
        // Read the body before anything asks for a parameter: some firmware labels it as form data.
        byte[] bytes = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) {
            return text(HttpStatus.CONTENT_TOO_LARGE, "ERROR");
        }
        return forDevice(request, device -> {
            // Only attendance is kept; user lists and templates are acknowledged and dropped.
            if (!"ATTLOG".equalsIgnoreCase(query(request, "table"))) {
                return "OK";
            }
            int received = admsService.receiveAttendance(device.getSerialNumber(),
                    new String(bytes, StandardCharsets.UTF_8), query(request, "Stamp"));
            return "OK: " + received;
        });
    }

    /** The device asking whether the server has commands for it. We have none. */
    @GetMapping({"/getrequest", "/getrequest.aspx", "/ping"})
    public ResponseEntity<String> poll(HttpServletRequest request) {
        return forDevice(request, device -> "OK");
    }

    @PostMapping({"/devicecmd", "/devicecmd.aspx"})
    public ResponseEntity<String> commandResult(HttpServletRequest request) {
        return forDevice(request, device -> "OK");
    }

    private ResponseEntity<String> forDevice(HttpServletRequest request, Function<AttendanceDevice, String> reply) {
        String serialNumber = query(request, "SN");
        if (serialNumber == null || !serialNumber.matches("[A-Za-z0-9_-]{1,64}")) {
            return text(HttpStatus.BAD_REQUEST, "ERROR");
        }
        return admsService.contact(serialNumber)
                .map(device -> text(HttpStatus.OK, reply.apply(device)))
                .orElseGet(() -> {
                    log.warn("ADMS request from unregistered device {}", serialNumber);
                    return text(HttpStatus.FORBIDDEN, "ERROR");
                });
    }

    private static String query(HttpServletRequest request, String name) {
        return UriComponentsBuilder.newInstance().query(request.getQueryString()).build()
                .getQueryParams().getFirst(name);
    }

    private static ResponseEntity<String> text(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(MediaType.TEXT_PLAIN).body(body);
    }
}
