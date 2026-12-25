package com.wanxiang.engine.scenario;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记剧本模型类的百科文本位置。
 * 值指向 classpath:handbook/&lt;value&gt;.md（不含 .md 后缀），例如 "fields/world/fact"。
 * 字段结构（owner/字段名/类型）由反射从标注类生成，文本文件只保存说明、限制、后果与关联信息。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface HandbookDoc {
    String value();
}
