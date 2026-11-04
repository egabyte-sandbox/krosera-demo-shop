package com.krosera.demoshop.control;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the repository to tell whether a bug is fixed, and finds the fix commits to revert. */
final class GitFixes {

    static final String RESET_SUBJECT = "demo: reset to baseline";
    private static final Pattern REVERTS = Pattern.compile("This reverts commit ([0-9a-f]{40})");

    private final Path repo;
    private final String baseTag;

    GitFixes(Path repo, String baseTag) {
        this.repo = repo;
        this.baseTag = baseTag;
    }

    /** True while the bug's files are identical to the baseline, i.e. the bug is in the code. */
    boolean bugPresent(BugFiles.Bug bug) {
        List<String> args = new ArrayList<>(List.of("diff", "--quiet", baseTag, "HEAD", "--"));
        args.addAll(bug.paths());
        return Shell.git(repo, args.toArray(String[]::new)).ok();
    }

    /** Fix commits touching the bug's files that are still in effect, newest first. */
    List<String> activeFixes(BugFiles.Bug bug) {
        String since = rangeStart();
        List<String> args = new ArrayList<>(List.of("log", "--first-parent", "--format=%H", since + "..HEAD", "--"));
        args.addAll(bug.paths());
        Set<String> reverted = revertedCommits(since);
        List<String> fixes = new ArrayList<>();
        for (String sha : Shell.git(repo, args.toArray(String[]::new)).output().lines().filter(l -> !l.isBlank())
                .toList()) {
            if (!reverted.contains(sha) && !isRevert(sha)) {
                fixes.add(sha);
            }
        }
        return fixes;
    }

    boolean isMerge(String sha) {
        return Shell.git(repo, "rev-list", "--parents", "-n", "1", sha).output().split("\\s+").length > 2;
    }

    /** Fixes made before the latest reset belong to a finished presentation; only newer history counts. */
    private String rangeStart() {
        Shell.Result reset = Shell.git(repo, "log", "--first-parent", "-1", "--format=%H",
                "--grep=^" + RESET_SUBJECT, "HEAD");
        return reset.ok() && !reset.output().isBlank() ? reset.output() : baseTag;
    }

    private Set<String> revertedCommits(String since) {
        Set<String> reverted = new HashSet<>();
        Matcher matcher = REVERTS.matcher(Shell.git(repo, "log", "--format=%B", since + "..HEAD").output());
        while (matcher.find()) {
            reverted.add(matcher.group(1));
        }
        return reverted;
    }

    private boolean isRevert(String sha) {
        return REVERTS.matcher(Shell.git(repo, "log", "-1", "--format=%B", sha).output()).find();
    }
}
