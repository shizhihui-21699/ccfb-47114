package com.museum.exhibit.test;

import java.math.BigDecimal;

/** 极简断言工具：测试失败抛出 {@link AssertionError}，由 TestRunner 统计。 */
public final class Assertions {

    private Assertions() {
    }

    public static void assertTrue(boolean condition) {
        assertTrue(condition, "期望为 true");
    }

    public static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void assertFalse(boolean condition, String message) {
        if (condition) {
            throw new AssertionError(message);
        }
    }

    public static void assertFalse(boolean condition) {
        assertFalse(condition, "期望为 false");
    }

    public static void assertEquals(int expected, int actual) {
        assertEquals(expected, actual, "");
    }

    public static void assertEquals(int expected, int actual, String message) {
        if (expected != actual) {
            throw new AssertionError((message == null || message.isBlank() ? "" : message + " | ")
                    + "int 期望: " + expected + "，实际: " + actual);
        }
    }

    public static void assertEquals(Object expected, Object actual) {
        assertEquals("" + expected, expected, actual);
    }

    public static void assertEquals(String message, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + " | 期望: " + expected + "，实际: " + actual);
        }
    }

    /** BigDecimal 按数值比较（忽略 scale，如 50 与 50.00 相等）。 */
    public static void assertBd(String expected, BigDecimal actual) {
        assertBd(new BigDecimal(expected), actual);
    }

    public static void assertBd(BigDecimal expected, BigDecimal actual) {
        if (actual == null || expected.compareTo(actual) != 0) {
            throw new AssertionError("BigDecimal 期望: " + expected + "，实际: " + actual);
        }
    }

    public static void assertBdNear(String expected, BigDecimal actual, String tolerance) {
        BigDecimal exp = new BigDecimal(expected);
        BigDecimal tol = new BigDecimal(tolerance);
        if (actual == null || actual.subtract(exp).abs().compareTo(tol) > 0) {
            throw new AssertionError("BigDecimal 期望≈" + expected + "±" + tolerance + "，实际: " + actual);
        }
    }

    public static void fail(String message) {
        throw new AssertionError("未预期的失败: " + message);
    }

    public static void assertNull(Object actual) {
        if (actual != null) {
            throw new AssertionError("期望 null，实际: " + actual);
        }
    }

    public static void assertNotNull(Object actual) {
        if (actual == null) {
            throw new AssertionError("期望非 null");
        }
    }

    public static void assertNotNull(Object actual, String message) {
        if (actual == null) {
            throw new AssertionError(message);
        }
    }

    /** 断言抛出指定类型异常，返回异常实例以便进一步检查消息。 */
    public static <T extends Throwable> T assertThrows(Class<T> expectedType, ThrowingRunnable runnable) {
        try {
            runnable.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                return expectedType.cast(t);
            }
            throw new AssertionError("期望抛出 " + expectedType.getSimpleName()
                    + "，实际抛出 " + t.getClass().getSimpleName() + ": " + t.getMessage(), t);
        }
        throw new AssertionError("期望抛出 " + expectedType.getSimpleName() + "，但没有任何异常");
    }

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Throwable;
    }
}
