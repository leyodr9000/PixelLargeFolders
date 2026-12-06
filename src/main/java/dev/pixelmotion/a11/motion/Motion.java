package dev.pixelmotion.a11.motion;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Reflection helpers used by the folder hooks. */
final class Motion {
    private Motion() {}
    static Class<?> load(String name, ClassLoader loader) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    static Method method(Class<?> type, String name, Class<?>... args) throws NoSuchMethodException {
        return type.getDeclaredMethod(name, args);
    }
    static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }
}