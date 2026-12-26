package com.codesentry.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Jackson 配置：把超过 JS 安全整数范围的 Long 序列化为字符串。
 *
 * <p>背景：雪花 ID 形如 387854665808748544（约 3.9e17），超过 JavaScript
 * {@code Number.MAX_SAFE_INTEGER}（9007199254740991，约 9e15）。若按数字返回，
 * 前端解析后末几位会被截断，导致"列表点进详情"拼出错误的 ID 而报错。
 * 前端类型已声明 {@code Id = number | string}，因此改字符串不影响调用方。</p>
 *
 * <p>只转换超出安全范围的值，计数、耗时等普通 long 仍保持数字，避免污染统计字段。</p>
 */
@Configuration
public class JacksonConfig {

    /** JS 安全整数上限。 */
    private static final long JS_MAX_SAFE_INTEGER = 9007199254740991L;

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer largeLongAsString() {
        return builder -> {
            SimpleModule module = new SimpleModule("codesentry-large-long");
            JsonSerializer<Long> serializer = new JsonSerializer<>() {
                @Override
                public void serialize(Long value, JsonGenerator gen, SerializerProvider provider)
                        throws IOException {
                    if (value == null) {
                        gen.writeNull();
                        return;
                    }
                    if (Math.abs(value) > JS_MAX_SAFE_INTEGER) {
                        gen.writeString(value.toString());
                    } else {
                        gen.writeNumber(value);
                    }
                }
            };
            module.addSerializer(Long.class, serializer);
            module.addSerializer(Long.TYPE, serializer);
            builder.modulesToInstall(module);
        };
    }
}
