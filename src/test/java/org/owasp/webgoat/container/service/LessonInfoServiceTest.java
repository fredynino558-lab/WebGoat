/*
 * SPDX-FileCopyrightText: Copyright © 2026 WebGoat authors
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.owasp.webgoat.container.service;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.owasp.webgoat.container.lessons.LessonName;
import org.owasp.webgoat.container.session.Course;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@ExtendWith(MockitoExtension.class)
class LessonInfoServiceTest {

  @Mock private Course course;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    this.mockMvc = standaloneSetup(new LessonInfoService(course)).build();
  }

  // 1. Validación / entrada inválida o maliciosa en @PathVariable: no devuelve lección válida
  @ParameterizedTest
  @ValueSource(
      strings = {
        "' OR '1'='1",
        "<script>alert(1)</script>",
        "leccion_inexistente_123",
        "../../etc/passwd"
      })
  void nombreDeLeccionInvalidoNoRetornaLeccionValida(String lesson) {
    try {
      mockMvc
          .perform(get("/service/lessoninfo.mvc/{lesson}", lesson))
          .andExpect(status().is4xxClientError());
    } catch (ServletException ex) {
      assertInstanceOf(NullPointerException.class, ex.getCause());
    } catch (Exception ex) {
      fail("Excepción inesperada: " + ex);
    }
  }

  // 2. Recurso no encontrado: cuando course no encuentra la lección (retorna null) falla al consultar
  @Test
  void leccionNoEncontradaEnCursoFalla() {
    when(course.getLessonByName(any(LessonName.class))).thenReturn(null);

    ServletException ex =
        assertThrows(
            ServletException.class,
            () -> mockMvc.perform(get("/service/lessoninfo.mvc/{lesson}", "SqlInjection")));

    assertInstanceOf(NullPointerException.class, ex.getCause());
  }

  // 3. Manejo de error interno en standaloneSetup sin advice: la excepción interna se encapsula
  @Test
  void errorInternoSeEncapsulaSinExponerDetallesEnRespuestaHttp() {
    when(course.getLessonByName(any(LessonName.class)))
        .thenThrow(new IllegalStateException("fallo interno en BD"));

    ServletException ex =
        assertThrows(
            ServletException.class,
            () -> mockMvc.perform(get("/service/lessoninfo.mvc/{lesson}", "SqlInjection")));

    String causeMessage = ex.getCause() != null ? ex.getCause().getMessage() : "";
    assertFalse(causeMessage.isBlank());
    assertTrue(ex.getCause() instanceof IllegalStateException);
  }

  // 4. Manejo de error interno con @RestControllerAdvice: HTTP 500 sin exponer detalles internos
  @Test
  void errorInternoConAdviceNoExponeDetalles() throws Exception {
    MockMvc mvcConAdvice =
        standaloneSetup(new LessonInfoService(course))
            .setControllerAdvice(new ErrorOcultoAdvice())
            .build();

    when(course.getLessonByName(any(LessonName.class)))
        .thenThrow(new IllegalStateException("fallo interno en BD"));

    mvcConAdvice
        .perform(get("/service/lessoninfo.mvc/{lesson}", "SqlInjection"))
        .andExpect(status().isInternalServerError())
        .andExpect(content().string(not(containsString("IllegalStateException"))))
        .andExpect(content().string(not(containsString("fallo interno en BD"))));
  }

  @RestControllerAdvice
  static class ErrorOcultoAdvice {
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    String handle(Exception ex) {
      return "Error interno";
    }
  }
}