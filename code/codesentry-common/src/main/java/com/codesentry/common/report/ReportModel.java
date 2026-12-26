package com.codesentry.common.report;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 报表数据模型：与格式无关，三个渲染器（PDF / Excel / Word）与前端预览共用同一份数据，
 * 保证"同一数据源、四端内容一致"。
 *
 * <p>结构对齐代码走查报告模板：封面信息 + 文档信息/修订记录/审查基本信息 +
 * 按"章 / 节"组织的正文（每节可含若干段落与一张表格）。</p>
 */
public class ReportModel {

    private String reportNo;
    private String title;

    /** 封面副标题，如"后端 + 前端源码｜Java / 前端开发规范"。 */
    private String subtitle;
    private String reportType;
    private String projectName;
    private String scope;
    private String ruleVersion;
    private String generatedBy;
    private LocalDateTime generatedAt;
    private String classification = "内部公开";

    /** 报告版本，如 V1.0。 */
    private String version = "V1.0";
    /** 审查对象描述。 */
    private String reviewObject;
    /** 审查日期（yyyy-MM-dd）。 */
    private String reviewDate;
    /** 审查方法说明。 */
    private String methodology;
    /** 统计口径说明。 */
    private String statisticsNote;

    /** 封面下方的文档信息表（审查对象、源码、报告版本等）。 */
    private List<KeyValue> docInfo = new ArrayList<>();
    /** 修订记录表行。 */
    private List<List<String>> revisions = new ArrayList<>();
    /** 审查基本信息表。 */
    private List<KeyValue> basicInfo = new ArrayList<>();
    /** 目录条目（章 / 节标题）。 */
    private List<TocEntry> toc = new ArrayList<>();

    private Summary summary = new Summary();
    private List<Section> sections = new ArrayList<>();

    /** 键值行，用于"项目 / 内容"两列表格。 */
    public record KeyValue(String label, String value) {
    }

    /** 目录条目：level=1 为章，2 为节。 */
    public record TocEntry(int level, String title) {
    }

    /** 汇总统计。 */
    public static class Summary {

        private long total;
        private long critical;
        private long high;
        private long medium;
        private long low;
        private long info;
        private long open;
        private long fixed;
        private long closed;
        private long falsePositive;
        private long waived;

        public long getTotal() {
            return total;
        }

        public void setTotal(long total) {
            this.total = total;
        }

        public long getCritical() {
            return critical;
        }

        public void setCritical(long critical) {
            this.critical = critical;
        }

        public long getHigh() {
            return high;
        }

        public void setHigh(long high) {
            this.high = high;
        }

        public long getMedium() {
            return medium;
        }

        public void setMedium(long medium) {
            this.medium = medium;
        }

        public long getLow() {
            return low;
        }

        public void setLow(long low) {
            this.low = low;
        }

        public long getInfo() {
            return info;
        }

        public void setInfo(long info) {
            this.info = info;
        }

        public long getOpen() {
            return open;
        }

        public void setOpen(long open) {
            this.open = open;
        }

        public long getFixed() {
            return fixed;
        }

        public void setFixed(long fixed) {
            this.fixed = fixed;
        }

        public long getClosed() {
            return closed;
        }

        public void setClosed(long closed) {
            this.closed = closed;
        }

        public long getFalsePositive() {
            return falsePositive;
        }

        public void setFalsePositive(long falsePositive) {
            this.falsePositive = falsePositive;
        }

        public long getWaived() {
            return waived;
        }

        public void setWaived(long waived) {
            this.waived = waived;
        }
    }

    /** 正文章节：标题 + 段落 + 可选表格。 */
    public static class Section {

        private String title;
        /** 1=章（第 N 章），2=节（N.1）。 */
        private int level = 1;
        /** 正文段落。 */
        private List<String> paragraphs = new ArrayList<>();
        /** 表头；为空表示该节只有正文。 */
        private List<String> headers = new ArrayList<>();
        private List<List<String>> rows = new ArrayList<>();
        private int[] widths;
        /** Excel 工作表归属；为空时归入"报告正文"。 */
        private String sheet;
        /** 是否在渲染时另起一页（章标题通常另起一页）。 */
        private boolean pageBreakBefore;
        /** 表下注释。 */
        private String note;

