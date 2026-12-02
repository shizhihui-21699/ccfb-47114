package com.museum.exhibit.test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 零依赖测试运行器：发现带 {@link Test} 注解的方法并逐个执行，
 * 汇总通过/失败，有失败时以退出码 1 结束（供 build.sh / CI 使用）。
 */
public class TestRunner {

    /** 全部测试类清单（新增测试类后在此登记）。 */
    private static final Class<?>[] TEST_CLASSES = {
            CalculatorTest.class,
            StandardCatalogTest.class,
            LedgerQuotaTest.class,
            RestPolicyTest.class,
            LoanReconciliationTest.class,
            AlbumTest.class,
            LifecycleServiceTest.class,
            HttpApiTest.class
    };

    public static void main(String[] args) {
        int total = 0;
        int failed = 0;
        List<String> failureDetails = new ArrayList<>();

        for (Class<?> testClass : TEST_CLASSES) {
            System.out.println("\n== " + testClass.getSimpleName() + " ==");
            Method[] methods = testClass.getDeclaredMethods();
            for (Method method : methods) {
                if (!method.isAnnotationPresent(Test.class)) {
                    continue;
                }
                total++;
                String label = testClass.getSimpleName() + "." + method.getName();
                try {
                    Object instance = testClass.getDeclaredConstructor().newInstance();
                    method.setAccessible(true);
                    method.invoke(instance);
                    System.out.println("  PASS  " + method.getName());
                } catch (InvocationTargetException ite) {
                    failed++;
                    Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
                    String detail = label + " -> " + cause;
                    failureDetails.add(detail);
                    System.out.println("  FAIL  " + method.getName() + " : " + cause);
                } catch (Throwable t) {
                    failed++;
                    failureDetails.add(label + " -> " + t);
                    System.out.println("  ERROR " + method.getName() + " : " + t);
                }
            }
        }

        System.out.println("\n========================================");
        System.out.printf("测试总计 %d 个，通过 %d 个，失败 %d 个%n", total, total - failed, failed);
        if (failed > 0) {
            System.out.println("\n失败明细:");
            failureDetails.forEach(d -> System.out.println("  - " + d));
            System.exit(1);
        }
        System.out.println("全部测试通过 ✔");
        System.exit(0);
    }
}
