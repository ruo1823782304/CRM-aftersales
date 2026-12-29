package com.ruoyi.common.exception;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** 只标记新增字段规则错误；解包时不改变其他既有导入/业务异常的处理。 */
public final class CrmFieldValidationException extends IllegalArgumentException
{
    private static final long serialVersionUID = 1L;
    private final int code;
    public CrmFieldValidationException(String message) { this(message, 500); }
    public CrmFieldValidationException(String message, int code) { super(message); this.code = code; }
    public int getCode() { return code; }

    public static CrmFieldValidationException find(Throwable error)
    {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause())
            if (cause instanceof CrmFieldValidationException validation) return validation;
        return null;
    }
}
