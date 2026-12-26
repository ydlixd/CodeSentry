package com.codesentry.service.gate;

import com.codesentry.dao.entity.GateResult;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 门禁判定结果：结论、落库实体、阻断项与说明，供接口直接返回。
 */
@Data
public class GateEvaluation {

    /** 结论：PASS/BLOCK/WARN/NOT_READY。 */
    private String result;

    /** 判定说明，如未就绪原因。 */
    private String reason;

    /** 落库的判定记录，未就绪且无执行记录时为空。 */
    private GateResult gateResult;

    /** 阻断/告警项明细。 */
    private List<GateViolation> blocking = new ArrayList<>();

    /** 候选集统计。 */
    private int criticalCount;

    /** 高危数量。 */
    private int highCount;

    /** 中危数量。 */
    private int mediumCount;

    /** 低危数量。 */
    private int lowCount;

    /** 被豁免或抑制的数量。 */
    private int waivedCount;

    /** 是否因黑名单强制计入而触发。 */
    private boolean blackForced;
}
