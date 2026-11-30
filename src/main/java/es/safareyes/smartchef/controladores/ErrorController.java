package es.safareyes.smartchef.controladores;

import es.safareyes.smartchef.excepciones.AccesoDenegadoException;
import es.safareyes.smartchef.excepciones.NoAutenticadoException;
import es.safareyes.smartchef.excepciones.RecursoNoEncontradoException;
import es.safareyes.smartchef.excepciones.ReglaNegocioException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestControllerAdvice
@Slf4j
public class ErrorController extends ResponseEntityExceptionHandler {

    // ---------------------------------------------------------------
    // Excepciones de negocio (las lanzan los servicios)
    // ---------------------------------------------------------------

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ProblemDetail noEncontrado(RecursoNoEncontradoException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(AccesoDenegadoException.class)
    public ProblemDetail accesoDenegado(AccesoDenegadoException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(NoAutenticadoException.class)
    public ProblemDetail noAutenticado(NoAutenticadoException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(ReglaNegocioException.class)
    public ProblemDetail reglaNegocio(ReglaNegocioException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    // ---------------------------------------------------------------
    // Validación y datos de entrada
    // ---------------------------------------------------------------

    /**
     * Falla @Valid sobre un @RequestBody: devuelve cada campo con su mensaje.
     */
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> errores = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errores.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Hay datos no válidos en la petición");
        problema.setProperty("errores", errores);
        return handleExceptionInternal(ex, problema, headers, HttpStatus.BAD_REQUEST, request);
    }

    /**
     * JSON mal formado, o campo con tipo o formato incorrecto (por ejemplo, una fecha).
     */
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "El cuerpo de la petición no es un JSON válido o algún campo tiene un tipo o formato "
                        + "incorrecto (las fechas van en formato ISO: 2026-11-30 o 2026-11-30T18:30:00)");
        return handleExceptionInternal(ex, problema, headers, HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Validaciones de Jakarta que saltan fuera de @Valid, por ejemplo al guardar una entidad.
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail restriccionesIncumplidas(ConstraintViolationException ex) {
        Map<String, String> errores = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(
                        v -> v.getPropertyPath().toString(),
                        ConstraintViolation::getMessage,
                        (a, b) -> a,
                        LinkedHashMap::new));
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Hay datos no válidos en la petición");
        problema.setProperty("errores", errores);
        return problema;
    }

    // ---------------------------------------------------------------
    // Base de datos
    // ---------------------------------------------------------------

    /**
     * Clave duplicada, clave foránea inexistente, campo obligatorio vacío...
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail integridadDeDatos(DataIntegrityViolationException ex) {
        log.warn("Violación de integridad de datos: {}", ex.getMostSpecificCause().getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "La operación viola una restricción de la base de datos (dato duplicado o referencia inexistente)");
    }

    // ---------------------------------------------------------------
    // Cualquier otro error: 500 sin filtrar detalles internos
    // ---------------------------------------------------------------

    /**
     * Red de seguridad. El detalle técnico se guarda en el log con una referencia corta
     * y al cliente solo se le devuelve esa referencia, nunca la traza.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail errorInesperado(Exception ex) {
        String referencia = UUID.randomUUID().toString().substring(0, 8);
        log.error("Error inesperado [ref {}]", referencia, ex);
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Se ha producido un error interno. Si lo reportas, indica la referencia " + referencia);
        problema.setProperty("referencia", referencia);
        return problema;
    }
}
