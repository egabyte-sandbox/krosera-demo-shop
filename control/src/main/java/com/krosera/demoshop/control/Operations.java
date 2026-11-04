package com.krosera.demoshop.control;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The demo controller's actions: "Hata üret" (generate), stop, reset, status.
 * Reintroducing a bug is a git revert of its merged fix followed by a local redeploy (no GitHub Actions).
 */
final class Operations {

    private static final Pattern ACTIVE = Pattern.compile("\"active\":\\[([0-9,]*)]");
    private static final Pattern COMMIT = Pattern.compile("\"commit\":\"([^\"]*)\"");

    private final Settings settings;
    private final GitFixes fixes;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Repo repo;
    private final TreeSet<Integer> wanted = new TreeSet<>();

    Operations(Settings settings) {
        this.settings = settings;
        this.fixes = new GitFixes(settings.repoDir(), settings.baseTag());
        this.repo = new Repo(settings, fixes);
    }

    /** "Hata üret": bring the bug back into the code if it was fixed, redeploy, then switch its traffic on. */
    synchronized String generate(int bugId) {
        BugFiles.Bug bug = BugFiles.of(bugId);
        wanted.addAll(shopActive());
        wanted.add(bugId);
        StringBuilder report = new StringBuilder();
        if (fixes.bugPresent(bug)) {
            report.append("bug ").append(bugId).append(" already in code");
        } else {
            report.append(repo.reintroduce(bug)).append("; ");
            report.append(redeploy());
        }
        setFlag(bugId, true);
        return report.append("; scenario ").append(bugId).append(" active").toString();
    }

    synchronized String stop(int bugId) {
        wanted.remove(bugId);
        setFlag(bugId, false);
        return "scenario " + bugId + " stopped";
    }

    /** "Sıfırla": close autofix PRs, restore the baseline tree, redeploy clean. */
    synchronized String reset() {
        wanted.clear();
        String report = repo.resetToBaseline();
        return report + "; " + redeploy();
    }

    synchronized String status() {
        List<String> rows = new ArrayList<>();
        String shop = shopState();
        TreeSet<Integer> active = parseActive(shop);
        for (BugFiles.Bug bug : BugFiles.ALL) {
            rows.add("{\"id\":%d,\"title\":%s,\"rootCause\":%s,\"inCode\":%b,\"active\":%b}".formatted(bug.id(),
                    json(bug.title()), json(bug.rootCause()), fixes.bugPresent(bug), active.contains(bug.id())));
        }
        Matcher commit = COMMIT.matcher(shop);
        return "{\"shopUp\":%b,\"commit\":%s,\"bugs\":[%s]}".formatted(!shop.isEmpty(),
                json(commit.find() ? commit.group(1) : ""), String.join(",", rows));
    }

    private String redeploy() {
        String scenarios = wanted.stream().map(String::valueOf).collect(Collectors.joining(","));
        long start = System.nanoTime();
        Shell.Result result = Shell.run(settings.repoDir(), Map.of("DEMO_SCENARIOS", scenarios), 600,
                settings.bash(), settings.deployScript());
        if (!result.ok()) {
            throw new IllegalStateException("redeploy failed (" + result.exit() + "): " + tail(result.output()));
        }
        waitForShop();
        return "redeployed in %d s".formatted((System.nanoTime() - start) / 1_000_000_000L);
    }

    private void waitForShop() {
        long deadline = System.currentTimeMillis() + 120_000;
        while (System.currentTimeMillis() < deadline) {
            if (call("GET", "/actuator/health").contains("UP")) {
                return;
            }
            sleep(1_000);
        }
        throw new IllegalStateException("shop did not become healthy within 120 s");
    }

    private void setFlag(int bugId, boolean on) {
        call("PUT", "/demo/api/scenarios/" + bugId + "?active=" + on);
    }

    private String shopState() {
        return call("GET", "/demo/api/scenarios");
    }

    private TreeSet<Integer> shopActive() {
        return parseActive(shopState());
    }

    private static TreeSet<Integer> parseActive(String shopJson) {
        TreeSet<Integer> active = new TreeSet<>();
        Matcher matcher = ACTIVE.matcher(shopJson);
        if (matcher.find() && !matcher.group(1).isBlank()) {
            for (String part : matcher.group(1).split(",")) {
                active.add(Integer.parseInt(part));
            }
        }
        return active;
    }

    /** Returns the response body, or an empty string when the shop is down. */
    private String call(String method, String path) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(settings.shopUrl() + path))
                    .timeout(Duration.ofSeconds(5)).method(method, HttpRequest.BodyPublishers.noBody()).build();
            return http.send(request, HttpResponse.BodyHandlers.ofString()).body();
        } catch (IOException e) {
            return "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String tail(String output) {
        String[] lines = output.split("\n");
        return String.join(" | ", java.util.Arrays.copyOfRange(lines, Math.max(0, lines.length - 5), lines.length));
    }

    static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
