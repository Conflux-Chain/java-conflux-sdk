package conflux.web3j.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;

public class Utils {
    private static final ObjectMapper objectMapper = new ObjectMapper();

    public static ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    public static String jsonStringify(Object data) {
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            try {
                return objectMapper.writeValueAsString(
                        Collections.singletonMap("className", String.valueOf(data)));
            } catch (JsonProcessingException ignored) {
                return "{}";
            }
        }
    }
}
