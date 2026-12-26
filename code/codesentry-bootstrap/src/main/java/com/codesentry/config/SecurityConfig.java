package com.codesentry.config;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.error.ErrorCodes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.Arrays;

/**
 * 安全配置：无状态 JWT 认证；登录、健康检查、接口文档与前端静态资源放行。
 * 未认证访问返回 401 与统一响应体（不跳转登录页）。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final AuthContextFilter authContextFilter;
    private final ObjectMapper objectMapper;

    /** 允许跨域访问的前端来源；默认只放行本机 Vite 开发端口。 */
    @Value("${codesentry.security.allowed-origins:http://127.0.0.1:5173,http://localhost:5173}")
    private String allowedOrigins;

    public SecurityConfig(AuthContextFilter authContextFilter, ObjectMapper objectMapper) {
        this.authContextFilter = authContextFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/codesentry/v1/auth/login",
                    "/api/codesentry/v1/auth/refresh",
                    "/api/codesentry/v1/hooks/**",
                    "/api/codesentry/v1/system/health",
                    "/actuator/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**",
                    "/", "/index.html", "/assets/**", "/favicon.ico")
                .permitAll()
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, e) -> {
                    res.setStatus(HttpStatus.UNAUTHORIZED.value());
                    res.setContentType("application/json;charset=UTF-8");
                    res.getWriter().write(objectMapper.writeValueAsString( // codesentry:ignore CS-JAVA-XSS-011 —— 写出的是平台自身构造的 JSON 错误体，内容不含用户输入，不存在 XSS
                            ApiResponse.fail(ErrorCodes.SYS_UNAUTHORIZED, "未登录或会话已过期")));
                })
                .accessDeniedHandler((req, res, e) -> {
                    res.setStatus(HttpStatus.FORBIDDEN.value());
                    res.setContentType("application/json;charset=UTF-8");
                    res.getWriter().write(objectMapper.writeValueAsString( // codesentry:ignore CS-JAVA-XSS-011 —— 写出的是平台自身构造的 JSON 错误体，内容不含用户输入，不存在 XSS
                            ApiResponse.fail(ErrorCodes.SYS_FORBIDDEN, "无权访问该资源")));
                }))
            .addFilterBefore(authContextFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(origin -> !origin.isEmpty()).toList());
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setExposedHeaders(List.of("Content-Disposition", "X-Trace-Id"));
        cfg.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cfg);
        return source;
    }
}
