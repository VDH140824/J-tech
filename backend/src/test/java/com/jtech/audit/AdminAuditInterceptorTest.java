package com.jtech.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.entity.Role;
import com.jtech.entity.User;
import com.jtech.entity.UserStatus;
import com.jtech.repository.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminAuditInterceptorTest {
    private final UserRepository users=mock(UserRepository.class);
    private final SystemLogRepository logs=mock(SystemLogRepository.class);
    private final AdminAuditInterceptor interceptor=new AdminAuditInterceptor(users,logs,new ObjectMapper());
    private final MockHttpServletRequest request=new MockHttpServletRequest("PATCH","/api/admin/users/8/status");
    private final MockHttpServletResponse response=new MockHttpServletResponse();
    static class LessonController { public void updateLesson() {} }
    static class AuthController { public void refresh() {} }
    static class AdminUserController {
        public void approveUser() {}
        public void changeUserRole() {}
    }
    static class ModeratorChapterController { public void create() {} }
    private HandlerMethod handler() throws Exception { return new HandlerMethod(new LessonController(),LessonController.class.getMethod("updateLesson")); }
    private void login(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin@test.local","secret",
            List.of(new SimpleGrantedAuthority(role))));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @Test void capturesActorBeforeChangesAndWritesSafeOutcomeForSharedEndpoint() throws Exception {
        login("ROLE_ADMIN"); var actor=new User(); actor.setUserId(3L);
        when(users.findByEmail("admin@test.local")).thenReturn(Optional.of(actor));
        request.setRequestURI("/api/lessons/8");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,"/lessons/{id}");
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,Map.of("id","8"));
        request.addHeader("Authorization","Bearer secret-token"); request.setContent("private-body".getBytes());
        var handler=handler(); interceptor.preHandle(request,response,handler);
        SecurityContextHolder.clearContext();
        interceptor.afterCompletion(request,response,handler,null);
        var detail=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(logs).append(eq(3L),eq("Chỉnh sửa bài học"),eq("Lesson"),eq(8L),eq("INFO"),detail.capture(),anyString(),isNull());
        assertTrue(detail.getValue().contains("SUCCESS"));
        assertFalse(detail.getValue().contains("secret")); assertFalse(detail.getValue().contains("private-body"));
    }
    @Test void recordsResolvedFailureAndDoesNotBreakResponseIfAuditStorageFails() throws Exception {
        login("ADMIN"); var actor=new User(); actor.setUserId(3L);
        when(users.findByEmail(anyString())).thenReturn(Optional.of(actor));
        var handler=handler(); interceptor.preHandle(request,response,handler); response.setStatus(400);
        doThrow(new IllegalStateException("unavailable")).when(logs).append(anyLong(),anyString(),anyString(),isNull(),eq("WARNING"),anyString(),anyString(),isNull());
        assertDoesNotThrow(() -> interceptor.afterCompletion(request,response,handler,null));
        verify(logs).append(eq(3L),anyString(),anyString(),isNull(),eq("WARNING"),contains("FAILED"),anyString(),isNull());
    }
    @Test void ignoresReadsAndOtherRoles() throws Exception {
        var handler=handler(); login("ROLE_ADMIN"); request.setMethod("GET");
        interceptor.preHandle(request,response,handler); interceptor.afterCompletion(request,response,handler,null);
        request.setMethod("DELETE"); login("ROLE_STUDENT");
        interceptor.preHandle(request,response,handler); interceptor.afterCompletion(request,response,handler,null);
        verifyNoInteractions(users,logs);
    }
    @Test void recordsUnhandledFailureAsError() throws Exception {
        login("ROLE_ADMIN"); var actor=new User(); actor.setUserId(3L);
        when(users.findByEmail(anyString())).thenReturn(Optional.of(actor));
        var handler=handler(); interceptor.preHandle(request,response,handler);
        interceptor.afterCompletion(request,response,handler,new IllegalStateException("private internal details"));
        verify(logs).append(eq(3L),anyString(),anyString(),isNull(),eq("ERROR"),contains("\"status\":500"),anyString(),isNull());
    }
    @Test void ignoresTechnicalRequestsEvenForAdmin() throws Exception {
        login("ROLE_ADMIN"); request.setMethod("POST");
        var handler=new HandlerMethod(new AuthController(),AuthController.class.getMethod("refresh"));
        interceptor.preHandle(request,response,handler);
        interceptor.afterCompletion(request,response,handler,null);
        verifyNoInteractions(users,logs);
    }
    @Test
    void approvalLoadsTargetWithRoleBeforeController() throws Exception {
        login("ROLE_ADMIN");
        request.setMethod("PUT");
        request.setRequestURI("/api/admin/users/8/approve");
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("id", "8"));

        var actor = new User();
        actor.setUserId(3L);
        var target = new User();
        target.setStatus(UserStatus.PENDING);
        var role = new Role();
        role.setRoleName("STUDENT");
        target.setRole(role);
        when(users.findByEmail(anyString())).thenReturn(Optional.of(actor));
        when(users.findWithRoleByUserId(8L)).thenReturn(Optional.of(target));

        var handler = new HandlerMethod(new AdminUserController(), AdminUserController.class.getMethod("approveUser"));
        assertTrue(interceptor.preHandle(request, response, handler));

        var context = (Map<?, ?>) request.getAttribute(AdminAuditInterceptor.CONTEXT);
        assertEquals("STUDENT", context.get("previousRole"));
        assertEquals("PENDING", context.get("previousStatus"));
        verify(users, never()).findById(anyLong());
    }

    @Test void snapshotsRoleBeforeMutationAndCapturesSafeResponseFields() throws Exception {
        login("ROLE_ADMIN");
        var actor=new User(); actor.setUserId(3L); actor.setFullName("Minh Thu");
        var target=new User(); target.setFullName("Nguyễn Văn A");
        var role=new com.jtech.entity.Role(); role.setRoleName("STUDENT"); target.setRole(role);
        when(users.findByEmail(anyString())).thenReturn(Optional.of(actor));
        when(users.findWithRoleByUserId(8L)).thenReturn(Optional.of(target));
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,Map.of("id","8"));
        var handler=new HandlerMethod(new AdminUserController(),AdminUserController.class.getMethod("changeUserRole"));
        interceptor.preHandle(request,response,handler);
        role.setRoleName("MODERATOR");
        var advice=new BusinessAuditResponseAdvice(new ObjectMapper());
        advice.beforeBodyWrite(Map.of("id",8,"fullName","Nguyễn Văn A","role","MODERATOR","accessToken","secret"),null,
            org.springframework.http.MediaType.APPLICATION_JSON,null,
            new org.springframework.http.server.ServletServerHttpRequest(request),new org.springframework.http.server.ServletServerHttpResponse(response));
        interceptor.afterCompletion(request,response,handler,null);
        var detail=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(logs).append(eq(3L),eq("Thay đổi quyền tài khoản"),anyString(),eq(8L),eq("INFO"),detail.capture(),anyString(),isNull());
        var tree=new ObjectMapper().readTree(detail.getValue());
        assertEquals("STUDENT",tree.get("previousRole").asText());
        assertEquals("MODERATOR",tree.get("role").asText());
        assertEquals("Nguyễn Văn A",tree.get("targetName").asText());
        assertFalse(detail.getValue().contains("secret"));
    }
    @Test void moderatorChapterCreationIncludesChapterAndCourseNames() throws Exception {
        login("ROLE_MODERATOR"); request.setMethod("POST");
        var actor=new User(); actor.setUserId(3L); actor.setFullName("Minh Thu");
        when(users.findByEmail(anyString())).thenReturn(Optional.of(actor));
        var handler=new HandlerMethod(new ModeratorChapterController(),ModeratorChapterController.class.getMethod("create"));
        interceptor.preHandle(request,response,handler);
        new BusinessAuditResponseAdvice(new ObjectMapper()).beforeBodyWrite(Map.of("id",12,"title","Chào hỏi","courseName","Tiếng Nhật N5"),null,
            org.springframework.http.MediaType.APPLICATION_JSON,null,
            new org.springframework.http.server.ServletServerHttpRequest(request),new org.springframework.http.server.ServletServerHttpResponse(response));
        response.setStatus(201); interceptor.afterCompletion(request,response,handler,null);
        var detail=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(logs).append(eq(3L),eq("Thêm chương học"),anyString(),eq(12L),eq("INFO"),detail.capture(),anyString(),isNull());
        assertTrue(detail.getValue().contains("Chào hỏi")); assertTrue(detail.getValue().contains("Tiếng Nhật N5"));
    }
}
