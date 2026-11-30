package com.voyemu.oem;

import com.qinggan.tbox.ITBoxListener;
import com.qinggan.tbox.ITBoxService;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;

/**
 * The shared dls_tbox_service stub of Free A9 and Free A11 answers every method of the A11 OEM
 * interface, a superset of the A9 one, as a vehicle without a telematics unit: disconnected, no
 * network, zero, false and empty identity text, ignored commands and accepted listeners that never
 * fire.
 */
public final class TBoxStubTest {
    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    private static Object argument(Class<?> type) {
        if (type == int.class) {
            return 7;
        }

        if (type == boolean.class) {
            return true;
        }

        if (type == String.class) {
            return "LVIN0000000000001";
        }

        return Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, values) -> null);
    }

    public static void main(String[] args) throws Exception {
        TBoxStub stub = new TBoxStub();
        int methods = 0;

        for (Method method : ITBoxService.class.getDeclaredMethods()) {
            String name = method.getName();
            Object result =
                    method.invoke(
                            stub,
                            Arrays.stream(method.getParameterTypes())
                                    .map(TBoxStubTest::argument)
                                    .toArray());
            Class<?> type = method.getReturnType();
            methods++;

            if (name.equals("getTBoxDumpInfo")) {
                check("emulator stub".equals(result), "dump names the stub");
            } else if (type == void.class) {
                check(result == null, name);
            } else if (type == int.class) {
                check((Integer) result == 0, name + " answers 0");
            } else if (type == boolean.class) {
                check(
                        (Boolean) result
                                == (name.equals("registerListener")
                                        || name.equals("unregisterListener")),
                        name + " answer");
            } else {
                check("".equals(result), name + " answers empty text");
            }
        }

        check(methods == 46, "all 46 OEM methods answered");
        check(!stub.isTBoxConnected(), "the telematics unit is absent");
        check("".equals(stub.getTBoxVIN()), "no VIN is invented");
        check(!stub.setTBoxInfo(1, "value"), "TBox settings are not stored");
        check(
                stub.registerListener("client", (ITBoxListener) argument(ITBoxListener.class)),
                "listeners are accepted");
        System.out.println("46 dls_tbox_service methods answer a vehicle without a TBox");
    }
}
