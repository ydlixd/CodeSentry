package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.report.ReportModel;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.RptProjectDaily;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanRunFile;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.IssIssueMapper;
import com.codesentry.dao.mapper.RptProjectDailyMapper;
import com.codesentry.dao.mapper.RuleSetMapper;
import com.codesentry.dao.mapper.ScanRunFileMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 报表数据组装：查询 iss_issue、scan_run_file 与项目信息，填充与格式无关的
 * {@link ReportModel}。章节结构对齐《代码走查报告》模板（Word / Excel），
 * Word / PDF / Excel / 前端预览四种输出共用同一份模型。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReportDataBuilder {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 单份报表最多纳入的问题条数，超出部分截断，防止超大报表拖垮内存。 */
    private static final int MAX_ROWS = 20000;
    private static final int MAX_EVIDENCE = 40;

    private static final String[] SEVERITY_ORDER = {"CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO"};
    private static final String[] SEVERITY_LABEL = {"严重", "高危", "中危", "低危", "提示"};

    /** 规则类别 → 报告中的类别名与编号前缀。 */
    private static final Map<String, String[]> CATEGORY_META = new LinkedHashMap<>();

    static {
        CATEGORY_META.put("SECURITY", new String[]{"安全合规", "SEC"});
        CATEGORY_META.put("SECRET", new String[]{"密钥与凭证", "KEY"});
        CATEGORY_META.put("DEPEND", new String[]{"依赖风险", "DEP"});
        CATEGORY_META.put("QUALITY", new String[]{"代码质量", "QA"});
        CATEGORY_META.put("STYLE", new String[]{"编码规范", "STY"});
    }

    private final IssIssueMapper issueMapper;
    private final SysProjectMapper projectMapper;
    private final ScanRunMapper runMapper;
    private final ScanRunFileMapper runFileMapper;
    private final RptProjectDailyMapper dailyMapper;
    private final RuleSetMapper ruleSetMapper;

    /** 用户 Mapper：把生成人 ID 解析为显示名。 */
    private final com.codesentry.dao.mapper.SysUserMapper sysUserMapper;

    /** 统计满足条件的问题条数，用于决定同步还是异步生成。 */
    public long count(ReportQuery query) {
        Long total = issueMapper.selectCount(wrapperOf(query));
        return total == null ? 0L : total;
    }

    /** 组装报表模型。 */
    public ReportModel build(String reportNo, Enums.ReportType type, ReportQuery query, String generatedBy) {
        List<IssIssue> issues = issueMapper.selectList(wrapperOf(query).last("LIMIT " + MAX_ROWS));
        SysProject project = query.projectId() == null ? null : projectMapper.selectById(query.projectId());
        ScanRun run = query.runId() == null ? null : runMapper.selectById(query.runId());
        if (run == null && query.projectId() != null) {
            // 未指定执行记录时，回退到该项目最近一次成功执行，用于代码度量与执行信息
            List<ScanRun> latest = runMapper.selectList(new LambdaQueryWrapper<ScanRun>()
                    .eq(ScanRun::getProjectId, query.projectId())
                    .eq(ScanRun::getStatus, Enums.RunStatus.SUCCESS.name())
                    .orderByDesc(ScanRun::getCreatedAt)
                    .last("LIMIT 1"));
            run = latest.isEmpty() ? null : latest.get(0);
        }
        String projectName = project == null ? "全部项目" : project.getName();

        ReportModel model = new ReportModel();
        model.setReportNo(reportNo);
        model.setReportType(type.name());
        model.setProjectName(projectName);
        model.setTitle(projectName + "代码走查报告");
        model.setSubtitle(scopeText(query, run));
        model.setScope(scopeText(query, run));
        model.setRuleVersion(ruleVersion(project, run));
        model.setGeneratedBy(resolveUserName(generatedBy));
        model.setGeneratedAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        model.setVersion("V1.0");
        model.setReviewDate(LocalDate.now().format(DATE_FMT));
        model.setReviewObject(projectName);
        model.setMethodology("全量静态扫描（注释感知）+ 规则化判定 + 关键链路人工复核");
        model.setStatisticsNote("统计口径：问题按指纹去重、跨扫描合并；"
                + "“本期”指最近一次执行新增的问题，其余为存量；等级沿用规则定义。");
        model.setSummary(summaryOf(issues));

        Metrics metrics = run == null ? Metrics.empty() : metricsOf(run.getId());
        model.setDocInfo(docInfo(model, metrics, run));
        model.setRevisions(revisions(model));
        model.setBasicInfo(basicInfo(model, metrics, run));

        List<ReportModel.Section> sections = new ArrayList<>();
        sections.addAll(chapterOverview(model, metrics));
        sections.addAll(chapterConclusion(model, issues, metrics));
        sections.addAll(chapterMetrics(metrics));
        sections.addAll(chapterIssues("第 4 章  后端问题清单", 4, "后端", issues, "问题清单（后端）"));
        sections.addAll(chapterIssues("第 5 章  前端问题清单", 5, "前端", issues, "问题清单（前端）"));
        sections.addAll(chapterSecurity(issues));
        sections.addAll(chapterCompliance(issues));
        sections.addAll(chapterCommits(run));
        sections.addAll(chapterPlan(issues));
        sections.addAll(appendix(issues, metrics));
        model.setSections(sections);

        List<ReportModel.TocEntry> toc = new ArrayList<>();
        for (ReportModel.Section section : sections) {
            toc.add(new ReportModel.TocEntry(section.getLevel(), section.getTitle()));
        }
        model.setToc(toc);
        return model;
    }

    /* ------------------------------------------------------------------ */
    /* 封面与基本信息                                                        */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.KeyValue> docInfo(ReportModel model, Metrics metrics, ScanRun run) {
        List<ReportModel.KeyValue> rows = new ArrayList<>();
        rows.add(new ReportModel.KeyValue("审查对象：", model.getReviewObject()));
        rows.add(new ReportModel.KeyValue("源码范围：", model.getScope()));
        rows.add(new ReportModel.KeyValue("代码规模：",
                metrics.isPresent()
                        ? String.format("%d 个文件 / %s 行代码", metrics.files(), formatNumber(metrics.lines()))
                        : "本次执行未采集文件级度量"));
        rows.add(new ReportModel.KeyValue("规则基线：", model.getRuleVersion()));
        rows.add(new ReportModel.KeyValue("报告版本：", model.getVersion()));
        rows.add(new ReportModel.KeyValue("生成时间：", TIME_FMT.format(model.getGeneratedAt())));
        return rows;
    }

    private List<List<String>> revisions(ReportModel model) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("版本", "日期", "修订说明", "编制/修订"));
        // add by ydlixd 20261210 已核对：此处的 nvl(...) 是本类私有 Java 静态方法（空值兜底），不是 Oracle 的 NVL 数据库函数，与数据库方言无关（扫描误报）
        rows.add(List.of(model.getVersion(), model.getReviewDate(),
                "首次编制，基于本次扫描执行快照生成", nvl(model.getGeneratedBy())));
        return rows;
    }

    private List<ReportModel.KeyValue> basicInfo(ReportModel model, Metrics metrics, ScanRun run) {
        List<ReportModel.KeyValue> rows = new ArrayList<>();
        rows.add(new ReportModel.KeyValue("项目名称", model.getProjectName()));
        rows.add(new ReportModel.KeyValue("审查对象", model.getReviewObject()));
        rows.add(new ReportModel.KeyValue("审查范围", model.getScope()));
        rows.add(new ReportModel.KeyValue("规则基线", model.getRuleVersion()));
        rows.add(new ReportModel.KeyValue("审查方法", model.getMethodology()));
        rows.add(new ReportModel.KeyValue("统计口径", model.getStatisticsNote()));
        if (run != null) {
            rows.add(new ReportModel.KeyValue("执行编号", nvl(run.getRunNo())));
            rows.add(new ReportModel.KeyValue("分支 / 提交",
                    nvl(run.getBranch()) + (run.getHeadCommit() == null ? "" : " @ " + run.getHeadCommit())));
            rows.add(new ReportModel.KeyValue("执行耗时", durationText(run)));
        }
        if (metrics.isPresent()) {
            rows.add(new ReportModel.KeyValue("文件规模",
                    metrics.files() + " 个文件 / " + formatNumber(metrics.lines()) + " 行"));
            rows.add(new ReportModel.KeyValue("语言构成", metrics.languageSummary()));
        }
        rows.add(new ReportModel.KeyValue("问题总数", String.valueOf(model.getSummary().getTotal())));
        return rows;
    }

    /* ------------------------------------------------------------------ */
    /* 第 1 章 审查概述                                                      */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterOverview(ReportModel model, Metrics metrics) {
        List<ReportModel.Section> sections = new ArrayList<>();

        ReportModel.Section chapter = new ReportModel.Section("第 1 章  审查概述", 1);
        chapter.setPageBreakBefore(true);
        sections.add(chapter);

        ReportModel.Section background = new ReportModel.Section("1.1  审查背景与目标", 2);
        background.getParagraphs().add(model.getProjectName() + " 代码走查由平台按规则基线自动执行，"
                + "目标是识别安全、质量与规范类问题，形成可跟踪、可验收的整改清单。");
        background.getParagraphs().add("本报告基于最近一次扫描执行快照生成，"
                + "结论不随规则更新而改写，便于回溯当时的判定依据。");
        sections.add(background);

        ReportModel.Section scope = new ReportModel.Section("1.2  审查范围", 2);
        scope.getParagraphs().add("审查范围：" + model.getScope() + "。");
        if (metrics.isPresent()) {
            scope.getParagraphs().add("纳入统计的代码规模：" + metrics.files() + " 个文件、"
                    + formatNumber(metrics.lines()) + " 行；语言构成见 1.3。");
        }
        sections.add(scope);

        ReportModel.Section basis = new ReportModel.Section("1.3  审查依据", 2);
        basis.getParagraphs().add("· 平台规则基线：" + model.getRuleVersion());
        basis.getParagraphs().add("· 规则来源：内置主流规则（OWASP / CWE）与项目启用的自定义规则");
        basis.getParagraphs().add("· 判定标准：命中即记录，误报需人工标记，豁免需审批留痕");
        sections.add(basis);

        ReportModel.Section method = new ReportModel.Section("1.4  审查方法与统计口径", 2);
        method.getParagraphs().add("审查方法：" + model.getMethodology() + "。");
        method.getParagraphs().add(model.getStatisticsNote());
        sections.add(method);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 第 2 章 总体结论                                                      */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterConclusion(ReportModel model, List<IssIssue> issues, Metrics metrics) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapter = new ReportModel.Section("第 2 章  总体结论", 1);
        chapter.setPageBreakBefore(true);
        sections.add(chapter);

        ReportModel.Section dist = new ReportModel.Section("2.1  问题分布", 2);
        dist.getHeaders().addAll(List.of("类别", "严重", "高危", "中危", "低危", "提示", "小计"));
        Map<String, long[]> byCategory = new LinkedHashMap<>();
        for (String key : CATEGORY_META.keySet()) {
            byCategory.put(key, new long[5]);
        }
        for (IssIssue issue : issues) {
            long[] bucket = byCategory.computeIfAbsent(upper(issue.getCategory()), k -> new long[5]);
            int index = severityIndex(issue.getSeverity());
            if (index >= 0) {
                bucket[index]++;
            }
        }
        long[] totals = new long[6];
        for (Map.Entry<String, long[]> entry : byCategory.entrySet()) {
            long[] bucket = entry.getValue();
            long sum = 0;
            List<String> row = new ArrayList<>();
            row.add(categoryLabel(entry.getKey()));
            for (int i = 0; i < 5; i++) {
                row.add(String.valueOf(bucket[i]));
                sum += bucket[i];
                totals[i] += bucket[i];
            }
            row.add(String.valueOf(sum));
            totals[5] += sum;
            if (sum > 0) {
                dist.getRows().add(row);
            }
        }
        List<String> totalRow = new ArrayList<>();
        totalRow.add("合计");
        for (int i = 0; i < 6; i++) {
            totalRow.add(String.valueOf(totals[i]));
        }
        dist.getRows().add(totalRow);
        dist.setNote("等级口径：严重=必须立即处置；高危=本迭代内处置；中危=下一迭代；低危/提示=按计划。");
        sections.add(dist);

        ReportModel.Section conclusion = new ReportModel.Section("2.2  主要结论", 2);
        long critical = model.getSummary().getCritical();
        long high = model.getSummary().getHigh();
        long total = model.getSummary().getTotal();
        conclusion.getParagraphs().add("1. 本次共识别问题 " + total + " 项（"
                + severityBreakdown(model.getSummary()) + "）。");
        if (critical + high > 0) {
            conclusion.getParagraphs().add("2. 其中严重 " + critical + " 项、高危 " + high
                    + " 项需优先处置，建议按第 9 章整改计划推进。");
        } else {
            conclusion.getParagraphs().add("2. 未发现严重与高危问题，可正常合入，按等级计划整改其余项。");
        }
        String topCategory = topCategory(issues);
        if (topCategory != null) {
            conclusion.getParagraphs().add("3. 问题最集中的类别为「" + topCategory + "」，"
                    + "建议优先治理该类规则命中，收敛整体问题量。");
        }
        if (metrics.isPresent()) {
            conclusion.getParagraphs().add("4. 本次审查代码规模 " + metrics.files() + " 个文件、"
                    + formatNumber(metrics.lines()) + " 行，问题密度约 "
                    + density(metrics.lines(), total) + " 项/千行。");
        }
        sections.add(conclusion);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 第 3 章 代码度量                                                      */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterMetrics(Metrics metrics) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapter = new ReportModel.Section("第 3 章  代码度量统计", 1);
        chapter.setPageBreakBefore(true);
        chapter.setSheet("代码度量统计");
        sections.add(chapter);

        ReportModel.Section overall = new ReportModel.Section("3.1  总体规模", 2);
        overall.setSheet("代码度量统计");
        overall.getHeaders().addAll(List.of("指标", "数值", "口径/规范要求", "评价"));
        if (metrics.isPresent()) {
            overall.getRows().add(List.of("文件总数", String.valueOf(metrics.files()), "—", "—"));
            overall.getRows().add(List.of("代码行数", formatNumber(metrics.lines()), "—", "—"));
            overall.getRows().add(List.of("平均文件行数",
                    String.valueOf(metrics.files() == 0 ? 0 : metrics.lines() / metrics.files()), "—", "—"));
            overall.getRows().add(List.of("语言数量", String.valueOf(metrics.byLanguage().size()),
                    "—", metrics.languageSummary()));
        } else {
            overall.getParagraphs().add("本次报表未关联扫描执行，缺少文件级度量数据。");
        }
        sections.add(overall);

        ReportModel.Section lang = new ReportModel.Section("3.2  语言分布", 2);
        lang.setSheet("代码度量统计");
        lang.getHeaders().addAll(List.of("语言", "文件数", "代码行", "占比（行）"));
        lang.getRows().addAll(metrics.languageRows());
        sections.add(lang);

        ReportModel.Section module = new ReportModel.Section("3.3  模块与目录分布", 2);
        module.setSheet("代码度量统计");
        module.getHeaders().addAll(List.of("模块 / 顶层目录", "文件数", "代码行", "占比（行）"));
        module.getRows().addAll(metrics.moduleRows());
        module.setNote("按文件路径首段聚合；用于识别规模集中与治理重点。");
        sections.add(module);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 第 4 / 5 章 问题清单                                                  */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterIssues(String chapterTitle, int chapterNo, String side,
                                                    List<IssIssue> all, String sheet) {
        List<ReportModel.Section> sections = new ArrayList<>();
        List<IssIssue> scoped = all.stream().filter(issue -> side.equals(sideOf(issue))).toList();
        ReportModel.Section chapter = new ReportModel.Section(chapterTitle, 1);
        chapter.setPageBreakBefore(true);
        chapter.setSheet(sheet);
        chapter.getParagraphs().add("本章按类别列出" + side + "问题，共 " + scoped.size()
                + " 项；「属性」标注问题归属（本期 / 存量）。");
        sections.add(chapter);

        int seq = 1;
        for (Map.Entry<String, String[]> meta : CATEGORY_META.entrySet()) {
            String category = meta.getKey();
            List<IssIssue> bucket = scoped.stream()
                    .filter(issue -> category.equals(upper(issue.getCategory())))
                    .sorted(Comparator.comparingInt(issue -> severityIndex(issue.getSeverity())))
                    .toList();
            if (bucket.isEmpty()) {
                continue;
            }
            ReportModel.Section section = new ReportModel.Section(
                    chapterNo + "." + seq + "  " + meta.getValue()[0], 2);
            section.setSheet(sheet);
            section.getParagraphs().add(meta.getValue()[0] + "类问题 " + bucket.size() + " 项，"
                    + severityBrief(bucket) + "。");
            section.getHeaders().addAll(List.of("编号", "级别", "问题标题", "证据位置（文件:行）", "整改建议", "属性"));
            int index = 1;
            for (IssIssue issue : bucket) {
                List<String> row = new ArrayList<>();
                row.add(meta.getValue()[1] + "-" + String.format("%02d", index++));
                row.add(severityLabel(issue.getSeverity()));
                row.add(nvl(issue.getRuleName()));
                row.add(lineText(issue));
                row.add(truncate(nvl(issue.getRuleName()), 60));
                row.add(isCurrent(issue) ? "本期" : "存量");
                section.getRows().add(row);
            }
            sections.add(section);
            seq++;
        }
        if (scoped.isEmpty()) {
            ReportModel.Section empty = new ReportModel.Section(chapterNo + ".1  说明", 2);
            empty.setSheet(sheet);
            empty.getParagraphs().add("本次审查范围内未发现" + side + "问题。");
            sections.add(empty);
        }
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 第 6 章 安全问题专项                                                  */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterSecurity(List<IssIssue> all) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapter = new ReportModel.Section("第 6 章  安全问题专项", 1);
        chapter.setPageBreakBefore(true);
        chapter.setSheet("安全问题专项");
        sections.add(chapter);

        List<IssIssue> security = all.stream()
                .filter(issue -> "SECURITY".equals(upper(issue.getCategory()))
                        || "SECRET".equals(upper(issue.getCategory())))
                .sorted(Comparator.comparingInt(issue -> severityIndex(issue.getSeverity())))
                .toList();

        ReportModel.Section summary = new ReportModel.Section("6.1  安全类问题概况", 2);
        summary.setSheet("安全问题专项");
        summary.getParagraphs().add("安全类问题合计 " + security.size() + " 项，" + severityBrief(security) + "。");
        sections.add(summary);

        ReportModel.Section detail = new ReportModel.Section("6.2  安全类问题明细", 2);
        detail.setSheet("安全问题专项");
        detail.getHeaders().addAll(List.of("编号", "级别", "问题标题", "证据位置（文件:行）", "整改建议", "属性"));
        int index = 1;
        for (IssIssue issue : security) {
            List<String> row = new ArrayList<>();
            row.add("SEC-" + String.format("%02d", index++));
            row.add(severityLabel(issue.getSeverity()));
            row.add(nvl(issue.getRuleName()));
            row.add(lineText(issue));
            row.add(truncate(nvl(issue.getRuleName()), 60));
            row.add(isCurrent(issue) ? "本期" : "存量");
            detail.getRows().add(row);
        }
        if (security.isEmpty()) {
            detail.getParagraphs().add("本次审查未发现安全类问题。");
            detail.getHeaders().clear();
        }
        sections.add(detail);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 第 7 章 规范符合性                                                    */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterCompliance(List<IssIssue> all) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapter = new ReportModel.Section("第 7 章  开发规范符合性评估", 1);
        chapter.setPageBreakBefore(true);
        chapter.setSheet("规范符合性评估");
        sections.add(chapter);

        ReportModel.Section table = new ReportModel.Section("7.1  评估结论", 2);
        table.setSheet("规范符合性评估");
        table.getHeaders().addAll(List.of("检查项", "结论", "说明与证据"));
        for (String[] check : COMPLIANCE_CHECKS) {
            List<IssIssue> hits = filterByRules(all, check[1].split(","));
            String verdict = hits.isEmpty() ? "符合" : (hits.size() <= 3 ? "部分符合" : "不符合");
            StringBuilder note = new StringBuilder();
            note.append("命中 ").append(hits.size()).append(" 项");
            if (!hits.isEmpty()) {
                note.append("；示例：");
                for (int i = 0; i < Math.min(3, hits.size()); i++) {
                    if (i > 0) {
                        note.append("；");
                    }
                    note.append(lineText(hits.get(i)));
                }
            }
            table.getRows().add(List.of(check[0], verdict, truncate(note.toString(), 180)));
        }
        table.setNote("结论判定：命中 0 项为符合；1-3 项为部分符合；超过 3 项为不符合。");
        sections.add(table);
        return sections;
    }

    /** 规范符合性检查项：{ 检查项名称, 关联规则 ID 前缀（逗号分隔） }。 */
    private static final String[][] COMPLIANCE_CHECKS = {
            {"凭据与环境配置安全", "CS-ANY-SECRET-003,CS-ANY-SECRET-004,CS-ANY-SECRET-005,CS-PY-SECRET-027,CS-JS-SECRET-024"},
            {"SQL 注入防护", "CS-JAVA-SQLI-001,CS-JAVA-SQLI-002,CS-ANY-SQLI-003,CS-PY-SQLI-029,CS-GO-SQLI-031"},
            {"跨站脚本防护", "CS-JAVA-XSS-011,CS-JS-XSS-010,CS-JS-REACT-026"},
            {"命令执行与反序列化", "CS-JAVA-CMDI-004,CS-JAVA-DESER-009,CS-PY-EXEC-028,CS-JS-EVAL-025"},
            {"加密与敏感数据", "CS-ANY-CRYPTO-006,CS-ANY-CRYPTO-007,CS-ANY-CRYPTO-008,CS-JAVA-CRYPTO-006"},
            {"异常处理规范", "CS-JAVA-QUALITY-007,CS-JAVA-QUALITY-017,CS-JAVA-QUALITY-018"},
            {"日志输出规范", "CS-JAVA-STYLE-020,CS-JAVA-STYLE-021,CS-ANY-STYLE-009"},
            {"并发与资源管理", "CS-JAVA-CONC-022,CS-JAVA-RES-023"},
            {"代码可维护性", "CS-JAVA-METRIC-015,CS-ANY-QUALITY-019"},
            {"依赖与组件风险", "CS-DEP-"}
    };

    /* ------------------------------------------------------------------ */
    /* 第 8 章 提交/执行分析                                                 */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterCommits(ScanRun run) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapter = new ReportModel.Section("第 8 章  Git 提交规范分析", 1);
        chapter.setPageBreakBefore(true);
        chapter.setSheet("Git提交分析");
        sections.add(chapter);

        ReportModel.Section note = new ReportModel.Section("8.1  数据来源说明", 2);
        note.setSheet("Git提交分析");
        note.getParagraphs().add("本章用于承载提交规范分析。当前版本平台未采集仓库提交历史"
                + "（需在仓库接入中开启提交采集），本节先给出本次扫描执行的基本信息，"
                + "接入提交历史后将自动补齐提交数量、提交人分布与提交信息规范率。");
        if (run != null) {
            note.getParagraphs().add("本次执行：" + nvl(run.getRunNo())
                    + "，分支 " + nvl(run.getBranch())
                    + "，触发方式 " + triggerLabel(run.getTriggerType())
                    + "，耗时 " + durationText(run) + "。");
        }
        sections.add(note);

        ReportModel.Section table = new ReportModel.Section("8.2  执行记录概览", 2);
        table.setSheet("Git提交分析");
        table.getHeaders().addAll(List.of("指标", "数值", "说明", "评价"));
        if (run != null) {
            table.getRows().add(List.of("执行编号", nvl(run.getRunNo()), "本次报告对应执行", "—"));
            table.getRows().add(List.of("扫描范围", scopeLabel(run.getScanScope()), "全量 / 增量", "—"));
            table.getRows().add(List.of("文件数", String.valueOf(nvl(run.getFileScanned())), "已分析文件", "—"));
            table.getRows().add(List.of("问题数", String.valueOf(nvl(run.getIssueTotal())), "命中问题", "—"));
            table.getRows().add(List.of("提交采集", "未接入", "需要仓库提交历史", "待补充"));
        } else {
            table.getParagraphs().add("本报表未关联具体执行记录。");
        }
        sections.add(table);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 第 9 章 整改建议与计划                                                */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> chapterPlan(List<IssIssue> all) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapter = new ReportModel.Section("第 9 章  整改建议与计划", 1);
        chapter.setPageBreakBefore(true);
        chapter.setSheet("整改建议与计划");
        sections.add(chapter);

        ReportModel.Section table = new ReportModel.Section("9.1  整改计划", 2);
        table.setSheet("整改建议与计划");
        table.getHeaders().addAll(List.of("优先级", "关联编号", "整改措施", "建议完成", "验收口径"));

        Map<String, List<IssIssue>> byCategory = new LinkedHashMap<>();
        for (IssIssue issue : all) {
            byCategory.computeIfAbsent(upper(issue.getCategory()), k -> new ArrayList<>()).add(issue);
        }
        List<Map.Entry<String, List<IssIssue>>> entries = new ArrayList<>(byCategory.entrySet());
        entries.sort((a, b) -> Integer.compare(worstSeverity(b.getValue()), worstSeverity(a.getValue())));

        int limit = 0;
        for (Map.Entry<String, List<IssIssue>> entry : entries) {
            if (limit++ >= 10) {
                break;
            }
            List<IssIssue> bucket = entry.getValue();
            int worst = worstSeverity(bucket);
            String priority = worst <= 1 ? "P0" : worst == 2 ? "P1" : "P2";
            String due = worst <= 1 ? "1 周内" : worst == 2 ? "1 个月内" : "按计划";
            String meta = CATEGORY_META.getOrDefault(entry.getKey(), new String[]{categoryLabel(entry.getKey()), "GEN"})[0];
            table.getRows().add(List.of(priority, entry.getKey(),
                    "治理「" + meta + "」类问题共 " + bucket.size() + " 项，优先处置"
                            + severityLabel(severityOf(worst)) + "及以上项",
                    due,
                    "该类规则命中降为 0 或全部转为误报/豁免并留痕"));
        }
        if (table.getRows().isEmpty()) {
            table.getParagraphs().add("本次审查未发现需要整改的问题。");
            table.getHeaders().clear();
        }
        sections.add(table);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 附录                                                                 */
    /* ------------------------------------------------------------------ */

    private List<ReportModel.Section> appendix(List<IssIssue> issues, Metrics metrics) {
        List<ReportModel.Section> sections = new ArrayList<>();
        ReportModel.Section chapterA = new ReportModel.Section("附录 A  关键证据代码摘录", 1);
        chapterA.setPageBreakBefore(true);
        chapterA.setSheet("附录");
        chapterA.getHeaders().addAll(List.of("编号", "级别", "规则", "证据位置（文件:行）", "代码摘录"));
        List<IssIssue> evidence = issues.stream()
                .sorted(Comparator.comparingInt(issue -> severityIndex(issue.getSeverity())))
                .limit(MAX_EVIDENCE)
                .toList();
        int index = 1;
        for (IssIssue issue : evidence) {
            sections.size();
            chapterA.getRows().add(List.of("EV-" + String.format("%02d", index++),
                    severityLabel(issue.getSeverity()),
                    nvl(issue.getRuleId()),
                    lineText(issue),
                    truncate(nvl(issue.getCodeSnippet()), 120)));
        }
        if (evidence.isEmpty()) {
            chapterA.getParagraphs().add("本次审查无命中记录，无代码证据可摘录。");
            chapterA.getHeaders().clear();
        }
        sections.add(chapterA);

        ReportModel.Section chapterB = new ReportModel.Section("附录 B  扫描口径与数据来源", 1);
        chapterB.setSheet("附录");
        chapterB.getParagraphs().add("· 数据来源：平台 iss_issue（问题）、scan_run（执行）、scan_run_file（文件度量）");
        chapterB.getParagraphs().add("· 去重口径：同一规则 + 同一代码上下文视为同一问题，跨执行合并为一条记录");
        chapterB.getParagraphs().add("· 排除口径：测试代码、构建产物、依赖目录不纳入扫描；"
                + "规则样例可按行标注忽略注释");
        if (metrics.isPresent()) {
            chapterB.getParagraphs().add("· 代码行口径：分析时的物理行数，含空行与注释，"
                    + "与 IDE 统计可能存在差异");
        }
        sections.add(chapterB);
        return sections;
    }

    /* ------------------------------------------------------------------ */
    /* 度量                                                                 */
    /* ------------------------------------------------------------------ */

    /** 文件级度量。 */
    private record Metrics(int files, long lines,
                           Map<String, long[]> byLanguage,
                           Map<String, long[]> byModule) {

        static Metrics empty() {
            return new Metrics(0, 0, Map.of(), Map.of());
        }

        boolean isPresent() {
            return files > 0;
        }

        String languageSummary() {
            if (byLanguage.isEmpty()) {
                return "—";
            }
            StringBuilder text = new StringBuilder();
            byLanguage.entrySet().stream()
                    .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]))
                    .limit(3)
                    .forEach(entry -> {
                        if (text.length() > 0) {
                            text.append("、");
                        }
                        text.append(entry.getKey()).append(" ")
                                .append(formatNumber(entry.getValue()[1])).append(" 行");
                    });
            return text.toString();
        }

        List<List<String>> languageRows() {
            List<List<String>> rows = new ArrayList<>();
            long total = Math.max(1, lines);
            byLanguage.entrySet().stream()
                    .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]))
                    .forEach(entry -> rows.add(List.of(entry.getKey(),
                            String.valueOf(entry.getValue()[0]),
                            formatNumber(entry.getValue()[1]),
                            percent(entry.getValue()[1], total))));
            return rows;
        }

        List<List<String>> moduleRows() {
            List<List<String>> rows = new ArrayList<>();
            long total = Math.max(1, lines);
            byModule.entrySet().stream()
                    .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]))
                    .limit(15)
                    .forEach(entry -> rows.add(List.of(entry.getKey(),
                            String.valueOf(entry.getValue()[0]),
                            formatNumber(entry.getValue()[1]),
                            percent(entry.getValue()[1], total))));
            return rows;
        }
    }

    private Metrics metricsOf(Long runId) {
        List<ScanRunFile> files = runFileMapper.selectList(new LambdaQueryWrapper<ScanRunFile>()
                .eq(ScanRunFile::getRunId, runId));
        if (files.isEmpty()) {
            return Metrics.empty();
        }
        Map<String, long[]> byLanguage = new LinkedHashMap<>();
        Map<String, long[]> byModule = new LinkedHashMap<>();
        long lines = 0;
        for (ScanRunFile file : files) {
            long lineTotal = file.getLineTotal() == null ? 0 : file.getLineTotal();
            if ("SKIPPED".equalsIgnoreCase(file.getStatus())) {
                continue;
            }
            lines += lineTotal;
            String language = file.getLanguage() == null || file.getLanguage().isBlank()
                    ? "OTHER" : file.getLanguage().toUpperCase(Locale.ROOT);
            long[] langBucket = byLanguage.computeIfAbsent(language, k -> new long[2]);
            langBucket[0]++;
            langBucket[1] += lineTotal;
            String module = topSegment(file.getFilePath());
            long[] moduleBucket = byModule.computeIfAbsent(module, k -> new long[2]);
            moduleBucket[0]++;
            moduleBucket[1] += lineTotal;
        }
        return new Metrics(byLanguage.values().stream().mapToInt(b -> (int) b[0]).sum(),
                lines, byLanguage, byModule);
    }

    private static String topSegment(String path) {
        if (path == null || path.isBlank()) {
            return "—";
        }
        String normalized = path.replace('\\', '/');
        int index = normalized.indexOf('/');
        return index > 0 ? normalized.substring(0, index) : normalized;
    }

    /* ------------------------------------------------------------------ */
    /* 工具方法                                                             */
    /* ------------------------------------------------------------------ */

    private static List<IssIssue> filterByRules(List<IssIssue> issues, String[] prefixes) {
        List<IssIssue> hits = new ArrayList<>();
        for (IssIssue issue : issues) {
            String ruleId = nvl(issue.getRuleId()).toUpperCase(Locale.ROOT);
            for (String prefix : prefixes) {
                String trimmed = prefix.trim().toUpperCase(Locale.ROOT);
                if (!trimmed.isEmpty() && ruleId.startsWith(trimmed)) {
                    hits.add(issue);
                    break;
                }
            }
        }
        return hits;
    }

    private static String sideOf(IssIssue issue) {
        String language = upper(issue.getLanguage());
        return "JAVASCRIPT".equals(language) || "TYPESCRIPT".equals(language) ? "前端" : "后端";
    }

    private ReportModel.Summary summaryOf(List<IssIssue> issues) {
        ReportModel.Summary summary = new ReportModel.Summary();
        summary.setTotal(issues.size());
        for (IssIssue issue : issues) {
            switch (upper(issue.getSeverity())) {
                case "CRITICAL" -> summary.setCritical(summary.getCritical() + 1);
                case "HIGH" -> summary.setHigh(summary.getHigh() + 1);
                case "MEDIUM" -> summary.setMedium(summary.getMedium() + 1);
                case "LOW" -> summary.setLow(summary.getLow() + 1);
                default -> summary.setInfo(summary.getInfo() + 1);
            }
            switch (upper(issue.getStatus())) {
                case "OPEN", "REOPENED" -> summary.setOpen(summary.getOpen() + 1);
                case "FIXED" -> summary.setFixed(summary.getFixed() + 1);
                case "CLOSED" -> summary.setClosed(summary.getClosed() + 1);
                case "FALSE_POSITIVE" -> summary.setFalsePositive(summary.getFalsePositive() + 1);
                case "WAIVED" -> summary.setWaived(summary.getWaived() + 1);
                default -> {
                    // 其他状态不计入状态汇总
                }
            }
        }
        return summary;
    }

    private String scopeText(ReportQuery query, ScanRun run) {
        StringBuilder text = new StringBuilder();
        text.append(query.projectId() == null ? "全部项目" : "指定项目");
        if (run != null) {
            text.append("｜执行 ").append(nvl(run.getRunNo()));
            text.append("｜分支 ").append(nvl(run.getBranch()));
            text.append("｜").append(scopeLabel(run.getScanScope()));
        } else if (query.runId() != null) {
            text.append("｜执行 ").append(query.runId());
        } else {
            text.append("｜按执行快照");
        }
        if (query.rangeStart() != null || query.rangeEnd() != null) {
            text.append("｜时间 ").append(query.rangeStart() == null ? "起始不限" : query.rangeStart().toLocalDate())
                    .append(" ~ ").append(query.rangeEnd() == null ? "至今" : query.rangeEnd().toLocalDate());
        }
        return text.toString();
    }

    private String ruleVersion(SysProject project, ScanRun run) {
        if (run != null && run.getRuleSnapshotHash() != null && !run.getRuleSnapshotHash().isBlank()) {
            return "快照 " + run.getRuleSnapshotHash().substring(0, Math.min(12, run.getRuleSnapshotHash().length()));
        }
        Long ruleSetId = project == null ? null : project.getRuleSetId();
        if (ruleSetId != null) {
            RuleSet ruleSet = ruleSetMapper.selectById(ruleSetId);
            if (ruleSet != null) {
                return ruleSet.getName() + " v" + (ruleSet.getVersion() == null ? "1.0" : ruleSet.getVersion());
            }
        }
        return "默认规则集";
    }

    private String topCategory(List<IssIssue> issues) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (IssIssue issue : issues) {
            counts.merge(categoryLabel(upper(issue.getCategory())), 1L, Long::sum);
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse(null);
    }

    private static int severityIndex(String severity) {
        String value = upper(severity);
        for (int i = 0; i < SEVERITY_ORDER.length; i++) {
            if (SEVERITY_ORDER[i].equals(value)) {
                return i;
            }
        }
        return SEVERITY_ORDER.length - 1;
    }

    private static String severityLabel(String severity) {
        int index = severityIndex(severity);
        return SEVERITY_LABEL[Math.min(index, SEVERITY_LABEL.length - 1)];
    }

    private static String severityOf(int index) {
        return SEVERITY_ORDER[Math.min(Math.max(index, 0), SEVERITY_ORDER.length - 1)];
    }

    private static int worstSeverity(List<IssIssue> issues) {
        int worst = SEVERITY_ORDER.length - 1;
        for (IssIssue issue : issues) {
            worst = Math.min(worst, severityIndex(issue.getSeverity()));
        }
        return worst;
    }

    private static String categoryLabel(String category) {
        String[] meta = CATEGORY_META.get(upper(category));
        return meta == null ? nvl(category) : meta[0];
    }

    private static String severityBrief(List<IssIssue> issues) {
        long[] counts = new long[5];
        for (IssIssue issue : issues) {
            counts[severityIndex(issue.getSeverity())]++;
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            if (counts[i] == 0) {
                continue;
            }
            if (text.length() > 0) {
                text.append("、");
            }
            text.append(SEVERITY_LABEL[i]).append(" ").append(counts[i]).append(" 项");
        }
        return text.length() == 0 ? "无命中" : text.toString();
    }

    private static String severityBreakdown(ReportModel.Summary summary) {
        return "严重 " + summary.getCritical() + "、高危 " + summary.getHigh()
                + "、中危 " + summary.getMedium() + "、低危 " + summary.getLow()
                + "、提示 " + summary.getInfo();
    }

    private static String density(long lines, long total) {
        if (lines <= 0) {
            return "—";
        }
        double value = total * 1000.0 / lines;
        return String.format("%.2f", value);
    }

    private static boolean isCurrent(IssIssue issue) {
        return issue.getFirstFoundAt() != null
                && issue.getFirstFoundAt().isAfter(LocalDateTime.now().minusDays(30));
    }

    /** 执行耗时：优先起止时间差，缺时间返回「—」。 */
    private static String durationText(ScanRun run) {
        if (run.getStartedAt() == null || run.getFinishedAt() == null) {
            return "—";
        }
        long seconds = java.time.Duration.between(run.getStartedAt(), run.getFinishedAt()).toSeconds();
        return Math.max(seconds, 0) + " 秒";
    }

    /** 生成人可能是用户 ID，转为显示名；解析失败原样返回。 */
    private String resolveUserName(String generatedBy) {
        if (generatedBy == null || generatedBy.isBlank()) {
            return "系统";
        }
        try {
            long id = Long.parseLong(generatedBy.trim());
            com.codesentry.dao.entity.SysUser user = sysUserMapper.selectById(id);
            if (user != null) {
                return user.getDisplayName() == null || user.getDisplayName().isBlank()
                        ? user.getUsername() : user.getDisplayName();
            }
        } catch (NumberFormatException ignored) {
            // add by ydlixd 20261210 原问题：空 catch 吞异常，生成人无法按 ID 解析时无任何痕迹；现改为：补 debug 日志（步骤：按用户 ID 反查显示名；影响：按原值作为显示名返回），行为不变
            log.debug("报表生成人 {} 不是用户 ID，按原始文本作为显示名返回", generatedBy);
        }
        return generatedBy;
    }

    private static String triggerLabel(String triggerType) {
        if (triggerType == null) {
            return "—";
        }
        return switch (triggerType.toUpperCase(Locale.ROOT)) {
            case "MANUAL" -> "手动";
            case "COMMIT" -> "提交触发";
            case "SCHEDULE" -> "定时";
            case "PIPELINE" -> "流水线";
            default -> triggerType;
        };
    }

    private static String scopeLabel(String scope) {
        if (scope == null) {
            return "—";
        }
        return switch (scope.toUpperCase(Locale.ROOT)) {
            case "FULL" -> "全量扫描";
            case "INCREMENTAL" -> "增量扫描";
            default -> scope;
        };
    }

    private static String lineText(IssIssue issue) {
        String path = nvl(issue.getFilePath());
        return issue.getLineStart() == null ? path : path + ":" + issue.getLineStart();
    }

    private static String percent(long value, long total) {
        return String.format("%.1f%%", total == 0 ? 0 : value * 100.0 / total);
    }

    private static String formatNumber(long value) {
        return String.format("%,d", value);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        String value = text.replace("\r", " ").replace("\n", " ").trim();
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    private static String upper(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT);
    }

    /** 统一条件构造：项目、执行记录（首末次命中）、时间、等级、状态、关键字。 */
    private LambdaQueryWrapper<IssIssue> wrapperOf(ReportQuery query) {
        LambdaQueryWrapper<IssIssue> wrapper = Wrappers.lambdaQuery(IssIssue.class);
        if (query.projectId() != null) {
            wrapper.eq(IssIssue::getProjectId, query.projectId());
        }
        if (query.runId() != null) {
            wrapper.and(w -> w.eq(IssIssue::getRunId, query.runId()).or().eq(IssIssue::getLastRunId, query.runId()));
        }
        if (query.rangeStart() != null) {
            wrapper.ge(IssIssue::getFirstFoundAt, query.rangeStart());
        }
        if (query.rangeEnd() != null) {
            wrapper.le(IssIssue::getFirstFoundAt, query.rangeEnd());
        }
        if (StringUtils.hasText(query.severity()) && Enums.Severity.valid(query.severity())) {
            wrapper.eq(IssIssue::getSeverity, query.severity().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(query.status())) {
            wrapper.eq(IssIssue::getStatus, query.status().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(query.keyword())) {
            wrapper.like(IssIssue::getRuleName, query.keyword().trim());
        }
        return wrapper;
    }
}
