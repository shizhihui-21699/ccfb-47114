package com.museum.exhibit.domain;

/** 领域业务异常基类。 */
public class MuseumBusinessException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public MuseumBusinessException(String message) {
        super(message);
    }
}
