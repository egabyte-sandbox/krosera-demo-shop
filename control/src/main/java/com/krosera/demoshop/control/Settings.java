package com.krosera.demoshop.control;

import java.nio.file.Path;
import java.util.Map;

/**
 * Controller settings, all from environment variables so the same jar runs on the host or in a container.
 * On Windows set DEMO_BASH to Git Bash: a plain "bash" on the PATH can be the WSL launcher.
 */
record Settings(Path repoDir, String baseTag, String branch, String shopUrl, int port, String bash, String deployScript,
                boolean viaPullRequest, String autofixPrefix) {

    static Settings fromEnv(Map<String, String> env) {
        return new Settings(
                Path.of(env.getOrDefault("DEMO_REPO_DIR", ".")).toAbsolutePath().normalize(),
                env.getOrDefault("DEMO_BASE_TAG", "demo-baseline"),
                env.getOrDefault("DEMO_BRANCH", "main"),
                env.getOrDefault("DEMO_SHOP_URL", "http://127.0.0.1:18450"),
                Integer.parseInt(env.getOrDefault("DEMO_CONTROL_PORT", "18451")),
                env.getOrDefault("DEMO_BASH", "bash"),
                env.getOrDefault("DEMO_DEPLOY_SCRIPT", "scripts/deploy-local.sh"),
                !"local".equals(env.getOrDefault("DEMO_REINTRODUCE_MODE", "pr")),
                env.getOrDefault("DEMO_AUTOFIX_PREFIX", "krosera/"));
    }
}
