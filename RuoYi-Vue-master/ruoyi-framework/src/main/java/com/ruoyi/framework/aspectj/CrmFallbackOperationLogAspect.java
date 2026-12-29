package com.ruoyi.framework.aspectj;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NamedThreadLocal;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.filter.Filter;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.enums.BusinessStatus;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.enums.OperatorType;
import com.ruoyi.common.filter.PropertyPreExcludeFilter;
import com.ruoyi.common.utils.ExceptionUtil;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.framework.manager.AsyncManager;
import com.ruoyi.framework.manager.factory.AsyncFactory;
import com.ruoyi.system.domain.SysOperLog;

/**
 * CRM 兜底操作日志。
 *
 * <p>已有 @Log 的接口仍由若依 LogAspect 记录；这里只补充未标注 @Log 的非 GET 变更请求。</p>
 */
@Aspect
@Component
public class CrmFallbackOperationLogAspect
{
    private static final Logger log = LoggerFactory.getLogger(CrmFallbackOperationLogAspect.class);

    /** 计算操作消耗时间 */
    private static final ThreadLocal<Long> TIME_THREADLOCAL = new NamedThreadLocal<Long>("CRM Fallback Cost Time");

    /** 参数最大长度限制 */
    private static final int PARAM_MAX_LENGTH = 2000;

    @Pointcut("execution(public * com.ruoyi..controller..*Controller.*(..))")
    public void controllerOperation()
    {
    }

    @Before("controllerOperation()")
    public void doBefore()
    {
        TIME_THREADLOCAL.set(System.currentTimeMillis());
    }

    @AfterReturning(pointcut = "controllerOperation()", returning = "jsonResult")
    public void doAfterReturning(JoinPoint joinPoint, Object jsonResult)
    {
        handleLog(joinPoint, null, jsonResult);
    }

    @AfterThrowing(value = "controllerOperation()", throwing = "e")
    public void doAfterThrowing(JoinPoint joinPoint, Exception e)
    {
        handleLog(joinPoint, e, null);
    }

    protected void handleLog(final JoinPoint joinPoint, final Exception e, Object jsonResult)
    {
        try
        {
            if (shouldSkip(joinPoint))
            {
                return;
            }
            LoginUser loginUser = getLoginUserQuietly();
            if (loginUser == null)
            {
                return;
            }

            HttpServletRequest request = ServletUtils.getRequest();
            SysOperLog operLog = new SysOperLog();
            operLog.setStatus(BusinessStatus.SUCCESS.ordinal());
            operLog.setOperIp(IpUtils.getIpAddr());
            operLog.setOperUrl(StringUtils.substring(normalizeUri(request), 0, 255));
            operLog.setOperName(loginUser.getUsername());
            SysUser currentUser = loginUser.getUser();
            if (StringUtils.isNotNull(currentUser) && StringUtils.isNotNull(currentUser.getDept()))
            {
                operLog.setDeptName(currentUser.getDept().getDeptName());
            }

            if (e != null)
            {
                operLog.setStatus(BusinessStatus.FAIL.ordinal());
                operLog.setErrorMsg(StringUtils.substring(ExceptionUtil.getExceptionMessage(e), 0, 2000));
            }

            String className = joinPoint.getTarget().getClass().getName();
            String methodName = joinPoint.getSignature().getName();
            operLog.setMethod(className + "." + methodName + "()");
            operLog.setRequestMethod(request.getMethod());
            operLog.setTitle(resolveTitle(request, joinPoint));
            operLog.setBusinessType(resolveBusinessType(request).ordinal());
            operLog.setOperatorType(OperatorType.MANAGE.ordinal());
            operLog.setOperParam(resolveRequestParam(joinPoint, request));
            Long startTime = TIME_THREADLOCAL.get();
            if (startTime != null)
            {
                operLog.setCostTime(System.currentTimeMillis() - startTime);
            }
            AsyncManager.me().execute(AsyncFactory.recordOper(operLog));
        }
        catch (Throwable exp)
        {
            // 操作日志是辅助功能，绝不能影响业务请求；这里必须吞掉一切异常与 Error（含 StackOverflowError）。
            log.error("CRM 兜底操作日志记录异常: {}", exp.getMessage(), exp);
        }
        finally
        {
            TIME_THREADLOCAL.remove();
        }
    }

    private boolean shouldSkip(JoinPoint joinPoint)
    {
        if (hasLogAnnotation(joinPoint))
        {
            return true;
        }
        HttpServletRequest request = ServletUtils.getRequest();
        String method = request.getMethod();
        if (!StringUtils.equalsAny(method, "POST", "PUT", "DELETE", "PATCH"))
        {
            return true;
        }
        String uri = normalizeUri(request);
        return "/login".equals(uri)
                || "/logout".equals(uri)
                || ("POST".equals(method) && uri.startsWith("/crm/departmentReport/read/"))
                || uri.startsWith("/crm/operation-log")
                || uri.startsWith("/monitor/operlog");
    }

