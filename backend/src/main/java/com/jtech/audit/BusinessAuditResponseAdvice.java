package com.jtech.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.core.MethodParameter;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Copies only business identity fields; never persists a complete response or credentials. */
@ControllerAdvice
public class BusinessAuditResponseAdvice implements ResponseBodyAdvice<Object> {
    public static void target(Long id, String name, String courseName) {
        var attributes=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet)) return;
        if (servlet.getRequest().getAttribute(AdminAuditInterceptor.CONTEXT) instanceof Map<?,?> raw) {
            @SuppressWarnings("unchecked") var context=(Map<String,Object>)raw;
            if (id!=null) context.put("targetId",id);
            if (name!=null) context.put("targetName",name);
            if (courseName!=null) context.put("courseName",courseName);
        }
    }
    private final ObjectMapper json;
    public BusinessAuditResponseAdvice(ObjectMapper json) { this.json=json; }
    @Override public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) { return true; }
    @Override @SuppressWarnings("unchecked")
    public Object beforeBodyWrite(Object body, MethodParameter method, MediaType mediaType,
        Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        if (body==null || !(request instanceof ServletServerHttpRequest servlet)) return body;
        Object attribute=servlet.getServletRequest().getAttribute(AdminAuditInterceptor.CONTEXT);
        if (!(attribute instanceof Map<?,?>)) return body;
        if (response instanceof ServletServerHttpResponse servletResponse && servletResponse.getServletResponse().getStatus()>=400) return body;
        var context=(Map<String,Object>)attribute;
        try {
            var tree=json.valueToTree(body);
            for (String field:new String[]{"fullName","name","title"}) {
                if (tree.hasNonNull(field) && tree.get(field).isTextual() && !tree.get(field).asText().isBlank()) {
                    context.put("targetName",tree.get(field).asText()); break;
                }
            }
            if (tree.hasNonNull("id") && tree.get("id").isIntegralNumber()) context.put("targetId",tree.get("id").longValue());
            for (String field:new String[]{"role","status","courseName"}) {
                if (tree.hasNonNull(field) && tree.get(field).isTextual()) context.put(field,tree.get(field).asText());
            }
        } catch (IllegalArgumentException ignored) { /* Audit enrichment must not change a business response. */ }
        return body;
    }
}
