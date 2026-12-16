package kg.newbuild.newbuild_check.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AdminWebConfig implements WebMvcConfigurer {

    private final AdminGuardInterceptor guard;

    public AdminWebConfig(AdminGuardInterceptor guard) {
        this.guard = guard;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(guard)
                .addPathPatterns(
                        "/api/admin/**",
                        "/api/summary/generate-all",
                        "/api/summary/clear-all"
                );
    }
}