package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.FormulaContext;
import com.wanxiang.engine.domain.rules.FormulaValue;

import java.util.List;

/** 规则白名单函数：只读、无副作用、确定性（骰子由 evaluator 单独处理）。 */
public interface FormulaFunction {

    FunctionSignature signature();

    FormulaValue apply(List<FormulaValue> args, FormulaContext context);
}
