package com.jtech.integration.support;

import com.fasterxml.jackson.databind.*;
import com.jtech.config.RewardSchemaInitializer;
import com.jtech.security.JwtService;
import com.jtech.service.*;
import java.util.Map;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
@Import(IntegrationTestConfig.class)
@Transactional
@ExtendWith(IntegrationTestConfig.RequireTestDatabase.class)
public abstract class BaseIntegrationTest extends IntegrationTestData {
    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JwtService jwt;
    @MockBean protected RewardSchemaInitializer schemaInitializer;
    @MockBean protected TaskScheduler scheduler;
    @MockBean protected JavaMailSender mail;
    @MockBean protected ReadingGeneratorClient generator;
    @MockBean protected SpeakingFeedbackClient feedback;
    @MockBean protected AzurePronunciationClient azure;
    @MockBean protected com.cloudinary.Cloudinary cloud;

    protected ResultActions perform(String email, MockHttpServletRequestBuilder request) throws Exception {
        em.flush();
        em.clear();
        if (email != null) request.header("Authorization", "Bearer " + jwt.generateToken(email));
        return mvc.perform(request);
    }

    protected JsonNode ok(String email, MockHttpServletRequestBuilder request) throws Exception {
        var response = perform(email, request).andExpect(status().is2xxSuccessful()).andReturn().getResponse();
        em.flush();
        em.clear();
        return json.readTree(response.getContentAsByteArray());
    }

    protected MockHttpServletRequestBuilder body(String method, String path, Object data) throws Exception {
        return request(HttpMethod.valueOf(method), path).contentType("application/json")
            .content(json.writeValueAsBytes(data));
    }

    protected JsonNode read(String email, String path) throws Exception {
        return ok(email, get(path));
    }

    protected JsonNode send(String email, String method, String path, Object data) throws Exception {
        return ok(email, body(method, path, data));
    }

    protected JsonNode upload(String email, String path, String part, Object data) throws Exception {
        return ok(email, multipart(path).file(new MockMultipartFile(part, "request.json",
            "application/json", json.writeValueAsBytes(data))));
    }

    protected long question(long lesson, String skill, boolean practice, int index) throws Exception {
        Object options = skill.equals("GRAMMAR") ? Map.of("A", "Yes", "B", "No") : java.util.List.of("Yes", "No");
        String data = json.writeValueAsString(Map.of("options", options, "matches", Map.of(),
            "correctAnswer", skill.equals("GRAMMAR") ? "A" : "Yes"));
        return insert("""
            insert into question(lesson_id,skill,question_type,content,answer_data,is_exercise_question,display_order)
            values(?,?,'MCQ',?,?,?,?)
            """, lesson, skill, key + " question " + index, data, practice, index);
    }

    protected Map<String, Object> miniRequest(String skill, long lesson) throws Exception {
        var ids = new java.util.ArrayList<Long>();
        for (int i = 1; i <= 5; i++) ids.add(question(lesson, skill, false, i));
        return Map.of("testType", "MINI_TEST", "skill", skill, "title", key, "durationMinutes", 10,
            "passingScore", 80, "questionIds", ids, "chapterId", chapter, "lessonId", lesson);
    }

    protected long draft(Map<String, Object> request) throws Exception {
        return send(moderator, "POST", "/moderator/tests", request).required("summary").required("id").asLong();
    }

    protected long publish(long id) throws Exception {
        ok(moderator, put("/moderator/tests/" + id + "/publish"));
        return id;
    }

    protected Map<String, Object> answerAll(JsonNode attempt, String choice) {
        var answers = new java.util.LinkedHashMap<String, String>();
        for (var q : attempt.required("questions")) answers.put(q.required("id").asText(), choice);
        return Map.of("answers", answers);
    }

    protected void settings(boolean announce, boolean reminders) throws Exception {
        send(admin, "PUT", "/admin/settings", Map.of("announcementEnabled", announce,
            "announcementTitle", key, "announcementContent", "Integration notice",
            "learningReminderEnabled", reminders, "feedbackEmailEnabled", false));
    }
}
