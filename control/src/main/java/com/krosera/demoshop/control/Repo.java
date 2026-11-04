package com.krosera.demoshop.control;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Git changes made by the controller. In pull-request mode (default) every change goes through a branch and a
 * squash-merged PR on the demo repository, never a direct push to main. In local mode it commits in the work clone only.
 */
final class Repo {

    private static final Pattern PR_LINE = Pattern.compile("^(\\d+) (\\S+)$");

    private final Settings settings;
    private final GitFixes fixes;
    private final Path dir;

    Repo(Settings settings, GitFixes fixes) {
        this.settings = settings;
        this.fixes = fixes;
        this.dir = settings.repoDir();
    }

    /** Reverts the merged fix commit(s) of the bug (newest first) so the bug is back in the code. */
    String reintroduce(BugFiles.Bug bug) {
        syncWithRemote();
        List<String> active = fixes.activeFixes(bug);
        if (active.isEmpty()) {
            throw new IllegalStateException("bug " + bug.id() + " differs from baseline but no fix commit found");
        }
        String branch = startChange("reintroduce-bug-" + bug.id());
        for (String sha : active) {
            Shell.Result revert = fixes.isMerge(sha)
                    ? Shell.git(dir, "revert", "--no-edit", "-m", "1", sha)
                    : Shell.git(dir, "revert", "--no-edit", sha);
            if (!revert.ok()) {
                Shell.git(dir, "revert", "--abort");
                throw new IllegalStateException("cannot revert " + sha + ": " + revert.output());
            }
        }
        String body = active.stream().map(s -> "This reverts commit " + s + ".").reduce((a, b) -> a + "\n" + b)
                .orElse("");
        finishChange(branch, "demo: reintroduce BUG-" + bug.id(), body);
        return "reverted " + active.size() + " fix commit(s) of bug " + bug.id();
    }

    /** Closes open autofix PRs and restores the baseline tree with one commit (history is kept, no force-push). */
    String resetToBaseline() {
        syncWithRemote();
        int closed = settings.viaPullRequest() ? closeAutofixPullRequests() : 0;
        String branch = startChange("reset");
        Shell.git(dir, "read-tree", "--reset", "-u", settings.baseTag());
        Shell.Result staged = Shell.git(dir, "diff", "--cached", "--quiet");
        if (staged.ok()) {
            Shell.git(dir, "checkout", settings.branch());
            return "closed " + closed + " autofix PR(s); tree already at baseline";
        }
        finishChange(branch, GitFixes.RESET_SUBJECT, "Restores the tree of " + settings.baseTag() + ".");
        return "closed " + closed + " autofix PR(s); tree restored to " + settings.baseTag();
    }

    private void syncWithRemote() {
        Shell.git(dir, "checkout", settings.branch());
        if (settings.viaPullRequest()) {
            Shell.Result pull = Shell.git(dir, "pull", "--ff-only", "origin", settings.branch());
            if (!pull.ok()) {
                throw new IllegalStateException("cannot update " + settings.branch() + ": " + pull.output());
            }
        }
    }

    /** Local mode works on the branch itself; PR mode on a fresh topic branch. */
    private String startChange(String topic) {
        if (!settings.viaPullRequest()) {
            return settings.branch();
        }
        String branch = "demo/%s-%d".formatted(topic, System.currentTimeMillis() / 1000);
        Shell.git(dir, "checkout", "-b", branch);
        return branch;
    }

    private void finishChange(String branch, String subject, String body) {
        if (!Shell.git(dir, "diff", "--cached", "--quiet").ok()) {
            Shell.git(dir, "commit", "-m", subject + "\n\n" + body);
        }
        if (!settings.viaPullRequest()) {
            return;
        }
        require(Shell.git(dir, "push", "-u", "origin", branch));
        require(Shell.run(dir, java.util.Map.of(), 120, "gh", "pr", "create", "--base", settings.branch(), "--head",
                branch, "--title", subject, "--body", body));
        require(Shell.run(dir, java.util.Map.of(), 120, "gh", "pr", "merge", branch, "--squash", "--delete-branch",
                "--subject", subject, "--body", body));
        Shell.git(dir, "checkout", settings.branch());
        require(Shell.git(dir, "pull", "--ff-only", "origin", settings.branch()));
    }

    private int closeAutofixPullRequests() {
        Shell.Result list = Shell.run(dir, java.util.Map.of(), 60, "gh", "pr", "list", "--state", "open", "--json",
                "number,headRefName", "--jq", ".[] | (.number | tostring) + \" \" + .headRefName");
        List<String> numbers = new ArrayList<>();
        for (String line : list.output().split("\n")) {
            Matcher matcher = PR_LINE.matcher(line.strip());
            if (matcher.find() && matcher.group(2).startsWith(settings.autofixPrefix())) {
                numbers.add(matcher.group(1));
            }
        }
        for (String number : numbers) {
            Shell.run(dir, java.util.Map.of(), 60, "gh", "pr", "close", number, "--delete-branch");
        }
        return numbers.size();
    }

    private static void require(Shell.Result result) {
        if (!result.ok()) {
            throw new IllegalStateException(result.output());
        }
    }
}
