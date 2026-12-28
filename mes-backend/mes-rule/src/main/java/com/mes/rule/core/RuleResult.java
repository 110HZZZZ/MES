package com.mes.rule.core;

import com.mes.common.api.ErrorCode;
import lombok.Getter;

/**
 * 单条规则执行结果：passed=true 放行，否则携带失败错误码（短路返回）。
 */
@Getter
public class RuleResult {

    private final boolean passed;
    private final ErrorCode errorCode;

    private RuleResult(boolean passed, ErrorCode errorCode) {
        this.passed = passed;
        this.errorCode = errorCode;
    }

    public static RuleResult pass() {
        return new RuleResult(true, null);
    }

    public static RuleResult fail(ErrorCode errorCode) {
        return new RuleResult(false, errorCode);
    }
}
