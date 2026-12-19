package com.ek.app.printagent;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class PrintAgentTest {

    static class FakeApi implements AgentApi {
        int signIns;
        boolean expireOnce;
        boolean wrongSecret;
        boolean paused;
        long version = 1;
        List<Label> queue = new ArrayList<>();
        final List<String> results = new ArrayList<>();
        int polls;

        @Override public void signIn() {
            if (wrongSecret) throw new Unauthorized("not accepted");
            signIns++;
        }
        @Override public Config config() {
            if (expireOnce) { expireOnce = false; throw new Unauthorized("expired"); }
            return new Config(version, 15, 0, 10, "TSC", 100, 150, paused);
        }
        @Override public List<Label> poll(String h, String v, List<String> p) {
            polls++;
            List<Label> out = queue;
            queue = new ArrayList<>();
            return out;
        }
        @Override public void result(long id, boolean ok, String error) { results.add(id + ":" + ok + (error == null ? "" : ":" + error)); }
    }

    static AgentApi.Label label(long id) {
        return new AgentApi.Label(id, "S" + id, "SHIPMENT", "SKU", ("%PDF" + id).getBytes());
    }

    PrintAgent agent(FakeApi api, PrintAgent.Printer p, List<String> log) {
        return new PrintAgent(api, p, "PC", "1.0", log::add) {
            @Override protected void sleep(long ms) { }
        };
    }

    PrintAgent.Printer printer(List<Long> printed, long failId) {
        return new PrintAgent.Printer() {
            @Override public boolean print(byte[] pdf, AgentApi.Config c, AgentApi.Label l) {
                if (l.id() == failId) return false;
                printed.add(l.id());
                return true;
            }
            @Override public List<String> installed() { return List.of("TSC"); }
        };
    }

    @Test
    void printsEachLabelAndReportsEachResultSeparately() {
        FakeApi api = new FakeApi();
        api.queue = new ArrayList<>(List.of(label(1), label(2), label(3)));
        List<Long> printed = new ArrayList<>();
        int n = agent(api, printer(printed, 2), new ArrayList<>()).runOnce();
        assertEquals(2, n);
        assertEquals(List.of(1L, 3L), printed);
        assertEquals(List.of("1:true", "2:false:the printer did not accept the label", "3:true"), api.results);
    }

    @Test
    void aPrinterThatThrowsIsReportedNotCrashed() {
        FakeApi api = new FakeApi();
        api.queue = new ArrayList<>(List.of(label(1)));
        PrintAgent.Printer boom = new PrintAgent.Printer() {
            @Override public boolean print(byte[] pdf, AgentApi.Config c, AgentApi.Label l) { throw new IllegalStateException("paper out"); }
            @Override public List<String> installed() { return List.of(); }
        };
        assertEquals(0, agent(api, boom, new ArrayList<>()).runOnce());
        assertEquals(List.of("1:false:paper out"), api.results);
    }

    @Test
    void anExpiredSignInIsRenewedOnceAndTheRoundContinues() {
        FakeApi api = new FakeApi();
        PrintAgent a = agent(api, printer(new ArrayList<>(), -1), new ArrayList<>());
        a.runOnce();
        assertEquals(1, api.signIns);
        api.expireOnce = true;
        api.queue = new ArrayList<>(List.of(label(7)));
        assertEquals(1, a.runOnce());
        assertEquals(2, api.signIns);
    }

    @Test
    void aWrongSecretStopsInsteadOfLooping() {
        FakeApi api = new FakeApi();
        api.wrongSecret = true;
        assertThrows(AgentApi.Unauthorized.class, () -> agent(api, printer(new ArrayList<>(), -1), new ArrayList<>()).runOnce());
        assertEquals(0, api.signIns);
    }

    @Test
    void pausedMeansNoPollingAndASettingsChangeIsLoggedOnce() {
        FakeApi api = new FakeApi();
        api.paused = true;
        List<String> log = new ArrayList<>();
        PrintAgent a = agent(api, printer(new ArrayList<>(), -1), log);
        a.runOnce();
        a.runOnce();
        assertEquals(0, api.polls);
        assertEquals(1, log.stream().filter(s -> s.startsWith("Settings updated")).count());
        api.version = 2;
        a.runOnce();
        assertEquals(2, log.stream().filter(s -> s.startsWith("Settings updated")).count());
        assertTrue(a.pollSeconds() >= 5 && a.pollSeconds() <= 120);
    }
}
