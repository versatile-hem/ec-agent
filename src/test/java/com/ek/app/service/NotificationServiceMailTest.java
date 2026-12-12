package com.ek.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

/** Sends real SMTP to a tiny in-process server, so the attachment path is exercised without any Gmail login. */
class NotificationServiceMailTest {

    private ServerSocket server;
    private final List<String> received = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startSmtpStub() throws Exception {
        server = new ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            try (Socket s = server.accept();
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                    PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                out.print("220 stub\r\n");
                out.flush();
                StringBuilder data = new StringBuilder();
                boolean inData = false;
                String line;
                while ((line = in.readLine()) != null) {
                    if (inData) {
                        if (line.equals(".")) {
                            inData = false;
                            received.add(data.toString());
                            reply(out, "250 queued");
                        } else {
                            data.append(line).append('\n');
                        }
                    } else if (line.toUpperCase().startsWith("DATA")) {
                        inData = true;
                        reply(out, "354 go");
                    } else if (line.toUpperCase().startsWith("QUIT")) {
                        reply(out, "221 bye");
                        break;
                    } else {
                        reply(out, "250 ok");
                    }
                }
            } catch (Exception ignored) {
                // the stub just ends
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private static void reply(PrintWriter out, String text) {
        out.print(text + "\r\n");
        out.flush();
    }

    @AfterEach
    void stop() throws Exception {
        server.close();
    }

    private NotificationService service(String username) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(server.getLocalPort());
        @SuppressWarnings("unchecked")
        ObjectProvider<org.springframework.mail.javamail.JavaMailSender> provider = org.mockito.Mockito.mock(ObjectProvider.class);
        org.mockito.Mockito.when(provider.getIfAvailable()).thenReturn(sender);
        NotificationService service = new NotificationService(provider);
        ReflectionTestUtils.setField(service, "mailUsername", username);
        ReflectionTestUtils.setField(service, "recipients", "a@example.com");
        return service;
    }

    @Test
    void sendsTheReportAsAnAttachmentToEveryRecipient() throws Exception {
        service("sender@example.com").sendWithAttachment(
                List.of("one@example.com", "two@example.com"), "Flipkart GST report - 2026-11", "Attached.",
                "flipkart-gst-report-2026-11.csv", "gstin,amount\n1,2\n".getBytes());

        assertEquals(1, received.size());
        String mail = received.get(0);
        assertTrue(mail.contains("Subject: Flipkart GST report - 2026-11"));
        assertTrue(mail.contains("one@example.com") && mail.contains("two@example.com"));
        assertTrue(mail.contains("flipkart-gst-report-2026-11.csv"));
        assertTrue(mail.contains("Content-Disposition: attachment"));
    }

    @Test
    void failsLoudlyWhenMailIsNotConfigured() {
        assertThrows(IllegalStateException.class, () -> service("").sendWithAttachment(
                List.of("one@example.com"), "s", "t", "f.csv", new byte[] { 1 }));
        assertThrows(IllegalStateException.class, () -> service("sender@example.com").sendWithAttachment(
                List.of(), "s", "t", "f.csv", new byte[] { 1 }));
    }
}
