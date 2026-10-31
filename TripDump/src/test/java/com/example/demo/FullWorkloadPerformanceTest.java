package com.example.demo;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Full proposal-sized NFR benchmark: 20 distinct accounts, 100 trips, 100 stops per trip.
 * Invoked ONLY by `./gradlew nfrFullTest`, isolated H2 database, random local port.
 * This is a local test on the developer's hardware, not a production SLA guarantee.
 */
@Tag("nfr-full")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "server.port=0", "app.demo-data=false",
        "spring.datasource.url=jdbc:h2:mem:nfr_full;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=true", "spring.main.lazy-initialization=false"
})
class FullWorkloadPerformanceTest {
    private static final int USERS = 20, TRIPS = 100, STOPS_EACH = 100, REQUESTS_EACH = 20;
    private static final String PASS = "NfrLocal123";
    private static final Pattern TOKEN = Pattern.compile("\\\"token\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");
    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired TripRepository trips;
    @Autowired TripMemberRepository memberships;
    @Autowired ItineraryStopRepository stops;
    @Autowired BCryptPasswordEncoder encoder;

    @Test void full100Trip100Stop20DistinctUserWorkload() throws Exception {
        String base = "http://127.0.0.1:" + port;
        String hash = encoder.encode(PASS);
        List<User> people = new ArrayList<>();
        for (int i = 0; i < USERS; i++) {
            people.add(users.save(User.builder().name("Benchmark User " + i)
                    .email("nfr-user-" + i + "@example.test")
                    .password(hash).emailVerified(true).build()));
        }
        List<Long> tripIds = new ArrayList<>();
        for (int i = 0; i < TRIPS; i++) {
            Trip trip = trips.save(Trip.builder().city("Benchmark City").title("Benchmark Trip " + i)
                    .dates("1–5 November").groupSize(1).build());
            memberships.save(TripMember.builder().trip(trip).user(people.get(i % USERS)).role("OWNER").build());
            List<ItineraryStop> batch = new ArrayList<>(STOPS_EACH);
            for (int j = 0; j < STOPS_EACH; j++) {
                batch.add(ItineraryStop.builder().trip(trip).dayNumber(j / 20 + 1)
                        .orderIndex(j % 20).name("Benchmark Activity " + j).category("ACTIVITY")
                        .source("MANUAL").status("PROPOSED").build());
            }
            stops.saveAll(batch);
            tripIds.add(trip.getId());
        }
        assertEquals(TRIPS, trips.count());
        assertEquals(TRIPS * STOPS_EACH, stops.count());
        assertEquals(USERS, users.count());

        List<HttpClient> clients = new ArrayList<>();
        for (User user : people) {
            HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER))
                    .connectTimeout(Duration.ofSeconds(8)).build();
            HttpResponse<String> csrf = client.send(HttpRequest.newBuilder(URI.create(base + "/api/auth/csrf"))
                    .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
            Matcher match = TOKEN.matcher(csrf.body());
            assertEquals(200, csrf.statusCode(), "CSRF bootstrap");
            assertTrue(match.find(), "CSRF token must be present");
            String payload = "{\"email\":\"" + user.getEmail() + "\",\"password\":\"" + PASS + "\"}";
            HttpResponse<String> signedIn = client.send(HttpRequest.newBuilder(URI.create(base + "/api/auth/login"))
                    .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                    .header("X-CSRF-Token", match.group(1))
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, signedIn.statusCode(), "Login failed for " + user.getEmail() + ": " + signedIn.body());
            clients.add(client);
        }
        List<URI> listUrls = Collections.nCopies(USERS, URI.create(base + "/api/trips"));
        List<URI> detailUrls = new ArrayList<>();
        for (int i = 0; i < USERS; i++) detailUrls.add(URI.create(base + "/api/trips/" + tripIds.get(i)));
        System.out.printf("NFR full workload: %d distinct users; %d trips; %d stops per trip; %d total stops;%n",
                USERS, TRIPS, STOPS_EACH, STOPS_EACH * TRIPS);
        System.out.printf("Host: %s; JVM: %s; CPUs: %d; memory: %d MB; database: isolated H2%n",
                System.getProperty("os.name"), System.getProperty("java.version"),
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / 1048576);
        measure("GET /api/trips", clients, listUrls);
        measure("GET /api/trips/{id} (100 stops)", clients, detailUrls);
        System.out.println("Interpretation: p95 < 500ms is the proposal's LOCAL non-AI API target. Browser interaction and AI response targets need separate checks.");
    }

    private static void measure(String label, List<HttpClient> clients, List<URI> urls) throws Exception {
        for (int i = 0; i < clients.size(); i++) assertEquals(200, fetch(clients.get(i), urls.get(i)), "Warm-up " + label);
        List<Double> times = Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.atomic.AtomicInteger failures = new java.util.concurrent.atomic.AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(USERS);
        List<Future<?>> futures = new ArrayList<>();
        long begin;
        try {
            for (int i = 0; i < USERS; i++) {
                final int n = i;
                futures.add(pool.submit(() -> {
                    try {
                        start.await();
                        for (int j = 0; j < REQUESTS_EACH; j++) {
                            long t0 = System.nanoTime();
                            int status = fetch(clients.get(n), urls.get(n));
                            double ms = (System.nanoTime() - t0) / 1e6;
                            times.add(ms);
                            if (status != 200) failures.incrementAndGet();
                        }
                    } catch (Exception e) { failures.incrementAndGet(); }
                    return null;
                }));
            }
            begin = System.nanoTime();
            start.countDown();
            for (Future<?> f : futures) f.get();
        } finally { pool.shutdownNow(); }
        double seconds = (System.nanoTime() - begin) / 1e9;
        Collections.sort(times);
        assertEquals(USERS * REQUESTS_EACH, times.size(), "Missing latency samples for " + label);
        assertEquals(0, failures.get(), "Non-200 or failed requests for " + label);
        double p95 = times.get((int)Math.ceil(times.size() * .95) - 1);
        double avg = times.stream().mapToDouble(d -> d).average().orElse(0);
        System.out.printf(java.util.Locale.ROOT, "%s: requests=%d errors=%d mean=%.1fms p95=%.1fms max=%.1fms throughput=%.1f rps (%s 500ms target)%n",
                label, times.size(), failures.get(), avg, p95, times.get(times.size()-1), times.size()/seconds,
                p95 < 500 ? "meets" : "does NOT meet");
    }
    private static int fetch(HttpClient client, URI uri) throws Exception {
        return client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).GET().build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
