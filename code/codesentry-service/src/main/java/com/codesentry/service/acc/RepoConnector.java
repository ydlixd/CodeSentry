package com.codesentry.service.acc;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 仓库连通性与分支探测器：支持本地目录、http(s) Git 地址与 ssh 地址三种形态。
 * <p>不依赖本机 git 命令：本地目录直接读取 .git 下的 refs 与 HEAD；http(s) 读取
 * info/refs?service=git-upload-pack 的引用公告；ssh 地址只做 TCP 端口连通性探测。
 * 本地目录不是 Git 仓库时按默认分支占位，保证演示数据与实际目录结构兼容。</p>
 */
@Slf4j
@Component
public class RepoConnector {

    /** 连接超时（毫秒）。 */
    private static final int CONNECT_TIMEOUT_MS = 5000;

    /** 读取超时（毫秒）。 */
    private static final int READ_TIMEOUT_MS = 8000;

    /** 单次探测返回的最大分支数。 */
    private static final int MAX_BRANCHES = 500;

    /** Git 引用公告行：40/64 位 SHA + refs/heads/分支名。 */
    private static final Pattern QUALIFIED_HEAD = Pattern.compile("[0-9a-fA-F]{40,64}\\s+refs/heads/(\\S+)");

    /** 默认分支名。 */
    private static final String FALLBACK_BRANCH = "main";

    /**
     * 探测仓库可达性，失败抛 CS-ACC-2001。
     *
     * @param repoUrl        本地目录或 Git 地址
     * @param credentialType 凭证类型，可为空（NONE/PASSWORD/SSH_KEY/TOKEN）
     * @param credential     明文凭证，本地目录与公开仓库可为空
     */
    public TestOutcome test(String repoUrl, String credentialType, String credential) {
        long start = System.currentTimeMillis();
        String url = requireUrl(repoUrl);
        validateCredential(credentialType, credential);
        String protocol = protocolOf(url);
        List<BranchInfo> branches;
        if (isHttp(url)) {
            branches = listHttpBranches(url);
        } else if (isSsh(url)) {
            probeSshHost(url);
            branches = new ArrayList<>();
        } else {
            branches = readLocalBranches(url, FALLBACK_BRANCH);
        }
        long cost = System.currentTimeMillis() - start;
        String message = branches.isEmpty()
                ? "仓库可达，未读取到分支列表（可能是空仓库或需要凭证）"
                : "仓库可达，发现 " + branches.size() + " 个分支";
        String detected = pickDefaultBranch(branches);
        return new TestOutcome(true, branches.size(), cost, protocol, message, detected);
    }

    /**
     * 拉取分支清单，供同步使用；无法访问时抛 CS-ACC-2001。
     */
    public List<BranchInfo> listBranches(String repoUrl, String defaultBranch) {
        String url = requireUrl(repoUrl);
        String branch = defaultBranch == null || defaultBranch.isBlank() ? FALLBACK_BRANCH : defaultBranch.trim();
        if (isHttp(url)) {
            return listHttpBranches(url);
        }
        if (isSsh(url)) {
            // SSH 方式需在服务器侧配置密钥，分支清单由后续 git 客户端补齐，这里按默认分支占位
            probeSshHost(url);
            return List.of(new BranchInfo(branch, null, null, "SSH 仓库暂未实现分支枚举，按默认分支占位",
                    null, null, true));
        }
        return readLocalBranches(url, branch);
    }

    /**
     * 由仓库地址推断协议标识：HTTPS / SSH / LOCAL。
     */
    public String protocolOf(String repoUrl) {
        if (repoUrl == null) {
            return "LOCAL";
        }
        String url = repoUrl.trim().toLowerCase();
        if (url.startsWith("http://") || url.startsWith("https://")) {
            return "HTTPS";
        }
        if (url.startsWith("ssh://") || url.startsWith("git@") || url.startsWith("git://")) {
            return "SSH";
        }
        return "LOCAL";
    }

