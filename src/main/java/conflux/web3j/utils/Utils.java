package conflux.web3j.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

public class Utils {
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final ThreadLocal<Set<Object>> ACTIVE_STRINGIFY =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    public static ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    public static String jsonStringify(Object data) {
        if (data == null) {
            return "null";
        }
        Set<Object> active = ACTIVE_STRINGIFY.get();
        if (!active.add(data)) {
            return data.getClass().getName();
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            String fallback;
            try {
                fallback = String.valueOf(data);
            } catch (RuntimeException ignored) {
                fallback = data.getClass().getName();
            }
            try {
                return objectMapper.writeValueAsString(
                        Collections.singletonMap("className", fallback));
            } catch (JsonProcessingException ignored) {
                return "{}";
            }
        } finally {
            active.remove(data);
            if (active.isEmpty()) {
                ACTIVE_STRINGIFY.remove();
            }
        }
    }
}
