package com.example.spasalon.exception;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiExceptionHandlerTest {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void returnsBusinessErrorStatusAndMessage() {
        var response = handler.handleBusiness(new BusinessException(HttpStatus.CONFLICT, "Время занято"));
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Время занято", response.getBody().message());
    }


    @Test
    void returnsFirstValidationMessage() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "name", "Название обязательно"));
        MethodParameter parameter = new MethodParameter(getClass().getDeclaredMethod("validationTarget", Object.class), 0);
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(parameter, bindingResult);

        var response = handler.handleValidation(exception);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("Название обязательно", response.getBody().message());
    }

    @Test
    void returnsBadRequestForInvalidJson() {
        var response = handler.handleBadRequest(new HttpMessageNotReadableException("invalid"));
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void returnsBadRequestForMissingParameter() {
        var response = handler.handleBadRequest(new MissingServletRequestParameterException("serviceId", "Long"));
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void returnsMethodNotAllowedForUnsupportedMethod() {
        var response = handler.handleMethodNotAllowed(new HttpRequestMethodNotSupportedException("PATCH"));
        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
    }


    @Test
    void returnsNotFoundForMissingStaticResource() {
        var response = handler.handleResourceNotFound(new NoResourceFoundException(HttpMethod.GET, "/missing.html"));
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void returnsForbiddenForAccessDenied() {
        var response = handler.handleAccessDenied(new AccessDeniedException("forbidden"));
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("Недостаточно прав для выполнения операции", response.getBody().message());
    }

    @Test
    void returnsConflictForDatabaseConstraintError() {
        var response = handler.handleDatabase(new DataIntegrityViolationException("constraint"));
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Операция конфликтует с существующими данными", response.getBody().message());
    }

    @Test
    void returnsServiceUnavailableWhenDatabaseCannotBeReached() {
        var response = handler.handleDatabaseUnavailable(new DataAccessResourceFailureException("database offline"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    }

    @Test
    void returnsServiceUnavailableWhenTransactionCannotStart() {
        var response = handler.handleDatabaseUnavailable(new CannotCreateTransactionException("database offline"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    }

    @Test
    void hidesUnexpectedExceptionDetails() {
        var response = handler.handleOther(new IllegalStateException("private detail"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("Произошла внутренняя ошибка. Повторите попытку позже", response.getBody().message());
    }
    private void validationTarget(Object request) {
    }
}
