import java.io.Console;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local-only NFR latency smoke test using 20 concurrent, separately authenticated sessions.
 * Do not interpret it as the proposal's full 20-distinct-user / 100-trip workload test.
 * Run: java scripts/NfrApiLoad.java [http://127.0.0.1:8080]
 */
public class NfrApiLoad {
    private static final int SESSIONS = 20;
    private static final int REQUESTS_PER_SESSION = 20;
    private static final Pattern CSRF = Pattern.compile("\\\"token\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");

    public static void main(String[] args) throws Exception {
        String base = args.length > 0 ? args[0].replaceAll("/+$", "") : "http://127.0.0.1:8080";
        if (!base.equals("http://127.0.0.1:8080") && !base.equals("http://localhost:8080")) {
            throw new IllegalArgumentException("Safety restriction: run against local TripDump on port 8080 only.");
        }
        String email = System.getenv().getOrDefault("NFR_TEST_EMAIL", "abdul@example.com");
        String password = System.getenv("NFR_TEST_PASSWORD");
        if (password == null || password.isBlank()) {
            Console console = System.console();
            if (console == null) throw new IllegalStateException("Run from an interactive terminal or set NFR_TEST_PASSWORD locally.");
            char[] typed = console.readPassword("Password for the local demo account: ");
            password = new String(typed);
            java.util.Arrays.fill(typed, '\0');
        }
        if (password.isBlank()) throw new IllegalArgumentException("A local demo password is required.");

        List<HttpClient> clients = new ArrayList<>();
        for (int i = 0; i < SESSIONS; i++) {
            HttpClient client = HttpClient.newBuilder()
                    .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER))
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
            String token = csrf(client, base);
            String body = "{\"email\":\"" + quote(email) + "\",\"password\":\"" + quote(password) + "\"}";
            HttpRequest login = HttpRequest.newBuilder(URI.create(base + "/api/auth/login"))
                    .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json")
                    .header("X-CSRF-Token", token)
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
            HttpResponse<String> res = client.send(login, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                throw new IllegalStateException("Login failed for local session " + (i + 1) + " (HTTP " + res.statusCode()
                        + "). Check demo data and credentials. No benchmark was run.");
            }
            clients.add(client);
        }

        for (HttpClient client : clients) {
            int status = getTrips(client, base);
            if (status != 200) throw new IllegalStateException("Warm-up /api/trips returned HTTP " + status);
        }
        List<Double> millis = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger errors = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(SESSIONS);
        List<Future<?>> workers = new ArrayList<>();
        try {
            for (HttpClient client : clients) {
                workers.add(pool.submit(() -> {
                    try {
                        start.await();
                        for (int j = 0; j < REQUESTS_PER_SESSION; j++) {
                            long t0 = System.nanoTime();
                            int status = getTrips(client, base);
                            millis.add((System.nanoTime() - t0) / 1_000_000.0);
                            if (status != 200) errors.incrementAndGet();
                        }
                    } catch (Exception e) { errors.incrementAndGet(); }
                }));
            }
            long wall = System.nanoTime();
            start.countDown();
            for (Future<?> f : workers) f.get();
            double wallSeconds = (System.nanoTime() - wall) / 1_000_000_000.0;
            Collections.sort(millis);
            if (millis.isEmpty()) throw new IllegalStateException("No latency samples recorded.");
            int p95Index = Math.max(0, (int) Math.ceil(millis.size() * .95) - 1);
            double sum = millis.stream().mapToDouble(Double::doubleValue).sum();
            System.out.printf("Sessions: %d (same demo account, separate cookies)%n", SESSIONS);
            System.out.printf("Requests: %d successful samples, %d errors%n", millis.size(), errors.get());
            System.out.printf("GET /api/trips: mean %.1f ms, p95 %.1f ms, max %.1f ms%n",
                    sum / millis.size(), millis.get(p95Index), millis.get(millis.size() - 1));
            System.out.printf("Throughput: %.1f requests/second%n", millis.size() / wallSeconds);
            System.out.println("IMPORTANT: This is a local latency smoke test, NOT proof of the proposed 100-trip, 100-items-per-trip or 20-distinct-user targets.");
            if (errors.get() > 0) System.exit(1);
        } finally { pool.shutdownNow(); }
    }

    private static String csrf(HttpClient client, String base) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/auth/csrf"))
                .timeout(Duration.ofSeconds(15)).GET().build();
        HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());
        Matcher matcher = CSRF.matcher(res.body());
        if (res.statusCode() != 200 || !matcher.find()) throw new IllegalStateException("Could not obtain a CSRF token");
        return matcher.group(1);
    }

    private static int getTrips(HttpClient client, String base) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/trips"))
                .timeout(Duration.ofSeconds(15)).GET().build();
        return client.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static String quote(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
}
