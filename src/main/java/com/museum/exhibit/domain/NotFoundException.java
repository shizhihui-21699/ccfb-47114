package com.museum.exhibit.domain;

/** 请求的文物/展览/合同等不存在。 */
public class NotFoundException extends MuseumBusinessException {
    private static final long serialVersionUID = 1L;

    public NotFoundException(String message) {
        super(message);
    }
}
