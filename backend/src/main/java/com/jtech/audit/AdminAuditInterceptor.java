package com.jtech.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.repository.SystemLogRepository;
import com.jtech.repository.UserRepository;
import jakarta.servlet.http.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/** Records request outcomes, not field-level before/after snapshots. Never captures bodies or credentials. */
@Component
public class AdminAuditInterceptor implements HandlerInterceptor {
    private static final Logger LOG = LoggerFactory.getLogger(AdminAuditInterceptor.class);
    private static final String ACTOR = AdminAuditInterceptor.class.getName()+".actor";
    static final String CONTEXT = AdminAuditInterceptor.class.getName()+".context";
    // Explicit business operations only. Authentication, uploads for temporary previews,
    // learning attempts and other technical requests are not administrative changes.
    private static final Map<String,String> ACTIONS = Map.ofEntries(
        Map.entry("ModeratorCourseController.createCourse", "Tạo khóa học"),
        Map.entry("ModeratorCourseController.updateCourse", "Chỉnh sửa khóa học"),
        Map.entry("ModeratorCourseController.deleteCourse", "Xóa khóa học"),
        Map.entry("ModeratorChapterController.create", "Thêm chương học"),
        Map.entry("ModeratorChapterController.update", "Chỉnh sửa chương học"),
        Map.entry("ModeratorChapterController.delete", "Xóa chương học"),
        Map.entry("AdminSystemSettingController.update", "Cập nhật cấu hình hệ thống"),
        Map.entry("AdminUserController.approveUser", "Phê duyệt tài khoản"),
        Map.entry("AdminUserController.rejectUser", "Từ chối tài khoản"),
        Map.entry("AdminUserController.updateUserStatus", "Cập nhật trạng thái tài khoản"),
        Map.entry("AdminUserController.changeUserRole", "Thay đổi quyền tài khoản"),
        Map.entry("AdminUserController.preCreateUser", "Tạo tài khoản"),
        Map.entry("AdminUserController.deleteUser", "Xóa tài khoản"),
        Map.entry("RewardAdminController.create", "Thêm vật phẩm đổi quà"),
        Map.entry("RewardAdminController.update", "Chỉnh sửa vật phẩm đổi quà"),
        Map.entry("RewardAdminController.delete", "Xóa vật phẩm đổi quà"),
        Map.entry("RewardAdminController.saveRules", "Cập nhật quy tắc thưởng"),
        Map.entry("StreakMilestoneAdminController.create", "Thêm mốc học liên tiếp"),
        Map.entry("StreakMilestoneAdminController.update", "Chỉnh sửa mốc học liên tiếp"),
        Map.entry("StreakMilestoneAdminController.delete", "Xóa hoặc tắt mốc học liên tiếp"),
        Map.entry("FeedbackController.resolve", "Xử lý phản hồi"),
        Map.entry("LessonController.createLesson", "Tạo bài học"),
        Map.entry("LessonController.updateLesson", "Chỉnh sửa bài học"),
        Map.entry("LessonController.deleteLesson", "Xóa bài học"),
        Map.entry("LessonController.uploadVocabularyPdf", "Thêm tài liệu bài học"),
        Map.entry("LessonController.renameVocabularyPdf", "Đổi tên tài liệu bài học"),
        Map.entry("LessonController.deleteVocabularyPdf", "Xóa tài liệu bài học"),
        Map.entry("GrammarController.createGrammar", "Thêm nội dung ngữ pháp"),
        Map.entry("GrammarController.updateGrammar", "Chỉnh sửa nội dung ngữ pháp"),
        Map.entry("GrammarController.deleteGrammar", "Xóa nội dung ngữ pháp")
    );
    private String businessAction(Object handler) {
        if (!(handler instanceof HandlerMethod method)) return null;
        return ACTIONS.get(method.getBeanType().getSimpleName()+"."+method.getMethod().getName());
    }
    private final UserRepository users;
    private final SystemLogRepository logs;
    private final ObjectMapper json;
    public AdminAuditInterceptor(UserRepository users, SystemLogRepository logs, ObjectMapper json) {
        this.users=users; this.logs=logs; this.json=json;
    }
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if (businessAction(handler)!=null && Set.of("POST","PUT","PATCH","DELETE").contains(request.getMethod())
            && auth!=null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> Set.of("ROLE_ADMIN","ADMIN","ROLE_MODERATOR","MODERATOR").contains(a.getAuthority()))) {
            users.findByEmail(auth.getName()).ifPresent(user -> {
                request.setAttribute(ACTOR,user.getUserId());
                Map<String,Object> context=new LinkedHashMap<>();
                context.put("actorName",user.getFullName()==null ? user.getEmail() : user.getFullName());
                request.setAttribute(CONTEXT,context);
                var method=(HandlerMethod)handler;
                Object variables=request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
                if (method.getBeanType().getSimpleName().equals("AdminUserController") && variables instanceof Map<?,?> map && map.get("id")!=null) {
                    try {
                        users.findWithRoleByUserId(Long.valueOf(map.get("id").toString())).ifPresent(target -> {
                            context.put("targetName",target.getFullName()==null ? target.getEmail() : target.getFullName());
                            if (target.getRole()!=null) context.put("previousRole",target.getRole().getRoleName());
                            if (target.getStatus()!=null) context.put("previousStatus",target.getStatus().name());
                        });
                    } catch (NumberFormatException ignored) { }
                }
            });
        }
        return true;
    }
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Object actor=request.getAttribute(ACTOR);
        if (!(actor instanceof Long actorId) || !(handler instanceof HandlerMethod method)) return;
        String action=businessAction(handler);
        if (action==null) return;
        try {
            int status=ex!=null ? 500 : response.getStatus();
            String level=status>=500 ? "ERROR" : status>=400 ? "WARNING" : "INFO";
            Map<String,Object> detail=new LinkedHashMap<>();
            detail.put("method",request.getMethod());
            // Route templates avoid leaking values from URLs or query parameters.
            detail.put("route",Objects.toString(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE),""));
            detail.put("status",status);
            detail.put("result",status>=200 && status<300 ? "SUCCESS" : "FAILED");
            if (request.getAttribute(CONTEXT) instanceof Map<?,?> context) {
                context.forEach((key,value) -> detail.put(key.toString(),value));
            }
            Long entityId=null;
            Object variables=request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            if (variables instanceof Map<?,?> map) {
                Object id=map.get("chapterId")!=null ? map.get("chapterId") : map.get("id");
                if (id!=null) { try { entityId=Long.valueOf(id.toString()); } catch (NumberFormatException ignored) {} }
            }
            if (detail.get("targetId") instanceof Number number) entityId=number.longValue();
            logs.append(actorId,action,clip(method.getBeanType().getSimpleName().replace("Controller",""),50),
                entityId,level,json.writeValueAsString(detail),clip(request.getRemoteAddr(),45),clip(request.getHeader("User-Agent"),255));
        } catch (Exception failure) {
            // The business transaction has already completed. Do not turn a committed operation into a failed response.
            LOG.error("Could not persist admin audit event: actor={}, action={}",actorId,action,failure);
        }
    }
    private String clip(String value,int limit) { return value==null ? null : value.substring(0,Math.min(value.length(),limit)); }
}
