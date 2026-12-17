package com.frontline.tickets.exception;

/**
 * Invalid input that Bean Validation cannot check on its own, such as a limit read from
 * configuration. Answered with 400 and the same field detail as other validation errors.
 */
public class InvalidFieldException extends RuntimeException {

    private final String field;
    private final String problem;

    public InvalidFieldException(String field, String problem) {
        super(field + " " + problem);
        this.field = field;
        this.problem = problem;
    }

    public String getField() { return field; }
    public String getProblem() { return problem; }
}
