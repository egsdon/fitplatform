package io.fitplatform.backend.common

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class ApiExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)
    private val problemJson = MediaType.parseMediaType(ApiPaths.PROBLEM_CONTENT_TYPE)

    @ExceptionHandler(ApiException::class)
    fun api(e: ApiException, req: HttpServletRequest) = respond(e.toProblem(req.requestURI))

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable(e: HttpMessageNotReadableException, req: HttpServletRequest) = respond(
        ApiProblem(
            title = "Malformed request",
            status = 400,
            code = ErrorCodes.MALFORMED_REQUEST,
            detail = "The request body is missing, not valid JSON, or has fields of the wrong type.",
            instance = req.requestURI,
        ),
    )

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun mediaType(req: HttpServletRequest) = respond(
        ApiProblem(title = "Unsupported media type", status = 415, code = ErrorCodes.MALFORMED_REQUEST, instance = req.requestURI),
    )

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun method(req: HttpServletRequest) = respond(
        ApiProblem(title = "Method not allowed", status = 405, code = ErrorCodes.NOT_FOUND, instance = req.requestURI),
    )

    @ExceptionHandler(NoResourceFoundException::class)
    fun notFound(req: HttpServletRequest) = respond(
        ApiProblem(title = "Not found", status = 404, code = ErrorCodes.NOT_FOUND, instance = req.requestURI),
    )

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception, req: HttpServletRequest): ResponseEntity<ApiProblem> {
        log.error("Unhandled error on {} {}", req.method, req.requestURI, e)
        return respond(
            ApiProblem(
                title = "Internal error",
                status = HttpStatus.INTERNAL_SERVER_ERROR.value(),
                code = ErrorCodes.INTERNAL_ERROR,
                instance = req.requestURI,
            ),
        )
    }

    private fun respond(problem: ApiProblem): ResponseEntity<ApiProblem> =
        ResponseEntity.status(problem.status).contentType(problemJson).body(problem)
}
