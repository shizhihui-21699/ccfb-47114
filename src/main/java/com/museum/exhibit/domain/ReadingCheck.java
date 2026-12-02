package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 单条照度读数与合同约定的核对结果。 */
public record ReadingCheck(int index, BigDecimal reportedLux, BigDecimal allowedLimit, boolean within) {
}
