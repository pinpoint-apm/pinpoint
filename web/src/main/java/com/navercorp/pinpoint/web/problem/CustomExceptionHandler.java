/*
 * Copyright 2025 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.web.problem;

import tools.jackson.databind.ser.std.ToStringSerializer;
import com.navercorp.pinpoint.alarm.web.service.AlarmResourceNotFoundException;
import com.navercorp.pinpoint.service.service.ServiceNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.web.ErrorProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


/**
 * @author intr3p1d
 */
@ControllerAdvice
public final class CustomExceptionHandler extends ResponseEntityExceptionHandler {

    private final Logger logger = LogManager.getLogger(this.getClass());


    private static final String[] EXCLUDE_PATHS = {
            "/favicon.ico",
            "/.well-known"
    };

    private final String hostname;
    private final ErrorProperties errorProperties;


    public CustomExceptionHandler(String hostname, ErrorProperties errorProperties) {
        this.hostname = Objects.requireNonNull(hostname, "hostname");
        this.errorProperties = Objects.requireNonNull(errorProperties, "errorProperties");
    }

    @ExceptionHandler({
            org.apache.catalina.connector.ClientAbortException.class
    })
    public ResponseEntity<Void> handleClientAbort(Exception ex) {
        logger.debug("Client disconnected: {}", ex.getMessage());
        return null;
    }

    @ExceptionHandler({Throwable.class})
    public ResponseEntity<ProblemDetail> handleGeneralException(
            Throwable ex,
            WebRequest request
    ) {
        logger.warn("handleGeneralException: {}", ex.getMessage(), ex);

        if (ex instanceof ErrorResponse errorResponse) {
            ProblemDetail problemDetail = errorResponse.getBody();
            addProperties(problemDetail, request);
            addStackTraces(problemDetail, ex);
            return new ResponseEntity<>(problemDetail, errorResponse.getHeaders(), errorResponse.getStatusCode());
        }
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        ProblemDetail problemDetail = ProblemDetail.forStatus(status);
        problemDetail.setTitle(status.getReasonPhrase());
        problemDetail.setDetail(ex.getMessage());
        addProperties(problemDetail, request);
        addStackTraces(problemDetail, ex);

        return new ResponseEntity<>(problemDetail, status);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDeniedException(
            AccessDeniedException ex,
            WebRequest request
    ) {
        HttpStatus status = HttpStatus.FORBIDDEN;
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, ex.getMessage());

        problemDetail.setTitle("Forbidden");
        addProperties(problemDetail, request);

        return ResponseEntity
                .status(status)
                .body(problemDetail);
    }

    @ExceptionHandler(AlarmResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleAlarmResourceNotFoundException(
            AlarmResourceNotFoundException ex,
            WebRequest request
    ) {
        logger.debug("handleAlarmResourceNotFoundException: {}", ex.getMessage());
        HttpStatus status = HttpStatus.NOT_FOUND;
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problemDetail.setTitle(status.getReasonPhrase());

        addProperties(problemDetail, request);

        return ResponseEntity
                .status(status)
                .body(problemDetail);
    }

    @ExceptionHandler(ServiceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleServiceNotFoundException(
            ServiceNotFoundException ex,
            WebRequest request
    ) {
        logger.debug("handleServiceNotFoundException: {}", ex.getMessage());
        HttpStatus status = HttpStatus.BAD_REQUEST;
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problemDetail.setTitle(status.getReasonPhrase());

        addProperties(problemDetail, request);

        return ResponseEntity
                .status(status)
                .body(problemDetail);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatusException(
            ResponseStatusException ex,
            WebRequest request
    ) {
        logger.debug("handleResponseStatusException: {}", ex.getMessage(), ex);
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String detail = (ex.getReason() != null) ? ex.getReason() : ex.getMessage();

        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setTitle(status.getReasonPhrase());

        addProperties(problemDetail, request);
        addStackTraces(problemDetail, ex);

        return ResponseEntity
                .status(status)
                .body(problemDetail);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            @NonNull Exception ex,
            @Nullable Object body,
            @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode statusCode,
            @NonNull WebRequest request
    ) {
        if (ex instanceof AsyncRequestNotUsableException) {
            logger.debug("Client disconnected: {}", ex.getMessage());
            return null;
        }
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response == null) {
            nullResponseLog(ex, request);
            return null;
        }
        if (allowErrorReport(request)) {
            logger.info("handleExceptionInternal  {}", ex, ex);
        }
        Object responseBody = response.getBody();
        if (responseBody instanceof ProblemDetail problemDetail) {
            addProperties(problemDetail, request);
            addStackTraces(problemDetail, ex);
        }
        return response;
    }

    private void nullResponseLog(@NonNull Exception ex, @NonNull WebRequest request) {
        if (request instanceof ServletWebRequest servletWebRequest) {
            HttpServletResponse response = servletWebRequest.getResponse();
            if (response != null && response.isCommitted()) {
                logger.info("Response already committed: StackTrace {}", ex, ex);
            }
        }
    }

    private boolean allowErrorReport(WebRequest webRequest) {
        String path = getPath(webRequest);
        for (String excludePath : EXCLUDE_PATHS) {
            if (path.startsWith(excludePath)) {
                return false;
            }
        }
        return true;
    }

    public void addProperties(ProblemDetail problemDetail, WebRequest request) {
        problemDetail.setProperty("method", getMethod(request));
        problemDetail.setProperty("parameters", request.getParameterMap());
        problemDetail.setProperty("hostname", hostname);
    }

    private String getMethod(WebRequest webRequest) {
        if (webRequest instanceof ServletWebRequest servletWebRequest) {
            return servletWebRequest.getRequest().getMethod();
        } else {
            return "UNKNOWN";
        }
    }

    public String getPath(WebRequest webRequest) {
        if (webRequest instanceof ServletWebRequest servletWebRequest) {
            HttpServletRequest request = servletWebRequest.getRequest();
            return request.getRequestURI();
        }
        return "/UNKNOWN";
    }

    public void addStackTraces(ProblemDetail problemDetail, Throwable th) {
        if (errorProperties.getIncludeStacktrace() == ErrorProperties.IncludeAttribute.ALWAYS) {
            List<String> trace = toTrace(th.getStackTrace());
            problemDetail.setProperty("trace", trace);
        }
    }

    private static List<String> toTrace(StackTraceElement[] stackTrace) {
        List<String> trace = new ArrayList<>(stackTrace.length);
        for (StackTraceElement element : stackTrace) {
            trace.add(element.toString());
        }
        return trace;
    }
}
