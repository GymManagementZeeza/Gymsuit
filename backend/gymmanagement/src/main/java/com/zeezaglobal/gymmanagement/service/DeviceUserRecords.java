package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.Member;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Helpers for the tab separated "PIN=1\tName=A\tPri=0..." user records a terminal sends. */
final class DeviceUserRecords {

    /** The terminal's name field is short. */
    private static final int NAME_LENGTH = 24;

    private DeviceUserRecords() {
    }

    static String fit(String name) {
        String clean = name.replaceAll("\\p{Cntrl}", " ").strip();
        return clean.length() > NAME_LENGTH ? clean.substring(0, NAME_LENGTH).strip() : clean;
    }

    static String fullName(Member member) {
        return fit(member.getFirstName() + " " + member.getLastName());
    }

    static String nameOf(String record) {
        return Arrays.stream(record.split("\t"))
                .filter(field -> field.startsWith("Name="))
                .map(field -> field.substring(5))
                .findFirst()
                .orElse("");
    }

    /** The same record with only the name changed, so role, card, password and group survive. */
    static String withName(String record, String name) {
        List<String> fields = new ArrayList<>(Arrays.asList(record.split("\t", -1)));
        fields.removeIf(field -> field.startsWith("Name="));
        fields.add(Math.min(1, fields.size()), "Name=" + name);
        return String.join("\t", fields);
    }
}
