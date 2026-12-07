package com.edupulse.retrievalpre.controller;

/**
 * Thrown when the optional "threshold" request parameter is not a number between 0 and 1.
 */
public class InvalidThresholdException extends RuntimeException {

    public InvalidThresholdException(String message) {
        super(message);
    }
}
