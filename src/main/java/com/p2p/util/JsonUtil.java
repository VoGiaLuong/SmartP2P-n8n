package com.p2p.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Type;
import java.util.Map;

/**
 * JSON serialization helper using Gson
 */
public class JsonUtil {
    private static final Logger logger = LogManager.getLogger(JsonUtil.class);
    private static final Gson gson = new GsonBuilder()
            .setPrettyPrinting()
            .create();

    /**
     * Convert object to JSON string
     */
    public static String toJson(Object obj) {
        try {
            return gson.toJson(obj);
        } catch (Exception e) {
            logger.error("Error converting object to JSON", e);
            return "{}";
        }
    }

    /**
     * Convert JSON string to object
     */
    public static <T> T fromJson(String json, Class<T> clazz) {
        try {
            return gson.fromJson(json, clazz);
        } catch (Exception e) {
            logger.error("Error converting JSON to object", e);
            return null;
        }
    }

    /**
     * Convert JSON string to Map
     */
    public static Map<String, Object> fromJsonToMap(String json) {
        try {
            Type mapType = new TypeToken<Map<String, Object>>(){}.getType();
            return gson.fromJson(json, mapType);
        } catch (Exception e) {
            logger.error("Error converting JSON to Map", e);
            return null;
        }
    }

    /**
     * Get Gson instance
     */
    public static Gson getGson() {
        return gson;
    }
}

