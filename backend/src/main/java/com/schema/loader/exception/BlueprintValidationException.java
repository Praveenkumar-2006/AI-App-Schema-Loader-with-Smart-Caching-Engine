package com.schema.loader.exception;

import java.util.Collections;
import java.util.List;

public class BlueprintValidationException extends RuntimeException {

    private final List<String> errors;

    public BlueprintValidationException(String message) {
        super(message);
        this.errors = List.of(message);
    }

    public BlueprintValidationException(List<String> errors) {
        super("Blueprint validation failed: " + String.join("; ", errors));
        this.errors = Collections.unmodifiableList(errors);
    }

    public List<String> getErrors() {
        return errors;
    }
}
