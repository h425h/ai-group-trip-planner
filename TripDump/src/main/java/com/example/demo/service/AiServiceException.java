package com.example.demo.service;

/** A safe, actionable error message for the client; never includes provider response bodies or keys. */
public class AiServiceException extends RuntimeException {
    public AiServiceException(String message) {
        super(message);
    }
}
