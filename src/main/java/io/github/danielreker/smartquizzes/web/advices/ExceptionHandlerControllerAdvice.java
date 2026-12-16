package io.github.danielreker.smartquizzes.web.advices;

import io.github.danielreker.smartquizzes.model.exceptions.*;
import io.github.danielreker.smartquizzes.web.dtos.ErrorDto;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ExceptionHandlerControllerAdvice {

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(EntityNotFoundException.class)
    ErrorDto handleEntityNotFoundException(EntityNotFoundException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(InvalidQuizStatusException.class)
    ErrorDto handleInvalidQuizStatusException(InvalidQuizStatusException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(InvalidSubmissionStatusException.class)
    ErrorDto handleInvalidSubmissionStatusException(InvalidSubmissionStatusException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(AnswerValidationException.class)
    ErrorDto handleAnswerValidationException(AnswerValidationException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(MaxAttemptsExceededException.class)
    ErrorDto handleMaxAttemptsExceededException(MaxAttemptsExceededException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(AllHintsRevealedException.class)
    ErrorDto handleAllHintsRevealedException(AllHintsRevealedException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    @ExceptionHandler(InvalidPasswordException.class)
    ErrorDto handleInvalidPasswordException(InvalidPasswordException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.FORBIDDEN)
    @ExceptionHandler(AnonymousNotAllowedException.class)
    ErrorDto handleAnonymousNotAllowedException(AnonymousNotAllowedException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ErrorDto handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        return new ErrorDto(e.getMessage());
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(IllegalArgumentException.class)
    ErrorDto handleIllegalArgumentException(IllegalArgumentException e) {
        return new ErrorDto(e.getMessage());
    }

}
