package com.zeezaglobal.gymmanagement.dto;

/** The running build's version: its build date and time ({@code yyyy.MM.dd.HHmm}, IST). */
public record VersionResponse(String version, String builtAt) {
}
