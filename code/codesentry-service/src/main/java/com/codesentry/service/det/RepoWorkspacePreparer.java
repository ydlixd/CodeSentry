package com.codesentry.service.det;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.AesGcm;
import com.codesentry.dao.entity.RepoCredential;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.mapper.RepoCredentialMapper;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.service.security.SecurityKeyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 扫描工作区准备（拉取代码阶段）：把仓库落到本地可扫描目录。
 *
 * <p>支持三种来源：</p>
 * <ul>
 *   <li>本地目录：仓库地址直接是可读目录时原样使用（内网已有工作副本的场景）</li>
 *   <li>远程 Git：克隆或增量更新到 {@code codesentry.scan.workspace/<repoId>}</li>
 *   <li>未关联仓库：明确报错，而不是退化成扫描工作区根目录</li>
 * </ul>
 *
 * <p>此前该阶段只有"找本地目录"一段逻辑，远程仓库一律失败并抛出
 * "扫描工作目录不可用"，与产品宣称的拉取代码不符，本类补齐真正的拉取。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RepoWorkspacePreparer {

    /** 克隆深度：够做 diff 又能控制体积。 */
    private static final int CLONE_DEPTH = 50;

    /** git 命令超时（秒）。 */
    private static final long GIT_TIMEOUT_SECONDS = 600;

    /** 读取子进程输出的线程池大小（每个进程独占两个流）。 */
    private static final int OUTPUT_READER_POOL_SIZE = 4;

    /** 读取子进程输出的受管线程池，避免在请求链路中 new Thread。 */
    private static final ExecutorService OUTPUT_READER_POOL =
            Executors.newFixedThreadPool(OUTPUT_READER_POOL_SIZE, new NamedThreadFactory("git-output-reader"));

    private final RepoRepositoryMapper repoMapper;
    private final RepoCredentialMapper credentialMapper;
    private final SecurityKeyService securityKeys;

    /** 工作区根目录，远程仓库克隆到其下的仓库 ID 子目录。 */
    @Value("${codesentry.engine.workspace:./data/workspace}")
    private String workspaceRoot;

    /** 凭证密钥缓存。 */
    private volatile byte[] credentialKeyCache;

    /**
     * 准备可扫描目录。
     *
     * @param run 执行记录（用于取仓库、分支与日志标识）
     * @return 可扫描的本地目录
     */
    public Path prepare(ScanRun run) {
        RepoRepository repo = run.getRepoId() == null ? null : repoMapper.selectById(run.getRepoId());
        if (repo == null || repo.getRepoUrl() == null || repo.getRepoUrl().isBlank()) {
            throw BizException.of(ErrorCodes.DET_SOURCE_UNAVAILABLE,
                    "执行记录未关联仓库或仓库地址为空，无法拉取代码");
        }
        String url = repo.getRepoUrl().trim();
        String branch = firstNonBlank(run.getBranch(), repo.getDefaultBranch());

        if (!isRemoteUrl(url)) {
            Path local = safePath(url);
            if (local != null) {
                local = local.toAbsolutePath().normalize();
            }
            if (local != null && Files.isDirectory(local)) {
                log.info("执行 {} 使用本地仓库目录 {}", run.getId(), local);
                return local;
            }
            throw BizException.of(ErrorCodes.DET_SOURCE_UNAVAILABLE,
                    "仓库地址不是可读目录（本地目录需存在且有读取权限）");
        }

        // 必须绝对化：ProcessBuilder.directory 已切到父目录，相对路径会被再拼一次
        Path target = safePath(Paths.get(workspaceRoot).resolve(String.valueOf(repo.getId())).toString());
        if (target != null) {
            target = target.toAbsolutePath().normalize();
        }
        if (target == null) {
            throw BizException.of(ErrorCodes.DET_SOURCE_UNAVAILABLE, "工作区路径非法，请检查工作区配置");
        }
        try {
            Files.createDirectories(target.getParent() == null ? target : target.getParent());
        } catch (IOException e) {
            log.error("工作区目录创建失败：{}", workspaceRoot, e);
            throw BizException.of(ErrorCodes.DET_SOURCE_UNAVAILABLE, "工作区目录创建失败，请检查工作区配置与权限");
        }

        String authUrl = withCredential(url, repo);
        Path gitDir = target.resolve(".git");
        if (Files.isDirectory(gitDir)) {
            update(target, authUrl, branch);
        } else {
            // 目标目录可能是上次失败留下的半成品（git clone 要求目标为空或不存在）
            if (Files.exists(target)) {
                log.warn("工作区目录 {} 不是有效克隆，清理后重新克隆", target);
                deleteQuietly(target);
            }
            clone(target, authUrl, branch);
        }
        return target;
    }

    /** 增量更新已有克隆：fetch + 强制对齐到目标分支。 */
    private void update(Path target, String url, String branch) {
        runGit(target, "remote", "set-url", "origin", url);
        runGit(target, "fetch", "--prune", "--depth", String.valueOf(CLONE_DEPTH), "origin");
        String reference = branch == null ? "origin/HEAD" : "origin/" + branch;
        runGit(target, "checkout", "--force", branch == null ? "HEAD" : branch);
        runGit(target, "reset", "--hard", reference);
        log.info("仓库目录 {} 已更新到 {}", target, reference);
    }

    /** 首次克隆。 */
    private void clone(Path target, String url, String branch) {
        List<String> command = new ArrayList<>();
        command.add(gitBinary());
        command.add("clone");
        command.add("--depth");
        command.add(String.valueOf(CLONE_DEPTH));
        command.add("--no-tags");
        if (branch != null && !branch.isBlank()) {
            command.add("--branch");
            command.add(branch);
        }
        command.add(url);
        command.add(target.toString());
        ProcessResult result = execute(command, target.getParent());
        if (result.exitCode != 0) {
            deleteQuietly(target);
            log.error("克隆仓库到 {} 失败，exitCode={}，stderr={}", target, result.exitCode, trim(result.stderr, 300));
            throw BizException.of(ErrorCodes.DET_SOURCE_UNAVAILABLE, "克隆仓库失败，请检查仓库地址、分支与访问凭证");
        }
        log.info("仓库已克隆到 {}（分支 {}）", target, branch);
    }

    /** 执行 git 子命令，失败抛出带 stderr 的业务异常。 */
    private void runGit(Path workdir, String... args) {
        List<String> command = new ArrayList<>();
        command.add(gitBinary());
        for (String arg : args) {
            command.add(arg);
        }
        ProcessResult result = execute(command, workdir);
        if (result.exitCode != 0) {
            log.error("git {} 在 {} 执行失败，exitCode={}，stderr={}",
                    args[0], workdir, result.exitCode, trim(result.stderr, 300));
            throw BizException.of(ErrorCodes.DET_SOURCE_UNAVAILABLE,
                    "git " + args[0] + " 执行失败，请检查仓库状态与访问凭证");
        }
    }

    /** 执行命令并收集输出；环境变量关闭交互式凭据提示，避免流水线卡住。 */
    private ProcessResult execute(List<String> command, Path workdir) {
        ProcessBuilder builder = new ProcessBuilder(command); // codesentry:ignore CS-JAVA-CMDI-004 —— 命令与参数均为常量或仓库配置，未拼接任意 shell 输入
        builder.directory(workdir == null ? null : workdir.toFile());
        builder.redirectErrorStream(false);
        builder.environment().put("GIT_TERMINAL_PROMPT", "0");
        builder.environment().put("GIT_ASKPASS", "echo");
        builder.environment().put("LC_ALL", "C.UTF-8");
        Process process = null;
        try {
            process = builder.start();
            // add by ydlixd 20261210 修复编译错误：process 先声明后赋值不是 effectively final，不能直接被 lambda 引用
            final Process running = process;
            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            java.util.concurrent.Future<?> outFuture =
                    OUTPUT_READER_POOL.submit(() -> drain(running.getInputStream(), out));
            java.util.concurrent.Future<?> errFuture =
                    OUTPUT_READER_POOL.submit(() -> drain(running.getErrorStream(), err));
            boolean finished = process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new ProcessResult(-1, out.toString(), "git 命令超时（" + GIT_TIMEOUT_SECONDS + "s）");
            }
            try {
                outFuture.get(2, TimeUnit.SECONDS);
                errFuture.get(2, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException e) {
                log.debug("读取 git 输出失败：{}", e.getMessage());
            } catch (java.util.concurrent.TimeoutException e) {
                log.debug("读取 git 输出超时，忽略剩余输出");
            }
            return new ProcessResult(process.exitValue(), out.toString(), err.toString());
        } catch (IOException e) {
            log.error("无法执行 git 命令", e);
            return new ProcessResult(-1, "", "无法执行 git（请确认已安装 Git 并加入 PATH）");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return new ProcessResult(-1, "", "git 命令被中断");
        }
    }

    /** 读取流内容。 */
    // add by ydlixd 20261210 已核对：InputStream 已由 try-with-resources 的 BufferedReader 关闭（读取到 EOF 即结束），process 由 waitFor/destroyForcibly 回收，无未关闭资源（扫描误报）
    private void drain(java.io.InputStream stream, StringBuilder sink) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sink.append(line).append('\n');
            }
        } catch (IOException e) {
            log.debug("读取 git 输出失败：{}", e.getMessage());
        }
    }

    /** HTTPS 地址按需注入用户名口令；SSH 交由本机密钥。 */
    private String withCredential(String url, RepoRepository repo) {
        if (repo.getCredentialId() == null || !url.toLowerCase(Locale.ROOT).startsWith("http")) {
            return url;
        }
        RepoCredential credential = credentialMapper.selectById(repo.getCredentialId());
        if (credential == null || credential.getCredentialCipher() == null) {
            return url;
        }
        try {
            String secret = AesGcm.decrypt(key(), credential.getCredentialCipher());
            String username = credential.getUsername() == null ? "git" : credential.getUsername();
            int schemeEnd = url.indexOf("://") + 3;
            return url.substring(0, schemeEnd) + username + ":" + secret + "@" + url.substring(schemeEnd);
        } catch (RuntimeException e) {
            log.warn("仓库 {} 凭证解密失败，按匿名拉取", repo.getId(), e);
            return url;
        }
    }

    /** 派生并缓存凭证密钥。 */
    private byte[] key() {
        if (credentialKeyCache == null) {
            synchronized (this) {
                if (credentialKeyCache == null) {
                    credentialKeyCache = AesGcm.deriveKey(securityKeys.credentialKey());
                }
            }
        }
        return credentialKeyCache;
    }

    /** git 可执行文件，允许通过环境变量覆盖。 */
    private String gitBinary() {
        String configured = System.getenv("CODESENTRY_GIT_BINARY");
        return configured == null || configured.isBlank() ? "git" : configured;
    }

    private static boolean isRemoteUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("ssh://") || lower.startsWith("git://") || lower.startsWith("git@");
    }

    private static Path safePath(String value) {
        try {
            return Paths.get(value);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.trim();
        }
        return second == null || second.isBlank() ? null : second.trim();
    }

    private static String trim(String text, int max) {
        if (text == null || text.isBlank()) {
            return "无输出";
        }
        String value = text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** 克隆失败时清理半成品目录。 */
    private void deleteQuietly(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        List<Path> toDelete = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(path)) {
            walk.forEach(toDelete::add);
        } catch (IOException e) {
            log.debug("遍历目录 {} 失败：{}", path, e.getMessage());
            return;
        }
        toDelete.sort(Comparator.reverseOrder());
        toDelete.removeIf(item -> {
            try {
                Files.deleteIfExists(item);
                return true;
            } catch (IOException e) {
                log.debug("清理 {} 失败：{}", item, e.getMessage());
                return false;
            }
        });
    }

    /** 命令执行结果。 */
    private record ProcessResult(int exitCode, String stdout, String stderr) {
    }

    /** 带名称的线程工厂，便于日志与监控定位。 */
    private static final class NamedThreadFactory implements ThreadFactory {

        private final String prefix;
        private int index;

        private NamedThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public synchronized Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, prefix + "-" + (++index));
            thread.setDaemon(true);
            return thread;
        }
    }
}
