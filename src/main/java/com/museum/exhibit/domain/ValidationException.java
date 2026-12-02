package com.museum.exhibit.domain;

/** 输入参数或命令不合法。 */
public class ValidationException extends MuseumBusinessException {
    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
