package art.arcane.volmlib.util.editor.service;

import static art.arcane.volmlib.util.editor.service.ServiceFixtures.JSON;
import static art.arcane.volmlib.util.editor.service.ServiceFixtures.PRODUCT;
import static art.arcane.volmlib.util.editor.service.ServiceFixtures.TOML;
import static art.arcane.volmlib.util.editor.service.ServiceFixtures.settings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import art.arcane.volmlib.util.editor.DurableFiles;
import art.arcane.volmlib.util.editor.EditorFixtures.MutableClock;
import art.arcane.volmlib.util.editor.EditorTokens;
import art.arcane.volmlib.util.editor.PairingCode;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Host;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Module;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Scope;
import art.arcane.volmlib.util.editor.service.ServiceFixtures.Ways;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditorServiceTest {
    private static final String LISTEN = "listen 127.0.0.1:9797", DIAL = "dial wss://relay.example";

    @TempDir Path data;
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-27T10:00:00Z"));
    private final Host host = new Host();
    private final Ways ways = new Ways();
    private Module module;
    private ServiceFixtures.Reports reports;
    private EditorService<Scope> service;

    @AfterEach
    void stop() { if (service != null) service.close(); }

    private EditorService<Scope> start(EditorSpec<Scope> spec, EditorServiceSettings settings) throws IOException {
        service = new EditorService<>(spec, data, host, settings, DurableFiles::replace, (EditorContext<Scope> context) -> {
            module = new Module(context);
            module.reports = reports;
            return module;
        }, clock, ways);
        service.start();
        return service;
    }

    private PairingCode pair(boolean nearby) throws IOException {
        String url = service.pair(ServiceFixtures.grant(), nearby).url();
        assertTrue(url.startsWith("https://atlas.example/#/pair/ATL1."));
        return PairingCode.decode(PRODUCT, url.substring(url.indexOf("ATL1.")));
    }

    private void use(PairingCode code) throws Exception { service.context().orElseThrow().tokens().exchange(code.tokenId(), code.secret(), Optional.empty()); }

    @Test
    void aServerNobodyPairedOpensNothing() throws Exception {
        start(TOML, settings(true, true));
        assertEquals(List.of(), ways.calls);
        assertEquals("Editor ready | listener waits for the first pairing | relay waits for the first pairing | 0 tokens", service.headline());
        assertEquals("", service.problem());
    }

    @Test
    void theFirstLinkOpensBothWays() throws Exception {
        start(TOML, settings(true, true));
        PairingCode code = pair(true);
        assertEquals(List.of(DIAL, LISTEN), ways.calls);
        assertEquals(Optional.of("http://127.0.0.1:9797"), code.directUrl());
        assertEquals(Optional.of("wss://relay.example"), code.relayUrl());
        assertEquals(List.of("read", "draw"), code.scopes());
        assertEquals(Optional.of("Twin Peaks"), code.serverName());
        pair(true);
        assertEquals(2, ways.calls.size());
        String fingerprint = service.context().orElseThrow().identity().fingerprint();
        assertEquals(List.of("Editor ready | listener 127.0.0.1:9797 (http) 0/64 connections | relay wss://relay.example registered | 0 tokens, 2 pairings | 0 streams",
                "Fingerprint " + fingerprint), service.status());
        assertEquals(List.of("Editor relay connecting to wss://relay.example as " + fingerprint, "Editor listener 127.0.0.1:9797 (http) 0/64 connections"), host.logs);
    }

    @Test
    void aTokenFromBeforeARestartOpensBothWaysAtStart() throws Exception {
        start(TOML, settings(true, true));
        use(pair(true));
        service.close();
        ways.calls.clear();
        start(TOML, settings(true, true));
        assertEquals(List.of(DIAL, LISTEN), ways.calls);
        assertEquals("Editor ready | listener :9797 | relay registered | 1 token", service.headline());
    }

    @Test
    void bothWaysCloseADayAfterTheLastTokenEnded() throws Exception {
        start(TOML, settings(true, true));
        use(pair(true));
        clock.advance(Duration.ofDays(3));
        service.second();
        service.revoke("all");
        clock.advance(EditorService.LINGER.minusSeconds(1));
        service.second();
        assertFalse(ways.calls.contains("listener closed"), "a browser that was closed still hears that its pairing ended");
        clock.advance(Duration.ofSeconds(1));
        service.second();
        assertEquals(List.of(DIAL, LISTEN, "relay closed", "listener closed"), ways.calls);
        assertEquals("idle", module.seen.getLast());
        assertEquals("Editor ready | listener waits for the first pairing | relay waits for the first pairing | 0 tokens", service.headline());
        pair(true);
        assertEquals(List.of(DIAL, LISTEN), ways.calls.subList(4, 6));
    }

    @Test
    void aLinkNamesLoopbackOnlyForSomebodyAtThisComputer() throws Exception {
        start(JSON, settings(true, true));
        assertEquals(Optional.empty(), pair(false).directUrl());
        assertEquals(Optional.of("http://127.0.0.1:9797"), pair(true).directUrl());
        service.settings(settings(true, false));
        assertEquals(Optional.of("http://127.0.0.1:9797"), pair(false).directUrl());
        assertEquals(Optional.empty(), pair(false).relayUrl());
        service.settings(settings(true, true, "127.0.0.1", 9797, "https://town.example/map", ""));
        assertEquals(Optional.of("https://town.example/map"), pair(false).directUrl());
        service.settings(settings(true, true, "10.1.2.3", 9797, "", "tls.pem"));
        assertEquals(Optional.of("https://10.1.2.3:9797"), pair(false).directUrl());
        service.settings(settings(true, true, "0.0.0.0", 9797, "", "tls.pem"));
        assertEquals(Optional.empty(), pair(true).directUrl());
        service.settings(settings(true, true, "::1", 0, "", ""));
        assertEquals(Optional.of("http://localhost:50123"), pair(true).directUrl());
    }

    @Test
    void aLinkNothingCanReachIsRefusedWithWhatToSet() throws Exception {
        start(JSON, settings(false, false));
        assertEquals("Nothing can reach this server: enable editor.listenerEnabled or editor.relayEnabled", refused());
        assertEquals("no listener or relay; turn one on in editor in atlas.json", service.problem());
        service.settings(settings(true, false, "0.0.0.0", 9797, "", "tls.pem"));
        assertEquals("Nothing can reach this server: set editor.advertisedUrl to its address in atlas.json", refused());
        ways.portTaken = true;
        service.settings(settings(true, false));
        assertEquals("Nothing can reach this server: the listener failed: cannot bind 127.0.0.1:9797 (Address already in use); set editor.port to a free port or editor.listenerEnabled to false", refused());
        assertEquals(0, service.context().orElseThrow().tokens().pendingPairings());
        service.close();
        start(TOML, settings(false, false));
        assertEquals("Nothing can reach this server: enable [editor] listenerEnabled or relayEnabled", refused());
        assertEquals("no listener or relay; turn one on in [editor]", service.problem());
    }

    private String refused() { return assertThrows(IOException.class, () -> service.pair(ServiceFixtures.grant(), false)).getMessage(); }

    @Test
    void aTakenPortLeavesTheRelay() throws Exception {
        ways.portTaken = true;
        start(TOML, settings(true, true));
        assertEquals(Optional.empty(), pair(true).directUrl());
        String problem = "cannot bind 127.0.0.1:9797 (Address already in use); set [editor] port to a free port or listenerEnabled = false. The relay still works";
        assertEquals(List.of("Editor listener failed: " + problem), host.warnings);
        assertEquals("Editor ready | listener failed | relay registered | 0 tokens, 1 pairing | listener failed: " + problem, service.headline());
    }

    @Test
    void aTakenPortIsTriedAgainAndNamedOnce() throws Exception {
        ways.portTaken = true;
        start(TOML, settings(true, true));
        assertFalse(service.listenerFailed(), "it waits for the first pairing");
        pair(true);
        assertTrue(service.listenerFailed());
        for (int second = 0; second < 3 * EditorService.LISTENER_RETRY; second++) service.second();
        assertEquals(List.of(DIAL, LISTEN, LISTEN, LISTEN, LISTEN), ways.calls);
        assertEquals(1, host.warnings.size());
        ways.portTaken = false;
        for (int second = 0; second < EditorService.LISTENER_RETRY; second++) service.second();
        assertFalse(service.listenerFailed());
        assertEquals("", service.problem());
        assertEquals(Optional.of("http://127.0.0.1:9797"), pair(true).directUrl());
    }

    @Test
    void theWaitingLinkLimitIsNamed() throws Exception {
        start(TOML, settings(true, true));
        for (int link = 0; link < EditorTokens.MAXIMUM_PAIRINGS; link++) pair(true);
        assertEquals("Too many pairing links are waiting; let some expire or revoke them first", refused());
    }

    @Test
    void settingsRestartOnlyWhatTheyTouch() throws Exception {
        start(TOML, settings(true, true));
        service.settings(settings(true, true, "127.0.0.1", 9798, "", ""));
        assertEquals(List.of(), ways.calls, "nothing opens before the first pairing");
        use(pair(true));
        ways.calls.clear();
        service.settings(settings(true, true, "127.0.0.1", 9799, "", ""));
        assertEquals(List.of("listener closed", "listen 127.0.0.1:9799"), ways.calls);
        ways.calls.clear();
        service.settings(settings(true, false, "127.0.0.1", 9799, "", ""));
        assertEquals(List.of("relay closed", "listener settings"), ways.calls);
        assertEquals("Editor relay stopped by atlas.toml", host.logs.getLast());
        service.settings(settings(false, true, "127.0.0.1", 9799, "", ""));
        assertEquals("Editor listener stopped by atlas.toml", host.logs.getLast());
        assertEquals(1, service.context().orElseThrow().tokens().list().size());
        assertEquals(List.of("settings", "settings", "settings", "settings"), module.seen.stream().filter("settings"::equals).toList());
    }

    @Test
    void theEditorSwitchesOffAndOnWhileTheServerRuns() throws Exception {
        start(JSON, settings(true, true));
        use(pair(true));
        EditorServiceSettings on = settings(true, true);
        EditorServiceSettings off = new EditorServiceSettings(false, "", on.editorUrl(), true, "127.0.0.1", 9797, "", List.of(), "", "", on.allowedOrigins(), 7, 1024 * 1024, 8, 20, 10, 64, 20,
                true, on.relayUrl(), 1, 60, 1024 * 1024, 64);
        service.settings(off);
        assertEquals(List.of("Editor disabled; set editor.enabled to true in atlas.json"), service.status());
        assertEquals("The editor is disabled; set editor.enabled to true in atlas.json", refused());
        assertEquals("close", module.seen.getLast());
        assertEquals(Optional.empty(), service.context());
        ways.calls.clear();
        service.settings(on);
        assertEquals(List.of(DIAL, LISTEN), ways.calls);
        assertEquals(List.of("Editor disabled by atlas.json", "Editor enabled by atlas.json"), host.logs.stream().filter((String line) -> line.endsWith("by atlas.json")).toList());
    }

    @Test
    void anUnreachableRelayIsToldToWhoWaitsWithALinkThatHasNothingElse() throws Exception {
        ways.registered = false;
        start(JSON, settings(true, true));
        pair(true);
        service.second();
        clock.advance(EditorService.RELAY_GRACE);
        service.second();
        assertEquals(List.of(), host.notices, "the link also names the listener");
        pair(false);
        service.second();
        service.second();
        assertEquals(List.of("Cooper's editor could not pair: the relay wss://relay.example is unreachable"), host.notices);
        assertTrue(service.status().getFirst().contains("relay wss://relay.example connecting"));
        ways.unreachable = Optional.of("no route");
        assertTrue(service.status().getLast().endsWith(" | relay unreachable (no route); the direct listener still works"));
    }

    @Test
    void stoppingTellsStreamsBeforeTheWaysClose() throws Exception {
        start(TOML, settings(true, true));
        use(pair(true));
        ServiceFixtures.Sink sink = new ServiceFixtures.Sink() {
            @Override
            public void close() {
                super.close();
                ways.calls.add("stream closed");
            }
        };
        service.context().orElseThrow().streams().open("tok_x", sink);
        ways.calls.clear();
        service.close();
        assertEquals("server-stopping", sink.frames.getLast().get("reason").getAsString());
        assertEquals(List.of("stream closed", "relay closed", "listener closed"), ways.calls);
        assertEquals(List.of("Editor stopped"), service.status());
        assertEquals("The editor is stopped", assertThrows(IOException.class, () -> service.revoke("all")).getMessage());
    }

    @Test
    void aModuleThatCannotOpenStopsTheEditorWithItsReason() {
        service = new EditorService<>(TOML, data, host, settings(true, true), DurableFiles::replace, (EditorContext<Scope> context) -> { throw new IOException("no maps"); }, clock, ways);
        assertThrows(IOException.class, service::start);
        assertEquals("Editor failed: no maps", service.headline());
    }

    @Test
    void whatAModuleAsksForLaterRunsOnce() throws Exception {
        start(TOML, settings(true, true));
        CountDownLatch ran = new CountDownLatch(1);
        module.context.later(Duration.ofMillis(5), ran::countDown);
        assertTrue(ran.await(5, TimeUnit.SECONDS));
    }

    @Test
    void fileWorkRunsOnTheHostsLaneWhenItHasOne() throws Exception {
        List<Runnable> lane = new ArrayList<>();
        host.files = Optional.of(lane::add);
        start(TOML, settings(true, true));
        List<String> done = new ArrayList<>();
        module.context.files("Maps could not be swept", () -> done.add("swept"));
        assertEquals(List.of(), done);
        lane.getFirst().run();
        assertEquals(List.of("swept"), done);
    }

    @Test
    void anUploadRouteTakesLargerBodiesAndItsLimitChangesInPlace() throws Exception {
        start(TOML, uploads(16));
        pair(true);
        assertEquals("/v1/maps/import", ways.listening.uploadRoute());
        assertEquals(16, ways.listening.uploadBodyBytes());
        assertEquals(1024 * 1024, ways.listening.requestBodyBytes());
        ways.calls.clear();
        service.settings(uploads(32));
        assertEquals(List.of("listener settings"), ways.calls);
        assertEquals(32, ways.listening.uploadBodyBytes());
    }

    private static EditorServiceSettings uploads(int bytes) { return settings(true, true).withUploads("/v1/maps/import", bytes); }

    @Test
    void aTaskThatFailsEverySecondIsLoggedOnceInTenMinutes() throws Exception {
        start(TOML, settings(true, true));
        pair(true);
        module.whileTicking = () -> { throw new IllegalStateException("no maps"); };
        for (int second = 0; second < 3; second++) service.guard(service::second).run();
        assertEquals(List.of("Editor task failed: IllegalStateException: no maps"), host.warnings);
        clock.advance(Duration.ofMinutes(10));
        service.guard(service::second).run();
        assertEquals(2, host.warnings.size());
    }

    @Test
    void anErrorDoesNotEndTheTimers() throws Exception {
        start(TOML, settings(true, true));
        pair(true);
        module.whileTicking = () -> { throw new NoClassDefFoundError("Maps"); };
        service.guard(service::second).run();
        assertEquals(List.of("Editor task failed: NoClassDefFoundError: Maps"), host.warnings);
    }

    @Test
    void anUnreachableRelayReachesTheModulesOwnReports() throws Exception {
        ways.registered = false;
        reports = new ServiceFixtures.Reports();
        start(JSON, settings(true, true));
        String link = pair(false).tokenId();
        service.second();
        clock.advance(EditorService.RELAY_GRACE);
        service.second();
        assertEquals(List.of("refused " + link + ": the relay wss://relay.example is unreachable"), reports.lines);
    }
}