        public Section() {
        }

        public Section(String title, int level) {
            this.title = title;
            this.level = level;
        }

        /** 兼容旧调用：标题 + 表头 + 数据行。 */
        public Section(String title, List<String> headers, List<List<String>> rows) {
            this.title = title;
            this.level = 2;
            this.headers = headers == null ? new ArrayList<>() : headers;
            this.rows = rows == null ? new ArrayList<>() : rows;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public int getLevel() {
            return level;
        }

        public void setLevel(int level) {
            this.level = level;
        }

        public List<String> getParagraphs() {
            return paragraphs;
        }

        public void setParagraphs(List<String> paragraphs) {
            this.paragraphs = paragraphs;
        }

        public List<String> getHeaders() {
            return headers;
        }

        public void setHeaders(List<String> headers) {
            this.headers = headers;
        }

        public List<List<String>> getRows() {
            return rows;
        }

        public void setRows(List<List<String>> rows) {
            this.rows = rows;
        }

        public int[] getWidths() {
            return widths;
        }

        public void setWidths(int[] widths) {
            this.widths = widths;
        }

        public String getSheet() {
            return sheet;
        }

        public void setSheet(String sheet) {
            this.sheet = sheet;
        }

        public boolean isPageBreakBefore() {
            return pageBreakBefore;
        }

        public void setPageBreakBefore(boolean pageBreakBefore) {
            this.pageBreakBefore = pageBreakBefore;
        }

        public String getNote() {
            return note;
        }

        public void setNote(String note) {
            this.note = note;
        }

        /** 是否含表格。 */
        public boolean hasTable() {
            return headers != null && !headers.isEmpty();
        }
    }

    public String getReportNo() {
        return reportNo;
    }

    public void setReportNo(String reportNo) {
        this.reportNo = reportNo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
    }

    public String getReportType() {
        return reportType;
    }

    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public String getRuleVersion() {
        return ruleVersion;
    }

    public void setRuleVersion(String ruleVersion) {
        this.ruleVersion = ruleVersion;
    }

    public String getGeneratedBy() {
        return generatedBy;
    }

    public void setGeneratedBy(String generatedBy) {
        this.generatedBy = generatedBy;
    }

    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    public void setGeneratedAt(LocalDateTime generatedAt) {
        this.generatedAt = generatedAt;
    }

    public String getClassification() {
        return classification;
    }

    public void setClassification(String classification) {
        this.classification = classification;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getReviewObject() {
        return reviewObject;
    }

    public void setReviewObject(String reviewObject) {
        this.reviewObject = reviewObject;
    }

    public String getReviewDate() {
        return reviewDate;
    }

    public void setReviewDate(String reviewDate) {
        this.reviewDate = reviewDate;
    }

    public String getMethodology() {
        return methodology;
    }

    public void setMethodology(String methodology) {
        this.methodology = methodology;
    }

    public String getStatisticsNote() {
        return statisticsNote;
    }

    public void setStatisticsNote(String statisticsNote) {
        this.statisticsNote = statisticsNote;
    }

    public List<KeyValue> getDocInfo() {
        return docInfo;
    }

    public void setDocInfo(List<KeyValue> docInfo) {
        this.docInfo = docInfo;
    }

    public List<List<String>> getRevisions() {
        return revisions;
    }

    public void setRevisions(List<List<String>> revisions) {
        this.revisions = revisions;
    }

    public List<KeyValue> getBasicInfo() {
        return basicInfo;
    }

    public void setBasicInfo(List<KeyValue> basicInfo) {
        this.basicInfo = basicInfo;
    }

    public List<TocEntry> getToc() {
        return toc;
    }

    public void setToc(List<TocEntry> toc) {
        this.toc = toc;
    }

    public Summary getSummary() {
        return summary;
    }

    public void setSummary(Summary summary) {
        this.summary = summary;
    }

    public List<Section> getSections() {
        return sections;
    }

    public void setSections(List<Section> sections) {
        this.sections = sections;
    }
}
