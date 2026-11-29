package com.jtech.controller;

import com.jtech.dto.request.CourseRequest;
import com.jtech.entity.Course;
import com.jtech.repository.CourseRepository;
import com.jtech.repository.ChapterRepository;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import java.util.Optional;

class CourseJlptLevelTest {
    @Test
    void moderatorCanAssignChangeAndClearReferenceTarget() {
        var repository = mock(CourseRepository.class);
        var course = new Course();
        course.setId(1L);
        when(repository.findById(1L)).thenReturn(Optional.of(course));
        var controller = new ModeratorCourseController(repository);
        for (var level : Course.JlptLevel.values()) {
            controller.updateCourse(1L, request(level));
            assertEquals(level, course.getJlptLevel());
            assertEquals(level, controller.getCourseForEdit(1L).getBody().jlptLevel());
        }
        controller.updateCourse(1L, request(null));
        assertNull(course.getJlptLevel());
    }

    @Test
    void publishedApisReturnConfiguredTargetWithoutInferringFromCode() {
        var repository = mock(CourseRepository.class);
        var course = new Course();
        course.setId(1L);
        course.setCode("CUSTOM");
        course.setJlptLevel(Course.JlptLevel.N3);
        when(repository.findByStatusOrderByDisplayOrderAscIdAsc(Course.Status.PUBLISHED)).thenReturn(List.of(course));
        when(repository.findByIdAndStatus(1L, Course.Status.PUBLISHED)).thenReturn(Optional.of(course));
        var controller = new CourseController(repository, mock(ChapterRepository.class));
        assertEquals(Course.JlptLevel.N3, controller.getCourses().getFirst().jlptLevel());
        assertEquals(Course.JlptLevel.N3, controller.getCourse(1L).getBody().jlptLevel());
        course.setJlptLevel(null);
        assertNull(controller.getCourses().getFirst().jlptLevel());
    }

    private CourseRequest request(Course.JlptLevel level) {
        return new CourseRequest("CUSTOM", "Course", "", "", 0, Course.Status.PUBLISHED, level);
    }
}
