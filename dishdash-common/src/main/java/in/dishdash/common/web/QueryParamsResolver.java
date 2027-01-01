package in.dishdash.common.web;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

public class QueryParamsResolver implements HandlerMethodArgumentResolver {
    private final JsonMapper json;
    private final Validator validator;

    public QueryParamsResolver(JsonMapper json, Validator validator) {
        // Everything in a query string is text, so "2" must be accepted for a number here (and only here).
        this.json = json.rebuild().enable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
        this.validator = validator;
    }

    @Override
    public boolean supportsParameter(MethodParameter p) {
        return p.hasParameterAnnotation(QueryParams.class);
    }

    @Override
    public Object resolveArgument(
            MethodParameter p, ModelAndViewContainer mav, NativeWebRequest web, WebDataBinderFactory binder) {
        Map<String, Object> values = new LinkedHashMap<>();
        web.getParameterMap().forEach((k, v) -> values.put(k, v.length == 1 ? v[0] : v));
        Object bound = json.convertValue(values, p.getParameterType());
        Set<ConstraintViolation<Object>> problems = validator.validate(bound);
        if (!problems.isEmpty()) throw new ConstraintViolationException(problems);
        return bound;
    }
}
