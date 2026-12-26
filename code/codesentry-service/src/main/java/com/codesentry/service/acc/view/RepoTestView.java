package com.codesentry.service.acc.view;

import com.codesentry.service.acc.RepoConnector;
import lombok.Data;

/**
 * 仓库连通性测试结果：可达性、分支数量与耗时。
 */
@Data
public class RepoTestView {

    private Boolean reachable;
    private Integer branchCount;
    private Long durationMs;
    private String protocol;
    private String message;

    /** 探测到的默认分支，供向导自动填入。 */
    private String defaultBranch;

    /**
     * 由探测结果构建视图。
     */
    public static RepoTestView of(RepoConnector.TestOutcome outcome) {
        RepoTestView view = new RepoTestView();
        view.setReachable(outcome.reachable());
        view.setBranchCount(outcome.branchCount());
        view.setDurationMs(outcome.durationMs());
        view.setProtocol(outcome.protocol());
        view.setMessage(outcome.message());
        view.setDefaultBranch(outcome.defaultBranch());
        return view;
    }
}