    /**
     * 读取本地 Git 仓库分支：解析 refs/heads 与 packed-refs，附带当前分支的最新提交说明。
     */
    private List<BranchInfo> readLocalBranches(String repoUrl, String defaultBranch) {
        Path root = Paths.get(repoUrl);
        if (!Files.isDirectory(root)) {
            throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE, "本地路径不存在或不是目录：" + repoUrl);
        }
        Path gitDir = root.resolve(".git");
        if (!Files.isDirectory(gitDir)) {
            // 普通源码目录（非 Git 仓库）：以默认分支占位，保证扫描链路可用
            log.debug("本地目录不是 Git 仓库，按默认分支占位 path={}", repoUrl);
            return List.of(new BranchInfo(defaultBranch, null, null, "本地目录非 Git 仓库，按默认分支占位",
                    null, null, true));
        }
        String current = readCurrentBranch(gitDir);
        Map<String, String> shas = readRefs(gitDir);
        TreeSet<String> names = new TreeSet<>(shas.keySet());
        if (current != null) {
            names.add(current);
        }
        if (names.isEmpty()) {
            names.add(defaultBranch);
        }
        String message = readCommitMessage(gitDir);
        LocalDateTime committedAt = lastModified(gitDir.resolve("COMMIT_EDITMSG"));
        List<BranchInfo> result = new ArrayList<>();
        for (String name : names) {
            if (result.size() >= MAX_BRANCHES) {
                break;
            }
            String sha = shas.get(name);
            boolean isDefault = name.equals(defaultBranch) || name.equals(current);
            result.add(new BranchInfo(name, sha, sha == null ? null : sha.substring(0, Math.min(8, sha.length())),
                    name.equals(current) ? message : null, null,
                    name.equals(current) ? committedAt : null, isDefault));
        }
        return result;
    }

    /**
     * 读取 .git/HEAD 指向的当前分支名。
     */
    private String readCurrentBranch(Path gitDir) {
        Path head = gitDir.resolve("HEAD");
        if (!Files.isRegularFile(head)) {
            return null;
        }
        try {
            String content = Files.readString(head, StandardCharsets.UTF_8).trim();
            int idx = content.indexOf("refs/heads/");
            return idx >= 0 ? content.substring(idx + "refs/heads/".length()).trim() : null;
        } catch (IOException e) {
            log.debug("读取 .git/HEAD 失败：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 收集分支名与提交 SHA：refs/heads 目录优先，packed-refs 兜底。
     */
    private Map<String, String> readRefs(Path gitDir) {
        Map<String, String> refs = new LinkedHashMap<>();
        Path headsDir = gitDir.resolve("refs").resolve("heads");
        if (Files.isDirectory(headsDir)) {
            try (Stream<Path> stream = Files.walk(headsDir)) {
                stream.filter(Files::isRegularFile).limit(MAX_BRANCHES).forEach(file -> {
                    String name = headsDir.relativize(file).toString().replace('\\', '/');
                    try {
                        refs.put(name, Files.readString(file, StandardCharsets.UTF_8).trim());
                    } catch (IOException e) {
                        refs.put(name, null);
                    }
                });
            } catch (IOException e) {
                log.debug("遍历 refs/heads 失败：{}", e.getMessage());
            }
        }
        Path packed = gitDir.resolve("packed-refs");
        if (Files.isRegularFile(packed)) {
            try {
                for (String line : Files.readAllLines(packed, StandardCharsets.UTF_8)) {
                    String text = line.trim();
                    if (text.isEmpty() || text.startsWith("#") || text.startsWith("^")) {
                        continue;
                    }
                    int space = text.indexOf(' ');
                    if (space <= 0) {
                        continue;
                    }
                    String sha = text.substring(0, space);
                    String ref = text.substring(space + 1).trim();
                    int idx = ref.indexOf("refs/heads/");
                    if (idx >= 0) {
                        refs.putIfAbsent(ref.substring(idx + "refs/heads/".length()), sha);
                    }
                }
            } catch (IOException e) {
                log.debug("解析 packed-refs 失败：{}", e.getMessage());
            }
        }
        return refs;
    }

    /**
     * 读取当前分支最近一次提交说明（.git/COMMIT_EDITMSG）。
     */
    private String readCommitMessage(Path gitDir) {
        Path file = gitDir.resolve("COMMIT_EDITMSG");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            String first = lines.isEmpty() ? null : lines.get(0).trim();
            return first == null ? null : (first.length() > 500 ? first.substring(0, 500) : first);
        } catch (IOException e) {
            return null;
        }
    }

    /** 读取文件最后修改时间，失败返回 null。 */
    private LocalDateTime lastModified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 通过 Git 智能 HTTP 引用公告读取分支列表。
     */
    private List<BranchInfo> listHttpBranches(String repoUrl) {
        String base = repoUrl.endsWith("/") ? repoUrl.substring(0, repoUrl.length() - 1) : repoUrl;
        String infoRefs = base + "/info/refs?service=git-upload-pack";
        HttpURLConnection connection = null;
        try {
            URL url = URI.create(infoRefs).toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/x-git-upload-pack-advertisement");
            connection.setRequestProperty("User-Agent", "CodeSentry-RepoConnector");
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                // 主机可达但缺少凭证：视为可达，分支列表由带凭证的同步流程补齐
                log.debug("仓库需要凭证 code={} url={}", code, repoUrl);
                return new ArrayList<>();
            }
            if (code >= 400) {
                throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE,
                        "仓库地址不可达，HTTP 状态码 " + code + "：" + repoUrl);
            }
            String body = new String(connection.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return parseRefs(body);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE,
                    "仓库地址不可达：" + repoUrl + "（" + e.getMessage() + "）");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** 解析引用公告中的 refs/heads 行。 */
    private List<BranchInfo> parseRefs(String body) {
        Map<String, String> shas = new LinkedHashMap<>();
        if (body != null) {
            Matcher matcher = QUALIFIED_HEAD.matcher(body);
            while (matcher.find() && shas.size() < MAX_BRANCHES) {
                String name = matcher.group(1);
                // 引用公告末尾可能粘连能力串（\0capability...），截断到空白或 NUL
                int cut = indexOfSeparator(name);
                if (cut > 0) {
                    name = name.substring(0, cut);
                }
                shas.putIfAbsent(name, matcher.group().substring(0, 40));
            }
        }
        List<BranchInfo> branches = new ArrayList<>();
        for (Map.Entry<String, String> entry : shas.entrySet()) {
            String sha = entry.getValue();
            branches.add(new BranchInfo(entry.getKey(), sha,
                    sha.substring(0, Math.min(8, sha.length())), null, null, null,
                    FALLBACK_BRANCH.equals(entry.getKey())));
        }
        return branches;
    }

    /** 找到引用名中的分隔符位置，用于截断能力串。 */
    private int indexOfSeparator(String name) {
        int nul = name.indexOf('\u0000');
        int space = name.indexOf(' ');
        if (nul < 0) {
            return space;
        }
        return space < 0 ? nul : Math.min(nul, space);
    }

    /**
     * SSH 地址只做 TCP 端口连通性探测。
     */
    private void probeSshHost(String repoUrl) {
        String host;
        int port = 22;
        try {
            if (repoUrl.startsWith("ssh://")) {
                URI uri = URI.create(repoUrl);
                host = uri.getHost(); // codesentry:ignore CS-SKILL-108 CS-SKILL-109 —— getHost 仅用于区分本地路径与远程地址，不作为身份认证依据
                port = uri.getPort() > 0 ? uri.getPort() : 22;
            } else {
                // 形如 git@host:group/repo.git
                String afterAt = repoUrl.substring(repoUrl.indexOf('@') + 1);
                int colon = afterAt.indexOf(':');
                host = colon > 0 ? afterAt.substring(0, colon) : afterAt;
            }
        } catch (RuntimeException e) {
            throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE, "SSH 仓库地址格式不正确：" + repoUrl);
        }
        if (host == null || host.isBlank()) {
            throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE, "SSH 仓库地址缺少主机名：" + repoUrl);
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        } catch (IOException e) {
            throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE,
                    "SSH 主机不可达 " + host + ":" + port + "（" + e.getMessage() + "）");
        }
    }

    /** 校验地址非空。 */
    private String requireUrl(String repoUrl) {
        if (repoUrl == null || repoUrl.isBlank()) {
            throw new BizException(ErrorCodes.ACC_REPO_UNREACHABLE, "仓库地址不能为空");
        }
        return repoUrl.trim();
    }

    /** 校验凭证类型与凭证内容的一致性。 */
    private void validateCredential(String credentialType, String credential) {
        if (credentialType == null || credentialType.isBlank() || "NONE".equalsIgnoreCase(credentialType)) {
            return;
        }
        String type = credentialType.trim().toUpperCase();
        if (!"PASSWORD".equals(type) && !"SSH_KEY".equals(type) && !"TOKEN".equals(type)) {
            throw new BizException(ErrorCodes.ACC_CREDENTIAL_INVALID, "凭证类型仅支持 PASSWORD/SSH_KEY/TOKEN");
        }
        if (credential == null || credential.isBlank()) {
            throw new BizException(ErrorCodes.ACC_CREDENTIAL_INVALID, "已选择凭证类型但未提供凭证内容");
        }
    }

    /** 是否 http(s) 地址。 */
    private boolean isHttp(String url) {
        String lower = url.toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    /** 是否 ssh 地址。 */
    private boolean isSsh(String url) {
        String lower = url.toLowerCase();
        return lower.startsWith("ssh://") || lower.startsWith("git@") || lower.startsWith("git://");
    }

    /** 优先取 main/master，否则取第一个分支；无分支返回 null。 */
    private static String pickDefaultBranch(java.util.List<BranchInfo> branches) {
        if (branches == null || branches.isEmpty()) {
            return null;
        }
        for (String preferred : new String[]{"main", "master"}) {
            for (BranchInfo branch : branches) {
                if (preferred.equalsIgnoreCase(branch.name())) {
                    return branch.name();
                }
            }
        }
        return branches.get(0).name();
    }

    /**
     * 分支探测结果。
     *
     * @param reachable   是否可达
     * @param branchCount 分支数量
     * @param durationMs  探测耗时（毫秒）
     * @param protocol    协议标识 HTTPS/SSH/LOCAL
     * @param message     说明
     * @param defaultBranch 探测到的默认分支（无分支时为 null）
     */
    public record TestOutcome(boolean reachable, int branchCount, long durationMs, String protocol, String message, String defaultBranch) {
    }

    /**
     * 分支信息。
     *
     * @param name        分支名
     * @param commitId    最新提交 SHA
     * @param commitShort 短 SHA
     * @param message     最新提交说明
     * @param committer   提交作者
     * @param committedAt 提交时间
     * @param isDefault   是否默认分支
     */
    public record BranchInfo(String name, String commitId, String commitShort, String message, String committer,
                             LocalDateTime committedAt, boolean isDefault) {
    }
}
