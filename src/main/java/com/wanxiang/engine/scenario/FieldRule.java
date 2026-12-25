package com.wanxiang.engine.scenario;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 字段级机器契约：校验器据此产生 issue，引擎百科从同一注解派生 required/limits/allowedValues，
 * 不再在文档里重复手写 required 与 error 列表。
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface FieldRule {
    /** 必填缺失时产生的校验码（severity 决定它是 error 还是 warning）；NONE 表示可选。 */
    ValidationCode required() default ValidationCode.NONE;

    /** 最大字符数；<=0 表示不限制。 */
    int maxLength() default -1;

    /** 超长时产生的校验码；maxLength>0 时必须指定。 */
    ValidationCode maxLengthCode() default ValidationCode.NONE;

    /** 允许的字符串枚举值；为空表示不限制。 */
    String[] allowedValues() default {};

    /** 不在允许值中时产生的校验码；allowedValues 非空时必须指定。 */
    ValidationCode allowedValuesCode() default ValidationCode.NONE;

    /** 是否按剧本 ID 格式校验（1–16 字符，仅字母/数字/下划线/连字符）。 */
    boolean idFormat() default false;
}
