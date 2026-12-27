package jp.green_code.shared.util;

public class ThreadLocalUtil {
    public static String methodName() {
        return Thread.currentThread().getStackTrace()[2].getMethodName();
    }

    /** これを呼んだメソッドの、呼び出し元の名前。共通の処理の中から、どこで呼ばれたかをログに出すときに使う */
    public static String callerMethodName() {
        return Thread.currentThread().getStackTrace()[3].getMethodName();
    }
}