    private boolean hasLogAnnotation(JoinPoint joinPoint)
    {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        if (method.isAnnotationPresent(Log.class))
        {
            return true;
        }
        try
        {
            Method targetMethod = joinPoint.getTarget().getClass().getMethod(method.getName(), method.getParameterTypes());
            return targetMethod.isAnnotationPresent(Log.class);
        }
        catch (NoSuchMethodException e)
        {
            return false;
        }
    }

    private LoginUser getLoginUserQuietly()
    {
        try
        {
            return SecurityUtils.getLoginUser();
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private String normalizeUri(HttpServletRequest request)
    {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (StringUtils.isNotEmpty(contextPath) && uri.startsWith(contextPath))
        {
            uri = uri.substring(contextPath.length());
        }
        return StringUtils.isEmpty(uri) ? "/" : uri;
    }

    private String resolveTitle(HttpServletRequest request, JoinPoint joinPoint)
    {
        String uri = normalizeUri(request).toLowerCase(Locale.ROOT);
        if (uri.startsWith("/crm/contractanomaly")) return "新签异常";
        if (uri.startsWith("/crm/invoiceanomaly")) return "开票异常";
        if (uri.startsWith("/crm/invoicechange")) return "开票变更";
        if (uri.startsWith("/crm/paymentanomaly")) return "回款异常";
        if (uri.startsWith("/crm/paymentchange")) return "回款变更";
        if (uri.startsWith("/crm/patchanomaly")) return "补丁异常";
        if (uri.startsWith("/crm/patchtask")) return "补丁任务";
        if (uri.startsWith("/crm/customerserviceanomaly")) return "客户服务异常";
        if (uri.startsWith("/crm/projecthandoveranomaly")) return "结项转售后异常";
        if (uri.startsWith("/crm/weekly-analysis")) return "周报分析";
        if (uri.startsWith("/crm/weekly")) return "周报汇总";
        if (uri.startsWith("/crm/forecast")) return "预测分析";
        if (uri.startsWith("/crm/completed-analysis")) return "已完成分析";
        if (uri.startsWith("/crm/dispatch")) return "任务下发";
        return joinPoint.getTarget().getClass().getSimpleName().replace("Controller", "");
    }

    private BusinessType resolveBusinessType(HttpServletRequest request)
    {
        String method = request.getMethod();
        String uri = normalizeUri(request).toLowerCase(Locale.ROOT);
        if ("DELETE".equals(method))
        {
            return BusinessType.DELETE;
        }
        if ("PUT".equals(method) || "PATCH".equals(method))
        {
            return BusinessType.UPDATE;
        }
        if (uri.contains("import"))
        {
            return BusinessType.IMPORT;
        }
        if (uri.contains("export"))
        {
            return BusinessType.EXPORT;
        }
        return BusinessType.OTHER;
    }

    private String resolveRequestParam(JoinPoint joinPoint, HttpServletRequest request)
    {
        StringBuilder params = new StringBuilder();
        Map<String, String> paramsMap = ServletUtils.getParamMap(request);
        if (StringUtils.isNotEmpty(paramsMap))
        {
            params.append(safeToJson(paramsMap)).append(" ");
        }
        Object[] args = joinPoint.getArgs();
        if (args != null)
        {
            for (Object arg : args)
            {
                if (StringUtils.isNotNull(arg) && !isFilterObject(arg))
                {
                    params.append(safeToJson(arg)).append(" ");
                    if (params.length() >= PARAM_MAX_LENGTH)
                    {
                        break;
                    }
                }
            }
        }
        return StringUtils.substring(params.toString(), 0, PARAM_MAX_LENGTH);
    }

    /**
     * 安全序列化单个参数：开启 fastjson2 循环引用检测（遇到环输出 $ref 而非无限递归），
     * 并兜住一切 Throwable。即使某个参数无法序列化，也只降级为占位串，绝不让操作日志拖垮业务请求。
     */
    private String safeToJson(Object value)
    {
        try
        {
            return JSON.toJSONString(value, new Filter[]{ excludePropertyPreFilter() },
                    JSONWriter.Feature.ReferenceDetection);
        }
        catch (Throwable t)
        {
            return "[参数序列化失败:" + value.getClass().getSimpleName() + "]";
        }
    }

    private PropertyPreExcludeFilter excludePropertyPreFilter()
    {
        return new PropertyPreExcludeFilter().addExcludes(LogAspect.EXCLUDE_PROPERTIES);
    }

    @SuppressWarnings("rawtypes")
    private boolean isFilterObject(final Object o)
    {
        Class<?> clazz = o.getClass();
        if (clazz.isArray())
        {
            return clazz.getComponentType().isAssignableFrom(MultipartFile.class);
        }
        else if (Collection.class.isAssignableFrom(clazz))
        {
            Collection collection = (Collection) o;
            for (Object value : collection)
            {
                return value instanceof MultipartFile;
            }
        }
        else if (Map.class.isAssignableFrom(clazz))
        {
            Map map = (Map) o;
            for (Object value : map.entrySet())
            {
                Map.Entry entry = (Map.Entry) value;
                return entry.getValue() instanceof MultipartFile;
            }
        }
        return o instanceof MultipartFile || o instanceof HttpServletRequest || o instanceof HttpServletResponse
                || o instanceof BindingResult;
    }
}
