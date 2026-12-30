package org.sopt.aepisode.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// 운영에서는 명세 파일을 공개하지 않는다.
@Configuration
@Profile("!prod")
public class OpenApiDocsConfig implements WebMvcConfigurer {

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/openapi/**").addResourceLocations("classpath:/openapi/");
	}
}
