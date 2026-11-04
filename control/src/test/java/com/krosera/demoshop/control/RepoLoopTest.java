package com.krosera.demoshop.control;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The git side of the infinite loop: fix merged -> reintroduce (revert) -> fix again -> reintroduce again -> reset. */
class RepoLoopTest {

    private static final String PAGER = "shop/src/main/java/com/krosera/demoshop/catalog/CatalogPager.java";
    private static final String TEST_FILE = "shop/src/test/java/PagerTest.java";

    @TempDir
    Path dir;
    private GitFixes fixes;
    private Repo repo;

    @BeforeEach
    void init() throws IOException {
        git("init", "-q", "-b", "main");
        git("config", "user.email", "demo@example.test");
        git("config", "user.name", "demo");
        write(PAGER, "buggy\n");
        write("README.md", "demo\n");
        git("add", "-A");
        git("commit", "-q", "-m", "baseline");
        git("tag", "demo-baseline");
        Settings settings = new Settings(dir, "demo-baseline", "main", "http://127.0.0.1:1", 0, "bash", "scripts/deploy-local.sh", false, "krosera/");
        fixes = new GitFixes(dir, "demo-baseline");
        repo = new Repo(settings, fixes);
    }

    @Test
    void bugComesBackAfterEveryFixForAnyNumberOfRounds() throws IOException {
        BugFiles.Bug bug = BugFiles.of(3);
        assertThat(fixes.bugPresent(bug)).isTrue();

        for (int round = 1; round <= 3; round++) {
            fix("fix round " + round);
            assertThat(fixes.bugPresent(bug)).as("fixed in round %d", round).isFalse();
            assertThat(fixes.activeFixes(bug)).hasSize(1);

            repo.reintroduce(bug);
            assertThat(fixes.bugPresent(bug)).as("reintroduced in round %d", round).isTrue();
            assertThat(fixes.activeFixes(bug)).isEmpty();
            assertThat(Files.exists(dir.resolve(TEST_FILE))).as("regression test is reverted with the fix").isFalse();
        }
    }

    @Test
    void resetRestoresBaselineAndForgetsEarlierFixes() throws IOException {
        BugFiles.Bug bug = BugFiles.of(3);
        fix("fix before reset");
        write("extra.txt", "live change\n");
        git("add", "-A");
        git("commit", "-q", "-m", "live demo change");

        repo.resetToBaseline();

        assertThat(fixes.bugPresent(bug)).isTrue();
        assertThat(Files.exists(dir.resolve("extra.txt"))).isFalse();

        fix("fix after reset");
        assertThat(fixes.activeFixes(bug)).hasSize(1);
        repo.reintroduce(bug);
        assertThat(fixes.bugPresent(bug)).isTrue();
    }

    private void fix(String message) throws IOException {
        write(PAGER, "fixed by " + message + "\n");
        write(TEST_FILE, "regression test\n");
        git("add", "-A");
        git("commit", "-q", "-m", message);
    }

    private void write(String name, String content) throws IOException {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private void git(String... args) {
        Shell.Result result = Shell.git(dir, args);
        assertThat(result.ok()).as(String.join(" ", args) + ": " + result.output()).isTrue();
    }
}
