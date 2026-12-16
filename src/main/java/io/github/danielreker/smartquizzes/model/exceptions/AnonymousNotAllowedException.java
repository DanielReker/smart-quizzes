package io.github.danielreker.smartquizzes.model.exceptions;

public class AnonymousNotAllowedException extends RuntimeException {
    public AnonymousNotAllowedException(String message) {
        super(message);
    }
}
