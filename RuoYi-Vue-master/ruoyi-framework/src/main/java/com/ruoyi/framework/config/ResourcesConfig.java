package com.ruoyi.framework.config;

import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.framework.interceptor.RepeatSubmitInterceptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 通用配置
 * 
 * @author ruoyi
 */
@Configuration
public class ResourcesConfig implements WebMvcConfigurer
{
    @Autowired
    private RepeatSubmitInterceptor repeatSubmitInterceptor;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry)
    {
        /** 本地文件上传路径 */
        registry.addResourceHandler(Constants.RESOURCE_PREFIX + "/**")
                .addResourceLocations("file:" + RuoYiConfig.getProfile() + "/");

        /** swagger配置 */
        registry.addResourceHandler("/swagger-ui/**")
                .addResourceLocations("classpath:/META-INF/resources/webjars/springfox-swagger-ui/")
                .setCacheControl(CacheControl.maxAge(5, TimeUnit.HOURS).cachePublic());
    }

    /**
     * 自定义拦截规则
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry)
    {
        registry.addInterceptor(new HandlerInterceptor()
        {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            {
                if (CrmRoleLevelUtils.isLeader()) return true;
                String path = request.getServletPath();
                String method = request.getMethod();
                // 员工只开放页面实际使用的读取接口，导出、模板及任何写入均不随 list 权限放行。
                if ("GET".equals(method) && path.matches("/crm/(weekly/(matrix|moduleSummary|trend)"
                    + "|completed/(uploads|latest|sheetData|sheetColumns/[^/]+)"
                    + "|completedAnalysis/(pivotData|pivotFields|pivotConfig)/[^/]+"
                    + "|forecast/(months|sheetData|filterOptions|sheetColumns/[^/]+|analysis/(overview|detail|summary|summary/detail|diff|diff/detail)))")) return true;
                // 新签预测保留本人新增、编辑、导入、导出、模板和校验；归属由 Service 再校验。
                if (path.matches("/crm/signForecast/(options|list|importTemplate|export|check/export)") && "GET".equals(method)
                    || path.matches("/crm/signForecast(/(importData|check))?") && "POST".equals(method)
                    || path.matches("/crm/signForecast/[0-9]+") && "PUT".equals(method)) return true;
                throw new AccessDeniedException("普通员工仅可查看本人数据；新签预测可维护本人记录");
            }
        }).addPathPatterns("/crm/forecast/**", "/crm/completed/**", "/crm/completedAnalysis/**",
            "/crm/signForecast/**", "/crm/customer/**", "/crm/weekly/**", "/crm/dispatch/**",
            "/crm/patchTask/**", "/crm/businessPromotionTask/**", "/crm/agent/**", "/crm/departmentReport/**")
            // 周提交、客户名称及全员任务办理接口不属于管理页面。
            .excludePathPatterns("/crm/weekly/currentWeek", "/crm/weekly/submitStatus", "/crm/weekly/submit", "/crm/customer/names",
                "/crm/dispatch/myTasks", "/crm/dispatch/ledger", "/crm/dispatch/exportTask", "/crm/dispatch/process",
                "/crm/dispatch/years", "/crm/dispatch/overdueAlert", "/crm/dispatch/overdueAlert/snooze");
        registry.addInterceptor(repeatSubmitInterceptor).addPathPatterns("/**");
    }

    /**
     * 跨域配置
     */
    @Bean
    public CorsFilter corsFilter()
    {
        CorsConfiguration config = new CorsConfiguration();
        // 设置访问源地址
        config.addAllowedOriginPattern("*");
        // 设置访问源请求头
        config.addAllowedHeader("*");
        // 设置访问源请求方法
        config.addAllowedMethod("*");
        // 有效期 1800秒
        config.setMaxAge(1800L);
        // 添加映射路径，拦截一切请求
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        // 返回新的CorsFilter
        return new CorsFilter(source);
    }
}
