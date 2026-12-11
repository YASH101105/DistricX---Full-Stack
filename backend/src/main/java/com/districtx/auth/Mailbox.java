package com.districtx.auth;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
class Mailbox {
    private final String directory, from;
    private final ObjectProvider<JavaMailSender> smtp;
    Mailbox(@Value("${districtx.auth.mail-dir}") String directory, @Value("${districtx.auth.sender}") String from,
            ObjectProvider<JavaMailSender> smtp) {
        this.directory=directory; this.from=from; this.smtp=smtp;
    }
    void send(String address, String purpose, String token) {
        String body = "DistrictX account " + purpose + "\nTo: " + address + "\nToken: " + token + "\n";
        if (!directory.isBlank()) {
            try {
                Path folder = Files.createDirectories(Path.of(directory), PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
                Path mail = Files.createTempFile(folder, purpose+"-", ".txt", PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------")));
                Files.writeString(mail, body);
                return;
            } catch (IOException failure) { throw new IllegalStateException("Local mailbox unavailable", failure); }
        }
        var message = new SimpleMailMessage();
        message.setFrom(from); message.setTo(address); message.setSubject("DistrictX account "+purpose); message.setText(body);
        smtp.getObject().send(message);
    }
}
