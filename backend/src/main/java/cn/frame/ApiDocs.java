package cn.frame;

import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ApiDocs {
    @Bean OpenApiCustomizer writeRequestHeader() {
        return api -> api.getPaths().values().forEach(path ->
            path.readOperationsMap().forEach((method,operation) -> {
                if (method == PathItem.HttpMethod.POST || method == PathItem.HttpMethod.PUT || method == PathItem.HttpMethod.DELETE) {
                    operation.addParametersItem(new HeaderParameter().name("X-Frame-Request").required(true)
                        .description("同源写入请求标记").schema(new StringSchema()._default("1")));
                }
            }));
    }
}
