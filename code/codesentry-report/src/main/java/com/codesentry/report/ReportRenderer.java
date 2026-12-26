package com.codesentry.report;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.report.ReportModel;
/**
 * 报表渲染 SPI：一种输出格式对应一个实现，输入为与格式无关的 {@link ReportModel}，
 * 输出为可直接落盘或直接回传的字节数组。新增格式只需实现本接口并声明为 Spring 组件。
 */
public interface ReportRenderer {
    /** 本渲染器负责的输出格式，用于按格式路由。 */
    Enums.ReportFormat format();
    /** 渲染报表，返回完整文件字节；渲染失败抛 CS-RPT-7012。 */
    byte[] render(ReportModel model);
}
